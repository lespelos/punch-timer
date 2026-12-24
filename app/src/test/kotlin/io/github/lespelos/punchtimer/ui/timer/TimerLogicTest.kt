package io.github.lespelos.punchtimer.ui.timer

import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class TimerLogicTest {
    private val config =
        WorkoutConfig(
            rounds = 3,
            prepDurationMs = 10_000,
            workDurationMs = 180_000,
            restDurationMs = 60_000,
        )

    @Test
    fun `phaseDurationMs maps each phase to its configured length`() {
        assertEquals(10_000L, phaseDurationMs(Phase.PREP, config))
        assertEquals(180_000L, phaseDurationMs(Phase.WORK, config))
        assertEquals(60_000L, phaseDurationMs(Phase.REST, config))
    }

    @Test
    fun `ring is full at the start, half halfway and empty at the end`() {
        assertEquals(1f, ringProgress(remainingMs = 180_000, totalMs = 180_000), 0f)
        assertEquals(0.5f, ringProgress(remainingMs = 90_000, totalMs = 180_000), 0.0001f)
        assertEquals(0f, ringProgress(remainingMs = 0, totalMs = 180_000), 0f)
    }

    @Test
    fun `ring progress is clamped and never divides by zero`() {
        assertEquals(1f, ringProgress(remainingMs = 200_000, totalMs = 180_000), 0f)
        assertEquals(0f, ringProgress(remainingMs = -5, totalMs = 180_000), 0f)
        assertEquals(0f, ringProgress(remainingMs = 1_000, totalMs = 0), 0f)
    }

    @Test
    fun `next step during prep is the work duration`() {
        assertEquals(NextStep.Work(180), nextStep(Phase.PREP, round = 0, config))
    }

    @Test
    fun `next step after work is rest, except in the last round`() {
        assertEquals(NextStep.Rest(60), nextStep(Phase.WORK, round = 1, config))
        assertEquals(NextStep.Rest(60), nextStep(Phase.WORK, round = 2, config))
        assertEquals(NextStep.LastRound, nextStep(Phase.WORK, round = 3, config))
    }

    @Test
    fun `next step after rest is work`() {
        assertEquals(NextStep.Work(180), nextStep(Phase.REST, round = 1, config))
    }

    @Test
    fun `with no rest the next step after work is the next round's work`() {
        val noRest = config.copy(restDurationMs = 0)
        assertEquals(NextStep.Work(180), nextStep(Phase.WORK, round = 1, noRest))
        assertEquals(NextStep.LastRound, nextStep(Phase.WORK, round = 3, noRest))
    }

    @Test
    fun `a single round workout is the last round from the start`() {
        val single = config.copy(rounds = 1)
        assertEquals(NextStep.LastRound, nextStep(Phase.WORK, round = 1, single))
    }

    @Test
    fun `countdown shrinks as the text gets longer so it stays inside the ring`() {
        assertEquals(1f, countdownScale("3:00"), 0f)
        assertEquals(1f, countdownScale("0:09"), 0f)
        assertEquals(0.8f, countdownScale("61:01"), 0f)
        assertEquals(0.65f, countdownScale("100:00"), 0f)
        assertEquals(0.5f, countdownScale("1000:00"), 0f)
    }
}
