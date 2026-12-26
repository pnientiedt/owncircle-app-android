package de.pnientiedt.owncircle.ui

import android.Manifest
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.ui.parts.MainButton
import de.pnientiedt.owncircle.ui.parts.SideButton
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType

@Composable
fun OnboardingScreen(model: OnboardingViewModel, step: Step, signIn: (SignInMethod) -> Unit) {
    val context = LocalContext.current
    if (step == Step.SIGN_IN) {
        val language = LocalLanguage.current
        StartScreen(
            language.current,
            language.choose,
            google = { signIn(SignInMethod.GOOGLE) },
            email = { signIn(SignInMethod.EMAIL) },
            enabled = !model.busy,
            // The buttons are there anyway.
            message = { Message(model, null) },
        )
        return
    }
    ScreenList {
        item {
            Title(
                when (step) {
                    Step.SIGN_IN -> R.string.app_name
                    Step.NOTICE -> R.string.notice_title
                    Step.NAME -> R.string.name_question
                    Step.CIRCLE -> R.string.circle
                    Step.LOCATION -> R.string.permission_location
                    Step.BACKGROUND -> R.string.permission_background
                    Step.ACTIVITY -> R.string.permission_activity
                    Step.NOTIFICATIONS -> R.string.permission_notifications
                    Step.BATTERY -> R.string.battery_title
                    Step.SHARING, Step.DONE -> R.string.share_location
                },
            )
        }
        item {
            Text(
                stringResource(
                    when (step) {
                        Step.SIGN_IN -> R.string.start_headline
                        Step.NOTICE -> R.string.notice_text
                        Step.NAME -> R.string.name_visible
                        Step.CIRCLE -> R.string.circle_text
                        Step.LOCATION -> R.string.location_text
                        Step.BACKGROUND -> R.string.background_text
                        Step.ACTIVITY -> R.string.activity_text
                        Step.NOTIFICATIONS -> R.string.notifications_text
                        Step.BATTERY -> R.string.battery_text
                        Step.SHARING, Step.DONE -> R.string.sharing_text
                    },
                ),
            )
        }
        item { Message(model, signIn) }
        item {
            when (step) {
                Step.SIGN_IN -> Unit
                Step.NOTICE -> Button(model::consent) { Text(stringResource(R.string.consent)) }
                Step.NAME -> NameChoice(model)
                Step.CIRCLE -> CircleChoice(model)
                Step.LOCATION -> PermissionButton(
                    listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                )
                Step.BACKGROUND -> PermissionButton(listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                Step.ACTIVITY -> Optional(model) { PermissionButton(listOf(Manifest.permission.ACTIVITY_RECOGNITION)) }
                Step.NOTIFICATIONS -> Optional(model) {
                    PermissionButton(listOf(Manifest.permission.POST_NOTIFICATIONS))
                }
                Step.BATTERY -> Optional(model) {
                    Button({ context.openSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) }) {
                        Text(stringResource(R.string.open_settings))
                    }
                }
                Step.SHARING, Step.DONE -> Button({ model.act { model.enableSharing() } }, enabled = !model.busy) {
                    Text(stringResource(R.string.share_location))
                }
            }
        }
    }
}

@Composable
private fun Optional(model: OnboardingViewModel, action: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        action()
        TextButton(model::skip) { Text(stringResource(R.string.later)) }
    }
}

@Composable
private fun NameChoice(model: OnboardingViewModel) {
    var typed by rememberSaveable { mutableStateOf<String?>(null) }
    val name = typed ?: model.suggestion
    // Also finds a name that was chosen elsewhere in the meantime.
    LaunchedEffect(Unit) { model.load() }
    androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NameField(name) { typed = it }
        Button({ model.act { model.saveName(name) } }, enabled = cleanName(name) != null && !model.busy) {
            Text(stringResource(R.string.save))
        }
    }
}

@Composable
private fun CircleChoice(model: OnboardingViewModel) {
    var name by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { model.load() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        model.invitations.forEach { invitation ->
            Surface(shape = MaterialTheme.shapes.large, color = LocalOwnColors.current.flaeche) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.invitation_title, invitation.invitedBy), style = OwnType.abschnitt)
                    Text(stringResource(R.string.invitation_circle, invitation.circleName), style = OwnType.zeile)
                    Text(stringResource(R.string.invitation_see), color = LocalOwnColors.current.leise)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SideButton(stringResource(R.string.decline), Modifier.weight(1f)) {
                            model.act { model.decline(invitation.circleId) }
                        }
                        MainButton(stringResource(R.string.accept), Modifier.weight(1f), enabled = !model.busy) {
                            model.act { model.accept(invitation.circleId) }
                        }
                    }
                }
            }
        }
        Text(stringResource(R.string.own_circle), style = OwnType.abschnitt)
        OutlinedTextField(name, { name = it.take(50) }, label = { Text(stringResource(R.string.circle_name)) })
        SideButton(stringResource(R.string.create_circle), enabled = name.isNotBlank() && !model.busy) {
            model.act { model.createCircle(name) }
        }
        TextButton({ model.act { model.load() } }) { Text(stringResource(R.string.reload)) }
    }
}
