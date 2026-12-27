package io.github.lespelos.punchtimer.core.timer

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimerEngineSummaryTest {
    // The issue's example: 12 rounds of 3:00, 1:00 rest, 0:10 prep.
    private val config =
        WorkoutConfig(
            rounds = 12,
            prepDurationMs = 10_000,
            workDurationMs = 180_000,
            restDurationMs = 60_000,
        )

    private fun TestScope.engine(config: WorkoutConfig = this@TimerEngineSummaryTest.config) =
        TimerEngine(config, TestClock(this), backgroundScope)

    private fun assertSummary(
        engine: TimerEngine,
        durationMs: Long,
        workMs: Long,
        restMs: Long,
        prepMs: Long = 10_000,
    ) {
        val summary = engine.summary()
        assertEquals(prepMs, summary.prepMs)
        assertEquals(workMs, summary.workMs)
        assertEquals(restMs, summary.restMs)
        assertEquals(durationMs, summary.durationMs)
        assertEquals(config, summary.config)
    }

    @Test
    fun `nothing skipped gives 47 10, 36 00 and 11 00`() =
        runTest {
            val engine = engine()
            engine.start()
            advancePastEnd()

            assertEquals(WorkoutState.Finished, engine.state.value)
            assertSummary(engine, durationMs = 2_830_000, workMs = 2_160_000, restMs = 660_000)
        }

    @Test
    fun `a rest skipped after 20 seconds gives 46 30 and 10 20 of rest`() =
        runTest {
            val engine = engine()
            engine.start()
            // prep 10s + work 180s, then 20s into the first rest.
            advanceTimeBy(10_000 + 180_000 + 20_000)
            runCurrent()
            engine.skip()
            advancePastEnd()

            assertEquals(WorkoutState.Finished, engine.state.value)
            assertSummary(engine, durationMs = 2_790_000, workMs = 2_160_000, restMs = 620_000)
        }

    @Test
    fun `five minutes paused counts for nothing`() =
        runTest {
            val engine = engine()
            engine.start()
            advanceTimeBy(10_000 + 90_000) // halfway through the first work phase
            runCurrent()
            engine.pause()
            advanceTimeBy(300_000)
            runCurrent()
            engine.resume()
            advancePastEnd()

            assertEquals(WorkoutState.Finished, engine.state.value)
            assertSummary(engine, durationMs = 2_830_000, workMs = 2_160_000, restMs = 660_000)
        }

    @Test
    fun `a work phase skipped after 30 seconds counts only those 30 seconds`() =
        runTest {
            val engine = engine(config.copy(rounds = 2))
            engine.start()
            advanceTimeBy(10_000 + 30_000)
            runCurrent()
            engine.skip()
            advancePastEnd()

            val summary = engine.summary()
            assertEquals(30_000L + 180_000L, summary.workMs)
            assertEquals(60_000L, summary.restMs)
        }

    @Test
    fun `skipping while paused counts the time before the pause`() =
        runTest {
            val engine = engine(config.copy(rounds = 1))
            engine.start()
            advanceTimeBy(10_000 + 40_000)
            runCurrent()
            engine.pause()
            advanceTimeBy(120_000)
            runCurrent()
            engine.skip()
            runCurrent()

            assertEquals(WorkoutState.Finished, engine.state.value)
            val summary = engine.summary()
            assertEquals(10_000L, summary.prepMs)
            assertEquals(40_000L, summary.workMs)
            assertEquals(0L, summary.restMs)
        }

    @Test
    fun `without prep or rest only work is counted`() =
        runTest {
            val engine =
                engine(WorkoutConfig(rounds = 2, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 0))
            engine.start()
            advancePastEnd()

            val summary = engine.summary()
            assertEquals(0L, summary.prepMs)
            assertEquals(10_000L, summary.workMs)
            assertEquals(0L, summary.restMs)
            assertEquals(10_000L, summary.durationMs)
        }
}
