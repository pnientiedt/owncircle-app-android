package de.pnientiedt.owncircle

import de.pnientiedt.owncircle.account.Auth
import de.pnientiedt.owncircle.account.AuthResult
import de.pnientiedt.owncircle.account.PasswordAuth
import de.pnientiedt.owncircle.account.SignInRequired
import de.pnientiedt.owncircle.api.Addresses
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.api.Circle
import de.pnientiedt.owncircle.api.CircleRef
import de.pnientiedt.owncircle.api.Day
import de.pnientiedt.owncircle.api.DeleteReply
import de.pnientiedt.owncircle.api.Invitation
import de.pnientiedt.owncircle.api.KeyInfo
import de.pnientiedt.owncircle.api.Me
import de.pnientiedt.owncircle.api.Member
import de.pnientiedt.owncircle.api.MemberDay
import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.api.NewKey
import de.pnientiedt.owncircle.api.NotificationSettings
import de.pnientiedt.owncircle.api.Person
import de.pnientiedt.owncircle.api.PersonUsageReply
import de.pnientiedt.owncircle.api.PlaceInput
import de.pnientiedt.owncircle.api.SearchHit
import de.pnientiedt.owncircle.api.Stream
import de.pnientiedt.owncircle.api.Today
import de.pnientiedt.owncircle.api.UsageReport
import de.pnientiedt.owncircle.live.StreamConnector
import de.pnientiedt.owncircle.pairing.Handover
import de.pnientiedt.owncircle.pairing.PairingCode
import de.pnientiedt.owncircle.push.Messaging
import de.pnientiedt.owncircle.push.PushOptions
import de.pnientiedt.owncircle.tracking.Place
import kotlinx.coroutines.CompletableDeferred

/** Firebase in memory. */
class FakeMessaging : Messaging {
    var current = "token-1"
    val calls = mutableListOf<String>()
    var tokenFailure: Exception? = null
    var deleteFailure: Exception? = null

    override fun start(options: PushOptions) {
        calls += "start ${options.appId}"
    }

    override suspend fun token(): String {
        tokenFailure?.let { throw it }
        return current
    }

    override suspend fun deleteToken() {
        deleteFailure?.let { throw it }
        calls += "delete $current"
        current = "$current+"
    }
}

/** For the tests that pair nothing. */
val noHandOver: suspend (PairingCode, String, String) -> Handover = { _, _, _ -> error("no pairing here") }

class FakeAuth(override var signedIn: Boolean = true) : Auth {
    var expired = false

    override suspend fun idToken(): String = if (expired || !signedIn) throw SignInRequired() else "token"

    override fun signOut() {
        signedIn = false
    }
}

/** The password sign in in memory: it notes what is asked and answers [result]. */
class FakePasswordAuth : PasswordAuth {
    val calls = mutableListOf<String>()
    var result: AuthResult = AuthResult.SignedIn(false)

    /** Thrown by the next call. */
    var failure: Exception? = null

    private fun call(text: String) {
        failure?.let { failure = null; throw it }
        calls += text
    }

    override suspend fun signIn(email: String, password: String): AuthResult {
        call("signIn $email")
        return result
    }

    override suspend fun signUp(email: String, password: String) = call("signUp $email")
    override suspend fun confirm(email: String, code: String) = call("confirm $email $code")
    override suspend fun resendCode(email: String) = call("resend $email")
    override suspend fun forgot(email: String) = call("forgot $email")
    override suspend fun reset(email: String, code: String, password: String) = call("reset $email $code")
}

/** MQTT in memory: notes the connections and lets a test play the broker. */
class FakeConnector(private val notes: MutableList<String> = mutableListOf()) : StreamConnector {
    var fails = false
    var connections = 0
    var closed = 0
    var onSubscribed: () -> Unit = {}
    private var message: (String) -> Unit = {}
    private var lost: () -> Unit = {}

    val open get() = connections - closed

    override suspend fun connect(stream: Stream, onMessage: (String) -> Unit, onLost: () -> Unit): AutoCloseable {
        notes += "connect ${stream.topic}"
        if (fails) throw java.io.IOException("refused")
        connections++
        message = onMessage
        lost = onLost
        onSubscribed()
        return AutoCloseable { closed++ }
    }

    fun send(text: String) = message(text)
    fun lose() = lost()
}

/** A backend in memory: one person "me" and the circles it knows. Every change is noted in [calls]. */
class FakeBackend(private val auth: Auth = FakeAuth()) : Backend {
    val calls = mutableListOf<String>()
    val circles = mutableListOf<Circle>()
    val invitations = mutableListOf<Invitation>()
    val devices = mutableListOf<KeyInfo>()
    var deleteRounds = 1

    var name = "Alex"

    val states = mutableListOf<MemberState>()
    var segments = emptyList<MemberDay>()
    var todayCalls = 0

    /** While set, today fails with it. */
    var todayFailure: Exception? = null
    var stateCalls = 0

    /** While set, the live endpoints fail with it. */
    var liveFailure: Exception? = null

    /** null: a backend that does not say. */
    var nameChosen: Boolean? = true

    var consent: Boolean? = false
    var admin = false

    /** Days by "personId/date"; a day without entry is a day without data. */
    val days = mutableMapOf<String, Day>()
    val dayCalls = mutableListOf<String>()
    var dayFailure: Exception? = null

    /** While set for a "personId/date", that day waits for it. */
    val dayGates = mutableMapOf<String, CompletableDeferred<Unit>>()
    val addressCalls = mutableListOf<String>()
    var addressReply = Addresses(emptyList(), false)
    var addressFailure: Exception? = null
    var addressGate: CompletableDeferred<Unit>? = null

    var notificationSettings = NotificationSettings(true, emptyList())

    /** Reports by month; a month without one fails like a missing page. */
    val reports = mutableMapOf<String, UsageReport>()
    val usageCalls = mutableListOf<String>()
    var usageFailure: Exception? = null
    val usageGates = mutableMapOf<String, CompletableDeferred<Unit>>()
    var personDays = PersonUsageReply(emptyList())
    var personDaysFailure: Exception? = null
    var personDaysGate: CompletableDeferred<Unit>? = null

    /** How often the person was asked for. */
    var meCalls = 0

    /** Thrown by the next call. */
    var failure: Exception? = null

    /** While set, calls wait for it. */
    var gate: CompletableDeferred<Unit>? = null

    private suspend fun call(text: String? = null) {
        gate?.await()
        failure?.let { failure = null; throw it }
        auth.idToken()
        text?.let { calls += it }
    }

    fun circle(id: String = "c1", owner: String = "me", places: List<Place> = emptyList()) =
        Circle(id, "Family", owner, listOf(Member("me", name)), places = places).also { circles += it }

    private fun change(id: String, change: (Circle) -> Circle) {
        circles.replaceAll { if (it.id == id) change(it) else it }
    }

    /** Holds the answer about oneself back until completed. */
    var meGate: CompletableDeferred<Unit>? = null

    override suspend fun me(): Me {
        meCalls++
        meGate?.await()
        call()
        val refs = circles.map { CircleRef(it.id, it.name, it.ownerId == "me") }
        return Me("me", name, "alex@example.org", refs, invitations.toList(), nameChosen, consent, admin)
    }

    override suspend fun usage(month: String): UsageReport {
        usageCalls += month
        usageGates[month]?.await()
        usageFailure?.let { throw it }
        return reports[month] ?: UsageReport(month)
    }

    override suspend fun personUsage(personId: String, month: String): PersonUsageReply {
        usageCalls += "$personId/$month"
        personDaysGate?.await()
        usageFailure?.let { throw it }
        personDaysFailure?.let { throw it }
        return personDays
    }

    var notificationsFailure: Exception? = null

    override suspend fun notifications(): NotificationSettings {
        notificationsFailure?.let { throw it }
        call()
        return notificationSettings
    }

    override suspend fun saveNotifications(settings: NotificationSettings): NotificationSettings {
        call("saveNotifications")
        notificationSettings = settings
        return settings
    }

    override suspend fun consent(granted: Boolean) {
        call("consent $granted")
        consent = granted
    }

    override suspend fun day(circleId: String, personId: String, date: String, zone: String): Day {
        val key = "$personId/$date"
        dayCalls += key
        dayGates[key]?.await()
        dayFailure?.let { throw it }
        return days[key] ?: Day(personId, date, 0, 0)
    }

    override suspend fun addresses(circleId: String, personId: String, date: String, zone: String): Addresses {
        addressCalls += "$personId/$date"
        addressGate?.await()
        addressFailure?.let { throw it }
        return addressReply
    }

    override suspend fun rename(name: String): Person {
        call("rename $name")
        this.name = name
        nameChosen = true
        circles.replaceAll { circle ->
            circle.copy(members = circle.members.map { if (it.personId == "me") it.copy(name = name) else it })
        }
        return Person("me", name, true, "alex@example.org")
    }

    override suspend fun createCircle(name: String): CircleRef {
        call("createCircle $name")
        circles += Circle("new", name, "me", listOf(Member("me", this.name)))
        return CircleRef("new", name, true)
    }

    /** Thrown by every request for a circle. */
    var circleFailure: Exception? = null

    override suspend fun circle(id: String): Circle {
        call()
        circleFailure?.let { throw it }
        return circles.single { it.id == id }
    }

    override suspend fun invite(circleId: String, email: String) {
        call("invite $email")
        change(circleId) { it.copy(invitations = it.invitations + email) }
    }

    override suspend fun revokeInvitation(circleId: String, email: String) {
        call("revokeInvitation $email")
        change(circleId) { it.copy(invitations = it.invitations - email) }
    }

    /** Thrown when an invitation is accepted. */
    var acceptFailure: Exception? = null

    override suspend fun acceptInvitation(circleId: String) {
        acceptFailure?.let { throw it }
        call("accept $circleId")
        invitations.removeAll { it.circleId == circleId }
        circle(circleId, owner = "other")
    }

    override suspend fun declineInvitation(circleId: String) {
        call("decline $circleId")
        invitations.removeAll { it.circleId == circleId }
    }

    override suspend fun leave(circleId: String) {
        call("leave $circleId")
        circles.removeAll { it.id == circleId }
    }

    var lastPlace: PlaceInput? = null

    /** What the address search answers, and what it was asked. */
    var hits = emptyList<SearchHit>()
    val searches = mutableListOf<String>()
    var searchFailure: Exception? = null

    var searchGate: CompletableDeferred<Unit>? = null

    override suspend fun searchAddress(query: String, language: String): List<SearchHit> {
        searches += "$language $query"
        searchGate?.await()
        searchFailure?.let { throw it }
        return hits
    }

    /** Like the backend: a circle has at most one home, and a symbol left out stays. */
    override suspend fun putPlace(circleId: String, placeId: String, place: PlaceInput): Place {
        call("putPlace ${place.name}")
        lastPlace = place
        val icon = place.icon ?: circles.firstOrNull { it.id == circleId }?.places?.firstOrNull { it.id == placeId }?.icon
        val stored = Place(
            placeId, circleId, place.name, place.lat, place.lon, place.radius, place.home, place.wifis, icon = icon,
        )
        change(circleId) { circle ->
            val others = circle.places.filter { it.id != placeId }.map { if (place.home) it.copy(home = false) else it }
            circle.copy(places = others + stored)
        }
        return stored
    }

    override suspend fun deletePlace(circleId: String, placeId: String) {
        call("deletePlace $placeId")
        change(circleId) { circle -> circle.copy(places = circle.places.filter { it.id != placeId }) }
    }

    override suspend fun createAdapterKey(circleId: String, label: String): NewKey {
        call("createAdapterKey $label")
        change(circleId) { it.copy(adapterKeys = it.adapterKeys + KeyInfo("a1", label, 0)) }
        return NewKey("a1", "oca_secret")
    }

    override suspend fun revokeAdapterKey(circleId: String, keyId: String) {
        call("revokeAdapterKey $keyId")
        change(circleId) { circle -> circle.copy(adapterKeys = circle.adapterKeys.filter { it.keyId != keyId }) }
    }

    override suspend fun createDevice(label: String): NewKey {
        call("createDevice")
        val id = "d${devices.size + 1}"
        devices += KeyInfo(id, label, 0)
        return NewKey(id, "ocd_$id")
    }

    override suspend fun devices(): List<KeyInfo> {
        call()
        return devices.toList()
    }

    override suspend fun revokeDevice(keyId: String) {
        call("revokeDevice $keyId")
        devices.removeAll { it.keyId == keyId }
    }

    override suspend fun deleteMe(): DeleteReply {
        call("deleteMe")
        return DeleteReply(done = --deleteRounds <= 0)
    }

    override suspend fun state(circleId: String): List<MemberState> {
        stateCalls++
        liveFailure?.let { throw it }
        return states.toList()
    }

    override suspend fun live(circleId: String): Stream {
        liveFailure?.let { throw it }
        return Stream("host", "auth", "circles/$circleId", "id", "user", "secret", Long.MAX_VALUE)
    }

    override suspend fun today(circleId: String, zone: String): Today {
        todayCalls++
        todayFailure?.let { throw it }
        return Today(0, 0, segments)
    }
}
