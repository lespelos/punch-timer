# TimerEngine — design spec

**Sub-issue:** [#13](https://github.com/lespelos/punch-timer/issues/13) (Phase 2.1 of epic [#2](https://github.com/lespelos/punch-timer/issues/2))
**Date:** 2026-07-18

## Goal

A fully-tested, pure-Kotlin coroutine-driven timer state machine: `Prep → (Work → Rest) × rounds → Finished`, with pause/resume/skip/stop and a warning event at a configurable offset before phase end. No UI, no service, no Android dependency — a debug/test harness only. Consumed later by `WorkoutStateRepository` (#14) and `WorkoutService` (#15).

## Package layout

```
core/timer/
├── Clock.kt          — interface: elapsedRealtimeMs(): Long
├── Phase.kt           — enum: Prep, Work, Rest
├── WorkoutConfig.kt    — data class: rounds, prepDurationMs, workDurationMs, restDurationMs, warningOffsetMs
├── WorkoutState.kt     — sealed interface: Idle, Running(phase, round, totalRounds, remainingMs, isPaused), Finished
├── TimerEvent.kt       — sealed interface: WarningReached, PhaseChanged(newPhase), Finished
└── TimerEngine.kt      — the state machine

di/
└── RealtimeClock.kt    — Clock impl backed by SystemClock.elapsedRealtime(), provided via Hilt
```

`core/timer/` has zero Android SDK imports (verified in CI / by review) — `Clock` is an interface only. The concrete `SystemClock`-backed implementation lives in `di/`, outside the engine package, so the "no Android imports in the engine module/package" exit criterion holds literally, not just in spirit.

## Public API

```kotlin
interface Clock {
    fun elapsedRealtimeMs(): Long
}

enum class Phase { PREP, WORK, REST }

data class WorkoutConfig(
    val rounds: Int,
    val prepDurationMs: Long,
    val workDurationMs: Long,
    val restDurationMs: Long,
    val warningOffsetMs: Long = 10_000L,
)

sealed interface WorkoutState {
    data object Idle : WorkoutState
    data class Running(
        val phase: Phase,
        val round: Int,        // 1-indexed
        val totalRounds: Int,
        val remainingMs: Long,
        val isPaused: Boolean,
    ) : WorkoutState
    data object Finished : WorkoutState
}

sealed interface TimerEvent {
    data object WarningReached : TimerEvent
    data class PhaseChanged(val newPhase: Phase) : TimerEvent
    data object Finished : TimerEvent
}

class TimerEngine(
    private val config: WorkoutConfig,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val tickIntervalMs: Long = 200L,
) {
    val state: StateFlow<WorkoutState>
    val events: SharedFlow<TimerEvent>   // replay = 0, one-shot per occurrence

    fun start()
    fun pause()
    fun resume()
    fun skip()
    fun stop()
}
```

Two flows, deliberately split:
- `state: StateFlow<WorkoutState>` — continuous, ticks every `tickIntervalMs` while running; drives any live countdown display.
- `events: SharedFlow<TimerEvent>` — discrete, one-shot per occurrence; drives cue sounds (#14) and notification refresh (#15) without consumers having to edge-detect against `state`.

## Phase sequence & skipping

Built from `WorkoutConfig` at `start()`:

`Prep → Work₁ → Rest₁ → Work₂ → Rest₂ → ... → Workₙ → Finished`

- No trailing Rest after the last round. (Backlog idea added: make trailing rest configurable in a future phase — see decision log / ideas backlog.)
- Any phase whose configured duration is `0` is skipped entirely — no `Running` state, no `PhaseChanged` event for it. Applies uniformly to Prep and Rest.

## Tick loop mechanics

One coroutine `Job` per running phase, launched in the injected `scope`.

Each tick:
1. `remainingMs = phaseDurationMs - (clock.elapsedRealtimeMs() - phaseAnchorMs)`
2. Emit `Running(...)` on `state`.
3. If `remainingMs <= warningOffsetMs` and the warning hasn't fired yet this phase → emit `TimerEvent.WarningReached` (once).
4. If `remainingMs <= 0` → emit `TimerEvent.PhaseChanged(next)` (or `Finished`), advance to the next phase (or `Finished` state) and start its job.
5. Otherwise `delay(tickIntervalMs)` and repeat.

**Pause:** cancels the current phase's tick job, freezes `remainingMs` in `Running.isPaused = true`.
**Resume:** computes a fresh `phaseAnchorMs` from the frozen `remainingMs` (`phaseAnchorMs = clock.elapsedRealtimeMs() - (phaseDurationMs - remainingMs)`) and relaunches the tick job. A pause spanning the warning threshold means the warning — not yet fired — fires on the very next tick after resume (edge-triggered against `remainingMs`, not wall-clock time; pause needs no special-case warning logic).
**Skip:** cancels the current phase's job and immediately runs the same "phase ended" transition path used when `remainingMs` hits 0 (step 4 above) — skip is not a distinct code path.
**Stop:** cancels any running job, sets `state` to `Idle`. Callable from any state.

`start()` from a non-`Idle` state, or `pause()`/`resume()`/`skip()` from `Idle`/`Finished`, are no-ops.

## Testing strategy

`kotlinx-coroutines-test`'s `TestScope` / `StandardTestDispatcher` provides virtual time control. A test-only `Clock` reads `testScheduler.currentTime` directly, so `delay()` inside the engine and the test's `advanceTimeBy(...)` stay in lockstep — no separate hand-rolled fake clock needed, and no real wall-clock time spent running e.g. a 40-minute workout in a test.

New dependencies (added to `gradle/libs.versions.toml`): `kotlinx-coroutines-core` (main), `kotlinx-coroutines-test` (test).

Exhaustive cases (JVM unit tests, TDD):
- Full sequence for N rounds: correct phase order, round numbering, no trailing rest, `Finished` reached.
- Every transition emits the right `PhaseChanged` / `Finished` event exactly once.
- `WarningReached` fires exactly once per phase, at the configured offset.
- Zero-duration Prep/Rest are skipped entirely (no phantom `Running` state or events).
- Edge durations: 1 round (no Rest at all); `warningOffsetMs >= phaseDurationMs` (fires immediately); phases shorter than `tickIntervalMs`.
- `pause()` / `resume()` mid-phase: `remainingMs` freezes exactly and resumes from the same value, no drift or "catch-up."
- `pause()` spanning the warning threshold: `WarningReached` fires once, immediately after `resume()`.
- `skip()` from every phase type, including skipping the final Work phase straight to `Finished`.
- `stop()` from every state (`Idle`, mid-Prep, mid-Work, paused) always lands on `Idle`; no leaked coroutine / late emission afterward.
- No-op calls: `start()` twice; `pause()`/`resume()`/`skip()` from `Idle` or `Finished`.

## Out of scope (deferred to later sub-issues / phases)

- Any Android wiring beyond the `RealtimeClock` adapter (service, notification, DataStore persistence) — #15.
- `WorkoutStateRepository` relaying `state`/`events` — #14.
- Cue sound playback on `WarningReached`/`PhaseChanged` — #14.
- Configurable trailing rest after the final round — ideas backlog.
