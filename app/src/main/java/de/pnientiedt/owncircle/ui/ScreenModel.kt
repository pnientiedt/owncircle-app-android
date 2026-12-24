package de.pnientiedt.owncircle.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.EmailNotVerified
import de.pnientiedt.owncircle.account.NotInvited
import de.pnientiedt.owncircle.account.SignInFailed
import de.pnientiedt.owncircle.account.SignInRequired
import de.pnientiedt.owncircle.account.UseGoogle
import de.pnientiedt.owncircle.account.UsePassword
import de.pnientiedt.owncircle.api.ApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.IOException

/** A question before something that cannot be taken back. */
data class Confirmation(val text: Int, val name: String = "", val action: suspend () -> Unit)

/** Failures in words, never as codes. */
fun messageFor(error: Exception): Int = when (error) {
    is NotInvited -> R.string.error_not_invited
    is UseGoogle -> R.string.error_use_google
    is UsePassword -> R.string.error_use_password
    is EmailNotVerified -> R.string.error_email_not_verified
    is SignInRequired -> R.string.error_sign_in_again
    is SignInFailed -> R.string.error_sign_in
    is ApiException -> R.string.error_server
    is IOException -> R.string.error_network
    else -> R.string.error_server
}

abstract class ScreenModel : ViewModel() {
    /** The last failure or hint, a string resource. */
    var message by mutableStateOf<Int?>(null)
        protected set
    var busy by mutableStateOf(false)
        private set

    /** Screens read this so that they are drawn again after [changed]. */
    protected var revision by mutableIntStateOf(0)
        private set

    /** A new sign in was wanted and has not succeeded, whatever the message says by now. */
    var signInPending by mutableStateOf(false)
        private set

    var confirmation by mutableStateOf<Confirmation?>(null)
        private set

    protected fun ask(text: Int, name: String = "", action: suspend () -> Unit) {
        confirmation = Confirmation(text, name, action)
    }

    suspend fun confirm() {
        val asked = confirmation ?: return
        confirmation = null
        attempt { asked.action() }
    }

    fun cancel() {
        confirmation = null
    }

    fun changed() {
        revision++
    }

    /** Runs a suspending action of this model; it survives leaving the screen. */
    fun act(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    suspend fun attempt(block: suspend () -> Unit) {
        busy = true
        message = null
        try {
            block()
            if (message == null) signInPending = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed(e)
        } finally {
            busy = false
            changed()
        }
    }

    /** A step of signing in: until it has succeeded, what asked for it stays on the screen. */
    suspend fun signingIn(step: suspend () -> Boolean) {
        val asked = message
        signInPending = true
        attempt { if (!step()) message = asked }
    }

    protected fun failed(error: Exception) {
        message = messageFor(error)
    }
}
