package de.pnientiedt.owncircle.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.service.StateStore
import de.pnientiedt.owncircle.service.TrackingService
import de.pnientiedt.owncircle.status.deviceState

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
                )
            }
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
                    Box(Modifier.safeDrawingPadding()) {
                        if (step != Step.DONE) {
                            val signIn = rememberSignIn(graph.session, onboarding) { onboarding.signedIn() }
                            OnboardingScreen(onboarding, step, signIn)
                        } else {
                            val signIn = rememberSignIn(graph.session, status) { status.registerAgain() }
                            StatusScreen(status, signIn)
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        graph.send()
    }
}
