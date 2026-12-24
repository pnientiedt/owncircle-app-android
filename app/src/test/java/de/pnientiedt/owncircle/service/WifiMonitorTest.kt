package de.pnientiedt.owncircle.service

import de.pnientiedt.owncircle.tracking.WifiId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WifiMonitorTest {
    private val changes = mutableListOf<WifiId?>()
    private val tracker = WifiTracker { changes += it }
    private val home = WifiId("HomeNet", "aa:00:00:00:00:01")

    @Test
    fun `quotes are removed from the network name`() {
        assertEquals(home, wifiId("\"HomeNet\"", "AA:00:00:00:00:01"))
    }

    @Test
    fun `unknown ssid and redacted bssid count as no wifi`() {
        assertNull(wifiId("<unknown ssid>", "aa:00:00:00:00:01"))
        assertNull(wifiId("\"HomeNet\"", "02:00:00:00:00:00"))
        assertNull(wifiId(null, null))
    }

    @Test
    fun `the same access point is reported once`() {
        tracker.update(1, "\"HomeNet\"", home.bssid)
        tracker.update(1, "\"HomeNet\"", home.bssid)

        assertEquals(listOf<WifiId?>(home), changes)
    }

    @Test
    fun `losing the connected network is reported`() {
        tracker.update(1, "\"HomeNet\"", home.bssid)
        tracker.lost(2)
        tracker.lost(1)

        assertEquals(listOf(home, null), changes)
    }

    @Test
    fun `a network turning unknown is reported as lost`() {
        tracker.update(1, "\"HomeNet\"", home.bssid)
        tracker.update(1, "<unknown ssid>", home.bssid)

        assertEquals(listOf(home, null), changes)
    }

    @Test
    fun `no wifi at the start is reported once so that a stale state gets checked`() {
        tracker.noWifi()
        tracker.noWifi()

        assertEquals(listOf<WifiId?>(null), changes)
    }
}
