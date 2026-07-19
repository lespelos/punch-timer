# WorkoutStateRepository + CueSoundPlayer — design spec

**Sub-issue:** [#14](https://github.com/lespelos/punch-timer/issues/14) (Phase 2.2 of epic [#2](https://github.com/lespelos/punch-timer/issues/2))
**Date:** 2026-07-19
**Depends on:** [#13](https://github.com/lespelos/punch-timer/issues/13) `TimerEngine` (merged)

## Goal

The single source of truth for workout state (`WorkoutStateRepository`), plus audio cue playback on phase transitions and the warning threshold (`CueSoundPlayer`). Both are Hilt singletons consumed later by `WorkoutService` (#15), which never touches `TimerEngine` directly.

## Package layout

```
core/data/
└── WorkoutStateRepository.kt   — owns TimerEngine lifecycle, relays state/events

core/audio/
├── Cue.kt                      — enum: GONG, BIP
└── CueSoundPlayer.kt           — SoundPool wrapper, self-starting collector on repository.events

di/
├── ApplicationScope.kt         — @Qualifier annotation
└── AppCoroutineScopeModule.kt  — @Provides @ApplicationScope CoroutineScope

res/raw/
├── gong.ogg                    — phase-change cue (to be supplied before/during implementation)
└── bip.ogg                     — warning cue (to be supplied before/during implementation)
```

No new entries needed in `gradle/libs.versions.toml` — `SoundPool` is a platform API, `CompletableDeferred` is already available via the `kotlinx-coroutines-core` dependency added in #13.

## Public API

```kotlin
@Singleton
class WorkoutStateRepository @Inject constructor(
    private val clock: Clock,
    @ApplicationScope private val scope: CoroutineScope,
) {
    val state: StateFlow<WorkoutState>
    val events: SharedFlow<TimerEvent>

    fun start(config: WorkoutConfig)
    fun pause()
    fun resume()
    fun skip()
    fun stop()
}

enum class Cue { GONG, BIP }

@Singleton
class CueSoundPlayer @Inject constructor(
    private val repository: WorkoutStateRepository,
    @ApplicationScope private val scope: CoroutineScope,
    @ApplicationContext private val context: Context,
) {
    // no public API beyond construction — self-starting, side-effect only
}
```

## Ownership & lifecycle

Both classes are `@Singleton`, constructed once in Application scope by Hilt. Neither is created or destroyed by `WorkoutService` (#15) — this is what makes them **process-death-safe in the "survives service recreation" sense**: if Android kills and restarts the foreground service while the process stays alive, the repository (and its held `TimerEngine`, and its emitted state) is untouched, because it never lived inside the service. This does **not** cover full process death (app evicted from memory) — that requires on-disk snapshotting and is explicitly deferred to Phase 4 (Robustness & polish), matching the master plan's existing "process-death restore" item there.

`WorkoutStateRepository` is the only component that ever holds a `TimerEngine` reference:

- `start(config)`: if an engine is already active, `stop()` it first (clean replace, not a crash — supports "start a new workout while one is running" once UI exists in Phase 3). Constructs a new `TimerEngine(config, clock, scope)`, launches two collector coroutines in `scope` that relay `engine.state` into the repository's own `MutableStateFlow` and `engine.events` into its own `MutableSharedFlow`, then calls `engine.start()`.
- `pause()` / `resume()` / `skip()` / `stop()`: delegate to the held engine; no-op if none is active (mirrors `TimerEngine`'s own no-op rules for out-of-state calls — no duplicate validation logic in the repository).

`@ApplicationScope` is a `CoroutineScope(SupervisorJob() + Dispatchers.Default)` provided by a Hilt module. `SupervisorJob` means a crash in one relay collector (or in `CueSoundPlayer`'s event collector) doesn't cancel the other or take down the whole application scope.

## CueSoundPlayer: preload and the SoundPool load race

`SoundPool.load()` is asynchronous — calling `play()` before the corresponding `onLoadComplete` fires is a silent no-op, which would drop the very first cue of a workout if unhandled. This is called out explicitly in the issue's exit criteria.

Design: **suspend-until-ready**, one gate for both cues.

- At construction, `CueSoundPlayer` creates a `SoundPool` and calls `load()` for `gong.ogg` and `bip.ogg`, recording the returned sound IDs against their `Cue`.
- A single `CompletableDeferred<Unit>` (`readyDeferred`) is completed once `OnLoadCompleteListener` has reported back for both loads (success or failure — a failed load still counts as "reported," see below).
- `init` launches a collector coroutine on `repository.events` in `@ApplicationScope`:
  - `TimerEvent.WarningReached` → `play(Cue.BIP)`
  - `TimerEvent.PhaseChanged` → `play(Cue.GONG)`
  - `TimerEvent.Finished` → no sound (completion feedback belongs to the notification/UI layer in #15, not a cue)
- `play(cue)` is a private suspend function: it awaits `readyDeferred`, then looks up the loaded sound ID for `cue` and calls `soundPool.play(...)` if that specific cue loaded successfully.
- Because the collector coroutine is what calls `play`, awaiting the deferred simply suspends event processing for the first cue or two — at most a few milliseconds in practice — rather than dropping the sound. No queue, no buffering: at most one event is ever in flight, so nothing is lost by suspending in place.

**Partial load failure:** if one cue's `load()` reports a non-zero status, log it and mark that cue's sound ID as absent (`null`). `readyDeferred` still completes (it only waits for *both callbacks to fire*, not for both to succeed) so the other cue isn't blocked forever. `play()` for the failed cue becomes a permanent, logged no-op; the other cue is unaffected.

## Testing

`WorkoutStateRepositoryTest` (JVM, TDD, fake `Clock` + `TestScope` as in #13):
- `start(config)` creates a working engine; `state`/`events` relay faithfully (drive a full short workout, assert repository's flows match what a directly-held `TimerEngine` would emit).
- `pause()`/`resume()`/`skip()`/`stop()` delegate correctly to the active engine.
- `start()` called while already running stops the previous engine and begins a clean new one (no leaked collectors, no duplicate emissions).
- Control methods called with no active workout are no-ops (no crash).

`CueSoundPlayerTest` (JVM, TDD, fake/wrapped `SoundPool` — no real Android audio in unit tests):
- Preload triggers `load()` for both `gong` and `bip` at construction.
- **Load-race exit criterion:** a `WarningReached`/`PhaseChanged` event delivered *before* the fake `onLoadComplete` fires still results in the corresponding `play()` call once loading completes — nothing is dropped.
- `WarningReached` → `Cue.BIP`; `PhaseChanged` → `Cue.GONG`; `Finished` → no play call.
- A failed load for one cue leaves the other cue playable and doesn't wedge `readyDeferred`.

## Out of scope (deferred to later sub-issues / phases)

- `WorkoutService` foreground-service wiring, notification, and actually observing these singletons — #15.
- Full process-kill recovery (on-disk snapshot/restore of workout state) — Phase 4, per the master plan's existing "process-death restore" item.
- `MusicController` integration (pause/resume/duck on phase change) — Phase 3.
- Final sound asset selection/licensing for `gong.ogg`/`bip.ogg` — files to be supplied before/during implementation; this spec only fixes their `res/raw` filenames and semantic mapping.
