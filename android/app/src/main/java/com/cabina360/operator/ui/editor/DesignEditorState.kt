package com.cabina360.operator.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cabina360.operator.data.video.OverlayElement
import com.cabina360.operator.data.video.OverlayTemplate
import java.util.UUID
import kotlin.math.abs

class DesignEditorState(
    initial: OverlayTemplate,
    private val onCommitted: (OverlayTemplate) -> Unit,
) {
    private val history = TemplateHistory(initial.validated())
    var template by mutableStateOf(history.current)
        private set
    var selectedId by mutableStateOf<String?>(null)
        private set
    var snapX by mutableStateOf(false)
        private set
    var snapY by mutableStateOf(false)
        private set
    private var gestureStart: OverlayTemplate? = null

    val selected: OverlayElement? get() = template.elements.firstOrNull { it.id == selectedId }
    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo

    fun select(id: String?) { selectedId = id }

    fun addText() {
        val nextZ = (template.elements.maxOfOrNull { it.zIndex } ?: 0) + 1
        val element = OverlayElement(
            id = "text_${UUID.randomUUID().toString().take(8)}",
            type = "TEXT",
            content = "Nuevo texto",
            font = "amelina_script.ttf",
            y = 0.32f,
            zIndex = nextZ,
        )
        apply(template.copy(elements = template.elements + element), element.id)
    }

    fun addSticker(asset: String) {
        val nextZ = (template.elements.maxOfOrNull { it.zIndex } ?: 0) + 1
        val element = OverlayElement(
            id = "sticker_${UUID.randomUUID().toString().take(8)}",
            type = "STICKER",
            asset = asset,
            fontSize = 280f,
            zIndex = nextZ,
        )
        apply(template.copy(elements = template.elements + element), element.id)
    }

    fun setFrame(asset: String) = apply(template.copy(frameAsset = asset), selectedId)

    fun updateSelected(transform: (OverlayElement) -> OverlayElement) {
        val id = selectedId ?: return
        apply(template.copy(elements = template.elements.map { if (it.id == id) transform(it) else it }), id)
    }

    fun beginGesture(id: String) {
        selectedId = id
        gestureStart = template
    }

    fun transformSelected(panX: Float, panY: Float, zoom: Float, rotation: Float) {
        val id = selectedId ?: return
        val peers = template.elements.filterNot { it.id == id }
        template = template.copy(elements = template.elements.map { element ->
            if (element.id != id) return@map element
            var x = (element.x + panX).coerceIn(0.06f, 0.94f)
            var y = (element.y + panY).coerceIn(0.06f, 0.94f)
            val xTargets = listOf(0.08f, 0.5f, 0.92f) + peers.map { it.x }
            val yTargets = listOf(0.08f, 0.5f, 0.92f) + peers.map { it.y }
            val nearestX = xTargets.minByOrNull { abs(it - x) }
            val nearestY = yTargets.minByOrNull { abs(it - y) }
            snapX = nearestX != null && abs(nearestX - x) < SNAP_DISTANCE
            snapY = nearestY != null && abs(nearestY - y) < SNAP_DISTANCE
            if (snapX) x = nearestX!!
            if (snapY) y = nearestY!!
            element.copy(
                x = x,
                y = y,
                scale = (element.scale * zoom).coerceIn(0.2f, 4f),
                rotation = normalizeRotation(element.rotation + rotation),
            )
        })
    }

    fun endGesture() {
        snapX = false
        snapY = false
        val before = gestureStart
        gestureStart = null
        if (before != null && before != template) {
            history.push(template)
            onCommitted(template)
        }
    }

    fun duplicateSelected() {
        val source = selected ?: return
        val nextZ = (template.elements.maxOfOrNull { it.zIndex } ?: 0) + 1
        val duplicate = source.copy(
            id = "${source.type.lowercase()}_${UUID.randomUUID().toString().take(8)}",
            x = (source.x + 0.05f).coerceAtMost(0.94f),
            y = (source.y + 0.05f).coerceAtMost(0.94f),
            zIndex = nextZ,
        )
        apply(template.copy(elements = template.elements + duplicate), duplicate.id)
    }

    fun deleteSelected() {
        val id = selectedId ?: return
        apply(template.copy(elements = template.elements.filterNot { it.id == id }), null)
    }

    fun bringForward() = changeLayer(1)
    fun sendBackward() = changeLayer(-1)

    private fun changeLayer(delta: Int) {
        val item = selected ?: return
        val ordered = template.elements.sortedBy { it.zIndex }.toMutableList()
        val index = ordered.indexOfFirst { it.id == item.id }
        val target = (index + delta).coerceIn(0, ordered.lastIndex)
        if (index == target) return
        val moved = ordered.removeAt(index)
        ordered.add(target, moved)
        apply(template.copy(elements = ordered.mapIndexed { i, element -> element.copy(zIndex = i + 1) }), item.id)
    }

    fun undo() {
        template = history.undo()
        if (template.elements.none { it.id == selectedId }) selectedId = null
        onCommitted(template)
    }

    fun redo() {
        template = history.redo()
        if (template.elements.none { it.id == selectedId }) selectedId = null
        onCommitted(template)
    }

    private fun apply(value: OverlayTemplate, selected: String?) {
        template = value.validated()
        selectedId = selected
        history.push(template)
        onCommitted(template)
    }

    private fun normalizeRotation(value: Float): Float = ((value + 180f) % 360f + 360f) % 360f - 180f

    companion object { private const val SNAP_DISTANCE = 0.018f }
}

class TemplateHistory(initial: OverlayTemplate) {
    private val entries = mutableListOf(initial)
    private var index = 0
    val current get() = entries[index]
    val canUndo get() = index > 0
    val canRedo get() = index < entries.lastIndex

    fun push(value: OverlayTemplate) {
        if (value == current) return
        while (entries.lastIndex > index) entries.removeAt(entries.lastIndex)
        entries += value
        if (entries.size > 40) entries.removeAt(0) else index++
        index = entries.lastIndex
    }

    fun undo(): OverlayTemplate { if (canUndo) index--; return current }
    fun redo(): OverlayTemplate { if (canRedo) index++; return current }
}
