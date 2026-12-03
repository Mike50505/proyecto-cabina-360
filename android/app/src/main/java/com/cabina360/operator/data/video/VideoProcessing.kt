@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.cabina360.operator.data.video

import android.content.Context
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CancellationException
import android.util.Log
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.audio.GainProcessor
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.CanvasOverlay
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.VideoEncoderSettings
import com.cabina360.operator.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import com.cabina360.operator.data.presets.SpeedSegment
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class VideoEffectMode { NORMAL, SLOW_MOTION, REVERSE, BOOMERANG, NORMAL_SLOW_REVERSE }

internal fun finalVideoDurationMs(
    sourceDurationMs: Long,
    mode: VideoEffectMode,
    speedFactor: Float,
): Long = when (mode) {
    VideoEffectMode.SLOW_MOTION -> (sourceDurationMs / speedFactor).toLong()
    VideoEffectMode.REVERSE,
    VideoEffectMode.BOOMERANG -> sourceDurationMs * 2L
    VideoEffectMode.NORMAL_SLOW_REVERSE -> sourceDurationMs * 3L
    VideoEffectMode.NORMAL -> sourceDurationMs
}.coerceAtLeast(1L)

@Serializable
data class VideoProcessingPlan(
    val trialWatermark: Boolean = false,
    @SerialName("effect_mode") val effectMode: String = VideoEffectMode.NORMAL.name,
    @SerialName("speed_factor") val speedFactor: Float = 1.0f,
    @SerialName("speed_effect") val speedEffect: String = "normal",
    @SerialName("speed_segments") val speedSegments: List<SpeedSegment> = emptyList(),
    @SerialName("overlay_text") val overlayText: String = "",
    @SerialName("overlay_x") val overlayX: Float = 0.0f,
    @SerialName("overlay_y") val overlayY: Float = -0.82f,
    @SerialName("overlay_scale") val overlayScale: Float = 0.55f,
    @SerialName("overlay_opacity") val overlayOpacity: Float = 0.92f,
    @SerialName("overlay_font") val overlayFont: String = "SANS",
    @SerialName("overlay_color") val overlayColor: String = "#FFFFFF",
    val sticker: String = "NONE",
    @SerialName("sticker_x") val stickerX: Float = 0.72f,
    @SerialName("sticker_y") val stickerY: Float = 0.72f,
    @SerialName("sticker_scale") val stickerScale: Float = 0.35f,
    @SerialName("frame_style") val frameStyle: String = "NONE",
    val design: OverlayTemplate = OverlayTemplate(),
    @SerialName("overlay_asset_id") val overlayAssetId: String = "",
    @SerialName("overlay_image_x") val overlayImageX: Float = 0.72f,
    @SerialName("overlay_image_y") val overlayImageY: Float = -0.72f,
    @SerialName("overlay_image_scale") val overlayImageScale: Float = 0.22f,
    @SerialName("overlay_image_opacity") val overlayImageOpacity: Float = 0.92f,
    @SerialName("audio_asset_id") val audioAssetId: String = "",
    @SerialName("audio_name") val audioName: String = "",
    @SerialName("audio_music_volume") val audioMusicVolume: Float = 0.7f,
    @SerialName("audio_mic_volume") val audioMicVolume: Float = 0.85f,
    @SerialName("audio_start_seconds") val audioStartSeconds: Float = 0f,
    @SerialName("audio_end_seconds") val audioEndSeconds: Float = 0f,
    @SerialName("audio_fade_in_seconds") val audioFadeInSeconds: Float = 0.5f,
    @SerialName("audio_fade_out_seconds") val audioFadeOutSeconds: Float = 0.8f,
    @SerialName("duration_seconds") val durationSeconds: Int = 8,
    @SerialName("cover_asset_id") val coverAssetId: String = "",
    @SerialName("final_asset_id") val finalAssetId: String = "",
    @SerialName("boomerang_enabled") val boomerangEnabled: Boolean = false,
    @SerialName("motion_sensor_enabled") val motionSensorEnabled: Boolean = false,
    val bitrate: Int? = null,
    @SerialName("bitrate_mode") val bitrateMode: String = "HIGH",
    /** El teléfono ya generó Reversa/Boomerang/Ritmo 360: el servidor no debe volver a aplicarlo. */
    @SerialName("temporal_rendered") val temporalRendered: Boolean = false,
) {
    val mode: VideoEffectMode
        get() = runCatching { VideoEffectMode.valueOf(effectMode) }
            .getOrDefault(VideoEffectMode.NORMAL)

    fun validated(): VideoProcessingPlan {
        require(speedFactor in 0.25f..2.0f) { "La velocidad debe estar entre 0.25x y 2x." }
        require(speedSegments.size <= 8) { "Solo se admiten ocho segmentos de velocidad." }
        require(speedSegments.all { it.speed in 0.25f..2f && it.startRatio in 0f..1f && it.endRatio in 0f..1f && it.startRatio < it.endRatio }) {
            "Los segmentos de velocidad no son válidos."
        }
        if (mode == VideoEffectMode.SLOW_MOTION) {
            require(speedFactor < 1.0f) { "La cámara lenta necesita una velocidad menor que 1x." }
        }
        require(overlayText.length <= 80) { "El texto superpuesto admite hasta 80 caracteres." }
        require(overlayX in -1.0f..1.0f && overlayY in -1.0f..1.0f) { "La posición del overlay no es válida." }
        require(overlayScale in 0.1f..1.0f) { "La escala del overlay no es válida." }
        require(overlayOpacity in 0.1f..1.0f) { "La opacidad del overlay no es válida." }
        require(overlayFont in setOf("SANS", "SERIF", "MONOSPACE")) { "La fuente no es válida." }
        require(Regex("^#[0-9A-Fa-f]{6}$").matches(overlayColor)) { "El color no es válido." }
        require(sticker in setOf("NONE", "HEARTS", "STARS", "CELEBRATION", "RINGS")) { "El sticker no es válido." }
        require(stickerX in -1.0f..1.0f && stickerY in -1.0f..1.0f) { "La posición del sticker no es válida." }
        require(stickerScale in 0.1f..1.0f) { "La escala del sticker no es válida." }
        require(frameStyle in setOf("NONE", "CLASSIC_WHITE", "GOLD", "NEON")) { "El marco no es válido." }
        design.validated()
        require(overlayAssetId.isBlank() || ASSET_ID.matches(overlayAssetId)) { "El identificador del logo no es válido." }
        require(overlayImageX in -1.0f..1.0f && overlayImageY in -1.0f..1.0f) { "La posición del logo no es válida." }
        require(overlayImageScale in 0.05f..1.0f) { "La escala del logo no es válida." }
        require(overlayImageOpacity in 0.1f..1.0f) { "La opacidad del logo no es válida." }
        require(audioAssetId.isBlank() || ASSET_ID.matches(audioAssetId)) { "El identificador del audio no es válido." }
        require(audioName.length <= 100) { "El nombre del audio es demasiado largo." }
        require(audioMusicVolume in 0f..1f && audioMicVolume in 0f..1f) { "El volumen debe estar entre 0% y 100%." }
        require(audioStartSeconds in 0f..3600f) { "El inicio del audio no es válido." }
        require(audioFadeInSeconds in 0f..5f && audioFadeOutSeconds in 0f..5f) { "El fundido del audio no es válido." }
        return copy(design = design.validated())
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val ASSET_ID = Regex("^[a-f0-9]{64}$")

        fun fromJson(value: String): VideoProcessingPlan =
            runCatching { json.decodeFromString<VideoProcessingPlan>(value).validated() }
                .getOrDefault(VideoProcessingPlan())
    }
}

interface VideoEffect {
    suspend fun render(input: File, output: File, plan: VideoProcessingPlan)
}

data class VideoProcessingResult(val temporalRendered: Boolean)

class DefaultVideoProcessor(
    private val context: Context,
    private val assetStore: BrandingAssetStore = BrandingAssetStore(context),
    private val audioAssetStore: AudioAssetStore = AudioAssetStore(context),
) {
    suspend fun process(input: File, output: File, configJson: String, trial: Boolean = false): VideoProcessingResult {
        val configured = VideoProcessingPlan.fromJson(configJson).copy(trialWatermark = trial)
        // El bitrate final se ajusta a lo que la cámara grabó de verdad (resolución y fps reales).
        val plan = withContext(Dispatchers.IO) {
            VideoQuality.deliveryBitrateFor(input, QualityPreset.fromId(configured.bitrateMode))
        }?.let { configured.copy(bitrate = it) } ?: configured
        val brandingFile = plan.overlayAssetId.takeIf(String::isNotBlank)?.let(assetStore::fileFor)?.takeIf(File::isFile)
        val audioFile = plan.audioAssetId.takeIf(String::isNotBlank)?.let(audioAssetStore::fileFor)?.takeIf(File::isFile)
        if (plan.mode in TEMPORAL_EFFECT_MODES) {
            try {
                Media3VideoEffect(context, brandingFile, audioFile).renderTemporal(input, output, plan)
                return VideoProcessingResult(temporalRendered = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // Algunos codificadores no respetan "solo cuadros clave": el servidor termina el efecto, como antes.
                Log.w("CabinaVideo", "No se pudo generar el efecto en el teléfono; lo terminará el servidor.", error)
                output.delete()
            }
        }
        val needsLocalRender = plan.mode == VideoEffectMode.SLOW_MOTION || plan.speedSegments.any { it.speed != 1f } ||
            plan.overlayText.isNotBlank() || brandingFile != null ||
            plan.sticker != "NONE" || plan.frameStyle != "NONE" ||
            plan.design.elements.isNotEmpty() || plan.design.frameAsset != "NONE" || audioFile != null || plan.trialWatermark
        val effect: VideoEffect = if (!needsLocalRender) {
            PassthroughVideoEffect
        } else Media3VideoEffect(context, brandingFile, audioFile)
        effect.render(input, output, plan)
        return VideoProcessingResult(temporalRendered = false)
    }
}

private object PassthroughVideoEffect : VideoEffect {
    override suspend fun render(input: File, output: File, plan: VideoProcessingPlan) =
        withContext(Dispatchers.IO) {
            FileInputStream(input).use { source ->
                FileOutputStream(output).use { destination ->
                    source.copyTo(destination)
                    destination.fd.sync()
                }
            }
        }
}

private class Media3VideoEffect(
    private val context: Context,
    private val brandingFile: File?,
    private val audioFile: File?,
) : VideoEffect {
    override suspend fun render(input: File, output: File, plan: VideoProcessingPlan) {
        val sourceDurationMs = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(input.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.coerceAtLeast(1L)
                    ?: plan.durationSeconds * 1_000L
            } finally {
                retriever.release()
            }
        }
        val builder = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(input)))
        if (plan.speedSegments.isNotEmpty()) {
            val durationUs = sourceDurationMs * 1_000L
            val segments = plan.speedSegments.sortedBy(SpeedSegment::order)
            val speedProvider = object : SpeedProvider {
                override fun getSpeed(timeUs: Long): Float {
                    val ratio = (timeUs.toDouble() / durationUs.coerceAtLeast(1L)).toFloat().coerceIn(0f, 1f)
                    return segments.firstOrNull { ratio >= it.startRatio && (ratio < it.endRatio || it.endRatio == 1f) }?.speed ?: 1f
                }
                override fun getNextSpeedChangeTimeUs(timeUs: Long): Long {
                    val ratio = timeUs.toDouble() / durationUs.coerceAtLeast(1L)
                    val next = segments.firstOrNull { it.endRatio > ratio }?.endRatio ?: return C.TIME_UNSET
                    return (next * durationUs).toLong().takeIf { it > timeUs } ?: C.TIME_UNSET
                }
            }
            builder.setSpeed(speedProvider)
        } else if (plan.mode == VideoEffectMode.SLOW_MOTION) {
            val speedProvider = object : SpeedProvider {
                override fun getSpeed(timeUs: Long): Float = plan.speedFactor
                override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
            }
            builder.setSpeed(speedProvider)
        }
        val videoEffects = videoEffects(plan)
        val videoAudioEffects = mutableListOf<AudioProcessor>()
        if (plan.audioMicVolume < 1f) videoAudioEffects += GainProcessor(ConstantGainProvider(plan.audioMicVolume))
        if (videoEffects.isNotEmpty() || videoAudioEffects.isNotEmpty()) builder.setEffects(Effects(videoAudioEffects, videoEffects))
        val edited = builder.build()

        withContext(Dispatchers.Main.immediate) {
            suspendCancellableCoroutine { continuation ->
                lateinit var transformer: Transformer
                val listener = object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, result: ExportResult) {
                        if (continuation.isActive) continuation.resume(Unit)
                    }

                    override fun onError(
                        composition: Composition,
                        result: ExportResult,
                        exception: ExportException,
                    ) {
                        if (continuation.isActive) continuation.resumeWithException(exception)
                    }
                }
                val transformerBuilder = Transformer.Builder(context).addListener(listener)
                // Perfil High + bitrate de entrega del nivel de calidad del evento.
                transformerBuilder.setEncoderFactory(deliveryEncoderFactory(context, plan.bitrate))
                transformer = transformerBuilder.build()
                continuation.invokeOnCancellation { transformer.cancel() }
                if (audioFile == null) {
                    transformer.start(edited, output.absolutePath)
                } else {
                    val videoSequence = EditedMediaItemSequence.Builder(edited).build()
                    val speedAdjustedDurationMs = if (plan.speedSegments.isEmpty()) sourceDurationMs else
                        plan.speedSegments.sumOf { sourceDurationMs * (it.endRatio - it.startRatio).toDouble() / it.speed }.toLong()
                    val renderedVideoDurationMs = finalVideoDurationMs(speedAdjustedDurationMs, plan.mode, plan.speedFactor)
                    val audioStartMs = (plan.audioStartSeconds * 1_000L).toLong()
                    val selectedAudioEndMs = (plan.audioEndSeconds * 1_000L).toLong().takeIf { it > audioStartMs }
                    val audioEndMs = minOf(audioStartMs + renderedVideoDurationMs, selectedAudioEndMs ?: Long.MAX_VALUE)
                    val audioDurationSeconds = renderedVideoDurationMs / 1_000f
                    val audioMediaItem = MediaItem.Builder()
                        .setUri(Uri.fromFile(audioFile))
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(audioStartMs)
                                .setEndPositionMs(audioEndMs)
                                .build(),
                        )
                        .build()
                    val audioItem = EditedMediaItem.Builder(audioMediaItem)
                        .setRemoveVideo(true)
                        .setEffects(
                            Effects(
                                listOf(
                                    GainProcessor(
                                        AudioEnvelopeGainProvider(
                                            volume = plan.audioMusicVolume,
                                            durationSeconds = audioDurationSeconds,
                                            fadeInSeconds = plan.audioFadeInSeconds,
                                            fadeOutSeconds = plan.audioFadeOutSeconds,
                                        ),
                                    ),
                                ),
                                emptyList(),
                            ),
                        )
                        .build()
                    // Temporal modes are completed by the server, so their upload
                    // carries enough continuous music for the expanded result
                    // (2x for reverse/boomerang and 3x for normal-slow-reverse).
                    // Normal captures remain clipped to the recorded image length.
                    val audioSequence = EditedMediaItemSequence.Builder(audioItem).setIsLooping(false).build()
                    transformer.start(Composition.Builder(listOf(videoSequence, audioSequence)).build(), output.absolutePath)
                }
            }
        }
    }

    private fun videoEffects(plan: VideoProcessingPlan): List<Effect> {
        val overlays = mutableListOf<TextureOverlay>()
        val hasVisualTemplate = plan.design.elements.isNotEmpty() || plan.design.frameAsset != "NONE"
        if (hasVisualTemplate) overlays += DesignCanvasOverlay(context, plan.design)
        if (!hasVisualTemplate && plan.overlayText.isNotBlank()) overlays += textOverlay(plan)
        if (brandingFile != null) overlays += imageOverlay(plan, brandingFile)
        if (!hasVisualTemplate && plan.sticker != "NONE") overlays += stickerOverlay(plan)
        if (!hasVisualTemplate && plan.frameStyle != "NONE") overlays += VideoFrameOverlay(plan.frameStyle)
        if (plan.trialWatermark) overlays += TrialWatermarkOverlay(context)
        return if (overlays.isEmpty()) emptyList() else listOf(OverlayEffect(overlays))
    }

    /** Música recortada a la duración del video final, con volumen y fundidos. */
    private fun musicSequence(plan: VideoProcessingPlan, audio: File, renderedVideoDurationMs: Long): EditedMediaItemSequence {
        val audioStartMs = (plan.audioStartSeconds * 1_000L).toLong()
        val selectedAudioEndMs = (plan.audioEndSeconds * 1_000L).toLong().takeIf { it > audioStartMs }
        val audioEndMs = minOf(audioStartMs + renderedVideoDurationMs, selectedAudioEndMs ?: Long.MAX_VALUE)
        val audioMediaItem = MediaItem.Builder()
            .setUri(Uri.fromFile(audio))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(audioStartMs)
                    .setEndPositionMs(audioEndMs)
                    .build(),
            )
            .build()
        val audioItem = EditedMediaItem.Builder(audioMediaItem)
            .setRemoveVideo(true)
            .setEffects(
                Effects(
                    listOf(
                        GainProcessor(
                            AudioEnvelopeGainProvider(
                                volume = plan.audioMusicVolume,
                                durationSeconds = renderedVideoDurationMs / 1_000f,
                                fadeInSeconds = plan.audioFadeInSeconds,
                                fadeOutSeconds = plan.audioFadeOutSeconds,
                            ),
                        ),
                    ),
                    emptyList(),
                ),
            )
            .build()
        return EditedMediaItemSequence.Builder(audioItem).setIsLooping(false).build()
    }

    /**
     * Reversa, Boomerang o Ritmo 360 completos en el teléfono:
     * 1) clip hacia adelante (diseño, logo y velocidad) con solo cuadros clave y sin sonido;
     * 2) el mismo clip al revés, reordenando cuadros; 3) unión + música y codificación final.
     * El micrófono no se incluye (el movimiento al revés no tiene un sonido que tenga sentido).
     */
    suspend fun renderTemporal(input: File, output: File, plan: VideoProcessingPlan) {
        val sourceDurationMs = withContext(Dispatchers.IO) { mediaDurationMs(input) }.takeIf { it > 0 } ?: (plan.durationSeconds * 1_000L)
        val work = File(output.parentFile, "${output.nameWithoutExtension}.temporal")
        withContext(Dispatchers.IO) {
            work.deleteRecursively()
            work.mkdirs()
        }
        val forward = File(work, "forward.mp4")
        val backward = File(work, "backward.mp4")
        try {
            val segments = temporalForwardSegments(plan)
            val forwardItem = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(input)))
                .setRemoveAudio(true)
                .apply { if (segments.isNotEmpty()) setSpeed(segmentSpeedProvider(segments, sourceDurationMs)) }
                .apply { videoEffects(plan).takeIf { it.isNotEmpty() }?.let { setEffects(Effects(emptyList(), it)) } }
                .build()
            exportComposition(
                context,
                Composition.Builder(EditedMediaItemSequence.Builder(forwardItem).build()).build(),
                forward,
                intraOnlyEncoderFactory(context, plan.bitrate),
            )
            withContext(Dispatchers.IO) { reverseIntraOnlyVideo(forward, backward) }
            val clips = if (plan.mode == VideoEffectMode.REVERSE) listOf(backward) else listOf(forward, backward)
            val renderedDurationMs = withContext(Dispatchers.IO) { clips.sumOf(::mediaDurationMs) }
            val sequences = mutableListOf(
                EditedMediaItemSequence.Builder(clips.map { EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(it))).build() }).build(),
            )
            audioFile?.let { sequences += musicSequence(plan, it, renderedDurationMs) }
            exportComposition(context, Composition.Builder(sequences).build(), output, deliveryEncoderFactory(context, plan.bitrate))
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { work.deleteRecursively() }
        }
    }

    private fun textOverlay(plan: VideoProcessingPlan): TextOverlay {
        val text = SpannableString(plan.overlayText.trim()).apply {
            setSpan(ForegroundColorSpan(Color.parseColor(plan.overlayColor)), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val family = when (plan.overlayFont) {
                "SERIF" -> "serif"
                "MONOSPACE" -> "monospace"
                else -> "sans-serif"
            }
            setSpan(TypefaceSpan(family), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val settings = StaticOverlaySettings.Builder()
            .setBackgroundFrameAnchor(plan.overlayX, plan.overlayY)
            .setOverlayFrameAnchor(0f, -1f)
            .setScale(plan.overlayScale, plan.overlayScale)
            .setAlphaScale(plan.overlayOpacity)
            .build()
        return TextOverlay.createStaticTextOverlay(text, settings)
    }

    private fun imageOverlay(plan: VideoProcessingPlan, file: File): BitmapOverlay {
        val settings = StaticOverlaySettings.Builder()
            .setBackgroundFrameAnchor(plan.overlayImageX, plan.overlayImageY)
            .setOverlayFrameAnchor(1f, -1f)
            .setScale(plan.overlayImageScale, plan.overlayImageScale)
            .setAlphaScale(plan.overlayImageOpacity)
            .build()
        return BitmapOverlay.createStaticBitmapOverlay(context, Uri.fromFile(file), settings)
    }

    private fun stickerOverlay(plan: VideoProcessingPlan): TextOverlay {
        val symbol = when (plan.sticker) {
            "HEARTS" -> "♥ ♥"
            "STARS" -> "★ ★"
            "CELEBRATION" -> "✦  ✦"
            "RINGS" -> "○ ◌"
            else -> ""
        }
        val text = SpannableString(symbol).apply {
            setSpan(ForegroundColorSpan(Color.WHITE), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val settings = StaticOverlaySettings.Builder()
            .setBackgroundFrameAnchor(plan.stickerX, plan.stickerY)
            .setOverlayFrameAnchor(0f, 0f)
            .setScale(plan.stickerScale, plan.stickerScale)
            .build()
        return TextOverlay.createStaticTextOverlay(text, settings)
    }
}

private class ConstantGainProvider(private val gain: Float) : GainProcessor.GainProvider {
    override fun getGainFactorAtSamplePosition(samplePosition: Long, sampleRate: Int): Float = gain
    override fun isUnityUntil(samplePosition: Long, sampleRate: Int): Long =
        if (gain == 1f) C.TIME_UNSET else samplePosition
}

private class AudioEnvelopeGainProvider(
    private val volume: Float,
    private val durationSeconds: Float,
    private val fadeInSeconds: Float,
    private val fadeOutSeconds: Float,
) : GainProcessor.GainProvider {
    override fun getGainFactorAtSamplePosition(samplePosition: Long, sampleRate: Int): Float {
        val seconds = samplePosition.toFloat() / sampleRate.coerceAtLeast(1)
        val fadeIn = if (fadeInSeconds > 0f) (seconds / fadeInSeconds).coerceIn(0f, 1f) else 1f
        val remaining = (durationSeconds - seconds).coerceAtLeast(0f)
        val fadeOut = if (fadeOutSeconds > 0f) (remaining / fadeOutSeconds).coerceIn(0f, 1f) else 1f
        return volume * minOf(fadeIn, fadeOut)
    }

    override fun isUnityUntil(samplePosition: Long, sampleRate: Int): Long = samplePosition
}

/**
 * Diseño del evento sobre el video. Se dibuja una sola vez por tamaño de video: si el lienzo no
 * cambia, Media3 reutiliza la misma textura en todos los cuadros (antes se redibujaba y se volvía a
 * subir a la GPU en cada cuadro).
 */
private class DesignCanvasOverlay(
    private val context: Context,
    private val template: OverlayTemplate,
) : CanvasOverlay(true) {
    private var drawnOn: Canvas? = null

    override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
        if (drawnOn === canvas) return
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        OverlayRenderer.draw(
            canvas,
            template,
            canvas.width.toFloat(),
            canvas.height.toFloat(),
            OverlayAssetCache.get(context),
            blocking = true,
        )
        drawnOn = canvas
    }
}

private class TrialWatermarkOverlay(context: Context) : CanvasOverlay(true) {
    private val image = requireNotNull(BitmapFactory.decodeResource(context.resources, R.drawable.trial_watermark))
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var drawnOn: Canvas? = null

    override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
        if (drawnOn === canvas) return
        val width = canvas.width * 0.8f
        val height = width * image.height / image.width
        val left = (canvas.width - width) / 2f
        val top = (canvas.height - height) / 2f
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        canvas.drawBitmap(image, null, RectF(left, top, left + width, top + height), paint)
        drawnOn = canvas
    }
}

private class VideoFrameOverlay(private val style: String) : CanvasOverlay(true) {
    override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val shortest = minOf(canvas.width, canvas.height).toFloat()
        val inset = shortest * 0.035f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = shortest * 0.018f
            color = when (this@VideoFrameOverlay.style) {
                "GOLD" -> Color.rgb(220, 178, 75)
                "NEON" -> Color.rgb(185, 95, 255)
                else -> Color.WHITE
            }
        }
        if (style == "NEON") {
            paint.setShadowLayer(shortest * 0.025f, 0f, 0f, paint.color)
        }
        canvas.drawRoundRect(
            inset,
            inset,
            canvas.width - inset,
            canvas.height - inset,
            shortest * 0.035f,
            shortest * 0.035f,
            paint,
        )
    }
}
