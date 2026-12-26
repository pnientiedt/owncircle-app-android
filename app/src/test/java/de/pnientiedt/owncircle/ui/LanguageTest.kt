package de.pnientiedt.owncircle.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class LanguageTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var signedIn = false
    private var asked = 0

    private fun preselect(answer: suspend () -> String?) = runBlocking {
        LocalePreselect(app, Language(app), { signedIn }) {
            asked++
            answer()
        }.run()
    }

    @Test
    @Config(qualifiers = "de")
    fun `the answer by country wins over the language of the phone, and is asked once`() {
        preselect { "en" }

        assertEquals("en", Language(app).current)
        assertEquals("en", Language(app).chosen)

        preselect { "de" }
        assertEquals(1, asked)
        assertEquals("en", Language(app).current)
    }

    @Test
    @Config(qualifiers = "de")
    fun `without an answer the phone decides, and the next start asks again, until the sign in`() {
        preselect { null }
        preselect { throw java.io.IOException("offline") }

        assertEquals("de", Language(app).current)
        assertNull(Language(app).chosen)
        assertEquals(2, asked)

        signedIn = true
        preselect { "en" }
        signedIn = false
        preselect { "en" }
        assertEquals(2, asked)
        assertEquals("de", Language(app).current)
    }

    @Test
    fun `what the person chose while the answer was under way counts`() = runBlocking {
        val answer = CompletableDeferred<String?>()
        val running = async { LocalePreselect(app, Language(app), { false }) { answer.await() }.run() }
        yield()

        Language(app).choose("de")
        answer.complete("en")
        running.await()

        assertEquals("de", Language(app).current)
    }

    @Test
    @Config(qualifiers = "de")
    fun `an update from 0_3_2 keeps its language and asks nothing`() {
        signedIn = true

        preselect { "en" }

        assertEquals(0, asked)
        assertNull(Language(app).chosen)
        assertEquals("de", Language(app).current)
    }

    @Test
    @Config(qualifiers = "fr")
    fun `another language of the phone is english`() {
        assertEquals("en", Language(app).current)
    }

    @Test
    fun `from Android 13 the choice is the system's language for this app`() {
        Language(app).choose("de")

        val manager = app.getSystemService(android.app.LocaleManager::class.java)
        assertEquals("de", manager.applicationLocales.toLanguageTags())
        assertEquals("de", Language(app).chosen)
    }

    @Test
    @Config(sdk = [31])
    fun `before Android 13 the app brings its own context in the chosen language`() {
        assertEquals("Sharing your location", Language(app).wrap(app).getString(R.string.notification_sharing))

        Language(app).choose("de")

        assertEquals("de", Language(app).current)
        assertEquals("Dein Standort wird geteilt", Language(app).wrap(app).getString(R.string.notification_sharing))
        assertEquals("Keine Verbindung zum Server.", Language(app).wrap(app).getString(R.string.error_network))
    }

    @Test
    fun `both languages have the same texts`() {
        fun names(file: String) = Regex("<string name=\"([a-z0-9_]+)\"([^>]*)>")
            .findAll(java.io.File("src/main/res/$file/strings.xml").readText())
            .filterNot { "translatable=\"false\"" in it.groupValues[2] }
            .map { it.groupValues[1] }
            .toSet()

        assertEquals(names("values"), names("values-de"))
    }
}
