# MusicController — design spec

**Sub-issue:** [#41](https://github.com/lespelos/punch-timer/issues/41) (Phase 3.2 of epic [#3](https://github.com/lespelos/punch-timer/issues/3))
**Date:** 2026-08-01
**Depends on:** [#40](https://github.com/lespelos/punch-timer/issues/40) `SettingsRepository` — merged to `main` (`fb5aa41`)

## Goal

Ship the production `MusicController` abstraction (master plan §3) and its MVP implementation, `MediaKeyMusicController`, using the media-key-dispatch mechanism the Phase 1 spike confirmed reliable. Wired into `WorkoutService`, it auto pauses/resumes music per `MusicSettings` (#40) and ducks volume around cue playback (`CueSoundPlayer`). The Phase 1 `spike/` package is not reused directly, only its confirmed mechanism.

## Package layout

```
core/audio/
├── MusicController.kt          — new: interface
├── MediaKeyMusicController.kt  — new: impl, self-starting like CueSoundPlayer
├── MediaSessionAdapter.kt      — new: interface wrapping AudioManager
├── CueSoundPlayer.kt           — existing, untouched
└── SoundPoolAdapter.kt         — existing, untouched

di/
├── AndroidMediaSessionAdapter.kt — new: real AudioManager-backed impl
└── MusicControllerModule.kt      — new: Hilt bindings

service/
└── WorkoutService.kt — add one `@Inject lateinit var musicController: MusicController` field
```

## Public API

```kotlin
// core/audio/MusicController.kt
interface MusicController {
    fun onPhaseChange(phase: Phase)
    fun duck()
    fun unduck()
}

// core/audio/MediaSessionAdapter.kt
interface MediaSessionAdapter {
    fun dispatchMediaKey(keyCode: Int)
    fun requestDuck()
    fun abandonDuck()
}
```

`MediaSessionAdapter` is the thin AudioManager wrapper, mirroring the existing `SoundPoolAdapter` pattern so `MediaKeyMusicController` stays JVM-testable with a fake, no Robolectric. `AndroidMediaSessionAdapter` (in `di/`, matching `AndroidSoundPoolAdapter`'s location) implements it: `dispatchMediaKey` calls `AudioManager.dispatchMediaKeyEvent` with explicit `ACTION_DOWN` + `ACTION_UP`; `requestDuck`/`abandonDuck` wrap an `AudioFocusRequest` built with `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` / `USAGE_MEDIA` / `CONTENT_TYPE_MUSIC` — the same shape the Phase 1 spike (`MusicSpikeViewModel.duck()`) already proved works against Spotify and Deezer.

Pause/resume uses **explicit** `KEYCODE_MEDIA_PAUSE` / `KEYCODE_MEDIA_PLAY`, not the `PLAY_PAUSE` toggle key: `dispatchMediaKeyEvent` gives no feedback on actual player state, so a toggle risks flipping the wrong direction if internal tracking ever drifts from reality. Explicit keys are idempotent — sending PAUSE to an already-paused player is a no-op.

## Behavior: pause/resume decision

`MusicSettings` (#40) models pause behavior as two independent booleans, not a mutually-exclusive mode — both can be on, both off, or either alone. Each phase has a desired pause state:

```kotlin
private fun desiredPauseState(phase: Phase, settings: MusicSettings) = when (phase) {
    Phase.WORK -> settings.pauseDuringWork
    Phase.REST -> settings.pauseDuringRest
    Phase.PREP -> false
}
```

`onPhaseChange(phase)` compares this against an internally tracked `pausedByUs: Boolean` and sends a key only on a state transition: `PAUSE` on false→true, `PLAY` on true→false. This composes correctly for every combination without special-casing — e.g. with both toggles on, `WORK→REST` sends nothing (already paused, stays paused), and only `→PREP` (or workout end) resumes it. It also guarantees no redundant key events are ever sent.

## Behavior: ducking around cues

`duck()`/`unduck()` are unconditional — they just call the adapter. The decision of *whether* to duck lives in `MediaKeyMusicController`'s internal event handling, not inside these two methods, keeping them simple to unit-test directly.

`CueSoundPlayer` plays a cue (BIP or GONG) on the same two `TimerEvent`s: `WarningReached` and `PhaseChanged`. `SoundPool` has no completion callback, so `MediaKeyMusicController` uses a fixed-delay hold instead of a real completion signal: on either event, if `currentSettings.duckingEnabled && currentSettings.cueSoundsEnabled`, call `duck()` then schedule `unduck()` after `DUCK_HOLD_MS` (~1500ms — comfortably longer than the bip/gong assets; a tunable constant, not measured per-asset). `cueSoundsEnabled` gates this too: no point requesting audio focus to duck a cue that isn't going to play.

## Wiring

`MediaKeyMusicController` self-starts in its `init` block (same pattern as `CueSoundPlayer`), running three collectors on `@ApplicationScope`:

1. **Settings snapshot** — `settingsRepository.musicSettings` collected into `currentSettings` via `.stateIn(scope, SharingStarted.Eagerly, MusicSettings())`, so it's always synchronously readable from the other two collectors.
2. **Phase changes** — `repository.events`, on `PhaseChanged(newPhase)` calls `onPhaseChange(newPhase)`; on `PhaseChanged` or `WarningReached`, runs the ducking gate above.
3. **Workout end** — `repository.state`, whenever it becomes `Idle` or `Finished`, if `pausedByUs` is true, sends `PLAY` and clears the flag. This resumes music left paused mid-workout (e.g. stopped during REST with `pauseDuringRest` on) instead of leaving it stuck paused — matches the "auto pause/**resume**" USP framing (master plan §1).

`WorkoutService` adds one field:
```kotlin
@Inject lateinit var musicController: MusicController
```
matching the existing `cuePlayer` field's force-construction comment — injecting the field is what makes Hilt construct the singleton; nothing else references it directly. Injecting the **interface**, not `MediaKeyMusicController`, is what makes the `MusicController` abstraction (master plan §3, "day 1" decision) real: `DeezerMusicController`/`SpotifyMusicController` (Phase 9/10) swap in via the same `@Binds` slot later without touching `WorkoutService`.

## Out of scope (deferred)

- Transient audio-focus loss from other apps (calls, other media) — Phase 4 risk register item ("Audio-focus loss (calls)").
- Real-device verification (media-key reliability screen-locked/Doze, actual ducking perceptibility) — deferred to whichever issue does epic #3's dogfooding, per #41's own exit criteria.
- Any settings UI for `MusicSettings` — #44.

## Testing

`MediaKeyMusicControllerTest`, plain JUnit + `kotlinx-coroutines-test`, no Robolectric — same style as `CueSoundPlayerTest`/`FakeSoundPoolAdapter`.

- **Pause/resume matrix:** for each of the four `pauseDuringRest`×`pauseDuringWork` combinations, drive `PREP→WORK→REST→WORK` via `onPhaseChange` and assert the exact PAUSE/PLAY sequence on a `FakeMediaSessionAdapter`, including the both-true (only PREP/end resumes) and both-false (never touches playback) cases.
- **Idempotency:** repeated `onPhaseChange` calls into the same desired state send no extra key events.
- **Ducking:** `duck()`/`unduck()` call `requestDuck()`/`abandonDuck()` directly — tested standalone, independent of settings gating.
- **Gating:** drive a `WarningReached`/`PhaseChanged` event through the full controller (wired to test-double `repository`/`settingsRepository`) with `duckingEnabled=false` or `cueSoundsEnabled=false` and assert no duck call.
- **End-of-workout resume:** pause via a phase change, then drive `repository.state` to `Finished`/`Idle`; assert a trailing PLAY only when the controller was actually the one holding it paused (no spurious PLAY if nothing was paused).

## Decision log entry (to be added to `docs/MASTER_PLAN.md` in the same PR)

> `MusicController` design (#41): pause/resume modeled as a per-phase desired-state comparison against an internally tracked `pausedByUs` flag (handles `MusicSettings`' independent `pauseDuringRest`/`pauseDuringWork` booleans, including both-on/both-off, without special-casing). Ducking uses a fixed ~1500ms hold after `duck()` rather than a real cue-completion signal, since `SoundPool` (via `CueSoundPlayer`) has no completion callback — accepted as simple and sufficient for MVP over extending `CueSoundPlayer`'s already-shipped, tested API. `AudioManager` access goes through a new `MediaSessionAdapter` interface (mirrors `SoundPoolAdapter`) so `MediaKeyMusicController` stays JVM-testable with a fake, consistent with the rest of `core/` avoiding Robolectric. Controller resumes music on workout end (`Finished`/`Idle`) if it left playback paused, beyond the issue's literal phase-change scope, to match the "auto pause/resume" USP framing rather than leaving music stuck paused after a workout.
