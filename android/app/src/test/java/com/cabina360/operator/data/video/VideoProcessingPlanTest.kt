package com.cabina360.operator.data.video

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoProcessingPlanTest {
    @Test fun `legacy settings use normal processing`() {
        val plan = VideoProcessingPlan.fromJson("""{"resolution":"1080p"}""")

        assertEquals(VideoEffectMode.NORMAL, plan.mode)
        assertEquals(1.0f, plan.speedFactor)
    }

    @Test fun `slow motion settings preserve speed`() {
        val plan = VideoProcessingPlan.fromJson(
            """{"effect_mode":"SLOW_MOTION","speed_factor":0.5}""",
        )

        assertEquals(VideoEffectMode.SLOW_MOTION, plan.mode)
        assertEquals(0.5f, plan.speedFactor)
    }

    @Test fun `invalid settings safely fall back to normal`() {
        val plan = VideoProcessingPlan.fromJson(
            """{"effect_mode":"SLOW_MOTION","speed_factor":1.5}""",
        )

        assertEquals(VideoEffectMode.NORMAL, plan.mode)
        assertEquals(1.0f, plan.speedFactor)
    }

    @Test fun `overlay uses normalized coordinates`() {
        val plan = VideoProcessingPlan.fromJson(
            """{"overlay_text":"Ana & Carlos","overlay_x":0.25,"overlay_y":-0.75,"overlay_scale":0.6,"overlay_opacity":0.8}""",
        )

        assertEquals("Ana & Carlos", plan.overlayText)
        assertEquals(0.25f, plan.overlayX)
        assertEquals(-0.75f, plan.overlayY)
        assertEquals(0.6f, plan.overlayScale)
        assertEquals(0.8f, plan.overlayOpacity)
    }

    @Test fun `invalid overlay safely falls back to an empty plan`() {
        val plan = VideoProcessingPlan.fromJson(
            """{"overlay_text":"Marca","overlay_x":2.0}""",
        )

        assertEquals("", plan.overlayText)
        assertEquals(VideoEffectMode.NORMAL, plan.mode)
    }

    @Test fun `image overlay keeps normalized placement`() {
        val assetId = "a".repeat(64)
        val plan = VideoProcessingPlan.fromJson(
            """{"overlay_asset_id":"$assetId","overlay_image_x":0.7,"overlay_image_y":-0.7,"overlay_image_scale":0.25,"overlay_image_opacity":0.85}""",
        )

        assertEquals(assetId, plan.overlayAssetId)
        assertEquals(0.7f, plan.overlayImageX)
        assertEquals(-0.7f, plan.overlayImageY)
        assertEquals(0.25f, plan.overlayImageScale)
        assertEquals(0.85f, plan.overlayImageOpacity)
    }

    @Test fun `unsafe image asset identifier falls back to an empty plan`() {
        val plan = VideoProcessingPlan.fromJson(
            """{"overlay_asset_id":"../../logo.png"}""",
        )

        assertEquals("", plan.overlayAssetId)
        assertEquals(VideoEffectMode.NORMAL, plan.mode)
    }

    @Test fun `reverse and boomerang modes survive the immutable plan`() {
        val reverse = VideoProcessingPlan.fromJson("""{"effect_mode":"REVERSE"}""")
        val boomerang = VideoProcessingPlan.fromJson("""{"effect_mode":"BOOMERANG"}""")

        assertEquals(VideoEffectMode.REVERSE, reverse.mode)
        assertEquals(VideoEffectMode.BOOMERANG, boomerang.mode)
    }

    @Test fun `composite effect and visual design survive the immutable plan`() {
        val plan = VideoProcessingPlan.fromJson(
            """{"effect_mode":"NORMAL_SLOW_REVERSE","overlay_text":"Fiesta","overlay_font":"SERIF","overlay_color":"#FFD166","sticker":"HEARTS","frame_style":"GOLD"}""",
        )

        assertEquals(VideoEffectMode.NORMAL_SLOW_REVERSE, plan.mode)
        assertEquals("SERIF", plan.overlayFont)
        assertEquals("#FFD166", plan.overlayColor)
        assertEquals("HEARTS", plan.sticker)
        assertEquals("GOLD", plan.frameStyle)
    }

    @Test fun `visual template preserves multiple normalized layers`() {
        val plan = VideoProcessingPlan.fromJson(
            """{"design":{"aspect_ratio":"9:16","frame_asset":"frame_xv_02.webp","elements":[{"id":"text_1","type":"TEXT","content":"Fiesta","font":"amelina_script.ttf","font_size":72,"x":0.5,"y":0.15,"scale":1.2,"rotation":-5,"z_index":2},{"id":"sticker_1","type":"STICKER","asset":"sticker_fiesta_01.webp","font_size":280,"x":0.8,"y":0.22,"scale":0.7,"rotation":10,"z_index":1}]}}""",
        )

        assertEquals("frame_xv_02.webp", plan.design.frameAsset)
        assertEquals(2, plan.design.elements.size)
        assertEquals("sticker_1", plan.design.elements.first().id)
        assertEquals(0.8f, plan.design.elements.first().x)
    }

    @Test fun `audio mix settings survive serialization`() {
        val assetId = "b".repeat(64)
        val plan = VideoProcessingPlan.fromJson(
            """{"audio_asset_id":"$assetId","audio_name":"Entrada","audio_music_volume":0.6,"audio_mic_volume":0.3,"audio_start_seconds":12.5,"audio_fade_in_seconds":1.0,"audio_fade_out_seconds":1.5}""",
        )

        assertEquals(0.6f, plan.audioMusicVolume)
        assertEquals(0.3f, plan.audioMicVolume)
        assertEquals(12.5f, plan.audioStartSeconds)
        assertEquals(1.0f, plan.audioFadeInSeconds)
        assertEquals(1.5f, plan.audioFadeOutSeconds)
    }

    @Test fun `invalid audio volume falls back safely`() {
        val plan = VideoProcessingPlan.fromJson("""{"audio_music_volume":1.5}""")

        assertEquals("", plan.audioAssetId)
        assertEquals(0.7f, plan.audioMusicVolume)
    }

    @Test fun `audio duration follows the complete temporal effect`() {
        val sourceDuration = 9_000L

        assertEquals(9_000L, finalVideoDurationMs(sourceDuration, VideoEffectMode.NORMAL, 1f))
        assertEquals(18_000L, finalVideoDurationMs(sourceDuration, VideoEffectMode.SLOW_MOTION, 0.5f))
        assertEquals(18_000L, finalVideoDurationMs(sourceDuration, VideoEffectMode.REVERSE, 1f))
        assertEquals(18_000L, finalVideoDurationMs(sourceDuration, VideoEffectMode.BOOMERANG, 1f))
        assertEquals(27_000L, finalVideoDurationMs(sourceDuration, VideoEffectMode.NORMAL_SLOW_REVERSE, 1f))
    }
}
