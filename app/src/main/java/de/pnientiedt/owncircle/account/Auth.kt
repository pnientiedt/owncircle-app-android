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

class SignInFailed : Exception("sign in failed")

/** What the sign in page reported. The reason for a refusal is only in the description. */
fun signInError(error: String?, description: String?): Exception =
    if (description.orEmpty().let { "not_invited" in it || "PreSignUp" in it }) NotInvited() else SignInFailed()
