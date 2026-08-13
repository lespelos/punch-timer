package io.github.lespelos.punchtimer.ui.onboarding

enum class OnboardingPage { USP, PERMISSION }

data class OnboardingUiState(
    val page: OnboardingPage = OnboardingPage.USP,
)
