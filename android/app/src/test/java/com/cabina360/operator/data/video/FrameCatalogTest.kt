package com.cabina360.operator.data.video

import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameCatalogTest {
    // Las pruebas de JVM corren desde el módulo `app`.
    private val frames = File("src/main/assets/design/frames")
    private val thumbs = File("src/main/assets/design/frame_thumbs")

    @Test
    fun `every zip category is offered with its ten frames plus the frames that already existed`() {
        val byId = FrameCatalog.categories.associateBy { it.id }
        assertEquals(listOf("bodas", "xv", "graduaciones", "infantiles", "navidad", "mexicanas"), FrameCatalog.categories.map { it.id })
        assertEquals(17, byId.getValue("bodas").frames.size)
        assertEquals(12, byId.getValue("xv").frames.size)
        listOf("graduaciones", "infantiles", "navidad", "mexicanas").forEach { assertEquals(it, 10, byId.getValue(it).frames.size) }
        assertEquals(69, FrameCatalog.allFrames.map { it.file }.distinct().size)
    }

    @Test
    fun `catalog and packaged files match one to one`() {
        val packaged = frames.list().orEmpty().filter { it.endsWith(".webp") }.toSet()
        val catalog = FrameCatalog.allFrames.map { it.file }.toSet()
        assertEquals("Marcos sin catálogo o catálogo sin archivo", packaged, catalog)
        catalog.forEach { assertTrue("Falta la miniatura de $it", File(thumbs, it).isFile) }
    }

    @Test
    fun `frames saved in older events keep their id`() {
        // `legacyDesign()` y los eventos existentes guardan estos nombres: no se pueden renombrar.
        listOf("frame_boda_01.webp", "frame_boda_02.webp", "frame_xv_02.webp").forEach {
            assertTrue(it, FrameCatalog.find(it) != null)
        }
        val safe = Regex("^[A-Za-z0-9_.-]{1,96}$")
        FrameCatalog.allFrames.forEach { assertTrue(it.file, safe.matches(it.file)) }
    }

    @Test
    fun `editor opens on the category of the current frame or of the event type`() {
        assertEquals("navidad", FrameCatalog.initialCategory("navidad_02_nochebuenas.webp", "wedding").id)
        assertEquals("xv", FrameCatalog.initialCategory("NONE", "quinceanera").id)
        assertEquals("graduaciones", FrameCatalog.initialCategory("NONE", "graduation").id)
        assertEquals("infantiles", FrameCatalog.initialCategory("NONE", "birthday").id)
        assertEquals("bodas", FrameCatalog.initialCategory("NONE", "corporate").id)
        assertEquals("bodas", FrameCatalog.initialCategory("NONE", null).id)
    }

    @Test
    fun `labels are readable spanish names`() {
        assertEquals("Sin marco", FrameCatalog.label("NONE"))
        assertEquals("Marco champaña", FrameCatalog.label("boda_03_marco_fino_champana.webp"))
        assertEquals("Día de Muertos", FrameCatalog.label("mexicana_03_dia_muertos_cempasuchil.webp"))
        FrameCatalog.categories.forEach { category ->
            assertEquals(category.label, category.frames.size, category.frames.map { it.label }.distinct().size)
        }
    }

    @Test
    fun `designs saved before the new text styles load with the old look`() {
        val old = """{"frame_asset":"frame_xv_02.webp","elements":[{"id":"t","type":"TEXT","content":"Mis XV","x":0.5,"y":0.2}]}"""
        val element = Json { ignoreUnknownKeys = true }.decodeFromString(OverlayTemplate.serializer(), old).validated().elements.single()
        assertEquals(1f, element.opacity)
        assertEquals(0f, element.strokeWidth)
        assertEquals("", element.backgroundColor)
        assertEquals(0f, element.letterSpacing)
        assertFalse(element.shadow)
        assertFalse(element.flipX)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `more than three lines of text are rejected like on the server`() {
        OverlayElement(id = "t", type = "TEXT", content = "1\n2\n3\n4").validated()
    }
}
