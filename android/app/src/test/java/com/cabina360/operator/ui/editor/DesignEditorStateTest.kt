package com.cabina360.operator.ui.editor

import com.cabina360.operator.data.video.OverlayTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignEditorStateTest {
    @Test fun `add duplicate layer and undo preserve template history`() {
        val commits = mutableListOf<OverlayTemplate>()
        val state = DesignEditorState(OverlayTemplate(), commits::add)

        state.addText()
        val original = state.selected!!
        state.duplicateSelected()

        assertEquals(2, state.template.elements.size)
        assertTrue(state.canUndo)
        assertTrue(state.selected!!.x > original.x)

        state.undo()

        assertEquals(1, state.template.elements.size)
        assertTrue(state.canRedo)
        assertFalse(commits.isEmpty())
    }

    @Test fun `gesture uses normalized coordinates and snaps to center`() {
        val state = DesignEditorState(OverlayTemplate()) {}
        state.addSticker("sticker_fiesta_06.webp")
        val id = state.selected!!.id
        state.beginGesture(id)
        state.transformSelected(0.008f, -0.006f, 1.5f, 15f)

        assertEquals(0.5f, state.selected!!.x)
        assertEquals(0.5f, state.selected!!.y)
        assertEquals(1.5f, state.selected!!.scale)
        assertEquals(15f, state.selected!!.rotation)

        state.endGesture()
        assertFalse(state.snapX)
        assertFalse(state.snapY)
    }
}
