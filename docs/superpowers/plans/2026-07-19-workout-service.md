# WorkoutService — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Host `TimerEngine` in a real Android foreground service (`WorkoutService`) with a live, throttled notification, and a minimal debug screen to drive it — Phase 2.3 / issue #15.

**Architecture:** `WorkoutService` is the sole caller of `WorkoutStateRepository`'s control methods. It reacts to `Intent` actions (`START`/`PAUSE`/`RESUME`/`STOP`), collects `repository.state` to keep a throttled notification current, and injects `CueSoundPlayer` purely to instantiate it (nothing does today). A pure `WorkoutState → NotificationContent` mapping plus a small stateful `NotificationThrottle` keep notification-building testable without Android. `MainActivity` becomes a throwaway debug screen: number fields, Start/Pause-Resume/Stop buttons sending `Intent`s to the service, and a live state readout collected directly from `WorkoutStateRepository`.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), Hilt, kotlinx.coroutines (`Mutex`, `StateFlow`), `androidx.core.app.NotificationCompat`.

## Global Constraints

- No process-death state restore in this issue — `START_STICKY` only; a null-`Intent` restart (service recreated by the OS after a process kill) must `stopSelf()` immediately without crashing. Full resume is Phase 4.
- `TimerEngine`'s `pause`/`resume`/`skip`/`stop` (and `WorkoutStateRepository`'s mirrors, plus `WorkoutStateRepository.start`) become `suspend`, serialized via `kotlinx.coroutines.sync.Mutex` — not a hardcoded dispatcher, to preserve `runTest` virtual-time determinism in the existing test suites.
- Notification updates throttle to at most 1/second via content-equality, not a separate timer.
- No `POST_NOTIFICATIONS` runtime permission request (Phase 4) — the service must run correctly even if the notification is silently suppressed by the OS.
- `MusicController`/ducking wiring is explicitly out of scope (Phase 3).
- English identifiers/strings/commits; Conventional Commits (`feat:`, `test:`, `docs:`, …); run `./gradlew ktlintCheck detekt testDebugUnitTest` before each commit that touches source.
- Package layout: `service/WorkoutService.kt`, `service/WorkoutNotification.kt`; `MainActivity.kt` at the app root package — per the design spec.

---

## Task 1: `TimerEngine` — serialize control methods with the tick loop via Mutex

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngine.kt`
- Test (no changes expected, used to verify no regression): `app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngineTest.kt`

**Interfaces:**
- Consumes: `kotlinx.coroutines.sync.Mutex` (new import), existing `Clock`, `WorkoutConfig`, `WorkoutState`, `TimerEvent`, `Phase`.
- Produces: `suspend fun pause()`, `suspend fun resume()`, `suspend fun skip()`, `suspend fun stop()` (previously non-`suspend`). `fun start()` is unchanged (still non-`suspend` — it only runs before any tick job exists, so there's nothing to race).

This is a thread-safety hardening fix flagged in the risk register during #14, not a behavior change — a genuine data race can't be deterministically reproduced under the single-threaded `runTest` scheduler the existing tests use, so there's no meaningful "write a failing test first" step here. Instead: apply the fix, then re-run the full existing `TimerEngineTest` suite (18 tests) to confirm zero regressions — that suite is the safety net.

- [ ] **Step 1: Replace the full file with the Mutex-protected version**

```kotlin
package io.github.lespelos.punchtimer.core.timer

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val DEFAULT_TICK_INTERVAL_MS = 200L
private const val EVENTS_BUFFER_CAPACITY = 8

class TimerEngine(
    private val config: WorkoutConfig,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val tickIntervalMs: Long = DEFAULT_TICK_INTERVAL_MS,
) {
    private val _state = MutableStateFlow<WorkoutState>(WorkoutState.Idle)
    val state: StateFlow<WorkoutState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<TimerEvent>(extraBufferCapacity = EVENTS_BUFFER_CAPACITY)
    val events: SharedFlow<TimerEvent> = _events.asSharedFlow()

    // Guards every mutation below (phaseSequence/phaseIndex/phaseAnchorMs/tickJob/_state), both from
    // the tick loop's own coroutine and from pause/resume/skip/stop called by an external caller
    // (WorkoutService) on a possibly different thread of the same multi-threaded scope. Not reentrant:
    // advanceToNextPhase() must never itself acquire this lock, since both the tick loop and skip()
    // call it while already holding it.
    private val mutex = Mutex()

    private data class PhaseSpec(val phase: Phase, val round: Int, val durationMs: Long)

    private var phaseSequence: List<PhaseSpec> = emptyList()
    private var phaseIndex = -1
    private var phaseAnchorMs = 0L
    private var tickJob: Job? = null
    private var warningFiredThisPhase = false

    fun start() {
        if (_state.value != WorkoutState.Idle) return
        phaseSequence = buildPhaseSequence(config)
        phaseIndex = -1
        advanceToNextPhase(isInitial = true)
    }

    suspend fun pause() =
        mutex.withLock {
            val current = _state.value as? WorkoutState.Running ?: return@withLock
            if (current.isPaused) return@withLock
            tickJob?.cancel()
            tickJob = null
            _state.value = current.copy(isPaused = true)
        }

    suspend fun resume() =
        mutex.withLock {
            val current = _state.value as? WorkoutState.Running ?: return@withLock
            if (!current.isPaused) return@withLock
            val spec = phaseSequence[phaseIndex]
            phaseAnchorMs = clock.elapsedRealtimeMs() - (spec.durationMs - current.remainingMs)
            _state.value = current.copy(isPaused = false)
            startTicking()
        }

    suspend fun skip() =
        mutex.withLock {
            if (_state.value !is WorkoutState.Running) return@withLock
            tickJob?.cancel()
            tickJob = null
            advanceToNextPhase(isInitial = false)
        }

    suspend fun stop() =
        mutex.withLock {
            tickJob?.cancel()
            tickJob = null
            phaseSequence = emptyList()
            phaseIndex = -1
            _state.value = WorkoutState.Idle
        }

    private fun buildPhaseSequence(config: WorkoutConfig): List<PhaseSpec> {
        val specs = mutableListOf<PhaseSpec>()
        if (config.prepDurationMs > 0) {
            specs += PhaseSpec(Phase.PREP, round = 0, durationMs = config.prepDurationMs)
        }
        for (round in 1..config.rounds) {
            specs += PhaseSpec(Phase.WORK, round, config.workDurationMs)
            if (round < config.rounds && config.restDurationMs > 0) {
                specs += PhaseSpec(Phase.REST, round, config.restDurationMs)
            }
        }
        return specs
    }

    // Never acquires `mutex` itself — always called from within a block that already holds it
    // (the tick loop, or skip()). Acquiring it here would self-deadlock (Mutex is not reentrant).
    private fun advanceToNextPhase(isInitial: Boolean) {
        phaseIndex++
        val next = phaseSequence.getOrNull(phaseIndex)
        if (next == null) {
            _state.value = WorkoutState.Finished
            _events.tryEmit(TimerEvent.Finished)
            return
        }
        warningFiredThisPhase = false
        phaseAnchorMs = clock.elapsedRealtimeMs()
        _state.value =
            WorkoutState.Running(
                phase = next.phase,
                round = next.round,
                totalRounds = config.rounds,
                remainingMs = next.durationMs,
                isPaused = false,
            )
        if (!isInitial) {
            _events.tryEmit(TimerEvent.PhaseChanged(next.phase))
        }
        startTicking()
    }

    private fun startTicking() {
        tickJob =
            scope.launch {
                while (true) {
                    var finished = false
                    mutex.withLock {
                        val spec = phaseSequence[phaseIndex]
                        val elapsed = clock.elapsedRealtimeMs() - phaseAnchorMs
                        val remaining = spec.durationMs - elapsed
                        if (remaining <= 0) {
                            advanceToNextPhase(isInitial = false)
                            finished = true
                            return@withLock
                        }
                        _state.value = (_state.value as WorkoutState.Running).copy(remainingMs = remaining)
                        // The remaining <= 0 check above always transitions to the next phase first, so a
                        // warningOffsetMs of 0 (numerically "at the very end") is never evaluated here and
                        // never fires. This is intentional; several tests rely on it.
                        if (!warningFiredThisPhase && remaining <= config.warningOffsetMs) {
                            warningFiredThisPhase = true
                            _events.tryEmit(TimerEvent.WarningReached)
                        }
                    }
                    if (finished) return@launch
                    delay(tickIntervalMs)
                }
            }
    }
}
```

- [ ] **Step 2: Run the existing TimerEngine test suite**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.TimerEngineTest"`
Expected: `BUILD SUCCESSFUL`, all 18 tests pass unchanged. The test file itself needs no edits — every `engine.pause()`/`.resume()`/`.skip()`/`.stop()` call site already sits inside a `runTest { ... }` suspend lambda, so it compiles as a direct suspend call with no `launch`/`runCurrent` wrapper needed, and since the `Mutex` is uncontended at every one of those call sites (the tick coroutine is always parked in `delay()`, never mid-`withLock`, when the test thread calls a control method), each call still completes synchronously — identical timing to before.

- [ ] **Step 3: Static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngine.kt
git commit -m "fix: serialize TimerEngine control methods with the tick loop via Mutex

Resolves the concurrency risk flagged during #14: pause/resume/skip/stop
could race the tick loop's field mutation once a real concurrent caller
(WorkoutService, #15) exists. A Mutex is dispatcher-agnostic, so the
existing runTest-based virtual-time tests need no changes."
```

---

## Task 2: `WorkoutStateRepository` — mirror the suspend signatures

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/WorkoutStateRepository.kt`
- Test (no changes expected): `app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/WorkoutStateRepositoryTest.kt`

**Interfaces:**
- Consumes: `TimerEngine.pause/resume/skip/stop` (now `suspend`, from Task 1).
- Produces: `suspend fun start(config: WorkoutConfig)`, `suspend fun pause()`, `suspend fun resume()`, `suspend fun skip()`, `suspend fun stop()`. Note `start()` must become `suspend` too — it calls `stop()` internally, which is now `suspend`, even though `TimerEngine.start()` itself stayed non-`suspend`.

- [ ] **Step 1: Replace the full file**

```kotlin
package io.github.lespelos.punchtimer.core.data

import io.github.lespelos.punchtimer.core.timer.Clock
import io.github.lespelos.punchtimer.core.timer.TimerEngine
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val EVENTS_BUFFER_CAPACITY = 8

/** Single owner of a [TimerEngine] instance across the app: creates a fresh engine per
 *  [start] call and relays the engine's `state`/`events` flows into its own. Every other
 *  component (cue player, UI, foreground service) observes this repository, never a
 *  [TimerEngine] directly. */
@Singleton
class WorkoutStateRepository
    @Inject
    constructor(
        private val clock: Clock,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val _state = MutableStateFlow<WorkoutState>(WorkoutState.Idle)
        val state: StateFlow<WorkoutState> = _state.asStateFlow()

        private val _events = MutableSharedFlow<TimerEvent>(extraBufferCapacity = EVENTS_BUFFER_CAPACITY)
        val events: SharedFlow<TimerEvent> = _events.asSharedFlow()

        private var engine: TimerEngine? = null
        private var relayJob: Job? = null

        suspend fun start(config: WorkoutConfig) {
            stop()
            val newEngine = TimerEngine(config, clock, scope)
            engine = newEngine
            relayJob =
                scope.launch {
                    launch { newEngine.state.collect { _state.value = it } }
                    newEngine.events.collect { _events.tryEmit(it) }
                }
            newEngine.start()
        }

        // These three delegate to a synchronous engine call, then immediately mirror the engine's
        // resulting state into `_state`. The relay job (above) also mirrors it, but only once the
        // scope's dispatcher next runs — which callers observing `state.value` right after a control
        // call should not have to wait for.
        suspend fun pause() =
            engine?.let {
                it.pause()
                _state.value = it.state.value
            } ?: Unit

        suspend fun resume() =
            engine?.let {
                it.resume()
                _state.value = it.state.value
            } ?: Unit

        suspend fun skip() =
            engine?.let {
                it.skip()
                _state.value = it.state.value
            } ?: Unit

        suspend fun stop() {
            relayJob?.cancel()
            relayJob = null
            engine?.stop()
            engine = null
            _state.value = WorkoutState.Idle
        }
    }
```

- [ ] **Step 2: Run the existing WorkoutStateRepository test suite**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.WorkoutStateRepositoryTest"`
Expected: `BUILD SUCCESSFUL`, all 6 tests pass unchanged (same reasoning as Task 1 — every call site is already inside a `runTest` suspend lambda).

- [ ] **Step 3: Run the full unit test suite plus static analysis**

Run: `./gradlew ktlintCheck detekt testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/WorkoutStateRepository.kt
git commit -m "fix: make WorkoutStateRepository control methods suspend

Mirrors TimerEngine's new suspend signatures. start() must become
suspend too since it calls stop() internally."
```

---

## Task 3: `WorkoutNotification.kt` — pure content mapping, throttle, and Android notification builder

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutNotification.kt`
- Create: `app/src/test/kotlin/io/github/lespelos/punchtimer/service/WorkoutNotificationTest.kt`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
- Consumes: `io.github.lespelos.punchtimer.core.timer.WorkoutState`, `Phase`, `formatDuration()` (from `TimeFormat.kt`). References `WorkoutService.ACTION_PAUSE/ACTION_RESUME/ACTION_STOP` (defined in Task 4) inside `buildWorkoutNotification` — this file and `WorkoutService.kt` are mutually referencing by design (the notification is the service's UI surface). Written now; will compile once Task 4 adds those constants (both files sit in the same `service` package and get committed together conceptually, but Task 4 is what makes this file build — that's fine, this repo's `main` branch requirement is "CI green before merge", not "every intermediate commit compiles in isolation").
- Produces: `data class NotificationContent(phase: Phase, round: Int, totalRounds: Int, seconds: Int, isPaused: Boolean)`, `fun WorkoutState.toNotificationContent(): NotificationContent?`, `class NotificationThrottle { fun accept(content: NotificationContent?): NotificationContent?; fun reset() }`, `const val WORKOUT_NOTIFICATION_ID: Int`, `fun ensureWorkoutNotificationChannel(context: Context)`, `fun buildWorkoutNotification(context: Context, content: NotificationContent): Notification`.

### Part A: pure content mapping + throttle (TDD)

- [ ] **Step 1: Write the failing tests**

Create `app/src/test/kotlin/io/github/lespelos/punchtimer/service/WorkoutNotificationTest.kt`:

```kotlin
package io.github.lespelos.punchtimer.service

import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkoutNotificationTest {
    @Test
    fun `Running maps to matching NotificationContent`() {
        val state =
            WorkoutState.Running(
                phase = Phase.WORK,
                round = 3,
                totalRounds = 12,
                remainingMs = 45_000,
                isPaused = false,
            )

        assertEquals(
            NotificationContent(phase = Phase.WORK, round = 3, totalRounds = 12, seconds = 45, isPaused = false),
            state.toNotificationContent(),
        )
    }

    @Test
    fun `Idle maps to null`() {
        assertNull(WorkoutState.Idle.toNotificationContent())
    }

    @Test
    fun `Finished maps to null`() {
        assertNull(WorkoutState.Finished.toNotificationContent())
    }

    @Test
    fun `remainingMs rounds up to whole seconds`() {
        fun secondsFor(remainingMs: Long) =
            WorkoutState.Running(Phase.WORK, 1, 1, remainingMs, isPaused = false).toNotificationContent()!!.seconds

        assertEquals(1, secondsFor(1))
        assertEquals(1, secondsFor(1_000))
        assertEquals(2, secondsFor(1_001))
    }

    @Test
    fun `throttle passes the first content through`() {
        val throttle = NotificationThrottle()
        val content = NotificationContent(Phase.WORK, 1, 1, seconds = 10, isPaused = false)

        assertEquals(content, throttle.accept(content))
    }

    @Test
    fun `throttle suppresses an identical repeat`() {
        val throttle = NotificationThrottle()
        val content = NotificationContent(Phase.WORK, 1, 1, seconds = 10, isPaused = false)

        throttle.accept(content)

        assertNull(throttle.accept(content))
    }

    @Test
    fun `throttle passes a changed second value through`() {
        val throttle = NotificationThrottle()
        throttle.accept(NotificationContent(Phase.WORK, 1, 1, seconds = 10, isPaused = false))

        val next = NotificationContent(Phase.WORK, 1, 1, seconds = 9, isPaused = false)

        assertEquals(next, throttle.accept(next))
    }

    @Test
    fun `throttle passes null through without touching last-seen content`() {
        val throttle = NotificationThrottle()
        val content = NotificationContent(Phase.WORK, 1, 1, seconds = 10, isPaused = false)
        throttle.accept(content)

        assertNull(throttle.accept(null))
        assertNull(throttle.accept(content)) // still suppressed - null did not reset `last`
    }

    @Test
    fun `reset makes the next content pass through even if identical to the last one shown`() {
        val throttle = NotificationThrottle()
        val content = NotificationContent(Phase.WORK, 1, 1, seconds = 10, isPaused = false)
        throttle.accept(content)

        throttle.reset()

        assertEquals(content, throttle.accept(content))
    }
}
```

- [ ] **Step 2: Run the tests to verify they fail to compile (the production types don't exist yet)**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.service.WorkoutNotificationTest"`
Expected: FAIL — compilation error, `Unresolved reference: NotificationContent` (and `toNotificationContent`, `NotificationThrottle`).

- [ ] **Step 3: Create the file with the pure Kotlin half**

Create `app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutNotification.kt`:

```kotlin
package io.github.lespelos.punchtimer.service

import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import kotlin.math.ceil

private const val MS_PER_SECOND = 1_000.0

data class NotificationContent(
    val phase: Phase,
    val round: Int,
    val totalRounds: Int,
    val seconds: Int,
    val isPaused: Boolean,
)

fun WorkoutState.toNotificationContent(): NotificationContent? =
    (this as? WorkoutState.Running)?.let {
        NotificationContent(
            phase = it.phase,
            round = it.round,
            totalRounds = it.totalRounds,
            seconds = ceil(it.remainingMs / MS_PER_SECOND).toInt(),
            isPaused = it.isPaused,
        )
    }

/** Suppresses repeat notification updates whose content is unchanged from the last one shown —
 *  this equality check is the "at most 1/second" throttle: [NotificationContent.seconds] only
 *  changes once a second, so unchanged content means nothing worth re-displaying happened. */
class NotificationThrottle {
    private var last: NotificationContent? = null

    fun accept(content: NotificationContent?): NotificationContent? {
        if (content == null || content == last) return null
        last = content
        return content
    }

    fun reset() {
        last = null
    }
}
```

- [ ] **Step 4: Run the tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.service.WorkoutNotificationTest"`
Expected: `BUILD SUCCESSFUL`, 8 tests pass.

- [ ] **Step 5: Commit the pure half**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutNotification.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/service/WorkoutNotificationTest.kt
git commit -m "feat: add WorkoutState -> NotificationContent mapping and throttle

Pure Kotlin, no Android imports, fully unit-tested. The Android-facing
notification builder is added in the next commit."
```

### Part B: Android notification builder (not unit-tested — thin glue, verified on-device in #16)

- [ ] **Step 1: Add the notification strings**

Modify `app/src/main/res/values/strings.xml` — add these four lines before the closing `</resources>`:

```xml
  <string name="workout_notification_channel_name">Workout timer</string>
  <string name="workout_notification_title">%1$s · Round %2$d/%3$d</string>
  <string name="workout_notification_pause">Pause</string>
  <string name="workout_notification_resume">Resume</string>
  <string name="workout_notification_stop">Stop</string>
```

- [ ] **Step 2: Append the Android-facing builder to `WorkoutNotification.kt`**

Replace the file's import block (the existing two `io.github...`/`kotlin.math.ceil` imports plus the new Android ones, in ktlint's required ASCII order — uppercase sorts before lowercase, so `R` sorts before `core.timer.*`):

```kotlin
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.core.timer.formatDuration
import kotlin.math.ceil
```

Add this constant next to `MS_PER_SECOND`:

```kotlin
const val WORKOUT_NOTIFICATION_ID = 1
private const val WORKOUT_CHANNEL_ID = "workout"
private const val PENDING_INTENT_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
```

Append these functions at the end of the file:

```kotlin
fun ensureWorkoutNotificationChannel(context: Context) {
    val channel =
        NotificationChannel(
            WORKOUT_CHANNEL_ID,
            context.getString(R.string.workout_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
    context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
}

fun buildWorkoutNotification(context: Context, content: NotificationContent): Notification {
    val pauseResumeAction =
        if (content.isPaused) {
            NotificationCompat.Action(
                0,
                context.getString(R.string.workout_notification_resume),
                servicePendingIntent(context, WorkoutService.ACTION_RESUME),
            )
        } else {
            NotificationCompat.Action(
                0,
                context.getString(R.string.workout_notification_pause),
                servicePendingIntent(context, WorkoutService.ACTION_PAUSE),
            )
        }
    val stopAction =
        NotificationCompat.Action(
            0,
            context.getString(R.string.workout_notification_stop),
            servicePendingIntent(context, WorkoutService.ACTION_STOP),
        )

    return NotificationCompat.Builder(context, WORKOUT_CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setContentTitle(
            context.getString(R.string.workout_notification_title, content.phase.name, content.round, content.totalRounds),
        )
        .setContentText(formatDuration(content.seconds))
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .addAction(pauseResumeAction)
        .addAction(stopAction)
        .build()
}

private fun servicePendingIntent(context: Context, action: String): PendingIntent {
    val intent = Intent(context, WorkoutService::class.java).setAction(action)
    return PendingIntent.getService(context, action.hashCode(), intent, PENDING_INTENT_FLAGS)
}
```

This references `WorkoutService.ACTION_PAUSE/ACTION_RESUME/ACTION_STOP`, which don't exist until Task 4 — the module will not compile until Task 4's commit lands. That's expected; do not run a build-wide verification step here, only proceed to Task 4.

- [ ] **Step 3: Stage the changes (commit happens at the end of Task 4, once the module compiles again)**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutNotification.kt \
        app/src/main/res/values/strings.xml
```

---

## Task 4: `WorkoutService.kt` — the foreground service, manifest, and permissions

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutService.kt`
- Modify: `app/src/main/AndroidManifest.xml`

**Interfaces:**
- Consumes: `WorkoutStateRepository` (Task 2, `suspend fun start/pause/resume/stop`), `CueSoundPlayer` (existing, injected only to instantiate it), `WorkoutConfig` (existing), `WorkoutState` (existing), everything from `WorkoutNotification.kt` (Task 3: `NotificationContent`, `NotificationThrottle`, `WORKOUT_NOTIFICATION_ID`, `ensureWorkoutNotificationChannel`, `buildWorkoutNotification`, `toNotificationContent()`).
- Produces: `class WorkoutService : Service()` with `companion object { const val ACTION_START, ACTION_PAUSE, ACTION_RESUME, ACTION_STOP, EXTRA_ROUNDS, EXTRA_PREP_SECONDS, EXTRA_WORK_SECONDS, EXTRA_REST_SECONDS }` — these are what `WorkoutNotification.kt` (Task 3) and `MainActivity.kt` (Task 5) reference.

- [ ] **Step 1: Create the service**

Create `app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutService.kt`:

```kotlin
package io.github.lespelos.punchtimer.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.AndroidEntryPoint
import io.github.lespelos.punchtimer.core.audio.CueSoundPlayer
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val MS_PER_SECOND = 1_000L
private const val DEFAULT_ROUNDS = 1
private const val DEFAULT_PREP_SECONDS = 10
private const val DEFAULT_WORK_SECONDS = 180
private const val DEFAULT_REST_SECONDS = 60

@AndroidEntryPoint
class WorkoutService : Service() {
    @Inject
    lateinit var repository: WorkoutStateRepository

    // Never referenced directly below - injecting it is what makes Hilt construct this singleton,
    // which is what subscribes it (in its own init block) to repository.events. Nothing else in
    // the app injects CueSoundPlayer, so without this field cues would never play.
    @Inject
    lateinit var cuePlayer: CueSoundPlayer

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val throttle = NotificationThrottle()
    private var isForeground = false

    override fun onCreate() {
        super.onCreate()
        ensureWorkoutNotificationChannel(this)
        serviceScope.launch {
            repository.state.collect { state -> handleState(state) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            // OS restarted us after a process kill (START_STICKY). There is no workout to
            // restore in this issue's scope (Phase 4 owns process-death restore) - self-stop
            // rather than risk a ForegroundServiceDidNotStartInTimeException from lingering
            // without ever calling startForeground().
            stopSelf()
            return START_STICKY
        }
        when (intent.action) {
            ACTION_START -> handleStart(intent)
            ACTION_PAUSE -> serviceScope.launch { repository.pause() }
            ACTION_RESUME -> serviceScope.launch { repository.resume() }
            ACTION_STOP -> serviceScope.launch { repository.stop(); stopForegroundAndSelf() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun handleStart(intent: Intent) {
        val config =
            WorkoutConfig(
                rounds = intent.getIntExtra(EXTRA_ROUNDS, DEFAULT_ROUNDS),
                prepDurationMs = intent.getIntExtra(EXTRA_PREP_SECONDS, DEFAULT_PREP_SECONDS) * MS_PER_SECOND,
                workDurationMs = intent.getIntExtra(EXTRA_WORK_SECONDS, DEFAULT_WORK_SECONDS) * MS_PER_SECOND,
                restDurationMs = intent.getIntExtra(EXTRA_REST_SECONDS, DEFAULT_REST_SECONDS) * MS_PER_SECOND,
            )
        serviceScope.launch { repository.start(config) }
    }

    private fun handleState(state: WorkoutState) {
        when (state) {
            is WorkoutState.Running -> {
                val content = throttle.accept(state.toNotificationContent()) ?: return
                val notification = buildWorkoutNotification(this, content)
                if (!isForeground) {
                    startForeground(WORKOUT_NOTIFICATION_ID, notification)
                    isForeground = true
                } else {
                    NotificationManagerCompat.from(this).notify(WORKOUT_NOTIFICATION_ID, notification)
                }
            }
            WorkoutState.Finished -> stopForegroundAndSelf()
            WorkoutState.Idle -> Unit // explicit stop already tears the service down, above
        }
    }

    private fun stopForegroundAndSelf() {
        throttle.reset() // so a subsequent start's first content is never suppressed as "unchanged"
        if (isForeground) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForeground = false
        }
        stopSelf()
    }

    companion object {
        const val ACTION_START = "io.github.lespelos.punchtimer.action.START"
        const val ACTION_PAUSE = "io.github.lespelos.punchtimer.action.PAUSE"
        const val ACTION_RESUME = "io.github.lespelos.punchtimer.action.RESUME"
        const val ACTION_STOP = "io.github.lespelos.punchtimer.action.STOP"
        const val EXTRA_ROUNDS = "rounds"
        const val EXTRA_PREP_SECONDS = "prepSeconds"
        const val EXTRA_WORK_SECONDS = "workSeconds"
        const val EXTRA_REST_SECONDS = "restSeconds"
    }
}
```

- [ ] **Step 2: Add manifest permissions and the service entry**

Modify `app/src/main/AndroidManifest.xml`: add these two `<uses-permission>` elements right after the opening `<manifest ...>` tag (before `<application ...>`):

```xml
  <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
  <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
```

Add the service declaration inside `<application>`, after the existing `<service android:name=".spike.SpikeNotificationListenerService" ...>` block and before the closing `</application>`:

```xml
    <service
      android:name=".service.WorkoutService"
      android:exported="false"
      android:foregroundServiceType="mediaPlayback" />
```

- [ ] **Step 3: Full build verification**

Run: `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug`
Expected: `BUILD SUCCESSFUL`. This is the first point where `WorkoutNotification.kt` (Task 3) compiles, since `WorkoutService.ACTION_*` now exist.

- [ ] **Step 4: Commit everything from Task 3 Part B and this task together**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutService.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutNotification.kt \
        app/src/main/res/values/strings.xml \
        app/src/main/AndroidManifest.xml
git commit -m "feat: add WorkoutService foreground service with live notification

Sole caller of WorkoutStateRepository's control methods; UI and
notification actions both route through it via Intents. Notification
throttles to at most 1/sec via NotificationThrottle's content-equality
check. START_STICKY only - a null-Intent restart after a process kill
self-stops rather than attempting any resume (Phase 4 scope)."
```

---

## Task 5: `MainActivity.kt` — debug screen

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/MainActivity.kt`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
- Consumes: `WorkoutStateRepository.state` (`StateFlow<WorkoutState>`, existing), `WorkoutService.ACTION_START/ACTION_PAUSE/ACTION_RESUME/ACTION_STOP` and `EXTRA_ROUNDS/EXTRA_PREP_SECONDS/EXTRA_WORK_SECONDS/EXTRA_REST_SECONDS` (Task 4), `formatDuration()` (existing).
- Produces: nothing consumed elsewhere — this is the leaf/UI layer.

- [ ] **Step 1: Add the debug-screen strings**

Modify `app/src/main/res/values/strings.xml` — add before `</resources>`:

```xml
  <string name="debug_label_rounds">Rounds</string>
  <string name="debug_label_prep">Prep (s)</string>
  <string name="debug_label_work">Work (s)</string>
  <string name="debug_label_rest">Rest (s)</string>
  <string name="debug_action_start">Start Workout</string>
  <string name="debug_action_pause">Pause</string>
  <string name="debug_action_resume">Resume</string>
  <string name="debug_action_stop">Stop</string>
```

- [ ] **Step 2: Replace `MainActivity.kt`**

`collectAsStateWithLifecycle()` needs the `androidx.lifecycle:lifecycle-runtime-compose` artifact, which isn't a project dependency yet. Rather than add a new dependency for a throwaway debug screen, this uses plain `collectAsState()` (from `androidx.compose.runtime`, already available via the Compose BOM) — the only difference is it doesn't pause collection while the app is backgrounded, which doesn't matter here.

Replace the full contents of `app/src/main/kotlin/io/github/lespelos/punchtimer/MainActivity.kt`:

```kotlin
package io.github.lespelos.punchtimer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.core.timer.formatDuration
import io.github.lespelos.punchtimer.service.WorkoutService
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var repository: WorkoutStateRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PunchTimerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    DebugWorkoutScreen(repository)
                }
            }
        }
    }
}

@Composable
private fun DebugWorkoutScreen(repository: WorkoutStateRepository) {
    val context = LocalContext.current
    val state by repository.state.collectAsState()
    var rounds by remember { mutableStateOf("12") }
    var prepSeconds by remember { mutableStateOf("10") }
    var workSeconds by remember { mutableStateOf("180") }
    var restSeconds by remember { mutableStateOf("60") }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = rounds,
            onValueChange = { rounds = it },
            label = { Text(stringResource(R.string.debug_label_rounds)) },
        )
        OutlinedTextField(
            value = prepSeconds,
            onValueChange = { prepSeconds = it },
            label = { Text(stringResource(R.string.debug_label_prep)) },
        )
        OutlinedTextField(
            value = workSeconds,
            onValueChange = { workSeconds = it },
            label = { Text(stringResource(R.string.debug_label_work)) },
        )
        OutlinedTextField(
            value = restSeconds,
            onValueChange = { restSeconds = it },
            label = { Text(stringResource(R.string.debug_label_rest)) },
        )

        Button(onClick = {
            val intent =
                Intent(context, WorkoutService::class.java).apply {
                    action = WorkoutService.ACTION_START
                    putExtra(WorkoutService.EXTRA_ROUNDS, rounds.toInt())
                    putExtra(WorkoutService.EXTRA_PREP_SECONDS, prepSeconds.toInt())
                    putExtra(WorkoutService.EXTRA_WORK_SECONDS, workSeconds.toInt())
                    putExtra(WorkoutService.EXTRA_REST_SECONDS, restSeconds.toInt())
                }
            ContextCompat.startForegroundService(context, intent)
        }) {
            Text(stringResource(R.string.debug_action_start))
        }

        val isPaused = (state as? WorkoutState.Running)?.isPaused == true
        Button(onClick = {
            val action = if (isPaused) WorkoutService.ACTION_RESUME else WorkoutService.ACTION_PAUSE
            context.startService(Intent(context, WorkoutService::class.java).setAction(action))
        }) {
            Text(stringResource(if (isPaused) R.string.debug_action_resume else R.string.debug_action_pause))
        }

        Button(onClick = {
            context.startService(Intent(context, WorkoutService::class.java).setAction(WorkoutService.ACTION_STOP))
        }) {
            Text(stringResource(R.string.debug_action_stop))
        }

        Text(text = debugStateText(state))
    }
}

private fun debugStateText(state: WorkoutState): String =
    when (state) {
        WorkoutState.Idle -> "Idle"
        WorkoutState.Finished -> "Finished"
        is WorkoutState.Running -> {
            val remaining = formatDuration((state.remainingMs / MS_PER_SECOND).toInt())
            val pausedSuffix = if (state.isPaused) " (paused)" else ""
            "${state.phase} · Round ${state.round}/${state.totalRounds} · $remaining$pausedSuffix"
        }
    }

private const val MS_PER_SECOND = 1_000L
```

Note: `ACTION_START` goes through `ContextCompat.startForegroundService()` (this may be creating a brand-new service instance, which must promptly call `startForeground()` — it does, via the state collector once the relay picks up the new `Running` state). `ACTION_PAUSE`/`ACTION_RESUME`/`ACTION_STOP` use plain `context.startService()` — the service is already running and already foreground by the time these are meaningfully clickable, and plain `startService()` never triggers the "must call `startForeground()` promptly" requirement, avoiding an edge case where a stray command sent to a not-yet-running service could risk a `ForegroundServiceDidNotStartInTimeException`.

- [ ] **Step 3: Full build verification**

Run: `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/MainActivity.kt app/src/main/res/values/strings.xml
git commit -m "feat: replace placeholder MainActivity with a debug workout screen

Rounds/prep/work/rest fields, Start/Pause-Resume/Stop buttons sending
Intents to WorkoutService, live state readout from
WorkoutStateRepository.state. Throwaway UI ahead of Phase 3's real
Home screen."
```

---

## Task 6: Final verification against the spec's exit criteria

**Files:** none (verification only).

- [ ] **Step 1: Full clean build**

Run: `./gradlew clean ktlintCheck detekt testDebugUnitTest assembleDebug`
Expected: `BUILD SUCCESSFUL`. Confirms:
- `toNotificationContent()`/`NotificationThrottle` unit tests green (spec exit criterion)
- `TimerEngineTest`/`WorkoutStateRepositoryTest` still green with the `Mutex` change (spec exit criterion)
- Debug APK builds with the new service/manifest/UI

- [ ] **Step 2: Confirm the debug APK contains the service**

Run: `unzip -p app/build/outputs/apk/debug/app-debug.apk AndroidManifest.xml | strings | grep -i workoutservice || aapt2 dump xmltree app/build/outputs/apk/debug/app-debug.apk --file AndroidManifest.xml | grep -A2 WorkoutService`

(Use whichever of the two commands works in this environment — the manifest inside an APK is binary-encoded, so a plain `grep` on the raw XML source doesn't apply here; this is a sanity check that the service survived the build, not a substitute for on-device verification.)
Expected: output referencing `io.github.lespelos.punchtimer.service.WorkoutService`.

- [ ] **Step 3: Review the exit criteria list**

Open `docs/superpowers/specs/2026-07-19-workout-service-design.md`'s "Exit criteria (revised)" section and confirm each is met by what's built:
- Service starts/stops via the debug screen — manual/device check, deferred to #16
- Survives configuration changes — architectural (repository is a singleton independent of Activity lifecycle), no explicit test possible without a device/emulator, deferred to #16
- `START_STICKY` null-intent handling — implemented in `onStartCommand`, deferred to #16 for on-device confirmation
- Notification pause/resume/stop actions control the engine — implemented, deferred to #16
- `toNotificationContent()` suite green — confirmed in Step 1
- `Mutex` serialization, existing suites green — confirmed in Step 1

No code changes in this step — it's a checklist read-through, not a task. On-device confirmation of the device-dependent items is explicitly issue #16's job, not this plan's.

---

## Self-Review

**Spec coverage:** Scope boundary (no process-death restore) → `WorkoutService`'s null-intent handling in Task 4. Concurrency fix → Task 1/2. Control flow (service as sole controller) → Task 4/5 (`MainActivity` never calls `repository` control methods, only `WorkoutService` does). Notification style/cadence → Task 3 (`NotificationThrottle`, plain `NotificationCompat`, no `MediaStyle`). Manifest/permissions → Task 4. Debug screen → Task 5. Testing split (pure unit-tested, Android glue deferred to #16) → Tasks 1-3 unit tests, Tasks 4-5 build-only verification, Task 6 wrap-up. All spec sections have a task.

**Placeholder scan:** No TBD/TODO; every code block is complete, runnable code, not a sketch.

**Type consistency:** `NotificationContent(phase, round, totalRounds, seconds, isPaused)` used identically in `WorkoutNotificationTest.kt`, `WorkoutNotification.kt`, and referenced (via `toNotificationContent()`) from `WorkoutService.kt` — same field names and order throughout. `WorkoutService.ACTION_START/ACTION_PAUSE/ACTION_RESUME/ACTION_STOP` and the four `EXTRA_*` constants are defined once in Task 4 and referenced identically (same names) in Task 3's `buildWorkoutNotification` and Task 5's `MainActivity`. `NotificationThrottle.accept()`/`.reset()` signatures match between the test and both production call sites (`WorkoutNotificationTest.kt`, `WorkoutService.kt`).
