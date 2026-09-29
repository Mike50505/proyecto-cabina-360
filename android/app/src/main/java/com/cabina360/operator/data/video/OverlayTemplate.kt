package com.cabina360.operator.data.video

import android.content.Context
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private val SAFE_ASSET_NAME = Regex("^[A-Za-z0-9_.-]{1,96}$")

@Serializable
data class OverlayTemplate(
    @SerialName("aspect_ratio") val aspectRatio: String = "9:16",
    @SerialName("frame_asset") val frameAsset: String = "NONE",
    val elements: List<OverlayElement> = emptyList(),
) {
    fun validated(): OverlayTemplate {
        require(aspectRatio in setOf("9:16", "16:9", "1:1"))
        require(frameAsset == "NONE" || SAFE_ASSET_NAME.matches(frameAsset))
        require(elements.size <= 24)
        require(elements.map { it.id }.distinct().size == elements.size)
        elements.forEach { it.validated() }
        return copy(elements = elements.sortedBy { it.zIndex })
    }
}

@Serializable
data class OverlayElement(
    val id: String,
    val type: String,
    val content: String = "",
    val asset: String = "",
    val font: String = "amelina_script.ttf",
    @SerialName("font_size") val fontSize: Float = 64f,
    val color: String = "#FFFFFF",
    val alignment: String = "CENTER",
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    @SerialName("z_index") val zIndex: Int = 1,
) {
    fun validated() {
        require(ID.matches(id))
        require(type in setOf("TEXT", "STICKER"))
        require(content.length <= 120)
        require(font in LEGACY_FONTS || SAFE_ASSET_NAME.matches(font))
        require(if (type == "TEXT") fontSize in 20f..180f else fontSize in 64f..640f)
        require(COLOR.matches(color))
        require(alignment in setOf("LEFT", "CENTER", "RIGHT"))
        require(x in 0f..1f && y in 0f..1f)
        require(scale in 0.2f..4f)
        require(rotation in -180f..180f)
        require(zIndex in 0..100)
        if (type == "STICKER") require(SAFE_ASSET_NAME.matches(asset))
    }

    companion object {
        private val ID = Regex("^[A-Za-z0-9_-]{1,64}$")
        private val COLOR = Regex("^#[0-9A-Fa-f]{6}$")
        private val LEGACY_FONTS = setOf("SANS", "SERIF", "MONOSPACE", "CONDENSED", "CURSIVE")
    }
}

data class OverlayAsset(val id: String, val label: String, val path: String?, val category: String)
data class DesignAssets(
    val fonts: List<OverlayAsset>,
    val stickers: List<OverlayAsset>,
    val frames: List<OverlayAsset>,
)

object OverlayAssetRepository {
    private val stickerLabels = listOf("Corona", "Regalo", "Moño", "Globos", "Globo estrella", "Estrellas", "Pastel", "Confeti", "Guirnalda", "Globos corazón")

    fun load(context: Context): DesignAssets = DesignAssets(
        fonts = list(context, "design/fonts").map { file ->
            OverlayAsset(file, label(file), "design/fonts/$file", "Fuentes")
        },
        stickers = list(context, "design/stickers").mapIndexed { index, file ->
            OverlayAsset(file, stickerLabels.getOrElse(index) { "Sticker ${index + 1}" }, "design/stickers/$file", "Fiesta")
        },
        frames = listOf(OverlayAsset("NONE", "Sin marco", null, "General")) +
            list(context, "design/frames").map { file ->
                val category = if (file.contains("_xv_")) "XV años" else "Boda"
                val number = file.substringBeforeLast('.').takeLast(2).toIntOrNull() ?: 1
                OverlayAsset(file, "$category $number", "design/frames/$file", category)
            },
    )

    private fun list(context: Context, path: String) = context.assets.list(path)?.sorted().orEmpty()
    private fun label(file: String) = file.substringBeforeLast('.').split('_').joinToString(" ") { word ->
        word.replaceFirstChar { it.uppercase() }
    }
}
