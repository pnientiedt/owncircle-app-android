package de.pnientiedt.owncircle.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.ui.parts.Card
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType

/** A newer version, with the way to install it. */
@Composable
fun UpdateBanner(version: String, busy: Boolean, progress: Int?, error: Int?, install: () -> Unit) {
    Card(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.update_available, version),
                    style = OwnType.text.copy(fontWeight = FontWeight.SemiBold),
                )
                if (error != null) Text(stringResource(error), style = OwnType.klein, color = LocalOwnColors.current.gefahr)
            }
            Button(install, Modifier.heightIn(min = 48.dp), enabled = !busy) {
                Text(
                    when {
                        !busy -> stringResource(R.string.install)
                        progress == null -> stringResource(R.string.loading)
                        else -> stringResource(R.string.loading_percent, progress)
                    },
                )
            }
        }
    }
}
