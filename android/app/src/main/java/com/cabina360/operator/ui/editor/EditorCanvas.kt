package com.cabina360.operator.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cabina360.operator.data.video.OverlayAssetCache
import com.cabina360.operator.data.video.OverlayElement
import com.cabina360.operator.data.video.OverlayRenderer
import com.cabina360.operator.ui.tr
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Fondo de prueba del lienzo: los marcos dorados se ven mejor en oscuro y los oscuros en claro. */
internal enum class CanvasBackdrop { DARK, LIGHT }

private enum class Handle { DELETE, TRANSFORM }

/**
 * Lienzo 9:16 con el diseño. Gestos (como en PicsArt/Canva):
 * - tocar un objeto lo selecciona; tocar un texto ya seleccionado abre su edición;
 * - arrastrar mueve, pellizcar con dos dedos cambia tamaño y giro;
 * - asa ↘ de la esquina: tamaño y giro con un solo dedo; asa ✕: eliminar;
 * - tocar el fondo quita la selección.
 */
@Composable
internal fun EditorCanvas(
    state: DesignEditorState,
    backdrop: CanvasBackdrop,
    onEditText: (OverlayElement) -> Unit,
    onBackgroundTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cache = rememberOverlayCache()
    val loaded by rememberDesignAssets(state.template, cache)
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val latestEdit by rememberUpdatedState(onEditText)
    val latestBackgroundTap by rememberUpdatedState(onBackgroundTap)
    val canvasLabel = tr("Lienzo del diseño, 9:16", "Design canvas, 9:16")

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val ratio = 9f / 16f
        val canvasWidth = minOf(maxWidth, maxHeight * ratio)
        val canvasHeight = canvasWidth / ratio
        val widthPx = with(density) { canvasWidth.toPx() }
        val heightPx = with(density) { canvasHeight.toPx() }
        val handleRadius = with(density) { 24.dp.toPx() }
        val minTouch = with(density) { 44.dp.toPx() }

        Box(
            Modifier.size(canvasWidth, canvasHeight)
                .shadow(18.dp, RoundedCornerShape(6.dp))
                .clip(RoundedCornerShape(6.dp))
                .background(backdropBrush(backdrop))
                .semantics { contentDescription = canvasLabel }
                .pointerInput(widthPx, heightPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val start = down.position
                        val selected = state.selected
                        val selectedBox = selected?.let { OverlayRenderer.elementBox(it, widthPx, cache) }
                        val handle = if (selected != null && selectedBox != null) {
                            val corners = OverlayRenderer.corners(selected, selectedBox, widthPx, heightPx)
                            when {
                                distance(start, corners[2]) <= handleRadius -> Handle.TRANSFORM
                                distance(start, corners[0]) <= handleRadius -> Handle.DELETE
                                else -> null
                            }
                        } else null

                        when (handle) {
                            Handle.DELETE -> {
                                down.consume()
                                if (waitForRelease(touchSlop)) state.deleteSelected()
                            }
                            Handle.TRANSFORM -> {
                                val element = requireNotNull(selected)
                                val center = Offset(element.x * widthPx, element.y * heightPx)
                                val startVector = start - center
                                val startDistance = startVector.getDistance().coerceAtLeast(1f)
                                val startAngle = Math.toDegrees(atan2(startVector.y, startVector.x).toDouble()).toFloat()
                                state.beginGesture(element.id)
                                down.consume()
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    val vector = change.position - center
                                    val angle = Math.toDegrees(atan2(vector.y, vector.x).toDouble()).toFloat()
                                    state.setHandleTransform(
                                        scale = element.scale * vector.getDistance() / startDistance,
                                        rotation = element.rotation + (angle - startAngle),
                                    )
                                    change.consume()
                                }
                                state.endGesture()
                            }
                            null -> {
                                val target = hitTest(state, cache, widthPx, heightPx, start, minTouch)
                                val wasSelected = target != null && target.id == state.selectedId
                                // Sin objeto debajo del dedo, dos dedos siguen moviendo el seleccionado.
                                val moving = target ?: state.selected
                                if (moving != null) state.beginGesture(moving.id)
                                var dragged = false
                                var travelled = Offset.Zero
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.changes.none { it.pressed }) break
                                    val multiTouch = event.changes.count { it.pressed } > 1
                                    travelled += event.calculatePan()
                                    if (!dragged && (travelled.getDistance() > touchSlop || multiTouch)) dragged = true
                                    if (dragged && moving != null && (target != null || multiTouch)) {
                                        val pan = event.calculatePan()
                                        state.transformSelected(
                                            pan.x / widthPx,
                                            pan.y / heightPx,
                                            event.calculateZoom(),
                                            event.calculateRotation(),
                                        )
                                        event.changes.forEach(PointerInputChange::consume)
                                    }
                                }
                                if (moving != null) state.endGesture()
                                if (!dragged) {
                                    when {
                                        target == null -> {
                                            state.select(null)
                                            latestBackgroundTap()
                                        }
                                        wasSelected && target.isText -> latestEdit(target)
                                        else -> state.select(target.id)
                                    }
                                }
                            }
                        }
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                @Suppress("UNUSED_EXPRESSION") loaded
                drawIntoCanvas { canvas ->
                    OverlayRenderer.draw(canvas.nativeCanvas, state.template, size.width, size.height, cache, blocking = false)
                }
                val guide = Color(0xFFFF2D92)
                val selected = state.selected
                if (selected != null && state.snapX) {
                    drawLine(guide, Offset(selected.x * size.width, 0f), Offset(selected.x * size.width, size.height), 1.dp.toPx())
                }
                if (selected != null && state.snapY) {
                    drawLine(guide, Offset(0f, selected.y * size.height), Offset(size.width, selected.y * size.height), 1.dp.toPx())
                }
                if (selected != null) {
                    OverlayRenderer.elementBox(selected, size.width, cache)?.let { box ->
                        val corners = OverlayRenderer.corners(selected, box, size.width, size.height)
                        val path = Path().apply {
                            moveTo(corners[0].first, corners[0].second)
                            corners.drop(1).forEach { (x, y) -> lineTo(x, y) }
                            close()
                        }
                        drawPath(path, Color.Black.copy(alpha = 0.45f), style = Stroke(3.dp.toPx()))
                        drawPath(path, Color.White, style = Stroke(1.5.dp.toPx(), pathEffect = if (state.snapRotation) PathEffect.dashPathEffect(floatArrayOf(12f, 8f)) else null))
                    }
                }
            }

            if (state.template.isEmpty) {
                Text(
                    tr("Elige un marco o agrega\ntextos y stickers", "Pick a frame or add\ntext and stickers"),
                    color = if (backdrop == CanvasBackdrop.DARK) Color.White.copy(alpha = 0.7f) else Color.Black.copy(alpha = 0.6f),
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            }

            state.selected?.let { selected ->
                // Se vuelve a calcular cuando termina de cargar el sticker (antes no tiene tamaño).
                @Suppress("UNUSED_EXPRESSION") loaded
                OverlayRenderer.elementBox(selected, widthPx, cache)?.let { box ->
                    val corners = OverlayRenderer.corners(selected, box, widthPx, heightPx)
                    CanvasHandle(corners[0], Icons.Default.Close, Color(0xFF1C1C1E))
                    CanvasHandle(corners[2], Icons.Default.OpenInFull, Color(0xFF0071E3))
                }
                if (state.snapRotation || state.snapX || state.snapY) {
                    Text(
                        if (state.snapRotation) "${selected.rotation.roundToInt()}°" else tr("Centrado", "Centered"),
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
                            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/** Asa visual en una esquina (el toque lo maneja el lienzo, así siempre gana el objeto correcto). */
@Composable
private fun CanvasHandle(position: Pair<Float, Float>, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color) {
    val density = LocalDensity.current
    val half = with(density) { 14.dp.toPx() }
    Box(
        Modifier.offset { IntOffset((position.first - half).roundToInt(), (position.second - half).roundToInt()) }
            .size(28.dp)
            .shadow(4.dp, CircleShape)
            .background(color, CircleShape)
            .border(1.5.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
    }
}

private fun hitTest(
    state: DesignEditorState,
    cache: OverlayAssetCache,
    width: Float,
    height: Float,
    point: Offset,
    minTouch: Float,
): OverlayElement? {
    // El seleccionado tiene prioridad (para poder moverlo aunque otro lo tape un poco).
    val ordered = state.template.elements.sortedByDescending { it.zIndex }.sortedByDescending { it.id == state.selectedId }
    return ordered.firstOrNull { element ->
        val box = OverlayRenderer.elementBox(element, width, cache) ?: return@firstOrNull false
        val smallest = minOf(box.width, box.height) * element.scale
        val slop = max(8f, (minTouch - smallest) / 2f)
        OverlayRenderer.contains(element, box, width, height, point.x, point.y, slop)
    }
}

/** `true` si se levantó el dedo sin arrastrar (toque). */
private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.waitForRelease(touchSlop: Float): Boolean {
    var travelled = 0f
    while (true) {
        val event = awaitPointerEvent()
        event.changes.forEach { travelled += it.positionChange().getDistance(); it.consume() }
        if (event.changes.none { it.pressed }) return travelled <= touchSlop
    }
}

private fun distance(a: Offset, b: Pair<Float, Float>) = hypot(a.x - b.first, a.y - b.second)

internal fun backdropBrush(backdrop: CanvasBackdrop): Brush = when (backdrop) {
    CanvasBackdrop.DARK -> Brush.verticalGradient(listOf(Color(0xFF4A4A50), Color(0xFF2A2A2E), Color(0xFF1A1A1D)))
    CanvasBackdrop.LIGHT -> Brush.verticalGradient(listOf(Color(0xFFF5F5F7), Color(0xFFE2E2E7), Color(0xFFD1D1D6)))
}
