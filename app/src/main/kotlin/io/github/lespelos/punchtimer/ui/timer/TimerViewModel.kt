package io.github.lespelos.punchtimer.ui.timer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lespelos.punchtimer.core.audio.DUCK_HOLD_MS
import io.github.lespelos.punchtimer.core.data.MusicSettings
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.ceil

private const val MS_PER_SECOND = 1_000.0

@HiltViewModel
class TimerViewModel
    @Inject
    constructor(
        private val repository: WorkoutStateRepository,
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(TimerUiState())
        val uiState: StateFlow<TimerUiState> = _uiState.asStateFlow()

        private val _navEvents = MutableSharedFlow<TimerNavEvent>(extraBufferCapacity = 1)
        val navEvents: SharedFlow<TimerNavEvent> = _navEvents.asSharedFlow()

        private var hasSeenRunning = false

        private var duckJob: Job? = null

        init {
            viewModelScope.launch {
                combine(repository.state, settingsRepository.musicSettings) { state, settings ->
                    state to settings
                }.collect { (state, settings) -> handleState(state, settings) }
            }
            viewModelScope.launch {
                settingsRepository.appSettings.collect { app ->
                    _uiState.update { it.copy(keepScreenOn = app.keepScreenOnEnabled) }
                }
            }
            viewModelScope.launch {
                repository.events.collect { event -> handleEvent(event) }
            }
        }

        private suspend fun handleState(
            state: WorkoutState,
            settings: MusicSettings,
        ) {
            when (state) {
                is WorkoutState.Running -> {
                    hasSeenRunning = true
                    _uiState.update {
                        it.copy(
                            isStarting = false,
                            phase = state.phase,
                            round = state.round,
                            totalRounds = state.totalRounds,
                            remainingSeconds = ceil(state.remainingMs / MS_PER_SECOND).toInt(),
                            isPaused = state.isPaused,
                            isMusicPausedByUs = desiredPauseState(state.phase, settings),
                        )
                    }
                }
                WorkoutState.Idle ->
                    if (hasSeenRunning) {
                        _navEvents.tryEmit(TimerNavEvent.NavigateToHome)
                    }
                WorkoutState.Finished -> {
                    // Reset before calling stop() below, since stop() synchronously sets the
                    // repository's state back to Idle - this collector will be re-invoked with
                    // that Idle almost immediately, and hasSeenRunning must already be false by
                    // then so the Idle branch above does not also emit NavigateToHome.
                    hasSeenRunning = false
                    _navEvents.tryEmit(TimerNavEvent.NavigateToComplete)
                    repository.stop()
                }
            }
        }

        private fun handleEvent(event: TimerEvent) {
            when (event) {
                is TimerEvent.PhaseChanged -> flashDucking()
                TimerEvent.WarningReached -> flashDucking()
                TimerEvent.Finished -> Unit
            }
        }

        private fun flashDucking() {
            duckJob?.cancel()
            duckJob =
                viewModelScope.launch {
                    val settings = settingsRepository.musicSettings.first()
                    if (!settings.duckingEnabled || !settings.cueSoundsEnabled) return@launch
                    _uiState.update { it.copy(isDucking = true) }
                    delay(DUCK_HOLD_MS)
                    _uiState.update { it.copy(isDucking = false) }
                }
        }

        private fun desiredPauseState(
            phase: Phase,
            settings: MusicSettings,
        ): Boolean =
            when (phase) {
                Phase.WORK -> settings.pauseDuringWork
                Phase.REST -> settings.pauseDuringRest
                Phase.PREP -> false
            }

        fun onPauseResumeClick() {
            viewModelScope.launch {
                if (_uiState.value.isPaused) repository.resume() else repository.pause()
            }
        }

        fun onSkipClick() {
            viewModelScope.launch { repository.skip() }
        }

        fun onStopClick() {
            _uiState.update { it.copy(showStopConfirmation = true) }
        }

        fun onCancelStop() {
            _uiState.update { it.copy(showStopConfirmation = false) }
        }

        fun onConfirmStop() {
            _uiState.update { it.copy(showStopConfirmation = false) }
            viewModelScope.launch { repository.stop() }
        }
    }
