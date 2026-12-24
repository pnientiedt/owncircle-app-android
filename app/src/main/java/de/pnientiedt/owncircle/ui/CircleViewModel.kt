package de.pnientiedt.owncircle.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.api.Circle
import de.pnientiedt.owncircle.api.CircleRef
import de.pnientiedt.owncircle.api.Invitation
import de.pnientiedt.owncircle.api.KeyInfo

class CircleViewModel(
    private val backend: Backend,
    val serverUrl: String,
    private val onChanged: () -> Unit,
) : ScreenModel() {
    var circles by mutableStateOf(emptyList<CircleRef>())
        private set
    var invitations by mutableStateOf(emptyList<Invitation>())
        private set
    var circle by mutableStateOf<Circle?>(null)
        private set
    var isOwner by mutableStateOf(false)
        private set

    /** A new adapter key: the only time it can be seen, and nowhere stored. */
    var newKey by mutableStateOf<String?>(null)
        private set

    private var selected: String? = null

    suspend fun load() = attempt { reload() }

    suspend fun select(circleId: String) = attempt {
        selected = circleId
        newKey = null
        reload()
    }

    private suspend fun reload() {
        val me = backend.me()
        circles = me.circles
        invitations = me.invitations
        selected = selected.takeIf { id -> circles.any { it.id == id } } ?: circles.firstOrNull()?.id
        circle = selected?.let { backend.circle(it) }
        isOwner = circle?.ownerId == me.personId
    }

    /** Changes something about the current circle and shows the result. */
    private suspend fun change(action: suspend (String) -> Unit) {
        action(circle?.id ?: return)
        reload()
    }

    suspend fun createCircle(name: String) = attempt {
        selected = backend.createCircle(name.trim()).id
        onChanged()
        reload()
    }

    suspend fun accept(circleId: String) = attempt {
        backend.acceptInvitation(circleId)
        selected = circleId
        onChanged()
        reload()
    }

    suspend fun decline(circleId: String) = attempt {
        backend.declineInvitation(circleId)
        reload()
    }

    suspend fun invite(email: String) = attempt { change { backend.invite(it, email.trim().lowercase()) } }

    suspend fun revokeInvitation(email: String) = attempt { change { backend.revokeInvitation(it, email) } }

    suspend fun createAdapterKey(label: String) {
        // A second tap while the first is under way would make a second key.
        if (busy) return
        attempt { change { newKey = backend.createAdapterKey(it, label.trim()).key } }
    }

    fun dismissKey() {
        newKey = null
    }

    fun askRevoke(key: KeyInfo) = ask(R.string.confirm_revoke, key.label) {
        change { backend.revokeAdapterKey(it, key.keyId) }
    }

    fun askLeave() = ask(R.string.confirm_leave, circle?.name.orEmpty()) {
        backend.leave(circle?.id ?: return@ask)
        newKey = null
        onChanged()
        reload()
    }
}
