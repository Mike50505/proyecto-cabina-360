package com.cabina360.operator.ui

import com.cabina360.operator.BuildConfig
import com.cabina360.operator.data.local.LocalVideo

enum class VideoDeliveryStage { REVIEW, PENDING, UPLOADING, PROCESSING, READY, EXPIRED, ERROR }

data class VideoDeliveryStatus(
    val stage: VideoDeliveryStage,
    val label: String,
    val detail: String,
)

fun LocalVideo.deliveryStatus(): VideoDeliveryStatus = when {
    processingState == "AWAITING_APPROVAL" -> VideoDeliveryStatus(
        VideoDeliveryStage.REVIEW,
        "Revisar captura",
        "Reproduce la toma y acéptala antes de procesarla.",
    )
    captureState == "FAILED" || processingState == "FAILED" || uploadState == "FAILED" ||
        status in setOf("FAILED", "CORRUPT") -> VideoDeliveryStatus(
        VideoDeliveryStage.ERROR,
        "Requiere atención",
        lastError ?: "No se pudo completar la entrega.",
    )
    processingState == "COMPLETED" && uploadState == "AWAITING_APPROVAL" -> VideoDeliveryStatus(
        VideoDeliveryStage.REVIEW,
        "Revisar resultado",
        if (BuildConfig.LOCAL_ONLY) "Acéptalo para guardarlo en el teléfono." else "Muéstralo al invitado y acéptalo para subirlo.",
    )
    status in setOf("EXPIRED", "PENDING_DELETE", "DELETED") -> VideoDeliveryStatus(
        VideoDeliveryStage.EXPIRED,
        "Expirado",
        "El enlace público ya no está disponible.",
    )
    status == "READY" && BuildConfig.LOCAL_ONLY -> VideoDeliveryStatus(
        VideoDeliveryStage.READY,
        "Guardado en el teléfono",
        "Se conserva aquí hasta que lo borres.",
    )
    status == "READY" -> VideoDeliveryStatus(
        VideoDeliveryStage.READY,
        "Listo para compartir",
        "El video ya se puede reproducir y descargar.",
    )
    uploadState == "UPLOADING" -> VideoDeliveryStatus(
        VideoDeliveryStage.UPLOADING,
        "Subiendo",
        "La carga se reanudará automáticamente si se interrumpe.",
    )
    uploadState == "VERIFYING" -> VideoDeliveryStatus(
        VideoDeliveryStage.PROCESSING,
        "Verificando entrega",
        "La transferencia terminó y el servidor está comprobando el archivo.",
    )
    uploadState == "UPLOADED" -> VideoDeliveryStatus(
        VideoDeliveryStage.PROCESSING,
        "Procesando",
        "El servidor está preparando la reproducción.",
    )
    processingState in setOf("PENDING", "PROCESSING") -> VideoDeliveryStatus(
        VideoDeliveryStage.PROCESSING,
        "Procesando en el dispositivo",
        "El original está protegido mientras se genera la versión final.",
    )
    else -> VideoDeliveryStatus(
        VideoDeliveryStage.PENDING,
        if (BuildConfig.LOCAL_ONLY) "Pendiente" else "En espera de conexión",
        if (BuildConfig.LOCAL_ONLY) "Se guardará en el teléfono en cuanto termine." else "Se sincronizará automáticamente cuando haya conexión.",
    )
}
