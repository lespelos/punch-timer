# Workout notification redesign + open app on tap — design spec

**Issue:** [#124](https://github.com/lespelos/punch-timer/issues/124) (UX issue of epic #4; follows #114, #121, #122)
**Date:** 2026-12-26
**Design reference:** issue mockup (`workout-notification.png`)

## Problem

The notification title used `Phase.name` (`WORK`, untranslatable), showed no next step or progress, and tapping it did nothing (`setContentIntent` was never called).

## Design

Standard `NotificationCompat` template only (no `RemoteViews`): title, text, progress, colour, content intent, public visibility.

| State | Title | Text | Colour |
|---|---|---|---|
| Prep | `0:07 · Get ready` | `Next: work 3:00` | amber |
| Work | `2:17 · Work` | `Round 3 of 12, next: rest 1:00` | red |
| Last round | `2:17 · Work` | `Round 12 of 12, last round` | red |
| Rest | `0:42 · Rest` | `Round 3 of 12, next: work 3:00` | green |
| Paused | `Paused at 2:17` | `Work, round 3 of 12` | ink (neutral) |

### Components

- `NotificationContent` gains `phaseSeconds` and `next` (`NextStep`), filled by `WorkoutState.toNotificationContent(config)` from `WorkoutStateRepository.activeConfig` (the config the workout was started with) using `phaseDurationMs` and `nextStep` from #114. With an unknown config (`null`) both are absent: no progress bar, text falls back to `Round r of n`. The throttle (equality of content, i.e. one update per second at most) is unchanged: both new fields are constant within a phase.
- `NotificationContent.toText(NotificationStrings)` is pure and JVM-tested for every row (including rest = 0, where `nextStep` already returns work); `AndroidNotificationStrings` reads `strings.xml` (the old `Phase.name` title string is removed). Phase labels reuse `timer_phase_*`.
- `accentColor()` maps phase to the `Color.kt` phase colours (`PhasePaused` when paused), applied through `setColor`. A device that ignores the colour is acceptable.
- Progress = time left: `setProgress(phaseSeconds, seconds, false)`, matching the ring on the timer screen; omitted when `phaseSeconds` is 0.
- Tap: `PendingIntent.getActivity` for `MainActivity` with `NEW_TASK | SINGLE_TOP`, `FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT`. It is a single-activity app, so an existing instance is reused (no second activity), and Home already forwards to the Timer while a workout runs. A closed app starts normally and `MainActivity` restores the workout.
- `setVisibility(PUBLIC)` on the notification and `lockscreenVisibility = PUBLIC` on the channel (nothing private is shown). Silent channel (`IMPORTANCE_LOW`), `setOnlyAlertOnce(true)` unchanged. Actions unchanged: Pause/Resume and Stop (no confirmation).

### Out of scope

Live Updates, French translation.

### Verification

JVM tests for texts, progress inputs and colours. Tap behaviour (background, foreground, recents-closed), back stack, lock screen in light/dark, silence and the progress colour have no JVM seam: pending device verification.
