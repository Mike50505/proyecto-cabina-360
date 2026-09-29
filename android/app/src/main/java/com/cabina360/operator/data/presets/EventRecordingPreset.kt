package com.cabina360.operator.data.presets

import com.cabina360.operator.data.video.OverlayTemplate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File
import java.time.Instant
import java.util.UUID

@Serializable
data class SpeedSegment(
    val order: Int,
    val speed: Float,
    @SerialName("start_ratio") val startRatio: Float,
    @SerialName("end_ratio") val endRatio: Float,
)

@Serializable
data class EventRecordingPreset(
    val id: String = UUID.randomUUID().toString(),
    val eventId: String,
    val name: String = "",
    val captureMode: String = CAPTURE_360,
    val speedEffect: String = SPEED_NORMAL,
    val speedSegments: List<SpeedSegment> = equalSpeedSegments(listOf(1f)),
    val overlayId: String? = null,
    val overlayPath: String? = null,
    val overlayTemplate: OverlayTemplate = OverlayTemplate(),
    val musicAssetId: String? = null,
    val musicPath: String? = null,
    val musicName: String? = null,
    val musicStartMs: Long? = null,
    val musicEndMs: Long? = null,
    val coverImageId: String? = null,
    val coverImagePath: String? = null,
    val finalImageId: String? = null,
    val finalImagePath: String? = null,
    val recordingDurationSeconds: Int = DEFAULT_DURATION_SECONDS,
    val boomerangEnabled: Boolean = false,
    val motionSensorEnabled: Boolean = false,
    val createdAt: String = Instant.now().toString(),
    val updatedAt: String = Instant.now().toString(),
) {
    fun validationError(): String? = when {
        name.isBlank() -> "Escribe un nombre para la configuración."
        captureMode !in setOf(CAPTURE_360, CAPTURE_PHOTO) -> "El modo de captura no es válido."
        recordingDurationSeconds !in MIN_DURATION_SECONDS..MAX_DURATION_SECONDS ->
            "La duración debe estar entre $MIN_DURATION_SECONDS y $MAX_DURATION_SECONDS segundos."
        speedSegments.isEmpty() -> "Agrega al menos un segmento de velocidad."
        speedSegments.size > MAX_SPEED_SEGMENTS -> "Solo se admiten $MAX_SPEED_SEGMENTS segmentos."
        speedSegments.any { it.speed !in ALLOWED_SPEEDS } -> "Hay una velocidad no admitida."
        !segmentsCoverTimeline(speedSegments) -> "Los segmentos deben cubrir todo el video sin espacios."
        musicAssetId != null && musicPath == null -> "El archivo de música ya no está disponible."
        musicPath != null && !File(musicPath).isFile -> "El archivo de música ya no está disponible."
        musicPath != null && (musicStartMs == null || musicEndMs == null || musicEndMs <= musicStartMs) ->
            "Selecciona un fragmento de música válido."
        musicPath != null && musicEndMs!! - musicStartMs!! < estimatedFinalDurationMs() ->
            "El fragmento musical debe cubrir la duración completa del resultado."
        overlayId?.length == 64 && overlayPath == null -> "El archivo del overlay ya no está disponible."
        overlayPath != null && !File(overlayPath).isFile -> "El archivo del overlay ya no está disponible."
        coverImageId != null && coverImagePath == null -> "La imagen de portada ya no está disponible."
        coverImagePath != null && !File(coverImagePath).isFile -> "La imagen de portada ya no está disponible."
        finalImageId != null && finalImagePath == null -> "La imagen final ya no está disponible."
        finalImagePath != null && !File(finalImagePath).isFile -> "La imagen final ya no está disponible."
        else -> null
    }

    fun estimatedFinalDurationMs(): Long {
        val sourceMs = recordingDurationSeconds * 1_000.0
        val speedDuration = speedSegments.sumOf { segment ->
            sourceMs * (segment.endRatio - segment.startRatio) / segment.speed
        }
        val motionDuration = if (boomerangEnabled) speedDuration * 2.0 else speedDuration
        val introOutro = listOfNotNull(coverImagePath, finalImagePath).size * STILL_IMAGE_DURATION_MS
        return motionDuration.toLong() + introOutro
    }

    fun displaySpeed(): String = if (speedEffect == SPEED_NORMAL) "Normal (1.0x)"
    else if (speedEffect == SPEED_CUSTOM) "Personalizado"
    else speedSegments.joinToString(" - ") { "${formatSpeed(it.speed)}x" }

    companion object {
        const val CAPTURE_360 = "360"
        const val CAPTURE_PHOTO = "photo"
        const val SPEED_NORMAL = "normal"
        const val SPEED_CUSTOM = "custom"
        const val DEFAULT_DURATION_SECONDS = 8
        const val MIN_DURATION_SECONDS = 3
        const val MAX_DURATION_SECONDS = 30
        const val MAX_SPEED_SEGMENTS = 8
        const val STILL_IMAGE_DURATION_MS = 2_000L
        val ALLOWED_SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

        fun defaults(eventId: String) = EventRecordingPreset(eventId = eventId)
    }
}

data class SpeedEffectOption(val id: String, val label: String, val speeds: List<Float>?)

val speedEffectOptions = listOf(
    SpeedEffectOption("normal", "Normal (1.0x)", listOf(1f)),
    SpeedEffectOption("preset_1", "1.0x - 0.5x - 1.0x", listOf(1f, 0.5f, 1f)),
    SpeedEffectOption("preset_2", "0.5x - 2.0x - 0.5x", listOf(0.5f, 2f, 0.5f)),
    SpeedEffectOption("preset_3", "2.0x - 0.5x - 2.0x", listOf(2f, 0.5f, 2f)),
    SpeedEffectOption("preset_4", "1.0x - 0.25x - 1.0x", listOf(1f, 0.25f, 1f)),
    SpeedEffectOption("preset_5", "0.25x - 1.0x - 0.25x", listOf(0.25f, 1f, 0.25f)),
    SpeedEffectOption("preset_6", "0.25x - 2.0x - 0.25x", listOf(0.25f, 2f, 0.25f)),
    SpeedEffectOption("preset_7", "0.5x - 1.5x - 0.5x", listOf(0.5f, 1.5f, 0.5f)),
    SpeedEffectOption(EventRecordingPreset.SPEED_CUSTOM, "Personalizado", null),
)

fun equalSpeedSegments(speeds: List<Float>): List<SpeedSegment> {
    val safe = speeds.ifEmpty { listOf(1f) }.take(EventRecordingPreset.MAX_SPEED_SEGMENTS)
    return safe.mapIndexed { index, speed ->
        SpeedSegment(
            order = index,
            speed = speed,
            startRatio = index.toFloat() / safe.size,
            endRatio = (index + 1).toFloat() / safe.size,
        )
    }
}

fun resizeSegments(segments: List<SpeedSegment>, count: Int): List<SpeedSegment> {
    val target = count.coerceIn(1, EventRecordingPreset.MAX_SPEED_SEGMENTS)
    val speeds = List(target) { index -> segments.getOrNull(index)?.speed ?: 1f }
    return equalSpeedSegments(speeds)
}

fun updateSegmentSpeed(segments: List<SpeedSegment>, index: Int, speed: Float): List<SpeedSegment> =
    equalSpeedSegments(segments.mapIndexed { position, segment -> if (position == index) speed else segment.speed })

private fun segmentsCoverTimeline(segments: List<SpeedSegment>): Boolean {
    val ordered = segments.sortedBy(SpeedSegment::order)
    if (ordered.firstOrNull()?.startRatio != 0f || ordered.lastOrNull()?.endRatio != 1f) return false
    return ordered.zipWithNext().all { (left, right) ->
        kotlin.math.abs(left.endRatio - right.startRatio) < 0.0001f
    } && ordered.all { it.startRatio >= 0f && it.endRatio <= 1f && it.startRatio < it.endRatio }
}

private fun formatSpeed(value: Float): String = if (value % 1f == 0f) "%.1f".format(value) else "%s".format(value)
