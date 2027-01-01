package de.pnientiedt.owncircle.service

import android.Manifest
import android.app.Application
import android.content.Intent
import android.location.Location
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.diagnosis.unmeteredWifi
import de.pnientiedt.owncircle.tracking.Event
import de.pnientiedt.owncircle.tracking.TrackingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities

/** The recording in the running app. */
@RunWith(RobolectricTestRunner::class)
class DiagnosisWiringTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val graph = AppGraph.get(app)

    @Before
    fun allowed() {
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
        )
        graph.diagnosis.clear()
    }

    private fun recorded(): String {
        graph.diagnosis.seal()
        return graph.diagnosis.sealed().joinToString("") { it.readText() }
    }

    private fun share() {
        val controller = Robolectric.buildService(ServiceWithRecordedMotion::class.java).create()
        TrackingService.start(app)
        val intent: Intent = shadowOf(app).nextStartedService
        controller.get().onStartCommand(intent, 0, 1)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `the service records its start and what it is told`() {
        graph.diagnosis.start()

        share()

        val text = recorded()
        assertTrue(text, text.contains("\"type\":\"sharing\""))
        assertEquals(text, 1, text.lines().count { it.contains("\"type\":\"service\"") })
    }

    @Test
    fun `the service records nothing while it is switched off`() {
        share()

        assertEquals(0L, graph.diagnosis.pendingBytes())
    }

    @Test
    fun `wiping the phone forgets the recording and switches it off`() {
        graph.diagnosis.start()
        share()

        graph.wipe()

        assertFalse(graph.diagnosis.active)
        assertEquals(0L, graph.diagnosis.pendingBytes())
    }

    @Test
    fun `only a wifi without a data limit counts as one to send in by itself`() {
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        fun on(transport: Int, unmetered: Boolean): Boolean {
            val capabilities = ShadowNetworkCapabilities.newInstance()
            shadowOf(capabilities).addTransportType(transport)
            if (unmetered) shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            shadowOf(connectivity).setNetworkCapabilities(connectivity.activeNetwork, capabilities)
            return unmeteredWifi(app)
        }

        assertTrue(on(NetworkCapabilities.TRANSPORT_WIFI, unmetered = true))
        assertFalse(on(NetworkCapabilities.TRANSPORT_WIFI, unmetered = false))
        assertFalse(on(NetworkCapabilities.TRANSPORT_CELLULAR, unmetered = true))
    }

    @Test
    fun `a reading carries its source as far as Android names it`() {
        val location = Location("fused").apply { latitude = 10.0; longitude = 20.0; accuracy = 5f }

        assertEquals("fused", location.toFix().provider)
        assertEquals(null, location.toFix().mock)
        location.isMock = true
        assertEquals(true, location.toFix().mock)
    }

    @Test
    fun `a movement told by the sensor is its own entry`() {
        graph.diagnosis.start()

        graph.diagnosis.observe(TrackingState(sharing = true), Event.SignificantMotion(5), TrackingState(sharing = true), emptyList())

        val text = recorded()
        assertTrue(text, text.contains("\"type\":\"sensor\""))
    }
}
