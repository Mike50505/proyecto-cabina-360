package com.cabina360.operator.data.video

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import androidx.media3.common.C
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.cabina360.operator.data.presets.SpeedSegment
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Reversa, Boomerang y Ritmo 360 hechos en el teléfono, para poder mostrar el resultado final en
 * cuanto termina de procesarse (antes había que subir el video y esperar al servidor).
 *
 * Idea: el clip "hacia adelante" se codifica con todos sus cuadros como cuadros clave; así cada
 * cuadro se decodifica solo y la reversa se arma reordenando los cuadros comprimidos, sin volver a
 * decodificar ni guardar imágenes en memoria. Al final se une todo y se codifica normal.
 */
internal val TEMPORAL_EFFECT_MODES = setOf(VideoEffectMode.REVERSE, VideoEffectMode.BOOMERANG, VideoEffectMode.NORMAL_SLOW_REVERSE)

/** El codificador de este teléfono no respetó "solo cuadros clave": se usa el servidor como antes. */
internal class NotIntraOnlyException : IllegalStateException("El codificador no generó cuadros independientes.")

/** Velocidades del clip hacia adelante: Ritmo 360 es mitad a 1x y mitad a 0.5x. */
internal fun temporalForwardSegments(plan: VideoProcessingPlan): List<SpeedSegment> = when {
    plan.mode == VideoEffectMode.NORMAL_SLOW_REVERSE -> listOf(
        SpeedSegment(order = 0, speed = 1f, startRatio = 0f, endRatio = 0.5f),
        SpeedSegment(order = 1, speed = 0.5f, startRatio = 0.5f, endRatio = 1f),
    )
    plan.speedSegments.any { it.speed != 1f } -> plan.speedSegments
    else -> emptyList()
}

internal fun segmentSpeedProvider(segments: List<SpeedSegment>, sourceDurationMs: Long): SpeedProvider {
    val durationUs = sourceDurationMs.coerceAtLeast(1L) * 1_000L
    val ordered = segments.sortedBy(SpeedSegment::order)
    return object : SpeedProvider {
        override fun getSpeed(timeUs: Long): Float {
            val ratio = (timeUs.toDouble() / durationUs).toFloat().coerceIn(0f, 1f)
            return ordered.firstOrNull { ratio >= it.startRatio && (ratio < it.endRatio || it.endRatio == 1f) }?.speed ?: 1f
        }

        override fun getNextSpeedChangeTimeUs(timeUs: Long): Long {
            val ratio = timeUs.toDouble() / durationUs
            val next = ordered.firstOrNull { it.endRatio > ratio }?.endRatio ?: return C.TIME_UNSET
            return (next * durationUs).toLong().takeIf { it > timeUs } ?: C.TIME_UNSET
        }
    }
}

/**
 * Intermedio de solo cuadros clave. Un cuadro clave necesita varias veces los bits de uno normal,
 * así que se usa 4 veces el bitrate de entrega (25–100 Mbps) para no perder detalle antes del final.
 */
internal fun intraOnlyEncoderFactory(context: Context, targetBitrate: Int?): DefaultEncoderFactory =
    DefaultEncoderFactory.Builder(context)
        .setRequestedVideoEncoderSettings(
            VideoEncoderSettings.Builder()
                .setBitrate(((targetBitrate ?: 14_000_000).toLong() * 4).coerceIn(25_000_000L, 100_000_000L).toInt())
                .setiFrameIntervalSeconds(0f)
                .build(),
        )
        .build()

/** Exporta una composición con Media3 en el hilo principal (lo exige Transformer) y espera a que termine. */
internal suspend fun exportComposition(
    context: Context,
    composition: Composition,
    output: File,
    encoderFactory: DefaultEncoderFactory,
) = withContext(Dispatchers.Main.immediate) {
    output.delete()
    suspendCancellableCoroutine { continuation ->
        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, result: ExportResult) {
                if (continuation.isActive) continuation.resume(Unit)
            }

            override fun onError(composition: Composition, result: ExportResult, exception: ExportException) {
                if (continuation.isActive) continuation.resumeWithException(exception)
            }
        }
        // Pedir ajustes de codificación obliga a recodificar (nunca copia el intermedio tal cual).
        val transformer = Transformer.Builder(context)
            .addListener(listener)
            .setEncoderFactory(encoderFactory)
            .build()
        continuation.invokeOnCancellation { transformer.cancel() }
        transformer.start(composition, output.absolutePath)
    }
}

/**
 * Escribe [input] al revés reordenando sus cuadros comprimidos. Exige que todos sean cuadros clave
 * (si no, lanza [NotIntraOnlyException] y se usa el servidor).
 */
internal fun reverseIntraOnlyVideo(input: File, output: File) {
    val extractor = MediaExtractor()
    var muxer: MediaMuxer? = null
    try {
        extractor.setDataSource(input.absolutePath)
        val track = (0 until extractor.trackCount).firstOrNull { index ->
            extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
        } ?: error("El video intermedio no tiene imagen.")
        val format = extractor.getTrackFormat(track)
        extractor.selectTrack(track)
        val times = ArrayList<Long>()
        var maxSize = 0
        while (true) {
            val time = extractor.sampleTime
            if (time < 0) break
            if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC == 0) throw NotIntraOnlyException()
            times += time
            maxSize = maxOf(maxSize, extractor.sampleSize.toInt())
            extractor.advance()
        }
        check(times.size >= 2) { "El video es demasiado corto para invertirlo." }
        val buffer = ByteBuffer.allocateDirect(maxSize.coerceAtLeast(1))
        output.delete()
        val writer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxer = writer
        if (format.containsKey(MediaFormat.KEY_ROTATION)) writer.setOrientationHint(format.getInteger(MediaFormat.KEY_ROTATION))
        val outputTrack = writer.addTrack(format)
        writer.start()
        val info = MediaCodec.BufferInfo()
        val last = times.last()
        for (index in times.indices.reversed()) {
            extractor.seekTo(times[index], MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            check(size > 0 && extractor.sampleTime == times[index]) { "No se pudo leer un cuadro del video." }
            info.set(0, size, last - times[index], MediaCodec.BUFFER_FLAG_KEY_FRAME)
            writer.writeSampleData(outputTrack, buffer, info)
        }
        writer.stop()
    } finally {
        runCatching { muxer?.release() }
        extractor.release()
    }
}

internal fun mediaDurationMs(file: File): Long {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(file.absolutePath)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    } finally {
        retriever.release()
    }
}
