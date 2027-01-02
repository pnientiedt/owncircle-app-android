package de.pnientiedt.owncircle.ui.history

import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.api.Addresses
import de.pnientiedt.owncircle.api.ApiException
import de.pnientiedt.owncircle.api.Day
import de.pnientiedt.owncircle.api.FoundAddress
import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.domain.PersonState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class DayViewModelTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private var clock = LocalDateTime.parse("2026-12-27T20:00:00").atZone(zone).toInstant().toEpochMilli()
    private val today = LocalDate.parse("2026-12-27")
    private val backend = FakeBackend()
    private val model = DayViewModel(backend, { clock }, { zone })
    private val people = listOf(
        DayPerson("me", "Alex", 0, PersonState.PLACE),
        DayPerson("b", "Ben", 1, PersonState.MOVING),
    )

    private fun day(person: String, date: LocalDate, pending: Boolean = false) = Day(
        person, date.toString(), 0, 100,
        listOf(Segment("stay", 0, 40, placeId = "home"), Segment("trip", 40, 50), Segment("stay", 50, 100)),
        addressesPending = pending,
    ).also { backend.days["$person/$date"] = it }

    private fun show(person: String = "b") = model.show("c1", person, people, emptyMap(), "me")

    private fun TestScope.watch(): Job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.watch() }

    @Test
    fun `a person of the map comes with state and direction`() {
        val member = MemberState("b", "Ben", latitude = 1.0, longitude = 2.0, heading = 90.0, lastSeen = clock, sharing = true)

        val person = dayPerson(member, 1, clock)

        assertEquals(DayPerson("b", "Ben", 1, PersonState.MOVING, 90f), person)
    }

    @Test
    fun `the map is large only once there is a day to draw on it`() = runTest {
        day("b", today)
        show()
        model.full = true
        assertEquals(false, model.large)

        watch()
        model.full = true

        assertEquals(true, model.large)
    }

    @Test
    fun `a day of this session is there at once and then renewed`() = runTest {
        day("b", today)
        show()
        val first = watch()
        first.cancel()
        model.close()
        backend.dayCalls.clear()

        show()

        assertEquals(DayStatus.SHOWN, model.status)
        assertEquals(3, model.day!!.segments.size)
        watch()
        assertEquals(listOf("b/2026-12-27"), backend.dayCalls)
    }

    @Test
    fun `a day that is no longer shared is not kept`() = runTest {
        day("b", today)
        show()
        val first = watch()
        first.cancel()
        model.close()
        backend.dayFailure = ApiException(403, "forbidden")
        show()
        val second = watch()
        second.cancel()
        model.close()

        show()

        assertNull(model.day)
    }

    @Test
    fun `it opens with today and loads it`() = runTest {
        day("b", today)
        show()
        watch()

        assertEquals(today, model.open!!.date)
        assertEquals(listOf("b/2026-12-27"), backend.dayCalls)
        assertEquals(3, model.day!!.segments.size)
    }

    @Test
    fun `an outdated day is asked for again when the view returns, even a past one`() = runTest {
        day("b", today.minusDays(1))
        day("b", today)
        show()
        model.date(today.minusDays(1))
        val first = watch()
        first.cancel()
        backend.dayCalls.clear()

        model.outdated()
        watch()

        assertEquals(listOf("b/2026-12-26"), backend.dayCalls)
    }

    @Test
    fun `others can be looked at 29 days back, oneself any day`() = runTest {
        show()
        watch()

        model.date(today.minusDays(100))
        assertEquals(today.minusDays(29), model.open!!.date)
        model.step(-1)
        assertEquals(today.minusDays(29), model.open!!.date)
        model.date(today.plusDays(1))
        assertEquals(today, model.open!!.date)

        model.person("me")
        model.date(today.minusDays(100))
        assertEquals(today.minusDays(100), model.open!!.date)
        // Back to somebody else the day is one they may show.
        model.person("b")
        assertEquals(today.minusDays(29), model.open!!.date)

        assertTrue("$backend.dayCalls", "b/${today.minusDays(100)}" !in backend.dayCalls)
        assertTrue("b/${today.minusDays(30)}" !in backend.dayCalls)
    }

    @Test
    fun `without knowing who one is, everybody is held to the 30 days`() = runTest {
        model.show("c1", "me", people, emptyMap(), null)
        model.date(today.minusDays(40))

        assertEquals(today.minusDays(29), model.open!!.date)
    }

    @Test
    fun `a day that moved out of the 30 days meanwhile is not asked for`() = runTest {
        show()
        model.date(today.minusDays(29))
        clock += 2 * 24 * 3_600_000L
        watch()

        assertEquals(listOf("b/${today.minusDays(27)}"), backend.dayCalls)
    }

    @Test
    fun `a late answer of a day, a person or a circle left behind changes nothing`() = runTest {
        day("b", today, pending = true)
        day("b", today.minusDays(1))
        val gate = CompletableDeferred<Unit>()
        backend.dayGates["b/$today"] = gate
        show()
        watch()

        model.step(-1)
        gate.complete(Unit)

        assertEquals(today.minusDays(1).toString(), model.day!!.date)
        // And nothing more is asked for the day that was left.
        assertEquals(emptyList<String>(), backend.addressCalls)
        model.person("me")
        assertEquals("me", model.day!!.personId)
        model.show("c2", "me", people, emptyMap(), "me")
        assertEquals(4, backend.dayCalls.size)
    }

    @Test
    fun `after a failure it does not ask again by itself, only after a minute on screen or on request`() = runTest {
        backend.dayFailure = IOException("offline")
        show()
        val first = watch()
        testScheduler.advanceTimeBy(3_600_000)
        assertEquals(1, backend.dayCalls.size)
        assertEquals(DayStatus.FAILED, model.status)

        // The screen goes and comes at once: not yet again.
        first.cancel()
        val second = watch()
        assertEquals(1, backend.dayCalls.size)
        second.cancel()
        clock += 61_000
        watch()
        assertEquals(2, backend.dayCalls.size)

        backend.dayFailure = null
        day("b", today)
        model.retry()
        assertEquals(3, backend.dayCalls.size)
        assertEquals(DayStatus.SHOWN, model.status)
    }

    @Test
    fun `a day not shared says so and is not asked for again`() = runTest {
        backend.dayFailure = ApiException(403, "forbidden")
        show()
        val job = watch()
        job.cancel()
        clock += 120_000
        watch()

        assertEquals(DayStatus.NOT_SHARED, model.status)
        assertEquals(1, backend.dayCalls.size)
    }

    @Test
    fun `a day that stops being shared closes the large map`() = runTest {
        model.show("c1", "b", people, emptyMap(), "me")
        val first = watch()
        model.full = true
        first.cancel()
        clock += 61_000
        backend.dayFailure = ApiException(403, "forbidden")
        watch()

        assertEquals(DayStatus.NOT_SHARED, model.status)
        assertEquals(false, model.full)
    }

    @Test
    fun `without a screen nothing is loaded`() = runTest {
        show()
        testScheduler.advanceTimeBy(3_600_000)

        assertEquals(emptyList<String>(), backend.dayCalls)
    }

    @Test
    fun `a past day is loaded once, today again after a while`() = runTest {
        day("b", today.minusDays(1))
        show()
        model.step(-1)
        watch().cancel()
        clock += 3_600_000
        watch().cancel()
        assertEquals(1, backend.dayCalls.size)

        model.step(1)
        watch().cancel()
        clock += 30_000
        watch().cancel()
        assertEquals(2, backend.dayCalls.size)
        clock += 31_000
        watch()
        assertEquals(3, backend.dayCalls.size)
    }

    @Test
    fun `a day loaded while it was today is loaded again the next day`() = runTest {
        day("b", today)
        show()
        watch().cancel()
        clock += 24 * 3_600_000L
        watch()

        assertEquals(listOf("b/$today", "b/$today"), backend.dayCalls)
    }

    @Test
    fun `addresses come later, at most three requests, and the selection stays`() = runTest {
        day("b", today, pending = true)
        backend.addressReply = Addresses(listOf(FoundAddress(50, "Street 12")), pending = true)
        val gate = CompletableDeferred<Unit>()
        backend.addressGate = gate
        show()
        watch()
        model.select(50)

        gate.complete(Unit)

        assertEquals(3, backend.addressCalls.size)
        assertEquals("Street 12", model.day!!.segments.last().address)
        assertEquals(50L, model.selected)
    }

    @Test
    fun `no more address requests once one has failed or the day was left`() = runTest {
        day("b", today, pending = true)
        backend.addressFailure = IOException("offline")
        show()
        val job = watch()
        assertEquals(1, backend.addressCalls.size)
        job.cancel()
        watch()
        assertEquals(1, backend.addressCalls.size)

        day("b", today.minusDays(1), pending = true)
        backend.addressFailure = null
        backend.addressReply = Addresses(emptyList(), pending = true)
        val gate = CompletableDeferred<Unit>()
        backend.addressGate = gate
        model.step(-1)
        model.step(-1)
        gate.complete(Unit)

        assertEquals(1, backend.addressCalls.count { it == "b/${today.minusDays(1)}" })
    }

    @Test
    fun `the arrows go through the whole day and its segments, not through gaps`() = runTest {
        backend.days["b/$today"] = Day(
            "b", "$today", 0, 100,
            listOf(Segment("stay", 0, 40), Segment("gap", 40, 50), Segment("stay", 50, 100)),
        )
        show()
        watch()

        val walked = (1..3).map { model.next(1); model.selected }
        assertEquals(listOf(0L, 50L, null), walked)
        model.next(-1)
        assertEquals(50L, model.selected)
    }

    @Test
    fun `another day or person starts without selection, closing forgets everything`() = runTest {
        day("b", today)
        show()
        watch()
        model.select(50)
        model.full = true

        model.step(-1)
        assertNull(model.selected)

        model.close()
        assertNull(model.open)
        assertNull(model.day)
        assertEquals(false, model.full)
    }
}
