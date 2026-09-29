package com.cabina360.operator.ui

import com.cabina360.operator.data.local.LocalEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class EventFilterTest {
    private val events = listOf(
        LocalEvent("1", "Boda Ana", "", "Boda", "2026-09-20", "ACTIVE", "", "{}", ""),
        LocalEvent("2", "XV Sofía", "", "XV años", "2026-09-19", "FINISHED", "", "{}", ""),
    )

    @Test
    fun `filters by name or category without caring about case`() {
        assertEquals(listOf("1"), filterEvents(events, "BODA", EventStatusFilter.ALL).map { it.id })
        assertEquals(listOf("2"), filterEvents(events, "años", EventStatusFilter.ALL).map { it.id })
    }

    @Test
    fun `filters by event status`() {
        assertEquals(listOf("2"), filterEvents(events, "", EventStatusFilter.FINISHED).map { it.id })
    }
}
