package com.cabina360.operator.data.video

import com.cabina360.operator.data.presets.EventRecordingPreset
import java.io.File

/**
 * Stable boundary for the complete RAW -> speed -> boomerang -> overlay ->
 * intro/outro -> audio -> encode pipeline. Current processing consumes speed,
 * boomerang, overlay and audio; still-image composition is represented in the
 * preset and can be added here without leaking multimedia details into UI.
 */
interface VideoCompositionService {
    suspend fun compose(input: File, output: File, preset: EventRecordingPreset)
}
