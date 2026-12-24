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

/**
 * Theme palette (docs/superpowers/specs/2026-12-24-dark-theme-design.md). One field per row of the design table;
 * [LightPalette] and [DarkPalette] are the only places these hex values live.
 */
data class PunchPalette(
    val background: Color,
    val text: Color,
    val card: Color,
    /** Main button and active switch. */
    val button: Color,
    val onButton: Color,
    /** Selected chip or segment. */
    val selected: Color,
    val onSelected: Color,
    /** Red used for text (text buttons, section titles): lighter in the dark theme to stay readable. */
    val redText: Color,
    /** Rest marker and strip block (the full-screen rest background is [PhaseRest] in both themes). */
    val restMarker: Color,
    /** Outline and secondary text. */
    val outline: Color,
    val divider: Color,
)

@Suppress("MagicNumber") // ARGB hex literals from the design maquette
val LightPalette =
    PunchPalette(
        background = Color(0xFFFFFFFF),
        text = Ink,
        card = Color(0xFFF6E9E6),
        button = PhaseWork,
        onButton = Color.White,
        selected = Ink,
        onSelected = Color.White,
        redText = Color(0xFFA51C15),
        restMarker = PhaseRest,
        outline = Color(0xFF7A6460),
        divider = Color(0xFFE6D8D4),
    )

@Suppress("MagicNumber") // ARGB hex literals from the design maquette
val DarkPalette =
    PunchPalette(
        background = Ink,
        text = Color(0xFFF6E9E6),
        card = Color(0xFF2E2220),
        button = PhaseWork,
        onButton = Color.White,
        selected = Color(0xFFF6E9E6),
        onSelected = Ink,
        redText = Color(0xFFFFB4AB),
        restMarker = Color(0xFF2F9A74),
        outline = Color(0xFFA8928D),
        divider = Color(0xFF4A3C39),
    )
