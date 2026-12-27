package de.pnientiedt.owncircle.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

val LocalOwnColors = staticCompositionLocalOf { LightColors }

/** `klein`, `mittel`, `gross` and `blatt` of the design system. */
private val OwnShapes = Shapes(
    extraSmall = RoundedCornerShape(14.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun OwnTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val c = if (dark) DarkColors else LightColors
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = c.aktion, onPrimary = c.aufAktion,
        primaryContainer = c.spur, onPrimaryContainer = c.text,
        secondary = c.aktion, onSecondary = c.aufAktion,
        secondaryContainer = c.spur, onSecondaryContainer = c.text,
        tertiary = c.link,
        background = c.grund, onBackground = c.text,
        surface = c.grund, onSurface = c.text,
        // Not the colour of the areas: Material writes on a "variant" in grey.
        surfaceVariant = c.spur, onSurfaceVariant = c.leise,
        surfaceContainerLowest = c.flaeche, surfaceContainerLow = c.flaeche, surfaceContainer = c.flaeche,
        surfaceContainerHigh = c.flaeche, surfaceContainerHighest = c.flaeche,
        outline = c.rand, outlineVariant = c.linie,
        error = c.gefahr, errorContainer = c.meldungGrund, onErrorContainer = c.meldungText,
    )
    CompositionLocalProvider(LocalOwnColors provides c) {
        MaterialTheme(scheme, OwnShapes, Typography, content)
    }
}
