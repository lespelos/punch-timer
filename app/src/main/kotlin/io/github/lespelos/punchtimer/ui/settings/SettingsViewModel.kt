package io.github.lespelos.punchtimer.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lespelos.punchtimer.core.data.AppTheme
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Backs the single settings page. Every change is saved at once. "Pause music" is deliberately absent: it lives on
 * Home, and nothing here writes `pauseDuringRest` / `pauseDuringWork`.
 */
@HiltViewModel
@Suppress("TooManyFunctions") // one small handler per setting, following the established pattern
class SettingsViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(SettingsUiState())
        val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

        init {
            viewModelScope.launch {
                val app = settingsRepository.appSettings.first()
                val music = settingsRepository.musicSettings.first()
                val config = settingsRepository.workoutConfig.first()
                val hasRequestedNotificationPermission = settingsRepository.hasRequestedNotificationPermission.first()
                _uiState.update {
                    it.copy(
                        cueSoundsEnabled = music.cueSoundsEnabled,
                        duckingEnabled = music.duckingEnabled,
                        ttsEnabled = app.ttsEnabled,
                        warningOffsetMs = config.warningOffsetMs,
                        hapticsEnabled = app.hapticsEnabled,
                        keepScreenOnEnabled = app.keepScreenOnEnabled,
                        pauseOnCallEnabled = app.pauseOnCallEnabled,
                        theme = app.theme,
                        hasRequestedNotificationPermission = hasRequestedNotificationPermission,
                        isLoaded = true,
                    )
                }
            }
        }

        fun onCueSoundsChanged(enabled: Boolean) {
            _uiState.update { it.copy(cueSoundsEnabled = enabled) }
            viewModelScope.launch { settingsRepository.updateCueSoundsEnabled(enabled) }
        }

        fun onDuckingChanged(enabled: Boolean) {
            _uiState.update { it.copy(duckingEnabled = enabled) }
            viewModelScope.launch { settingsRepository.updateDuckingEnabled(enabled) }
        }

        fun onTtsChanged(enabled: Boolean) {
            _uiState.update { it.copy(ttsEnabled = enabled) }
            viewModelScope.launch { settingsRepository.updateTtsEnabled(enabled) }
        }

        fun onWarningOffsetChanged(offsetMs: Long) {
            _uiState.update { it.copy(warningOffsetMs = offsetMs) }
            viewModelScope.launch { settingsRepository.updateWarningOffset(offsetMs) }
        }

        fun onHapticsChanged(enabled: Boolean) {
            _uiState.update { it.copy(hapticsEnabled = enabled) }
            viewModelScope.launch { settingsRepository.updateHapticsEnabled(enabled) }
        }

        fun onKeepScreenOnChanged(enabled: Boolean) {
            _uiState.update { it.copy(keepScreenOnEnabled = enabled) }
            viewModelScope.launch { settingsRepository.updateKeepScreenOnEnabled(enabled) }
        }

        fun onPauseOnCallChanged(enabled: Boolean) {
            _uiState.update { it.copy(pauseOnCallEnabled = enabled) }
            viewModelScope.launch { settingsRepository.updatePauseOnCallEnabled(enabled) }
        }

        fun onThemeChanged(theme: AppTheme) {
            _uiState.update { it.copy(theme = theme) }
            viewModelScope.launch { settingsRepository.updateTheme(theme) }
        }

        fun onNotificationPermissionRequested() {
            _uiState.update { it.copy(hasRequestedNotificationPermission = true) }
            viewModelScope.launch { settingsRepository.markNotificationPermissionRequested() }
        }
    }
