package com.cabina360.operator.data.video

import android.content.Context
import com.cabina360.operator.data.remote.CatalogAssetDto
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
        require(elements.size <= MAX_ELEMENTS)
        require(elements.map { it.id }.distinct().size == elements.size)
        elements.forEach { it.validated() }
        return copy(elements = elements.sortedBy { it.zIndex })
    }

    val isEmpty: Boolean get() = frameAsset == "NONE" && elements.isEmpty()

    companion object { const val MAX_ELEMENTS = 24 }
}

/**
 * Texto o sticker encima del video. Las coordenadas son relativas (0–1) y los tamaños están en
 * píxeles de un video de 1080 de ancho, así se ve igual en el editor, en la cámara y en el video.
 *
 * Los campos de estilo (contorno, sombra, fondo, espaciado, opacidad y volteo) son opcionales:
 * los diseños guardados antes de que existieran se ven exactamente como antes.
 */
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
    val opacity: Float = 1f,
    @SerialName("flip_x") val flipX: Boolean = false,
    /** Grosor del contorno como fracción del tamaño de letra (0 = sin contorno). */
    @SerialName("stroke_width") val strokeWidth: Float = 0f,
    @SerialName("stroke_color") val strokeColor: String = "#000000",
    val shadow: Boolean = false,
    /** Color de la etiqueta detrás del texto ("" = sin fondo). */
    @SerialName("background_color") val backgroundColor: String = "",
    /** Espacio entre letras en "em" (0 = el de la fuente). */
    @SerialName("letter_spacing") val letterSpacing: Float = 0f,
) {
    val isText: Boolean get() = type == "TEXT"

    fun validated() {
        require(ID.matches(id))
        require(type in setOf("TEXT", "STICKER"))
        require(content.length <= MAX_TEXT_LENGTH)
        require(content.count { it == '\n' } < MAX_TEXT_LINES)
        require(font in LEGACY_FONTS || SAFE_ASSET_NAME.matches(font))
        require(if (type == "TEXT") fontSize in 20f..180f else fontSize in 64f..640f)
        require(COLOR.matches(color))
        require(alignment in setOf("LEFT", "CENTER", "RIGHT"))
        require(x in 0f..1f && y in 0f..1f)
        require(scale in MIN_SCALE..MAX_SCALE)
        require(rotation in -180f..180f)
        require(zIndex in 0..100)
        require(opacity in MIN_OPACITY..1f)
        require(strokeWidth in 0f..MAX_STROKE)
        require(COLOR.matches(strokeColor))
        require(backgroundColor.isEmpty() || COLOR.matches(backgroundColor))
        require(letterSpacing in MIN_LETTER_SPACING..MAX_LETTER_SPACING)
        if (type == "STICKER") require(SAFE_ASSET_NAME.matches(asset))
    }

    companion object {
        const val MAX_TEXT_LENGTH = 120
        const val MAX_TEXT_LINES = 3
        const val MIN_SCALE = 0.2f
        const val MAX_SCALE = 4f
        const val MIN_OPACITY = 0.1f
        const val MAX_STROKE = 0.2f
        const val MIN_LETTER_SPACING = -0.1f
        const val MAX_LETTER_SPACING = 0.5f
        private val ID = Regex("^[A-Za-z0-9_-]{1,64}$")
        private val COLOR = Regex("^#[0-9A-Fa-f]{6}$")
        private val LEGACY_FONTS = setOf("SANS", "SERIF", "MONOSPACE", "CONDENSED", "CURSIVE")
    }
}

data class OverlayAsset(val id: String, val label: String, val path: String?, val category: String)

data class FrameItem(val file: String, val label: String) {
    val path: String get() = "design/frames/$file"
    val thumbnailPath: String get() = "design/frame_thumbs/$file"
}

data class FrameCategory(
    val id: String,
    val label: String,
    /** Códigos de tipo de evento (servidor) para los que esta categoría se abre primero. */
    val eventTypes: Set<String>,
    val frames: List<FrameItem>,
)

/**
 * Marcos incluidos, agrupados como venían en los zip de la carpeta `Marcos` (un zip por categoría). Todos son
 * PNG 9:16 con transparencia convertidos a WebP sin pérdida; las miniaturas están en
 * `design/frame_thumbs/` para que la galería no tenga que decodificar los marcos completos.
 *
 * El id guardado en el evento es el nombre del archivo, así que no se debe renombrar ninguno.
 */
object FrameCatalog {
    val categories: List<FrameCategory> = listOf(
        FrameCategory(
            "bodas", "Bodas", setOf("wedding"),
            frames(
                "boda_01_arco_salvia" to "Arco salvia",
                "boda_02_rosas_rosa_anillos" to "Rosas y anillos",
                "boda_03_marco_fino_champana" to "Marco champaña",
                "boda_04_guirnaldas_vino" to "Guirnaldas vino",
                "boda_05_esquinas_plateadas_azul" to "Esquinas plateadas",
                "boda_06_durazno_si_acepto" to "Sí, acepto",
                "boda_07_arco_plateado_lila" to "Arco lila",
                "boda_08_corazones_mr_mrs" to "Mr & Mrs",
                "boda_09_rosas_rojas" to "Rosas rojas",
                "boda_10_champana_anillos" to "Anillos champaña",
                "frame_boda_01" to "Acuarela y anillos",
                "frame_boda_02" to "Arco dorado",
                "frame_boda_03" to "Follaje",
                "frame_boda_04" to "Nuestra boda",
                "frame_boda_05" to "Eucalipto",
                "frame_boda_06" to "Novios",
                "frame_boda_07" to "Arco y rosas",
            ),
        ),
        FrameCategory(
            "xv", "XV años", setOf("quinceanera"),
            frames(
                "xv_01_rosa" to "Rosa",
                "xv_02_lila" to "Lila",
                "xv_03_rojo" to "Rojo",
                "xv_04_azul" to "Azul",
                "xv_05_fucsia" to "Fucsia",
                "xv_06_turquesa" to "Turquesa",
                "xv_07_champana" to "Champaña",
                "xv_08_vino" to "Vino",
                "xv_09_durazno" to "Durazno",
                "xv_10_salvia" to "Salvia",
                "frame_xv_01" to "Rosas",
                "frame_xv_02" to "Rosas rojas y corona",
            ),
        ),
        FrameCategory(
            "graduaciones", "Graduaciones", setOf("graduation"),
            frames(
                "grad_01_birretes_confeti" to "Birretes",
                "grad_02_esquinas_diploma" to "Diploma",
                "grad_03_laurel_lo_logre" to "¡Lo logré!",
                "grad_04_banderines" to "Banderines",
                "grad_05_arco_estrellas" to "Arco de estrellas",
                "grad_06_confeti_graduado" to "Graduado",
                "grad_07_laurel_graduada" to "Graduada",
                "grad_08_nuevo_comienzo" to "Nuevo comienzo",
                "grad_09_globos" to "Globos",
                "grad_10_estrellas_diploma" to "Estrellas",
            ),
        ),
        FrameCategory(
            "infantiles", "Infantiles", setOf("birthday"),
            frames(
                "infantil_01_globos_confeti" to "Globos y confeti",
                "infantil_02_pastel_regalos" to "Pastel y regalos",
                "infantil_03_arcoiris_nubes" to "Arcoíris",
                "infantil_04_espacio_cohete" to "Espacio",
                "infantil_05_dinosaurios" to "Dinosaurios",
                "infantil_06_pastel_rosa" to "Pastel rosa",
                "infantil_07_confeti_borde" to "Confeti",
                "infantil_08_banderines_azul" to "Banderines",
                "infantil_09_regalos_nina" to "Regalos",
                "infantil_10_globos_arcoiris" to "Globos arcoíris",
            ),
        ),
        FrameCategory(
            "navidad", "Navideños", emptySet(),
            frames(
                "navidad_01_ramas_esferas" to "Ramas y esferas",
                "navidad_02_nochebuenas" to "Nochebuenas",
                "navidad_03_series_luces" to "Series de luces",
                "navidad_04_copos_nieve" to "Copos de nieve",
                "navidad_05_acebo_marco" to "Acebo",
                "navidad_06_esferas_colgantes" to "Esferas",
                "navidad_07_guirnalda_regalos" to "Guirnalda",
                "navidad_08_bastones_acebo" to "Bastones",
                "navidad_09_arco_nochebuena" to "Arco nochebuena",
                "navidad_10_copos_plateados" to "Copos plateados",
            ),
        ),
        FrameCategory(
            "mexicanas", "Mexicanas", setOf("party"),
            frames(
                "mexicana_01_papel_picado_viva_mexico" to "¡Viva México!",
                "mexicana_02_tricolor_sombrero" to "Tricolor",
                "mexicana_03_dia_muertos_cempasuchil" to "Día de Muertos",
                "mexicana_04_calaveritas" to "Calaveritas",
                "mexicana_05_posada_pinatas" to "Piñatas",
                "mexicana_06_talavera" to "Talavera",
                "mexicana_07_maracas_sombrero" to "Maracas",
                "mexicana_08_arco_cempasuchil" to "Cempasúchil",
                "mexicana_09_noche_mexicana" to "Noche mexicana",
                "mexicana_10_posada_navidena" to "Posada navideña",
            ),
        ),
    )

    val allFrames: List<FrameItem> get() = categories.flatMap { it.frames }

    fun find(file: String): FrameItem? = allFrames.firstOrNull { it.file == file }

    fun categoryOf(file: String): FrameCategory? = categories.firstOrNull { category -> category.frames.any { it.file == file } }

    /** Categoría que se muestra al abrir: la del marco puesto, la del tipo de evento o la primera. */
    fun initialCategory(frameAsset: String, eventTypeCode: String?): FrameCategory =
        categoryOf(frameAsset)
            ?: categories.firstOrNull { eventTypeCode != null && eventTypeCode in it.eventTypes }
            ?: categories.first()

    fun label(file: String): String = when (file) {
        "NONE" -> "Sin marco"
        else -> find(file)?.label ?: file.substringBeforeLast('.').replace('_', ' ')
    }

    private fun frames(vararg items: Pair<String, String>) = items.map { (name, label) -> FrameItem("$name.webp", label) }
}

data class DesignAssets(
    val fonts: List<OverlayAsset>,
    val stickers: List<OverlayAsset>,
    val frameCategories: List<FrameCategory>,
)

object OverlayAssetRepository {
    private val stickerLabels = listOf("Corona", "Regalo", "Moño", "Globos", "Globo estrella", "Estrellas", "Pastel", "Confeti", "Guirnalda", "Globos corazón")

    fun load(context: Context, catalog: List<CatalogAssetDto> = emptyList()): DesignAssets {
        val installedFrames = list(context, "design/frames").toSet()
        val remote = catalog.filter { CatalogFiles.assetId(it.filename) != null }
        val remoteFrames = remote.filter { it.kind == "FRAME" }
            .groupBy { it.category.ifBlank { "Del catálogo" } }
            .map { (category, frames) ->
                FrameCategory(
                    "catalog:$category", category, emptySet(),
                    frames.map { FrameItem(it.filename, it.title) },
                )
            }
        return DesignAssets(
            fonts = list(context, "design/fonts").map { file ->
                OverlayAsset(file, label(file), "design/fonts/$file", "Fuentes")
            } + remote.filter { it.kind == "FONT" }.map { OverlayAsset(it.filename, it.title, null, it.category) },
            stickers = list(context, "design/stickers").mapIndexed { index, file ->
                OverlayAsset(file, stickerLabels.getOrElse(index) { "Sticker ${index + 1}" }, "design/stickers/$file", "Fiesta")
            } + remote.filter { it.kind == "STICKER" }.map {
                OverlayAsset(it.filename, it.title, "design/stickers/${it.filename}", it.category)
            },
            frameCategories = FrameCatalog.categories
                .map { category -> category.copy(frames = category.frames.filter { it.file in installedFrames }) }
                .filter { it.frames.isNotEmpty() } + remoteFrames,
        )
    }

    fun stickerLabel(file: String): String {
        val index = file.substringBeforeLast('.').takeLast(2).toIntOrNull()?.minus(1)
        return index?.let(stickerLabels::getOrNull) ?: "Sticker"
    }

    fun fontLabel(file: String): String = label(file)

    private fun list(context: Context, path: String) = context.assets.list(path)?.sorted().orEmpty()
    private fun label(file: String) = file.substringBeforeLast('.').split('_').joinToString(" ") { word ->
        word.replaceFirstChar { it.uppercase() }
    }
}
