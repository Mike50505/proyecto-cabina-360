@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@file:androidx.annotation.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)

package com.cabina360.operator.ui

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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cabina360.operator.AppContainer
import com.cabina360.operator.data.capture.PendingCapture
import com.cabina360.operator.data.local.LocalVideo
import com.cabina360.operator.data.local.UploadTask
import com.cabina360.operator.ui.editor.VisualTemplateOverlay
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.net.URL
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil

@Composable
fun EventScreen(
    container: AppContainer,
    eventId: String,
    onBack: () -> Unit,
    onRecord: () -> Unit,
    onConfigure: () -> Unit,
) {
    val vm: EventViewModel = viewModel(factory = EventViewModelFactory(container, eventId))
    val event by vm.event.collectAsStateWithLifecycle()
    val videos by vm.videos.collectAsStateWithLifecycle()
    val uploads by vm.uploads.collectAsStateWithLifecycle()
    val videoActionId by vm.videoActionId.collectAsStateWithLifecycle()
    val videoActionError by vm.videoActionError.collectAsStateWithLifecycle()
    var showEventQr by remember { mutableStateOf(false) }
    var selectedVideoId by remember { mutableStateOf<String?>(null) }
    var deleteCandidate by remember { mutableStateOf<LocalVideo?>(null) }
    val currentEvent = event
    val selectedVideo = videos.firstOrNull { it.id == selectedVideoId }
    LaunchedEffect(eventId) {
        while (true) {
            vm.refreshVideoStatuses()
            kotlinx.coroutines.delay(5_000)
        }
    }
    if (showEventQr && currentEvent != null) {
        PublicQrDialog(
            title = currentEvent.name,
            url = currentEvent.publicUrl,
            onDismiss = { showEventQr = false },
        )
    }
    selectedVideo?.let { video ->
        val awaitingApproval = video.processingState == "AWAITING_APPROVAL"
        FullscreenVideoPlayer(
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
            title = { Text(if (video.processingState == "AWAITING_APPROVAL") tr("¿Descartar esta captura?", "Discard this capture?") else tr("¿Eliminar este video?", "Delete this video?")) },
            text = { Text(tr("Esta acción elimina el archivo del dispositivo y, si ya se subió, también su enlace público.", "This removes the file from the device and, if uploaded, its public link too.")) },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deleteVideo(video)
                        deleteCandidate = null
                        selectedVideoId = null
                    },
                    enabled = videoActionId == null,
                ) { Text(tr("Eliminar", "Delete")) }
            },
            dismissButton = { TextButton({ deleteCandidate = null }) { Text(tr("Cancelar", "Cancel")) } },
        )
    }
    videoActionError?.let { message ->
        AlertDialog(
            onDismissRequest = vm::clearVideoActionError,
            title = { Text(tr("No se completó la acción", "Action not completed")) },
            text = { Text(message) },
            confirmButton = { TextButton(vm::clearVideoActionError) { Text(tr("Entendido", "OK")) } },
        )
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(event?.name ?: tr("Evento", "Event")) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(
                    tr("Panel del evento", "Event dashboard"),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    tr("Graba, entrega y sigue trabajando sin perder el ritmo.", "Record, deliver and keep working without missing a beat."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                CabinaHeroAction(
                    title = tr("Grabar video", "Record video"),
                    subtitle = tr("La captura se guarda antes de sincronizar", "The capture is saved before syncing"),
                    icon = Icons.Default.Videocam,
                    onClick = onRecord,
                )
            }
            item {
                OutlinedButton(onClick = onConfigure, modifier = Modifier.fillMaxWidth()) {
                    Text(tr("Editar evento", "Edit event"))
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EventMetricCard(tr("Videos", "Videos"), videos.size.toString(), Modifier.weight(1f))
                    EventMetricCard(
                        tr("En proceso", "Processing"),
                        videos.count { it.deliveryStatus().stage !in setOf(VideoDeliveryStage.READY, VideoDeliveryStage.EXPIRED) }.toString(),
                        Modifier.weight(1f),
                    )
                }
            }
            item {
                val readyCount = videos.count { it.deliveryStatus().stage == VideoDeliveryStage.READY }
                val totalDurationMs = videos.sumOf { it.durationMs.coerceAtLeast(0L) }
                val totalBytes = videos.sumOf { it.sizeBytes.coerceAtLeast(0L) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EventMetricCard(tr("Listos", "Ready"), readyCount.toString(), Modifier.weight(1f))
                    EventMetricCard(tr("Duración", "Duration"), formatDuration(totalDurationMs), Modifier.weight(1f))
                    EventMetricCard(tr("Almacenamiento", "Storage"), formatBytes(totalBytes), Modifier.weight(1f))
                }
            }
            item {
                Card(
                    onClick = { showEventQr = true },
                    enabled = currentEvent != null,
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.QrCode, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(tr("QR del evento", "Event QR"), style = MaterialTheme.typography.titleMedium)
                            Text(tr("Ábrelo en pantalla completa para compartir.", "Open it full screen to share."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("→", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
            item { SectionHeading(tr("Videos del evento", "Event videos"), "${videos.size} ${tr("capturas", "captures")}") }
            if (videos.isEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(tr("Aún no hay videos", "No videos yet"), style = MaterialTheme.typography.titleMedium)
                            Text(tr("La primera captura aparecerá aquí y se sincronizará automáticamente.", "The first capture will appear here and sync automatically."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            items(videos, key = { it.id }) { video ->
                VideoRow(
                    video = video,
                    upload = uploads.firstOrNull { it.videoId == video.id },
                    working = videoActionId == video.id,
                    onOpen = { selectedVideoId = video.id },
                    onAccept = { vm.approveVideo(video.id) },
                    onDelete = { deleteCandidate = video },
                    onRetry = { vm.retryVideo(video.id) },
                )
            }
        }
    }
}

@Composable
private fun EventMetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium)
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun VideoRow(
    video: LocalVideo,
    upload: UploadTask?,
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
            title = "Video ${video.id.take(8)}",
            url = publicUrl,
            onDismiss = { showQr = false },
        )
    }
    if (showWhatsApp && publicUrl != null && delivery.stage == VideoDeliveryStage.READY) {
        WhatsAppDeliveryDialog(publicUrl, onDismiss = { showWhatsApp = false })
    }
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            VideoPreviewStrip(video)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(video.captureLabel(), style = MaterialTheme.typography.titleMedium)
                    Text("${video.durationMs / 1_000}s · ${formatBytes(video.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                    Text(delivery.detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    video.lastError?.takeIf { delivery.stage == VideoDeliveryStage.ERROR }?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                StatusPill(delivery.label, positive = delivery.stage == VideoDeliveryStage.READY)
            }
            DeliveryProgress(video, upload)
            if (publicUrl != null && delivery.stage == VideoDeliveryStage.READY) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton({ showQr = true }) { Text("QR") }
                    TextButton({ openPublicUrl(context, publicUrl) }) { Text(tr("Abrir", "Open")) }
                    TextButton({ showWhatsApp = true }) { Text("WhatsApp") }
                }
            }
            if (delivery.stage == VideoDeliveryStage.REVIEW) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onDelete, enabled = !working, modifier = Modifier.weight(1f)) { Text(tr("Descartar", "Discard")) }
                    Button(onAccept, enabled = !working, modifier = Modifier.weight(1f)) { Text(tr("Aceptar", "Accept")) }
                }
            }
            if (delivery.stage == VideoDeliveryStage.ERROR) {
                OutlinedButton(onRetry, enabled = !working, modifier = Modifier.fillMaxWidth()) {
                    Text(tr("Reintentar entrega", "Retry delivery"))
                }
            }
        }
    }
}

@Composable
private fun DeliveryProgress(video: LocalVideo, upload: UploadTask?) {
    val delivery = video.deliveryStatus()
    if (delivery.stage in setOf(VideoDeliveryStage.REVIEW, VideoDeliveryStage.READY, VideoDeliveryStage.EXPIRED, VideoDeliveryStage.ERROR)) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (delivery.stage == VideoDeliveryStage.UPLOADING && upload != null && upload.totalBytes > 0) {
            val progress = (upload.bytesUploaded.toFloat() / upload.totalBytes.toFloat()).coerceIn(0f, 1f)
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Text(
                tr("Subiendo ${progress.times(100).toInt()}%", "Uploading ${progress.times(100).toInt()}%"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(
                when {
                    video.processingState in setOf("PENDING", "PROCESSING") -> tr("Preparando el video en el dispositivo…", "Preparing video on device…")
                    video.uploadState == "PENDING" -> tr("Esperando conexión para comenzar la subida…", "Waiting for a connection to start uploading…")
                    video.uploadState == "UPLOADED" -> tr("Subida completa. El servidor está terminando el video…", "Upload complete. The server is finishing the video…")
                    else -> tr("Preparando la entrega…", "Preparing delivery…")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            tr("El QR aparecerá automáticamente cuando el video esté listo.", "The QR will appear automatically when the video is ready."),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
    Row(
        Modifier.fillMaxWidth().height(118.dp).clip(RoundedCornerShape(13.dp)).background(Color(0xFF241E32)),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (frames.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Videocam, null, tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(32.dp))
            }
        } else {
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
}

@Composable
private fun LocalVideo.captureLabel(): String {
    val time = runCatching {
        Instant.parse(createdAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
    }.getOrNull()
    return if (time != null) "${tr("Captura", "Capture")} · $time" else tr("Captura", "Capture")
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

    LaunchedEffect(Unit) {
        if (!permissionsGranted) permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    LaunchedEffect(
        permissionsGranted,
        previewView,
        state.settings.resolution,
        state.settings.camera_id,
        state.settings.bitrate,
    ) {
        val view = previewView ?: return@LaunchedEffect
        if (!permissionsGranted) return@LaunchedEffect
        val future = androidx.camera.lifecycle.ProcessCameraProvider.getInstance(context)
        future.addListener({
            runCatching {
                val provider = future.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                val quality = when (state.settings.resolution) {
                    "4K" -> Quality.UHD
                    "720p" -> Quality.HD
                    else -> Quality.FHD
                }
                val selector = QualitySelector.from(quality, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))
                val recorder = Recorder.Builder().setQualitySelector(selector).apply {
                    state.settings.bitrate?.takeIf { it > 0 }?.let(::setTargetVideoEncodingBitRate)
                }.build()
                val capture = VideoCapture.withOutput(recorder)
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelector(provider, state.settings.camera_id),
                    preview,
                    capture,
                )
                videoCapture = capture
            }.onFailure { cameraError = "No fue posible abrir la cámara: ${it.message}" }
        }, executor)
    }

    DisposableEffect(Unit) {
        onDispose {
            activeRecording?.stop()
            runCatching { androidx.camera.lifecycle.ProcessCameraProvider.getInstance(context).get().unbindAll() }
        }
    }

    LaunchedEffect(state.phase, activeRecording) {
        if (state.phase == CapturePhase.RECORDING && activeRecording != null) {
            kotlinx.coroutines.delay(state.settings.duration_seconds * 1_000L)
            activeRecording?.stop()
        }
    }

    if (state.phase == CapturePhase.REVIEW && state.video != null) {
        FullscreenVideoPlayer(
            video = requireNotNull(state.video),
            onDismiss = {},
            onAccept = vm::accept,
            onRetake = vm::retake,
            working = state.working,
            error = state.error,
        )
    }
    if (showFinalVideo && state.video != null) {
        FullscreenVideoPlayer(
            video = requireNotNull(state.video),
            onDismiss = { showFinalVideo = false },
        )
    }
    if (showWhatsApp && state.publicUrl != null && state.video?.deliveryStatus()?.stage == VideoDeliveryStage.READY) {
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
        IconButton(onBack, enabled = state.phase != CapturePhase.RECORDING, modifier = Modifier.align(Alignment.TopStart).padding(16.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = Color.White)
        }
        Text(
            "${state.settings.resolution} · ${state.settings.duration_seconds}s",
            color = Color.White,
            modifier = Modifier.align(Alignment.TopCenter).padding(24.dp),
        )
        state.countdown?.let {
            Text(it.toString(), color = Color.White, fontSize = 96.sp, modifier = Modifier.align(Alignment.Center))
        }
        if (state.phase == CapturePhase.RECORDING) {
            val totalMs = state.settings.duration_seconds * 1_000L
            val progress = (state.elapsedMs.toFloat() / totalMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
            val remainingSeconds = ceil((totalMs - state.elapsedMs).coerceAtLeast(0L) / 1_000.0).toInt()
            Box(
                modifier = Modifier.align(Alignment.Center).size(164.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Red,
                    trackColor = Color.White.copy(alpha = 0.32f),
                    strokeWidth = 10.dp,
                )
                Text(
                    remainingSeconds.toString(),
                    color = Color.White,
                    fontSize = 58.sp,
                    style = MaterialTheme.typography.displayMedium,
                )
            }
            Text(
                "GRABANDO  ${state.elapsedMs / 1_000} / ${state.settings.duration_seconds}s",
                color = Color.Red,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 62.dp),
            )
        }
        if (state.phase == CapturePhase.SAVING) CircularProgressIndicator(Modifier.align(Alignment.Center))
        if (state.phase == CapturePhase.SAVED) {
            val delivery = state.video?.deliveryStatus()
            Card(Modifier.align(Alignment.Center).padding(28.dp)) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(tr("VIDEO GUARDADO", "VIDEO SAVED"), style = MaterialTheme.typography.headlineSmall)
                    if (delivery != null) {
                        StatusPill(delivery.label, positive = delivery.stage == VideoDeliveryStage.READY)
                        Text(delivery.detail, style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text(tr("El original quedó protegido en el dispositivo.", "The original is safely stored on this device."))
                    }
                    if (delivery?.stage == VideoDeliveryStage.READY && state.publicUrl != null) {
                        val url = requireNotNull(state.publicUrl)
                        Button({ showFinalVideo = true }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                            Text(tr("Ver resultado final", "View final result"), Modifier.padding(start = 8.dp))
                        }
                        PublicQr(url, Modifier.size(220.dp))
                        Text(tr("Escanea para reproducir o descargar", "Scan to play or download"), style = MaterialTheme.typography.bodyMedium)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton({ openPublicUrl(context, url) }) { Text(tr("Abrir", "Open")) }
                                OutlinedButton({ sharePublicUrl(context, url) }) { Text(tr("Compartir", "Share")) }
                            }
                            Button({ showWhatsApp = true }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.Chat, null, Modifier.size(18.dp))
                                Text("WhatsApp", Modifier.padding(start = 8.dp))
                            }
                        }
                    } else {
                        state.video?.let { DeliveryProgress(it, currentUpload) }
                    }
                    if (delivery?.stage == VideoDeliveryStage.ERROR) {
                        OutlinedButton(vm::retryDelivery, enabled = !state.working, modifier = Modifier.fillMaxWidth()) {
                            Text(tr("Reintentar entrega", "Retry delivery"))
                        }
                    }
                    Button(vm::readyAgain) { Text(tr("GRABAR OTRO", "RECORD ANOTHER")) }
                }
            }
        }
        val shownError = cameraError ?: state.error
        if (shownError != null) {
            Card(Modifier.align(Alignment.Center).padding(28.dp)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(shownError, color = MaterialTheme.colorScheme.error)
                    Button(onBack) { Text(tr("Volver", "Back")) }
                }
            }
        }
        if (!permissionsGranted) {
            Button(
                { permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) },
                modifier = Modifier.align(Alignment.Center),
            ) { Text(tr("Permitir cámara", "Allow camera")) }
        }
        if (state.phase in setOf(CapturePhase.READY, CapturePhase.ERROR)) {
            FilledIconButton(
                onClick = {
                    val capture = videoCapture
                    if (capture == null) cameraError = "La cámara todavía se está preparando."
                    else vm.begin { pending ->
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
                },
                modifier = Modifier.align(Alignment.BottomCenter).padding(36.dp).size(86.dp),
                shape = CircleShape,
            ) { Icon(Icons.Default.Videocam, "Grabar", modifier = Modifier.size(42.dp)) }
        }
        if (state.phase == CapturePhase.RECORDING) {
            Button({ activeRecording?.stop() }, modifier = Modifier.align(Alignment.BottomCenter).padding(36.dp)) { Text(tr("FINALIZAR", "FINISH")) }
        }
    }
}

private fun cameraSelector(provider: ProcessCameraProvider, cameraId: String): CameraSelector {
    if (cameraId == "front") return CameraSelector.DEFAULT_FRONT_CAMERA
    if (cameraId != "back-wide") return CameraSelector.DEFAULT_BACK_CAMERA

    val wideCameraId = provider.availableCameraInfos
        .filter { it.lensFacing == CameraSelector.LENS_FACING_BACK }
        .mapNotNull { info ->
            val camera2Info = Camera2CameraInfo.from(info)
            val focalLength = runCatching {
                camera2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            }.getOrNull()?.minOrNull()
            focalLength?.let { it to camera2Info.cameraId }
        }
        .minByOrNull { it.first }
        ?.second
        ?: return CameraSelector.DEFAULT_BACK_CAMERA

    return CameraSelector.Builder()
        .addCameraFilter { cameraInfos ->
            cameraInfos.filter { Camera2CameraInfo.from(it).cameraId == wideCameraId }
        }
        .build()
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
    val whatsappMessage = Uri.encode(tr("Aquí está tu video de Cabina 360: $url", "Here is your Cabina 360 video: $url"))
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
