package com.cabina360.operator.ui

import android.net.Uri
import android.view.LayoutInflater
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.cabina360.operator.R
import com.cabina360.operator.data.local.LocalVideo
import com.cabina360.operator.data.video.VideoEffectMode
import com.cabina360.operator.data.video.VideoProcessingPlan
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** De dónde sale la versión final (con efectos y música) de un video, si ya existe. */
enum class FinalPreviewSource { LOCAL, REMOTE, NONE }

/**
 * Todos los efectos se aplican en el teléfono; solo los videos de versiones anteriores (o de un
 * teléfono cuyo codificador no permitió hacer la reversa) esperan al servidor para Reversa,
 * Boomerang o Ritmo 360. Se prefiere el archivo local: arranca al instante y no gasta datos.
 */
internal fun LocalVideo.finalPreviewSource(fileExists: (String) -> Boolean = { File(it).isFile }): FinalPreviewSource {
    val plan = VideoProcessingPlan.fromJson(processingConfigJson)
    val waitsForServer = !plan.temporalRendered && plan.mode in setOf(
        VideoEffectMode.REVERSE,
        VideoEffectMode.BOOMERANG,
        VideoEffectMode.NORMAL_SLOW_REVERSE,
    )
    return when {
        processingState == "COMPLETED" && !waitsForServer && listOfNotNull(finalPath, localPath).any(fileExists) ->
            FinalPreviewSource.LOCAL
        status == "READY" && publicUrl != null -> FinalPreviewSource.REMOTE
        else -> FinalPreviewSource.NONE
    }
}

private fun LocalVideo.finalPreviewUri(): Uri? = when (finalPreviewSource()) {
    FinalPreviewSource.LOCAL -> listOfNotNull(finalPath, localPath).firstOrNull { File(it).isFile }?.let { Uri.fromFile(File(it)) }
    FinalPreviewSource.REMOTE -> publicUrl?.let { Uri.parse("${it.trimEnd('/')}/stream/") }
    FinalPreviewSource.NONE -> null
}

/** Qué reproducir: la toma cruda si es de las que aún no se procesan; si no, el resultado final. */
private fun LocalVideo.playbackUri(): Uri? =
    if (processingState == "AWAITING_APPROVAL") {
        listOfNotNull(originalPath, localPath).firstOrNull { File(it).isFile }?.let { Uri.fromFile(File(it)) }
    } else {
        finalPreviewUri()
    }

private val configJson = Json { ignoreUnknownKeys = true }

internal fun LocalVideo.isLandscape(): Boolean = runCatching {
    configJson.parseToJsonElement(processingConfigJson).jsonObject["orientation"]?.jsonPrimitive?.content == "LANDSCAPE"
}.getOrDefault(false)

/**
 * Reproductor dentro de la pantalla (no a pantalla completa): marco redondeado, se repite solo,
 * se pausa al tocarlo y tiene barra de avance y botón de sonido.
 */
@Composable
fun InlineVideoPlayer(source: Uri?, modifier: Modifier = Modifier, emptyMessage: String? = null) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val player = remember(source) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            if (source != null) {
                setMediaItem(MediaItem.fromUri(source))
                prepare()
                playWhenReady = true
            }
        }
    }
    var playing by remember(player) { mutableStateOf(true) }
    var muted by remember(player) { mutableStateOf(false) }
    var progress by remember(player) { mutableFloatStateOf(0f) }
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
    LaunchedEffect(player) {
        while (isActive) {
            val duration = player.duration
            progress = if (duration > 0) (player.currentPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f
            delay(100)
        }
    }
    Box(modifier.clip(RoundedCornerShape(24.dp)).background(Color.Black)) {
        if (source == null) {
            Text(
                emptyMessage ?: tr("El video no está disponible.", "The video is not available."),
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
            return@Box
        }
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { viewContext ->
                (LayoutInflater.from(viewContext).inflate(R.layout.video_player, null, false) as PlayerView).apply {
                    this.player = player
                }
            },
            update = { it.player = player },
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier
                .fillMaxSize()
                .pressable(onClickLabel = if (playing) tr("Pausar", "Pause") else tr("Reproducir", "Play")) {
                    if (player.isPlaying) player.pause() else player.play()
                },
        )
        if (!playing) {
            Box(
                Modifier.align(Alignment.Center).size(68.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(38.dp))
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                .padding(start = 14.dp, end = 6.dp, top = 18.dp, bottom = 6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.weight(1f).height(3.dp).clip(CircleShape),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.3f),
                    drawStopIndicator = {},
                )
                OverlayIconButton(
                    icon = if (muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                    description = if (muted) tr("Activar sonido", "Unmute") else tr("Silenciar", "Mute"),
                    background = Color.Transparent,
                ) {
                    muted = !muted
                    player.volume = if (muted) 0f else 1f
                }
            }
        }
    }
}

/** Botón redondo para usar encima de video o cámara. */
@Composable
fun OverlayIconButton(
    icon: ImageVector,
    description: String,
    background: Color = Color(0xFF2C2C2E).copy(alpha = 0.78f),
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(background)
            .pressable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Color.White.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(22.dp))
    }
}

/**
 * Video con sus acciones, sin pantalla completa: arriba los botones (Repetir/Aceptar o Cerrar/Eliminar)
 * y debajo el video enmarcado. Se usa dentro de la cámara y dentro de [VideoPlayerDialog].
 */
@Composable
fun VideoStage(
    video: LocalVideo,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onAccept: (() -> Unit)? = null,
    onRetake: (() -> Unit)? = null,
    working: Boolean = false,
    error: String? = null,
    footnote: String? = null,
) {
    val decision = onAccept != null && onRetake != null
    val raw = video.processingState == "AWAITING_APPROVAL"
    // La clave es la fuente elegida (no cada cambio de estado): que el video termine de subirse
    // no reinicia la reproducción.
    val source = remember(video.processingState, video.finalPath, video.originalPath, video.localPath, video.status, video.processingConfigJson) {
        video.playbackUri()
    }
    val title = if (raw) tr("Vista previa sin efectos", "Preview without effects") else tr("Resultado final", "Final result")
    Column(
        modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (decision) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    text = tr("Repetir", "Retake"),
                    onClick = { onRetake?.invoke() },
                    enabled = !working,
                    icon = Icons.Default.Replay,
                    tint = Color.White,
                    modifier = Modifier.weight(1f),
                )
                PrimaryButton(
                    text = if (working) tr("Un momento…", "One moment…") else tr("Aceptar", "Accept"),
                    onClick = { onAccept?.invoke() },
                    enabled = !working,
                    icon = Icons.Default.Check,
                    modifier = Modifier.weight(1f),
                )
            }
            error?.let { Text(it, color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (onClose != null) OverlayIconButton(Icons.Default.Close, tr("Cerrar", "Close"), onClick = onClose) else Spacer(Modifier.size(44.dp))
                Text(
                    title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (onDelete != null) OverlayIconButton(Icons.Default.DeleteOutline, tr("Eliminar", "Delete"), onClick = onDelete) else Spacer(Modifier.size(44.dp))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            InlineVideoPlayer(
                source = source,
                emptyMessage = if (video.processingState in setOf("PENDING", "PROCESSING")) {
                    tr("El resultado final todavía se está preparando.", "The final result is still being prepared.")
                } else {
                    null
                },
                // Sin fillMax*: así toma el mayor tamaño que cabe con margen, sin salirse a los bordes.
                modifier = if (video.isLandscape()) {
                    Modifier.aspectRatio(16f / 9f)
                } else {
                    Modifier.aspectRatio(9f / 16f, matchHeightConstraintsFirst = true)
                },
            )
        }
        val note = footnote ?: if (raw && decision) tr("Toma sin efectos: al aceptarla se aplican efectos y música.", "Take without effects: accepting applies effects and music.") else null
        note?.let {
            Text(it, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        }
    }
}

/** Ver un video de la lista: se muestra enmarcado sobre un fondo oscuro, no a pantalla completa. */
@Composable
fun VideoPlayerDialog(
    video: LocalVideo,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onAccept: (() -> Unit)? = null,
    onRetake: (() -> Unit)? = null,
    working: Boolean = false,
    error: String? = null,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            VideoStage(
                video = video,
                onClose = onDismiss,
                onDelete = onDelete,
                onAccept = onAccept,
                onRetake = onRetake,
                working = working,
                error = error,
            )
        }
    }
}
