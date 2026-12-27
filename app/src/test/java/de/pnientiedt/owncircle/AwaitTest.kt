package de.pnientiedt.owncircle

import android.os.Handler
import android.os.Looper
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
class AwaitTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    /** As an answer of another thread arrives: as a message to the main thread. */
    @Test
    fun `waiting for a plain value takes what another thread sends to the main thread`() {
        var arrived = false
        val main = Handler(Looper.getMainLooper())
        thread {
            Thread.sleep(200)
            main.post { arrived = true }
        }

        compose.await { arrived }
    }
}
