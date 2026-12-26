package de.pnientiedt.owncircle.account

import de.pnientiedt.owncircle.api.Config
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigInteger
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private const val USER = "11111111-2222-3333-4444-555555555555"
private const val PASSWORD = "Correct-Horse-12"

@RunWith(RobolectricTestRunner::class)
class CognitoTest {
    private val server = MockWebServer()

    /** What was asked: operation and body. */
    private val asked = mutableListOf<Pair<String, JsonObject>>()

    /** The refusal of an operation: type and message. */
    private val refusals = mutableMapOf<String, Pair<String, String>>()
    private val pool = CognitoServer()

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val operation = request.getHeader("X-Amz-Target")!!.substringAfter("AWSCognitoIdentityProviderService.")
                assertEquals("application/x-amz-json-1.1", request.getHeader("Content-Type")!!.substringBefore(';'))
                val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
                synchronized(asked) { asked += operation to body }
                refusals[operation]?.let { (type, message) ->
                    return MockResponse().setResponseCode(400)
                        .setBody("""{"__type":"$type","message":${Json.encodeToString(message)}}""")
                }
                return MockResponse().setBody(pool.answer(operation, body))
            }
        }
        server.start()
    }

    @After
    fun stop() = server.shutdown()

    private var language = "en"

    private fun cognito() = CognitoClient(
        { Config("eu-test-1", "auth.example.com", "client-1", userPoolId = "eu-test-1_AbCdEf123") },
        OkHttpClient(),
        { language },
        { server.url("/").newBuilder().host("127.0.0.1").build().toString() },
        now = { 1_000 },
    )

    private fun JsonObject.text(vararg path: String): String? {
        var node: JsonObject = this
        path.dropLast(1).forEach { node = node[it]?.jsonObject ?: return null }
        return node[path.last()]?.jsonPrimitive?.content
    }

    private fun problem(call: suspend CognitoClient.() -> Unit): SignInProblem.Kind =
        assertThrows(SignInProblem::class.java) { runBlocking { cognito().call() } }.kind

    @Test
    fun `signing in proves the password without sending it`() = runBlocking {
        val tokens = cognito().signIn("  Anna@Example.ORG ", PASSWORD)

        assertEquals(Tokens("id-token", "refresh-token", 1_000 + 3_600_000), tokens)
        assertEquals(listOf("InitiateAuth", "RespondToAuthChallenge"), asked.map { it.first })
        assertEquals("USER_SRP_AUTH", asked[0].second.text("AuthFlow"))
        assertEquals("anna@example.org", asked[0].second.text("AuthParameters", "USERNAME"))
        assertEquals("client-1", asked[0].second.text("ClientId"))
        assertEquals(false, asked.toString().contains(PASSWORD))
    }

    @Test
    fun `a wrong password and an unknown address are the same`() {
        assertEquals(SignInProblem.Kind.WRONG, problem { signIn("a@example.org", "not the password") })
        refusals["InitiateAuth"] = "UserNotFoundException" to "User does not exist."
        assertEquals(SignInProblem.Kind.WRONG, problem { signIn("a@example.org", PASSWORD) })
    }

    @Test
    fun `an account without confirmed address asks for the code`() {
        refusals["InitiateAuth"] = "UserNotConfirmedException" to "User is not confirmed."

        assertThrows(NotConfirmed::class.java) { runBlocking { cognito().signIn("a@example.org", PASSWORD) } }
    }

    @Test
    fun `every refusal has its own kind`() {
        fun refusedAs(type: String, message: String = "no"): SignInProblem.Kind {
            refusals["SignUp"] = type to message
            return problem { signUp("a@example.org", PASSWORD) }
        }
        val refused = "UserLambdaValidationException"

        assertEquals(SignInProblem.Kind.NOT_INVITED, refusedAs(refused, "PreSignUp failed with error not_invited."))
        assertEquals(SignInProblem.Kind.USE_GOOGLE, refusedAs(refused, "PreSignUp failed with error use_google."))
        assertEquals(SignInProblem.Kind.USE_PASSWORD, refusedAs(refused, "PreSignUp failed with error use_password."))
        assertEquals(SignInProblem.Kind.USE_PASSWORD, refusedAs("UsernameExistsException"))
        assertEquals(SignInProblem.Kind.WEAK_PASSWORD, refusedAs("InvalidPasswordException"))
        assertEquals(SignInProblem.Kind.TOO_MANY, refusedAs("TooManyRequestsException"))
        assertEquals(SignInProblem.Kind.TOO_MANY, refusedAs("LimitExceededException"))
        assertEquals(SignInProblem.Kind.TOO_MANY, refusedAs("NotAuthorizedException", "Password attempts exceeded"))
        assertEquals(SignInProblem.Kind.OTHER, refusedAs("InternalErrorException"))

        refusals["ConfirmSignUp"] = "CodeMismatchException" to "no"
        assertEquals(SignInProblem.Kind.WRONG_CODE, problem { confirm("a@example.org", "1") })
        refusals["ConfirmSignUp"] = "ExpiredCodeException" to "no"
        assertEquals(SignInProblem.Kind.EXPIRED_CODE, problem { confirm("a@example.org", "1") })
    }

    @Test
    fun `no network is offline`() {
        server.shutdown()

        assertEquals(SignInProblem.Kind.OFFLINE, problem { signUp("a@example.org", PASSWORD) })
    }

    @Test
    fun `the chosen language goes with every mail Cognito sends`() = runBlocking {
        language = "de"
        cognito().signUp(" A@Example.org", PASSWORD)
        cognito().resendCode("a@example.org")
        cognito().forgot("a@example.org")

        assertEquals(listOf("SignUp", "ResendConfirmationCode", "ForgotPassword"), asked.map { it.first })
        asked.forEach {
            assertEquals("de", it.second.text("ClientMetadata", "language"))
            assertEquals("a@example.org", it.second.text("Username"))
        }
    }

    @Test
    fun `confirm and reset send the code`() = runBlocking {
        cognito().confirm("a@example.org", " 123456 ")
        cognito().reset("a@example.org", "654321", PASSWORD)

        assertEquals("123456", asked[0].second.text("ConfirmationCode"))
        assertEquals("ConfirmForgotPassword", asked[1].first)
        assertEquals("654321", asked[1].second.text("ConfirmationCode"))
    }

    @Test
    fun `forgetting a password answers the same for an address without account`() = runBlocking {
        refusals["ForgotPassword"] = "UserNotFoundException" to "no"
        cognito().forgot("a@example.org")
        refusals["ForgotPassword"] = "InvalidParameterException" to "no registered/verified email"
        cognito().forgot("a@example.org")
    }

    @Test
    fun `renewing uses the refresh token, and a refused one means signing in again`() = runBlocking {
        val tokens = cognito().refresh("refresh-token")

        assertEquals("REFRESH_TOKEN_AUTH", asked.single().second.text("AuthFlow"))
        assertEquals("refresh-token", asked.single().second.text("AuthParameters", "REFRESH_TOKEN"))
        assertEquals("id-token", tokens.idToken)
        assertNull(tokens.refreshToken)

        refusals["InitiateAuth"] = "NotAuthorizedException" to "Refresh Token has expired"
        assertThrows(SignInRequired::class.java) { runBlocking { cognito().refresh("refresh-token") } }
        refusals["InitiateAuth"] = "UserNotFoundException" to "User does not exist."
        assertThrows(SignInRequired::class.java) { runBlocking { cognito().refresh("refresh-token") } }
        refusals["InitiateAuth"] = "InternalErrorException" to "try later"
        assertThrows(java.io.IOException::class.java) { runBlocking { cognito().refresh("refresh-token") } }
        Unit
    }
}

/** The server's side of the password proof, with its own formulas. */
private class CognitoServer {
    private val n = BigInteger(PRIME, 16)
    private val g = BigInteger.valueOf(2)
    private val salt = BigInteger("c3a1f0e29d8b7c6a5f4e3d2c1b0a9988", 16)
    private val b = BigInteger("2e".repeat(64), 16)
    private val secretBlock = Base64.getEncoder().encodeToString("invented".toByteArray())
    private val k = hash(n.toByteArray() + g.toByteArray())
    private val x = hash(salt.toByteArray() + sha256("AbCdEf123$USER:$PASSWORD".toByteArray()))
    private val v = g.modPow(x, n)
    private val serverB = k.multiply(v).add(g.modPow(b, n)).mod(n)
    private var clientA = BigInteger.ZERO

    fun answer(operation: String, body: JsonObject): String {
        val parameters = (body["AuthParameters"] ?: body["ChallengeResponses"])?.jsonObject
        fun value(name: String) = parameters!![name]!!.jsonPrimitive.content
        val tokens = """"IdToken":"id-token","AccessToken":"access","ExpiresIn":3600"""
        return when (operation) {
            "InitiateAuth" -> if (body["AuthFlow"]!!.jsonPrimitive.content == "REFRESH_TOKEN_AUTH") {
                """{"AuthenticationResult":{$tokens}}"""
            } else {
                clientA = BigInteger(value("SRP_A"), 16)
                """{"ChallengeName":"PASSWORD_VERIFIER","ChallengeParameters":{"USER_ID_FOR_SRP":"$USER",""" +
                    """"SALT":"${salt.toString(16)}","SRP_B":"${serverB.toString(16)}","SECRET_BLOCK":"$secretBlock"}}"""
            }
            "RespondToAuthChallenge" -> {
                val u = hash(clientA.toByteArray() + serverB.toByteArray())
                val s = clientA.multiply(v.modPow(u, n)).modPow(b, n)
                val prk = hmac(u.toByteArray(), s.toByteArray())
                val key = hmac(prk, "Caldera Derived Key".toByteArray() + 1).copyOf(16)
                val message = "AbCdEf123".toByteArray() + USER.toByteArray() +
                    Base64.getDecoder().decode(value("PASSWORD_CLAIM_SECRET_BLOCK")) + value("TIMESTAMP").toByteArray()
                val expected = Base64.getEncoder().encodeToString(hmac(key, message))
                check(value("USERNAME") == USER)
                check(Regex("""\w{3} \w{3} \d{1,2} \d\d:\d\d:\d\d UTC \d{4}""").matches(value("TIMESTAMP")))
                if (value("PASSWORD_CLAIM_SIGNATURE") == expected) {
                    """{"AuthenticationResult":{$tokens,"RefreshToken":"refresh-token"}}"""
                } else {
                    // Answered with 200 but without tokens; the client treats it like the real refusal.
                    """{"__type":"NotAuthorizedException","message":"Incorrect username or password."}"""
                }
            }
            else -> "{}"
        }
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
    private fun hash(bytes: ByteArray) = BigInteger(1, sha256(bytes))
    private fun hmac(key: ByteArray, data: ByteArray) =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

    private companion object {
        const val PRIME = "FFFFFFFFFFFFFFFFC90FDAA22168C234C4C6628B80DC1CD129024E088A67CC74020BBEA63B139B22514A08798E3404DD" +
            "EF9519B3CD3A431B302B0A6DF25F14374FE1356D6D51C245E485B576625E7EC6F44C42E9A637ED6B0BFF5CB6F406B7ED" +
            "EE386BFB5A899FA5AE9F24117C4B1FE649286651ECE45B3DC2007CB8A163BF0598DA48361C55D39A69163FA8FD24CF5F" +
            "83655D23DCA3AD961C62F356208552BB9ED529077096966D670C354E4ABC9804F1746C08CA18217C32905E462E36CE3B" +
            "E39E772C180E86039B2783A2EC07A28FB5C55DF06F4C52C9DE2BCBF6955817183995497CEA956AE515D2261898FA0510" +
            "15728E5A8AAAC42DAD33170D04507A33A85521ABDF1CBA64ECFB850458DBEF0A8AEA71575D060C7DB3970F85A6E1E4C7" +
            "ABF5AE8CDB0933D71E8C94E04A25619DCEE3D2261AD2EE6BF12FFA06D98A0864D87602733EC86A64521F2B18177B200C" +
            "BBE117577A615D6C770988C0BAD946E208E24FA074E5AB3143DB5BFCE0FD108E4B82D120A93AD2CAFFFFFFFFFFFFFFFF"
    }
}
