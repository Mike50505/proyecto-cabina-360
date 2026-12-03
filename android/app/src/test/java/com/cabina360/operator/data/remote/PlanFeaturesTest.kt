package com.cabina360.operator.data.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class PlanFeaturesTest {
    @Test
    fun readsOldAndNewFeatureFormats() {
        fun read(features: String) = networkJson.decodeFromString(PlanFeaturesSerializer, features)

        assertEquals(emptyList<String>(), read("{}"))
        assertEquals(listOf("galeria qr"), read("""{"galeria_qr":true,"oculto":false}"""))
        assertEquals(listOf("Galería", "Cargas"), read("""["Galería","Cargas"]"""))
    }
}
