package com.minimal.launcher

import org.junit.Assert.*
import org.junit.Test

class SearchTextTest {
    @Test fun `accented and unaccented names and queries match in either direction`() {
        listOf("Cámara" to "camara", "camara" to "CÁMARA", "Teléfono" to "telefono",
            "Música" to "musica", "Configuración" to "configuracion", "Niño" to "nino",
            "Pingüino" to "pinguino", "Cafe\u0301" to "café").forEach { (label, query) ->
            assertEquals(SearchText.normalize(label), SearchText.normalize(query))
            assertNotNull(SearchText.matchRange(label, query))
        }
    }

    @Test fun `prefix contains and keyword equality use the same folding`() {
        val label = SearchText.normalize("Mi Cámara")
        assertTrue(label.startsWith(SearchText.normalize("MÍ CA")))
        assertTrue(label.contains(" " + SearchText.normalize("cámara")))
        assertTrue(label.contains(SearchText.normalize("ÁMAR")))
        assertEquals(SearchText.normalize("fóto"), SearchText.normalize("FOTO"))
        assertEquals("camara2", SearchText.normalize("cámara2"))
    }

    @Test fun `highlights the original accented letters`() {
        assertEquals(0..5, SearchText.matchRange("Cámara", "camara"))
        assertEquals(3..5, SearchText.matchRange("Mi Cámara", "cam"))
        assertEquals(0..1, SearchText.matchRange("Cámara", "cá"))
    }

    @Test fun `highlight includes decomposed accents and preserves following offsets`() {
        assertEquals(0..4, SearchText.matchRange("Cafe\u0301", "cafe"))
        assertEquals(3..4, SearchText.matchRange("Cafe\u0301", "é"))
        assertEquals(6..8, SearchText.matchRange("Cafe\u0301 App", "app"))
        assertEquals(0..3, SearchText.matchRange("İPad", "ipad"))
        assertEquals(3..8, SearchText.matchRange("📷 Cámara", "camara"))
    }

    @Test fun `empty and nonmatching queries never highlight unrelated text`() {
        assertNull(SearchText.matchRange("Cámara", ""))
        assertNull(SearchText.matchRange("Cámara", "\u0301"))
        assertNull(SearchText.matchRange("Cámara", "mapa"))
        assertNotEquals(SearchText.normalize("Cámara"), SearchText.normalize("Camino"))
    }
}
