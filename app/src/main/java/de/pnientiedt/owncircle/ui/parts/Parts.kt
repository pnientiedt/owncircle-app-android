package de.pnientiedt.owncircle.ui.parts

import androidx.compose.foundation.layout.size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType

/** The main button; at most one per screen. On the entry pages it is higher. */
@Composable
fun MainButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    icon: Int? = null,
    onClick: () -> Unit,
) {
    Button(onClick, modifier.fillMaxWidth().heightIn(min = height), enabled) {
        if (icon != null) {
            Icon(painterResource(icon), null, Modifier.padding(end = 8.dp).size(20.dp))
        }
        Text(text, textAlign = TextAlign.Center)
    }
}

/** The other button: outlined, or [filled] with the ground of the app where the design draws it so. */
@Composable
fun SideButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = LocalOwnColors.current
    OutlinedButton(
        onClick,
        modifier.fillMaxWidth().heightIn(min = height),
        enabled,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (filled) colors.grund else colors.flaeche,
            contentColor = colors.text,
        ),
        border = if (filled) null else BorderStroke(1.dp, colors.rand),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
    ) { Text(text, textAlign = TextAlign.Center) }
}

/** What is wrong, what to do about it and, where possible, the way there. */
@Composable
fun Notice(
    title: String,
    modifier: Modifier = Modifier,
    text: String? = null,
    onClick: (() -> Unit)? = null,
    /** Smaller and lifted off, as drawn over the map. */
    overMap: Boolean = false,
) {
    val colors = LocalOwnColors.current
    Surface(
        modifier
            .fillMaxWidth()
            .testTag("notice")
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        shape = RoundedCornerShape(if (overMap) 14.dp else 16.dp),
        color = colors.meldungGrund,
        contentColor = colors.meldungText,
        shadowElevation = if (overMap) 4.dp else 0.dp,
    ) {
        Column(Modifier.padding(horizontal = if (overMap) 14.dp else 16.dp, vertical = if (overMap) 12.dp else 14.dp)) {
            Text(title, style = OwnType.knopf.copy(lineHeight = 1.35.em))
            if (text != null) {
                val small = OwnType.klein.copy(fontWeight = FontWeight.Normal)
                Text(text, style = if (overMap) small else OwnType.text.copy(lineHeight = 1.35.em))
            }
        }
    }
}

/** A row with a switch; the whole row toggles. */
@Composable
fun SwitchRow(
    title: String,
    detail: String?,
    checked: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: @Composable () -> Unit = {},
    change: (Boolean) -> Unit,
) {
    LeadRow(
        title,
        modifier.toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = change),
        detail = detail,
        leading = leading,
        trailing = { OwnSwitch(checked, enabled) },
        space = 0.dp,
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
