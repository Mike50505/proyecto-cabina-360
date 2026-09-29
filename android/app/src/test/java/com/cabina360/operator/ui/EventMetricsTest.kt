package com.cabina360.operator.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class EventMetricsTest {
    @Test
    fun `duration is compact and readable`() {
        assertEquals("8s", formatDuration(8_000))
        assertEquals("2m 5s", formatDuration(125_000))
    }
}
