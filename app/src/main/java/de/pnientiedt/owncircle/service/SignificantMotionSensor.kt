package de.pnientiedt.owncircle.service

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener

interface MotionSensor {
    fun set(on: Boolean)
}

/** A one shot sensor of the device. */
interface Trigger {
    /** False if the device refused. */
    fun request(onTrigger: () -> Unit): Boolean
    fun cancel()
}

/** Waits for significant motion, as long as wanted. Without the sensor in the device, nothing happens. */
class SignificantMotionSensor(
    private val trigger: Trigger?,
    private val onMotion: () -> Unit,
    private val onFailed: () -> Unit,
) : MotionSensor {
    private var waiting = false

    override fun set(on: Boolean) {
        if (trigger == null || on == waiting) return
        if (!on) {
            waiting = false
            trigger.cancel()
            return
        }
        waiting = trigger.request {
            waiting = false
            onMotion()
        }
        if (!waiting) onFailed()
    }
}

/** The wake up sensor of Android for significant motion, or null if the device has none. */
fun significantMotionTrigger(context: Context): Trigger? {
    val sensors = context.getSystemService(SensorManager::class.java) ?: return null
    val sensor = sensors.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION) ?: return null
    return object : Trigger {
        private var listener: TriggerEventListener? = null

        override fun request(onTrigger: () -> Unit): Boolean {
            val next = object : TriggerEventListener() {
                override fun onTrigger(event: TriggerEvent?) = onTrigger()
            }
            listener = next
            return sensors.requestTriggerSensor(next, sensor)
        }

        override fun cancel() {
            listener?.let { sensors.cancelTriggerSensor(it, sensor) }
            listener = null
        }
    }
}
