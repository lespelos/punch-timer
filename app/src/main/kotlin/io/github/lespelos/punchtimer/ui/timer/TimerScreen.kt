@file:Suppress("TooManyFunctions") // Compose UI file: one composable per screen element plus 3 preview variants

package io.github.lespelos.punchtimer.ui.timer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.data.AppTheme
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.formatDuration
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme
import io.github.lespelos.punchtimer.ui.theme.onPhaseColor
import io.github.lespelos.punchtimer.ui.theme.phaseColor

private val COUNTDOWN_FONT_SIZE = 96.sp

@Composable
fun TimerScreen(
    onWorkoutComplete: () -> Unit,
    onWorkoutStopped: () -> Unit,
    viewModel: TimerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.navEvents.collect { event ->
            when (event) {
                TimerNavEvent.NavigateToComplete -> onWorkoutComplete()
                TimerNavEvent.NavigateToHome -> onWorkoutStopped()
            }
        }
    }

    BackHandler(enabled = !uiState.isStarting) { viewModel.onStopClick() }
    KeepScreenOnEffect(enabled = uiState.keepScreenOn && !uiState.isStarting)

    TimerScreenContent(
        uiState = uiState,
        onPauseResumeClick = viewModel::onPauseResumeClick,
        onSkipClick = viewModel::onSkipClick,
        onStopClick = viewModel::onStopClick,
        onConfirmStop = viewModel::onConfirmStop,
        onCancelStop = viewModel::onCancelStop,
    )
}

@Composable
@Suppress("LongParameterList") // Callbacks for all control actions are needed
fun TimerScreenContent(
    uiState: TimerUiState,
    onPauseResumeClick: () -> Unit,
    onSkipClick: () -> Unit,
    onStopClick: () -> Unit,
    onConfirmStop: () -> Unit,
    onCancelStop: () -> Unit,
) {
    if (uiState.isStarting) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val textColor = onPhaseColor(uiState.phase)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(phaseColor(uiState.phase))
                .safeDrawingPadding()
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RoundIndicator(uiState.phase, uiState.round, uiState.totalRounds, textColor)
        CountdownDisplay(uiState.remainingSeconds, textColor)
        MusicStatusChip(uiState.isMusicPausedByUs, uiState.isDucking, textColor)
        ControlRow(
            isPaused = uiState.isPaused,
            onPauseResumeClick = onPauseResumeClick,
            onSkipClick = onSkipClick,
            onStopClick = onStopClick,
        )
    }

    if (uiState.showStopConfirmation) {
        StopConfirmationDialog(onConfirm = onConfirmStop, onDismiss = onCancelStop)
    }
}

/** Holds the screen awake for as long as [enabled] is true (the window's `FLAG_KEEP_SCREEN_ON`, via
 *  [View.keepScreenOn]); released again on toggle-off and when the Timer screen leaves composition. */
@Composable
private fun KeepScreenOnEffect(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
private fun CountdownDisplay(
    remainingSeconds: Int,
    textColor: Color,
) {
    Text(text = formatDuration(remainingSeconds), color = textColor, fontSize = COUNTDOWN_FONT_SIZE)
}

@Composable
private fun RoundIndicator(
    phase: Phase,
    round: Int,
    totalRounds: Int,
    textColor: Color,
) {
    val phaseName =
        stringResource(
            when (phase) {
                Phase.PREP -> R.string.timer_phase_prep
                Phase.WORK -> R.string.timer_phase_work
                Phase.REST -> R.string.timer_phase_rest
            },
        )
    val text =
        if (phase == Phase.PREP) {
            stringResource(R.string.timer_round_indicator_prep, phaseName)
        } else {
            stringResource(R.string.timer_round_indicator, phaseName, round, totalRounds)
        }
    Text(text = text, color = textColor)
}

@Composable
private fun MusicStatusChip(
    isMusicPausedByUs: Boolean,
    isDucking: Boolean,
    textColor: Color,
) {
    val label =
        when {
            isDucking -> stringResource(R.string.timer_music_status_ducking)
            isMusicPausedByUs -> stringResource(R.string.timer_music_status_paused)
            else -> null
        }
    if (label != null) {
        Text(text = label, color = textColor)
    }
}

@Composable
private fun ControlRow(
    isPaused: Boolean,
    onPauseResumeClick: () -> Unit,
    onSkipClick: () -> Unit,
    onStopClick: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onPauseResumeClick) {
            Text(stringResource(if (isPaused) R.string.timer_control_resume else R.string.timer_control_pause))
        }
        Button(onClick = onSkipClick) {
            Text(stringResource(R.string.timer_control_skip))
        }
        Button(onClick = onStopClick) {
            Text(stringResource(R.string.timer_control_stop))
        }
    }
}

@Composable
private fun StopConfirmationDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.timer_stop_dialog_title)) },
        text = { Text(stringResource(R.string.timer_stop_dialog_message)) },
        confirmButton = { Button(onClick = onConfirm) { Text(stringResource(R.string.timer_stop_dialog_confirm)) } },
        dismissButton = { Button(onClick = onDismiss) { Text(stringResource(R.string.timer_stop_dialog_cancel)) } },
    )
}

private fun previewState(
    phase: Phase,
    isMusicPausedByUs: Boolean = false,
    isDucking: Boolean = false,
) = TimerUiState(
    isStarting = false,
    phase = phase,
    round = 3,
    totalRounds = 8,
    remainingSeconds = 42,
    isMusicPausedByUs = isMusicPausedByUs,
    isDucking = isDucking,
)

@Preview(showBackground = true)
@Composable
@Suppress("UnusedPrivateMember") // Used by Compose preview system
private fun TimerScreenWorkPreview() {
    PunchTimerTheme(theme = AppTheme.SYSTEM) {
        TimerScreenContent(
            uiState = previewState(Phase.WORK, isMusicPausedByUs = true),
            onPauseResumeClick = {},
            onSkipClick = {},
            onStopClick = {},
            onConfirmStop = {},
            onCancelStop = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
@Suppress("UnusedPrivateMember") // Used by Compose preview system
private fun TimerScreenRestPreview() {
    PunchTimerTheme(theme = AppTheme.SYSTEM) {
        TimerScreenContent(
            uiState = previewState(Phase.REST, isDucking = true),
            onPauseResumeClick = {},
            onSkipClick = {},
            onStopClick = {},
            onConfirmStop = {},
            onCancelStop = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
@Suppress("UnusedPrivateMember") // Used by Compose preview system
private fun TimerScreenPrepPreview() {
    PunchTimerTheme(theme = AppTheme.SYSTEM) {
        TimerScreenContent(
            uiState = previewState(Phase.PREP),
            onPauseResumeClick = {},
            onSkipClick = {},
            onStopClick = {},
            onConfirmStop = {},
            onCancelStop = {},
        )
    }
}
