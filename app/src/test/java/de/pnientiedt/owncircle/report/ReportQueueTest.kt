package de.pnientiedt.owncircle.report

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.api.ReportDto
import de.pnientiedt.owncircle.tracking.Effect
import de.pnientiedt.owncircle.tracking.Position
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
}
