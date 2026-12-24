package io.github.lespelos.punchtimer.ui.timer

import io.github.lespelos.punchtimer.core.timer.Phase

data class TimerUiState(
    val isStarting: Boolean = true,
    val phase: Phase = Phase.PREP,
    val round: Int = 1,
    val totalRounds: Int = 1,
    val remainingSeconds: Int = 0,
    /** Fraction of the ring still filled: 1 at the start of the phase, down to 0. */
    val progress: Float = 1f,
    val nextStep: NextStep? = null,
    val isPaused: Boolean = false,
    val isMusicPausedByUs: Boolean = false,
    val isDucking: Boolean = false,
    val showStopConfirmation: Boolean = false,
    val keepScreenOn: Boolean = false,
)
