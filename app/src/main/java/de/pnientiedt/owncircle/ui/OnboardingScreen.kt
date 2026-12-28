package de.pnientiedt.owncircle.ui

import android.Manifest
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.api.Invitation
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.ui.parts.BackArrow
import de.pnientiedt.owncircle.ui.parts.BottomPage
import de.pnientiedt.owncircle.ui.parts.Card
import de.pnientiedt.owncircle.ui.parts.Field
import de.pnientiedt.owncircle.ui.parts.MainButton
import de.pnientiedt.owncircle.ui.parts.PersonRing
import de.pnientiedt.owncircle.ui.parts.SideButton
import de.pnientiedt.owncircle.ui.parts.WordsButton
import de.pnientiedt.owncircle.ui.theme.EntryText
import de.pnientiedt.owncircle.ui.theme.EntryTitle
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType

@Composable
fun OnboardingScreen(model: OnboardingViewModel, step: Step, signIn: (SignInMethod) -> Unit) {
    when (step) {
        Step.SIGN_IN -> {
            val language = LocalLanguage.current
            StartScreen(
                language.current,
                language.choose,
                google = { signIn(SignInMethod.GOOGLE) },
                email = { signIn(SignInMethod.EMAIL) },
                enabled = !model.busy,
                // The buttons are there anyway.
                message = { model.message?.let { ProblemNotice(it) } },
            )
        }
        Step.NAME, Step.CIRCLE -> Welcome(model, step, signIn)
        else -> SetupStep(model, step, signIn)
    }
}

/** A step of the setup: its symbol, what it is about, and the answer at the bottom. */
@Composable
private fun SetupStep(model: OnboardingViewModel, step: Step, signIn: (SignInMethod) -> Unit) {
    val context = LocalContext.current
    val colors = LocalOwnColors.current
    val (icon, title, text) = when (step) {
        Step.NOTICE -> Triple(R.drawable.ic_shield, R.string.notice_title, R.string.notice_text)
        Step.LOCATION -> Triple(R.drawable.ic_place_pin, R.string.permission_location, R.string.location_text)
        Step.BACKGROUND -> Triple(R.drawable.ic_clock, R.string.permission_background, R.string.background_text)
        Step.ACTIVITY -> Triple(R.drawable.ic_walk, R.string.permission_activity, R.string.activity_text)
        Step.NOTIFICATIONS -> Triple(R.drawable.ic_bell, R.string.permission_notifications, R.string.notifications_text)
        Step.BATTERY -> Triple(R.drawable.ic_battery, R.string.battery_title, R.string.battery_text)
        else -> Triple(R.drawable.ic_map, R.string.share_location, R.string.sharing_text)
    }
    val later = step == Step.ACTIVITY || step == Step.NOTIFICATIONS || step == Step.BATTERY
    // Each step begins at its top.
    key(step) {
        BottomPage(
            colors.flaeche,
            top = 48.dp,
            spacing = 22.dp,
            actions = {
                NoticeMessage(model, signIn)
                when (step) {
                    Step.NOTICE -> MainButton(stringResource(R.string.consent), height = ENTRY_BUTTON, onClick = model::consent)
                    Step.LOCATION -> PermissionButton(
                        listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                        main = true,
                    )
                    Step.BACKGROUND ->
                        PermissionButton(listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), main = true)
                    Step.ACTIVITY -> PermissionButton(listOf(Manifest.permission.ACTIVITY_RECOGNITION), main = true)
                    Step.NOTIFICATIONS -> PermissionButton(listOf(Manifest.permission.POST_NOTIFICATIONS), main = true)
                    Step.BATTERY -> MainButton(stringResource(R.string.open_settings), height = ENTRY_BUTTON) {
                        context.openSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    }
                    else -> MainButton(stringResource(R.string.share_location), enabled = !model.busy, height = ENTRY_BUTTON) {
                        model.act { model.enableSharing() }
                    }
                }
                if (later) WordsButton(stringResource(R.string.later), color = colors.text, onClick = model::skip)
            },
        ) {
            StepHead(icon, stringResource(title), stringResource(text))
        }
    }
}

@Composable
private fun StepHead(icon: Int, title: String, text: String) {
    Box(
        Modifier.size(112.dp).background(LocalOwnColors.current.grund, CircleShape).testTag("stepSymbol"),
        Alignment.Center,
    ) {
        Icon(painterResource(icon), null, Modifier.size(52.dp))
    }
    Heading(title, text)
}

@Composable
internal fun Heading(title: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BoxWithConstraints {
            val style = EntryTitle.copy(lineHeight = 1.15.em)
            val measurer = rememberTextMeasurer()
            val width = constraints.maxWidth
            // Divided at a syllable only where a word alone does not fit on a line.
            val divided = title.split(' ').any {
                measurer.measure(it, style, softWrap = false, maxLines = 1).size.width > width
            }
            Text(
                title,
                Modifier.testTag("heading"),
                style = style.copy(hyphens = if (divided) Hyphens.Auto else Hyphens.None),
            )
        }
        Text(text, style = EntryText, color = LocalOwnColors.current.leise)
    }
}

/**
 * The name and the circle on one page. The name is saved with what is done with the circle; somebody
 * who left in between finds the page again with the name that was saved.
 */
@Composable
private fun Welcome(model: OnboardingViewModel, step: Step, signIn: (SignInMethod) -> Unit) {
    var typed by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    val name = typed ?: model.suggestion
    // Also finds a name that was chosen elsewhere in the meantime.
    LaunchedEffect(Unit) { model.load() }
    // Only the name is missing.
    val alone = step == Step.NAME && model.inCircle
    if (creating && !alone) {
        // While it is still being looked up whether there is a name, the page stays.
        if (cleanName(name) != null || model.nameChosen || !model.lookedUp) {
            OwnCircle(model, name, signIn) { creating = false }
            return
        }
        // Without a name to send, the welcome page is the way on: it asks for one, and it stays
        // while the name is typed.
        SideEffect { creating = false }
    }
    val colors = LocalOwnColors.current
    val ready = cleanName(name) != null && !model.busy
    BottomPage(
        colors.grund,
        top = 48.dp,
        spacing = 22.dp,
        actions = {
            NoticeMessage(model, signIn)
            val create = stringResource(R.string.own_circle)
            when {
                alone -> MainButton(stringResource(R.string.save), enabled = ready, height = ENTRY_BUTTON) {
                    model.act { model.saveName(name) }
                }
                // Without an invitation this is the way on.
                model.invitations.isEmpty() -> MainButton(create, enabled = ready, height = ENTRY_BUTTON) {
                    creating = true
                }
                else -> WordsButton(create, enabled = ready) { creating = true }
            }
            // To look again for an invitation.
            if (!alone && (model.invitations.isEmpty() || model.message != null)) {
                WordsButton(stringResource(R.string.reload), color = colors.text, enabled = !model.busy) {
                    model.act { model.load() }
                }
            }
        },
    ) {
        Box(Modifier.testTag("welcomeRing")) {
            PersonRing(name, 1, PersonState.PLACE, name, size = 112.dp, ground = colors.grund)
        }
        Heading(stringResource(R.string.name_question), stringResource(R.string.welcome_name_visible))
        NameField(name, form = true) { typed = it }
        if (!alone) {
            model.invitations.forEach { invitation ->
                InvitationCard(
                    invitation,
                    ready = ready,
                    decline = { model.act { model.decline(invitation.circleId) } },
                    accept = { model.act { model.accept(invitation.circleId, name) } },
                )
            }
        }
    }
}

@Composable
private fun InvitationCard(invitation: Invitation, ready: Boolean, decline: () -> Unit, accept: () -> Unit) {
    val colors = LocalOwnColors.current
    Card(padding = PaddingValues(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PersonRing(invitation.invitedBy, 0, PersonState.PLACE, "", size = 52.dp)
                Column {
                    Text(
                        stringResource(R.string.invitation_title, invitation.invitedBy),
                        style = OwnType.knopf.copy(fontSize = 16.sp, lineHeight = 1.35.em, fontWeight = FontWeight.Bold),
                    )
                    Text(
                        stringResource(R.string.invitation_circle, invitation.circleName),
                        style = EntryText,
                        color = colors.leise,
                    )
                }
            }
            Text(stringResource(R.string.invitation_see), style = EntryText, color = colors.leise)
            val no: @Composable (Modifier) -> Unit = {
                SideButton(stringResource(R.string.decline), it, filled = true, onClick = decline)
            }
            val yes: @Composable (Modifier) -> Unit = {
                MainButton(stringResource(R.string.accept), it, enabled = ready, onClick = accept)
            }
            // With large text the answers stand below each other, so that neither is squeezed.
            if (LocalDensity.current.fontScale > LARGE_TEXT) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    yes(Modifier)
                    no(Modifier)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    no(Modifier.width(IntrinsicSize.Max))
                    yes(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun OwnCircle(model: OnboardingViewModel, name: String, signIn: (SignInMethod) -> Unit, back: () -> Unit) {
    var circle by rememberSaveable { mutableStateOf("") }
    BackHandler(onBack = back)
    BottomPage(
        LocalOwnColors.current.flaeche,
        top = 14.dp,
        spacing = 22.dp,
        actions = {
            NoticeMessage(model, signIn)
            MainButton(
                stringResource(R.string.create_circle),
                enabled = circle.isNotBlank() && !model.busy,
                height = ENTRY_BUTTON,
            ) { model.act { model.createCircle(circle, name) } }
        },
    ) {
        Box(Modifier.heightIn(min = 48.dp), Alignment.CenterStart) { BackArrow(back) }
        StepHead(R.drawable.ic_circle, stringResource(R.string.own_circle), stringResource(R.string.own_circle_text))
        Field(stringResource(R.string.circle_name), circle, { circle = it.take(50) }, form = true)
    }
}
