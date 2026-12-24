# Active workout screen redesign — Implementation Plan

**Goal:** Phase-coloured full-screen timer with progress ring, next step, music status, glove-friendly controls, a stop dialog that pauses the workout, and pause that also pauses the music.

**Spec:** `docs/superpowers/specs/2026-12-24-active-workout-redesign-design.md`

## Global Constraints

- English everywhere; Conventional Commits; TDD for logic, repository, controller and ViewModel.
- Colours only in `ui/theme/Color.kt`; strings in `strings.xml`; no new dependency (icons are vector drawables).
- `TimerEngine` untouched (pure Kotlin, `elapsedRealtime` deltas).
- `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug` must pass on the build machine (JDK 21).
- Update `docs/MASTER_PLAN.md` in the same PR. Do not check exit criteria needing a device.

## Tasks

- [x] **1. Colours (TDD)** — `ColorTest` (ink on prep, paused pair) → `Color.kt`.
- [x] **2. Repository (TDD)** — `WorkoutStateRepositoryTest`: `activeConfig` → `WorkoutStateRepository`.
- [x] **3. Timer logic (TDD)** — `TimerLogicTest` → `ui/timer/TimerLogic.kt`.
- [x] **4. Music policy + controller (TDD)** — `MusicPausePolicyTest`, `MediaKeyMusicControllerTest` → `core/audio/MusicPausePolicy.kt`, `MediaKeyMusicController` reconcile; KDoc fix in `CallPauseCoordinator`.
- [x] **5. ViewModel (TDD)** — `TimerViewModelTest` → `TimerUiState`, `TimerViewModel`.
- [x] **6. UI** — `TimerScreen` (+ `TimerComponents.kt`), vector icons, strings, previews (prep, work, rest, paused, dialog, 61:01).
- [x] **7. Docs** — spec, this plan, `MASTER_PLAN.md`.
- [x] **8. Build** — `ktlintCheck detekt testDebugUnitTest assembleDebug` on the build machine. Passed 2026-12-24: 245 unit tests, 0 failures.
- [ ] **9. Device verification (user, PR debug build)** — see PR checklist.

## Test-first steps per element

| # | Element | RED test first | Then implement |
|---|---|---|---|
| A | Palette | `ColorTest`: `OnPhasePrep` is ink, paused pair exists | `Color.kt` |
| B | Active config | `WorkoutStateRepositoryTest`: null when idle, set after `start`, set after `restore`, null after `stop` | `activeConfig` |
| C | Ring | `TimerLogicTest`: full at start, 0.5 halfway, 0 at end, clamps, total 0 → 0; `TimerViewModelTest`: progress follows remaining, frozen while paused, full after skip | `ringProgress`, `TimerUiState.progress`, ring Canvas |
| D | Next step | `TimerLogicTest`: prep→work, work→rest, last round, rest 0 → work, rest→work; VM uses the started config, not saved settings | `nextStep`, `NextStep`, text |
| E | Countdown fit | `TimerLogicTest`: scale for 4/5/6/7 chars | `countdownScale`, one-line countdown |
| F | Stop dialog | `TimerViewModelTest`: click pauses a running workout; cancel resumes; already paused stays paused on cancel; confirm stops; second click ignored | `onStopClick/onCancelStop/onConfirmStop`, `Dialog` |
| G | Music policy | `MusicPausePolicyTest`: truth table (phase × paused × toggles) | `shouldPauseMusic` |
| H | Music controller | `MediaKeyMusicControllerTest`: pause → PAUSE, resume → PLAY, both toggles off → nothing, phase already pausing → no extra keys, stop while paused → PLAY once, skip while paused, restored paused workout | `reconcile()` in `MediaKeyMusicController` |
| I | Music status | `TimerViewModelTest`: `isMusicPausedByUs` true while paused; ducking unchanged | VM uses `shouldPauseMusic`; copy `Music paused`/`Music lowered` |
| J | Paused look, controls, a11y, responsive | none (visual/device) | `TimerScreen`, previews, content descriptions, live region, landscape |

## Open decisions (flagged in the PR)

1. **"Never" and workout pause:** with both pause-music toggles off, pausing the workout does not touch the player (the app never controls music in that mode). If the maintainer wants pause to pause music regardless, change `shouldPauseMusic` (one line + test).
2. **Call pause** now also sends PAUSE/PLAY to the player (see spec).
