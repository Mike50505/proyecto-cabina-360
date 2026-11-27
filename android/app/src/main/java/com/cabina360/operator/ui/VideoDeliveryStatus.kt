package com.cabina360.operator.ui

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
        "Muéstralo al invitado y acéptalo para subirlo.",
    )
    status in setOf("EXPIRED", "PENDING_DELETE", "DELETED") -> VideoDeliveryStatus(
        VideoDeliveryStage.EXPIRED,
        "Expirado",
        "El enlace público ya no está disponible.",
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
        "Pendiente",
        "Se sincronizará automáticamente cuando haya conexión.",
    )
}
