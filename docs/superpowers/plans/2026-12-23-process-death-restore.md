# Process-death restore + instrumented service-lifecycle tests — Implementation Plan

**Goal:** A workout in progress survives the app process being killed (swipe-away / low-memory): it is rebuilt from a persisted snapshot + `elapsedRealtime` math, the foreground service and notification return, and the user lands back on the Timer screen. Instrumented tests cover the service restart/restore behavior.

**Architecture:** `TimerEngine` gains pure `snapshot()`/`restore()`; `WorkoutStateRepository` writes a `WorkoutSnapshot` through a `WorkoutSnapshotStore` (DataStore, own file) on every phase/pause change and exposes idempotent `restore()`; `WorkoutService` (null intent / `ACTION_RESTORE`) and `MainActivity` (on launch) call it; `HomeScreen` forwards to the Timer while a workout runs.

**Spec:** `docs/superpowers/specs/2026-12-23-process-death-restore-design.md`

## Global Constraints

- English everywhere; Conventional Commits; TDD for logic code (engine restore math, repository persistence, store, ViewModel). Android glue verified by the instrumented test and on-device.
- `TimerEngine` stays pure Kotlin; timing math uses `elapsedRealtime` deltas.
- `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug assembleDebugAndroidTest` must pass; 4 GB RAM machine — do not raise Gradle heap.
- No `.github/workflows` change in this PR (see spec: CI emulator decision).
- Update `docs/MASTER_PLAN.md` (current-phase line, decision log, ideas backlog, risks) in the same PR. Do not check exit criteria needing device verification.

## Tasks

- [x] **1. `WorkoutSnapshot` + `TimerEngine.snapshot()/restore()` (TDD)** — `TimerEngineRestoreTest` (red) → engine (green).
- [x] **2. `WorkoutSnapshotStore` + DataStore impl + Hilt module (TDD)** — interface, `NoOpWorkoutSnapshotStore`, `DataStoreWorkoutSnapshotStore`, `WorkoutSnapshotModule` (`workout_snapshot` file), `DataStoreWorkoutSnapshotStoreTest`, in-memory fake.
- [x] **3. Repository persistence + `restore()` (TDD)** — persist on phase/round/pause change, clear on stop/finish, lifecycle mutex, `WorkoutStateRepositoryRestoreTest`.
- [x] **4. Service + activity wiring** — `WorkoutService` restore on null intent / `ACTION_RESTORE`, `startForeground` guard; `MainActivity.restoreWorkoutIfAny()`.
- [x] **5. Home forwards to Timer while running** — `HomeViewModel.isWorkoutRunning` (+ tests), `HomeScreen` effect, `launchSingleTop` navigation.
- [x] **6. Instrumented tests** — `androidTest` source set, test deps + runner, `WorkoutServiceLifecycleTest`; compile with `assembleDebugAndroidTest`.
- [x] **7. Docs** — spec (incl. CI emulator decision), this plan, master plan.
- [ ] **8. Run instrumented tests on a device/emulator** (user, locally): `./gradlew connectedDebugAndroidTest`. UNVERIFIED by the agent (no device/emulator on the build machine).
- [ ] **9. Device verification** (user, Play pre-release): see PR checklist — swipe-away mid-WORK, `adb shell am kill` / low-memory kill mid-REST, paused workout kill, reopen after workout ended, reboot.
