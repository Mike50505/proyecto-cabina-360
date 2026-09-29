@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.cabina360.operator.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.filled.ToggleOn
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cabina360.operator.data.presets.EventRecordingPreset
import com.cabina360.operator.data.presets.SpeedEffectOption
import com.cabina360.operator.data.presets.SpeedSegment
import com.cabina360.operator.data.presets.resizeSegments
import com.cabina360.operator.data.presets.speedEffectOptions
import com.cabina360.operator.data.presets.updateSegmentSpeed
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val CardBackground = Color.White.copy(alpha = 0.085f)
private val CardBorder = Color.White.copy(alpha = 0.24f)
private val SecondaryText = Color.White.copy(alpha = 0.67f)
private val AccentBlue = Color(0xFF0A66E8)
private val SlowGreen = Color(0xFF35D6B4)
private val FastCoral = Color(0xFFFF6B6B)

@Composable
fun CaptureModeSelector(selected: String, onSelect: (String) -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = Color.White.copy(alpha = 0.09f), border = BorderStroke(1.dp, CardBorder)) {
        Row(Modifier.fillMaxWidth().padding(5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            CaptureModeOption("360 Booth", Icons.Default.Videocam, selected == EventRecordingPreset.CAPTURE_360, Modifier.weight(1f)) {
                onSelect(EventRecordingPreset.CAPTURE_360)
            }
            CaptureModeOption("Photo Booth", Icons.Default.PhotoCamera, selected == EventRecordingPreset.CAPTURE_PHOTO, Modifier.weight(1f), "Próximamente") {
                onSelect(EventRecordingPreset.CAPTURE_PHOTO)
            }
        }
    }
}

@Composable
private fun CaptureModeOption(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    modifier: Modifier,
    badge: String? = null,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.pressScale(),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) Color(0xFF1565D8) else Color.Transparent,
    ) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 13.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(icon, null, Modifier.size(21.dp), tint = if (selected) Color.White else SecondaryText)
                Text(label, Modifier.padding(start = 7.dp), color = if (selected) Color.White else SecondaryText, fontWeight = FontWeight.SemiBold)
            }
            badge?.let { Text(it, color = Color.White.copy(alpha = 0.45f), fontSize = 10.sp) }
        }
    }
}

@Composable
fun PresetSelector(name: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(76.dp).pressScale(),
        shape = RoundedCornerShape(21.dp),
        color = Color.White.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, CardBorder),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(Icons.Default.ExpandMore, "Abrir configuraciones", tint = Color.White)
        }
    }
}

@Composable
fun SpeedEffectCard(
    preset: EventRecordingPreset,
    onOpenSelector: () -> Unit,
    onSegments: (List<SpeedSegment>) -> Unit,
) {
    EventConfigCard(Icons.Default.AutoAwesome, "Efectos de Velocidad", preset.displaySpeed()) {
        SelectorRow(preset.displaySpeed(), onOpenSelector)
        AnimatedVisibility(
            visible = preset.speedEffect == EventRecordingPreset.SPEED_CUSTOM,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Velocidad por segmentos", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("Divide el video y ajusta la velocidad de cada parte", color = SecondaryText, style = MaterialTheme.typography.bodySmall)
                    }
                    SegmentCountButton(false, preset.speedSegments.size > 1) { onSegments(resizeSegments(preset.speedSegments, preset.speedSegments.size - 1)) }
                    Spacer(Modifier.width(7.dp))
                    SegmentCountButton(true, preset.speedSegments.size < EventRecordingPreset.MAX_SPEED_SEGMENTS) { onSegments(resizeSegments(preset.speedSegments, preset.speedSegments.size + 1)) }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(preset.speedSegments, key = { it.order }) { segment ->
                        SpeedSegmentCard(segment) { speed -> onSegments(updateSegmentSpeed(preset.speedSegments, segment.order, speed)) }
                    }
                }
            }
        }
        if (preset.speedEffect == EventRecordingPreset.SPEED_NORMAL) {
            Surface(shape = RoundedCornerShape(13.dp), color = Color.White.copy(alpha = 0.07f)) {
                Text("Video con velocidad constante", Modifier.fillMaxWidth().padding(13.dp), color = SecondaryText)
            }
        }
    }
}

@Composable
private fun SegmentCountButton(positive: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, modifier = Modifier.size(38.dp), shape = CircleShape, color = Color.White.copy(alpha = if (enabled) 0.13f else 0.04f)) {
        Box(contentAlignment = Alignment.Center) { Icon(if (positive) Icons.Default.Add else Icons.Default.Remove, null, tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f)) }
    }
}

@Composable
private fun SpeedSegmentCard(segment: SpeedSegment, onSpeed: (Float) -> Unit) {
    val color = if (segment.speed <= 1f) SlowGreen else FastCoral
    Surface(
        modifier = Modifier.width(84.dp).height(194.dp),
        shape = RoundedCornerShape(18.dp),
        color = color.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.75f)),
    ) {
        Column(Modifier.fillMaxSize().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${formatSpeed(segment.speed)}x", color = color, fontWeight = FontWeight.Bold)
            Box(Modifier.weight(1f).width(52.dp), contentAlignment = Alignment.Center) {
                Slider(
                    value = segment.speed,
                    onValueChange = { raw ->
                        val nearest = EventRecordingPreset.ALLOWED_SPEEDS.minBy { kotlin.math.abs(it - raw) }
                        onSpeed(nearest)
                    },
                    valueRange = 0.25f..2f,
                    steps = 6,
                    modifier = Modifier.width(130.dp).graphicsLayer(rotationZ = -90f),
                    colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = color, activeTrackColor = color),
                )
            }
            Text("Seg${segment.order + 1}", color = SecondaryText, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun SpeedSelectionSheet(selected: String, onDismiss: () -> Unit, onSelect: (SpeedEffectOption) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF0B1B36)) {
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, bottom = 36.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Efecto de velocidad", color = Color.White, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 8.dp)) }
            items(speedEffectOptions, key = { it.id }) { option ->
                Surface(onClick = { onSelect(option) }, shape = RoundedCornerShape(16.dp), color = if (selected == option.id) AccentBlue else Color.White.copy(alpha = 0.08f)) {
                    Text(option.label, Modifier.fillMaxWidth().padding(17.dp), color = Color.White, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
fun OverlayConfigCard(preset: EventRecordingPreset, onOpen: () -> Unit, onRemove: () -> Unit) {
    val hasOverlay = preset.overlayId != null || preset.overlayTemplate.elements.isNotEmpty() || preset.overlayTemplate.frameAsset != "NONE"
    EventConfigCard(Icons.Default.Layers, "Overlay", if (hasOverlay) "Diseño seleccionado" else "Ninguno") {
        ActionPair(
            primaryLabel = "Overlay",
            primaryIcon = Icons.Default.Image,
            onPrimary = onOpen,
            deleteEnabled = hasOverlay,
            onDelete = onRemove,
        )
    }
}

@Composable
fun MusicConfigCard(
    preset: EventRecordingPreset,
    importing: Boolean,
    onImport: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    EventConfigCard(Icons.Default.MusicNote, "Música", preset.musicName ?: "Ninguna") {
        if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
        ActionPair("Importar", Icons.Default.MusicNote, onImport, preset.musicPath != null, onRemove)
        if (preset.musicPath != null) {
            TextButton(onEdit) {
                Text("Editar fragmento ${formatMillis(preset.musicStartMs ?: 0)}–${formatMillis(preset.musicEndMs ?: 0)}", color = Color.White)
            }
        }
    }
}

@Composable
fun EventImageCard(title: String, subtitle: String, imagePath: String?, onAdd: () -> Unit, onRemove: () -> Unit) {
    EventConfigCard(Icons.Default.Image, title, subtitle) {
        imagePath?.let { ManagedImagePreview(it) }
        ActionPair("Añadir", Icons.Default.CameraAlt, onAdd, imagePath != null, onRemove)
    }
}

@Composable
private fun ManagedImagePreview(path: String) {
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path)?.asImageBitmap() }
    }
    bitmap?.let {
        Image(it, null, Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
    }
}

@Composable
fun RecordingDurationCard(duration: Int, onDuration: (Int) -> Unit) {
    EventConfigCard(Icons.Default.Timelapse, "Duración Grabación", "$duration segundos") {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            DurationButton(false, duration > EventRecordingPreset.MIN_DURATION_SECONDS) { onDuration(duration - 1) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(duration.toString(), color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Bold)
                Text("seg", color = SecondaryText)
            }
            DurationButton(true, duration < EventRecordingPreset.MAX_DURATION_SECONDS) { onDuration(duration + 1) }
        }
    }
}

@Composable
private fun DurationButton(positive: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val color = if (positive) Color(0xFF24B47E) else Color(0xFFE05260)
    Surface(onClick = onClick, enabled = enabled, modifier = Modifier.size(54.dp).pressScale(), shape = CircleShape, color = color.copy(alpha = if (enabled) 1f else 0.35f)) {
        Box(contentAlignment = Alignment.Center) { Icon(if (positive) Icons.Default.Add else Icons.Default.Remove, null, tint = Color.White, modifier = Modifier.size(28.dp)) }
    }
}

@Composable
fun AdditionalOptionsCard(
    boomerang: Boolean,
    motionSensor: Boolean,
    onBoomerang: (Boolean) -> Unit,
    onMotionSensor: (Boolean) -> Unit,
) {
    EventConfigCard(Icons.Default.ToggleOn, "Opciones Adicionales", "") {
        OptionSwitch("Boomerang", "Video normal + video invertido", boomerang, onBoomerang)
        OptionSwitch("Sensor de Movimiento", "Preparado; detector todavía no disponible", motionSensor, onMotionSensor)
    }
}

@Composable
private fun OptionSwitch(title: String, detail: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.bodyLarge)
            Text(detail, color = SecondaryText, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked, onChecked)
    }
}

@Composable
fun FinalActions(saving: Boolean, onSave: () -> Unit, onReset: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onSave, enabled = !saving, modifier = Modifier.weight(1f).height(56.dp).pressScale(), shape = RoundedCornerShape(30.dp), colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)) {
            Icon(Icons.Default.Save, null)
            Text(if (saving) "Guardando…" else "Guardar", Modifier.padding(start = 7.dp))
        }
        OutlinedButton(onReset, enabled = !saving, modifier = Modifier.weight(1f).height(56.dp).pressScale(), shape = RoundedCornerShape(30.dp), border = BorderStroke(1.dp, CardBorder), colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFF17263F), contentColor = Color.White)) {
            Icon(Icons.Default.Refresh, null)
            Text("Limpiar Datos", Modifier.padding(start = 7.dp), maxLines = 1)
        }
    }
}

@Composable
private fun EventConfigCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(23.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        border = BorderStroke(1.dp, CardBorder),
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(Modifier.size(42.dp), shape = RoundedCornerShape(14.dp), color = AccentBlue.copy(alpha = 0.24f)) {
                    Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(23.dp)) }
                }
                Column(Modifier.padding(start = 12.dp)) {
                    Text(title, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    if (subtitle.isNotBlank()) Text(subtitle, color = SecondaryText, fontSize = 16.sp)
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.16f))
            content()
        }
    }
}

@Composable
private fun SelectorRow(label: String, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth().height(58.dp).pressScale(), shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = 0.075f), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Color.White, modifier = Modifier.weight(1f))
            Icon(Icons.Default.ExpandMore, null, tint = Color.White)
        }
    }
}

@Composable
private fun ActionPair(
    primaryLabel: String,
    primaryIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onPrimary: () -> Unit,
    deleteEnabled: Boolean,
    onDelete: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onPrimary, modifier = Modifier.weight(1f).height(52.dp).pressScale(), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)) {
            Icon(primaryIcon, null, Modifier.size(19.dp))
            Text(primaryLabel, Modifier.padding(start = 7.dp))
        }
        OutlinedButton(
            onClick = onDelete,
            enabled = deleteEnabled,
            modifier = Modifier.weight(1f).height(52.dp).pressScale(),
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = 0.38f)),
            border = BorderStroke(1.dp, if (deleteEnabled) FastCoral.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.12f)),
        ) {
            Icon(Icons.Default.DeleteOutline, null, Modifier.size(19.dp))
            Text("Eliminar", Modifier.padding(start = 7.dp))
        }
    }
}

@Composable
private fun Modifier.pressScale(): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, label = "press")
    graphicsLayer(scaleX = scale, scaleY = scale).pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            pressed = true
            waitForUpOrCancellation()
            pressed = false
        }
    }
}

private fun formatSpeed(value: Float): String = if (value % 1f == 0f) "%.1f".format(value) else value.toString()
private fun formatMillis(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0L) / 1_000L
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}
