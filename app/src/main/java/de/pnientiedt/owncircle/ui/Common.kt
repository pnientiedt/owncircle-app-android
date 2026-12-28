package de.pnientiedt.owncircle.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInFlow
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.account.SignInResult
import de.pnientiedt.owncircle.ui.parts.DialogButton
import de.pnientiedt.owncircle.ui.parts.DialogCancel
import de.pnientiedt.owncircle.ui.parts.MainButton
import de.pnientiedt.owncircle.ui.parts.Notice
import de.pnientiedt.owncircle.ui.parts.OwnDialog
import de.pnientiedt.owncircle.ui.parts.SideButton
import kotlinx.coroutines.delay

/** Counts the seconds while the screen is visible, to look again at what changes elsewhere. */
@Composable
fun rememberTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                tick++
                delay(1_000)
            }
        }
    }
    return tick
}

/** The failures that only a new sign in can get past. */
private val SIGN_IN_MESSAGES = setOf(
    R.string.error_sign_in_again,
    R.string.error_sign_in,
    R.string.error_not_invited,
    R.string.error_use_google,
    R.string.error_use_password,
    R.string.error_email_not_verified,
)

/** Opens the app's own pages for the sign in with e-mail; [then] goes on once it has succeeded. */
val LocalEmailSignIn = staticCompositionLocalOf<((ScreenModel, suspend () -> Unit) -> Unit)?> { null }

/** The language shown and how to choose another. */
data class LanguageChoice(val current: String, val choose: (String) -> Unit)

val LocalLanguage = staticCompositionLocalOf { LanguageChoice("en") {} }

/** The two ways to sign in. */
@Composable
fun SignInButtons(signIn: (SignInMethod) -> Unit, enabled: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MainButton(stringResource(R.string.sign_in_google), enabled = enabled) { signIn(SignInMethod.GOOGLE) }
        SideButton(stringResource(R.string.sign_in_email), enabled = enabled) { signIn(SignInMethod.EMAIL) }
    }
}

/** The failure or hint of a screen, with the ways back in if it takes a new sign in. */
@Composable
fun Message(model: ScreenModel, signIn: ((SignInMethod) -> Unit)? = {}) {
    val message = model.message ?: return
    Column {
        Text(stringResource(message), color = MaterialTheme.colorScheme.error)
        if (signIn != null && (message in SIGN_IN_MESSAGES || model.signInPending)) SignInButtons(signIn, enabled = !model.busy)
    }
}

@Composable
fun ConfirmDialog(model: ScreenModel) {
    val asked = model.confirmation ?: return
    // Whatever is asked here cannot be taken back.
    OwnDialog(
        dismiss = model::cancel,
        confirm = {
            DialogButton(stringResource(R.string.confirm), Modifier.testTag("confirm"), danger = true) {
                model.act { model.confirm() }
            }
        },
        cancel = { DialogCancel(stringResource(R.string.cancel), model::cancel) },
    ) { Text(stringResource(asked.text, asked.name)) }
}

/** Like [Message], as the block for hints. */
@Composable
fun NoticeMessage(model: ScreenModel, signIn: (SignInMethod) -> Unit, modifier: Modifier = Modifier) {
    val message = model.message ?: return
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        ProblemNotice(message)
        if (message in SIGN_IN_MESSAGES || model.signInPending) SignInButtons(signIn, enabled = !model.busy)
    }
}

/** A failure as the block for hints; the one for an address not invited is told apart by a title. */
@Composable
fun ProblemNotice(message: Int) = if (message == R.string.error_not_invited) {
    Notice(stringResource(R.string.problem_not_invited_title), text = stringResource(R.string.problem_not_invited))
} else {
    Notice(stringResource(message))
}

/** A page of blocks, with the space around it as designed. */
@Composable
fun PageList(spacing: Dp = 0.dp, top: Dp = 14.dp, bottom: Dp = 20.dp, content: LazyListScope.() -> Unit) = LazyColumn(
    Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top, bottom = bottom),
    verticalArrangement = Arrangement.spacedBy(spacing),
    content = content,
)

fun Context.openSettings(action: String) {
    val intent = Intent(action)
    if (action == Settings.ACTION_APP_NOTIFICATION_SETTINGS) intent.putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    runCatching { startActivity(intent) }
}

/** Asks for permissions; if Android no longer shows the question, the next tap opens the app settings. */
@Composable
fun PermissionButton(
    permissions: List<String>,
    modifier: Modifier = Modifier,
    label: Int = R.string.allow,
    enabled: Boolean = true,
    main: Boolean = false,
) {
    val context = LocalContext.current
    var refused by remember(permissions) { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        // "Approximate only" for the precise location is a refusal too.
        refused = !result.values.all { it }
    }
    val ask = {
        if (refused) {
            val app = Uri.fromParts("package", context.packageName, null)
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
        } else {
            launcher.launch(permissions.toTypedArray())
        }
    }
    if (main) {
        MainButton(stringResource(label), modifier, enabled, height = ENTRY_BUTTON, onClick = ask)
    } else {
        Button(ask, modifier, enabled) { Text(stringResource(label)) }
    }
}

/** The height of the buttons on the pages before the app. */
internal val ENTRY_BUTTON = 52.dp

/**
 * Starts the sign in the chosen way. Once it has succeeded, [then] goes on with what was wanted; if
 * somebody else signed in, [onSwitched] starts over instead.
 */
@Composable
fun rememberSignIn(
    flow: SignInFlow,
    model: ScreenModel,
    onSwitched: () -> Unit,
    then: suspend () -> Unit,
): (SignInMethod) -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        model.act {
            var switched = false
            model.signingIn {
                val outcome = flow.completeSignIn(result.data)
                switched = outcome == SignInResult.SWITCHED
                if (outcome == SignInResult.SIGNED_IN) then()
                outcome != SignInResult.CANCELLED
            }
            if (switched) onSwitched()
        }
    }
    val ownPages = LocalEmailSignIn.current
    return { method ->
        if (method == SignInMethod.EMAIL && ownPages != null) {
            ownPages(model, then)
        } else model.act {
            model.signingIn {
                launcher.launch(flow.signInIntent(method))
                false
            }
        }
    }
}
