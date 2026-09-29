package com.cabina360.operator.data.remote

import kotlinx.serialization.encodeToString
import org.junit.Assert.assertTrue
import org.junit.Test
import com.cabina360.operator.data.video.OverlayElement
import com.cabina360.operator.data.video.OverlayTemplate

class NetworkSerializationTest {
    @Test
    fun createEventIncludesRequiredDefaultSettings() {
        val body = networkJson.encodeToString(
            CreateEventRequest(
                name = "Evento demo",
                eventType = "dba547a1-278c-40ce-a4b7-656e493cbfce",
                eventDate = "2026-09-19T05:06:00Z",
            )
        )

        assertTrue(body.contains("\"settings\""))
        assertTrue(body.contains("\"duration_seconds\":8"))
        assertTrue(body.contains("\"token_pool_size\":10"))
    }

    @Test
    fun eventSettingsIncludeBrandingAndCoverAssetIdentifiers() {
        val assetId = "a".repeat(64)
        val coverId = "b".repeat(64)

        val body = networkJson.encodeToString(EventSettingsDto(overlayAssetId = assetId, coverAssetId = coverId))

        assertTrue(body.contains("\"overlay_asset_id\":\"$assetId\""))
        assertTrue(body.contains("\"cover_asset_id\":\"$coverId\""))
        assertTrue(body.contains("\"overlay_image_scale\":0.22"))
    }

    @Test
    fun eventSettingsIncludeCaptureAndEditorConfiguration() {
        val body = networkJson.encodeToString(
            EventSettingsDto(
                bitrateMode = "ADVANCED",
                bitrate = 18_000_000,
                effectMode = "NORMAL_SLOW_REVERSE",
                overlayFont = "SERIF",
                sticker = "HEARTS",
                frameStyle = "GOLD",
            ),
        )

        assertTrue(body.contains("\"bitrate\":18000000"))
        assertTrue(body.contains("\"effect_mode\":\"NORMAL_SLOW_REVERSE\""))
        assertTrue(body.contains("\"overlay_font\":\"SERIF\""))
        assertTrue(body.contains("\"sticker\":\"HEARTS\""))
        assertTrue(body.contains("\"frame_style\":\"GOLD\""))
    }

    @Test
    fun eventSettingsSerializeVisualTemplate() {
        val body = networkJson.encodeToString(
            EventSettingsDto(
                design = OverlayTemplate(
                    frameAsset = "frame_boda_01.webp",
                    elements = listOf(
                        OverlayElement(id = "text_1", type = "TEXT", content = "Cumpleaños", x = 0.5f, y = 0.2f),
                    ),
                ),
            ),
        )

        assertTrue(body.contains("\"frame_asset\":\"frame_boda_01.webp\""))
        assertTrue(body.contains("\"x\":0.5"))
        assertTrue(body.contains("\"content\":\"Cumpleaños\""))
    }
}
