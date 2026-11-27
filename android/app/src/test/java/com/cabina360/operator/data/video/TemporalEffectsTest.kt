package com.cabina360.operator.data.video

import com.cabina360.operator.data.sync.markTemporalRendered
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TemporalEffectsTest {
    @Test
    fun `ritmo 360 plays the first half normal and the second half in slow motion`() {
        val segments = temporalForwardSegments(VideoProcessingPlan(effectMode = "NORMAL_SLOW_REVERSE"))
        assertEquals(listOf(1f, 0.5f), segments.map { it.speed })
        assertEquals(0.5f, segments.first().endRatio)
    }

    @Test
    fun `reverse and boomerang keep the speed ramps chosen by the operator`() {
        val ramps = com.cabina360.operator.data.presets.equalSpeedSegments(listOf(1f, 0.5f, 1f))
        assertEquals(ramps, temporalForwardSegments(VideoProcessingPlan(effectMode = "BOOMERANG", speedSegments = ramps)))
        assertTrue(temporalForwardSegments(VideoProcessingPlan(effectMode = "REVERSE")).isEmpty())
    }

    @Test
    fun `speed provider follows the segments`() {
        val provider = segmentSpeedProvider(temporalForwardSegments(VideoProcessingPlan(effectMode = "NORMAL_SLOW_REVERSE")), 10_000)
        assertEquals(1f, provider.getSpeed(2_000_000))
        assertEquals(0.5f, provider.getSpeed(7_000_000))
        assertEquals(5_000_000L, provider.getNextSpeedChangeTimeUs(1_000_000))
    }

    @Test
    fun `marking a config as rendered on the phone keeps every other setting`() {
        val marked = markTemporalRendered("""{"effect_mode":"BOOMERANG","duration_seconds":9}""")
        val plan = VideoProcessingPlan.fromJson(marked)
        assertTrue(plan.temporalRendered)
        assertEquals(VideoEffectMode.BOOMERANG, plan.mode)
        assertEquals(9, plan.durationSeconds)
        assertFalse(VideoProcessingPlan.fromJson("""{"effect_mode":"BOOMERANG"}""").temporalRendered)
    }
}
