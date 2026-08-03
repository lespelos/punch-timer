package io.github.lespelos.punchtimer.ui.theme

import androidx.compose.ui.graphics.Color
import io.github.lespelos.punchtimer.core.timer.Phase

@Suppress("MagicNumber") // ARGB hex literal for a phase color, not an arbitrary magic number
val PhaseWork = Color(0xFFD32F2F)

@Suppress("MagicNumber") // ARGB hex literal for a phase color, not an arbitrary magic number
val PhaseRest = Color(0xFF2E7D32)

@Suppress("MagicNumber") // ARGB hex literal for a phase color, not an arbitrary magic number
val PhasePrep = Color(0xFFF9A825)

val OnPhaseWork = Color.White
val OnPhaseRest = Color.White
val OnPhasePrep = Color.Black

fun phaseColor(phase: Phase): Color =
    when (phase) {
        Phase.WORK -> PhaseWork
        Phase.REST -> PhaseRest
        Phase.PREP -> PhasePrep
    }

fun onPhaseColor(phase: Phase): Color =
    when (phase) {
        Phase.WORK -> OnPhaseWork
        Phase.REST -> OnPhaseRest
        Phase.PREP -> OnPhasePrep
    }
