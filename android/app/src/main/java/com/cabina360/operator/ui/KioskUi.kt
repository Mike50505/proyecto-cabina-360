@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.cabina360.operator.ui

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.cabina360.operator.data.security.KioskPin
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cabina360.operator.AppContainer
import com.cabina360.operator.data.remote.EventDto
import com.cabina360.operator.data.remote.VideoDto
import kotlinx.coroutines.delay

@Composable
fun KioskScreen(container: AppContainer, eventId: String, onExit: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val kioskFullscreen by container.preferences.kioskMode.collectAsStateWithLifecycle(initialValue = false)
    val welcomeMessage by container.preferences.kioskWelcomeMessage.collectAsStateWithLifecycle(
        initialValue = "Escanea el código para ver y descargar tu video.",
    )
    var event by remember(eventId) { mutableStateOf<EventDto?>(null) }
    var videos by remember(eventId) { mutableStateOf<List<VideoDto>>(emptyList()) }
    var selectedVideoId by remember(eventId) { mutableStateOf<String?>(null) }
    var latestReadyId by remember(eventId) { mutableStateOf<String?>(null) }
    var connected by remember(eventId) { mutableStateOf(false) }
    var loading by remember(eventId) { mutableStateOf(true) }
    var lastError by remember(eventId) { mutableStateOf<String?>(null) }

    DisposableEffect(activity, kioskFullscreen) {
        val window = activity?.window
        val hadKeepScreenOn = ((window?.attributes?.flags ?: 0) and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val controller = window?.let { WindowInsetsControllerCompat(it, it.decorView) }
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        runCatching { activity?.startLockTask() }
        onDispose {
            runCatching { activity?.stopLockTask() }
            if (!kioskFullscreen) controller?.show(WindowInsetsCompat.Type.systemBars())
            if (!hadKeepScreenOn) window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(eventId) {
        runCatching { container.eventRepository.details(eventId) }
            .onSuccess { event = it }
            .onFailure { lastError = it.message }
    }
    LaunchedEffect(eventId) {
        // Consulta adaptable: 3 s cuando hay movimiento, hasta 10 s en reposo y
        // retroceso de hasta 30 s sin red (antes, la lista completa cada 3 s siempre).
        var pollDelayMs = KIOSK_FAST_POLL_MS
        while (true) {
            runCatching { container.eventRepository.videos(eventId) }
                .onSuccess { remoteVideos ->
                    pollDelayMs = if (remoteVideos != videos) KIOSK_FAST_POLL_MS
                    else (pollDelayMs * 3 / 2).coerceAtMost(KIOSK_IDLE_POLL_MS)
                    val readyId = remoteVideos.firstOrNull { it.status == "READY" }?.id
                    if (readyId != null && readyId != latestReadyId) {
                        latestReadyId = readyId
                        selectedVideoId = readyId
                    } else if (selectedVideoId == null) {
                        selectedVideoId = readyId
                    }
                    videos = remoteVideos
                    connected = true
                    loading = false
                    lastError = null
                }
                .onFailure {
                    connected = false
                    loading = false
                    lastError = it.message
                    pollDelayMs = (pollDelayMs * 2).coerceAtMost(KIOSK_OFFLINE_POLL_MS)
                }
            delay(pollDelayMs)
        }
    }

    val readyVideos = videos.filter { it.status == "READY" }
    val selectedVideo = readyVideos.firstOrNull { it.id == selectedVideoId } ?: readyVideos.firstOrNull()
    val queueVideos = videos.filter { it.status !in setOf("EXPIRED", "DELETED") }
    val message = welcomeMessage.ifBlank { tr("Escanea el código para ver y descargar tu video.", "Scan the code to view and download your video.") }

    // La tablet queda en manos de los invitados con la sesión del operador:
    // salir del kiosco exige el PIN (antes bastaba con el botón atrás).
    val pinHash by container.preferences.kioskPinHash.collectAsStateWithLifecycle(initialValue = PIN_LOADING)
    var askingExit by remember { mutableStateOf(false) }
    BackHandler(enabled = true) {
        val activityManager = activity?.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (activityManager?.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_PINNED) askingExit = true
    }
    if (pinHash == null) {
        KioskPinSetupDialog(
            onSave = { pin -> container.preferences.setKioskPin(pin) },
            onCancel = onExit,
        )
    } else if (askingExit && pinHash != PIN_LOADING) {
        KioskPinExitDialog(
            storedHash = pinHash,
            onVerified = { askingExit = false; onExit() },
            onDismiss = { askingExit = false },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(event?.name ?: tr("Kiosco del evento", "Event kiosk"), maxLines = 1) },
                actions = {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (connected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.padding(end = 12.dp),
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (connected) Icons.Default.CloudDone else Icons.Default.CloudOff,
                                null,
                                modifier = Modifier.size(16.dp),
                                tint = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                if (connected) tr("Conectado", "Connected") else tr("Reconectando", "Reconnecting"),
                                modifier = Modifier.padding(start = 6.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 22.dp, vertical = 12.dp),
        ) {
            if (maxWidth >= 760.dp) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(0.9f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        KioskWelcome(message)
                        KioskConnectionStatus(connected, loading, lastError)
                        KioskQueue(
                            queueVideos,
                            total = videos.size,
                            readyCount = readyVideos.size,
                            onSelect = { selectedVideoId = it },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    KioskQrPanel(
                        video = selectedVideo,
                        readyCount = readyVideos.size,
                        modifier = Modifier.weight(1.1f).fillMaxSize(),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item { KioskWelcome(message) }
                    item { KioskConnectionStatus(connected, loading, lastError) }
                    item { KioskQrPanel(selectedVideo, readyVideos.size, Modifier.fillMaxWidth()) }
                    item { KioskQueueHeader(queueVideos.count { it.status != "READY" }, videos.size, readyVideos.size) }
                    items(queueVideos.take(8), key = { it.id }) { video ->
                        KioskVideoRow(video) { selectedVideoId = it }
                    }
                }
            }
        }
    }
}

@Composable
private fun KioskWelcome(message: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            tr("¡Tu video, listo para compartir!", "Your video is ready to share!"),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun KioskConnectionStatus(connected: Boolean, loading: Boolean, error: String?) {
    if (connected) return
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Icon(Icons.Default.CloudOff, null, tint = MaterialTheme.colorScheme.error)
            Column {
                Text(tr("Sin conexión con el evento", "Event connection unavailable"), fontWeight = FontWeight.SemiBold)
                Text(
                    error?.takeIf(String::isNotBlank)
                        ?: tr("Intentando reconectar. Los QR cargados siguen disponibles.", "Reconnecting. Loaded QR codes remain available."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

@Composable
private fun KioskQrPanel(video: VideoDto?, readyCount: Int, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder(),
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints {
            val qrSize = (maxWidth - 48.dp).coerceAtMost(maxHeight - 180.dp).coerceIn(160.dp, 400.dp)
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (video != null) {
                    Text(tr("Escanea para ver y descargar", "Scan to view and download"), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    PublicQr(video.publicUrl, Modifier.size(qrSize))
                    Text("Video ${video.id.take(8)} · $readyCount ${tr("listos", "ready")}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(tr("Si cerraste el enlace, selecciona de nuevo este video en la lista.", "If you closed the link, select this video again from the list."), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                } else {
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Icon(Icons.Default.QrCode, null, Modifier.padding(48.dp).size(84.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(tr("El QR aparecerá aquí", "The QR code will appear here"), style = MaterialTheme.typography.headlineSmall)
                    Text(tr("Se muestra en cuanto termina de prepararse una captura.", "It appears as soon as a capture is ready."), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun KioskQueue(videos: List<VideoDto>, total: Int, readyCount: Int, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { KioskQueueHeader(videos.count { it.status != "READY" }, total, readyCount) }
        items(videos.take(8), key = { it.id }) { video -> KioskVideoRow(video, onSelect) }
        if (videos.isEmpty()) {
            item {
                Text(
                    tr("Las capturas recientes aparecerán aquí.", "Recent captures will appear here."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Text(
                tr("Si una subida se interrumpe, reinténtala desde la cabina operadora.", "If an upload is interrupted, retry it from the operator booth."),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun KioskQueueHeader(pending: Int, total: Int, ready: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(tr("Videos del evento", "Event videos"), style = MaterialTheme.typography.headlineSmall)
        Text(
            "$ready ${tr("listos", "ready")} · $pending ${tr("en cola o preparación", "queued or processing")} · $total ${tr("en total", "total")}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun KioskVideoRow(video: VideoDto, onSelect: (String) -> Unit) {
    val ready = video.status == "READY"
    val expected = video.expectedSizeBytes.coerceAtLeast(1L)
    val progress = (video.receivedBytes.toFloat() / expected).coerceIn(0f, 1f)
    val status = when (video.status) {
        "READY" -> tr("Listo · recuperar QR", "Ready · recover QR")
        "PENDING_UPLOAD" -> tr("En espera de subida", "Waiting to upload")
        "UPLOADING" -> tr("Subiendo ${progress.times(100).toInt()}%", "Uploading ${progress.times(100).toInt()}%")
        "VERIFYING" -> tr("Verificando archivo", "Verifying file")
        "UPLOADED", "PROCESSING" -> tr("Preparando reproducción", "Preparing playback")
        "FAILED", "CORRUPT" -> tr("Falló · revisa la cabina", "Failed · check the booth")
        else -> tr("Actualizando estado", "Updating status")
    }
    Card(
        onClick = { if (ready) onSelect(video.id) },
        enabled = ready,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (ready) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface),
    ) {
        Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Video ${video.id.take(8)}", style = MaterialTheme.typography.titleLarge)
                Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            }
            if (video.status == "UPLOADING") {
                Text("${progress.times(100).toInt()}%", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            } else if (ready) {
                Icon(Icons.Default.QrCode, tr("Recuperar QR", "Recover QR"), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val KIOSK_FAST_POLL_MS = 3_000L
private const val KIOSK_IDLE_POLL_MS = 10_000L
private const val KIOSK_OFFLINE_POLL_MS = 30_000L
private const val PIN_LOADING = "loading"
private const val MAX_PIN_ATTEMPTS = 5
private const val PIN_LOCKOUT_MS = 30_000L

@Composable
private fun KioskPinField(value: String, label: String, onValueChange: (String) -> Unit, isError: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.filter(Char::isDigit).take(8)) },
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun KioskPinSetupDialog(onSave: suspend (String) -> Unit, onCancel: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = {},
        title = { Text(tr("Protege la salida del kiosco", "Protect kiosk exit")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr(
                    "Los invitados usarán esta pantalla. Crea un PIN de 4 a 8 dígitos; se pedirá para salir del kiosco.",
                    "Guests will use this screen. Create a 4–8 digit PIN; it will be required to leave kiosk mode.",
                ))
                KioskPinField(pin, tr("PIN nuevo", "New PIN"), { pin = it; error = null }, isError = error != null)
                KioskPinField(confirmation, tr("Confirmar PIN", "Confirm PIN"), { confirmation = it; error = null }, isError = error != null)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            val invalidMessage = tr("El PIN debe tener de 4 a 8 dígitos.", "The PIN must have 4 to 8 digits.")
            val mismatchMessage = tr("Los PIN no coinciden.", "PINs do not match.")
            Button(onClick = {
                when {
                    !KioskPin.isValid(pin) -> error = invalidMessage
                    pin != confirmation -> error = mismatchMessage
                    else -> scope.launch { onSave(pin) }
                }
            }) { Text(tr("Guardar PIN", "Save PIN")) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(tr("Salir del kiosco", "Leave kiosk")) } },
    )
}

@Composable
private fun KioskPinExitDialog(storedHash: String?, onVerified: () -> Unit, onDismiss: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var failures by remember { mutableStateOf(0) }
    var lockedUntil by remember { mutableStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    val wrongMessage = tr("PIN incorrecto.", "Incorrect PIN.")
    val lockedMessage = tr("Demasiados intentos. Espera 30 segundos.", "Too many attempts. Wait 30 seconds.")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Salir del kiosco", "Leave kiosk")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Escribe el PIN del operador.", "Enter the operator PIN."))
                KioskPinField(pin, "PIN", { pin = it; error = null }, isError = error != null)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val now = System.currentTimeMillis()
                when {
                    now < lockedUntil -> error = lockedMessage
                    KioskPin.verify(pin, storedHash) -> onVerified()
                    else -> {
                        failures += 1
                        pin = ""
                        if (failures >= MAX_PIN_ATTEMPTS) {
                            failures = 0
                            lockedUntil = now + PIN_LOCKOUT_MS
                            error = lockedMessage
                        } else {
                            error = wrongMessage
                        }
                    }
                }
            }) { Text(tr("Salir", "Leave")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Seguir en el kiosco", "Stay in kiosk")) } },
    )
}
