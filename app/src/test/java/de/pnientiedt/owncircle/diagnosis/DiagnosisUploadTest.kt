package de.pnientiedt.owncircle.diagnosis

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.api.ApiClient
import de.pnientiedt.owncircle.tracking.Event
import de.pnientiedt.owncircle.tracking.TrackingState
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.zip.GZIPInputStream

@RunWith(RobolectricTestRunner::class)
class DiagnosisUploadTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer()
    private val store = DeviceStore(app)
    private var now = 1_800_000_000_000L
    private var wifi = true
    private val diagnosis = Diagnosis(app, { now }, { 50 }, segmentBytes = 600)

    private class Request(val path: String, val auth: String?, val type: String?, val text: String)

    private val requests = mutableListOf<Request>()
    private var answer: (Request) -> MockResponse = { MockResponse().setResponseCode(204) }

    private fun status(code: Int) = MockResponse().setResponseCode(code).setBody("""{"error":"x"}""")

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val text = GZIPInputStream(request.body.clone().inputStream()).bufferedReader().readText()
                val taken = Request(request.path!!, request.getHeader("Authorization"), request.getHeader("Content-Type"), text)
                synchronized(requests) { requests += taken }
                return answer(taken)
            }
        }
        server.start()
        store.saveKey("k1", "ocd_mine")
        diagnosis.clear()
        diagnosis.start()
    }

    @After
    fun stop() = server.shutdown()

    private val upload by lazy {
        DiagnosisUpload(diagnosis, ApiClient(server.url("/").toString(), OkHttpClient()), store, { wifi }, { now })
    }

    private fun record(count: Int) = repeat(count) {
        diagnosis.observe(TrackingState(sharing = true), Event.LeftGeofence(now + it), TrackingState(sharing = true), emptyList())
    }

    @Test
    fun `sends everything packed with the key of the phone and removes it`() = runBlocking {
        record(20)

        assertEquals(SendResult.SENT, upload.send())

        assertTrue(requests.size > 1)
        assertEquals(setOf("/v1/device/diagnostics"), requests.map { it.path }.toSet())
        assertEquals("Device ocd_mine", requests.first().auth)
        assertEquals("application/gzip", requests.first().type)
        assertEquals(20, requests.sumOf { r -> r.text.lines().count { it.contains("\"geofence\"") } })
        assertEquals(0L, diagnosis.pendingBytes())
        assertEquals(SendResult.NOTHING, upload.send())
    }

    @Test
    fun `without a network it stays on the phone`() = runBlocking {
        record(3)
        val pending = diagnosis.pendingBytes()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)
        }

        assertEquals(SendResult.OFFLINE, upload.send())

        assertEquals(pending, diagnosis.pendingBytes())
    }

    @Test
    fun `attempts that fail do not cut the recording into ever more parts`() = runBlocking {
        answer = { status(500) }

        repeat(5) {
            record(1)
            assertEquals(SendResult.FAILED, upload.send())
        }

        assertEquals(1, diagnosis.sealed().size)
        answer = { MockResponse().setResponseCode(204) }
        requests.clear()
        assertEquals(SendResult.SENT, upload.send())
        assertEquals(2, requests.size)
        assertEquals(5, requests.sumOf { r -> r.text.lines().count { it.contains("\"geofence\"") } })
        assertEquals(0L, diagnosis.pendingBytes())
    }

    @Test
    fun `a limit of the server or another refusal keeps the recording`() = runBlocking {
        record(3)
        val pending = diagnosis.pendingBytes()

        answer = { status(429) }
        assertEquals(SendResult.LIMIT, upload.send())
        answer = { status(500) }
        assertEquals(SendResult.FAILED, upload.send())
        answer = { status(401) }
        assertEquals(SendResult.FAILED, upload.send())

        assertEquals(pending, diagnosis.pendingBytes())
    }

    @Test
    fun `a part the server will never take is given up, the others still go`() = runBlocking {
        record(20)
        var first = true
        answer = { if (first) status(400).also { first = false } else MockResponse().setResponseCode(204) }

        assertEquals(SendResult.SENT, upload.send())

        assertEquals(0L, diagnosis.pendingBytes())
    }

    @Test
    fun `without a key of the phone nothing is sent`() = runBlocking {
        record(3)
        store.clear()

        assertEquals(SendResult.NOT_REGISTERED, upload.send())

        assertTrue(requests.isEmpty())
    }

    @Test
    fun `another account on the phone stops a running upload`() = runBlocking {
        record(20)
        answer = { store.saveKey("k2", "ocd_other"); MockResponse().setResponseCode(204) }

        upload.send()

        assertEquals(listOf("Device ocd_mine"), requests.map { it.auth })
    }

    @Test
    fun `two at once send every part once`() = runBlocking {
        record(20)

        listOf(async { upload.send() }, async { upload.send() }).awaitAll()

        assertEquals(20, requests.sumOf { r -> r.text.lines().count { it.contains("\"geofence\"") } })
    }

    @Test
    fun `by itself only in wifi, at most once an hour or when the network changes`() = runBlocking {
        wifi = false
        record(1)
        assertNull(upload.auto())
        assertNull(upload.auto(networkChanged = true))

        wifi = true
        assertEquals(SendResult.SENT, upload.auto())
        record(1)
        now += 59 * 60_000
        assertNull(upload.auto())
        assertEquals(SendResult.SENT, upload.auto(networkChanged = true))
        record(1)
        now += 60 * 60_000
        assertEquals(SendResult.SENT, upload.auto())
        // Nothing waits: nothing is asked of the network.
        assertNull(upload.auto(networkChanged = true))
        // What is left after switching off goes out as well.
        record(1)
        diagnosis.stop()
        assertEquals(SendResult.SENT, upload.auto(networkChanged = true))
    }

    @Test
    fun `send now does not wait for wifi`() = runBlocking {
        wifi = false
        record(1)

        assertEquals(SendResult.SENT, upload.send())
    }
}
