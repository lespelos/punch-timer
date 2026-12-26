package io.github.lespelos.punchtimer.core.timer

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimerEngineTest {
    private fun runningState(state: WorkoutState): WorkoutState.Running {
        assertTrue("expected Running but was $state", state is WorkoutState.Running)
        return state as WorkoutState.Running
    }

    @Test
    fun `single round with no prep or rest runs work then finishes`() =
        runTest {
            val clock = TestClock(this)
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
                    clock = clock,
                    scope = this,
                )

            engine.start()
            runCurrent()
            val initial = runningState(engine.state.value)
            assertEquals(Phase.WORK, initial.phase)
            assertEquals(1, initial.round)
            assertEquals(1, initial.totalRounds)
            assertEquals(5_000L, initial.remainingMs)

            advanceTimeBy(5_000)
            runCurrent()
            assertEquals(WorkoutState.Finished, engine.state.value)
        }

    @Test
    fun `multi-round sequence has no trailing rest and correct round numbers`() =
        runTest {
            val clock = TestClock(this)
            val phases = mutableListOf<Pair<Phase, Int>>()
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 3,
                            prepDurationMs = 1_000,
                            workDurationMs = 2_000,
                            restDurationMs = 1_000,
                            warningOffsetMs = 0,
                        ),
                    clock = clock,
                    scope = this,
                )
            val collector =
                launch {
                    engine.state.collect { state ->
                        if (state is WorkoutState.Running && phases.lastOrNull() != state.phase to state.round) {
                            phases += state.phase to state.round
                        }
                    }
                }

            engine.start()
            runCurrent()
            advanceTimeBy(1_000) // Prep -> Work1
            runCurrent()
            advanceTimeBy(2_000) // Work1 -> Rest1
            runCurrent()
            advanceTimeBy(1_000) // Rest1 -> Work2
            runCurrent()
            advanceTimeBy(2_000) // Work2 -> Rest2
            runCurrent()
            advanceTimeBy(1_000) // Rest2 -> Work3
            runCurrent()
            advanceTimeBy(2_000) // Work3 -> Finished
            runCurrent()

            collector.cancel()
            assertEquals(
                listOf(
                    Phase.PREP to 0,
                    Phase.WORK to 1,
                    Phase.REST to 1,
                    Phase.WORK to 2,
                    Phase.REST to 2,
                    Phase.WORK to 3,
                ),
                phases,
            )
            assertEquals(WorkoutState.Finished, engine.state.value)
        }

    @Test
    fun `zero duration prep and rest are skipped entirely`() =
        runTest {
            val clock = TestClock(this)
            val phases = mutableListOf<Pair<Phase, Int>>()
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 2,
                            prepDurationMs = 0,
                            workDurationMs = 1_000,
                            restDurationMs = 0,
                            warningOffsetMs = 0,
                        ),
                    clock = clock,
                    scope = this,
                )
            val collector =
                launch {
                    engine.state.collect { state ->
                        if (state is WorkoutState.Running && phases.lastOrNull() != state.phase to state.round) {
                            phases += state.phase to state.round
                        }
                    }
                }

            engine.start()
            runCurrent()
            advanceTimeBy(1_000)
            runCurrent()
            advanceTimeBy(1_000)
            runCurrent()

            collector.cancel()
            assertEquals(listOf(Phase.WORK to 1, Phase.WORK to 2), phases)
            assertEquals(WorkoutState.Finished, engine.state.value)
        }

    @Test
    fun `PhaseChanged is not emitted for the initial phase but is emitted on every later transition`() =
        runTest {
            val clock = TestClock(this)
            val events = mutableListOf<TimerEvent>()
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 2,
                            prepDurationMs = 1_000,
                            workDurationMs = 1_000,
                            restDurationMs = 1_000,
                            warningOffsetMs = 0,
                        ),
                    clock = clock,
                    scope = this,
                )
            val collector =
                launch { engine.events.collect { events += it } }

            engine.start()
            runCurrent()
            advanceTimeBy(1_000) // Prep -> Work1
            runCurrent()
            advanceTimeBy(1_000) // Work1 -> Rest1
            runCurrent()
            advanceTimeBy(1_000) // Rest1 -> Work2
            runCurrent()
            advanceTimeBy(1_000) // Work2 -> Finished
            runCurrent()

            collector.cancel()
            assertEquals(
                listOf(
                    TimerEvent.PhaseChanged(Phase.WORK),
                    TimerEvent.PhaseChanged(Phase.REST),
                    TimerEvent.PhaseChanged(Phase.WORK),
                    TimerEvent.Finished,
                ),
                events,
            )
        }

    @Test
    fun `warning fires exactly once per phase at the configured offset`() =
        runTest {
            val clock = TestClock(this)
            val events = mutableListOf<TimerEvent>()
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 1,
                            prepDurationMs = 0,
                            workDurationMs = 5_000,
                            restDurationMs = 0,
                            warningOffsetMs = 1_000,
                        ),
                    clock = clock,
                    scope = this,
                )
            val collector = launch { engine.events.collect { events += it } }

            engine.start()
            runCurrent()
            advanceTimeBy(3_800) // remaining 1200ms, not yet at the offset
            runCurrent()
            assertEquals(emptyList<TimerEvent>(), events)

            advanceTimeBy(200) // remaining 1000ms, crosses the offset
            runCurrent()
            assertEquals(listOf(TimerEvent.WarningReached), events)

            advanceTimeBy(1_000) // finish the phase
            runCurrent()
            assertEquals(listOf(TimerEvent.WarningReached, TimerEvent.Finished), events)

            collector.cancel()
        }

    @Test
    fun `warning offset greater than the phase duration fires on the first tick`() =
        runTest {
            val clock = TestClock(this)
            val events = mutableListOf<TimerEvent>()
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 1,
                            prepDurationMs = 0,
                            workDurationMs = 1_000,
                            restDurationMs = 0,
                            warningOffsetMs = 5_000,
                        ),
                    clock = clock,
                    scope = this,
                )
            val collector = launch { engine.events.collect { events += it } }

            engine.start()
            runCurrent()

            assertEquals(listOf(TimerEvent.WarningReached), events)
            collector.cancel()
        }

    @Test
    fun `pause freezes remainingMs and resume continues without drift`() =
        runTest {
            val clock = TestClock(this)
            val engine =
                TimerEngine(
                    config = WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 0),
                    clock = clock,
                    scope = this,
                )

            engine.start()
            runCurrent()
            advanceTimeBy(2_000)
            runCurrent()
            val beforePause = runningState(engine.state.value)
            assertEquals(3_000L, beforePause.remainingMs)

            engine.pause()
            assertTrue(runningState(engine.state.value).isPaused)

            advanceTimeBy(10_000) // virtual time passes while paused; must not affect remainingMs
            runCurrent()
            val whilePaused = runningState(engine.state.value)
            assertEquals(3_000L, whilePaused.remainingMs)
            assertTrue(whilePaused.isPaused)

            engine.resume()
            assertTrue(!runningState(engine.state.value).isPaused)

            advanceTimeBy(3_000)
            runCurrent()
            assertEquals(WorkoutState.Finished, engine.state.value)
        }

    @Test
    fun `pause and resume from Idle are no-ops`() =
        runTest {
            val clock = TestClock(this)
            val engine =
                TimerEngine(
                    config = WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 0),
                    clock = clock,
                    scope = this,
                )

            engine.pause()
            engine.resume()
            assertEquals(WorkoutState.Idle, engine.state.value)
        }

    @Test
    fun `pausing spans the warning threshold and it fires exactly once immediately after resume`() =
        runTest {
            val clock = TestClock(this)
            val events = mutableListOf<TimerEvent>()
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 1,
                            prepDurationMs = 0,
                            workDurationMs = 5_000,
                            restDurationMs = 0,
                            warningOffsetMs = 1_000,
                        ),
                    clock = clock,
                    scope = this,
                )
            val collector = launch { engine.events.collect { events += it } }

            engine.start()
            runCurrent()
            advanceTimeBy(2_000) // remaining 3000ms, well before the offset
            runCurrent()

            engine.pause()
            assertEquals(emptyList<TimerEvent>(), events)

            advanceTimeBy(10_000) // virtual time sails past where the threshold would have fired
            runCurrent()
            assertEquals(emptyList<TimerEvent>(), events)

            engine.resume()
            runCurrent()
            assertEquals(emptyList<TimerEvent>(), events) // remainingMs is still frozen at 3000ms, above the offset

            advanceTimeBy(2_000) // 2000ms of actual running time brings remaining down to 1000ms
            runCurrent()
            assertEquals(listOf(TimerEvent.WarningReached), events)

            advanceTimeBy(3_000) // finish the phase; warning must not fire a second time
            runCurrent()
            assertEquals(listOf(TimerEvent.WarningReached, TimerEvent.Finished), events)

            collector.cancel()
        }

    @Test
    fun `a phase shorter than the tick interval still reaches Finished`() =
        runTest {
            val clock = TestClock(this)
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 1,
                            prepDurationMs = 0,
                            workDurationMs = 50,
                            restDurationMs = 0,
                            warningOffsetMs = 0,
                        ),
                    clock = clock,
                    scope = this,
                )

            engine.start()
            runCurrent()
            val initial = runningState(engine.state.value)
            assertEquals(50L, initial.remainingMs) // not finished before the first natural tick

            advanceTimeBy(200) // the tick loop's default interval, which alone overshoots the 50ms duration
            runCurrent()
            assertEquals(WorkoutState.Finished, engine.state.value)
        }

    @Test
    fun `skip while paused advances to the next phase running (not paused)`() =
        runTest {
            val clock = TestClock(this)
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 2,
                            prepDurationMs = 0,
                            workDurationMs = 5_000,
                            restDurationMs = 3_000,
                            warningOffsetMs = 0,
                        ),
                    clock = clock,
                    scope = this,
                )

            engine.start()
            runCurrent()
            engine.pause()
            assertTrue(runningState(engine.state.value).isPaused)

            engine.skip()
            runCurrent()
            val afterSkip = runningState(engine.state.value)
            assertEquals(Phase.REST, afterSkip.phase)
            assertEquals(3_000L, afterSkip.remainingMs)
            assertTrue(!afterSkip.isPaused)
        }

    @Test
    fun `skip from Prep advances to the first Work phase`() =
        runTest {
            val clock = TestClock(this)
            val events = mutableListOf<TimerEvent>()
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 1,
                            prepDurationMs = 1_000,
                            workDurationMs = 5_000,
                            restDurationMs = 0,
                            warningOffsetMs = 0,
                        ),
                    clock = clock,
                    scope = this,
                )
            val collector = launch { engine.events.collect { events += it } }

            engine.start()
            runCurrent()
            assertEquals(Phase.PREP, runningState(engine.state.value).phase)

            engine.skip()
            runCurrent()
            val afterSkip = runningState(engine.state.value)
            assertEquals(Phase.WORK, afterSkip.phase)
            assertEquals(1, afterSkip.round)
            assertEquals(listOf(TimerEvent.PhaseChanged(Phase.WORK)), events)

            collector.cancel()
        }

    @Test
    fun `skip from Rest advances to the next Work phase`() =
        runTest {
            val clock = TestClock(this)
            val events = mutableListOf<TimerEvent>()
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 2,
                            prepDurationMs = 0,
                            workDurationMs = 5_000,
                            restDurationMs = 3_000,
                            warningOffsetMs = 0,
                        ),
                    clock = clock,
                    scope = this,
                )
            val collector = launch { engine.events.collect { events += it } }

            engine.start()
            runCurrent()
            advanceTimeBy(5_000) // Work1 -> Rest1
            runCurrent()
            assertEquals(Phase.REST, runningState(engine.state.value).phase)

            engine.skip()
            runCurrent()
            val afterSkip = runningState(engine.state.value)
            assertEquals(Phase.WORK, afterSkip.phase)
            assertEquals(2, afterSkip.round)
            assertEquals(
                listOf(TimerEvent.PhaseChanged(Phase.REST), TimerEvent.PhaseChanged(Phase.WORK)),
                events,
            )

            collector.cancel()
        }

    @Test
    fun `skip ends the current phase immediately via the normal transition path`() =
        runTest {
            val clock = TestClock(this)
            val events = mutableListOf<TimerEvent>()
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 2,
                            prepDurationMs = 0,
                            workDurationMs = 5_000,
                            restDurationMs = 3_000,
                            warningOffsetMs = 0,
                        ),
                    clock = clock,
                    scope = this,
                )
            val collector = launch { engine.events.collect { events += it } }

            engine.start()
            runCurrent()
            engine.skip() // Work1 -> Rest1, without waiting 5s
            runCurrent()
            val afterSkip = runningState(engine.state.value)
            assertEquals(Phase.REST, afterSkip.phase)
            assertEquals(3_000L, afterSkip.remainingMs)
            assertEquals(listOf(TimerEvent.PhaseChanged(Phase.REST)), events)

            collector.cancel()
        }

    @Test
    fun `skip on the final phase reaches Finished`() =
        runTest {
            val clock = TestClock(this)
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
                    clock = clock,
                    scope = this,
                )

            engine.start()
            runCurrent()
            engine.skip()
            runCurrent()
            assertEquals(WorkoutState.Finished, engine.state.value)
        }

    @Test
    fun `skip from Idle or Finished is a no-op`() =
        runTest {
            val clock = TestClock(this)
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 1,
                            prepDurationMs = 0,
                            workDurationMs = 1_000,
                            restDurationMs = 0,
                            warningOffsetMs = 0,
                        ),
                    clock = clock,
                    scope = this,
                )

            engine.skip()
            assertEquals(WorkoutState.Idle, engine.state.value)

            engine.start()
            runCurrent()
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(WorkoutState.Finished, engine.state.value)

            engine.skip()
            assertEquals(WorkoutState.Finished, engine.state.value)
        }

    @Test
    fun `stop from a running phase returns to Idle and cancels the tick job`() =
        runTest {
            val clock = TestClock(this)
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 1,
                            prepDurationMs = 0,
                            workDurationMs = 5_000,
                            restDurationMs = 0,
                        ),
                    clock = clock,
                    scope = this,
                )

            engine.start()
            runCurrent()
            engine.stop()
            assertEquals(WorkoutState.Idle, engine.state.value)

            advanceTimeBy(10_000) // no further state changes even though time passes
            runCurrent()
            assertEquals(WorkoutState.Idle, engine.state.value)
        }

    @Test
    fun `stop while paused returns to Idle`() =
        runTest {
            val clock = TestClock(this)
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 1,
                            prepDurationMs = 0,
                            workDurationMs = 5_000,
                            restDurationMs = 0,
                        ),
                    clock = clock,
                    scope = this,
                )

            engine.start()
            runCurrent()
            engine.pause()
            engine.stop()
            assertEquals(WorkoutState.Idle, engine.state.value)
        }

    @Test
    fun `stop from Idle is a no-op`() =
        runTest {
            val clock = TestClock(this)
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 1,
                            prepDurationMs = 0,
                            workDurationMs = 1_000,
                            restDurationMs = 0,
                        ),
                    clock = clock,
                    scope = this,
                )

            engine.stop()
            assertEquals(WorkoutState.Idle, engine.state.value)
        }

    @Test
    fun `calling start twice does not restart the sequence`() =
        runTest {
            val clock = TestClock(this)
            val engine =
                TimerEngine(
                    config =
                        WorkoutConfig(
                            rounds = 2,
                            prepDurationMs = 0,
                            workDurationMs = 1_000,
                            restDurationMs = 1_000,
                        ),
                    clock = clock,
                    scope = this,
                )

            engine.start()
            runCurrent()
            advanceTimeBy(1_000) // Work1 -> Rest1
            runCurrent()
            engine.start() // ignored, engine is Running not Idle
            val state = runningState(engine.state.value)
            assertEquals(Phase.REST, state.phase)
            assertEquals(1, state.round)
        }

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
            assertEquals(5_000L, runningState(engine.state.value).remainingMs)

            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(4_000L, runningState(engine.state.value).remainingMs)

            advanceTimeBy(300)
            runCurrent()
            engine.pause()
            engine.resume()
            runCurrent()
            assertEquals(3_700L, runningState(engine.state.value).remainingMs)

            advanceTimeBy(700)
            runCurrent()
            assertEquals(3_000L, runningState(engine.state.value).remainingMs)

            engine.stop()
        }
}
