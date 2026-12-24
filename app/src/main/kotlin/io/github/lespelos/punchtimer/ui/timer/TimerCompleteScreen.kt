package io.github.lespelos.punchtimer.ui.timer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.timer.formatDuration
import io.github.lespelos.punchtimer.ui.theme.mainButtonColors

@Composable
fun TimerCompleteScreen(
    onDone: () -> Unit,
    viewModel: TimerCompleteViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    TimerCompleteScreenContent(uiState = uiState, onDone = onDone)
}

@Composable
fun TimerCompleteScreenContent(
    uiState: TimerCompleteUiState,
    onDone: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.timer_complete_title))
        Text(stringResource(R.string.timer_complete_rounds, uiState.rounds))
        Text(stringResource(R.string.timer_complete_duration, formatDuration(uiState.totalDurationSeconds)))
        Button(onClick = onDone, colors = mainButtonColors()) {
            Text(stringResource(R.string.timer_complete_done))
        }
    }
}
