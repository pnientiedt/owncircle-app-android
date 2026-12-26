package de.pnientiedt.owncircle.live

import de.pnientiedt.owncircle.api.Stream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.MqttCallback
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import kotlin.concurrent.thread

fun webSocketAddress(stream: Stream) = "wss://${stream.host}:443/mqtt"

/** MQTT 3.1.1 with the Paho client. */
class PahoConnector(private val address: (Stream) -> String = ::webSocketAddress) : StreamConnector {
    override suspend fun connect(stream: Stream, onMessage: (String) -> Unit, onLost: () -> Unit): AutoCloseable {
        // Paho blocks and cannot be interrupted: finish, then close again if nobody waits any more.
        var opened: AutoCloseable? = null
        try {
            withContext(NonCancellable + Dispatchers.IO) { opened = open(stream, onMessage, onLost) }
            currentCoroutineContext().ensureActive()
        } catch (e: CancellationException) {
            // Coming back from the other dispatcher throws as well, so the result is kept outside.
            opened?.close()
            throw e
        }
        return checkNotNull(opened)
    }

    private fun open(stream: Stream, onMessage: (String) -> Unit, onLost: () -> Unit): AutoCloseable {
        val client = MqttClient(address(stream), stream.clientId, MemoryPersistence())
        client.timeToWait = 10_000
        client.setCallback(object : MqttCallback {
            override fun connectionLost(cause: Throwable?) = onLost()
            override fun messageArrived(topic: String, message: MqttMessage) = onMessage(String(message.payload))
            override fun deliveryComplete(token: IMqttDeliveryToken?) = Unit
        })
        val options = MqttConnectOptions().apply {
            userName = stream.username
            password = stream.password.toCharArray()
            isCleanSession = true
            mqttVersion = MqttConnectOptions.MQTT_VERSION_3_1_1
            connectionTimeout = 10
            keepAliveInterval = 60
            isAutomaticReconnect = false
        }
        val close = AutoCloseable {
            thread {
                runCatching { client.disconnectForcibly(0, 1_000) }
                runCatching { client.close(true) }
            }
        }
        try {
            client.connect(options)
            client.subscribe(stream.topic, 1)
        } catch (e: Exception) {
            close.close()
            throw e
        }
        return close
    }
}
