package de.pnientiedt.owncircle.ui.history

import de.pnientiedt.owncircle.domain.personState
import de.pnientiedt.owncircle.api.MemberState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.pnientiedt.owncircle.api.ApiException
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.api.Day
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.domain.oldestShared
import de.pnientiedt.owncircle.ui.ScreenModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class DayPerson(
    val id: String,
    val name: String,
    val color: Int,
    val state: PersonState,
    /** Where the person is on the way to, for the arrow of the ring. */
    val heading: Float? = null,
)

/** A member of the map as the day view knows them. */
fun dayPerson(member: MemberState, color: Int, now: Long) =
    DayPerson(member.personId, member.name, color, personState(member, now), member.heading?.toFloat())

data class DayTarget(val circleId: String, val personId: String, val date: LocalDate)

enum class DayStatus { LOADING, SHOWN, NOT_SHARED, FAILED }

private const val ADDRESS_TRIES = 3

/** Today changes; it is asked for again when the screen comes back, but not more often than this. */
private const val AGAIN_MILLIS = 60_000L

/**
 * One day of one person. Requests are made only while [watch] runs, that is while the screen is
 * visible, and are dropped once another day, person or circle is chosen.
 */
class DayViewModel(
    private val backend: Backend,
    private val now: () -> Long,
    val zone: () -> ZoneId = ZoneId::systemDefault,
) : ScreenModel() {
    /** What is shown; null while the day view is closed. */
    var open by mutableStateOf<DayTarget?>(null)
        private set
    var people by mutableStateOf(emptyList<DayPerson>())
        private set
    var places by mutableStateOf(emptyMap<String, Int>())
        private set

    /** null if not known, then nobody gets to see more than others do. */
    private var self: String? = null

    var day by mutableStateOf<Day?>(null)
        private set
    var status by mutableStateOf(DayStatus.LOADING)
        private set

    /** The start of the chosen segment, null: the whole day. It stays when the day is loaded again. */
    var selected by mutableStateOf<Long?>(null)
        private set

    /** The large map without the ring. */
    var full by mutableStateOf(false)
    /** The large map is what is shown; without a day there is nothing to draw on it. */
    val large: Boolean get() = full && day != null

    private data class Request(val target: DayTarget, val retry: Int)

    private val request = MutableStateFlow<Request?>(null)

    /** The days loaded in this session, shown at once when chosen again; none of it is stored. */
    private val seen = mutableMapOf<DayTarget, Day>()
    private var askedAt: Long? = null

    /** The day held was still running when it was loaded, so it may have changed. */
    private var running = false
    private var addressesOwed = 0

    fun today(): LocalDate = Instant.ofEpochMilli(now()).atZone(zone()).toLocalDate()

    /** The oldest day that can be chosen; null for one's own days. */
    val oldest: LocalDate?
        get() = if (open != null && open?.personId == self) null else oldestShared(today())

    fun show(circleId: String, personId: String, people: List<DayPerson>, places: Map<String, Int>, self: String?) {
        this.people = people
        this.places = places
        this.self = self
        go(DayTarget(circleId, personId, today()))
    }

    fun close() {
        open = null
        request.value = null
        forget()
        full = false
    }

    fun person(id: String) = open?.let { go(it.copy(personId = id)) } ?: Unit

    fun date(date: LocalDate) = open?.let { go(it.copy(date = date)) } ?: Unit

    fun step(days: Long) = open?.let { go(it.copy(date = it.date.plusDays(days))) } ?: Unit

    fun select(from: Long?) {
        selected = from
    }

    /** To the segment before or after; the whole day comes between the last and the first. */
    fun next(by: Int) {
        val order = listOf<Long?>(null) + day?.segments.orEmpty().filter { it.kind != "gap" }.map { it.from }
        selected = order[Math.floorMod(order.indexOf(selected).coerceAtLeast(0) + by, order.size)]
    }

    /** Asks once more, on the person's request. */
    fun retry() {
        val current = request.value ?: return
        askedAt = null
        status = if (day == null) DayStatus.LOADING else status
        request.value = current.copy(retry = current.retry + 1)
    }

    private fun allowed(target: DayTarget): DayTarget {
        val today = today()
        var date = minOf(target.date, today)
        if (target.personId != self) date = maxOf(date, oldestShared(today))
        return target.copy(date = date)
    }

    private fun forget() {
        day = null
        status = DayStatus.LOADING
        selected = null
        message = null
        askedAt = null
        running = false
        addressesOwed = 0
    }

    private fun go(wanted: DayTarget) {
        val target = allowed(wanted)
        if (target == open) return
        forget()
        open = target
        seen[target]?.let {
            day = it
            status = DayStatus.SHOWN
            // Asked for again, as it would be without.
            running = true
        }
        request.value = Request(target, 0)
    }

    /** The places changed: what is shown is asked for again when the view returns. */
    fun outdated() {
        if (day == null) return
        // Like a running day, and without the pause between two requests.
        running = true
        askedAt = null
    }

    /** While the day view is visible. */
    suspend fun watch() = request.collectLatest { current ->
        if (current == null) return@collectLatest
        // Days may have passed since it was chosen.
        if (allowed(current.target) != current.target) {
            go(current.target)
            return@collectLatest
        }
        load(current.target)
        addresses(current.target)
    }

    private suspend fun load(target: DayTarget) {
        if (day != null && !running) return
        if (status == DayStatus.NOT_SHARED) return
        if (askedAt?.let { now() - it in 0 until AGAIN_MILLIS } == true) return
        val stillRunning = target.date >= today()
        try {
            val loaded = backend.day(target.circleId, target.personId, target.date.toString(), zone().id)
            currentCoroutineContext().ensureActive()
            if (request.value?.target != target) return
            day = loaded
            seen[target] = loaded
            status = DayStatus.SHOWN
            message = null
            running = stillRunning
            addressesOwed = if (loaded.addressesPending) ADDRESS_TRIES else 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            if (request.value?.target != target) return
            if (e is ApiException && e.status == 403) {
                day = null
                seen -= target
                full = false
                status = DayStatus.NOT_SHARED
            } else {
                // What was there stays; nothing is tried again by itself.
                if (day == null) status = DayStatus.FAILED
                failed(e)
            }
        }
        askedAt = now()
    }

    private suspend fun addresses(target: DayTarget) {
        while (addressesOwed > 0 && request.value?.target == target) {
            addressesOwed--
            val reply = try {
                backend.addresses(target.circleId, target.personId, target.date.toString(), zone().id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addressesOwed = 0
                return
            }
            currentCoroutineContext().ensureActive()
            if (request.value?.target != target) return
            val found = reply.addresses.associate { it.from to it.address }
            day = day?.let { old ->
                old.copy(
                    segments = old.segments.map {
                        if (it.kind == "stay" && it.placeId == null) it.copy(address = found[it.from] ?: it.address) else it
                    },
                )
            }
            day?.let { seen[target] = it }
            if (!reply.pending) addressesOwed = 0
        }
    }
}
