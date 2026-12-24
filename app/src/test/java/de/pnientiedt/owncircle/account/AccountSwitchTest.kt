package de.pnientiedt.owncircle.account

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.api.ApiClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class AccountSwitchTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer()
    private val asked = mutableListOf<String>()

    /** The device keys the backend lists for whoever asks. */
    private var listed = emptyList<String>()
    private var offline = false
    private var keyId: String? = "k1"
    private var forgotten = 0

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(asked) { asked += request.path!! }
                if (offline) return MockResponse().setResponseCode(503).setBody("""{"error":"internal"}""")
                if (request.path == "/v1/me") {
                    return MockResponse().setBody("""{"personId":"p","name":"","email":"alex@example.org"}""")
                }
                val keys = listed.joinToString(",") { """{"keyId":"$it","label":"Phone","createdAt":1}""" }
                return MockResponse().setBody("[$keys]")
            }
        }
        server.start()
    }

    @After
    fun stop() = server.shutdown()

    private fun session() = Session(
        app,
        ApiClient(server.url("/").newBuilder().host("127.0.0.1").build().toString(), OkHttpClient()),
        { keyId },
    ) { signIn ->
        forgotten++
        signIn()
    }

    /** As version 0.1.0 left it: the state alone, nothing about whose it is. */
    private fun installedBefore(person: String) = app.getSharedPreferences("session", Context.MODE_PRIVATE)
        .edit { putString("state", authStateOf(person).jsonSerializeString()) }

    private fun signIn(person: String?) = runBlocking { session().accept(authStateOf(person)) }

    private fun token() = runBlocking { session().idToken() }

    @Test
    fun `the first sign in forgets nothing and needs no server`() {
        keyId = null

        assertEquals(SignInResult.SIGNED_IN, signIn("anna"))

        assertEquals(0, forgotten)
        assertEquals(emptyList<String>(), asked)
        assertEquals(idTokenOf("anna"), token())
    }

    @Test
    fun `the same account again changes nothing`() {
        keyId = null
        signIn("anna")
        keyId = "k1"

        assertEquals(SignInResult.SIGNED_IN, signIn("anna"))

        assertEquals(0, forgotten)
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `another account forgets the person before`() {
        keyId = null
        signIn("anna")
        keyId = "k1"

        assertEquals(SignInResult.SWITCHED, signIn("ben"))

        assertEquals(1, forgotten)
        assertEquals(idTokenOf("ben"), token())
    }

    @Test
    fun `after an update the own device key proves the same person`() {
        installedBefore("anna")
        listed = listOf("other", "k1")

        assertEquals(SignInResult.SIGNED_IN, signIn("anna"))

        assertEquals(0, forgotten)
        // From now on it is known without asking.
        asked.clear()
        assertEquals(SignInResult.SWITCHED, signIn("ben"))
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `after an update a key of somebody else is not taken over`() {
        // The version before may already have signed in another person on top of this key.
        installedBefore("anna")
        listed = listOf("other")

        assertEquals(SignInResult.SWITCHED, signIn("anna"))

        assertEquals(1, forgotten)
    }

    @Test
    fun `after an update another account is recognised from the stored sign in`() {
        installedBefore("anna")
        listed = listOf("k1")

        assertEquals(SignInResult.SWITCHED, signIn("ben"))

        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `after an update without a device key the stored sign in decides`() {
        keyId = null
        installedBefore("anna")

        assertEquals(SignInResult.SIGNED_IN, signIn("anna"))

        assertEquals(0, forgotten)
    }

    @Test
    fun `without an answer from the server the sign in before stays`() {
        installedBefore("anna")
        offline = true

        assertThrows(Exception::class.java) { signIn("anna") }

        assertEquals(0, forgotten)
        assertEquals(idTokenOf("anna"), token())
    }

    @Test
    fun `a sign in that names nobody is refused`() {
        assertThrows(SignInFailed::class.java) { signIn(null) }

        assertEquals(false, session().signedIn)
    }

    @Test
    fun `a sign in stored by the version before is still read`() {
        installedBefore("anna")

        assertEquals(true, session().signedIn)
        assertEquals(idTokenOf("anna"), token())
    }
}
