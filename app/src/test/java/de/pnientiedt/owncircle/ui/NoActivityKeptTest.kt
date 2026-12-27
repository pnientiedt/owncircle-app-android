package de.pnientiedt.owncircle.ui

import android.app.Activity
import android.app.Application
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModel
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import de.pnientiedt.owncircle.AppGraph
import de.pnientiedt.owncircle.FakeBackend
import de.pnientiedt.owncircle.tracking.Places
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import de.pnientiedt.owncircle.account.AppPrefs
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap

/** A view model outlives its activity when the screen is drawn anew, so it must not hold on to one. */
@RunWith(RobolectricTestRunner::class)
class NoActivityKeptTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()

    /** The way through the fields of the app's own objects and lambdas to an activity, if there is one. */
    private fun wayToActivity(start: Any): String? {
        val seen: MutableSet<Any> = Collections.newSetFromMap(IdentityHashMap())
        val open = ArrayDeque(listOf(start to start.javaClass.simpleName))
        while (open.isNotEmpty()) {
            val (value, way) = open.removeFirst()
            if (value is Activity) return way
            if (!seen.add(value)) continue
            var type: Class<*>? = value.javaClass
            while (type != null && type.name.startsWith("de.pnientiedt")) {
                type.declaredFields.filterNot { Modifier.isStatic(it.modifiers) || it.type.isPrimitive }.forEach {
                    it.isAccessible = true
                    val next = it.get(value)
                    if (next != null) open.add(next to "$way.${it.name}")
                }
                type = type.superclass
            }
        }
        return null
    }

    @Test
    fun `no view model holds the activity`() {
        AppPrefs(app).onboarded = true
        AppGraph.get(app).backend = FakeBackend().apply { circle(places = listOf(Places.home())) }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithText("Circle").performClick()
            // Opening a place makes its view model.
            compose.onNode(hasText("100 m", substring = true) and hasClickAction()).performClick()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("Me").performClick()
            compose.waitForIdle()
            var found = emptyList<String>()
            scenario.onActivity { activity ->
                val store = activity.viewModelStore
                val models = store.keys().mapNotNull { key ->
                    store.javaClass.getMethod("get", String::class.java).invoke(store, key) as ViewModel?
                }
                // AccountViewModel gets its callbacks anew from every activity.
                found = models.filterNot { it is AccountViewModel }.mapNotNull(::wayToActivity)
            }
            assertEquals(emptyList<String>(), found)
        }
    }
}
