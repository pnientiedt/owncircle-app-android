package de.pnientiedt.owncircle.pairing

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * The Wi-Fi of the phone, also one without internet, which is not the default network then; null without
 * Wi-Fi. A VPN names the transports it runs on as its own, so it is told apart from the Wi-Fi itself.
 */
fun homeWifi(context: Context): () -> Wifi? = {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    // The replacement is a callback that has to be waited for; here the networks of this moment are wanted.
    @Suppress("DEPRECATION")
    val networks = connectivity.allNetworks.mapNotNull { network ->
        connectivity.getNetworkCapabilities(network)?.let { network to it }
    }
    val vpn = networks.any { (_, has) -> has.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
    networks.firstOrNull { (_, has) ->
        has.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !has.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }?.let { (network, _) -> Wifi(vpn) { socket -> network.bindSocket(socket) } }
}
