package de.pnientiedt.owncircle.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.R
import de.pnientiedt.owncircle.pairing.PairingClient
import de.pnientiedt.owncircle.pairing.homeWifi
import de.pnientiedt.owncircle.service.LocationSource
import de.pnientiedt.owncircle.service.StateStore
import de.pnientiedt.owncircle.service.TrackingService
import de.pnientiedt.owncircle.status.deviceState
import kotlinx.coroutines.launch
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

class MainActivity : ComponentActivity() {
    private val graph by lazy { AppGraph.get(this) }

    private val onboarding by viewModels<OnboardingViewModel> {
        viewModelFactory {
            initializer {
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
                val app = applicationContext
                StatusViewModel(
                    StateStore(app), graph.deviceStore, graph.queue::count, { deviceState(app) }, graph.registration,
                    { TrackingService.refresh(app) },
                )
            }
        }
    }

    private val circle by viewModels<CircleViewModel> {
        viewModelFactory {
            initializer {
                CircleViewModel(
                    graph.backend, graph.api.serverUrl, graph::reloadPlaces,
                    PairingClient(homeWifi(applicationContext))::deliver, graph.prefs, names::ask,
                )
            }
        }
    }

    private val places by viewModels<PlacesViewModel> {
        viewModelFactory {
            initializer {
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface {
                    val tick = rememberTick()
                    val step = remember(tick, onboarding.busy, onboarding.step) { onboarding.step }
                    Column(Modifier.safeDrawingPadding()) {
                        Update()
                        if (step != Step.DONE) {
                            val signIn = rememberSignIn(graph.session, onboarding, ::startOver) { onboarding.signedIn() }
                            OnboardingScreen(onboarding, step, signIn)
                        } else {
                            Tabs()
                        }
                    }
                }
            }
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
    private fun Tabs() {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        LeftoverPairing(circle)
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(names) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { names.check() } }
        NameQuestion(names, rememberSignIn(graph.session, names, ::startOver) { names.check() })
        // The other tabs load when they are opened.
        LaunchedEffect(names.renamed) {
            if (names.renamed == 0) return@LaunchedEffect
            if (tab == 1) circle.load()
            if (tab == 3) settings.load()
        }
        Column {
            PrimaryTabRow(tab) {
                listOf(R.string.tab_status, R.string.circle, R.string.tab_places, R.string.tab_settings)
                    .forEachIndexed { index, title ->
                        Tab(tab == index, { tab = index }, text = { Text(stringResource(title), maxLines = 1) })
                    }
            }
            when (tab) {
                0 -> StatusScreen(status, rememberSignIn(graph.session, status, ::startOver) { status.registerAgain() })
                1 -> CircleScreen(circle, signIn = rememberSignIn(graph.session, circle, ::startOver) { circle.load() })
                2 -> PlacesScreen(places, rememberSignIn(graph.session, places, ::startOver) { places.load() })
                else -> {
                    val updates = graph.updates
                    SettingsScreen(
                        settings,
                        graph.deviceStore.keyId,
                        updates.search,
                        // Not tied to the screen: the answer counts also if the tab is left.
                        { graph.main.launch { updates.search() }; Unit }.takeIf { updates.enabled },
                        rememberSignIn(graph.session, settings, ::startOver) { settings.load() },
                    )
                }
            }
        }
    }

    /** Somebody else signed in: nothing the screens hold may be shown to them. */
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
        graph.main.launch { graph.updates.resumed() }
    }

    override fun onPause() {
        graph.updates.paused()
        super.onPause()
    }
}
