package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.AppPrefs
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.api.Backend
import kotlinx.coroutines.CancellationException

const val NAME_LENGTH = 50

/** The name as it is sent, or null if it cannot be one. */
fun cleanName(input: String): String? = input.trim().takeIf { it.length in 1..NAME_LENGTH }

@Composable
fun NameField(value: String, onChange: (String) -> Unit) = OutlinedTextField(
    value,
    { onChange(it.take(NAME_LENGTH)) },
    label = { Text(stringResource(R.string.name_label)) },
    singleLine = true,
)

/**
 * The question for an account that was set up without choosing a name: once, until it is answered or
 * put off. It touches nothing but the name, so sharing goes on as it is.
 */
class NameViewModel(
    private val backend: Backend,
    private val prefs: AppPrefs,
) : ScreenModel() {
    /** The name suggested while the question is open, otherwise null. */
    var suggestion by mutableStateOf<String?>(null)
        private set

    /** Counts the names saved here, so that the screen can load again what shows the old one. */
    var renamed by mutableIntStateOf(0)
        private set

    /** When the app is opened. Asks the backend only while the answer is not known. */
    suspend fun check() {
        if (prefs.nameChosen == true || prefs.nameDeferred || suggestion != null) return
        val me = try {
            backend.me()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The person asked for nothing; the next opening tries again.
            return
        }
        prefs.nameChosen = me.nameChosen ?: return
        if (me.nameChosen == false) ask(me.name)
    }

    fun ask(name: String) {
        suggestion = name.take(NAME_LENGTH)
    }

    suspend fun save(name: String) {
        val clean = cleanName(name) ?: return
        if (busy) return
        attempt {
            backend.rename(clean)
            prefs.nameChosen = true
            suggestion = null
            renamed++
        }
    }

    fun later() {
        prefs.nameDeferred = true
        suggestion = null
        message = null
    }
}

@Composable
fun NameQuestion(model: NameViewModel, signIn: (SignInMethod) -> Unit) {
    val suggestion = model.suggestion ?: return
    var typed by rememberSaveable { mutableStateOf<String?>(null) }
    val name = typed ?: suggestion
    AlertDialog(
        onDismissRequest = model::later,
        // A tap next to the dialog must not use up the one time it is asked.
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(stringResource(R.string.name_question)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.name_visible))
                NameField(name) { typed = it }
                Message(model, signIn)
            }
        },
        confirmButton = {
            TextButton({ model.act { model.save(name) } }, enabled = cleanName(name) != null && !model.busy) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(model::later) { Text(stringResource(R.string.later)) } },
    )
}
