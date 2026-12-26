package de.pnientiedt.owncircle.service

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StateStoreTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `the state stored by version 0_3_2 loads with everything it had`() {
        val old = """{"sharing":true,"placeIds":["home"],"wifiPlaceIds":["home"],"places":[{"id":"home",""" +
            """"circleId":"c1","name":"Home","lat":10.0,"lon":20.0,"radius":100.0,"home":true,""" +
            """"wifis":[{"ssid":"HomeNet","bssids":["aa:00:00:00:00:01"]}]}],""" +
            """"position":{"lat":10.0,"lon":20.0,"accuracy":100.0},"heartbeatAt":1800000,"timerAt":1800000}"""
        app.getSharedPreferences("tracking", Context.MODE_PRIVATE).edit { putString("state", old) }

        val state = StateStore(app).load()

        assertTrue(state.sharing)
        assertEquals(setOf("home"), state.placeIds)
        assertEquals("Home", state.places.single().name)
        assertEquals(1_800_000L, state.heartbeatAt)
        assertNull(state.placesSince)
        assertNull(state.placesCause)
    }
}
