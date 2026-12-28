package de.pnientiedt.owncircle.ui

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.Auth
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.api.KeyInfo

class SettingsViewModel(
    private val backend: Backend,
    private val auth: Auth,
    private val stopSharing: () -> Unit,
    /** Forgets everything on the device, the sign in included. */
    private val wipe: () -> Unit,
    /** Runs the deletion while no report is on its way to the backend. */
    private val holdSending: suspend (suspend () -> Unit) -> Unit = { it() },
    private val noteName: (Boolean) -> Unit = {},
) : ScreenModel() {
    var devices by mutableStateOf(emptyList<KeyInfo>())
        private set

    /** The person's own name, as far as it has been loaded. */
    var name by mutableStateOf<String?>(null)
        private set

    /** Counts the names saved, for the page that waits for its own. */
    var saves by mutableIntStateOf(0)
        private set

    /** False while [name] is only a suggestion; null if not known. */
    var nameChosen by mutableStateOf<Boolean?>(null)
        private set

    /** Whether others may see the history, and whether the statistics are for this person. */
    var consent by mutableStateOf<Boolean?>(null)
        private set
    var admin by mutableStateOf(false)
        private set

    suspend fun setConsent(granted: Boolean) = attempt {
        backend.consent(granted)
        consent = granted
    }

    suspend fun load() = attempt {
        devices = backend.devices()
        val me = backend.me()
        name = me.name
        // Not asked and no are the same here: others see nothing.
        consent = me.consent == true
        admin = me.admin
        nameChosen = me.nameChosen
        me.nameChosen?.let(noteName)
    }

    /** Whether the new name was saved; if not, the screen keeps what was typed. */
    suspend fun rename(name: String): Boolean {
        val clean = cleanName(name) ?: return false
        if (busy) return false
        var saved = false
        attempt {
            this.name = backend.rename(clean).name
            nameChosen = true
            noteName(true)
            saved = true
            saves++
        }
        return saved
    }

    fun askRevoke(device: KeyInfo) = ask(R.string.confirm_revoke, device.label) {
        backend.revokeDevice(device.keyId)
        devices = backend.devices()
    }

    fun askDeleteData() = ask(R.string.confirm_delete_data) {
        // With an expired sign in nothing could be deleted, so tracking stays on.
        auth.idToken()
        stopSharing()
        // A report arriving during the deletion could be stored again, the last one of
        // stopSharing included. After the wipe there is no key to send it with.
        holdSending {
            // The backend deletes in portions and says whether it is through.
            do {
                val reply = backend.deleteMe()
            } while (!reply.done)
            wipe()
        }
        devices = emptyList()
        name = null
        nameChosen = null
    }
}
