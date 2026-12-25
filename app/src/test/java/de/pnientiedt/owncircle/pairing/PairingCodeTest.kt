package de.pnientiedt.owncircle.pairing

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PairingCodeTest {
    private fun u(url: String) = "&u=" + java.net.URLEncoder.encode(url, "UTF-8")

    private fun code(vararg urls: String, key: String = Vector.KEY) =
        "owncircle://pair?v=1" + urls.joinToString("") { u(it) } + "&k=$key"

    private fun valid(text: String) = (PairingCode.parse(text) as ScannedCode.Valid).code

    @Test
    fun `the body matches the test vector of the adapter`() {
        val code = PairingCode(Vector.key, emptyList())

        assertEquals(Vector.BODY, code.seal(Vector.SERVER_URL, Vector.adapterKey, Vector.nonce))
    }

    @Test
    fun `every body has a nonce of its own`() {
        val code = PairingCode(Vector.key, emptyList())

        assertNotEquals(
            code.seal(Vector.SERVER_URL, Vector.adapterKey),
            code.seal(Vector.SERVER_URL, Vector.adapterKey),
        )
    }

    @Test
    fun `a code of the adapter gives the key and the addresses in order`() {
        val code = valid(code("http://192.168.1.10:8097/pair", "http://10.0.0.2:80/pair", "http://172.31.255.1:65535/pair"))

        assertArrayEquals(Vector.key, code.key)
        assertEquals(
            listOf("192.168.1.10:8097", "10.0.0.2:80", "172.31.255.1:65535"),
            code.targets.map { "${it.host}:${it.port}" },
        )
    }

    @Test
    fun `addresses outside of the home network are refused`() {
        listOf(
            "http://8.8.8.8:8097/pair",
            "http://172.15.0.1:8097/pair",
            "http://172.32.0.1:8097/pair",
            "http://192.169.0.1:8097/pair",
            "http://100.64.0.1:8097/pair",
            "http://169.254.1.1:8097/pair",
            "http://127.0.0.1:8097/pair",
            "http://0.0.0.0:8097/pair",
            "http://iobroker.local:8097/pair",
            "http://192.168.1.10.example.com:8097/pair",
            "http://192.168.1.10@example.com:8097/pair",
            "http://example.com@192.168.1.10:8097/pair",
            "http://[fd00::1]:8097/pair",
            "http://192.168.001.010:8097/pair",
            "http://192.168.1.256:8097/pair",
            "http://3232235786:8097/pair",
        ).forEach { assertEquals(it, ScannedCode.NotLocal, PairingCode.parse(code(it))) }
    }

    @Test
    fun `one foreign address spoils the whole code`() {
        val text = code("http://192.168.1.10:8097/pair", "http://8.8.8.8:8097/pair")

        assertEquals(ScannedCode.NotLocal, PairingCode.parse(text))
    }

    @Test
    fun `anything that is not a code of the interface is refused`() {
        val url = "http://192.168.1.10:8097/pair"
        listOf(
            "",
            "hello",
            "https://example.com/pair?v=1${u(url)}&k=${Vector.KEY}",
            "owncircle://other?v=1${u(url)}&k=${Vector.KEY}",
            "owncircle://pair?v=2${u(url)}&k=${Vector.KEY}",
            "owncircle://pair?${u(url).drop(1)}&k=${Vector.KEY}",
            "owncircle://pair?v=1&v=1${u(url)}&k=${Vector.KEY}",
            "owncircle://pair?v=1&k=${Vector.KEY}",
            "owncircle://pair?v=1${u(url)}",
            code(url) + "&k=${Vector.KEY}",
            code(url) + "&x=1",
            code(url) + "#f",
            code(url, key = Vector.KEY.dropLast(1)),
            code(url, key = Vector.KEY + "A"),
            code(url, key = Vector.KEY.dropLast(1) + "="),
            code(url, key = Vector.KEY.dropLast(1) + "+"),
            code("https://192.168.1.10:8097/pair"),
            code("http://192.168.1.10/pair"),
            code("http://192.168.1.10:0/pair"),
            code("http://192.168.1.10:65536/pair"),
            code("http://192.168.1.10:8097/other"),
            code("http://192.168.1.10:8097/pair?x=1"),
            code("http://192.168.1.10:8097/pair\r\nX: y"),
            "owncircle://pair?v=1&u=%zz&k=${Vector.KEY}",
            code(*Array(17) { url }),
        ).forEach { assertEquals(it, ScannedCode.Unknown, PairingCode.parse(it)) }
    }
}
