package io.github.lespelos.punchtimer.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val MS_PER_SECOND = 1_000L
private const val MIN_WORK_SECONDS = 1

@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
        workoutRepository: WorkoutStateRepository,
    ) : ViewModel() {
        /** Derived from the persisted config, so every write shows up here and survives a restart. */
        val uiState: StateFlow<HomeUiState> =
            combine(settingsRepository.workoutConfig, settingsRepository.musicSettings) { config, music ->
                HomeUiState(
                    loaded = true,
                    rounds = config.rounds,
                    prepSeconds = (config.prepDurationMs / MS_PER_SECOND).toInt(),
                    workSeconds = (config.workDurationMs / MS_PER_SECOND).toInt(),
                    restSeconds = (config.restDurationMs / MS_PER_SECOND).toInt(),
                    musicChoice = musicChoiceOf(music),
                )
            }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState())

        /** True while a workout is running. Home is never the right screen then (e.g. the app was
         *  reopened after its process died mid-workout and the workout was restored), so the screen
         *  forwards to the Timer. */
        val isWorkoutRunning: StateFlow<Boolean> =
            workoutRepository.state
                .map { it is WorkoutState.Running }
                .stateIn(viewModelScope, SharingStarted.Eagerly, workoutRepository.state.value is WorkoutState.Running)

        fun onPresetSelected(preset: HomePreset) =
            writeSetup(preset.rounds, preset.prepSeconds, preset.workSeconds, preset.restSeconds)

        fun onRoundsIncrement() = writeSetup(rounds = incrementRounds(uiState.value.rounds))

        fun onRoundsDecrement() = writeSetup(rounds = decrementRounds(uiState.value.rounds))

        fun onPrepChanged(seconds: Int) = writeSetup(prepSeconds = seconds.coerceAtLeast(0))

        fun onWorkChanged(seconds: Int) = writeSetup(workSeconds = seconds.coerceAtLeast(MIN_WORK_SECONDS))

        fun onRestChanged(seconds: Int) = writeSetup(restSeconds = seconds.coerceAtLeast(0))

        fun onDurationChanged(
            phase: Phase,
            seconds: Int,
        ) = when (phase) {
            Phase.PREP -> onPrepChanged(seconds)
            Phase.WORK -> onWorkChanged(seconds)
            Phase.REST -> onRestChanged(seconds)
        }

        fun onMusicChoiceSelected(choice: MusicChoice) {
            viewModelScope.launch {
                settingsRepository.updateMusicPauseMode(choice.pauseDuringRest, choice.pauseDuringWork)
            }
        }

        /** Always one DataStore transaction, whether one field changes or a whole preset is applied. */
        private fun writeSetup(
            rounds: Int = uiState.value.rounds,
            prepSeconds: Int = uiState.value.prepSeconds,
            workSeconds: Int = uiState.value.workSeconds,
            restSeconds: Int = uiState.value.restSeconds,
        ) {
            if (!uiState.value.loaded) return
            viewModelScope.launch {
                settingsRepository.updateWorkoutSetup(
                    rounds = rounds,
                    prepDurationMs = prepSeconds * MS_PER_SECOND,
                    workDurationMs = workSeconds * MS_PER_SECOND,
                    restDurationMs = restSeconds * MS_PER_SECOND,
                )
            }
        }
    }
