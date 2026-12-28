package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.api.CircleUsage
import de.pnientiedt.owncircle.api.DayCalls
import de.pnientiedt.owncircle.api.PersonUsage
import de.pnientiedt.owncircle.api.UsageReport
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.ui.parts.Card
import de.pnientiedt.owncircle.ui.parts.CardLine
import de.pnientiedt.owncircle.ui.parts.ChoiceRow
import de.pnientiedt.owncircle.ui.parts.OwnSheet
import de.pnientiedt.owncircle.ui.parts.PageHeader
import de.pnientiedt.owncircle.ui.parts.PersonRing
import de.pnientiedt.owncircle.ui.parts.SideButton
import de.pnientiedt.owncircle.ui.parts.TextAction
import de.pnientiedt.owncircle.ui.theme.Display
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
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

/** What the calls of a person were for. */
data class CallSplit(val positions: Long, val map: Long, val management: Long)

/** Positions reported; what the map and the history ask for; everything else. */
fun split(days: List<DayCalls>): CallSplit {
    var positions = 0L
    var map = 0L
    var management = 0L
    days.forEach { day ->
        day.byRoute.forEach { (route, count) ->
            when {
                route == "POST /v1/positions" -> positions += count
                listOf("/state", "/live", "/today", "/days/").any { it in route } -> map += count
                else -> management += count
            }
        }
    }
    return CallSplit(positions, map, management)
}

/** [colorOf] a person as far as a circle says it; others get one by their place in the list. */
@Composable
fun UsageScreen(
    model: UsageViewModel,
    back: () -> Unit,
    signIn: (SignInMethod) -> Unit = {},
    colorOf: (String) -> Int? = { null },
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(model, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { model.watch() }
    }
    val locale = LocalContext.current.textLocale()
    val report = model.report
    PageList(12.dp) {
        item("head") { PageHeader(stringResource(R.string.usage), action = { MonthField(model, locale) }, back = back) }
        if (model.message != null) item("message") { NoticeMessage(model, signIn) }
        if (report == null) {
            item("loading") {
                if (model.failed) {
                    SideButton(stringResource(R.string.retry)) { model.retry() }
                } else {
                    Text(stringResource(R.string.loading), Modifier.padding(horizontal = 4.dp))
                }
            }
            return@PageList
        }
        item("costs") { Costs(model, report, locale) }
        if (report.people.isEmpty()) {
            item("empty") {
                Card { Text(stringResource(R.string.usage_empty), Modifier.padding(vertical = 14.dp), style = OwnType.text) }
            }
            return@PageList
        }
        item("people") { People(model, report, locale, colorOf) }
        item("circles") { Circles(report, locale) }
    }
}

private fun monthName(month: YearMonth, current: YearMonth, locale: Locale): String =
    DateTimeFormatter.ofPattern(if (month.year == current.year) "LLLL" else "LLLL yyyy", locale).format(month)

/** The month shown, as white field; a tap offers the others. */
@Composable
private fun MonthField(model: UsageViewModel, locale: Locale) {
    var choosing by remember { mutableStateOf(false) }
    val current = model.months.first()
    Surface(
        { choosing = true },
        Modifier.heightIn(min = 44.dp).testTag("month"),
        shape = RoundedCornerShape(50),
        color = LocalOwnColors.current.flaeche,
    ) {
        Row(
            Modifier.heightIn(min = 44.dp).padding(horizontal = 14.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Text(monthName(model.month, current, locale), style = OwnType.knopf.copy(fontSize = 14.sp))
            Icon(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(16.dp))
        }
    }
    if (choosing) {
        OwnSheet({ choosing = false }) {
            model.months.forEach { month ->
                ChoiceRow(monthName(month, current, locale), month == model.month) {
                    choosing = false
                    model.choose(month)
                }
            }
        }
    }
}

private fun dayMonth(day: String, locale: Locale): String =
    DateTimeFormatter.ofPattern(if (locale.language == "de") "dd.MM." else "d MMM", locale).format(LocalDate.parse(day))

private fun axisDay(day: LocalDate, locale: Locale): String =
    DateTimeFormatter.ofPattern(if (locale.language == "de") "d. MMM" else "d MMM", locale).format(day)

@Composable
private fun calls(count: Long, locale: Locale) =
    stringResource(R.string.usage_calls, NumberFormat.getIntegerInstance(locale).format(count))

@Composable
private fun quiet(size: Int = 13) = OwnType.klein.copy(
    fontSize = size.sp,
    lineHeight = 1.35.em,
    fontWeight = FontWeight.Normal,
    color = LocalOwnColors.current.leise,
)

@Composable
private fun CardTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = OwnType.abschnitt.copy(fontSize = 17.sp, lineHeight = 1.35.em))

@Composable
private fun Costs(model: UsageViewModel, report: UsageReport, locale: Locale) {
    val colors = LocalOwnColors.current
    Card(padding = PaddingValues(18.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(
                stringResource(R.string.usage_costs),
                Modifier.weight(1f),
                style = quiet().copy(fontWeight = FontWeight.SemiBold),
            )
            report.until?.let {
                Text(
                    if (it == model.yesterday.toString()) {
                        stringResource(R.string.usage_as_of_yesterday)
                    } else {
                        stringResource(R.string.usage_as_of, dayMonth(it, locale))
                    },
                    style = quiet(),
                )
            }
        }
        val costs = report.costs
        if (costs == null) {
            Text(stringResource(R.string.usage_no_costs), Modifier.padding(top = 8.dp), style = OwnType.text)
            return@Card
        }
        Text(
            money(costs.totalMicros, locale),
            // As high as in the design: for a single line the font keeps its own, higher line.
            Modifier.height(with(LocalDensity.current) { (48 * 1.15f).sp.toDp() })
                .wrapContentHeight(unbounded = true),
            fontFamily = Display,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 48.sp,
            lineHeight = 1.15.em,
            letterSpacing = (-0.04).em,
        )
        val sorted = costs.services.sortedByDescending { it.micros }
        val others = stringResource(R.string.usage_others)
        val shown = if (sorted.size > SERVICES + 1) {
            sorted.take(SERVICES).map { it.name to it.micros } + (others to sorted.drop(SERVICES).sumOf { it.micros })
        } else {
            sorted.map { it.name to it.micros }
        }
        Row(
            Modifier.padding(top = 10.dp, bottom = 12.dp).fillMaxWidth().height(12.dp),
            Arrangement.spacedBy(3.dp),
        ) {
            shown.forEachIndexed { index, (_, micros) ->
                if (micros > 0) {
                    Box(
                        Modifier.weight(micros.toFloat()).fillMaxHeight()
                            .background(colors.kosten[index % colors.kosten.size], RoundedCornerShape(3.dp)),
                    )
                }
            }
        }
        // Two beside each other, with large text one below the other.
        val beside = if (LocalDensity.current.fontScale > LARGE_TEXT) 1 else 2
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            shown.withIndex().chunked(beside).forEach { line ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp)) {
                    line.forEach { (index, service) ->
                        Service(
                            colors.kosten[index % colors.kosten.size],
                            service.first,
                            money(service.second, locale),
                            Modifier.weight(1f),
                        )
                    }
                    if (line.size < beside) Box(Modifier.weight(1f))
                }
            }
        }
    }
}

/** An entry of the legend below the bar of the costs. */
@Composable
private fun Service(color: Color, name: String, amount: String, modifier: Modifier) {
    val style = OwnType.text.copy(fontSize = 14.sp, lineHeight = 1.35.em)
    Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, RoundedCornerShape(3.dp)))
        Text(name, Modifier.weight(1f), style = style)
        Text(amount, style = style.copy(fontWeight = FontWeight.Bold))
    }
}

@Composable
private fun People(model: UsageViewModel, report: UsageReport, locale: Locale, colorOf: (String) -> Int?) {
    Card(padding = PaddingValues(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 16.dp)) {
        CardTitle(stringResource(R.string.usage_users), Modifier.padding(start = 10.dp, end = 10.dp, bottom = 6.dp))
        var chosen: Pair<PersonUsage, Int>? = null
        report.people.forEachIndexed { index, person ->
            val color = person.personId?.let(colorOf) ?: index
            if (person.personId != null && person.personId == model.opened) chosen = person to color
            Person(model, person, color, report.costs != null, locale)
        }
        val open = chosen
        if (open != null) {
            Days(model, report, open.first, open.second, locale)
        } else {
            // Nobody chosen, for instance with only deleted accounts: the sums of all of them.
            OpenCalls(report, report.people, emptyList(), locale, Modifier.padding(horizontal = 10.dp))
        }
    }
}

@Composable
private fun name(person: PersonUsage) = person.name ?: stringResource(R.string.usage_deleted)

@Composable
private fun Person(model: UsageViewModel, person: PersonUsage, color: Int, costs: Boolean, locale: Locale) {
    val colors = LocalOwnColors.current
    val id = person.personId
    val name = name(person)
    val chosen = id != null && model.opened == id
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (chosen) colors.grund else Color.Transparent)
            .then(if (id == null) Modifier else Modifier.selectable(chosen, role = Role.Button) { model.toggle(id) })
            .padding(10.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Box(Modifier.clearAndSetSemantics {}) {
            PersonRing(name, color, if (id == null) PersonState.OFF else PersonState.PLACE, "", size = 44.dp)
        }
        Column(Modifier.weight(1f)) {
            val line = OwnType.knopf.copy(fontSize = 16.sp, lineHeight = 1.35.em)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Text(name, Modifier.weight(1f), style = line)
                if (costs) Text(money(person.costMicros, locale), style = line)
            }
            Box(
                Modifier.padding(top = 6.dp, bottom = 4.dp).fillMaxWidth().height(6.dp)
                    .background(colors.balken, RoundedCornerShape(3.dp)),
            ) {
                Box(
                    Modifier.fillMaxWidth(person.share.toFloat().coerceIn(0f, 1f)).fillMaxHeight()
                        .background(colors.person(color), RoundedCornerShape(3.dp)),
                )
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(calls(person.calls, locale), style = quiet())
                Text(percent(person.share, locale), style = quiet())
            }
        }
    }
}

/** The calls of the chosen person per day, and below what they were for. */
@Composable
private fun Days(model: UsageViewModel, report: UsageReport, person: PersonUsage, color: Int, locale: Locale) {
    val colors = LocalOwnColors.current
    val days = model.days
    var details by remember { mutableStateOf(false) }
    Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 12.dp)) {
        // Here, so that it stays open when the days arrive meanwhile.
        if (details) Details(report, listOf(person), days?.days.orEmpty(), locale) { details = false }
        if (days == null) {
            if (model.daysFailed) {
                SideButton(stringResource(R.string.retry)) { model.retryPerson() }
            } else {
                Text(stringResource(R.string.loading), style = quiet())
            }
            TextAction(stringResource(R.string.usage_split_open), R.drawable.ic_bars) { details = true }
            return@Column
        }
        Text(
            stringResource(R.string.usage_per_day, name(person)),
            style = OwnType.klein.copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.35.em),
        )
        // Also days without calls need their room on the axis.
        val calls = days.days.associate { it.date to it.calls }
        val last = (calls.keys + listOfNotNull(report.until?.takeIf { it.startsWith(model.month.toString()) }))
            .maxOrNull()
        if (last != null) {
            val axis = generateSequence(model.month.atDay(1)) { it.plusDays(1) }.takeWhile { it.toString() <= last }.toList()
            val highest = calls.values.maxOrNull()?.coerceAtLeast(1) ?: 1
            Row(Modifier.padding(top = 8.dp).fillMaxWidth().height(75.dp), Arrangement.spacedBy(4.dp), Alignment.Bottom) {
                axis.forEach {
                    val share = (calls[it.toString()] ?: 0).toFloat() / highest
                    Box(
                        Modifier.weight(1f).fillMaxHeight(share)
                            .background(colors.person(color), RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.feldRand))
            Row(Modifier.padding(top = 4.dp).fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(axisDay(axis.first(), locale), style = quiet(12))
                Text(axisDay(axis.last(), locale), style = quiet(12))
            }
        }
        val number = NumberFormat.getIntegerInstance(locale)
        val what = split(days.days)
        Text(
            stringResource(
                R.string.usage_split,
                number.format(what.positions), number.format(what.map), number.format(what.management),
            ),
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = stringResource(R.string.usage_split_open), role = Role.Button) { details = true }
                .padding(top = 8.dp),
            style = quiet(),
        )
    }
}

/** Opens [Details] where there is no split to tap. */
@Composable
private fun OpenCalls(
    report: UsageReport,
    people: List<PersonUsage>,
    days: List<DayCalls>,
    locale: Locale,
    modifier: Modifier = Modifier,
) {
    var details by remember { mutableStateOf(false) }
    TextAction(stringResource(R.string.usage_split_open), R.drawable.ic_bars, modifier) { details = true }
    if (details) Details(report, people, days, locale) { details = false }
}

/** Every kind of call, the sums of each of [people] and how the costs are shared. */
@Composable
private fun Details(
    report: UsageReport,
    people: List<PersonUsage>,
    days: List<DayCalls>,
    locale: Locale,
    close: () -> Unit,
) {
    val number = NumberFormat.getIntegerInstance(locale)
    OwnSheet(close) {
        val title = people.singleOrNull()?.let { stringResource(R.string.usage_per_day, name(it)) }
        CardTitle(title ?: stringResource(R.string.usage_users), Modifier.padding(bottom = 8.dp))
        val routes = LinkedHashMap<String, Long>()
        days.forEach { day -> day.byRoute.forEach { (route, count) -> routes.merge(route, count, Long::plus) } }
        routes.entries.sortedByDescending { it.value }.forEach {
            Text("${it.key}: ${number.format(it.value)}", style = OwnType.text)
        }
        people.forEach { person ->
            if (people.size > 1) Text(name(person), Modifier.padding(top = 12.dp), style = OwnType.knopf)
            Text(
                stringResource(
                    R.string.usage_person_sums,
                    number.format(person.positions), number.format(person.pushes), number.format(person.messages),
                ),
                Modifier.padding(top = if (people.size > 1) 0.dp else 12.dp),
                style = quiet(),
            )
            person.lastActive?.let {
                Text(stringResource(R.string.usage_last_active, dayMonth(it, locale)), style = quiet())
            }
        }
        Text(
            listOf(
                stringResource(R.string.usage_footnote),
                stringResource(R.string.usage_adapters, number.format(report.adapters.sumOf { it.calls })),
                stringResource(R.string.usage_unassigned, number.format(report.unassigned)),
            ).joinToString(" "),
            Modifier.padding(top = 12.dp),
            style = quiet(),
        )
    }
}

@Composable
private fun Circles(report: UsageReport, locale: Locale) {
    Card(padding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
        CardTitle(stringResource(R.string.usage_circles))
        report.circles.forEachIndexed { index, circle ->
            if (index > 0) CardLine()
            Circle(circle, report.costs != null, locale)
        }
    }
}

@Composable
private fun Circle(circle: CircleUsage, costs: Boolean, locale: Locale) {
    val owner = stringResource(R.string.usage_creator, circle.owner)
    // With large text what it cost goes below, so that the names keep their line.
    val below = LocalDensity.current.fontScale > LARGE_TEXT
    val amounts: @Composable () -> Unit = {
        Column(horizontalAlignment = if (below) Alignment.Start else Alignment.End) {
            if (costs) {
                Text(money(circle.costMicros, locale), style = OwnType.knopf.copy(lineHeight = 1.35.em))
            }
            Text(calls(circle.calls, locale), style = quiet())
        }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp),
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_circle), null, Modifier.size(28.dp))
        Column(Modifier.weight(1f)) {
            Text(circle.name, style = OwnType.text.copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.35.em))
            Text(circle.members.joinToString { if (it == circle.owner) owner else it }, style = quiet())
            if (below) amounts()
        }
        if (!below) amounts()
    }
}
