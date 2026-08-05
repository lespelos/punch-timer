package io.github.lespelos.punchtimer.ui.timer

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
class TimerCompleteViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(TimerCompleteUiState())
        val uiState: StateFlow<TimerCompleteUiState> = _uiState.asStateFlow()

        init {
            viewModelScope.launch {
                val config = settingsRepository.workoutConfig.first()
                val totalMs =
                    config.prepDurationMs +
                        config.rounds * config.workDurationMs +
                        (config.rounds - 1).coerceAtLeast(0) * config.restDurationMs
                _uiState.update {
                    it.copy(rounds = config.rounds, totalDurationSeconds = (totalMs / MS_PER_SECOND).toInt())
                }
            }
        }
    }
