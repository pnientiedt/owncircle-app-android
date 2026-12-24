package de.pnientiedt.owncircle.account

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.api.ApiClient
import de.pnientiedt.owncircle.api.Config
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SessionTest {
    private val config = Config("region", "auth.example.com", "client-1")

    private fun request(method: SignInMethod): Uri = signInRequest(config, method).toUri()

    @Test
    fun `the request is a code flow with PKCE for this app`() {
        SignInMethod.entries.forEach { method ->
            val uri = request(method)

            assertEquals("https://auth.example.com/oauth2/authorize", uri.toString().substringBefore('?'))
            assertEquals("code", uri.getQueryParameter("response_type"))
            assertEquals("client-1", uri.getQueryParameter("client_id"))
            assertEquals("de.pnientiedt.owncircle:/oauth2redirect", uri.getQueryParameter("redirect_uri"))
            assertEquals("openid email profile", uri.getQueryParameter("scope"))
            assertEquals("S256", uri.getQueryParameter("code_challenge_method"))
            assertNotNull(uri.getQueryParameter("code_challenge"))
            assertNotNull(uri.getQueryParameter("state"))
            assertEquals("de", uri.getQueryParameter("lang"))
        }
    }

    @Test
    fun `each way names its identity provider`() {
        assertEquals("COGNITO", request(SignInMethod.EMAIL).getQueryParameter("identity_provider"))
        assertEquals("Google", request(SignInMethod.GOOGLE).getQueryParameter("identity_provider"))
    }

    @Test
    fun `a session left in the browser does not sign in silently`() {
        SignInMethod.entries.forEach { method ->
            // "login" makes Cognito ask again, "select_account" makes Google offer the accounts.
            val prompt = request(method).getQueryParameter("prompt").orEmpty().split(' ')

            assertTrue("$method $prompt", prompt.containsAll(listOf("login", "select_account")))
        }
    }

    private fun refusal(code: String) =
        signInError("invalid_request", "PreSignUp failed with error $code. ")::class

    @Test
    fun `each refusal of the backend has its own failure`() {
        assertEquals(NotInvited::class, refusal("not_invited"))
        assertEquals(UseGoogle::class, refusal("use_google"))
        assertEquals(UsePassword::class, refusal("use_password"))
        assertEquals(EmailNotVerified::class, refusal("email_not_verified"))
    }

    @Test
    fun `other errors are a failed sign in`() {
        assertEquals(SignInFailed::class, signInError("access_denied", null)::class)
        assertEquals(SignInFailed::class, signInError(null, null)::class)
        assertEquals(SignInFailed::class, refusal("something_else"))
    }

    @Test
    fun `a sign in stored by the version before is still there`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("session", Context.MODE_PRIVATE).edit { putString("state", "{}") }

        assertTrue(Session(app, ApiClient("https://server.example", OkHttpClient())).signedIn)
    }
}
