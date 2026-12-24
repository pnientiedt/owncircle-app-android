package de.pnientiedt.owncircle.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakeAuth
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.account.DeviceStore
import de.pnientiedt.owncircle.account.NotInvited
import de.pnientiedt.owncircle.account.Registration
import de.pnientiedt.owncircle.api.Invitation
import de.pnientiedt.owncircle.status.DeviceState
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class OnboardingViewModelTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val auth = FakeAuth(signedIn = false)
    private val backend = FakeBackend(auth)
    private var device = DeviceState(false, false, true, false, false, false)
    private var starts = 0

    /** A new instance stands for reopening the app: only what was stored is left. */
    private fun viewModel() = OnboardingViewModel(
        backend, auth, Registration(backend, DeviceStore(app), "Phone"), AppPrefs(app), { device }, { starts++ },
    )

    private fun signIn(model: OnboardingViewModel) = runBlocking {
        auth.signedIn = true
        model.signedIn()
    }

    @Test
    fun `the steps come in order and go on where they were left`() = runBlocking {
        assertEquals(Step.SIGN_IN, viewModel().step)

        signIn(viewModel())
        assertEquals(Step.NOTICE, viewModel().step)

        viewModel().consent()
        assertEquals(Step.CIRCLE, viewModel().step)

        viewModel().createCircle("Family")
        assertEquals(Step.LOCATION, viewModel().step)

        device = device.copy(fineLocation = true)
        assertEquals(Step.BACKGROUND, viewModel().step)
        device = device.copy(backgroundLocation = true)
        assertEquals(Step.ACTIVITY, viewModel().step)
        device = device.copy(activity = true)
        assertEquals(Step.NOTIFICATIONS, viewModel().step)
        device = device.copy(notifications = true)
        assertEquals(Step.BATTERY, viewModel().step)
        device = device.copy(batteryExempt = true)
        assertEquals(Step.SHARING, viewModel().step)
        assertEquals(0, starts)

        viewModel().enableSharing()

        assertEquals(1, starts)
        assertEquals(Step.DONE, viewModel().step)
    }

    @Test
    fun `optional steps can be put off, the location cannot`() = runBlocking {
        signIn(viewModel())
        viewModel().consent()
        viewModel().createCircle("Family")

        viewModel().skip()
        assertEquals(Step.LOCATION, viewModel().step)

        device = device.copy(fineLocation = true, backgroundLocation = true)
        repeat(3) { viewModel().skip() }

        assertEquals(Step.SHARING, viewModel().step)
    }

    @Test
    fun `without consent nothing starts tracking`() = runBlocking {
        device = DeviceState(true, true, true, true, true, true)
        signIn(viewModel())

        viewModel().enableSharing()

        assertEquals(0, starts)
        assertEquals(Step.NOTICE, viewModel().step)
    }

    @Test
    fun `signing in registers exactly one device, also when repeated`() {
        val model = viewModel()
        signIn(model)
        signIn(model)
        signIn(viewModel())
        runBlocking { listOf(async { viewModel().signedIn() }, async { viewModel().signedIn() }).awaitAll() }

        assertEquals(listOf("createDevice"), backend.calls)
        assertEquals("ocd_d1", DeviceStore(app).key)
    }

    @Test
    fun `an invitation can be accepted instead of creating a circle`() = runBlocking {
        backend.invitations += Invitation("c9", "Friends", "Kim")
        signIn(viewModel())
        val model = viewModel()
        model.consent()
        model.load()
        assertEquals(listOf("Friends"), model.invitations.map { it.circleName })

        model.accept("c9")

        assertEquals(Step.LOCATION, model.step)
    }

    @Test
    fun `someone who already is in a circle skips that step`() = runBlocking {
        backend.circle()
        signIn(viewModel())
        viewModel().consent()

        assertEquals(Step.LOCATION, viewModel().step)
    }

    @Test
    fun `not being invited is explained in words`() {
        val model = viewModel()

        model.signInFailed(NotInvited())

        assertEquals(R.string.error_not_invited, model.message)
        assertEquals(Step.SIGN_IN, model.step)
        val text = app.getString(R.string.error_not_invited)
        assertFalse(text.contains("not_invited"))
        assertTrue(text.contains("invite"))
    }

    @Test
    fun `sharing is only switched on once the device is registered`() = runBlocking {
        device = DeviceState(true, true, true, true, true, true)
        backend.circle()
        auth.signedIn = true
        viewModel().consent()
        // Signed in, but the registration did not get through.
        AppPrefs(app).inCircle = true
        backend.failure = java.io.IOException("offline")
        val model = viewModel()

        model.enableSharing()

        assertEquals(0, starts)
        assertEquals(Step.SHARING, model.step)
        assertEquals(R.string.error_network, model.message)

        model.enableSharing()

        assertEquals(1, starts)
        assertEquals("ocd_d1", DeviceStore(app).key)
    }

    private fun notice() = app.getString(R.string.notice_text)

    @Test
    fun `the notice names background collection, visibility and unlimited storage`() {
        listOf("even when the app is closed", "members of your circle see", "kept without time limit")
            .forEach { assertTrue(it, notice().contains(it)) }
    }

    @Test
    @Config(qualifiers = "de")
    fun `the german notice names the same`() {
        listOf("auch wenn die App geschlossen ist", "Mitglieder deines Circles sehen", "unbefristet gespeichert")
            .forEach { assertTrue(it, notice().contains(it)) }
    }
}
