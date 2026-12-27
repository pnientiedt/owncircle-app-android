package de.pnientiedt.owncircle.ui.parts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType

/** The main button; at most one per screen. */
@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 48.dp), enabled) { Text(text) }
}

@Composable
fun SideButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalOwnColors.current
    OutlinedButton(
        onClick,
        modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled,
        colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.flaeche, contentColor = colors.text),
        border = BorderStroke(1.dp, colors.rand),
    ) { Text(text) }
}

/** What is wrong, what to do about it and, where possible, the way there. */
@Composable
fun Notice(title: String, modifier: Modifier = Modifier, text: String? = null, onClick: (() -> Unit)? = null) {
    val colors = LocalOwnColors.current
    Surface(
        modifier
            .fillMaxWidth()
            .testTag("notice")
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        shape = MaterialTheme.shapes.medium,
        color = colors.meldungGrund,
        contentColor = colors.meldungText,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(title, style = OwnType.knopf)
            if (text != null) Text(text, style = OwnType.klein)
        }
    }
}

/** A list row, at least 60 high: icon or ring, two lines, a value or arrow. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    leading: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = OwnType.zeile)
            if (detail != null) Text(detail, style = OwnType.klein, color = LocalOwnColors.current.leise)
        }
        trailing?.invoke()
    }
}

/** A list row with a switch; the whole row toggles. */
@Composable
fun SwitchRow(
    title: String,
    detail: String?,
    checked: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    change: (Boolean) -> Unit,
) {
    ListRow(
        title,
        modifier.toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = change),
        detail = detail,
        trailing = { OwnSwitch(checked, enabled) },
    )
}

/** Each language in its own spelling in one pill, the chosen one filled. No flags. */
@Composable
fun LanguageSwitch(current: String, choose: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalOwnColors.current
    Row(modifier.background(colors.grund, CircleShape)) {
        listOf("de" to "Deutsch", "en" to "English").forEach { (tag, name) ->
            val chosen = tag == current
            Button(
                { choose(tag) },
                Modifier.heightIn(min = 44.dp).semantics { selected = chosen },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (chosen) colors.aktion else Color.Transparent,
                    contentColor = if (chosen) colors.aufAktion else colors.text,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp),
            ) { Text(name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}
