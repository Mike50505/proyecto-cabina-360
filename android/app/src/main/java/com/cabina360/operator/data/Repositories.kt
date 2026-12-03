package com.cabina360.operator.data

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
        if (offlineAccess.cachedProfile()?.operator?.id != profile.operator.id) eventDao.clear()
        tokenStore.clear()
        offlineAccess.clear()
        tokenStore.write(tokens)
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
        try {
            offlineAccess.refresh(profile)
        } catch (error: HttpException) {
            // Un backend anterior puede autenticar aunque aún no exponga permisos offline.
            if (error.code() != 404) throw error
        }
        return profile
    }

    override suspend fun updateProfile(firstName: String, lastName: String): SessionProfile {
        val response = api.updateProfile(UpdateProfileRequest(firstName.trim(), lastName.trim()))
        return SessionProfile(response.user, response.operator)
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
        eventDao.clear()
    }
}

class DefaultEventRepository(
    private val api: CabinaApi,
    private val dao: EventDao,
    private val tokenDao: ReservedTokenDao,
    private val brandingAssets: BrandingAssetStore,
) : EventRepository {
    override fun observeEvents() = dao.observeAll()

    override suspend fun refresh() {
        val events = api.events()
        events.forEach { event -> runCatching { synchronizeBranding(event) } }
        dao.replaceAll(events.map(EventDto::toLocal))
    }

    override suspend fun eventTypes() = api.eventTypes()

    override suspend fun details(eventId: String) = api.event(eventId)

    override suspend fun videos(eventId: String) = api.eventVideos(eventId)

    override suspend fun create(request: CreateEventRequest): EventDto {
        val created = api.createEvent(request)
        runCatching { synchronizeBranding(created) }
        val started = api.startEvent(created.id)
        tokenDao.upsertAll(started.reservedVideoTokens.map { token ->
            LocalReservedToken(token.id, started.id, token.publicToken, token.publicUrl, token.status)
        })
        refresh()
        return started
    }

    override suspend fun delete(eventId: String) {
        val response = api.deleteEvent(eventId)
        if (!response.isSuccessful && response.code() != 404) throw HttpException(response)
        dao.deleteById(eventId)
    }

    override suspend fun finish(eventId: String) {
        dao.upsertAll(listOf(api.finishEvent(eventId).toLocal()))
    }

    override suspend fun update(
        eventId: String,
        name: String,
        eventType: String,
        settings: EventSettingsDto,
    ): EventDto {
        val updated = api.updateEvent(eventId, UpdateEventRequest(name.trim(), eventType, settings))
        runCatching { synchronizeBranding(updated) }
        refresh()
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
