package io.github.lespelos.punchtimer.core.data

import io.github.lespelos.punchtimer.core.audio.CallStateSource
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Self-starting like [io.github.lespelos.punchtimer.core.audio.CueSoundPlayer]: constructing it
 *  (via Hilt injection into [io.github.lespelos.punchtimer.service.WorkoutService]) is what
 *  subscribes it to [CallStateSource.isInCall]. Auto-pauses/resumes the workout timer around a
 *  phone call. It never talks to the music player itself: the user's music app reacts to the call's
 *  own audio focus request, and since a paused workout also pauses the music
 *  ([io.github.lespelos.punchtimer.core.audio.shouldPauseMusic]), the music controller follows this
 *  pause/resume on its own (a PAUSE key during the call, a PLAY key once the workout resumes). */
@Singleton
class CallPauseCoordinator
    @Inject
    constructor(
        callStateSource: CallStateSource,
        settingsRepository: SettingsRepository,
        private val repository: WorkoutStateRepository,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val pauseOnCallEnabled =
            settingsRepository.appSettings
                .map { it.pauseOnCallEnabled }
                .stateIn(scope, SharingStarted.Eagerly, AppSettings().pauseOnCallEnabled)

        // Only one flow (isInCall) ever drives writes to this field, all from the single collector
        // below - no cross-coroutine interleaving risk to guard against, unlike
        // MediaKeyMusicController's pausedByUs (which two independently-scheduled flows write to).
        private var pausedByCall = false

        init {
            scope.launch {
                callStateSource.isInCall.collect { inCall -> handleCallStateChange(inCall) }
            }
        }

        private suspend fun handleCallStateChange(inCall: Boolean) {
            if (inCall) {
                val state = repository.state.value
                if (pauseOnCallEnabled.value && state is WorkoutState.Running && !state.isPaused) {
                    repository.pause()
                    pausedByCall = true
                }
            } else if (pausedByCall) {
                pausedByCall = false
                val current = repository.state.value
                if (current is WorkoutState.Running && current.isPaused) {
                    repository.resume()
                }
            }
        }
    }
