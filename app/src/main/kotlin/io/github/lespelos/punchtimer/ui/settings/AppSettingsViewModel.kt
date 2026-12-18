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

@HiltViewModel
class AppSettingsViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(AppSettingsUiState())
        val uiState: StateFlow<AppSettingsUiState> = _uiState.asStateFlow()

        init {
            viewModelScope.launch {
                val app = settingsRepository.appSettings.first()
                val hasRequestedNotificationPermission = settingsRepository.hasRequestedNotificationPermission.first()
                _uiState.update {
                    it.copy(
                        theme = app.theme,
                        hapticsEnabled = app.hapticsEnabled,
                        keepScreenOnEnabled = app.keepScreenOnEnabled,
                        pauseOnCallEnabled = app.pauseOnCallEnabled,
                        ttsEnabled = app.ttsEnabled,
                        hasRequestedNotificationPermission = hasRequestedNotificationPermission,
                        isLoaded = true,
                    )
                }
            }
        }

        fun onThemeChanged(theme: AppTheme) {
            _uiState.update { it.copy(theme = theme) }
            viewModelScope.launch { settingsRepository.updateTheme(theme) }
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

        fun onTtsChanged(enabled: Boolean) {
            _uiState.update { it.copy(ttsEnabled = enabled) }
            viewModelScope.launch { settingsRepository.updateTtsEnabled(enabled) }
        }

        fun onNotificationPermissionRequested() {
            _uiState.update { it.copy(hasRequestedNotificationPermission = true) }
            viewModelScope.launch { settingsRepository.markNotificationPermissionRequested() }
        }
    }
