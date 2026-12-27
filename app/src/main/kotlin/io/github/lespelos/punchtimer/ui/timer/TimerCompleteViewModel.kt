package io.github.lespelos.punchtimer.ui.timer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Shows the time the finished workout actually took, as measured by the engine, never recomputed from
 *  the saved settings (which can have changed, and know nothing of skipped phases). */
@HiltViewModel
class TimerCompleteViewModel
    @Inject
    constructor(
        repository: WorkoutStateRepository,
    ) : ViewModel() {
        val uiState: StateFlow<TimerCompleteUiState> =
            repository.finishedWorkout
                .map { it?.toCompleteUiState() ?: TimerCompleteUiState() }
                .stateIn(
                    viewModelScope,
                    SharingStarted.Eagerly,
                    repository.finishedWorkout.value?.toCompleteUiState() ?: TimerCompleteUiState(),
                )
    }
