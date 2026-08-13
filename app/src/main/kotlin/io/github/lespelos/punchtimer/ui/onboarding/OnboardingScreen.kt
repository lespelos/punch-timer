package io.github.lespelos.punchtimer.ui.onboarding

import android.os.Build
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
    val skipPermissionPage = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU

    when (uiState.page) {
        OnboardingPage.USP -> {
            val advance: () -> Unit =
                if (skipPermissionPage) {
                    { viewModel.onOnboardingComplete(onOnboardingComplete) }
                } else {
                    viewModel::onNextFromUspPage
                }
            OnboardingUspPage(onNext = advance, onSkip = advance)
        }
        OnboardingPage.PERMISSION -> {
            OnboardingPermissionPage(
                onPermissionRequested = viewModel::onNotificationPermissionRequested,
                onComplete = { viewModel.onOnboardingComplete(onOnboardingComplete) },
            )
        }
    }
}
