package com.cabina360.operator.ui

import com.cabina360.operator.data.presets.EventRecordingPreset
import com.cabina360.operator.data.presets.equalSpeedSegments
import com.cabina360.operator.data.remote.EventSettingsDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventConfigurationTest {
    @Test
    fun `editing an event keeps the effect chosen when it was created`() {
        // Antes: el editor guardaba effect_mode NORMAL/BOOMERANG y se perdía "Ritmo 360".
        for (effect in listOf("NORMAL_SLOW_REVERSE", "REVERSE", "SLOW_MOTION", "BOOMERANG", "NORMAL")) {
            val created = EventSetupDraft(name = "Boda", typeId = "t", effectMode = effect).settings()
            val reopened = created.toDraft()
            assertEquals(effect, reopened.effectMode)
            assertEquals(effect, reopened.settings().effectMode)
        }
    }

    @Test
    fun `saving never drops settings the screen does not edit`() {
        val stored = EventSettingsDto(
            orientation = "LANDSCAPE",
            finalAssetId = "f".repeat(64),
            overlayImageX = -0.4f,
            overlayText = "Ana & Carlos",
        )
        val saved = stored.toDraft().copy(durationSeconds = 12).settings()
        assertEquals("LANDSCAPE", saved.orientation)
        assertEquals("f".repeat(64), saved.finalAssetId)
        assertEquals(-0.4f, saved.overlayImageX)
        assertEquals("Ana & Carlos", saved.overlayText)
        assertEquals(12, saved.durationSeconds)
    }

    @Test
    fun `durations up to thirty seconds survive a round trip`() {
        // Antes el asistente recortaba a 15 s lo que el editor había puesto en 20 s.
        assertEquals(20, EventSettingsDto(durationSeconds = 20).toDraft().settings().durationSeconds)
        assertEquals(30, EventSettingsDto(durationSeconds = 99).toDraft().durationSeconds)
        assertEquals(3, EventSettingsDto(durationSeconds = 1).toDraft().durationSeconds)
    }

    @Test
    fun `legacy boomerang switch is read as the boomerang effect`() {
        val legacy = EventSettingsDto(effectMode = "NORMAL", boomerangEnabled = true)
        assertEquals("BOOMERANG", legacy.toDraft().effectMode)
        assertTrue(legacy.toDraft().settings().boomerangEnabled)
    }

    @Test
    fun `speed ramps only apply to effects rendered on the phone first`() {
        val ramps = equalSpeedSegments(listOf(1f, 0.5f, 1f))
        val reverse = EventSetupDraft(effectMode = "REVERSE", speedSegments = ramps).settings()
        assertEquals(ramps, reverse.speedSegments)
        assertEquals(EventRecordingPreset.SPEED_CUSTOM, reverse.speedEffect)

        val ritmo = EventSetupDraft(effectMode = "NORMAL_SLOW_REVERSE", speedSegments = ramps).settings()
        assertTrue(ritmo.speedSegments.isEmpty())
        assertEquals(EventRecordingPreset.SPEED_NORMAL, ritmo.speedEffect)

        val slow = EventSetupDraft(effectMode = "SLOW_MOTION", speedSegments = ramps).settings()
        assertTrue(slow.speedSegments.isEmpty())
        assertEquals(0.5f, slow.speedFactor)
    }

    @Test
    fun `applying a template keeps the identity of the event`() {
        val draft = EventSetupDraft(name = "XV Sofía", typeId = "xv", coverAssetId = "c".repeat(64), logoAssetId = "l".repeat(64))
        val template = EventSettingsDto(effectMode = "BOOMERANG", durationSeconds = 6, coverAssetId = "", overlayAssetId = "", audioName = "Canción")
        val applied = draft.applyTemplate(template)
        assertEquals("XV Sofía", applied.name)
        assertEquals("xv", applied.typeId)
        assertEquals("c".repeat(64), applied.coverAssetId)
        assertEquals("l".repeat(64), applied.logoAssetId)
        assertEquals("BOOMERANG", applied.effectMode)
        assertEquals("Canción", applied.audioName)
    }

    @Test
    fun `motion sensor is only stored for video capture`() {
        assertTrue(EventSetupDraft(motionSensorEnabled = true).settings().motionSensorEnabled)
        assertFalse(EventSetupDraft(motionSensorEnabled = true, captureMode = EventSetupDraft.CAPTURE_PHOTO).settings().motionSensorEnabled)
    }

    @Test
    fun `old per-event presets keep the event effect unless they used boomerang`() {
        val base = EventSettingsDto(effectMode = "NORMAL_SLOW_REVERSE")
        val plain = EventRecordingPreset(eventId = "e", recordingDurationSeconds = 10)
        val boomerang = plain.copy(boomerangEnabled = true)
        assertEquals("NORMAL_SLOW_REVERSE", plain.toEventSettings(base).effectMode)
        assertEquals("BOOMERANG", boomerang.toEventSettings(base).effectMode)
        assertEquals(10, plain.toEventSettings(base).durationSeconds)
    }

    @Test
    fun `frame rate and quality level are stored with a matching bitrate`() {
        val saved = EventSetupDraft(resolution = "1080p", frameRate = 60, quality = "MAXIMUM").settings()
        assertEquals(60, saved.frameRate)
        assertEquals("MAXIMUM", saved.bitrateMode)
        assertEquals(30_000_000, saved.bitrate)
        val reopened = saved.toDraft()
        assertEquals(60, reopened.frameRate)
        assertEquals("MAXIMUM", reopened.quality)
    }

    @Test
    fun `events saved with manual megabits open as high quality at 30 fps`() {
        val legacy = EventSettingsDto(bitrateMode = "ADVANCED", bitrate = 25_000_000, resolution = "4K")
        val draft = legacy.toDraft()
        assertEquals("HIGH", draft.quality)
        assertEquals(30, draft.frameRate)
        assertEquals("4K", draft.resolution)
    }

    @Test
    fun `quick presets keep the camera, frame rate and quality of the event`() {
        val draft = EventSetupDraft(frameRate = 60, quality = "MAXIMUM", resolution = "4K")
        val applied = com.cabina360.operator.data.templates.builtInVideoPresets.first().applyTo(draft)
        assertEquals(60, applied.frameRate)
        assertEquals("MAXIMUM", applied.quality)
        assertEquals("4K", applied.resolution)
    }

    @Test
    fun `final duration estimate matches what the server renders`() {
        assertEquals(8_000L, EventSetupDraft(durationSeconds = 8, effectMode = "REVERSE").estimatedFinalDurationMs())
        assertEquals(16_000L, EventSetupDraft(durationSeconds = 8, effectMode = "BOOMERANG").estimatedFinalDurationMs())
        assertEquals(24_000L, EventSetupDraft(durationSeconds = 8, effectMode = "NORMAL_SLOW_REVERSE").estimatedFinalDurationMs())
        assertEquals(16_000L, EventSetupDraft(durationSeconds = 8, effectMode = "SLOW_MOTION").estimatedFinalDurationMs())
    }
}
