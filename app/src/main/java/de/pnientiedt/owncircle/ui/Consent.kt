package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.ui.parts.MainButton
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

/** The question whether others may see one's history, asked once per opening until it is answered. */
class ConsentViewModel(private val backend: Backend) : ScreenModel() {
    var asking by mutableStateOf(false)
        private set
    private var known = false

    /** Each time the app comes to the front, until the backend has answered once. */
    suspend fun check() {
        if (known) return
        val me = try {
            backend.me()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
        known = true
        asking = me.consent == null
    }

    suspend fun agree() = attempt {
        backend.consent(true)
        asking = false
    }

    /** It goes on in any case; if the "no" cannot be stored, the next opening asks again. */
    suspend fun notNow() {
        asking = false
        attempt { backend.consent(false) }
    }
}

/**
 * The notice as designed, on a white ground up to the edges of the screen. It keeps clear of the
 * bars of the system itself.
 */
@Composable
fun ConsentScreen(model: ConsentViewModel, signIn: (SignInMethod) -> Unit) {
    val colors = LocalOwnColors.current
    Surface(Modifier.fillMaxSize(), color = colors.flaeche) {
        BoxWithConstraints(
            // Where the bars of the system are higher than the space of the design, they count.
            Modifier.windowInsetsPadding(
                WindowInsets.safeDrawing.union(WindowInsets(left = 24.dp, top = 48.dp, right = 24.dp, bottom = 28.dp)),
            ),
        ) {
            // The answers stand at the bottom; with more text than room all of it scrolls.
            Column(
                Modifier.verticalScroll(rememberScrollState()).fillMaxWidth().heightIn(min = maxHeight),
                Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    DayRing(Modifier.size(120.dp).testTag("consentRing"))
                    Text(
                        stringResource(R.string.consent_title),
                        // First and last line as high as the others: the font's own line is higher.
                        Modifier.layout { measurable, constraints ->
                            val title = measurable.measure(constraints)
                            val above = ((FONT_LINE - TITLE_LINE) * TITLE_SIZE).sp.toPx().roundToInt()
                            layout(title.width, title.height - above) { title.place(0, -above / 2) }
                        },
                        style = OwnType.zahl.copy(
                            lineHeight = TITLE_LINE.em,
                            letterSpacing = (-0.03).em,
                            lineBreak = LineBreak.Heading,
                        ),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        Point(R.drawable.ic_clock, R.string.consent_history_title, R.string.consent_history)
                        Point(R.drawable.ic_bell, R.string.consent_alerts_title, R.string.consent_alerts)
                        Point(R.drawable.ic_bars, R.string.consent_stats_title, R.string.consent_stats)
                    }
                    Text(
                        stringResource(R.string.consent_without),
                        style = OwnType.text.copy(fontSize = 14.sp, lineHeight = 1.35.em),
                        color = colors.leise,
                    )
                }
                Column(Modifier.padding(top = 22.dp), Arrangement.spacedBy(6.dp)) {
                    Message(model, signIn)
                    MainButton(stringResource(R.string.consent), enabled = !model.busy) { model.act { model.agree() } }
                    TextButton(
                        { model.act { model.notNow() } },
                        Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        enabled = !model.busy,
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.text),
                    ) { Text(stringResource(R.string.not_now), style = OwnType.knopf) }
                }
            }
        }
    }
}

private const val TITLE_SIZE = 32f // of OwnType.zahl
private const val TITLE_LINE = 1.1f
private const val FONT_LINE = 1.333f // what Red Hat takes by itself

@Composable
private fun Point(icon: Int, title: Int, text: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(painterResource(icon), null, Modifier.size(24.dp))
        Column {
            Text(stringResource(title), style = OwnType.knopf.copy(lineHeight = 1.35.em))
            Text(stringResource(text), style = OwnType.text.copy(lineHeight = 1.35.em), color = LocalOwnColors.current.leise)
        }
    }
}

/** A day as ring: two stays with the ways between them. */
@Composable
private fun DayRing(modifier: Modifier) {
    val colors = LocalOwnColors.current
    val way = colors.person(0)
    // Start and length in degrees, clockwise from the right, and the width on a grid of 200.
    val parts = listOf(
        Part(-88.5f, 120f, 14f, colors.place(0)),
        Part(33f, 6f, 5f, way),
        Part(40.5f, 120f, 14f, colors.place(1)),
        Part(162f, 12f, 5f, way),
        Part(177f, 91.5f, 14f, colors.place(0)),
    )
    Canvas(modifier) {
        val unit = size.width / 200f
        parts.forEach {
            drawArc(
                it.color, it.from, it.sweep, false,
                Offset(20 * unit, 20 * unit), Size(160 * unit, 160 * unit), style = Stroke(it.width * unit),
            )
        }
    }
}

private class Part(val from: Float, val sweep: Float, val width: Float, val color: Color)
