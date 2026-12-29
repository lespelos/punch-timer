# Onboarding redesign — implementation plan

Spec: `docs/superpowers/specs/2026-12-29-onboarding-redesign-design.md` · Issue #125

1. **Tests first (red)** — `OnboardingLogicTest` (`onboardingPageCount` 1 below API 33, 2 from 33; `sampleProgressFraction`), and
   `OnboardingViewModelTest` (`onBackFromPermissionPage` returns to the USP page, no-op on the USP page).
2. **Logic** — `OnboardingLogic.kt` (page count, sample progress); `OnboardingViewModel.onBackFromPermissionPage()`.
3. **Strings** — new copy in `strings.xml` (title/body of both pages, captions, `Turn on notifications`, page indicator description); remove
   `onboarding_action_skip`.
4. **UI** — `OnboardingComponents.kt` (page layout, `PageIndicator`, `MusicIllustration`, `NotificationIllustration`), rewrite
   `OnboardingUspPage` (no `onSkip`) and `OnboardingPermissionPage`; `OnboardingScreen` wires page count + `BackHandler`.
5. **Previews** — `OnboardingPreviews.kt` (light, dark, small screen / large font); update `DarkThemePreviews.kt` call sites.
6. **Docs** — MASTER_PLAN (current phase line, Last updated, decision-log row, device verification pending).
7. **Build** on the build machine: `ktlintCheck detekt testDebugUnitTest assembleDebug`; open PR (`Closes #125`).
