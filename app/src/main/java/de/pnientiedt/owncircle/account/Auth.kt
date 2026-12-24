package de.pnientiedt.owncircle.account

/** The sign in of the person. Only management needs it; tracking and sending use the device key. */
interface Auth {
    val signedIn: Boolean

    /** A valid ID token, refreshed if necessary. */
    suspend fun idToken(): String

    fun signOut()
}

class SignInRequired : Exception("sign in required")

/** The backend creates accounts only for invited addresses. */
class NotInvited : Exception("not invited")

/** The address already has a Google account. */
class UseGoogle : Exception("use google")

/** The address already has an account with a password, or a registration under way. */
class UsePassword : Exception("use password")

/** Google does not vouch for the address. */
class EmailNotVerified : Exception("e-mail not verified")

class SignInFailed : Exception("sign in failed")

/** What the sign in page reported. The reason for a refusal is only in the description. */
fun signInError(error: String?, description: String?): Exception {
    val reason = description.orEmpty()
    return when {
        "not_invited" in reason -> NotInvited()
        "use_google" in reason -> UseGoogle()
        "use_password" in reason -> UsePassword()
        "email_not_verified" in reason -> EmailNotVerified()
        else -> SignInFailed()
    }
}
