package de.pnientiedt.owncircle.account

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.edit
import de.pnientiedt.owncircle.api.ApiClient
import de.pnientiedt.owncircle.api.Config
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.openid.appauth.AuthState
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import java.io.IOException
import java.util.Base64
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

private const val REDIRECT = "de.pnientiedt.owncircle:/oauth2redirect"

/** The two ways in, as the identity providers Cognito knows them. */
enum class SignInMethod(val identityProvider: String) { EMAIL("COGNITO"), GOOGLE("Google") }

fun signInRequest(config: Config, method: SignInMethod, language: String = "de"): AuthorizationRequest {
    val endpoints = AuthorizationServiceConfiguration(
        Uri.parse("https://${config.cognitoDomain}/oauth2/authorize"),
        Uri.parse("https://${config.cognitoDomain}/oauth2/token"),
    )
    return AuthorizationRequest.Builder(endpoints, config.clientId, ResponseTypeValues.CODE, Uri.parse(REDIRECT))
        .setScopes("openid", "email", "profile")
        // The browser may still hold a session, also after "delete my data" or a new install. Cognito
        // then asks again ("login"), and Google, which ignores that, offers the accounts.
        .setPromptValues("login", "select_account")
        .setAdditionalParameters(mapOf("identity_provider" to method.identityProvider, "lang" to language))
        .build()
}

enum class SignInResult {
    /** The person closed the page. */
    CANCELLED,
    SIGNED_IN,

    /** Signed in as somebody else than before; the phone was emptied for them. */
    SWITCHED,
}

/** The sign in as the screens drive it. */
interface SignInFlow {
    /** Opens the sign in page; its result goes to [completeSignIn]. */
    suspend fun signInIntent(method: SignInMethod): Intent

    suspend fun completeSignIn(data: Intent?): SignInResult
}

/** Sign in through Cognito, authorization code flow with PKCE. Call on the main thread. */
class Session(
    context: Context,
    private val api: ApiClient,
    /** The device key this phone reports with, if it has one. */
    private val deviceKeyId: () -> String?,
    /** Renews the token of a password sign in. */
    private val refresh: suspend (String) -> Tokens = { throw IOException("no renewal") },
    private val language: () -> String = { "de" },
    private val now: () -> Long = System::currentTimeMillis,
    /** Told with every token asked for whether the sign in still stands. */
    private val onSignIn: (valid: Boolean) -> Unit = {},
    /**
     * Forgets everything about the person before and calls [signIn] while nothing can be sent or
     * registered, so that the two are never mixed.
     */
    private val handOver: suspend (signIn: () -> Unit) -> Unit,
) : Auth, SignInFlow {
    private val preferences = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private val service by lazy { AuthorizationService(context.applicationContext) }

    override val signedIn: Boolean get() = preferences.contains(KEY) || preferences.contains(PASSWORD)

    override suspend fun signInIntent(method: SignInMethod): Intent =
        service.getAuthorizationRequestIntent(signInRequest(api.config(), method, language()))

    override suspend fun completeSignIn(data: Intent?): SignInResult {
        val response = data?.let { AuthorizationResponse.fromIntent(it) }
        val failure = data?.let { AuthorizationException.fromIntent(it) }
        if (response == null) {
            if (failure == null || failure == AuthorizationException.GeneralErrors.USER_CANCELED_AUTH_FLOW) {
                return SignInResult.CANCELLED
            }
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
        return accept(state)
    }

    /**
     * Takes over a completed sign in. If it is somebody else's, the phone is emptied first. Nothing
     * changes if that cannot be found out.
     */
    suspend fun accept(state: AuthState): SignInResult {
        val person = state.parsedIdToken?.subject ?: throw SignInFailed()
        return takeOver(person, state.idToken) {
            preferences.edit {
                putString(KEY, state.jsonSerializeString())
                remove(PASSWORD)
                putString(PERSON, person)
            }
        }
    }

    /** The same for a sign in with password. Only the tokens are kept, never the password. */
    suspend fun accept(tokens: Tokens): SignInResult {
        val person = subject(tokens.idToken) ?: throw SignInFailed()
        return takeOver(person, tokens.idToken) {
            preferences.edit {
                putString(PASSWORD, Json.encodeToString(tokens))
                remove(KEY)
                putString(PERSON, person)
            }
        }
    }

    private suspend fun takeOver(person: String, token: String?, signIn: () -> Unit): SignInResult {
        if (isSamePerson(person, token)) {
            signIn()
            return SignInResult.SIGNED_IN
        }
        handOver(signIn)
        return SignInResult.SWITCHED
    }

    private suspend fun isSamePerson(person: String, token: String?): Boolean {
        preferences.getString(PERSON, null)?.let { return it == person }
        // Nobody is stored as such: a new install, or version 0.1.0 which kept the sign in only.
        val before = stored() ?: return true
        val previous = before.parsedIdToken?.subject
        if (previous != null && previous != person) return false
        val keyId = deviceKeyId() ?: return previous == person
        // Version 0.1.0 could sign in somebody else on top of a device key, so only the server
        // knows whose it is.
        if (token == null) throw SignInFailed()
        api.me(token) // Creates the person on the first call.
        return api.devices(token).any { it.keyId == keyId }
    }

    private fun subject(idToken: String): String? = runCatching {
        val claims = String(Base64.getUrlDecoder().decode(idToken.split('.')[1]))
        Json.parseToJsonElement(claims).jsonObject["sub"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    private fun stored(): AuthState? = preferences.getString(KEY, null)
        ?.let { runCatching { AuthState.jsonDeserialize(it) }.getOrNull() }

    override suspend fun idToken(): String = try {
        token().also { onSignIn(true) }
    } catch (e: SignInRequired) {
        onSignIn(false)
        throw e
    }

    private suspend fun token(): String {
        if (preferences.contains(PASSWORD)) return passwordToken()
        val loaded = preferences.getString(KEY, null)
        val state = stored() ?: throw SignInRequired()
        return suspendCoroutine { continuation ->
            state.performActionWithFreshTokens(service) { _, idToken, error ->
                // Not if somebody else signed in or out in the meantime.
                if (preferences.getString(KEY, null) == loaded) save(state)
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

    /** One renewal at a time, so that screens asking together cause one request. */
    private suspend fun passwordToken(): String = renewal.withLock {
        val loaded = preferences.getString(PASSWORD, null) ?: throw SignInRequired()
        val tokens = runCatching { Json.decodeFromString<Tokens>(loaded) }.getOrNull() ?: throw SignInRequired()
        if (now() < tokens.expiresAt - EXPIRY_MARGIN) return@withLock tokens.idToken
        val renewed = refresh(tokens.refreshToken ?: throw SignInRequired())
        // Not if somebody else signed in or out in the meantime.
        if (preferences.getString(PASSWORD, null) != loaded) throw SignInRequired()
        val kept = renewed.copy(refreshToken = renewed.refreshToken ?: tokens.refreshToken)
        preferences.edit { putString(PASSWORD, Json.encodeToString(kept)) }
        kept.idToken
    }

    override fun signOut() = preferences.edit { clear() }

    private fun save(state: AuthState) = preferences.edit { putString(KEY, state.jsonSerializeString()) }

    private companion object {
        const val KEY = "state"
        const val PERSON = "person"
        const val PASSWORD = "password"
        const val EXPIRY_MARGIN = 60_000L
        val renewal = Mutex()
    }
}
