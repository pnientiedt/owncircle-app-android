package de.pnientiedt.owncircle.pairing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket

/** What became of the values: only [PAIRED] means that the adapter has them. */
enum class Handover { PAIRED, UNREACHABLE, REFUSED, UNCONFIRMED, NO_WIFI, VPN_BLOCKED }

/** The Wi-Fi the phone is in: [bind] sends a socket through it, past mobile data and a VPN. */
class Wifi(val vpn: Boolean, val bind: (Socket) -> Unit)

private const val MAX_STATUS_LINE = 200
private val PAIRED_LINE = Regex("""HTTP/1\.[01] 204( .*)?""")

/**
 * Hands the values to the adapter in the home network, over plain HTTP: the body is encrypted. It speaks
 * HTTP on a socket of its own, so that unencrypted traffic stays forbidden for the rest of the app
 * (Android cannot allow it for private addresses only). It goes to nothing but the targets of a code
 * and follows no redirect. It only ever goes through the Wi-Fi: without one nothing is sent, as the same
 * private address is somebody else in a mobile or VPN network.
 */
class PairingClient(
    private val wifi: () -> Wifi?,
    private val connectMillis: Int = 3_000, private val answerMillis: Int = 15_000,
) {
    suspend fun deliver(code: PairingCode, serverUrl: String, adapterKey: String): Handover =
        withContext(Dispatchers.IO) {
            val home = wifi() ?: return@withContext Handover.NO_WIFI
            val body = code.seal(serverUrl, adapterKey)
            for (target in code.targets) {
                Socket(Proxy.NO_PROXY).use { socket ->
                    val reached = try {
                        // Before connecting; a socket that cannot be bound is not used at all.
                        home.bind(socket)
                        socket.connect(InetSocketAddress(target.host, target.port), connectMillis)
                        true
                    } catch (e: IOException) {
                        // Android answers like this if the VPN does not let an app past it.
                        if (home.vpn && "EPERM" in e.message.orEmpty()) return@withContext Handover.VPN_BLOCKED
                        false
                    }
                    // Only the first address that can be reached gets the values.
                    if (reached) return@withContext post(socket, target, body)
                }
            }
            Handover.UNREACHABLE
        }

    private fun post(socket: Socket, target: PairingTarget, body: String): Handover = try {
        // In one piece: the adapter cuts off a request that is slow to arrive.
        val request = "POST /pair HTTP/1.1\r\n" +
            "Host: ${target.host}:${target.port}\r\n" +
            "Content-Type: text/plain\r\n" +
            "Content-Length: ${body.length}\r\n" +
            "Connection: close\r\n\r\n" +
            body
        socket.getOutputStream().write(request.toByteArray(Charsets.US_ASCII))
        val status = statusLine(socket)
        when {
            status == null -> Handover.UNCONFIRMED
            PAIRED_LINE.matches(status) -> Handover.PAIRED
            else -> Handover.REFUSED
        }
    } catch (e: IOException) {
        Handover.UNCONFIRMED
    }

    /** The first line of the answer; null if it does not arrive completely and in time. */
    private fun statusLine(socket: Socket): String? {
        val end = System.nanoTime() + answerMillis * 1_000_000L
        val line = StringBuilder()
        val input = socket.getInputStream()
        while (line.length < MAX_STATUS_LINE) {
            val left = (end - System.nanoTime()) / 1_000_000
            if (left <= 0) return null
            socket.soTimeout = left.toInt().coerceAtLeast(1)
            when (val next = input.read()) {
                -1 -> return null
                '\n'.code -> return line.toString().trimEnd('\r')
                else -> line.append(next.toChar())
            }
        }
        return null
    }
}
