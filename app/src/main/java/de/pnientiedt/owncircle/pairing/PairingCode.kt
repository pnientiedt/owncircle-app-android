package de.pnientiedt.owncircle.pairing

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val PREFIX = "owncircle://pair?"
private const val AAD = "owncircle-pair-v1"
private const val MAX_LENGTH = 2_000
private const val MAX_TARGETS = 16
private val KEY = Regex("[A-Za-z0-9_-]{43}")
private val TARGET = Regex("""http://([A-Za-z0-9.\-_@\[\]:]+):([0-9]{1,5})/pair""")
private val OCTET = Regex("0|[1-9][0-9]{0,2}")

/** An address the adapter listens on in the home network. */
class PairingTarget(val host: String, val port: Int)

/**
 * The content of the QR code of the ioBroker adapter. [key] is secret and only for this one pairing;
 * the class is no data class so that it cannot end up in a text by accident.
 */
class PairingCode(val key: ByteArray, val targets: List<PairingTarget>) {
    /** The body for the adapter: nonce, ciphertext and tag of AES-256-GCM, as base64url. */
    fun seal(serverUrl: String, adapterKey: String, nonce: ByteArray = randomNonce()): String {
        val plain = buildJsonObject {
            put("serverUrl", serverUrl)
            put("key", adapterKey)
        }.toString()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(AAD.toByteArray())
        return Base64.getUrlEncoder().withoutPadding().encodeToString(nonce + cipher.doFinal(plain.toByteArray()))
    }

    companion object {
        private fun randomNonce() = ByteArray(12).also { SecureRandom().nextBytes(it) }

        /** Takes only codes as the interface describes them, and only addresses of a home network. */
        fun parse(text: String): ScannedCode {
            if (text.length > MAX_LENGTH || !text.startsWith(PREFIX) || '#' in text) return ScannedCode.Unknown
            val parameters = text.removePrefix(PREFIX).split('&')
                .map { it.substringBefore('=') to it.substringAfter('=', "") }
            val values = parameters.groupBy({ it.first }, { it.second })
            if (values.keys != setOf("v", "u", "k") || values["v"] != listOf("1")) return ScannedCode.Unknown
            val key = values.getValue("k").singleOrNull()?.takeIf(KEY::matches) ?: return ScannedCode.Unknown
            val urls = values.getValue("u")
            if (urls.size > MAX_TARGETS) return ScannedCode.Unknown
            var foreign = false
            val targets = urls.map { encoded ->
                val url = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrNull() ?: return ScannedCode.Unknown
                val (host, port) = TARGET.matchEntire(url)?.destructured ?: return ScannedCode.Unknown
                if (port.toInt() !in 1..65_535) return ScannedCode.Unknown
                if (!isPrivate(host)) foreign = true
                PairingTarget(host, port.toInt())
            }
            if (foreign) return ScannedCode.NotLocal
            return ScannedCode.Valid(PairingCode(Base64.getUrlDecoder().decode(key), targets))
        }

        /** An IPv4 address of 10/8, 172.16/12 or 192.168/16, written the usual way; no names. */
        private fun isPrivate(host: String): Boolean {
            val parts = host.split('.')
            if (parts.size != 4 || !parts.all { OCTET.matches(it) && it.toInt() <= 255 }) return false
            val (first, second) = parts.map { it.toInt() }
            return first == 10 || (first == 172 && second in 16..31) || (first == 192 && second == 168)
        }
    }
}

sealed interface ScannedCode {
    class Valid(val code: PairingCode) : ScannedCode
    data object Unknown : ScannedCode
    data object NotLocal : ScannedCode
}
