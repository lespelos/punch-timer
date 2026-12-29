# Real cue sounds — design spec

**Issue:** [#130](https://github.com/lespelos/punch-timer/issues/130) (epic #4; closes the "real cue sounds" ideas-backlog item of 2026-08-06)
**Date:** 2026-12-29

## Problem

`gong.wav` and `bip.wav` are 8 kHz, 0.15 s test tones from Phase 2, and `CueSoundPlayer` only knows two cues: a phase change always plays the gong, a
warning always plays the bip, the end of the workout and the last seconds are silent.

## Decision: assets

The maintainer supplied six synthetic sounds (`PunchTimer_sons_B.zip`, generated with Python/NumPy/SciPy, original work, no attribution). They are used
as they are: they have the six roles the app needs, are mono 16-bit 44.1 kHz, under 2.4 s and 0.6 MB in total, and have their peaks set per role (cues that
must cut through music at about -1 dBFS, the quiet ones — rest warning, tick — at about -8.6 dBFS). Recorded CC0 bells (BigSoundBank, Freesound) stay a
documented fallback in `docs/audio-credits.md`; I cannot listen to audio, so the choice between synthetic and recorded is the maintainer's listening
check on a device (pending). Licences are recorded per file in `docs/audio-credits.md`.

## Design

`Cue` becomes `ROUND_START`, `ROUND_END`, `WORK_WARNING`, `REST_WARNING`, `COUNTDOWN_TICK`, `WORKOUT_COMPLETE` (same order as the table in the issue).

| Event | Cue |
|---|---|
| `PhaseChanged(WORK)` | `ROUND_START` |
| `PhaseChanged(REST)` | `ROUND_END` |
| `PhaseChanged(PREP)` | none (never emitted: the first phase is not announced) |
| `WarningReached` while in WORK | `WORK_WARNING` |
| `WarningReached` while in REST or PREP | `REST_WARNING` |
| `Finished` | `WORKOUT_COMPLETE` |
| last 3 whole seconds of any phase | `COUNTDOWN_TICK` |

- `WarningReached` carries no phase, so `CueSoundPlayer` also collects `WorkoutStateRepository.state` and remembers the current phase.
- The last round has no rest after it: the engine emits only `Finished`, so `WORKOUT_COMPLETE` is the only sound at the very end.
- **Tick** is derived from the state, not from a new engine event (`TimerEngine` stays untouched): for a running, not paused state with
  `remainingMs` in (0, 3000], play when `(phase, round, ceil(remaining / 1 s))` differs from the last tick. The engine already publishes a state at every
  whole second, so ticks land on the seconds; a pause/resume inside a second does not tick again. A tick that arrives while the sounds are still loading
  is dropped (other cues wait for the load, a late tick is useless). A warning offset of 3 s or less plays both the warning and a tick at the same moment;
  the settings sheet only offers 5/10/15/30 s so this only happens with an old stored value.
- All cues still go through the one `play()` that checks `cueSoundsEnabled`.
- Not clipped / loudness: the files keep the peaks above (checked by `CueAssetsTest`); no runtime gain change (`FULL_VOLUME`).
- `SoundPool` has 2 streams (`MAX_STREAMS`): at most a tick and a bell overlap (tick at 1 s, bell at 0 s).

### Ducking

`DUCK_HOLD_MS` (1500 ms) is unchanged. It covers `ROUND_START` (1.18 s), the warnings and ticks, and equals `ROUND_END` (1.50 s): the very end of
that bell's tail is quiet and may overlap with the music coming back. `WORKOUT_COMPLETE` (2.38 s) is longer than the hold but `Finished` has never
ducked (the music controller resumes the music at the end of the workout), so the complete jingle plays over the resumed music. Both are device checks
(is the tail of the end bell masked? is the jingle loud enough over music?); if not, the follow-up is a per-cue hold and a duck on `Finished`.
`CueAssetsTest` fails if a duck-covered cue ever becomes longer than the hold.

TTS (#57) is unchanged: it announces at phase start, together with the bell, as before.

## Out of scope

Per-cue volume setting, choosing a sound pack, haptic changes, French/other-language voice, committing the generator script (maintainer to provide).

## Verification

JVM tests: `CueSoundPlayerTest` (mapping per event with the fake adapter, warning per phase, ticks incl. pause and the end of phase, failed load, toggle off,
load race) and `CueAssetsTest` (a file per cue, nothing else in `res/raw`, format, length, no clipping). On device (pending, I cannot listen): every cue
is audible over music and none is clipped, the end bell and the complete jingle against the ducking above, ticks every second for the last 3 s, no overlap with
TTS.
