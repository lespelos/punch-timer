package io.github.lespelos.punchtimer.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicSettingsTest {
    @Test
    fun `default construction matches the documented defaults`() {
        val settings = MusicSettings()

        assertTrue(settings.pauseDuringRest)
        assertFalse(settings.pauseDuringWork)
        assertTrue(settings.duckingEnabled)
        assertTrue(settings.cueSoundsEnabled)
    }

    @Test
    fun `both pause toggles can be set independently of each other`() {
        val bothOn = MusicSettings(pauseDuringRest = true, pauseDuringWork = true)
        val bothOff = MusicSettings(pauseDuringRest = false, pauseDuringWork = false)

        assertEquals(true, bothOn.pauseDuringRest)
        assertEquals(true, bothOn.pauseDuringWork)
        assertEquals(false, bothOff.pauseDuringRest)
        assertEquals(false, bothOff.pauseDuringWork)
    }
}
