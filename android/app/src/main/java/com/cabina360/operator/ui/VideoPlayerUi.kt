@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.cabina360.operator.ui

import android.net.Uri
import android.view.LayoutInflater
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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

@Composable
fun FullscreenVideoPlayer(
    video: LocalVideo,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onAccept: (() -> Unit)? = null,
    onRetake: (() -> Unit)? = null,
    working: Boolean = false,
    error: String? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val reviewing = video.processingState == "AWAITING_APPROVAL"
    val temporalEffect = remember(video.processingConfigJson) {
        VideoProcessingPlan.fromJson(video.processingConfigJson).mode in setOf(
            VideoEffectMode.REVERSE,
            VideoEffectMode.BOOMERANG,
            VideoEffectMode.NORMAL_SLOW_REVERSE,
        )
    }
    val source = remember(video.localPath, video.finalPath, video.originalPath, video.publicUrl, video.status, video.processingState) {
        when {
            video.status == "READY" && video.publicUrl != null ->
                Uri.parse("${video.publicUrl.trimEnd('/')}/stream/")
            reviewing -> listOfNotNull(video.originalPath, video.localPath)
                .firstOrNull { File(it).isFile }
                ?.let { Uri.fromFile(File(it)) }
            video.processingState == "COMPLETED" && !temporalEffect ->
                listOfNotNull(video.finalPath, video.localPath)
                    .firstOrNull { File(it).isFile }
                    ?.let { Uri.fromFile(File(it)) }
            else -> null
        }
    }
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
    var looping by remember(player) { mutableStateOf(true) }
    var position by remember(player) { mutableLongStateOf(0L) }
    var duration by remember(player) { mutableLongStateOf(video.durationMs.coerceAtLeast(1L)) }

    DisposableEffect(player, lifecycleOwner) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) player.pause()
        }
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
            position = player.currentPosition.coerceAtLeast(0L)
            if (player.duration > 0) duration = player.duration
            delay(250)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (source == null) {
                Text(
                    if (video.processingState in setOf("PENDING", "PROCESSING", "COMPLETED")) {
                        tr("El resultado final todavía se está preparando.", "The final result is still being prepared.")
                    } else {
                        tr("El archivo de video ya no está disponible.", "The video file is no longer available.")
                    },
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center).padding(28.dp),
                )
            } else {
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { viewContext ->
                        (LayoutInflater.from(viewContext).inflate(R.layout.video_player, null, false) as PlayerView).apply {
                            this.player = player
                        }
                    },
                    update = { it.player = player },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onDismiss) { Icon(Icons.Default.Close, tr("Cerrar", "Close"), tint = Color.White) }
                Text(video.captureLabelForPlayer(), color = Color.White, style = MaterialTheme.typography.titleMedium)
                if (onDelete != null) {
                    IconButton(onDelete) { Icon(Icons.Default.DeleteOutline, tr("Eliminar", "Delete"), tint = Color.White) }
                } else Box(Modifier.size(48.dp))
            }

            if (source != null) {
                FilledIconButton(
                    onClick = { if (player.isPlaying) player.pause() else player.play() },
                    modifier = Modifier.align(Alignment.Center).size(64.dp),
                ) {
                    Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, Modifier.size(34.dp))
                }
            }

            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.68f))
                    .navigationBarsPadding().padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Slider(
                    value = position.coerceAtMost(duration).toFloat(),
                    onValueChange = { position = it.toLong() },
                    onValueChangeFinished = { player.seekTo(position) },
                    valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
                    enabled = source != null,
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${formatTime(position)} / ${formatTime(duration)}", color = Color.White, modifier = Modifier.weight(1f))
                    IconButton({
                        muted = !muted
                        player.volume = if (muted) 0f else 1f
                    }) {
                        Icon(if (muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp, null, tint = Color.White)
                    }
                    IconButton({
                        looping = !looping
                        player.repeatMode = if (looping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                    }) {
                        Icon(
                            if (looping) Icons.Default.RepeatOne else Icons.Default.Repeat,
                            if (looping) tr("Desactivar repetición", "Disable loop") else tr("Activar repetición", "Enable loop"),
                            tint = if (looping) MaterialTheme.colorScheme.primary else Color.White,
                        )
                    }
                }
                if (onAccept != null && onRetake != null) {
                    Text(
                        tr("Vista previa de la captura antes de aplicar efectos y enviarla.", "Capture preview before effects are applied and delivered."),
                        color = Color.White.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onRetake, enabled = !working, modifier = Modifier.weight(1f)) {
                            Text(tr("Repetir", "Retake"))
                        }
                        Button(onAccept, enabled = !working, modifier = Modifier.weight(1f)) {
                            Text(if (working) tr("Guardando…", "Saving…") else tr("Aceptar", "Accept"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalVideo.captureLabelForPlayer(): String =
    if (processingState == "AWAITING_APPROVAL") tr("Vista previa", "Preview")
    else tr("Resultado final", "Final result")

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds.coerceAtLeast(0L) / 1_000L)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
