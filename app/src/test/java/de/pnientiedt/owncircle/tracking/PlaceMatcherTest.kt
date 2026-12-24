package de.pnientiedt.owncircle.tracking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceMatcherTest {
    private val home = Places.home()

    @Test
    fun `inside needs an accurate fix within the radius`() {
        assertTrue(PlaceMatcher.inside(home, Places.fix(metersNorth = 90.0, accuracy = 100f)))
        assertFalse(PlaceMatcher.inside(home, Places.fix(metersNorth = 110.0, accuracy = 10f)))
        assertFalse(PlaceMatcher.inside(home, Places.fix(metersNorth = 0.0, accuracy = 101f)))
    }

    @Test
    fun `surely outside subtracts the accuracy from the distance`() {
        assertTrue(PlaceMatcher.surelyOutside(home, Places.fix(metersNorth = 200.0, accuracy = 50f)))
        assertFalse(PlaceMatcher.surelyOutside(home, Places.fix(metersNorth = 200.0, accuracy = 150f)))
    }

    @Test
    fun `wifi with known bssid is known for every place that has it`() {
        val twin = home.copy(id = "twin", circleId = "c2")
        val match = PlaceMatcher.byWifi(listOf(home, twin), WifiId("HomeNet", "AA:00:00:00:00:01"))
        assertEquals(WifiMatch.Known(setOf("home", "twin")), match)
    }

    @Test
    fun `wifi with known ssid but unknown bssid is ssid only`() {
        val match = PlaceMatcher.byWifi(listOf(home), WifiId("HomeNet", "bb:00:00:00:00:02"))
        assertEquals(WifiMatch.SsidOnly(listOf(home)), match)
    }

    @Test
    fun `unknown ssid matches nothing`() {
        assertEquals(WifiMatch.None, PlaceMatcher.byWifi(listOf(home), WifiId("Other", "aa:00:00:00:00:01")))
    }
}
