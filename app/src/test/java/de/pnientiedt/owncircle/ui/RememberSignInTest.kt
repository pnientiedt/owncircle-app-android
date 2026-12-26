package de.pnientiedt.owncircle.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeAuth
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.account.Registration
import de.pnientiedt.owncircle.account.SignInFlow
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.account.SignInRequired
import de.pnientiedt.owncircle.account.SignInResult
import de.pnientiedt.owncircle.status.DeviceState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The way from a button to the browser page and back. */
@RunWith(RobolectricTestRunner::class)
class RememberSignInTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val auth = FakeAuth(signedIn = false)
    private val backend = FakeBackend(auth)
    private val model = OnboardingViewModel(
        backend, auth, Registration(backend, DeviceStore(app), "Phone"), AppPrefs(app),
        { DeviceState(false, false, true, false, false, false) }, {},
    )

    private var result = SignInResult.SIGNED_IN
    private var startFailure: Exception? = null
    private val started = mutableListOf<SignInMethod>()
    private var thens = 0
    private var switches = 0

    private val flow = object : SignInFlow {
        override suspend fun signInIntent(method: SignInMethod): Intent {
            startFailure?.let { throw it }
            started += method
            return Intent("page")
        }

        override suspend fun completeSignIn(data: Intent?) = result
    }

    /** The browser page closes again at once. */
    private val browser = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                dispatchResult(requestCode, Activity.RESULT_OK, Intent())
            }
        }
    }

    private fun tap(label: String = "Continue with email") {
        model.signInFailed(SignInRequired())
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides browser) {
                Message(model, rememberSignIn(flow, model, { switches++ }) { thens++ })
            }
        }
        compose.onNodeWithText(label).performClick()
        compose.waitForIdle()
    }

    @Test
    fun `a sign in goes on with what was wanted`() {
        tap()

        assertEquals(listOf(SignInMethod.EMAIL), started)
        assertEquals(1, thens)
        assertEquals(0, switches)
        assertEquals(null, model.message)
    }

    @Test
    fun `each button starts its own way`() {
        tap("Continue with Google")

        assertEquals(listOf(SignInMethod.GOOGLE), started)
    }

    @Test
    fun `another account starts over instead`() {
        result = SignInResult.SWITCHED

        tap()

        assertEquals(0, thens)
        assertEquals(1, switches)
    }

    @Test
    fun `a closed page leaves everything as it was`() {
        result = SignInResult.CANCELLED

        tap()

        assertEquals(0, thens)
        assertEquals(0, switches)
        assertEquals(R.string.error_sign_in_again, model.message)
    }

    @Test
    fun `without network both ways stay`() {
        startFailure = java.io.IOException("offline")

        tap()

        assertEquals(R.string.error_network, model.message)
        compose.onNodeWithText("Continue with email").assertExists()
        compose.onNodeWithText("Continue with Google").assertExists()
    }
}
