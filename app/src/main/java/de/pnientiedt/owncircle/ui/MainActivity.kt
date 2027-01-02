package de.pnientiedt.owncircle.ui

import de.pnientiedt.owncircle.ui.map.LocalStartMap
import de.pnientiedt.owncircle.ui.map.StartMap
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.pairing.PairingClient
import de.pnientiedt.owncircle.pairing.homeWifi
import de.pnientiedt.owncircle.push.EXTRA_CIRCLE
import de.pnientiedt.owncircle.service.LocationSource
import de.pnientiedt.owncircle.service.StateStore
import de.pnientiedt.owncircle.service.TrackingService
import de.pnientiedt.owncircle.status.deviceState
import de.pnientiedt.owncircle.status.problems
import de.pnientiedt.owncircle.ui.history.DayScreen
import de.pnientiedt.owncircle.ui.history.DayViewModel
import de.pnientiedt.owncircle.ui.history.dayPerson
import de.pnientiedt.owncircle.ui.map.MapScreen
import de.pnientiedt.owncircle.ui.map.MapViewModel
import de.pnientiedt.owncircle.ui.parts.BottomMenu
import de.pnientiedt.owncircle.ui.parts.MenuItem
import de.pnientiedt.owncircle.ui.theme.LocalOwnColors
import de.pnientiedt.owncircle.ui.theme.OwnTheme
import kotlinx.coroutines.launch
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

private const val TAB_MAP = 0
private const val TAB_CIRCLE = 1
private const val TAB_ME = 2

/** [AppGraph.wipes] as it was when the view models of the activity were made. */
class WipesSeen(val wipes: Int) : ViewModel()

class MainActivity : ComponentActivity() {
    private val graph by lazy { AppGraph.get(this) }

    private val wipesSeen by viewModels<WipesSeen> {
        viewModelFactory {
            initializer { WipesSeen(graph.wipes) }
        }
    }

    private val onboarding by viewModels<OnboardingViewModel> {
        viewModelFactory {
            initializer {
                // In locals: a view model outlives its activity and must not hold on to it.
                val graph = graph
                val app = applicationContext
                OnboardingViewModel(
                    graph.backend, graph.session, graph.registration, graph.prefs,
                    { deviceState(app) }, { TrackingService.start(app) }, graph::reloadPlaces,
                )
            }
        }
    }

    private val status by viewModels<StatusViewModel> {
        viewModelFactory {
            initializer {
                val graph = graph
                val app = applicationContext
                StatusViewModel(
                    StateStore(app), graph.deviceStore, graph.queue::count, { deviceState(app) }, graph.registration,
                    { TrackingService.refresh(app) },
                    graph::send,
                )
            }
        }
    }

    private val circle by viewModels<CircleViewModel> {
        viewModelFactory {
            initializer {
                val graph = graph
                CircleViewModel(
                    graph.backend, graph.api.serverUrl, graph::reloadPlaces,
                    PairingClient(homeWifi(applicationContext))::deliver, graph.prefs, names::ask,
                    onLeft = map::left,
                    seed = circleSeed(),
                )
            }
        }
    }

    private fun circleSeed(): CircleSeed? {
        val refs = graph.liveCache.circleRefs() ?: return null
        val shown = map.selected.value?.let(graph.liveCache::circle)
        return CircleSeed(refs, shown, map.self, shown?.let { graph.liveCache.load(it.id)?.members }.orEmpty())
    }

    private val places by viewModels<PlacesViewModel> {
        viewModelFactory {
            initializer {
                val graph = graph
                val app = applicationContext
                PlacesViewModel(
                    graph.backend,
                    { suspendCoroutine { next -> LocationSource.current(app) { next.resume(it) } } },
                    // Only known while sharing, when the service watches the Wi-Fi.
                    { StateStore(app).load().run { wifi.takeIf { sharing } } },
                    graph::reloadPlaces,
                )
            }
        }
    }

    private val settings by viewModels<SettingsViewModel> {
        viewModelFactory {
            initializer {
                val graph = graph
                val app = applicationContext
                SettingsViewModel(
                    graph.backend, graph.session, { TrackingService.stop(app) }, graph::wipe,
                    { deletion -> graph.sender.held(deletion) },
                    { graph.prefs.nameChosen = it },
                )
            }
        }
    }

    private val names: NameViewModel by viewModels {
        viewModelFactory {
            initializer { NameViewModel(graph.backend, graph.prefs) }
        }
    }

    private val account by viewModels<AccountViewModel> {
        viewModelFactory {
            initializer { AccountViewModel(graph.passwordAuth, applicationContext) }
        }
    }

    private val map by viewModels<MapViewModel> {
        viewModelFactory {
            initializer {
                MapViewModel(
                    applicationContext, graph.backend, graph.api::config, graph.liveCircle(), System::currentTimeMillis,
                )
            }
        }
    }

    private val history by viewModels<DayViewModel> {
        viewModelFactory {
            initializer { DayViewModel(graph.backend, System::currentTimeMillis) }
        }
    }

    private val consent by viewModels<ConsentViewModel> {
        viewModelFactory {
            initializer { ConsentViewModel(graph.backend) }
        }
    }

    private val usage by viewModels<UsageViewModel> {
        viewModelFactory {
            initializer { UsageViewModel(graph.backend, System::currentTimeMillis) }
        }
    }

    private val arrivalSettings by viewModels<NotificationsViewModel> {
        viewModelFactory {
            initializer { NotificationsViewModel(graph.backend) }
        }
    }

    /** Counts the taps on notifications, each of which leads to the map. */
    private var mapWanted by mutableIntStateOf(0)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openCircle(intent)
    }

    private fun openCircle(intent: Intent) {
        val circle = intent.getStringExtra(EXTRA_CIRCLE) ?: return
        // Only once, not again when the screen is drawn anew.
        intent.removeExtra(EXTRA_CIRCLE)
        map.select(circle)
        mapWanted++
    }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Language(newBase).wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        preselectLanguage()
        openCircle(intent)
        setContent {
            OwnTheme {
                Surface {
                    val tick = rememberTick()
                    val step = remember(tick, onboarding.busy, onboarding.step) { onboarding.step }
                    var tab by rememberSaveable { mutableIntStateOf(TAB_MAP) }
                    // Also if the activity was drawn anew while the data was deleted.
                    LaunchedEffect(graph.wipes) { if (wipesSeen.wipes != graph.wipes) startOver() }
                    account.onSignedIn = ::signedIn
                    CompositionLocalProvider(
                        LocalLanguage provides LanguageChoice(graph.language.current, ::chooseLanguage),
                        LocalEmailSignIn provides ::emailSignIn,
                        LocalStartMap provides { modifier -> StartMap(graph.api::config, modifier) },
                    ) {
                        // The maps reach behind the bars of the system; they keep their buttons clear themselves.
                        // So do the pages before the app and the one that asks for the consent, on their own ground.
                        val toEdges = graph.updates.offer == null &&
                            (account.step != AccountStep.NONE || step != Step.DONE ||
                                consent.asking || tab == TAB_MAP && (history.open == null || history.large) ||
                                places.draft != null)
                        Column(if (toEdges) Modifier else Modifier.safeDrawingPadding()) {
                            Update()
                            if (account.step != AccountStep.NONE) {
                                AccountScreen(account)
                            } else if (step != Step.DONE) {
                                val signIn = rememberSignIn(graph.session, onboarding, ::startOver) { onboarding.signedIn() }
                                OnboardingScreen(onboarding, step, signIn)
                            } else {
                                Tabs(tab) { tab = it }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun preselectLanguage() {
        lifecycleScope.launch {
            val before = graph.language.chosen
            graph.preselectLanguage()
            if (graph.language.chosen != before) applyLanguage()
        }
    }

    private fun chooseLanguage(tag: String) {
        graph.language.choose(tag)
        applyLanguage()
    }

    /** From Android 13 the system draws the app anew by itself. */
    private fun applyLanguage() {
        TrackingService.refresh(applicationContext)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) recreate()
    }

    private fun emailSignIn(model: ScreenModel, then: suspend () -> Unit) {
        account.pending = { model.act { model.signingIn { then(); true } } }
        account.open(AccountStep.LOGIN)
    }

    private fun signedIn(switched: Boolean) {
        val then = account.pending
        account.pending = null
        when {
            switched -> startOver()
            then != null -> then()
            // The app was ended on the way; the setup goes on from what is stored.
            else -> onboarding.act { onboarding.signedIn() }
        }
    }

    @Composable
    private fun Update() {
        val updates = graph.updates
        val release = updates.offer ?: return
        UpdateBanner(release.version, updates.busy, updates.progress, updates.error) {
            graph.main.launch { updates.install() }
        }
    }

    @Composable
    private fun ColumnScope.Tabs(tab: Int, select: (Int) -> Unit) {
        var page by rememberSaveable { mutableStateOf(CirclePage.HOME) }
        var notifications by rememberSaveable { mutableStateOf(false) }
        var me by rememberSaveable { mutableStateOf(MePage.HOME) }
        LaunchedEffect(mapWanted) {
            if (mapWanted == 0) return@LaunchedEffect
            page = CirclePage.HOME
            notifications = false
            me = MePage.HOME
            history.close()
            places.close()
            select(TAB_MAP)
        }
        LeftoverPairing(circle)
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(names) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { names.check() } }
        NameQuestion(names, rememberSignIn(graph.session, names, ::startOver) { names.check() })
        LaunchedEffect(consent) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { consent.check() } }
        if (consent.asking) {
            Box(Modifier.weight(1f)) {
                ConsentScreen(consent, rememberSignIn(graph.session, consent, ::startOver) { consent.agree() })
            }
            return
        }
        val circleId by map.selected.collectAsState()
        // A day belongs to the circle it was opened from.
        LaunchedEffect(circleId) { if (history.open?.circleId != circleId) history.close() }
        // The other tabs load when they are opened.
        LaunchedEffect(names.renamed) {
            if (names.renamed == 0) return@LaunchedEffect
            if (tab == TAB_CIRCLE) circle.load()
            if (tab == TAB_ME) settings.load()
        }
        Box(Modifier.weight(1f)) {
            // A place being made or edited covers where it was started until it is left.
            if (places.draft != null) {
                PlaceScreen(
                    places,
                    map.styles?.let { if (LocalOwnColors.current.dark) it.dark else it.light },
                    rememberSignIn(graph.session, places, ::startOver) { places.load() },
                )
            } else when (tab) {
                TAB_MAP -> if (history.open != null) {
                    DayScreen(
                        history,
                        map.styles,
                        back = history::close,
                        signIn = rememberSignIn(graph.session, history, ::startOver) { history.retry() },
                        savePlace = startPlace(history.open?.circleId)?.let { start ->
                            { lat, lon ->
                                history.outdated()
                                start(lat, lon, null)
                            }
                        },
                    )
                } else MapScreen(
                    map,
                    { problems(deviceState(applicationContext), graph.deviceStore.blocked) },
                    openStatus = { select(TAB_ME) },
                    openCircle = { select(TAB_CIRCLE) },
                    signIn = rememberSignIn(graph.session, map, ::startOver) {},
                    openDay = ::openDay,
                    createHere = { member ->
                        val lat = member.latitude
                        val lon = member.longitude
                        if (lat != null && lon != null) {
                            startPlace(map.selected.value)
                                ?.invoke(lat, lon, Origin(member.name, member.lastSeen, member.accuracy))
                        }
                    },
                )
                TAB_CIRCLE -> if (notifications) {
                    BackHandler { notifications = false }
                    NotificationsScreen(
                        arrivalSettings,
                        back = { notifications = false },
                        signIn = rememberSignIn(graph.session, arrivalSettings, ::startOver) { arrivalSettings.load() },
                    )
                } else {
                    CircleScreen(
                        circle,
                        places = places,
                        openNotifications = { notifications = true },
                        page = page,
                        open = { page = it },
                        placesSignIn = rememberSignIn(graph.session, places, ::startOver) { places.load() },
                        signIn = rememberSignIn(graph.session, circle, ::startOver) { circle.load() },
                    )
                }
                else -> Me(me) { me = it }
            }
        }
        if (places.draft != null) return
        // The day of a person takes the whole screen; its arrow leads back to the map.
        if (tab == TAB_MAP && history.open != null) return
        // Nor have the pages below the circle tab a menu.
        if (tab == TAB_CIRCLE && (page != CirclePage.HOME || notifications)) return
        // As drawn, neither have the pages below "Me".
        if (tab == TAB_ME && me != MePage.HOME) return
        val items = listOf(
            MenuItem(stringResource(R.string.tab_map), R.drawable.ic_map, R.drawable.ic_map_bold),
            MenuItem(stringResource(R.string.circle), R.drawable.ic_circle, R.drawable.ic_circle_bold),
            MenuItem(stringResource(R.string.tab_me), R.drawable.ic_me, R.drawable.ic_me_bold),
        )
        BottomMenu(items, tab) { index ->
            page = CirclePage.HOME
            notifications = false
            me = MePage.HOME
            history.close()
            if (index == TAB_CIRCLE) circleSeed()?.let(circle::adopt)
            select(index)
        }
    }

    /** Starts a new place in the circle at a spot; null while its places are not known. */
    private fun startPlace(circleId: String?): ((Double, Double, Origin?) -> Unit)? {
        val circle = map.circle?.takeIf { it.id == circleId } ?: return null
        return { lat, lon, origin -> places.act { places.startPlaceAt(circle.id, circle.places, lat, lon, origin) } }
    }

    private fun openDay(personId: String) {
        val circleId = map.selected.value ?: return
        val circle = map.circle?.takeIf { it.id == circleId }
        val colors = circle?.members.orEmpty().associate { it.personId to it.color }
        val now = System.currentTimeMillis()
        history.show(
            circleId,
            personId,
            map.live.members.value.map {
                dayPerson(it, colors[it.personId] ?: 0, now)
            },
            circle?.places.orEmpty().associate { it.id to it.color },
            map.self,
        )
    }

    @Composable
    private fun statusSignIn() = rememberSignIn(graph.session, status, ::startOver) { status.registerAgain() }

    @Composable
    private fun Me(page: MePage, open: (MePage) -> Unit) {
        val updates = graph.updates
        val statusSignIn = statusSignIn()
        val signIn = rememberSignIn(graph.session, settings, ::startOver) { settings.load() }
        // Once per opening of the tab, not again after each of its pages.
        LaunchedEffect(Unit) { settings.load() }
        val home = { open(MePage.HOME) }
        if (page != MePage.HOME) BackHandler(onBack = home)
        when (page) {
            MePage.HOME -> MeScreen(
                status,
                settings,
                color = map.ownColor,
                ownKeyId = graph.deviceStore.keyId,
                version = updates.search?.text
                    ?: R.string.search_found.takeIf { updates.offer != null }
                    ?: R.string.search_current.takeIf { updates.enabled && updates.upToDate },
                open = {
                    if (it == MePage.STATISTICS) usage.open()
                    open(it)
                },
                statusSignIn = statusSignIn,
                signIn = signIn,
            )
            MePage.NAME -> NameScreen(settings, home, signIn)
            MePage.DEVICES -> DevicesScreen(settings, graph.deviceStore.keyId, home, signIn)
            MePage.VERSION -> VersionScreen(
                updates.search,
                // Not tied to the screen: the answer counts also if the page is left.
                { graph.main.launch { updates.search() }; Unit }.takeIf { updates.enabled },
                home,
            )
            MePage.DIAGNOSTICS -> DiagnosticsScreen(back = home)
            MePage.STATISTICS -> UsageScreen(
                usage,
                back = home,
                signIn = rememberSignIn(graph.session, usage, ::startOver) { usage.retry() },
                colorOf = { id -> map.circle?.members?.firstOrNull { it.personId == id }?.color },
            )
        }
    }

    /** Somebody else signed in, or the data was deleted: nothing the screens hold may be shown to them. */
    private fun startOver() {
        viewModelStore.clear()
        recreate()
    }

    override fun onStart() {
        super.onStart()
        graph.main.launch { graph.updates.check() }
    }

    override fun onResume() {
        super.onResume()
        graph.send()
        graph.syncPush()
        graph.main.launch { graph.updates.resumed() }
    }

    override fun onPause() {
        graph.updates.paused()
        super.onPause()
    }
}
