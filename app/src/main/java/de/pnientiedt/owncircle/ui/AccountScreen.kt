package de.pnientiedt.owncircle.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.ui.map.LocalStartMap
import de.pnientiedt.owncircle.ui.map.MAP_SOURCE
import de.pnientiedt.owncircle.ui.parts.BackArrow
import de.pnientiedt.owncircle.ui.parts.BottomPage
import de.pnientiedt.owncircle.ui.parts.Field
import de.pnientiedt.owncircle.ui.parts.LanguageSwitch
import de.pnientiedt.owncircle.ui.parts.Link
import de.pnientiedt.owncircle.ui.parts.MainButton
import de.pnientiedt.owncircle.ui.parts.Notice
import de.pnientiedt.owncircle.ui.parts.PersonRing
import de.pnientiedt.owncircle.ui.parts.SideButton
import de.pnientiedt.owncircle.ui.parts.WordsButton
import de.pnientiedt.owncircle.ui.theme.EntryText
import de.pnientiedt.owncircle.ui.theme.EntryTitle
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import de.pnientiedt.owncircle.ui.theme.closeLines

/** The first screen: the language, what this is and the two ways in. */
@Composable
fun StartScreen(
    language: String,
    chooseLanguage: (String) -> Unit,
    google: () -> Unit,
    email: () -> Unit,
    enabled: Boolean = true,
    message: @Composable () -> Unit = {},
) {
    val colors = LocalOwnColors.current
    BottomPage(
        colors.flaeche,
        top = 14.dp,
        spacing = 18.dp,
        actionSpacing = 10.dp,
        actions = {
            MainButton(
                stringResource(R.string.sign_in_google), enabled = enabled, height = 54.dp,
                icon = R.drawable.ic_google, onClick = google,
            )
            SideButton(
                stringResource(R.string.sign_in_email), enabled = enabled, height = 54.dp, filled = true,
                onClick = email,
            )
            Text(
                stringResource(R.string.invited_only),
                Modifier.fillMaxWidth().padding(top = 8.dp),
                style = OwnType.text.copy(fontSize = 14.sp, lineHeight = 1.35.em),
                color = colors.leise,
                textAlign = TextAlign.Center,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Nearer to the edge than the rest of the page.
            Box(Modifier.fillMaxWidth().offset(x = 8.dp), Alignment.CenterEnd) {
                LanguageSwitch(language, chooseLanguage)
            }
            StartRing()
        }
        Text(
            stringResource(R.string.start_headline),
            Modifier.fillMaxWidth().closeLines(HEADLINE, HEADLINE_LINE),
            style = OwnType.zahl.copy(
                fontSize = HEADLINE.sp,
                lineHeight = HEADLINE_LINE.em,
                letterSpacing = (-0.04).em,
            ),
        )
        message()
    }
}

private const val HEADLINE = 36f
private const val HEADLINE_LINE = 1.05f

/** A part of the day: from where to where, in degrees clockwise from the top, and how wide on 200. */
private class DayPart(val from: Float, val to: Float, val width: Float, val color: Color)

/**
 * A day as ring around a map with two made-up people; only decoration. Drawn on a square a little
 * wider than the screen, of which the ring takes [RING] and the source of the map stands below.
 */
@Composable
private fun StartRing() {
    val colors = LocalOwnColors.current
    val screen = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    // With large text the words need the room.
    val large = LocalDensity.current.fontScale > LARGE_TEXT
    val parts = listOf(
        DayPart(1.5f, 121.5f, 14f, colors.place(0)),
        DayPart(123f, 129f, 5f, colors.person(0)),
        DayPart(130.5f, 250.5f, 14f, colors.place(1)),
        DayPart(252f, 264f, 5f, colors.person(0)),
        DayPart(267f, 358.5f, 14f, colors.place(0)),
    )
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth(), Alignment.TopCenter) {
            // As designed 402 on a screen of 390; lower screens get a smaller one.
            val side = minOf(maxWidth + 60.dp, maxOf(screen * if (large) 0.3f else 0.5f, 200.dp))
            Box(Modifier.requiredSize(side, side * RING).testTag("startRing"), Alignment.Center) {
                Canvas(Modifier.requiredSize(side)) {
                    val unit = size.width / 200f
                    parts.forEach {
                        drawArc(
                            it.color, it.from - 90f, it.to - it.from, false, Offset(20 * unit, 20 * unit),
                            Size(160 * unit, 160 * unit), style = Stroke(it.width * unit),
                        )
                    }
                }
                LocalStartMap.current(Modifier.size(side * MAP).clip(CircleShape))
                // Where they stand on the square of 402 of the design.
                val scale = side / 402f
                StartPerson("A", 1, PersonState.PLACE, scale * -49.4f, scale * 31f, scale * 62f)
                StartPerson("P", 0, PersonState.MOVING, scale * 51f, scale * -57.4f, scale * 62f, 215f)
            }
        }
        Text(
            MAP_SOURCE,
            Modifier.heightIn(min = 26.dp).padding(top = 6.dp).testTag("attribution"),
            style = OwnType.menue.copy(fontSize = 10.sp),
            color = colors.leise,
            textAlign = TextAlign.Center,
        )
    }
}

private const val RING = 0.87f
private const val MAP = 0.72f

@Composable
private fun StartPerson(
    name: String,
    color: Int,
    state: PersonState,
    x: Dp,
    y: Dp,
    size: Dp,
    heading: Float? = null,
) {
    Box(Modifier.offset(x, y).testTag("startPerson")) {
        PersonRing(name, color, state, "", size = size, heading = heading)
    }
}

@Composable
fun AccountScreen(model: AccountViewModel) {
    val step = model.step
    if (step == AccountStep.NONE) return
    val back = {
        when (step) {
            AccountStep.LOGIN -> model.close()
            else -> model.open(AccountStep.LOGIN)
        }
    }
    BackHandler(onBack = back)
    val submit = { model.act { model.submit() } }
    val colors = LocalOwnColors.current
    val complete = when (step) {
        AccountStep.LOGIN -> model.email.isNotBlank() && model.password.isNotEmpty()
        AccountStep.REGISTER -> model.email.isNotBlank() && model.password.isNotEmpty()
        AccountStep.CODE -> model.code.isNotBlank()
        AccountStep.FORGOT -> model.email.isNotBlank()
        AccountStep.RESET -> model.code.isNotBlank() && model.password.isNotEmpty()
        AccountStep.NONE -> false
    }
    val main = when (step) {
        AccountStep.LOGIN -> R.string.sign_in
        AccountStep.REGISTER -> if (model.problem == R.string.problem_not_invited) {
            R.string.sign_up_again
        } else {
            R.string.sign_up
        }
        AccountStep.CODE -> R.string.confirm
        AccountStep.FORGOT -> R.string.send_code
        AccountStep.RESET, AccountStep.NONE -> R.string.change_password
    }
    // A new page starts at its top.
    key(step) {
        BottomPage(
            colors.flaeche,
            top = 14.dp,
            spacing = 18.dp,
            actions = {
                MainButton(stringResource(main), enabled = complete && !model.busy, height = ENTRY_BUTTON, onClick = submit)
                when (step) {
                    AccountStep.LOGIN ->
                        Switch(R.string.no_account, R.string.sign_up) { model.open(AccountStep.REGISTER) }
                    AccountStep.REGISTER ->
                        Switch(R.string.has_account, R.string.sign_in) { model.open(AccountStep.LOGIN) }
                    else -> Unit
                }
            },
        ) {
            Box(Modifier.heightIn(min = 48.dp), Alignment.CenterStart) { BackArrow(back) }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(
                        when (step) {
                            AccountStep.LOGIN -> R.string.sign_in
                            AccountStep.REGISTER -> R.string.create_account
                            AccountStep.CODE -> R.string.check_mail
                            AccountStep.FORGOT, AccountStep.RESET -> R.string.new_password
                            AccountStep.NONE -> R.string.app_name
                        },
                    ),
                    style = EntryTitle,
                )
                Text(
                    when (step) {
                        AccountStep.LOGIN -> stringResource(R.string.sign_in_with_password)
                        AccountStep.REGISTER -> stringResource(R.string.use_invited_address)
                        AccountStep.CODE -> stringResource(R.string.code_sent, model.email)
                        AccountStep.FORGOT -> stringResource(R.string.reset_intro)
                        AccountStep.RESET -> stringResource(R.string.reset_sent)
                        AccountStep.NONE -> ""
                    },
                    style = EntryText,
                    color = colors.leise,
                )
            }
            model.problem?.let {
                if (it == R.string.problem_not_invited) {
                    Notice(stringResource(R.string.problem_not_invited_title), text = stringResource(it))
                } else {
                    Notice(stringResource(it))
                }
            }
            model.hint?.let { Text(stringResource(it), style = EntryText) }
            if (step in setOf(AccountStep.LOGIN, AccountStep.REGISTER, AccountStep.FORGOT)) {
                Input(R.string.email, model.email, ContentType.EmailAddress, KeyboardType.Email) { model.email = it }
            }
            if (step == AccountStep.CODE || step == AccountStep.RESET) {
                Input(R.string.code_from_mail, model.code, ContentType.SmsOtpCode, KeyboardType.Number, code = true) {
                    model.code = it.filterNot(Char::isWhitespace)
                }
            }
            if (step == AccountStep.LOGIN) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Input(R.string.password, model.password, ContentType.Password, KeyboardType.Password) {
                        model.password = it
                    }
                    Link(stringResource(R.string.forgot_password)) { model.open(AccountStep.FORGOT) }
                }
            }
            if (step == AccountStep.REGISTER || step == AccountStep.RESET) {
                val label = if (step == AccountStep.RESET) R.string.new_password else R.string.password
                Input(
                    label, model.password, ContentType.NewPassword, KeyboardType.Password,
                    hint = R.string.password_hint,
                ) { model.password = it }
            }
            if (step == AccountStep.REGISTER) {
                Input(R.string.repeat_password, model.repeat, ContentType.NewPassword, KeyboardType.Password) {
                    model.repeat = it
                }
            }
            if (step == AccountStep.CODE || step == AccountStep.RESET) {
                WordsButton(stringResource(R.string.send_new_code), enabled = !model.busy) {
                    model.act { model.resend() }
                }
            }
        }
    }
}

/** The question and the way to the other page in one line; with large text in two. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Switch(question: Int, action: Int, onClick: () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(question), style = EntryText)
        Link(stringResource(action), onClick = onClick)
    }
}

/** The content type lets password managers fill in and save. */
@Composable
private fun Input(
    label: Int,
    value: String,
    type: ContentType,
    keyboard: KeyboardType,
    code: Boolean = false,
    hint: Int? = null,
    change: (String) -> Unit,
) {
    Field(
        stringResource(label),
        value,
        change,
        keyboard = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
        form = true,
        code = code,
        type = type,
        hint = hint?.let { stringResource(it) },
    )
}
