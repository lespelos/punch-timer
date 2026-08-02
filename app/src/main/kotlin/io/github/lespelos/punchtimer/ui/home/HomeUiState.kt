package io.github.lespelos.punchtimer.ui.home

data class HomeUiState(
    val roundsText: String = "",
    val prepText: String = "",
    val workText: String = "",
    val restText: String = "",
    val roundsError: Boolean = false,
    val prepError: Boolean = false,
    val workError: Boolean = false,
    val restError: Boolean = false,
) {
    val canStart: Boolean
        get() = !roundsError && !prepError && !workError && !restError
}
