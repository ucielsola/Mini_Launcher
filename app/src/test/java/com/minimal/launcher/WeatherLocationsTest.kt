package com.minimal.launcher

import org.junit.Assert.*
import org.junit.Test

class WeatherLocationsTest {
    private val a = WidgetData.Location(1, "Buenos Aires", -34.6, -58.4)
    private val b = WidgetData.Location(2, "Córdoba", -31.4, -64.2)
    private val c = WidgetData.Location(3, "Mendoza", -32.9, -68.8)
    private val initial = WeatherLocations.State(listOf(a, b, c), b.id)

    @Test fun `reordering preserves the selected city rather than its old position`() {
        val moved = initial.move(b.id, -1)
        assertEquals(listOf(b, a, c), moved.places)
        assertEquals(b.id, moved.selectedId)
        assertEquals(initial, moved.move(b.id, 1))
    }

    @Test fun `removing another city preserves selection and removing selected picks its neighbor`() {
        assertEquals(b.id, initial.remove(a.id).selectedId)
        assertEquals(listOf(a, c), initial.remove(b.id).places)
        assertEquals(c.id, initial.remove(b.id).selectedId)
        assertNull(WeatherLocations.State(listOf(a), a.id).remove(a.id).selectedId)
    }

    @Test fun `adding an existing city selects it without duplicating it`() {
        assertEquals(initial.places, initial.add(a).places)
        assertEquals(a.id, initial.add(a).selectedId)
    }

    @Test fun `out of range moves and unknown cities leave the configuration intact`() {
        assertEquals(initial, initial.move(a.id, -1))
        assertEquals(initial, initial.move(c.id, 1))
        assertEquals(initial, initial.move(99, -1))
        assertEquals(initial, initial.remove(99))
        assertEquals(initial, initial.select(99))
    }
}
