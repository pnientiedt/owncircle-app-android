package de.pnientiedt.owncircle.tracking

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

sealed interface WifiMatch {
    /** The access point is already known for these places. */
    data class Known(val placeIds: Set<String>) : WifiMatch

    /** Only the network name is known; the position has to confirm the place. */
    data class SsidOnly(val places: List<Place>) : WifiMatch
    data object None : WifiMatch
}

object PlaceMatcher {
    private const val EARTH_RADIUS = 6_371_000.0

    fun inside(p: Place, f: Fix, sufficientAccuracy: Float = TrackingConfig().sufficientAccuracy): Boolean =
        f.accuracy <= sufficientAccuracy && distance(p.lat, p.lon, f.lat, f.lon) <= p.radius

    fun surelyOutside(p: Place, f: Fix): Boolean = distance(p.lat, p.lon, f.lat, f.lon) - f.accuracy > p.radius

    fun byWifi(places: List<Place>, w: WifiId): WifiMatch {
        val named = places.filter { place -> place.wifis.any { it.ssid == w.ssid } }
        val known = named.filter { knows(it, w) }
        return when {
            known.isNotEmpty() -> WifiMatch.Known(known.map { it.id }.toSet())
            named.isNotEmpty() -> WifiMatch.SsidOnly(named)
            else -> WifiMatch.None
        }
    }

    fun knows(p: Place, w: WifiId): Boolean =
        p.wifis.any { wifi -> wifi.ssid == w.ssid && wifi.bssids.any { it.equals(w.bssid, ignoreCase = true) } }

    /** Great circle distance in metres. */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val a = sin(Math.toRadians(lat2 - lat1) / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(Math.toRadians(lon2 - lon1) / 2).pow(2)
        return 2 * EARTH_RADIUS * asin(sqrt(a))
    }
}
