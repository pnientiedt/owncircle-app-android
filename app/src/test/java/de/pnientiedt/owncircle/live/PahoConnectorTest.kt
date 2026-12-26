package de.pnientiedt.owncircle.live

import de.pnientiedt.owncircle.api.Stream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Just enough of an MQTT 3.1.1 broker: accepts, takes one subscription, sends one message. */
private class Broker(private val accept: Boolean = true, private val hold: CountDownLatch? = null) {
    val server = ServerSocket(0)
    val connects = LinkedBlockingQueue<String>()
    val topics = LinkedBlockingQueue<String>()
    val gone = CountDownLatch(1)

    private val worker = thread {
        runCatching {
            server.accept().use { socket ->
                val input = DataInputStream(socket.getInputStream())
                val output = socket.getOutputStream()
                while (true) {
                    val header = input.readUnsignedByte()
                    var length = 0
                    var shift = 0
                    do {
                        val digit = input.readUnsignedByte()
                        length += (digit and 127) shl shift
                        shift += 7
                    } while (digit and 128 != 0)
                    val body = ByteArray(length).also { input.readFully(it) }
                    when (header shr 4) {
                        1 -> {
                            connects += String(body, Charsets.ISO_8859_1)
                            hold?.await(5, TimeUnit.SECONDS)
                            output.write(byteArrayOf(0x20, 2, 0, if (accept) 0 else 5))
                        }
                        8 -> {
                            val name = String(body, 4, ((body[2].toInt() shl 8) or (body[3].toInt() and 255)))
                            topics += name
                            output.write(byteArrayOf(0x90.toByte(), 3, body[0], body[1], 1))
                            val payload = "hello".toByteArray()
                            val topic = name.toByteArray()
                            output.write(byteArrayOf(0x30, (2 + topic.size + payload.size).toByte(), 0, topic.size.toByte()))
                            output.write(topic)
                            output.write(payload)
                        }
                        14 -> return@use
                    }
                    output.flush()
                }
            }
        }
        gone.countDown()
    }
}

class PahoConnectorTest {
    private val brokers = mutableListOf<Broker>()

    @After
    fun stop() = brokers.forEach { it.server.close() }

    private fun broker(accept: Boolean = true, hold: CountDownLatch? = null) = Broker(accept, hold).also { brokers += it }

    private val stream = Stream("host.example", "auth", "circles/c", "client-7", "user-7", "word-7", 0)

    private fun connector(broker: Broker) = PahoConnector { "tcp://127.0.0.1:${broker.server.localPort}" }

    @Test
    fun `the production address is MQTT over websocket on port 443`() {
        assertEquals("wss://host.example:443/mqtt", webSocketAddress(stream))
    }

    @Test
    fun `it signs in with the access, subscribes and hands on the messages`() = runBlocking {
        val broker = broker()
        val messages = LinkedBlockingQueue<String>()

        val connection = connector(broker).connect(stream, { messages += it }, {})

        val connect = broker.connects.poll(2, TimeUnit.SECONDS)!!
        listOf("MQTT", "client-7", "user-7", "word-7").forEach { assertTrue(it, it in connect) }
        assertEquals("circles/c", broker.topics.poll(2, TimeUnit.SECONDS))
        assertEquals("hello", messages.poll(2, TimeUnit.SECONDS))
        connection.close()
        assertTrue(broker.gone.await(3, TimeUnit.SECONDS))
    }

    @Test
    fun `a refused connection fails`() {
        val broker = broker(accept = false)

        assertThrows(Exception::class.java) { runBlocking { connector(broker).connect(stream, {}, {}) } }
    }

    @Test
    fun `cancelled while connecting, the connection is closed again`() = runBlocking {
        val hold = CountDownLatch(1)
        val broker = broker(hold = hold)
        val connecting = launch(Dispatchers.Default) { connector(broker).connect(stream, {}, {}) }
        assertTrue(broker.connects.poll(2, TimeUnit.SECONDS) != null)

        connecting.cancel()
        hold.countDown()
        connecting.join()

        assertTrue("still connected", broker.gone.await(3, TimeUnit.SECONDS))
    }
}
