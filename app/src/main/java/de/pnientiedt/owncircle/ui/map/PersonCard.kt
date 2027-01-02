package de.pnientiedt.owncircle.ui.map

import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.domain.personState
import de.pnientiedt.owncircle.ui.parts.PersonRing
import de.pnientiedt.owncircle.ui.statusText
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import kotlin.math.roundToInt

/** Older or rougher than this the card says so; a place can be made there all the same. */
private const val OLD_MILLIS = 15 * 60_000L
private const val ROUGH_METERS = 100f

/** The tapped person, in the place of the list until closed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PersonCard(
    member: MemberState,
    color: Int,
    now: Long,
    history: Boolean,
    close: () -> Unit,
    openDay: () -> Unit,
    createHere: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalOwnColors.current
    val status = statusText(LocalContext.current, member, now)
    val small = OwnType.klein.copy(fontWeight = FontWeight.Normal)
    val old = member.lastSeen?.let { now - it > OLD_MILLIS } == true
    val rough = member.accuracy?.let { it > ROUGH_METERS } == true
    val hint = when {
        old && rough -> R.string.hint_both
        old -> R.string.hint_old
        rough -> R.string.hint_rough
        else -> null
    }
    Surface(
        modifier.fillMaxWidth().testTag("personCard").semantics { paneTitle = member.name },
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = colors.flaeche,
        shadowElevation = 8.dp,
    ) {
        Column(
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp),
            Arrangement.spacedBy(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                PersonRing(
                    member.name, color, personState(member, now), "${member.name}, $status",
                    heading = member.heading?.toFloat(),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        member.name, style = small.copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.35.em),
                        color = colors.leise,
                    )
                    Text(status, style = OwnType.abschnitt.copy(lineHeight = 25.sp, letterSpacing = (-0.01).em))
                    val meta = listOfNotNull(
                        member.lastSeen?.let { ageText(now - it) },
                        member.accuracy?.let { stringResource(R.string.accurate_to, it.roundToInt()) },
                    )
                    Text(
                        meta.joinToString(" · "), Modifier.padding(top = 2.dp),
                        style = small.copy(lineHeight = 1.35.em), color = colors.leise,
                    )
                }
                // As drawn, the button reaches 12 into the padding above and beside it.
                IconButton(
                    close,
                    Modifier.align(Alignment.Top).layout { measurable, constraints ->
                        val button = measurable.measure(constraints)
                        val out = 12.dp.roundToPx()
                        layout(button.width - out, button.height - out) { button.place(0, -out) }
                    }.size(48.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_close), stringResource(R.string.close), Modifier.size(20.dp),
                        tint = colors.leise,
                    )
                }
            }
            if (hint != null) {
                Surface(shape = RoundedCornerShape(16.dp), color = colors.grund) {
                    Text(stringResource(hint), Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), style = small, color = colors.text)
                }
            }
            val createPossible = member.place == null && member.sharing
            if (history || createPossible) {
                // Below each other where large text leaves no room side by side.
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (history) {
                        Button(
                            openDay,
                            Modifier.heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.grund, contentColor = colors.text),
                            contentPadding = PaddingValues(horizontal = 20.dp),
                        ) { Text(stringResource(R.string.history), style = OwnType.knopf) }
                    }
                    if (createPossible) {
                        Button(createHere, Modifier.weight(1f).heightIn(min = 48.dp)) {
                            Icon(
                                painterResource(R.drawable.ic_place_pin), null,
                                Modifier.padding(end = 8.dp).size(20.dp),
                            )
                            Text(stringResource(R.string.create_here), style = OwnType.knopf)
                        }
                    }
                }
            }
        }
    }
}
