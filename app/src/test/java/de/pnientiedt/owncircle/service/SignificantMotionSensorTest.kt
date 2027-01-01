package de.pnientiedt.owncircle.service

import org.junit.Assert.assertEquals
import org.junit.Test

class SignificantMotionSensorTest {
    /** Like the one of Android: it tells of one movement and is then gone. */
    private class FakeTrigger : Trigger {
        var works = true
        var requests = 0
        var cancels = 0
        var waiting: (() -> Unit)? = null

        override fun request(onTrigger: () -> Unit): Boolean {
            requests++
            if (works) waiting = onTrigger
            return works
        }

        override fun cancel() {
            cancels++
            waiting = null
        }

        fun move() {
            val told = waiting
            waiting = null
            told?.invoke()
        }
    }

    private val trigger = FakeTrigger()
    private var movements = 0
    private var failures = 0
    private val sensor = SignificantMotionSensor(trigger, { movements++ }, { failures++ })

    @Test
    fun `asks once and again after a movement`() {
        sensor.set(true)
        sensor.set(true)
        assertEquals(1, trigger.requests)
        trigger.move()
        sensor.set(true)

        assertEquals(1, movements)
        assertEquals(2, trigger.requests)
    }

    @Test
    fun `stops waiting when switched off`() {
        sensor.set(false)
        assertEquals(0, trigger.cancels)
        sensor.set(true)
        sensor.set(false)

        assertEquals(1, trigger.cancels)
    }

    @Test
    fun `a refused request is told and tried again the next time`() {
        trigger.works = false
        sensor.set(true)
        sensor.set(true)

        assertEquals(2, failures)
    }

    @Test
    fun `without the sensor in the device nothing happens`() {
        val none = SignificantMotionSensor(null, { movements++ }, { failures++ })

        none.set(true)
        none.set(false)

        assertEquals(0, failures)
    }
}
