package de.pnientiedt.owncircle.account

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.edit
import de.pnientiedt.owncircle.api.ApiClient
import net.openid.appauth.AuthState
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

private const val REDIRECT = "de.pnientiedt.owncircle:/oauth2redirect"

/** Sign in with Google through Cognito, authorization code flow with PKCE. Call on the main thread. */
class Session(context: Context, private val api: ApiClient) : Auth {
    private val preferences = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private val service by lazy { AuthorizationService(context.applicationContext) }

    override val signedIn: Boolean get() = preferences.contains(KEY)

    /** Opens the sign in page; its result goes to [completeSignIn]. */
    suspend fun signInIntent(): Intent {
        val config = api.config()
        val endpoints = AuthorizationServiceConfiguration(
            Uri.parse("https://${config.cognitoDomain}/oauth2/authorize"),
            Uri.parse("https://${config.cognitoDomain}/oauth2/token"),
        )
        val request = AuthorizationRequest.Builder(endpoints, config.clientId, ResponseTypeValues.CODE, Uri.parse(REDIRECT))
            .setScopes("openid", "email", "profile")
            .setAdditionalParameters(mapOf("identity_provider" to "Google"))
            .build()
        return service.getAuthorizationRequestIntent(request)
    }

    /** False if the person closed the page. */
    suspend fun completeSignIn(data: Intent?): Boolean {
        val response = data?.let { AuthorizationResponse.fromIntent(it) }
        val failure = data?.let { AuthorizationException.fromIntent(it) }
        if (response == null) {
            if (failure == null || failure == AuthorizationException.GeneralErrors.USER_CANCELED_AUTH_FLOW) return false
            throw signInError(failure.error, failure.errorDescription)
        }
        val state = AuthState(response, null)
        suspendCoroutine { continuation ->
            service.performTokenRequest(response.createTokenExchangeRequest()) { token, error ->
                state.update(token, error)
                if (token != null) {
                    continuation.resume(Unit)
                } else {
                    continuation.resumeWithException(signInError(error?.error, error?.errorDescription))
                }
            }
        }
        save(state)
        return true
    }

    override suspend fun idToken(): String {
        val state = preferences.getString(KEY, null)
            ?.let { runCatching { AuthState.jsonDeserialize(it) }.getOrNull() }
            ?: throw SignInRequired()
        return suspendCoroutine { continuation ->
            state.performActionWithFreshTokens(service) { _, idToken, error ->
                save(state)
                when {
                    idToken != null -> continuation.resume(idToken)
                    // Cognito refused the refresh token; anything else is most likely the network.
                    error?.type == AuthorizationException.TYPE_OAUTH_TOKEN_ERROR ->
                        continuation.resumeWithException(SignInRequired())
                    else -> continuation.resumeWithException(IOException("token refresh failed"))
                }
            }
        }
    }

    override fun signOut() = preferences.edit { clear() }

    private fun save(state: AuthState) = preferences.edit { putString(KEY, state.jsonSerializeString()) }

    private companion object {
        const val KEY = "state"
    }
}
