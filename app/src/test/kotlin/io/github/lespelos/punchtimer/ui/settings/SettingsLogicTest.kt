package io.github.lespelos.punchtimer.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsLogicTest {
    @Test
    fun `listed warning value gives exactly the five choices`() {
        assertEquals(listOf(0L, 5_000L, 10_000L, 15_000L, 30_000L), warningChoicesMs(10_000L))
    }

    @Test
    fun `none is part of the choices and stores zero`() {
        assertEquals(0L, warningChoicesMs(0L).first())
    }

    @Test
    fun `off-list value is added in order so it is shown and kept`() {
        assertEquals(listOf(0L, 5_000L, 10_000L, 12_000L, 15_000L, 30_000L), warningChoicesMs(12_000L))
    }

    @Test
    fun `off-list value above the list goes last`() {
        assertEquals(listOf(0L, 5_000L, 10_000L, 15_000L, 30_000L, 45_000L), warningChoicesMs(45_000L))
    }

    @Test
    fun `summary of zero is none`() {
        assertEquals(WarningSummary.None, warningSummary(0L))
    }

    @Test
    fun `summary of whole seconds`() {
        assertEquals(WarningSummary.Seconds(10), warningSummary(10_000L))
        assertEquals(WarningSummary.Seconds(12), warningSummary(12_000L))
    }

    @Test
    fun `summary of a value that is not a whole number of seconds keeps one decimal`() {
        assertEquals(WarningSummary.Decimal("12.5"), warningSummary(12_500L))
    }
}
