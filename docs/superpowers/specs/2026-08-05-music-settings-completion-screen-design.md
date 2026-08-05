# Music & sound settings + completion screen — design spec

**Sub-issue:** [#44](https://github.com/lespelos/punch-timer/issues/44) (Phase 3.5 of epic [#3](https://github.com/lespelos/punch-timer/issues/3))
**Date:** 2026-08-05
**Depends on:** [#40](https://github.com/lespelos/punch-timer/issues/40) `SettingsRepository` — merged to `main`. [#41](https://github.com/lespelos/punch-timer/issues/41) `MusicController` — merged to `main`. [#43](https://github.com/lespelos/punch-timer/issues/43) Timer screen — merged to `main` (also already added a placeholder `TimerCompleteScreen` with just a title and Done button, which this issue extends).

## Goal

The two remaining screens closing out epic #3's UI scope: a Music & sound settings screen (four toggles + a warning-offset field, all persisted via `SettingsRepository`), and a real session summary on the existing completion screen. Also wires up final navigation between Home ↔ Settings and fixes a cue-sound gap this issue's new toggle would otherwise make user-visible.

## Existing-code fix in scope: `cueSoundsEnabled` doesn't gate cue playback

`MusicSettings.cueSoundsEnabled` already exists (from #40) but today only gates *ducking* (ANDed with `duckingEnabled` in `MediaKeyMusicController.kt:133` and `TimerViewModel.kt:106`). `CueSoundPlayer.play()` (`core/audio/CueSoundPlayer.kt:50-53`) plays the bip/gong `SoundPool` cues unconditionally on every `WarningReached`/`PhaseChanged` event, never reading `cueSoundsEnabled` at all. Since this issue adds a real, user-facing "cue sounds" toggle, that gap becomes misleading (toggling it off wouldn't actually silence the cues) — fixed as part of this issue rather than deferred, since the new UI is what surfaces the gap.

## Package layout

```
ui/
├── settings/
│   ├── MusicSettingsScreen.kt      — new: 4 switches + 1 numeric field + back nav
│   ├── MusicSettingsViewModel.kt   — new: @HiltViewModel
│   └── MusicSettingsUiState.kt     — new: UI state data class
├── home/
│   ├── HomeScreen.kt    — add TopAppBar with a gear IconButton → navigates to "settings"
│   └── HomeViewModel.kt — untouched
├── timer/
│   ├── TimerCompleteScreen.kt      — rewritten: adds rounds + total time summary
│   ├── TimerCompleteViewModel.kt   — new: @HiltViewModel, one-shot config read
│   └── TimerCompleteUiState.kt     — new
└── navigation/
    └── PunchTimerNavGraph.kt       — add SETTINGS_ROUTE

core/audio/CueSoundPlayer.kt        — fix: gate play() on musicSettings.cueSoundsEnabled
```

`navigation-compose`, `hilt-navigation-compose`, `lifecycle-viewmodel-compose`, and the Material3 `Switch`/`OutlinedTextField`/`TopAppBar` composables needed here are already in the project from #42/#43. One new dependency is needed: `androidx.compose.material:material-icons-core` (version managed by the existing `composeBom`) — `material3` does not transitively include it, and this issue is the first to use `Icons.Default.*` (gear icon, back arrow).

## Music settings screen — state & ViewModel

```kotlin
// ui/settings/MusicSettingsUiState.kt
data class MusicSettingsUiState(
    val pauseDuringRest: Boolean = true,
    val pauseDuringWork: Boolean = false,
    val duckingEnabled: Boolean = true,
    val cueSoundsEnabled: Boolean = true,
    val warningOffsetText: String = "",
    val warningOffsetError: Boolean = false,
)
```

```kotlin
// ui/settings/MusicSettingsViewModel.kt
@HiltViewModel
class MusicSettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(MusicSettingsUiState())
    val uiState: StateFlow<MusicSettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val music = settingsRepository.musicSettings.first()
            val config = settingsRepository.workoutConfig.first()
            _uiState.update {
                it.copy(
                    pauseDuringRest = music.pauseDuringRest,
                    pauseDuringWork = music.pauseDuringWork,
                    duckingEnabled = music.duckingEnabled,
                    cueSoundsEnabled = music.cueSoundsEnabled,
                    warningOffsetText = (config.warningOffsetMs / MS_PER_SECOND).toString(),
                )
            }
        }
    }

    fun onPauseDuringRestChanged(enabled: Boolean) { /* update state, launch persist */ }
    fun onPauseDuringWorkChanged(enabled: Boolean) { /* ... */ }
    fun onDuckingChanged(enabled: Boolean) { /* ... */ }
    fun onCueSoundsChanged(enabled: Boolean) { /* ... */ }
    fun onWarningOffsetChanged(text: String) { /* validate, update state, persist if valid */ }
}
```

Same one-shot-read-then-write-through pattern as `HomeViewModel` (#42's established rationale: nothing else writes these settings while this screen is open, so a continuous collector would echo typed values back mid-edit — the same assumption #42 made, still safe here since Home doesn't write music settings either). The four booleans are plain `Switch` toggles bound directly to `uiState` — no validation possible, they persist straight through on every flip.

**Warning offset** is entered/displayed as raw seconds (`warningOffsetMs / 1000`), the same convention as Home's durations. Validated exactly like Home's fields: parses as `Int` and `>= 0`, matching `WorkoutConfig`'s own invariant — no extra UI-invented bound. An offset larger than the work duration just means `TimerEngine` fires the warning event immediately on phase entry (`TimerEngine.kt:151`, already handled gracefully — not a new failure mode to guard against). Invalid input keeps the field's typed text with `warningOffsetError = true` and leaves the last-good value persisted in DataStore; unlike Home there's no Start button to gate on validity, since this screen has no submit action.

Toggles and the warning-offset field are all independent (no coupling in the UI, e.g. ducking stays editable even with cue sounds off) — matches how `SettingsRepository` already models these as four independent booleans with no normalization (#40 decision log, 2026-07-31).

(`MS_PER_SECOND` above is a local `private const val`, same pattern as `TimerViewModel.kt`'s own — not a shared constant.)

## Screen composition & nav wiring

`MusicSettingsScreen` mirrors `HomeScreen`'s structure: a `Column` of `Switch` rows (`Row { Text(label); Switch(...) }`) for the four booleans, one `OutlinedTextField` (number keyboard) for the warning offset, and a `TopAppBar` with a back-icon `IconButton` to return to Home. Plain terse labels only (`"Pause during rest"`, `"Warning offset (s)"`, etc.), no supporting/explanatory copy beyond the error state, consistent with Home's terse labeling.

```kotlin
// ui/navigation/PunchTimerNavGraph.kt
const val SETTINGS_ROUTE = "settings"

composable(HOME_ROUTE) {
    HomeScreen(
        onStarted = { navController.navigate(TIMER_ROUTE) },
        onSettingsClick = { navController.navigate(SETTINGS_ROUTE) },
    )
}
composable(SETTINGS_ROUTE) {
    MusicSettingsScreen(onBack = { navController.popBackStack() })
}
```

`HomeScreen` gains a minimal `TopAppBar` (it has none today) with a gear `IconButton` on the trailing side — the first back-navigable screen in the app, since Timer and Complete use explicit action buttons instead of a back icon.

## Completion screen — session summary

```kotlin
// ui/timer/TimerCompleteUiState.kt
data class TimerCompleteUiState(val rounds: Int = 0, val totalDurationSeconds: Int = 0)

// ui/timer/TimerCompleteViewModel.kt
@HiltViewModel
class TimerCompleteViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(TimerCompleteUiState())
    val uiState: StateFlow<TimerCompleteUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val config = settingsRepository.workoutConfig.first()
            val totalMs =
                config.prepDurationMs +
                    config.rounds * config.workDurationMs +
                    (config.rounds - 1).coerceAtLeast(0) * config.restDurationMs
            _uiState.update {
                it.copy(rounds = config.rounds, totalDurationSeconds = (totalMs / MS_PER_SECOND).toInt())
            }
        }
    }
}
```

The summary is derived from `SettingsRepository.workoutConfig` (the just-used config — nothing else writes it between Start and this screen), not from actual runtime state: `WorkoutState.Finished` is a bare `data object` with no fields, and capturing the last-seen `Running` state in `TimerViewModel` and threading it through the nav event/graph to a separate screen's separate ViewModel would add a data-passing path that doesn't exist anywhere else in the app, for a "basic" summary screen. Config-derived numbers are a fair stand-in: `skip()` changes phase *timing*, not the round count, and there is no partial-completion path into `Finished` (workout is either running or explicitly stopped back to `Idle`, per `TimerViewModel.handleState`). Trailing rest is excluded from the total, matching `TimerEngine`'s own behavior (no trailing Rest after the final round — 2026-07-18 decision log).

`TimerCompleteScreen` renders `"{rounds} rounds"` and the total duration via the existing `formatDuration()` helper (already used by `TimerScreen`), alongside the existing title and Done button, unchanged.

## `CueSoundPlayer` fix

```kotlin
@Singleton
class CueSoundPlayer
    @Inject
    constructor(
        private val soundPool: SoundPoolAdapter,
        repository: WorkoutStateRepository,
        settingsRepository: SettingsRepository,
        @ApplicationScope scope: CoroutineScope,
    ) {
        private val musicSettings =
            settingsRepository.musicSettings.stateIn(scope, SharingStarted.Eagerly, MusicSettings())
        // ... existing load/collect logic unchanged ...

        private suspend fun play(cue: Cue) {
            if (!musicSettings.value.cueSoundsEnabled) return
            readyDeferred.await()
            soundIds[cue]?.let { soundPool.play(it) }
        }
    }
```

Mirrors the `stateIn(..., SharingStarted.Eagerly, ...)` pattern already used for the same repository/settings pairing in `MediaKeyMusicController.kt:37`.

## Testing

- **`MusicSettingsViewModelTest`** (JVM, real `SettingsRepository` over a `TemporaryFolder`-backed DataStore — same pattern as `HomeViewModelTest`): initial load reflects seeded settings; each toggle flip write-throughs and is observable back via `settingsRepository.musicSettings`; a valid warning-offset edit write-throughs to `workoutConfig`; invalid edits (non-numeric text, negative value) set `warningOffsetError = true` and leave the persisted value unchanged.
- **`TimerCompleteViewModelTest`**: seeding a config yields the expected `rounds`/`totalDurationSeconds`, including the 1-round edge case (no rest counted at all, since `(rounds - 1).coerceAtLeast(0)` is `0`).
- **`CueSoundPlayerTest`** (existing file, extended): with `cueSoundsEnabled = false`, a `WarningReached`/`PhaseChanged` event does not call `soundPool.play()`; existing "plays on event" cases keep passing with the default `cueSoundsEnabled = true`.
- No instrumented Compose UI tests (`androidTest`/`createComposeRule`) — same standing deferral as #42/#43: no CI emulator step, and this dev machine's 4GB RAM isn't a comfortable emulator host alongside Gradle/Kotlin daemons.

## Error handling

No new error classes. Text-field validation follows Home's exact pattern (parse-and-range-check, an `error` flag on the UI state, last-good value stays persisted on invalid input). Switches have no invalid state. The one-shot `.first()` reads in `MusicSettingsViewModel`/`TimerCompleteViewModel` have no special-cased failure path, consistent with `HomeViewModel` (which has none either) — a DataStore read failure is an unhandled/fatal condition here, not a scenario either screen is expected to recover from.

## Out of scope (deferred)

- Any UI beyond the four `MusicSettings` booleans and `warningOffsetMs` — no theme/language/haptics settings (Phase 4 scope, per the master plan's screen inventory).
- Real per-session actuals (elapsed time accounting for pauses/skips, phases actually completed) on the completion screen — deferred to Phase 5+ (history/stats), consistent with the master plan's screen inventory (`Workout complete / summary` row: "Session stats" is listed under Phase 7–8, not Phase 3's "basic" scope).
- AdMob interstitial / In-App Review trigger on the completion screen — Phase 7/8 scope (master plan §8).
- Instrumented Compose UI tests — standing deferral, see Testing above.

## Decision log entry (to be added to `docs/MASTER_PLAN.md` in the same PR)

> Music & sound settings + completion screen design (#44, `docs/superpowers/specs/2026-08-05-music-settings-completion-screen-design.md`): settings screen is four independent `Switch` toggles + one raw-seconds warning-offset field, following #42/#43's established write-through ViewModel pattern; reached via a new gear `IconButton`/`TopAppBar` on Home (the app's first back-navigable screen). Completion screen's "session summary" is derived from `SettingsRepository.workoutConfig` (rounds + computed total duration, no trailing rest) rather than actual runtime state, since `WorkoutState.Finished` carries no data and threading real state to a separate screen's ViewModel isn't justified for a "basic" summary — real per-session actuals deferred to Phase 5+ history/stats. Also fixes a pre-existing gap surfaced by the new cue-sounds toggle: `CueSoundPlayer.play()` previously ignored `MusicSettings.cueSoundsEnabled` entirely (only ducking read it), so cue sounds always played regardless of the setting; now gated the same way `MediaKeyMusicController` already gates ducking.
