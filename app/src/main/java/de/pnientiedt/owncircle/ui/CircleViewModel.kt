package de.pnientiedt.owncircle.ui

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.account.PendingPairing
import de.pnientiedt.owncircle.api.ApiException
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.api.Circle
import de.pnientiedt.owncircle.api.CircleRef
import de.pnientiedt.owncircle.api.Invitation
import de.pnientiedt.owncircle.api.KeyInfo
import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.pairing.Handover
import de.pnientiedt.owncircle.pairing.PairingClient
import de.pnientiedt.owncircle.pairing.PairingCode
import de.pnientiedt.owncircle.pairing.ScannedCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** What the map kept, for the tab to show until its own answer is there. */
class CircleSeed(val circles: List<CircleRef>, val circle: Circle?, val self: String?, val states: List<MemberState>)

class CircleViewModel(
    private val backend: Backend,
    val serverUrl: String,
    private val onChanged: () -> Unit,
    private val handOver: suspend (PairingCode, String, String) -> Handover,
    private val prefs: AppPrefs,
    private val askName: (String) -> Unit = {},
    /** Milliseconds that only go forward, also while the phone sleeps. */
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    /** The circle that was just left. */
    private val onLeft: (String) -> Unit = {},
    seed: CircleSeed? = null,
) : ScreenModel() {
    /** A scanned code whose pairing waits for consent. It is only held here, never stored. */
    class PairRequest(val code: PairingCode, val circleId: String)

    /** The outcome of a scan or pairing; [name] is that of a key. */
    class PairNotice(val text: Int, val name: String = "", val reason: Int? = null)

    enum class Scanner { IDLE, DOWNLOADING, FAILED, READY }

    var circles by mutableStateOf(seed?.circles.orEmpty())
        private set
    var invitations by mutableStateOf(emptyList<Invitation>())
        private set
    var circle by mutableStateOf(seed?.circle)
        private set
    var isOwner by mutableStateOf(seed?.circle?.let { it.ownerId == seed.self } == true)
        private set

    /** The person signed in. */
    var self by mutableStateOf(seed?.self)
        private set

    /** Where the members are, by person; asked for when the screen is shown. */
    var states by mutableStateOf(seed?.states.orEmpty().associateBy { it.personId })
        private set
    private var statesOf: String? = seed?.circle?.id
    private var statesAt = -STATES_MILLIS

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

    var scannerState by mutableStateOf(Scanner.IDLE)
        private set
    var leftover by mutableStateOf<PairNotice?>(null)
        private set

    private var selected: String? = seed?.circle?.id

    /** Whether the screen that asked for the scanner is still there. */
    private var scanWanted = false

    /** Gets the scanner onto the phone if it is not there yet; the screen opens it once this says so. */
    suspend fun prepareScan(scanner: CodeScanner) {
        if (scannerState == Scanner.DOWNLOADING) return
        scanWanted = true
        val there = try {
            withTimeout(DOWNLOAD_MILLIS) {
                if (!scanner.installed()) {
                    scannerState = Scanner.DOWNLOADING
                    scanner.install()
                }
            }
            true
        } catch (e: TimeoutCancellationException) {
            false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        scannerState = when {
            !scanWanted -> Scanner.IDLE
            there -> Scanner.READY
            else -> Scanner.FAILED
        }
    }

    fun scannerOpened() {
        scannerState = Scanner.IDLE
    }

    fun abandonScan() {
        scanWanted = false
        if (scannerState != Scanner.DOWNLOADING) scannerState = Scanner.IDLE
    }

    fun dismissScanner() = scannerOpened()

    /**
     * Deals with what an earlier pairing left open. A key is only revoked if its handover is known to have
     * failed: one that was interrupted may have been confirmed by the adapter, so it is named instead.
     */
    suspend fun recoverPairings() {
        for (pending in prefs.pendingPairings()) {
            if (pending.keyId in underWay) continue
            if (!pending.failed) {
                note(PairNotice(R.string.pair_interrupted, pending.label))
                prefs.removePairing(pending.keyId)
                continue
            }
            val revoked = try {
                backend.revokeAdapterKey(pending.circleId, pending.keyId)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Gone already, or the circle is no longer mine: nothing left to revoke.
                if (e is ApiException && e.status == 404) {
                    prefs.removePairing(pending.keyId)
                    continue
                }
                false
            }
            if (revoked) prefs.removePairing(pending.keyId)
            note(PairNotice(if (revoked) R.string.pair_leftover_revoked else R.string.pair_not_revoked, pending.label))
        }
    }

    private fun note(notice: PairNotice) {
        val before = leftover
        // Several of one kind are named together; of different kinds the one that asks for something stays.
        leftover = when {
            before == null || before.text == R.string.pair_leftover_revoked -> notice
            before.text == notice.text -> PairNotice(notice.text, "${before.name}, ${notice.name}")
            else -> before
        }
    }

    fun dismissLeftover() {
        leftover = null
    }

    /** What the map has kept since this model was made; only while nothing else is known. */
    fun adopt(seed: CircleSeed) {
        val kept = seed.circle ?: return
        if (circle != null) return
        circles = seed.circles
        circle = kept
        self = seed.self
        isOwner = kept.ownerId == seed.self
        states = seed.states.associateBy { it.personId }
        selected = kept.id
        statesOf = kept.id
    }

    suspend fun load() = attempt { reload() }

    suspend fun select(circleId: String) = attempt {
        selected = circleId
        newKey = null
        reload()
    }

    private suspend fun reload() {
        val me = backend.me()
        me.nameChosen?.let { prefs.nameChosen = it }
        circles = me.circles
        invitations = me.invitations
        selected = selected.takeIf { id -> circles.any { it.id == id } } ?: circles.firstOrNull()?.id
        circle = selected?.let { backend.circle(it) }
        isOwner = circle?.ownerId == me.personId
        self = me.personId
        // A change of page within a minute costs no request.
        if (statesOf != selected || clock() - statesAt >= STATES_MILLIS) loadStates()
    }

    /** Only for the rings: without it the page still shows everything else. */
    private suspend fun loadStates() {
        val id = selected
        try {
            states = id?.let { backend.state(it) }.orEmpty().associateBy { it.personId }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // What is known of this circle stays; of another one nothing is.
            if (statesOf != id) states = emptyMap()
        }
        statesOf = id
        statesAt = clock()
    }

    /** Changes something about the current circle and shows the result. */
    private suspend fun change(action: suspend (String) -> Unit) {
        action(circle?.id ?: return)
        reload()
    }

    /** No circle before the name: asks for it instead, also after "Later". */
    private suspend fun named(): Boolean {
        if (prefs.nameChosen == true) return true
        val me = backend.me()
        me.nameChosen?.let { prefs.nameChosen = it }
        if (me.nameChosen != false) return true
        askName(me.name)
        return false
    }

    suspend fun createCircle(name: String) = attempt {
        if (!named()) return@attempt
        selected = backend.createCircle(name.trim()).id
        onChanged()
        reload()
    }

    suspend fun accept(circleId: String) = attempt {
        if (!named()) return@attempt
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
        reload()
        val label = freeLabel(circle?.adapterKeys.orEmpty())
        val key = backend.createAdapterKey(circleId, label)
        showKeys(circleId) { it + KeyInfo(key.keyId, label, System.currentTimeMillis()) }
        val pending = PendingPairing(circleId, key.keyId, label)
        underWay += key.keyId
        try {
            prefs.savePairing(pending)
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
                Handover.NO_WIFI -> R.string.pair_no_wifi
                Handover.VPN_BLOCKED -> R.string.pair_vpn
            }
            if (failure == null) {
                prefs.removePairing(key.keyId)
                pairNotice = PairNotice(R.string.pair_done)
                return
            }
            prefs.savePairing(pending.copy(failed = true))
            pairNotice = if (runCatching { backend.revokeAdapterKey(circleId, key.keyId) }.isSuccess) {
                prefs.removePairing(key.keyId)
                showKeys(circleId) { keys -> keys.filter { it.keyId != key.keyId } }
                PairNotice(failure)
            } else {
                PairNotice(R.string.pair_not_revoked, label, failure)
            }
        } finally {
            underWay -= key.keyId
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
        change {
            backend.revokeAdapterKey(it, key.keyId)
            prefs.removePairing(key.keyId)
        }
    }

    fun askLeave() = ask(R.string.confirm_leave, circle?.name.orEmpty()) {
        val left = circle?.id ?: return@ask
        backend.leave(left)
        onLeft(left)
        newKey = null
        onChanged()
        reload()
    }
}

private const val DOWNLOAD_MILLIS = 120_000L
private const val STATES_MILLIS = 60_000L

/** The keys this process is handing over right now; they are no leftovers, whatever is stored. */
private val underWay = mutableSetOf<String>()
