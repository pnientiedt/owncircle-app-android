package de.pnientiedt.owncircle.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.account.SignInMethod
import de.pnientiedt.owncircle.api.Circle
import de.pnientiedt.owncircle.api.Invitation
import de.pnientiedt.owncircle.api.Member
import de.pnientiedt.owncircle.api.MemberState
import de.pnientiedt.owncircle.domain.PersonState
import de.pnientiedt.owncircle.domain.PlaceIcon
import de.pnientiedt.owncircle.domain.personState
import de.pnientiedt.owncircle.ui.parts.Card
import de.pnientiedt.owncircle.ui.parts.CardLine
import de.pnientiedt.owncircle.ui.parts.DangerButton
import de.pnientiedt.owncircle.ui.parts.DialogButton
import de.pnientiedt.owncircle.ui.parts.DialogCancel
import de.pnientiedt.owncircle.ui.parts.Field
import de.pnientiedt.owncircle.ui.parts.IconRow
import de.pnientiedt.owncircle.ui.parts.LeadRow
import de.pnientiedt.owncircle.ui.parts.MainButton
import de.pnientiedt.owncircle.ui.parts.OwnDialog
import de.pnientiedt.owncircle.ui.parts.PageHeader
import de.pnientiedt.owncircle.ui.parts.PersonRing
import de.pnientiedt.owncircle.ui.parts.RoundButton
import de.pnientiedt.owncircle.ui.parts.SectionHeader
import de.pnientiedt.owncircle.ui.parts.SideButton
import de.pnientiedt.owncircle.ui.parts.TextAction
import de.pnientiedt.owncircle.ui.parts.drawable
import de.pnientiedt.owncircle.ui.parts.title
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnType
import kotlin.math.roundToInt

/** The circle tab and the pages below it. Notifications and a place are screens of their own. */
enum class CirclePage { HOME, INVITE, IOBROKER }

/** Puts a text on the clipboard; secrets are hidden in the preview Android shows. */
private fun Context.copy(text: String, secret: Boolean) {
    val clip = ClipData.newPlainText(getString(R.string.app_name), text)
    if (secret && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

/** [page] is held outside where the menu depends on it; without it the screen keeps it itself. */
@Composable
fun CircleScreen(
    model: CircleViewModel,
    scanner: CodeScanner = rememberCodeScanner(),
    places: PlacesViewModel? = null,
    openNotifications: (() -> Unit)? = null,
    page: CirclePage? = null,
    open: (CirclePage) -> Unit = {},
    placesSignIn: (SignInMethod) -> Unit = {},
    signIn: (SignInMethod) -> Unit = {},
) {
    var own by rememberSaveable { mutableStateOf(CirclePage.HOME) }
    val shown = page ?: own
    val go: (CirclePage) -> Unit = { if (page == null) own = it else open(it) }
    // Anew on every change of page: what was done on the one is seen on the other.
    LaunchedEffect(shown) { model.load() }
    ConfirmDialog(model)
    PairDialog(model)
    PairNoticeDialog(model)
    val home = { go(CirclePage.HOME) }
    if (shown != CirclePage.HOME) BackHandler(onBack = home)
    when (shown) {
        CirclePage.HOME -> Home(model, places, openNotifications, go, placesSignIn, signIn)
        CirclePage.INVITE -> InvitePage(model, home, signIn)
        CirclePage.IOBROKER -> IoBrokerPage(model, scanner, home, signIn)
    }
}

@Composable
private fun Home(
    model: CircleViewModel,
    places: PlacesViewModel?,
    openNotifications: (() -> Unit)?,
    open: (CirclePage) -> Unit,
    placesSignIn: (SignInMethod) -> Unit,
    signIn: (SignInMethod) -> Unit,
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val circle = model.circle
    if (choosing) CircleSheet(model) { choosing = false }
    PageList {
        item("head") {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(circle?.name ?: stringResource(R.string.circle), Modifier.weight(1f), style = OwnType.titel)
                if (circle != null) {
                    // 44 drawn, 48 to tap: the circle ends where the cards end.
                    RoundButton(
                        R.drawable.ic_chevron_down,
                        stringResource(R.string.switch_circle),
                        Modifier.offset(x = 2.dp),
                        size = 44.dp,
                    ) { choosing = true }
                }
            }
        }
        item("message") { NoticeMessage(model, signIn, Modifier.padding(bottom = 8.dp)) }
        items(model.invitations.size, { "invitation-${model.invitations[it].circleId}" }) {
            InvitationCard(model, model.invitations[it], Modifier.padding(bottom = 8.dp))
        }
        if (circle == null) {
            // Nothing to choose from: the way to the first circle is on the page.
            if (model.circles.isEmpty()) item("new") { Card { NewCircle(model) {} } }
            return@PageList
        }
        item("persons-title") {
            SectionHeader(
                stringResource(R.string.members),
                if (model.isOwner) {
                    { TextAction(stringResource(R.string.invite), R.drawable.ic_plus) { open(CirclePage.INVITE) } }
                } else {
                    null
                },
            )
        }
        item("persons") { Persons(model, circle) }
        item("places-title") {
            Spacer(Modifier.height(8.dp))
            SectionHeader(
                stringResource(R.string.tab_places),
                places?.let {
                    {
                        TextAction(stringResource(R.string.new_place), R.drawable.ic_plus) {
                            if (!places.busy) places.act { places.startNewPlace(circle.id, circle.places) }
                        }
                    }
                },
            )
        }
        if (places != null) {
            item("places-message") { NoticeMessage(places, placesSignIn, Modifier.padding(bottom = 8.dp)) }
            if (places.busy) {
                item("places-busy") {
                    Text(stringResource(R.string.loading), Modifier.padding(start = 4.dp, bottom = 8.dp), style = OwnType.klein)
                }
            }
        }
        if (circle.places.isNotEmpty()) item("places") { Places(circle, places) }
        item("more") {
            Spacer(Modifier.height(20.dp))
            More(circle, openNotifications) { open(CirclePage.IOBROKER) }
        }
        item("leave") {
            DangerButton(stringResource(R.string.leave_circle), Modifier.padding(top = 10.dp), onClick = model::askLeave)
        }
    }
}

@Composable
private fun Persons(model: CircleViewModel, circle: Circle) {
    Card {
        circle.members.forEachIndexed { index, member ->
            if (index > 0) CardLine()
            Person(member, model.states[member.personId], member.personId == model.self, member.personId == circle.ownerId)
        }
    }
}

@Composable
private fun Person(member: Member, state: MemberState?, self: Boolean, creator: Boolean) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    // Without an answer of the server nothing is known about the person.
    val ring = state?.let { personState(it, now) } ?: PersonState.STALE
    val words = state?.let { statusText(context, it, now) }
    val detail = when {
        self -> stringResource(if (creator) R.string.you_creator else R.string.you)
        state == null -> null
        ring == PersonState.PLACE -> state.place
        ring == PersonState.MOVING -> stringResource(R.string.state_moving)
        else -> words
    }
    LeadRow(
        member.name,
        detail = detail,
        leading = {
            PersonRing(
                member.name,
                member.color,
                ring,
                listOfNotNull(member.name, words).joinToString(", "),
                size = 44.dp,
                heading = state?.heading?.toFloat(),
            )
        },
    )
}

@Composable
private fun Forward() =
    Icon(painterResource(R.drawable.ic_forward), null, Modifier.size(18.dp), tint = LocalOwnColors.current.leise)

@Composable
private fun Places(circle: Circle, model: PlacesViewModel?) {
    val colors = LocalOwnColors.current
    Card {
        circle.places.homeFirst().forEachIndexed { index, place ->
            if (index > 0) CardLine()
            val symbol = PlaceIcon.of(place.icon, place.home)
            val networks = if (place.wifis.isEmpty()) {
                stringResource(R.string.no_wifi)
            } else {
                pluralStringResource(R.plurals.wifi_count, place.wifis.size, place.wifis.size)
            }
            IconRow(
                place.name,
                symbol.drawable,
                colors.place(place.color),
                detail = stringResource(R.string.place_detail, place.radius.roundToInt(), networks),
                iconLabel = stringResource(symbol.title),
                trailing = { Forward() },
                onClick = model?.let { { it.edit(circle.id, circle.places, place) } },
            )
        }
    }
}

@Composable
private fun More(circle: Circle, openNotifications: (() -> Unit)?, openIoBroker: () -> Unit) {
    val colors = LocalOwnColors.current
    Card {
        if (openNotifications != null) {
            IconRow(
                stringResource(R.string.notifications),
                R.drawable.ic_bell,
                colors.aktion,
                detail = stringResource(R.string.notifications_detail),
                trailing = { Forward() },
                onClick = openNotifications,
            )
            CardLine()
        }
        IconRow(
            stringResource(R.string.iobroker),
            R.drawable.ic_server,
            colors.aktion,
            detail = stringResource(if (circle.adapterKeys.isEmpty()) R.string.not_paired else R.string.paired),
            trailing = { Forward() },
            onClick = openIoBroker,
        )
    }
}

/** A coloured word at the end of a row. */
@Composable
internal fun RowAction(text: String, color: Color = LocalOwnColors.current.link, onClick: () -> Unit) {
    TextButton(
        onClick,
        Modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = color),
        // The word ends where the lines of the card end.
        contentPadding = PaddingValues(start = 12.dp),
    ) {
        Text(text, style = OwnType.knopf.copy(fontSize = 14.sp))
    }
}

@Composable
private fun InvitationText(invitation: Invitation) = Text(
    stringResource(R.string.invitation, invitation.circleName, invitation.invitedBy),
    style = OwnType.text.copy(fontWeight = FontWeight.SemiBold),
)

@Composable
private fun InvitationCard(model: CircleViewModel, invitation: Invitation, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
            InvitationText(invitation)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                DialogButton(stringResource(R.string.accept)) { model.act { model.accept(invitation.circleId) } }
                DialogCancel(stringResource(R.string.decline)) { model.act { model.decline(invitation.circleId) } }
            }
        }
    }
}

@Composable
private fun NewCircle(model: CircleViewModel, done: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    Column(Modifier.padding(vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
        Field(stringResource(R.string.circle_name), name, { name = it.take(50) })
        MainButton(stringResource(R.string.create_circle), enabled = name.isNotBlank() && !model.busy) {
            val wanted = name
            model.act { model.createCircle(wanted) }
            name = ""
            done()
        }
    }
}

/** Behind the arrow: the other circles, open invitations and a new circle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CircleSheet(model: CircleViewModel, close: () -> Unit) {
    val colors = LocalOwnColors.current
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.flaeche,
        contentColor = colors.text,
        scrimColor = Color(0x7313202B),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            Text(
                stringResource(R.string.switch_circle),
                Modifier.padding(bottom = 10.dp),
                style = OwnType.titel.copy(fontSize = 24.sp),
            )
            model.circles.forEachIndexed { index, ref ->
                if (index > 0) CardLine()
                val here = ref.id == model.circle?.id
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(here, role = Role.RadioButton) {
                            model.act { model.select(ref.id) }
                            close()
                        }
                        .heightIn(min = 56.dp),
                    Arrangement.spacedBy(12.dp),
                    Alignment.CenterVertically,
                ) {
                    Text(
                        ref.name,
                        Modifier.weight(1f),
                        style = OwnType.text.copy(fontWeight = if (here) FontWeight.Bold else FontWeight.Medium),
                    )
                    if (here) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp), tint = colors.an)
                }
            }
            model.invitations.forEach { invitation ->
                CardLine()
                Column(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
                    InvitationText(invitation)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DialogButton(stringResource(R.string.accept)) {
                            model.act { model.accept(invitation.circleId) }
                            close()
                        }
                        DialogCancel(stringResource(R.string.decline)) {
                            model.act { model.decline(invitation.circleId) }
                        }
                    }
                }
            }
            CardLine()
            Text(
                stringResource(R.string.new_circle),
                Modifier.padding(top = 16.dp),
                style = OwnType.abschnitt.copy(fontSize = 17.sp),
            )
            NewCircle(model, close)
        }
    }
}

/** One line of text with what can be done about it. */
@Composable
private fun ActionRow(text: String, action: String, color: Color = LocalOwnColors.current.link, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = OwnType.text.copy(fontWeight = FontWeight.SemiBold))
        RowAction(action, color, onClick)
    }
}

@Composable
private fun InvitePage(model: CircleViewModel, back: () -> Unit, signIn: (SignInMethod) -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }
    val circle = model.circle
    PageList(14.dp) {
        item("head") { PageHeader(stringResource(R.string.invite), back) }
        if (model.message != null) item("message") { NoticeMessage(model, signIn) }
        if (circle == null || !model.isOwner) return@PageList
        item("form") {
            Card {
                Column(Modifier.padding(vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
                    Field(
                        stringResource(R.string.email),
                        email,
                        { email = it },
                        keyboard = KeyboardOptions(keyboardType = KeyboardType.Email),
                    )
                    Text(
                        stringResource(R.string.invite_hint),
                        style = OwnType.klein.copy(fontWeight = FontWeight.Normal),
                        color = LocalOwnColors.current.leise,
                    )
                    MainButton(stringResource(R.string.invite), enabled = email.contains('@') && !model.busy) {
                        val address = email
                        model.act { model.invite(address) }
                        email = ""
                    }
                }
            }
        }
        if (circle.invitations.isNotEmpty()) {
            item("open") {
                Column {
                    SectionHeader(stringResource(R.string.open_invitations))
                    Card {
                        circle.invitations.forEachIndexed { index, address ->
                            if (index > 0) CardLine()
                            ActionRow(address, stringResource(R.string.withdraw)) {
                                model.act { model.revokeInvitation(address) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IoBrokerPage(
    model: CircleViewModel,
    scanner: CodeScanner,
    back: () -> Unit,
    signIn: (SignInMethod) -> Unit,
) {
    var label by rememberSaveable { mutableStateOf("ioBroker") }
    // Leaving the page ends the one showing of a key; turning the phone does not.
    val context = LocalContext.current
    DisposableEffect(Unit) {
        onDispose {
            if ((context as? Activity)?.isChangingConfigurations != true) {
                model.dismissKey()
                model.abandonScan()
            }
        }
    }
    // Opened from here, so that it is the screen as it is now that asks after a long download.
    LaunchedEffect(model.scannerState) {
        if (model.scannerState == CircleViewModel.Scanner.READY) {
            model.scannerOpened()
            scanner.scan(model::scanned, model::scanFailed)
        }
    }
    ScannerFailedDialog(model, scanner)
    val circle = model.circle
    PageList(14.dp) {
        item("head") { PageHeader(stringResource(R.string.iobroker), back) }
        if (model.message != null) item("message") { NoticeMessage(model, signIn) }
        if (circle == null) return@PageList
        item("pair") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MainButton(
                    stringResource(R.string.pair),
                    enabled = !model.busy && !model.pairing && model.scannerState != CircleViewModel.Scanner.DOWNLOADING,
                ) { model.act { model.prepareScan(scanner) } }
                if (model.pairing) Text(stringResource(R.string.pair_running), style = OwnType.klein)
                if (model.scannerState == CircleViewModel.Scanner.DOWNLOADING) {
                    Text(stringResource(R.string.scanner_downloading), style = OwnType.klein)
                }
            }
        }
        if (circle.adapterKeys.isNotEmpty()) {
            item("keys") {
                Column {
                    SectionHeader(stringResource(R.string.adapter_keys))
                    Card {
                        circle.adapterKeys.forEachIndexed { index, key ->
                            if (index > 0) CardLine()
                            ActionRow(key.label, stringResource(R.string.revoke), LocalOwnColors.current.gefahr) {
                                model.askRevoke(key)
                            }
                        }
                    }
                }
            }
        }
        item("by-hand") {
            val secret = model.newKey
            if (secret != null) {
                NewKey(secret, model.serverUrl, model::dismissKey)
            } else {
                Column {
                    SectionHeader(stringResource(R.string.key_by_hand))
                    Card {
                        Column(Modifier.padding(vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
                            Field(stringResource(R.string.key_label), label, { label = it.take(50) })
                            SideButton(
                                stringResource(R.string.create_key),
                                enabled = label.isNotBlank() && !model.busy && !model.pairing,
                            ) { model.act { model.createAdapterKey(label) } }
                        }
                    }
                }
            }
        }
    }
}

/** The consent: which circle, and what ioBroker may read then. Nothing is created before it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PairDialog(model: CircleViewModel) {
    val request = model.pairRequest ?: return
    val name = model.circles.firstOrNull { it.id == request.circleId }?.name.orEmpty()
    OwnDialog(
        dismiss = model::cancelPairing,
        title = stringResource(R.string.pair),
        confirm = {
            DialogButton(stringResource(R.string.pair_confirm), Modifier.testTag("pair-confirm")) {
                model.act { model.pair() }
            }
        },
        cancel = { DialogCancel(stringResource(R.string.cancel), model::cancelPairing) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (model.circles.size > 1) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    model.circles.forEach {
                        FilterChip(
                            it.id == request.circleId,
                            { model.choosePairCircle(it.id) },
                            { Text(it.name) },
                            Modifier.testTag("pair-circle-${it.id}"),
                            shape = CircleShape,
                        )
                    }
                }
            }
            Text(stringResource(R.string.pair_consent, name))
        }
    }
}

@Composable
private fun PairNoticeDialog(model: CircleViewModel) {
    model.pairNotice?.let { PairOutcome(it, model::dismissPairNotice) }
}

/** A dialog, so that the outcome is seen wherever the list is scrolled to. */
@Composable
private fun PairOutcome(notice: CircleViewModel.PairNotice, dismiss: () -> Unit) {
    val reason = notice.reason?.let { stringResource(it) + "\n\n" }.orEmpty()
    OwnDialog(
        dismiss = dismiss,
        confirm = { DialogButton(stringResource(R.string.ok), onClick = dismiss) },
    ) { Text(reason + stringResource(notice.text, notice.name)) }
}

@Composable
private fun ScannerFailedDialog(model: CircleViewModel, scanner: CodeScanner) {
    if (model.scannerState != CircleViewModel.Scanner.FAILED) return
    OwnDialog(
        dismiss = model::dismissScanner,
        confirm = { DialogButton(stringResource(R.string.retry)) { model.act { model.prepareScan(scanner) } } },
        cancel = { DialogCancel(stringResource(R.string.cancel), model::dismissScanner) },
    ) { Text(stringResource(R.string.scanner_failed)) }
}

@Composable
private fun NewKey(key: String, serverUrl: String, done: () -> Unit) {
    val context = LocalContext.current
    val small = OwnType.klein.copy(fontWeight = FontWeight.SemiBold)
    val leise = LocalOwnColors.current.leise
    Card {
        Column(Modifier.padding(vertical = 14.dp), Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.key_once), style = OwnType.text.copy(fontWeight = FontWeight.SemiBold))
            Text(stringResource(R.string.adapter_key), style = small, color = leise)
            Text(key)
            SideButton(stringResource(R.string.copy), Modifier.testTag("copy-key")) { context.copy(key, secret = true) }
            Text(stringResource(R.string.server_address), style = small, color = leise)
            Text(serverUrl)
            SideButton(stringResource(R.string.copy)) { context.copy(serverUrl, secret = false) }
            MainButton(stringResource(R.string.done), onClick = done)
        }
    }
}

/** Looks after what an interrupted or failed pairing left behind, wherever the app is started. */
@Composable
fun LeftoverPairing(model: CircleViewModel) {
    LaunchedEffect(model) { model.recoverPairings() }
    model.leftover?.let { PairOutcome(it, model::dismissLeftover) }
}
