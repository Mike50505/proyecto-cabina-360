package com.cabina360.operator.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun PublicQr(url: String, modifier: Modifier = Modifier) {
    val bitmap = remember(url) { qrBitmap(url) }
    Image(bitmap.asImageBitmap(), contentDescription = "Código QR para abrir el enlace", modifier = modifier)
}

@Composable
fun PublicQrDialog(title: String, url: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var showNfcWriter by remember { mutableStateOf(false) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        androidx.compose.material3.Surface(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 2)
                Text(
                    tr("Escanea con la cámara del celular para abrir la galería.", "Scan with a phone camera to open the gallery."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                androidx.compose.foundation.layout.Box(
                    Modifier
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                        .background(androidx.compose.ui.graphics.Color.White)
                        .padding(12.dp),
                ) { PublicQr(url, Modifier.size(260.dp)) }
                PrimaryButton(
                    text = tr("Compartir enlace", "Share link"),
                    onClick = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, url)
                        }
                        context.startActivity(Intent.createChooser(intent, "Compartir evento"))
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                SecondaryButton(tr("Guardar en etiqueta NFC", "Write to NFC tag"), { showNfcWriter = true }, Modifier.fillMaxWidth())
                NavTextButton(tr("Cerrar", "Close"), onDismiss)
            }
        }
    }
    if (showNfcWriter) {
        NfcTagWriteDialog(url = url, onDismiss = { showNfcWriter = false })
    }
}

@Composable
private fun NfcTagWriteDialog(url: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val adapter = remember(context) { NfcAdapter.getDefaultAdapter(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var attempt by remember(url) { mutableIntStateOf(0) }
    val status = remember(url, attempt) { mutableStateOf("Acerca una etiqueta NFC al teléfono para guardar el enlace.") }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) attempt++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(adapter, activity, url, attempt) {
        when {
            adapter == null -> status.value = "Este teléfono no tiene NFC. Puedes usar el QR o Compartir."
            !adapter.isEnabled -> status.value = "Activa NFC en los ajustes del teléfono y vuelve a intentarlo."
            activity == null -> status.value = "No se pudo iniciar NFC en esta pantalla."
            else -> {
                val handled = AtomicBoolean(false)
                val flags = NfcAdapter.FLAG_READER_NFC_A or
                    NfcAdapter.FLAG_READER_NFC_B or
                    NfcAdapter.FLAG_READER_NFC_F or
                    NfcAdapter.FLAG_READER_NFC_V or
                    NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
                try {
                    adapter.enableReaderMode(activity, { tag ->
                        if (handled.compareAndSet(false, true)) {
                            val result = runCatching { writeUrlToTag(tag, url) }
                                .getOrElse { "No se pudo escribir la etiqueta. Prueba con una etiqueta NFC NDEF regrabable." }
                            activity.runOnUiThread { status.value = result }
                        }
                    }, flags, null)
                } catch (_: SecurityException) {
                    status.value = "No se pudo acceder a NFC en este teléfono."
                } catch (_: IllegalStateException) {
                    status.value = "NFC no está disponible en este momento."
                }
            }
        }
        onDispose {
            if (adapter != null && activity != null) {
                runCatching { adapter.disableReaderMode(activity) }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Compartir con NFC", "Share with NFC")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(status.value)
                Text(tr("Necesitas una etiqueta NFC regrabable compatible con NDEF. Al escribir, se reemplazará su contenido actual.", "You need a rewritable NDEF-compatible NFC tag. Writing replaces its current content."))
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text(tr("Listo", "Done")) }
        },
        dismissButton = {
            if (adapter?.isEnabled == false) {
                OutlinedButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
                }) { Text(tr("Ajustes NFC", "NFC settings")) }
            } else if (status.value.startsWith("No se pudo escribir") || status.value.startsWith("Etiqueta")) {
                OutlinedButton(onClick = { attempt++ }) { Text(tr("Reintentar", "Retry")) }
            }
        },
    )
}

private fun writeUrlToTag(tag: Tag, url: String): String {
    val message = NdefMessage(arrayOf(NdefRecord.createUri(Uri.parse(url))))
    val ndef = Ndef.get(tag)
    if (ndef != null) {
        ndef.connect()
        try {
            if (!ndef.isWritable) return "La etiqueta está protegida contra escritura. Usa una etiqueta regrabable."
            if (message.toByteArray().size > ndef.maxSize) return "La etiqueta no tiene espacio suficiente para este enlace."
            ndef.writeNdefMessage(message)
        } finally {
            ndef.close()
        }
    } else {
        val formatable = NdefFormatable.get(tag)
            ?: return "La etiqueta no es compatible con NDEF. Prueba con otra etiqueta NFC."
        formatable.connect()
        try {
            formatable.format(message)
        } finally {
            formatable.close()
        }
    }
    return "Enlace guardado. Al acercar un teléfono compatible, podrá abrir el evento."
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun qrBitmap(value: String, size: Int = 900): Bitmap {
    val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        for (x in 0 until size) {
            pixels[y * size + x] = if (matrix[x, y]) {
                android.graphics.Color.BLACK
            } else {
                android.graphics.Color.WHITE
            }
        }
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}
