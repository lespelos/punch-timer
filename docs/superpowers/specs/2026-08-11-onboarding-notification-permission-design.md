# Onboarding + notification permission flow — design spec

**Sub-issue:** [#55](https://github.com/lespelos/punch-timer/issues/55) (Phase 4.2 of epic [#4](https://github.com/lespelos/punch-timer/issues/4))
**Date:** 2026-08-11
**Depends on:** [#54](https://github.com/lespelos/punch-timer/issues/54) App-wide settings — merged to `main` (this issue extends `SettingsRepository`'s `app_settings` DataStore and `AppSettingsScreen`, both introduced there).

## Goal

Clean fresh-install flow: explain the music-control USP, then ask for the `POST_NOTIFICATIONS` permission the workout notification needs, without dead-ending users who deny it. A user who skips or denies during onboarding must be able to grant it later from the app-wide Settings screen — added to this issue's scope during design review, since #54's Settings screen already exists as the natural place to surface it.

## Package layout

```
core/
└── data/
    ├── AppSettings.kt          — untouched (onboarding flags kept off this data class, see below)
    └── SettingsRepository.kt   — extend: hasSeenOnboarding + hasRequestedNotificationPermission flows/updates

ui/
├── onboarding/
│   ├── OnboardingScreen.kt         — new: page host (Usp / Permission)
│   ├── OnboardingUspPage.kt        — new
│   ├── OnboardingPermissionPage.kt — new
│   ├── OnboardingViewModel.kt      — new: @HiltViewModel, page state + completion
│   └── OnboardingUiState.kt        — new
├── settings/
│   ├── AppSettingsScreen.kt        — extend: new notification-permission row (API 33+ only)
│   └── AppSettingsViewModel.kt     — extend: permission status refresh + tap handling
└── navigation/
    └── PunchTimerNavGraph.kt       — new ONBOARDING_ROUTE; nav-gated start destination

MainActivity.kt                     — extend: nullable-gated hasSeenOnboarding read before choosing startDestination
```

No new dependencies — `ActivityResultContracts.RequestPermission`, `ContextCompat.checkSelfPermission`, and `Settings.ACTION_APPLICATION_DETAILS_SETTINGS` are all in `androidx.core`/framework, already present.

## Data layer

Two new booleans in the existing `app_settings` DataStore (same file #54 created, no new `@Qualifier`/provider needed) — kept off the `AppSettings` data class since neither is a user-facing setting shown on `AppSettingsScreen`'s theme/language/haptics/screen-on group:

```kotlin
// core/data/SettingsRepository.kt — additions
val hasSeenOnboarding: Flow<Boolean> =
    appSettingsStore.data.map { prefs -> prefs[hasSeenOnboardingKey] ?: false }

val hasRequestedNotificationPermission: Flow<Boolean> =
    appSettingsStore.data.map { prefs -> prefs[hasRequestedNotificationPermissionKey] ?: false }

suspend fun markOnboardingSeen() = updatePreference(appSettingsStore, hasSeenOnboardingKey, true)

suspend fun markNotificationPermissionRequested() =
    updatePreference(appSettingsStore, hasRequestedNotificationPermissionKey, true)
```

`hasRequestedNotificationPermission` exists solely to disambiguate two states Android's own API conflates: `shouldShowRequestPermissionRationale()` returns `false` both for "never asked" and for "permanently denied — user won't see the OS dialog again." Setting this flag to `true` the instant the OS dialog is ever triggered (from onboarding page 2 **or** the Settings row) lets the Settings row later tell those two states apart and pick the right action (re-launch the OS dialog vs. deep-link to system app settings).

## Onboarding flow

Two pages, manual `Int` state (no pager dependency needed for two fixed pages):

**Page 1 — USP pitch.** Explains auto pause/resume and ducking as one "we control your music for you" pitch. Bottom primary **Next**, top-right secondary **Skip** — both advance to page 2 on API 33+. On API < 33 (no runtime notification permission exists), both instead call `onOnboardingComplete()` directly, skipping page 2 entirely.

**Page 2 — permission ask (API 33+ only).** Explains why notifications matter (live workout status in the notification shade). Primary **Enable notifications** launches `ActivityResultContracts.RequestPermission()` for `POST_NOTIFICATIONS`; secondary **Not now** skips without showing the OS dialog. Both paths, plus whatever the OS dialog result is, call `onOnboardingComplete()` — there is no branch where onboarding fails to complete.

```kotlin
// ui/onboarding/OnboardingViewModel.kt
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun onNextFromUspPage() { _uiState.update { it.copy(page = OnboardingPage.PERMISSION) } }

    fun onNotificationPermissionRequested() {
        viewModelScope.launch { settingsRepository.markNotificationPermissionRequested() }
    }

    fun onOnboardingComplete(onDone: () -> Unit) {
        viewModelScope.launch {
            settingsRepository.markOnboardingSeen()
            onDone()
        }
    }
}
```

`onNotificationPermissionRequested()` is called right before launching the permission dialog (from the Composable, at the same call site as the `ActivityResultLauncher.launch()` call) — this is the one write that matters for the Settings row's later state disambiguation. The `ActivityResultLauncher` registration itself lives in `OnboardingScreen` (Composable/Activity-level glue, same precedent as `applyLanguage()`'s `activity.recreate()` in #54 — no fake seam, not unit-tested).

## Nav gating

```kotlin
// ui/navigation/PunchTimerNavGraph.kt
const val ONBOARDING_ROUTE = "onboarding"
```

`MainActivity` collects `hasSeenOnboarding` as nullable initial state — `null` means "DataStore's first emission hasn't arrived yet," and nothing is rendered until it resolves, so there's no flash of Home before a redirect to onboarding:

```kotlin
val hasSeenOnboarding by settingsRepository.hasSeenOnboarding.collectAsState(initial = null)
if (hasSeenOnboarding != null) {
    PunchTimerNavGraph(startDestination = if (hasSeenOnboarding == true) HOME_ROUTE else ONBOARDING_ROUTE)
}
```

This differs from the existing `appSettings.collectAsState(initial = AppSettings())` pattern (which has a safe default, `SYSTEM` theme) — here a wrong default is directly user-visible (either onboarding never shows, or it shows on every launch), so the nullable guard is required rather than optional polish. `PunchTimerNavGraph` gains a `startDestination: String` parameter (defaulting to `HOME_ROUTE` for existing call sites/tests) instead of hardcoding it. The `onboarding` composable calls `onOnboardingComplete { navController.navigate(HOME_ROUTE) { popUpTo(ONBOARDING_ROUTE) { inclusive = true } } }` so onboarding never re-enters the back stack.

## Settings-screen addition

New row in `AppSettingsScreen`, API 33+ only (hidden entirely below that — mirrors onboarding page 2's skip, since the permission concept doesn't exist pre-33):

- **Granted:** informational row only ("Workout notifications — Granted"), no tap action.
- **Not granted, never requested or still re-promptable** (`!hasRequestedNotificationPermission`, or `shouldShowRequestPermissionRationale` is `true`): tapping launches the OS dialog directly (same `ActivityResultContracts.RequestPermission()` mechanism as onboarding), and records `markNotificationPermissionRequested()` before launching.
- **Not granted, already requested, and the OS won't re-prompt** (`hasRequestedNotificationPermission && !shouldShowRequestPermissionRationale`): tapping deep-links to `Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))`.

Status is rechecked via `ContextCompat.checkSelfPermission` on `Lifecycle.Event.ON_RESUME` (`LifecycleEventEffect` or equivalent), so returning from either the OS dialog or system app settings updates the row without needing to leave and re-enter the screen.

`AppSettingsViewModel` gains the `hasRequestedNotificationPermission` flag as part of its loaded state (same one-shot `.first()` read as the other three fields) and a method to mark it requested; the live `checkSelfPermission`/`shouldShowRequestPermissionRationale` reads and the `Intent` launches stay in the Composable, since both need an `Activity`/`Context`, matching how the language row already reaches for `LocalContext.current as Activity`.

## Testing

- **`SettingsRepositoryTest`** (existing file, extended): default-`false`/persist/update round-trip for both new flags, same shape as #54's `appSettings` cases.
- **`OnboardingViewModelTest`** (new): page starts at USP; `onNextFromUspPage()` moves to permission page; `onOnboardingComplete()` always calls `markOnboardingSeen()` and invokes its callback, regardless of which page it's called from; `onNotificationPermissionRequested()` writes the flag.
- **`AppSettingsViewModelTest`** (existing file, extended): loaded state includes `hasRequestedNotificationPermission` from a seeded repository value.
- No instrumented test for the OS permission dialog, `shouldShowRequestPermissionRationale`, or the nav start-destination gating end-to-end — same standing deferral as #54 (no CI emulator step); manual device verification covers these, documented in the PR description.

## Error handling

No new error classes. Both new flags are plain booleans with a safe default (`false`) on missing key, same pattern as every other `SettingsRepository` field. `shouldShowRequestPermissionRationale` and `checkSelfPermission` don't throw. The `ACTION_APPLICATION_DETAILS_SETTINGS` intent is always resolvable (it's a core OS settings screen, not an optional component) so no "no activity found" fallback is needed.

## Out of scope (deferred)

- Applying haptics/screen-on/theme reactively during a workout — #57.
- Audio focus loss handling — #56.
- Process-death restore + instrumented tests — #58 (this is also where real instrumented coverage of the permission flow would eventually belong, if ever added).
- A translated string resource for onboarding text beyond the existing English/System-default language mechanism from #54 — no new language ships here.

## Decision log entry (to be added to `docs/MASTER_PLAN.md` in the same PR)

> Onboarding + notification permission design (#55, `docs/superpowers/specs/2026-08-11-onboarding-notification-permission-design.md`): 2-page onboarding (USP pitch, then permission ask on API 33+ only) gated by a new `hasSeenOnboarding` flag in #54's `app_settings` DataStore; `MainActivity` reads it as nullable state before choosing `PunchTimerNavGraph`'s start destination, to avoid a Home flash before redirecting. A second flag, `hasRequestedNotificationPermission`, is set the moment the OS dialog is ever triggered (onboarding or Settings) — needed because Android's `shouldShowRequestPermissionRationale()` can't otherwise distinguish "never asked" from "permanently denied." Scope grew during design review to add a notification-permission row to #54's `AppSettingsScreen` (API 33+ only), so a user who skips or denies during onboarding isn't dead-ended — it re-launches the OS dialog when still possible, otherwise deep-links to system app settings.
