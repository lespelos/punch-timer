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
