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
import de.pnientiedt.owncircle.pairing.Handover
import de.pnientiedt.owncircle.pairing.PairingClient
import de.pnientiedt.owncircle.pairing.PairingCode
import de.pnientiedt.owncircle.pairing.ScannedCode
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class CircleViewModel(
    private val backend: Backend,
    val serverUrl: String,
    private val onChanged: () -> Unit,
    private val handOver: suspend (PairingCode, String, String) -> Handover = PairingClient()::deliver,
) : ScreenModel() {
    /** A scanned code whose pairing waits for consent. It is only held here, never stored. */
    class PairRequest(val code: PairingCode, val circleId: String)

    /** The outcome of a scan or pairing; [name] is that of a key. */
    class PairNotice(val text: Int, val name: String = "")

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

    var pairRequest by mutableStateOf<PairRequest?>(null)
        private set
    var pairNotice by mutableStateOf<PairNotice?>(null)
        private set

    /** Of its own, as other actions end [busy] while a pairing is still under way. */
    var pairing by mutableStateOf(false)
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

    fun scanned(text: String) {
        if (pairing) return
        pairNotice = null
        when (val result = PairingCode.parse(text)) {
            is ScannedCode.Valid -> pairRequest = circle?.let { PairRequest(result.code, it.id) }
            ScannedCode.NotLocal -> pairNotice = PairNotice(R.string.pair_not_local)
            ScannedCode.Unknown -> pairNotice = PairNotice(R.string.pair_unknown_code)
        }
    }

    fun scanFailed() {
        pairNotice = PairNotice(R.string.pair_scan_failed)
    }

    fun choosePairCircle(circleId: String) {
        pairRequest = pairRequest?.let { PairRequest(it.code, circleId) }
    }

    fun cancelPairing() {
        pairRequest = null
    }

    fun dismissPairNotice() {
        pairNotice = null
    }

    /** The consent: creates a key, hands it to the adapter and revokes it again if that is not confirmed. */
    suspend fun pair() {
        val request = pairRequest ?: return
        if (pairing) return
        pairRequest = null
        pairing = true
        try {
            // Not to be interrupted: a key that nobody received must not stay valid.
            attempt { withContext(NonCancellable) { createAndHandOver(request) } }
        } finally {
            pairing = false
        }
    }

    private suspend fun createAndHandOver(request: PairRequest) {
        val circleId = request.circleId
        selected = circleId
        newKey = null
        reload()
        val label = freeLabel(circle?.adapterKeys.orEmpty())
        val key = backend.createAdapterKey(circleId, label)
        showKeys(circleId) { it + KeyInfo(key.keyId, label, System.currentTimeMillis()) }
        val result = try {
            handOver(request.code, serverUrl, key.key)
        } catch (e: Exception) {
            Handover.UNCONFIRMED
        }
        val failure = when (result) {
            Handover.PAIRED -> null
            Handover.UNREACHABLE -> R.string.pair_unreachable
            Handover.REFUSED -> R.string.pair_refused
            Handover.UNCONFIRMED -> R.string.pair_unconfirmed
        }
        pairNotice = when {
            failure == null -> PairNotice(R.string.pair_done)
            runCatching { backend.revokeAdapterKey(circleId, key.keyId) }.isSuccess -> {
                showKeys(circleId) { keys -> keys.filter { it.keyId != key.keyId } }
                PairNotice(failure)
            }
            else -> PairNotice(R.string.pair_not_revoked, label)
        }
    }

    /** Changes the listed keys without asking the server, which may be out of reach just now. */
    private fun showKeys(circleId: String, change: (List<KeyInfo>) -> List<KeyInfo>) {
        circle = circle?.let { if (it.id == circleId) it.copy(adapterKeys = change(it.adapterKeys)) else it }
    }

    /** A name no other key has, so that a key can be told apart in the list. */
    private fun freeLabel(keys: List<KeyInfo>): String {
        val taken = keys.map { it.label }.toSet()
        return generateSequence(1) { it + 1 }.map { if (it == 1) "ioBroker" else "ioBroker $it" }.first { it !in taken }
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
