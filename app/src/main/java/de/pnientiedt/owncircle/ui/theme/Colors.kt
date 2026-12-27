package de.pnientiedt.owncircle.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** The named colours of the design system; screens use only these. */
@Immutable
data class OwnColors(
    val grund: Color,
    val flaeche: Color,
    val text: Color,
    val leise: Color,
    val aktion: Color,
    val aufAktion: Color,
    val link: Color,
    val linie: Color,
    val rand: Color,
    val veraltet: Color,
    val halt: Color,
    val spur: Color,
    val gefahr: Color,
    val meldungGrund: Color,
    val meldungText: Color,
    /** A switch that is on. */
    val an: Color,
    /** The border of an input field. */
    val feldRand: Color,
    /** The handle of a sheet. */
    val griff: Color,
    /** The track of a share in the statistics. */
    val balken: Color,
    /** The services in the bar of the costs, the dearest first. */
    val kosten: List<Color>,
    /** Text on a person colour. */
    val aufPerson: Color,
    private val persons: List<Color>,
    private val places: List<Color>,
    val dark: Boolean,
) {
    /** The same number gives the same colour in app and web app. */
    fun person(number: Int): Color = persons[Math.floorMod(number, persons.size)]

    fun place(number: Int): Color = places[Math.floorMod(number, places.size)]
}

private fun colors(vararg values: Long) = values.map { Color(0xFF000000 or it) }

val LightColors = OwnColors(
    grund = Color(0xFFEDF1F2),
    flaeche = Color(0xFFFFFFFF),
    text = Color(0xFF13202B),
    leise = Color(0xFF52616C),
    aktion = Color(0xFF13202B),
    aufAktion = Color(0xFFFFFFFF),
    link = Color(0xFF1F4FD8),
    linie = Color(0xFFDBE2E5),
    rand = Color(0xFF7A8B96),
    veraltet = Color(0xFF6B7A85),
    halt = Color(0xFF7D8F9B),
    spur = Color(0xFFDDE4E7),
    gefahr = Color(0xFFA8261B),
    meldungGrund = Color(0xFFFBE9E4),
    meldungText = Color(0xFF7A1D10),
    an = Color(0xFF0B7466),
    feldRand = Color(0xFF8A9AA4),
    griff = Color(0xFFC9D3D8),
    balken = Color(0xFFD3DCE0),
    kosten = colors(0x13202B, 0x47617A, 0x7E97AB, 0xBCCAD5),
    aufPerson = Color(0xFFFFFFFF),
    persons = colors(
        0x1F4FD8, 0xC2410C, 0xA21A6B, 0x5B6B00, 0x7A4B1E, 0x0A6A8A,
        0xB028D3, 0x671D9C, 0x1A5139, 0x3F4069, 0x925D68, 0x4801CD,
    ),
    places = colors(
        0x0B7466, 0x6C5BB5, 0x8A5A00, 0x9B3557, 0x3B6C8F, 0x123EB2,
        0x504511, 0x534BFB, 0x80027C, 0xC806AD, 0x8B18D3, 0x653E5C,
    ),
    dark = false,
)

val DarkColors = OwnColors(
    grund = Color(0xFF16222C),
    flaeche = Color(0xFF0F1922),
    text = Color(0xFFF1F5F7),
    leise = Color(0xFFA9B8C2),
    aktion = Color(0xFFF1F5F7),
    aufAktion = Color(0xFF13202B),
    link = Color(0xFF8FB0FF),
    linie = Color(0xFF263642),
    rand = Color(0xFF647784),
    veraltet = Color(0xFF93A5B1),
    halt = Color(0xFF7D8F9B),
    spur = Color(0xFF263642),
    gefahr = Color(0xFFFF9C8F),
    meldungGrund = Color(0xFF4A1C14),
    meldungText = Color(0xFFFFD0C7),
    an = Color(0xFF4FC3B0),
    feldRand = Color(0xFF647784),
    griff = Color(0xFF3A4C59),
    balken = Color(0xFF33454F),
    kosten = colors(0xF1F5F7, 0xB7C6D3, 0x7E97AB, 0x47617A),
    aufPerson = Color(0xFF0F1922),
    persons = colors(
        0x8FB0FF, 0xFF9A62, 0xF49AC9, 0xC3D25A, 0xD9B08C, 0x6CC9EA,
        0xBD72E7, 0xE0D2FD, 0x1CB657, 0xA18CC8, 0xD6778D, 0xB4C8EF,
    ),
    places = colors(
        0x4FC3B0, 0xAC9DF0, 0xE3B341, 0xF08CA6, 0x85B8DB, 0x54A5FC,
        0x98A20E, 0xBFB7E1, 0xF8B6FE, 0xB7899B, 0xF592FE, 0xD57CCE,
    ),
    dark = true,
)
