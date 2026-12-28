package de.pnientiedt.owncircle.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.account.Auth
import de.pnientiedt.owncircle.account.Registration
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.api.Invitation
import de.pnientiedt.owncircle.api.Me
import de.pnientiedt.owncircle.status.DeviceState

/** The setup, in this order. */
enum class Step { SIGN_IN, NOTICE, NAME, CIRCLE, LOCATION, BACKGROUND, ACTIVITY, NOTIFICATIONS, BATTERY, SHARING, DONE }

class OnboardingViewModel(
    private val backend: Backend,
    private val auth: Auth,
    private val registration: Registration,
    private val prefs: AppPrefs,
    private val device: () -> DeviceState,
    private val startSharing: () -> Unit,
    private val onCircleChanged: () -> Unit = {},
) : ScreenModel() {
    var invitations by mutableStateOf(emptyList<Invitation>())
        private set

    /** The name the backend has for the person, to start the question with. */
    var suggestion by mutableStateOf("")
        private set

    /** Whether the backend has been asked about the person, with or without an answer. */
    var lookedUp by mutableStateOf(false)
        private set

    /** Somebody in a circle without a chosen name is asked for the name alone. */
    val inCircle: Boolean
        get() {
            revision
            return prefs.inCircle
        }

    /** Whether the person is known to have a name of their own choosing. */
    val nameChosen: Boolean
        get() {
            revision
            return prefs.nameChosen == true
        }

    /** Derived from what is stored and granted, so the setup goes on where it was left. */
    val step: Step
        get() {
            revision
            if (prefs.onboarded) return Step.DONE
            if (!auth.signedIn) return Step.SIGN_IN
            if (!prefs.consent) return Step.NOTICE
            if (prefs.nameChosen == false) return Step.NAME
            if (!prefs.inCircle) return Step.CIRCLE
            val state = device()
            return when {
                !state.fineLocation -> Step.LOCATION
                !state.backgroundLocation -> Step.BACKGROUND
                !state.activity && !prefs.skipped(Step.ACTIVITY.name) -> Step.ACTIVITY
                !state.notifications && !prefs.skipped(Step.NOTIFICATIONS.name) -> Step.NOTIFICATIONS
                !state.batteryExempt && !prefs.skipped(Step.BATTERY.name) -> Step.BATTERY
                else -> Step.SHARING
            }
        }

    /** After the sign in, and again whenever the circle step is shown. */
    suspend fun signedIn() {
        attempt {
            val me = backend.me()
            noteName(me)
            invitations = me.invitations
            prefs.inCircle = me.circles.isNotEmpty()
            registration.ensure()
        }
        lookedUp = true
    }

    suspend fun load() = signedIn()

    suspend fun saveName(name: String) {
        val clean = cleanName(name) ?: return
        if (busy) return
        attempt {
            backend.rename(clean)
            prefs.nameChosen = true
        }
    }

    private fun noteName(me: Me) {
        me.nameChosen?.let { prefs.nameChosen = it }
        suggestion = me.name.take(NAME_LENGTH)
    }

    /**
     * No circle before the name. Asks the backend if that is not known yet. [name] is what the field
     * on the same page holds: it is saved first if it was changed or none has been chosen. A field
     * left empty because nothing could be loaded changes nothing about a name that was chosen.
     */
    private suspend fun named(name: String?): Boolean {
        if (prefs.nameChosen != true) noteName(backend.me())
        if (name != null && !(cleanName(name) == null && prefs.nameChosen == true)) {
            val clean = cleanName(name) ?: return false
            if (prefs.nameChosen == false || clean != suggestion) {
                backend.rename(clean)
                prefs.nameChosen = true
                suggestion = clean
            }
        }
        return prefs.nameChosen != false
    }

    fun signInFailed(error: Exception) = failed(error)

    fun consent() {
        prefs.consent = true
        changed()
    }

    suspend fun createCircle(circle: String, name: String? = null) = attempt {
        if (!named(name)) return@attempt
        backend.createCircle(circle.trim())
        joined()
    }

    suspend fun accept(circleId: String, name: String? = null) = attempt {
        if (!named(name)) return@attempt
        backend.acceptInvitation(circleId)
        joined()
    }

    suspend fun decline(circleId: String) = attempt {
        backend.declineInvitation(circleId)
        invitations = invitations.filter { it.circleId != circleId }
    }

    private fun joined() {
        prefs.inCircle = true
        onCircleChanged()
    }

    /** Puts an optional step off; the status page keeps reminding of it. */
    fun skip() {
        val current = step
        if (current == Step.ACTIVITY || current == Step.NOTIFICATIONS || current == Step.BATTERY) {
            prefs.skip(current.name)
            changed()
        }
    }

    suspend fun enableSharing() = attempt {
        // Never without consent.
        if (step != Step.SHARING) return@attempt
        // Without a key nothing would ever be sent.
        registration.ensure()
        startSharing()
        prefs.onboarded = true
    }
}
