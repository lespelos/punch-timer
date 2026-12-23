# Process-death restore + instrumented service-lifecycle tests — design spec

**Sub-issue:** [#58](https://github.com/lespelos/punch-timer/issues/58) (Phase 4.5 of epic [#4](https://github.com/lespelos/punch-timer/issues/4))
**Date:** 2026-12-23
**Depends on:** #15 (`WorkoutService`, START_STICKY), #14 (`WorkoutStateRepository`) — merged.

## Goal

The epic's headline exit criterion: a workout survives being swiped away or killed for memory, not just screen lock or calls. Today (2026-07-19 decision, #15) an OS-restarted `WorkoutService` comes up idle after a process kill and self-stops, and the workout is lost. After this issue it is rebuilt from persisted state plus `elapsedRealtime` math, the user lands back on the Timer screen, and the foreground notification returns.

## Design decisions

### What is persisted: a `WorkoutSnapshot`

The minimum needed to rebuild the engine, all in primitives:

| Field | Why |
|---|---|
| `config` (rounds, prep, work, rest, warning offset) | The phase sequence is a pure function of it (`buildPhaseSequence`). A **copy taken at start**, not a reference to the user's saved config, which can change on Home mid-workout. |
| `phaseIndex` | Position in that sequence (covers phase **and** round). |
| `phaseAnchorMs` | `elapsedRealtime` at which the current phase began. |
| `pausedRemainingMs?` | Non-null iff paused: time left, since no time elapses while paused. |
| `savedAtMs` | `elapsedRealtime` when written; validates paused snapshots (below). |

Remaining time is **never stored**: it is derived on restore from the anchor, which is the existing "no tick counting, `elapsedRealtime` deltas only" rule applied across a process boundary. `elapsedRealtime` keeps counting while the process is dead (and through deep sleep, unlike `uptimeMillis`) and resets only on reboot.

### Where: its own DataStore file, behind a `WorkoutSnapshotStore` interface

- **DataStore (Preferences), new file `workout_snapshot`** — the project already uses DataStore for all persistence, snapshots are a handful of scalars, and writes are atomic. Rejected: Room (Phase 5 will introduce it for history; wrong tool for one row today), `SharedPreferences` (second persistence idiom), `SavedStateHandle`/`onSaveInstanceState` (tied to an Activity, which does not exist when the OS restarts the *service*).
- **Separate from `workout_config`** because that one follows the user's Home edits; the snapshot must be frozen at start.
- `WorkoutSnapshotStore` (`core/data`: `load/save/clear`) with `DataStoreWorkoutSnapshotStore`, a `NoOpWorkoutSnapshotStore` default for the repository (keeps ~25 existing test constructions unchanged), and an in-memory fake for tests. `load()` never throws: missing keys, I/O errors or a config that fails `WorkoutConfig` validation all read as "no snapshot".

### When it is written

`WorkoutStateRepository` persists on every change of `(phase, round, isPaused)` — i.e. phase change, skip, pause, resume — and clears on stop / finish. **Never per tick** (5 Hz of disk writes for no benefit; remaining time is derivable). The snapshot is built by the engine (`TimerEngine.snapshot()`, under its mutex) because the engine owns `phaseIndex`/`phaseAnchorMs`; `TimerEngine` stays pure Kotlin.

### How it is restored: `TimerEngine.restore(snapshot)`

Pure and unit-tested with `TestClock`. Given `now = clock.elapsedRealtimeMs()`:

- **Running snapshot:** `elapsed = now − phaseAnchorMs`; walk forward from `phaseIndex`, subtracting each phase's duration, until the phase containing `elapsed` is found. Phases that fully elapsed while dead are skipped **without events** (no cue/haptic/TTS replay for the past). The anchor becomes `now − elapsedInPhase`, so the tick loop continues on the original schedule with no drift introduced by the restore.
- **Paused snapshot:** restore paused at `pausedRemainingMs` (clamped to the phase duration). No time passes while paused.
- **Rejected** (`restore` returns false, engine stays idle, store is cleared): `phaseIndex` outside the sequence; `elapsed < 0` or `savedAt > now` (clock went backwards ⇒ **reboot**, `elapsedRealtime` restarted); the walk runs off the end (the workout would already be over — the user just misses the completion screen; we do not resurrect a finished workout); a paused snapshot older than `MAX_PAUSED_SNAPSHOT_AGE_MS` (1 h) — abandoned, and the only case where a reboot is otherwise indistinguishable.
- The warning cue is marked as already fired if the restored phase is inside the warning window, to avoid a stale buzz right after returning.

Known limitation: a reboot followed by enough uptime to pass the old anchor could, in theory, make a *running* snapshot look valid. It needs the device to boot, run for longer than the pre-reboot uptime at workout start, and the app to be opened with a still-unfinished snapshot of at most one workout length — vanishingly unlikely, and the worst outcome is a workout appearing at a wrong position that the user stops. A boot-id (`Settings.Global.BOOT_COUNT`) would close it; not worth an Android dependency in the snapshot yet.

### Who triggers restore

`WorkoutStateRepository.restore(): Boolean` — loads the snapshot, builds an engine, attaches it exactly like `start()`. Returns true if a workout is running afterwards (also when one already was), so every caller can call it unconditionally. `start`/`restore`/`stop` are serialized by one mutex so a restore can never rebuild an engine from the snapshot a concurrent `start` just wrote.

Three entry points, all idempotent:

1. **OS restarts the service** (START_STICKY, `onStartCommand(null)`): `WorkoutService` calls `restore()`. Success ⇒ the existing state collector in `onCreate` sees `Running` and calls `startForeground` (notification + wake lock return). Nothing to restore ⇒ `stopSelf()` as before.
2. **App launch**: `MainActivity.onCreate` calls `restore()` and, on success, sends `WorkoutService.ACTION_RESTORE` via `startForegroundService`. This is the fallback when the OS did **not** restart the service (some OEMs do not, or Android 12+ refuses a background foreground-start) and it also covers an activity re-created by the system into a live workout. It only sends the intent after `restore()` succeeded, so the service is guaranteed to call `startForeground` (a failed restore must never be preceded by `startForegroundService`, which would crash with `ForegroundServiceDidNotStartInTimeException`).
3. `WorkoutService` additionally catches `IllegalStateException` from `startForeground` (Android 12+ background-start restriction), logs and stops itself, leaving recovery to entry point 2 instead of crashing in a restart loop.

### UI

After a kill the user reopens the app on Home (start destination). `HomeViewModel` exposes `isWorkoutRunning` (from `WorkoutStateRepository.state`); `HomeScreen` navigates to the Timer (`launchSingleTop`) whenever it is true. This also fixes a latent gap independent of process death: reopening the app after backing out while a workout is still running used to show Home over a live workout. `TimerViewModel` needs no change: it already renders any `Running` state, and `hasSeenRunning` logic only matters for Idle→Home navigation.

### Side effects of restore on other singletons (accepted)

`MediaKeyMusicController` and `WorkoutFeedback` detect "workout started" via the `Idle/Finished → Running` state transition, so a restore re-applies the phase's music pause/resume state (desirable: music matches the phase again) and gives one phase-change haptic/"Round N" announcement (a useful audible "you're back" signal). `CueSoundPlayer` is event-driven and plays nothing. `CallPauseCoordinator`'s `pausedByCall` does not survive death, so a workout restored paused stays paused until the user resumes it — the safe direction.

## Instrumented tests (`androidTest`)

New `WorkoutServiceLifecycleTest` (AndroidJUnit4, real Hilt graph of the debug app via an `@EntryPoint`, no mocks): seeds the persisted snapshot, then starts `WorkoutService` with `ACTION_RESTORE` as the OS/`MainActivity` would, and asserts: restore of a mid-phase workout (phase, round, remaining within tolerance), fast-forward across elapsed phases, paused restore, service promoted to foreground, nothing/stale-to-restore ⇒ idle and service stops, `ACTION_START` persists and `ACTION_STOP` clears, and a pause issued through the service survives a simulated death/restore.

A test cannot kill the process it runs in (instrumentation shares it), so "death" is simulated at the repository/store seam. The **real** swipe-away / low-memory kill is on the manual device checklist in the PR, validated by the user on a Play pre-release build.

Dependencies added: `androidx.test:core`, `androidx.test:runner`, `androidx.test.ext:junit` (+ coroutines-test, `kspAndroidTest` for the Hilt entry point), runner `androidx.test.runner.AndroidJUnitRunner`.

### CI emulator step: **decision — not now, keep instrumented tests local-only**

Re-evaluating the 2026-07 deferral:

- The original blockers were (a) no CI emulator step and (b) the dev machine's 4 GB RAM. (b) is unchanged for the build machine (no KVM, no emulator). (a) is now solvable: `ci.yml` runs on `ubuntu-latest`, which on a public repo has free minutes and KVM, so `reactivecircus/android-emulator-runner` is feasible.
- Still not worth adding in this PR: an emulator job adds ~8–15 min and real flakiness risk (cold AVD boot, service/foreground timing) to a **required** check on every PR, for four service-lifecycle tests, and it cannot be developed here: the agent has no `workflows` permission and no emulator, so the YAML could not be validated before merging into a required check.
- What this PR does instead: the test sources compile in the normal build verification (`assembleDebugAndroidTest`), so they cannot rot silently, and `ci.yml` is left untouched.
- **Follow-up (ideas backlog):** add `./gradlew assembleDebugAndroidTest` to `ci.yml`'s build job (cheap, no emulator), and, when/if instrumented coverage grows (Compose UI tests deferred from #42 would share it), a separate **non-required** emulator job (`api-level: 34`, `x86_64`, `google_apis`, AVD snapshot cache) that is promoted to required once it has proven stable.

## Out of scope / known limitations

- Reboot is not a restore scenario (workout does not survive power-off; the snapshot is rejected via the clock-went-backwards check).
- A workout that *finished* while the process was dead is not restored; no completion screen is shown for it.
- A Timer destination restored by the OS (task preserved, process killed) after the snapshot became unusable keeps showing the starting spinner until the user presses back (the stop-confirmation `BackHandler` is disabled in the starting state, so system Back simply leaves it). Rare (needs an unusable snapshot *and* an OS-restored back stack); revisit only if seen.
- Whether the OS actually restarts a START_STICKY foreground service after a swipe-away varies by OEM; this is why entry point 2 exists. **Device behavior is UNVERIFIED until the user's checklist in the PR is done.**

## Testing

- `TimerEngineRestoreTest` (new, `TestClock`): mid-phase restore, multi-phase fast-forward, continues ticking into later phases, warning handling, no events, rejection cases (ended, clock backwards, bad index, already running, stale/future paused), paused restore + resume math, `snapshot()` contents and round-trip.
- `WorkoutStateRepositoryRestoreTest` (new, fake store, separate scope per simulated process): write-on-change-not-per-tick, pause/resume/skip persisted, stop/finish clear, restore across a killed "process", restore re-persists, no events, no snapshot / ended snapshot / already running / after stop, start overwrites an old snapshot.
- `DataStoreWorkoutSnapshotStoreTest` (new, `TemporaryFolder`): round trips (running/paused), clear, partial/invalid data ⇒ null.
- `HomeViewModelTest`: `isWorkoutRunning` follows repository state, including already-running on creation.
- Android glue (`MainActivity` call, `WorkoutService` branches, `HomeScreen` effect) has no fake seam — covered by the instrumented test where possible, otherwise by the manual device checklist.

## Decision log entry (to be added to `docs/MASTER_PLAN.md` in the same PR)

See the 2026-12-23 row in the master plan.
