@file:Suppress(
    "UnusedPrivateMember", // used by the Compose preview system
    "MagicNumber", // preview sizes
)

package io.github.lespelos.punchtimer.ui.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import io.github.lespelos.punchtimer.core.data.AppTheme
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme

// The dark previews live with the other dark previews (DarkThemePreviews.kt).

@Preview(name = "Onboarding 1, music", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun OnboardingMusicPreview() {
    PunchTimerTheme(theme = AppTheme.LIGHT) { OnboardingUspPage(onNext = {}) }
}

@Preview(name = "Onboarding 1, Android 12 (no dots)", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun OnboardingMusicSinglePagePreview() {
    PunchTimerTheme(theme = AppTheme.LIGHT) { OnboardingUspPage(onNext = {}, pageCount = 1) }
}

@Preview(name = "Onboarding 2, notifications", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun OnboardingNotificationsPreview() {
    PunchTimerTheme(theme = AppTheme.LIGHT) { OnboardingPermissionPage(onPermissionRequested = {}, onComplete = {}) }
}

@Preview(name = "Onboarding 2, 200% font", showBackground = true, widthDp = 360, heightDp = 640, fontScale = 2f)
@Composable
private fun OnboardingNotificationsSmallPreview() {
    PunchTimerTheme(theme = AppTheme.LIGHT) { OnboardingPermissionPage(onPermissionRequested = {}, onComplete = {}) }
}
