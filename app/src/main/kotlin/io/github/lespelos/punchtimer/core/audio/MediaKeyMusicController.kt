package io.github.lespelos.punchtimer.core.audio

import io.github.lespelos.punchtimer.core.data.MusicSettings
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val KEYCODE_MEDIA_PLAY = 126 // android.view.KeyEvent.KEYCODE_MEDIA_PLAY
private const val KEYCODE_MEDIA_PAUSE = 127 // android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
internal const val DUCK_HOLD_MS = 1_500L

/** Self-starting like [CueSoundPlayer]: constructing it (via Hilt injection into
 *  [io.github.lespelos.punchtimer.service.WorkoutService]) is what subscribes it to
 *  [WorkoutStateRepository]'s events/state and [SettingsRepository]'s music settings. */
@Singleton
class MediaKeyMusicController
    @Inject
    constructor(
        private val adapter: MediaSessionAdapter,
        settingsRepository: SettingsRepository,
        repository: WorkoutStateRepository,
        @ApplicationScope private val scope: CoroutineScope,
    ) : MusicController {
        private val currentSettings =
            settingsRepository.musicSettings.stateIn(scope, SharingStarted.Eagerly, MusicSettings())

        // @Volatile guards visibility of ordinary reads/writes; it does NOT by itself make the
        // read-modify-write in onPhaseChange()/resumeIfPausedByUs() atomic across two independently
        // scheduled coroutines on the multi-threaded @ApplicationScope dispatcher. The single merged
        // collector below is what actually serializes every mutation of this field onto one logical
        // thread of execution; @Volatile is defense in depth on top of that.
        @Volatile
        private var pausedByUs = false

        // Tracks the previously observed WorkoutState so the merged collector (below) can tell an
        // Idle/Finished -> Running transition (the start of a workout, or a resume from a state where
        // no PhaseChanged event fires - see Signal.State handling) apart from the many Running ->
        // Running emissions the tick loop produces every tickIntervalMs. Only ever read/written from
        // within that single collector coroutine.
        private var previousState: WorkoutState = WorkoutState.Idle

        // What the pause decision is made from: the phase the workout is in and whether the workout
        // itself is paused. Like previousState, only touched from the single collector (and from
        // onPhaseChange(), which is called from it).
        private var currentPhase: Phase = Phase.PREP
        private var isWorkoutPaused = false

        private sealed interface Signal {
            data class Event(
                val event: TimerEvent,
            ) : Signal

            data class State(
                val state: WorkoutState,
            ) : Signal
        }

        init {
            // Both repository.events and repository.state are merged into one flow and collected by a
            // single coroutine so that every mutation of pausedByUs is serialized by construction -
            // two independently-launched collectors on a multi-threaded dispatcher could otherwise
            // interleave a read from one flow's handler with a write from the other's (see class docs).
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

        private fun handleEvent(event: TimerEvent) {
            when (event) {
                is TimerEvent.PhaseChanged -> {
                    onPhaseChange(event.newPhase)
                    scheduleDuck()
                }
                TimerEvent.WarningReached -> scheduleDuck()
                TimerEvent.Finished -> Unit
            }
        }

        private fun handleState(state: WorkoutState) {
            val previous = previousState
            previousState = state
            when (state) {
                WorkoutState.Idle, WorkoutState.Finished -> {
                    isWorkoutPaused = false
                    resumeIfPausedByUs()
                }
                is WorkoutState.Running -> {
                    isWorkoutPaused = state.isPaused
                    // TimerEngine suppresses PhaseChanged for the very first phase of a workout
                    // (advanceToNextPhase(isInitial = true)), so onPhaseChange() is never called for
                    // it via handleEvent(). Apply the same desired pause/resume state here instead,
                    // the one time this Running state is the first one after an Idle/Finished state
                    // (this also covers a paused workout restored after process death). Otherwise
                    // a pause/resume of the workout itself changes the desired state in place.
                    currentPhase = state.phase
                    if (previous is WorkoutState.Idle || previous is WorkoutState.Finished) {
                        onPhaseChange(state.phase)
                    } else {
                        reconcile()
                    }
                }
            }
        }

        override fun onPhaseChange(phase: Phase) {
            currentPhase = phase
            reconcile()
        }

        // Sends PAUSE/PLAY only when the desired state differs from what we already did, so the
        // phase rule and the workout-pause rule can overlap without repeated or contradicting keys.
        private fun reconcile() {
            val desired = shouldPauseMusic(currentPhase, isWorkoutPaused, currentSettings.value)
            if (desired && !pausedByUs) {
                adapter.dispatchMediaKey(KEYCODE_MEDIA_PAUSE)
                pausedByUs = true
            } else if (!desired && pausedByUs) {
                adapter.dispatchMediaKey(KEYCODE_MEDIA_PLAY)
                pausedByUs = false
            }
        }

        override fun duck() = adapter.requestDuck()

        override fun unduck() = adapter.abandonDuck()

        private fun resumeIfPausedByUs() {
            if (pausedByUs) {
                adapter.dispatchMediaKey(KEYCODE_MEDIA_PLAY)
                pausedByUs = false
            }
        }

        private fun scheduleDuck() {
            val settings = currentSettings.value
            if (!settings.duckingEnabled || !settings.cueSoundsEnabled) return
            duck()
            scope.launch {
                delay(DUCK_HOLD_MS)
                unduck()
            }
        }
    }
