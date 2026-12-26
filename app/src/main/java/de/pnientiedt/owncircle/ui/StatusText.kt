package de.pnientiedt.owncircle.ui

import android.content.Context
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.domain.distance
import de.pnientiedt.owncircle.domain.personState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val DAY_MILLIS = 24 * 60 * 60_000L

/** The language the texts are in, so that numbers and times match them. */
fun Context.textLocale(): Locale = if (getString(R.string.language_tag) == "de") {
    Locale.GERMANY
} else {
    resources.configuration.locales[0].takeIf { it.language == "en" } ?: Locale.UK
}

/** German in 24 hours, English the way the phone is set. */
fun clockText(context: Context, at: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val locale = context.textLocale()
    val full = locale.language == "de" || android.text.format.DateFormat.is24HourFormat(context)
    return DateTimeFormatter.ofPattern(if (full) "HH:mm" else "h:mm a", locale)
        .format(Instant.ofEpochMilli(at).atZone(zone))
}

/** With the date once it is more than a day ago. */
private fun sinceText(context: Context, at: Long, now: Long, zone: ZoneId): String {
    val time = clockText(context, at, zone)
    if (now - at <= DAY_MILLIS) return time
    val locale = context.textLocale()
    val date = DateTimeFormatter.ofPattern(if (locale.language == "de") "dd.MM." else "d MMM", locale)
        .format(Instant.ofEpochMilli(at).atZone(zone))
    return "$date, $time"
}

fun statusText(context: Context, member: MemberState, now: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    when (personState(member, now)) {
        PersonState.OFF -> context.getString(R.string.state_off)
        PersonState.STALE -> member.lastSeen
            ?.let { context.getString(R.string.state_stale, sinceText(context, it, now, zone)) }
            ?: context.getString(R.string.state_never)
        PersonState.PLACE -> member.placeSince
            ?.let { context.getString(R.string.state_place, member.place, sinceText(context, it, now, zone)) }
            ?: member.place.orEmpty()
        PersonState.MOVING -> member.distanceHome
            ?.let { context.getString(R.string.state_moving_home, distance(it, context.textLocale())) }
            ?: context.getString(R.string.state_moving)
    }
