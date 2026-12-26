package de.pnientiedt.owncircle.account

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.api.ApiClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class PasswordSessionTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val preferences = app.getSharedPreferences("session", Context.MODE_PRIVATE)
    private var forgotten = 0
    private var now = 1_000_000L
    private val renewed = mutableListOf<String>()
    private var failure: Exception? = null

    private fun session() = Session(
        app,
        ApiClient("", OkHttpClient()),
        { null },
        refresh = { token ->
            failure?.let { throw it }
            renewed += token
            Tokens(idTokenOf("anna") + "new", null, now + 3_600_000)
        },
        now = { now },
    ) { signIn ->
        forgotten++
        signIn()
    }

    private fun tokens(person: String = "anna") = Tokens(idTokenOf(person), "refresh", now + 3_600_000)

    private fun signIn(person: String = "anna") = runBlocking { session().accept(tokens(person)) }

    private fun token(session: Session = session()) = runBlocking { session.idToken() }

    @Test
    fun `the sign in of version 0_3_2 stays, also with e-mail and password`() {
        // What 0.3.2 stored: the AppAuth state and whose it is.
        preferences.edit {
            putString("state", authStateOf("anna").jsonSerializeString())
            putString("person", "anna")
        }

        assertTrue(session().signedIn)
        assertEquals(idTokenOf("anna"), token())
        assertEquals(0, forgotten)
        assertEquals(emptyList<String>(), renewed)
    }

    @Test
    fun `a password sign in is kept, without the password`() {
        assertEquals(SignInResult.SIGNED_IN, signIn())

        assertTrue(session().signedIn)
        assertEquals(idTokenOf("anna"), token())
        assertEquals(0, forgotten)
    }

    @Test
    fun `an expired token is renewed once with the refresh token, which stays`() {
        signIn()
        now += 3_600_000

        assertEquals(idTokenOf("anna") + "new", token())
        assertEquals(idTokenOf("anna") + "new", token())
        assertEquals(listOf("refresh"), renewed)

        now += 3_600_000
        token()
        assertEquals(listOf("refresh", "refresh"), renewed)
    }

    @Test
    fun `a refused renewal asks to sign in, no network does not`() {
        signIn()
        now += 3_600_000

        failure = SignInRequired()
        assertThrows(SignInRequired::class.java) { token() }
        failure = IOException("offline")
        assertThrows(IOException::class.java) { token() }
        assertTrue(session().signedIn)
    }

    @Test
    fun `somebody else empties the phone, the same person in another way does not`() {
        preferences.edit {
            putString("state", authStateOf("anna").jsonSerializeString())
            putString("person", "anna")
        }

        assertEquals(SignInResult.SIGNED_IN, signIn("anna"))
        assertEquals(0, forgotten)
        assertFalse(preferences.contains("state"))

        assertEquals(SignInResult.SWITCHED, signIn("ben"))
        assertEquals(1, forgotten)
        assertEquals(idTokenOf("ben"), token())
    }

    @Test
    fun `a browser sign in replaces the password sign in`() {
        signIn()

        runBlocking { session().accept(authStateOf("anna")) }

        assertFalse(preferences.contains("password"))
        assertEquals(idTokenOf("anna"), token())
    }

    @Test
    fun `signing out leaves nothing`() {
        signIn()

        session().signOut()

        assertFalse(session().signedIn)
        assertThrows(SignInRequired::class.java) { token() }
    }
}
