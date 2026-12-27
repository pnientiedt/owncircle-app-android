package de.pnientiedt.owncircle.push

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.FakeMessaging
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.api.Config
import de.pnientiedt.owncircle.api.FirebaseConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class PushTokensTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val device = DeviceStore(app).apply { saveKey("k1", "key1") }
    private val messaging = FakeMessaging()
    private var signedIn = true
    private var firebase: FirebaseConfig? =
        FirebaseConfig("project", "1", "api", mapOf(app.packageName to "app-id"))
    private var configFailure: Exception? = null
    private var configCalls = 0
    private val sent = mutableListOf<Pair<String, String>>()
    private var sendFailure: Exception? = null
    private var clock = 1_000_000L

    private fun tokens() = PushTokens(
        app,
        {
            configCalls++
            configFailure?.let { throw it }
            Config("r", "d", "c", firebase = firebase)
        },
        { key, token ->
            sendFailure?.let { throw it }
            sent += key to token
        },
        device,
        { signedIn },
        messaging,
        { clock },
    )

    @Test
    fun `the token is reported with the device key, and only again once it changes`() = runBlocking {
        val tokens = tokens()
        tokens.sync()
        tokens.sync()
        assertEquals(listOf("key1" to "token-1"), sent)
        assertEquals(1, configCalls)

        messaging.current = "token-2"
        tokens.sync()
        assertEquals("key1" to "token-2", sent.last())
        // Another process: nothing has changed.
        tokens().sync()
        assertEquals(2, sent.size)
    }

    @Test
    fun `a new device key reports the token again`() = runBlocking {
        val tokens = tokens()
        tokens.sync()
        device.saveKey("k2", "key2")
        tokens.sync()

        assertEquals("key2" to "token-1", sent.last())
    }

    @Test
    fun `a failure is tried again the next time, not by itself`() = runBlocking {
        val tokens = tokens()
        sendFailure = IOException("offline")
        tokens.sync()
        assertFalse(tokens.accepts(clock + 1))
        sendFailure = null
        tokens.sync()

        assertEquals(listOf("key1" to "token-1"), sent)
        assertTrue(tokens.accepts(clock + 1))
    }

    @Test
    fun `without settings of the server nothing happens until it answers`() = runBlocking {
        val tokens = tokens()
        configFailure = IOException("offline")
        tokens.sync()
        assertEquals(emptyList<Pair<String, String>>(), sent)
        assertEquals(emptyList<String>(), messaging.calls)
        configFailure = null
        tokens.sync()

        assertEquals(1, sent.size)
    }

    @Test
    fun `without firebase set up the app goes on without push`() = runBlocking {
        firebase = null
        tokens().sync()
        firebase = FirebaseConfig("project", "1", "api", mapOf("another.app" to "x"))
        tokens().sync()

        assertEquals(emptyList<String>(), messaging.calls)
        assertEquals(emptyList<Pair<String, String>>(), sent)
    }

    @Test
    fun `a token is deleted also when the server has dropped firebase since`() = runBlocking {
        tokens().sync()
        firebase = null
        messaging.deleteFailure = IOException("offline")
        tokens().sync()
        assertFalse(tokens().accepts(clock + 1))

        messaging.deleteFailure = null
        tokens().sync()
        tokens().sync()

        assertEquals(listOf("delete token-1"), messaging.calls.filter { it.startsWith("delete") })
        assertEquals(1, sent.size)
    }

    @Test
    fun `firebase set up again later reports a new token`() = runBlocking {
        tokens().sync()
        val set = firebase
        firebase = null
        tokens().sync()
        firebase = set
        tokens().sync()

        assertEquals("key1" to "token-1+", sent.last())
        assertTrue(tokens().accepts(clock + 1))
    }

    @Test
    fun `without sign in or device key nothing is asked for`() = runBlocking {
        signedIn = false
        tokens().sync()
        signedIn = true
        device.clear()
        tokens().sync()

        assertEquals(0, configCalls)
        assertEquals(emptyList<String>(), messaging.calls)
    }

    @Test
    fun `forgetting deletes the token on the phone and shows nothing any more`() = runBlocking {
        val tokens = tokens()
        tokens.sync()
        assertTrue(tokens.accepts(clock + 1))

        tokens.forget()
        assertFalse(tokens.accepts(clock + 1))
        signedIn = false
        tokens.sync()

        assertEquals("delete token-1", messaging.calls.last())
    }

    @Test
    fun `a token that could not be deleted is deleted before anything else, and nothing shows until then`() = runBlocking {
        val tokens = tokens()
        tokens.sync()
        tokens.forget()
        messaging.deleteFailure = IOException("offline")
        device.saveKey("k2", "key2")
        tokens.sync()
        assertFalse(tokens.accepts(clock + 1))
        assertEquals(1, sent.size)

        messaging.deleteFailure = null
        tokens().sync()

        assertEquals("key2" to "token-1+", sent.last())
        assertTrue(tokens().accepts(clock + 1))
        // What happened before the change is not for the person signed in now.
        assertFalse(tokens().accepts(clock - 1))
    }

    @Test
    fun `deleting one's data and another account forget the token`() {
        val graph = AppGraph.get(app)
        graph.messaging = messaging
        runBlocking {
            tokens().sync()
        }

        graph.wipe()
        ShadowLooper.idleMainLooper()

        assertEquals("delete token-1", messaging.calls.last())
        assertFalse(graph.push.accepts(Long.MAX_VALUE))
    }
}
