package io.github.lespelos.punchtimer.ui.theme

import io.github.lespelos.punchtimer.core.timer.Phase
import org.junit.Assert.assertEquals
import org.junit.Test

class ColorTest {
    @Test
    fun `phaseColor maps work to red, rest to green, prep to amber`() {
        assertEquals(PhaseWork, phaseColor(Phase.WORK))
        assertEquals(PhaseRest, phaseColor(Phase.REST))
        assertEquals(PhasePrep, phaseColor(Phase.PREP))
    }

    @Test
    fun `onPhaseColor gives a contrasting text color per phase`() {
        assertEquals(OnPhaseWork, onPhaseColor(Phase.WORK))
        assertEquals(OnPhaseRest, onPhaseColor(Phase.REST))
        assertEquals(OnPhasePrep, onPhaseColor(Phase.PREP))
    }
}
