package de.pnientiedt.owncircle.account

/** Sign in with e-mail address and password, on the app's own pages. */
interface PasswordAuth {
    suspend fun signIn(email: String, password: String): AuthResult
    suspend fun signUp(email: String, password: String)
    suspend fun confirm(email: String, code: String)
    suspend fun resendCode(email: String)
    suspend fun forgot(email: String)
    suspend fun reset(email: String, code: String, password: String)
}

sealed interface AuthResult {
    /** [switched]: it is somebody else than before, and the phone was emptied for them. */
    data class SignedIn(val switched: Boolean) : AuthResult

    /** The address is not yet confirmed with the code. */
    data object NeedsCode : AuthResult
}

class SignInProblem(val kind: Kind) : Exception(kind.name) {
    enum class Kind {
        NOT_INVITED, USE_GOOGLE, USE_PASSWORD, WRONG, WRONG_CODE, EXPIRED_CODE, WEAK_PASSWORD, TOO_MANY, OFFLINE, OTHER
    }
}

/** Cognito's answer to a password sign in of an account whose address is not confirmed. */
class NotConfirmed : Exception("not confirmed")

class AccountAuth(private val cognito: CognitoClient, private val session: Session) : PasswordAuth {
    override suspend fun signIn(email: String, password: String): AuthResult {
        val tokens = try {
            cognito.signIn(email, password)
        } catch (e: NotConfirmed) {
            return AuthResult.NeedsCode
        }
        return AuthResult.SignedIn(session.accept(tokens) == SignInResult.SWITCHED)
    }

    override suspend fun signUp(email: String, password: String) = cognito.signUp(email, password)
    override suspend fun confirm(email: String, code: String) = cognito.confirm(email, code)
    override suspend fun resendCode(email: String) = cognito.resendCode(email)
    override suspend fun forgot(email: String) = cognito.forgot(email)
    override suspend fun reset(email: String, code: String, password: String) = cognito.reset(email, code, password)
}
