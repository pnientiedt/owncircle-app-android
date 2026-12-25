package de.pnientiedt.owncircle.pairing

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.net.Socket

@RunWith(RobolectricTestRunner::class)
class HomeWifiTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)

    @Before
    fun noNetworks() = shadowOf(connectivity).clearAllNetworks()

    private fun network(id: Int, vararg transports: Int) = ShadowNetwork.newInstance(id).also { network ->
        val capabilities = ShadowNetworkCapabilities.newInstance()
        transports.forEach { shadowOf(capabilities).addTransportType(it) }
        @Suppress("DEPRECATION")
        shadowOf(connectivity).addNetwork(network, connectivity.activeNetworkInfo)
        shadowOf(connectivity).setNetworkCapabilities(network, capabilities)
    }

    @Test
    fun `mobile data alone is no home network`() {
        network(1, NetworkCapabilities.TRANSPORT_CELLULAR)

        assertNull(homeWifi(app)())
    }

    @Test
    fun `the Wi-Fi is taken, not the mobile data and not the VPN on top of it`() {
        network(1, NetworkCapabilities.TRANSPORT_CELLULAR)
        // A VPN shows the transports it runs on, too.
        val tunnel = network(2, NetworkCapabilities.TRANSPORT_VPN, NetworkCapabilities.TRANSPORT_WIFI)
        val wifi = network(3, NetworkCapabilities.TRANSPORT_WIFI)

        val found = homeWifi(app)()!!
        val socket = Socket()
        found.bind(socket)

        assertTrue(found.vpn)
        assertTrue(shadowOf(wifi).isSocketBound(socket))
        assertEquals(false, shadowOf(tunnel).isSocketBound(socket))
    }
}
