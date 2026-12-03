@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.cabina360.operator.ui

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.cabina360.operator.AppContainer
import com.cabina360.operator.data.presets.EventRecordingPreset
import com.cabina360.operator.data.presets.equalSpeedSegments
import com.cabina360.operator.data.presets.resizeSegments
import com.cabina360.operator.data.presets.speedEffectOptions
import com.cabina360.operator.data.presets.updateSegmentSpeed
import com.cabina360.operator.data.templates.builtInVideoPresets
import com.cabina360.operator.data.video.QualityPreset
import com.cabina360.operator.data.video.VideoQuality
import com.cabina360.operator.ui.editor.VisualDesignEditor
import com.cabina360.operator.ui.editor.VisualTemplateOverlay
import com.cabina360.operator.ui.theme.LocalCabinaExtraColors
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private enum class ConfigSheet { CATEGORY, COVER, LOGO, MUSIC, SPEED, TEMPLATES }

private data class EffectOption(val id: String, val title: @Composable () -> String, val detail: @Composable () -> String)

private val effectOptions = listOf(
    EffectOption("NORMAL_SLOW_REVERSE", { "Ritmo 360" }, { tr("Mitad normal, mitad en cámara lenta y después todo en reversa.", "Half normal, half slow motion, then all in reverse.") }),
    EffectOption("BOOMERANG", { "Boomerang" }, { tr("El clip avanza y regresa.", "The clip plays forward and back.") }),
    EffectOption("SLOW_MOTION", { tr("Cámara lenta", "Slow motion") }, { tr("Todo el clip a la mitad de velocidad.", "The whole clip at half speed.") }),
    EffectOption("REVERSE", { tr("Reversa", "Reverse") }, { tr("Todo el movimiento se reproduce al revés.", "All motion plays backwards.") }),
    EffectOption("NORMAL", { "Normal" }, { tr("Conserva el ritmo original.", "Keeps the original pace.") }),
)

@Composable
internal fun effectLabel(effectMode: String): String = when (effectMode) {
    "NORMAL_SLOW_REVERSE" -> "Ritmo 360"
    "BOOMERANG" -> "Boomerang"
    "SLOW_MOTION" -> tr("Cámara lenta", "Slow motion")
    "REVERSE" -> tr("Reversa", "Reverse")
    else -> "Normal"
}

/**
 * Pantalla única para crear y editar un evento. Reemplaza al asistente de creación y al
 * editor "Personalizar evento", que tenían opciones distintas y se sobrescribían.
 */
@Composable
fun EventConfiguratorScreen(
    container: AppContainer,
    eventId: String?,
    onClose: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val vm: EventConfiguratorViewModel = viewModel(factory = EventConfiguratorViewModelFactory(container, eventId))
    val state by vm.state.collectAsStateWithLifecycle()
    val draft = state.draft
    var sheet by remember { mutableStateOf<ConfigSheet?>(null) }
    var showDesignEditor by remember { mutableStateOf(false) }
    var showTrim by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var showSaveTemplate by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importCover) }
    val coverCamera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap -> bitmap?.let(vm::importCover) }
    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importLogo) }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importAudio) }
    val imageTypes = arrayOf("image/png", "image/jpeg", "image/webp")

    fun requestClose() {
        if (state.isDirty && !state.saving) showDiscard = true else onClose()
    }
    BackHandler(onBack = ::requestClose)
    LaunchedEffect(state.savedEventId) { state.savedEventId?.let(onSaved) }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            vm.clearFeedback()
        }
    }

    val audioPath = vm.audioFilePath(draft)
    val audioDuration by rememberAudioDuration(audioPath)
    val typeName = state.types.firstOrNull { it.id == draft.typeId }?.name

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            CabinaNavBar(
                title = if (state.editing) tr("Editar evento", "Edit event") else tr("Nuevo evento", "New event"),
                leading = { NavTextButton(tr("Cancelar", "Cancel"), ::requestClose) },
            )
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
                HorizontalDivider(thickness = 0.5.dp, color = LocalCabinaExtraColors.current.separator)
                // Regla de dominio: un evento necesita nombre y categoría; sin ellos el botón se deshabilita.
                val missingRequired = com.cabina360.operator.domain.FormValidation.event(state.draft.name, state.draft.typeId) != null
                if (missingRequired && !state.loading) {
                    Text(
                        tr("Escribe un nombre (mínimo 3 letras) y elige una categoría para continuar.", "Enter a name (at least 3 letters) and choose a category to continue."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                PrimaryButton(
                    text = if (state.editing) tr("Guardar cambios", "Save changes") else tr("Crear evento", "Create event"),
                    onClick = vm::save,
                    loading = state.saving,
                    enabled = !state.loading && state.importing == null && !missingRequired,
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        },
    ) { padding ->
        if (state.loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp),
        ) {
            item(key = "summary") {
                ConfigSummaryCard(draft = draft, typeName = typeName, coverPath = vm.imagePath(draft.coverAssetId))
            }
            state.error?.let { message -> item(key = "error") { InlineMessage(message) } }

            item(key = "event") {
                GroupedSection(header = tr("Evento", "Event")) {
                    row {
                        GroupedTextFieldRow(
                            label = tr("Nombre", "Name"),
                            value = draft.name,
                            onValueChange = { value -> vm.update { it.copy(name = value.take(180)) } },
                            placeholder = tr("Boda Ana y Carlos", "Ana & Carlos wedding"),
                            keyboardOptions = NameKeyboard,
                        )
                    }
                    row {
                        GroupedRow(
                            title = tr("Categoría", "Category"),
                            value = typeName ?: tr("Elegir", "Choose"),
                            onClick = { sheet = ConfigSheet.CATEGORY },
                        )
                    }
                    row {
                        GroupedRow(
                            title = tr("Portada", "Cover"),
                            subtitle = tr("Para reconocer el evento en tu lista", "To recognize the event in your list"),
                            value = if (draft.coverAssetId.isBlank()) tr("Agregar", "Add") else tr("Cambiar", "Change"),
                            onClick = { sheet = ConfigSheet.COVER },
                            trailing = if (state.importing == ImportTarget.COVER) ({ CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }) else null,
                        )
                    }
                }
            }

            item(key = "recording") {
                GroupedSection(
                    header = tr("Grabación", "Recording"),
                    footer = if (draft.captureMode == EventSetupDraft.CAPTURE_PHOTO) {
                        tr("La captura de fotos llegará pronto: por ahora la cámara graba video.", "Photo capture is coming soon: for now the camera records video.")
                    } else {
                        null
                    },
                ) {
                    row {
                        SegmentedRow(tr("Modo", "Mode"), content = {
                            SegmentedControl(
                                options = listOf(EventSetupDraft.CAPTURE_VIDEO to tr("Video 360", "360 video"), EventSetupDraft.CAPTURE_PHOTO to tr("Fotos", "Photos")),
                                selected = draft.captureMode,
                                onSelect = { mode -> vm.update { it.copy(captureMode = mode) } },
                            )
                        })
                    }
                    row {
                        StepperRow(
                            title = tr("Duración", "Duration"),
                            valueLabel = tr("${draft.durationSeconds} segundos", "${draft.durationSeconds} seconds"),
                            value = draft.durationSeconds,
                            range = EventSetupDraft.MIN_DURATION..EventSetupDraft.MAX_DURATION,
                            onValueChange = { value -> vm.update { it.copy(durationSeconds = value) } },
                        )
                    }
                    row {
                        StepperRow(
                            title = tr("Cuenta regresiva", "Countdown"),
                            valueLabel = if (draft.countdownSeconds == 0) tr("Sin cuenta regresiva", "No countdown") else tr("${draft.countdownSeconds} segundos", "${draft.countdownSeconds} seconds"),
                            value = draft.countdownSeconds,
                            range = 0..5,
                            onValueChange = { value -> vm.update { it.copy(countdownSeconds = value) } },
                        )
                    }
                    if (draft.captureMode == EventSetupDraft.CAPTURE_VIDEO) {
                        row {
                            SwitchRow(
                                title = tr("Empezar con el giro", "Start when it spins"),
                                subtitle = tr("Graba sola cuando la plataforma 360 empieza a girar", "Records automatically when the 360 platform starts spinning"),
                                checked = draft.motionSensorEnabled,
                                onCheckedChange = { checked -> vm.update { it.copy(motionSensorEnabled = checked) } },
                            )
                        }
                    }
                }
            }

            item(key = "effect") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    GroupedSection(
                        header = tr("Efecto", "Effect"),
                        footer = tr(
                            "Todos los efectos se aplican en el teléfono al terminar de grabar. Si un teléfono no puede hacer Reversa, Boomerang o Ritmo 360, se terminan en el servidor cuando hay internet.",
                            "Every effect is applied on the phone right after recording. If a phone can't do Reverse, Boomerang or Ritmo 360, the server finishes them when online.",
                        ),
                    ) {
                        effectOptions.forEach { option ->
                            row {
                                CheckRow(
                                    title = option.title(),
                                    subtitle = option.detail(),
                                    selected = draft.effectMode == option.id,
                                    onClick = { vm.update { it.copy(effectMode = option.id) } },
                                )
                            }
                        }
                    }
                    GroupedSection(
                        footer = tr(
                            "Cambia la velocidad por partes del clip (por ejemplo 1x – 0.5x – 1x). Funciona con Normal, Reversa y Boomerang.",
                            "Changes speed by parts of the clip (e.g. 1x – 0.5x – 1x). Works with Normal, Reverse and Boomerang.",
                        ),
                    ) {
                        row {
                            GroupedRow(
                                title = tr("Velocidad por tramos", "Speed ramps"),
                                icon = Icons.Default.Speed,
                                iconColor = TileColors.Orange,
                                value = if (draft.customSpeedActive) draft.speedSegments.joinToString(" – ") { formatSpeed(it.speed) } else tr("No", "Off"),
                                enabled = draft.supportsSpeedSegments,
                                onClick = { sheet = ConfigSheet.SPEED },
                            )
                        }
                    }
                }
            }

            item(key = "music") {
                GroupedSection(
                    header = tr("Música", "Music"),
                    footer = tr("La música se mezcla con el sonido del micrófono en cada video.", "Music is mixed with the microphone sound in every video."),
                ) {
                    row {
                        GroupedRow(
                            title = tr("Canción", "Song"),
                            icon = Icons.Default.MusicNote,
                            iconColor = TileColors.Pink,
                            value = draft.audioName.ifBlank { tr("Ninguna", "None") },
                            onClick = { sheet = ConfigSheet.MUSIC },
                            trailing = if (state.importing == ImportTarget.AUDIO) ({ CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }) else null,
                        )
                    }
                    if (draft.audioAssetId.isNotBlank() && audioPath == null) {
                        row {
                            InlineMessage(
                                tr("Esta canción no está guardada en este teléfono. Vuelve a importarla para usarla.", "This song is not stored on this phone. Import it again to use it."),
                                tone = BadgeTone.WARNING,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                    if (audioPath != null) {
                        row {
                            GroupedRow(
                                title = tr("Recortar", "Trim"),
                                icon = Icons.Default.ContentCut,
                                iconColor = TileColors.Indigo,
                                value = trimLabel(draft.audioStartSeconds, draft.audioEndSeconds),
                                onClick = { showTrim = true },
                            )
                        }
                        row { AudioPreviewRow(audioPath, (draft.audioStartSeconds * 1_000).toLong(), draft.audioMusicVolume) }
                        row {
                            SliderRow(tr("Volumen de la música", "Music volume"), "${(draft.audioMusicVolume * 100).toInt()} %", draft.audioMusicVolume, 0f..1f, { v ->
                                vm.update { it.copy(audioMusicVolume = v) }
                            })
                        }
                        row {
                            SliderRow(tr("Volumen del micrófono", "Microphone volume"), "${(draft.audioMicVolume * 100).toInt()} %", draft.audioMicVolume, 0f..1f, { v ->
                                vm.update { it.copy(audioMicVolume = v) }
                            })
                        }
                        row {
                            SliderRow(tr("Entrada suave", "Fade in"), "${"%.1f".format(draft.audioFadeInSeconds)} s", draft.audioFadeInSeconds, 0f..5f, { v ->
                                vm.update { it.copy(audioFadeInSeconds = v) }
                            })
                        }
                        row {
                            SliderRow(tr("Salida suave", "Fade out"), "${"%.1f".format(draft.audioFadeOutSeconds)} s", draft.audioFadeOutSeconds, 0f..5f, { v ->
                                vm.update { it.copy(audioFadeOutSeconds = v) }
                            })
                        }
                    }
                }
            }

            item(key = "design") {
                GroupedSection(header = tr("Diseño", "Design")) {
                    row {
                        GroupedRow(
                            title = tr("Marco, textos y stickers", "Frame, text and stickers"),
                            subtitle = designSummary(draft),
                            icon = Icons.Default.Palette,
                            iconColor = TileColors.Purple,
                            onClick = { showDesignEditor = true },
                        )
                    }
                    if (draft.design.elements.isNotEmpty() || draft.design.frameAsset != "NONE") {
                        row { DesignPreviewRow(draft) }
                    }
                    row {
                        GroupedRow(
                            title = tr("Logo", "Logo"),
                            subtitle = tr("Imagen pequeña en una esquina del video", "Small image in a corner of the video"),
                            icon = Icons.Default.Image,
                            iconColor = TileColors.Orange,
                            value = if (draft.logoAssetId.isBlank()) tr("Agregar", "Add") else tr("Cambiar", "Change"),
                            onClick = { sheet = ConfigSheet.LOGO },
                            trailing = if (state.importing == ImportTarget.LOGO) ({ CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }) else null,
                        )
                    }
                }
            }

            item(key = "camera") {
                val deliveryMbps = draft.deliveryBitrate / 1_000_000f
                val megabytesPer10s = VideoQuality.megabytesPerSecond(draft.deliveryBitrate) * 10f
                GroupedSection(
                    header = tr("Cámara y calidad", "Camera and quality"),
                    footer = tr(
                        "Video final: ${"%.0f".format(deliveryMbps)} Mbps, unos ${"%.0f".format(megabytesPer10s)} MB por cada 10 s. " +
                            "60 fps hace la cámara lenta mucho más fluida. Si el teléfono no admite 4K o 60 fps con el lente elegido, " +
                            "la cámara usa lo más alto que permita y te lo avisa.",
                        "Final video: ${"%.0f".format(deliveryMbps)} Mbps, about ${"%.0f".format(megabytesPer10s)} MB per 10 s. " +
                            "60 fps makes slow motion much smoother. If the phone does not support 4K or 60 fps with the chosen lens, " +
                            "the camera uses the highest it allows and tells you.",
                    ),
                ) {
                    row {
                        SegmentedRow(tr("Cámara", "Camera"), content = {
                            SegmentedControl(
                                options = listOf("back-main" to tr("Principal", "Main"), "back-wide" to tr("Gran angular", "Wide"), "front" to tr("Frontal", "Front")),
                                selected = draft.cameraId,
                                onSelect = { id -> vm.update { it.copy(cameraId = id) } },
                            )
                        })
                    }
                    row {
                        SegmentedRow(tr("Resolución", "Resolution"), content = {
                            SegmentedControl(
                                options = listOf("720p" to "720p", "1080p" to "1080p", "4K" to "4K"),
                                selected = draft.resolution,
                                onSelect = { value -> vm.update { it.copy(resolution = value) } },
                            )
                        })
                    }
                    row {
                        SegmentedRow(
                            tr("Cuadros por segundo", "Frames per second"),
                            subtitle = tr("Más cuadros = movimiento y cámara lenta más fluidos", "More frames = smoother motion and slow motion"),
                            content = {
                                SegmentedControl(
                                    options = VideoQuality.FRAME_RATES.map { it to "$it fps" },
                                    selected = draft.frameRate,
                                    onSelect = { fps -> vm.update { it.copy(frameRate = fps) } },
                                )
                            },
                        )
                    }
                    row {
                        SegmentedRow(tr("Calidad", "Quality"), content = {
                            SegmentedControl(
                                options = listOf(
                                    QualityPreset.BALANCED.id to tr("Equilibrada", "Balanced"),
                                    QualityPreset.HIGH.id to tr("Alta", "High"),
                                    QualityPreset.MAXIMUM.id to tr("Máxima", "Maximum"),
                                ),
                                selected = draft.quality,
                                onSelect = { id -> vm.update { it.copy(quality = id) } },
                            )
                        })
                    }
                }
            }

            item(key = "templates") {
                GroupedSection(
                    header = tr("Plantillas", "Templates"),
                    footer = tr(
                        "Una plantilla guarda efecto, música, diseño y cámara para usarlos en otros eventos.",
                        "A template stores effect, music, design and camera to reuse them in other events.",
                    ),
                ) {
                    row {
                        GroupedRow(
                            title = tr("Aplicar plantilla", "Apply template"),
                            icon = Icons.Default.Layers,
                            iconColor = TileColors.Indigo,
                            onClick = { sheet = ConfigSheet.TEMPLATES },
                        )
                    }
                    row {
                        GroupedRow(
                            title = tr("Guardar como plantilla", "Save as template"),
                            icon = Icons.Default.BookmarkAdd,
                            iconColor = TileColors.Teal,
                            onClick = { showSaveTemplate = true },
                        )
                    }
                }
            }
        }
    }

    when (sheet) {
        ConfigSheet.CATEGORY -> OptionsSheet(tr("Categoría", "Category"), onDismiss = { sheet = null }) {
            GroupedSection {
                state.types.forEach { type ->
                    row {
                        CheckRow(type.name, selected = draft.typeId == type.id, onClick = {
                            vm.update { it.copy(typeId = type.id) }
                            sheet = null
                        })
                    }
                }
            }
            if (state.types.isEmpty()) {
                Text(tr("No se pudieron cargar las categorías. Revisa la conexión.", "Categories could not be loaded. Check the connection."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        ConfigSheet.COVER -> OptionsSheet(tr("Portada", "Cover"), onDismiss = { sheet = null }) {
            ImageActions(
                hasImage = draft.coverAssetId.isNotBlank(),
                onGallery = { sheet = null; coverPicker.launch(imageTypes) },
                onCamera = { sheet = null; coverCamera.launch(null) },
                onRemove = { sheet = null; vm.update { it.copy(coverAssetId = "") } },
            )
        }
        ConfigSheet.LOGO -> OptionsSheet(tr("Logo", "Logo"), onDismiss = { sheet = null }) {
            ImageActions(
                hasImage = draft.logoAssetId.isNotBlank(),
                onGallery = { sheet = null; logoPicker.launch(imageTypes) },
                onCamera = null,
                onRemove = { sheet = null; vm.update { it.copy(logoAssetId = "") } },
            )
        }
        ConfigSheet.MUSIC -> OptionsSheet(tr("Música", "Music"), onDismiss = { sheet = null }) {
            GroupedSection {
                row {
                    GroupedRow(
                        title = tr("Importar desde Archivos", "Import from Files"),
                        icon = Icons.Default.Add,
                        iconColor = TileColors.Blue,
                        onClick = {
                            sheet = null
                            audioPicker.launch(arrayOf("audio/mpeg", "audio/aac", "audio/mp4", "audio/wav", "audio/flac", "audio/*"))
                        },
                    )
                }
                row { CheckRow(tr("Sin música", "No music"), selected = draft.audioAssetId.isBlank(), onClick = { vm.removeAudio(); sheet = null }) }
            }
            if (state.audioLibrary.isNotEmpty()) {
                GroupedSection(header = tr("Tu biblioteca", "Your library")) {
                    state.audioLibrary.sortedByDescending { it.favorite }.forEach { audio ->
                        row {
                            Row(
                                Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp).pressable { vm.selectAudio(audio); sheet = null }.padding(start = 16.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(audio.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                if (draft.audioAssetId == audio.id) {
                                    Text("✓", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(end = 4.dp))
                                }
                                IconButton({ vm.toggleFavorite(audio.id) }) {
                                    Icon(
                                        if (audio.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        if (audio.favorite) tr("Quitar de favoritos", "Remove from favorites") else tr("Marcar como favorita", "Mark as favorite"),
                                        tint = if (audio.favorite) TileColors.Pink else MaterialTheme.colorScheme.outline,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        ConfigSheet.SPEED -> OptionsSheet(tr("Velocidad por tramos", "Speed ramps"), onDismiss = { sheet = null }) {
            SpeedSheetContent(draft, onChange = { segments -> vm.update { it.copy(speedSegments = segments) } })
        }
        ConfigSheet.TEMPLATES -> OptionsSheet(tr("Plantillas", "Templates"), onDismiss = { sheet = null }) {
            GroupedSection(header = tr("Rápidas", "Quick")) {
                builtInVideoPresets.forEach { preset ->
                    row {
                        GroupedRow(
                            title = tr(preset.titleEs, preset.titleEn),
                            subtitle = "${tr(preset.descriptionEs, preset.descriptionEn)} · ${preset.durationSeconds} s",
                            onClick = { vm.applyQuickPreset(preset); sheet = null },
                            chevron = false,
                        )
                    }
                }
            }
            GroupedSection(
                header = tr("Mis plantillas", "My templates"),
                footer = if (state.templates.isEmpty()) tr("Aún no tienes plantillas. Usa “Guardar como plantilla”.", "You have no templates yet. Use “Save as template”.") else null,
            ) {
                state.templates.forEach { template ->
                    row {
                        GroupedRow(
                            title = template.name,
                            subtitle = "${effectLabel(template.settings.effectMode)} · ${template.settings.durationSeconds} s" +
                                (template.settings.audioName.takeIf(String::isNotBlank)?.let { " · ♪ $it" } ?: ""),
                            onClick = { vm.applyTemplate(template); sheet = null },
                            chevron = false,
                            trailing = {
                                IconButton({ vm.deleteTemplate(template.id) }) {
                                    Icon(Icons.Default.DeleteOutline, tr("Eliminar plantilla", "Delete template"), tint = MaterialTheme.colorScheme.error)
                                }
                            },
                        )
                    }
                }
            }
            if (state.legacyPresets.isNotEmpty()) {
                GroupedSection(
                    header = tr("Guardadas con el editor anterior", "Saved with the previous editor"),
                    footer = tr("Al aplicarlas se copian a la configuración de este evento.", "Applying one copies it into this event's settings."),
                ) {
                    state.legacyPresets.forEach { preset: EventRecordingPreset ->
                        row {
                            GroupedRow(
                                title = preset.name.ifBlank { tr("Sin nombre", "Untitled") },
                                subtitle = "${preset.recordingDurationSeconds} s" + (preset.musicName?.let { " · ♪ $it" } ?: ""),
                                onClick = { vm.applyLegacyPreset(preset); sheet = null },
                                chevron = false,
                            )
                        }
                    }
                }
            }
        }
        null -> Unit
    }

    if (showDesignEditor) {
        Dialog(
            onDismissRequest = { showDesignEditor = false },
            // El editor maneja "atrás" (cierra paneles o pregunta si descartar los cambios).
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnBackPress = false),
        ) {
            VisualDesignEditor(
                template = draft.design,
                onTemplateChange = { design -> vm.update { it.copy(design = design) } },
                onClose = { showDesignEditor = false },
                eventTypeCode = state.types.firstOrNull { it.id == draft.typeId }?.code,
            )
        }
    }
    if (showTrim && audioPath != null) {
        val duration = audioDuration.coerceAtLeast(1_000L)
        MusicTrimModal(
            filePath = audioPath,
            fileName = draft.audioName.ifBlank { tr("Música del evento", "Event music") },
            durationMs = duration,
            initialStartMs = (draft.audioStartSeconds * 1_000).toLong(),
            initialEndMs = draft.audioEndSeconds.takeIf { it > 0f }?.let { (it * 1_000).toLong() } ?: duration,
            minimumSelectionMs = draft.estimatedFinalDurationMs(),
            onDismiss = { showTrim = false },
            onConfirm = { start, end ->
                vm.update { it.copy(audioStartSeconds = start / 1_000f, audioEndSeconds = end / 1_000f) }
                showTrim = false
            },
        )
    }
    if (showDiscard) {
        AlertDialog(
            onDismissRequest = { showDiscard = false },
            title = { Text(tr("¿Descartar los cambios?", "Discard changes?")) },
            text = { Text(tr("Lo que modificaste en esta pantalla no se guardará.", "What you changed on this screen will not be saved.")) },
            confirmButton = {
                TextButton({ showDiscard = false; onClose() }) {
                    Text(tr("Descartar", "Discard"), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = { TextButton({ showDiscard = false }) { Text(tr("Seguir editando", "Keep editing")) } },
        )
    }
    if (showSaveTemplate) {
        var name by remember { mutableStateOf(draft.name) }
        AlertDialog(
            onDismissRequest = { showSaveTemplate = false },
            title = { Text(tr("Guardar como plantilla", "Save as template")) },
            text = {
                CabinaTextField(
                    value = name,
                    onValueChange = { name = it.take(50) },
                    label = tr("Nombre de la plantilla", "Template name"),
                    placeholder = tr("Boda elegante", "Elegant wedding"),
                    keyboardOptions = NameKeyboard,
                )
            },
            confirmButton = {
                TextButton({ vm.saveTemplate(name); showSaveTemplate = false }, enabled = name.isNotBlank()) {
                    Text(tr("Guardar", "Save"), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = { TextButton({ showSaveTemplate = false }) { Text(tr("Cancelar", "Cancel")) } },
        )
    }
}

@Composable
private fun ConfigSummaryCard(draft: EventSetupDraft, typeName: String?, coverPath: String?) {
    CabinaCard {
        Box(Modifier.fillMaxWidth().height(156.dp)) {
            if (coverPath != null) {
                EventCoverImage(coverPath, Modifier.fillMaxSize())
            } else {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF0A84FF), Color(0xFF5E5CE6)))))
                Icon(
                    Icons.Default.Videocam,
                    null,
                    tint = Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.align(Alignment.TopEnd).padding(18.dp).size(44.dp),
                )
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.62f))))
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Text(
                    draft.name.ifBlank { tr("Evento sin nombre", "Untitled event") },
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(typeName ?: tr("Sin categoría", "No category"), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusBadge(effectLabel(draft.effectMode), BadgeTone.INFO)
            StatusBadge("${draft.durationSeconds} s", BadgeTone.NEUTRAL)
            if (draft.audioName.isNotBlank()) {
                StatusBadge("♪ ${draft.audioName}", BadgeTone.NEUTRAL, Modifier.weight(1f, fill = false))
            }
        }
    }
}

@Composable
private fun DesignPreviewRow(draft: EventSetupDraft) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(78.dp).aspectRatio(9f / 16f).clip(RoundedCornerShape(10.dp)).background(Brush.verticalGradient(listOf(Color(0xFF2C2C2E), Color(0xFF1C1C1E)))),
        ) {
            VisualTemplateOverlay(draft.design, Modifier.fillMaxSize())
        }
        Text(
            tr("Así se verá encima de cada video. Tócalo en “Marco, textos y stickers” para editarlo.", "This is how it will look on every video. Edit it in “Frame, text and stickers”."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun designSummary(draft: EventSetupDraft): String {
    val elements = draft.design.elements.size
    val frame = draft.design.frameAsset.takeIf { it != "NONE" }?.let(com.cabina360.operator.data.video.FrameCatalog::label)
    return when {
        elements == 0 && frame == null -> tr("Sin diseño", "None")
        frame != null && elements == 0 -> tr("Marco “$frame”", "Frame “$frame”")
        frame != null -> tr("Marco “$frame” + $elements", "Frame “$frame” + $elements")
        elements == 1 -> tr("1 elemento", "1 item")
        else -> tr("$elements elementos", "$elements items")
    }
}

@Composable
private fun ImageActions(hasImage: Boolean, onGallery: () -> Unit, onCamera: (() -> Unit)?, onRemove: () -> Unit) {
    GroupedSection {
        row { GroupedRow(tr("Elegir de la galería", "Choose from gallery"), icon = Icons.Default.PhotoLibrary, iconColor = TileColors.Blue, onClick = onGallery, chevron = false) }
        if (onCamera != null) {
            row { GroupedRow(tr("Tomar foto", "Take photo"), icon = Icons.Default.CameraAlt, iconColor = TileColors.Gray, onClick = onCamera, chevron = false) }
        }
        if (hasImage) {
            row {
                GroupedRow(
                    tr("Quitar", "Remove"),
                    icon = Icons.Default.DeleteOutline,
                    iconColor = TileColors.Red,
                    titleColor = MaterialTheme.colorScheme.error,
                    onClick = onRemove,
                    chevron = false,
                )
            }
        }
    }
}

@Composable
private fun SpeedSheetContent(draft: EventSetupDraft, onChange: (List<com.cabina360.operator.data.presets.SpeedSegment>) -> Unit) {
    val segments = draft.speedSegments.ifEmpty { equalSpeedSegments(listOf(1f)) }
    GroupedSection(header = tr("Combinaciones", "Combinations")) {
        speedEffectOptions.filter { it.speeds != null }.forEach { option ->
            val speeds = requireNotNull(option.speeds)
            row {
                CheckRow(
                    title = if (option.id == EventRecordingPreset.SPEED_NORMAL) tr("Sin tramos (1x)", "No ramps (1x)") else option.label.replace(" - ", " – "),
                    selected = segments.map { it.speed } == speeds,
                    onClick = { onChange(if (speeds.all { it == 1f }) emptyList() else equalSpeedSegments(speeds)) },
                )
            }
        }
    }
    GroupedSection(
        header = tr("Personalizado", "Custom"),
        footer = tr("Cada tramo dura lo mismo. Velocidades menores de 1x hacen cámara lenta.", "All ramps last the same. Speeds below 1x are slow motion."),
    ) {
        row {
            StepperRow(
                title = tr("Tramos", "Ramps"),
                valueLabel = "${segments.size}",
                value = segments.size,
                range = 1..EventRecordingPreset.MAX_SPEED_SEGMENTS,
                onValueChange = { count -> onChange(resizeSegments(segments, count)) },
            )
        }
        segments.forEachIndexed { index, segment ->
            row {
                val allowed = EventRecordingPreset.ALLOWED_SPEEDS
                val position = allowed.indexOfFirst { it == segment.speed }.coerceAtLeast(0)
                SliderRow(
                    title = tr("Tramo ${index + 1}", "Ramp ${index + 1}"),
                    valueLabel = formatSpeed(segment.speed),
                    value = position.toFloat(),
                    range = 0f..(allowed.size - 1).toFloat(),
                    steps = allowed.size - 2,
                    onValueChange = { v -> onChange(updateSegmentSpeed(segments, index, allowed[v.toInt().coerceIn(0, allowed.size - 1)])) },
                )
            }
        }
    }
}

/** Hoja inferior con título y botón "Listo", fondo agrupado. */
@Composable
private fun OptionsSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.Center))
                Box(Modifier.align(Alignment.CenterEnd)) { NavTextButton(tr("Listo", "Done"), onDismiss, emphasized = true) }
            }
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) { content() }
        }
    }
}

@Composable
private fun AudioPreviewRow(filePath: String, startMs: Long, volume: Float) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val player = remember(filePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(File(filePath))))
            prepare()
        }
    }
    var playing by remember(player) { mutableStateOf(false) }
    var position by remember(player) { mutableLongStateOf(startMs) }
    DisposableEffect(player, lifecycleOwner) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) player.pause() }
        player.addListener(listener)
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(startMs) {
        player.seekTo(startMs)
        position = startMs
    }
    LaunchedEffect(volume) { player.volume = volume }
    LaunchedEffect(player) {
        while (isActive) {
            position = player.currentPosition.coerceAtLeast(0L)
            delay(250)
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable { if (player.isPlaying) player.pause() else player.play() }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(15.dp)).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                if (playing) tr("Pausar", "Pause") else tr("Escuchar desde el inicio elegido", "Listen from the chosen start"),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(formatClock(position), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (playing) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
}

@Composable
private fun rememberAudioDuration(filePath: String?): State<Long> = produceState(0L, filePath) {
    value = withContext(Dispatchers.IO) {
        val file = filePath?.let(::File)?.takeIf(File::isFile) ?: return@withContext 0L
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: RuntimeException) {
            0L
        } finally {
            retriever.release()
        }
    }
}

@Composable
private fun trimLabel(startSeconds: Float, endSeconds: Float): String = when {
    endSeconds > 0f -> "${formatClock((startSeconds * 1_000).toLong())} – ${formatClock((endSeconds * 1_000).toLong())}"
    startSeconds > 0f -> tr("Desde ${formatClock((startSeconds * 1_000).toLong())}", "From ${formatClock((startSeconds * 1_000).toLong())}")
    else -> tr("Desde el inicio", "From the start")
}

private fun formatClock(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0L) / 1_000L
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

internal fun formatSpeed(value: Float): String = if (value % 1f == 0f) "${value.toInt()}x" else "${value}x"
