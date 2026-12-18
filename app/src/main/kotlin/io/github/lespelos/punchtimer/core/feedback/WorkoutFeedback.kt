package io.github.lespelos.punchtimer.core.feedback

import io.github.lespelos.punchtimer.core.data.AppSettings
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Self-starting like [io.github.lespelos.punchtimer.core.audio.CueSoundPlayer]: constructing it (via
 *  Hilt injection into [io.github.lespelos.punchtimer.service.WorkoutService]) is what subscribes it
 *  to [WorkoutStateRepository.events]. Gives haptic and spoken feedback on the same phase-change /
 *  warning events cue sounds and music control already consume, each gated by its own
 *  [AppSettings] toggle ([AppSettings.hapticsEnabled], [AppSettings.ttsEnabled]).
 *
 *  Keep-screen-on is deliberately not here: it is a window flag, so it lives with the Timer screen. */
@Singleton
class WorkoutFeedback
    @Inject
    constructor(
        private val haptics: HapticsAdapter,
        private val speech: SpeechAdapter,
        settingsRepository: SettingsRepository,
        private val repository: WorkoutStateRepository,
        @ApplicationScope scope: CoroutineScope,
    ) {
        private val appSettings =
            settingsRepository.appSettings.stateIn(scope, SharingStarted.Eagerly, AppSettings())

        // Tracks the previously observed WorkoutState so the single merged collector (below) can spot
        // a workout's first phase: the engine emits no PhaseChanged for it, so it only shows up as an
        // Idle/Finished -> Running state transition. Only ever read/written from that one coroutine.
        private var previousState: WorkoutState = WorkoutState.Idle

        init {
            scope.launch {
                merge(
                    repository.events.map { Signal.Event(it) },
                    repository.state.map { Signal.State(it) },
                ).collect { signal ->
                    when (signal) {
                        is Signal.Event -> handleEvent(signal.event)
                        is Signal.State -> handleState(signal.state)
                    }
                }
            }
        }

        private sealed interface Signal {
            data class Event(
                val event: TimerEvent,
            ) : Signal

            data class State(
                val state: WorkoutState,
            ) : Signal
        }

        private fun handleEvent(event: TimerEvent) {
            when (event) {
                is TimerEvent.PhaseChanged -> onPhaseChanged(event.newPhase)
                TimerEvent.WarningReached -> vibrateIfEnabled(HapticEffect.WARNING)
                TimerEvent.Finished -> Unit
            }
        }

        private fun handleState(state: WorkoutState) {
            val previous = previousState
            previousState = state
            // With prep disabled the very first phase is WORK, announced here since no PhaseChanged
            // precedes it. A leading PREP is skipped by onPhaseChanged itself.
            if (state is WorkoutState.Running && (previous is WorkoutState.Idle || previous is WorkoutState.Finished)) {
                onPhaseChanged(state.phase, state)
            }
        }

        private fun onPhaseChanged(
            phase: Phase,
            state: WorkoutState = repository.state.value,
        ) {
            if (phase == Phase.PREP) return
            vibrateIfEnabled(HapticEffect.PHASE_CHANGE)
            if (!appSettings.value.ttsEnabled) return
            val announcement =
                when (phase) {
                    // The engine publishes the new Running state before emitting PhaseChanged, so
                    // state already carries the round this phase belongs to.
                    Phase.WORK -> (state as? WorkoutState.Running)?.let { Announcement.Round(it.round) }
                    else -> Announcement.Rest
                }
            announcement?.let(speech::speak)
        }

        private fun vibrateIfEnabled(effect: HapticEffect) {
            if (appSettings.value.hapticsEnabled) haptics.vibrate(effect)
        }
    }
