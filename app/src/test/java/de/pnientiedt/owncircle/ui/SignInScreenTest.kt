package de.pnientiedt.owncircle.ui

import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.noHandOver
import android.app.Application
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeAuth
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.api.Invitation
import de.pnientiedt.owncircle.account.EmailNotVerified
import de.pnientiedt.owncircle.account.NotInvited
import de.pnientiedt.owncircle.account.Registration
import de.pnientiedt.owncircle.account.SignInFailed
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.account.SignInRequired
import de.pnientiedt.owncircle.account.UseGoogle
import de.pnientiedt.owncircle.account.UsePassword
import de.pnientiedt.owncircle.status.DeviceState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val EMAIL = "Continue with email"
private const val GOOGLE = "Continue with Google"

@RunWith(RobolectricTestRunner::class)
class SignInScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val auth = FakeAuth(signedIn = false)
    private val backend = FakeBackend(auth)
    private val chosen = mutableListOf<SignInMethod>()

    private fun onboarding() = OnboardingViewModel(
        backend, auth, Registration(backend, DeviceStore(app), "Phone"), AppPrefs(app),
        { DeviceState(false, false, true, false, false, false) }, {},
    )

    private fun tapBoth(email: String = EMAIL, google: String = GOOGLE) {
        compose.onNodeWithText(email).performClick()
        compose.onNodeWithText(google).performClick()

        assertEquals(listOf(SignInMethod.EMAIL, SignInMethod.GOOGLE), chosen)
    }

    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

    @Test
    fun `the sign in step offers e-mail and Google`() {
        compose.setContent { OnboardingScreen(onboarding(), Step.SIGN_IN) { chosen += it } }

        tapBoth()
    }

    @Test
    @Config(qualifiers = "de")
    fun `the sign in step offers both in german`() {
        compose.setContent { OnboardingScreen(onboarding(), Step.SIGN_IN) { chosen += it } }

        tapBoth("Mit E-Mail fortfahren", "Mit Google fortfahren")
    }

    @Test
    fun `a failure at the sign in step does not double the buttons`() {
        val model = onboarding()
        model.signInFailed(UseGoogle())
        compose.setContent { OnboardingScreen(model, Step.SIGN_IN) { chosen += it } }

        assertEquals(1, count(EMAIL))
        assertEquals(1, count(GOOGLE))
    }

    @Test
    fun `an expired sign in offers both ways`() {
        backend.failure = SignInRequired()
        val model = CircleViewModel(backend, "https://server.example", {}, noHandOver, AppPrefs(ApplicationProvider.getApplicationContext()))
        compose.setContent { CircleScreen(model) { chosen += it } }
        compose.waitForIdle()

        tapBoth()
    }

    @Test
    fun `after a refused new sign in both ways stay`() {
        val model = onboarding()
        compose.setContent { Message(model) { chosen += it } }
        model.signInFailed(UsePassword())
        compose.waitForIdle()

        tapBoth()
    }

    @Test
    fun `a failure that has nothing to do with the sign in offers none`() {
        val model = onboarding()
        model.signInFailed(java.io.IOException("offline"))
        compose.setContent { Message(model) { chosen += it } }

        assertEquals(0, count(EMAIL))
    }

    @Test
    fun `the buttons wait while something is under way`() {
        compose.setContent { SignInButtons({}, enabled = false) }

        compose.onNodeWithText(EMAIL).assertIsNotEnabled()
        compose.onNodeWithText(GOOGLE).assertIsNotEnabled()
    }

    @Test
    fun `closing the sign in page leaves the request to sign in`() = runBlocking {
        val model = onboarding()
        model.signInFailed(SignInRequired())

        model.signingIn { false }
        assertEquals(R.string.error_sign_in_again, model.message)

        model.signingIn { true }
        assertNull(model.message)

        model.signingIn { throw SignInFailed() }
        assertEquals(R.string.error_sign_in, model.message)
    }

    @Test
    fun `a sign in that cannot start keeps both ways`() = runBlocking {
        val model = onboarding()
        model.signInFailed(SignInRequired())
        compose.setContent { Message(model) { chosen += it } }

        model.signingIn { throw java.io.IOException("offline") }
        compose.waitForIdle()

        assertEquals(R.string.error_network, model.message)
        tapBoth()
    }

    private fun messages() = listOf(NotInvited(), UseGoogle(), UsePassword(), EmailNotVerified())
        .map { app.getString(messageFor(it)) }

    @Test
    fun `every refusal is explained in its own words`() {
        val texts = messages()

        assertEquals(texts.size, texts.toSet().size)
        assertEquals(true, texts[1].contains(GOOGLE))
        assertEquals(true, texts[2].contains(EMAIL))
        assertEquals(false, texts[0].contains("Google"))
    }

    @Test
    @Config(qualifiers = "de")
    fun `every refusal is explained in german`() {
        val texts = messages()

        assertEquals(true, texts[1].contains("Mit Google fortfahren"))
        assertEquals(true, texts[2].contains("Mit E-Mail fortfahren"))
        assertEquals(false, texts[0].contains("Google"))
    }

    @Test
    fun `inviting asks for the address the person signs in with`() {
        listOf(R.string.email, R.string.invite_hint).forEach {
            assertEquals(false, app.getString(it).contains("Google"))
        }
        assertEquals(true, app.getString(R.string.invite_hint).contains("signs in with"))
    }

    @Test
    @Config(qualifiers = "de")
    fun `inviting asks for the address in german`() {
        listOf(R.string.email, R.string.invite_hint).forEach {
            assertEquals(false, app.getString(it).contains("Google"))
        }
        assertEquals(true, app.getString(R.string.invite_hint).contains("sich die Person anmeldet"))
    }

    @Test
    fun `the welcome page says who invites and what that means`() {
        backend.invitations += Invitation("c9", "Family", "Kim")
        val model = onboarding()
        auth.signedIn = true
        compose.setContent { OnboardingScreen(model, Step.CIRCLE) {} }

        compose.onNodeWithText("Kim invites you").assertExists()
        compose.onNodeWithText("Circle \"Family\"").assertExists()
        compose.onNodeWithText("You will then see where each of you is.").assertExists()
        compose.onNodeWithText("Accept").assertExists()
        compose.onNodeWithText("Decline").assertExists()
        compose.onNodeWithText("Create a circle of your own").assertExists()
    }
}
