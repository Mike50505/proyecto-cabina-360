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

    @Test fun `dragging a slider is a single undo step`() {
        val state = DesignEditorState(OverlayTemplate()) {}
        state.addText("Ana & Luis")
        listOf(0.9f, 0.7f, 0.5f, 0.3f).forEach { value -> state.previewSelected { it.copy(opacity = value) } }
        state.commitPreview()
        assertEquals(0.3f, state.selected!!.opacity)

        state.undo()
        assertEquals(1f, state.template.elements.single().opacity)
        state.undo()
        assertTrue(state.template.elements.isEmpty())
    }

    @Test fun `rotation snaps to straight but a slow turn can leave the snap`() {
        val state = DesignEditorState(OverlayTemplate()) {}
        state.addSticker("sticker_fiesta_06.webp")
        state.beginGesture(state.selected!!.id)
        state.transformSelected(0f, 0f, 1f, 2f)
        assertEquals(0f, state.selected!!.rotation)
        // Antes cada paso se sumaba al valor ya "pegado" y nunca se salía del imán.
        repeat(3) { state.transformSelected(0f, 0f, 1f, 1.5f) }
        assertEquals(6.5f, state.selected!!.rotation, 0.001f)
        state.endGesture()
    }

    @Test fun `corner handle sets absolute size and rotation`() {
        val state = DesignEditorState(OverlayTemplate()) {}
        state.addSticker("sticker_fiesta_06.webp")
        state.beginGesture(state.selected!!.id)
        state.setHandleTransform(scale = 9f, rotation = 92f)
        state.endGesture()
        assertEquals(4f, state.selected!!.scale)
        assertEquals(90f, state.selected!!.rotation)
    }

    @Test fun `text keeps at most three lines and the server limit`() {
        assertEquals("a\nb\nc", DesignEditorState.cleanText("a\nb\nc\nd"))
        assertEquals(120, DesignEditorState.cleanText("x".repeat(200)).length)
        val state = DesignEditorState(OverlayTemplate()) {}
        state.addText("Ana\n&\nLuis\n2026", font = "timeless.ttf", color = "#D4AF37")
        assertEquals("Ana\n&\nLuis", state.selected!!.content)
        assertEquals("timeless.ttf", state.selected!!.font)
    }

    @Test fun `layers can be reordered from the layers panel`() {
        val state = DesignEditorState(OverlayTemplate()) {}
        val text = state.addText("Hola")!!
        val sticker = state.addSticker("sticker_fiesta_01.webp")!!
        assertEquals(listOf(text, sticker), state.template.elements.sortedBy { it.zIndex }.map { it.id })
        state.moveLayer(text, 1)
        assertEquals(listOf(sticker, text), state.template.elements.sortedBy { it.zIndex }.map { it.id })
        assertEquals(sticker, state.selectedId)
        assertFalse(state.canSendBackward)
    }

    @Test fun `discarding goes back to the template the editor opened with`() {
        val opened = OverlayTemplate(frameAsset = "boda_01_arco_salvia.webp")
        val state = DesignEditorState(opened) {}
        assertFalse(state.hasChanges)
        state.setFrame("xv_02_lila.webp")
        state.addText("Hola")
        assertTrue(state.hasChanges)
        assertEquals(opened, state.initialTemplate)
    }

    @Test fun `stickers and text stop at the element limit`() {
        val state = DesignEditorState(OverlayTemplate()) {}
        repeat(OverlayTemplate.MAX_ELEMENTS) { state.addSticker("sticker_fiesta_01.webp") }
        assertTrue(state.isFull)
        assertEquals(null, state.addText("Uno más"))
        assertEquals(OverlayTemplate.MAX_ELEMENTS, state.template.elements.size)
    }
}
