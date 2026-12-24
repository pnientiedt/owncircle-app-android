package de.pnientiedt.owncircle.ui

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
) : ScreenModel() {
    var devices by mutableStateOf(emptyList<KeyInfo>())
        private set

    suspend fun load() = attempt { devices = backend.devices() }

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
    }
}
