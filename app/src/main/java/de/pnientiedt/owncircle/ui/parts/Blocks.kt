package de.pnientiedt.owncircle.ui.parts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.ui.LARGE_TEXT
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType

/** A white area with rounded corners; rows inside are divided by [CardLine]. */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = LocalOwnColors.current.flaeche) {
        Column(Modifier.padding(padding), content = content)
    }
}

@Composable
fun CardLine(modifier: Modifier = Modifier) = HorizontalDivider(modifier, 1.dp, LocalOwnColors.current.linie)

/** A row with something in front of one or two lines; with [onClick] the whole row is tapped. */
@Composable
fun LeadRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    leading: @Composable () -> Unit,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    /** Above and below the content of a row that is higher than 60. */
    space: Dp = 4.dp,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 60.dp)
            .padding(vertical = space),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(title, style = OwnType.text.copy(fontWeight = FontWeight.SemiBold).hyphenated())
            if (!detail.isNullOrEmpty()) {
                Text(detail, style = OwnType.klein.copy(fontWeight = FontWeight.Normal), color = LocalOwnColors.current.leise)
            }
        }
        trailing?.invoke()
    }
}

/** A row with a symbol on a round coloured ground. */
@Composable
fun IconRow(
    title: String,
    icon: Int,
    color: Color,
    modifier: Modifier = Modifier,
    detail: String? = null,
    /** What the symbol says, where the words beside it do not. */
    iconLabel: String? = null,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    LeadRow(
        title,
        modifier,
        detail,
        leading = {
            Box(Modifier.size(40.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), iconLabel, Modifier.size(20.dp), tint = LocalOwnColors.current.aufPerson)
            }
        },
        trailing = trailing,
        onClick = onClick,
    )
}

/** The head of a page below another: the arrow back and the title. */
@Composable
fun PageHeader(title: String, back: () -> Unit, action: @Composable (() -> Unit)? = null) {
    // With large text the action goes below, so that the title keeps its line.
    val below = LocalDensity.current.fontScale > LARGE_TEXT
    Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            // The arrow stands at the edge of the page, its area to tap reaches beyond.
            Box(
                Modifier.offset(x = (-14).dp).size(48.dp).clickable(role = Role.Button, onClick = back),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back), Modifier.size(24.dp))
            }
            Text(title, Modifier.weight(1f).offset(x = (-12).dp), style = OwnType.titel.hyphenated())
            if (!below) action?.invoke()
        }
        if (below && action != null) Box(Modifier.align(Alignment.End)) { action() }
    }
}

/** The title of a part of a page, with its action at the right. */
@Composable
fun SectionHeader(title: String, action: @Composable (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 4.dp),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = OwnType.abschnitt.copy(fontSize = 17.sp, lineHeight = 22.sp))
        action?.invoke()
    }
}

/** A question or message over the page, in the colours and radii of the design. */
@Composable
fun OwnDialog(
    dismiss: () -> Unit,
    confirm: @Composable () -> Unit,
    cancel: @Composable (() -> Unit)? = null,
    title: String? = null,
    properties: DialogProperties = DialogProperties(),
    text: @Composable () -> Unit,
) {
    val colors = LocalOwnColors.current
    AlertDialog(
        onDismissRequest = dismiss,
        properties = properties,
        confirmButton = confirm,
        dismissButton = cancel,
        title = title?.let { { Text(it, style = OwnType.abschnitt) } },
        // With large text the message is longer than the dialog.
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { text() } },
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = colors.flaeche,
        titleContentColor = colors.text,
        textContentColor = colors.text,
        tonalElevation = 0.dp,
    )
}

/** The answer of a dialog that does something; red on grey where it cannot be taken back. */
@Composable
fun DialogButton(
    text: String,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = LocalOwnColors.current
    Button(
        onClick,
        modifier.heightIn(min = 48.dp),
        enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (danger) colors.grund else colors.aktion,
            contentColor = if (danger) colors.gefahr else colors.aufAktion,
        ),
    ) { Text(text, style = OwnType.knopf) }
}

/** The other answer: words only. */
@Composable
fun DialogCancel(text: String, onClick: () -> Unit) {
    TextButton(
        onClick,
        Modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = LocalOwnColors.current.text),
    ) { Text(text, style = OwnType.knopf) }
}

/** A blue action in words with its symbol. */
@Composable
fun TextAction(text: String, icon: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val link = LocalOwnColors.current.link
    Row(
        modifier.clickable(role = Role.Button, onClick = onClick).heightIn(min = 44.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(17.dp), tint = link)
        Text(text, color = link, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * A round white button with a symbol. The area to tap is at least 48, the circle drawn may be
 * smaller ([size]); [floating] casts a shadow, as over the map.
 */
@Composable
fun RoundButton(
    icon: Int,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    floating: Boolean = false,
    enabled: Boolean = true,
    ground: Color = LocalOwnColors.current.flaeche,
    onClick: () -> Unit,
) {
    val colors = LocalOwnColors.current
    Box(
        modifier
            .size(maxOf(size, 48.dp))
            .clickable(enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            Modifier.size(size).then(if (floating) Modifier.shadow(4.dp, CircleShape) else Modifier),
            shape = CircleShape,
            color = ground,
            contentColor = if (enabled) colors.text else colors.rand,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), null, Modifier.size(if (size >= 52.dp) 24.dp else if (size >= 48.dp) 22.dp else 20.dp))
            }
        }
    }
}

/** Deleting and leaving: red words, no filled button. */
@Composable
fun DangerButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    padding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    onClick: () -> Unit,
) {
    TextButton(
        onClick,
        modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = LocalOwnColors.current.gefahr),
        contentPadding = padding,
    ) { Text(text, style = OwnType.knopf) }
}

/** The switch of a row; the row around it is what toggles. */
@Composable
fun OwnSwitch(checked: Boolean, enabled: Boolean = true, modifier: Modifier = Modifier) {
    val colors = LocalOwnColors.current
    val ground = if (checked) colors.an else colors.rand
    Box(
        modifier.size(52.dp, 32.dp).background(ground.copy(alpha = if (enabled) 1f else 0.4f), CircleShape).padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(26.dp).background(colors.flaeche, CircleShape))
    }
}

/** An input field with its label above. */
@Composable
fun Field(
    label: String,
    value: String,
    change: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
) {
    val colors = LocalOwnColors.current
    Column(modifier, Arrangement.spacedBy(5.dp)) {
        Text(label, style = OwnType.klein.copy(fontWeight = FontWeight.SemiBold), color = colors.leise)
        BasicTextField(
            value,
            change,
            Modifier.fillMaxWidth().testTag("field").semantics { contentDescription = label },
            textStyle = OwnType.eingabe.copy(color = colors.text, fontWeight = FontWeight.SemiBold),
            keyboardOptions = keyboard,
            singleLine = true,
            cursorBrush = SolidColor(colors.link),
            decorationBox = { input ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.flaeche,
                    border = BorderStroke(1.5.dp, colors.feldRand),
                ) {
                    Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                        input()
                    }
                }
            },
        )
    }
}

/** An entry of the main menu; [bold] is its symbol where one is. */
data class MenuItem(val title: String, val icon: Int, val bold: Int)

/** The main menu: no pill, the place one is at has the heavier symbol and bold words. */
@Composable
fun BottomMenu(items: List<MenuItem>, chosen: Int, modifier: Modifier = Modifier, choose: (Int) -> Unit) {
    val colors = LocalOwnColors.current
    Column(modifier.background(colors.flaeche)) {
        HorizontalDivider(thickness = 1.dp, color = colors.linie)
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .heightIn(min = 75.dp)
                .padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 14.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val here = index == chosen
                val color = if (here) colors.text else colors.leise
                Column(
                    Modifier.weight(1f).selectable(here, role = Role.Tab) { choose(index) }.heightIn(min = 48.dp),
                    Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                    Alignment.CenterHorizontally,
                ) {
                    Icon(painterResource(if (here) item.bold else item.icon), null, Modifier.size(24.dp), tint = color)
                    Text(
                        item.title,
                        style = OwnType.menue.copy(fontWeight = if (here) FontWeight.Bold else FontWeight.Medium),
                        color = color,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Long words break with a hyphen instead of anywhere, as with large text. */
private fun TextStyle.hyphenated() = copy(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph)

/** The sheet from the bottom edge: its handle, and a column that scrolls. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnSheet(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalOwnColors.current
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.flaeche,
        contentColor = colors.text,
        scrimColor = Color(0x7313202B),
        dragHandle = {
            Box(
                Modifier.padding(top = 12.dp, bottom = 16.dp).size(40.dp, 4.dp).background(colors.griff, CircleShape)
                    .testTag("sheetHandle"),
            )
        },
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            content = content,
        )
    }
}

/** One of several to choose from, with a tick at the chosen one. */
@Composable
fun ChoiceRow(name: String, chosen: Boolean, modifier: Modifier = Modifier, choose: () -> Unit) {
    Row(
        modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton, onClick = choose).heightIn(min = 56.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Text(
            name,
            Modifier.weight(1f),
            style = OwnType.text.copy(fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium),
        )
        if (chosen) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp), tint = LocalOwnColors.current.an)
    }
}
