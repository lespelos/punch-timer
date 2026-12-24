package io.github.lespelos.punchtimer.ui.theme

import androidx.compose.ui.graphics.Color
import io.github.lespelos.punchtimer.core.timer.Phase

// Declared first: top-level vals initialise in file order and the phase pairs below reuse it.
@Suppress("MagicNumber") // ARGB hex literal from the design maquette
val Ink = Color(0xFF1D1413)

@Suppress("MagicNumber") // ARGB hex literal for a phase color, not an arbitrary magic number
val PhaseWork = Color(0xFFC4241C)

@Suppress("MagicNumber") // ARGB hex literal for a phase color, not an arbitrary magic number
val PhaseRest = Color(0xFF0F5A41)

@Suppress("MagicNumber") // ARGB hex literal for a phase color, not an arbitrary magic number
val PhasePrep = Color(0xFFF2A51E)

val OnPhaseWork = Color.White
val OnPhaseRest = Color.White
val OnPhasePrep = Ink

/** The screen is ink, not a phase colour, while the workout is paused. */
val PhasePaused = Ink
val OnPhasePaused = Color.White

/** Destructive text action on a white card (stop dialog); 7:1 on white. */
@Suppress("MagicNumber") // ARGB hex literal from the design maquette
val DangerRed = Color(0xFFA51C15)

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

// Maquette palette (docs/design/Maquette_PunchTimer.html): warm ink on white, brand red, blush cards.
@Suppress("MagicNumber") // ARGB hex literal from the design maquette
val Blush = Color(0xFFF6E9E6)

@Suppress("MagicNumber") // ARGB hex literal from the design maquette
val WarmOutline = Color(0xFF7A6460)

@Suppress("MagicNumber") // ARGB hex literal from the design maquette
val WarmDivider = Color(0xFFE6D8D4)
