package io.github.lespelos.punchtimer.core.timer

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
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
class TimerEngineRestoreTest {
    // PREP 2s, then (WORK 10s, REST 4s) x 3 with no trailing rest: indices 0..5.
    private val config =
        WorkoutConfig(
            rounds = 3,
            prepDurationMs = 2_000,
            workDurationMs = 10_000,
            restDurationMs = 4_000,
            warningOffsetMs = 3_000,
        )

    private fun TestScope.engine() = TimerEngine(config, TestClock(this), backgroundScope)

    private fun snapshot(
        phaseIndex: Int,
        anchorMs: Long = 0,
        pausedRemainingMs: Long? = null,
        savedAtMs: Long = 0,
    ) = WorkoutSnapshot(config, phaseIndex, anchorMs, pausedRemainingMs, savedAtMs)

    private fun running(engine: TimerEngine) = engine.state.value as WorkoutState.Running

    @Test
    fun `restores mid-phase from the anchor`() =
        runTest {
            val engine = engine()
            advanceTimeBy(5_000)

            // Phase 1 (WORK, round 1) began at t=2s; the process died and we are back at t=5s.
            assertTrue(engine.restore(snapshot(phaseIndex = 1, anchorMs = 2_000)))

            val state = running(engine)
            assertEquals(Phase.WORK, state.phase)
            assertEquals(1, state.round)
            assertEquals(3, state.totalRounds)
            assertEquals(7_000L, state.remainingMs)
            assertFalse(state.isPaused)
        }

    @Test
    fun `fast-forwards across several phases that elapsed while dead`() =
        runTest {
            val engine = engine()
            advanceTimeBy(20_000)

            // WORK r1 began at t=2s: 10s work + 4s rest are over by t=16s, leaving 4s into WORK r2.
            assertTrue(engine.restore(snapshot(phaseIndex = 1, anchorMs = 2_000)))

            val state = running(engine)
            assertEquals(Phase.WORK, state.phase)
            assertEquals(2, state.round)
            assertEquals(6_000L, state.remainingMs)
        }

    @Test
    fun `restored workout keeps ticking and carries on to the following phases`() =
        runTest {
            val engine = engine()
            val events = mutableListOf<TimerEvent>()
            backgroundScope.launch { engine.events.collect { events += it } }
            advanceTimeBy(5_000)
            engine.restore(snapshot(phaseIndex = 1, anchorMs = 2_000))
            runCurrent()

            advanceTimeBy(3_000) // 4s left of WORK after this; 3s warning offset not reached yet
            runCurrent()
            assertEquals(4_000L, running(engine).remainingMs)

            advanceTimeBy(4_000)
            runCurrent()
            assertEquals(Phase.REST, running(engine).phase)
            assertTrue(events.contains(TimerEvent.PhaseChanged(Phase.REST)))
        }

    @Test
    fun `fires the warning of a restored phase that has not reached it yet`() =
        runTest {
            val engine = engine()
            val events = mutableListOf<TimerEvent>()
            backgroundScope.launch { engine.events.collect { events += it } }
            advanceTimeBy(5_000)
            engine.restore(snapshot(phaseIndex = 1, anchorMs = 2_000)) // 7s left, offset 3s
            runCurrent()
            assertTrue(events.isEmpty())

            advanceTimeBy(4_500)
            runCurrent()

            assertTrue(events.contains(TimerEvent.WarningReached))
        }

    @Test
    fun `does not fire a stale warning when restored inside the warning window`() =
        runTest {
            val engine = engine()
            val events = mutableListOf<TimerEvent>()
            backgroundScope.launch { engine.events.collect { events += it } }
            advanceTimeBy(10_000)
            engine.restore(snapshot(phaseIndex = 1, anchorMs = 2_000)) // 2s left, inside the 3s window
            runCurrent()

            advanceTimeBy(1_000)
            runCurrent()

            assertFalse(events.contains(TimerEvent.WarningReached))
        }

    @Test
    fun `restore emits no events for phases that passed while dead`() =
        runTest {
            val engine = engine()
            val events = mutableListOf<TimerEvent>()
            backgroundScope.launch { engine.events.collect { events += it } }
            advanceTimeBy(20_000)

            engine.restore(snapshot(phaseIndex = 1, anchorMs = 2_000))
            runCurrent()

            assertTrue(events.isEmpty())
        }

    @Test
    fun `restore fails when the workout already ended`() =
        runTest {
            val engine = engine()
            advanceTimeBy(60_000) // total workout is 2 + 3x10 + 2x4 = 40s

            assertFalse(engine.restore(snapshot(phaseIndex = 1, anchorMs = 2_000)))

            assertEquals(WorkoutState.Idle, engine.state.value)
        }

    @Test
    fun `restore fails when the clock went backwards (reboot)`() =
        runTest {
            val engine = engine()
            advanceTimeBy(1_000)

            assertFalse(engine.restore(snapshot(phaseIndex = 1, anchorMs = 500_000)))

            assertEquals(WorkoutState.Idle, engine.state.value)
        }

    @Test
    fun `restore fails for a phase index outside the sequence`() =
        runTest {
            val engine = engine()

            assertFalse(engine.restore(snapshot(phaseIndex = 6)))
            assertFalse(engine.restore(snapshot(phaseIndex = -1)))
        }

    @Test
    fun `restore fails when the engine is already running`() =
        runTest {
            val engine = engine()
            engine.start()

            assertFalse(engine.restore(snapshot(phaseIndex = 3)))
        }

    @Test
    fun `restores a paused workout paused with its remaining time, however long it was dead`() =
        runTest {
            val engine = engine()
            advanceTimeBy(30 * 60 * 1000L)

            val snapshot = snapshot(phaseIndex = 3, pausedRemainingMs = 6_500, savedAtMs = 29 * 60 * 1000L)
            assertTrue(engine.restore(snapshot))

            val state = running(engine)
            assertEquals(Phase.WORK, state.phase)
            assertEquals(2, state.round)
            assertEquals(6_500L, state.remainingMs)
            assertTrue(state.isPaused)
            advanceTimeBy(10_000)
            runCurrent()
            assertEquals(6_500L, running(engine).remainingMs)
        }

    @Test
    fun `a restored paused workout resumes counting from where it was`() =
        runTest {
            val engine = engine()
            advanceTimeBy(5_000)
            engine.restore(snapshot(phaseIndex = 3, pausedRemainingMs = 6_000, savedAtMs = 4_000))

            engine.resume()
            advanceTimeBy(2_000)
            runCurrent()

            assertEquals(4_000L, running(engine).remainingMs)
        }

    @Test
    fun `restore rejects a paused snapshot older than the maximum age`() =
        runTest {
            val engine = engine()
            advanceTimeBy(MAX_PAUSED_SNAPSHOT_AGE_MS + 1)

            assertFalse(engine.restore(snapshot(phaseIndex = 1, pausedRemainingMs = 5_000, savedAtMs = 0)))
        }

    @Test
    fun `restore rejects a paused snapshot saved in the future (reboot)`() =
        runTest {
            val engine = engine()
            advanceTimeBy(1_000)

            assertFalse(engine.restore(snapshot(phaseIndex = 1, pausedRemainingMs = 5_000, savedAtMs = 900_000)))
        }

    @Test
    fun `snapshot is null until a workout is running`() =
        runTest {
            val engine = engine()

            assertNull(engine.snapshot())
        }

    @Test
    fun `snapshot captures phase index and anchor of a running workout`() =
        runTest {
            val engine = engine()
            engine.start()
            advanceTimeBy(2_000) // PREP over, WORK r1 begins at t=2s
            runCurrent()
            advanceTimeBy(3_000)
            runCurrent()

            val snapshot = engine.snapshot()

            assertNotNull(snapshot)
            assertEquals(config, snapshot!!.config)
            assertEquals(1, snapshot.phaseIndex)
            assertEquals(2_000L, snapshot.phaseAnchorMs)
            assertNull(snapshot.pausedRemainingMs)
            assertEquals(5_000L, snapshot.savedAtMs)
        }

    @Test
    fun `snapshot of a paused workout carries the frozen remaining time`() =
        runTest {
            val engine = engine()
            engine.start()
            advanceTimeBy(5_000)
            runCurrent()
            engine.pause()

            val snapshot = engine.snapshot()!!

            assertEquals(7_000L, snapshot.pausedRemainingMs)
            assertEquals(1, snapshot.phaseIndex)
        }

    @Test
    fun `snapshot round-trips through restore`() =
        runTest {
            val first = engine()
            first.start()
            advanceTimeBy(15_000) // inside REST r1 (index 2), began at t=12s
            runCurrent()
            val snapshot = first.snapshot()!!
            first.stop()

            advanceTimeBy(500) // the process is dead for half a second
            val second = engine()
            assertTrue(second.restore(snapshot))

            val state = running(second)
            assertEquals(Phase.REST, state.phase)
            assertEquals(1, state.round)
            assertEquals(500L, state.remainingMs) // REST began at 12s; now 15.5s of its 4s span
        }
}
