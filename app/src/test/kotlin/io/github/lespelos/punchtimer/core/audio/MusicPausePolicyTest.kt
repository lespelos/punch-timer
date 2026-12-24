package io.github.lespelos.punchtimer.core.audio

import io.github.lespelos.punchtimer.core.data.MusicSettings
import io.github.lespelos.punchtimer.core.timer.Phase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicPausePolicyTest {
    private fun settings(
        rest: Boolean,
        work: Boolean,
    ) = MusicSettings(pauseDuringRest = rest, pauseDuringWork = work)

    @Test
    fun `a running workout follows the per-phase toggles`() {
        assertTrue(shouldPauseMusic(Phase.REST, false, settings(rest = true, work = false)))
        assertFalse(shouldPauseMusic(Phase.WORK, false, settings(rest = true, work = false)))
        assertTrue(shouldPauseMusic(Phase.WORK, false, settings(rest = false, work = true)))
        assertFalse(shouldPauseMusic(Phase.PREP, false, settings(rest = true, work = true)))
    }

    @Test
    fun `a paused workout pauses the music in every phase when music control is on`() {
        for (phase in Phase.entries) {
            assertTrue(shouldPauseMusic(phase, true, settings(rest = true, work = false)))
            assertTrue(shouldPauseMusic(phase, true, settings(rest = false, work = true)))
            assertTrue(shouldPauseMusic(phase, true, settings(rest = true, work = true)))
        }
    }

    @Test
    fun `with both toggles off the app never touches the music, paused or not`() {
        for (phase in Phase.entries) {
            assertFalse(shouldPauseMusic(phase, true, settings(rest = false, work = false)))
            assertFalse(shouldPauseMusic(phase, false, settings(rest = false, work = false)))
        }
    }
}
