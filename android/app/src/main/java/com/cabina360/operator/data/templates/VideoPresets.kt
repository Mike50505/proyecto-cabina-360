package com.cabina360.operator.data.templates

import com.cabina360.operator.ui.EventSetupDraft

data class VideoPreset(
    val id: String,
    val titleEs: String,
    val titleEn: String,
    val descriptionEs: String,
    val descriptionEn: String,
    val durationSeconds: Int,
    val effectMode: String,
    val countdownSeconds: Int,
    val bitrateMbps: Int,
) {
    fun applyTo(draft: EventSetupDraft): EventSetupDraft = draft.copy(
        durationSeconds = durationSeconds,
        effectMode = effectMode,
        countdownSeconds = countdownSeconds,
        bitrateMbps = bitrateMbps,
    )
}

val builtInVideoPresets = listOf(
    VideoPreset(
        id = "360-composite",
        titleEs = "360 compuesto",
        titleEn = "360 composite",
        descriptionEs = "Normal, lenta y reversa completa.",
        descriptionEn = "Normal, slow motion and full reverse.",
        durationSeconds = 9,
        effectMode = "NORMAL_SLOW_REVERSE",
        countdownSeconds = 3,
        bitrateMbps = 12,
    ),
    VideoPreset(
        id = "slow-motion",
        titleEs = "Cámara lenta",
        titleEn = "Slow motion",
        descriptionEs = "Movimiento suave a 0.5x.",
        descriptionEn = "Smooth movement at 0.5x.",
        durationSeconds = 8,
        effectMode = "SLOW_MOTION",
        countdownSeconds = 2,
        bitrateMbps = 14,
    ),
    VideoPreset(
        id = "party-boomerang",
        titleEs = "Fiesta boomerang",
        titleEn = "Party boomerang",
        descriptionEs = "Avanza y regresa con ritmo.",
        descriptionEn = "Plays forward and back with rhythm.",
        durationSeconds = 6,
        effectMode = "BOOMERANG",
        countdownSeconds = 2,
        bitrateMbps = 12,
    ),
)
