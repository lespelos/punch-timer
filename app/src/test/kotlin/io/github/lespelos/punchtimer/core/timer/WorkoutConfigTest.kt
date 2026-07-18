package io.github.lespelos.punchtimer.core.timer

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutConfigTest {
    @Test
    fun `default warning offset is ten seconds`() {
        val config = WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 0)
        assertEquals(10_000L, config.warningOffsetMs)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero rounds is rejected`() {
        WorkoutConfig(rounds = 0, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative prep duration is rejected`() {
        WorkoutConfig(rounds = 1, prepDurationMs = -1, workDurationMs = 1_000, restDurationMs = 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero work duration is rejected`() {
        WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 0, restDurationMs = 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative rest duration is rejected`() {
        WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = -1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative warning offset is rejected`() {
        WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 0, warningOffsetMs = -1)
    }
}
