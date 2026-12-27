package de.pnientiedt.owncircle.push

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.ui.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS")
class ArrivalNotifierTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val now = LocalDateTime.parse("2026-12-27T17:06:00").atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val at = now - 60_000
    private var accepted = true
    private val data = mapOf(
        "type" to "leave", "personId" to "a", "personName" to "Anna", "placeId" to "w", "placeName" to "Work",
        "circleId" to "c1", "circleName" to "Family", "at" to "$at",
    )

    private val manager = app.getSystemService(NotificationManager::class.java)
    private fun receive(data: Map<String, String> = this.data) =
        ArrivalNotifier(app, Language(app), { accepted }, { now }).receive(data)
    private fun shown() = shadowOf(manager).allNotifications
    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    @Test
    fun `who, what and where, with the circle and the time of the event`() {
        receive()

        val notification = shown().single()
        assertEquals("Anna has left: Work", notification.title())
        assertEquals("Family · 5:05 PM", notification.text())
        assertEquals(at, notification.`when`)
        val channel = manager.getNotificationChannel(notification.channelId)
        assertEquals("Arrivals and departures", channel.name.toString())
    }

    @Test
    fun `an arrival`() {
        receive(data + ("type" to "arrive"))

        assertEquals("Anna has arrived: Work", shown().single().title())
    }

    @Test
    fun `in the language chosen in the app, not that of the phone`() {
        Language(app).choose("de")
        receive()

        assertEquals("Anna hat verlassen: Work", shown().single().title())
        assertEquals("Family · 17:05", shown().single().text())
    }

    @Test
    @Config(sdk = [31], qualifiers = "en-rUS")
    fun `in the chosen language also before Android 13`() {
        Language(app).choose("de")
        receive()

        assertEquals("Anna hat verlassen: Work", shown().single().title())
    }

    @Test
    fun `tapping opens the map of that circle`() {
        receive()

        val intent = shadowOf(shown().single().contentIntent).savedIntent
        assertEquals("c1", intent.getStringExtra(EXTRA_CIRCLE))
        assertEquals("de.pnientiedt.owncircle.ui.MainActivity", intent.component!!.className)
    }

    @Test
    fun `unknown types, missing fields and old events are dropped`() {
        receive(data + ("type" to "hello"))
        for (key in data.keys) receive(data - key)
        receive(data + ("at" to "soon"))
        receive(data + ("at" to "${now - 30 * 60_000 - 1}"))

        assertEquals(0, shown().size)
    }

    @Test
    fun `half an hour old is still shown`() {
        receive(data + ("at" to "${now - 30 * 60_000}"))

        assertEquals(1, shown().size)
    }

    @Test
    fun `not signed in, nothing is shown`() {
        accepted = false
        receive()

        assertEquals(0, shown().size)
    }

    @Test
    fun `what is shown goes when the person does`() {
        receive()
        manager.notify(1, Notification.Builder(app, "tracking").build())

        ArrivalNotifier.clear(app)

        assertEquals(1, shown().size)
        assertNull(shown().single().extras.getCharSequence(Notification.EXTRA_TITLE))
    }
}
