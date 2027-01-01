package de.pnientiedt.owncircle.diagnosis

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.edit
import de.pnientiedt.owncircle.BuildConfig
import de.pnientiedt.owncircle.tracking.Effect
import de.pnientiedt.owncircle.tracking.Event
import de.pnientiedt.owncircle.tracking.Gps
import de.pnientiedt.owncircle.tracking.PlaceMatcher
import de.pnientiedt.owncircle.tracking.TrackingConfig
import de.pnientiedt.owncircle.tracking.TrackingState
import de.pnientiedt.owncircle.tracking.WifiMatch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.io.RandomAccessFile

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
    /** The time since the phone started: no setting of the clock moves it. */
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
    /** Which start of the phone this is. */
    private val boot: () -> Int = { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0) },
) {
    private val preferences = context.getSharedPreferences("diagnosis", Context.MODE_PRIVATE)
    private val directory = File(context.filesDir, "diagnosis")
    private val json = Json { explicitNulls = false }

    /** Something new waits to be sent. */
    var onRecorded: () -> Unit = {}

    val active: Boolean @Synchronized get() = remaining() != null

    /** When the running recording ends by itself, as the clock stands now. */
    val until: Long?
        @Synchronized get() = remaining()?.let { now() + it }

    /**
     * How long the recording still runs. Within one start of the phone only the time it has been
     * running counts, so setting the clock changes nothing. After a restart only the clock can say
     * how long ago the time was last noted; if it was set back meanwhile, what ran since then and
     * the time off do not count.
     */
    private fun remaining(): Long? {
        val left = preferences.getLong(LEFT, 0)
        if (left == 0L) return null
        val up = elapsed()
        val since = preferences.getLong(ANCHOR_ELAPSED, 0)
        val same = boot() == preferences.getInt(ANCHOR_BOOT, 0) && up >= since
        val passed = if (same) up - since else maxOf(0, now() - preferences.getLong(ANCHOR_WALL, 0))
        val rest = left - passed
        if (rest <= 0) {
            preferences.edit {
                remove(LEFT)
                putLong(ENDED, now() + rest)
            }
            return null
        }
        // Noted only when asked and then at most every few minutes, for the case of a restart.
        if (!same || passed >= NOTE_EVERY) preferences.edit { anchor(rest) }
        return rest
    }

    private fun SharedPreferences.Editor.anchor(left: Long) {
        putLong(LEFT, left)
        putLong(ANCHOR_WALL, now())
        putLong(ANCHOR_ELAPSED, elapsed())
        putInt(ANCHOR_BOOT, boot())
    }

    /** When the last recording ended because its three days were over. */
    val endedByItself: Long?
        @Synchronized get() = if (active) null else preferences.getLong(ENDED, 0).takeIf { it != 0L }

    @Synchronized
    fun start() = preferences.edit {
        anchor(DURATION)
        remove(ENDED)
        remove(MOTION)
    }

    /** Ends the recording; what was recorded still waits to be sent. */
    @Synchronized
    fun stop() = preferences.edit {
        remove(LEFT)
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

    /** [what] could not be registered, with the code of Android or Play services if there is one. */
    fun registrationFailed(what: String, code: Int?) =
        record { listOf(Entry(now(), "${what}Failed", reason = code?.toString())) }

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
            is Event.SignificantMotion -> base.copy(type = "sensor")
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
        event.fix.accuracy >= TrackingConfig().sufficientAccuracy -> "coarse"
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
        // A line cut off while writing must not take the next one with it. A part with no whole line
        // yet, cut off in its header, begins anew.
        if (part.exists() && !endsWithNewline(part)) {
            val lines = part.readLines()
            if (lines.size == 1 && !isWhole(lines.single())) part.delete() else part.appendBytes("\n".toByteArray())
        }
        if (part.length() == 0L) part.delete()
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

    private fun endsWithNewline(part: File): Boolean = RandomAccessFile(part, "r").use {
        if (it.length() == 0L) return true
        it.seek(it.length() - 1)
        it.read() == '\n'.code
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

    /**
     * The whole lines of a part: one cut off while writing would make the server refuse all of it.
     * Null if the part is gone meanwhile.
     */
    @Synchronized
    fun read(part: File): ByteArray? = runCatching {
        part.readLines().filter(::isWhole).joinToString("") { "$it\n" }.toByteArray()
    }.getOrNull()

    private fun isWhole(line: String) =
        runCatching { "t" in json.parseToJsonElement(line).jsonObject }.getOrDefault(false)

    @Synchronized
    fun delete(part: File) {
        part.delete()
    }

    companion object {
        const val LIMIT = 5 * 1024 * 1024

        /** Small enough that the server takes a part also if it packs badly. */
        const val SEGMENT = 256 * 1024
        private const val DURATION = 3 * 24 * 60 * 60_000L
        private const val NOTE_EVERY = 10 * 60_000L
        private const val LEFT = "left"
        private const val ANCHOR_WALL = "anchorWall"
        private const val ANCHOR_ELAPSED = "anchorElapsed"
        private const val ANCHOR_BOOT = "anchorBoot"
        private const val ENDED = "ended"
        private const val MOTION = "motion"
        private const val PART = "part"
    }
}
