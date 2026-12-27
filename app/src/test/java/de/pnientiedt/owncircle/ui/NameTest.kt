package de.pnientiedt.owncircle.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeAuth
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.account.Registration
import de.pnientiedt.owncircle.api.Invitation
import de.pnientiedt.owncircle.noHandOver
import de.pnientiedt.owncircle.status.DeviceState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/** The name a person is shown with: asked for once, and changeable at any time. */
@RunWith(RobolectricTestRunner::class)
class NameTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val auth = FakeAuth()
    private val backend = FakeBackend(auth)
    private val prefs = AppPrefs(app)

    /** A new phone and account: the name is only a suggestion. */
    private fun unnamed() {
        backend.name = "alex.example"
        backend.nameChosen = false
    }

    private fun onboarding() = OnboardingViewModel(
        backend, auth, Registration(backend, DeviceStore(app), "Phone"), AppPrefs(app),
        { DeviceState(false, false, true, false, false, false) }, {},
    )

    private fun question() = NameViewModel(backend, AppPrefs(app))

    private fun circle(askName: (String) -> Unit = {}) =
        CircleViewModel(backend, "https://server.example", {}, noHandOver, AppPrefs(app), askName)

    private fun settings() =
        SettingsViewModel(backend, auth, {}, {}, noteName = { AppPrefs(app).nameChosen = it })

    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    // Setup

    @Test
    fun `the name is asked for after the notice and before the circle`() = runBlocking {
        unnamed()
        onboarding().signedIn()
        assertEquals(Step.NOTICE, onboarding().step)

        onboarding().consent()
        assertEquals(Step.NAME, onboarding().step)

        val model = onboarding()
        model.saveName("  Alex  ")

        assertEquals(Step.CIRCLE, model.step)
        assertEquals(Step.CIRCLE, onboarding().step)
        assertEquals("Alex", backend.name)
    }

    @Test
    fun `no circle is created or joined before the name, also if it was not known yet`() = runBlocking {
        unnamed()
        backend.invitations += Invitation("c9", "Friends", "Kim")
        prefs.consent = true
        // The call after the sign in did not get through.
        val model = onboarding()

        model.createCircle("Family")
        model.accept("c9")

        assertEquals(emptyList<String>(), backend.calls)
        assertEquals(Step.NAME, model.step)

        model.saveName("Alex")
        model.accept("c9")

        assertEquals(listOf("rename Alex", "accept c9"), backend.calls)
    }

    @Test
    fun `without a name of 1 to 50 characters the setup does not go on`() = runBlocking {
        unnamed()
        prefs.consent = true
        val model = onboarding()
        model.load()
        backend.calls.clear()

        model.saveName("   ")
        model.saveName("x".repeat(51))

        assertEquals(emptyList<String>(), backend.calls)
        assertEquals(Step.NAME, model.step)

        model.saveName(" " + "x".repeat(50) + " ")

        assertEquals(listOf("rename " + "x".repeat(50)), backend.calls)
    }

    @Test
    fun `a failure keeps the question and is put into words`() = runBlocking {
        unnamed()
        prefs.consent = true
        val model = onboarding()
        model.load()
        backend.failure = IOException("offline")

        model.saveName("Alex")

        assertEquals(Step.NAME, model.step)
        assertEquals(R.string.error_network, model.message)
    }

    @Test
    fun `a name chosen on another phone is not asked for again`() = runBlocking {
        unnamed()
        prefs.consent = true
        onboarding().load()
        assertEquals(Step.NAME, onboarding().step)

        backend.nameChosen = true
        onboarding().load()

        assertEquals(Step.CIRCLE, onboarding().step)
    }

    @Test
    fun `a backend that does not say is not asked about`() = runBlocking {
        backend.nameChosen = null
        prefs.consent = true
        val model = onboarding()
        model.load()

        assertEquals(Step.CIRCLE, model.step)
        model.createCircle("Family")

        assertEquals(Step.LOCATION, model.step)
    }

    @Test
    fun `the setup shows the question with the suggestion and who sees the name`() {
        unnamed()
        prefs.consent = true
        val model = onboarding()
        compose.setContent { OnboardingScreen(model, model.step) {} }
        runBlocking { model.load() }
        compose.waitForIdle()

        compose.onNodeWithText("What is your name?").assertExists()
        compose.onNodeWithText("The members of your circle and a connected ioBroker see this name.").assertExists()
        compose.onNode(hasSetTextAction()).assert(hasText("alex.example"))
        assertEquals(0, count("Later"))

        compose.onNode(hasSetTextAction()).performTextClearance()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("Alex")
        backend.failure = IOException("offline")
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("No connection to the server.").assertExists()
        compose.onNode(hasSetTextAction()).assert(hasText("Alex"))
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()

        assertEquals("Alex", backend.name)
        assertEquals(Step.CIRCLE, model.step)
    }

    @Test
    @Config(qualifiers = "de")
    fun `the setup asks in german`() {
        unnamed()
        prefs.consent = true
        val model = onboarding()
        runBlocking { model.load() }
        compose.setContent { OnboardingScreen(model, Step.NAME) {} }

        compose.onNodeWithText("Wie heißt du?").assertExists()
        compose.onNodeWithText("Die Mitglieder deines Circles und ein gekoppelter ioBroker sehen diesen Namen.")
            .assertExists()
    }

    // Accounts that were set up before

    @Test
    fun `an existing account is asked once, and after later never again`() = runBlocking {
        unnamed()
        prefs.onboarded = true
        val model = question()

        model.check()
        assertEquals("alex.example", model.suggestion)

        model.later()
        assertNull(model.suggestion)

        val calls = backend.meCalls
        question().also { it.check() }.let { assertNull(it.suggestion) }
        assertEquals(calls, backend.meCalls)
    }

    @Test
    fun `an unanswered question comes back at the next start`() = runBlocking {
        unnamed()
        question().check()

        val next = question()
        next.check()

        assertEquals("alex.example", next.suggestion)
    }

    @Test
    fun `once the name is chosen nothing is asked and nothing loaded`() = runBlocking {
        unnamed()
        val model = question()
        model.check()

        model.save(" Alex ")

        assertNull(model.suggestion)
        assertEquals(listOf("rename Alex"), backend.calls)
        val calls = backend.meCalls
        question().check()
        assertEquals(calls, backend.meCalls)
    }

    @Test
    fun `without the field or a connection nothing is asked, and it is tried again`() = runBlocking {
        backend.nameChosen = null
        val model = question()
        model.check()
        assertNull(model.suggestion)

        backend.failure = IOException("offline")
        model.check()
        assertNull(model.suggestion)
        assertNull(model.message)

        unnamed()
        model.check()
        assertEquals("alex.example", model.suggestion)
    }

    @Test
    fun `the question keeps the input when saving fails, and later closes it`() {
        unnamed()
        val model = question()
        runBlocking { model.check() }
        compose.setContent { NameQuestion(model) {} }
        compose.onNodeWithText("The members of your circle and a connected ioBroker see this name.").assertExists()

        compose.onNode(hasSetTextAction()).performTextReplacement("Alex")
        backend.failure = IOException("offline")
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("No connection to the server.").assertExists()
        compose.onNode(hasSetTextAction()).assert(hasText("Alex"))

        compose.onNodeWithText("Later").performClick()
        compose.waitForIdle()

        assertEquals(0, count("What is your name?"))
    }

    // Circle tab

    @Test
    fun `after later the name is still asked for before creating or joining a circle`() = runBlocking {
        unnamed()
        prefs.nameDeferred = true
        backend.invitations += Invitation("c9", "Friends", "Kim")
        val asked = mutableListOf<String>()
        val model = circle { asked += it }

        model.createCircle("Family")
        model.accept("c9")

        assertEquals(emptyList<String>(), backend.calls)
        assertEquals(listOf("alex.example", "alex.example"), asked)

        backend.nameChosen = true
        model.accept("c9")

        assertEquals(listOf("accept c9"), backend.calls)
    }

    @Test
    fun `the member list shows the new name`() = runBlocking {
        backend.circle()
        val circle = circle()
        circle.load()

        settings().rename("Sam")
        circle.load()

        assertEquals(listOf("Sam"), circle.circle?.members?.map { it.name })
    }

    // Settings

    private fun scrollTo(text: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))

    @Test
    fun `the settings show the name and change it`() {
        val model = settings()
        runBlocking { model.load() }
        var left = 0
        compose.setContent { NameScreen(model, back = { left++ }) }
        compose.waitForIdle()

        scrollTo("In ioBroker the folder of the person changes too (adapter 0.3.0 or newer); scripts that use it have to be adjusted.")
        compose.onNode(hasSetTextAction()).assert(hasText("Alex"))
        compose.onNodeWithText("Save").assertIsNotEnabled()

        compose.onNode(hasSetTextAction()).performTextReplacement("Sam")
        backend.failure = IOException("offline")
        compose.onNodeWithText("Save").performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()

        compose.onNode(hasSetTextAction()).assert(hasText("Sam"))
        assertEquals("Alex", backend.name)
        scrollTo("No connection to the server.")

        scrollTo("Save")
        compose.onNodeWithText("Save").performScrollTo().performClick()
        compose.waitForIdle()

        assertEquals("Sam", backend.name)
        assertEquals("Sam", model.name)
        assertEquals(true, prefs.nameChosen)
        assertEquals(1, left)
    }

    @Test
    fun `the settings confirm the suggested name as it is`() {
        unnamed()
        val model = settings()
        runBlocking { model.load() }
        compose.setContent { NameScreen(model, back = {}) }
        compose.waitForIdle()

        scrollTo("Save")
        compose.onNodeWithText("Save").performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()

        assertEquals(listOf("rename alex.example"), backend.calls)
        assertEquals(true, prefs.nameChosen)
        compose.onNodeWithText("Save").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "de")
    fun `the settings explain ioBroker in german`() {
        compose.setContent { NameScreen(settings(), back = {}) }

        scrollTo("In ioBroker ändert sich auch der Ordner der Person (ab Adapter 0.3.0); Skripte, die ihn verwenden, müssen angepasst werden.")
    }

    @Test
    fun `a name saved after the page was left closes nothing else`() {
        var left = 0
        var shown by mutableStateOf(true)
        val model = settings()
        runBlocking { model.load() }
        compose.setContent { if (shown) NameScreen(model, back = { left++ }) }
        compose.onNode(hasSetTextAction()).performTextReplacement("Sam")
        backend.gate = CompletableDeferred()
        compose.onNodeWithText("Save").performScrollTo().performClick()

        shown = false
        compose.waitForIdle()
        backend.gate!!.complete(Unit)
        compose.waitForIdle()

        assertEquals("Sam", model.name)
        assertEquals(0, left)
    }

    @Test
    fun `deleting the data forgets the shown name`() = runBlocking {
        val model = settings()
        model.load()
        assertEquals("Alex", model.name)

        model.askDeleteData()
        model.confirm()

        assertNull(model.name)
    }
}
