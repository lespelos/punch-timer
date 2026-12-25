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
import io.github.lespelos.punchtimer.ui.settings.AppSettingsScreenContent
import io.github.lespelos.punchtimer.ui.settings.AppSettingsUiState
import io.github.lespelos.punchtimer.ui.settings.MusicSettingsScreenContent
import io.github.lespelos.punchtimer.ui.settings.MusicSettingsUiState
import io.github.lespelos.punchtimer.ui.settings.SettingsHubScreen
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme
import io.github.lespelos.punchtimer.ui.timer.StopConfirmationDialog
import io.github.lespelos.punchtimer.ui.timer.TimerCompleteScreenContent
import io.github.lespelos.punchtimer.ui.timer.TimerCompleteUiState

// Dark-theme previews of the screens that have no dark preview of their own (Home, the duration picker and the
// workout screen, which looks the same in both themes, have theirs next to the screen).

@Preview(name = "Settings hub, dark", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun SettingsHubDarkPreview() {
    PunchTimerTheme(theme = AppTheme.DARK) {
        SettingsHubScreen(onBack = {}, onMusicSettingsClick = {}, onAppSettingsClick = {})
    }
}

@Preview(name = "App settings, dark", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun AppSettingsDarkPreview() {
    PunchTimerTheme(theme = AppTheme.DARK) {
        AppSettingsScreenContent(
            uiState = AppSettingsUiState(theme = AppTheme.DARK, isLoaded = true),
            onBack = {},
            onThemeChanged = {},
            onHapticsChanged = {},
            onKeepScreenOnChanged = {},
            onPauseOnCallChanged = {},
            onTtsChanged = {},
            onNotificationPermissionRequested = {},
        )
    }
}

@Preview(name = "Music settings, dark", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun MusicSettingsDarkPreview() {
    PunchTimerTheme(theme = AppTheme.DARK) {
        MusicSettingsScreenContent(
            uiState = MusicSettingsUiState(warningOffsetText = "10"),
            onBack = {},
            onPauseDuringRestChanged = {},
            onPauseDuringWorkChanged = {},
            onDuckingChanged = {},
            onCueSoundsChanged = {},
            onWarningOffsetChanged = {},
        )
    }
}

@Preview(name = "Workout complete, dark", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun TimerCompleteDarkPreview() {
    PunchTimerTheme(theme = AppTheme.DARK) {
        TimerCompleteScreenContent(
            uiState = TimerCompleteUiState(rounds = 12, totalDurationSeconds = 2_700),
            onDone = {},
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
