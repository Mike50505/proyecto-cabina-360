@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@file:androidx.annotation.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)

package com.cabina360.operator.ui

import com.cabina360.operator.BuildConfig
import com.cabina360.operator.data.video.VideoQuality
import com.cabina360.operator.data.video.QualityPreset
import com.cabina360.operator.data.capture.CaptureSettings
import androidx.camera.core.DynamicRange
import android.util.Range
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.cabina360.operator.data.remote.EventSettingsDto
import com.cabina360.operator.ui.theme.LocalCabinaExtraColors
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.media.MediaMetadataRetriever
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cabina360.operator.AppContainer
import com.cabina360.operator.data.capture.PendingCapture
import com.cabina360.operator.data.local.LocalVideo
import com.cabina360.operator.data.local.UploadTask
import com.cabina360.operator.data.security.RecordingStatus
import com.cabina360.operator.ui.editor.VisualTemplateOverlay
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.net.URL
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.ceil

@Composable
fun EventScreen(
    container: AppContainer,
    eventId: String,
    onBack: () -> Unit,
    onRecord: () -> Unit,
    onConfigure: () -> Unit,
    onKiosk: () -> Unit,
) {
    val vm: EventViewModel = viewModel(factory = EventViewModelFactory(container, eventId))
    val event by vm.event.collectAsStateWithLifecycle()
    val videos by vm.videos.collectAsStateWithLifecycle()
    val uploads by vm.uploads.collectAsStateWithLifecycle()
    val online by container.offlineAccess.online.collectAsStateWithLifecycle(initialValue = true)
    val videoActionId by vm.videoActionId.collectAsStateWithLifecycle()
    val videoActionError by vm.videoActionError.collectAsStateWithLifecycle()
    var showEventQr by remember { mutableStateOf(false) }
    var selectedVideoId by remember { mutableStateOf<String?>(null) }
    var deleteCandidate by remember { mutableStateOf<LocalVideo?>(null) }
    var confirmDeleteEvent by remember { mutableStateOf(false) }
    var confirmFinishEvent by remember { mutableStateOf(false) }
    val finishingEvent by vm.finishingEvent.collectAsStateWithLifecycle()
    val deletingEvent by vm.deletingEvent.collectAsStateWithLifecycle()
    val recording by container.offlineAccess.recordingStatus.collectAsStateWithLifecycle(initialValue = null as RecordingStatus?)
    val currentEvent = event
    val selectedVideo = videos.firstOrNull { it.id == selectedVideoId }
    val settings = remember(currentEvent?.settingsJson) {
        currentEvent?.settingsJson?.let { runCatching { eventJson.decodeFromString<EventSettingsDto>(it) }.getOrNull() }
    }
    LaunchedEffect(eventId) {
        while (true) {
            vm.refreshVideoStatuses()
            kotlinx.coroutines.delay(5_000)
        }
    }
    if (showEventQr && currentEvent != null && currentEvent.publicUrl.isNotBlank()) {
        PublicQrDialog(
            title = currentEvent.name,
            url = currentEvent.publicUrl,
            onDismiss = { showEventQr = false },
        )
    }
    selectedVideo?.let { video ->
        // Tomas sin aceptar: las de versiones anteriores (crudas) y las que ya tienen su resultado final.
        val awaitingApproval = video.deliveryStatus().stage == VideoDeliveryStage.REVIEW
        VideoPlayerDialog(
            video = video,
            onDismiss = { selectedVideoId = null },
            onDelete = {
                selectedVideoId = null
                deleteCandidate = video
            },
            onAccept = if (awaitingApproval) ({ vm.approveVideo(video.id) }) else null,
            onRetake = if (awaitingApproval) ({
                selectedVideoId = null
                deleteCandidate = video
            }) else null,
            working = videoActionId == video.id,
        )
    }
    deleteCandidate?.let { video ->
        AlertDialog(
            onDismissRequest = { if (videoActionId == null) deleteCandidate = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(if (video.processingState == "AWAITING_APPROVAL") tr("¿Descartar esta captura?", "Discard this capture?") else tr("¿Eliminar este video?", "Delete this video?")) },
            text = { Text(tr("Se borra del teléfono y, si ya se subió, también su enlace público.", "It is removed from the phone and, if uploaded, its public link too.")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteVideo(video)
                        deleteCandidate = null
                        selectedVideoId = null
                    },
                    enabled = videoActionId == null,
                ) { Text(tr("Eliminar", "Delete"), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton({ deleteCandidate = null }) { Text(tr("Cancelar", "Cancel")) } },
        )
    }
    if (confirmFinishEvent) {
        AlertDialog(
            onDismissRequest = { confirmFinishEvent = false },
            title = { Text(tr("¿Finalizar este evento?", "Finish this event?")) },
            text = {
                Text(if (BuildConfig.LOCAL_ONLY) {
                    tr("Se cerrará la grabación. Tus videos siguen guardados.", "Recording will close. Your videos remain saved.")
                } else {
                    tr(
                        "Se cerrará la grabación y empezará el plazo de retención de la galería. Las entregas pendientes pueden completarse.",
                        "Recording will close and the gallery retention period will begin. Pending deliveries can still finish.",
                    )
                })
            },
            confirmButton = {
                TextButton(onClick = { confirmFinishEvent = false; vm.finishEvent() }) {
                    Text(tr("Finalizar evento", "Finish event"))
                }
            },
            dismissButton = { TextButton({ confirmFinishEvent = false }) { Text(tr("Cancelar", "Cancel")) } },
        )
    }
    if (confirmDeleteEvent) {
        AlertDialog(
            onDismissRequest = { if (!deletingEvent) confirmDeleteEvent = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(tr("¿Eliminar este evento?", "Delete this event?")) },
            text = {
                Text(
                    if (BuildConfig.LOCAL_ONLY) {
                        tr("Se borran el evento y sus videos de este teléfono. No se puede deshacer.", "The event and its videos are removed from this phone. This cannot be undone.")
                    } else {
                        tr("Se borran el evento y sus videos, y su enlace público deja de funcionar. No se puede deshacer.", "The event and its videos are deleted and its public link stops working. This cannot be undone.")
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDeleteEvent = false; vm.deleteEvent(onBack) }, enabled = !deletingEvent) {
                    Text(tr("Eliminar", "Delete"), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = { TextButton({ confirmDeleteEvent = false }) { Text(tr("Cancelar", "Cancel")) } },
        )
    }
    videoActionError?.let { message ->
        AlertDialog(
            onDismissRequest = vm::clearVideoActionError,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(tr("No se completó la acción", "Action not completed")) },
            text = { Text(message) },
            confirmButton = { TextButton(vm::clearVideoActionError) { Text(tr("Entendido", "OK"), fontWeight = FontWeight.SemiBold) } },
        )
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CabinaNavBar(
                title = currentEvent?.name ?: tr("Evento", "Event"),
                onBack = onBack,
                backLabel = tr("Eventos", "Events"),
                trailing = { NavTextButton(tr("Configurar", "Configure"), onConfigure) },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            item(key = "hero") {
                val coverPath = settings?.coverAssetId?.takeIf(String::isNotBlank)
                    ?.let(container.brandingAssetStore::fileFor)?.takeIf { it.isFile }?.absolutePath
                EventHero(event = currentEvent, settings = settings, coverPath = coverPath)
            }
            item(key = "actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton(
                        text = tr("Grabar video", "Record video"),
                        onClick = onRecord,
                        enabled = currentEvent?.status == "ACTIVE" && !finishingEvent && (BuildConfig.LOCAL_ONLY || recording?.canRecord == true),
                        icon = Icons.Default.Videocam,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    )
                    recording?.message()?.let { InlineMessage(it, tone = BadgeTone.INFO) }
                    if (currentEvent?.pendingRequest != null) {
                        InlineMessage(currentEvent.syncError ?: tr(
                            "Guardado en este teléfono. El QR estará disponible al sincronizar.",
                            "Saved on this device. The QR will be available after syncing.",
                        ), tone = BadgeTone.INFO)
                        if (online && currentEvent.syncError != null) {
                            SecondaryButton(
                                tr("Reintentar publicación", "Retry publishing"),
                                { container.syncCoordinator.enqueueEventSync(eventId) },
                                Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    // Sin servidor no hay enlace público: el QR y el kiosco no existen en la edición local.
                    if (!BuildConfig.LOCAL_ONLY) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val published = currentEvent?.publicUrl?.isNotBlank() == true
                        SecondaryButton(tr("QR del evento", "Event QR"), { showEventQr = true }, Modifier.weight(1f), enabled = published, icon = Icons.Default.QrCode)
                        SecondaryButton(tr("Kiosco", "Kiosk"), onKiosk, Modifier.weight(1f), enabled = published, icon = Icons.Default.Tv)
                    }
                    if (currentEvent?.status == "ACTIVE" && (BuildConfig.LOCAL_ONLY || currentEvent.pendingRequest == null)) {
                        SecondaryButton(
                            if (finishingEvent) tr("Finalizando…", "Finishing…") else tr("Finalizar evento", "Finish event"),
                            { confirmFinishEvent = true },
                            Modifier.fillMaxWidth(),
                            enabled = !finishingEvent,
                        )
                    }
                }
            }
            item(key = "metrics") {
                val readyCount = videos.count { it.deliveryStatus().stage == VideoDeliveryStage.READY }
                val inProgress = videos.count { it.deliveryStatus().stage !in setOf(VideoDeliveryStage.READY, VideoDeliveryStage.EXPIRED) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EventMetricCard(tr("Videos", "Videos"), videos.size.toString(), Modifier.weight(1f))
                    EventMetricCard(tr("Listos", "Ready"), readyCount.toString(), Modifier.weight(1f))
                    EventMetricCard(tr("En proceso", "In progress"), inProgress.toString(), Modifier.weight(1f))
                }
            }
            item(key = "queue") {
                val pendingCount = videos.count { it.deliveryStatus().stage in setOf(VideoDeliveryStage.PENDING, VideoDeliveryStage.UPLOADING, VideoDeliveryStage.PROCESSING) }
                val retryableCount = videos.count { it.processingState == "FAILED" || it.uploadState == "FAILED" }
                val eventVideoIds = videos.mapTo(hashSetOf()) { it.id }
                val activeUploads = uploads.filter { online && it.state == "UPLOADING" && it.videoId in eventVideoIds }
                if (pendingCount > 0 || retryableCount > 0) {
                    DeliveryQueueCard(
                        pendingCount = pendingCount,
                        retryableCount = retryableCount,
                        activeUploads = activeUploads,
                        onRetryFailed = { vm.retryFailedVideos() },
                    )
                }
            }
            item(key = "videos-header") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.Bottom) {
                    Text(tr("Videos", "Videos"), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    val totalBytes = videos.sumOf { it.sizeBytes.coerceAtLeast(0L) }
                    Text(
                        "${formatDuration(videos.sumOf { it.durationMs.coerceAtLeast(0L) })} · ${formatBytes(totalBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (videos.isEmpty()) {
                item(key = "empty") {
                    CabinaCard {
                        EmptyState(
                            icon = Icons.Default.Videocam,
                            title = tr("Aún no hay videos", "No videos yet"),
                            message = tr("El primer video aparecerá aquí y se enviará solo.", "The first video will appear here and upload automatically."),
                        )
                    }
                }
            }
            items(videos, key = { it.id }) { video ->
                VideoRow(
                    video = video,
                    upload = uploads.firstOrNull { it.videoId == video.id },
                    online = online,
                    working = videoActionId == video.id,
                    onOpen = { selectedVideoId = video.id },
                    onAccept = { vm.approveVideo(video.id) },
                    onDelete = { deleteCandidate = video },
                    onRetry = { vm.retryVideo(video.id) },
                )
            }
            item(key = "delete-event") {
                // Regla de dominio: no se elimina un evento con videos aún en proceso o por revisar.
                val busy = videos.any {
                    it.deliveryStatus().stage in setOf(
                        VideoDeliveryStage.PENDING, VideoDeliveryStage.UPLOADING,
                        VideoDeliveryStage.PROCESSING, VideoDeliveryStage.REVIEW,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                    SecondaryButton(
                        tr("Eliminar evento", "Delete event"),
                        { confirmDeleteEvent = true },
                        Modifier.fillMaxWidth(),
                        enabled = !busy && !deletingEvent,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    if (busy) {
                        Text(
                            tr("Espera a que terminen los videos en proceso para poder eliminar el evento.", "Wait for videos in progress to finish before deleting the event."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private val eventJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

@Composable
private fun EventHero(event: com.cabina360.operator.data.local.LocalEvent?, settings: EventSettingsDto?, coverPath: String?) {
    CabinaCard {
        Box(Modifier.fillMaxWidth().height(170.dp)) {
            if (coverPath != null) {
                EventCoverImage(coverPath, Modifier.fillMaxSize())
            } else {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF0A84FF), Color(0xFF5E5CE6)))))
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.65f))))
            event?.let {
                val (label, tone) = eventStatusLabel(it.status)
                StatusBadge(label, tone, Modifier.align(Alignment.TopEnd).padding(12.dp))
            }
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Text(event?.name.orEmpty(), color = Color.White, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                event?.let {
                    Text("${it.typeName} · ${formatEventDate(it.eventDate)}", color = Color.White.copy(alpha = 0.88f), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        settings?.let { value ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val draft = remember(value) { value.toDraft() }
                StatusBadge(effectLabel(draft.effectMode), BadgeTone.INFO)
                StatusBadge("${draft.durationSeconds} s", BadgeTone.NEUTRAL)
                if (draft.audioName.isNotBlank()) StatusBadge("♪ ${draft.audioName}", BadgeTone.NEUTRAL, Modifier.weight(1f, fill = false))
            }
        }
    }
}

@Composable
private fun EventMetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(value, style = MaterialTheme.typography.headlineLarge)
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1)
        }
    }
}

@Composable
private fun DeliveryQueueCard(
    pendingCount: Int,
    retryableCount: Int,
    activeUploads: List<UploadTask>,
    onRetryFailed: () -> Unit,
) {
    CabinaCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconTile(Icons.Default.CloudUpload, if (retryableCount > 0) TileColors.Red else TileColors.Blue)
                Column(Modifier.weight(1f)) {
                    Text(tr("Entrega", "Delivery"), style = MaterialTheme.typography.titleLarge)
                    val uploadLabel = if (activeUploads.isEmpty()) {
                        tr("$pendingCount en preparación o en espera", "$pendingCount processing or waiting")
                    } else {
                        val sent = activeUploads.sumOf { it.bytesUploaded }
                        val total = activeUploads.sumOf { it.totalBytes }.coerceAtLeast(1L)
                        tr("${activeUploads.size} subiendo · ${progressPercent(sent, total)} %", "${activeUploads.size} uploading · ${progressPercent(sent, total)}%")
                    }
                    Text(uploadLabel, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (activeUploads.isNotEmpty()) {
                val sent = activeUploads.sumOf { it.bytesUploaded }.toFloat()
                val total = activeUploads.sumOf { it.totalBytes }.coerceAtLeast(1L).toFloat()
                LinearProgressIndicator(
                    progress = { (sent / total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                    trackColor = LocalCabinaExtraColors.current.fill,
                    drawStopIndicator = {},
                )
            } else if (pendingCount > 0) {
                Text(
                    tr("Si se corta la conexión, la subida se reanuda sola.", "If the connection drops, uploads resume automatically."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (retryableCount > 0) {
                SecondaryButton(
                    tr("Reintentar entregas fallidas ($retryableCount)", "Retry failed deliveries ($retryableCount)"),
                    onRetryFailed,
                    Modifier.fillMaxWidth(),
                    icon = Icons.Default.Refresh,
                )
            }
        }
    }
}

private fun progressPercent(sent: Long, total: Long) = ((sent.toFloat() / total.coerceAtLeast(1L)) * 100).toInt().coerceIn(0, 100)

private fun VideoDeliveryStage.tone(): BadgeTone = when (this) {
    VideoDeliveryStage.READY -> BadgeTone.SUCCESS
    VideoDeliveryStage.ERROR -> BadgeTone.DANGER
    VideoDeliveryStage.REVIEW -> BadgeTone.WARNING
    VideoDeliveryStage.EXPIRED -> BadgeTone.NEUTRAL
    else -> BadgeTone.INFO
}

@Composable
private fun VideoRow(
    video: LocalVideo,
    upload: UploadTask?,
    online: Boolean,
    working: Boolean,
    onOpen: () -> Unit,
    onAccept: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    val delivery = video.deliveryStatus()
    var showQr by remember(video.id) { mutableStateOf(false) }
    var showWhatsApp by remember(video.id) { mutableStateOf(false) }
    val publicUrl = video.publicUrl
    if (showQr && publicUrl != null && delivery.stage == VideoDeliveryStage.READY) {
        PublicQrDialog(
            title = video.captureLabel(),
            url = publicUrl,
            onDismiss = { showQr = false },
        )
    }
    if (showWhatsApp && publicUrl != null && delivery.stage == VideoDeliveryStage.READY) {
        WhatsAppDeliveryDialog(publicUrl, onDismiss = { showWhatsApp = false })
    }
    CabinaCard(onClick = onOpen) {
        VideoPreviewStrip(video)
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(video.captureLabel(), style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${video.durationMs / 1_000} s · ${formatBytes(video.sizeBytes)} · ${delivery.detail}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    video.lastError?.takeIf { delivery.stage == VideoDeliveryStage.ERROR }?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                val label = if (!online && delivery.stage == VideoDeliveryStage.UPLOADING) {
                    tr("En espera de conexión", "Waiting for connection")
                } else delivery.label
                StatusBadge(label, delivery.stage.tone())
            }
            DeliveryProgress(video, upload, online = online)
            if (publicUrl != null && delivery.stage == VideoDeliveryStage.READY) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("QR", { showQr = true }, Modifier.weight(1f), icon = Icons.Default.QrCode)
                    SecondaryButton(tr("Abrir", "Open"), { openPublicUrl(context, publicUrl) }, Modifier.weight(1f))
                    SecondaryButton("WhatsApp", { showWhatsApp = true }, Modifier.weight(1.3f), icon = Icons.Default.Chat)
                }
            }
            if (delivery.stage == VideoDeliveryStage.REVIEW) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton(tr("Descartar", "Discard"), onDelete, Modifier.weight(1f), enabled = !working, tint = MaterialTheme.colorScheme.error)
                    PrimaryButton(tr("Aceptar", "Accept"), onAccept, Modifier.weight(1f), enabled = !working)
                }
            }
            if (delivery.stage == VideoDeliveryStage.ERROR) {
                SecondaryButton(tr("Reintentar entrega", "Retry delivery"), onRetry, Modifier.fillMaxWidth(), enabled = !working, icon = Icons.Default.Refresh)
            }
        }
    }
}

@Composable
private fun DeliveryProgress(video: LocalVideo, upload: UploadTask?, onDark: Boolean = false, online: Boolean = true) {
    val delivery = video.deliveryStatus()
    if (delivery.stage in setOf(VideoDeliveryStage.REVIEW, VideoDeliveryStage.READY, VideoDeliveryStage.EXPIRED, VideoDeliveryStage.ERROR)) return
    val secondary = if (onDark) Color.White.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (delivery.stage in setOf(VideoDeliveryStage.UPLOADING, VideoDeliveryStage.PENDING) &&
            upload != null && upload.totalBytes > 0
        ) {
            val progress = (upload.bytesUploaded.toFloat() / upload.totalBytes.toFloat()).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                trackColor = LocalCabinaExtraColors.current.fill,
                drawStopIndicator = {},
            )
            val percent = progress.times(100).toInt()
            val label = if (online && delivery.stage == VideoDeliveryStage.UPLOADING) {
                tr("Subiendo $percent %", "Uploading $percent%")
            } else {
                tr("$percent % enviado · en espera de conexión", "$percent% sent · waiting for connection")
            }
            Text(label, style = MaterialTheme.typography.bodySmall, color = secondary)
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), trackColor = LocalCabinaExtraColors.current.fill)
            Text(
                when {
                    video.processingState in setOf("PENDING", "PROCESSING") -> tr("Aplicando efectos y música en el teléfono…", "Applying effects and music on the phone…")
                    video.uploadState == "PENDING" && BuildConfig.LOCAL_ONLY -> tr("Guardando en el teléfono…", "Saving on the phone…")
                    video.uploadState == "PENDING" -> tr("Esperando conexión para subir…", "Waiting for a connection to upload…")
                    video.uploadState == "UPLOADED" -> tr("Subido. El servidor está terminando el video…", "Uploaded. The server is finishing the video…")
                    else -> tr("Preparando la entrega…", "Preparing delivery…")
                },
                style = MaterialTheme.typography.bodySmall,
                color = secondary,
            )
        }
    }
}

@Composable
private fun VideoPreviewStrip(video: LocalVideo) {
    val path = video.finalPath ?: video.originalPath ?: video.localPath
    val frames by produceState<List<ImageBitmap>>(emptyList(), path, video.sizeBytes) {
        value = withContext(Dispatchers.IO) {
            val file = path?.let(::File)?.takeIf(File::isFile)
            if (file == null) {
                return@withContext runCatching {
                    val thumbnailUrl = video.publicUrl?.let { "${it.trimEnd('/')}/thumbnail/" }
                        ?: return@runCatching emptyList()
                    URL(thumbnailUrl).openStream().use { stream ->
                        val bitmap = BitmapFactory.decodeStream(stream) ?: return@use emptyList()
                        listOf(bitmap.asImageBitmap())
                    }
                }.getOrDefault(emptyList())
            }
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                    ?: video.durationMs.coerceAtLeast(1L)
                listOf(0.18f, 0.50f, 0.82f).mapNotNull { point ->
                    retriever.getFrameAtTime(
                        (durationMs * point * 1_000L).toLong(),
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    )?.let { frame ->
                        val scaled = android.graphics.Bitmap.createScaledBitmap(frame, 240, 320, true)
                        if (scaled !== frame) frame.recycle()
                        scaled.asImageBitmap()
                    }
                }
            } catch (_: RuntimeException) {
                emptyList()
            } finally {
                retriever.release()
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(128.dp).background(Color(0xFF1C1C1E))) {
        if (frames.isEmpty()) {
            Icon(Icons.Default.Videocam, null, tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.align(Alignment.Center).size(32.dp))
        } else {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                frames.forEach { frame ->
                    Image(
                        bitmap = frame,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
        Box(
            Modifier.align(Alignment.Center).size(46.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.PlayArrow, tr("Reproducir", "Play"), tint = Color.White, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
private fun LocalVideo.captureLabel(): String {
    val time = runCatching {
        Instant.parse(createdAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
    }.getOrNull()
    return if (time != null) "${tr("Video", "Video")} · $time" else tr("Video", "Video")
}

@Composable
fun CameraScreen(container: AppContainer, eventId: String, presetId: String? = null, onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor: Executor = remember(context) { ContextCompat.getMainExecutor(context) }
    val vm: CaptureViewModel = viewModel(factory = EventViewModelFactory(container, eventId, capture = true, presetId = presetId))
    val state by vm.state.collectAsStateWithLifecycle()
    val uploads by container.uploadTasks.collectAsStateWithLifecycle(initialValue = emptyList())
    val currentUpload = uploads.firstOrNull { it.videoId == state.video?.id }
    val recording by container.offlineAccess.recordingStatus.collectAsStateWithLifecycle(initialValue = null as RecordingStatus?)
    val mayRecord = BuildConfig.LOCAL_ONLY || recording?.canRecord == true
    var showWhatsApp by remember { mutableStateOf(false) }
    var showFinalVideo by remember { mutableStateOf(false) }
    var permissionsGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        permissionsGranted = result[Manifest.permission.CAMERA] == true
    }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    // Lo que la cámara graba de verdad (puede ser menos que lo pedido si el teléfono no lo admite).
    var activeFormat by remember { mutableStateOf<CameraFormat?>(null) }
    var activeLens by remember { mutableStateOf<LensChoice?>(null) }
    var motionStatus by remember { mutableStateOf<String?>(null) }
    var screenResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    val startCapture: () -> Unit = {
        val capture = videoCapture
        if (!mayRecord) {
            cameraError = null // El estado del plan se muestra junto a los controles.
        } else if (capture == null) {
            cameraError = "La cámara todavía se está preparando."
        } else {
            vm.begin { pending ->
                activeRecording = startRecording(
                    context = context,
                    executor = executor,
                    capture = capture,
                    pending = pending,
                    audioGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
                    onProgress = vm::progress,
                    onSaving = vm::saving,
                    onFinalized = vm::finalized,
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!permissionsGranted) permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    LaunchedEffect(screenResumed) {
        if (screenResumed) vm.refreshAvailableStorage()
    }

    LaunchedEffect(
        permissionsGranted,
        previewView,
        state.settings.resolution,
        state.settings.camera_id,
        state.settings.frame_rate,
        state.settings.bitrate_mode,
    ) {
        val view = previewView ?: return@LaunchedEffect
        if (!permissionsGranted) return@LaunchedEffect
        val future = androidx.camera.lifecycle.ProcessCameraProvider.getInstance(context)
        future.addListener({
            runCatching {
                val provider = future.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                val lens = chooseLens(provider, state.settings.camera_id)
                val cameraSelector = lens.selector
                val format = chooseCameraFormat(provider, cameraSelector, state.settings)
                fun bind(fps: Int): VideoCapture<Recorder> {
                    val recorder = Recorder.Builder()
                        .setQualitySelector(QualitySelector.from(format.quality, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
                        // Original con más bitrate que el video final: la recodificación con diseño y efectos no pierde detalle.
                        .setTargetVideoEncodingBitRate(VideoQuality.captureBitrate(format.resolution, fps, QualityPreset.fromId(state.settings.bitrate_mode)))
                        .build()
                    val capture = VideoCapture.Builder(recorder).apply {
                        format.frameRateRange(fps)?.let(::setTargetFrameRate)
                    }.build()
                    provider.unbindAll()
                    val camera = provider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, capture)
                    applyLensZoom(camera, lens.zoomRatio, lifecycleOwner)
                    activeLens = lens
                    return capture
                }
                videoCapture = try {
                    bind(format.frameRate).also { activeFormat = format }
                } catch (unsupported: IllegalArgumentException) {
                    // Algunas combinaciones (p. ej. 4K a 60 fps) no las admite el teléfono aunque cada una sí.
                    bind(30).also { activeFormat = format.copy(frameRate = 30, downgraded = true) }
                }
            }.onFailure { cameraError = "No fue posible abrir la cámara: ${it.message}" }
        }, executor)
    }

    DisposableEffect(Unit) {
        onDispose {
            container.motionDetectionService.stop()
            activeRecording?.stop()
            runCatching { androidx.camera.lifecycle.ProcessCameraProvider.getInstance(context).get().unbindAll() }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> screenResumed = true
                Lifecycle.Event.ON_PAUSE -> screenResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            container.motionDetectionService.stop()
        }
    }

    LaunchedEffect(state.phase, state.settings.motion_sensor_enabled, state.settings.capture_mode, permissionsGranted, videoCapture, screenResumed, mayRecord) {
        val detector = container.motionDetectionService
        if (
            state.phase == CapturePhase.READY &&
            mayRecord &&
            state.settings.motion_sensor_enabled &&
            state.settings.capture_mode == "360" &&
            permissionsGranted &&
            screenResumed &&
            videoCapture != null
        ) {
            if (detector.start()) {
                motionStatus = "Esperando el giro de la plataforma… también puedes tocar Grabar."
                try {
                    detector.motionEvents.first()
                    motionStatus = null
                    startCapture()
                } finally {
                    detector.stop()
                }
            } else {
                motionStatus = "Este teléfono no tiene un sensor compatible; puedes grabar manualmente."
            }
        } else {
            detector.stop()
            motionStatus = null
        }
    }

    LaunchedEffect(state.phase, activeRecording) {
        if (state.phase == CapturePhase.RECORDING && activeRecording != null) {
            kotlinx.coroutines.delay(state.settings.duration_seconds * 1_000L)
            activeRecording?.stop()
        }
    }

    if (showFinalVideo && state.video != null) {
        VideoPlayerDialog(
            video = requireNotNull(state.video),
            onDismiss = { showFinalVideo = false },
        )
    }
    if (showWhatsApp && state.publicUrl != null) {
        WhatsAppDeliveryDialog(requireNotNull(state.publicUrl), onDismiss = { showWhatsApp = false })
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val captureRatio = if (state.settings.orientation == "LANDSCAPE") 16f / 9f else 9f / 16f
        if (permissionsGranted) {
            AndroidView(
                factory = { PreviewView(it).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }.also { previewView = it } },
                modifier = Modifier.align(Alignment.Center).fillMaxWidth().aspectRatio(captureRatio),
            )
            VisualTemplateOverlay(
                template = state.settings.design,
                modifier = Modifier.align(Alignment.Center).fillMaxWidth().aspectRatio(captureRatio),
            )
        }
        val busy = state.phase in setOf(CapturePhase.PREPARING, CapturePhase.COUNTDOWN, CapturePhase.RECORDING, CapturePhase.SAVING)
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(Icons.Default.Close, tr("Cerrar cámara", "Close camera"), enabled = !busy, onClick = onBack)
            Spacer(Modifier.weight(1f))
            if (state.phase == CapturePhase.RECORDING) {
                GlassPill(
                    "● ${formatClock(state.elapsedMs)}",
                    background = Color(0xFFFF3B30),
                )
            } else {
                val format = activeFormat
                val lensLabel = activeLens?.let { lens ->
                    when {
                        lens.isWide -> lens.zoomRatio?.let { tr("Gran angular ${formatZoom(it)}", "Wide ${formatZoom(it)}") } ?: tr("Gran angular", "Wide")
                        state.settings.camera_id == "front" -> tr("Frontal", "Front")
                        else -> null
                    }
                }
                GlassPill(
                    listOfNotNull(
                        lensLabel,
                        if (format != null) "${format.resolution} · ${format.frameRate} fps" else state.settings.resolution,
                        "${state.settings.duration_seconds} s",
                    ).joinToString(" · "),
                )
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.size(44.dp))
        }
        state.countdown?.let {
            Text(
                it.toString(),
                color = Color.White,
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 120.sp, lineHeight = 120.sp),
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (state.phase == CapturePhase.RECORDING) {
            val totalMs = state.settings.duration_seconds * 1_000L
            val progress = (state.elapsedMs.toFloat() / totalMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
            val remainingSeconds = ceil((totalMs - state.elapsedMs).coerceAtLeast(0L) / 1_000.0).toInt()
            Box(Modifier.align(Alignment.Center).size(150.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFFFF3B30),
                    trackColor = Color.White.copy(alpha = 0.25f),
                    strokeWidth = 8.dp,
                    gapSize = 0.dp,
                )
                Text(remainingSeconds.toString(), color = Color.White, style = MaterialTheme.typography.displayMedium.copy(fontSize = 60.sp))
            }
        }
        if (state.phase == CapturePhase.PREPARING) {
            CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        }
        if (state.phase == CapturePhase.SAVED) {
            val delivery = state.video?.deliveryStatus()
            val url = state.publicUrl
            val ready = delivery?.stage == VideoDeliveryStage.READY
            val failed = delivery?.stage == VideoDeliveryStage.ERROR
            val uploadPercent = currentUpload?.takeIf { state.video?.uploadState == "UPLOADING" && it.totalBytes > 0 }
                ?.let { ((it.bytesUploaded * 100) / it.totalBytes).toInt().coerceIn(0, 100) }
            Surface(
                Modifier.align(Alignment.Center).padding(20.dp).fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (delivery != null) {
                        StatusBadge(
                            when {
                                uploadPercent != null -> tr("Subiendo $uploadPercent %", "Uploading $uploadPercent%")
                                else -> delivery.label
                            },
                            delivery.stage.tone(),
                        )
                    }
                    if (url != null && !failed) {
                        Text(tr("Escanea para ver y descargar", "Scan to watch and download"), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                        Box(Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White).padding(10.dp)) {
                            PublicQr(url, Modifier.size(220.dp))
                        }
                        if (!ready) {
                            Text(
                                tr(
                                    "Ya pueden escanearlo: la página muestra el video en cuanto termine de subirse.",
                                    "They can scan it now: the page shows the video as soon as the upload finishes.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SecondaryButton(tr("Ver", "Watch"), { showFinalVideo = true }, Modifier.weight(1f), icon = Icons.Default.PlayArrow)
                            SecondaryButton(tr("Compartir", "Share"), { sharePublicUrl(context, url) }, Modifier.weight(1f), icon = Icons.Default.IosShare)
                        }
                        SecondaryButton("WhatsApp", { showWhatsApp = true }, Modifier.fillMaxWidth(), icon = Icons.Default.Chat)
                    } else {
                        // Sin enlace reservado (se asigna al subir) o con error: se muestra el estado de la entrega.
                        Text(tr("Video guardado", "Video saved"), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                        Text(
                            delivery?.detail ?: tr("El original quedó protegido en el teléfono.", "The original is safely stored on the phone."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        state.video?.let { DeliveryProgress(it, currentUpload) }
                    }
                    if (failed) {
                        SecondaryButton(tr("Reintentar entrega", "Retry delivery"), vm::retryDelivery, Modifier.fillMaxWidth(), enabled = !state.working, icon = Icons.Default.Refresh)
                    }
                    PrimaryButton(tr("Grabar otro", "Record another"), vm::readyAgain, Modifier.fillMaxWidth(), icon = Icons.Default.Videocam)
                }
            }
        }
        // Una sola pantalla de espera desde que termina la grabación (guardar + efectos y música):
        // es la misma llamada en ambas fases, así el indicador no se reinicia ni parpadea.
        if (state.phase in setOf(CapturePhase.SAVING, CapturePhase.PROCESSING)) {
            run {
                FinalVideoProcessingOverlay(
                    video = state.video.takeIf { state.phase == CapturePhase.PROCESSING },
                    upload = currentUpload,
                    working = state.working,
                    error = state.error,
                    onRetake = vm::retake,
                    onRetry = vm::retryDelivery,
                    onContinue = vm::accept,
                )
            }
        }
        // Resultado final dentro de la pantalla (no a pantalla completa), con Repetir/Aceptar arriba.
        if (state.phase == CapturePhase.FINAL_REVIEW && state.video != null) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                VideoStage(
                    video = requireNotNull(state.video),
                    onAccept = vm::accept,
                    onRetake = vm::retake,
                    working = state.working,
                    error = state.error,
                    footnote = if (BuildConfig.LOCAL_ONLY) {
                        tr(
                            "Muéstraselo al invitado. Al aceptarlo queda guardado en este teléfono.",
                            "Show it to the guest. Accepting saves it on this phone.",
                        )
                    } else {
                        tr(
                            "Muéstraselo al invitado. Al aceptarlo se sube y aparece su QR.",
                            "Show it to the guest. Accepting uploads it and shows its QR.",
                        )
                    },
                )
            }
        }
        // Los errores de procesar/repetir se muestran dentro de su propia pantalla.
        val shownError = cameraError ?: state.error.takeIf { state.phase !in setOf(CapturePhase.PROCESSING, CapturePhase.FINAL_REVIEW) }
        if (shownError != null) {
            Surface(Modifier.align(Alignment.Center).padding(24.dp), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr("No se pudo grabar", "Recording failed"), style = MaterialTheme.typography.headlineSmall)
                    Text(shownError, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    PrimaryButton(tr("Volver", "Back"), onBack, Modifier.fillMaxWidth())
                }
            }
        }
        if (!permissionsGranted) {
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(Icons.Default.Videocam, null, tint = Color.White, modifier = Modifier.size(48.dp))
                Text(tr("Permite el uso de la cámara", "Allow camera access"), color = Color.White, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(
                    tr("La cabina necesita la cámara y el micrófono para grabar los videos.", "The booth needs the camera and microphone to record videos."),
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                PrimaryButton(tr("Permitir", "Allow"), { permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) })
            }
        }
        val showShutter = permissionsGranted &&
            (state.phase == CapturePhase.RECORDING || mayRecord && state.phase in setOf(CapturePhase.READY, CapturePhase.ERROR))
        if (!mayRecord && state.phase == CapturePhase.READY) {
            recording?.message()?.let {
                InlineMessage(it, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp))
            }
        }
        val formatNotice = activeFormat?.takeIf { it.downgraded }?.let {
            tr(
                "Este teléfono no permite ${state.settings.resolution} a ${state.settings.frame_rate} fps con este lente: se graba en ${it.resolution} a ${it.frameRate} fps.",
                "This phone cannot record ${state.settings.resolution} at ${state.settings.frame_rate} fps with this lens: recording ${it.resolution} at ${it.frameRate} fps.",
            )
        }
        val lensNotice = activeLens?.takeIf { it.wideUnavailable }?.let {
            tr(
                "Este teléfono no permite a otras apps usar el gran angular: se graba con la cámara principal.",
                "This phone does not let other apps use the wide lens: recording with the main camera.",
            )
        }
        if (state.phase == CapturePhase.READY && (formatNotice != null || lensNotice != null)) {
            Column(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp, start = 24.dp, end = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                listOfNotNull(lensNotice, formatNotice).forEach { notice ->
                    GlassPill(notice, background = Color(0xFFFF9F0A).copy(alpha = 0.92f), contentColor = Color.Black)
                }
            }
        }
        if (state.phase in setOf(CapturePhase.READY, CapturePhase.ERROR)) {
            val storageWarning = state.availableStorageBytes < 1L * 1024 * 1024 * 1024
            if ((state.phase == CapturePhase.READY && state.settings.motion_sensor_enabled && motionStatus != null) || storageWarning) {
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 128.dp, start = 24.dp, end = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (storageWarning) {
                        GlassPill(
                            if (state.availableStorageBytes < com.cabina360.operator.data.capture.CaptureRepository.MIN_FREE_BYTES) {
                                tr("Almacenamiento casi lleno. Libera espacio para grabar.", "Storage is critically low. Free space before recording.")
                            } else {
                                tr("Queda poco espacio: ${formatBytes(state.availableStorageBytes)} libres.", "Storage is low: ${formatBytes(state.availableStorageBytes)} free.")
                            },
                            background = Color(0xFFFF9F0A).copy(alpha = 0.9f),
                            contentColor = Color.Black,
                        )
                    }
                    if (state.phase == CapturePhase.READY && state.settings.motion_sensor_enabled && motionStatus != null) {
                        GlassPill(motionStatus.orEmpty())
                    }
                }
            }
        }
        if (showShutter) {
            ShutterButton(
                recording = state.phase == CapturePhase.RECORDING,
                onClick = { if (state.phase == CapturePhase.RECORDING) activeRecording?.stop() else startCapture() },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 32.dp),
            )
        }
    }
}

/** Obturador como el de la cámara del iPhone: aro blanco y botón rojo que se vuelve cuadrado al grabar. */
@Composable
private fun ShutterButton(recording: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val inner by animateDpAsState(if (recording) 34.dp else 64.dp, tween(220), label = "shutter-size")
    val corner by animateDpAsState(if (recording) 8.dp else 32.dp, tween(220), label = "shutter-corner")
    Box(
        modifier
            .size(84.dp)
            .clip(CircleShape)
            .border(5.dp, Color.White, CircleShape)
            .clickable(role = Role.Button, onClickLabel = if (recording) tr("Detener", "Stop") else tr("Grabar", "Record"), onClick = onClick)
            .semantics { contentDescription = if (recording) "Detener grabación" else "Grabar video" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(inner).clip(RoundedCornerShape(corner)).background(Color(0xFFFF3B30)))
    }
}

@Composable
private fun GlassIconButton(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color(0xFF2C2C2E).copy(alpha = 0.78f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Color.White.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun GlassPill(text: String, background: Color = Color(0xFF2C2C2E).copy(alpha = 0.78f), contentColor: Color = Color.White) {
    Text(
        text,
        modifier = Modifier.clip(CircleShape).background(background).padding(horizontal = 14.dp, vertical = 7.dp),
        color = contentColor,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
    )
}

private fun formatZoom(ratio: Float): String = "%.1fx".format(ratio).replace(",", ".").replace(".0x", "x")

private fun formatClock(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0L) / 1_000L
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

/** Entre grabar y ver el resultado final: se aplican efectos y música sin mostrar la toma cruda. */
@Composable
private fun FinalVideoProcessingOverlay(
    video: LocalVideo?,
    upload: UploadTask?,
    working: Boolean,
    error: String?,
    onRetake: () -> Unit,
    onRetry: () -> Unit,
    onContinue: () -> Unit,
) {
    // Sin video todavía = se está guardando la toma: se muestra lo mismo que al procesar.
    val saving = video == null
    val failed = video?.deliveryStatus()?.stage == VideoDeliveryStage.ERROR
    val uploadProgress = upload?.takeIf { video?.uploadState == "UPLOADING" && it.totalBytes > 0 }
        ?.let { (it.bytesUploaded.toFloat() / it.totalBytes.toFloat()).coerceIn(0f, 1f) }
    val title: String
    val detail: String
    when {
        failed -> {
            title = tr("No se pudo terminar el video", "The video could not be finished")
            detail = video?.lastError ?: tr("Inténtalo de nuevo o repite la toma.", "Try again or retake.")
        }
        video == null || video.processingState in setOf("PENDING", "PROCESSING") -> {
            title = tr("Aplicando efectos y música…", "Applying effects and music…")
            detail = tr("En unos segundos verás el resultado final.", "You will see the final result in a few seconds.")
        }
        video.uploadState == "UPLOADING" -> {
            title = tr("Preparando el efecto final…", "Preparing the final effect…")
            detail = tr("Enviando el video para aplicar el efecto.", "Sending the video to apply the effect.")
        }
        video.uploadState == "UPLOADED" -> {
            title = tr("Aplicando el efecto final…", "Applying the final effect…")
            detail = tr("El servidor está terminando el video.", "The server is finishing the video.")
        }
        else -> {
            title = tr("Esperando conexión", "Waiting for a connection")
            detail = tr(
                "Este efecto se genera en el servidor. Si aceptas la toma, se enviará cuando haya conexión.",
                "This effect is rendered on the server. Accept the recording to send it when connected.",
            )
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.88f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!failed) {
                CircularProgressIndicator(
                    modifier = Modifier.size(72.dp),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.2f),
                    strokeWidth = 6.dp,
                )
            }
            Text(
                title,
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Text(detail, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            uploadProgress?.let { progress ->
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.2f),
                )
                Text(tr("Subiendo ${(progress * 100).toInt()}%", "Uploading ${(progress * 100).toInt()}%"), color = Color.White.copy(alpha = 0.8f))
            }
            error?.let { Text(it, color = Color(0xFFFFB4AB), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(tr("Repetir", "Retake"), onRetake, Modifier.weight(1f), enabled = !working && !saving, icon = Icons.Default.Replay, tint = Color.White)
                if (failed) {
                    PrimaryButton(tr("Reintentar", "Retry"), onRetry, Modifier.weight(1f), enabled = !working)
                }
            }
            TextButton(
                onClick = onContinue,
                enabled = !working && !saving,
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
            ) { Text(tr("Aceptar sin esperar", "Accept without waiting")) }
        }
    }
}

/** Resolución y cuadros por segundo con los que se graba de verdad en este teléfono y lente. */
internal data class CameraFormat(
    val quality: Quality,
    val resolution: String,
    val frameRate: Int,
    val ranges: Set<Range<Int>>,
    val downgraded: Boolean,
) {
    /** Rango fijo (p. ej. 60–60) si existe; si no, el que llega a esos fps con el mínimo más alto. */
    fun frameRateRange(fps: Int): Range<Int>? = ranges.filter { it.upper == fps }.maxByOrNull { it.lower }
}

private fun chooseCameraFormat(provider: ProcessCameraProvider, selector: CameraSelector, settings: CaptureSettings): CameraFormat {
    val wanted = when (settings.resolution) {
        "4K" -> Quality.UHD
        "720p" -> Quality.HD
        else -> Quality.FHD
    }
    val info = runCatching { provider.getCameraInfo(selector) }.getOrNull()
    val supportedQualities = info?.let { runCatching { Recorder.getVideoCapabilities(it).getSupportedQualities(DynamicRange.SDR) }.getOrNull() }.orEmpty()
    val order = listOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.SD)
    val quality = if (supportedQualities.isEmpty()) wanted else order.drop(order.indexOf(wanted)).firstOrNull { it in supportedQualities } ?: wanted
    val ranges = info?.let { runCatching { it.supportedFrameRateRanges }.getOrNull() }.orEmpty()
    val wantedFps = if (settings.frame_rate >= 60) 60 else 30
    // Los rangos globales de CameraInfo no siempre describen los FPS de VideoCapture
    // para la calidad elegida. Solicitamos los FPS configurados y dejamos que bind
    // confirme la combinación real antes de bajar a 30.
    val fps = wantedFps
    val label = when (quality) {
        Quality.UHD -> "4K"
        Quality.FHD -> "1080p"
        Quality.HD -> "720p"
        else -> "480p"
    }
    return CameraFormat(quality, label, fps, ranges, downgraded = quality != wanted || fps != wantedFps)
}

/** Lente que se usa: cámara y, si hace falta, zoom (el gran angular de casi todos los teléfonos es zoom < 1x). */
internal data class LensChoice(
    val selector: CameraSelector,
    val zoomRatio: Float?,
    val isWide: Boolean,
    val wideUnavailable: Boolean,
)

/** Cómo obtener el gran angular: zoom < 1x de la principal, otra cámara (su índice) o no hay. */
internal sealed interface WideLensStrategy {
    data class Zoom(val ratio: Float) : WideLensStrategy
    data class SeparateCamera(val index: Int) : WideLensStrategy
    data object Unavailable : WideLensStrategy
}

internal fun wideLensStrategy(mainMinZoom: Float?, mainFocalLength: Float?, otherFocalLengths: List<Float?>): WideLensStrategy {
    if (mainMinZoom != null && mainMinZoom < 0.95f) return WideLensStrategy.Zoom(mainMinZoom)
    if (mainFocalLength == null) return WideLensStrategy.Unavailable
    val wider = otherFocalLengths.withIndex()
        .filter { (_, focal) -> focal != null && focal < mainFocalLength - 0.1f }
        .minByOrNull { it.value!! }
    return wider?.let { WideLensStrategy.SeparateCamera(it.index) } ?: WideLensStrategy.Unavailable
}

private fun minZoomRatio(info: androidx.camera.core.CameraInfo): Float? =
    info.zoomState.value?.minZoomRatio
        ?: if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            runCatching { Camera2CameraInfo.from(info).getCameraCharacteristic(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.lower }.getOrNull()
        } else {
            null
        }

private fun minFocalLength(info: androidx.camera.core.CameraInfo): Float? =
    runCatching { Camera2CameraInfo.from(info).getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.minOrNull() }.getOrNull()

/**
 * Antes solo se buscaba una cámara trasera aparte con menor distancia focal; en la mayoría de los
 * teléfonos el gran angular no aparece así para otras apps, se usaba la principal y no había diferencia.
 * Ahora: 1) zoom mínimo de la cámara principal si es menor que 1x (0.5x/0.6x, como la app de cámara);
 * 2) si no, una cámara trasera aparte con focal más corta; 3) si no existe, principal y aviso.
 */
private fun chooseLens(provider: ProcessCameraProvider, cameraId: String): LensChoice {
    if (cameraId == "front") return LensChoice(CameraSelector.DEFAULT_FRONT_CAMERA, null, isWide = false, wideUnavailable = false)
    val main = runCatching { provider.getCameraInfo(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrNull()
    if (cameraId != "back-wide") return LensChoice(CameraSelector.DEFAULT_BACK_CAMERA, 1f, isWide = false, wideUnavailable = false)

    val backCameras = provider.availableCameraInfos.filter { it.lensFacing == CameraSelector.LENS_FACING_BACK }
    return when (val strategy = wideLensStrategy(main?.let(::minZoomRatio), main?.let(::minFocalLength), backCameras.map(::minFocalLength))) {
        is WideLensStrategy.Zoom -> LensChoice(CameraSelector.DEFAULT_BACK_CAMERA, strategy.ratio, isWide = true, wideUnavailable = false)
        is WideLensStrategy.SeparateCamera -> {
            val wideId = Camera2CameraInfo.from(backCameras[strategy.index]).cameraId
            val selector = CameraSelector.Builder()
                .addCameraFilter { infos -> infos.filter { Camera2CameraInfo.from(it).cameraId == wideId } }
                .build()
            LensChoice(selector, null, isWide = true, wideUnavailable = false)
        }
        WideLensStrategy.Unavailable -> LensChoice(CameraSelector.DEFAULT_BACK_CAMERA, 1f, isWide = false, wideUnavailable = true)
    }
}

/** Aplica el zoom del lente en cuanto la cámara se abre (antes de abrirse, CameraX puede descartarlo). */
private fun applyLensZoom(camera: androidx.camera.core.Camera, ratio: Float?, owner: androidx.lifecycle.LifecycleOwner) {
    val cameraState = camera.cameraInfo.cameraState
    cameraState.removeObservers(owner)
    if (ratio == null) return
    camera.cameraControl.setZoomRatio(ratio)
    cameraState.observe(owner) { state ->
        if (state.type == androidx.camera.core.CameraState.Type.OPEN) camera.cameraControl.setZoomRatio(ratio)
    }
}

@SuppressLint("MissingPermission") // audioGranted is derived from the runtime RECORD_AUDIO permission check.
private fun startRecording(
    context: android.content.Context,
    executor: Executor,
    capture: VideoCapture<Recorder>,
    pending: PendingCapture,
    audioGranted: Boolean,
    onProgress: (Long) -> Unit,
    onSaving: () -> Unit,
    onFinalized: (Boolean, String?) -> Unit,
): Recording {
    var prepared = capture.output.prepareRecording(context, FileOutputOptions.Builder(pending.file).build())
    if (audioGranted) prepared = prepared.withAudioEnabled()
    return prepared.start(executor) { event ->
        when (event) {
            is VideoRecordEvent.Status -> onProgress(event.recordingStats.recordedDurationNanos)
            is VideoRecordEvent.Finalize -> {
                onSaving()
                onFinalized(event.hasError(), event.cause?.message)
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

internal fun formatDuration(milliseconds: Long): String {
    val totalSeconds = milliseconds / 1_000L
    return when {
        totalSeconds < 60 -> "${totalSeconds}s"
        else -> "${totalSeconds / 60}m ${totalSeconds % 60}s"
    }
}

private fun openPublicUrl(context: Context, url: String) {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
}

private fun sharePublicUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
    }
    context.startActivity(Intent.createChooser(intent, "Compartir video"))
}

@Composable
private fun WhatsAppDeliveryDialog(url: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var phone by remember { mutableStateOf("52") }
    val digits = phone.filter(Char::isDigit)
    val valid = digits.length in 10..15
    val whatsappMessage = Uri.encode(tr("Aquí está tu video de bingla360: $url", "Here is your bingla360 video: $url"))
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Chat, null) },
        title = { Text(tr("Enviar por WhatsApp", "Send via WhatsApp")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Escribe el número del invitado con código de país.", "Enter the guest's number with country code."))
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it.filter { character -> character.isDigit() || character == '+' }.take(16) },
                    label = { Text(tr("Número de WhatsApp", "WhatsApp number")) },
                    placeholder = { Text("521234567890") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    isError = phone.isNotBlank() && !valid,
                    supportingText = {
                        Text(tr("Incluye el código del país; no uses espacios ni guiones.", "Include the country code; do not use spaces or dashes."))
                    },
                )
                Text(
                    tr("WhatsApp abrirá el mensaje con el enlace listo para enviar.", "WhatsApp will open a message with the link ready to send."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits?text=$whatsappMessage")))
                    onDismiss()
                },
                enabled = valid,
            ) { Text(tr("Abrir WhatsApp", "Open WhatsApp")) }
        },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancelar", "Cancel")) } },
    )
}
