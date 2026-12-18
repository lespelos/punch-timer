package io.github.lespelos.punchtimer.ui.settings

import io.github.lespelos.punchtimer.core.data.AppTheme

data class AppSettingsUiState(
    val theme: AppTheme = AppTheme.SYSTEM,
    val hapticsEnabled: Boolean = true,
    val keepScreenOnEnabled: Boolean = true,
    val pauseOnCallEnabled: Boolean = true,
    val ttsEnabled: Boolean = false,
    val hasRequestedNotificationPermission: Boolean = false,
    val isLoaded: Boolean = false,
)
