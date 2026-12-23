package io.github.lespelos.punchtimer.core.data

import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.TestClock
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutSnapshot
import io.github.lespelos.punchtimer.core.timer.WorkoutState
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutStateRepositoryRestoreTest {
    // PREP 2s, then (WORK 10s, REST 4s) x 3 with no trailing rest.
    private val config =
        WorkoutConfig(
            rounds = 3,
            prepDurationMs = 2_000,
            workDurationMs = 10_000,
            restDurationMs = 4_000,
            warningOffsetMs = 3_000,
        )

    private fun TestScope.repository(store: FakeWorkoutSnapshotStore) =
        WorkoutStateRepository(TestClock(this), backgroundScope, store)

    /** A repository in its own scope, so [kill] can stop it dead like a process death would. */
    private class Process(
        val scope: CoroutineScope,
        val repository: WorkoutStateRepository,
    ) {
        fun kill() = scope.cancel()
    }

    private fun TestScope.process(store: FakeWorkoutSnapshotStore): Process {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())
        return Process(scope, WorkoutStateRepository(TestClock(this), scope, store))
    }

    private fun WorkoutStateRepository.running() = state.value as WorkoutState.Running

    @Test
    fun `start persists a snapshot of the first phase`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val repository = repository(store)

            repository.start(config)
            runCurrent()

            val snapshot = store.snapshot
            assertNotNull(snapshot)
            assertEquals(config, snapshot!!.config)
            assertEquals(0, snapshot.phaseIndex)
            assertNull(snapshot.pausedRemainingMs)
        }

    @Test
    fun `snapshot is rewritten on phase change but not on every tick`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val repository = repository(store)
            repository.start(config)
            runCurrent()
            val savesAfterStart = store.saveCount

            advanceTimeBy(1_900) // ~9 ticks inside PREP
            runCurrent()
            assertEquals(savesAfterStart, store.saveCount)

            advanceTimeBy(200) // crosses into WORK r1
            runCurrent()
            assertEquals(savesAfterStart + 1, store.saveCount)
            assertEquals(1, store.snapshot!!.phaseIndex)
        }

    @Test
    fun `pause and resume are persisted`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val repository = repository(store)
            repository.start(config)
            advanceTimeBy(5_000)
            runCurrent()

            repository.pause()
            runCurrent()
            assertEquals(7_000L, store.snapshot!!.pausedRemainingMs)

            repository.resume()
            runCurrent()
            assertNull(store.snapshot!!.pausedRemainingMs)
        }

    @Test
    fun `skip is persisted`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val repository = repository(store)
            repository.start(config)
            runCurrent()

            repository.skip()
            runCurrent()

            assertEquals(1, store.snapshot!!.phaseIndex)
        }

    @Test
    fun `stop clears the snapshot`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val repository = repository(store)
            repository.start(config)
            runCurrent()

            repository.stop()

            assertNull(store.snapshot)
        }

    @Test
    fun `finishing clears the snapshot`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val repository = repository(store)
            repository.start(config.copy(prepDurationMs = 0, rounds = 1))
            runCurrent()

            advanceTimeBy(10_000)
            runCurrent()

            assertEquals(WorkoutState.Finished, repository.state.value)
            assertNull(store.snapshot)
        }

    @Test
    fun `a second process restores the workout the first one was running`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val first = process(store)
            first.repository.start(config)
            advanceTimeBy(5_000)
            runCurrent()
            first.kill()
            advanceTimeBy(20_000) // dead until t=25s

            val restored = repository(store)
            assertTrue(restored.restore())

            val state = restored.running()
            // WORK r1 began at 2s; at 25s: 10s work + 4s rest done, 9s into WORK r2 (1s left).
            assertEquals(Phase.WORK, state.phase)
            assertEquals(2, state.round)
            assertEquals(1_000L, state.remainingMs)
            assertFalse(state.isPaused)
        }

    @Test
    fun `restore resumes ticking and finishes the workout`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val first = process(store)
            first.repository.start(config)
            advanceTimeBy(5_000)
            runCurrent()
            first.kill()
            val restored = repository(store)
            restored.restore()
            runCurrent()

            advanceTimeBy(40_000)
            runCurrent()

            assertEquals(WorkoutState.Finished, restored.state.value)
            assertNull(store.snapshot)
        }

    @Test
    fun `restore re-persists so a second death is also recoverable`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val first = process(store)
            first.repository.start(config)
            advanceTimeBy(5_000)
            runCurrent()
            first.kill()
            advanceTimeBy(1_000)
            val second = process(store)
            second.repository.restore()
            runCurrent()
            second.kill()
            advanceTimeBy(1_000)

            val third = repository(store)

            assertTrue(third.restore())
            assertEquals(Phase.WORK, third.running().phase)
            assertEquals(1, third.running().round)
        }

    @Test
    fun `a paused workout is restored paused`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val first = process(store)
            first.repository.start(config)
            advanceTimeBy(5_000)
            runCurrent()
            first.repository.pause()
            runCurrent()
            first.kill()
            advanceTimeBy(60_000)

            val restored = repository(store)
            assertTrue(restored.restore())

            val state = restored.running()
            assertTrue(state.isPaused)
            assertEquals(1, state.round)
            assertEquals(7_000L, state.remainingMs)
        }

    @Test
    fun `restore emits no phase events`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val first = process(store)
            first.repository.start(config)
            runCurrent()
            first.kill()
            advanceTimeBy(20_000)
            val restored = repository(store)
            val events = mutableListOf<TimerEvent>()
            backgroundScope.launch { restored.events.collect { events += it } }
            runCurrent()

            restored.restore()
            runCurrent()

            assertTrue(events.isEmpty())
        }

    @Test
    fun `restore returns false and leaves state idle when there is no snapshot`() =
        runTest {
            val repository = repository(FakeWorkoutSnapshotStore())

            assertFalse(repository.restore())
            assertEquals(WorkoutState.Idle, repository.state.value)
        }

    @Test
    fun `restore discards a snapshot of a workout that already ended`() =
        runTest {
            val store = FakeWorkoutSnapshotStore(WorkoutSnapshot(config, 1, 2_000, null, 2_000))
            advanceTimeBy(120_000)
            val repository = repository(store)

            assertFalse(repository.restore())

            assertEquals(WorkoutState.Idle, repository.state.value)
            assertNull(store.snapshot)
        }

    @Test
    fun `restore is a no-op returning true when a workout is already running`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val repository = repository(store)
            repository.start(config)
            runCurrent()
            val before = repository.state.value

            assertTrue(repository.restore())

            assertEquals(before, repository.state.value)
        }

    @Test
    fun `restore does not resurrect a workout after stop`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val repository = repository(store)
            repository.start(config)
            runCurrent()
            repository.stop()

            assertFalse(repository.restore())
        }

    @Test
    fun `starting a new workout overwrites an older snapshot`() =
        runTest {
            val store = FakeWorkoutSnapshotStore(WorkoutSnapshot(config, 4, 0, null, 0))
            val repository = repository(store)

            repository.start(config.copy(rounds = 1))
            runCurrent()

            assertEquals(1, store.snapshot!!.config.rounds)
            assertEquals(0, store.snapshot!!.phaseIndex)
        }
}
