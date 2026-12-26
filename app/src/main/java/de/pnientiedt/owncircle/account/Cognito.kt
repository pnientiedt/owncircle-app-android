package de.pnientiedt.owncircle.account

import de.pnientiedt.owncircle.account.SignInProblem.Kind
import de.pnientiedt.owncircle.api.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.math.BigInteger
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale

/** What a password sign in leaves behind. A renewal brings no new refresh token. */
@Serializable
data class Tokens(val idToken: String, val refreshToken: String?, val expiresAt: Long)

/** An error answer of Cognito. */
private class CognitoError(val type: String, val reason: String) : Exception("$type: $reason")

private val DATE = DateTimeFormatter.ofPattern("EEE MMM d HH:mm:ss 'UTC' yyyy", Locale.US).withZone(ZoneOffset.UTC)

/**
 * The calls of Cognito's user pool that a public client without secret may make. Nothing here keeps or
 * logs the password, and it is not part of any request.
 */
class CognitoClient(
    private val config: suspend () -> Config,
    private val http: OkHttpClient,
    /** For the mails Cognito sends. */
    private val language: () -> String,
    private val endpoint: (Config) -> String = { "https://cognito-idp.${it.region}.amazonaws.com/" },
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Throws [SignInProblem], or [NotConfirmed]. */
    suspend fun signIn(email: String, password: String): Tokens = problems {
        val config = config()
        val srp = Srp(config.userPoolId.substringAfter('_'))
        val challenge = call(config, "InitiateAuth") {
            put("AuthFlow", "USER_SRP_AUTH")
            put("ClientId", config.clientId)
            putJsonObject("AuthParameters") {
                put("USERNAME", address(email))
                put("SRP_A", srp.publicValue.toString(16))
            }
        }
        val parameters = challenge["ChallengeParameters"]!!.jsonObject
        fun parameter(name: String) = parameters[name]!!.jsonPrimitive.content
        val user = parameter("USER_ID_FOR_SRP")
        val key = srp.key(
            user, password, BigInteger(parameter("SALT"), 16), BigInteger(parameter("SRP_B"), 16),
        )
        val date = DATE.format(Instant.ofEpochMilli(now()))
        val secretBlock = parameter("SECRET_BLOCK")
        val reply = call(config, "RespondToAuthChallenge") {
            put("ChallengeName", "PASSWORD_VERIFIER")
            put("ClientId", config.clientId)
            putJsonObject("ChallengeResponses") {
                put("USERNAME", user)
                put("TIMESTAMP", date)
                put("PASSWORD_CLAIM_SECRET_BLOCK", secretBlock)
                put(
                    "PASSWORD_CLAIM_SIGNATURE",
                    srp.signature(key, user, Base64.getDecoder().decode(secretBlock), date),
                )
            }
        }
        tokens(reply)
    }

    /** Throws [SignInRequired] if Cognito refuses the token, [IOException] for anything else. */
    suspend fun refresh(refreshToken: String): Tokens {
        val config = config()
        val reply = try {
            call(config, "InitiateAuth") {
                put("AuthFlow", "REFRESH_TOKEN_AUTH")
                put("ClientId", config.clientId)
                putJsonObject("AuthParameters") { put("REFRESH_TOKEN", refreshToken) }
            }
        } catch (e: CognitoError) {
            // A deleted account can only sign in anew, like one whose token ran out.
            if (e.type == "NotAuthorizedException" || e.type == "UserNotFoundException") throw SignInRequired()
            throw IOException("token refresh failed: ${e.type}")
        }
        return tokens(reply)
    }

    suspend fun signUp(email: String, password: String) = mail("SignUp", email) {
        put("Password", password)
    }

    suspend fun resendCode(email: String) = mail("ResendConfirmationCode", email)

    /** Answers the same whether there is an account or not. */
    suspend fun forgot(email: String) {
        try {
            mail("ForgotPassword", email)
        } catch (e: SignInProblem) {
            val cause = e.cause as? CognitoError
            if (cause?.type != "UserNotFoundException" && cause?.type != "InvalidParameterException") throw e
        }
    }

    suspend fun confirm(email: String, code: String): Unit = problems {
        val config = config()
        call(config, "ConfirmSignUp") {
            put("ClientId", config.clientId)
            put("Username", address(email))
            put("ConfirmationCode", code.trim())
        }
        Unit
    }

    suspend fun reset(email: String, code: String, password: String): Unit = problems {
        val config = config()
        call(config, "ConfirmForgotPassword") {
            put("ClientId", config.clientId)
            put("Username", address(email))
            put("ConfirmationCode", code.trim())
            put("Password", password)
        }
        Unit
    }

    private suspend fun mail(operation: String, email: String, more: JsonObjectBuilder.() -> Unit = {}): Unit =
        problems {
            val config = config()
            call(config, operation) {
                put("ClientId", config.clientId)
                put("Username", address(email))
                if (operation == "SignUp") {
                    put(
                        "UserAttributes",
                        kotlinx.serialization.json.JsonArray(
                            listOf(buildJsonObject { put("Name", "email"); put("Value", address(email)) }),
                        ),
                    )
                }
                putJsonObject("ClientMetadata") { put("language", language()) }
                more()
            }
            Unit
        }

    private fun address(email: String) = email.trim().lowercase(Locale.ROOT)

    private fun tokens(reply: JsonObject): Tokens {
        val result = reply["AuthenticationResult"]?.jsonObject ?: throw IOException("no tokens")
        return Tokens(
            result["IdToken"]!!.jsonPrimitive.content,
            result["RefreshToken"]?.jsonPrimitive?.content,
            now() + result["ExpiresIn"]!!.jsonPrimitive.content.toLong() * 1000,
        )
    }

    private suspend fun <T> problems(block: suspend () -> T): T = try {
        block()
    } catch (e: CognitoError) {
        if (e.type == "UserNotConfirmedException") throw NotConfirmed()
        throw SignInProblem(kind(e)).apply { initCause(e) }
    } catch (e: IOException) {
        throw SignInProblem(Kind.OFFLINE).apply { initCause(e) }
    }

    private fun kind(error: CognitoError): Kind = when (error.type) {
        "NotAuthorizedException" -> if ("attempts exceeded" in error.reason) Kind.TOO_MANY else Kind.WRONG
        "UserNotFoundException" -> Kind.WRONG
        "UserLambdaValidationException" -> when {
            "not_invited" in error.reason -> Kind.NOT_INVITED
            "use_google" in error.reason -> Kind.USE_GOOGLE
            "use_password" in error.reason -> Kind.USE_PASSWORD
            else -> Kind.OTHER
        }
        "UsernameExistsException" -> Kind.USE_PASSWORD
        "CodeMismatchException" -> Kind.WRONG_CODE
        "ExpiredCodeException" -> Kind.EXPIRED_CODE
        "InvalidPasswordException" -> Kind.WEAK_PASSWORD
        "LimitExceededException", "TooManyRequestsException", "TooManyFailedAttemptsException" -> Kind.TOO_MANY
        else -> Kind.OTHER
    }

    private suspend fun call(config: Config, operation: String, body: JsonObjectBuilder.() -> Unit): JsonObject =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(endpoint(config))
                .header("X-Amz-Target", "AWSCognitoIdentityProviderService.$operation")
                .post(buildJsonObject(body).toString().toByteArray().toRequestBody("application/x-amz-json-1.1".toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                val reply = runCatching { Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject }
                    .getOrElse { JsonObject(emptyMap()) }
                val type = reply["__type"]?.jsonPrimitive?.contentOrNull
                if (type != null || !response.isSuccessful) {
                    val reason = (reply["message"] ?: reply["Message"])?.jsonPrimitive?.contentOrNull.orEmpty()
                    throw CognitoError(type?.substringAfterLast('#') ?: "HTTP ${response.code}", reason)
                }
                reply
            }
        }
}
