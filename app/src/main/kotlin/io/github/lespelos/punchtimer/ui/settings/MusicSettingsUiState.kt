package io.github.lespelos.punchtimer.ui.settings

data class MusicSettingsUiState(
    val pauseDuringRest: Boolean = true,
    val pauseDuringWork: Boolean = false,
    val duckingEnabled: Boolean = true,
    val cueSoundsEnabled: Boolean = true,
    val warningOffsetText: String = "",
    val warningOffsetError: Boolean = false,
)
