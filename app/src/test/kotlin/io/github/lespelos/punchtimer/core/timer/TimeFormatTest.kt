package io.github.lespelos.punchtimer.core.timer

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeFormatTest {
    @Test
    fun `zero is formatted with padded seconds`() {
        assertEquals("0:00", formatDuration(0))
    }

    @Test
    fun `seconds below ten are zero-padded`() {
        assertEquals("0:09", formatDuration(9))
    }

    @Test
    fun `exact minutes show zero seconds`() {
        assertEquals("3:00", formatDuration(180))
    }

    @Test
    fun `minutes and seconds are combined`() {
        assertEquals("1:05", formatDuration(65))
    }

    @Test
    fun `over an hour keeps counting minutes`() {
        assertEquals("61:01", formatDuration(3661))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative durations are rejected`() {
        formatDuration(-1)
    }
}
