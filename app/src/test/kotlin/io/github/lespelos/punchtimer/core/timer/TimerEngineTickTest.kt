package io.github.lespelos.punchtimer.core.timer

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimerEngineTickTest {
    private fun remainingMs(engine: TimerEngine) = (engine.state.value as WorkoutState.Running).remainingMs

    @Test
    fun `ticks land on whole seconds even when resumed in the middle of one`() =
        runTest {
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 1,
                            prepDurationMs = 0,
                            workDurationMs = 5_000,
                            restDurationMs = 0,
                            warningOffsetMs = 0,
                        ),
                    clock = TestClock(this),
                    scope = this,
                    tickIntervalMs = 300,
                )

            engine.start()
            runCurrent()
            assertEquals(5_000L, remainingMs(engine))

            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(4_000L, remainingMs(engine))

            advanceTimeBy(300)
            runCurrent()
            engine.pause()
            engine.resume()
            runCurrent()
            assertEquals(3_700L, remainingMs(engine))

            advanceTimeBy(700)
            runCurrent()
            assertEquals(3_000L, remainingMs(engine))

            engine.stop()
        }
}
