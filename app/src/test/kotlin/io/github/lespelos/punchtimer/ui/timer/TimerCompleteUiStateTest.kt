package io.github.lespelos.punchtimer.ui.timer

import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerCompleteUiStateTest {
    private val config =
        WorkoutConfig(rounds = 12, prepDurationMs = 10_000, workDurationMs = 180_000, restDurationMs = 60_000)

    @Test
    fun `no summary means nothing to show`() {
        assertFalse(TimerCompleteUiState().hasSummary)
    }

    @Test
    fun `milliseconds are rounded to the nearest second`() {
        val state = WorkoutSummary(config, prepMs = 10_000, workMs = 29_600, restMs = 20_400).toCompleteUiState()

        assertEquals(30, state.workSeconds)
        assertEquals(20, state.restSeconds)
        assertEquals(60, state.durationSeconds)
    }

    @Test
    fun `duration is prep plus work plus rest, so it exceeds work plus rest by the prep`() {
        val state = WorkoutSummary(config, prepMs = 10_000, workMs = 2_160_000, restMs = 660_000).toCompleteUiState()

        assertEquals(2_830, state.durationSeconds)
        assertEquals(10, state.durationSeconds - state.workSeconds - state.restSeconds)
    }

    @Test
    fun `rest is hidden when the configured rest is 0`() {
        val noRest = config.copy(restDurationMs = 0)

        assertFalse(WorkoutSummary(noRest, 10_000, 2_160_000, 0).toCompleteUiState().showRest)
    }

    @Test
    fun `rest is hidden for a single round`() {
        val single = config.copy(rounds = 1)

        assertFalse(WorkoutSummary(single, 10_000, 180_000, 0).toCompleteUiState().showRest)
    }

    @Test
    fun `rest is shown when rounds and rest exist, even if every rest was skipped`() {
        assertTrue(WorkoutSummary(config, 10_000, 2_160_000, 0).toCompleteUiState().showRest)
    }

    @Test
    fun `the ring has one segment per round`() {
        assertEquals(2, ringSegmentCount(2))
        assertEquals(12, ringSegmentCount(12))
        assertEquals(30, ringSegmentCount(30))
    }

    @Test
    fun `the ring is continuous for one round and above 30 rounds`() {
        assertEquals(0, ringSegmentCount(1))
        assertEquals(0, ringSegmentCount(31))
        assertEquals(0, ringSegmentCount(99))
    }

    @Test
    fun `rounds come from the config the workout was started with`() {
        assertEquals(99, WorkoutSummary(config.copy(rounds = 99), 0, 0, 0).toCompleteUiState().rounds)
        assertEquals(1, WorkoutSummary(config.copy(rounds = 1), 0, 0, 0).toCompleteUiState().rounds)
    }
}
