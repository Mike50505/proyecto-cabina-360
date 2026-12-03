package com.cabina360.operator.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterFrames
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cabina360.operator.data.video.FrameCategory
import com.cabina360.operator.data.video.FrameItem
import com.cabina360.operator.data.video.OverlayAsset
import com.cabina360.operator.data.video.OverlayAssetRepository
import com.cabina360.operator.data.video.DesignAssets
import com.cabina360.operator.data.video.OverlayElement
import com.cabina360.operator.ui.pressable
import com.cabina360.operator.ui.tr
import kotlin.math.roundToInt

/** El editor siempre es oscuro (como Fotos, PicsArt o Canva al editar) para que resalte el diseño. */
internal object EditorColors {
    val Workspace = Color(0xFF0B0B0D)
    val Bar = Color(0xFF161618)
    val Raised = Color(0xFF2C2C2E)
    val Separator = Color(0xFF38383A)
    val Text = Color(0xFFF5F5F7)
    val Muted = Color(0xFFA1A1A6)
    val Accent = Color(0xFF0A84FF)
    val AccentFill = Color(0xFF0071E3)
    val Danger = Color(0xFFFF6961)
}

/** Colores pensados para los marcos incluidos (dorados, champaña, rosas, vino, tricolor…). */
internal val EditorPalette = listOf(
    "#FFFFFF", "#000000", "#F7E7CE", "#D4AF37", "#B8860B", "#C0C0C0", "#F4C2C2", "#FF4FA3", "#E0115F", "#C8102E",
    "#7B1E3A", "#FF9F1C", "#FFD60A", "#9CAF88", "#2E7D32", "#40E0D0", "#1677FF", "#1F3A93", "#B57EDC", "#FFB38A",
)

internal fun hexColor(value: String, fallback: Color = Color.White): Color =
    runCatching { Color(android.graphics.Color.parseColor(value)) }.getOrDefault(fallback)

private fun Color.toHex(): String = String.format("#%06X", toArgb() and 0xFFFFFF)

// ───────────────────────── Barra de herramientas ─────────────────────────

@Composable
internal fun EditorToolButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    active: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
) {
    val tint = when {
        !enabled -> EditorColors.Muted.copy(alpha = 0.4f)
        destructive -> EditorColors.Danger
        active -> EditorColors.Accent
        else -> EditorColors.Text
    }
    Column(
        Modifier.width(64.dp).heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp))
            .pressable(enabled = enabled, onClick = onClick)
            .semantics { selected = active }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Text(label, color = tint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
internal fun PanelHeader(title: String, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = EditorColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Box(
            Modifier.size(44.dp).clip(CircleShape).pressable(onClickLabel = tr("Cerrar panel", "Close panel"), onClick = onClose),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.KeyboardArrowDown, tr("Cerrar panel", "Close panel"), tint = EditorColors.Muted)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = EditorColors.Text, fontSize = 14.sp, modifier = Modifier.width(84.dp))
        val colors = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = EditorColors.Accent,
            inactiveTrackColor = EditorColors.Separator,
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = range,
            colors = colors,
            thumb = { Box(Modifier.size(24.dp).shadow(3.dp, CircleShape).background(Color.White, CircleShape)) },
            track = { sliderState ->
                SliderDefaults.Track(sliderState = sliderState, colors = colors, drawStopIndicator = null, thumbTrackGapSize = 0.dp, modifier = Modifier.height(4.dp))
            },
            modifier = Modifier.weight(1f).semantics { stateDescription = valueLabel; contentDescription = label },
        )
        Text(valueLabel, color = EditorColors.Muted, fontSize = 13.sp, textAlign = TextAlign.End, modifier = Modifier.width(48.dp))
    }
}

// ───────────────────────── Marcos ─────────────────────────

@Composable
internal fun FramesPanel(
    categories: List<FrameCategory>,
    selectedFrame: String,
    initialCategoryId: String,
    onSelect: (String) -> Unit,
    onClose: () -> Unit,
) {
    var categoryId by rememberSaveable(initialCategoryId) { mutableStateOf(initialCategoryId) }
    val category = categories.firstOrNull { it.id == categoryId } ?: categories.firstOrNull()
    Column(Modifier.fillMaxWidth()) {
        PanelHeader(tr("Marcos", "Frames"), onClose)
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(categories, key = { it.id }) { item ->
                val active = item.id == category?.id
                Column(
                    Modifier.clip(RoundedCornerShape(10.dp))
                        .pressable(role = Role.Tab, onClick = { categoryId = item.id })
                        .semantics { selected = active }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        item.label,
                        color = if (active) EditorColors.Text else EditorColors.Muted,
                        fontSize = 14.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    Spacer(Modifier.height(5.dp))
                    Box(Modifier.width(22.dp).height(3.dp).clip(CircleShape).background(if (active) EditorColors.Accent else Color.Transparent))
                }
            }
        }
        if (category == null) return@Column
        val listState = rememberLazyListState()
        LaunchedEffect(category.id) {
            val index = category.frames.indexOfFirst { it.file == selectedFrame }
            listState.scrollToItem(if (index >= 0) index + 1 else 0)
        }
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "none") {
                FrameTile(label = tr("Sin marco", "None"), selected = selectedFrame == "NONE", onClick = { onSelect("NONE") }) {
                    Icon(Icons.Default.Block, null, tint = EditorColors.Muted, modifier = Modifier.size(26.dp))
                }
            }
            items(category.frames, key = { it.file }) { frame ->
                FrameTile(label = frame.label, selected = selectedFrame == frame.file, onClick = { onSelect(frame.file) }) {
                    AssetThumbnail(frame.thumbnailPath, 216, Modifier.fillMaxSize(), ContentScale.FillBounds)
                }
            }
        }
    }
}

@Composable
private fun FrameTile(label: String, selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(9f / 16f).clip(RoundedCornerShape(10.dp))
                .background(backdropBrush(CanvasBackdrop.DARK))
                .border(if (selected) BorderStroke(2.5.dp, EditorColors.Accent) else BorderStroke(1.dp, EditorColors.Separator), RoundedCornerShape(10.dp))
                .pressable(onClickLabel = label, onClick = onClick)
                .semantics { this.selected = selected; contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            content()
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(5.dp).size(20.dp).background(EditorColors.AccentFill, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
            }
        }
        Text(
            label,
            color = if (selected) EditorColors.Text else EditorColors.Muted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 5.dp),
        )
    }
}

// ───────────────────────── Stickers ─────────────────────────

@Composable
internal fun StickersPanel(stickers: List<OverlayAsset>, onPick: (String) -> Unit, onClose: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        PanelHeader("Stickers", onClose)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(68.dp),
            modifier = Modifier.fillMaxWidth().height(196.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(stickers, key = { it.id }) { sticker ->
                Box(
                    Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(EditorColors.Raised)
                        .pressable(onClickLabel = sticker.label, onClick = { onPick(sticker.id) })
                        .semantics { contentDescription = sticker.label }
                        .padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    sticker.path?.let { AssetThumbnail(it, 160, Modifier.fillMaxSize()) }
                }
            }
        }
    }
}

// ───────────────────────── Capas ─────────────────────────

@Composable
internal fun LayersPanel(
    state: DesignEditorState,
    assets: DesignAssets,
    onSelect: (String) -> Unit,
    onOpenFrames: () -> Unit,
    onClose: () -> Unit,
) {
    val layers = state.template.elements.sortedByDescending { it.zIndex }
    Column(Modifier.fillMaxWidth()) {
        PanelHeader(tr("Capas", "Layers"), onClose)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 252.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
            itemsIndexed(layers, key = { _, item -> item.id }) { index, element ->
                val name = if (element.isText) {
                    element.content.lineSequence().first().ifBlank { tr("Texto", "Text") }
                } else {
                    assets.stickers.firstOrNull { it.id == element.asset }?.label ?: OverlayAssetRepository.stickerLabel(element.asset)
                }
                LayerRow(
                    title = name,
                    subtitle = if (element.isText) tr("Texto", "Text") else "Sticker",
                    selected = element.id == state.selectedId,
                    onClick = { onSelect(element.id) },
                    preview = {
                        if (element.isText) {
                            val family = rememberAssetFontFamily(element.font)
                            Text("Aa", color = hexColor(element.color), fontFamily = family, fontSize = 18.sp, maxLines = 1)
                        } else {
                            AssetThumbnail("design/stickers/${element.asset}", 96, Modifier.fillMaxSize().padding(4.dp))
                        }
                    },
                    trailing = {
                        LayerArrow(Icons.Default.KeyboardArrowUp, tr("Subir capa", "Move layer up"), enabled = index > 0) { state.moveLayer(element.id, 1) }
                        LayerArrow(Icons.Default.KeyboardArrowDown, tr("Bajar capa", "Move layer down"), enabled = index < layers.lastIndex) { state.moveLayer(element.id, -1) }
                    },
                )
            }
            item(key = "frame") {
                val frame = state.template.frameAsset
                val name = if (frame == "NONE") tr("Sin marco", "No frame") else {
                    assets.frameCategories.asSequence().flatMap { it.frames.asSequence() }
                        .firstOrNull { it.file == frame }?.label ?: com.cabina360.operator.data.video.FrameCatalog.label(frame)
                }
                LayerRow(
                    title = name,
                    subtitle = tr("Marco · siempre al fondo", "Frame · always at the back"),
                    selected = false,
                    onClick = onOpenFrames,
                    preview = {
                        if (frame == "NONE") {
                            Icon(Icons.Default.FilterFrames, null, tint = EditorColors.Muted, modifier = Modifier.size(20.dp))
                        } else {
                            AssetThumbnail(FrameItem(frame, "").thumbnailPath, 96, Modifier.fillMaxSize(), ContentScale.FillBounds)
                        }
                    },
                    trailing = {},
                )
            }
            if (layers.isEmpty()) {
                item(key = "empty") {
                    Text(
                        tr("Todavía no hay textos ni stickers.", "No text or stickers yet."),
                        color = EditorColors.Muted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LayerRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    preview: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .background(if (selected) EditorColors.Accent.copy(alpha = 0.16f) else Color.Transparent)
            .pressable(onClick = onClick)
            .semantics { this.selected = selected }
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(32.dp).height(44.dp).clip(RoundedCornerShape(6.dp)).background(backdropBrush(CanvasBackdrop.DARK)),
            contentAlignment = Alignment.Center,
        ) { preview() }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, color = EditorColors.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = EditorColors.Muted, fontSize = 12.sp, maxLines = 1)
        }
        Row { trailing() }
    }
}

@Composable
private fun LayerArrow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).pressable(enabled = enabled, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = if (enabled) EditorColors.Text else EditorColors.Muted.copy(alpha = 0.35f))
    }
}

// ───────────────────────── Fuente y color ─────────────────────────

@Composable
internal fun FontStrip(fonts: List<OverlayAsset>, selected: String, onPick: (String) -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) {
        val index = fonts.indexOfFirst { it.id == selected }
        if (index > 0) listState.scrollToItem((index - 1).coerceAtLeast(0))
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(fonts, key = { it.id }) { font ->
            val active = font.id == selected
            val family = rememberAssetFontFamily(font.id)
            Box(
                Modifier.height(48.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (active) EditorColors.Accent.copy(alpha = 0.18f) else EditorColors.Raised)
                    .border(if (active) BorderStroke(2.dp, EditorColors.Accent) else BorderStroke(0.dp, Color.Transparent), RoundedCornerShape(12.dp))
                    .pressable(onClickLabel = font.label, onClick = { onPick(font.id) })
                    .semantics { this.selected = active; contentDescription = font.label }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(font.label, color = EditorColors.Text, fontFamily = family, fontSize = 17.sp, maxLines = 1)
            }
        }
    }
}

/**
 * Fila de colores: opcional "ninguno", color libre (arcoíris) y la paleta. El color libre abre una
 * barra de tonos que se puede arrastrar.
 */
@Composable
internal fun ColorRow(
    selected: String?,
    onPick: (String) -> Unit,
    onPreview: ((String) -> Unit)? = null,
    onPreviewFinished: (() -> Unit)? = null,
    noneLabel: String? = null,
    onNone: (() -> Unit)? = null,
) {
    var showHue by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (noneLabel != null && onNone != null) {
                item(key = "none") {
                    Swatch(selected == null, noneLabel, onNone) {
                        Box(Modifier.fillMaxSize().background(EditorColors.Raised), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Block, null, tint = EditorColors.Muted, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            item(key = "custom") {
                Swatch(showHue, tr("Otro color", "Custom color"), { showHue = !showHue }) {
                    Box(Modifier.fillMaxSize().background(Brush.sweepGradient(HUE_COLORS)))
                }
            }
            items(EditorPalette, key = { it }) { hex ->
                Swatch(selected.equals(hex, ignoreCase = true), hex, { onPick(hex) }) {
                    Box(Modifier.fillMaxSize().background(hexColor(hex)))
                }
            }
        }
        if (showHue) {
            HueBar(
                onHue = { color -> (onPreview ?: onPick)(color.toHex()) },
                onFinished = { onPreviewFinished?.invoke() },
            )
        }
    }
}

@Composable
private fun Swatch(active: Boolean, label: String, onClick: () -> Unit, fill: @Composable () -> Unit) {
    Box(
        Modifier.size(44.dp)
            .border(if (active) BorderStroke(2.5.dp, EditorColors.Accent) else BorderStroke(0.dp, Color.Transparent), CircleShape)
            .padding(4.dp)
            .clip(CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
            .pressable(onClickLabel = label, onClick = onClick)
            .semantics { selected = active; contentDescription = label },
    ) { fill() }
}

private val HUE_COLORS = listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)

@Composable
private fun HueBar(onHue: (Color) -> Unit, onFinished: () -> Unit) {
    var position by remember { mutableStateOf(0f) }
    fun colorAt(fraction: Float) = Color.hsv((fraction.coerceIn(0f, 1f) * 360f).coerceAtMost(359f), 0.85f, 0.95f)
    val hueLabel = tr("Barra de tonos", "Hue bar")
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.horizontalGradient(HUE_COLORS))
            .semantics { contentDescription = hueLabel }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    position = offset.x / size.width
                    onHue(colorAt(position)); onFinished()
                }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = onFinished,
                    onDragCancel = onFinished,
                ) { change, _ ->
                    position = change.position.x / size.width
                    onHue(colorAt(position))
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val x = position.coerceIn(0f, 1f) * size.width
            drawCircle(Color.White, radius = size.height / 2.4f, center = androidx.compose.ui.geometry.Offset(x.coerceIn(size.height / 2, size.width - size.height / 2), size.height / 2), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
        }
    }
}

// ───────────────────────── Escribir texto ─────────────────────────

internal data class TextDraft(val editingId: String?, val value: TextFieldValue, val font: String, val color: String) {
    companion object {
        fun new() = TextDraft(null, TextFieldValue(""), DesignEditorState.DEFAULT_FONT, "#FFFFFF")
        fun of(element: OverlayElement) = TextDraft(element.id, TextFieldValue(element.content, TextRange(element.content.length)), element.font, element.color)
    }
}

/** Pantalla para escribir (como en Instagram o PicsArt): texto grande al centro, fuentes y colores sobre el teclado. */
@Composable
internal fun TextEntryOverlay(
    draft: TextDraft,
    fonts: List<OverlayAsset>,
    onChange: (TextDraft) -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val family = rememberAssetFontFamily(draft.font)
    val fieldLabel = tr("Texto", "Text")
    Box(
        Modifier.fillMaxSize().background(EditorColors.Workspace.copy(alpha = 0.95f)).pointerInput(Unit) { detectTapGestures { } },
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).pressable(onClick = onCancel).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text(tr("Cancelar", "Cancel"), color = EditorColors.Text, fontSize = 16.sp)
                }
                Spacer(Modifier.weight(1f))
                Text("${draft.value.text.length}/${OverlayElement.MAX_TEXT_LENGTH}", color = EditorColors.Muted, fontSize = 12.sp)
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(18.dp)).background(EditorColors.AccentFill)
                        .pressable(onClick = onDone).padding(horizontal = 18.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(tr("Listo", "Done"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                val style = TextStyle(color = hexColor(draft.color), fontFamily = family, fontSize = 34.sp, textAlign = TextAlign.Center)
                BasicTextField(
                    value = draft.value,
                    onValueChange = { value ->
                        val clean = DesignEditorState.cleanText(value.text)
                        val selection = TextRange(value.selection.start.coerceAtMost(clean.length), value.selection.end.coerceAtMost(clean.length))
                        onChange(draft.copy(value = value.copy(text = clean, selection = selection)))
                    },
                    textStyle = style,
                    cursorBrush = SolidColor(EditorColors.Accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = fieldLabel },
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.Center) {
                            if (draft.value.text.isEmpty()) Text(tr("Escribe aquí", "Type here"), style = style.copy(color = Color.White.copy(alpha = 0.35f)))
                            inner()
                        }
                    },
                )
            }
            Text(
                tr("Hasta 3 renglones. Usa Enter para bajar de renglón.", "Up to 3 lines. Press Enter for a new line."),
                color = EditorColors.Muted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            )
            ColorRow(selected = draft.color, onPick = { onChange(draft.copy(color = it)) })
            FontStrip(fonts, draft.font) { onChange(draft.copy(font = it)) }
        }
    }
}

internal fun percent(value: Float) = "${(value * 100).roundToInt()} %"
