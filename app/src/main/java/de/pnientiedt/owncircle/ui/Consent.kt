package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.api.Backend
import de.pnientiedt.owncircle.ui.parts.MainButton
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import kotlinx.coroutines.CancellationException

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

@Composable
fun ConsentScreen(model: ConsentViewModel, signIn: (SignInMethod) -> Unit) {
    Surface(Modifier.fillMaxSize(), color = LocalOwnColors.current.flaeche) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
            Arrangement.spacedBy(20.dp),
        ) {
            Text(stringResource(R.string.consent_title), style = MaterialTheme.typography.headlineMedium)
            listOf(
                R.string.consent_history_title to R.string.consent_history,
                R.string.consent_alerts_title to R.string.consent_alerts,
                R.string.consent_stats_title to R.string.consent_stats,
            ).forEach { (title, text) ->
                Column {
                    Text(stringResource(title), style = OwnType.knopf)
                    Text(stringResource(text), color = LocalOwnColors.current.leise)
                }
            }
            Text(stringResource(R.string.consent_without), style = OwnType.klein, color = LocalOwnColors.current.leise)
            Message(model, signIn)
            MainButton(stringResource(R.string.consent), enabled = !model.busy) { model.act { model.agree() } }
            TextButton(
                { model.act { model.notNow() } },
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                enabled = !model.busy,
            ) { Text(stringResource(R.string.not_now)) }
        }
    }
}
