package io.github.lespelos.punchtimer.ui.onboarding

import android.os.Build

/** Android 13+ asks for the notification permission on a second page; earlier versions only show the first. */
fun onboardingPageCount(sdkInt: Int): Int = if (sdkInt < Build.VERSION_CODES.TIRAMISU) 1 else 2

/** Share of the bar that is filled: the time left in the phase, like the real notification's progress bar. */
fun sampleProgressFraction(
    leftSeconds: Int,
    phaseSeconds: Int,
): Float = if (phaseSeconds <= 0) 0f else (leftSeconds.toFloat() / phaseSeconds).coerceIn(0f, 1f)
