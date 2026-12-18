package io.github.lespelos.punchtimer.core.data

enum class AppTheme { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val theme: AppTheme = AppTheme.SYSTEM,
    val hapticsEnabled: Boolean = true,
    val keepScreenOnEnabled: Boolean = true,
    val pauseOnCallEnabled: Boolean = true,
    val ttsEnabled: Boolean = false,
)
