package io.github.lespelos.punchtimer.ui.settings

import io.github.lespelos.punchtimer.core.data.AppTheme
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig

data class SettingsUiState(
    val cueSoundsEnabled: Boolean = true,
    val duckingEnabled: Boolean = true,
    val ttsEnabled: Boolean = false,
    val warningOffsetMs: Long = WorkoutConfig.DEFAULT_WARNING_OFFSET_MS,
    val hapticsEnabled: Boolean = true,
    val keepScreenOnEnabled: Boolean = true,
    val pauseOnCallEnabled: Boolean = true,
    val theme: AppTheme = AppTheme.SYSTEM,
    val hasRequestedNotificationPermission: Boolean = false,
    val isLoaded: Boolean = false,
)

/** Every action the page can trigger, so [SettingsScreenContent] stays stateless and previewable. */
data class SettingsCallbacks(
    val onBack: () -> Unit = {},
    val onCueSoundsChanged: (Boolean) -> Unit = {},
    val onDuckingChanged: (Boolean) -> Unit = {},
    val onTtsChanged: (Boolean) -> Unit = {},
    val onWarningClick: () -> Unit = {},
    val onHapticsChanged: (Boolean) -> Unit = {},
    val onKeepScreenOnChanged: (Boolean) -> Unit = {},
    val onPauseOnCallChanged: (Boolean) -> Unit = {},
    val onNotificationClick: () -> Unit = {},
    val onThemeChanged: (AppTheme) -> Unit = {},
    val onLanguageClick: () -> Unit = {},
)
