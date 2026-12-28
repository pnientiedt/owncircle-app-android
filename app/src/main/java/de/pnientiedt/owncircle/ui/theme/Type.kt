@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package de.pnientiedt.owncircle.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.pnientiedt.owncircle.R

// One variable font per family; its licence lies in assets/licenses.
private fun family(resource: Int, vararg weights: Int) = FontFamily(
    weights.map {
        Font(resource, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    },
)

val Display = family(R.font.red_hat_display, 600, 700, 800)
val Body = family(R.font.red_hat_text, 400, 500, 600, 700)

private fun style(family: FontFamily, size: Int, line: Int, weight: Int) =
    TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight))

object OwnType {
    val zahl = style(Display, 32, 36, 800)
    val titel = style(Display, 26, 32, 800).copy(letterSpacing = (-0.02).em)
    val abschnitt = style(Display, 20, 26, 700)
    val zeile = style(Body, 17, 23, 600)
    val eingabe = style(Body, 16, 22, 500)
    val text = style(Body, 15, 21, 400)
    val knopf = style(Body, 15, 21, 700)
    val klein = style(Body, 13, 18, 500)
    val menue = style(Body, 12, 16, 500)
}

/** The heading and the words of the pages before the app. */
val EntryTitle = OwnType.zahl.copy(lineHeight = 1.35.em, letterSpacing = (-0.03).em, lineBreak = LineBreak.Heading)
val EntryText = OwnType.text.copy(lineHeight = 1.35.em)

val Typography = Typography(
    headlineMedium = OwnType.zahl,
    headlineSmall = OwnType.titel,
    titleLarge = OwnType.titel,
    titleMedium = OwnType.abschnitt,
    titleSmall = OwnType.zeile,
    bodyLarge = OwnType.eingabe,
    bodyMedium = OwnType.text,
    bodySmall = OwnType.klein,
    labelLarge = OwnType.knopf,
    labelMedium = OwnType.menue,
    labelSmall = OwnType.menue,
)
