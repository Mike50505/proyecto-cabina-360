package com.cabina360.operator.data.security

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.provider.Settings
import com.cabina360.operator.BuildConfig
import com.cabina360.operator.data.local.TrialCaptureDao
import com.cabina360.operator.data.remote.CabinaApi
import com.cabina360.operator.data.remote.InstallationRequest
import com.cabina360.operator.data.remote.OfflineAccessResponse
import com.cabina360.operator.data.remote.SessionProfile
import com.cabina360.operator.data.remote.SubscriptionDto
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.time.Instant
import java.util.Base64
import java.util.UUID

@Serializable
internal data class OfflineGrant(
    val v: Int,
    val operator: String,
    val user: String,
    val installation: String,
    val issued: Long,
    val until: Long,
    @SerialName("plan_end") val planEnd: Long? = null,
    val allowed: Boolean,
    val trial: Boolean,
    val slots: List<String>,
    @SerialName("trial_limit") val trialLimit: Int,
    @SerialName("trial_used") val trialUsed: Int,
)

@Serializable
private data class CachedAccess(
    val profile: SessionProfile,
    val response: OfflineAccessResponse,
    val bootIdentity: String,
    val verifiedAtElapsedMs: Long,
)

enum class RecordingAccess { AVAILABLE, PLAN_INACTIVE, PLAN_EXPIRED, VERIFY_PLAN, TRIAL_EXHAUSTED, TRIAL_ON_ANOTHER_DEVICE }

data class RecordingStatus(
    val access: RecordingAccess,
    val trialLimit: Int = 0,
    val trialUsed: Int = 0,
) {
    val canRecord get() = access == RecordingAccess.AVAILABLE
}

internal data class CaptureAuthorization(
    val signedGrant: String,
    val operatorId: String,
    val startedAt: Instant,
    val slots: List<String>?,
)

class OfflineAccess(
    context: Context,
    private val api: CabinaApi,
    private val tokenStore: SecureTokenStore,
    private val trialDao: TrialCaptureDao,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val installation = context.getSharedPreferences("capture_installation", Context.MODE_PRIVATE)
    private val installationId = installation.getString("id", null) ?: UUID.randomUUID().toString().also {
        check(installation.edit().putString("id", it).commit())
    }
    // Si el dispositivo no expone el identificador del arranque, se valida al reabrir el proceso.
    private val bootIdentity = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        .takeIf { it >= 0 }?.let { "boot:$it" } ?: "process:${UUID.randomUUID()}"
    private val cached = MutableStateFlow(
        tokenStore.readOfflineAccess()?.let { runCatching { json.decodeFromString<CachedAccess>(it) }.getOrNull() },
    )
    private val profile = MutableStateFlow(
        tokenStore.readProfile()?.let { runCatching { json.decodeFromString<SessionProfile>(it) }.getOrNull() }
            ?: cached.value?.profile,
    )
    val currentProfile: kotlinx.coroutines.flow.StateFlow<SessionProfile?> = profile
    private val refreshLock = Mutex()
    private val connectivity = requireNotNull(context.getSystemService(ConnectivityManager::class.java))

    val online = callbackFlow {
        if (BuildConfig.LOCAL_ONLY) {
            trySend(false)
            close()
            return@callbackFlow
        }
        fun emitConnectivity() {
            val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            trySend(capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true)
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = emitConnectivity()
            override fun onLost(network: Network) = emitConnectivity()
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = emitConnectivity()
        }
        emitConnectivity()
        connectivity.registerDefaultNetworkCallback(callback)
        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    val recordingStatus = combine(
        cached,
        trialDao.observeTakenSlots(),
        flow {
            while (true) {
                emit(Unit)
                delay(1_000)
            }
        },
    ) { record, taken, _ ->
        if (BuildConfig.LOCAL_ONLY) RecordingStatus(RecordingAccess.AVAILABLE)
        else evaluate(record, taken)
    }.distinctUntilChanged()

    fun cachedProfile(): SessionProfile? = profile.value?.takeIf { tokenStore.read() != null }

    fun rememberProfile(value: SessionProfile) {
        tokenStore.writeProfile(json.encodeToString(value), value.user.id, value.operator.id)
        profile.value = value
    }

    fun isOnline(): Boolean {
        if (BuildConfig.LOCAL_ONLY) return false
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        return capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }

    fun cachedSubscription(): SubscriptionDto? = cached.value
        ?.takeIf { tokenStore.read() != null }
        ?.let { record ->
            when (evaluate(record, emptyList()).access) {
                RecordingAccess.PLAN_EXPIRED -> record.response.subscription.copy(status = "EXPIRED", grantsAccess = false)
                RecordingAccess.VERIFY_PLAN -> record.response.subscription.copy(status = "VERIFY_PLAN", grantsAccess = false)
                else -> record.response.subscription
            }
        }

    suspend fun refresh(profile: SessionProfile): SubscriptionDto = refreshLock.withLock {
        val startMs = SystemClock.elapsedRealtime()
        val response = api.offlineAccess(InstallationRequest(installationId))
        val candidate = CachedAccess(profile, response, bootIdentity, startMs)
        check(verify(candidate) != null) { "No se pudo verificar el permiso de grabación." }
        tokenStore.writeOfflineAccess(json.encodeToString(candidate), profile.user.id, profile.operator.id)
        cached.value = candidate
        response.subscription
    }

    fun clear() {
        cached.value = null
        profile.value = null
    }

    internal fun authorizeEvent(): CaptureAuthorization {
        val current = checkNotNull(cachedProfile()) { "Inicia sesión con conexión en este dispositivo." }
        val record = checkNotNull(cached.value) { "Conéctate para verificar tu plan antes de crear un evento." }
        val claims = checkNotNull(verify(record)?.takeIf { it.user == current.user.id && it.operator == current.operator.id }) {
            "Conéctate para verificar tu plan antes de crear un evento."
        }
        val now = trustedTime(record, claims)
        check(recordingAccess(claims, now, claims.slots.size, claims.trialUsed) == RecordingAccess.AVAILABLE) {
            "Necesitas un plan activo y verificado para crear un evento sin conexión."
        }
        return CaptureAuthorization(record.response.grant, claims.operator, Instant.ofEpochMilli(requireNotNull(now)), null)
    }
    internal suspend fun authorizeCapture(): CaptureAuthorization? {
        if (BuildConfig.LOCAL_ONLY) return null
        check(tokenStore.read() != null) { "Inicia sesión antes de grabar." }
        val record = cached.value
        val taken = trialDao.takenSlots()
        val status = evaluate(record, taken)
        check(status.canRecord) {
            when (status.access) {
                RecordingAccess.TRIAL_EXHAUSTED -> "Ya utilizaste los 3 videos de prueba."
                RecordingAccess.TRIAL_ON_ANOTHER_DEVICE -> "Los cupos de prueba disponibles están reservados en otro dispositivo."
                RecordingAccess.PLAN_INACTIVE -> "Necesitas un plan activo para grabar."
                RecordingAccess.PLAN_EXPIRED -> "Tu plan venció. Activa un plan para grabar."
                else -> "Conéctate para verificar tu plan antes de grabar."
            }
        }
        requireNotNull(record)
        val claims = requireNotNull(verify(record))
        return CaptureAuthorization(
            record.response.grant, claims.operator, Instant.ofEpochMilli(requireNotNull(trustedTime(record, claims))),
            claims.slots.filterNot(taken::contains).takeIf { claims.trial },
        )
    }

    private fun evaluate(record: CachedAccess?, taken: List<String>): RecordingStatus {
        val claims = record?.let(::verify) ?: return RecordingStatus(RecordingAccess.VERIFY_PLAN)
        val now = trustedTime(record, claims)
        val available = claims.slots.count { it !in taken }
        val used = claims.trialUsed + claims.slots.count(taken::contains)
        val access = recordingAccess(claims, now, available, used)
        return RecordingStatus(access, claims.trialLimit, used.coerceAtMost(claims.trialLimit))
    }

    private fun trustedTime(record: CachedAccess, claims: OfflineGrant): Long? {
        val elapsed = SystemClock.elapsedRealtime() - record.verifiedAtElapsedMs
        if (record.bootIdentity != bootIdentity || elapsed < 0) return null
        return claims.issued * 1_000 + elapsed
    }

    private fun verify(record: CachedAccess): OfflineGrant? = runCatching {
        val decoder = Base64.getDecoder()
        val (encodedPayload, encodedSignature) = record.response.grant.split(".", limit = 2)
        val payload = decoder.decode(encodedPayload)
        val key = KeyFactory.getInstance("EC").generatePublic(
            X509EncodedKeySpec(decoder.decode(record.response.publicKey)),
        )
        val signature = Signature.getInstance("SHA256withECDSA").apply {
            initVerify(key)
            update(payload)
        }
        if (!signature.verify(decoder.decode(encodedSignature))) return null
        json.decodeFromString<OfflineGrant>(payload.decodeToString()).takeIf {
            it.v == 1 && it.installation == installationId &&
                it.operator == record.profile.operator.id && it.user == record.profile.user.id
        }
    }.getOrNull()
}

internal fun recordingAccess(
    grant: OfflineGrant,
    nowMs: Long?,
    availableSlots: Int,
    used: Int,
): RecordingAccess = when {
    nowMs != null && grant.planEnd != null && nowMs >= grant.planEnd * 1_000 -> RecordingAccess.PLAN_EXPIRED
    !grant.allowed -> RecordingAccess.PLAN_INACTIVE
    nowMs == null -> RecordingAccess.VERIFY_PLAN
    nowMs >= grant.until * 1_000 -> RecordingAccess.VERIFY_PLAN
    grant.trial && used >= grant.trialLimit -> RecordingAccess.TRIAL_EXHAUSTED
    grant.trial && availableSlots == 0 -> RecordingAccess.TRIAL_ON_ANOTHER_DEVICE
    else -> RecordingAccess.AVAILABLE
}
