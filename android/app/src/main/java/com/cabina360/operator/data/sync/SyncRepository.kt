package com.cabina360.operator.data.sync

import com.cabina360.operator.BuildConfig
import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.cabina360.operator.Cabina360Application
import com.cabina360.operator.data.capture.AtomicCaptureFile
import com.cabina360.operator.data.local.LocalReservedToken
import com.cabina360.operator.data.local.LocalVideo
import com.cabina360.operator.data.local.ReservedTokenDao
import com.cabina360.operator.data.local.UploadTask
import com.cabina360.operator.data.local.UploadTaskDao
import com.cabina360.operator.data.local.VideoDao
import com.cabina360.operator.data.video.DefaultVideoProcessor
import com.cabina360.operator.data.video.VideoEffectMode
import com.cabina360.operator.data.video.VideoProcessingPlan
import com.cabina360.operator.data.preferences.OperatorPreferences
import com.cabina360.operator.data.remote.CabinaApi
import com.cabina360.operator.data.remote.ReserveTokensRequest
import com.cabina360.operator.data.remote.UploadCreateRequest
import com.cabina360.operator.data.remote.UploadProcessingConfigDto
import com.cabina360.operator.data.security.OfflineAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import java.util.concurrent.Semaphore

class SyncRepository(
    private val api: CabinaApi,
    private val videoDao: VideoDao,
    private val uploadDao: UploadTaskDao,
    private val tokenDao: ReservedTokenDao,
    private val videoProcessor: DefaultVideoProcessor,
    private val offlineAccess: OfflineAccess,
) {
    suspend fun refreshEventStatuses(eventId: String) = withContext(Dispatchers.IO) {
        if (BuildConfig.LOCAL_ONLY) return@withContext Unit
        api.eventVideos(eventId).forEach { remote ->
            videoDao.updateRemoteStatus(remote.id, remote.status, remote.publicUrl, remote.publicToken)
        }
    }

    suspend fun refreshStatus(videoId: String) = withContext(Dispatchers.IO) {
        if (BuildConfig.LOCAL_ONLY) return@withContext Unit
        val remote = api.video(videoId)
        videoDao.updateRemoteStatus(remote.id, remote.status, remote.publicUrl, remote.publicToken)
    }

    suspend fun process(videoId: String): Boolean {
        // Media3/FFmpeg can briefly use all CPU cores and several times the input
        // size on disk. Keep heavy renders serial while allowing uploads to continue.
        processingGate.acquire()
        return try {
            processInternal(videoId)
        } finally {
            processingGate.release()
        }
    }

    private suspend fun processInternal(videoId: String): Boolean = withContext(Dispatchers.IO) {
        val video = videoDao.get(videoId) ?: return@withContext false
        val original = video.originalPath?.let(::File) ?: return@withContext fail(video, "Falta el archivo original.")
        if (!original.isFile || original.length() == 0L) return@withContext fail(video, "El archivo original no está disponible.")
        videoDao.upsert(video.copy(processingState = "PROCESSING", lastError = null))
        val finalFile = File(original.parentFile, "${video.id}_final.mp4")
        val staging = File(original.parentFile, "${video.id}.processing.mp4")
        try {
            staging.delete()
            val result = videoProcessor.process(original, staging, video.processingConfigJson, trial = video.trialSlotId != null)
            AtomicCaptureFile.finalize(staging, finalFile)
            // Se relee: la toma pudo aceptarse o descartarse mientras se procesaba.
            val latest = videoDao.get(videoId) ?: return@withContext false
            val temporal = VideoProcessingPlan.fromJson(latest.processingConfigJson).mode in setOf(
                VideoEffectMode.REVERSE,
                VideoEffectMode.BOOMERANG,
                VideoEffectMode.NORMAL_SLOW_REVERSE,
            )
            // El operador autoriza la entrega incluso si el servidor debe terminar el efecto.
            if (BuildConfig.LOCAL_ONLY && temporal && !result.temporalRendered) {
                // Sin servidor no hay respaldo: mejor avisar que guardar el video sin su efecto.
                finalFile.delete()
                return@withContext fail(latest, "Este teléfono no pudo aplicar el efecto de reversa. Elige otro efecto.")
            }
            val hold = latest.uploadState == UPLOAD_AWAITING_ACCEPTANCE
            videoDao.upsert(
                latest.copy(
                    localPath = finalFile.absolutePath,
                    finalPath = finalFile.absolutePath,
                    status = if (hold) "SAVED" else "PENDING_UPLOAD",
                    processingState = "COMPLETED",
                    uploadState = if (hold) UPLOAD_AWAITING_ACCEPTANCE else "PENDING",
                    sizeBytes = finalFile.length(),
                    sha256 = null, // archivo nuevo: su hash se calcula al subirlo
                    lastError = null,
                    processingConfigJson = if (result.temporalRendered) markTemporalRendered(latest.processingConfigJson) else latest.processingConfigJson,
                ),
            )
            true
        } catch (cancelled: CancellationException) {
            // "Repetir" detiene el trabajo: no se debe recrear como fallida una toma descartada.
            staging.delete()
            throw cancelled
        } catch (error: Exception) {
            staging.delete()
            val latest = videoDao.get(videoId) ?: return@withContext false
            fail(latest, error.message ?: "No se pudo generar el archivo final.")
        }
    }

    /** Edición local: el video final ya está en el teléfono; basta con marcarlo como guardado. */
    private suspend fun saveLocally(video: LocalVideo): Boolean {
        val file = video.finalPath?.let(::File)
        if (file == null || !file.isFile || file.length() == 0L) return failUpload(video, "El archivo final no está disponible.")
        videoDao.upsert(video.savedLocally(file.length(), Instant.now()))
        return true
    }

    /** `false` mientras la toma espera que el operador la acepte (no se sube todavía). */
    suspend fun isUploadReleased(videoId: String): Boolean = withContext(Dispatchers.IO) {
        videoDao.get(videoId)?.let { it.uploadState != UPLOAD_AWAITING_ACCEPTANCE } ?: false
    }

    suspend fun upload(videoId: String): Boolean = withContext(Dispatchers.IO) {
        var video = videoDao.get(videoId) ?: return@withContext false
        if (BuildConfig.LOCAL_ONLY) return@withContext saveLocally(video)
        val file = video.finalPath?.let(::File) ?: return@withContext failUpload(video, "Falta el archivo final.")
        if (!file.isFile || file.length() == 0L) return@withContext failUpload(video, "El archivo final no está disponible.")
        if (video.operatorId != null && offlineAccess.cachedProfile()?.operator?.id != video.operatorId) {
            throw java.io.IOException("Inicia sesión en la cuenta que grabó este video para completar la entrega.")
        }
        if (video.publicToken == null && video.captureGrant == null) {
            val remote = api.reserveTokens(video.eventId, ReserveTokensRequest(1)).single()
            tokenDao.upsertAll(listOf(LocalReservedToken(remote.id, video.eventId, remote.publicToken, remote.publicUrl, remote.status)))
            val claimed = tokenDao.claim(video.eventId, video.id) ?: return@withContext failUpload(video, "No se pudo asignar un token público.")
            video = video.copy(publicToken = claimed.publicToken, publicUrl = claimed.publicUrl)
            videoDao.upsert(video)
        }
        // El archivo final no cambia tras el procesamiento: se reutiliza su SHA-256
        // entre reintentos en vez de releer cientos de MB cada vez.
        val digest = video.sha256?.takeIf { video.sizeBytes == file.length() } ?: sha256(file)
        video = video.copy(sha256 = digest, sizeBytes = file.length())
        videoDao.upsert(video.copy(uploadState = "UPLOADING", status = "UPLOADING", lastError = null))
        val savedTask = uploadDao.get(video.id)
        val saved = savedTask?.uploadId?.let { id ->
            runCatching { api.upload(id) }.getOrElse { error ->
                if (error is HttpException && error.code() == 404) null else throw error
            }
        }
        // Antes una sesión EXPIRED (teléfono más de 48 h sin red) recibía 409 en cada
        // parte y el video quedaba atascado; ahora se pide de nuevo y el servidor la reactiva.
        val session = if (saved != null && saved.status in ACTIVE_UPLOAD_STATUSES) {
            saved
        } else {
            api.createUpload(
                "android:${video.id}",
                UploadCreateRequest(
                    videoUuid = video.id,
                    eventUuid = video.eventId,
                    publicVideoToken = video.publicToken,
                    originalFilename = file.name,
                    sizeBytes = file.length(),
                    sha256 = digest,
                    durationMs = video.durationMs.coerceAtLeast(1),
                    processingConfig = VideoProcessingPlan.fromJson(video.processingConfigJson).let { plan ->
                        UploadProcessingConfigDto(
                            // Ya trae el efecto aplicado en el teléfono: el servidor solo lo publica.
                            effectMode = if (plan.temporalRendered) "NORMAL" else plan.effectMode,
                            preserveAudio = plan.audioAssetId.isNotBlank(),
                            bitrate = plan.bitrate,
                        )
                    },
                    captureGrant = video.captureGrant,
                    capturedAt = video.createdAt.takeIf { video.captureGrant != null },
                    trialSlot = video.trialSlotId,
                ),
            )
        }
        val received = session.receivedParts.mapTo(mutableSetOf()) { it.number }
        var uploaded = session.receivedBytes
        video = video.copy(publicUrl = session.video.publicUrl, publicToken = session.video.publicToken)
        videoDao.upsert(video.copy(uploadState = "UPLOADING", status = "UPLOADING"))
        uploadDao.upsert(UploadTask(video.id, session.id, uploaded, file.length(), "UPLOADING", null))
        RandomAccessFile(file, "r").use { source ->
            for (number in missingPartNumbers(file.length(), session.partSizeBytes, received)) {
                val offset = number.toLong() * session.partSizeBytes
                val length = minOf(session.partSizeBytes.toLong(), file.length() - offset).toInt()
                val bytes = ByteArray(length)
                source.seek(offset)
                source.readFully(bytes)
                api.putUploadPart(
                    session.id,
                    number,
                    bytes.sha256(),
                    bytes.toRequestBody("application/octet-stream".toMediaType()),
                )
                uploaded = (uploaded + length).coerceAtMost(file.length())
                uploadDao.upsert(UploadTask(video.id, session.id, uploaded, file.length(), "UPLOADING", null))
            }
        }
        uploadDao.upsert(UploadTask(video.id, session.id, file.length(), file.length(), "VERIFYING", null))
        videoDao.upsert(video.copy(uploadState = "VERIFYING"))
        val completed = try {
            api.completeUpload(session.id)
        } catch (error: HttpException) {
            if (error.code() != 409) throw error
            // La verificación puede haber terminado aunque la respuesta POST se pierda.
            // Consultar el estado hace que completar sea recuperable sin volver a enviar el video.
            val current = api.upload(session.id)
            when (current.status) {
                "COMPLETED" -> current
                "VERIFYING" -> throw IOException("El servidor sigue verificando la entrega. Se reintentará automáticamente.")
                else -> throw error
            }
        }
        videoDao.upsert(
            video.copy(
                sha256 = digest,
                status = completed.video.status,
                uploadState = "UPLOADED",
                publicUrl = completed.video.publicUrl,
                uploadedAt = Instant.now().toString(),
                lastError = null,
            ),
        )
        uploadDao.upsert(UploadTask(video.id, session.id, file.length(), file.length(), "COMPLETE", null))
        true
    }

    suspend fun pendingProcessing() = videoDao.pendingProcessing()
    suspend fun pendingUploads() = videoDao.pendingUploads()
    suspend fun eventIdForUpload(videoId: String): String? = videoDao.get(videoId)?.eventId
    suspend fun hasUploadSession(videoId: String) = uploadDao.get(videoId)?.uploadId != null

    suspend fun deleteRemote(videoId: String) = withContext(Dispatchers.IO) {
        if (BuildConfig.LOCAL_ONLY) return@withContext Unit
        val response = api.deleteVideo(videoId)
        if (!response.isSuccessful && response.code() != 404) {
            throw HttpException(response)
        }
    }

    suspend fun forgetUpload(videoId: String) = withContext(Dispatchers.IO) {
        uploadDao.delete(videoId)
    }

    suspend fun cleanup(retentionDays: Int) = withContext(Dispatchers.IO) {
        // En la edición local el teléfono es la única copia: nunca se borra solo.
        if (retentionDays == 0 || BuildConfig.LOCAL_ONLY) return@withContext
        val before = Instant.now().minus(retentionDays.toLong(), ChronoUnit.DAYS).toString()
        videoDao.cleanupCandidates(before).forEach { video ->
            video.originalPath?.let(::File)?.delete()
            if (video.finalPath != video.originalPath) video.finalPath?.let(::File)?.delete()
            videoDao.upsert(video.copy(localPath = null, originalPath = null, finalPath = null))
        }
    }

    suspend fun noteRetry(videoId: String, error: String, permanent: Boolean) {
        val state = if (permanent) "FAILED" else "PENDING"
        videoDao.get(videoId)?.let {
            videoDao.upsert(it.copy(
                status = "PENDING_UPLOAD", uploadState = state,
                retryCount = it.retryCount + 1, lastError = error.take(180),
            ))
        }
        uploadDao.get(videoId)?.let { uploadDao.upsert(it.copy(state = state, lastError = error.take(180))) }
    }

    private suspend fun fail(video: LocalVideo, message: String): Boolean {
        videoDao.upsert(video.copy(processingState = "FAILED", status = "FAILED", lastError = message))
        return false
    }

    private suspend fun failUpload(video: LocalVideo, message: String): Boolean {
        videoDao.upsert(video.copy(uploadState = "FAILED", lastError = message))
        return false
    }

    private fun sha256(file: File): String = MessageDigest.getInstance("SHA-256").let { digest ->
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().toHex()
    }

    companion object {
        private val processingGate = Semaphore(1, true)
        internal val ACTIVE_UPLOAD_STATUSES = setOf("CREATED", "RECEIVING", "VERIFYING")
    }
}

class SyncCoordinator(private val context: Context, private val preferences: OperatorPreferences) {
    private val workManager = WorkManager.getInstance(context)

    fun enqueueProcessing(videoId: String) {
        val request = OneTimeWorkRequestBuilder<ProcessingWorker>()
            .setInputData(androidx.work.workDataOf(VIDEO_ID to videoId))
            .build()
        workManager.enqueueUniqueWork("process-$videoId", ExistingWorkPolicy.REPLACE, request)
    }

    fun enqueueEventSync(eventId: String) {
        val request = OneTimeWorkRequestBuilder<EventSyncWorker>()
            .setInputData(androidx.work.workDataOf(EVENT_ID to eventId))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork("event-sync-$eventId", ExistingWorkPolicy.KEEP, request)
    }
    suspend fun enqueueUpload(videoId: String) {
        val allowMobile = preferences.uploadOnMobileData.first()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                when {
                    BuildConfig.LOCAL_ONLY -> NetworkType.NOT_REQUIRED
                    allowMobile -> NetworkType.CONNECTED
                    else -> NetworkType.UNMETERED
                },
            )
            .build()
        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setInputData(androidx.work.workDataOf(VIDEO_ID to videoId))
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork("upload-$videoId", ExistingWorkPolicy.KEEP, request)
    }

    fun scheduleCleanup() {
        val request = PeriodicWorkRequestBuilder<CleanupWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        workManager.enqueueUniquePeriodicWork("safe-local-cleanup", androidx.work.ExistingPeriodicWorkPolicy.KEEP, request)
    }

    suspend fun cancel(videoId: String) = withContext(Dispatchers.IO) {
        workManager.cancelUniqueWork("process-$videoId").result.get()
        workManager.cancelUniqueWork("upload-$videoId").result.get()
    }

    companion object {
        const val VIDEO_ID = "video_id"
        const val EVENT_ID = "event_id"
    }
}

class EventSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(SyncCoordinator.EVENT_ID) ?: return Result.failure()
        val repository = (applicationContext as Cabina360Application).container.eventRepository
        return try {
            repository.syncPending(id)
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: HttpException) {
            if (!isPermanentEventSyncError(error.code())) return Result.retry()
            repository.noteSyncError(id, eventSyncMessage(error))
            Result.failure()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

private fun isPermanentEventSyncError(code: Int): Boolean = code == 405 || isPermanentUploadError(code)

private fun eventSyncMessage(error: HttpException): String = when (error.code()) {
    400 -> "El servidor rechazó el evento. Revisa la categoría o el cupo de tu plan."
    403 -> "El plan no permite publicar este evento. Verifica tu suscripción."
    404, 405 -> "La sincronización de eventos aún no está disponible en el servidor."
    else -> "El evento sigue guardado en el teléfono y requiere revisión para publicarse."
}

class ProcessingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(SyncCoordinator.VIDEO_ID) ?: return Result.failure()
        val container = (applicationContext as Cabina360Application).container
        return if (container.syncRepository.process(id)) {
            if (container.syncRepository.isUploadReleased(id)) container.syncCoordinator.enqueueUpload(id)
            Result.success()
        } else Result.failure()
    }
}

class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(SyncCoordinator.VIDEO_ID) ?: return Result.failure()
        val container = (applicationContext as Cabina360Application).container
        val repository = container.syncRepository
        return try {
            repository.eventIdForUpload(id)?.let { eventId ->
                try {
                    container.eventRepository.syncPending(eventId)
                } catch (error: HttpException) {
                    if (isPermanentEventSyncError(error.code())) {
                        container.eventRepository.noteSyncError(eventId, eventSyncMessage(error))
                    }
                    return Result.retry()
                }
            }
            if (repository.upload(id)) Result.success() else Result.failure()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val permanent = error is HttpException && isPermanentUploadError(error.code())
            repository.noteRetry(id, error.message ?: "Error temporal de sincronización", permanent)
            if (permanent) Result.failure()
            else Result.retry()
        }
    }
}

class CleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as Cabina360Application).container
        container.syncRepository.cleanup(container.preferences.localRetentionDays.first())
        return Result.success()
    }
}

private fun ByteArray.sha256() = MessageDigest.getInstance("SHA-256").digest(this).toHex()
private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

internal fun missingPartNumbers(totalBytes: Long, partSize: Int, received: Set<Int>): List<Int> {
    require(totalBytes > 0 && partSize > 0)
    val count = ((totalBytes + partSize - 1) / partSize).toInt()
    return (0 until count).filterNot(received::contains)
}

internal fun isPermanentUploadError(statusCode: Int): Boolean =
    statusCode in setOf(400, 403, 404, 409, 413, 422)

/** Estado de subida de una toma recién procesada que el operador todavía no acepta. */
const val UPLOAD_AWAITING_ACCEPTANCE = "AWAITING_APPROVAL"

/** Marca en la configuración del video que el efecto temporal ya se aplicó en el teléfono. */
internal fun markTemporalRendered(configJson: String): String = runCatching {
    val config = Json.parseToJsonElement(configJson).jsonObject
    JsonObject(config + ("temporal_rendered" to JsonPrimitive(true))).toString()
}.getOrDefault(configJson)

/** Marca un video como guardado en el teléfono (edición local): listo para reproducir, sin enlace ni red. */
internal fun LocalVideo.savedLocally(sizeBytes: Long, at: Instant): LocalVideo = copy(
    status = "READY",
    uploadState = "UPLOADED",
    uploadedAt = at.toString(),
    sizeBytes = sizeBytes,
    publicUrl = null,
    publicToken = null,
    lastError = null,
)
