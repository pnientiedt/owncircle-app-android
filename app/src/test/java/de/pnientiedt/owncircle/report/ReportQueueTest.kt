package de.pnientiedt.owncircle.report

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.api.ReportDto
import de.pnientiedt.owncircle.tracking.Effect
import de.pnientiedt.owncircle.tracking.PlacesCause
import de.pnientiedt.owncircle.tracking.Position
import de.pnientiedt.owncircle.tracking.WifiId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReportQueueTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val queues = mutableListOf<ReportQueue>()

    private fun queue(limit: Int = 10_000) = ReportQueue(app, limit, battery = { 55 }).also { queues += it }

    @After
    fun close() = queues.forEach { it.close() }

    private fun report(at: Long, places: Set<String> = emptySet()) =
        Effect.Report(Position(10.0, 20.0, 5f), places, true, at)

    @Test
    fun `a report is stored with everything the backend wants`() {
        val queue = queue()
        queue.add(report(1_000, setOf("home")))

        val stored = queue.newest()!!
        assertEquals(36, stored.id.length)
        assertEquals(ReportDto(stored.id, 1_000, 10.0, 20.0, 5f, 55, listOf("home"), true), stored)
    }

    @Test
    fun `a wifi to suggest stays with its report`() {
        val queue = queue()
        queue.add(report(1_000, setOf("work")).copy(wifi = WifiId("Guest-Net", "cc:00:00:00:00:03")))

        assertEquals(WifiId("Guest-Net", "cc:00:00:00:00:03"), queue.newest()!!.wifi)
    }

    @Test
    fun `newest and oldest are ordered by time`() {
        val queue = queue()
        listOf(2L, 3L, 1L).forEach { queue.add(report(it)) }

        assertEquals(3L, queue.newest()?.ts)
        assertEquals(listOf(1L, 2L), queue.oldest(2).map { it.ts })
    }

    @Test
    fun `removed reports are gone`() {
        val queue = queue()
        queue.add(report(1))
        queue.add(report(2))

        queue.remove(listOf(queue.newest()!!.id))

        assertEquals(1, queue.count())
        assertEquals(1L, queue.newest()?.ts)
    }

    @Test
    fun `an empty queue has no newest report`() {
        assertNull(queue().newest())
    }

    @Test
    fun `report 10001 pushes the oldest out`() {
        val queue = queue()
        queue.writableDatabase.beginTransaction()
        for (at in 1L..10_001L) queue.add(report(at))
        queue.writableDatabase.setTransactionSuccessful()
        queue.writableDatabase.endTransaction()

        assertEquals(10_000, queue.count())
        assertEquals(2L, queue.oldest(1).single().ts)
    }

    @Test
    fun `the queue survives a restart`() {
        queue().apply {
            add(report(7))
            close()
        }

        assertEquals(7L, queue().newest()?.ts)
    }

    @Test
    fun `since and cause of the places are stored with the report`() {
        val queue = queue()
        queue.add(report(9, setOf("home")).copy(placesSince = 3, placesCause = PlacesCause.EDITED))

        val stored = queue.newest()!!
        assertEquals(3L, stored.placesSince)
        assertEquals(PlacesCause.EDITED, stored.placesCause)
    }

    @Test
    fun `a report queued by version 0_3_2 still loads`() {
        val queue = queue()
        val old = """{"id":"11111111-2222-3333-4444-555555555555","ts":5,"lat":10.0,"lon":20.0,""" +
            """"accuracy":5.0,"battery":55,"placeIds":["home"],"sharing":true}"""
        queue.writableDatabase.execSQL("INSERT INTO reports (id, ts, json) VALUES ('x', 5, ?)", arrayOf(old))

        val stored = queue.newest()!!
        assertNull(stored.placesSince)
        assertNull(stored.placesCause)
    }
}
