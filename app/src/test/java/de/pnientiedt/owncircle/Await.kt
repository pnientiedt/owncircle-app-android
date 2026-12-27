package de.pnientiedt.owncircle

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule

/**
 * Waits for what another thread brings, which waitForIdle does not see. Use this instead of waitUntil:
 * that one only sleeps between two looks, and what the other thread sends to the main thread is not
 * run unless the look itself does it. A query of nodes does, a plain value does not.
 */
fun ComposeTestRule.await(condition: () -> Boolean) = waitUntil(5_000) {
    waitForIdle()
    condition()
}

fun ComposeTestRule.await(node: SemanticsMatcher) = await { onAllNodes(node).fetchSemanticsNodes().isNotEmpty() }
