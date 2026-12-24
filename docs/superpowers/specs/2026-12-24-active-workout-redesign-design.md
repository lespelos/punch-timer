# Active workout screen redesign — design spec

**Issue:** [#114](https://github.com/lespelos/punch-timer/issues/114) (third of three UX issues; independent from #112/#113)
**Date:** 2026-12-24
**Design reference:** `docs/design/Maquette_PunchTimer.html` (Workout / Rest / Paused frames)

## Goal

Read phase, round and countdown from 2 metres and operate the screen with boxing gloves: one huge Pause/Resume button, wide gaps, a ring that shows time left, and a clear paused state.

## Layout (portrait, top to bottom)

1. **Title** (Barlow Condensed Bold 72sp): `Get ready` / `Work` / `Rest`, or `Paused` while paused.
2. **Subtitle** (Barlow Bold 28sp): `Round 3 of 12`; while paused `Work, round 3 of 12`. During prep: nothing when running, `Get ready` when paused.
3. **Ring** 364dp, 20dp stroke, round caps, track = content colour at 22–28 % alpha. Full at the start of the phase, empties clockwise. Countdown inside (Barlow Condensed Bold 142sp, tabular figures).
4. **Next step** (24sp bold): `Next: rest 1:00`, `Next: work 3:00`, `Last round`.
5. **Music status** row: music icon (struck through when the music is paused) + `Music paused` / `Music lowered`; reserved empty space otherwise.
6. **Controls**, pinned to the bottom: Stop (72dp outlined circle, label below), Pause/Resume (136dp filled circle, ink fill / phase-colour icon), Skip (72dp outlined circle, label below), `SpaceBetween`.

| State | Background | Content |
|---|---|---|
| Prep | `#F2A51E` | `#1D1413` |
| Work | `#C4241C` | white |
| Rest | `#0F5A41` | white |
| Paused | `#1D1413` | white |

`Color.kt` is the only place for the values: `OnPhasePrep` becomes ink `#1D1413` (was black), new `PhasePaused = Ink`, `OnPhasePaused = White`. `phaseColor`/`onPhaseColor` stay phase-only; the screen picks the paused pair when `isPaused`.

Responsive: the ring is `min(364dp, width − 48dp, height − 400dp)` (floor 180dp), with the countdown sized in proportion to the ring and independent of font scale (a number that must fit a ring, not body text); the title drops to 48sp below 700dp of height. The area above the controls scrolls, the controls never do, so 200 % font scale and 360 × 640dp keep them visible. Landscape (width > height): three columns: text on the left, ring in the middle, controls on the right.

## Data: phase length and next step

`TimerUiState` needs the total length of the current phase and the next step, which `WorkoutState.Running` does not carry. `WorkoutStateRepository` gets `activeConfig: StateFlow<WorkoutConfig?>`: set in `start()` and `restore()` (to the config the workout actually runs with, never the current saved settings), `null` in `stopLocked()`. `TimerViewModel` combines it with the workout state.

Pure functions in `ui/timer/TimerLogic.kt` (JVM-tested):

- `phaseDurationMs(phase, config)`.
- `ringProgress(remainingMs, totalMs)`: `remaining / total` clamped to 0..1; `total <= 0` → 0 (no division by zero). Computed from the engine's `remainingMs` (an `elapsedRealtime` delta), so pause/resume and skip are correct by construction.
- `nextStep(phase, round, config)`: PREP → `Work(work)`; WORK in the last round → `LastRound`; WORK otherwise → `Rest(rest)` if rest > 0, else `Work(work)` (next round); REST → `Work(work)`.
- `countdownScale(text)`: 1.0 up to 4 chars (`3:00`), 0.8 for 5 (`61:01`), 0.65 for 6, 0.5 beyond, so long values shrink inside the ring instead of wrapping.

## Stop dialog

- Stop button and system back both call `onStopClick`. If the workout is running it is **paused** and the ViewModel remembers `resumeOnCancel = true`; if it was already paused it stays paused (`resumeOnCancel = false`). A second click while the dialog is open is ignored.
- `Keep going`, back or a tap outside → `onCancelStop`: close, and resume only if `resumeOnCancel`.
- `End` → `onConfirmStop`: close, `repository.stop()` (no resume).
- Custom `Dialog` as in the maquette: 340dp white card, 32dp corners, title `End workout?`, text `The timer is paused. If you end now, your progress will be lost.`, `Keep going` 64dp ink pill (prominent), `End` 56dp text button in red `#A51C15`.
- Side effect: because the stop dialog now really pauses, a process death while it is open restores a paused workout (the snapshot is rewritten on pause).

## Pause also pauses the music (decision, 2026-12-23, overrides the issue's default)

Pausing the workout pauses the music; resuming resumes it.

- New pure function `shouldPauseMusic(phase, isWorkoutPaused, settings)` in `core/audio`: `phase wants pause` (existing rule: WORK ↔ `pauseDuringWork`, REST ↔ `pauseDuringRest`, PREP never) **or** (`isWorkoutPaused` and music control is enabled, i.e. at least one of the two toggles on). **With both toggles off ("Never") the app never touches the player, pausing included**: assumption, flagged in the PR.
- `MediaKeyMusicController` keeps its single merged collector and `pausedByUs`, and now also tracks the current phase and `isWorkoutPaused`. Every change of either runs one `reconcile()` that compares `shouldPauseMusic` with `pausedByUs` and sends PAUSE or PLAY only on a difference (no repeated keys). `onPhaseChange(phase)` (interface, unchanged) records the phase then reconciles. Running → Running with an `isPaused` change reconciles; Idle/Finished still resume if paused by us and reset the flag. Restoring a paused workout after process death pauses the music, via the same Idle → Running path.
- Skip while paused un-pauses the engine (existing behaviour), so music follows.
- `TimerViewModel.isMusicPausedByUs` uses the same function, so the status row says `Music paused` whenever the controller has paused the music (paused workout included).
- **Call pause:** `CallPauseCoordinator` pauses the workout during a call, so music now also gets a PAUSE key then and a PLAY key when the workout resumes. The player had already lost audio focus to the call; the extra PAUSE is a no-op and the PLAY at the end matches what most players do on their own. Documented in the coordinator's KDoc (which previously said it was independent of `pausedByUs`).
- Known limitation (unchanged by this issue): the app cannot know whether a player was actually playing; PLAY after a resume may start a player that was idle.

## Music status copy

`Music paused` (also when the workout is paused), `Music lowered` (was `Ducking audio`). Ducking wins over paused when both. No `Music playing` (the app cannot know).

## Accessibility

- Controls have content descriptions (`Pause`/`Resume`, `Stop workout`, `Skip to the next phase`) and `Role.Button`; the visible labels under Stop/Skip are hidden from TalkBack (no double reading).
- Title+subtitle are one merged polite live region: announced on phase/round/pause changes, never per second. The countdown is not a live region.
- Contrast ≥ 4.5:1 in every state (white on `#C4241C` ≈ 5.7, on `#0F5A41` ≈ 8.5, on `#1D1413` ≈ 17, ink on `#F2A51E` ≈ 8.3).
- Colour is never the only cue: phase name text, paused title, icons.

## Testing

- JVM `TimerLogicTest`: ring progress (full/half/empty/zero total/overshoot), phase duration, next step in prep/work/rest/last round/rest = 0, countdown scale.
- JVM `MusicPausePolicyTest` and `MediaKeyMusicControllerTest`: pause on workout pause, resume on resume, nothing with both toggles off, no duplicate keys when the phase also wants a pause, stop/finish while paused resumes once, skip while paused, restored paused workout.
- JVM `TimerViewModelTest`: progress and next step from the active config (not the current settings), after skip and pause/resume; stop dialog pauses a running workout, `Keep going` resumes, an already paused workout stays paused, confirm stops; `isMusicPausedByUs` while paused.
- JVM `WorkoutStateRepositoryTest`: `activeConfig` set on start/restore, cleared on stop.
- `ColorTest`: new palette values.
- Layout, ring, 200 % font, 360 × 640, landscape, TalkBack, glove use: **UNVERIFIED** by the agent (no Compose UI tests, no device).

## Out of scope

Workout notification, reopening the app during a workout (beyond the restore that exists), completion screen, French, typeface.
