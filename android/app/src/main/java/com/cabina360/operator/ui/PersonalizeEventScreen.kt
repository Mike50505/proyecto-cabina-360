@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.cabina360.operator.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cabina360.operator.AppContainer
import com.cabina360.operator.data.presets.EventRecordingPreset
import com.cabina360.operator.ui.editor.VisualDesignEditor

@Composable
fun PersonalizeEventScreen(
    container: AppContainer,
    eventId: String,
    onBack: () -> Unit,
    onStartRecording: (String) -> Unit,
) {
    val vm: PersonalizeEventViewModel = viewModel(factory = PersonalizeEventViewModelFactory(container, eventId))
    val state by vm.state.collectAsStateWithLifecycle()
    val preset = state.currentPreset
    val snackbar = remember { SnackbarHostState() }
    var showPresetSelector by remember { mutableStateOf(false) }
    var showSpeedSelector by remember { mutableStateOf(false) }
    var showOverlayEditor by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var showUnsavedDialog by remember { mutableStateOf(false) }
    var showNameDialog by remember { mutableStateOf(false) }
    var saveThenExit by remember { mutableStateOf(false) }
    var saveThenRecord by remember { mutableStateOf(false) }
    var showPhotoUnavailable by remember { mutableStateOf(false) }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importMusic) }
    val overlayPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importImage(it, ImageTarget.OVERLAY) } }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importImage(it, ImageTarget.COVER) } }
    val finalPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importImage(it, ImageTarget.FINAL) } }

    fun requestBack() {
        if (state.isDirty) showUnsavedDialog = true else onBack()
    }
    fun requestSave(recordAfter: Boolean = false, exitAfter: Boolean = false) {
        if (recordAfter && preset?.captureMode == EventRecordingPreset.CAPTURE_PHOTO) {
            showPhotoUnavailable = true
            return
        }
        saveThenRecord = recordAfter
        saveThenExit = exitAfter
        if (preset?.name.isNullOrBlank()) showNameDialog = true else vm.save(startRecording = recordAfter)
    }

    BackHandler(onBack = ::requestBack)
    LaunchedEffect(state.message, state.error) {
        (state.error ?: state.message)?.let {
            snackbar.showSnackbar(it)
            vm.clearFeedback()
        }
    }
    LaunchedEffect(state.recordingReadyPresetId) {
        state.recordingReadyPresetId?.let {
            vm.clearRecordingNavigation()
            onStartRecording(it)
        }
    }
    LaunchedEffect(state.isSaving, state.isDirty, saveThenExit) {
        if (saveThenExit && !state.isSaving && !state.isDirty && state.currentPreset?.name?.isNotBlank() == true) {
            saveThenExit = false
            onBack()
        }
    }

    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF164BA0), Color(0xFF102D63), Color(0xFF061329))),
        ),
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbar) },
            floatingActionButtonPosition = androidx.compose.material3.FabPosition.Center,
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { requestSave(recordAfter = true) },
                    modifier = Modifier.navigationBarsPadding().size(66.dp),
                    shape = RoundedCornerShape(22.dp),
                    containerColor = Color(0xFF0A66E8),
                    contentColor = Color.White,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 10.dp),
                ) { Icon(Icons.Default.CameraAlt, "Ir a grabación", Modifier.size(31.dp)) }
            },
        ) { padding ->
            if (state.loading || preset == null) {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.CircularProgressIndicator(color = Color.White)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    item {
                        PersonalizeHeader(onBack = ::requestBack, onDelete = { showDeleteDialog = true })
                    }
                    item { CaptureModeSelector(preset.captureMode) { mode -> vm.update { it.copy(captureMode = mode) } } }
                    item { PresetSelector(preset.name.ifBlank { "Nueva Configuración" }) { showPresetSelector = true } }
                    item {
                        SpeedEffectCard(
                            preset = preset,
                            onOpenSelector = { showSpeedSelector = true },
                            onSegments = { segments -> vm.update { it.copy(speedSegments = segments, speedEffect = EventRecordingPreset.SPEED_CUSTOM) } },
                        )
                    }
                    item {
                        OverlayConfigCard(
                            preset = preset,
                            onOpen = { showOverlayEditor = true },
                            onRemove = vm::removeOverlay,
                        )
                    }
                    item {
                        MusicConfigCard(
                            preset = preset,
                            importing = state.importing,
                            onImport = { audioPicker.launch(arrayOf("audio/mpeg", "audio/aac", "audio/mp4", "audio/wav", "audio/flac", "audio/*")) },
                            onEdit = vm::showMusicTrim,
                            onRemove = vm::removeMusic,
                        )
                    }
                    item {
                        EventImageCard(
                            title = "Imagen Portada",
                            subtitle = preset.coverImagePath?.substringAfterLast('/') ?: "Ninguna",
                            imagePath = preset.coverImagePath,
                            onAdd = { coverPicker.launch(arrayOf("image/jpeg", "image/png", "image/webp")) },
                            onRemove = { vm.removeImage(ImageTarget.COVER) },
                        )
                    }
                    item {
                        EventImageCard(
                            title = "Imagen Final",
                            subtitle = preset.finalImagePath?.substringAfterLast('/') ?: "Ninguna",
                            imagePath = preset.finalImagePath,
                            onAdd = { finalPicker.launch(arrayOf("image/jpeg", "image/png", "image/webp")) },
                            onRemove = { vm.removeImage(ImageTarget.FINAL) },
                        )
                    }
                    item {
                        RecordingDurationCard(preset.recordingDurationSeconds) { duration ->
                            vm.update { it.copy(recordingDurationSeconds = duration) }
                        }
                    }
                    item {
                        AdditionalOptionsCard(
                            boomerang = preset.boomerangEnabled,
                            motionSensor = preset.motionSensorEnabled,
                            onBoomerang = { enabled -> vm.update { it.copy(boomerangEnabled = enabled) } },
                            onMotionSensor = { enabled -> vm.update { it.copy(motionSensorEnabled = enabled) } },
                        )
                    }
                    item {
                        FinalActions(
                            saving = state.isSaving,
                            onSave = { requestSave() },
                            onReset = { showResetDialog = true },
                        )
                    }
                }
            }
        }
    }

    if (showPresetSelector) {
        PresetSelectionSheet(
            presets = state.savedPresets,
            selectedId = preset?.id,
            onDismiss = { showPresetSelector = false },
            onNew = { vm.newPreset(); showPresetSelector = false },
            onSelect = { vm.selectPreset(it); showPresetSelector = false },
        )
    }
    if (showSpeedSelector && preset != null) {
        SpeedSelectionSheet(
            selected = preset.speedEffect,
            onDismiss = { showSpeedSelector = false },
            onSelect = { option ->
                vm.update {
                    it.copy(
                        speedEffect = option.id,
                        speedSegments = option.speeds?.let { speeds -> com.cabina360.operator.data.presets.equalSpeedSegments(speeds) }
                            ?: it.speedSegments,
                    )
                }
                showSpeedSelector = false
            },
        )
    }
    if (showOverlayEditor && preset != null) {
        Dialog(onDismissRequest = { showOverlayEditor = false }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Surface(Modifier.fillMaxSize(), color = Color(0xFF07152D)) {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ showOverlayEditor = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = Color.White) }
                        Text("Editor de overlay", color = Color.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        IconButton({ overlayPicker.launch(arrayOf("image/png", "image/jpeg", "image/webp")) }) {
                            Icon(Icons.Default.Image, "Importar imagen", tint = Color.White)
                        }
                        TextButton({ showOverlayEditor = false }) { Text("Listo", color = Color.White) }
                    }
                    VisualDesignEditor(
                        template = preset.overlayTemplate,
                        onTemplateChange = vm::updateOverlay,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
    if (state.showMusicTrim && preset?.musicPath != null) {
        MusicTrimModal(
            filePath = requireNotNull(preset.musicPath),
            fileName = preset.musicName ?: "Música del evento",
            durationMs = state.musicDurationMs,
            initialStartMs = preset.musicStartMs ?: 0L,
            initialEndMs = preset.musicEndMs ?: state.musicDurationMs,
            minimumSelectionMs = preset.estimatedFinalDurationMs(),
            onDismiss = vm::dismissMusicTrim,
            onConfirm = vm::confirmMusicTrim,
        )
    }
    if (showNameDialog) {
        PresetNameDialog(
            saving = state.isSaving,
            onDismiss = { showNameDialog = false; saveThenRecord = false; saveThenExit = false },
            onSave = { name -> showNameDialog = false; vm.save(name, startRecording = saveThenRecord) },
        )
    }
    if (showDeleteDialog) {
        ConfirmationDialog(
            title = "¿Eliminar configuración?",
            text = "Se eliminarán los cambios de esta configuración. Esta acción no se puede deshacer.",
            confirm = "Eliminar",
            danger = true,
            onDismiss = { showDeleteDialog = false },
            onConfirm = { showDeleteDialog = false; vm.deleteCurrent() },
        )
    }
    if (showResetDialog) {
        ConfirmationDialog(
            title = "¿Restablecer configuración?",
            text = "Todos los valores volverán a su estado inicial.",
            confirm = "Restablecer",
            onDismiss = { showResetDialog = false },
            onConfirm = { showResetDialog = false; vm.reset() },
        )
    }
    if (showUnsavedDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedDialog = false },
            title = { Text("Hay cambios sin guardar") },
            text = { Text("Puedes guardarlos, descartarlos o continuar editando.") },
            confirmButton = {
                TextButton({ showUnsavedDialog = false; requestSave(exitAfter = true) }) { Text("Guardar") }
            },
            dismissButton = {
                Row {
                    TextButton({ showUnsavedDialog = false }) { Text("Continuar editando") }
                    TextButton({ showUnsavedDialog = false; vm.discardChanges(); onBack() }) { Text("Descartar", color = MaterialTheme.colorScheme.error) }
                }
            },
        )
    }
    if (showPhotoUnavailable) {
        AlertDialog(
            onDismissRequest = { showPhotoUnavailable = false },
            title = { Text("Photo Booth próximamente") },
            text = { Text("La configuración puede guardarse desde ahora, pero la captura fotográfica todavía no está conectada al módulo de cámara.") },
            confirmButton = { TextButton({ showPhotoUnavailable = false }) { Text("Entendido") } },
        )
    }
}

@Composable
private fun PersonalizeHeader(onBack: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = Color.White) }
        Text(
            "Personaliza tu evento 🧩",
            color = Color.White,
            fontSize = 29.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        IconButton(onDelete) { Icon(Icons.Default.DeleteOutline, "Eliminar configuración", tint = Color.White) }
    }
}

@Composable
private fun PresetSelectionSheet(
    presets: List<EventRecordingPreset>,
    selectedId: String?,
    onDismiss: () -> Unit,
    onNew: () -> Unit,
    onSelect: (String) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF0B1B36)) {
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 36.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Configuraciones del evento", color = Color.White, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 8.dp)) }
            item { PresetSheetRow("Nueva Configuración", "Comenzar con valores iniciales", false, onNew) }
            items(presets, key = { it.id }) { item ->
                PresetSheetRow(item.name, "${item.captureModeLabel()} · ${item.updatedAt.take(10)}", item.id == selectedId) { onSelect(item.id) }
            }
        }
    }
}

@Composable
private fun PresetSheetRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(18.dp), color = if (selected) Color(0xFF155EC8) else Color.White.copy(alpha = 0.08f)) {
        Column(Modifier.fillMaxWidth().padding(17.dp)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, color = Color.White.copy(alpha = 0.64f), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PresetNameDialog(saving: Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Nombre de la configuración") },
        text = { OutlinedTextField(name, { name = it.take(50) }, placeholder = { Text("Configuración principal") }, singleLine = true) },
        confirmButton = { TextButton({ onSave(name) }, enabled = name.isNotBlank() && !saving) { Text(if (saving) "Guardando…" else "Guardar") } },
        dismissButton = { TextButton(onDismiss, enabled = !saving) { Text("Cancelar") } },
    )
}

@Composable
private fun ConfirmationDialog(
    title: String,
    text: String,
    confirm: String,
    danger: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onConfirm) { Text(confirm, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}

private fun EventRecordingPreset.captureModeLabel() = if (captureMode == EventRecordingPreset.CAPTURE_PHOTO) "Photo Booth" else "360 Booth"
