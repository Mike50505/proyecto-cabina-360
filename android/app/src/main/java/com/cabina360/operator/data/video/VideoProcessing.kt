@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.cabina360.operator.data.video

import android.content.Context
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

class DefaultVideoProcessor(
    private val context: Context,
    private val assetStore: BrandingAssetStore = BrandingAssetStore(context),
    private val audioAssetStore: AudioAssetStore = AudioAssetStore(context),
) {
    suspend fun process(input: File, output: File, configJson: String) {
        val plan = VideoProcessingPlan.fromJson(configJson)
        val brandingFile = plan.overlayAssetId.takeIf(String::isNotBlank)?.let(assetStore::fileFor)?.takeIf(File::isFile)
        val audioFile = plan.audioAssetId.takeIf(String::isNotBlank)?.let(audioAssetStore::fileFor)?.takeIf(File::isFile)
        val needsLocalRender = plan.mode == VideoEffectMode.SLOW_MOTION || plan.speedSegments.any { it.speed != 1f } ||
            plan.overlayText.isNotBlank() || brandingFile != null ||
            plan.sticker != "NONE" || plan.frameStyle != "NONE" ||
            plan.design.elements.isNotEmpty() || plan.design.frameAsset != "NONE" || audioFile != null
        val effect: VideoEffect = if (!needsLocalRender) {
            PassthroughVideoEffect
        } else Media3VideoEffect(context, brandingFile, audioFile)
        effect.render(input, output, plan)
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
        val overlays = mutableListOf<TextureOverlay>()
        val hasVisualTemplate = plan.design.elements.isNotEmpty() || plan.design.frameAsset != "NONE"
        if (hasVisualTemplate) overlays += DesignCanvasOverlay(context, plan.design)
        if (!hasVisualTemplate && plan.overlayText.isNotBlank()) overlays += textOverlay(plan)
        if (brandingFile != null) overlays += imageOverlay(plan, brandingFile)
        if (!hasVisualTemplate && plan.sticker != "NONE") overlays += stickerOverlay(plan)
        if (!hasVisualTemplate && plan.frameStyle != "NONE") overlays += VideoFrameOverlay(plan.frameStyle)
        val videoEffects = mutableListOf<Effect>()
        if (overlays.isNotEmpty()) videoEffects += OverlayEffect(overlays)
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
                plan.bitrate?.takeIf { it in 500_000..100_000_000 }?.let { targetBitrate ->
                    transformerBuilder.setEncoderFactory(
                        DefaultEncoderFactory.Builder(context)
                            .setRequestedVideoEncoderSettings(
                                VideoEncoderSettings.Builder().setBitrate(targetBitrate).build(),
                            )
                            .build(),
                    )
                }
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

private class DesignCanvasOverlay(
    private val context: Context,
    private val template: OverlayTemplate,
) : CanvasOverlay(true) {
    private val bitmaps = mutableMapOf<String, Bitmap?>()

    override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        template.elements.sortedBy { it.zIndex }.forEach { element ->
            val centerX = element.x * canvas.width
            val centerY = element.y * canvas.height
            canvas.save()
            canvas.rotate(element.rotation, centerX, centerY)
            if (element.type == "STICKER") {
                val bitmap = assetBitmap("design/stickers/${element.asset}")
                if (bitmap != null) {
                    val width = canvas.width * (element.fontSize / 1080f) * element.scale
                    val height = width * bitmap.height / bitmap.width.toFloat()
                    canvas.drawBitmap(
                        bitmap,
                        null,
                        RectF(centerX - width / 2f, centerY - height / 2f, centerX + width / 2f, centerY + height / 2f),
                        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
                    )
                }
            } else {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = runCatching { Color.parseColor(element.color) }.getOrDefault(Color.WHITE)
                    textSize = canvas.width * (element.fontSize / 1080f) * element.scale
                    textAlign = when (element.alignment) {
                        "LEFT" -> Paint.Align.LEFT
                        "RIGHT" -> Paint.Align.RIGHT
                        else -> Paint.Align.CENTER
                    }
                    typeface = assetTypeface(element.font)
                }
                val baseline = centerY - (paint.ascent() + paint.descent()) / 2f
                canvas.drawText(element.content, centerX, baseline, paint)
            }
            canvas.restore()
        }
        if (template.frameAsset != "NONE") {
            assetBitmap("design/frames/${template.frameAsset}")?.let { bitmap ->
                canvas.drawBitmap(
                    bitmap,
                    null,
                    RectF(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat()),
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
                )
            }
        }
    }

    private fun assetBitmap(path: String): Bitmap? = bitmaps.getOrPut(path) {
        runCatching { context.assets.open(path).use { BitmapFactory.decodeStream(it) } }.getOrNull()
    }

    private fun assetTypeface(font: String): Typeface = when (font) {
        "SERIF" -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
        "MONOSPACE" -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        "CONDENSED" -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
        "CURSIVE" -> Typeface.create("cursive", Typeface.NORMAL)
        "SANS" -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        else -> runCatching { Typeface.createFromAsset(context.assets, "design/fonts/$font") }
            .getOrDefault(Typeface.DEFAULT_BOLD)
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
