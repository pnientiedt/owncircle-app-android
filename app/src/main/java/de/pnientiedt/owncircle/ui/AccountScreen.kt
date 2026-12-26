package de.pnientiedt.owncircle.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.ui.parts.LanguageSwitch
import de.pnientiedt.owncircle.ui.parts.MainButton
import de.pnientiedt.owncircle.ui.parts.Notice
import de.pnientiedt.owncircle.ui.parts.PersonRing
import de.pnientiedt.owncircle.ui.parts.SideButton
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType

@Composable
private fun Page(content: @Composable () -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) { content() }

/** The first screen: the language, what this is and the two ways in. */
@Composable
fun StartScreen(
    language: String,
    chooseLanguage: (String) -> Unit,
    google: () -> Unit,
    email: () -> Unit,
    enabled: Boolean = true,
    message: @Composable () -> Unit = {},
) = Page {
    Box(Modifier.fillMaxWidth(), Alignment.CenterEnd) { LanguageSwitch(language, chooseLanguage) }
    Box(Modifier.fillMaxWidth(), Alignment.Center) { Illustration() }
    Text(
        stringResource(R.string.start_headline),
        Modifier.fillMaxWidth(),
        style = OwnType.zahl,
        textAlign = TextAlign.Center,
    )
    message()
    MainButton(stringResource(R.string.sign_in_google), enabled = enabled, onClick = google)
    SideButton(stringResource(R.string.sign_in_email), enabled = enabled, onClick = email)
    Text(
        stringResource(R.string.invited_only),
        Modifier.fillMaxWidth(),
        style = OwnType.klein,
        color = LocalOwnColors.current.leise,
        textAlign = TextAlign.Center,
    )
}

/** A day as ring with two people in it; only decoration. */
@Composable
private fun Illustration() {
    val colors = LocalOwnColors.current
    Box(Modifier.size(200.dp), Alignment.Center) {
        Canvas(Modifier.size(184.dp)) {
            val inset = 8.dp.toPx()
            val arcSize = Size(size.width - 2 * inset, size.height - 2 * inset)
            fun part(start: Float, sweep: Float, color: androidx.compose.ui.graphics.Color, width: Float) = drawArc(
                color, start - 90f, sweep, false, Offset(inset, inset), arcSize, style = Stroke(width.dp.toPx()),
            )
            part(0f, 130f, colors.place(0), 14f)
            part(131f, 8f, colors.person(0), 5f)
            part(140f, 100f, colors.place(1), 14f)
            part(241f, 18f, colors.person(0), 5f)
            part(260f, 100f, colors.place(0), 14f)
        }
        PersonRing("A", 1, PersonState.PLACE, "", Modifier.padding(end = 56.dp), 56.dp)
        PersonRing("P", 0, PersonState.MOVING, "", Modifier.padding(start = 56.dp, top = 32.dp), 56.dp, 215f)
    }
}

@Composable
fun AccountScreen(model: AccountViewModel) {
    val step = model.step
    if (step == AccountStep.NONE) return
    BackHandler {
        when (step) {
            AccountStep.LOGIN -> model.close()
            else -> model.open(AccountStep.LOGIN)
        }
    }
    val submit = { model.act { model.submit() } }
    Page {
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
            style = OwnType.titel,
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
            color = LocalOwnColors.current.leise,
        )
        model.problem?.let {
            if (it == R.string.problem_not_invited) {
                Notice(stringResource(R.string.problem_not_invited_title), text = stringResource(it))
            } else {
                Notice(stringResource(it))
            }
        }
        model.hint?.let { Text(stringResource(it)) }
        if (step in setOf(AccountStep.LOGIN, AccountStep.REGISTER, AccountStep.FORGOT)) {
            Field(R.string.email, model.email, ContentType.EmailAddress, KeyboardType.Email) { model.email = it }
        }
        if (step == AccountStep.CODE || step == AccountStep.RESET) {
            Field(R.string.code_from_mail, model.code, ContentType.SmsOtpCode, KeyboardType.Number) { model.code = it }
        }
        if (step == AccountStep.LOGIN) {
            Field(R.string.password, model.password, ContentType.Password, KeyboardType.Password) { model.password = it }
            TextButton({ model.open(AccountStep.FORGOT) }) { Text(stringResource(R.string.forgot_password)) }
        }
        if (step == AccountStep.REGISTER || step == AccountStep.RESET) {
            val label = if (step == AccountStep.RESET) R.string.new_password else R.string.password
            Field(label, model.password, ContentType.NewPassword, KeyboardType.Password) { model.password = it }
            Text(stringResource(R.string.password_hint), style = OwnType.klein, color = LocalOwnColors.current.leise)
        }
        if (step == AccountStep.REGISTER) {
            Field(R.string.repeat_password, model.repeat, ContentType.NewPassword, KeyboardType.Password) {
                model.repeat = it
            }
        }
        if (step == AccountStep.CODE || step == AccountStep.RESET) {
            TextButton({ model.act { model.resend() } }, enabled = !model.busy) {
                Text(stringResource(R.string.send_new_code))
            }
        }
        val complete = when (step) {
            AccountStep.LOGIN -> model.email.isNotBlank() && model.password.isNotEmpty()
            AccountStep.REGISTER -> model.email.isNotBlank() && model.password.isNotEmpty()
            AccountStep.CODE -> model.code.isNotBlank()
            AccountStep.FORGOT -> model.email.isNotBlank()
            AccountStep.RESET -> model.code.isNotBlank() && model.password.isNotEmpty()
            AccountStep.NONE -> false
        }
        MainButton(
            stringResource(
                when (step) {
                    AccountStep.LOGIN -> R.string.sign_in
                    AccountStep.REGISTER -> if (model.problem == R.string.problem_not_invited) {
                        R.string.retry
                    } else {
                        R.string.sign_up
                    }
                    AccountStep.CODE -> R.string.confirm
                    AccountStep.FORGOT -> R.string.send_code
                    AccountStep.RESET, AccountStep.NONE -> R.string.change_password
                },
            ),
            enabled = complete && !model.busy,
            onClick = submit,
        )
        when (step) {
            AccountStep.LOGIN -> Switch(R.string.no_account, R.string.sign_up) { model.open(AccountStep.REGISTER) }
            AccountStep.REGISTER -> Switch(R.string.has_account, R.string.sign_in) { model.open(AccountStep.LOGIN) }
            else -> TextButton({ model.open(AccountStep.LOGIN) }) { Text(stringResource(R.string.back_to_sign_in)) }
        }
    }
}

@Composable
private fun Switch(question: Int, action: Int, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(question), style = OwnType.klein)
        TextButton(onClick) { Text(stringResource(action)) }
    }
}

/** The content type lets password managers fill in and save. */
@Composable
private fun Field(label: Int, value: String, type: ContentType, keyboard: KeyboardType, change: (String) -> Unit) {
    OutlinedTextField(
        value,
        change,
        Modifier.fillMaxWidth().semantics { contentType = type },
        label = { Text(stringResource(label)) },
        singleLine = true,
        visualTransformation = if (keyboard == KeyboardType.Password) {
            PasswordVisualTransformation()
        } else {
            androidx.compose.ui.text.input.VisualTransformation.None
        },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
    )
}
