package io.github.lespelos.punchtimer.ui.onboarding

import org.junit.Assert.assertEquals
import org.junit.Test

class OnboardingLogicTest {
    @Test
    fun `android 12 and earlier have a single page`() {
        assertEquals(1, onboardingPageCount(sdkInt = 32))
        assertEquals(1, onboardingPageCount(sdkInt = 26))
    }

    @Test
    fun `android 13 and later have two pages`() {
        assertEquals(2, onboardingPageCount(sdkInt = 33))
        assertEquals(2, onboardingPageCount(sdkInt = 36))
    }

    @Test
    fun `sample progress is the time left over the phase length`() {
        assertEquals(137f / 180f, sampleProgressFraction(leftSeconds = 137, phaseSeconds = 180), 0.0001f)
    }

    @Test
    fun `sample progress is clamped and safe for an empty phase`() {
        assertEquals(1f, sampleProgressFraction(leftSeconds = 200, phaseSeconds = 180), 0f)
        assertEquals(0f, sampleProgressFraction(leftSeconds = -5, phaseSeconds = 180), 0f)
        assertEquals(0f, sampleProgressFraction(leftSeconds = 10, phaseSeconds = 0), 0f)
    }
}
