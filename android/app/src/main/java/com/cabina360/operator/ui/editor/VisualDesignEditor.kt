package com.cabina360.operator.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.FilterFrames
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.FlipToBack
import androidx.compose.material.icons.filled.FlipToFront
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cabina360.operator.data.video.FrameCatalog
import com.cabina360.operator.data.video.OverlayAssetRepository
import com.cabina360.operator.data.video.OverlayElement
import com.cabina360.operator.data.video.OverlayTemplate
import com.cabina360.operator.ui.pressable
import com.cabina360.operator.ui.theme.CabinaTheme
import com.cabina360.operator.ui.tr
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private enum class MainTool { FRAMES, STICKERS, LAYERS }

private enum class ElementTool { EDIT, FONT, COLOR, STROKE, BACKGROUND, SHADOW, FORMAT, ADJUST, FLIP, OPACITY, LAYER, DUPLICATE, DELETE }

private val TEXT_TOOLS = listOf(
    ElementTool.EDIT, ElementTool.FONT, ElementTool.COLOR, ElementTool.STROKE, ElementTool.BACKGROUND,
    ElementTool.SHADOW, ElementTool.FORMAT, ElementTool.OPACITY, ElementTool.LAYER, ElementTool.DUPLICATE, ElementTool.DELETE,
)
private val STICKER_TOOLS = listOf(
    ElementTool.ADJUST, ElementTool.FLIP, ElementTool.OPACITY, ElementTool.LAYER, ElementTool.DUPLICATE, ElementTool.DELETE,
)

/** Herramientas que abren un panel (el resto actúa al tocarlas). */
private val PANEL_TOOLS = setOf(ElementTool.FONT, ElementTool.COLOR, ElementTool.STROKE, ElementTool.BACKGROUND, ElementTool.FORMAT, ElementTool.ADJUST, ElementTool.OPACITY, ElementTool.LAYER)

/**
 * Editor del diseño que se pone encima de cada video, al estilo de PicsArt o Canva:
 * lienzo al centro, herramientas abajo y paneles que suben sobre ellas.
 *
 * Los cambios se aplican al momento ([onTemplateChange]); "✕" los descarta y "Listo" los conserva.
 */
@Composable
fun VisualDesignEditor(
    template: OverlayTemplate,
    onTemplateChange: (OverlayTemplate) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    eventTypeCode: String? = null,
) {
    CabinaTheme(dark = true) {
        LightSystemBars()
        EditorContent(template, onTemplateChange, onClose, eventTypeCode, modifier)
    }
}

/** Íconos claros en la barra de estado y de navegación mientras el editor (oscuro) está abierto. */
@Composable
private fun LightSystemBars() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.parent as? DialogWindowProvider)?.window ?: view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previousStatus = controller?.isAppearanceLightStatusBars
        val previousNavigation = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            previousStatus?.let { controller.isAppearanceLightStatusBars = it }
            previousNavigation?.let { controller.isAppearanceLightNavigationBars = it }
        }
    }
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun EditorContent(
    template: OverlayTemplate,
    onTemplateChange: (OverlayTemplate) -> Unit,
    onClose: () -> Unit,
    eventTypeCode: String?,
    modifier: Modifier,
) {
    val latestChange by rememberUpdatedState(onTemplateChange)
    val state = remember { DesignEditorState(template) { latestChange(it) } }
    val context = LocalContext.current
    val catalog = rememberDesignCatalog()
    val cachedCatalog = remember(catalog) { catalog.cached() }
    val downloadedCatalog by produceState(cachedCatalog, catalog) {
        catalogOrNull { catalog.refresh() }?.let { value = it }
    }
    val assets = remember(context, downloadedCatalog) { OverlayAssetRepository.load(context, downloadedCatalog) }
    val haptics = LocalHapticFeedback.current
    var mainTool by remember { mutableStateOf<MainTool?>(if (template.isEmpty) MainTool.FRAMES else null) }
    var elementTool by remember { mutableStateOf<ElementTool?>(null) }
    var textDraft by remember { mutableStateOf<TextDraft?>(null) }
    var backdrop by rememberSaveable { mutableStateOf(CanvasBackdrop.DARK) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val initialCategory = remember { FrameCatalog.initialCategory(template.frameAsset, eventTypeCode).id }
    val selected = state.selected
    val fullNotice = tr("Llegaste al máximo de ${OverlayTemplate.MAX_ELEMENTS} textos y stickers.", "You reached the limit of ${OverlayTemplate.MAX_ELEMENTS} items.")

    LaunchedEffect(state.snapX, state.snapY, state.snapRotation) {
        if (state.snapX || state.snapY || state.snapRotation) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    LaunchedEffect(state.selectedId) {
        if (state.selectedId != null) mainTool = null
        val tools = when {
            selected == null -> emptyList()
            selected.isText -> TEXT_TOOLS
            else -> STICKER_TOOLS
        }
        if (elementTool !in tools) elementTool = null
    }
    LaunchedEffect(notice) {
        if (notice != null) { delay(2_800); notice = null }
    }

    fun requestClose() {
        if (state.hasChanges) confirmDiscard = true else onClose()
    }

    fun startNewText() {
        if (state.isFull) notice = fullNotice else textDraft = TextDraft.new()
    }

    fun finishText(draft: TextDraft) {
        val content = draft.value.text.trim('\n', ' ')
        val id = draft.editingId
        when {
            id == null && content.isNotBlank() -> state.addText(content, draft.font, draft.color)
            id != null && content.isBlank() -> { state.select(id); state.deleteSelected() }
            id != null -> { state.select(id); state.updateSelected { it.copy(content = content, font = draft.font, color = draft.color) } }
        }
        textDraft = null
    }

    BackHandler {
        when {
            textDraft != null -> textDraft = null
            elementTool != null -> elementTool = null
            state.selectedId != null -> state.select(null)
            mainTool != null -> mainTool = null
            else -> requestClose()
        }
    }

    Box(modifier.fillMaxSize().background(EditorColors.Workspace)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            EditorTopBar(
                canUndo = state.canUndo,
                canRedo = state.canRedo,
                backdrop = backdrop,
                onClose = ::requestClose,
                onUndo = state::undo,
                onRedo = state::redo,
                onToggleBackdrop = { backdrop = if (backdrop == CanvasBackdrop.DARK) CanvasBackdrop.LIGHT else CanvasBackdrop.DARK },
                onDone = onClose,
            )
            EditorCanvas(
                state = state,
                backdrop = backdrop,
                onEditText = { element -> textDraft = TextDraft.of(element) },
                onBackgroundTap = { elementTool = null },
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            )
            Column(Modifier.fillMaxWidth().background(EditorColors.Bar).animateContentSize()) {
                if (selected != null) {
                    elementTool?.takeIf { it in PANEL_TOOLS }?.let { tool ->
                        ElementToolPanel(tool, selected, state, assets.fonts)
                        HorizontalDivider(color = EditorColors.Separator, thickness = 0.5.dp)
                    }
                    ElementToolbar(
                        element = selected,
                        active = elementTool,
                        canReorder = state.canBringForward || state.canSendBackward,
                        onDeselect = { state.select(null) },
                        onTool = { tool ->
                            when (tool) {
                                ElementTool.EDIT -> textDraft = TextDraft.of(selected)
                                ElementTool.SHADOW -> state.updateSelected { it.copy(shadow = !it.shadow) }
                                ElementTool.FLIP -> state.toggleFlip()
                                ElementTool.DUPLICATE -> if (state.isFull) notice = fullNotice else state.duplicateSelected()
                                ElementTool.DELETE -> state.deleteSelected()
                                else -> elementTool = if (elementTool == tool) null else tool
                            }
                        },
                    )
                } else {
                    when (mainTool) {
                        MainTool.FRAMES -> FramesPanel(
                            categories = assets.frameCategories,
                            selectedFrame = state.template.frameAsset,
                            initialCategoryId = assets.frameCategories
                                .firstOrNull { category -> category.frames.any { it.file == state.template.frameAsset } }
                                ?.id ?: initialCategory,
                            onSelect = state::setFrame,
                            onClose = { mainTool = null },
                        )
                        MainTool.STICKERS -> StickersPanel(
                            stickers = assets.stickers,
                            onPick = { asset -> if (state.addSticker(asset) == null) notice = fullNotice },
                            onClose = { mainTool = null },
                        )
                        MainTool.LAYERS -> LayersPanel(
                            state = state,
                            assets = assets,
                            onSelect = state::select,
                            onOpenFrames = { mainTool = MainTool.FRAMES },
                            onClose = { mainTool = null },
                        )
                        null -> Unit
                    }
                    if (mainTool != null) HorizontalDivider(color = EditorColors.Separator, thickness = 0.5.dp)
                    MainToolbar(
                        active = mainTool,
                        onTool = { tool -> mainTool = if (mainTool == tool) null else tool },
                        onText = ::startNewText,
                    )
                }
            }
        }

        notice?.let { message ->
            Text(
                message,
                color = Color.White,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp, start = 24.dp, end = 24.dp)
                    .background(Color(0xE6303034), RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }

        textDraft?.let { draft ->
            TextEntryOverlay(
                draft = draft,
                fonts = assets.fonts,
                onChange = { textDraft = it },
                onCancel = { textDraft = null },
                onDone = { finishText(draft) },
            )
        }

        if (confirmDiscard) {
            AlertDialog(
                onDismissRequest = { confirmDiscard = false },
                title = { Text(tr("¿Descartar los cambios del diseño?", "Discard design changes?")) },
                text = { Text(tr("El marco, los textos y los stickers vuelven a como estaban al abrir el editor.", "The frame, text and stickers go back to how they were.")) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmDiscard = false
                        latestChange(state.initialTemplate)
                        onClose()
                    }) { Text(tr("Descartar", "Discard"), color = EditorColors.Danger) }
                },
                dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(tr("Seguir editando", "Keep editing")) } },
            )
        }
    }
}

@Composable
private fun EditorTopBar(
    canUndo: Boolean,
    canRedo: Boolean,
    backdrop: CanvasBackdrop,
    onClose: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleBackdrop: () -> Unit,
    onDone: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp)) {
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            TopIcon(Icons.Default.Close, tr("Cerrar sin guardar", "Close without saving"), onClick = onClose)
        }
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
            TopIcon(Icons.AutoMirrored.Filled.Undo, tr("Deshacer", "Undo"), enabled = canUndo, onClick = onUndo)
            TopIcon(Icons.AutoMirrored.Filled.Redo, tr("Rehacer", "Redo"), enabled = canRedo, onClick = onRedo)
        }
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
            TopIcon(
                if (backdrop == CanvasBackdrop.DARK) Icons.Default.LightMode else Icons.Default.DarkMode,
                if (backdrop == CanvasBackdrop.DARK) tr("Probar sobre fondo claro", "Preview on light") else tr("Probar sobre fondo oscuro", "Preview on dark"),
                onClick = onToggleBackdrop,
            )
            Box(
                Modifier.padding(start = 4.dp).heightIn(min = 36.dp).clip(RoundedCornerShape(18.dp)).background(EditorColors.AccentFill)
                    .pressable(onClick = onDone).padding(horizontal = 18.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) { Text(tr("Listo", "Done"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun TopIcon(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).pressable(enabled = enabled, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = if (enabled) EditorColors.Text else EditorColors.Muted.copy(alpha = 0.35f))
    }
}

@Composable
private fun MainToolbar(active: MainTool?, onTool: (MainTool) -> Unit, onText: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        EditorToolButton(tr("Marcos", "Frames"), Icons.Default.FilterFrames, { onTool(MainTool.FRAMES) }, active = active == MainTool.FRAMES)
        EditorToolButton(tr("Texto", "Text"), Icons.Default.TextFields, onText)
        EditorToolButton("Stickers", Icons.Default.EmojiEmotions, { onTool(MainTool.STICKERS) }, active = active == MainTool.STICKERS)
        EditorToolButton(tr("Capas", "Layers"), Icons.Default.Layers, { onTool(MainTool.LAYERS) }, active = active == MainTool.LAYERS)
    }
}

@Composable
private fun ElementToolbar(
    element: OverlayElement,
    active: ElementTool?,
    canReorder: Boolean,
    onDeselect: () -> Unit,
    onTool: (ElementTool) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.padding(start = 8.dp).size(48.dp).clip(CircleShape).background(EditorColors.Raised)
                .pressable(onClickLabel = tr("Terminar de editar", "Finish editing"), onClick = onDeselect),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.Check, tr("Terminar de editar", "Finish editing"), tint = EditorColors.Text) }
        Spacer(Modifier.width(4.dp))
        LazyRow(contentPadding = PaddingValues(end = 8.dp)) {
            items(if (element.isText) TEXT_TOOLS else STICKER_TOOLS, key = { it.name }) { tool ->
                val (label, icon) = toolLabel(tool)
                EditorToolButton(
                    label = label,
                    icon = icon,
                    onClick = { onTool(tool) },
                    active = tool == active || (tool == ElementTool.SHADOW && element.shadow) || (tool == ElementTool.FLIP && element.flipX),
                    destructive = tool == ElementTool.DELETE,
                    enabled = tool != ElementTool.LAYER || canReorder,
                )
            }
        }
    }
}

@Composable
private fun toolLabel(tool: ElementTool): Pair<String, ImageVector> = when (tool) {
    ElementTool.EDIT -> tr("Editar", "Edit") to Icons.Default.Edit
    ElementTool.FONT -> tr("Fuente", "Font") to Icons.Default.FontDownload
    ElementTool.COLOR -> "Color" to Icons.Default.FormatColorText
    ElementTool.STROKE -> tr("Contorno", "Outline") to Icons.Default.BorderColor
    ElementTool.BACKGROUND -> tr("Fondo", "Background") to Icons.Default.FormatColorFill
    ElementTool.SHADOW -> tr("Sombra", "Shadow") to Icons.Default.BlurOn
    ElementTool.FORMAT -> tr("Formato", "Format") to Icons.Default.FormatAlignCenter
    ElementTool.ADJUST -> tr("Ajustar", "Adjust") to Icons.Default.Tune
    ElementTool.FLIP -> tr("Voltear", "Flip") to Icons.Default.Flip
    ElementTool.OPACITY -> tr("Opacidad", "Opacity") to Icons.Default.Opacity
    ElementTool.LAYER -> tr("Orden", "Order") to Icons.Default.FlipToFront
    ElementTool.DUPLICATE -> tr("Duplicar", "Duplicate") to Icons.Default.ContentCopy
    ElementTool.DELETE -> tr("Eliminar", "Delete") to Icons.Default.DeleteOutline
}

@Composable
private fun ElementToolPanel(tool: ElementTool, element: OverlayElement, state: DesignEditorState, fonts: List<com.cabina360.operator.data.video.OverlayAsset>) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (tool) {
            ElementTool.FONT -> FontStrip(fonts, element.font) { font -> state.updateSelected { it.copy(font = font) } }
            ElementTool.COLOR -> ColorRow(
                selected = element.color,
                onPick = { color -> state.updateSelected { it.copy(color = color) } },
                onPreview = { color -> state.previewSelected { it.copy(color = color) } },
                onPreviewFinished = state::commitPreview,
            )
            ElementTool.STROKE -> {
                ColorRow(
                    selected = element.strokeColor.takeIf { element.strokeWidth > 0f },
                    onPick = { color -> state.updateSelected { it.copy(strokeColor = color, strokeWidth = if (it.strokeWidth > 0f) it.strokeWidth else DEFAULT_STROKE) } },
                    onPreview = { color -> state.previewSelected { it.copy(strokeColor = color, strokeWidth = if (it.strokeWidth > 0f) it.strokeWidth else DEFAULT_STROKE) } },
                    onPreviewFinished = state::commitPreview,
                    noneLabel = tr("Sin contorno", "No outline"),
                    onNone = { state.updateSelected { it.copy(strokeWidth = 0f) } },
                )
                if (element.strokeWidth > 0f) {
                    EditorSlider(
                        tr("Grosor", "Width"), "${(element.strokeWidth / OverlayElement.MAX_STROKE * 100).roundToInt()} %",
                        element.strokeWidth, 0.01f..OverlayElement.MAX_STROKE,
                        onValueChange = { value -> state.previewSelected { it.copy(strokeWidth = value) } },
                        onValueChangeFinished = state::commitPreview,
                    )
                }
            }
            ElementTool.BACKGROUND -> ColorRow(
                selected = element.backgroundColor.ifEmpty { null },
                onPick = { color -> state.updateSelected { it.copy(backgroundColor = color) } },
                onPreview = { color -> state.previewSelected { it.copy(backgroundColor = color) } },
                onPreviewFinished = state::commitPreview,
                noneLabel = tr("Sin fondo", "No background"),
                onNone = { state.updateSelected { it.copy(backgroundColor = "") } },
            )
            ElementTool.FORMAT -> {
                AlignmentRow(element.alignment) { value -> state.updateSelected { it.copy(alignment = value) } }
                EditorSlider(
                    tr("Tamaño", "Size"), "${element.fontSize.roundToInt()}",
                    element.fontSize, 20f..180f,
                    onValueChange = { value -> state.previewSelected { it.copy(fontSize = value) } },
                    onValueChangeFinished = state::commitPreview,
                )
                EditorSlider(
                    tr("Espaciado", "Spacing"), "${(element.letterSpacing * 100).roundToInt()}",
                    element.letterSpacing, OverlayElement.MIN_LETTER_SPACING..OverlayElement.MAX_LETTER_SPACING,
                    onValueChange = { value -> state.previewSelected { it.copy(letterSpacing = value) } },
                    onValueChangeFinished = state::commitPreview,
                )
            }
            ElementTool.ADJUST -> {
                EditorSlider(
                    tr("Tamaño", "Size"), percent(element.scale),
                    element.scale, OverlayElement.MIN_SCALE..OverlayElement.MAX_SCALE,
                    onValueChange = { value -> state.previewSelected { it.copy(scale = value) } },
                    onValueChangeFinished = state::commitPreview,
                )
                EditorSlider(
                    tr("Giro", "Rotation"), "${element.rotation.roundToInt()}°",
                    element.rotation, -180f..180f,
                    onValueChange = { value -> state.previewSelected { it.copy(rotation = snapAngle(value)) } },
                    onValueChangeFinished = state::commitPreview,
                )
            }
            ElementTool.OPACITY -> EditorSlider(
                tr("Opacidad", "Opacity"), percent(element.opacity),
                element.opacity, OverlayElement.MIN_OPACITY..1f,
                onValueChange = { value -> state.previewSelected { it.copy(opacity = value) } },
                onValueChangeFinished = state::commitPreview,
            )
            ElementTool.LAYER -> Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PanelButton(tr("Traer al frente", "Bring forward"), Icons.Default.FlipToFront, state.canBringForward, state::bringForward, Modifier.weight(1f))
                PanelButton(tr("Enviar atrás", "Send backward"), Icons.Default.FlipToBack, state.canSendBackward, state::sendBackward, Modifier.weight(1f))
            }
            else -> Unit
        }
    }
}

@Composable
private fun AlignmentRow(selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tr("Alinear", "Align"), color = EditorColors.Text, fontSize = 14.sp, modifier = Modifier.width(84.dp))
        Row(Modifier.clip(RoundedCornerShape(10.dp)).background(EditorColors.Raised).padding(2.dp)) {
            listOf(
                Triple("LEFT", Icons.AutoMirrored.Filled.FormatAlignLeft, tr("Izquierda", "Left")),
                Triple("CENTER", Icons.Default.FormatAlignCenter, tr("Centro", "Center")),
                Triple("RIGHT", Icons.AutoMirrored.Filled.FormatAlignRight, tr("Derecha", "Right")),
            ).forEach { (value, icon, label) ->
                val active = value == selected
                Box(
                    Modifier.size(width = 56.dp, height = 40.dp).clip(RoundedCornerShape(8.dp))
                        .background(if (active) EditorColors.Separator else Color.Transparent)
                        .pressable(role = Role.RadioButton, onClickLabel = label, onClick = { onSelect(value) })
                        .semantics { this.selected = active },
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, label, tint = if (active) EditorColors.Text else EditorColors.Muted) }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(tr("Se nota con 2 o 3 renglones", "Visible with 2–3 lines"), color = EditorColors.Muted, fontSize = 11.sp)
    }
}

@Composable
private fun PanelButton(label: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Row(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(EditorColors.Raised)
            .pressable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val tint = if (enabled) EditorColors.Text else EditorColors.Muted.copy(alpha = 0.4f)
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = tint, fontSize = 14.sp)
    }
}

private const val DEFAULT_STROKE = 0.06f

/** El control de giro se "pega" a 0°, ±90° y ±180° como al girar con los dedos. */
private fun snapAngle(value: Float): Float {
    val nearest = listOf(-180f, -90f, 0f, 90f, 180f).minBy { kotlin.math.abs(it - value) }
    return if (kotlin.math.abs(nearest - value) < 4f) nearest else value
}
