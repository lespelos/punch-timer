# In-Workout Experience (keep-screen-on, haptics, TTS) Implementation Plan

**Goal:** Wire the app-wide haptics / keep-screen-on settings (#54) into live workout behavior and add an optional, separately toggled TTS announcement of rounds.

**Architecture:** `WorkoutFeedback` (`core/feedback`), a self-starting singleton injected into `WorkoutService`, collects `WorkoutStateRepository` events + state and drives `HapticsAdapter` / `SpeechAdapter` (Android impls in `di/`, fakes in tests). Keep-screen-on is a Timer-screen composable effect fed by `TimerUiState.keepScreenOn`.

**Spec:** `docs/superpowers/specs/2026-12-18-in-workout-experience-design.md`

## Global Constraints

- English everywhere; Conventional Commits; TDD for logic code (`WorkoutFeedback`, `SettingsRepository`, ViewModels). Android glue adapters verified on-device.
- `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug` must pass; 4 GB RAM machine — do not raise Gradle heap.
- Update `docs/MASTER_PLAN.md` (current-phase line, decision log, ideas backlog) in the same PR.

## Tasks

- [x] **1. `ttsEnabled` setting** — `AppSettings.ttsEnabled` (default false), `SettingsRepository.updateTtsEnabled`, tests (default, persistence, all-fields round-trip).
- [x] **2. Settings screen toggle** — `AppSettingsUiState`/`AppSettingsViewModel.onTtsChanged`, `SettingsSwitchRow` "Announce rounds aloud", strings, ViewModel test.
- [x] **3. `WorkoutFeedback` + adapters interfaces (TDD)** — `HapticEffect`, `HapticsAdapter`, `Announcement`, `SpeechAdapter`, fakes, `WorkoutFeedbackTest` (red) → `WorkoutFeedback` (green), including the prep-disabled first-phase case via the `Idle/Finished → Running` transition.
- [x] **4. Android adapters + DI** — `AndroidHapticsAdapter`, `AndroidSpeechAdapter`, `FeedbackModule`; manifest `VIBRATE` + `<queries>` TTS_SERVICE; TTS string resources; inject `WorkoutFeedback` into `WorkoutService`.
- [x] **5. Keep-screen-on** — `TimerUiState.keepScreenOn` fed from `appSettings` in `TimerViewModel` (test), `KeepScreenOnEffect` in `TimerScreen`.
- [x] **6. Docs** — spec, this plan, master plan (current phase, decision log, ideas backlog promotion).
- [ ] **7. Device verification** (user): screen stays on / releases per toggle; vibration on phase change + warning, silent when off; TTS speaks "Round N"/"Rest", silent when off; all three with the screen locked.
