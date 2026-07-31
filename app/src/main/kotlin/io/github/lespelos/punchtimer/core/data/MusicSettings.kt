package io.github.lespelos.punchtimer.core.data

data class MusicSettings(
    val pauseDuringRest: Boolean = true,
    val pauseDuringWork: Boolean = false,
    val duckingEnabled: Boolean = true,
    val cueSoundsEnabled: Boolean = true,
)
