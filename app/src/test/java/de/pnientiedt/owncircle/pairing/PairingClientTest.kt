package de.pnientiedt.owncircle.pairing

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket

/** The client against a server on this machine; the parser would not accept such an address. */
class PairingClientTest {
    private val server = MockWebServer()
    private var vpn = false
    private var inWifi = true
    private var bind: (Socket) -> Unit = {}
    private val client = PairingClient(
        { Wifi(vpn) { bind(it) }.takeIf { inWifi } },
        connectMillis = 1_000,
        answerMillis = 1_000,
    )

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.shutdown()

    private fun target() = PairingTarget("127.0.0.1", server.port)

    /** A port on which nothing listens. */
    private fun closed() = PairingTarget("127.0.0.1", ServerSocket(0).use { it.localPort })

    private fun deliver(vararg targets: PairingTarget) = runBlocking {
        client.deliver(PairingCode(Vector.key, targets.toList()), Vector.SERVER_URL, Vector.adapterKey)
    }

    @Test
    fun `the sealed values are posted as plain text`() {
        server.enqueue(MockResponse().setResponseCode(204))

        assertEquals(Handover.PAIRED, deliver(target()))

        val request = server.takeRequest()
        assertEquals("POST /pair HTTP/1.1", request.requestLine)
        assertEquals("text/plain", request.getHeader("Content-Type"))
        val body = request.body.readUtf8()
        assertEquals(Vector.BODY.length, body.length)
        assertEquals(request.getHeader("Content-Length"), body.length.toString())
    }

    @Test
    fun `any other answer than 204 is a refusal`() {
        listOf(200, 302, 400, 404, 500).forEach {
            server.enqueue(MockResponse().setResponseCode(it).addHeader("Location", "/pair"))

            assertEquals("$it", Handover.REFUSED, deliver(target()))
        }
        assertEquals(5, server.requestCount)
    }

    @Test
    fun `the first address that can be reached gets the values, and only that one`() {
        server.enqueue(MockResponse().setResponseCode(400))

        assertEquals(Handover.REFUSED, deliver(closed(), target(), target()))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `no address can be reached`() {
        assertEquals(Handover.UNREACHABLE, deliver(closed(), closed()))
    }

    @Test
    fun `without an answer nothing is confirmed`() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        assertEquals(Handover.UNCONFIRMED, deliver(target()))
    }

    @Test
    fun `a connection that is dropped confirms nothing`() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))

        assertEquals(Handover.UNCONFIRMED, deliver(target()))
    }

    @Test
    fun `without Wi-Fi nothing is sent`() {
        inWifi = false

        assertEquals(Handover.NO_WIFI, deliver(target()))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `every socket is bound to the Wi-Fi before it connects`() {
        val connected = mutableListOf<Boolean>()
        bind = { connected += it.isConnected }
        server.enqueue(MockResponse().setResponseCode(204))

        assertEquals(Handover.PAIRED, deliver(closed(), target()))
        assertEquals(listOf(false, false), connected)
    }

    @Test
    fun `a VPN that cannot be bypassed is named, and nothing is sent`() {
        vpn = true
        bind = { throw IOException("Binding socket to network 100 failed: EPERM (Operation not permitted)") }

        assertEquals(Handover.VPN_BLOCKED, deliver(target()))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a socket that cannot be bound is never used without the Wi-Fi`() {
        bind = { throw IOException("Binding socket to network 100 failed: ENONET") }

        assertEquals(Handover.UNREACHABLE, deliver(target()))
        assertEquals(0, server.requestCount)
    }
}
