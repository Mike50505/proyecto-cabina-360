@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.cabina360.operator.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cabina360.operator.AppContainer
import com.cabina360.operator.data.remote.EventSettingsDto
import com.cabina360.operator.data.remote.EventTypeDto
import com.cabina360.operator.data.video.OverlayElement
import com.cabina360.operator.data.video.OverlayTemplate
import com.cabina360.operator.data.video.AudioLibraryItem
import com.cabina360.operator.data.templates.EventTemplate
import com.cabina360.operator.data.templates.VideoPreset
import com.cabina360.operator.data.templates.builtInVideoPresets
import com.cabina360.operator.ui.editor.VisualDesignEditor

@Composable
fun EventSetupScreen(container: AppContainer, onDone: () -> Unit) {
    val vm: CreateEventViewModel = viewModel(factory = AppViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    val language = LocalAppLanguage.current
    var step by remember { mutableStateOf(0) }
    var draft by remember { mutableStateOf(EventSetupDraft()) }
    var localError by remember { mutableStateOf<String?>(null) }
    var showTemplateDialog by remember { mutableStateOf(false) }
    var selectedTemplateId by remember { mutableStateOf<String?>(null) }
    val brandingPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importBranding)
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importAudio)
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importCover)
    }
    val coverCamera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        bitmap?.let(vm::importCover)
    }
    LaunchedEffect(state.coverAssetId) {
        draft = draft.copy(coverAssetId = state.coverAssetId)
    }
    LaunchedEffect(state.audioAssetId, state.audioName) {
        if (state.audioAssetId.isNotBlank()) {
            draft = draft.copy(audioAssetId = state.audioAssetId, audioName = state.audioName)
        } else if (draft.audioAssetId.isNotBlank()) {
            draft = draft.copy(audioAssetId = "", audioName = "")
        }
    }
    LaunchedEffect(state.created) { if (state.created) onDone() }

    SetupScaffold(
        title = tr("Nuevo evento", "New event"),
        step = step,
        stepLabels = listOf(tr("Evento", "Event"), "Video", tr("Diseño", "Design")),
        onBack = { if (step == 0) onDone() else step-- },
        primaryLabel = if (step == 2) tr("Guardar diseño y crear", "Save design and create") else tr("Siguiente", "Next"),
        primaryEnabled = !state.loading && !state.saving && !state.importingBranding && !state.importingAudio && !state.importingCover,
        onSaveTemplate = if (step == 2) ({ showTemplateDialog = true }) else null,
        onPrimary = {
            localError = when {
                step == 0 && draft.name.isBlank() -> "Escribe el nombre del evento."
                step == 0 && draft.typeId.isBlank() -> "Selecciona una categoría."
                else -> null
            }
            if (localError == null) {
                if (step < 2) step++ else vm.create(draft)
            }
        },
    ) { contentPadding ->
        if (step == 2) {
            Box(Modifier.fillMaxSize().padding(contentPadding).padding(vertical = 8.dp)) {
                VisualDesignEditor(
                    template = draft.design,
                    onTemplateChange = {
                        selectedTemplateId = null
                        draft = draft.copy(design = it)
                    },
                )
                Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                    (localError ?: state.error)?.let { message -> Text(message, color = MaterialTheme.colorScheme.error) }
                    state.templateMessage?.let { message -> Text(message, color = MaterialTheme.colorScheme.primary) }
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(contentPadding),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (step == 0) eventIdentityStep(
                    draft = draft,
                    onDraft = { draft = it },
                    types = state.types,
                    loading = state.loading,
                    language = language,
                    coverPath = draft.coverAssetId.takeIf(String::isNotBlank)?.let(container.brandingAssetStore::fileFor)?.absolutePath,
                    importingCover = state.importingCover,
                    onPickCover = { coverPicker.launch(arrayOf("image/png", "image/jpeg", "image/webp")) },
                    onTakeCover = { coverCamera.launch(null) },
                    onRemoveCover = vm::removeCover,
                )
                else videoConfigurationStep(
                    draft = draft,
                    onDraft = { selectedTemplateId = null; draft = it },
                    importingAudio = state.importingAudio,
                    onPickAudio = { audioPicker.launch(arrayOf("audio/*")) },
                    onRemoveAudio = vm::removeAudio,
                    language = language,
                    audioLibrary = state.audioLibrary,
                    audioFilePath = draft.audioAssetId.takeIf(String::isNotBlank)?.let(container.audioAssetStore::fileFor)?.takeIf { it.isFile }?.absolutePath,
                    onSelectAudio = { audio -> draft = draft.copy(audioAssetId = audio.id, audioName = audio.name) },
                    onToggleFavorite = vm::toggleAudioFavorite,
                    templates = state.templates,
                    selectedTemplateId = selectedTemplateId,
                    onApplyTemplate = { template ->
                        selectedTemplateId = template.id
                        draft = template.settings.toDraft().copy(
                            name = draft.name,
                            typeId = draft.typeId,
                            coverAssetId = draft.coverAssetId,
                        )
                    },
                    onDeleteTemplate = vm::deleteTemplate,
                )
                (localError ?: state.error)?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
                state.templateMessage?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.primary) } }
            }
        }
    }
    if (showTemplateDialog) {
        SaveTemplateDialog(
            saving = state.savingTemplate,
            onDismiss = { showTemplateDialog = false },
            onSave = {
                vm.saveTemplate(it, draft)
                showTemplateDialog = false
            },
        )
    }
}

@Composable
fun EventVideoSettingsScreen(container: AppContainer, eventId: String, onDone: () -> Unit) {
    val vm: EventViewModel = viewModel(factory = EventViewModelFactory(container, eventId))
    val details by vm.eventDetails.collectAsStateWithLifecycle()
    val types by vm.eventTypes.collectAsStateWithLifecycle()
    val saving by vm.savingSettings.collectAsStateWithLifecycle()
    val saved by vm.settingsSaved.collectAsStateWithLifecycle()
    val error by vm.settingsError.collectAsStateWithLifecycle()
    val language = LocalAppLanguage.current
    val importedAudio by vm.importedAudio.collectAsStateWithLifecycle()
    val importingAudio by vm.importingAudio.collectAsStateWithLifecycle()
    val audioLibrary by vm.audioLibrary.collectAsStateWithLifecycle()
    val templates by vm.templates.collectAsStateWithLifecycle()
    val savingTemplate by vm.savingTemplate.collectAsStateWithLifecycle()
    val templateMessage by vm.templateMessage.collectAsStateWithLifecycle()
    val importedCover by vm.importedCover.collectAsStateWithLifecycle()
    val importingCover by vm.importingCover.collectAsStateWithLifecycle()
    var step by remember { mutableStateOf(0) }
    var draft by remember { mutableStateOf<EventSetupDraft?>(null) }
    var assetId by remember { mutableStateOf("") }
    var showTemplateDialog by remember { mutableStateOf(false) }
    var selectedTemplateId by remember { mutableStateOf<String?>(null) }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importAudio) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importCover) }
    val coverCamera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap -> bitmap?.let(vm::importCover) }
    LaunchedEffect(details) {
        if (draft == null) {
            details?.let { remote ->
                draft = remote.settings.toDraft().copy(name = remote.name, typeId = remote.eventType)
                assetId = remote.settings.overlayAssetId
            }
        }
    }
    LaunchedEffect(saved) { if (saved) onDone() }
    LaunchedEffect(importedAudio) {
        importedAudio?.let { audio -> draft = draft?.copy(audioAssetId = audio.first, audioName = audio.second) }
    }
    LaunchedEffect(importedCover) {
        importedCover?.let { cover -> draft = draft?.copy(coverAssetId = cover) }
    }
    val current = draft
    SetupScaffold(
        title = tr("Configurar evento", "Configure event"),
        step = step,
        stepLabels = listOf(tr("Evento", "Event"), "Video", tr("Diseño", "Design")),
        onBack = { if (step == 0) onDone() else step-- },
        primaryLabel = if (step == 2) tr("Guardar diseño", "Save design") else tr("Siguiente", "Next"),
        primaryEnabled = current != null && !saving && !importingCover,
        onSaveTemplate = if (step == 2 && current != null) ({ showTemplateDialog = true }) else null,
        onPrimary = {
            if (current != null) {
                if (step < 2) step++ else vm.update(current, assetId)
            }
        },
    ) { contentPadding ->
        if (current == null) {
            Box(Modifier.fillMaxSize().padding(contentPadding), contentAlignment = Alignment.Center) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(32.dp))
            }
        } else {
            if (step == 2) {
                Box(Modifier.fillMaxSize().padding(contentPadding).padding(vertical = 8.dp)) {
                    VisualDesignEditor(
                        template = current.design,
                        onTemplateChange = {
                            selectedTemplateId = null
                            draft = current.copy(design = it)
                        },
                    )
                    Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        templateMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    }
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize().padding(contentPadding),
                    contentPadding = PaddingValues(20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (step == 0) eventIdentityStep(
                        draft = current,
                        onDraft = { draft = it },
                        types = types,
                        loading = types.isEmpty(),
                        language = language,
                        coverPath = current.coverAssetId.takeIf(String::isNotBlank)?.let(container.brandingAssetStore::fileFor)?.absolutePath,
                        importingCover = importingCover,
                        onPickCover = { coverPicker.launch(arrayOf("image/png", "image/jpeg", "image/webp")) },
                        onTakeCover = { coverCamera.launch(null) },
                        onRemoveCover = { draft = current.copy(coverAssetId = "") },
                    )
                    else videoConfigurationStep(
                        draft = current,
                        onDraft = { selectedTemplateId = null; draft = it },
                        importingAudio = importingAudio,
                        onPickAudio = { audioPicker.launch(arrayOf("audio/*")) },
                        onRemoveAudio = { draft = current.copy(audioAssetId = "", audioName = "") },
                        language = language,
                        audioLibrary = audioLibrary,
                        audioFilePath = current.audioAssetId.takeIf(String::isNotBlank)?.let(container.audioAssetStore::fileFor)?.takeIf { it.isFile }?.absolutePath,
                        onSelectAudio = { audio -> draft = current.copy(audioAssetId = audio.id, audioName = audio.name) },
                        onToggleFavorite = vm::toggleAudioFavorite,
                        templates = templates,
                        selectedTemplateId = selectedTemplateId,
                        onApplyTemplate = { template ->
                            selectedTemplateId = template.id
                            draft = template.settings.toDraft().copy(
                                name = current.name,
                                typeId = current.typeId,
                                coverAssetId = current.coverAssetId,
                            )
                        },
                        onDeleteTemplate = vm::deleteTemplate,
                    )
                    error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
                    templateMessage?.let { item { Text(it, color = MaterialTheme.colorScheme.primary) } }
                }
            }
        }
    }
    if (showTemplateDialog && current != null) {
        SaveTemplateDialog(
            saving = savingTemplate,
            onDismiss = { showTemplateDialog = false },
            onSave = {
                vm.saveTemplate(it, current)
                showTemplateDialog = false
            },
        )
    }
}

@Composable
private fun SetupScaffold(
    title: String,
    step: Int,
    stepLabels: List<String>,
    onBack: () -> Unit,
    primaryLabel: String,
    primaryEnabled: Boolean,
    onPrimary: () -> Unit,
    onSaveTemplate: (() -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                    },
                    actions = {
                        if (onSaveTemplate != null) {
                            TextButton(onClick = onSaveTemplate) { Text(tr("Guardar plantilla", "Save template")) }
                        }
                    },
                )
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    stepLabels.forEachIndexed { index, label ->
                        val selected = index <= step
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Surface(
                                Modifier.fillMaxWidth().height(4.dp),
                                shape = CircleShape,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            ) {}
                            Text(
                                label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (index == step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            Surface(shadowElevation = 8.dp) {
                Button(
                    onClick = onPrimary,
                    enabled = primaryEnabled,
                    modifier = Modifier.fillMaxWidth().padding(16.dp).height(54.dp),
                    shape = RoundedCornerShape(15.dp),
                ) { Text(primaryLabel) }
            }
        },
        content = content,
    )
}

private fun androidx.compose.foundation.lazy.LazyListScope.eventIdentityStep(
    draft: EventSetupDraft,
    onDraft: (EventSetupDraft) -> Unit,
    types: List<EventTypeDto>,
    loading: Boolean,
    language: AppLanguage,
    coverPath: String? = null,
    importingCover: Boolean = false,
    onPickCover: (() -> Unit)? = null,
    onTakeCover: (() -> Unit)? = null,
    onRemoveCover: (() -> Unit)? = null,
) {
    item {
        StepIntro(localized(language, "Cuéntanos del evento", "Tell us about the event"), localized(language, "El nombre y la categoría ayudan a encontrarlo rápido.", "The name and category make it easy to find."))
    }
    item {
        OutlinedTextField(
            value = draft.name,
            onValueChange = { onDraft(draft.copy(name = it.take(180))) },
            label = { Text(localized(language, "Nombre del evento", "Event name")) },
            placeholder = { Text(localized(language, "Ej. Boda Ana y Carlos", "e.g. Ana and Carlos' wedding")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        )
    }
    item { SetupHeading(localized(language, "Categoría", "Category")) }
    if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
    item {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(types, key = { it.id }) { type ->
                FilterChip(
                    selected = draft.typeId == type.id,
                    onClick = { onDraft(draft.copy(typeId = type.id)) },
                    label = { Text(type.name) },
                    leadingIcon = if (draft.typeId == type.id) ({ Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }) else null,
                )
            }
        }
    }
    item { SetupHeading(localized(language, "Portada", "Cover"), localized(language, "Opcional", "Optional")) }
    item {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                EventCoverImage(
                    path = coverPath,
                    modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(14.dp)).background(
                        MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(14.dp),
                    ),
                )
                Text(
                    localized(language, "Se mostrará en la lista para reconocer el evento rápidamente.", "It will appear in the list so the event is easy to recognize."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (importingCover) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        onPickCover?.let { action -> OutlinedButton(action) { Text(localized(language, "Galería", "Gallery")) } }
                        onTakeCover?.let { action -> OutlinedButton(action) { Text(localized(language, "Cámara", "Camera")) } }
                        if (coverPath != null && onRemoveCover != null) {
                            TextButton(onRemoveCover) { Text(localized(language, "Quitar", "Remove")) }
                        }
                    }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.videoConfigurationStep(
    draft: EventSetupDraft,
    onDraft: (EventSetupDraft) -> Unit,
    importingAudio: Boolean = false,
    onPickAudio: (() -> Unit)? = null,
    onRemoveAudio: (() -> Unit)? = null,
    language: AppLanguage = AppLanguage.ES,
    audioLibrary: List<AudioLibraryItem> = emptyList(),
    audioFilePath: String? = null,
    onSelectAudio: ((AudioLibraryItem) -> Unit)? = null,
    onToggleFavorite: ((String) -> Unit)? = null,
    templates: List<EventTemplate> = emptyList(),
    selectedTemplateId: String? = null,
    onApplyTemplate: ((EventTemplate) -> Unit)? = null,
    onDeleteTemplate: ((String) -> Unit)? = null,
) {
    item { StepIntro(localized(language, "Diseña el ritmo", "Set the pace"), localized(language, "Estos ajustes se usarán en cada nueva captura del evento.", "These settings will be used for every new event capture.")) }
    quickPresetLibrary(
        draft = draft,
        language = language,
        onApply = { onDraft(it) },
    )
    templateLibrary(
        templates = templates,
        selectedTemplateId = selectedTemplateId,
        language = language,
        onApply = onApplyTemplate,
        onDelete = onDeleteTemplate,
    )
    item {
        SliderSetting(localized(language, "Duración", "Duration"), "${draft.durationSeconds} ${localized(language, "segundos", "seconds")}", draft.durationSeconds.toFloat(), 5f..15f, 9) {
            onDraft(draft.copy(durationSeconds = it.toInt()))
        }
    }
    item { SetupHeading(localized(language, "Patrón de efectos", "Effect pattern")) }
    val effects = listOf(
        Triple("NORMAL_SLOW_REVERSE", "Ritmo 360", localized(language, "Mitad normal, mitad lenta y reversa completa.", "Half normal, half slow motion, then full reverse.")),
        Triple("BOOMERANG", "Boomerang", localized(language, "Todo el clip avanza y regresa.", "The full clip plays forward and backward.")),
        Triple("SLOW_MOTION", localized(language, "Cámara lenta", "Slow motion"), localized(language, "Todo el clip a 0.5x.", "The full clip plays at 0.5x.")),
        Triple("REVERSE", localized(language, "Reversa", "Reverse"), localized(language, "Todo el movimiento se reproduce al revés.", "All motion plays in reverse.")),
        Triple("NORMAL", "Normal", localized(language, "Conserva el ritmo original.", "Keeps the original pace.")),
    )
    items(effects) { (value, title, description) ->
        SetupChoice(title, description, draft.effectMode == value) { onDraft(draft.copy(effectMode = value)) }
    }
    item { SetupHeading(localized(language, "Cámara", "Camera")) }
    item {
        ChipRow(
            options = listOf("back-main" to localized(language, "Principal", "Main"), "back-wide" to localized(language, "Gran angular", "Wide angle"), "front" to localized(language, "Frontal", "Front")),
            selected = draft.cameraId,
        ) { onDraft(draft.copy(cameraId = it)) }
        Text(
            localized(language, "Si el lente elegido no está disponible, se usará automáticamente la cámara principal.", "If the selected lens is unavailable, the main camera will be used automatically."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    item { SetupHeading(localized(language, "Resolución", "Resolution")) }
    item {
        ChipRow(listOf("720p" to "720p", "1080p" to "1080p"), draft.resolution) {
            onDraft(draft.copy(resolution = it))
        }
    }
    item {
        SliderSetting(localized(language, "Temporizador", "Timer"), "${draft.countdownSeconds} ${localized(language, "segundos", "seconds")}", draft.countdownSeconds.toFloat(), 0f..5f, 4) {
            onDraft(draft.copy(countdownSeconds = it.toInt()))
        }
    }
    item {
        SliderSetting(localized(language, "Calidad", "Quality"), "${draft.bitrateMbps} Mbps", draft.bitrateMbps.toFloat(), 4f..30f, 25) {
            onDraft(draft.copy(bitrateMbps = it.toInt()))
        }
    }
    item { SetupHeading(tr("Audio", "Audio"), tr("Opcional", "Optional")) }
    item {
        AudioConfigurationCard(
            draft = draft,
            onDraft = onDraft,
            importing = importingAudio,
            audioLibrary = audioLibrary,
            audioFilePath = audioFilePath,
            onPickAudio = onPickAudio,
            onRemoveAudio = onRemoveAudio,
            onSelectAudio = onSelectAudio,
            onToggleFavorite = onToggleFavorite,
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.quickPresetLibrary(
    draft: EventSetupDraft,
    language: AppLanguage,
    onApply: (EventSetupDraft) -> Unit,
) {
    item {
        SetupHeading(
            localized(language, "Presets rápidos", "Quick presets"),
            localized(language, "Un punto de partida listo para grabar", "A ready-to-record starting point"),
        )
    }
    item {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(builtInVideoPresets, key = VideoPreset::id) { preset ->
                val selected = draft.effectMode == preset.effectMode && draft.durationSeconds == preset.durationSeconds
                Card(
                    onClick = { onApply(preset.applyTo(draft)) },
                    modifier = Modifier.width(190.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                    colors = CardDefaults.cardColors(
                        containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    ),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(localized(language, preset.titleEs, preset.titleEn), fontWeight = FontWeight.SemiBold)
                        Text(
                            localized(language, preset.descriptionEs, preset.descriptionEn),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "${preset.durationSeconds}s · ${preset.bitrateMbps} Mbps",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.templateLibrary(
    templates: List<EventTemplate>,
    selectedTemplateId: String?,
    language: AppLanguage,
    onApply: ((EventTemplate) -> Unit)?,
    onDelete: ((String) -> Unit)?,
) {
    item { SetupHeading(localized(language, "Plantillas", "Templates"), localized(language, "Opcional", "Optional")) }
    if (templates.isEmpty()) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Text(
                    localized(
                        language,
                        "Cuando termines el diseño, usa “Guardar plantilla” para reutilizar toda esta configuración.",
                        "When the design is ready, use “Save template” to reuse the entire setup.",
                    ),
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    } else {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(templates, key = EventTemplate::id) { template ->
                    TemplateCard(
                        template = template,
                        selected = template.id == selectedTemplateId,
                        language = language,
                        onApply = { onApply?.invoke(template) },
                        onDelete = { onDelete?.invoke(template.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TemplateCard(
    template: EventTemplate,
    selected: Boolean,
    language: AppLanguage,
    onApply: () -> Unit,
    onDelete: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.width(244.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        ),
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else CardDefaults.outlinedCardBorder(),
    ) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(template.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${template.settings.durationSeconds}s · ${template.settings.resolution} · ${effectLabel(template.settings.effectMode, language)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Default.Delete, localized(language, "Eliminar plantilla", "Delete template"))
                }
            }
            OutlinedButton(onClick = onApply, modifier = Modifier.fillMaxWidth()) {
                if (selected) Icon(Icons.Default.Check, null, Modifier.size(17.dp))
                Text(if (selected) localized(language, "Aplicada", "Applied") else localized(language, "Aplicar", "Apply"))
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(localized(language, "Eliminar plantilla", "Delete template")) },
            text = { Text(localized(language, "Se eliminará “${template.name}” de este dispositivo.", "“${template.name}” will be removed from this device.")) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text(localized(language, "Eliminar", "Delete"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(localized(language, "Cancelar", "Cancel")) } },
        )
    }
}

@Composable
private fun SaveTemplateDialog(
    saving: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(tr("Guardar plantilla", "Save template")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Guardará video, efectos, audio y diseño. El nombre y la categoría del evento no se copiarán.", "This saves video, effects, audio and design. The event name and category are not copied."))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text(tr("Nombre de la plantilla", "Template name")) },
                    placeholder = { Text(tr("Ej. Boda elegante", "e.g. Elegant wedding")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank() && !saving) {
                Text(if (saving) tr("Guardando…", "Saving…") else tr("Guardar", "Save"))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text(tr("Cancelar", "Cancel")) } },
    )
}

private fun effectLabel(effectMode: String, language: AppLanguage): String = when (effectMode) {
    "NORMAL_SLOW_REVERSE" -> "Ritmo 360"
    "BOOMERANG" -> "Boomerang"
    "SLOW_MOTION" -> localized(language, "Cámara lenta", "Slow motion")
    "REVERSE" -> localized(language, "Reversa", "Reverse")
    else -> "Normal"
}

private fun localized(language: AppLanguage, spanish: String, english: String): String =
    if (language == AppLanguage.EN) english else spanish

private fun androidx.compose.foundation.lazy.LazyListScope.designEditorStep(
    draft: EventSetupDraft,
    onDraft: (EventSetupDraft) -> Unit,
    hasLogo: Boolean = false,
    importingLogo: Boolean = false,
    onPickLogo: (() -> Unit)? = null,
    onRemoveLogo: (() -> Unit)? = null,
) {
    item { StepIntro("Personaliza el video", "La vista previa muestra posición, estilo y marco antes de grabar.") }
    item { DesignPreview(draft) }
    item {
        OutlinedTextField(
            value = draft.overlayText,
            onValueChange = { onDraft(draft.copy(overlayText = it.take(80))) },
            label = { Text("Texto") },
            placeholder = { Text("Ana & Carlos · 2026") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        )
    }
    item { SetupHeading("Posición del texto") }
    item { PositionPicker(draft.overlayX, draft.overlayY) { x, y -> onDraft(draft.copy(overlayX = x, overlayY = y)) } }
    item {
        SliderSetting("Tamaño del texto", "${(draft.overlayScale * 100).toInt()}%", draft.overlayScale, 0.25f..0.9f, 12) {
            onDraft(draft.copy(overlayScale = it))
        }
    }
    item { SetupHeading("Fuente") }
    item {
        ChipRow(listOf("SANS" to "Moderna", "SERIF" to "Elegante", "MONOSPACE" to "Editorial"), draft.overlayFont) {
            onDraft(draft.copy(overlayFont = it))
        }
    }
    item { SetupHeading("Color") }
    item {
        ColorPicker(draft.overlayColor) { onDraft(draft.copy(overlayColor = it)) }
    }
    item { SetupHeading("Stickers") }
    item {
        ChipRow(
            listOf("NONE" to "Ninguno", "HEARTS" to "Corazones", "STARS" to "Estrellas", "CELEBRATION" to "Fiesta", "RINGS" to "Anillos"),
            draft.sticker,
        ) { onDraft(draft.copy(sticker = it)) }
    }
    if (draft.sticker != "NONE") {
        item { SetupHeading("Posición del sticker") }
        item {
            PositionPicker(draft.stickerX, draft.stickerY) { x, y ->
                onDraft(draft.copy(stickerX = x, stickerY = y))
            }
        }
        item {
            SliderSetting("Tamaño del sticker", "${(draft.stickerScale * 100).toInt()}%", draft.stickerScale, 0.15f..0.8f, 12) {
                onDraft(draft.copy(stickerScale = it))
            }
        }
    }
    item { SetupHeading("Marco") }
    item {
        ChipRow(
            listOf("NONE" to "Ninguno", "CLASSIC_WHITE" to "Clásico", "GOLD" to "Dorado", "NEON" to "Neón"),
            draft.frameStyle,
        ) { onDraft(draft.copy(frameStyle = it)) }
    }
    if (onPickLogo != null) {
        item { SetupHeading("Logo", "Opcional") }
        item {
            if (importingLogo) LinearProgressIndicator(Modifier.fillMaxWidth())
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onPickLogo) { Text(if (hasLogo) "Cambiar logo" else "Elegir logo") }
                if (hasLogo && onRemoveLogo != null) TextButton(onRemoveLogo) { Text("Quitar") }
            }
        }
    }
}

@Composable
private fun StepIntro(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SetupHeading(title: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        trailing?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun SetupChoice(title: String, description: String, selected: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        ),
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else CardDefaults.outlinedCardBorder(),
    ) {
        Row(Modifier.fillMaxWidth().padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) Icon(Icons.Default.Check, "Seleccionado", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun SliderSetting(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValue: (Float) -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(17.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(valueLabel, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            }
            Slider(value, onValue, valueRange = range, steps = steps)
        }
    }
}

@Composable
private fun ChipRow(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options, key = { it.first }) { (value, label) ->
            FilterChip(selected == value, { onSelect(value) }, { Text(label) })
        }
    }
}

@Composable
private fun PositionPicker(selectedX: Float, selectedY: Float, onSelect: (Float, Float) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(0.72f, 0f, -0.72f).forEach { y ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(-0.72f, 0f, 0.72f).forEach { x ->
                    val selected = selectedX == x && selectedY == y
                    Surface(
                        onClick = { onSelect(x, y) },
                        modifier = Modifier.weight(1f).height(42.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (selected) Icon(Icons.Default.Check, "Posición seleccionada", tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorPicker(selected: String, onSelect: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf("#FFFFFF", "#FFD166", "#FF6B9A", "#8EE3F5", "#191724").forEach { hex ->
            val color = Color(android.graphics.Color.parseColor(hex))
            Surface(
                onClick = { onSelect(hex) },
                modifier = Modifier.size(42.dp),
                shape = CircleShape,
                color = color,
                border = BorderStroke(if (selected == hex) 3.dp else 1.dp, if (selected == hex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
            ) {}
        }
    }
}

@Composable
private fun DesignPreview(draft: EventSetupDraft) {
    val textAlignment = normalizedAlignment(draft.overlayX, draft.overlayY)
    val stickerAlignment = normalizedAlignment(draft.stickerX, draft.stickerY)
    val frameColor = when (draft.frameStyle) {
        "GOLD" -> Color(0xFFDDB24B)
        "NEON" -> Color(0xFFB95FFF)
        "CLASSIC_WHITE" -> Color.White
        else -> Color.Transparent
    }
    val font = when (draft.overlayFont) {
        "SERIF" -> FontFamily.Serif
        "MONOSPACE" -> FontFamily.Monospace
        else -> FontFamily.SansSerif
    }
    val sticker = when (draft.sticker) {
        "HEARTS" -> "♥ ♥"
        "STARS" -> "★ ★"
        "CELEBRATION" -> "✦ ✦"
        "RINGS" -> "○ ◌"
        else -> ""
    }
    Box(
        Modifier.fillMaxWidth().aspectRatio(9f / 13f)
            .background(Color(0xFF211A35), RoundedCornerShape(22.dp))
            .then(if (draft.frameStyle == "NONE") Modifier else Modifier.border(8.dp, frameColor, RoundedCornerShape(22.dp)))
            .padding(22.dp),
    ) {
        Text("Vista previa", color = Color.White.copy(alpha = 0.45f), modifier = Modifier.align(Alignment.Center))
        if (sticker.isNotBlank()) {
            Text(
                sticker,
                color = Color.White,
                fontSize = (16 + draft.stickerScale * 40).sp,
                modifier = Modifier.align(stickerAlignment).padding(8.dp),
            )
        }
        if (draft.overlayText.isNotBlank()) {
            Text(
                draft.overlayText,
                color = Color(android.graphics.Color.parseColor(draft.overlayColor)),
                fontFamily = font,
                fontWeight = FontWeight.Bold,
                fontSize = (14 + draft.overlayScale * 20).sp,
                modifier = Modifier.align(textAlignment).padding(8.dp),
            )
        }
    }
}

private fun normalizedAlignment(x: Float, y: Float): Alignment = when {
    y > 0.3f && x < -0.3f -> Alignment.TopStart
    y > 0.3f && x > 0.3f -> Alignment.TopEnd
    y > 0.3f -> Alignment.TopCenter
    y < -0.3f && x < -0.3f -> Alignment.BottomStart
    y < -0.3f && x > 0.3f -> Alignment.BottomEnd
    y < -0.3f -> Alignment.BottomCenter
    x < -0.3f -> Alignment.CenterStart
    x > 0.3f -> Alignment.CenterEnd
    else -> Alignment.Center
}

internal fun EventSettingsDto.toDraft() = EventSetupDraft(
    durationSeconds = durationSeconds.coerceIn(5, 15),
    resolution = if (resolution == "720p") "720p" else "1080p",
    cameraId = cameraId,
    countdownSeconds = countdownSeconds.coerceIn(0, 5),
    bitrateMbps = ((bitrate ?: 12_000_000) / 1_000_000).coerceIn(4, 30),
    effectMode = effectMode,
    overlayText = overlayText,
    overlayX = overlayX,
    overlayY = overlayY,
    overlayScale = overlayScale,
    overlayFont = overlayFont,
    overlayColor = overlayColor,
    sticker = sticker,
    stickerX = stickerX,
    stickerY = stickerY,
    stickerScale = stickerScale,
    frameStyle = frameStyle,
    design = if (design.elements.isNotEmpty() || design.frameAsset != "NONE") design else legacyDesign(),
    audioAssetId = audioAssetId,
    audioName = audioName,
    audioMusicVolume = audioMusicVolume.coerceIn(0f, 1f),
    audioMicVolume = audioMicVolume.coerceIn(0f, 1f),
    audioStartSeconds = audioStartSeconds.coerceAtLeast(0f),
    audioFadeInSeconds = audioFadeInSeconds.coerceIn(0f, 5f),
    audioFadeOutSeconds = audioFadeOutSeconds.coerceIn(0f, 5f),
    coverAssetId = coverAssetId,
)

private fun EventSettingsDto.legacyDesign(): OverlayTemplate {
    val elements = buildList {
        if (overlayText.isNotBlank()) add(
            OverlayElement(
                id = "legacy_text",
                type = "TEXT",
                content = overlayText,
                font = overlayFont,
                fontSize = 64f,
                color = overlayColor,
                x = (overlayX + 1f) / 2f,
                y = (1f - overlayY) / 2f,
                scale = overlayScale.coerceIn(0.2f, 4f),
                zIndex = 1,
            ),
        )
        if (sticker != "NONE") add(
            OverlayElement(
                id = "legacy_sticker",
                type = "STICKER",
                asset = when (sticker) {
                    "HEARTS" -> "sticker_fiesta_10.webp"
                    "STARS" -> "sticker_fiesta_06.webp"
                    "RINGS" -> "sticker_fiesta_01.webp"
                    else -> "sticker_fiesta_08.webp"
                },
                fontSize = 280f,
                x = (stickerX + 1f) / 2f,
                y = (1f - stickerY) / 2f,
                scale = stickerScale.coerceIn(0.2f, 4f),
                zIndex = 2,
            ),
        )
    }
    val importedFrame = when (frameStyle) {
        "CLASSIC_WHITE" -> "frame_boda_01.webp"
        "GOLD" -> "frame_boda_02.webp"
        "NEON" -> "frame_xv_02.webp"
        else -> "NONE"
    }
    return OverlayTemplate(frameAsset = importedFrame, elements = elements)
}
