package io.github.lespelos.punchtimer.core.timer

sealed interface TimerEvent {
    data object WarningReached : TimerEvent

    data class PhaseChanged(
        val newPhase: Phase,
    ) : TimerEvent

    data object Finished : TimerEvent
}
