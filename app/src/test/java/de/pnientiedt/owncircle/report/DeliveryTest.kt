package de.pnientiedt.owncircle.report

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DeliveryTest {
    private var flushes = 0
    private var blocked = 0
    private var result: FlushResult = FlushResult.Done

    private fun TestScope.delivery() = Delivery(backgroundScope, { flushes++; result }, { blocked++ })

    @Test
    fun `a trigger sends what waits`() = runTest {
        val delivery = delivery()
        runCurrent()
        assertEquals(0, flushes)

        delivery.trigger()
        runCurrent()

        assertEquals(1, flushes)
    }

    @Test
    fun `a failed attempt is repeated after its waiting time`() = runTest {
        result = FlushResult.Retry(10_000)
        delivery().trigger()
        runCurrent()

        advanceTimeBy(9_999)
        assertEquals(1, flushes)
        result = FlushResult.Done
        advanceTimeBy(2)
        assertEquals(2, flushes)

        advanceTimeBy(3_600_000)
        assertEquals(2, flushes)
    }

    @Test
    fun `a new report or a returned network does not wait for the retry`() = runTest {
        result = FlushResult.Retry(900_000)
        val delivery = delivery()
        delivery.trigger()
        runCurrent()

        delivery.trigger()
        runCurrent()

        assertEquals(2, flushes)
    }

    @Test
    fun `an unexpected failure does not end the sending and is not repeated at once`() = runTest {
        var broken = true
        val delivery = Delivery(backgroundScope, { flushes++; check(!broken); FlushResult.Done }, {})

        delivery.trigger()
        runCurrent()
        advanceTimeBy(899_999)
        assertEquals(1, flushes)

        broken = false
        advanceTimeBy(2)
        assertEquals(2, flushes)
    }

    @Test
    fun `a blocked device is told once per attempt and not retried on its own`() = runTest {
        result = FlushResult.Blocked
        delivery().trigger()
        advanceTimeBy(3_600_000)

        assertEquals(1, flushes)
        assertEquals(1, blocked)
    }
}
