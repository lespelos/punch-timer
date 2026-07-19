package io.github.lespelos.punchtimer.di

import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCoroutineScopeModuleTest {
    @Test
    fun `a failing child coroutine does not cancel the scope`() =
        runBlocking {
            val scope = AppCoroutineScopeModule.provideApplicationScope()

            // Expected: this prints a stack trace to stderr (default uncaught-exception
            // handling for a coroutine with no handler) — that's normal, not a test failure.
            val failingChild = scope.launch { throw IllegalStateException("boom") }
            failingChild.join()

            val isScopeActive = scope.coroutineContext[Job]?.isActive ?: false
            assertTrue("SupervisorJob scope must survive a child failure", isScopeActive)

            val secondChild = scope.launch { /* no-op: proves the scope still accepts new work */ }
            secondChild.join()
            assertTrue(secondChild.isCompleted)

            scope.cancel()
        }
}
