@file:Suppress(
    "UnusedPrivateMember", // used by the Compose preview system
    "MagicNumber", // sample data
)

package io.github.lespelos.punchtimer.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import io.github.lespelos.punchtimer.core.data.AppTheme
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme

@Composable
private fun SettingsPage(theme: AppTheme) {
    PunchTimerTheme(theme = theme) {
        SettingsScreenContent(
            uiState = SettingsUiState(theme = theme, ttsEnabled = false, isLoaded = true),
            notificationsAvailable = true,
            notificationsOn = true,
            languageTag = null,
            callbacks = SettingsCallbacks(),
        )
    }
}

@Preview(name = "Settings, light", showBackground = true, widthDp = 360, heightDp = 900)
@Composable
private fun SettingsLightPreview() = SettingsPage(AppTheme.LIGHT)

@Preview(name = "Settings, dark", showBackground = true, widthDp = 360, heightDp = 900)
@Composable
private fun SettingsDarkPreview() = SettingsPage(AppTheme.DARK)

@Preview(name = "Settings, ducking disabled, small screen", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun SettingsCuesOffPreview() {
    PunchTimerTheme(theme = AppTheme.LIGHT) {
        SettingsScreenContent(
            uiState = SettingsUiState(cueSoundsEnabled = false, warningOffsetMs = 12_000L, isLoaded = true),
            notificationsAvailable = true,
            notificationsOn = false,
            languageTag = "en",
            callbacks = SettingsCallbacks(),
        )
    }
}

@Composable
private fun WarningSheetPage(theme: AppTheme) {
    PunchTimerTheme(theme = theme) {
        SettingsOptionSheetContent(
            title = "Warning before the end",
            explanation = "A signal warns you that the round or rest is about to end.",
            options = listOf(0L, 5_000L, 10_000L, 15_000L, 30_000L).map { SheetOption(it, "${it / 1000} seconds") },
            selected = 10_000L,
            onSelect = {},
        )
    }
}

@Preview(name = "Warning sheet, light", showBackground = true, widthDp = 360, heightDp = 560)
@Composable
private fun WarningSheetLightPreview() = WarningSheetPage(AppTheme.LIGHT)

@Preview(name = "Warning sheet, dark", showBackground = true, widthDp = 360, heightDp = 560)
@Composable
private fun WarningSheetDarkPreview() = WarningSheetPage(AppTheme.DARK)
