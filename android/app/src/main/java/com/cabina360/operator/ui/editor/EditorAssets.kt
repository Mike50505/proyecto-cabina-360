package com.cabina360.operator.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.cabina360.operator.Cabina360Application
import com.cabina360.operator.data.video.DesignCatalog
import com.cabina360.operator.data.video.OverlayAssetCache
import com.cabina360.operator.data.video.OverlayRenderer
import com.cabina360.operator.data.video.OverlayTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

@Composable
internal fun rememberOverlayCache(): OverlayAssetCache {
    val context = LocalContext.current
    return remember(context) { OverlayAssetCache.get(context) }
}

@Composable
internal fun rememberDesignCatalog(): DesignCatalog {
    val context = LocalContext.current
    return remember(context) { (context.applicationContext as Cabina360Application).container.designCatalog }
}

internal suspend fun <T> catalogOrNull(action: suspend () -> T): T? = try {
    action()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

/**
 * Carga en segundo plano el marco, los stickers y las fuentes del diseño. Devuelve un contador que
 * cambia al terminar, para que el lienzo se vuelva a dibujar con todo listo (sin trabar la pantalla).
 */
@Composable
internal fun rememberDesignAssets(template: OverlayTemplate, cache: OverlayAssetCache): State<Int> {
    val catalog = rememberDesignCatalog()
    val generation = remember { mutableIntStateOf(0) }
    val paths = remember(template) { OverlayRenderer.bitmapPaths(template) }
    val fonts = remember(template) { template.elements.filter { it.isText }.map { it.font }.distinct() }
    LaunchedEffect(paths, fonts) {
        val missingPaths = paths.filterNot(cache::isLoaded)
        val missingFonts = fonts.filterNot(cache::hasTypeface)
        if (missingPaths.isEmpty() && missingFonts.isEmpty()) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            catalogOrNull { catalog.ensureTemplate(template) }
            missingFonts.forEach(cache::typeface)
            missingPaths.forEach(cache::bitmap)
        }
        generation.intValue++
    }
    return generation
}

/** Diseño de solo lectura (vista de la cámara, resumen del evento). Usa el mismo dibujo que el video. */
@Composable
fun VisualTemplateOverlay(template: OverlayTemplate, modifier: Modifier = Modifier) {
    val cache = rememberOverlayCache()
    val loaded by rememberDesignAssets(template, cache)
    Canvas(modifier) {
        @Suppress("UNUSED_EXPRESSION") loaded
        drawIntoCanvas { canvas ->
            OverlayRenderer.draw(canvas.nativeCanvas, template, size.width, size.height, cache, blocking = false)
        }
    }
}

/** Miniatura de un recurso (marco o sticker) decodificada fuera del hilo principal. */
@Composable
internal fun AssetThumbnail(
    path: String,
    targetWidth: Int,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val cache = rememberOverlayCache()
    val catalog = rememberDesignCatalog()
    val bitmap by produceState<ImageBitmap?>(null, path, targetWidth) {
        catalogOrNull { catalog.ensureFile(path.substringAfterLast('/')) }
        value = withContext(Dispatchers.IO) { cache.thumbnail(path, targetWidth)?.asImageBitmap() }
    }
    bitmap?.let { Image(it, contentDescription = null, modifier = modifier, contentScale = contentScale) }
}

/** Fuente del diseño para textos de la interfaz (lista de fuentes, campo de texto). */
@Composable
internal fun rememberAssetFontFamily(font: String): FontFamily? {
    val cache = rememberOverlayCache()
    val catalog = rememberDesignCatalog()
    val family by produceState(if (cache.hasTypeface(font)) FontFamily(cache.typeface(font)) else null, font) {
        if (value == null) {
            catalogOrNull { catalog.ensureFile(font) }
            value = withContext(Dispatchers.IO) { FontFamily(cache.typeface(font)) }
        }
    }
    return family
}
