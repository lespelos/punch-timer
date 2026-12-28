# Workout complete screen + measured actual time — Implementation Plan

**Goal:** A rewarding end screen (ring, summary card, `Done` / `Start again`) showing the time actually spent, measured by the engine.

**Spec:** `docs/superpowers/specs/2026-12-27-workout-complete-design.md`

## Global Constraints

- English everywhere; Conventional Commits; TDD for engine/repository/UI-state logic.
- `TimerEngine` stays pure Kotlin; timing from `Clock` deltas, never ticks. Old snapshots must still load.
- `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug` on the build machine. Update `docs/MASTER_PLAN.md` in the same PR.
  Do not check exit criteria needing a device.

## Tasks

- [x] **1. Engine totals (TDD)** — `TimerEngineSummaryTest` (issue examples, skip, pause, no prep/rest) → per-phase accumulation + `summary()`.
- [x] **2. Snapshot + restore (TDD)** — `WorkoutSnapshot` totals (default 0), restore credits fast-forwarded phases; `TimerEngineRestoreSummaryTest`.
- [x] **3. Persistence (TDD)** — `DataStoreWorkoutSnapshotStore` keys, round-trip and old-format tests.
- [x] **4. Repository (TDD)** — `finishedWorkout` set before `Finished`, kept after `stop()`; `WorkoutStateRepositoryFinishedTest`.
- [x] **5. UI state + view model (TDD)** — `WorkoutSummary.toCompleteUiState()`, `ringSegmentCount`, `TimerCompleteViewModelTest` with the examples.
- [x] **6. Screen** — `TimerCompleteScreen` / `TimerCompleteComponents` (ring, summary card), strings, `Start again` via `ACTION_START_AGAIN`, nav.
- [x] **7. Previews** — light/dark, 1 / 12 / 99 rounds, no rest, 360×640 at 200 % font.
- [x] **8. Docs** — spec, this plan, `MASTER_PLAN.md`.
- [ ] **9. Build** — `ktlintCheck detekt testDebugUnitTest assembleDebug` on the build machine.
- [ ] **10. Device verification** (user, PR debug build): see the spec's "Verification".
