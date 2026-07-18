package io.github.lespelos.punchtimer.core.timer

sealed interface WorkoutState {
    data object Idle : WorkoutState

    data class Running(
        val phase: Phase,
        val round: Int,
        val totalRounds: Int,
        val remainingMs: Long,
        val isPaused: Boolean,
    ) : WorkoutState

    data object Finished : WorkoutState
}
