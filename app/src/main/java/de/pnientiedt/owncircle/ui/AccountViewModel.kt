package de.pnientiedt.owncircle.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.AuthResult
import de.pnientiedt.owncircle.account.PasswordAuth
import de.pnientiedt.owncircle.account.SignInProblem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

/** The pages of the sign in with e-mail; NONE: none of them is open. */
enum class AccountStep { NONE, LOGIN, REGISTER, CODE, FORGOT, RESET }

const val PASSWORD_LENGTH = 12

fun problemText(kind: SignInProblem.Kind): Int = when (kind) {
    SignInProblem.Kind.NOT_INVITED -> R.string.problem_not_invited
    SignInProblem.Kind.USE_GOOGLE -> R.string.error_use_google
    SignInProblem.Kind.USE_PASSWORD -> R.string.error_use_password
    SignInProblem.Kind.WRONG -> R.string.problem_credentials
    SignInProblem.Kind.WRONG_CODE -> R.string.problem_code
    SignInProblem.Kind.EXPIRED_CODE -> R.string.problem_code_expired
    SignInProblem.Kind.WEAK_PASSWORD -> R.string.problem_weak_password
    SignInProblem.Kind.TOO_MANY -> R.string.problem_too_many
    SignInProblem.Kind.OFFLINE -> R.string.error_network
    SignInProblem.Kind.OTHER -> R.string.error_sign_in
}

/**
 * Registration, confirmation, sign in and a new password. The step and the address survive the end of
 * the app, so that one can fetch the code from the mail; passwords live in memory only.
 */
class AccountViewModel(private val auth: PasswordAuth, context: Context) : ViewModel() {
    private val store = context.getSharedPreferences("account", Context.MODE_PRIVATE)

    var step by mutableStateOf(
        store.getString("step", null)?.let { name -> AccountStep.entries.find { it.name == name } } ?: AccountStep.NONE,
    )
        private set
    var email by mutableStateOf(store.getString("email", null).orEmpty())
    var password by mutableStateOf("")
    var repeat by mutableStateOf("")
    var code by mutableStateOf("")

    /** What went wrong and what has happened, string resources. */
    var problem by mutableStateOf<Int?>(null)
        private set
    var hint by mutableStateOf<Int?>(null)
        private set
    var busy by mutableStateOf(false)
        private set

    /** What was wanted when the pages were opened. */
    var pending: (() -> Unit)? = null

    /** Set by the screen; true if somebody else signed in than before. */
    var onSignedIn: (switched: Boolean) -> Unit = {}

    fun open(next: AccountStep) {
        password = ""
        repeat = ""
        code = ""
        problem = null
        hint = null
        go(next)
    }

    fun close() = open(AccountStep.NONE)

    private fun go(next: AccountStep) {
        step = next
        store.edit {
            if (next == AccountStep.NONE) {
                clear()
            } else {
                putString("step", next.name)
                putString("email", email)
            }
        }
    }

    fun act(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    suspend fun submit() {
        email = email.trim().lowercase(Locale.ROOT)
        when (step) {
            AccountStep.LOGIN -> attempt { signIn() }
            AccountStep.REGISTER -> {
                if (!acceptable()) return
                if (password != repeat) {
                    problem = R.string.problem_mismatch
                    return
                }
                attempt {
                    auth.signUp(email, password)
                    go(AccountStep.CODE)
                }
            }
            AccountStep.CODE -> attempt {
                auth.confirm(email, code)
                code = ""
                if (password.isEmpty()) {
                    go(AccountStep.LOGIN)
                    hint = R.string.account_confirmed
                } else {
                    signIn()
                }
            }
            AccountStep.FORGOT -> attempt {
                auth.forgot(email)
                go(AccountStep.RESET)
            }
            AccountStep.RESET -> {
                if (!acceptable()) return
                attempt {
                    auth.reset(email, code, password)
                    password = ""
                    code = ""
                    go(AccountStep.LOGIN)
                    hint = R.string.account_password_changed
                }
            }
            AccountStep.NONE -> Unit
        }
    }

    suspend fun resend() = attempt {
        if (step == AccountStep.RESET) auth.forgot(email) else auth.resendCode(email)
        hint = R.string.account_code_resent
    }

    private fun acceptable(): Boolean {
        if (password.length >= PASSWORD_LENGTH) return true
        problem = R.string.problem_weak_password
        return false
    }

    private suspend fun signIn() {
        when (val result = auth.signIn(email, password)) {
            is AuthResult.SignedIn -> {
                close()
                onSignedIn(result.switched)
            }
            AuthResult.NeedsCode -> {
                auth.resendCode(email)
                go(AccountStep.CODE)
            }
        }
    }

    private suspend fun attempt(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        problem = null
        hint = null
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SignInProblem) {
            problem = problemText(e.kind)
        } catch (e: Exception) {
            problem = messageFor(e)
        } finally {
            busy = false
        }
    }
}
