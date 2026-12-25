package io.github.lespelos.punchtimer.ui.theme

import androidx.compose.ui.graphics.Color
import io.github.lespelos.punchtimer.core.timer.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun `phase colours follow the maquette`() {
        assertEquals(Color(0xFFF2A51E), PhasePrep)
        assertEquals(Color(0xFFC4241C), PhaseWork)
        assertEquals(Color(0xFF0F5A41), PhaseRest)
        assertEquals(Color(0xFF1D1413), OnPhasePrep) // ink, not pure black
        assertEquals(Color.White, OnPhaseWork)
        assertEquals(Color.White, OnPhaseRest)
    }

    @Test
    fun `paused state is ink with white content`() {
        assertEquals(Ink, PhasePaused)
        assertEquals(Color.White, OnPhasePaused)
    }

    @Test
    fun `text on every state background has at least 4_5 to 1 contrast`() {
        val pairs =
            listOf(
                PhasePrep to OnPhasePrep,
                PhaseWork to OnPhaseWork,
                PhaseRest to OnPhaseRest,
                PhasePaused to OnPhasePaused,
            )
        for ((background, content) in pairs) {
            assertTrue("$background / $content", contrastRatio(background, content) >= 4.5)
        }
    }
}
