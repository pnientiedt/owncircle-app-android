package de.pnientiedt.owncircle.diagnosis

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import de.pnientiedt.owncircle.BuildConfig
import de.pnientiedt.owncircle.tracking.Effect
import de.pnientiedt.owncircle.tracking.Event
import de.pnientiedt.owncircle.tracking.Gps
import de.pnientiedt.owncircle.tracking.PlaceMatcher
import de.pnientiedt.owncircle.tracking.TrackingState
import de.pnientiedt.owncircle.tracking.WifiMatch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * One line of a recording. These fields are all there is: no name of a network, no access point,
 * no address, key or name of a place or person can get in.
 */
@Serializable
private data class Entry(
    val t: Long,
    val type: String,
    val battery: Int? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val acc: Float? = null,
    val speed: Float? = null,
    val provider: String? = null,
    val mock: Boolean? = null,
    val gps: String? = null,
    val motion: String? = null,
    /** The ids of the places one is at. */
    val places: List<String>? = null,
    val reported: Boolean? = null,
    /** Why nothing was reported. */
    val reason: String? = null,
    val connected: Boolean? = null,
    val known: Boolean? = null,
    val vehicle: Boolean? = null,
    val on: Boolean? = null,
    val app: String? = null,
    val android: String? = null,
    val model: String? = null,
)

/**
 * The recording for troubleshooting: off unless switched on, and then for three days at most. It
 * only looks at what the tracking does and changes nothing about it. The lines are kept in parts,
 * each sent as a whole; together they stay below [limit], the oldest part goes first.
 */
class Diagnosis(
    context: Context,
    private val now: () -> Long,
    private val battery: () -> Int,
    private val limit: Int = LIMIT,
    private val segmentBytes: Int = SEGMENT,
) {
    private val preferences = context.getSharedPreferences("diagnosis", Context.MODE_PRIVATE)
    private val directory = File(context.filesDir, "diagnosis")
    private val json = Json { explicitNulls = false }

    /** Something new waits to be sent. */
    var onRecorded: () -> Unit = {}

    val active: Boolean get() = until != null

    /** When the running recording ends by itself. */
    val until: Long?
        @Synchronized get() {
            val set = preferences.getLong(UNTIL, 0)
            if (set == 0L) return null
            val at = now()
            // Also over if the clock was set back so far that it would run longer than it may.
            if (at >= set || set - at > DURATION) {
                preferences.edit {
                    remove(UNTIL)
                    putLong(ENDED, minOf(set, at))
                }
                return null
            }
            return set
        }

    /** When the last recording ended because its three days were over. */
    val endedByItself: Long?
        @Synchronized get() = if (until != null) null else preferences.getLong(ENDED, 0).takeIf { it != 0L }

    @Synchronized
    fun start() = preferences.edit {
        putLong(UNTIL, now() + DURATION)
        remove(ENDED)
        remove(MOTION)
    }

    /** Ends the recording; what was recorded still waits to be sent. */
    @Synchronized
    fun stop() = preferences.edit {
        remove(UNTIL)
        remove(ENDED)
        remove(MOTION)
    }

    /** Switches off and forgets everything recorded. */
    @Synchronized
    fun clear() {
        stop()
        // A new number, so that a send still running cannot remove what is recorded later.
        preferences.edit { putInt(PART, number + 1) }
        parts().forEach { it.delete() }
    }

    fun serviceStarted() = record { listOf(Entry(now(), "service")) }

    /** What the tracking was told and what it made of it. */
    fun observe(before: TrackingState, event: Event, after: TrackingState, effects: List<Effect>) = record {
        val reported = effects.any { it is Effect.Report }
        val base = Entry(
            t = event.at,
            type = "",
            gps = after.gps.name,
            reported = reported,
            reason = if (reported) null else reason(before, event, after),
        )
        val entry = when (event) {
            is Event.NewFix -> with(event.fix) {
                base.copy(
                    // The mode the reading was taken in, not the one that follows from it.
                    gps = before.gps.name,
                    type = "fix", lat = lat, lon = lon, acc = accuracy, speed = speed, provider = provider, mock = mock,
                    motion = preferences.getString(MOTION, null), places = after.placeIds.sorted(),
                )
            }
            is Event.WifiConnected -> base.copy(
                type = "wifi",
                connected = true,
                known = PlaceMatcher.byWifi(before.places, event.wifi) is WifiMatch.Known,
            )
            is Event.WifiLost -> base.copy(type = "wifi", connected = false)
            is Event.MotionStarted -> {
                preferences.edit { putString(MOTION, if (event.vehicle) "vehicle" else "onFoot") }
                base.copy(type = "motion", vehicle = event.vehicle)
            }
            is Event.LeftGeofence -> base.copy(type = "geofence")
            is Event.TimerFired -> base.copy(type = "timer")
            is Event.SharingOn -> base.copy(type = "sharing", on = true)
            is Event.SharingOff -> base.copy(type = "sharing", on = false)
            is Event.PlacesChanged -> null
        }
        val moved = before.placeIds != after.placeIds && event !is Event.SharingOn && event !is Event.SharingOff
        listOfNotNull(
            entry,
            Entry(event.at, "place", gps = after.gps.name, places = after.placeIds.sorted()).takeIf { moved },
        )
    }

    private fun reason(before: TrackingState, event: Event, after: TrackingState): String = when {
        !before.sharing && !after.sharing -> "notSharing"
        event !is Event.NewFix -> if (after.position == null) "noPosition" else "noChange"
        before.wifiPlaceIds.isNotEmpty() -> "wifiPlace"
        before.gps == Gps.OFF -> "gpsOff"
        before.gps == Gps.CHECK -> "check"
        else -> "noChange"
    }

    /** Costs nothing while switched off, and never gets in the way of the tracking. */
    private fun record(entries: () -> List<Entry>) {
        if (!active) return
        val written = runCatching {
            synchronized(this) {
                val level = battery()
                entries().forEach { append(json.encodeToString(it.copy(battery = level))) }
            }
        }
        if (written.isSuccess) onRecorded()
    }

    private fun append(line: String) {
        val bytes = "$line\n".toByteArray()
        directory.mkdirs()
        if (current().let { it.exists() && it.length() + bytes.size > segmentBytes }) seal()
        val part = current()
        // Every part says by itself what it was recorded with.
        if (!part.exists()) part.writeBytes("${json.encodeToString(header())}\n".toByteArray())
        part.appendBytes(bytes)
        val parts = parts()
        var total = parts.sumOf { it.length() }
        for (oldest in parts.dropLast(1)) {
            if (total <= limit) break
            total -= oldest.length()
            oldest.delete()
        }
    }

    private fun header() = Entry(
        now(), "header",
        battery = battery(), app = BuildConfig.VERSION_NAME, android = Build.VERSION.RELEASE, model = Build.MODEL,
    )

    private val number get() = preferences.getInt(PART, 0)
    private fun current() = File(directory, name(number))
    private fun name(number: Int) = "%010d.jsonl".format(number)
    private fun parts(): List<File> = directory.listFiles().orEmpty().sortedBy { it.name }

    @Synchronized
    fun pendingBytes(): Long = parts().sumOf { it.length() }

    /** Closes the part being written; what comes later goes into the next one. */
    @Synchronized
    fun seal() {
        if (current().exists()) preferences.edit { putInt(PART, number + 1) }
    }

    /** The closed parts, the oldest first. */
    @Synchronized
    fun sealed(): List<File> = parts().filter { it.name < name(number) }

    /** Null if the part is gone meanwhile. */
    @Synchronized
    fun read(part: File): ByteArray? = runCatching { part.readBytes() }.getOrNull()

    @Synchronized
    fun delete(part: File) {
        part.delete()
    }

    companion object {
        const val LIMIT = 5 * 1024 * 1024

        /** Small enough that the server takes a part also if it packs badly. */
        const val SEGMENT = 256 * 1024
        private const val DURATION = 3 * 24 * 60 * 60_000L
        private const val UNTIL = "until"
        private const val ENDED = "ended"
        private const val MOTION = "motion"
        private const val PART = "part"
    }
}
