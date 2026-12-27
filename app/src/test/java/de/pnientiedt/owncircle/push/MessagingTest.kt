package de.pnientiedt.owncircle.push

import com.google.android.gms.tasks.TaskCompletionSource
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MessagingTest {
    @Test
    fun `a task that never ends does not outlast the timeout`() = runTest {
        val task = TaskCompletionSource<String>().task

        assertNull(withTimeoutOrNull(1_000) { task.await() })
    }
}
