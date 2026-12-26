package de.pnientiedt.owncircle.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.domain.member
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class StatusTextTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val zone = ZoneId.of("Europe/Berlin")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private val now = at("2026-06-10T18:30:00")

    private fun text(member: de.pnientiedt.owncircle.api.MemberState) = statusText(app, member, now, zone)

    @Test
    @Config(qualifiers = "de")
    fun `the states in german`() {
        assertEquals("Keine Meldung seit 16:20", text(member(lastSeen = at("2026-06-10T16:20:00"))))
        assertEquals("Teilt den Standort nicht", text(member(sharing = false)))
        assertEquals("Noch keine Meldung", text(member(lastSeen = null)))
        assertEquals("Zuhause seit 17:45", text(member(lastSeen = now, place = "Zuhause", placeSince = at("2026-06-10T17:45:00"))))
        assertEquals("Unterwegs, 3,2 km bis Zuhause", text(member(lastSeen = now, distanceHome = 3_200)))
        assertEquals("Unterwegs", text(member(lastSeen = now)))
    }

    @Test
    @Config(qualifiers = "de")
    fun `a time more than a day ago comes with its date`() {
        assertEquals(
            "Keine Meldung seit 08.06., 16:20",
            text(member(lastSeen = at("2026-06-08T16:20:00"))),
        )
    }

    @Test
    fun `the states in english`() {
        assertEquals("Not sharing location", text(member(sharing = false)))
        assertEquals("On the way, 850 m from home", text(member(lastSeen = now, distanceHome = 850)))
    }
}
