package com.cabina360.operator.ui

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.cabina360.operator.data.video.AudioLibraryItem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

@Composable
fun AudioConfigurationCard(
    draft: EventSetupDraft,
    onDraft: (EventSetupDraft) -> Unit,
    importing: Boolean,
    audioLibrary: List<AudioLibraryItem>,
    audioFilePath: String?,
    onPickAudio: (() -> Unit)?,
    onRemoveAudio: (() -> Unit)?,
    onSelectAudio: ((AudioLibraryItem) -> Unit)?,
    onToggleFavorite: ((String) -> Unit)?,
) {
    val selectedLibraryItem = audioLibrary.firstOrNull { it.id == draft.audioAssetId }
    val durationMs by rememberAudioDuration(audioFilePath)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AudioFile, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(draft.audioName.ifBlank { tr("Sin música añadida", "No music added") }, style = MaterialTheme.typography.titleMedium)
                    Text(tr("La música se mezcla con cada captura.", "Music is mixed into each capture."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (selectedLibraryItem != null && onToggleFavorite != null) {
                    IconButton({ onToggleFavorite(selectedLibraryItem.id) }) {
                        Icon(
                            if (selectedLibraryItem.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            tr("Favorito", "Favorite"),
                            tint = if (selectedLibraryItem.favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onPickAudio != null) OutlinedButton(onPickAudio) { Text(if (draft.audioAssetId.isBlank()) tr("Elegir audio", "Choose audio") else tr("Importar otro", "Import another")) }
                if (draft.audioAssetId.isNotBlank() && onRemoveAudio != null) TextButton(onRemoveAudio) { Text(tr("Quitar", "Remove")) }
            }

            if (audioLibrary.isNotEmpty()) {
                Text(tr("Biblioteca", "Library"), style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(audioLibrary, key = { it.id }) { audio ->
                        AssistChip(
                            onClick = { onSelectAudio?.invoke(audio) },
                            label = { Text(audio.name, maxLines = 1) },
                            leadingIcon = {
                                Icon(
                                    if (audio.favorite) Icons.Default.Favorite else Icons.Default.AudioFile,
                                    null,
                                    Modifier.size(17.dp),
                                )
                            },
                        )
                    }
                }
            }

            if (draft.audioAssetId.isNotBlank() && audioFilePath != null) {
                AudioPreviewControls(
                    filePath = audioFilePath,
                    startMs = (draft.audioStartSeconds * 1_000).toLong(),
                    volume = draft.audioMusicVolume,
                )
                AudioSlider(tr("Música", "Music"), "${(draft.audioMusicVolume * 100).toInt()}%", draft.audioMusicVolume, 0f..1f) {
                    onDraft(draft.copy(audioMusicVolume = it))
                }
                AudioSlider(tr("Micrófono", "Microphone"), "${(draft.audioMicVolume * 100).toInt()}%", draft.audioMicVolume, 0f..1f) {
                    onDraft(draft.copy(audioMicVolume = it))
                }
                val maxStart = ((durationMs / 1_000f) - 1f).coerceAtLeast(0f)
                AudioSlider(
                    tr("Inicio de la canción", "Song start"),
                    formatAudioTime((draft.audioStartSeconds * 1_000).toLong()),
                    draft.audioStartSeconds.coerceIn(0f, maxStart.coerceAtLeast(0.01f)),
                    0f..maxStart.coerceAtLeast(0.01f),
                ) { onDraft(draft.copy(audioStartSeconds = it)) }
                AudioSlider(tr("Entrada suave", "Fade in"), "${"%.1f".format(draft.audioFadeInSeconds)}s", draft.audioFadeInSeconds, 0f..5f) {
                    onDraft(draft.copy(audioFadeInSeconds = it))
                }
                AudioSlider(tr("Salida suave", "Fade out"), "${"%.1f".format(draft.audioFadeOutSeconds)}s", draft.audioFadeOutSeconds, 0f..5f) {
                    onDraft(draft.copy(audioFadeOutSeconds = it))
                }
            } else if (draft.audioAssetId.isNotBlank()) {
                Text(
                    tr("Este audio no está guardado en el dispositivo. Impórtalo nuevamente para utilizarlo.", "This audio is not stored on this device. Import it again to use it."),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun AudioPreviewControls(filePath: String, startMs: Long, volume: Float) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val player = remember(filePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(File(filePath))))
            repeatMode = Player.REPEAT_MODE_ONE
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
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ if (player.isPlaying) player.pause() else player.play() }) {
            Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, tr("Escuchar audio", "Preview audio"))
        }
        Column(Modifier.weight(1f)) {
            Text(tr("Escuchar desde el punto seleccionado", "Preview from selected start"), style = MaterialTheme.typography.labelLarge)
            Text(formatAudioTime(position), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AudioSlider(title: String, valueLabel: String, value: Float, range: ClosedFloatingPointRange<Float>, onValue: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(valueLabel, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onValue, valueRange = range)
    }
}

@Composable
private fun rememberAudioDuration(filePath: String?): androidx.compose.runtime.State<Long> = produceState(0L, filePath) {
    value = withContext(Dispatchers.IO) {
        val file = filePath?.let(::File)?.takeIf(File::isFile) ?: return@withContext 0L
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            retriever.release()
        }
    }
}

private fun formatAudioTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0L) / 1_000L
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
