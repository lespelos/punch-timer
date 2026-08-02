# Home / workout setup screen — design spec

**Sub-issue:** [#42](https://github.com/lespelos/punch-timer/issues/42) (Phase 3.3 of epic [#3](https://github.com/lespelos/punch-timer/issues/3))
**Date:** 2026-08-02
**Depends on:** [#40](https://github.com/lespelos/punch-timer/issues/40) `SettingsRepository` — merged to `main` (`fb5aa41`)

## Goal

Replace `MainActivity`'s debug harness with the real Home/config screen: rounds, work/rest durations, and prep countdown, backed by `SettingsRepository` (#40) instead of local-only UI state, plus the app's first Compose navigation graph (Home as the sole destination for now).

This is also the first Compose screen, first real `ViewModel`, and first navigation graph in the codebase — several conventions are established here for #43/#44 to follow.

## Package layout

```
ui/
├── home/
│   ├── HomeScreen.kt      — new: Compose screen (4 text fields + Start button)
│   ├── HomeViewModel.kt   — new: @HiltViewModel
│   └── HomeUiState.kt     — new: UI state data class
├── navigation/
│   └── PunchTimerNavGraph.kt — new: NavHost, single "home" route for now
└── theme/
    └── Theme.kt — existing, untouched (work/rest/prep phase colors are #43 scope)

MainActivity.kt         — rewritten: hosts PunchTimerNavGraph, debug harness deleted
service/WorkoutService.kt — handleStart() reads WorkoutConfig from SettingsRepository
                             instead of Intent extras
```

New dependencies in `gradle/libs.versions.toml` / `app/build.gradle.kts`: `androidx.navigation:navigation-compose`, `androidx.hilt:hilt-navigation-compose`, `androidx.lifecycle:lifecycle-viewmodel-compose`. None of these exist in the project yet.

## UI state & ViewModel

```kotlin
// ui/home/HomeUiState.kt
data class HomeUiState(
    val roundsText: String = "",
    val prepText: String = "",
    val workText: String = "",
    val restText: String = "",
    val roundsError: Boolean = false,
    val prepError: Boolean = false,
    val workError: Boolean = false,
    val restError: Boolean = false,
) {
    val canStart: Boolean get() = !roundsError && !prepError && !workError && !restError
}
```

```kotlin
// ui/home/HomeViewModel.kt
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val config = settingsRepository.workoutConfig.first()
            _uiState.update { it.copy(roundsText = config.rounds.toString(), /* ... */) }
        }
    }

    fun onRoundsChanged(text: String) { /* validate, update state, persist if valid */ }
    fun onPrepChanged(text: String) { /* ... */ }
    fun onWorkChanged(text: String) { /* ... */ }
    fun onRestChanged(text: String) { /* ... */ }
}
```

`init` reads `settingsRepository.workoutConfig` exactly **once** (`.first()`) to seed the fields, rather than collecting it continuously. Each `onXChanged` write-through triggers a new emission on that same flow; continuously collecting it back into `uiState` would echo the just-typed value back at the text field mid-edit. Nothing else writes to `SettingsRepository`'s `workoutConfig` while this screen is open (no other screen exists yet), so a one-shot read is sufficient — this assumption is safe to revisit once #44 exists.

Durations are entered and displayed as **raw seconds** (matching the existing debug harness), not `mm:ss`.

## Validation

Each `onXChanged(text)` parses `text` as `Int` and validates against `WorkoutConfig`'s own invariants — no additional UI-only bounds are invented:

| Field | Valid when |
|---|---|
| rounds | parses as `Int` and `>= 1` |
| prep (s) | parses as `Int` and `>= 0` |
| work (s) | parses as `Int` and `> 0` |
| rest (s) | parses as `Int` and `>= 0` |

- **Valid:** `_uiState` updates with the new text and `error = false`; `settingsRepository.updateX(value)` is launched in `viewModelScope` (write-through persistence — an edit survives the app being backgrounded or killed without pressing Start, not just an explicit save action).
- **Invalid** (unparseable or out of range, including a transiently empty field mid-edit): `_uiState` updates with the typed text and `error = true`. `SettingsRepository` is **not** written — the last valid value stays persisted in DataStore. `canStart` becomes `false`, disabling the Start button, and the field shows an error state (`OutlinedTextField(isError = ...)` with `supportingText`).

## Screen & Start action

`HomeScreen(viewModel: HomeViewModel = hiltViewModel())` renders four `OutlinedTextField`s (`KeyboardType.Number`) bound to `uiState`'s text/error pairs, and a Start `Button` with `enabled = uiState.canStart`.

The ViewModel has no `Context`/`Intent` dependency. `HomeScreen`'s Start `onClick` builds the intent directly using `LocalContext.current`:

```kotlin
val intent = Intent(context, WorkoutService::class.java).apply { action = WorkoutService.ACTION_START }
ContextCompat.startForegroundService(context, intent)
```

No extras are attached — see below.

## WorkoutService change

Today `handleStart()` rebuilds a `WorkoutConfig` from raw `Int`-seconds Intent extras (`EXTRA_ROUNDS`/`EXTRA_PREP_SECONDS`/`EXTRA_WORK_SECONDS`/`EXTRA_REST_SECONDS`), which never carried `warningOffsetMs` — it silently always fell back to `WorkoutConfig`'s 10s default regardless of what was persisted.

Since the ViewModel now writes every field through to `SettingsRepository` before Start is even pressed, `WorkoutService` no longer needs the config to travel through the Intent at all:

```kotlin
private fun handleStart() {
    serviceScope.launch {
        val config = settingsRepository.workoutConfig.first()
        repository.start(config)
    }
}
```

The four `EXTRA_*` constants and their parsing are deleted from `WorkoutService`'s companion object. `SettingsRepository` is added as an `@Inject` field (the service is already `@AndroidEntryPoint`). This also fixes the `warningOffsetMs` gap as a side effect, even though no UI edits that field yet (deferred to whichever issue exposes it — not currently scoped to any of #42/#43/#44 per the master plan's screen inventory).

## Navigation graph

```kotlin
// ui/navigation/PunchTimerNavGraph.kt
@Composable
fun PunchTimerNavGraph(navController: NavHostController = rememberNavController()) {
    NavHost(navController, startDestination = "home") {
        composable("home") { HomeScreen() }
    }
}
```

Single destination for this issue, per your call — no placeholder Timer route. `MainActivity` becomes:

```kotlin
setContent { PunchTimerTheme { Surface(Modifier.fillMaxSize()) { PunchTimerNavGraph() } } }
```

The debug harness (`DebugWorkoutScreen`, the direct `WorkoutStateRepository` injection into `MainActivity`, pause/resume/stop debug controls, and the now-unused `debug_*` string resources) is deleted, not preserved as a fallback — #43 (Timer screen) is what replaces that visibility, not this issue.

## Out of scope (deferred)

- Timer, Music & sound settings, and Complete destinations/screens — #43, #44.
- `mm:ss` duration entry, stepper controls — raw-seconds text fields only, per your call.
- Instrumented Compose UI tests (`androidTest` + `createComposeRule`) — no CI emulator step exists and this dev machine (corrected to 4GB RAM, was misdocumented as 2GB — fixed in `CLAUDE.md` this session) still isn't a comfortable emulator host alongside Gradle/Kotlin daemons. Deferred to a future issue rather than bundled here; added to the master plan's ideas backlog when this PR lands.
- Exposing `warningOffsetMs` in any settings UI.
- `PunchTimerTheme` phase-color work (work=red/rest=green/prep=amber) — #43 scope, not touched here.

## Testing

`HomeViewModelTest`, JVM unit test (`src/test`), same pattern as `SettingsRepositoryTest`: a real `SettingsRepository` backed by `PreferenceDataStoreFactory` pointed at `TemporaryFolder`-owned files — no Robolectric, no mocking framework.

- **Initial load:** seeding a `SettingsRepository` with a known config and constructing `HomeViewModel` against it yields `uiState` text fields matching that config.
- **Valid edit:** `onRoundsChanged("5")` updates `uiState.roundsText` to `"5"`, clears the error, and the change is observable back through `settingsRepository.workoutConfig` (write-through).
- **Invalid edit — each field:** non-numeric text, `rounds = "0"`, `work = "0"` set the matching `*Error = true` and leave `settingsRepository.workoutConfig` unchanged from its last valid value.
- **canStart:** `true` only when all four fields are simultaneously valid; any single invalid field flips it `false`.

## Decision log entry (to be added to `docs/MASTER_PLAN.md` in the same PR)

> Home/config screen design (#42, `docs/superpowers/specs/2026-08-02-home-config-screen-design.md`): first Compose screen/ViewModel/nav graph in the codebase — adds `navigation-compose`, `hilt-navigation-compose`, `lifecycle-viewmodel-compose`. Nav graph has a single Home destination for this issue only (no placeholder Timer route); debug harness deleted outright rather than kept as a stopgap. `WorkoutService.handleStart()` switched from raw Intent-extra config passing to reading `SettingsRepository.workoutConfig` directly, since the ViewModel now write-throughs every field edit — incidentally fixes `warningOffsetMs` silently never reaching the service. Instrumented Compose UI tests deferred (no CI emulator step, dev machine RAM corrected 2GB→4GB but still not a comfortable emulator host); ViewModel gets JVM unit tests only, mirroring `SettingsRepositoryTest`'s real-DataStore-in-`TemporaryFolder` pattern. Durations entered as raw seconds, not `mm:ss`.
