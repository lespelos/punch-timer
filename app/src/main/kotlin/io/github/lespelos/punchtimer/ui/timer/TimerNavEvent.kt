package io.github.lespelos.punchtimer.ui.timer

sealed interface TimerNavEvent {
    data object NavigateToComplete : TimerNavEvent

    data object NavigateToHome : TimerNavEvent
}
