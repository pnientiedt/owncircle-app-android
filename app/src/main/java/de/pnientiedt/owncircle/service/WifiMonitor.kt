package de.pnientiedt.owncircle.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.os.Handler
import android.os.Looper
import de.pnientiedt.owncircle.tracking.WifiId

private const val UNKNOWN_SSID = "<unknown ssid>"

/** The bssid Android hands out when the app may not see the real one. */
private const val REDACTED_BSSID = "02:00:00:00:00:00"

fun wifiId(ssid: String?, bssid: String?): WifiId? {
    if (ssid.isNullOrEmpty() || ssid == UNKNOWN_SSID) return null
    if (bssid.isNullOrEmpty() || bssid == REDACTED_BSSID) return null
    return WifiId(ssid.removeSurrounding("\""), bssid.lowercase())
}

/** Turns the many network callbacks into changes of the connected access point. */
class WifiTracker(private val onChange: (WifiId?) -> Unit) {
    private var network: Any? = null
    private var current: WifiId? = null
    private var reported = false

    fun update(network: Any, ssid: String?, bssid: String?) {
        val id = wifiId(ssid, bssid)
        if (id != null) {
            this.network = network
            if (id != current) change(id)
        } else if (network == this.network) {
            lost(network)
        } else if (current == null) {
            noWifi()
        }
    }

    fun lost(network: Any) {
        if (network != this.network) return
        this.network = null
        if (current != null) change(null)
    }

    /** Android says nothing when there is no wifi at the start, but a stored state may claim one. */
    fun noWifi() {
        if (!reported) change(null)
    }

    private fun change(id: WifiId?) {
        current = id
        reported = true
        onChange(id)
    }
}

class WifiMonitor(context: Context, private val onChange: (WifiId?) -> Unit) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private var tracker = WifiTracker(onChange)

    private val callback = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val info = capabilities.transportInfo as? WifiInfo
            tracker.update(network, info?.ssid, info?.bssid)
        }

        override fun onLost(network: Network) = tracker.lost(network)
    }

    fun start() {
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        connectivity.registerNetworkCallback(request, callback, Handler(Looper.getMainLooper()))
        val active = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        if (active?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) tracker.noWifi()
    }

    fun stop() {
        runCatching { connectivity.unregisterNetworkCallback(callback) }
        tracker = WifiTracker(onChange)
    }
}
