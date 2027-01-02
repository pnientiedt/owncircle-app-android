package de.pnientiedt.owncircle.live

import de.pnientiedt.owncircle.FakeConnector
import de.pnientiedt.owncircle.account.SignInRequired
import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.api.Stream
import de.pnientiedt.owncircle.domain.member
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

private const val SEC = 1_000L
private const val MIN = 60 * SEC
private const val HOUR = 60 * MIN

@OptIn(ExperimentalCoroutinesApi::class)
class LiveCircleTest {
    private val asked = mutableListOf<String>()
    private var state = listOf(member("a", "Anna", lastSeen = 100), member("b", "Ben", lastSeen = 100))
    private var offline = false
    private var failure: Exception? = null
    private val connector = FakeConnector(asked)
    private val kept = mutableMapOf<String, Snapshot>()

    private fun TestScope.live() = LiveCircle(
        object : LiveSource {
            override suspend fun state(circleId: String): List<MemberState> {
                asked += "state"
                failure?.let { throw it }
                if (offline) throw IOException("offline")
                return state
            }

            override suspend fun access(circleId: String): Stream {
                asked += "access"
                failure?.let { throw it }
                if (offline) throw IOException("offline")
                return Stream("host", "auth", "topic/$circleId", "id", "user", "secret", testScheduler.currentTime + HOUR)
            }
        },
        connector,
        backgroundScope,
        { testScheduler.currentTime },
        object : LiveCache {
            override fun load(circleId: String) = kept[circleId]
            override fun save(circleId: String, snapshot: Snapshot) {
                kept[circleId] = snapshot
            }

            override fun remove(circleId: String) {
                kept -= circleId
            }

            override fun circles() = kept.keys.toSet()
        },
    )

    private fun LiveCircle.seen() = members.value.associate { it.personId to it.lastSeen }

    private fun message(id: String, lastSeen: Long) =
        """{"type":"member","member":{"personId":"$id","name":"N","lastSeen":$lastSeen,"sharing":true}}"""

    @Test
    fun `it subscribes first and loads the state then`() = runTest {
        val live = live()

        live.start("c")
        runCurrent()

        assertEquals(listOf("access", "connect topic/c", "state"), asked)
        assertEquals(LiveMode.LIVE, live.mode.value)
        assertEquals(mapOf("a" to 100L, "b" to 100L), live.seen())
    }

    @Test
    fun `an older message is dropped, a newer one taken, removed removes`() = runTest {
        val live = live()
        live.start("c")
        runCurrent()

        connector.send(message("a", 50))
        assertEquals(100L, live.seen()["a"])
        connector.send(message("a", 200))
        assertEquals(200L, live.seen()["a"])
        connector.send("""{"type":"removed","personId":"b"}""")
        assertEquals(setOf("a"), live.seen().keys)
        connector.send("not json")
        connector.send("""{"type":"something new"}""")
        assertEquals(setOf("a"), live.seen().keys)
    }

    @Test
    fun `a message that came while the state was under way is not overwritten by it`() = runTest {
        val live = live()
        connector.onSubscribed = { connector.send(message("a", 500)) }

        live.start("c")
        runCurrent()

        assertEquals(500L, live.seen()["a"])
    }

    @Test
    fun `a message before the first state does not make the kept rest any newer`() = runTest {
        kept["c"] = Snapshot(listOf(member("a", "Anna", lastSeen = 100), member("b", "Ben", lastSeen = 100)), 1L)
        val live = live()
        advanceTimeBy(MIN)
        var between: Long? = null
        connector.onSubscribed = {
            connector.send(message("a", 500))
            between = live.asOf.value
        }

        live.start("c")
        runCurrent()

        assertEquals(1L, between)
        // With the state all of it is current.
        assertEquals(MIN, live.asOf.value)
    }

    @Test
    fun `new access five minutes before the old one expires`() = runTest {
        val live = live()
        live.start("c")
        runCurrent()

        advanceTimeBy(55 * MIN - 1)
        assertEquals(1, connector.connections)
        advanceTimeBy(2)
        runCurrent()

        assertEquals(2, connector.connections)
        assertEquals(1, connector.closed)
        assertEquals(LiveMode.LIVE, live.mode.value)
    }

    @Test
    fun `without connection it asks every 30 seconds and tries to connect every minute`() = runTest {
        connector.fails = true
        val live = live()

        live.start("c")
        runCurrent()
        assertEquals(LiveMode.POLLING, live.mode.value)
        asked.clear()

        advanceTimeBy(30 * SEC)
        runCurrent()
        assertEquals(listOf("state"), asked)
        advanceTimeBy(30 * SEC)
        runCurrent()
        assertEquals(listOf("state", "access", "connect topic/c", "state"), asked)

        connector.fails = false
        advanceTimeBy(MIN)
        runCurrent()
        assertEquals(LiveMode.LIVE, live.mode.value)
    }

    @Test
    fun `a lost connection is set up again at once`() = runTest {
        val live = live()
        live.start("c")
        runCurrent()
        advanceTimeBy(MIN)

        connector.lose()
        runCurrent()

        assertEquals(2, connector.connections)
        assertEquals(LiveMode.LIVE, live.mode.value)
    }

    @Test
    fun `a connection that drops right away does not spin`() = runTest {
        connector.onSubscribed = { connector.lose() }
        val live = live()

        live.start("c")
        advanceTimeBy(10 * MIN)

        assertTrue("${connector.connections}", connector.connections <= 11)
    }

    @Test
    fun `without any network it is offline and keeps the last state with its time`() = runTest {
        val live = live()
        live.start("c")
        runCurrent()
        advanceTimeBy(MIN)
        offline = true
        connector.fails = true

        connector.lose()
        advanceTimeBy(MIN)

        assertEquals(LiveMode.OFFLINE, live.mode.value)
        assertEquals(mapOf("a" to 100L, "b" to 100L), live.seen())
        assertEquals(0L, live.asOf.value)
    }

    @Test
    fun `an expired sign in is told`() = runTest {
        failure = SignInRequired()
        val live = live()

        live.start("c")
        runCurrent()

        assertTrue(live.failure.value is SignInRequired)
        assertEquals(LiveMode.OFFLINE, live.mode.value)
    }

    @Test
    fun `stopped there is no connection and no request, for hours`() = runTest {
        val live = live()
        live.start("c")
        runCurrent()

        live.stop()
        runCurrent()
        asked.clear()
        advanceTimeBy(5 * HOUR)

        assertEquals(1, connector.closed)
        assertEquals(emptyList<String>(), asked)
        connector.send(message("a", 900))
        assertEquals(100L, live.seen()["a"])
    }

    @Test
    fun `starting again asks at once and shows the last state until then`() = runTest {
        val live = live()
        live.start("c")
        runCurrent()
        live.stop()
        advanceTimeBy(5 * HOUR)
        asked.clear()

        live.start("c")
        assertEquals(mapOf("a" to 100L, "b" to 100L), live.seen())
        runCurrent()

        assertEquals(listOf("access", "connect topic/c", "state"), asked)
    }

    @Test
    fun `the last state survives the end of the app, another circle starts empty`() = runTest {
        live().apply {
            start("c")
            runCurrent()
            stop()
        }
        val later = live()
        offline = true
        connector.fails = true

        later.start("c")
        assertEquals(mapOf("a" to 100L, "b" to 100L), later.seen())
        assertEquals(0L, later.asOf.value)

        later.start("d")
        assertEquals(emptyMap<String, Long?>(), later.seen())
    }
}
