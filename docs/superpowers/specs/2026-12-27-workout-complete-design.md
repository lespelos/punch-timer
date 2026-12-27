# Workout complete screen + measured actual time — design spec

**Issue:** [#123](https://github.com/lespelos/punch-timer/issues/123) (UX issue of epic #4; follows #114 / PR #120 which added `activeConfig`)
**Date:** 2026-12-27
**Design reference:** issue mockup (`screens/workout-complete.png`, French; English copy from the issue)

## Problem

`TimerCompleteScreen` shows three lines of default text. `TimerCompleteViewModel` computes the total from the *saved settings*
(`prep + rounds × work + (rounds − 1) × rest`), which is wrong as soon as a phase is skipped or the settings changed during the workout.

## Design

### Measured time (core)

`TimerEngine` accumulates the time really spent per phase type (`prepMs`, `workMs`, `restMs`) **when a phase ends**:

- elapsed in the ending phase = `now − phaseAnchorMs` (running) or `duration − remainingMs` (paused, so paused time is never counted),
  clamped to `[0, phase duration]` (a late tick can never credit more than the phase). Always from the `Clock`, never from ticks.
- A phase ends by running out (credited in full), by `skip()` (credited up to the skip), or, after process death, by having elapsed while the
  process was dead (credited in full during `restore`'s fast-forward).
- `summary(): WorkoutSummary(config, prepMs, workMs, restMs)`; `durationMs = prep + work + rest` (so `Duration` exceeds `Work + Rest` by the prep).
- The totals of the phases that already ended are part of `WorkoutSnapshot` (`completedPrepMs/WorkMs/RestMs`, default 0) and of
  `DataStoreWorkoutSnapshotStore` (three new keys). **Old snapshots stay readable**: the keys are optional and read as 0 (such a workout
  under-counts the phases before the upgrade, once).
- Not a per-tick or per-pause write: the snapshot is still rewritten only on phase change / pause / resume.

### Survive `Finished` (repository)

Both the Timer screen and `WorkoutService` call `stop()` as soon as the state is `Finished`, which clears `activeConfig`. So
`WorkoutStateRepository` gains `finishedWorkout: StateFlow<WorkoutSummary?>`:

- set (from `engine.summary()`) **before** `_state` becomes `Finished` (single `publish()` path for the relay and the pause/resume/skip mirrors),
- kept after `stop()`, replaced by the next workout that finishes, never set by a workout that is stopped midway.
- `WorkoutState.Finished` stays a `data object` (many `when`s depend on it).

### Screen

`TimerCompleteViewModel` exposes `TimerCompleteUiState` mapped from `finishedWorkout` (`WorkoutSummary.toCompleteUiState()`, seconds rounded to nearest;
`showRest = config.rest > 0 && rounds > 1`). It no longer reads the settings.

Layout (360 dp reference): title `Workout complete` (Barlow Condensed bold 60 sp) · ring (max 320 dp, one red `PhaseWork` segment per round
for 2..30 rounds, continuous for 1 round and above 30; centre = rounds in 136/320 of the ring + `round`/`rounds` plural) · summary card
(`Duration` ink marker, `Work` red, `Rest` green via `markerColor`, times in Barlow Condensed with tabular figures) · actions: `Done`
(filled, min 72 dp) and `Start again` (text button with refresh icon, ≥ 48 dp).

Accessibility: the summary scrolls, the actions sit outside the scroll area and stay reachable (360 × 640 dp, 200 % font). Times keep a fixed pixel
size (like the countdown); from font scale 1.3 the three columns stack into rows. The ring's segments are decorative; the centre is read as one phrase
(`12 rounds`); each summary item is one node (`Duration: 47:10`). Title is a heading.

### Behaviour

- `Done` and system back: pop to Home.
- `Start again`: `WorkoutService.ACTION_START_AGAIN` starts a workout with `finishedWorkout.config` (the config the workout was *started with*;
  falls back to the settings if there is none), then navigates to the Timer with `popUpTo(Home)`, so the finished screen is not in the back stack.
- Process killed while the screen is open: no summary any more, so the screen leaves to Home (previously it would have shown the settings).

## Out of scope

Workout history (#5), sharing, end-of-workout sound. A summary that survives process death *after* the workout ended.

## Verification

JVM tests: the three issue examples (engine + view model), skip/pause edge cases, restore (totals across a kill, fast-forward, old snapshot),
repository (`finishedWorkout` lifecycle and ordering), DataStore round-trip + old-format load, UI state mapping, ring segment count.
On device (pending): visual match with the mockup, `Start again`, back stack, TalkBack, 200 % font on a small screen, 1/12/99 rounds, kill-and-restore totals.
