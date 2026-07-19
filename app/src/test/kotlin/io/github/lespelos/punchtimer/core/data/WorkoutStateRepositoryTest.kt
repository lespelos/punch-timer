package io.github.lespelos.punchtimer.core.data

import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.TestClock
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutStateRepositoryTest {
    @Test
    fun `start relays engine state ticks faithfully`() =
        runTest {
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)

            repository.start(
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 0,
                    warningOffsetMs = 0,
                ),
            )
            runCurrent()
            val initial = repository.state.value as WorkoutState.Running
            assertEquals(Phase.WORK, initial.phase)
            assertEquals(5_000L, initial.remainingMs)

            advanceTimeBy(5_000)
            runCurrent()
            assertEquals(WorkoutState.Finished, repository.state.value)
        }

    @Test
    fun `start relays engine events faithfully`() =
        runTest {
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val events = mutableListOf<TimerEvent>()
            val collector = launch { repository.events.collect { events += it } }

            repository.start(
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 1_000,
                    restDurationMs = 1_000,
                    warningOffsetMs = 0,
                ),
            )
            runCurrent()
            advanceTimeBy(1_000) // Work1 -> Rest1
            runCurrent()
            advanceTimeBy(1_000) // Rest1 -> Work2
            runCurrent()
            advanceTimeBy(1_000) // Work2 -> Finished
            runCurrent()

            collector.cancel()
            assertEquals(
                listOf(TimerEvent.PhaseChanged(Phase.REST), TimerEvent.PhaseChanged(Phase.WORK), TimerEvent.Finished),
                events,
            )
        }

    @Test
    fun `pause resume skip delegate to the active engine`() =
        runTest {
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)

            repository.start(
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 3_000,
                    warningOffsetMs = 0,
                ),
            )
            runCurrent()

            repository.pause()
            assertTrue((repository.state.value as WorkoutState.Running).isPaused)

            repository.resume()
            assertFalse((repository.state.value as WorkoutState.Running).isPaused)

            repository.skip()
            runCurrent()
            assertEquals(Phase.REST, (repository.state.value as WorkoutState.Running).phase)
        }

    @Test
    fun `stop returns to Idle and halts the relay`() =
        runTest {
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)

            repository.start(
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 0,
                    warningOffsetMs = 0,
                ),
            )
            runCurrent()

            repository.stop()
            assertEquals(WorkoutState.Idle, repository.state.value)

            advanceTimeBy(10_000)
            runCurrent()
            assertEquals(WorkoutState.Idle, repository.state.value) // no leaked tick job resurrects state
        }

    @Test
    fun `start while already running cleanly replaces the previous engine`() =
        runTest {
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)

            repository.start(
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 0,
                    warningOffsetMs = 0,
                ),
            )
            runCurrent()
            assertEquals(Phase.WORK, (repository.state.value as WorkoutState.Running).phase)

            repository.start(
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 2_000,
                    workDurationMs = 3_000,
                    restDurationMs = 0,
                    warningOffsetMs = 0,
                ),
            )
            runCurrent()
            val afterRestart = repository.state.value as WorkoutState.Running
            assertEquals(Phase.PREP, afterRestart.phase)
            assertEquals(2_000L, afterRestart.remainingMs)

            advanceTimeBy(10_000) // the old engine's ticks, if leaked, would corrupt this
            runCurrent()
            assertEquals(WorkoutState.Finished, repository.state.value) // only the new engine's own sequence
        }

    @Test
    fun `control methods with no active workout are no-ops`() =
        runTest {
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)

            repository.pause()
            repository.resume()
            repository.skip()
            repository.stop()

            assertEquals(WorkoutState.Idle, repository.state.value)
        }
}
