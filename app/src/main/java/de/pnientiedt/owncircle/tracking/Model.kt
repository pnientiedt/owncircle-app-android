package de.pnientiedt.owncircle.tracking

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PlaceWifi(val ssid: String, val bssids: List<String>)

/** A wifi seen at a place that has none; who saw it is not known. */
@Serializable
data class WifiSuggestion(val ssid: String, val bssids: List<String>, val days: Int, val lastSeen: Long)

@Serializable
data class Place(
    val id: String,
    val circleId: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val radius: Double,
    val home: Boolean = false,
    val wifis: List<PlaceWifi> = emptyList(),
    /** The number in the palette of the design system, for the map. */
    val color: Int = 0,
    /** The chosen symbol as the server has it, possibly one this version does not know. */
    val icon: String? = null,
    /** Only for the screens; the tracking never acts on them. */
    val suggestions: List<WifiSuggestion> = emptyList(),
)

@Serializable
data class Position(val lat: Double, val lon: Double, val accuracy: Float)

@Serializable
data class Fix(
    val lat: Double,
    val lon: Double,
    val accuracy: Float,
    val speed: Float?,
    val at: Long,
    /** Where Android says the position comes from, and only if it is made up; for the diagnosis. */
    val provider: String? = null,
    val mock: Boolean? = null,
) {
    val position get() = Position(lat, lon, accuracy)
}

@Serializable
data class WifiId(val ssid: String, val bssid: String)

/** CHECK is high accuracy every few seconds, to find out whether a place was left. */
enum class Gps { OFF, CHECK, FOOT, VEHICLE }

/** Why the set of places changed last. */
@Serializable
enum class PlacesCause {
    /** Arrived or left. */
    @SerialName("moved") MOVED,

    /** A place was added, moved or deleted. */
    @SerialName("edited") EDITED,

    /** Sharing was switched on and found out where it is. */
    @SerialName("started") STARTED,
}

sealed interface Event {
    val at: Long

    data class SharingOn(override val at: Long) : Event
    data class SharingOff(override val at: Long) : Event
    data class WifiConnected(val wifi: WifiId, override val at: Long) : Event
    data class WifiLost(override val at: Long) : Event
    data class NewFix(val fix: Fix) : Event {
        override val at get() = fix.at
    }
    data class MotionStarted(val vehicle: Boolean, override val at: Long) : Event
    data class LeftGeofence(override val at: Long) : Event
    /** The sensor for significant motion fired; it tells once and then has to be asked again. */
    data class SignificantMotion(override val at: Long) : Event
    data class TimerFired(override val at: Long) : Event
    data class PlacesChanged(val places: List<Place>, override val at: Long) : Event
}

sealed interface Effect {
    data class SetGps(val mode: Gps) : Effect
    data class Report(
        val position: Position,
        val placeIds: Set<String>,
        val sharing: Boolean,
        val at: Long,
        /** Since when exactly these places apply, and why; both unknown for a state from before 0.4.0. */
        val placesSince: Long? = null,
        val placesCause: PlacesCause? = null,
        /** The connected wifi, to be suggested for a place of [placeIds] that has none. */
        val wifi: WifiId? = null,
    ) : Effect
    data class LearnBssid(val place: Place, val wifi: WifiId) : Effect
    data class SetTimer(val at: Long?) : Effect
    data class WatchArea(val lat: Double, val lon: Double, val radius: Double) : Effect
    /** Whether to wait for the sensor for significant motion. */
    data class SetSensor(val on: Boolean) : Effect
}

@Serializable
data class TrackingState(
    val sharing: Boolean = false,
    val placeIds: Set<String> = emptySet(),
    val placesSince: Long? = null,
    val placesCause: PlacesCause? = null,
    /** Sharing was just switched on and has not yet found out where it is. */
    val starting: Boolean = false,
    /** When the wifi went away that started the running check: that is when a place was left. */
    val lostAt: Long? = null,
    /** Places currently proven by the connected wifi; while not empty, positions are ignored. */
    val wifiPlaceIds: Set<String> = emptySet(),
    val gps: Gps = Gps.OFF,
    val places: List<Place> = emptyList(),
    val wifi: WifiId? = null,
    val position: Position? = null,
    val lastFix: Fix? = null,
    /** End of the running position check. */
    val checkUntil: Long? = null,
    /** Position and time since which the device has not moved away. */
    val anchor: Position? = null,
    val stillSince: Long = 0,
    val heartbeatAt: Long? = null,
    val timerAt: Long? = null,
    /** The running check was asked for by the motion sensor. */
    val bySensor: Boolean = false,
    /** When the motion sensor last started a check. */
    val sensorCheckedAt: Long? = null,
    /** When to check for a movement told during the pause after the last check. */
    val sensorDueAt: Long? = null,
    /** The wifis already sent for a place today, as "place id, line break, network name". */
    val sentWifis: Set<String> = emptySet(),
    /** The day [sentWifis] are of, counted from 1970 in UTC. */
    val sentDay: Long = 0,
)
