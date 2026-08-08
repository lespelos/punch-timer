# App-wide settings — design spec

**Sub-issue:** [#54](https://github.com/lespelos/punch-timer/issues/54) (Phase 4.1 of epic [#4](https://github.com/lespelos/punch-timer/issues/4))
**Date:** 2026-08-06
**Depends on:** [#40](https://github.com/lespelos/punch-timer/issues/40) `SettingsRepository` — merged to `main`. [#44](https://github.com/lespelos/punch-timer/issues/44) Music & sound settings screen — merged to `main` (this issue reuses its write-through screen/ViewModel pattern and extends the nav graph it introduced).

## Goal

Foundational Phase 4 sub-issue: persist app-wide preferences (theme, language, haptics, keep-screen-on) so #57 (in-workout experience) and #55 (onboarding) have settings to read. Theme and language must actually apply, not just persist; haptics and keep-screen-on only need to persist here — applying them during a workout is #57's scope.

## Package layout

```
core/
└── data/
    ├── AppSettings.kt          — new: AppTheme enum + AppSettings data class
    └── SettingsRepository.kt   — extend: appSettings flow + 3 update functions

di/
├── SettingsDataStoreModule.kt  — extend: @AppSettingsStore provider
└── AppSettingsStore.kt         — new: qualifier annotation

ui/
├── settings/
│   ├── SettingsHubScreen.kt        — new: 2-entry list ("Music & sound", "App settings")
│   ├── MusicSettingsScreen.kt      — untouched (route renamed only, in nav graph)
│   ├── AppSettingsScreen.kt        — new: theme/language/haptics/screen-on
│   ├── AppSettingsViewModel.kt     — new: @HiltViewModel (theme/haptics/screen-on only)
│   └── AppSettingsUiState.kt       — new
├── home/
│   └── HomeScreen.kt    — gear IconButton now navigates to the settings hub, not Music & sound directly
├── theme/
│   └── Theme.kt         — rewritten: real light/dark ColorScheme, reactive to AppSettings.theme
└── navigation/
    └── PunchTimerNavGraph.kt  — rename SETTINGS_ROUTE → MUSIC_SETTINGS_ROUTE, add SETTINGS_HUB_ROUTE, APP_SETTINGS_ROUTE
```

One new dependency: `androidx.appcompat:appcompat` (latest stable 1.7.x), for `AppCompatDelegate.setApplicationLocales()`/`getApplicationLocales()` — the per-app language API. Everything else (`material-icons-core`, `navigation-compose`, `hilt-navigation-compose`) is already in the project from #42/#44.

## Data layer

```kotlin
// core/data/AppSettings.kt
enum class AppTheme { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val theme: AppTheme = AppTheme.SYSTEM,
    val hapticsEnabled: Boolean = true,
    val keepScreenOnEnabled: Boolean = true,
)
```

A fourth DataStore file, `app_settings.preferences_pb` (new `@AppSettingsStore` qualifier, same `PreferenceDataStoreFactory` + `ReplaceFileCorruptionHandler` pattern as the existing two stores) — schema isolation between settings groups, consistent with #40's original two-file split. `SettingsRepository` gains:

```kotlin
val appSettings: Flow<AppSettings> = appSettingsStore.data.map { prefs -> /* theme via stringPreferencesKey(enum name), 2 booleans */ }

suspend fun updateTheme(theme: AppTheme) = updatePreference(appSettingsStore, themeKey, theme.name)
suspend fun updateHapticsEnabled(enabled: Boolean) = updatePreference(appSettingsStore, hapticsEnabledKey, enabled)
suspend fun updateKeepScreenOnEnabled(enabled: Boolean) = updatePreference(appSettingsStore, keepScreenOnEnabledKey, enabled)
```

`theme` is stored as a `stringPreferencesKey` holding the enum's `name`; an unrecognized/missing value maps to `AppTheme.SYSTEM` (mirrors how every other field in this repository already falls back to a default on missing key, via `AppTheme.entries.find { it.name == raw } ?: AppTheme.SYSTEM` rather than throwing).

**Language is deliberately not stored here.** `AppCompatDelegate.setApplicationLocales()` already persists the per-app language choice on its own — via the platform `LocaleManager` on API 33+, via its own compat storage on API 26–32 — so a parallel `languageTag` field in this DataStore would be a second source of truth that could drift from the first. The settings screen reads/writes the language choice through `AppCompatDelegate` directly; "persists across restart" for language is `AppCompatDelegate`'s existing guarantee, not something this issue re-implements.

## Language: read, write, apply

```kotlin
// called from AppSettingsScreen's onLanguageSelected, not the ViewModel — needs an Activity for recreate()
fun applyLanguage(activity: Activity, languageTag: String?) {
    val locales = if (languageTag == null) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(languageTag)
    AppCompatDelegate.setApplicationLocales(locales)
    activity.recreate()
}
```

`languageTag == null` means "System default" (an empty `LocaleListCompat` tells `AppCompatDelegate` to defer to the system locale — its documented way to clear an override). The screen calls `AppCompatDelegate.getApplicationLocales()` on composition to know which option is currently selected — no ViewModel state needed for this field.

`activity.recreate()` is called unconditionally on every language change, on all supported API levels (26+), rather than branching on `Build.VERSION.SDK_INT` to guess whether the OS will auto-recreate for us. This is simpler than the SDK-version fallback the issue text originally anticipated, and it trivially satisfies "applies without a fresh install" — `recreate()` is an in-process Activity restart, not a reinstall, and `MainActivity` is the app's only activity so this fully re-renders the UI in the new language.

This is Android-framework glue with no fake seam, so it's exercised via manual device verification rather than a JVM unit test (same precedent as #16's media-key dispatch checks).

## Theme: reactive application

```kotlin
// ui/theme/Theme.kt
@Composable
fun PunchTimerTheme(theme: AppTheme, content: @Composable () -> Unit) {
    val useDarkTheme = when (theme) {
        AppTheme.SYSTEM -> isSystemInDarkTheme()
        AppTheme.LIGHT -> false
        AppTheme.DARK -> true
    }
    val colorScheme = if (useDarkTheme) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = colorScheme, content = content)
}
```

Material 3 baseline schemes (no seed/brand color exists yet — plain `lightColorScheme()`/`darkColorScheme()` defaults). `MainActivity` gets `SettingsRepository` via Hilt field injection (`@Inject lateinit var settingsRepository: SettingsRepository`, the same mechanism `@AndroidEntryPoint` already provides), then inside `setContent` does `val appSettings by settingsRepository.appSettings.collectAsState(initial = AppSettings())` and passes `appSettings.theme` into `PunchTimerTheme` — no ViewModel needed purely for this, since `PunchTimerTheme` wraps the whole app rather than being one screen's concern. Because this is a normal Compose recomposition driven by a `Flow`, a theme change applies live — no restart needed at all, stronger than the issue's "without a fresh install" bar.

`themes.xml`'s `Theme.PunchTimer` base style stays `android:Theme.Material.Light.NoActionBar` — it only governs the pre-Compose window background/splash flash, not the actual UI theme, which is fully owned by `PunchTimerTheme` already. Not touched by this issue.

## Screens & navigation

```kotlin
// ui/navigation/PunchTimerNavGraph.kt
const val SETTINGS_HUB_ROUTE = "settings_hub"
const val MUSIC_SETTINGS_ROUTE = "settings/music"   // renamed from "settings"
const val APP_SETTINGS_ROUTE = "settings/app"

composable(HOME_ROUTE) {
    HomeScreen(
        onStarted = { navController.navigate(TIMER_ROUTE) },
        onSettingsClick = { navController.navigate(SETTINGS_HUB_ROUTE) },
    )
}
composable(SETTINGS_HUB_ROUTE) {
    SettingsHubScreen(
        onBack = { navController.popBackStack() },
        onMusicSettingsClick = { navController.navigate(MUSIC_SETTINGS_ROUTE) },
        onAppSettingsClick = { navController.navigate(APP_SETTINGS_ROUTE) },
    )
}
composable(MUSIC_SETTINGS_ROUTE) { MusicSettingsScreen(onBack = { navController.popBackStack() }) }
composable(APP_SETTINGS_ROUTE) { AppSettingsScreen(onBack = { navController.popBackStack() }) }
```

**`SettingsHubScreen`** — `Scaffold` + `TopAppBar` (title "Settings", back arrow) + a `Column` of two clickable rows ("Music & sound", "App settings"), each just `Text` + `onClick` navigation. No ViewModel — purely static navigation, nothing to load.

**`AppSettingsScreen`** — same `Scaffold`/`TopAppBar`/back-arrow shell as `MusicSettingsScreen`. Four controls:
- **Theme:** a 3-option `SingleChoiceSegmentedButtonRow` (System / Light / Dark), bound to `AppSettingsUiState.theme`, written through `AppSettingsViewModel.onThemeChanged`.
- **Language:** a 2-option row (System default / English), reading `AppCompatDelegate.getApplicationLocales()` directly (not from `uiState`) and calling `applyLanguage()` above via `LocalContext.current as Activity`.
- **Haptics enabled:** `Switch` row, identical shape to `MusicSettingsScreen`'s `SettingsSwitchRow`.
- **Keep screen on during workout:** `Switch` row, same shape.

```kotlin
// ui/settings/AppSettingsUiState.kt
data class AppSettingsUiState(
    val theme: AppTheme = AppTheme.SYSTEM,
    val hapticsEnabled: Boolean = true,
    val keepScreenOnEnabled: Boolean = true,
)
```

`AppSettingsViewModel` follows the exact one-shot-read-then-write-through shape as `MusicSettingsViewModel` (`.first()` read in `init`, each `onXChanged` updates `uiState` and launches a persist call) — it owns only the three DataStore-backed fields, not language.

`HomeScreen`'s existing gear `IconButton` changes its `onSettingsClick` target from `MUSIC_SETTINGS_ROUTE` to `SETTINGS_HUB_ROUTE`; no other change to `HomeScreen`.

## Testing

- **`SettingsRepositoryTest`** (existing file, extended): default `AppSettings` on first read; each of the 3 update functions round-trips through a real DataStore in a `TemporaryFolder`, mirroring the existing `workoutConfig`/`musicSettings` test blocks. Includes the unrecognized-`theme`-string-falls-back-to-`SYSTEM` case.
- **`AppSettingsViewModelTest`** (new, same shape as `MusicSettingsViewModelTest`): initial load reflects seeded `AppSettings`; each of the three controls (theme selection, haptics toggle, screen-on toggle) write-throughs and is observable back via `settingsRepository.appSettings`. Language is excluded — no fake seam around `AppCompatDelegate`, verified manually on-device instead (documented in the PR description, same precedent as #16).
- No instrumented Compose UI tests — standing deferral (no CI emulator step, 4GB dev machine), same as every prior UI issue.

## Error handling

No new error classes. Theme and the two booleans have no invalid state (fixed enum / plain switches). The one-shot `.first()` read in `AppSettingsViewModel.init` has no special-cased failure path, consistent with `MusicSettingsViewModel`/`HomeViewModel` — a DataStore read failure is unhandled here, not a scenario either screen recovers from. Language has no error state either: `AppCompatDelegate.setApplicationLocales()` doesn't throw for a well-formed BCP-47 tag, and the two offered options are both hardcoded, not user-typed.

## Out of scope (deferred)

- Actually applying haptics feedback or keeping the screen on during a workout — #57 reads these two booleans; this issue only persists them.
- Onboarding / notification-permission flow — #55.
- Any real second language's translated `values-<lang>/strings.xml` — only the picker mechanism ships now (per decision below); adding a real language later is just a new resource file plus one more option in the language row.
- Material You dynamic color — Material 3 baseline schemes only for now; dynamic color stays an ideas-backlog item.
- TTS announcements (listed under the Phase 4 roadmap line, not this sub-issue's scope in the issue body) — not part of #54.

## Decision log entry (to be added to `docs/MASTER_PLAN.md` in the same PR)

> App-wide settings design (#54, `docs/superpowers/specs/2026-08-06-app-wide-settings-design.md`): a fourth DataStore file (`app_settings.preferences_pb`) holds `AppTheme` (enum, System/Light/Dark) + `hapticsEnabled` + `keepScreenOnEnabled`, following #40's one-update-function-per-field pattern. Language is deliberately excluded from this DataStore — `AppCompatDelegate.setApplicationLocales()`/`getApplicationLocales()` (new `androidx.appcompat` dependency) already persists the per-app language choice itself, so this issue reads/writes through it directly rather than duplicating that state. Theme applies live via Compose recomposition (`PunchTimerTheme` now takes a real `AppTheme` and picks a Material 3 baseline `lightColorScheme()`/`darkColorScheme()`); language applies via an unconditional `activity.recreate()` after `setApplicationLocales()`, on all supported API levels rather than branching on SDK version — simpler than the SDK-version fallback the issue text originally anticipated, and it satisfies "applies without a fresh install" directly. Only "System default" and "English" are offered for now (no translated string resources exist yet); a new `SettingsHubScreen` (Home's gear icon now opens this instead of Music & sound directly) lists "Music & sound" and "App settings" as two entries, keeping Home's icon uncluttered and scaling for future settings groups.
