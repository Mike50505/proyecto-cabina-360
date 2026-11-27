package com.cabina360.operator.data.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoQualityTest {
    @Test
    fun `delivery bitrate grows with resolution, frame rate and level`() {
        assertEquals(14_000_000, VideoQuality.deliveryBitrate("1080p", 30, QualityPreset.HIGH))
        assertEquals(21_000_000, VideoQuality.deliveryBitrate("1080p", 60, QualityPreset.HIGH))
        assertEquals(10_000_000, VideoQuality.deliveryBitrate("1080p", 30, QualityPreset.BALANCED))
        assertEquals(60_000_000, VideoQuality.deliveryBitrate("4K", 30, QualityPreset.MAXIMUM))
        assertTrue(VideoQuality.deliveryBitrate("720p", 30, QualityPreset.HIGH) < VideoQuality.deliveryBitrate("1080p", 30, QualityPreset.HIGH))
    }

    @Test
    fun `the original is recorded with more bitrate than the delivered video`() {
        for (preset in QualityPreset.entries) {
            for (fps in VideoQuality.FRAME_RATES) {
                val delivery = VideoQuality.deliveryBitrate("1080p", fps, preset)
                assertTrue(VideoQuality.captureBitrate("1080p", fps, preset) > delivery)
            }
        }
    }

    @Test
    fun `bitrates never exceed what the server accepts`() {
        assertTrue(VideoQuality.captureBitrate("4K", 60, QualityPreset.MAXIMUM) <= 100_000_000)
        assertTrue(VideoQuality.deliveryBitrate("4K", 60, QualityPreset.MAXIMUM) <= 100_000_000)
    }

    @Test
    fun `unknown or legacy levels fall back to high`() {
        assertEquals(QualityPreset.HIGH, QualityPreset.fromId("ADVANCED"))
        assertEquals(QualityPreset.HIGH, QualityPreset.fromId(null))
        assertEquals(QualityPreset.MAXIMUM, QualityPreset.fromId("MAXIMUM"))
    }
}
