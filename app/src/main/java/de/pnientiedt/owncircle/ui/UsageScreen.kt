package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.api.PersonUsage
import de.pnientiedt.owncircle.api.UsageReport
import de.pnientiedt.owncircle.ui.parts.SideButton
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The dearest services one by one, the rest together. */
private const val SERVICES = 3

private fun dollars(value: Double, locale: Locale): String {
    val number = NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }.format(value)
    return if (locale.language == "de") "$number $" else "$$number"
}

/** Below a cent it would read as nothing. */
fun money(micros: Long, locale: Locale): String =
    if (micros in 1..9_999) "< ${dollars(0.01, locale)}" else dollars(micros / 1_000_000.0, locale)

fun percent(share: Double, locale: Locale): String =
    "${Math.round(share * 100)}${if (locale.language == "de") " " else ""}%"

@Composable
fun UsageScreen(model: UsageViewModel, back: () -> Unit, signIn: (SignInMethod) -> Unit = {}) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(model, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.watch() }
    }
    val locale = LocalContext.current.textLocale()
    val colors = LocalOwnColors.current
    val report = model.report
    ScreenList {
        item("head") {
            Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(back, Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                }
                Text(stringResource(R.string.usage), style = OwnType.abschnitt)
            }
        }
        item("month") {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                IconButton({ model.step(-1) }, Modifier.size(48.dp), enabled = !model.earliest) {
                    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.usage_previous_month))
                }
                Text(
                    DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(model.month),
                    Modifier.weight(1f), style = OwnType.zeile, textAlign = TextAlign.Center,
                )
                IconButton({ model.step(1) }, Modifier.size(48.dp), enabled = !model.latest) {
                    Icon(painterResource(R.drawable.ic_forward), stringResource(R.string.usage_next_month))
                }
            }
        }
        if (model.message != null) item("message") { Message(model, signIn) }
        if (report == null) {
            item("loading") {
                if (model.failed) {
                    SideButton(stringResource(R.string.retry)) { model.retry() }
                } else {
                    Text(stringResource(R.string.loading))
                }
            }
            return@ScreenList
        }
        report.until?.let { until ->
            item("until") {
                Text(stringResource(R.string.usage_as_of, dayMonth(until, locale)), color = colors.leise)
            }
        }
        item("costs") { Costs(report, locale) }
        if (report.people.isEmpty()) {
            item("empty") { Text(stringResource(R.string.usage_empty)) }
            return@ScreenList
        }
        item("people") { Text(stringResource(R.string.usage_users), style = OwnType.abschnitt) }
        report.people.forEach { person ->
            item("person-${person.personId}") { Person(model, person, report.costs != null, locale) }
        }
        item("circles") { Text(stringResource(R.string.usage_circles), style = OwnType.abschnitt) }
        report.circles.forEach { circle ->
            item("circle-${circle.id}") {
                val owner = stringResource(R.string.usage_creator, circle.owner)
                Card {
                    Line(circle.name, if (report.costs != null) money(circle.costMicros, locale) else null)
                    Text(circle.members.joinToString { if (it == circle.owner) owner else it }, style = OwnType.klein)
                    Text(calls(circle.calls, locale), style = OwnType.klein, color = colors.leise)
                }
            }
        }
        item("footnote") {
            val number = NumberFormat.getIntegerInstance(locale)
            Text(
                listOf(
                    stringResource(R.string.usage_footnote),
                    stringResource(R.string.usage_adapters, number.format(report.adapters.sumOf { it.calls })),
                    stringResource(R.string.usage_unassigned, number.format(report.unassigned)),
                ).joinToString(" "),
                Modifier.padding(bottom = 16.dp),
                style = OwnType.klein,
                color = colors.leise,
            )
        }
    }
}

private fun dayMonth(day: String, locale: Locale): String =
    DateTimeFormatter.ofPattern(if (locale.language == "de") "dd.MM." else "d MMM", locale).format(LocalDate.parse(day))

@Composable
private fun calls(count: Long, locale: Locale) =
    stringResource(R.string.usage_calls, NumberFormat.getIntegerInstance(locale).format(count))

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = LocalOwnColors.current.flaeche) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable
private fun Line(left: String, right: String?) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Text(left, Modifier.weight(1f), style = OwnType.zeile)
        if (right != null) Text(right, style = OwnType.zeile)
    }
}

/** A share of the whole width. */
@Composable
private fun Bar(share: Double) {
    Box(Modifier.fillMaxWidth().height(8.dp).background(LocalOwnColors.current.spur, MaterialTheme.shapes.small)) {
        Box(
            Modifier.fillMaxWidth(share.toFloat().coerceIn(0f, 1f)).fillMaxHeight()
                .background(LocalOwnColors.current.aktion, MaterialTheme.shapes.small),
        )
    }
}

@Composable
private fun Costs(report: UsageReport, locale: Locale) {
    val colors = LocalOwnColors.current
    Card {
        Text(stringResource(R.string.usage_costs), style = OwnType.abschnitt)
        val costs = report.costs
        if (costs == null) {
            Text(stringResource(R.string.usage_no_costs))
            return@Card
        }
        Text(money(costs.totalMicros, locale), style = OwnType.zahl)
        val sorted = costs.services.sortedByDescending { it.micros }
        val others = stringResource(R.string.usage_others)
        val shown = if (sorted.size > SERVICES + 1) {
            sorted.take(SERVICES).map { it.name to it.micros } + (others to sorted.drop(SERVICES).sumOf { it.micros })
        } else {
            sorted.map { it.name to it.micros }
        }
        shown.forEach { (name, micros) ->
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(name, color = colors.leise)
                Text(money(micros, locale))
            }
        }
    }
}

@Composable
private fun Person(model: UsageViewModel, person: PersonUsage, costs: Boolean, locale: Locale) {
    val colors = LocalOwnColors.current
    val id = person.personId
    val name = person.name ?: stringResource(R.string.usage_deleted)
    Card(
        if (id == null) Modifier else Modifier.clickable(role = Role.Button) { model.toggle(id) },
    ) {
        Line(name, if (costs) money(person.costMicros, locale) else null)
        Bar(person.share)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(calls(person.calls, locale), style = OwnType.klein, color = colors.leise)
            Text(percent(person.share, locale), style = OwnType.klein, color = colors.leise)
        }
        if (id != null && model.opened == id) Days(model, person, name, locale)
    }
}

@Composable
private fun Days(model: UsageViewModel, person: PersonUsage, name: String, locale: Locale) {
    val colors = LocalOwnColors.current
    val days = model.days
    if (days == null) {
        if (model.daysFailed) {
            SideButton(stringResource(R.string.retry)) { model.retryPerson() }
        } else {
            Text(stringResource(R.string.loading))
        }
        return
    }
    val number = NumberFormat.getIntegerInstance(locale)
    Text(stringResource(R.string.usage_per_day, name), style = OwnType.knopf)
    // Also days without calls need their room on the axis.
    val calls = days.days.associate { it.date to it.calls }
    val last = (calls.keys + listOfNotNull(model.report?.until?.takeIf { it.startsWith(model.month.toString()) }))
        .maxOrNull()
    if (last != null) {
        val axis = generateSequence(model.month.atDay(1)) { it.plusDays(1) }.takeWhile { it.toString() <= last }.toList()
        val highest = calls.values.maxOrNull()?.coerceAtLeast(1) ?: 1
        Row(Modifier.fillMaxWidth().height(64.dp), Arrangement.spacedBy(2.dp), Alignment.Bottom) {
            axis.forEach {
                val share = (calls[it.toString()] ?: 0).toFloat() / highest
                Box(Modifier.weight(1f).fillMaxHeight(share).background(colors.aktion, MaterialTheme.shapes.small))
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(dayMonth(axis.first().toString(), locale), style = OwnType.menue, color = colors.leise)
            Text(dayMonth(axis.last().toString(), locale), style = OwnType.menue, color = colors.leise)
        }
    }
    val routes = LinkedHashMap<String, Long>()
    days.days.forEach { day -> day.byRoute.forEach { (route, count) -> routes.merge(route, count, Long::plus) } }
    routes.entries.sortedByDescending { it.value }.forEach {
        Text("${it.key}: ${number.format(it.value)}", style = OwnType.klein)
    }
    Text(
        stringResource(
            R.string.usage_person_sums,
            number.format(person.positions), number.format(person.pushes), number.format(person.messages),
        ),
        style = OwnType.klein,
        color = colors.leise,
    )
    person.lastActive?.let {
        Text(stringResource(R.string.usage_last_active, dayMonth(it, locale)), style = OwnType.klein, color = colors.leise)
    }
}
