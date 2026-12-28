package io.github.lespelos.punchtimer.core.data

import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.TestClock
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.core.timer.advancePastEnd
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutStateRepositoryFinishedTest {
    // PREP 2s, then (WORK 10s, REST 4s) x 3 with no trailing rest.
    private val config =
        WorkoutConfig(
            rounds = 3,
            prepDurationMs = 2_000,
            workDurationMs = 10_000,
            restDurationMs = 4_000,
        )

    private fun TestScope.repository(store: FakeWorkoutSnapshotStore = FakeWorkoutSnapshotStore()) =
        WorkoutStateRepository(TestClock(this), backgroundScope, store)

    @Test
    fun `there is no finished workout before one ends`() =
        runTest {
            val repository = repository()
            assertNull(repository.finishedWorkout.value)

            repository.start(config)
            runCurrent()

            assertNull(repository.finishedWorkout.value)
        }

    @Test
    fun `a workout that runs to its end leaves its config and measured time`() =
        runTest {
            val repository = repository()
            repository.start(config)
            advancePastEnd()

            assertEquals(WorkoutState.Finished, repository.state.value)
            val summary = repository.finishedWorkout.value!!
            assertEquals(config, summary.config)
            assertEquals(2_000L, summary.prepMs)
            assertEquals(30_000L, summary.workMs)
            assertEquals(8_000L, summary.restMs)
            assertEquals(40_000L, summary.durationMs)
        }

    @Test
    fun `the summary is still there once stop() has returned the state to idle`() =
        runTest {
            val repository = repository()
            repository.start(config)
            advancePastEnd()

            repository.stop()

            assertEquals(WorkoutState.Idle, repository.state.value)
            assertNull(repository.activeConfig.value)
            assertEquals(config, repository.finishedWorkout.value!!.config)
        }

    @Test
    fun `the summary is set before the state turns to Finished`() =
        runTest {
            val repository = repository()
            val seenWithSummary = mutableListOf<Boolean>()
            backgroundScope.launch {
                repository.state.collect { state ->
                    if (state is WorkoutState.Finished) seenWithSummary += repository.finishedWorkout.value != null
                }
            }
            repository.start(config)
            advancePastEnd()

            assertEquals(listOf(true), seenWithSummary)
        }

    @Test
    fun `skipping the last phase finishes with the time spent so far`() =
        runTest {
            val repository = repository()
            repository.start(config.copy(prepDurationMs = 0, rounds = 1))
            runCurrent()
            advanceTimeBy(3_000)
            runCurrent()

            repository.skip()

            assertEquals(WorkoutState.Finished, repository.state.value)
            assertEquals(3_000L, repository.finishedWorkout.value!!.workMs)
        }

    @Test
    fun `stopping a workout midway leaves no summary`() =
        runTest {
            val repository = repository()
            repository.start(config)
            advanceTimeBy(5_000)
            runCurrent()

            repository.stop()

            assertNull(repository.finishedWorkout.value)
        }

    @Test
    fun `the snapshot carries the time of the phases that already ended`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val repository = repository(store)
            repository.start(config)
            runCurrent()
            advanceTimeBy(2_000 + 10_000 + 1_000) // prep and work r1 are over, 1s into rest
            runCurrent()

            val snapshot = store.snapshot!!
            assertEquals(2, snapshot.phaseIndex)
            assertEquals(2_000L, snapshot.completedPrepMs)
            assertEquals(10_000L, snapshot.completedWorkMs)
            assertEquals(0L, snapshot.completedRestMs)
        }

    @Test
    fun `a workout restored after process death finishes with the totals of both processes`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
            val first = WorkoutStateRepository(TestClock(this), scope, store)
            first.start(config)
            advanceTimeBy(2_000 + 10_000 + 1_000)
            runCurrent()
            scope.cancel() // killed 1s into REST r1
            advanceTimeBy(20_000) // dead until t=33s: rest r1 over, work r2 over, rest r2 over

            val restored = repository(store)
            assertTrue(restored.restore())
            assertEquals(Phase.WORK, (restored.state.value as WorkoutState.Running).phase)
            advancePastEnd()

            assertNotNull(restored.finishedWorkout.value)
            val summary = restored.finishedWorkout.value!!
            assertEquals(2_000L, summary.prepMs)
            assertEquals(30_000L, summary.workMs)
            assertEquals(8_000L, summary.restMs)
        }
}
