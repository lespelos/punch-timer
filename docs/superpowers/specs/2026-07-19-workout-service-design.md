# WorkoutService — design spec

**Sub-issue:** [#15](https://github.com/lespelos/punch-timer/issues/15) (Phase 2.3 of epic [#2](https://github.com/lespelos/punch-timer/issues/2))
**Date:** 2026-07-19

## Goal

Host `TimerEngine` (via `WorkoutStateRepository`, #14) in a real Android foreground service with a live, controllable notification. Replace the placeholder `MainActivity` with a minimal debug screen so a workout can actually be started before Phase 3 builds the real Home/config UI.

## Scope boundary vs. Phase 4

Issue #15's original text mentioned "state reconstruction after process death," which overlaps with Phase 4's explicit "process-death restore" deliverable in the roadmap. Resolved: **#15 does not persist or restore workout state across process death.** It gets `START_STICKY` (so Android restarts the killed service) and survives configuration changes (rotation) via the existing singleton `WorkoutStateRepository`, but if the OS kills the whole process mid-workout, the restarted service comes up idle — the workout is lost. Full state persistence and resume is Phase 4 scope. #15's exit criteria (revised) reflect this; see the Master Plan decision log entry accompanying this spec.

Also out of scope for #15 (per roadmap phase boundaries, unaffected by this spec): `MusicController` wiring / ducking (Phase 3), `POST_NOTIFICATIONS` runtime permission flow (Phase 4), audio-focus-loss handling (Phase 4).

## In scope: TimerEngine concurrency fix (carried in from the risk register)

The risk register (added during #14) flags a real, not-yet-exercised race: `TimerEngine`'s tick loop mutates unsynchronized fields (`phaseAnchorMs`, `phaseIndex`, `tickJob`, `_state`) from `WorkoutStateRepository`'s `@ApplicationScope` (multi-threaded `Dispatchers.Default`), while `pause()`/`resume()`/`skip()`/`stop()` are plain synchronous methods a caller can invoke from any thread. #15 is the first sub-issue to introduce a real concurrent caller (`WorkoutService` reacting to Intents while the tick loop runs independently), so it must land the fix.

**Fix:** a `kotlinx.coroutines.Mutex` inside `TimerEngine`, held by both the tick loop's per-iteration mutation and by `pause()`/`resume()`/`skip()`/`stop()` (which become `suspend` functions). A hardcoded `Dispatchers.Default.limitedParallelism(1)` was considered and rejected: it would force engine mutation onto a real background dispatcher even inside `runTest`, breaking `TimerEngineTest`/`WorkoutStateRepositoryTest`'s virtual-time determinism (`advanceTimeBy`/`runCurrent` only control the dispatcher carried by the injected `scope`). `Mutex.withLock` is dispatcher-agnostic — it serializes correctly whether `scope` is real (`Dispatchers.Default` in prod) or virtual (`runTest`'s `TestScope` in unit tests) — so the existing test pattern needs no structural change, only `suspend` at the call sites.

```kotlin
class TimerEngine(... scope: CoroutineScope, ...) {
    private val mutex = Mutex()

    suspend fun pause() = mutex.withLock { /* existing body */ }
    suspend fun resume() = mutex.withLock { /* existing body */ }
    suspend fun skip() = mutex.withLock { /* existing body */ }
    suspend fun stop() = mutex.withLock { /* existing body */ }

    private fun startTicking() {
        tickJob = scope.launch {
            while (true) {
                mutex.withLock { /* existing tick mutation */ }
                delay(tickIntervalMs)
            }
        }
    }
}
```

`WorkoutStateRepository`'s `pause()`/`resume()`/`skip()`/`stop()` mirror the same `suspend` signatures (they already run inside `@ApplicationScope`, so callers — `WorkoutService`'s Intent handling, already coroutine-based — just add `suspend`/launch a coroutine). `start()` stays non-suspend (`TimerEngine.start()` only runs before any tick job exists, nothing to race yet). Existing `TimerEngineTest`/`WorkoutStateRepositoryTest` call sites for `pause`/`resume`/`skip`/`stop` gain `suspend` context (trivial inside their existing `runTest` blocks) but assert unchanged behavior — this is a correctness fix, not a behavior change.

## Control flow

`WorkoutService` is the sole entry point that calls `WorkoutStateRepository.start/pause/resume/stop`. Nothing else does — not the debug UI, not the notification. This matches the master plan's "service owns `TimerEngine`" architecture rule.

```
MainActivity (debug UI)          WorkoutService                    WorkoutStateRepository
   [Start] ──Intent(ACTION_START, config)──▶ onStartCommand
                                    │ repository.start(config)
                                    │ startForeground(notification)
   [Pause] ──Intent(ACTION_PAUSE)───────────▶ repository.pause()
   [Stop]  ──Intent(ACTION_STOP)────────────▶ repository.stop() → stopForeground+stopSelf
                                    │
                                    ◀── collects repository.state ── (StateFlow, ticks every 200ms)
                                    │  throttles notification updates to 1/sec
                                    │  on Finished → stopForeground+stopSelf
   observes repository.state directly (Compose) for its own 200ms-live display
```

Notification action buttons are `PendingIntent`s targeting `WorkoutService`: a single Pause/Resume toggle (`ACTION_PAUSE` / `ACTION_RESUME`, label follows `isPaused`) and a Stop button (`ACTION_STOP`).

## Package layout

```
service/
├── WorkoutService.kt        — Foreground Service, owns the control flow above
└── WorkoutNotification.kt   — WorkoutState -> NotificationContent (pure) -> Notification (Android)

MainActivity.kt               — debug screen: config fields, Start/Pause/Stop, live state readout
AndroidManifest.xml            — FOREGROUND_SERVICE(+_MEDIA_PLAYBACK) permissions, <service> entry
```

## `WorkoutService`

Plain `Service()` (not `LifecycleService` — no need for the extra machinery), `@AndroidEntryPoint`. Injects `WorkoutStateRepository` and `CueSoundPlayer`. The `CueSoundPlayer` injection exists solely to force Hilt to instantiate it: nothing currently does, so its `init` block (which subscribes it to `repository.events`) never runs today. Injecting it here is what actually wires cues into a running workout.

Owns `CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)`, cancelled in `onDestroy()`.

`onStartCommand(intent, flags, startId)`:
- `intent == null` (OS-restarted the service after a process kill) → `stopSelf()` immediately. There is no workout to restore, and a foreground service that doesn't call `startForeground()` promptly crashes — so restarting into nothing and self-stopping is the correct, safe response given the scope boundary above.
- `ACTION_START` (extras: `rounds: Int`, `prepSeconds/workSeconds/restSeconds: Int`) → build a `WorkoutConfig`, `repository.start(config)`, `startForeground(NOTIFICATION_ID, notification)`.
- `ACTION_PAUSE` → `repository.pause()`.
- `ACTION_RESUME` → `repository.resume()`.
- `ACTION_STOP` → `repository.stop()`, then `stopForeground(STOP_FOREGROUND_REMOVE)` + `stopSelf()`.
- Returns `START_STICKY`.

State collector (started in `onCreate`, cancelled with the service scope): collects `repository.state`.
- `WorkoutState.Running` → `state.toNotificationContent()` (pure function, see below); if the result differs from the last content shown, call `notificationManager.notify(...)`. Because `NotificationContent.seconds` only changes once per second, this equality check *is* the throttle — no separate timer needed.
- `WorkoutState.Finished` → `stopForeground(STOP_FOREGROUND_REMOVE)` + `stopSelf()` (auto-cleanup when a workout completes naturally, without an explicit stop).
- `WorkoutState.Idle` → no-op. The only way into `Idle` is an explicit stop, which already tears the service down via the `ACTION_STOP` path above; reacting to it here too would be redundant.

## `WorkoutNotification.kt`

```kotlin
data class NotificationContent(
    val phase: Phase,
    val round: Int,
    val totalRounds: Int,
    val seconds: Int,       // ceil(remainingMs / 1000.0), whole seconds for display
    val isPaused: Boolean,
)

fun WorkoutState.toNotificationContent(): NotificationContent? =
    (this as? WorkoutState.Running)?.let {
        NotificationContent(
            phase = it.phase,
            round = it.round,
            totalRounds = it.totalRounds,
            seconds = ceil(it.remainingMs / 1000.0).toInt(),
            isPaused = it.isPaused,
        )
    }
```

This mapping is pure Kotlin — no Android imports — and fully unit-testable. The Android-dependent half (`NotificationContent` → `android.app.Notification`, building the two `PendingIntent`s, creating the `NotificationChannel` on first use with `IMPORTANCE_LOW` and no sound — cue sounds already play separately via `CueSoundPlayer`) stays in the same file but isn't unit tested; it's thin glue verified on-device in #16.

Notification text uses the existing `formatDuration()` from `core/timer/TimeFormat.kt` for the `M:SS` remaining-time string, and something like `"WORK · Round 3/12"` for the phase/round line.

## `MainActivity` (debug screen)

Replaces the current placeholder. `@AndroidEntryPoint`, injects `WorkoutStateRepository` directly to `collectAsStateWithLifecycle()` for a live 200ms display — this is UI reading the repository's `StateFlow` per the architecture rule, not UI driving control logic.

- Number fields: rounds, prep(s), work(s), rest(s) — simple `TextField`s, no validation beyond what `WorkoutConfig`'s `init` block already enforces (a thrown `IllegalArgumentException` on bad input is acceptable for a throwaway debug screen).
- Start / Pause-Resume / Stop buttons send the corresponding `Intent` to `WorkoutService` via `ContextCompat.startForegroundService(context, intent)`.
- Text readout below: current phase, round X/Y, `M:SS` remaining, paused indicator — sourced from the same `repository.state` collection.

## Manifest & DI

- `<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />`
- `<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />` (required for the `mediaPlayback` foreground service type on Android 14+)
- `<service android:name=".service.WorkoutService" android:exported="false" android:foregroundServiceType="mediaPlayback" />`
- No new Hilt modules needed — `WorkoutService` and `MainActivity` get their dependencies via `@AndroidEntryPoint` field injection from the existing `SingletonComponent` bindings.
- `POST_NOTIFICATIONS` (Android 13+) runtime permission is **not** requested in #15 (Phase 4 scope). Without it granted, the service still runs and controls the workout correctly — the notification simply won't be visible to the user. Documented as a known, accepted gap for this phase.

## Testing

No Robolectric in the project, and the 2 GB build machine makes adding it for one phase costly. Following the same split already used for `CueSoundPlayer`/`SoundPoolAdapter`: pure decision logic gets full JUnit coverage, Android framework glue is left thin and verified on-device.

Unit-tested (JVM, no Android):
- `WorkoutState.toNotificationContent()` — `Running` → correct `NotificationContent`; `Idle`/`Finished` → `null`; `remainingMs` rounds up to whole seconds correctly (e.g. 1ms → 1s, 1000ms → 1s, 1001ms → 2s).
- The "only notify on content change" comparison — same `NotificationContent` twice → treated as no-op by whatever collects it (testable as a plain reduction over a list of states → list of notify-worthy contents, independent of `NotificationManager`).

Not unit-tested, left to #16 device verification: `WorkoutService` lifecycle itself (`onStartCommand`, `onDestroy`, `START_STICKY` behavior), actual `Notification`/`PendingIntent` construction, notification channel creation, on-screen behavior of the debug UI.

## Exit criteria (revised from the epic issue)

- [ ] Service starts/stops correctly via the debug screen
- [ ] Survives configuration changes (rotation) without losing workout state
- [ ] `START_STICKY`: an OS-restarted service (after process kill) comes up idle, does not crash — full resume is Phase 4
- [ ] Notification actions (pause/resume, stop) control the running engine
- [ ] `toNotificationContent()` unit test suite green in CI
- [ ] `TimerEngine` control methods (`pause`/`resume`/`skip`/`stop`) serialize with the tick loop via `Mutex`; existing `TimerEngineTest`/`WorkoutStateRepositoryTest` suites still pass with virtual-time determinism intact
