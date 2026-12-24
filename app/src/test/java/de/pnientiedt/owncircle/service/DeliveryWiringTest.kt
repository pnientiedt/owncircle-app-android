package de.pnientiedt.owncircle.service

import android.Manifest
import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.account.PendingBssid
import de.pnientiedt.owncircle.tracking.PlaceWifi
import de.pnientiedt.owncircle.tracking.Places
import de.pnientiedt.owncircle.tracking.TrackingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class DeliveryWiringTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `reports of the service are queued and learned access points kept for the backend`() {
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
        )
        StateStore(app).save(TrackingState(sharing = true))
        val twin = Places.home("twin", "c2").copy(wifis = listOf(PlaceWifi("HomeNet", emptyList())))
        val controller = Robolectric.buildService(ServiceWithRecordedMotion::class.java).create()

        fun command(send: () -> Unit) {
            send()
            controller.get().onStartCommand(shadowOf(app).nextStartedService, 0, 1)
            shadowOf(Looper.getMainLooper()).idle()
        }
        command { TrackingService.start(app) }
        // The service has seen that there is no wifi; now it is connected at home.
        StateStore(app).save(StateStore(app).load().copy(wifi = Places.homeWifi))

        command { TrackingService.setPlaces(app, listOf(Places.home(), twin)) }

        assertEquals(setOf("home", "twin"), AppGraph.get(app).queue.newest()?.placeIds?.toSet())
        assertEquals(
            setOf(PendingBssid("c2", "twin", "HomeNet", Places.homeWifi.bssid)),
            DeviceStore(app).pendingBssids(),
        )
    }

    @Test
    fun `places loaded while sharing is off are kept without starting the service`() {
        AppGraph.get(app).applyPlaces(listOf(Places.home()))

        assertEquals(listOf(Places.home()), StateStore(app).load().places)
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test
    fun `places that cannot be handed to the service are reported as such`() {
        StateStore(app).save(TrackingState(sharing = true))

        assertEquals(false, AppGraph.get(app).applyPlaces(listOf(Places.home())))
    }

    @Test
    fun `wiping forgets the events too`() {
        EventLog(app).add(1, "WifiLost")

        AppGraph.get(app).wipe()

        assertEquals(emptyList<LogEntry>(), EventLog(app).entries())
    }

    @Test
    fun `places loaded while sharing go through the service`() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        StateStore(app).save(TrackingState(sharing = true))

        AppGraph.get(app).applyPlaces(listOf(Places.home()))

        assertEquals(TrackingService::class.java.name, shadowOf(app).nextStartedService.component?.className)
    }
}
