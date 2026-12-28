package de.pnientiedt.owncircle.ui

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.api.CircleUsage
import de.pnientiedt.owncircle.api.CostService
import de.pnientiedt.owncircle.api.Costs
import de.pnientiedt.owncircle.api.DayCalls
import de.pnientiedt.owncircle.api.PersonUsage
import de.pnientiedt.owncircle.api.PersonUsageReply
import de.pnientiedt.owncircle.api.UsageReport
import de.pnientiedt.owncircle.ui.theme.OwnTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

private fun report(month: String, costs: Costs? = null) = UsageReport(
    month, "2026-12-26", costs,
    listOf(
        PersonUsage("p", "Alex", listOf("Family"), calls = 24_000, share = 0.6, costMicros = 300_000),
        PersonUsage(null, null, emptyList(), calls = 5, share = 0.4, costMicros = 5_000),
    ),
    listOf(CircleUsage("c", "Family", "Alex", listOf("Alex", "Anna"), calls = 40_000, costMicros = 450_000)),
)

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp")
class UsageTest {
    @get:Rule
    val compose = createComposeRule()

    private var clock = LocalDateTime.parse("2026-12-27T12:00:00").atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
    private val backend = FakeBackend()
    private val model = UsageViewModel(backend) { clock }

    private fun show() {
        model.open()
        compose.setContent { OwnTheme { UsageScreen(model, back = {}) } }
        compose.waitForIdle()
    }

    private fun see(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
        compose.onNodeWithText(text).assertExists()
    }

    private val costs = Costs(
        "2026-12-26", 500_000,
        listOf(
            CostService("Lambda", 90_000), CostService("DynamoDB", 220_000), CostService("IoT", 120_000),
            CostService("S3", 40_000), CostService("Route 53", 30_000),
        ),
    )

    @Test
    fun `costs, people and circles of the month`() {
        backend.reports["2026-12"] = report("2026-12", costs)
        show()

        see("December")
        see("$0.50")
        see("DynamoDB")
        see("Others")
        see("Alex")
        see("$0.30")
        see("24,000 calls")
        see("60%")
        see("Deleted accounts")
        see("< $0.01")
        see("Family")
        see("Alex (creator), Anna")
        see("40,000 calls")
    }

    @Test
    fun `with large text the field of the month stays large enough to tap`() {
        model.open()
        compose.setContent {
            val density = Density(LocalDensity.current.density, 3f)
            OwnTheme { CompositionLocalProvider(LocalDensity provides density) { UsageScreen(model, back = {}) } }
        }

        compose.onNodeWithTag("month").assertHeightIsAtLeast(44.dp)
    }

    private fun showLarge() {
        model.open()
        compose.setContent {
            val density = Density(LocalDensity.current.density, 2f)
            OwnTheme { CompositionLocalProvider(LocalDensity provides density) { UsageScreen(model, back = {}) } }
        }
        compose.waitForIdle()
    }

    private fun below(lower: String, upper: SemanticsNodeInteraction) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(lower))
        assertTrue(compose.onNodeWithText(lower).getUnclippedBoundsInRoot().top >= upper.getUnclippedBoundsInRoot().bottom)
    }

    @Test
    fun `with large text the month stands below the title, which keeps its words whole`() {
        showLarge()

        val title = compose.onNodeWithText("Statistics").getUnclippedBoundsInRoot()
        assertTrue(compose.onNodeWithTag("month").getUnclippedBoundsInRoot().top >= title.bottom)
    }

    @Test
    fun `with large text the amounts of a circle stand below its members`() {
        backend.reports["2026-12"] = report("2026-12", costs)
        showLarge()

        below("40,000 calls", compose.onNodeWithText("Alex (creator), Anna"))
    }

    @Test
    fun `with only deleted accounts the sums and the footnote can still be opened`() {
        backend.reports["2026-12"] = report("2026-12", costs).let { it.copy(people = it.people.filter { p -> p.personId == null }) }
        show()
        see("Show the calls one by one")

        compose.onNodeWithText("Show the calls one by one").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Costs by share of the calls.", substring = true).assertExists()
        compose.onNodeWithText("0 positions", substring = true).assertExists()
    }

    @Test
    fun `when the days of a person cannot be loaded the sums can still be opened`() {
        backend.reports["2026-12"] = report("2026-12", costs)
        backend.personDaysFailure = IOException("offline")
        show()
        see("Show the calls one by one")

        compose.onNodeWithText("Show the calls one by one").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Costs by share of the calls.", substring = true).assertExists()
    }

    @Test
    fun `the calls opened while the days are loading stay open when they arrive`() {
        backend.reports["2026-12"] = report("2026-12", costs)
        val gate = CompletableDeferred<Unit>()
        backend.personDaysGate = gate
        backend.personDays = PersonUsageReply(listOf(DayCalls("2026-12-01", 3, mapOf("GET /v1/me" to 3))))
        show()
        see("Show the calls one by one")
        compose.onNodeWithText("Show the calls one by one").performClick()
        compose.waitForIdle()

        gate.complete(Unit)
        compose.waitForIdle()

        compose.onNodeWithText("Costs by share of the calls.", substring = true).assertExists()
        compose.onNodeWithText("GET /v1/me: 3").assertExists()
    }

    @Test
    fun `without cost data it says so and no amounts are made up`() {
        backend.reports["2026-12"] = report("2026-12")
        show()

        see("Costs not available yet")
        see("24,000 calls")
        compose.onNodeWithText("$0.30").assertDoesNotExist()
    }

    @Test
    fun `another person opens to the calls per day and kind`() {
        backend.reports["2026-12"] = report("2026-12").let {
            it.copy(people = it.people + PersonUsage("a", "Anna", listOf("Family"), calls = 5, share = 0.1))
        }
        backend.personDays = PersonUsageReply(
            listOf(DayCalls("2026-12-01", 3, mapOf("GET /v1/me" to 3)), DayCalls("2026-12-02", 2, mapOf("GET /v1/me" to 2))),
        )
        show()
        see("Anna")

        compose.onNodeWithText("Anna").performClick()

        see("Anna, calls per day")
        see("Positions 0, map and history 0, management 5")
        assertEquals("a/2026-12", backend.usageCalls.last())
    }

    @Test
    fun `another month is chosen from the list, which ends with this one`() {
        show()

        compose.onNodeWithText("December").performClick()
        compose.onNodeWithText("January 2027").assertDoesNotExist()
        compose.onNodeWithText("November").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("November").assertExists()
        assertEquals(listOf("2026-12", "2026-11"), backend.usageCalls)
    }

    @Test
    fun `a late report of a month left behind changes nothing`() {
        val gate = CompletableDeferred<Unit>()
        backend.usageGates["2026-12"] = gate
        backend.reports["2026-12"] = report("2026-12", costs)
        show()

        compose.onNodeWithText("December").performClick()
        compose.onNodeWithText("November").performClick()
        compose.waitForIdle()
        gate.complete(Unit)
        compose.waitForIdle()

        compose.onNodeWithText("$0.50").assertDoesNotExist()
        see("No numbers for this month yet.")
    }

    @Test
    fun `after a failure it asks again only on request`() {
        backend.usageFailure = IOException("offline")
        show()
        clock += 3_600_000
        compose.mainClock.advanceTimeBy(3_600_000)
        assertEquals(1, backend.usageCalls.size)

        backend.usageFailure = null
        compose.onNodeWithText("Try again").performClick()
        compose.waitForIdle()

        assertEquals(2, backend.usageCalls.size)
    }

    private fun routes() {
        backend.reports["2026-12"] = report("2026-12")
        backend.personDays = PersonUsageReply(
            listOf(
                DayCalls(
                    "2026-12-01", 10,
                    mapOf("POST /v1/positions" to 6L, "GET /v1/circles/{id}/state" to 3L, "GET /v1/me" to 1L),
                ),
            ),
        )
    }

    @Test
    fun `the first person is chosen, with the calls per day and what they were`() {
        routes()
        show()
        see("Alex")

        compose.onNodeWithText("Alex").assertIsSelected()
        see("Alex, calls per day")
        see("Positions 6, map and history 3, management 1")
        see("1 Dec")
    }

    @Test
    fun `the split opens the calls one by one`() {
        routes()
        show()
        see("Positions 6, map and history 3, management 1")

        compose.onNodeWithText("Positions 6, map and history 3, management 1").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("POST /v1/positions: 6").assertExists()
        compose.onNodeWithText("Costs by share of the calls.", substring = true).assertExists()
    }

    @Test
    fun `the month is chosen from the field at the top`() {
        show()

        compose.onNodeWithText("December").performClick()
        compose.onNodeWithText("October").performClick()
        compose.waitForIdle()

        assertEquals("2026-10", backend.usageCalls.last())
        compose.onNodeWithText("October").assertExists()
    }

    @Test
    fun `figures of yesterday say so`() {
        backend.reports["2026-12"] = report("2026-12", costs)
        show()

        see("As of yesterday")
    }

    @Test
    fun `amounts and shares the way each language writes them`() {
        assertEquals("0,30 $", money(300_000, Locale.GERMANY))
        assertEquals("< 0,01 $", money(9_999, Locale.GERMANY))
        assertEquals("$0.01", money(10_000, Locale.US))
        assertEquals("$0.00", money(0, Locale.US))
        assertEquals("60 %", percent(0.6, Locale.GERMANY))
        assertEquals("60%", percent(0.6, Locale.US))
    }
}

@RunWith(RobolectricTestRunner::class)
class UsageEntryTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun me(admin: Boolean, check: () -> Unit) {
        AppPrefs(app).onboarded = true
        AppGraph.get(app).backend = FakeBackend().apply { this.admin = admin }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Me").performClick()
            check()
        }
    }

    @Test
    fun `the admin finds the statistics under Me`() = me(admin = true) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Statistics"))
        compose.onNodeWithText("Statistics").performClick()
        compose.onNodeWithTag("month").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithTag("month").assertDoesNotExist()
    }

    @Test
    fun `nobody else sees them`() = me(admin = false) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Delete my data"))
        compose.onNodeWithText("Statistics").assertDoesNotExist()
    }
}
