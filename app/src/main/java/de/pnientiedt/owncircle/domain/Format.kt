package de.pnientiedt.owncircle.domain

import java.text.BreakIterator
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/** The first whole character (an emoji stays one), in capitals. */
fun initial(name: String): String {
    val text = name.trim()
    if (text.isEmpty()) return "?"
    val boundaries = BreakIterator.getCharacterInstance()
    boundaries.setText(text)
    return text.substring(0, boundaries.next()).uppercase()
}

fun distance(meters: Int, locale: Locale): String {
    if (meters < 1000) return "$meters m"
    val number = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }
    return "${number.format((meters / 100.0).roundToInt() / 10.0)} km"
}
