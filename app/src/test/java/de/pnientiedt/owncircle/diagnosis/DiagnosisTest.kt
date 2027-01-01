package de.pnientiedt.owncircle.diagnosis

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.BuildConfig
import de.pnientiedt.owncircle.service.StateStore
import de.pnientiedt.owncircle.service.TrackingRuntime
import de.pnientiedt.owncircle.tracking.Effect
import de.pnientiedt.owncircle.tracking.Event
import de.pnientiedt.owncircle.tracking.Places
import de.pnientiedt.owncircle.tracking.TrackingConfig
import de.pnientiedt.owncircle.tracking.TrackingEngine
import de.pnientiedt.owncircle.tracking.WifiId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiagnosisTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var now = START
    /** Time since the phone started, which no setting of the clock changes. */
    private var uptime = 1_000_000L
    private var boot = 1
    private var batteryAsked = 0
    private val battery = { batteryAsked++; 77 }
    private fun diagnosis(limit: Int = Diagnosis.LIMIT, segment: Int = Diagnosis.SEGMENT) =
        Diagnosis(app, { now }, battery, limit, segment, { uptime }, { boot })

    /** Time passes: the clock and the running phone alike. */
    private fun pass(millis: Long) {
        now += millis
        uptime += millis
    }

    private fun restart(off: Long = 60_000) {
        now += off
        uptime = 30_000
        boot++
    }

    @Before
    fun empty() = diagnosis().clear()

    private val orders = mutableListOf<Effect>()

    private fun runtime(diagnosis: Diagnosis) = TrackingRuntime(
        StateStore(app), TrackingEngine(TrackingConfig()), { orders += it }, { orders += it }, diagnosis::observe,
    )

    private fun Diagnosis.lines(): List<String> {
        seal()
        return sealed().flatMap { it.readLines() }
    }

    private fun Diagnosis.entries(): List<JsonObject> = lines().map { Json.parseToJsonElement(it).jsonObject }
    private fun JsonObject.text(name: String) = this[name]?.jsonPrimitive?.content
    private fun List<JsonObject>.of(type: String) = filter { it.text("type") == type }

    private fun fix(meters: Double, at: Long, accuracy: Float = 10f, speed: Float? = null) =
        Event.NewFix(Places.fix(meters, accuracy, at, speed).copy(provider = "fused"))

    /** At home in the wifi, then away on foot and back. */
    private fun day(runtime: TrackingRuntime) = with(runtime) {
        dispatch(Event.PlacesChanged(listOf(Places.home()), START))
        dispatch(Event.SharingOn(START))
        dispatch(Event.WifiConnected(Places.homeWifi, START + 1_000))
        dispatch(fix(0.0, START + 2_000))
        dispatch(Event.WifiLost(START + 60_000))
        dispatch(fix(20.0, START + 61_000))
        dispatch(fix(400.0, START + 90_000, speed = 1.5f))
        dispatch(Event.MotionStarted(vehicle = false, at = START + 91_000))
        dispatch(fix(500.0, START + 100_000, accuracy = 900f))
        dispatch(Event.LeftGeofence(START + 110_000))
        dispatch(Event.TimerFired(START + 120_000))
        dispatch(Event.SharingOff(START + 130_000))
        dispatch(fix(600.0, START + 140_000))
    }

    @Test
    fun `off as long as nobody switched it on, and then it costs nothing`() {
        val diagnosis = diagnosis()
        day(runtime(diagnosis))
        diagnosis.serviceStarted()

        assertFalse(diagnosis.active)
        assertNull(diagnosis.until)
        assertEquals(0L, diagnosis.pendingBytes())
        assertEquals(0, batteryAsked)
    }

    @Test
    fun `recording changes nothing about the tracking`() {
        day(runtime(diagnosis()))
        val without = orders.toList()
        orders.clear()
        StateStore(app).save(de.pnientiedt.owncircle.tracking.TrackingState())

        day(runtime(diagnosis().apply { start() }))

        assertEquals(without, orders)
    }

    @Test
    fun `every reading says whether it was reported, and if not why`() {
        val diagnosis = diagnosis().apply { start() }
        day(runtime(diagnosis))

        val fixes = diagnosis.entries().of("fix")
        val verdicts = fixes.map { it.getValue("reported").jsonPrimitive.boolean to it.text("reason") }
        assertEquals(
            listOf(
                false to "wifiPlace",
                false to "check",
                true to null,
                false to "coarse",
                false to "notSharing",
            ),
            verdicts,
        )
        // The reading as Android delivered it, also an inaccurate one.
        val away = fixes[2]
        assertEquals(START + 90_000, away.getValue("t").jsonPrimitive.long)
        assertEquals(Places.fix(400.0).lat, away.text("lat")!!.toDouble(), 1e-9)
        assertEquals(Places.LON, away.text("lon")!!.toDouble(), 1e-9)
        assertEquals("10.0", away.text("acc"))
        assertEquals("1.5", away.text("speed"))
        assertEquals("fused", away.text("provider"))
        // The mode the reading was taken in, not the one that follows from it.
        assertEquals("CHECK", away.text("gps"))
        assertEquals("77", away.text("battery"))
        assertEquals("900.0", fixes[3].text("acc"))
        assertEquals("onFoot", fixes[3].text("motion"))
    }

    @Test
    fun `wifi, places, motion and the rest are recorded as they happen`() {
        val diagnosis = diagnosis().apply { start() }
        day(runtime(diagnosis))
        val entries = diagnosis.entries()

        val header = entries.first()
        assertEquals("header", header.text("type"))
        assertEquals(BuildConfig.VERSION_NAME, header.text("app"))
        assertEquals(android.os.Build.VERSION.RELEASE, header.text("android"))
        assertEquals(android.os.Build.MODEL, header.text("model"))

        val wifi = entries.of("wifi")
        assertEquals(listOf("true", "false"), wifi.map { it.text("connected") })
        assertEquals("true", wifi.first().text("known"))
        assertEquals(listOf(listOf("home"), emptyList()), entries.of("place").map { place ->
            place.getValue("places").jsonArray.map { it.jsonPrimitive.content }
        }.take(2))
        assertEquals("false", entries.of("motion").single().text("vehicle"))
        assertEquals(1, entries.of("geofence").size)
        assertEquals(1, entries.of("timer").size)
        assertEquals(listOf("true", "false"), entries.of("sharing").map { it.text("on") })
    }

    @Test
    fun `never a network name, an access point, a place name or a position while nothing was measured`() {
        val wifi = WifiId("Geheimnetz-Meier", "de:ad:be:ef:00:01")
        val home = Places.home().copy(
            name = "Haus Meier",
            wifis = listOf(de.pnientiedt.owncircle.tracking.PlaceWifi(wifi.ssid, listOf(wifi.bssid))),
        )
        val diagnosis = diagnosis().apply { start() }
        with(runtime(diagnosis)) {
            dispatch(Event.PlacesChanged(listOf(home), START))
            dispatch(Event.SharingOn(START))
            dispatch(Event.WifiConnected(wifi, START + 1))
            // An access point not yet known is learned: still no name of it in the recording.
            dispatch(fix(0.0, START + 2))
            dispatch(Event.WifiConnected(wifi.copy(bssid = "de:ad:be:ef:00:02"), START + 3))
            dispatch(Event.PlacesChanged(listOf(home.copy(name = "Haus Müller")), START + 4))
            dispatch(Event.WifiLost(START + 5))
        }

        val all = diagnosis.lines().joinToString("\n")
        for (secret in listOf("Geheimnetz", "de:ad:be", "DE:AD:BE", "Meier", "Müller", "ssid", "@")) {
            assertFalse(secret, all.contains(secret))
        }
        // Only these fields exist, so nothing else can slip in.
        val allowed = setOf(
            "t", "type", "battery", "lat", "lon", "acc", "speed", "provider", "mock", "gps", "motion", "places",
            "reported", "reason", "connected", "known", "vehicle", "on", "app", "android", "model",
        )
        assertEquals(emptySet<String>(), diagnosis.entries().flatMap { it.keys }.toSet() - allowed)
    }

    @Test
    fun `ends by itself after three days and says when`() {
        val diagnosis = diagnosis()
        diagnosis.start()
        assertEquals(START + THREE_DAYS, diagnosis.until)
        assertNull(diagnosis.endedByItself)

        pass(THREE_DAYS - 1)
        assertTrue(diagnosis.active)
        pass(1)
        assertFalse(diagnosis.active)
        assertNull(diagnosis.until)
        assertEquals(START + THREE_DAYS, diagnosis.endedByItself)
        // Still so for a new process, and nothing more is recorded.
        val later = diagnosis()
        day(runtime(later))
        assertEquals(START + THREE_DAYS, later.endedByItself)
        assertEquals(0L, later.pendingBytes())

        later.start()
        assertTrue(later.active)
        assertNull(later.endedByItself)
        later.stop()
        assertFalse(later.active)
        assertNull(later.endedByItself)
    }

    @Test
    fun `a clock set back a little, as the network time does, does not end it`() {
        val diagnosis = diagnosis().apply { start() }

        now -= 1
        assertTrue(diagnosis.active)
        pass(1_000)
        now -= 90_000
        assertTrue(diagnosis.active)
        assertNull(diagnosis.endedByItself)
        // What is left stays the same: three days of real time, shown in the time of the clock.
        assertEquals(now + THREE_DAYS - 1_000, diagnosis.until)
    }

    @Test
    fun `a clock changed by days does not make it run longer or shorter than three days`() {
        for (change in listOf(-THREE_DAYS, THREE_DAYS * 10)) {
            val diagnosis = diagnosis().apply { start() }
            now += change

            pass(THREE_DAYS - 1)
            assertTrue(diagnosis.active)
            pass(1)
            assertFalse(diagnosis.active)
        }
    }

    @Test
    fun `after a restart the time the phone was off counts too`() {
        val diagnosis = diagnosis().apply { start() }
        pass(60_000)
        assertTrue(diagnosis.active)

        restart(off = THREE_DAYS - 120_000)
        assertTrue(diagnosis.active)
        pass(60_000)
        assertFalse(diagnosis.active)
    }

    @Test
    fun `a restart with a wrong clock does not give it three days anew`() {
        val diagnosis = diagnosis().apply { start() }
        pass(THREE_DAYS - 60_000)
        assertTrue(diagnosis.active)

        restart()
        now = START - THREE_DAYS
        assertTrue(diagnosis.active)
        pass(60_000)
        assertFalse(diagnosis.active)
    }

    @Test
    fun `a line cut off while writing is the only one lost`() {
        val diagnosis = diagnosis().apply { start() }
        diagnosis.serviceStarted()
        // The phone died in the middle of the next line.
        app.filesDir.resolve("diagnosis").listFiles()!!.single().appendText("""{"t":1800000000001,"type":"fi""")
        pass(10)
        diagnosis.serviceStarted()
        diagnosis.seal()

        val lines = diagnosis.sealed().flatMap { String(diagnosis.read(it)!!).trimEnd('\n').split('\n') }

        val types = lines.map { Json.parseToJsonElement(it).jsonObject.text("type") }
        assertEquals(listOf("header", "service", "service"), types)
    }

    @Test
    fun `a header cut off while writing is written anew`() {
        for (left in listOf("", """{"t":1800000000000,"type":"head""")) {
            val diagnosis = diagnosis().apply { clear(); start() }
            diagnosis.serviceStarted()
            // The phone died while the part was begun.
            app.filesDir.resolve("diagnosis").listFiles()!!.single().writeText(left)

            diagnosis.serviceStarted()

            val types = diagnosis.entries().map { it.text("type") }
            assertEquals(listOf("header", "service"), types)
        }
    }

    @Test
    fun `keeps at most its limit, the oldest goes first`() {
        val diagnosis = diagnosis(limit = 4_000, segment = 1_000).apply { start() }
        val runtime = runtime(diagnosis)
        runtime.dispatch(Event.SharingOn(START))
        for (i in 1..200) runtime.dispatch(fix(i.toDouble(), START + i * 1_000L))

        assertTrue(diagnosis.pendingBytes() <= 4_000)
        assertTrue(diagnosis.pendingBytes() > 2_000)
        val entries = diagnosis.entries()
        assertEquals(START + 200_000, entries.of("fix").last().getValue("t").jsonPrimitive.long)
        assertTrue(entries.of("fix").first().getValue("t").jsonPrimitive.long > START + 100_000)
        // Every part says what it was recorded with, and none is longer than allowed.
        for (part in diagnosis.sealed()) {
            assertTrue(part.readLines().first().contains("\"header\""))
            assertTrue(part.length() <= 1_000)
        }
    }

    @Test
    fun `a recording that fails does not break the tracking`() {
        val diagnosis = Diagnosis(app, { now }, { error("no battery service") })
        diagnosis.start()

        day(runtime(diagnosis))

        assertFalse(StateStore(app).load().sharing)
        assertTrue(orders.any { it is Effect.Report })
    }

    @Test
    fun `clearing removes everything and switches off`() {
        val diagnosis = diagnosis().apply { start() }
        day(runtime(diagnosis))

        diagnosis.clear()

        assertFalse(diagnosis.active)
        assertNull(diagnosis.endedByItself)
        assertEquals(0L, diagnosis.pendingBytes())
        assertFalse(app.filesDir.resolve("diagnosis").listFiles().orEmpty().any())
    }

    private companion object {
        const val START = 1_800_000_000_000L
        const val THREE_DAYS = 3 * 24 * 60 * 60_000L
    }
}
