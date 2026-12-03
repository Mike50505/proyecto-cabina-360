package com.cabina360.operator.data.capture

import com.cabina360.operator.data.sync.UPLOAD_AWAITING_ACCEPTANCE
import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.StatFs
import androidx.room.withTransaction
import com.cabina360.operator.data.local.CabinaDatabase
import com.cabina360.operator.data.local.EventDao
import com.cabina360.operator.data.local.LocalEvent
import com.cabina360.operator.data.local.LocalVideo
import com.cabina360.operator.data.local.VideoDao
import com.cabina360.operator.data.local.ReservedTokenDao
import com.cabina360.operator.data.local.TrialCapture
import com.cabina360.operator.data.security.OfflineAccess
import com.cabina360.operator.data.sync.SyncCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.util.UUID
import com.cabina360.operator.data.video.OverlayTemplate
import com.cabina360.operator.data.video.DesignCatalog
import com.cabina360.operator.data.presets.EventRecordingPreset
import com.cabina360.operator.data.presets.RecordingPresetRepository
import kotlinx.serialization.encodeToString

@Serializable
data class CaptureSettings(
    val resolution: String = "1080p",
    val camera_id: String = "back-main",
    val bitrate_mode: String = "AUTOMATIC",
    val bitrate: Int? = null,
    val frame_rate: Int = 30,
    val duration_seconds: Int = 8,
    val capture_mode: String = "360",
    val countdown_seconds: Int = 3,
    val orientation: String = "PORTRAIT",
    val effect_mode: String = "NORMAL",
    val speed_factor: Float = 1.0f,
    val speed_effect: String = "normal",
    val speed_segments: List<com.cabina360.operator.data.presets.SpeedSegment> = emptyList(),
    val overlay_text: String = "",
    val overlay_x: Float = 0.0f,
    val overlay_y: Float = -0.82f,
    val overlay_scale: Float = 0.55f,
    val overlay_opacity: Float = 0.92f,
    val overlay_font: String = "SANS",
    val overlay_color: String = "#FFFFFF",
    val sticker: String = "NONE",
    val sticker_x: Float = 0.72f,
    val sticker_y: Float = 0.72f,
    val sticker_scale: Float = 0.35f,
    val frame_style: String = "NONE",
    val design: OverlayTemplate = OverlayTemplate(),
    val overlay_asset_id: String = "",
    val audio_asset_id: String = "",
    val audio_name: String = "",
    val audio_music_volume: Float = 0.7f,
    val audio_mic_volume: Float = 0.85f,
    val audio_start_seconds: Float = 0f,
    val audio_end_seconds: Float = 0f,
    val audio_fade_in_seconds: Float = 0.5f,
    val audio_fade_out_seconds: Float = 0.8f,
    val cover_asset_id: String = "",
    val final_asset_id: String = "",
    val boomerang_enabled: Boolean = false,
    val motion_sensor_enabled: Boolean = false,
)

data class PendingCapture(val id: String, val file: File)

class CaptureRepository(
    context: Context,
    private val eventDao: EventDao,
    private val videoDao: VideoDao,
    private val tokenDao: ReservedTokenDao,
    private val syncCoordinator: SyncCoordinator,
    private val presetRepository: RecordingPresetRepository,
    private val database: CabinaDatabase,
    private val offlineAccess: OfflineAccess,
    private val designCatalog: DesignCatalog,
) {
    private val root = File(context.filesDir, "events")
    private val json = Json { ignoreUnknownKeys = true }

    fun observeEvent(eventId: String): Flow<LocalEvent?> = eventDao.observeById(eventId)
    fun observeVideos(eventId: String): Flow<List<LocalVideo>> = videoDao.observeForEvent(eventId)
    fun observeVideo(videoId: String): Flow<LocalVideo?> = videoDao.observeById(videoId)

    private val activePresets = mutableMapOf<String, EventRecordingPreset>()

    suspend fun settings(eventId: String, presetId: String? = null): CaptureSettings = withContext(Dispatchers.IO) {
        val preset = presetId?.let { presetRepository.get(it) }?.takeIf { it.eventId == eventId }
        if (preset != null) {
            activePresets[eventId] = preset
            return@withContext preset.toCaptureSettings()
        }
        activePresets.remove(eventId)
        eventDao.getById(eventId)?.settingsJson?.let {
            runCatching { json.decodeFromString<CaptureSettings>(it) }.getOrNull()
        } ?: CaptureSettings()
    }

    suspend fun prepare(eventId: String): PendingCapture = withContext(Dispatchers.IO) {
        check(availableBytes() >= MIN_FREE_BYTES) { "No hay suficiente espacio libre para grabar." }
        val event = requireNotNull(eventDao.getById(eventId)) { "El evento no está guardado en este teléfono." }
        check(event.status == "ACTIVE") { "Solo se puede grabar en un evento activo." }
        val presetSettings = activePresets[eventId]?.toCaptureSettings()
        val configuration = presetSettings ?: settings(eventId)
        try {
            designCatalog.ensureTemplate(configuration.design)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            throw IllegalStateException("Abre el diseño con conexión para descargar sus recursos antes de grabar.", error)
        }
        val permission = offlineAccess.authorizeCapture()
        val id = UUID.randomUUID().toString()
        val directory = videoDirectory(eventId, id)
        val staging = File(directory, "$id.recording.mp4")
        database.withTransaction {
            val slot = permission?.slots?.let { candidates ->
                candidates.firstOrNull { database.trialCaptureDao().reserve(TrialCapture(it, id)) != -1L }
                    ?: error("Ya utilizaste los 3 videos de prueba.")
            }
            check(directory.isDirectory || directory.mkdirs()) { "No se pudo preparar el espacio para grabar." }
            val token = tokenDao.claim(eventId, id)
            videoDao.upsert(
                LocalVideo(
                    id = id,
                    eventId = eventId,
                    localPath = staging.absolutePath,
                    status = "RECORDING",
                    publicUrl = token?.publicUrl,
                    publicToken = token?.publicToken,
                    captureState = "RECORDING",
                    createdAt = (permission?.startedAt ?: Instant.now()).toString(),
                    processingConfigJson = presetSettings?.let(json::encodeToString) ?: event.settingsJson,
                    captureGrant = permission?.signedGrant,
                    operatorId = permission?.operatorId,
                    trialSlotId = slot,
                ),
            )
        }
        PendingCapture(id, staging)
    }

    suspend fun complete(eventId: String, capture: PendingCapture, durationMs: Long): LocalVideo = withContext(Dispatchers.IO) {
        require(capture.file.isFile && capture.file.length() > 0) { "CameraX no produjo un archivo válido." }
        val pendingVideo = videoDao.get(capture.id)
        videoDao.upsert(
            (pendingVideo ?: record(eventId, capture, "SAVING", durationMs)).copy(
                status = "SAVING",
                captureState = "SAVING",
                durationMs = durationMs,
            ),
        )
        val destination = File(capture.file.parentFile, "${capture.id}_original.mp4")
        AtomicCaptureFile.finalize(capture.file, destination)
        val video = (pendingVideo ?: record(eventId, capture, "SAVING", durationMs)).copy(
            localPath = destination.absolutePath,
            originalPath = destination.absolutePath,
            finalPath = null,
            status = "SAVED",
            publicUrl = pendingVideo?.publicUrl,
            publicToken = pendingVideo?.publicToken,
            captureState = "SAVED",
            processingState = "AWAITING_APPROVAL",
            uploadState = "AWAITING_APPROVAL",
            durationMs = durationMs,
            sizeBytes = destination.length(),
            processingConfigJson = pendingVideo?.processingConfigJson?.takeUnless { it == "{}" }
                ?: eventDao.getById(eventId)?.settingsJson
                ?: "{}",
        )
        saveCompletedCapture(video)
        video
    }

    private suspend fun saveCompletedCapture(video: LocalVideo) = database.withTransaction {
        videoDao.upsert(video)
        database.trialCaptureDao().markSaved(video.id)
    }

    /**
     * Recién grabada: se aplican efectos y música en el teléfono, pero no se sube hasta que el
     * operador acepte el resultado final (así una toma repetida nunca sale del teléfono).
     */
    suspend fun startProcessing(videoId: String): LocalVideo = withContext(Dispatchers.IO) {
        val video = requireNotNull(videoDao.get(videoId)) { "La captura ya no está disponible." }
        require(video.processingState == "AWAITING_APPROVAL") { "La captura ya se está procesando." }
        val processing = video.copy(
            status = "SAVED",
            processingState = "PENDING",
            uploadState = UPLOAD_AWAITING_ACCEPTANCE,
            lastError = null,
        )
        videoDao.upsert(processing)
        syncCoordinator.enqueueProcessing(videoId)
        processing
    }

    /**
     * Acepta una toma. Si aún no se procesaba (versiones anteriores), se procesa y se sube; si ya
     * tiene su resultado final esperando, se libera la subida (o se subirá al terminar de procesar).
     */
    suspend fun approve(videoId: String): LocalVideo = withContext(Dispatchers.IO) {
        val video = requireNotNull(videoDao.get(videoId)) { "La captura ya no está disponible." }
        when {
            video.processingState == "AWAITING_APPROVAL" -> {
                val approved = video.copy(status = "SAVED", processingState = "PENDING", uploadState = "PENDING", lastError = null)
                videoDao.upsert(approved)
                syncCoordinator.enqueueProcessing(videoId)
                approved
            }
            video.uploadState == UPLOAD_AWAITING_ACCEPTANCE -> {
                val completed = video.processingState == "COMPLETED"
                val released = video.copy(status = if (completed) "PENDING_UPLOAD" else video.status, uploadState = "PENDING", lastError = null)
                videoDao.upsert(released)
                if (completed) syncCoordinator.enqueueUpload(videoId)
                released
            }
            else -> error("La captura ya fue aceptada.")
        }
    }

    suspend fun discard(videoId: String, releaseToken: Boolean = true) = withContext(Dispatchers.IO) {
        val video = videoDao.get(videoId) ?: return@withContext
        val directory = listOfNotNull(video.localPath, video.originalPath, video.finalPath)
            .map(::File)
            .firstOrNull()
            ?.parentFile
        val rootPath = root.canonicalFile.toPath()
        if (directory != null && directory.canonicalFile.toPath().startsWith(rootPath)) {
            directory.deleteRecursively()
        }
        if (releaseToken) tokenDao.release(videoId)
        database.withTransaction {
            videoDao.delete(videoId)
            database.trialCaptureDao().releaseIncomplete(videoId)
        }
    }

    /** Tras eliminar un evento: borra sus videos del teléfono (base y archivos). */
    suspend fun forgetEvent(eventId: String) = withContext(Dispatchers.IO) {
        videoDao.deleteForEvent(eventId)
        val directory = File(root, eventId).canonicalFile
        val rootDirectory = root.canonicalFile
        if (directory != rootDirectory && directory.toPath().startsWith(rootDirectory.toPath())) {
            directory.deleteRecursively()
        }
    }

    suspend fun retryDelivery(videoId: String) = withContext(Dispatchers.IO) {
        val video = requireNotNull(videoDao.get(videoId)) { "El video ya no está disponible." }
        when {
            video.processingState == "FAILED" -> {
                // Si todavía no se había aceptado, sigue esperando la aceptación tras reprocesar.
                val upload = if (video.uploadState == UPLOAD_AWAITING_ACCEPTANCE) UPLOAD_AWAITING_ACCEPTANCE else "PENDING"
                videoDao.upsert(video.copy(status = "SAVED", processingState = "PENDING", uploadState = upload, lastError = null))
                syncCoordinator.enqueueProcessing(videoId)
            }
            video.uploadState == "FAILED" && video.processingState == "COMPLETED" -> {
                videoDao.upsert(video.copy(status = "PENDING_UPLOAD", uploadState = "PENDING", lastError = null))
                syncCoordinator.enqueueUpload(videoId)
            }
            else -> error("Este video no necesita reintento.")
        }
    }

    suspend fun fail(eventId: String, capture: PendingCapture, message: String) = withContext(Dispatchers.IO) {
        val existing = videoDao.get(capture.id)
        database.withTransaction {
            videoDao.upsert(
                (existing ?: record(eventId, capture, "FAILED", 0)).copy(
                    status = "FAILED",
                    captureState = "FAILED",
                    lastError = message.take(180),
                ),
            )
            database.trialCaptureDao().releaseIncomplete(capture.id)
            tokenDao.release(capture.id)
        }
    }

    suspend fun reconcile() = withContext(Dispatchers.IO) {
        videoDao.interruptedCaptures().forEach { video ->
            val staging = video.localPath?.let(::File)
            if (staging != null && canRecover(staging)) {
                runCatching { complete(video.eventId, PendingCapture(video.id, staging), video.durationMs) }
                    .onFailure { fail(video.eventId, PendingCapture(video.id, staging), "No se pudo recuperar la captura.") }
            } else {
                val original = staging?.parentFile?.resolve("${video.id}_original.mp4")
                if (original?.isFile == true && original.length() > 0) {
                    saveCompletedCapture(
                        video.copy(
                            localPath = original.absolutePath,
                            originalPath = original.absolutePath,
                            status = "SAVED",
                            captureState = "SAVED",
                            processingState = "AWAITING_APPROVAL",
                            uploadState = "AWAITING_APPROVAL",
                            sizeBytes = original.length(),
                        ),
                    )
                } else {
                    val missing = staging ?: File(videoDirectory(video.eventId, video.id), "${video.id}.recording.mp4")
                    fail(
                        video.eventId, PendingCapture(video.id, missing),
                        "La captura interrumpida no contiene un archivo recuperable.",
                    )
                }
            }
        }
    }

    private fun canRecover(file: File): Boolean {
        if (!file.isFile || file.length() == 0L) return false
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes" &&
                (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) > 0
        } catch (_: RuntimeException) {
            false
        } finally {
            retriever.release()
        }
    }

    fun availableBytes(): Long {
        root.mkdirs()
        return StatFs(root.absolutePath).availableBytes
    }

    private fun record(eventId: String, capture: PendingCapture, state: String, durationMs: Long) = LocalVideo(
        id = capture.id,
        eventId = eventId,
        localPath = capture.file.absolutePath,
        status = state,
        publicUrl = null,
        captureState = state,
        durationMs = durationMs,
        sizeBytes = capture.file.takeIf(File::exists)?.length() ?: 0,
        createdAt = Instant.now().toString(),
    )

    private fun videoDirectory(eventId: String, videoId: String) = File(root, "$eventId/videos/$videoId")

    companion object { const val MIN_FREE_BYTES = 250L * 1024 * 1024 }
}

private fun EventRecordingPreset.toCaptureSettings() = CaptureSettings(
    duration_seconds = recordingDurationSeconds,
    capture_mode = captureMode,
    effect_mode = if (boomerangEnabled) "BOOMERANG" else "NORMAL",
    speed_effect = speedEffect,
    speed_segments = speedSegments,
    design = overlayTemplate,
    overlay_asset_id = overlayId.orEmpty(),
    audio_asset_id = musicAssetId.orEmpty(),
    audio_name = musicName.orEmpty(),
    audio_start_seconds = (musicStartMs ?: 0L) / 1_000f,
    audio_end_seconds = (musicEndMs ?: 0L) / 1_000f,
    cover_asset_id = coverImageId.orEmpty(),
    final_asset_id = finalImageId.orEmpty(),
    boomerang_enabled = boomerangEnabled,
    motion_sensor_enabled = motionSensorEnabled,
)

object AtomicCaptureFile {
    fun finalize(source: File, destination: File) {
        destination.parentFile?.mkdirs()
        FileOutputStream(source, true).use { it.fd.sync() }
        runCatching {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        }.getOrElse {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        check(destination.isFile && destination.length() > 0) { "No se pudo confirmar el archivo grabado." }
    }
}
