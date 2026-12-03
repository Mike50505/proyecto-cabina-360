package com.cabina360.operator.data

import android.content.Context
import androidx.room.withTransaction
import com.cabina360.operator.data.local.CabinaDatabase
import com.cabina360.operator.data.remote.OfflineEventRequest
import com.cabina360.operator.data.sync.SyncCoordinator
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

import com.cabina360.operator.data.local.EventDao
import com.cabina360.operator.data.local.LocalEvent
import com.cabina360.operator.data.local.LocalReservedToken
import com.cabina360.operator.data.local.ReservedTokenDao
import com.cabina360.operator.data.preferences.OperatorPreferences
import com.cabina360.operator.data.remote.CabinaApi
import com.cabina360.operator.data.remote.CreateEventRequest
import com.cabina360.operator.data.remote.EventDto
import com.cabina360.operator.data.remote.EventTypeDto
import com.cabina360.operator.data.remote.LoginRequest
import com.cabina360.operator.data.remote.RegisterRequest
import com.cabina360.operator.data.remote.GoogleLoginRequest
import com.cabina360.operator.data.remote.LogoutRequest
import com.cabina360.operator.data.remote.SessionProfile
import com.cabina360.operator.data.remote.SubscriptionDto
import com.cabina360.operator.data.remote.EventSettingsDto
import com.cabina360.operator.data.remote.UpdateEventRequest
import com.cabina360.operator.data.remote.UpdateProfileRequest
import com.cabina360.operator.data.remote.ChangePasswordRequest
import com.cabina360.operator.data.remote.PasswordResetRequest
import com.cabina360.operator.data.remote.VideoDto
import com.cabina360.operator.data.security.SecureTokenStore
import com.cabina360.operator.data.security.OfflineAccess
import com.cabina360.operator.data.security.SessionTokens
import com.cabina360.operator.data.video.BrandingAssetStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import retrofit2.HttpException
import java.io.IOException

interface AuthRepository {
    val hasSession: Boolean
    suspend fun login(email: String, password: String): SessionProfile
    suspend fun googleLogin(idToken: String): SessionProfile
    suspend fun register(email: String, password: String, confirmation: String, firstName: String, lastName: String, operatorName: String): SessionProfile
    suspend fun profile(): SessionProfile
    suspend fun updateProfile(firstName: String, lastName: String): SessionProfile
    suspend fun changePassword(current: String, next: String, confirmation: String)
    suspend fun requestPasswordReset(email: String)
    suspend fun logout()
}

interface EventRepository {
    fun observeEvents(): Flow<List<LocalEvent>>
    suspend fun refresh()
    suspend fun eventTypes(): List<EventTypeDto>
    suspend fun details(eventId: String): EventDto
    suspend fun videos(eventId: String): List<VideoDto>
    suspend fun create(request: CreateEventRequest): EventDto
    suspend fun pendingSyncIds(): List<String> = emptyList()
    suspend fun syncPending(eventId: String) = Unit
    suspend fun noteSyncError(eventId: String, message: String) = Unit
    suspend fun finish(eventId: String)
    suspend fun update(eventId: String, name: String, eventType: String, settings: EventSettingsDto): EventDto
    /** Elimina el evento (en el servidor, solo el propietario puede) y lo quita de la lista local. */
    suspend fun delete(eventId: String)
}

interface SubscriptionRepository { suspend fun get(): SubscriptionDto }

class DefaultAuthRepository(
    private val api: CabinaApi,
    private val tokenStore: SecureTokenStore,
    private val eventDao: EventDao,
    private val offlineAccess: OfflineAccess,
) : AuthRepository {
    override val hasSession get() = tokenStore.read() != null

    override suspend fun login(email: String, password: String): SessionProfile {
        val response = api.login(LoginRequest(email.trim(), password))
        return startSession(SessionTokens(response.access, response.refresh), SessionProfile(response.user, response.operator))
    }

    override suspend fun googleLogin(idToken: String): SessionProfile {
        val response = api.googleLogin(GoogleLoginRequest(idToken))
        return startSession(SessionTokens(response.access, response.refresh), SessionProfile(response.user, response.operator))
    }

    private suspend fun startSession(tokens: SessionTokens, profile: SessionProfile): SessionProfile {
        if (offlineAccess.cachedProfile()?.operator?.id != profile.operator.id) eventDao.clearSynced()
        tokenStore.clear()
        offlineAccess.clear()
        tokenStore.write(tokens)
        offlineAccess.rememberProfile(profile)
        try {
            offlineAccess.refresh(profile)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // El acceso básico por internet sigue disponible si falla la verificación del plan.
            if (error is HttpException && error.code() in setOf(401, 403)) throw error
        }
        return profile
    }

    override suspend fun register(email: String, password: String, confirmation: String, firstName: String, lastName: String, operatorName: String): SessionProfile {
        val response = api.register(RegisterRequest(email.trim(), password, confirmation, firstName.trim(), lastName.trim(), operatorName.trim()))
        return SessionProfile(response.user, response.operator)
    }

    override suspend fun profile(): SessionProfile {
        val response = api.me()
        val profile = SessionProfile(response.user, response.operator)
        offlineAccess.rememberProfile(profile)
        try {
            offlineAccess.refresh(profile)
        } catch (_: IOException) {
            // El perfil ya fue confirmado; un corte al renovar el permiso no cierra la cuenta.
        } catch (error: HttpException) {
            // Un backend anterior puede autenticar aunque aún no exponga permisos offline.
            if (error.code() != 404) throw error
        }
        return profile
    }

    override suspend fun updateProfile(firstName: String, lastName: String): SessionProfile {
        val response = api.updateProfile(UpdateProfileRequest(firstName.trim(), lastName.trim()))
        return SessionProfile(response.user, response.operator).also(offlineAccess::rememberProfile)
    }

    override suspend fun changePassword(current: String, next: String, confirmation: String) {
        val response = api.changePassword(ChangePasswordRequest(current, next, confirmation))
        // El servidor cierra todas las sesiones anteriores; este dispositivo sigue conectado.
        if (response.access != null && response.refresh != null) {
            tokenStore.write(SessionTokens(response.access, response.refresh))
        }
    }

    override suspend fun requestPasswordReset(email: String) {
        api.requestPasswordReset(PasswordResetRequest(email.trim()))
    }

    override suspend fun logout() {
        val refresh = tokenStore.read()?.refresh
        if (refresh != null) runCatching { api.logout(LogoutRequest(refresh)) }
        tokenStore.clear()
        offlineAccess.clear()
        eventDao.clearSynced()
    }
}

class DefaultEventRepository(
    context: Context,
    private val api: CabinaApi,
    private val database: CabinaDatabase,
    private val brandingAssets: BrandingAssetStore,
    private val offlineAccess: OfflineAccess,
    private val coordinator: SyncCoordinator,
) : EventRepository {
    private val dao = database.eventDao()
    private val tokenDao = database.reservedTokenDao()
    private val typesCache = context.getSharedPreferences("event_types", Context.MODE_PRIVATE)
    private val pendingLock = Mutex()

    override fun observeEvents() = combine(dao.observeAll(), offlineAccess.currentProfile) { events, profile ->
        events.filter { it.pendingOperator == null || it.pendingOperator == profile?.operator?.id }
    }

    override suspend fun refresh() {
        val operator = offlineAccess.cachedProfile()?.operator?.id ?: return
        val events = api.events()
        pendingLock.withLock {
            if (offlineAccess.cachedProfile()?.operator?.id != operator) return
            database.withTransaction {
                val pending = dao.pendingEvents(operator).mapTo(hashSetOf()) { it.id }
                dao.clearSynced()
                dao.upsertAll(events.filterNot { it.id in pending }.map(EventDto::toLocal))
            }
        }
        events.forEach { event -> runCatching { synchronizeBranding(event) } }
    }

    override suspend fun eventTypes(): List<EventTypeDto> {
        if (offlineAccess.isOnline()) {
            try {
                return api.eventTypes().also {
                    typesCache.edit().putString("types", json.encodeToString(it)).apply()
                }
            } catch (_: IOException) {
                // Se puede preparar un evento usando el catálogo guardado.
            }
        }
        return typesCache.getString("types", null)?.let {
            runCatching { json.decodeFromString<List<EventTypeDto>>(it) }.getOrNull()
        } ?: LocalEventTypes.all
    }

    override suspend fun details(eventId: String): EventDto {
        val local = dao.getById(eventId)
        if (local?.pendingRequest != null) return pendingDetails(local)
        return api.event(eventId)
    }

    override suspend fun videos(eventId: String): List<VideoDto> =
        if (dao.getById(eventId)?.pendingRequest != null) emptyList() else api.eventVideos(eventId)

    override suspend fun create(request: CreateEventRequest): EventDto {
        val types = eventTypes()
        val type = checkNotNull(types.firstOrNull { it.id == request.eventType || it.code == request.eventType }) {
            "Selecciona una categoría de evento."
        }
        if (!offlineAccess.isOnline()) {
            val authorization = offlineAccess.authorizeEvent()
            val id = UUID.randomUUID().toString()
            val recordedAt = authorization.startedAt.toString()
            val queued = OfflineEventRequest(
                id, authorization.signedGrant, recordedAt, request.name, request.description,
                type.code, request.eventDate, request.settings, request.tokenPoolSize,
            )
            val local = LocalEvent(
                id, request.name, request.description, type.name, request.eventDate, "ACTIVE",
                "", json.encodeToString(request.settings), recordedAt,
                pendingRequest = json.encodeToString(queued), pendingOperator = authorization.operatorId,
            )
            pendingLock.withLock { dao.upsertAll(listOf(local)) }
            coordinator.enqueueEventSync(id)
            return pendingDetails(local)
        }
        val remoteType = if (type.id != type.code) type else api.eventTypes().firstOrNull { it.code == type.code }
            ?: error("La categoría ya no está disponible en el servidor.")
        val created = api.createEvent(request.copy(eventType = remoteType.id))
        runCatching { synchronizeBranding(created) }
        val started = api.startEvent(created.id)
        savePublished(started)
        return started
    }

    override suspend fun pendingSyncIds(): List<String> =
        offlineAccess.cachedProfile()?.operator?.id?.let { dao.pendingEvents(it).map { event -> event.id } }.orEmpty()

    override suspend fun syncPending(eventId: String) = pendingLock.withLock {
        val local = dao.getById(eventId) ?: return@withLock
        val payload = local.pendingRequest ?: return@withLock
        checkPendingOwner(local)
        val event = api.syncEvent(json.decodeFromString<OfflineEventRequest>(payload))
        checkPendingOwner(local)
        try {
            synchronizeBranding(event)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // El evento ya existe: la actualización normal volverá a intentar la portada y el logo.
        }
        checkPendingOwner(local)
        savePublished(event)
    }

    override suspend fun noteSyncError(eventId: String, message: String) = pendingLock.withLock {
        val local = dao.getById(eventId) ?: return@withLock
        if (local.pendingRequest != null && local.pendingOperator == offlineAccess.cachedProfile()?.operator?.id) {
            dao.upsertAll(listOf(local.copy(syncError = message)))
        }
    }

    private fun checkPendingOwner(local: LocalEvent) {
        if (local.pendingOperator != offlineAccess.cachedProfile()?.operator?.id) {
            throw IOException("Entra en la cuenta que creó este evento para sincronizarlo.")
        }
    }

    private suspend fun pendingDetails(local: LocalEvent): EventDto {
        checkPendingOwner(local)
        val payload = json.decodeFromString<OfflineEventRequest>(requireNotNull(local.pendingRequest))
        val cachedTypes = typesCache.getString("types", null)?.let {
            runCatching { json.decodeFromString<List<EventTypeDto>>(it) }.getOrNull()
        }.orEmpty()
        val type = cachedTypes.firstOrNull { it.code == payload.typeCode }
            ?: EventTypeDto(payload.typeCode, payload.typeCode, local.typeName)
        return EventDto(
            local.id, local.name, local.description, type.id, type, local.eventDate,
            local.status, payload.settings, local.publicUrl, local.updatedAt,
        )
    }

    private suspend fun savePublished(event: EventDto) = database.withTransaction {
        tokenDao.upsertAll(event.reservedVideoTokens.map { token ->
            LocalReservedToken(token.id, event.id, token.publicToken, token.publicUrl, token.status)
        })
        dao.upsertAll(listOf(event.toLocal()))
    }

    override suspend fun delete(eventId: String) = pendingLock.withLock {
        val local = dao.getById(eventId)
        if (local?.pendingRequest != null) {
            checkPendingOwner(local)
            check(offlineAccess.isOnline()) { "Conéctate para eliminar este evento de forma segura." }
        }
        val response = api.deleteEvent(eventId)
        if (!response.isSuccessful && response.code() != 404) throw HttpException(response)
        dao.deleteById(eventId)
    }

    override suspend fun finish(eventId: String) {
        syncPending(eventId)
        dao.upsertAll(listOf(api.finishEvent(eventId).toLocal()))
    }

    override suspend fun update(
        eventId: String,
        name: String,
        eventType: String,
        settings: EventSettingsDto,
    ): EventDto {
        syncPending(eventId)
        val updated = api.updateEvent(eventId, UpdateEventRequest(name.trim(), eventType, settings))
        runCatching { synchronizeBranding(updated) }
        dao.upsertAll(listOf(updated.toLocal()))
        return updated
    }

    private suspend fun synchronizeBranding(event: EventDto) {
        setOf(event.settings.overlayAssetId, event.settings.coverAssetId, event.settings.finalAssetId).filter(String::isNotBlank).forEach { assetId ->
            val availableRemotely = assetId in event.availableBrandingAssetIds
            if (brandingAssets.contains(assetId) && !availableRemotely) {
                val file = brandingAssets.fileFor(assetId)
                val body = file.asRequestBody("application/octet-stream".toMediaType())
                val part = MultipartBody.Part.createFormData("file", "$assetId.image", body)
                api.putBrandingAsset(event.id, assetId, part)
            } else if (!brandingAssets.contains(assetId) && availableRemotely) {
                val response = api.brandingAsset(event.id, assetId)
                if (!response.isSuccessful) return@forEach
                response.body()?.use { body ->
                    brandingAssets.importDownloaded(assetId, body.byteStream())
                }
            }
        }
    }
}

class DefaultSubscriptionRepository(private val api: CabinaApi, private val offlineAccess: OfflineAccess) : SubscriptionRepository {
    override suspend fun get(): SubscriptionDto = try {
        val profile = offlineAccess.cachedProfile()
        if (profile == null) api.subscription() else try {
            offlineAccess.refresh(profile)
        } catch (error: HttpException) {
            if (error.code() == 404) api.subscription() else throw error
        }
    } catch (error: IOException) {
        offlineAccess.cachedSubscription() ?: throw error
    } catch (error: HttpException) {
        if (error.code() in 500..599) offlineAccess.cachedSubscription() ?: throw error else throw error
    }
}

private val json = Json { encodeDefaults = true }
private fun EventDto.toLocal() = LocalEvent(
    id = id,
    name = name,
    description = description,
    typeName = eventTypeDetail.name,
    eventDate = eventDate,
    status = status,
    publicUrl = publicUrl,
    settingsJson = json.encodeToString(settings),
    updatedAt = updatedAt,
)

typealias PreferencesRepository = OperatorPreferences
