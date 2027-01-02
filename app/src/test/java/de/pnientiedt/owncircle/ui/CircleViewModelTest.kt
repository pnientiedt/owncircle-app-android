package de.pnientiedt.owncircle.ui

import android.app.Application
import de.pnientiedt.owncircle.api.Circle
import de.pnientiedt.owncircle.api.CircleRef
import de.pnientiedt.owncircle.api.Member
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeAuth
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.api.KeyInfo
import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.noHandOver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowSystemClock
import java.io.IOException
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class CircleViewModelTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val auth = FakeAuth()
    private val backend = FakeBackend(auth)
    private val log = backend.calls
    private var changes = 0

    private fun circle() = CircleViewModel(backend, "https://server.example", { changes++ }, noHandOver, AppPrefs(app), onLeft = { log += "gone $it" })
        .also { runBlocking { it.load() } }

    private fun settings() = SettingsViewModel(
        backend, auth, stopSharing = { log += "stop sharing" }, wipe = { log += "wipe" },
    ).also { runBlocking { it.load() } }

    @Test
    fun `the circle tab starts with what the map kept`() {
        val kept = Circle("c1", "Family", "me", listOf(Member("me", "Alex")))
        val model = CircleViewModel(
            backend, "https://server.example", {}, noHandOver, AppPrefs(app),
            seed = CircleSeed(listOf(CircleRef("c1", "Family", true)), kept, "me", emptyList()),
        )

        assertEquals("Family", model.circle?.name)
        assertEquals(true, model.isOwner)
        assertEquals(listOf("c1"), model.circles.map { it.id })
        assertTrue(log.isEmpty())
    }

    @Test
    fun `a tab opened before anything was kept takes it over when chosen later`() {
        val model = CircleViewModel(backend, "https://server.example", {}, noHandOver, AppPrefs(app))

        model.adopt(CircleSeed(listOf(CircleRef("c1", "Family", true)), Circle("c1", "Family", "me"), "me", emptyList()))

        assertEquals("Family", model.circle?.name)
        assertEquals(true, model.isOwner)
    }

    @Test
    fun `only the creator may invite`() {
        backend.circle(owner = "me")
        assertTrue(circle().isOwner)

        backend.circles.clear()
        backend.circle(owner = "other")
        assertEquals(false, circle().isOwner)
    }

    @Test
    fun `the invite hint says that no mail is sent and which address is meant`() {
        val hint = app.getString(R.string.invite_hint)

        assertTrue(hint.contains("No e-mail is sent"))
        assertTrue(hint.contains("address the person signs in with"))
    }

    @Test
    fun `inviting lists the address until it is withdrawn`() = runBlocking {
        backend.circle()
        val model = circle()

        model.invite(" Kim@Example.org ")
        assertEquals(listOf("kim@example.org"), model.circle?.invitations)

        model.revokeInvitation("kim@example.org")
        assertEquals(emptyList<String>(), model.circle?.invitations)
    }

    @Test
    fun `an adapter key is shown exactly once, with the server address`() = runBlocking {
        backend.circle()
        val model = circle()

        model.createAdapterKey("ioBroker")
        assertEquals("oca_secret", model.newKey)
        assertEquals("https://server.example", model.serverUrl)

        model.dismissKey()
        model.load()

        assertNull(model.newKey)
        assertNull(circle().newKey)
    }

    @Test
    fun `revoking an adapter key asks first`() = runBlocking {
        backend.circle()
        val model = circle()
        model.createAdapterKey("ioBroker")
        log.clear()

        model.askRevoke(model.circle!!.adapterKeys.single())
        assertTrue(log.isEmpty())
        model.confirm()

        assertEquals(listOf("revokeAdapterKey a1"), log)
        assertTrue(model.circle!!.adapterKeys.isEmpty())
    }

    @Test
    fun `leaving the circle asks first`() = runBlocking {
        backend.circle()
        val model = circle()

        model.askLeave()
        assertTrue(log.isEmpty())
        model.confirm()

        assertEquals(listOf("leave c1"), log.filter { it.startsWith("leave") })
        assertEquals(listOf("gone c1"), log.filter { it.startsWith("gone") })
        assertNull(model.circle)
        assertEquals(1, changes)
    }

    @Test
    fun `revoking a device asks first`() = runBlocking {
        backend.devices += KeyInfo("d9", "Old phone", 0)
        val model = settings()

        model.askRevoke(model.devices.single())
        assertTrue(log.isEmpty())
        model.confirm()

        assertEquals(listOf("revokeDevice d9"), log)
        assertTrue(model.devices.isEmpty())
    }

    @Test
    fun `deleting my data asks, stops tracking first and repeats until done`() = runBlocking {
        backend.deleteRounds = 3
        val model = settings()

        model.askDeleteData()
        assertTrue(log.isEmpty())
        model.confirm()

        assertEquals(listOf("stop sharing", "deleteMe", "deleteMe", "deleteMe", "wipe"), log)
    }

    @Test
    fun `the sender is held back for the whole deletion`() = runBlocking {
        val model = SettingsViewModel(
            backend, auth, stopSharing = { log += "stop sharing" }, wipe = { log += "wipe" },
            holdSending = { deletion -> log += "hold"; deletion(); log += "release" },
        )

        model.askDeleteData()
        model.confirm()

        assertEquals(listOf("stop sharing", "hold", "deleteMe", "wipe", "release"), log)
    }

    @Test
    fun `a double tap creates one adapter key`() = runBlocking {
        backend.circle()
        val model = circle()
        val gate = CompletableDeferred<Unit>()
        backend.gate = gate

        val first = launch(start = CoroutineStart.UNDISPATCHED) { model.createAdapterKey("ioBroker") }
        val second = launch(start = CoroutineStart.UNDISPATCHED) { model.createAdapterKey("ioBroker") }
        gate.complete(Unit)
        listOf(first, second).joinAll()

        assertEquals(listOf("createAdapterKey ioBroker"), log)
    }

    @Test
    fun `a failed deletion keeps the sign in so that it can be repeated`() = runBlocking {
        val model = settings()
        model.askDeleteData()
        backend.failure = java.io.IOException("offline")

        model.confirm()

        assertEquals(listOf("stop sharing"), log)
        assertEquals(R.string.error_network, model.message)
    }

    @Test
    fun `an expired sign in deletes nothing and leaves tracking on`() = runBlocking {
        val model = settings()
        auth.expired = true

        model.askDeleteData()
        model.confirm()

        assertTrue(log.isEmpty())
        assertEquals(R.string.error_sign_in_again, model.message)
    }

    @Test
    fun `the states are asked for at most once a minute`() = runBlocking {
        backend.circle()
        var now = 0L
        val model = CircleViewModel(backend, "https://server.example", {}, noHandOver, AppPrefs(app), clock = { now })
        model.load()

        now += 59_000
        model.load()
        assertEquals(1, backend.stateCalls)

        now += 1_000
        model.load()
        assertEquals(2, backend.stateCalls)
    }

    @Test
    fun `if the states cannot be had the ones known of the circle stay`() = runBlocking {
        backend.circle()
        backend.states += MemberState("me", "Alex", 1.0, 2.0)
        var now = 0L
        val model = CircleViewModel(backend, "https://server.example", {}, noHandOver, AppPrefs(app), clock = { now })
        model.load()

        backend.liveFailure = IOException("offline")
        now += 60_000
        model.load()

        assertEquals(setOf("me"), model.states.keys)
        assertNull(model.message)
    }

    @Test
    fun `time asleep counts, so the states are asked for again afterwards`() = runBlocking {
        backend.circle()
        val model = circle()
        model.load()

        ShadowSystemClock.simulateDeepSleep(Duration.ofMinutes(2))
        model.load()

        assertEquals(2, backend.stateCalls)
    }
}
