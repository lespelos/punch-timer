# In-workout experience (keep-screen-on, haptics, TTS) — design spec

**Sub-issue:** [#57](https://github.com/lespelos/punch-timer/issues/57) (Phase 4.4 of epic [#4](https://github.com/lespelos/punch-timer/issues/4))
**Date:** 2026-12-18
**Depends on:** [#54](https://github.com/lespelos/punch-timer/issues/54) App-wide settings — merged (`AppSettings.hapticsEnabled` / `keepScreenOnEnabled` already persist; this issue wires them to live behavior and adds the TTS toggle next to them).

## Goal

Make the three app-wide preferences from #54 actually do something during a workout: keep the screen awake, vibrate on phase transitions, and optionally announce phases aloud — all driven off the same `WorkoutStateRepository` events cue sounds and music control already consume.

## Design decisions

- **TTS gets its own dedicated toggle** (`AppSettings.ttsEnabled`, default **off**), rather than sharing the haptics or screen-on toggle. The issue left this open; the three behaviors are independently useful (a user may want vibration but no voice in a gym, or voice but no vibration) and TTS is the only intrusive one, so it is opt-in. Shown as "Announce rounds aloud" in `AppSettingsScreen`, same `SettingsSwitchRow` shape as the others. Persisted in the existing `app_settings` DataStore via `updateTtsEnabled` (one-update-function-per-field, per #40).
- **Keep-screen-on lives in the UI layer, haptics + TTS live in a service-side singleton.** Keep-screen-on is a window property, so it follows the Timer screen's composition (`View.keepScreenOn`, which sets `FLAG_KEEP_SCREEN_ON` on the window), and is released automatically when the screen leaves composition — it can never outlive the workout screen. Haptics and TTS must work with the screen off (the whole point of the foreground service), so they cannot live in a composable.
- **`WorkoutFeedback`** (`core/feedback`) is a self-starting `@Singleton` exactly like `CueSoundPlayer`/`MediaKeyMusicController`/`CallPauseCoordinator`: injected into `WorkoutService` (never referenced), which is what makes Hilt construct it and subscribe it to `WorkoutStateRepository`. It is JVM-testable because Android access goes through two small interfaces with fakes in tests, the project's standing pattern:
  - `HapticsAdapter.vibrate(HapticEffect)` — `PHASE_CHANGE` (double pulse) / `WARNING` (single short tick).
  - `SpeechAdapter.speak(Announcement)` — `Announcement` is a sealed language-independent value (`Round(n)`, `Rest`); the Android adapter maps it to string resources (`tts_announce_round`, `tts_announce_rest`), so wording stays localizable and `WorkoutFeedback` needs no `Context`.

## Behavior

| Event | Haptics (if `hapticsEnabled`) | TTS (if `ttsEnabled`) |
|---|---|---|
| Phase change into WORK | `PHASE_CHANGE` | "Round N" |
| Phase change into REST | `PHASE_CHANGE` | "Rest" |
| Warning offset reached | `WARNING` | — |
| Workout start, first phase is WORK (prep disabled) | `PHASE_CHANGE` | "Round 1" |
| Workout start, first phase is PREP | — | — |
| Skip | same as a natural phase change | same |
| Finished | — | — |

The engine suppresses `PhaseChanged` for a workout's first phase (`advanceToNextPhase(isInitial = true)`), so with prep disabled the opening WORK phase is detected from the `Idle/Finished → Running` state transition instead — the same technique `MediaKeyMusicController.handleState` uses. Events and state are merged into one collected flow so the `previousState` tracking is serialized by construction. The round for "Round N" comes from `repository.state` (the engine publishes the new `Running` state before emitting `PhaseChanged`).

Keep-screen-on: while the Timer screen is showing a started workout (`!isStarting`) and `keepScreenOnEnabled` is true. It stays on while the workout is paused (the user is looking at it); it is released on stop/finish/navigation away. `TimerViewModel` mirrors `AppSettings.keepScreenOnEnabled` into `TimerUiState.keepScreenOn` so toggling the setting while a workout is running (e.g. from the notification → settings) takes effect live.

## Android glue

- `AndroidHapticsAdapter`: `VibratorManager.defaultVibrator` on API 31+, `Vibrator` below; `VibrationEffect.createWaveform`/`createOneShot` (API 26+, no deprecated `vibrate(long)`). New normal permission `VIBRATE` (no runtime prompt).
- `AndroidSpeechAdapter`: `TextToSpeech` created lazily on the first announcement, so users who never enable TTS never bind a TTS engine. Initialization is async; an announcement requested before ready is held (latest only — an older one is stale) and spoken once ready. New announcements flush any in progress (`QUEUE_FLUSH`) so a skipped phase never queues behind a stale one. Language is pinned to English because the only string resources are English; switch to the resolved resource locale when translations are added. Needs a `<queries>` entry for `android.intent.action.TTS_SERVICE` (package visibility, Android 11+).
- Neither adapter has a fake seam around the OS service, so — same precedent as `AndroidSoundPoolAdapter`/`WorkoutWakeLock` — they are verified on-device, not unit-tested.

## Testing

- `WorkoutFeedbackTest` (new, real `WorkoutStateRepository` + `TestClock`, fake adapters): defaults vibrate on every phase change and don't speak; warning offset → `WARNING`; haptics off → silent; TTS on → `Round(1)`, `Rest`, `Round(2)` and never the initial prep; the two toggles are independent; skip behaves like a natural phase change; prep disabled still gives the first WORK phase feedback.
- `SettingsRepositoryTest`: `ttsEnabled` default + persistence across a fresh DataStore, and added to the all-fields round-trip.
- `AppSettingsViewModelTest`: TTS toggle write-through.
- `TimerViewModelTest`: `keepScreenOn` follows the setting live.
- No instrumented Compose UI tests — standing deferral (no CI emulator step, 4 GB dev machine).

## Out of scope / known limitations

- **TTS does not duck the user's music itself.** Ducking is owned by `MediaKeyMusicController` and is triggered by the cue sound (gated on `cueSoundsEnabled`); an announcement coincides with the phase-change cue, so it is ducked when cues + ducking are on, but with cue sounds off the voice plays over full-volume music. Giving TTS its own focus request would expand #41's shipped interface; revisit if dogfooding finds it a problem.
- No "Workout complete" announcement or end-of-workout haptic (the issue lists only phase transitions and the warning offset); trivial to add later as another `WorkoutFeedback` branch on `TimerEvent.Finished`.
- No per-effect haptic intensity setting; no translated TTS strings (English only, like the rest of the app).
- Haptic/TTS behavior with the screen locked and under Doze needs on-device confirmation (listed in the PR's verification checklist) — the foreground service should keep both permitted.

## Decision log entry (to be added to `docs/MASTER_PLAN.md` in the same PR)

See the 2026-12-18 row in the master plan.
