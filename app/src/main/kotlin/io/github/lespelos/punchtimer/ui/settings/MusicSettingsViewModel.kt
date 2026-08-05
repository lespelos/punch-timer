package io.github.lespelos.punchtimer.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val MS_PER_SECOND = 1_000L

@HiltViewModel
class MusicSettingsViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(MusicSettingsUiState())
        val uiState: StateFlow<MusicSettingsUiState> = _uiState.asStateFlow()

        init {
            viewModelScope.launch {
                val music = settingsRepository.musicSettings.first()
                val config = settingsRepository.workoutConfig.first()
                _uiState.update {
                    it.copy(
                        pauseDuringRest = music.pauseDuringRest,
                        pauseDuringWork = music.pauseDuringWork,
                        duckingEnabled = music.duckingEnabled,
                        cueSoundsEnabled = music.cueSoundsEnabled,
                        warningOffsetText = (config.warningOffsetMs / MS_PER_SECOND).toString(),
                    )
                }
            }
        }

        fun onPauseDuringRestChanged(enabled: Boolean) {
            _uiState.update { it.copy(pauseDuringRest = enabled) }
            viewModelScope.launch { settingsRepository.updatePauseDuringRest(enabled) }
        }

        fun onPauseDuringWorkChanged(enabled: Boolean) {
            _uiState.update { it.copy(pauseDuringWork = enabled) }
            viewModelScope.launch { settingsRepository.updatePauseDuringWork(enabled) }
        }

        fun onDuckingChanged(enabled: Boolean) {
            _uiState.update { it.copy(duckingEnabled = enabled) }
            viewModelScope.launch { settingsRepository.updateDuckingEnabled(enabled) }
        }

        fun onCueSoundsChanged(enabled: Boolean) {
            _uiState.update { it.copy(cueSoundsEnabled = enabled) }
            viewModelScope.launch { settingsRepository.updateCueSoundsEnabled(enabled) }
        }

        fun onWarningOffsetChanged(text: String) {
            val seconds = text.toIntOrNull()
            val valid = seconds != null && seconds >= 0
            _uiState.update { it.copy(warningOffsetText = text, warningOffsetError = !valid) }
            if (valid) {
                viewModelScope.launch { settingsRepository.updateWarningOffset(seconds!! * MS_PER_SECOND) }
            }
        }
    }
