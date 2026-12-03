package com.cabina360.operator.data.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/**
 * Imágenes (marcos, stickers) y tipografías del diseño, con caché. La usan el editor, la vista de
 * la cámara y el procesado del video, así que es segura entre hilos.
 */
class OverlayAssetCache private constructor(private val context: Context) {
    private val assets = context.applicationContext.assets
    private val bitmaps = object : LruCache<String, Bitmap>(MAX_BITMAP_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val missing = HashSet<String>()
    private val typefaces = HashMap<String, Typeface>()

    /** Imagen ya cargada, sin bloquear (para dibujar en pantalla). */
    fun peekBitmap(path: String): Bitmap? = bitmaps.get(path)

    fun isLoaded(path: String): Boolean = bitmaps.get(path) != null || synchronized(missing) { path in missing }

    /** Carga la imagen si hace falta (bloquea: usar fuera del hilo principal). */
    fun bitmap(path: String): Bitmap? {
        bitmaps.get(path)?.let { return it }
        if (synchronized(missing) { path in missing }) return null
        val decoded = runCatching { openAsset(path).use { BitmapFactory.decodeStream(it) } }.getOrNull()
        if (decoded != null) bitmaps.put(path, decoded)
        else if (CatalogFiles.assetId(path.substringAfterLast('/')) == null) synchronized(missing) { missing += path }
        return decoded
    }

    fun typeface(font: String): Typeface = synchronized(typefaces) {
        if (CatalogFiles.assetId(font) != null) {
            val file = CatalogFiles.file(context, font)
            if (!file.isFile) return Typeface.DEFAULT_BOLD
            return typefaces.getOrPut(font) {
                runCatching { Typeface.createFromFile(file) }.getOrDefault(Typeface.DEFAULT_BOLD)
            }
        }
        typefaces.getOrPut(font) {
            when (font) {
                "SERIF" -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
                "MONOSPACE" -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                "CONDENSED" -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
                "CURSIVE" -> Typeface.create("cursive", Typeface.NORMAL)
                "SANS" -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                else -> runCatching { Typeface.createFromAsset(assets, "design/fonts/$font") }.getOrDefault(Typeface.DEFAULT_BOLD)
            }
        }
    }

    fun hasTypeface(font: String): Boolean = synchronized(typefaces) { font in typefaces }

    /** Miniatura reducida (para listas): se decodifica a menor tamaño y no ocupa la caché grande. */
    fun thumbnail(path: String, targetWidth: Int): Bitmap? {
        val key = "$path@$targetWidth"
        thumbnails.get(key)?.let { return it }
        val bitmap = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openAsset(path).use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
            openAsset(path).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        }.getOrNull() ?: return null
        thumbnails.put(key, bitmap)
        return bitmap
    }

    private fun openAsset(path: String): java.io.InputStream {
        val filename = path.substringAfterLast('/')
        return if (CatalogFiles.assetId(filename) != null) CatalogFiles.file(context, filename).inputStream() else assets.open(path)
    }

    private val thumbnails = object : LruCache<String, Bitmap>(MAX_THUMBNAIL_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    companion object {
        private const val MAX_BITMAP_BYTES = 64 * 1024 * 1024
        private const val MAX_THUMBNAIL_BYTES = 24 * 1024 * 1024

        @Volatile private var shared: OverlayAssetCache? = null

        fun get(context: Context): OverlayAssetCache =
            shared ?: synchronized(this) { shared ?: OverlayAssetCache(context.applicationContext).also { shared = it } }
    }
}

/** Tamaño de un elemento antes de escalarlo y rotarlo, en píxeles del lienzo. */
data class ElementBox(val width: Float, val height: Float)

/**
 * Dibuja un diseño (marco + textos + stickers) sobre un [Canvas] de Android. Es el mismo código para
 * el editor, la vista de la cámara y el video final: lo que se ve al editar es lo que sale.
 *
 * Orden: primero el marco y encima los elementos, como en cualquier editor (el texto puede ir sobre
 * las flores del marco).
 */
object OverlayRenderer {
    private const val REFERENCE_WIDTH = 1080f

    fun framePath(asset: String) = "design/frames/$asset"
    fun stickerPath(asset: String) = "design/stickers/$asset"

    /** Imágenes que necesita el diseño (para cargarlas antes de dibujar). */
    fun bitmapPaths(template: OverlayTemplate): List<String> = buildList {
        if (template.frameAsset != "NONE") add(framePath(template.frameAsset))
        template.elements.filter { !it.isText }.forEach { add(stickerPath(it.asset)) }
    }.distinct()

    /**
     * @param blocking `true` carga lo que falte (procesado de video); `false` dibuja solo lo que ya
     *   está en memoria (pantalla), para no trabar la interfaz.
     */
    fun draw(canvas: Canvas, template: OverlayTemplate, width: Float, height: Float, cache: OverlayAssetCache, blocking: Boolean) {
        drawFrame(canvas, template.frameAsset, width, height, cache, blocking)
        template.elements.sortedBy { it.zIndex }.forEach { drawElement(canvas, it, width, height, cache, blocking) }
    }

    fun drawFrame(canvas: Canvas, frameAsset: String, width: Float, height: Float, cache: OverlayAssetCache, blocking: Boolean) {
        if (frameAsset == "NONE") return
        val path = framePath(frameAsset)
        val bitmap = (if (blocking) cache.bitmap(path) else cache.peekBitmap(path)) ?: return
        canvas.drawBitmap(bitmap, null, RectF(0f, 0f, width, height), BITMAP_PAINT)
    }

    fun drawElement(canvas: Canvas, element: OverlayElement, width: Float, height: Float, cache: OverlayAssetCache, blocking: Boolean) {
        val box = elementBox(element, width, cache, blocking) ?: return
        canvas.save()
        canvas.translate(element.x * width, element.y * height)
        canvas.rotate(element.rotation)
        canvas.scale(if (element.flipX) -element.scale else element.scale, element.scale)
        val layered = element.opacity < 0.999f
        if (layered) {
            canvas.saveLayerAlpha(-box.width / 2f, -box.height / 2f, box.width / 2f, box.height / 2f, (element.opacity * 255).toInt())
        }
        if (element.isText) drawText(canvas, element, width, cache) else drawSticker(canvas, element, box, cache, blocking)
        if (layered) canvas.restore()
        canvas.restore()
    }

    /** `null` si el sticker todavía no está cargado. */
    fun elementBox(element: OverlayElement, width: Float, cache: OverlayAssetCache, blocking: Boolean = false): ElementBox? {
        val unit = width * element.fontSize / REFERENCE_WIDTH
        if (!element.isText) {
            val path = stickerPath(element.asset)
            val bitmap = (if (blocking) cache.bitmap(path) else cache.peekBitmap(path)) ?: return null
            return ElementBox(unit, unit * bitmap.height / bitmap.width.toFloat())
        }
        val layout = textLayout(element, width, cache)
        val padding = textPadding(element, unit)
        return ElementBox(layout.width + padding.first * 2f, layout.height + padding.second * 2f)
    }

    /** Las 4 esquinas del elemento ya escalado y rotado (para la selección del editor). */
    fun corners(element: OverlayElement, box: ElementBox, width: Float, height: Float): List<Pair<Float, Float>> {
        val cx = element.x * width
        val cy = element.y * height
        val hw = box.width * element.scale / 2f
        val hh = box.height * element.scale / 2f
        val angle = Math.toRadians(element.rotation.toDouble())
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        return listOf(-hw to -hh, hw to -hh, hw to hh, -hw to hh).map { (x, y) -> (cx + x * c - y * s) to (cy + x * s + y * c) }
    }

    /** ¿El punto (px del lienzo) cae dentro del elemento? [slop] agranda el área táctil. */
    fun contains(element: OverlayElement, box: ElementBox, width: Float, height: Float, px: Float, py: Float, slop: Float): Boolean {
        val dx = px - element.x * width
        val dy = py - element.y * height
        val angle = Math.toRadians(-element.rotation.toDouble())
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        val localX = dx * c - dy * s
        val localY = dx * s + dy * c
        val hw = box.width * element.scale / 2f + slop
        val hh = box.height * element.scale / 2f + slop
        return localX in -hw..hw && localY in -hh..hh
    }

    private fun drawSticker(canvas: Canvas, element: OverlayElement, box: ElementBox, cache: OverlayAssetCache, blocking: Boolean) {
        val path = stickerPath(element.asset)
        val bitmap = (if (blocking) cache.bitmap(path) else cache.peekBitmap(path)) ?: return
        canvas.drawBitmap(bitmap, null, RectF(-box.width / 2f, -box.height / 2f, box.width / 2f, box.height / 2f), BITMAP_PAINT)
    }

    private fun drawText(canvas: Canvas, element: OverlayElement, width: Float, cache: OverlayAssetCache) {
        val unit = width * element.fontSize / REFERENCE_WIDTH
        val layout = textLayout(element, width, cache)
        val (padX, padY) = textPadding(element, unit)
        val left = -layout.width / 2f
        val top = -layout.height / 2f
        if (element.backgroundColor.isNotEmpty()) {
            val radius = unit * 0.28f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = parseColor(element.backgroundColor, Color.BLACK) }
            canvas.drawRoundRect(left - padX, top - padY, -left + padX, -top + padY, radius, radius, paint)
        }
        canvas.save()
        canvas.translate(left, top)
        // El diseño cacheado se comparte entre la pantalla y el procesado: su pincel no se toca a la vez.
        synchronized(layout) { drawLayout(canvas, layout, element, unit) }
        canvas.restore()
    }

    private fun drawLayout(canvas: Canvas, layout: StaticLayout, element: OverlayElement, unit: Float) {
        val paint = layout.paint
        if (element.strokeWidth > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeMiter = 10f
            // La mitad del trazo queda debajo del relleno: se duplica para que el grosor visible sea el pedido.
            paint.strokeWidth = unit * element.strokeWidth * 2f
            paint.color = parseColor(element.strokeColor, Color.BLACK)
            applyShadow(paint, element, unit)
            layout.draw(canvas)
            paint.clearShadowLayer()
        }
        paint.style = Paint.Style.FILL
        paint.color = parseColor(element.color, Color.WHITE)
        if (element.strokeWidth <= 0f) applyShadow(paint, element, unit) else paint.clearShadowLayer()
        layout.draw(canvas)
        paint.clearShadowLayer()
    }

    private fun applyShadow(paint: Paint, element: OverlayElement, unit: Float) {
        if (element.shadow) paint.setShadowLayer(unit * 0.12f, 0f, unit * 0.06f, Color.argb(150, 0, 0, 0))
    }

    private fun textPadding(element: OverlayElement, unit: Float): Pair<Float, Float> = when {
        element.backgroundColor.isNotEmpty() -> unit * 0.36f to unit * 0.16f
        // Las fuentes manuscritas dibujan rúbricas fuera de su ancho: se deja aire para la selección.
        else -> unit * (0.18f + element.strokeWidth) to unit * (0.04f + element.strokeWidth)
    }

    private val layouts = object : LruCache<String, StaticLayout>(48) {}

    private fun textLayout(element: OverlayElement, width: Float, cache: OverlayAssetCache): StaticLayout = synchronized(layouts) {
        val text = element.content.ifEmpty { " " }
        val key = listOf(text, element.font, element.fontSize, element.letterSpacing, element.alignment, width).joinToString("|")
        layouts.get(key)?.let { return@synchronized it }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = cache.typeface(element.font)
            textSize = width * element.fontSize / REFERENCE_WIDTH
            letterSpacing = element.letterSpacing
        }
        val layoutWidth = ceil(Layout.getDesiredWidth(text, paint)).toInt().coerceAtLeast(1)
        val alignment = when (element.alignment) {
            "LEFT" -> Layout.Alignment.ALIGN_NORMAL
            "RIGHT" -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_CENTER
        }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, layoutWidth)
            .setAlignment(alignment)
            .setIncludePad(true)
            .setMaxLines(OverlayElement.MAX_TEXT_LINES)
            .build()
        layouts.put(key, layout)
        layout
    }

    private fun parseColor(value: String, fallback: Int) = runCatching { Color.parseColor(value) }.getOrDefault(fallback)

    private val BITMAP_PAINT = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
}
