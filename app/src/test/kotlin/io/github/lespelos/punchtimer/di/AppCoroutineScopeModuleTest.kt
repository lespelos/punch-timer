package io.github.lespelos.punchtimer.di

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCoroutineScopeModuleTest {
    @Test
    fun `a failing child coroutine does not cancel the scope`() =
        runBlocking {
            val scope = AppCoroutineScopeModule.provideApplicationScope()

            // Capture the failure via a CoroutineExceptionHandler instead of letting it reach
            // the JVM's default uncaught-exception handling: an uncaught exception with no
            // handler is picked up by kotlinx-coroutines-test's global tracking and can be
            // spuriously reported against a *different*, unrelated runTest()-based test that
            // happens to run afterwards in the same test JVM (UncaughtExceptionsBeforeTest).
            val caught = mutableListOf<Throwable>()
            val handler = CoroutineExceptionHandler { _, throwable -> caught.add(throwable) }
            val failingChild = scope.launch(handler) { throw IllegalStateException("boom") }
            failingChild.join()

            assertEquals(1, caught.size)
            assertTrue(caught.single() is IllegalStateException)

            val isScopeActive = scope.coroutineContext[Job]?.isActive ?: false
            assertTrue("SupervisorJob scope must survive a child failure", isScopeActive)

            val secondChild = scope.launch { /* no-op: proves the scope still accepts new work */ }
            secondChild.join()
            assertTrue(secondChild.isCompleted)

            scope.cancel()
        }
}
