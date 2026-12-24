package de.pnientiedt.owncircle.account

import android.net.Uri
import net.openid.appauth.AuthState
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import net.openid.appauth.TokenResponse
import java.util.Base64

private fun encode(json: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())

/** An unsigned ID token with invented claims; without [person] it names nobody. */
fun idTokenOf(person: String?): String {
    val subject = person?.let { "\"sub\":\"$it\"," }.orEmpty()
    val claims = """{$subject"iss":"https://issuer.example.com","aud":"client-1","iat":1000,"exp":4000000000}"""
    return "${encode("""{"alg":"none"}""")}.${encode(claims)}.signature"
}

/** What AppAuth keeps after a sign in, built the way version 0.1.0 did. */
fun authStateOf(person: String?): AuthState {
    val endpoints = AuthorizationServiceConfiguration(
        Uri.parse("https://auth.example.com/oauth2/authorize"),
        Uri.parse("https://auth.example.com/oauth2/token"),
    )
    val request = AuthorizationRequest.Builder(
        endpoints, "client-1", ResponseTypeValues.CODE, Uri.parse("de.pnientiedt.owncircle:/oauth2redirect"),
    ).setScopes("openid", "email", "profile")
        .setAdditionalParameters(mapOf("identity_provider" to "Google"))
        .build()
    val response = AuthorizationResponse.Builder(request)
        .setState(request.state)
        .setAuthorizationCode("code")
        .build()
    val token = TokenResponse.Builder(response.createTokenExchangeRequest())
        .setTokenType("Bearer")
        .setIdToken(idTokenOf(person))
        .setAccessToken("access")
        .setAccessTokenExpirationTime(4_000_000_000_000)
        .setRefreshToken("refresh")
        .build()
    return AuthState(response, null).apply { update(token, null) }
}
