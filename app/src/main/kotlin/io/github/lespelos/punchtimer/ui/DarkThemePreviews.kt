@file:Suppress(
    "UnusedPrivateMember", // used by the Compose preview system
    "MagicNumber", // sample data
)

package io.github.lespelos.punchtimer.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import io.github.lespelos.punchtimer.core.data.AppTheme
import io.github.lespelos.punchtimer.ui.onboarding.OnboardingPermissionPage
import io.github.lespelos.punchtimer.ui.onboarding.OnboardingUspPage
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme
import io.github.lespelos.punchtimer.ui.timer.StopConfirmationDialog
import io.github.lespelos.punchtimer.ui.timer.TimerCompleteScreenContent
import io.github.lespelos.punchtimer.ui.timer.TimerCompleteUiState

// Dark-theme previews of the screens that have no dark preview of their own (Home, the duration picker and the
// workout screen, which looks the same in both themes, have theirs next to the screen).

@Preview(name = "Workout complete, dark", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun TimerCompleteDarkPreview() {
    PunchTimerTheme(theme = AppTheme.DARK) {
        TimerCompleteScreenContent(
            uiState =
                TimerCompleteUiState(
                    rounds = 12,
                    durationSeconds = 2_830,
                    workSeconds = 2_160,
                    restSeconds = 660,
                ),
            onDone = {},
            onStartAgain = {},
        )
    }
}

@Preview(name = "Onboarding 1, dark", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun OnboardingUspDarkPreview() {
    PunchTimerTheme(theme = AppTheme.DARK) {
        OnboardingUspPage(onNext = {}, onSkip = {})
    }
}

@Preview(name = "Onboarding 2, dark", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun OnboardingPermissionDarkPreview() {
    PunchTimerTheme(theme = AppTheme.DARK) {
        OnboardingPermissionPage(onPermissionRequested = {}, onComplete = {})
    }
}

@Preview(name = "Stop dialog, dark", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun StopDialogDarkPreview() {
    PunchTimerTheme(theme = AppTheme.DARK) {
        StopConfirmationDialog(onConfirm = {}, onKeepGoing = {})
    }
}
