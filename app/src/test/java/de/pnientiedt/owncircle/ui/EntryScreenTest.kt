package de.pnientiedt.owncircle.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.hasSetTextAction
import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeAuth
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.FakePasswordAuth
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.account.NotInvited
import de.pnientiedt.owncircle.account.Registration
import de.pnientiedt.owncircle.account.SignInProblem
import de.pnientiedt.owncircle.api.Config as ServerConfig
import de.pnientiedt.owncircle.api.MapStyles
import de.pnientiedt.owncircle.status.DeviceState
import de.pnientiedt.owncircle.ui.map.StartMap
import de.pnientiedt.owncircle.ui.theme.OwnTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/** The pages before the app: start, the sign in with e-mail and the setup. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp")
class EntryScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val auth = FakeAuth()
    private val backend = FakeBackend(auth)
    private val prefs = AppPrefs(app)
    private val password = FakePasswordAuth()
    private var device = DeviceState(false, false, true, false, false, false)

    private fun onboarding() = OnboardingViewModel(
        backend, auth, Registration(backend, DeviceStore(app), "Phone"), prefs, { device }, {},
    )

    private fun account(step: AccountStep) = AccountViewModel(password, app).also { it.open(step) }

    private fun show(fontScale: Float = 1f, content: @Composable () -> Unit) {
        compose.setContent {
            val density = Density(LocalDensity.current.density, fontScale)
            CompositionLocalProvider(LocalDensity provides density) { OwnTheme { content() } }
        }
        compose.waitForIdle()
    }

    private fun top(text: String) = compose.onNodeWithText(text).getUnclippedBoundsInRoot().top
    private fun button(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label))
    private fun height() = compose.onRoot().getUnclippedBoundsInRoot().bottom

    // Start screen

    @Test
    fun `the start screen has the language, the ring with two people, the headline and the ways in at the bottom`() {
        show { StartScreen("en", {}, google = {}, email = {}) }

        compose.onNodeWithText("Deutsch").assertIsDisplayed()
        compose.onNodeWithTag("startRing").assertIsDisplayed()
        compose.onAllNodesWithTag("startPerson").assertCountEquals(2)
        val ring = compose.onNodeWithTag("startRing").getUnclippedBoundsInRoot()
        assertTrue(ring.right - ring.left >= 330.dp)
        assertTrue(top("Know where you all are. Just you.") > ring.bottom)
        assertTrue(top("Continue with Google") < top("Continue with email"))
        assertTrue(top("Continue with email") < top("By invitation only"))
        assertTrue(compose.onNodeWithText("By invitation only").getUnclippedBoundsInRoot().bottom >= height() - 40.dp)
        compose.onNodeWithText("© OpenMapTiles, © OpenStreetMap, OpenFreeMap").assertIsDisplayed()
    }

    @Test
    fun `a refusal on the start screen is the coloured notice`() {
        val model = onboarding()
        auth.signedIn = false
        model.signInFailed(NotInvited())
        show { OnboardingScreen(model, Step.SIGN_IN) {} }

        compose.onNodeWithTag("notice").assertIsDisplayed()
        compose.onNodeWithText("This address has not been invited").assertIsDisplayed()
    }

    @Test
    fun `another failure of the sign in is the same notice`() {
        val model = onboarding()
        model.signInFailed(IOException("offline"))
        show { OnboardingScreen(model, Step.SIGN_IN) {} }

        compose.onNodeWithTag("notice").assertIsDisplayed()
        compose.onNodeWithText("No connection to the server.").assertIsDisplayed()
    }

    private var asked: Triple<String, Double, Double>? = null

    private fun startMap(config: suspend () -> ServerConfig, dark: Boolean = false, draws: Boolean = true) {
        compose.setContent {
            OwnTheme(dark) {
                StartMap(config, map = { style, lat, lon, shown, _, modifier ->
                    asked = Triple(style, lat, lon)
                    if (draws) shown()
                    Box(modifier.testTag("fakeMap"))
                })
            }
        }
        compose.waitForIdle()
    }

    private val server = ServerConfig("r", "d", "c", mapStyles = MapStyles("https://example.org/light", "https://example.org/dark"))

    @Test
    fun `the map of the start screen shows a fixed spot in the middle of Muenster in the style of the server`() {
        startMap({ server })

        assertEquals("https://example.org/light", asked?.first)
        assertEquals(51.962, asked!!.second, 0.005)
        assertEquals(7.628, asked!!.third, 0.005)
        compose.onNodeWithTag("calm").assertDoesNotExist()
    }

    @Test
    fun `the map of the start screen is dark in the dark`() {
        startMap({ server }, dark = true)

        assertEquals("https://example.org/dark", asked?.first)
    }

    @Test
    fun `without the server there is a calm ground and no map`() {
        startMap({ throw IOException("offline") })

        compose.onNodeWithTag("calm").assertExists()
        compose.onNodeWithTag("fakeMap").assertDoesNotExist()
    }

    @Test
    fun `until the map is drawn the calm ground covers it`() {
        startMap({ server }, draws = false)

        compose.onNodeWithTag("calm").assertExists()
    }

    // Sign in with e-mail

    @Test
    fun `the sign in page has its arrow back, fields with their labels above and the button at the bottom`() {
        val model = account(AccountStep.LOGIN)
        show { AccountScreen(model) }

        // The label is the head of the field, its box stands below.
        val label = compose.onNodeWithText("E-mail address", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val whole = field("E-mail address").getUnclippedBoundsInRoot()
        assertTrue(whole.top == label.top && whole.bottom >= label.bottom + 48.dp)
        field("Password").assertIsDisplayed()
        assertTrue(top("Forgot password?") > field("Password").getUnclippedBoundsInRoot().bottom)
        assertTrue(button("Sign in").getUnclippedBoundsInRoot().bottom > height() - 110.dp)
        assertTrue(top("No account yet?") > button("Sign in").getUnclippedBoundsInRoot().bottom)

        compose.onNodeWithContentDescription("Back").performClick()

        assertEquals(AccountStep.NONE, model.step)
    }

    private fun contentType(label: String, type: androidx.compose.ui.autofill.ContentType) =
        field(label).assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentType, type))

    @Test
    fun `password managers know what the fields are`() {
        val model = account(AccountStep.LOGIN)
        show { AccountScreen(model) }

        contentType("E-mail address", androidx.compose.ui.autofill.ContentType.EmailAddress)
        contentType("Password", androidx.compose.ui.autofill.ContentType.Password)

        compose.runOnIdle { model.open(AccountStep.REGISTER) }
        contentType("Password", androidx.compose.ui.autofill.ContentType.NewPassword)
        contentType("Repeat password", androidx.compose.ui.autofill.ContentType.NewPassword)

        compose.runOnIdle { model.open(AccountStep.CODE) }
        contentType("Code from the e-mail", androidx.compose.ui.autofill.ContentType.SmsOtpCode)
    }

    @Test
    fun `the code is shown in groups of three and sent without them`() {
        val model = account(AccountStep.CODE)
        show { AccountScreen(model) }

        field("Code from the e-mail").performTextInput("482913")
        compose.waitForIdle()

        field("Code from the e-mail").assert(hasText("482 913"))
        assertEquals("482913", model.code)
        compose.onNodeWithText("Back to sign in").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(AccountStep.LOGIN, model.step)
    }

    @Test
    fun `a heading of one long word is divided at a syllable, not anywhere`() {
        val layouts = mutableListOf<TextLayoutResult>()
        val model = onboarding()
        show { OnboardingScreen(model, Step.NOTIFICATIONS) {} }

        compose.onNodeWithText("Notifications").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }

        assertEquals(Hyphens.Auto, layouts.single().layoutInput.style.hyphens)
    }

    @Test
    fun `the code stands in the middle of its field`() {
        val model = account(AccountStep.CODE)
        model.code = "482913"
        show { AccountScreen(model) }
        val layouts = mutableListOf<TextLayoutResult>()

        field("Code from the e-mail").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }

        val text = layouts.single()
        val box = field("Code from the e-mail").getUnclippedBoundsInRoot()
        assertTrue(text.size.width.dp >= box.right - box.left - 40.dp)
        assertEquals(text.getLineLeft(0), text.size.width - text.getLineRight(0), 2f)
    }

    @Test
    fun `a code pasted with a space is taken without it`() {
        val model = account(AccountStep.RESET)
        show { AccountScreen(model) }

        field("Code from the e-mail").performTextInput("482 913")
        compose.waitForIdle()

        assertEquals("482913", model.code)
    }

    @Test
    @Config(qualifiers = "de-w390dp-h844dp")
    fun `an address that is not invited offers to try again`() {
        val model = account(AccountStep.REGISTER)
        model.email = "name@example.de"
        model.password = "long enough password"
        model.repeat = model.password
        password.failure = SignInProblem(SignInProblem.Kind.NOT_INVITED)
        runBlocking { model.submit() }
        show { AccountScreen(model) }

        compose.onNodeWithText("Diese Adresse ist nicht eingeladen").assertIsDisplayed()
        button("Noch einmal versuchen").assertIsDisplayed()
        compose.onNodeWithText("Schon ein Konto?").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w390dp-h400dp")
    fun `with the keyboard open the field and the button can still be reached`() {
        val model = account(AccountStep.REGISTER)
        show { AccountScreen(model) }

        field("Repeat password").performScrollTo().assertIsDisplayed()
        button("Sign up").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `a field says its name and what was typed`() {
        val model = account(AccountStep.LOGIN)
        model.email = "alex@example.org"
        show { AccountScreen(model) }

        compose.onNode(hasSetTextAction() and hasText("E-mail address"))
            .assert(hasText("alex@example.org"))
            // A description of its own would be read instead of what was typed.
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    }

    @Test
    fun `a password field says its name and never the password`() {
        val model = account(AccountStep.LOGIN)
        model.password = "a secret one"
        show { AccountScreen(model) }

        val field = compose.onNode(hasSetTextAction() and hasText("Password")).fetchSemanticsNode().config

        assertTrue(SemanticsProperties.Password in field)
        assertEquals("\u2022".repeat(12), field[SemanticsProperties.EditableText].text)
    }

    // Setup

    @Test
    @Config(qualifiers = "w390dp-h320dp")
    fun `each step of the setup starts at its top, also with large text`() {
        var shown by mutableStateOf(Step.NOTICE)
        val model = onboarding()
        show(fontScale = 2f) { OnboardingScreen(model, shown) {} }
        val start = compose.onNodeWithTag("stepSymbol").getUnclippedBoundsInRoot().top
        button("Agree").performScrollTo()
        assertTrue("the notice scrolls", compose.onNodeWithTag("stepSymbol").getUnclippedBoundsInRoot().top < start)

        shown = Step.BATTERY
        compose.waitForIdle()

        assertEquals(start, compose.onNodeWithTag("stepSymbol").getUnclippedBoundsInRoot().top)
    }

    private fun step(step: Step, title: String, main: String, later: Boolean = false) {
        val model = onboarding()
        show { OnboardingScreen(model, step) {} }

        compose.onNodeWithTag("stepSymbol").assertIsDisplayed()
        compose.onAllNodesWithText(title)[0].assertIsDisplayed()
        val button = button(main).getUnclippedBoundsInRoot()
        assertTrue("$main at the bottom", button.bottom > height() - if (later) 90.dp else 40.dp)
        assertTrue(button.right - button.left >= 320.dp)
        if (later) assertTrue(top("Later") >= button.bottom) else compose.onAllNodesWithText("Later").assertCountEquals(0)
    }

    @Test
    fun `the privacy notice is a step as designed`() = step(Step.NOTICE, "Before you start", "Agree")

    @Test
    fun `the location is a step as designed`() = step(Step.LOCATION, "Precise location", "Allow")

    @Test
    fun `the background location is a step as designed`() = step(Step.BACKGROUND, "Location all the time", "Allow")

    @Test
    fun `the activity is a step that can be put off`() = step(Step.ACTIVITY, "Physical activity", "Allow", later = true)

    @Test
    fun `the notifications are a step that can be put off`() =
        step(Step.NOTIFICATIONS, "Notifications", "Allow", later = true)

    @Test
    fun `the battery is a step that can be put off`() = step(Step.BATTERY, "Battery", "Open settings", later = true)

    @Test
    fun `sharing is switched on in the last step`() = step(Step.SHARING, "Share location", "Share location")
}
