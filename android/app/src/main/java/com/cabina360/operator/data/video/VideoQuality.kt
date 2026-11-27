package com.cabina360.operator.data.video

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import android.media.MediaCodecInfo
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EncoderUtil
import androidx.media3.transformer.VideoEncoderSettings

/** Nivel de calidad del evento (se guarda en `bitrate_mode`). */
enum class QualityPreset(val id: String, internal val factor: Float) {
    BALANCED("MEDIUM", 1f),
    HIGH("HIGH", 1.4f),
    MAXIMUM("MAXIMUM", 2f);

    companion object {
        fun fromId(id: String?): QualityPreset = entries.firstOrNull { it.id == id } ?: HIGH
    }
}

/**
 * Bitrates de grabación y de entrega según resolución, cuadros por segundo y nivel de calidad.
 *
 * - **Entrega** (lo que se sube y descargan los invitados): H.264 perfil High; 1080p a 30 fps en
 *   calidad Alta = 14 Mbps, a 60 fps = 21 Mbps.
 * - **Grabación** (original que se queda en el teléfono): 50 % más, para que al aplicar diseño,
 *   música y efectos la recodificación no pierda detalle.
 */
object VideoQuality {
    val FRAME_RATES = listOf(30, 60)
    private const val MAX_BITRATE = 100_000_000

    private fun baseMbps(resolution: String): Float = when (resolution) {
        "720p" -> 5f
        "4K" -> 30f
        else -> 10f
    }

    private fun fpsFactor(frameRate: Int): Float = if (frameRate >= 60) 1.5f else 1f

    fun deliveryBitrate(resolution: String, frameRate: Int, preset: QualityPreset): Int =
        (baseMbps(resolution) * fpsFactor(frameRate) * preset.factor * 1_000_000).toInt().coerceIn(2_000_000, MAX_BITRATE)

    fun captureBitrate(resolution: String, frameRate: Int, preset: QualityPreset): Int =
        (deliveryBitrate(resolution, frameRate, preset) * 1.5f).toInt().coerceAtMost(MAX_BITRATE)

    /** Resolución (etiqueta) según el lado mayor del video. */
    fun resolutionFor(width: Int, height: Int): String = when (maxOf(width, height)) {
        in 3000..Int.MAX_VALUE -> "4K"
        in 1700..2999 -> "1080p"
        else -> "720p"
    }

    /**
     * Bitrate de entrega según lo que el teléfono grabó de verdad (si no admitió 4K o 60 fps, el video
     * final no debe pesar como si los tuviera). `null` si no se pudo leer el archivo.
     */
    fun deliveryBitrateFor(source: File, preset: QualityPreset): Int? = runCatching {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(source.absolutePath)
            val format = (0 until extractor.trackCount).map(extractor::getTrackFormat)
                .first { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
            val width = format.getInteger(MediaFormat.KEY_WIDTH)
            val height = format.getInteger(MediaFormat.KEY_HEIGHT)
            val fps = if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                runCatching { format.getInteger(MediaFormat.KEY_FRAME_RATE) }.getOrElse { format.getFloat(MediaFormat.KEY_FRAME_RATE).toInt() }
            } else {
                30
            }
            deliveryBitrate(resolutionFor(width, height), if (fps >= 50) 60 else 30, preset)
        } finally {
            extractor.release()
        }
    }.getOrNull()

    /** Megabytes aproximados que ocupa cada segundo del video entregado. */
    fun megabytesPerSecond(bitrate: Int): Float = bitrate / 8f / 1_000_000f
}

private const val DEFAULT_DELIVERY_BITRATE = 14_000_000
private const val AUDIO_BITRATE = 192_000

/**
 * Codificador del video final: perfil H.264 High (mejor calidad por bit que Baseline/Main, que eligen
 * algunos teléfonos por defecto) y bitrate variable cuando el codificador lo admite. Si el teléfono no
 * los soporta se usan sus valores por defecto, nunca falla por esto.
 */
internal fun deliveryEncoderFactory(context: Context, targetBitrate: Int?): DefaultEncoderFactory {
    val bitrate = targetBitrate?.takeIf { it in 500_000..100_000_000 } ?: DEFAULT_DELIVERY_BITRATE
    val settings = VideoEncoderSettings.Builder().setBitrate(bitrate)
    runCatching {
        val encoder = EncoderUtil.getSupportedEncoders(MimeTypes.VIDEO_H264).firstOrNull()
        if (encoder != null) {
            val high = MediaCodecInfo.CodecProfileLevel.AVCProfileHigh
            if (high in EncoderUtil.findSupportedEncodingProfiles(encoder, MimeTypes.VIDEO_H264)) {
                val level = EncoderUtil.findHighestSupportedEncodingLevel(encoder, MimeTypes.VIDEO_H264, high)
                if (level != EncoderUtil.LEVEL_UNSET) settings.setEncodingProfileLevel(high, level)
            }
            val vbr = MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
            if (EncoderUtil.isBitrateModeSupported(encoder, MimeTypes.VIDEO_H264, vbr)) settings.setBitrateMode(vbr)
        }
    }
    return DefaultEncoderFactory.Builder(context)
        .setRequestedVideoEncoderSettings(settings.build())
        .setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(AUDIO_BITRATE).build())
        .build()
}
