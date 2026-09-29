@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.cabina360.operator.ui.editor

import com.cabina360.operator.ui.tr

import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cabina360.operator.data.video.DesignAssets
import com.cabina360.operator.data.video.OverlayAssetRepository
import com.cabina360.operator.data.video.OverlayElement
import com.cabina360.operator.data.video.OverlayTemplate
import kotlin.math.roundToInt

private enum class AssetPanel { NONE, STICKERS, FRAMES }

@Composable
fun VisualDesignEditor(
    template: OverlayTemplate,
    onTemplateChange: (OverlayTemplate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestCallback by rememberUpdatedState(onTemplateChange)
    val state = remember { DesignEditorState(template) { latestCallback(it) } }
    val context = LocalContext.current
    val assets = remember(context) { OverlayAssetRepository.load(context) }
    val haptics = LocalHapticFeedback.current
    var panel by remember { mutableStateOf(AssetPanel.NONE) }

    LaunchedEffect(state.snapX, state.snapY) {
        if (state.snapX || state.snapY) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    Column(modifier.fillMaxSize().padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Diseño", "Design"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(tr("Toca un objeto y usa uno o dos dedos.", "Tap an object and use one or two fingers."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = state::undo, enabled = state.canUndo) {
                Icon(Icons.AutoMirrored.Filled.Undo, "Deshacer")
            }
            IconButton(onClick = state::redo, enabled = state.canRedo) {
                Icon(Icons.AutoMirrored.Filled.Redo, "Rehacer")
            }
        }

        EditorCanvas(state, Modifier.weight(1f).fillMaxWidth())

        if (state.selected == null && panel == AssetPanel.NONE) {
            MainTools(
                onText = { state.addText() },
                onStickers = { panel = AssetPanel.STICKERS },
                onFrames = { panel = AssetPanel.FRAMES },
            )
        } else if (panel == AssetPanel.STICKERS) {
            StickerSelector(assets, onClose = { panel = AssetPanel.NONE }) { asset ->
                state.addSticker(asset)
                panel = AssetPanel.NONE
            }
        } else if (panel == AssetPanel.FRAMES) {
            FrameSelector(assets, state.template.frameAsset, onClose = { panel = AssetPanel.NONE }) { asset ->
                state.setFrame(asset)
                panel = AssetPanel.NONE
                state.select(null)
            }
        } else {
            SelectedElementPanel(state, assets, onClose = { state.select(null) })
        }
    }
}

@Composable
fun VisualTemplateOverlay(template: OverlayTemplate, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier) {
        val canvasWidth = constraints.maxWidth.toFloat()
        val canvasHeight = constraints.maxHeight.toFloat()
        template.elements.sortedBy { it.zIndex }.forEach { element ->
            ReadOnlyOverlayItem(element, canvasWidth, canvasHeight)
        }
        FramePreview(template.frameAsset)
    }
}

@Composable
private fun ReadOnlyOverlayItem(element: OverlayElement, canvasWidth: Float, canvasHeight: Float) {
    val density = LocalDensity.current
    val fontSize = with(density) { (canvasWidth * element.fontSize / 1080f).toSp() }
    val assetWidth = with(density) { (canvasWidth * element.fontSize / 1080f).toDp() }
    Box(
        Modifier.normalizedPosition(element.x, element.y, canvasWidth, canvasHeight)
            .graphicsLayer {
                scaleX = element.scale
                scaleY = element.scale
                rotationZ = element.rotation
                transformOrigin = TransformOrigin.Center
            },
        contentAlignment = Alignment.Center,
    ) {
        if (element.type == "TEXT") {
            Text(
                element.content,
                color = safeColor(element.color),
                fontFamily = assetFontFamily(element.font),
                fontWeight = if (element.font == "CONDENSED") FontWeight.Black else FontWeight.SemiBold,
                fontSize = fontSize,
                textAlign = when (element.alignment) { "LEFT" -> TextAlign.Left; "RIGHT" -> TextAlign.Right; else -> TextAlign.Center },
                maxLines = 3,
            )
        } else {
            StickerImage(element.asset, assetWidth)
        }
    }
}

@Composable
private fun EditorCanvas(state: DesignEditorState, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        val ratio = when (state.template.aspectRatio) {
            "16:9" -> 16f / 9f
            "1:1" -> 1f
            else -> 9f / 16f
        }
        BoxWithConstraints(
            Modifier.fillMaxHeight().widthIn(max = 520.dp).aspectRatio(ratio)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF17141F))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
        ) {
            val canvasWidth = constraints.maxWidth.toFloat()
            val canvasHeight = constraints.maxHeight.toFloat()
            Canvas(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { state.select(null) } }) {
                drawRect(Color(0xFF252030))
                drawCircle(Color(0xFF302944), radius = size.minDimension * 0.32f, center = center)
                if (state.snapX) drawLine(Color(0xFFFF4FA3), start = androidx.compose.ui.geometry.Offset(state.selected?.x.orZero() * size.width, 0f), end = androidx.compose.ui.geometry.Offset(state.selected?.x.orZero() * size.width, size.height), strokeWidth = 1.5.dp.toPx())
                if (state.snapY) drawLine(Color(0xFFFF4FA3), start = androidx.compose.ui.geometry.Offset(0f, state.selected?.y.orZero() * size.height), end = androidx.compose.ui.geometry.Offset(size.width, state.selected?.y.orZero() * size.height), strokeWidth = 1.5.dp.toPx())
            }
            Text("ÁREA DEL VIDEO", color = Color.White.copy(alpha = 0.16f), style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.Center))
            state.template.elements.sortedBy { it.zIndex }.forEach { element ->
                OverlayItem(element, element.id == state.selectedId, canvasWidth, canvasHeight, state)
            }
            FramePreview(state.template.frameAsset)
        }
    }
}

@Composable
private fun OverlayItem(
    element: OverlayElement,
    selected: Boolean,
    canvasWidth: Float,
    canvasHeight: Float,
    state: DesignEditorState,
) {
    val selection = if (selected) Modifier.border(1.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(5.dp)) else Modifier
    val density = LocalDensity.current
    val fontSize = with(density) { (canvasWidth * element.fontSize / 1080f).toSp() }
    val assetWidth = with(density) { (canvasWidth * element.fontSize / 1080f).toDp() }
    Box(
        Modifier.normalizedPosition(element.x, element.y, canvasWidth, canvasHeight)
            .graphicsLayer {
                scaleX = element.scale
                scaleY = element.scale
                rotationZ = element.rotation
                transformOrigin = TransformOrigin.Center
            }
            .then(selection)
            .padding(horizontal = 7.dp, vertical = 4.dp)
            .pointerInput(element.id, canvasWidth, canvasHeight) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    state.beginGesture(element.id)
                    do {
                        val event = awaitPointerEvent()
                        val pan = event.calculatePan()
                        state.transformSelected(
                            pan.x / canvasWidth,
                            pan.y / canvasHeight,
                            event.calculateZoom(),
                            event.calculateRotation(),
                        )
                        event.changes.forEach { if (it.pressed) it.consume() }
                    } while (event.changes.any { it.pressed })
                    state.endGesture()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (element.type == "TEXT") {
            Text(
                element.content,
                color = safeColor(element.color),
                fontFamily = assetFontFamily(element.font),
                fontWeight = if (element.font == "CONDENSED") FontWeight.Black else FontWeight.SemiBold,
                fontSize = fontSize,
                textAlign = when (element.alignment) { "LEFT" -> TextAlign.Left; "RIGHT" -> TextAlign.Right; else -> TextAlign.Center },
                maxLines = 3,
            )
        } else {
            StickerImage(element.asset, assetWidth)
        }
    }
}

private fun Modifier.normalizedPosition(x: Float, y: Float, width: Float, height: Float) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(placeable.width, placeable.height) {
        placeable.placeRelative(
            (x * width - placeable.width / 2f).roundToInt(),
            (y * height - placeable.height / 2f).roundToInt(),
        )
    }
}

@Composable
private fun MainTools(onText: () -> Unit, onStickers: () -> Unit, onFrames: () -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), tonalElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            ToolButton(tr("Texto", "Text"), Icons.Default.TextFields, onText)
            ToolButton("Stickers", Icons.Default.Stars, onStickers)
            ToolButton(tr("Marcos", "Frames"), Icons.Default.Layers, onFrames)
        }
    }
}

@Composable
private fun ToolButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    TextButton(onClick) { Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.size(6.dp)); Text(label) }
}

@Composable
private fun SelectedElementPanel(state: DesignEditorState, assets: DesignAssets, onClose: () -> Unit) {
    val element = state.selected ?: return
    Surface(shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), tonalElevation = 4.dp) {
        LazyColumn(Modifier.fillMaxWidth().height(230.dp).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (element.type == "TEXT") tr("Editar texto", "Edit text") else tr("Editar sticker", "Edit sticker"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClose) { Text(tr("Listo", "Done")) }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    AssistChip(state::duplicateSelected, { Text(tr("Duplicar", "Duplicate")) }, leadingIcon = { Icon(Icons.Default.ContentCopy, null, Modifier.size(17.dp)) })
                    AssistChip(state::sendBackward, { Text(tr("Atrás", "Back")) })
                    AssistChip(state::bringForward, { Text(tr("Frente", "Front")) })
                    IconButton(state::deleteSelected) { Icon(Icons.Default.DeleteOutline, "Eliminar", tint = MaterialTheme.colorScheme.error) }
                }
            }
            if (element.type == "TEXT") {
                item {
                    OutlinedTextField(
                        value = element.content,
                        onValueChange = { value -> state.updateSelected { it.copy(content = value.take(120)) } },
                        label = { Text(tr("Contenido", "Content")) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(assets.fonts, key = { it.id }) { font ->
                            FilterChip(
                                selected = element.font == font.id,
                                onClick = { state.updateSelected { it.copy(font = font.id) } },
                                label = { Text(font.label, fontFamily = assetFontFamily(font.id)) },
                            )
                        }
                    }
                }
                item { EditorSlider(tr("Tamaño", "Size"), element.fontSize, 20f..180f, "${element.fontSize.toInt()}") { value -> state.updateSelected { it.copy(fontSize = value) } } }
                item { ColorTools(element.color) { color -> state.updateSelected { it.copy(color = color) } } }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("LEFT" to "Izq.", "CENTER" to "Centro", "RIGHT" to "Der.").forEach { (value, label) ->
                            FilterChip(element.alignment == value, { state.updateSelected { it.copy(alignment = value) } }, { Text(label) })
                        }
                    }
                }
            } else {
                item { EditorSlider(tr("Tamaño", "Size"), element.scale, 0.2f..4f, "${(element.scale * 100).toInt()}%") { value -> state.updateSelected { it.copy(scale = value) } } }
                item { EditorSlider(tr("Rotación", "Rotation"), element.rotation, -180f..180f, "${element.rotation.toInt()}°") { value -> state.updateSelected { it.copy(rotation = value) } } }
            }
        }
    }
}

@Composable
private fun EditorSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, onValue: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(label); Text(shown, color = MaterialTheme.colorScheme.primary) }
        Slider(value, onValue, valueRange = range)
    }
}

@Composable
private fun ColorTools(selected: String, onColor: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf("#FFFFFF", "#171717", "#FF3B30", "#1677FF", "#FFD60A", "#22A447", "#FF4FA3").forEach { hex ->
            Surface(
                onClick = { onColor(hex) },
                modifier = Modifier.size(34.dp),
                shape = RoundedCornerShape(50),
                color = safeColor(hex),
                border = androidx.compose.foundation.BorderStroke(if (selected == hex) 3.dp else 1.dp, if (selected == hex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
            ) {}
        }
    }
}

@Composable
private fun StickerSelector(assets: DesignAssets, onClose: () -> Unit, onSticker: (String) -> Unit) {
    Surface(shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), tonalElevation = 4.dp) {
        Column(Modifier.fillMaxWidth().height(250.dp).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Stickers incluidos", "Included stickers"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClose) { Text(tr("Cerrar", "Close")) }
            }
            LazyVerticalGrid(GridCells.Fixed(4), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(assets.stickers, key = { it.id }) { sticker ->
                    Surface(onClick = { onSticker(sticker.id) }, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            sticker.path?.let { AssetImage(it, Modifier.size(54.dp)) }
                            Text(sticker.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FrameSelector(assets: DesignAssets, selected: String, onClose: () -> Unit, onFrame: (String) -> Unit) {
    Surface(shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), tonalElevation = 4.dp) {
        Column(Modifier.fillMaxWidth().height(190.dp).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Marcos", "Frames"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClose) { Text(tr("Cerrar", "Close")) }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(assets.frames, key = { it.id }) { frame ->
                    Surface(
                        onClick = { onFrame(frame.id) },
                        modifier = Modifier.size(width = 90.dp, height = 105.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = if (selected == frame.id) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                    ) {
                        Box(Modifier.fillMaxSize().padding(6.dp), contentAlignment = Alignment.Center) {
                            FramePreview(frame.id)
                            Text(frame.label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.BottomCenter))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FramePreview(asset: String) {
    if (asset == "NONE") return
    AssetImage("design/frames/$asset", Modifier.fillMaxSize(), ContentScale.FillBounds)
}

private fun Float?.orZero() = this ?: 0f
private fun safeColor(value: String) = runCatching { Color(AndroidColor.parseColor(value)) }.getOrDefault(Color.White)
@Composable
private fun assetFontFamily(id: String): FontFamily {
    val context = LocalContext.current
    return remember(id) {
        when (id) {
            "SERIF" -> FontFamily.Serif
            "MONOSPACE" -> FontFamily.Monospace
            "CURSIVE" -> FontFamily.Cursive
            "SANS", "CONDENSED" -> FontFamily.SansSerif
            else -> runCatching {
                FontFamily(Typeface.createFromAsset(context.assets, "design/fonts/$id"))
            }.getOrDefault(FontFamily.SansSerif)
        }
    }
}

@Composable
private fun StickerImage(asset: String, width: androidx.compose.ui.unit.Dp) {
    AssetImage("design/stickers/$asset", Modifier.width(width))
}

@Composable
private fun AssetImage(path: String, modifier: Modifier, contentScale: ContentScale = ContentScale.Fit) {
    val context = LocalContext.current
    val bitmap: ImageBitmap? = remember(path) {
        runCatching { context.assets.open(path).use { BitmapFactory.decodeStream(it).asImageBitmap() } }.getOrNull()
    }
    bitmap?.let {
        Image(bitmap = it, contentDescription = null, modifier = modifier.aspectRatio(it.width.toFloat() / it.height), contentScale = contentScale)
    }
}
