package de.pnientiedt.owncircle.ui

import de.pnientiedt.owncircle.domain.member
import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.FakeConnector
import de.pnientiedt.owncircle.FakePasswordAuth
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.account.Tokens
import de.pnientiedt.owncircle.api.Day
import de.pnientiedt.owncircle.await
import de.pnientiedt.owncircle.api.Invitation
import de.pnientiedt.owncircle.api.Member
import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.api.Segment
import de.pnientiedt.owncircle.push.EXTRA_CIRCLE
import de.pnientiedt.owncircle.service.StateStore
import de.pnientiedt.owncircle.tracking.Places
import de.pnientiedt.owncircle.tracking.TrackingState
import de.pnientiedt.owncircle.update.FakeGitHub
import de.pnientiedt.owncircle.update.Updater
import de.pnientiedt.owncircle.update.Updates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64

/** The real wiring of the screens, without a server. */
@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `a new install starts with the sign in`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Continue with email").assertExists()
            compose.onNodeWithText("Continue with Google").assertExists()
        }
    }

    @Test
    fun `after the setup every tab opens`() {
        AppPrefs(app).onboarded = true
        AppGraph.get(app).backend = FakeBackend()

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.await(hasText("You are not in a circle yet."))
            compose.onNodeWithText("Circle").performClick()
            compose.onNodeWithText("Create circle").assertExists()
            compose.onNodeWithText("Me").performClick()
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Delete my data"))
            compose.onNodeWithText("Delete my data").assertExists()
        }
    }

    @Test
    @Config(qualifiers = "w390dp-h1400dp")
    fun `a stay saved as a place opens the form over the day, and leaving it returns there`() {
        AppPrefs(app).onboarded = true
        val today = LocalDate.now()
        val start = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val backend = FakeBackend().apply {
            circle()
            states += member("me", "Alex", lastSeen = System.currentTimeMillis())
            days["me/$today"] = Day(
                "me", "$today", start, start + 86_400_000,
                listOf(Segment("stay", start, start + 60_000, address = "Street 12", lat = 10.0, lon = 20.0)),
            )
        }
        AppGraph.get(app).apply {
            this.backend = backend
            connector = FakeConnector()
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.await(hasText("Alex"))
            compose.onNodeWithText("Alex").performClick()
            compose.await(hasText("Street 12"))
            compose.onNodeWithText("Street 12").performClick()
            compose.onNodeWithText("Save as place").performScrollTo().performClick()

            compose.await(hasText("New place"))
            compose.onNodeWithText("Map").assertDoesNotExist()
            compose.onNodeWithContentDescription("Back").performClick()

            compose.await(hasText("Street 12"))
            compose.onNodeWithText("New place").assertDoesNotExist()
            // A place may have been made: the day is asked for again.
            compose.waitForIdle()
            assertEquals(2, backend.dayCalls.size)
        }
        assertEquals(emptyList<String>(), backend.calls)
    }

    @Test
    fun `an account set up before is asked for the name over the tabs, and sharing stays`() {
        AppPrefs(app).onboarded = true
        StateStore(app).save(TrackingState(sharing = true))
        val backend = FakeBackend().apply { nameChosen = false }
        AppGraph.get(app).backend = backend

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("What is your name?").assertExists()
            compose.onNodeWithText("Later").performClick()
            compose.onNodeWithText("Map").assertExists()
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("What is your name?").assertDoesNotExist()
        }

        assertTrue(StateStore(app).load().sharing)
        assertEquals(emptyList<String>(), backend.calls)
    }

    @Test
    fun `answering on the circle tab shows the new name in the member list and leaves sharing alone`() {
        AppPrefs(app).onboarded = true
        AppPrefs(app).nameDeferred = true
        StateStore(app).save(TrackingState(sharing = true))
        val backend = FakeBackend().apply {
            name = "alex.example"
            nameChosen = false
            circle()
            invitations += Invitation("c9", "Friends", "Kim")
        }
        AppGraph.get(app).backend = backend

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Circle").performClick()
            compose.onNodeWithText("Accept").performClick()
            compose.onNode(hasSetTextAction() and hasText("alex.example")).performTextReplacement("Sam")
            compose.onNodeWithText("Save").performClick()

            compose.onNodeWithText("Sam").assertExists()
        }

        assertEquals(listOf("rename Sam"), backend.calls)
        assertTrue(StateStore(app).load().sharing)
        assertNull(shadowOf(app).nextStoppedService)
    }

    private fun newerRelease(github: FakeGitHub = FakeGitHub()) {
        AppGraph.get(app).updates =
            Updates(app, Updater(github.client), 100, true, System::currentTimeMillis, Dispatchers.Unconfined)
    }

    private val search = "Check for updates"

    private fun openSettings() {
        compose.onNodeWithText("Me").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Version", substring = true))
        compose.onNode(hasText("Version", substring = true)).performClick()
    }

    /** Taps the button and waits for what it says. */
    private fun searchSays(result: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(search))
        compose.onNodeWithText(search).performClick()
        compose.waitForIdle()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(result))
    }

    @Test
    fun `the settings search for updates and say what came of it`() {
        AppPrefs(app).onboarded = true
        val github = FakeGitHub().apply { status = 404 }
        newerRelease(github)

        ActivityScenario.launch(MainActivity::class.java).use {
            openSettings()
            searchSays("You have the newest version")

            github.offline = true
            searchSays("The search did not work")

            github.offline = false
            github.status = 200
            searchSays("Update found")
            compose.onNodeWithText(banner).assertExists()
        }
    }

    @Test
    fun `a build that takes no updates has no button to search`() {
        AppPrefs(app).onboarded = true

        ActivityScenario.launch(MainActivity::class.java).use {
            openSettings()
            compose.onNodeWithText(search).assertDoesNotExist()
        }
    }

    @Test
    @Config(qualifiers = "de")
    fun `the search is offered and answered in german`() {
        AppPrefs(app).onboarded = true
        newerRelease(FakeGitHub().apply { status = 404 })

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Ich").performClick()
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Version", substring = true))
            compose.onNode(hasText("Version", substring = true)).performClick()
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Nach Updates suchen"))
            compose.onNodeWithText("Nach Updates suchen").performClick()
            compose.waitForIdle()
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Du hast die neueste Version"))
        }
    }

    private val banner = "Update to 9.0.0 available"

    @Test
    fun `an update is shown during the setup`() {
        newerRelease()

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText(banner).assertExists()
            compose.onNodeWithText("Continue with email").assertExists()
        }
    }

    @Test
    fun `an update is shown on every tab`() {
        AppPrefs(app).onboarded = true
        newerRelease()

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText(banner).assertExists()
            listOf("Circle", "Me", "Map").forEach { tab ->
                compose.onNodeWithText(tab).performClick()
                compose.onNodeWithText(banner).assertExists()
            }
        }
    }

    @Test
    fun `a place opens from the circle page without the menu, back closes it`() {
        AppPrefs(app).onboarded = true
        AppGraph.get(app).backend = FakeBackend().apply { circle(places = listOf(Places.home())) }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithText("Circle").performClick()
            compose.onNode(hasText("100 m", substring = true) and hasClickAction()).performClick()
            compose.onNodeWithText("Edit place").assertExists()
            compose.onNodeWithText("Me").assertDoesNotExist()

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            compose.onNodeWithText("Places").assertExists()
            compose.onNodeWithText("Me").assertExists()
        }
    }

    @Test
    fun `the pages of invitations and ioBroker have no menu and survive turning the phone`() {
        AppPrefs(app).onboarded = true
        AppGraph.get(app).backend = FakeBackend().apply { circle() }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithText("Circle").performClick()
            compose.onNode(hasText("ioBroker") and hasClickAction()).performClick()
            compose.onNodeWithText("Pair ioBroker").assertExists()
            compose.onNodeWithText("Me").assertDoesNotExist()

            scenario.recreate()
            compose.waitForIdle()

            compose.onNodeWithText("Pair ioBroker").assertExists()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("Me").assertExists()
        }
    }

    @Test
    fun `signing in with e-mail on the app's own page goes on with the setup`() {
        val auth = FakePasswordAuth()
        AppGraph.get(app).passwordAuth = auth

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Continue with email").performClick()
            compose.onNode(hasSetTextAction() and hasText("E-mail address")).performTextReplacement("anna@example.org")
            compose.onNode(hasSetTextAction() and hasText("Password")).performTextReplacement("long enough password")
            compose.onNode(hasText("Sign in") and hasClickAction()).performClick()
            compose.waitForIdle()
        }

        assertEquals(listOf("signIn anna@example.org"), auth.calls)
    }

    @Test
    fun `the language is chosen on the first screen and stays`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Deutsch").performClick()
            compose.waitForIdle()
        }

        // Robolectric keeps the system setting but draws nothing from it; a device does both.
        assertEquals("de", Language(app).chosen)
    }

    @Test
    @Config(sdk = [31])
    fun `the language works the same before Android 13`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Deutsch").performClick()
            compose.waitForIdle()
            compose.onNodeWithText("Mit E-Mail fortfahren").assertExists()
        }
    }

    @Test
    fun `in the background there is no connection and no request, in front again at once`() {
        AppPrefs(app).onboarded = true
        val backend = FakeBackend().apply { circle() }
        val connector = FakeConnector()
        AppGraph.get(app).backend = backend
        AppGraph.get(app).connector = connector

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // The map asks for the settings of the server first, which come from another thread.
            compose.await { connector.open == 1 }

            scenario.moveToState(Lifecycle.State.CREATED)
            compose.waitForIdle()
            assertEquals(0, connector.open)
            val calls = backend.stateCalls
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofHours(3))
            assertEquals(calls, backend.stateCalls)

            scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitForIdle()
            assertEquals(1, connector.open)
            assertEquals(calls + 1, backend.stateCalls)
        }
    }

    @Test
    fun `no title bar of the system takes room from the map`() {
        AppPrefs(app).onboarded = true
        AppGraph.get(app).backend = FakeBackend()

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { assertNull(it.actionBar) }
        }
    }

    @Test
    fun `a tapped notification opens the map of its circle`() {
        AppPrefs(app).onboarded = true
        AppGraph.get(app).backend = FakeBackend().apply {
            circle("c1", "me")
            circle("c2", "me")
            circles.replaceAll { if (it.id == "c2") it.copy(name = "Friends") else it }
        }
        val intent = Intent(app, MainActivity::class.java).putExtra(EXTRA_CIRCLE, "c2")

        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            compose.await(hasText("Friends"))
            // Also while the app is open, on whatever page.
            compose.onNodeWithText("Me").performClick()
            scenario.onActivity { activity ->
                MainActivity::class.java.getDeclaredMethod("onNewIntent", Intent::class.java)
                    .apply { isAccessible = true }
                    .invoke(activity, Intent(app, MainActivity::class.java).putExtra(EXTRA_CIRCLE, "c1"))
            }
            compose.waitForIdle()
            compose.onNodeWithText("Family").assertExists()
        }
    }

    @Test
    fun `the notifications are a page of the circle`() {
        AppPrefs(app).onboarded = true
        AppGraph.get(app).backend = FakeBackend().apply { circle() }

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Circle").performClick()
            compose.onNodeWithText("Notifications").performClick()
            compose.onNodeWithText("Report arrivals and departures").assertExists()
            compose.onNodeWithText("Me").assertDoesNotExist()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("Places").assertExists()
        }
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w390dp-h844dp")
    fun `the day, the selection and the large map survive turning the phone, back closes the large map`() {
        AppPrefs(app).onboarded = true
        val today = LocalDate.now()
        val start = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        AppGraph.get(app).backend = FakeBackend().apply {
            circle()
            states += MemberState("me", "Alex")
            days["me/$today"] = Day(
                "me", "$today", start, start + 86_400_000,
                listOf(Segment("stay", start, start + 3_600_000, "h", "Cottage", lat = 1.0, lon = 2.0)),
            )
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // The map asks for the settings of the server first, which come from another thread.
            val person = hasText("Alex", substring = true) and hasClickAction()
            compose.await(person)
            compose.onNode(person).performClick()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Cottage"))
            compose.onNode(hasText("Cottage")).performClick()
            // As drawn, the day of a person has no main menu; the arrow leads back.
            compose.onNodeWithText("Circle").assertDoesNotExist()
            compose.onNodeWithContentDescription("Show large map").performClick()

            scenario.recreate()
            compose.waitForIdle()

            compose.onNodeWithContentDescription("Back to the day ring").assertExists()
            compose.onNodeWithText("Cottage").assertExists()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()

            compose.onNodeWithContentDescription("Back to the day ring").assertDoesNotExist()
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Cottage"))
            compose.onNode(hasText("Cottage")).assertIsSelected()
        }
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp")
    fun `after deleting one's data the same person starts with nothing from before`() = afterDeleting("me")

    @Test
    @Config(qualifiers = "w390dp-h844dp")
    fun `after deleting one's data somebody else starts with nothing of the old account`() = afterDeleting("other")

    private fun afterDeleting(next: String) {
        AppPrefs(app).onboarded = true
        val backend = FakeBackend().apply {
            circle()
            circles.replaceAll { it.copy(members = it.members + Member("a", "Anna", 1)) }
        }
        AppGraph.get(app).backend = backend
        signIn("me")

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithText("Circle").performClick()
            compose.onNodeWithText("Notifications").performClick()
            compose.onNodeWithText("When Anna").assertExists()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("Me").performClick()
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Delete my data"))
            compose.onNodeWithText("Delete my data").performClick()
            compose.onNodeWithText("Confirm").performClick()
            compose.waitForIdle()
            assertTrue("deleteMe" in backend.calls)

            // Signing in again, on a new account.
            backend.consent = null
            backend.notificationsFailure = IOException("offline")
            signIn(next)
            AppPrefs(app).onboarded = true
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitForIdle()

            compose.onNodeWithText("Your circle can now see your day too").assertExists()
            compose.onNodeWithText("Not now").performScrollTo().performClick()
            compose.onNodeWithText("Circle").performClick()
            compose.onNodeWithText("Notifications").performClick()
            compose.onNodeWithText("When Anna").assertDoesNotExist()
        }
    }

    private fun signIn(person: String) {
        val claims = Base64.getUrlEncoder().encodeToString("""{"sub":"$person"}""".toByteArray())
        runBlocking { AppGraph.get(app).session.accept(Tokens("x.$claims.y", "r", Long.MAX_VALUE)) }
    }
}
