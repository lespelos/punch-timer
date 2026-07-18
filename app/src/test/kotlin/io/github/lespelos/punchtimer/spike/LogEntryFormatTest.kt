package io.github.lespelos.punchtimer.spike

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class LogEntryFormatTest {
    @Test
    fun `message is prefixed with zero-padded time`() {
        assertEquals("09:05:03  A: dispatched PAUSE", formatLogEntry("A: dispatched PAUSE", epochMillisAt(9, 5, 3)))
    }

    @Test
    fun `midnight is formatted as 00`() {
        assertEquals("00:00:00  boot", formatLogEntry("boot", epochMillisAt(0, 0, 0)))
    }

    @Test
    fun `single-digit values are zero-padded`() {
        assertEquals("01:02:03  x", formatLogEntry("x", epochMillisAt(1, 2, 3)))
    }

    private fun epochMillisAt(
        hour: Int,
        minute: Int,
        second: Int,
    ): Long {
        val calendar = Calendar.getInstance()
        calendar.set(1970, Calendar.JANUARY, 1, hour, minute, second)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }
}
