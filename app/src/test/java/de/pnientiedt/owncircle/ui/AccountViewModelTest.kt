package de.pnientiedt.owncircle.ui

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.FakePasswordAuth
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.AuthResult
import de.pnientiedt.owncircle.account.SignInProblem
import de.pnientiedt.owncircle.account.SignInProblem.Kind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountViewModelTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val auth = FakePasswordAuth()
    private val done = mutableListOf<Boolean>()

    private fun model() = AccountViewModel(auth, app).also { it.onSignedIn = { switched -> done += switched } }

    private fun AccountViewModel.fill(email: String = "anna@example.org", password: String = "long enough password") {
        this.email = email
        this.password = password
        repeat = password
    }

    private fun AccountViewModel.send() = runBlocking { submit() }

    @Test
    fun `signing in ends the pages`() {
        val model = model()
        model.open(AccountStep.LOGIN)
        model.fill(" Anna@Example.org ")

        model.send()

        assertEquals(listOf("signIn anna@example.org"), auth.calls)
        assertEquals(listOf(false), done)
        assertEquals(AccountStep.NONE, model.step)
        assertEquals("", model.password)
    }

    @Test
    fun `an unconfirmed account gets a new code and goes on there, then signs in`() {
        val model = model()
        model.open(AccountStep.LOGIN)
        model.fill()
        auth.result = AuthResult.NeedsCode

        model.send()

        assertEquals(AccountStep.CODE, model.step)
        assertEquals(listOf("signIn anna@example.org", "resend anna@example.org"), auth.calls)

        auth.result = AuthResult.SignedIn(false)
        model.code = "123456"
        model.send()

        assertEquals(listOf("confirm anna@example.org 123456", "signIn anna@example.org"), auth.calls.drop(2))
        assertEquals(listOf(false), done)
    }

    @Test
    fun `after the app was ended to fetch the code the registration goes on at the code`() {
        val before = model()
        before.open(AccountStep.REGISTER)
        before.fill()
        before.send()
        assertEquals(AccountStep.CODE, before.step)

        val after = model()

        assertEquals(AccountStep.CODE, after.step)
        assertEquals("anna@example.org", after.email)
        assertEquals("", after.password)

        after.code = "123456"
        after.send()
        // Without the password there is no sign in; the person is asked to sign in.
        assertEquals(AccountStep.LOGIN, after.step)
        assertEquals(R.string.account_confirmed, after.hint)
        assertEquals("anna@example.org", after.email)
    }

    @Test
    fun `the password is never stored on the phone`() {
        val model = model()
        model.open(AccountStep.REGISTER)
        model.fill(password = "a very secret password")
        model.send()

        val stored = app.filesDir.parentFile!!.walk().filter { it.isFile }.joinToString { it.readText() } +
            app.getSharedPreferences("account", Context.MODE_PRIVATE).all.toString()

        assertFalse("a very secret password" in stored)
    }

    @Test
    fun `short or differing passwords do not leave the phone`() {
        val model = model()
        model.open(AccountStep.REGISTER)
        model.fill(password = "short")
        model.send()
        assertEquals(R.string.problem_weak_password, model.problem)

        model.fill()
        model.repeat = "something else entirely"
        model.send()
        assertEquals(R.string.problem_mismatch, model.problem)
        assertEquals(emptyList<String>(), auth.calls)
    }

    @Test
    fun `an address that is not invited is told so and can try again`() {
        val model = model()
        model.open(AccountStep.REGISTER)
        model.fill()
        auth.failure = SignInProblem(Kind.NOT_INVITED)

        model.send()

        assertEquals(AccountStep.REGISTER, model.step)
        assertEquals(R.string.problem_not_invited, model.problem)
        model.send()
        assertNull(model.problem)
        assertEquals(AccountStep.CODE, model.step)
    }

    @Test
    fun `forgotten password, code and new password lead back to the sign in`() {
        val model = model()
        model.open(AccountStep.LOGIN)
        model.fill()
        model.open(AccountStep.FORGOT)
        model.send()
        assertEquals(AccountStep.RESET, model.step)

        model.code = "654321"
        model.password = "another long password"
        model.send()

        assertEquals(listOf("forgot anna@example.org", "reset anna@example.org 654321"), auth.calls)
        assertEquals(AccountStep.LOGIN, model.step)
        assertEquals(R.string.account_password_changed, model.hint)
    }

    @Test
    fun `back to the start forgets the step`() {
        val model = model()
        model.open(AccountStep.REGISTER)
        model.close()

        assertEquals(AccountStep.NONE, model().step)
    }

    @Test
    fun `every kind of problem has its own words`() {
        val texts = Kind.entries.map { app.getString(problemText(it)) }

        assertEquals(texts.size, texts.toSet().size)
    }
}
