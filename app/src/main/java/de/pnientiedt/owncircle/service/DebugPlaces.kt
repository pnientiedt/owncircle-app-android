package de.pnientiedt.owncircle.service

import de.pnientiedt.owncircle.tracking.Place
import de.pnientiedt.owncircle.tracking.PlaceWifi
import de.pnientiedt.owncircle.tracking.Position
import de.pnientiedt.owncircle.tracking.TrackingConfig
import de.pnientiedt.owncircle.tracking.WifiId

/** Test places made on the device, until places come from the backend. */
object DebugPlaces {
    fun withWifiPlace(places: List<Place>, wifi: WifiId, position: Position): List<Place> {
        val id = "debug-${wifi.ssid}"
        val place = Place(
            id = id,
            circleId = "debug",
            name = wifi.ssid,
            lat = position.lat,
            lon = position.lon,
            radius = TrackingConfig().defaultRadius,
            wifis = listOf(PlaceWifi(wifi.ssid, listOf(wifi.bssid))),
        )
        return places.filter { it.id != id } + place
    }
}
