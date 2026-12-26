package de.pnientiedt.owncircle.account

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

// The 3072 bit group of RFC 5054, which Cognito uses.
private val N = BigInteger(
    "FFFFFFFFFFFFFFFFC90FDAA22168C234C4C6628B80DC1CD129024E088A67CC74020BBEA63B139B22514A08798E3404DD" +
        "EF9519B3CD3A431B302B0A6DF25F14374FE1356D6D51C245E485B576625E7EC6F44C42E9A637ED6B0BFF5CB6F406B7ED" +
        "EE386BFB5A899FA5AE9F24117C4B1FE649286651ECE45B3DC2007CB8A163BF0598DA48361C55D39A69163FA8FD24CF5F" +
        "83655D23DCA3AD961C62F356208552BB9ED529077096966D670C354E4ABC9804F1746C08CA18217C32905E462E36CE3B" +
        "E39E772C180E86039B2783A2EC07A28FB5C55DF06F4C52C9DE2BCBF6955817183995497CEA956AE515D2261898FA0510" +
        "15728E5A8AAAC42DAD33170D04507A33A85521ABDF1CBA64ECFB850458DBEF0A8AEA71575D060C7DB3970F85A6E1E4C7" +
        "ABF5AE8CDB0933D71E8C94E04A25619DCEE3D2261AD2EE6BF12FFA06D98A0864D87602733EC86A64521F2B18177B200C" +
        "BBE117577A615D6C770988C0BAD946E208E24FA074E5AB3143DB5BFCE0FD108E4B82D120A93AD2CAFFFFFFFFFFFFFFFF",
    16,
)
private val G = BigInteger.valueOf(2)

/**
 * The client's half of the secure remote password proof the way Cognito does it: the password never
 * leaves the phone. One object per sign in. [BigInteger.toByteArray] is exactly the padding Cognito
 * expects (two's complement with a sign byte).
 */
class Srp(
    private val poolName: String,
    private val secret: BigInteger = BigInteger(1, ByteArray(128).also { SecureRandom().nextBytes(it) }),
) {
    val publicValue: BigInteger = G.modPow(secret, N)

    /** The key both sides arrive at if the password is right. */
    fun key(user: String, password: String, salt: BigInteger, serverValue: BigInteger): ByteArray {
        require(serverValue.mod(N).signum() != 0) { "invalid server value" }
        val k = hash(N.toByteArray() + G.toByteArray())
        val u = hash(publicValue.toByteArray() + serverValue.toByteArray())
        val x = hash(salt.toByteArray() + sha256("$poolName$user:$password".toByteArray()))
        val s = serverValue.subtract(k.multiply(G.modPow(x, N))).mod(N).modPow(secret.add(u.multiply(x)), N)
        val prk = hmac(u.toByteArray(), s.toByteArray())
        return hmac(prk, "Caldera Derived Key".toByteArray() + 1).copyOf(16)
    }

    fun signature(key: ByteArray, user: String, secretBlock: ByteArray, date: String): String = java.util.Base64
        .getEncoder()
        .encodeToString(hmac(key, poolName.toByteArray() + user.toByteArray() + secretBlock + date.toByteArray()))

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
    private fun hash(bytes: ByteArray) = BigInteger(1, sha256(bytes))
    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)
}
