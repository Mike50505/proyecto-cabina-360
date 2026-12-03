package com.cabina360.operator.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.cabina360.operator.data.remote.StoreDto

internal fun openStoreWhatsApp(context: Context, number: String, message: String): Boolean {
    if (!Regex("[1-9][0-9]{7,14}").matches(number)) return false
    val url = Uri.Builder().scheme("https").authority("wa.me")
        .appendPath(number).appendQueryParameter("text", message).build()
    return runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url)) }.isSuccess
}

internal fun LazyListScope.paidPlans(store: StoreDto?) {
    item(key = "purchase-instructions") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Planes disponibles", "Available plans"), style = MaterialTheme.typography.headlineSmall)
            if (store == null) {
                Text(tr("El catálogo de planes no está disponible por ahora.", "The plan catalog is currently unavailable."))
            } else {
                Text(tr(
                    "Elige un plan y envía el mensaje por WhatsApp. Indica el correo de tu cuenta para recibir los datos de transferencia. El equipo activa tu plan después de confirmar el pago.",
                    "Choose a plan and send the WhatsApp message. Include your account email to receive bank transfer details. The team activates your plan after confirming payment.",
                ), style = MaterialTheme.typography.bodyMedium)
                if (store.whatsapp.isBlank()) {
                    InlineMessage(tr("El WhatsApp de ventas está por configurarse.", "The sales WhatsApp number is pending setup."), tone = BadgeTone.INFO)
                }
            }
        }
    }

    if (store == null) return
    items(store.plans, key = { "store-${it.code}" }) { plan ->
        val context = LocalContext.current
        val message = tr(
            "Hola, quiero contratar el plan ${plan.name} de bingla360. ¿Me comparten las instrucciones de pago?",
            "Hi, I would like to purchase the ${plan.name} plan for bingla360. Could you send me the payment instructions?",
        )
        var cannotOpen by remember { mutableStateOf(false) }
        CabinaCard {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(plan.name, style = MaterialTheme.typography.titleLarge)
                Text(
                    tr("${plan.price} ${plan.currency} por ${plan.billingDays} días", "${plan.price} ${plan.currency} for ${plan.billingDays} days"),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(tr(
                    "${plan.maxEventsPerMonth} eventos al mes · ${formatStorage(plan.maxStorageBytes)} · ${plan.retentionDays} días de galería",
                    "${plan.maxEventsPerMonth} events per month · ${formatStorage(plan.maxStorageBytes)} · ${plan.retentionDays} gallery days",
                ))
                plan.features.forEach { feature -> Text(feature, style = MaterialTheme.typography.bodySmall) }
                PrimaryButton(
                    tr("Solicitar por WhatsApp", "Request via WhatsApp"),
                    { cannotOpen = !openStoreWhatsApp(context, store.whatsapp, message) },
                    Modifier.fillMaxWidth(),
                    enabled = store.whatsapp.isNotBlank(),
                )
                if (cannotOpen) InlineMessage(tr("No se pudo abrir el enlace de WhatsApp.", "The WhatsApp link could not be opened."))
            }
        }
    }
}
