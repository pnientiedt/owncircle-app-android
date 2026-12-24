package de.pnientiedt.owncircle.report

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.api.ApiClient
import de.pnientiedt.owncircle.tracking.Effect
import de.pnientiedt.owncircle.tracking.Place
import de.pnientiedt.owncircle.tracking.Places
import de.pnientiedt.owncircle.tracking.Position
import de.pnientiedt.owncircle.tracking.WifiId
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class ReportSenderTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer()
    private val queue = ReportQueue(app, 10_000, battery = { 80 })
    private val store = DeviceStore(app)
    private val places = mutableListOf<List<Place>>()
    private var placesArrive = true

    private class Request(val method: String, val path: String, val auth: String?, val body: String) {
        val ids get() = Json.parseToJsonElement(body).jsonObject.getValue("reports").jsonArray
            .map { it.jsonObject.getValue("id").jsonPrimitive.content }
    }

    private val requests = mutableListOf<Request>()

    /** Answers per request; the default accepts everything. */
    private var answer: (Request) -> MockResponse = { ok() }

    private fun ok(version: String = "v1") = MockResponse().setBody("""{"placesVersion":"$version","places":[]}""")
    private fun status(code: Int) = MockResponse().setResponseCode(code).setBody("""{"error":"x"}""")

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val seen = Request(request.method!!, request.path!!, request.getHeader("Authorization"), request.body.readUtf8())
                synchronized(requests) { requests += seen }
                return answer(seen)
            }
        }
        server.start()
        store.saveKey("k1", "ocd_test")
        store.placesVersion = "v1"
    }

    @After
    fun stop() {
        server.shutdown()
        queue.close()
    }

    private fun sender(timeoutMillis: Long = 5_000) = ReportSender(
        queue,
        ApiClient(
            // By address: "localhost" also resolves to ::1, where nothing listens.
            server.url("/").newBuilder().host("127.0.0.1").build().toString(),
            OkHttpClient.Builder().callTimeout(timeoutMillis, TimeUnit.MILLISECONDS).retryOnConnectionFailure(false).build(),
        ),
        store,
        clock = { 123_456 },
        onPlaces = { places += it; placesArrive },
    )

    private fun add(vararg times: Long) = times.forEach {
        queue.add(Effect.Report(Position(10.0, 20.0, 5f), emptySet(), true, it))
    }

    private fun flush(sender: ReportSender = sender()) = runBlocking { sender.flush() }

    private val positions get() = requests.filter { it.path == "/v1/positions" }

    @Test
    fun `the newest report goes first and alone, then the rest`() {
        add(1, 2, 3)
        val ids = queue.oldest(3).map { it.id }

        assertEquals(FlushResult.Done, flush())

        assertEquals(listOf(listOf(ids[2]), ids.take(2)), positions.map { it.ids })
        assertEquals("Device ocd_test", positions[0].auth)
        assertEquals(0, queue.count())
        assertEquals(3L, store.lastConfirmed)
    }

    @Test
    fun `250 reports go in batches of at most 100 and are removed only after a 200`() {
        add(*LongArray(250) { it + 1L })
        val waiting = mutableListOf<Int>()
        answer = { waiting += queue.count(); ok() }

        assertEquals(FlushResult.Done, flush())

        assertEquals(listOf(1, 100, 100, 49), positions.map { it.ids.size })
        assertEquals(listOf(250, 249, 149, 49), waiting)
        assertEquals(0, queue.count())
    }

    @Test
    fun `a request without answer keeps the report and sends the same id again`() {
        add(1)
        val sender = sender()
        answer = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) }
        assertEquals(FlushResult.Retry(10_000), flush(sender))
        assertEquals(1, queue.count())

        answer = { ok() }
        assertEquals(FlushResult.Done, flush(sender))

        assertEquals(positions.first().ids, positions.last().ids)
        assertEquals(0, queue.count())
    }

    @Test
    fun `a rejected batch is sent one by one and only the rejected report is dropped`() {
        add(1, 2, 3, 4)
        val bad = queue.oldest(2)[1].id
        answer = { if (bad in it.ids) status(400) else ok() }

        assertEquals(FlushResult.Done, flush())

        assertEquals(listOf(1, 3, 1, 1, 1), positions.map { it.ids.size })
        assertEquals(0, queue.count())
    }

    @Test
    fun `a rejected newest report does not block the others`() {
        add(1, 2, 3)
        val bad = queue.newest()!!.id
        answer = { if (bad in it.ids) status(400) else ok() }

        assertEquals(FlushResult.Done, flush())

        assertEquals(0, queue.count())
        assertEquals(2L, store.lastConfirmed)
    }

    @Test
    fun `401 blocks all sending until a new key is stored`() {
        add(1, 2)
        val sender = sender()
        answer = { status(401) }

        assertEquals(FlushResult.Blocked, flush(sender))
        add(3)
        assertEquals(FlushResult.Blocked, flush(sender))
        assertEquals(1, requests.size)
        assertEquals(3, queue.count())

        store.saveKey("k2", "ocd_new")
        answer = { ok() }
        assertEquals(FlushResult.Done, flush(sender))
        assertEquals("Device ocd_new", requests.last().auth)
    }

    @Test
    fun `server errors wait twice as long each time up to 900 seconds`() {
        add(1)
        val sender = sender()
        answer = { status(500) }

        val waits = (1..9).map { (flush(sender) as FlushResult.Retry).afterMs / 1_000 }

        assertEquals(listOf(10L, 20, 40, 80, 160, 320, 640, 900, 900), waits)
        assertEquals(1, queue.count())
    }

    @Test
    fun `a success starts the waiting times over`() {
        add(1)
        val sender = sender()
        answer = { status(500) }
        flush(sender)
        flush(sender)
        answer = { ok() }
        flush(sender)

        add(2)
        answer = { status(500) }

        assertEquals(FlushResult.Retry(10_000), flush(sender))
    }

    @Test
    fun `a timeout is retried`() {
        add(1)
        answer = { ok().setHeadersDelay(2, TimeUnit.SECONDS) }

        assertEquals(FlushResult.Retry(10_000), flush(sender(timeoutMillis = 200)))
        assertEquals(1, queue.count())
    }

    @Test
    fun `without a key nothing is sent`() {
        store.clear()
        add(1)

        assertEquals(FlushResult.NotRegistered, flush())

        assertEquals(0, requests.size)
        assertEquals(1, queue.count())
    }

    @Test
    fun `two flushes at once send every report once`() {
        add(1, 2, 3)
        val sender = sender()

        runBlocking { listOf(async { sender.flush() }, async { sender.flush() }).awaitAll() }

        assertEquals(3, positions.sumOf { it.ids.size })
    }

    private val placesJson = """{"placesVersion":"v2","places":[{"id":"home","circleId":"c1","name":"Home",
        "lat":10.0,"lon":20.0,"radius":100,"home":true,"wifis":[{"ssid":"HomeNet","bssids":["aa:00:00:00:00:01"]}]}]}"""

    @Test
    fun `a changed places version loads the places once`() {
        add(1, 2)
        answer = { if (it.path == "/v1/device/places") MockResponse().setBody(placesJson) else ok("v2") }

        flush()
        add(3)
        flush()

        assertEquals(listOf(listOf(Places.home().copy(home = true))), places)
        assertEquals("v2", store.placesVersion)
        assertEquals(1, requests.count { it.path == "/v1/device/places" })
    }

    @Test
    fun `places that could not be loaded are asked for again`() {
        add(1)
        val sender = sender()
        answer = { if (it.path == "/v1/device/places") status(500) else ok("v2") }
        flush(sender)
        assertEquals("v1", store.placesVersion)

        answer = { if (it.path == "/v1/device/places") MockResponse().setBody(placesJson) else ok("v2") }
        add(2)
        flush(sender)

        assertEquals(1, places.size)
    }

    @Test
    fun `places that did not reach the tracking are not taken as loaded`() {
        add(1)
        val sender = sender()
        answer = { if (it.path == "/v1/device/places") MockResponse().setBody(placesJson) else ok("v2") }
        placesArrive = false
        flush(sender)
        assertEquals("v1", store.placesVersion)

        placesArrive = true
        flush(sender)
        flush(sender)

        assertEquals("v2", store.placesVersion)
        assertEquals(2, places.size)
    }

    @Test
    fun `a refusal of the old key does not block a new one`() {
        add(1)
        val sender = sender()
        answer = {
            if (it.auth == "Device ocd_test") {
                // The new key is saved while the request with the old one is under way.
                store.saveKey("k2", "ocd_new")
                status(401)
            } else {
                ok()
            }
        }

        assertEquals(FlushResult.Retry(0), flush(sender))
        assertEquals(false, store.blocked)
        assertEquals(FlushResult.Done, flush(sender))
        assertEquals(0, queue.count())
    }

    @Test
    fun `nothing is sent while the sender is held back`() = runBlocking {
        add(1)
        val sender = sender()

        val waiting = sender.held {
            val flush = async(Dispatchers.IO) { sender.flush() }
            delay(200)
            assertEquals(0, requests.size)
            flush
        }

        assertEquals(FlushResult.Done, waiting.await())
        assertEquals(1, positions.size)
    }

    @Test
    fun `places can be refreshed without a report`() {
        store.placesVersion = null
        answer = { MockResponse().setBody(placesJson) }

        assertEquals(FlushResult.Done, flush())

        assertEquals("/v1/device/places", requests.single().path)
        assertEquals(1, places.size)
    }

    @Test
    fun `a learned access point is sent and kept until the backend has it`() {
        store.addBssid("c1", "home", WifiId("HomeNet", "bb:00:00:00:00:02"))
        val sender = sender()
        answer = { status(500) }
        flush(sender)

        answer = { MockResponse().setResponseCode(204) }
        flush(sender)
        flush(sender)

        assertEquals(2, requests.size)
        assertEquals("/v1/device/places/c1/home/bssids", requests.last().path)
        assertEquals("""{"ssid":"HomeNet","bssid":"bb:00:00:00:00:02"}""", requests.last().body)
    }

    @Test
    fun `an access point the backend refuses is not sent again`() {
        store.addBssid("c1", "home", WifiId("Other", "bb:00:00:00:00:02"))
        val sender = sender()
        answer = { status(409) }

        assertEquals(FlushResult.Done, flush(sender))
        flush(sender)

        assertEquals(1, requests.size)
    }

    @Test
    fun `access points noted at the same time are all kept`() {
        val threads = (0 until 8).map { thread ->
            Thread { repeat(25) { DeviceStore(app).addBssid("c1", "p$thread-$it", WifiId("HomeNet", "aa")) } }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }

        assertEquals(200, store.pendingBssids().size)
    }

    @Test
    fun `the key and the block survive a restart`() {
        store.blocked = true

        assertEquals("ocd_test", DeviceStore(app).key)
        assertEquals(true, DeviceStore(app).blocked)

        DeviceStore(app).clear()
        assertNull(DeviceStore(app).key)
    }
}
