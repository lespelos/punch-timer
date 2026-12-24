@file:Suppress(
    "UnusedPrivateMember", // used by the Compose preview system
    "MagicNumber", // sample data
    "TooManyFunctions", // one preview per state
    "LongParameterList", // sample state builder
)

package io.github.lespelos.punchtimer.ui.timer

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import io.github.lespelos.punchtimer.core.data.AppTheme
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme

private fun previewState(
    phase: Phase,
    remainingSeconds: Int = 137,
    progress: Float = 0.76f,
    nextStep: NextStep? = null,
    isPaused: Boolean = false,
    isMusicPausedByUs: Boolean = false,
    isDucking: Boolean = false,
    showStopConfirmation: Boolean = false,
) = TimerUiState(
    isStarting = false,
    phase = phase,
    round = if (phase == Phase.PREP) 0 else 3,
    totalRounds = 12,
    remainingSeconds = remainingSeconds,
    progress = progress,
    nextStep = nextStep,
    isPaused = isPaused,
    isMusicPausedByUs = isMusicPausedByUs,
    isDucking = isDucking,
    showStopConfirmation = showStopConfirmation,
)

@Composable
private fun PreviewScreen(state: TimerUiState) {
    PunchTimerTheme(theme = AppTheme.SYSTEM) {
        TimerScreenContent(
            uiState = state,
            onPauseResumeClick = {},
            onSkipClick = {},
            onStopClick = {},
            onConfirmStop = {},
            onCancelStop = {},
        )
    }
}

@Preview(name = "Prep", widthDp = 412, heightDp = 892)
@Composable
private fun TimerPrepPreview() =
    PreviewScreen(previewState(Phase.PREP, remainingSeconds = 7, progress = 0.7f, nextStep = NextStep.Work(180)))

@Preview(name = "Work", widthDp = 412, heightDp = 892)
@Composable
private fun TimerWorkPreview() = PreviewScreen(previewState(Phase.WORK, nextStep = NextStep.Rest(60)))

@Preview(name = "Rest, music paused", widthDp = 412, heightDp = 892)
@Composable
private fun TimerRestPreview() =
    PreviewScreen(
        previewState(
            Phase.REST,
            remainingSeconds = 42,
            progress = 0.7f,
            nextStep = NextStep.Work(180),
            isMusicPausedByUs = true,
        ),
    )

@Preview(name = "Last round, music lowered", widthDp = 412, heightDp = 892)
@Composable
private fun TimerLastRoundPreview() =
    PreviewScreen(previewState(Phase.WORK, nextStep = NextStep.LastRound, isDucking = true))

@Preview(name = "Paused", widthDp = 412, heightDp = 892)
@Composable
private fun TimerPausedPreview() =
    PreviewScreen(previewState(Phase.WORK, nextStep = NextStep.Rest(60), isPaused = true, isMusicPausedByUs = true))

@Preview(name = "Stop dialog", widthDp = 412, heightDp = 892)
@Composable
private fun TimerStopDialogPreview() =
    PreviewScreen(
        previewState(
            Phase.WORK,
            nextStep = NextStep.Rest(60),
            isPaused = true,
            isMusicPausedByUs = true,
            showStopConfirmation = true,
        ),
    )

@Preview(name = "61:01 fits the ring", widthDp = 412, heightDp = 892)
@Composable
private fun TimerLongCountdownPreview() =
    PreviewScreen(previewState(Phase.WORK, remainingSeconds = 3_661, progress = 1f, nextStep = NextStep.Rest(60)))

@Preview(name = "Small phone 360x640, 200% font", widthDp = 360, heightDp = 640, fontScale = 2f)
@Composable
private fun TimerSmallLargeFontPreview() =
    PreviewScreen(previewState(Phase.WORK, nextStep = NextStep.Rest(60), isMusicPausedByUs = true))

@Preview(name = "Landscape", widthDp = 892, heightDp = 412)
@Composable
private fun TimerLandscapePreview() =
    PreviewScreen(previewState(Phase.REST, nextStep = NextStep.Work(180), isMusicPausedByUs = true))
