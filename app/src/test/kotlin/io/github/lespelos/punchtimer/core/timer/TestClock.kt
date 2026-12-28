package io.github.lespelos.punchtimer.core.timer

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope

/** Reads virtual time from a [TestScope]'s scheduler, so [kotlinx.coroutines.delay] inside
 *  the engine and a test's `advanceTimeBy` stay in lockstep without a real Thread.sleep. */
@OptIn(ExperimentalCoroutinesApi::class)
class TestClock(
    private val testScope: TestScope,
) : Clock {
    override fun elapsedRealtimeMs(): Long = testScope.testScheduler.currentTime
}

/** Runs a workout to its end. `advanceUntilIdle()` is no use here: it leaves the engine's tick loop, which
 *  runs in a background scope, untouched. */
@OptIn(ExperimentalCoroutinesApi::class)
fun TestScope.advancePastEnd() {
    testScheduler.advanceTimeBy(PAST_END_MS)
    testScheduler.runCurrent()
}

private const val PAST_END_MS = 10_000_000L
