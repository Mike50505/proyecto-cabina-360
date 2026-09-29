package com.cabina360.operator.data.presets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EventRecordingPresetTest {
    @Test fun `equal segments cover the complete timeline`() {
        val segments = equalSpeedSegments(listOf(1f, 0.5f, 2f, 1f))

        assertEquals(0f, segments.first().startRatio)
        assertEquals(1f, segments.last().endRatio)
        assertEquals(segments[0].endRatio, segments[1].startRatio)
    }

    @Test fun `final duration includes speed boomerang intro and outro`() {
        val preset = EventRecordingPreset.defaults("event").copy(
            name = "Principal",
            recordingDurationSeconds = 8,
            speedSegments = equalSpeedSegments(listOf(1f, 0.5f)),
            boomerangEnabled = true,
            coverImagePath = "/missing-intro",
            finalImagePath = "/missing-outro",
        )

        assertEquals(28_000L, preset.estimatedFinalDurationMs())
    }

    @Test fun `default named preset validates`() {
        val preset = EventRecordingPreset.defaults("event").copy(name = "Configuración principal")

        assertNull(preset.validationError())
    }

    @Test fun `custom segments are capped at eight`() {
        val segments = resizeSegments(equalSpeedSegments(listOf(1f)), 20)

        assertEquals(8, segments.size)
        assertTrue(segments.all { it.speed in EventRecordingPreset.ALLOWED_SPEEDS })
    }
}
