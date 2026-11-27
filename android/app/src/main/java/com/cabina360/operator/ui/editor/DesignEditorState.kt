package com.cabina360.operator.ui.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cabina360.operator.data.video.OverlayElement
import com.cabina360.operator.data.video.OverlayTemplate
import java.util.UUID
import kotlin.math.abs

/**
 * Estado del editor de diseño: plantilla, selección, historial (deshacer/rehacer) y gestos.
 *
 * Los cambios continuos (arrastrar un control deslizante, mover con el dedo) se previsualizan sin
 * llenar el historial y se guardan como un solo paso al soltar.
 */
class DesignEditorState(
    initial: OverlayTemplate,
    private val onCommitted: (OverlayTemplate) -> Unit,
) {
    private val history = TemplateHistory(initial.validated())
    val initialTemplate: OverlayTemplate = history.current
    var template by mutableStateOf(history.current)
        private set
    var selectedId by mutableStateOf<String?>(null)
        private set
    var snapX by mutableStateOf(false)
        private set
    var snapY by mutableStateOf(false)
        private set
    var snapRotation by mutableStateOf(false)
        private set
    private var gestureStart: OverlayTemplate? = null
    private var raw: RawTransform? = null

    val selected: OverlayElement? get() = template.elements.firstOrNull { it.id == selectedId }
    val canUndo: Boolean get() = history.canUndo
    val canRedo: Boolean get() = history.canRedo
    val hasChanges: Boolean get() = template != initialTemplate
    val isFull: Boolean get() = template.elements.size >= OverlayTemplate.MAX_ELEMENTS

    fun select(id: String?) { selectedId = id?.takeIf { wanted -> template.elements.any { it.id == wanted } } }

    fun addText(
        content: String = "Nuevo texto",
        font: String = DEFAULT_FONT,
        color: String = "#FFFFFF",
    ): String? {
        if (isFull) return null
        val element = OverlayElement(
            id = "text_${UUID.randomUUID().toString().take(8)}",
            type = "TEXT",
            content = cleanText(content).ifBlank { "Nuevo texto" },
            font = font,
            fontSize = NEW_TEXT_SIZE,
            color = color,
            y = 0.32f,
            zIndex = nextZ(),
        )
        apply(template.copy(elements = template.elements + element), element.id)
        return element.id
    }

    fun addSticker(asset: String): String? {
        if (isFull) return null
        val element = OverlayElement(
            id = "sticker_${UUID.randomUUID().toString().take(8)}",
            type = "STICKER",
            asset = asset,
            fontSize = 280f,
            zIndex = nextZ(),
        )
        apply(template.copy(elements = template.elements + element), element.id)
        return element.id
    }

    fun setFrame(asset: String) = apply(template.copy(frameAsset = asset), selectedId)

    fun setText(content: String) = updateSelected { it.copy(content = cleanText(content)) }

    /** Cambio puntual (un toque): un paso en el historial. */
    fun updateSelected(transform: (OverlayElement) -> OverlayElement) {
        val id = selectedId ?: return
        apply(template.copy(elements = template.elements.map { if (it.id == id) transform(it).normalized() else it }), id)
    }

    /** Cambio continuo (control deslizante): se ve al instante y se guarda con [commitPreview]. */
    fun previewSelected(transform: (OverlayElement) -> OverlayElement) {
        val id = selectedId ?: return
        if (gestureStart == null) gestureStart = template
        template = template.copy(elements = template.elements.map { if (it.id == id) transform(it).normalized() else it })
    }

    fun commitPreview() = endGesture()

    fun beginGesture(id: String) {
        selectedId = id
        gestureStart = template
        raw = selected?.let { RawTransform(it.x, it.y, it.scale, it.rotation) }
    }

    /** Arrastre o pellizco sobre el elemento: desplazamiento relativo (0–1), zoom y giro incrementales. */
    fun transformSelected(panX: Float, panY: Float, zoom: Float, rotation: Float) {
        val current = selected ?: return
        val start = raw ?: RawTransform(current.x, current.y, current.scale, current.rotation)
        val next = RawTransform(
            x = (start.x + panX).coerceIn(EDGE, 1f - EDGE),
            y = (start.y + panY).coerceIn(EDGE, 1f - EDGE),
            scale = (start.scale * zoom).coerceIn(OverlayElement.MIN_SCALE, OverlayElement.MAX_SCALE),
            rotation = start.rotation + rotation,
        )
        raw = next
        showTransform(current.id, next)
    }

    /** Asa de la esquina: tamaño y giro absolutos. */
    fun setHandleTransform(scale: Float, rotation: Float) {
        val current = selected ?: return
        val start = raw ?: RawTransform(current.x, current.y, current.scale, current.rotation)
        val next = start.copy(scale = scale.coerceIn(OverlayElement.MIN_SCALE, OverlayElement.MAX_SCALE), rotation = rotation)
        raw = next
        showTransform(current.id, next)
    }

    private fun showTransform(id: String, value: RawTransform) {
        val peers = template.elements.filterNot { it.id == id }
        val xTargets = listOf(0.08f, 0.5f, 0.92f) + peers.map { it.x }
        val yTargets = listOf(0.08f, 0.5f, 0.92f) + peers.map { it.y }
        val nearestX = xTargets.minBy { abs(it - value.x) }
        val nearestY = yTargets.minBy { abs(it - value.y) }
        snapX = abs(nearestX - value.x) < SNAP_DISTANCE
        snapY = abs(nearestY - value.y) < SNAP_DISTANCE
        val angle = normalizeRotation(value.rotation)
        val nearestAngle = RIGHT_ANGLES.minBy { abs(it - angle) }
        snapRotation = angle != nearestAngle && abs(nearestAngle - angle) < SNAP_DEGREES
        val shownAngle = if (abs(nearestAngle - angle) < SNAP_DEGREES) nearestAngle else angle
        template = template.copy(elements = template.elements.map { element ->
            if (element.id != id) return@map element
            element.copy(
                x = if (snapX) nearestX else value.x,
                y = if (snapY) nearestY else value.y,
                scale = value.scale,
                rotation = normalizeRotation(shownAngle),
            )
        })
    }

    fun endGesture() {
        snapX = false
        snapY = false
        snapRotation = false
        raw = null
        val before = gestureStart
        gestureStart = null
        if (before != null && before != template) {
            template = template.validated()
            history.push(template)
            onCommitted(template)
        }
    }

    fun duplicateSelected() {
        val source = selected ?: return
        if (isFull) return
        val duplicate = source.copy(
            id = "${source.type.lowercase()}_${UUID.randomUUID().toString().take(8)}",
            x = (source.x + 0.05f).coerceAtMost(1f - EDGE),
            y = (source.y + 0.05f).coerceAtMost(1f - EDGE),
            zIndex = nextZ(),
        )
        apply(template.copy(elements = template.elements + duplicate), duplicate.id)
    }

    fun deleteSelected() {
        val id = selectedId ?: return
        apply(template.copy(elements = template.elements.filterNot { it.id == id }), null)
    }

    fun toggleFlip() = updateSelected { it.copy(flipX = !it.flipX) }

    fun bringForward() = changeLayer(1)
    fun sendBackward() = changeLayer(-1)
    val canBringForward: Boolean get() = layerIndex()?.let { it < template.elements.lastIndex } ?: false
    val canSendBackward: Boolean get() = layerIndex()?.let { it > 0 } ?: false

    /** Sube o baja una capa concreta (panel de capas) sin cambiar la selección. */
    fun moveLayer(id: String, delta: Int) {
        val keep = selectedId
        selectedId = id
        changeLayer(delta)
        selectedId = keep
    }

    private fun layerIndex(): Int? = selectedId?.let { id -> template.elements.sortedBy { it.zIndex }.indexOfFirst { it.id == id }.takeIf { it >= 0 } }

    private fun changeLayer(delta: Int) {
        val item = selected ?: return
        val ordered = template.elements.sortedBy { it.zIndex }.toMutableList()
        val index = ordered.indexOfFirst { it.id == item.id }
        val target = (index + delta).coerceIn(0, ordered.lastIndex)
        if (index == target) return
        val moved = ordered.removeAt(index)
        ordered.add(target, moved)
        apply(template.copy(elements = ordered.mapIndexed { i, element -> element.copy(zIndex = i + 1) }), selectedId)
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

    private fun nextZ() = ((template.elements.maxOfOrNull { it.zIndex } ?: 0) + 1).coerceAtMost(100)

    private fun OverlayElement.normalized() = copy(
        content = cleanText(content),
        opacity = opacity.coerceIn(OverlayElement.MIN_OPACITY, 1f),
        strokeWidth = strokeWidth.coerceIn(0f, OverlayElement.MAX_STROKE),
        letterSpacing = letterSpacing.coerceIn(OverlayElement.MIN_LETTER_SPACING, OverlayElement.MAX_LETTER_SPACING),
        fontSize = if (isText) fontSize.coerceIn(20f, 180f) else fontSize.coerceIn(64f, 640f),
        scale = scale.coerceIn(OverlayElement.MIN_SCALE, OverlayElement.MAX_SCALE),
        rotation = normalizeRotation(rotation),
    )

    private data class RawTransform(val x: Float, val y: Float, val scale: Float, val rotation: Float)

    companion object {
        const val DEFAULT_FONT = "amelina_script.ttf"
        /** Tamaño inicial de un texto nuevo (en píxeles de un video de 1080 de ancho). */
        const val NEW_TEXT_SIZE = 96f
        private const val SNAP_DISTANCE = 0.018f
        private const val SNAP_DEGREES = 4f
        private const val EDGE = 0.04f
        private val RIGHT_ANGLES = listOf(-180f, -90f, 0f, 90f, 180f)

        /** Máximo 3 renglones y 120 caracteres (lo que admite el servidor). */
        fun cleanText(value: String): String {
            val lines = value.replace("\r", "").split('\n')
            return lines.take(OverlayElement.MAX_TEXT_LINES).joinToString("\n").take(OverlayElement.MAX_TEXT_LENGTH)
        }

        internal fun normalizeRotation(value: Float): Float {
            val wrapped = ((value + 180f) % 360f + 360f) % 360f - 180f
            return if (wrapped == -180f && value > 0f) 180f else wrapped
        }
    }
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
        if (entries.size > 40) entries.removeAt(0)
        index = entries.lastIndex
    }

    fun undo(): OverlayTemplate { if (canUndo) index--; return current }
    fun redo(): OverlayTemplate { if (canRedo) index++; return current }
}
