package de.pnientiedt.owncircle.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaceIconTest {
    @Test
    fun `there are the 16 symbols of the interface, in the order of the choice`() {
        assertEquals(
            listOf(
                "pin", "home", "work", "school", "kita", "family", "shopping", "sport",
                "doctor", "restaurant", "cafe", "garden", "station", "car", "music", "heart",
            ),
            PlaceIcon.entries.map { it.id },
        )
    }

    @Test
    fun `without a choice home has the house and every other place the pin`() {
        assertEquals(PlaceIcon.HOME, PlaceIcon.of(null, home = true))
        assertEquals(PlaceIcon.PIN, PlaceIcon.of(null, home = false))
    }

    @Test
    fun `a chosen symbol always wins`() {
        PlaceIcon.entries.forEach { assertEquals(it, PlaceIcon.of(it.id, home = true)) }
    }

    @Test
    fun `an unknown symbol is a pin`() {
        assertEquals(PlaceIcon.PIN, PlaceIcon.of("rocket", home = true))
        assertEquals(PlaceIcon.PIN, PlaceIcon.of("", home = false))
    }
}
