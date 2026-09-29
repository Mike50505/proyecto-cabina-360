package com.cabina360.operator.data.templates

import com.cabina360.operator.data.remote.EventSettingsDto
import com.cabina360.operator.data.video.OverlayElement
import com.cabina360.operator.data.video.OverlayTemplate
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class EventTemplateTest {
    @Test
    fun `template keeps video audio and normalized design settings`() {
        val template = EventTemplate(
            id = "template-1",
            name = "Boda elegante",
            settings = EventSettingsDto(
                resolution = "1080p",
                durationSeconds = 12,
                effectMode = "NORMAL_SLOW_REVERSE",
                audioAssetId = "audio-1",
                audioMusicVolume = 0.6f,
                design = OverlayTemplate(
                    elements = listOf(OverlayElement(id = "text-1", type = "TEXT", content = "Ana & Luis", x = 0.5f, y = 0.15f)),
                ),
            ),
            createdAt = "2026-09-20T00:00:00Z",
            updatedAt = "2026-09-20T00:00:00Z",
        )

        val json = Json { ignoreUnknownKeys = true }
        val restored = json.decodeFromString<EventTemplate>(json.encodeToString(template))

        assertEquals(12, restored.settings.durationSeconds)
        assertEquals("audio-1", restored.settings.audioAssetId)
        assertEquals(0.5f, restored.settings.design.elements.single().x)
        assertEquals("Ana & Luis", restored.settings.design.elements.single().content)
    }

    @Test
    fun `template name is trimmed compacted and limited`() {
        val result = normalizeTemplateName("   Boda    elegante   ${"x".repeat(50)}")

        assertEquals(40, result.length)
        assertEquals("Boda elegante", result.take(13))
    }
}
