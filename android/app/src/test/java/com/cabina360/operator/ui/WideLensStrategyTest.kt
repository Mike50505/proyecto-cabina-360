package com.cabina360.operator.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class WideLensStrategyTest {
    @Test
    fun `phones that expose the wide lens as zoom below 1x use that zoom`() {
        // Caso más común (Pixel, Samsung, Xiaomi recientes): una sola cámara trasera con zoom 0.5x–0.6x.
        assertEquals(WideLensStrategy.Zoom(0.6f), wideLensStrategy(0.6f, 5.4f, listOf(5.4f)))
    }

    @Test
    fun `a separate back camera with a shorter focal length is used when there is no sub-1x zoom`() {
        assertEquals(WideLensStrategy.SeparateCamera(1), wideLensStrategy(1f, 5.4f, listOf(5.4f, 2.2f, 7.0f)))
    }

    @Test
    fun `the main camera itself is never treated as the wide lens`() {
        // Este era el error: solo había una cámara trasera y se elegía a sí misma como "gran angular".
        assertEquals(WideLensStrategy.Unavailable, wideLensStrategy(1f, 5.4f, listOf(5.4f)))
        assertEquals(WideLensStrategy.Unavailable, wideLensStrategy(null, null, listOf(null)))
    }

    @Test
    fun `zoom is preferred over a separate camera`() {
        assertEquals(WideLensStrategy.Zoom(0.5f), wideLensStrategy(0.5f, 5.4f, listOf(5.4f, 2.2f)))
    }
}
