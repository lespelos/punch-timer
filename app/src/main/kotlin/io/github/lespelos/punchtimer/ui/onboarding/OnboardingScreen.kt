package io.github.lespelos.punchtimer.ui.onboarding

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel

@Composable
fun OnboardingScreen(
    onOnboardingComplete: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val pageCount = onboardingPageCount(Build.VERSION.SDK_INT)

    // System back on page 2 returns to page 1; on page 1 it keeps its default behaviour.
    BackHandler(enabled = uiState.page == OnboardingPage.PERMISSION) { viewModel.onBackFromPermissionPage() }

    when (uiState.page) {
        OnboardingPage.USP -> {
            val advance: () -> Unit =
                if (pageCount == 1) {
                    { viewModel.onOnboardingComplete(onOnboardingComplete) }
                } else {
                    viewModel::onNextFromUspPage
                }
            OnboardingUspPage(onNext = advance, pageCount = pageCount)
        }
        OnboardingPage.PERMISSION -> {
            OnboardingPermissionPage(
                onPermissionRequested = viewModel::onNotificationPermissionRequested,
                onComplete = { viewModel.onOnboardingComplete(onOnboardingComplete) },
            )
        }
    }
}
