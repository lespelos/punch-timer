package io.github.lespelos.punchtimer.core.timer

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimerEngineRestoreSummaryTest {
    // PREP 2s, then (WORK 10s, REST 4s) x 3 with no trailing rest: indices 0..5.
    private val config =
        WorkoutConfig(
            rounds = 3,
            prepDurationMs = 2_000,
            workDurationMs = 10_000,
            restDurationMs = 4_000,
        )

    private fun TestScope.engine() = TimerEngine(config, TestClock(this), backgroundScope)

    @Test
    fun `the totals saved in the snapshot carry on after a restore`() =
        runTest {
            val engine = engine()
            advanceTimeBy(5_000)
            val snapshot =
                WorkoutSnapshot(
                    config = config,
                    phaseIndex = 1,
                    phaseAnchorMs = 2_000,
                    pausedRemainingMs = null,
                    savedAtMs = 2_000,
                    completedPrepMs = 2_000,
                )
            assertTrue(engine.restore(snapshot))

            advancePastEnd()

            assertEquals(WorkoutState.Finished, engine.state.value)
            val summary = engine.summary()
            assertEquals(2_000L, summary.prepMs)
            assertEquals(30_000L, summary.workMs)
            assertEquals(8_000L, summary.restMs)
        }

    @Test
    fun `phases that fully elapsed while the process was dead count in full`() =
        runTest {
            val engine = engine()
            advanceTimeBy(20_000)
            // WORK r1 began at t=2s: its 10s and REST r1's 4s are over, we are 4s into WORK r2.
            val snapshot = WorkoutSnapshot(config, 1, 2_000, null, 2_000, completedPrepMs = 2_000)
            assertTrue(engine.restore(snapshot))

            advancePastEnd()

            val summary = engine.summary()
            assertEquals(2_000L, summary.prepMs)
            assertEquals(30_000L, summary.workMs)
            assertEquals(8_000L, summary.restMs)
        }

    @Test
    fun `a paused snapshot restores paused and keeps the time before the pause`() =
        runTest {
            val engine = engine()
            advanceTimeBy(30_000)
            // Paused 4s into WORK r1 (6s left); the saved totals hold the 2s prep.
            val snapshot = WorkoutSnapshot(config, 1, 2_000, 6_000, 6_000, completedPrepMs = 2_000)
            assertTrue(engine.restore(snapshot))
            runCurrent()

            engine.resume()
            advancePastEnd()

            val summary = engine.summary()
            assertEquals(2_000L, summary.prepMs)
            assertEquals(30_000L, summary.workMs)
            assertEquals(8_000L, summary.restMs)
        }

    @Test
    fun `a snapshot written before the totals existed restores with zero totals`() =
        runTest {
            val engine = engine()
            advanceTimeBy(5_000)
            assertTrue(engine.restore(WorkoutSnapshot(config, 1, 2_000, null, 2_000)))

            assertEquals(0L, engine.summary().prepMs)
            assertEquals(0L, engine.summary().workMs)
            assertEquals(0L, engine.summary().restMs)
        }
}
