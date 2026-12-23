package io.github.lespelos.punchtimer.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val MS_PER_SECOND = 1_000L

@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
        workoutRepository: WorkoutStateRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(HomeUiState())
        val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

        /** True while a workout is running. Home is never the right screen then (e.g. the app was
         *  reopened after its process died mid-workout and the workout was restored), so the screen
         *  forwards to the Timer. */
        val isWorkoutRunning: StateFlow<Boolean> =
            workoutRepository.state
                .map { it is WorkoutState.Running }
                .stateIn(viewModelScope, SharingStarted.Eagerly, workoutRepository.state.value is WorkoutState.Running)

        init {
            viewModelScope.launch {
                val config = settingsRepository.workoutConfig.first()
                _uiState.update {
                    it.copy(
                        roundsText = config.rounds.toString(),
                        prepText = (config.prepDurationMs / MS_PER_SECOND).toString(),
                        workText = (config.workDurationMs / MS_PER_SECOND).toString(),
                        restText = (config.restDurationMs / MS_PER_SECOND).toString(),
                    )
                }
            }
        }

        fun onRoundsChanged(text: String) {
            val rounds = text.toIntOrNull()
            val valid = rounds != null && rounds >= 1
            _uiState.update { it.copy(roundsText = text, roundsError = !valid) }
            if (valid) {
                viewModelScope.launch { settingsRepository.updateRounds(rounds!!) }
            }
        }

        fun onPrepChanged(text: String) {
            val durationMs = parseSeconds(text, minInclusive = 0)
            _uiState.update { it.copy(prepText = text, prepError = durationMs == null) }
            if (durationMs != null) {
                viewModelScope.launch { settingsRepository.updatePrepDuration(durationMs) }
            }
        }

        fun onWorkChanged(text: String) {
            val durationMs = parseSeconds(text, minInclusive = 1)
            _uiState.update { it.copy(workText = text, workError = durationMs == null) }
            if (durationMs != null) {
                viewModelScope.launch { settingsRepository.updateWorkDuration(durationMs) }
            }
        }

        fun onRestChanged(text: String) {
            val durationMs = parseSeconds(text, minInclusive = 0)
            _uiState.update { it.copy(restText = text, restError = durationMs == null) }
            if (durationMs != null) {
                viewModelScope.launch { settingsRepository.updateRestDuration(durationMs) }
            }
        }

        private fun parseSeconds(
            text: String,
            minInclusive: Int,
        ): Long? {
            val seconds = text.toIntOrNull() ?: return null
            return (seconds * MS_PER_SECOND).takeIf { seconds >= minInclusive }
        }
    }
