# Timer screen — active workout UI (design spec)

**Issue:** [#43](https://github.com/lespelos/punch-timer/issues/43), Phase 3.4 (sub-issue 4 of 5 in the epic — see `docs/MASTER_PLAN.md` decision log, 2026-07-30).
**Depends on:** #41 (`MusicController`/`MediaKeyMusicController`), #42 (Home/config screen, nav graph, `SettingsRepository` wiring), the existing `WorkoutStateRepository`/`WorkoutService`.

## 1. Scope

**In scope:**
- New `ui/timer/` package: `TimerScreen.kt` (shell + sub-composables), `TimerViewModel.kt`, `TimerUiState.kt`.
- New `ui/theme/Color.kt`: `PhaseWork` (red), `PhaseRest` (green), `PhasePrep` (amber), plus contrasting "on" colors for text/icons; a `Phase → Color` mapping function in `ui/theme/`.
- Nav graph: add `TIMER_ROUTE` and a placeholder `TIMER_COMPLETE_ROUTE` (trivial "Workout complete" composable; real content is #44's scope) to `PunchTimerNavGraph.kt`.
- `HomeScreen.kt`: Start button navigates to `TIMER_ROUTE` after sending the `ACTION_START` intent (unchanged).
- `WorkoutService.kt`: `handleState`'s `WorkoutState.Idle` branch calls `stopForegroundAndSelf()` instead of being a no-op; the `ACTION_STOP` branch in `onStartCommand` drops its now-redundant inline `stopForegroundAndSelf()` call (see §5).
- `MediaKeyMusicController.kt`: `DUCK_HOLD_MS` changes from `private` to `internal` so `TimerViewModel` can reference the same constant instead of duplicating the `1500L` literal (see §3) — a one-line visibility change, no behavior change.
- `TimerViewModelTest.kt`; Compose `@Preview`s for the sub-composables (no instrumented UI tests).

**Explicitly out of scope / deferred:**
- Completion screen *content* (stats, ads, in-app review prompt) — #44.
- Music & sound settings screen — #44.
- Keep-screen-on, haptics, TTS announcements, landscape/tablet layout — Phase 4 / ideas backlog.
- Any change to `MusicController`'s interface or `MediaKeyMusicController`'s internals — the music-status indicator is derived client-side only (§3), nothing is added to the controller's public surface.
- Instrumented Compose UI tests — same deferral as #42 (no CI emulator step, 4GB dev machine not a comfortable emulator host).

## 2. Architecture decisions

- **Controls call `WorkoutStateRepository` directly**, not `WorkoutService` via `Intent`. `TimerViewModel` injects the repository (a `@Singleton`, already directly injected by `WorkoutService` itself) and calls its `suspend fun pause()/resume()/skip()/stop()` from `viewModelScope.launch { }`. `WorkoutService` becomes just one of two callers of the same singleton rather than a required gatekeeper for control actions. Only `ACTION_START` continues to go through an `Intent` (unchanged from #42), since starting requires the service to read `SettingsRepository.workoutConfig` and construct a fresh engine — the UI doesn't have a config to hand it directly at that point in the flow.
- **`WorkoutService` reactively tears itself down on `Idle`**, rather than relying on the `ACTION_STOP` intent branch to call `stopForegroundAndSelf()` inline. This unifies three ways `Idle`/`Finished` can now be reached (an external Stop from the persistent notification, the Timer screen's own Stop-confirm calling `repository.stop()`, or `TimerViewModel` calling `repository.stop()` after observing `Finished`) into one path. See §5 for the exact diff.
- **Music-status indicator is derived client-side**, not sourced from a new observable on `MusicController`. `MediaKeyMusicController` currently exposes no `StateFlow`/`SharedFlow` at all — `pausedByUs` is a private, write-only field. Rather than expanding #41's already-shipped, reviewed interface, `TimerViewModel` recomputes the same `desiredPauseState(phase, settings)` logic (`WORK → pauseDuringWork`, `REST → pauseDuringRest`, `PREP → false`) from `WorkoutStateRepository.state.phase` and `SettingsRepository.musicSettings`. Because this is phase/settings-only, it naturally tracks the controller's real internal state over time, including the existing quirk noted in the 2026-08-01 decision log (pausing the *workout itself* doesn't auto-resume music) — the derived value doesn't need to special-case that, since it isn't a function of `isPaused` either.
- **Phase colors are added to the shared theme** (`ui/theme/Color.kt` + a mapping function), not kept as a private map inside the Timer screen file — reusable if a future screen (e.g. history) ever needs the same association.
- **Sub-composables, not one monolithic screen.** `TimerScreen` is a thin shell composing `CountdownDisplay`, `RoundIndicator`, `MusicStatusChip`, `ControlRow`, and `StopConfirmationDialog`, each taking plain values rather than the whole `TimerUiState`. Home's monolithic style (repeated form fields) doesn't fit the Timer screen's several visually/logically distinct regions as well.
- **Navigation is driven by observed `WorkoutState`, not by `TimerEvent`.** `events` is a `SharedFlow` with no replay — a collector that starts fresh could miss `TimerEvent.Finished`. `state` is a `StateFlow`, so `Finished`/`Idle` are always visible to a newly-attached collector. `TimerViewModel` exposes navigation as a one-shot `SharedFlow<TimerNavEvent>`, collected via `LaunchedEffect` in `TimerScreen`, kept out of the `NavController` entirely (composables take plain `onWorkoutComplete`/`onWorkoutStopped` lambdas, wired in `PunchTimerNavGraph.kt`) — consistent with ViewModels/composables not depending on `Context`/`Intent` (#42's existing convention, extended to `NavController`).

## 3. Data model & flow

```kotlin
data class TimerUiState(
    val isStarting: Boolean = true,
    val phase: Phase = Phase.PREP,
    val round: Int = 1,
    val totalRounds: Int = 1,
    val remainingSeconds: Int = 0,           // ceil(remainingMs / 1000.0)
    val isPaused: Boolean = false,
    val isMusicPausedByUs: Boolean = false,   // derived, see §2
    val isDucking: Boolean = false,           // derived, see below
    val showStopConfirmation: Boolean = false,
)

sealed interface TimerNavEvent {
    data object NavigateToComplete : TimerNavEvent
    data object NavigateToHome : TimerNavEvent
}
```

- **Countdown/phase/round:** from `WorkoutStateRepository.state`'s `Running` branch. `remainingSeconds` uses ceiling rounding (a countdown never displays less time than truly remains — e.g. `remainingMs = 59_800` shows `"1:00"`, not `"0:59"`), formatted via the existing `formatDuration(Int)`.
- **`isMusicPausedByUs`:** `combine(repository.state, settingsRepository.musicSettings)`, re-deriving `desiredPauseState` per §2.
- **`isDucking`:** `TimerViewModel` collects `repository.events`; on `TimerEvent.WarningReached` or `TimerEvent.PhaseChanged`, if `musicSettings.duckingEnabled && musicSettings.cueSoundsEnabled` (same guard as `MediaKeyMusicController.scheduleDuck()`), sets `isDucking = true`, then clears it after `MediaKeyMusicController.DUCK_HOLD_MS` (widened to `internal`, §1) via the ViewModel's own coroutine delay — one source of truth for the hold duration, not a duplicated literal.
- **`isStarting`:** true until the first `WorkoutState.Running` is observed; covers the brief race where `HomeScreen` navigates to `TIMER_ROUTE` right after firing the `ACTION_START` intent, before `WorkoutService.handleStart()` finishes reading settings and calling `repository.start()`. While true, `TimerScreen` shows a centered `CircularProgressIndicator` instead of the main layout.
- **Navigation triggers** (`TimerViewModel` tracks `hasSeenRunning: Boolean`, set true on the first `Running` observed):
  - `state` becomes `Finished` → emit `NavigateToComplete`, then call `repository.stop()` (resets the singleton back to `Idle` so it doesn't linger at `Finished`).
  - `state` becomes `Idle` **and** `hasSeenRunning` is true → emit `NavigateToHome`. Covers both an external stop (notification's Stop action) and the screen's own Stop-confirm calling `repository.stop()` — one code path for both.
  - `state` is `Idle` and `hasSeenRunning` is false → no nav event; `isStarting` stays true (the pre-start race above).
- **Controls:** `onPauseResumeClick` calls `resume()` if `isPaused` else `pause()`. `onSkipClick` calls `skip()` directly, no confirmation. `onStopClick` sets `showStopConfirmation = true`; confirming calls `repository.stop()` (navigation follows via the `Idle` observer above, not called directly from the confirm handler); cancelling clears the flag. `BackHandler` routes to the same `showStopConfirmation = true` path as the Stop button.

## 4. Composables

Root layout: the whole screen's background is tinted with the current phase color (`PhaseWork`/`PhaseRest`/`PhasePrep`), with a contrasting "on" text/icon color throughout — legible at a glance, matching the "big countdown" framing in the issue's scope.

- `CountdownDisplay(remainingSeconds, textColor)` — very large text (`displayLarge`-scale or bigger), `formatDuration(remainingSeconds)`.
- `RoundIndicator(phase, round, totalRounds, textColor)` — e.g. "WORK — Round 3/8", localized phase-name strings via `stringResource` (matching Home's convention).
- `MusicStatusChip(isMusicPausedByUs, isDucking, textColor)` — shown only when there's something to say: "Ducking audio" takes priority over "Music paused" when both are true; hidden entirely otherwise.
- `ControlRow(isPaused, onPauseResumeClick, onSkipClick, onStopClick, textColor)` — Pause/Resume (single toggling button), Skip, Stop.
- `StopConfirmationDialog(onConfirm, onDismiss)` — `AlertDialog`: "End workout?" / "Progress will be lost." / Cancel / End.

Navigation wiring (`PunchTimerNavGraph.kt`):
```kotlin
composable(HOME_ROUTE) { HomeScreen(onStarted = { navController.navigate(TIMER_ROUTE) }) }
composable(TIMER_ROUTE) {
    TimerScreen(
        onWorkoutComplete = { navController.navigate(TIMER_COMPLETE_ROUTE) { popUpTo(HOME_ROUTE) } },
        onWorkoutStopped = { navController.popBackStack(HOME_ROUTE, inclusive = false) },
    )
}
composable(TIMER_COMPLETE_ROUTE) {
    CompletionPlaceholderScreen(onDone = { navController.popBackStack(HOME_ROUTE, inclusive = false) })
}
```
`TimerScreen` collects `viewModel.navEvents` via `LaunchedEffect(Unit)` and invokes the matching lambda.

## 5. `WorkoutService` change

```kotlin
// onStartCommand's ACTION_STOP branch simplifies to:
ACTION_STOP -> serviceScope.launch { repository.stop() }

// handleState's Idle branch becomes reactive teardown (was a no-op):
private fun handleState(state: WorkoutState) {
    wakeLock.setWorkoutActive(state is WorkoutState.Running && !state.isPaused)
    when (state) {
        is WorkoutState.Running -> { /* unchanged */ }
        WorkoutState.Finished -> stopForegroundAndSelf()
        WorkoutState.Idle -> stopForegroundAndSelf()
    }
}
```
`stopForegroundAndSelf()` is already idempotent-safe (`if (isForeground)` guard + unconditional `stopSelf()`), so this single path now covers every way `Idle`/`Finished` can be reached.

## 6. Testing

- `TimerViewModelTest.kt` (JVM, no Robolectric): `UnconfinedTestDispatcher` for `Dispatchers.Main`, with `WorkoutStateRepository`'s `@ApplicationScope CoroutineScope` built on that *same* `TestDispatcher` instance (not a real dispatcher) — per the deadlock class already diagnosed and documented in the master plan's 2026-08-02 decision log entry for `HomeViewModelTest`. Real `WorkoutStateRepository`/`TimerEngine` and a real `SettingsRepository` (DataStore over `TemporaryFolder`), no mocking framework — consistent with the rest of the codebase's test conventions.
- Coverage: countdown ceiling-rounding at second boundaries; music-status derivation across all four `pauseDuringWork`/`pauseDuringRest` combinations per phase; ducking flag set/cleared around the 1500ms hold (using the test dispatcher's virtual time); `Finished` → nav event + `repository.stop()` called; `Idle`-after-`Running` → nav event; `Idle`-before-`Running` → `isStarting` stays true, no nav event; Stop confirm/cancel dialog flag; back-press routes to the same confirmation.
- No instrumented Compose UI tests (same deferral as #42).
- Manual verification, per the issue's own exit criterion: a full real workout on the sideloaded APK, confirming color/countdown/round stay in sync with the engine, and the music-status chip matches actual player behavior.
