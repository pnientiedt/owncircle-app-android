package de.pnientiedt.owncircle.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.os.PowerManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.core.content.edit
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.api.Circle
import de.pnientiedt.owncircle.api.KeyInfo
import de.pnientiedt.owncircle.api.Member
import de.pnientiedt.owncircle.api.PersonUsage
import de.pnientiedt.owncircle.api.UsageReport
import de.pnientiedt.owncircle.await
import de.pnientiedt.owncircle.pixel
import de.pnientiedt.owncircle.shows
import de.pnientiedt.owncircle.service.EventLog
import de.pnientiedt.owncircle.service.StateStore
import de.pnientiedt.owncircle.tracking.Effect
import de.pnientiedt.owncircle.tracking.Gps
import de.pnientiedt.owncircle.tracking.Places
import de.pnientiedt.owncircle.tracking.Position
import de.pnientiedt.owncircle.tracking.TrackingState
import de.pnientiedt.owncircle.ui.theme.LightColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.YearMonth
import java.time.ZoneOffset

/** "Me" as designed, in the real app. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class MeScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val backend = FakeBackend()

    /** Everything is allowed, so that nothing is in the way unless a test takes it away. */
    @Before
    fun allAllowed() {
        AppPrefs(app).onboarded = true
        AppGraph.get(app).backend = backend
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            Manifest.permission.ACTIVITY_RECOGNITION,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)
    }

    private fun me(check: () -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Me").performClick()
            compose.waitForIdle()
            check()
        }
    }

    private fun see(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
        compose.onNodeWithText(text).assertExists()
    }

    private fun open(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    private val sharing = isToggleable() and hasText("sharing", substring = true)

    @Test
    fun `with large text diagnostics and deleting stand one below the other, each as wide as it needs`() {
        RuntimeEnvironment.setFontScale(2f)
        me {
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Delete my data"))
            val diagnostics = compose.onNodeWithText("Diagnostics").getUnclippedBoundsInRoot()
            val delete = compose.onNodeWithText("Delete my data").getUnclippedBoundsInRoot()

            assertTrue(delete.top >= diagnostics.bottom)
        }
    }

    /** A page of 745 under the menu, as on a phone of 844 whose bars of the system take their room. */
    @Test
    @Config(qualifiers = "w390dp-h821dp-xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `at rest the last line stands whole above the menu, also where the system bars take room`() {
        backend.admin = true
        backend.consent = true
        me {
            val page = compose.onNode(hasScrollAction()).getUnclippedBoundsInRoot()
            val delete = compose.onNodeWithText("Delete my data").getUnclippedBoundsInRoot()

            assertTrue("$delete in $page", delete.bottom <= page.bottom)
        }
    }

    @Test
    fun `the big card says that the location is shared and when it was last reported`() {
        StateStore(app).save(TrackingState(sharing = true))
        AppGraph.get(app).deviceStore.lastConfirmed = System.currentTimeMillis() - 12 * 60_000

        me {
            compose.onNode(sharing).assertIsOn()
            compose.onNodeWithText("You are sharing your location").assertExists()
            compose.onNodeWithText("Last report 12 min ago").assertExists()
        }
    }

    @Test
    fun `switched off the big card says that the circle sees nothing`() = me {
        compose.onNode(sharing).assertIsOff()
        compose.onNodeWithText("You are not sharing").assertExists()
        compose.onNodeWithText("Your circle sees no location").assertExists()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the big card has the own colour while sharing`() {
        StateStore(app).save(TrackingState(sharing = true))

        me { assertEquals(LightColors.person(0), compose.onNode(sharing).pixel(0.5f, 0.06f)) }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the big card is grey while not sharing`() = me {
        assertEquals(Color(0xFF52616C), compose.onNode(sharing).pixel(0.5f, 0.06f))
    }

    @Test
    fun `with nothing in the way the card says that everything is fine`() = me {
        see("Everything is fine")
        see("Permissions granted, nothing waiting")
    }

    @Test
    fun `a problem stands there instead of everything is fine, with the way out`() {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, false)

        me {
            see("Battery optimisation may stop sharing")
            see("Open settings")
            compose.onNodeWithText("Everything is fine").assertDoesNotExist()
        }
    }

    @Test
    fun `waiting positions stand there with a button that sends them`() {
        AppGraph.get(app).queue.add(Effect.Report(Position(1.0, 2.0, 5f), emptySet(), true, System.currentTimeMillis()))

        me {
            see("1 position is waiting")
            see("Send now")
            compose.onNodeWithText("Everything is fine").assertDoesNotExist()
        }
    }

    @Test
    fun `the current place stands there with how it was recognised`() {
        StateStore(app).save(
            TrackingState(sharing = true, places = listOf(Places.home()), placeIds = setOf("home"), wifiPlaceIds = setOf("home")),
        )

        me {
            see("Home")
            see("Detected by Wi-Fi, GPS is off")
        }
    }

    @Test
    fun `a place recognised without wifi says so`() {
        StateStore(app).save(TrackingState(sharing = true, places = listOf(Places.home()), placeIds = setOf("home")))

        me { see("Detected by GPS") }
    }

    @Test
    fun `switched off nothing is said about where one is`() {
        // As switching off leaves it: the places are known, which one one is at is not looked at.
        StateStore(app).save(TrackingState(places = listOf(Places.home())))

        me {
            see("Your place")
            see("Not recognised while you are not sharing")
            compose.onNodeWithText("At no known place").assertDoesNotExist()
        }
    }

    @Test
    fun `away from the places it says that gps is running`() {
        StateStore(app).save(TrackingState(sharing = true, gps = Gps.CHECK))

        me {
            see("At no known place")
            see("GPS is running")
        }
    }

    @Test
    fun `resting away from the places it says that gps is off`() {
        StateStore(app).save(TrackingState(sharing = true, gps = Gps.OFF))

        me {
            see("At no known place")
            see("GPS is off")
        }
    }

    /** A circle in which the own colour and that of the other are not those of their places in a list. */
    private fun colouredCircle() {
        backend.circles += Circle("c1", "Family", "me", listOf(Member("me", "Alex", 2), Member("b", "Anna", 3)))
    }

    private fun keptColor() = app.getSharedPreferences("live", Context.MODE_PRIVATE).getInt("color", 0)

    /**
     * Until the circle of [colouredCircle] is there: the map asks for it after the settings of the
     * server, which come from another thread, which waitForIdle does not see.
     */
    private fun awaitOwnColor() {
        compose.await { keptColor() == 2 }
        compose.waitForIdle()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the big card takes the own colour from the circle and keeps it`() {
        colouredCircle()
        StateStore(app).save(TrackingState(sharing = true))

        me {
            awaitOwnColor()
            assertEquals(LightColors.person(2), compose.onNode(sharing).pixel(0.5f, 0.06f))
        }

        assertEquals(2, keptColor())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `without the circle the big card has the colour kept from before`() {
        app.getSharedPreferences("live", Context.MODE_PRIVATE).edit { putInt("color", 4) }
        StateStore(app).save(TrackingState(sharing = true))

        me { assertEquals(LightColors.person(4), compose.onNode(sharing).pixel(0.5f, 0.06f)) }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `in the statistics everybody has the colour of the circle`() {
        colouredCircle()
        backend.admin = true
        // The device that runs the test decides the month.
        val month = YearMonth.now(ZoneOffset.UTC).toString()
        backend.reports[month] = UsageReport(
            month,
            people = listOf(PersonUsage("b", "Anna", calls = 10, share = 1.0)),
        )

        me {
            awaitOwnColor()
            open("Statistics")
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Anna"))
            val row = compose.onNodeWithText("Anna")
            assertTrue(row.shows(LightColors.person(3)))
            assertFalse(row.shows(LightColors.person(0)))
        }
    }

    @Test
    fun `statistics are on the card only for the admin`() = me {
        see("Devices")
        compose.onNodeWithText("Statistics").assertDoesNotExist()
    }

    @Test
    fun `the admin has the statistics on the card`() {
        backend.admin = true

        me { see("Statistics") }
    }

    private fun assertNoMenu() = compose.onNodeWithText("Map").assertDoesNotExist()

    private fun back() {
        compose.onNode(hasContentDescription("Back")).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Map").assertExists()
    }

    @Test
    fun `the name is changed on a page of its own`() = me {
        open("Change name")
        assertNoMenu()
        compose.onNodeWithText("In ioBroker", substring = true).assertExists()

        compose.onNode(hasSetTextAction()).performTextReplacement("Sam")
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()

        assertEquals("Sam", backend.name)
        compose.onNodeWithText("Sam").assertExists()
    }

    @Test
    fun `the devices are a page where they are revoked`() {
        AppGraph.get(app).deviceStore.saveKey("d1", "secret")
        backend.devices += KeyInfo("d1", "Phone", 0)

        me {
            see("This phone")
            open("Devices")
            assertNoMenu()
            compose.onNodeWithText("Phone (this device)").assertExists()
            compose.onNodeWithText("Revoke").performClick()
            compose.onNodeWithText("Confirm").performClick()
            compose.waitForIdle()

            assertEquals(listOf("revokeDevice d1"), backend.calls)
            back()
        }
    }

    @Test
    fun `the diagnostics are a page with the events`() {
        EventLog(app).add(0, "something happened")

        me {
            open("Diagnostics")
            assertNoMenu()
            compose.onNodeWithText("something happened", substring = true).assertExists()
            back()
        }
    }

    @Test
    fun `the version is a page of its own`() = me {
        open("Version ${de.pnientiedt.owncircle.BuildConfig.VERSION_NAME}")
        assertNoMenu()
        compose.onNodeWithText("Version ${de.pnientiedt.owncircle.BuildConfig.VERSION_NAME}").assertExists()
        back()
    }
}
