@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.cabina360.operator.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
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
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun MusicTrimModal(
    filePath: String,
    fileName: String,
    durationMs: Long,
    initialStartMs: Long,
    initialEndMs: Long,
    minimumSelectionMs: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long, Long) -> Unit,
) {
    val safeDuration = durationMs.coerceAtLeast(1_000L)
    val requiredMinimum = minimumSelectionMs.coerceAtLeast(1_000L)
    val minimum = requiredMinimum.coerceAtMost(safeDuration)
    val canCoverResult = safeDuration >= requiredMinimum
    var startMs by remember(filePath) { mutableLongStateOf(initialStartMs.coerceIn(0L, (safeDuration - minimum).coerceAtLeast(0L))) }
    var endMs by remember(filePath) { mutableLongStateOf(initialEndMs.coerceIn(startMs + minimum, safeDuration)) }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val player = remember(filePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(File(filePath))))
            repeatMode = Player.REPEAT_MODE_OFF
            prepare()
        }
    }
    var playing by remember(player) { mutableStateOf(false) }

    DisposableEffect(player, lifecycle) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) player.pause() }
        player.addListener(listener)
        lifecycle.lifecycle.addObserver(observer)
        onDispose {
            lifecycle.lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, endMs) {
        while (isActive) {
            if (player.isPlaying && player.currentPosition >= endMs) {
                player.pause()
                player.seekTo(startMs)
            }
            delay(100)
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.76f)).padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 8.dp,
            ) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(tr("Escoge el fragmento de música", "Choose the music clip"), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(fileName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    }
                    RangeSlider(
                        value = startMs.toFloat()..endMs.toFloat(),
                        onValueChange = { range ->
                            var nextStart = range.start.toLong().coerceIn(0L, safeDuration)
                            var nextEnd = range.endInclusive.toLong().coerceIn(0L, safeDuration)
                            if (nextEnd - nextStart < minimum) {
                                if (kotlin.math.abs(nextStart - startMs) > kotlin.math.abs(nextEnd - endMs)) {
                                    nextStart = (nextEnd - minimum).coerceAtLeast(0L)
                                } else {
                                    nextEnd = (nextStart + minimum).coerceAtMost(safeDuration)
                                }
                            }
                            startMs = nextStart
                            endMs = nextEnd
                        },
                        valueRange = 0f..safeDuration.toFloat(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        TimeValue("INICIO", startMs)
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(66.dp)) {
                            IconButton({
                                if (player.isPlaying) player.pause()
                                else {
                                    if (player.currentPosition !in startMs until endMs) player.seekTo(startMs)
                                    player.play()
                                }
                            }) {
                                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(34.dp))
                            }
                        }
                        TimeValue("FIN", endMs)
                    }
                    Text(
                        if (canCoverResult) "Fragmento: ${formatTrimTime(endMs - startMs)} · mínimo ${formatTrimTime(requiredMinimum)}"
                        else "Esta canción es más corta que el resultado (${formatTrimTime(requiredMinimum)}). Elige otra pista.",
                        color = if (canCoverResult) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        onClick = { player.pause(); onConfirm(startMs, endMs) },
                        enabled = canCoverResult,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(32.dp),
                    ) {
                        Icon(Icons.Default.Check, null)
                        Text(tr("Confirmar selección", "Confirm selection"), Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeValue(label: String, milliseconds: Long) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatTrimTime(milliseconds), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun formatTrimTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0L) / 1_000L
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}
