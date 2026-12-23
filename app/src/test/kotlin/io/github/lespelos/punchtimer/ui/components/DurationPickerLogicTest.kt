package io.github.lespelos.punchtimer.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DurationPickerLogicTest {
    @Test
    fun `splits seconds into minutes and seconds`() {
        assertEquals(3, minutesOf(180))
        assertEquals(0, secondsOf(180))
        assertEquals(1, minutesOf(95))
        assertEquals(35, secondsOf(95))
    }

    @Test
    fun `joins minutes and seconds back`() {
        assertEquals(180, withMinutes(total = 0, minutes = 3))
        assertEquals(95, withSeconds(total = 60, seconds = 35))
    }

    @Test
    fun `changing minutes keeps seconds and vice versa`() {
        assertEquals(2 * 60 + 45, withMinutes(total = 60 + 45, minutes = 2))
        assertEquals(60 + 10, withSeconds(total = 60 + 45, seconds = 10))
    }

    @Test
    fun `clamp keeps values in the 0 to 59 59 range`() {
        assertEquals(0, clampPickerSeconds(-5))
        assertEquals(180, clampPickerSeconds(180))
        assertEquals(MAX_PICKER_SECONDS, clampPickerSeconds(3600))
        assertEquals(59 * 60 + 59, MAX_PICKER_SECONDS)
    }

    @Test
    fun `minute wheel is 0 to 59`() {
        assertEquals((0..59).toList(), MINUTE_VALUES)
    }

    @Test
    fun `seconds wheel is 0 to 55 in steps of 5 for on-step values`() {
        val expected = (0..55 step 5).toList()
        assertEquals(expected, secondsWheelValues(initialSeconds = 180))
        assertEquals(expected, secondsWheelValues(initialSeconds = 65))
        assertEquals(12, expected.size)
    }

    @Test
    fun `seconds wheel includes an off-step initial value in order`() {
        val values = secondsWheelValues(initialSeconds = 47)
        assertTrue(47 in values)
        assertEquals(values.sorted(), values)
        assertEquals(13, values.size)
        assertEquals(listOf(45, 47, 50), values.subList(9, 12))
    }

    @Test
    fun `off-step value is preserved when nothing is scrolled`() {
        val initial = 60 + 47
        val values = secondsWheelValues(initial)
        // The wheel selects exactly the initial seconds, so Done confirms the unchanged total.
        assertTrue(secondsOf(initial) in values)
        assertEquals(initial, withSeconds(initial, secondsOf(initial)))
    }

    @Test
    fun `done is disabled below the minimum and enabled at or above`() {
        assertFalse(isConfirmEnabled(totalSeconds = 0, minSeconds = 1))
        assertTrue(isConfirmEnabled(totalSeconds = 5, minSeconds = 1))
        assertTrue(isConfirmEnabled(totalSeconds = 0, minSeconds = 0))
    }

    @Test
    fun `pads seconds to two digits`() {
        assertEquals("00", padSeconds(0))
        assertEquals("05", padSeconds(5))
        assertEquals("47", padSeconds(47))
    }
}
