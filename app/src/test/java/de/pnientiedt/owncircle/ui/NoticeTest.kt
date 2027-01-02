package de.pnientiedt.owncircle.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.R
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The notice before the setup says what the privacy text says. */
@RunWith(RobolectricTestRunner::class)
class NoticeTest {
    private fun says(vararg words: String) {
        val notice = ApplicationProvider.getApplicationContext<Application>().getString(R.string.notice_text)
        words.forEach { assertTrue("$it is missing in: $notice", it in notice) }
    }

    @Test
    fun `addresses go to Nominatim, and wifis of places without one to the circle`() =
        says("Nominatim", "without a saved Wi-Fi", "name and identifier", "30 days")

    @Test
    @Config(qualifiers = "de")
    fun `the same in German`() = says("Nominatim", "ohne gespeichertes WLAN", "Name und Kennung", "30 Tage")
}
