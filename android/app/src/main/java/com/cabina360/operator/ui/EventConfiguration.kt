package com.cabina360.operator.ui

import com.cabina360.operator.data.presets.EventRecordingPreset
import com.cabina360.operator.data.presets.SpeedSegment
import com.cabina360.operator.data.presets.equalSpeedSegments
import com.cabina360.operator.data.remote.EventSettingsDto
import com.cabina360.operator.data.video.QualityPreset
import com.cabina360.operator.data.video.VideoQuality
import com.cabina360.operator.data.video.OverlayElement
import com.cabina360.operator.data.video.OverlayTemplate

/**
 * Configuración única de un evento. La usan "Nuevo evento" y "Editar evento", y se guarda
 * completa en `Event.settings` del servidor: ya no hay una segunda configuración local que
 * pise a la primera al grabar.
 *
 * `base` conserva los valores que esta pantalla no edita (texto y sticker heredados, posición
 * del logo, imagen final, orientación…), para que guardar nunca borre algo existente.
 */
data class EventSetupDraft(
    val name: String = "",
    val typeId: String = "",
    val captureMode: String = CAPTURE_VIDEO,
    val durationSeconds: Int = 8,
    val countdownSeconds: Int = 3,
    val motionSensorEnabled: Boolean = false,
    val effectMode: String = "NORMAL_SLOW_REVERSE",
    val speedSegments: List<SpeedSegment> = emptyList(),
    val cameraId: String = "back-main",
    val resolution: String = "1080p",
    val frameRate: Int = 30,
    val quality: String = QualityPreset.HIGH.id,
    val design: OverlayTemplate = OverlayTemplate(),
    val logoAssetId: String = "",
    val coverAssetId: String = "",
    val audioAssetId: String = "",
    val audioName: String = "",
    val audioMusicVolume: Float = 0.7f,
    val audioMicVolume: Float = 0.85f,
    val audioStartSeconds: Float = 0f,
    val audioEndSeconds: Float = 0f,
    val audioFadeInSeconds: Float = 0.5f,
    val audioFadeOutSeconds: Float = 0.8f,
    val base: EventSettingsDto = EventSettingsDto(),
) {
    /** La velocidad por tramos se aplica en el teléfono antes del efecto del servidor. */
    val supportsSpeedSegments: Boolean get() = effectMode in SPEED_SEGMENT_EFFECTS
    val customSpeedActive: Boolean get() = supportsSpeedSegments && speedSegments.any { it.speed != 1f }

    val qualityPreset: QualityPreset get() = QualityPreset.fromId(quality)

    /** Bitrate del video que se entrega (el de grabación es mayor y se calcula en la cámara). */
    val deliveryBitrate: Int get() = VideoQuality.deliveryBitrate(resolution, frameRate, qualityPreset)

    fun settings(): EventSettingsDto {
        val segments = if (customSpeedActive) speedSegments else emptyList()
        return base.copy(
            captureMode = captureMode,
            resolution = resolution,
            cameraId = cameraId,
            bitrateMode = qualityPreset.id,
            bitrate = deliveryBitrate,
            frameRate = frameRate,
            durationSeconds = durationSeconds,
            countdownSeconds = countdownSeconds,
            effectMode = effectMode,
            speedFactor = if (effectMode == "SLOW_MOTION") 0.5f else 1f,
            speedEffect = if (segments.isEmpty()) EventRecordingPreset.SPEED_NORMAL else EventRecordingPreset.SPEED_CUSTOM,
            speedSegments = segments,
            boomerangEnabled = effectMode == "BOOMERANG",
            motionSensorEnabled = motionSensorEnabled && captureMode == CAPTURE_VIDEO,
            design = design,
            overlayAssetId = logoAssetId,
            coverAssetId = coverAssetId,
            audioAssetId = audioAssetId,
            audioName = audioName.take(100),
            audioMusicVolume = audioMusicVolume,
            audioMicVolume = audioMicVolume,
            audioStartSeconds = audioStartSeconds,
            audioEndSeconds = audioEndSeconds,
            audioFadeInSeconds = audioFadeInSeconds,
            audioFadeOutSeconds = audioFadeOutSeconds,
        )
    }

    /** Duración aproximada del video final (para recortar la música a la medida). */
    fun estimatedFinalDurationMs(): Long {
        val sourceMs = durationSeconds * 1_000.0
        val speedMs = if (customSpeedActive) {
            speedSegments.sumOf { (sourceMs * (it.endRatio - it.startRatio)) / it.speed }
        } else {
            sourceMs
        }
        return when (effectMode) {
            "SLOW_MOTION" -> sourceMs * 2
            "BOOMERANG" -> speedMs * 2
            // Mitad normal + mitad al doble de duración (1.5x) y después todo en reversa.
            "NORMAL_SLOW_REVERSE" -> sourceMs * 3
            else -> speedMs
        }.toLong()
    }

    /** Aplica una plantilla sin tocar lo que identifica a este evento (nombre, categoría, portada, logo). */
    fun applyTemplate(settings: EventSettingsDto): EventSetupDraft = settings.toDraft(base).copy(
        name = name,
        typeId = typeId,
        coverAssetId = coverAssetId,
        logoAssetId = logoAssetId,
    )

    companion object {
        const val CAPTURE_VIDEO = "360"
        const val CAPTURE_PHOTO = "photo"
        const val MIN_DURATION = 3
        const val MAX_DURATION = 30
        val SPEED_SEGMENT_EFFECTS = setOf("NORMAL", "REVERSE", "BOOMERANG")
    }
}

/** Lee lo guardado en el servidor (venga del flujo nuevo, del de creación o del de edición antiguos). */
internal fun EventSettingsDto.toDraft(previousBase: EventSettingsDto? = null): EventSetupDraft {
    // El editor antiguo guardaba "boomerang" como interruptor aparte con effect_mode NORMAL.
    val effect = when {
        effectMode == "NORMAL" && boomerangEnabled -> "BOOMERANG"
        effectMode in setOf("NORMAL", "SLOW_MOTION", "REVERSE", "BOOMERANG", "NORMAL_SLOW_REVERSE") -> effectMode
        else -> "NORMAL"
    }
    val segments = speedSegments.takeIf { list -> list.any { it.speed != 1f } }.orEmpty()
    return EventSetupDraft(
        captureMode = if (captureMode == EventSetupDraft.CAPTURE_PHOTO) EventSetupDraft.CAPTURE_PHOTO else EventSetupDraft.CAPTURE_VIDEO,
        durationSeconds = durationSeconds.coerceIn(EventSetupDraft.MIN_DURATION, EventSetupDraft.MAX_DURATION),
        countdownSeconds = countdownSeconds.coerceIn(0, 5),
        motionSensorEnabled = motionSensorEnabled,
        effectMode = effect,
        speedSegments = segments,
        cameraId = cameraId.takeIf { it in setOf("back-main", "back-wide", "front") } ?: "back-main",
        resolution = resolution.takeIf { it in setOf("720p", "1080p", "4K") } ?: "1080p",
        frameRate = if (frameRate >= 60) 60 else 30,
        // Los eventos anteriores guardaban Mbps manuales ("ADVANCED"): pasan a calidad Alta.
        quality = QualityPreset.fromId(bitrateMode).id,
        design = if (design.elements.isNotEmpty() || design.frameAsset != "NONE") design else legacyDesign(),
        logoAssetId = overlayAssetId,
        coverAssetId = coverAssetId,
        audioAssetId = audioAssetId,
        audioName = audioName,
        audioMusicVolume = audioMusicVolume.coerceIn(0f, 1f),
        audioMicVolume = audioMicVolume.coerceIn(0f, 1f),
        audioStartSeconds = audioStartSeconds.coerceAtLeast(0f),
        audioEndSeconds = audioEndSeconds.coerceAtLeast(0f),
        audioFadeInSeconds = audioFadeInSeconds.coerceIn(0f, 5f),
        audioFadeOutSeconds = audioFadeOutSeconds.coerceIn(0f, 5f),
        base = previousBase ?: this,
    )
}

/** Convierte una "configuración guardada" del editor antiguo para no perderla. */
internal fun EventRecordingPreset.toEventSettings(base: EventSettingsDto): EventSettingsDto = base.copy(
    captureMode = captureMode,
    durationSeconds = recordingDurationSeconds,
    effectMode = if (boomerangEnabled) "BOOMERANG" else base.effectMode.takeIf { it != "BOOMERANG" } ?: "NORMAL",
    speedEffect = speedEffect,
    speedSegments = speedSegments.takeIf { list -> list.any { it.speed != 1f } }.orEmpty(),
    design = overlayTemplate,
    overlayAssetId = overlayId?.takeIf { it.matches(Regex("^[a-f0-9]{64}$")) }.orEmpty(),
    audioAssetId = musicAssetId.orEmpty(),
    audioName = musicName.orEmpty(),
    audioStartSeconds = (musicStartMs ?: 0L) / 1_000f,
    audioEndSeconds = (musicEndMs ?: 0L) / 1_000f,
    boomerangEnabled = boomerangEnabled,
    motionSensorEnabled = motionSensorEnabled,
)

internal fun defaultSpeedSegments(): List<SpeedSegment> = equalSpeedSegments(listOf(1f, 0.5f, 1f))

private fun EventSettingsDto.legacyDesign(): OverlayTemplate {
    val elements = buildList {
        if (overlayText.isNotBlank()) add(
            OverlayElement(
                id = "legacy_text",
                type = "TEXT",
                content = overlayText,
                font = overlayFont,
                fontSize = 64f,
                color = overlayColor,
                x = (overlayX + 1f) / 2f,
                y = (1f - overlayY) / 2f,
                scale = overlayScale.coerceIn(0.2f, 4f),
                zIndex = 1,
            ),
        )
        if (sticker != "NONE") add(
            OverlayElement(
                id = "legacy_sticker",
                type = "STICKER",
                asset = when (sticker) {
                    "HEARTS" -> "sticker_fiesta_10.webp"
                    "STARS" -> "sticker_fiesta_06.webp"
                    "RINGS" -> "sticker_fiesta_01.webp"
                    else -> "sticker_fiesta_08.webp"
                },
                fontSize = 280f,
                x = (stickerX + 1f) / 2f,
                y = (1f - stickerY) / 2f,
                scale = stickerScale.coerceIn(0.2f, 4f),
                zIndex = 2,
            ),
        )
    }
    val importedFrame = when (frameStyle) {
        "CLASSIC_WHITE" -> "frame_boda_01.webp"
        "GOLD" -> "frame_boda_02.webp"
        "NEON" -> "frame_xv_02.webp"
        else -> "NONE"
    }
    return OverlayTemplate(frameAsset = importedFrame, elements = elements)
}
