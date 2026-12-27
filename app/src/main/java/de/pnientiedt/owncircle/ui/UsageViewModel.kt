package de.pnientiedt.owncircle.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.api.PersonUsageReply
import de.pnientiedt.owncircle.api.UsageReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

/** So long the values of the days are kept on the server. */
private const val MONTHS = 13L

/**
 * The statistics of a month and, opened, of a person in it. Loaded only while [watch] runs; what
 * failed is asked for again only on request.
 */
class UsageViewModel(private val backend: Backend, private val now: () -> Long) : ScreenModel() {
    private data class Month(val month: YearMonth, val round: Int)

    private data class Person(val id: String, val month: YearMonth, val round: Int)

    private fun thisMonth() = YearMonth.from(Instant.ofEpochMilli(now()).atZone(ZoneId.systemDefault()))

    private val wanted = MutableStateFlow(Month(thisMonth(), 0))
    private val wantedPerson = MutableStateFlow<Person?>(null)

    var month by mutableStateOf(wanted.value.month)
        private set
    var report by mutableStateOf<UsageReport?>(null)
        private set
    var failed by mutableStateOf(false)
        private set

    /** The person opened and, once loaded, their days. */
    var opened by mutableStateOf<String?>(null)
        private set
    var days by mutableStateOf<PersonUsageReply?>(null)
        private set
    var daysFailed by mutableStateOf(false)
        private set

    /** The months there are figures for, this one first. */
    val months: List<YearMonth> get() = (0 until MONTHS).map { thisMonth().minusMonths(it) }

    /** The day whose figures are the newest there can be; the server counts in UTC. */
    val yesterday: LocalDate get() = Instant.ofEpochMilli(now()).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1)

    /** The page is opened: the figures of this month, loaded anew. */
    fun open() = show(thisMonth())

    fun choose(next: YearMonth) {
        if (next != month && next in months) show(next)
    }

    private fun show(next: YearMonth) {
        month = next
        report = null
        failed = false
        message = null
        close()
        wanted.value = Month(next, wanted.value.round + 1)
    }

    fun retry() = show(month)

    fun toggle(personId: String) {
        if (opened == personId) return close()
        close()
        opened = personId
        wantedPerson.value = Person(personId, month, 0)
    }

    fun retryPerson() {
        daysFailed = false
        wantedPerson.value = wantedPerson.value?.let { it.copy(round = it.round + 1) }
    }

    private fun close() {
        opened = null
        days = null
        daysFailed = false
        wantedPerson.value = null
    }

    suspend fun watch(): Unit = coroutineScope {
        launch {
            wanted.collectLatest { asked ->
                if (report != null || failed) return@collectLatest
                val loaded = load { backend.usage(asked.month.toString()) }
                if (wanted.value != asked) return@collectLatest
                report = loaded
                failed = loaded == null
                // The page shows one person in full, the first to begin with.
                loaded?.people?.firstNotNullOfOrNull { it.personId }?.let(::toggle)
            }
        }
        launch {
            wantedPerson.collectLatest { asked ->
                if (asked == null || days != null || daysFailed) return@collectLatest
                val loaded = load { backend.personUsage(asked.id, asked.month.toString()) }
                if (wantedPerson.value != asked) return@collectLatest
                days = loaded
                daysFailed = loaded == null
            }
        }
    }

    /** null if it failed; the message says why. */
    private suspend fun <T> load(block: suspend () -> T): T? = try {
        val result = block()
        currentCoroutineContext().ensureActive()
        message = null
        result
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        failed(e)
        null
    }
}
