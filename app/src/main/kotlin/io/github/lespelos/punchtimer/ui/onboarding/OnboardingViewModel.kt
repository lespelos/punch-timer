package io.github.lespelos.punchtimer.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(OnboardingUiState())
        val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

        fun onNextFromUspPage() {
            _uiState.update { it.copy(page = OnboardingPage.PERMISSION) }
        }

        fun onBackFromPermissionPage() {
            _uiState.update { it.copy(page = OnboardingPage.USP) }
        }

        fun onNotificationPermissionRequested() {
            viewModelScope.launch { settingsRepository.markNotificationPermissionRequested() }
        }

        fun onOnboardingComplete(onDone: () -> Unit) {
            viewModelScope.launch {
                settingsRepository.markOnboardingSeen()
                onDone()
            }
        }
    }
