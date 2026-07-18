# TimerEngine Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a fully-tested, pure-Kotlin coroutine-driven `TimerEngine` state machine (Prep → (Work → Rest) × rounds → Finished) with pause/resume/skip/stop and a configurable warning event, per [#13](https://github.com/lespelos/punch-timer/issues/13).

**Architecture:** One coroutine tick job per running phase, recomputing `remainingMs` each tick from an `elapsedRealtime`-style anchor (never counting ticks). Two public flows: a continuous `StateFlow<WorkoutState>` for live countdown display, and a one-shot `SharedFlow<TimerEvent>` for warning/phase-change/finish triggers. See `docs/superpowers/specs/2026-07-18-timer-engine-design.md` for the full design rationale.

**Tech Stack:** Kotlin 2.0.21, kotlinx-coroutines 1.9.0 (new dependency, added in Task 1), JUnit 4, `kotlinx-coroutines-test` virtual time for all engine tests.

## Global Constraints

- `app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/` must have zero Android SDK imports (verify by review — no `android.*` import in any file under this package).
- English everywhere: code, comments, commits.
- Conventional Commits (`feat:`, `fix:`, `chore:`, `test:`).
- TDD: write the failing test before the implementation, for every task that has behavior to test.
- minSdk 26 / targetSdk 35, Kotlin 2.0.21, AGP 8.7.3 — do not change toolchain versions.
- This machine has 2 GB RAM — do not raise Gradle heap settings in `gradle.properties`. First build after adding a dependency may take a while; allow it to run.
- `./gradlew ktlintCheck detekt` must pass on every commit that touches `app/src/main/kotlin` or `app/src/test/kotlin`.

---

### Task 1: Add coroutines dependency, migrate deprecated `kotlinOptions`

Two small, unrelated build-file changes bundled together because both touch `app/build.gradle.kts` and are prerequisites for every later task (the engine needs coroutines; the deprecation warning was flagged in issue #2's comments as "pick up when core/timer gets real development").

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`

**Interfaces:**
- Produces: `libs.kotlinx.coroutines.core` (main), `libs.kotlinx.coroutines.test` (test) — used by every task from Task 4 onward.

- [ ] **Step 1: Add the coroutines version and libraries to the version catalog**

In `gradle/libs.versions.toml`, add to `[versions]` (after `ktlintPlugin = "12.1.2"`):

```toml
kotlinxCoroutines = "1.9.0"
```

Add to `[libraries]` (after `junit = { group = "junit", name = "junit", version.ref = "junit" }`):

```toml
kotlinx-coroutines-core = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-core", version.ref = "kotlinxCoroutines" }
kotlinx-coroutines-test = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-test", version.ref = "kotlinxCoroutines" }
```

- [ ] **Step 2: Add the dependencies and migrate `kotlinOptions` in `app/build.gradle.kts`**

Add this import at the very top of the file, above the `plugins { ... }` block:

```kotlin
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
```

Remove this block from inside `android { ... }`:

```kotlin
    kotlinOptions {
        jvmTarget = "17"
    }
```

Add this top-level block after the closing brace of `android { ... }` and before `dependencies { ... }`:

```kotlin
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}
```

In the `dependencies { ... }` block, add:

```kotlin
    implementation(libs.kotlinx.coroutines.core)
```

right after `implementation(libs.hilt.android)` / `ksp(libs.hilt.compiler)`, and add:

```kotlin
    testImplementation(libs.kotlinx.coroutines.test)
```

right after `testImplementation(libs.junit)`.

- [ ] **Step 3: Verify the build configures and compiles**

Run: `./gradlew compileDebugKotlin`
Expected: `BUILD SUCCESSFUL` (first run after a new dependency may take several minutes on this machine — let it finish, do not raise Gradle heap settings).

- [ ] **Step 4: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts
git commit -m "chore: add kotlinx-coroutines and migrate jvmTarget to compilerOptions"
```

---

### Task 2: Fix locale-sensitive duration formatting

Deferred minor from issue #2's comments: `"%d:%02d".format(...)` uses the default locale, which renders Arabic-Indic digits on `ar` locales. `core/timer` is getting real development now, so fix it here.

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimeFormat.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TimeFormatTest.kt`

- [ ] **Step 1: Write the failing test**

Add to `TimeFormatTest.kt` (add the import `java.util.Locale` at the top alongside the existing imports):

```kotlin
    @Test
    fun `formatting is locale-independent`() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-SA"))
            assertEquals("3:00", formatDuration(180))
        } finally {
            Locale.setDefault(original)
        }
    }
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.TimeFormatTest"`
Expected: FAIL on `formatting is locale-independent` (output contains Arabic-Indic digits instead of `"3:00"`).

- [ ] **Step 3: Fix the implementation**

In `TimeFormat.kt`, add the import `java.util.Locale`, and change the return line:

```kotlin
    return "%d:%02d".format(minutes, seconds)
```

to:

```kotlin
    return String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
```

- [ ] **Step 4: Run the tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.TimeFormatTest"`
Expected: PASS (all 6 tests, including the new one).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimeFormat.kt app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TimeFormatTest.kt
git commit -m "fix: format durations with Locale.ROOT to avoid locale-sensitive digits"
```

---

### Task 3: `WorkoutConfig` with input validation

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/WorkoutConfig.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/WorkoutConfigTest.kt`

**Interfaces:**
- Produces: `WorkoutConfig(rounds: Int, prepDurationMs: Long, workDurationMs: Long, restDurationMs: Long, warningOffsetMs: Long = 10_000L)`, `WorkoutConfig.DEFAULT_WARNING_OFFSET_MS: Long` — used by `TimerEngine` (Task 5+).

- [ ] **Step 1: Write the failing tests**

Create `WorkoutConfigTest.kt`:

```kotlin
package io.github.lespelos.punchtimer.core.timer

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutConfigTest {
    @Test
    fun `default warning offset is ten seconds`() {
        val config = WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 0)
        assertEquals(10_000L, config.warningOffsetMs)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero rounds is rejected`() {
        WorkoutConfig(rounds = 0, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative prep duration is rejected`() {
        WorkoutConfig(rounds = 1, prepDurationMs = -1, workDurationMs = 1_000, restDurationMs = 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero work duration is rejected`() {
        WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 0, restDurationMs = 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative rest duration is rejected`() {
        WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = -1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative warning offset is rejected`() {
        WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 0, warningOffsetMs = -1)
    }
}
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.WorkoutConfigTest"`
Expected: FAIL (compile error — `WorkoutConfig` does not exist yet).

- [ ] **Step 3: Create the implementation**

Create `WorkoutConfig.kt`:

```kotlin
package io.github.lespelos.punchtimer.core.timer

data class WorkoutConfig(
    val rounds: Int,
    val prepDurationMs: Long,
    val workDurationMs: Long,
    val restDurationMs: Long,
    val warningOffsetMs: Long = DEFAULT_WARNING_OFFSET_MS,
) {
    init {
        require(rounds >= 1) { "rounds must be >= 1, was $rounds" }
        require(prepDurationMs >= 0) { "prepDurationMs must be >= 0, was $prepDurationMs" }
        require(workDurationMs > 0) { "workDurationMs must be > 0, was $workDurationMs" }
        require(restDurationMs >= 0) { "restDurationMs must be >= 0, was $restDurationMs" }
        require(warningOffsetMs >= 0) { "warningOffsetMs must be >= 0, was $warningOffsetMs" }
    }

    companion object {
        const val DEFAULT_WARNING_OFFSET_MS = 10_000L
    }
}
```

- [ ] **Step 4: Run the tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.WorkoutConfigTest"`
Expected: PASS (all 6 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/WorkoutConfig.kt app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/WorkoutConfigTest.kt
git commit -m "feat: add WorkoutConfig with input validation"
```

---

### Task 4: Core data types and the `TestClock` fixture

`Clock`, `Phase`, `WorkoutState`, `TimerEvent` carry no logic — they're typed data. No dedicated unit tests; correctness is exercised by `TimerEngineTest` starting in Task 5. `TestClock` is a test-only fixture used by every engine test from Task 5 onward.

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/Clock.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/Phase.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/WorkoutState.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEvent.kt`
- Create: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TestClock.kt`

**Interfaces:**
- Produces: `Clock` (fun interface, `elapsedRealtimeMs(): Long`), `Phase` (enum `PREP`/`WORK`/`REST`), `WorkoutState` (sealed: `Idle`, `Running(phase, round, totalRounds, remainingMs, isPaused)`, `Finished`), `TimerEvent` (sealed: `WarningReached`, `PhaseChanged(newPhase)`, `Finished`), `TestClock(testScope: TestScope): Clock` — all consumed by `TimerEngine` and `TimerEngineTest` from Task 5 onward.

- [ ] **Step 1: Create `Clock.kt`**

```kotlin
package io.github.lespelos.punchtimer.core.timer

fun interface Clock {
    fun elapsedRealtimeMs(): Long
}
```

- [ ] **Step 2: Create `Phase.kt`**

```kotlin
package io.github.lespelos.punchtimer.core.timer

enum class Phase { PREP, WORK, REST }
```

- [ ] **Step 3: Create `WorkoutState.kt`**

```kotlin
package io.github.lespelos.punchtimer.core.timer

sealed interface WorkoutState {
    data object Idle : WorkoutState

    data class Running(
        val phase: Phase,
        val round: Int,
        val totalRounds: Int,
        val remainingMs: Long,
        val isPaused: Boolean,
    ) : WorkoutState

    data object Finished : WorkoutState
}
```

- [ ] **Step 4: Create `TimerEvent.kt`**

```kotlin
package io.github.lespelos.punchtimer.core.timer

sealed interface TimerEvent {
    data object WarningReached : TimerEvent

    data class PhaseChanged(val newPhase: Phase) : TimerEvent

    data object Finished : TimerEvent
}
```

- [ ] **Step 5: Create the `TestClock` fixture**

```kotlin
package io.github.lespelos.punchtimer.core.timer

import kotlinx.coroutines.test.TestScope

/** Reads virtual time from a [TestScope]'s scheduler, so [kotlinx.coroutines.delay] inside
 *  the engine and a test's `advanceTimeBy` stay in lockstep without a real Thread.sleep. */
class TestClock(private val testScope: TestScope) : Clock {
    override fun elapsedRealtimeMs(): Long = testScope.testScheduler.currentTime
}
```

- [ ] **Step 6: Verify everything compiles**

Run: `./gradlew compileDebugKotlin compileDebugUnitTestKotlin`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/Clock.kt app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/Phase.kt app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/WorkoutState.kt app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEvent.kt app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TestClock.kt
git commit -m "feat: add TimerEngine core data types and TestClock fixture"
```

---

### Task 5: `TimerEngine` — phase sequencing and completion

The core state machine: builds the Prep/Work/Rest sequence from `WorkoutConfig` (skipping any zero-duration phase), runs a tick loop per phase using `Clock`, and reaches `Finished`. No warning, pause, resume, skip, or stop yet — those are added in later tasks.

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngine.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngineTest.kt`

**Interfaces:**
- Consumes: `WorkoutConfig` (Task 3), `Clock`/`Phase`/`WorkoutState`/`TimerEvent`/`TestClock` (Task 4).
- Produces: `TimerEngine(config: WorkoutConfig, clock: Clock, scope: CoroutineScope, tickIntervalMs: Long = 200L)`, `val state: StateFlow<WorkoutState>`, `val events: SharedFlow<TimerEvent>`, `fun start()` — `state`/`events` consumed by every later task's tests, `start()` consumed by Task 9's no-op test.

- [ ] **Step 1: Write the failing tests**

Create `TimerEngineTest.kt`:

```kotlin
package io.github.lespelos.punchtimer.core.timer

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerEngineTest {

    private fun runningState(state: WorkoutState): WorkoutState.Running {
        assertTrue("expected Running but was $state", state is WorkoutState.Running)
        return state as WorkoutState.Running
    }

    @Test
    fun `single round with no prep or rest runs work then finishes`() = runTest {
        val clock = TestClock(this)
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 0),
            clock = clock,
            scope = this,
        )

        engine.start()
        runCurrent()
        val initial = runningState(engine.state.value)
        assertEquals(Phase.WORK, initial.phase)
        assertEquals(1, initial.round)
        assertEquals(1, initial.totalRounds)
        assertEquals(5_000L, initial.remainingMs)

        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(WorkoutState.Finished, engine.state.value)
    }

    @Test
    fun `multi-round sequence has no trailing rest and correct round numbers`() = runTest {
        val clock = TestClock(this)
        val phases = mutableListOf<Pair<Phase, Int>>()
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 3, prepDurationMs = 1_000, workDurationMs = 2_000, restDurationMs = 1_000),
            clock = clock,
            scope = this,
        )
        val collector = launch {
            engine.state.collect { state ->
                if (state is WorkoutState.Running && phases.lastOrNull() != state.phase to state.round) {
                    phases += state.phase to state.round
                }
            }
        }

        engine.start()
        runCurrent()
        advanceTimeBy(1_000) // Prep -> Work1
        runCurrent()
        advanceTimeBy(2_000) // Work1 -> Rest1
        runCurrent()
        advanceTimeBy(1_000) // Rest1 -> Work2
        runCurrent()
        advanceTimeBy(2_000) // Work2 -> Rest2
        runCurrent()
        advanceTimeBy(1_000) // Rest2 -> Work3
        runCurrent()
        advanceTimeBy(2_000) // Work3 -> Finished
        runCurrent()

        collector.cancel()
        assertEquals(
            listOf(
                Phase.PREP to 0,
                Phase.WORK to 1,
                Phase.REST to 1,
                Phase.WORK to 2,
                Phase.REST to 2,
                Phase.WORK to 3,
            ),
            phases,
        )
        assertEquals(WorkoutState.Finished, engine.state.value)
    }

    @Test
    fun `zero duration prep and rest are skipped entirely`() = runTest {
        val clock = TestClock(this)
        val phases = mutableListOf<Pair<Phase, Int>>()
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 2, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 0),
            clock = clock,
            scope = this,
        )
        val collector = launch {
            engine.state.collect { state ->
                if (state is WorkoutState.Running && phases.lastOrNull() != state.phase to state.round) {
                    phases += state.phase to state.round
                }
            }
        }

        engine.start()
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()

        collector.cancel()
        assertEquals(listOf(Phase.WORK to 1, Phase.WORK to 2), phases)
        assertEquals(WorkoutState.Finished, engine.state.value)
    }

    @Test
    fun `PhaseChanged is not emitted for the initial phase but is emitted on every later transition`() = runTest {
        val clock = TestClock(this)
        val events = mutableListOf<TimerEvent>()
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 2, prepDurationMs = 1_000, workDurationMs = 1_000, restDurationMs = 1_000),
            clock = clock,
            scope = this,
        )
        val collector = launch { engine.events.collect { events += it } }

        engine.start()
        runCurrent()
        advanceTimeBy(1_000) // Prep -> Work1
        runCurrent()
        advanceTimeBy(1_000) // Work1 -> Rest1
        runCurrent()
        advanceTimeBy(1_000) // Rest1 -> Work2
        runCurrent()
        advanceTimeBy(1_000) // Work2 -> Finished
        runCurrent()

        collector.cancel()
        assertEquals(
            listOf(
                TimerEvent.PhaseChanged(Phase.WORK),
                TimerEvent.PhaseChanged(Phase.REST),
                TimerEvent.PhaseChanged(Phase.WORK),
                TimerEvent.Finished,
            ),
            events,
        )
    }
}
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.TimerEngineTest"`
Expected: FAIL (compile error — `TimerEngine` does not exist yet).

- [ ] **Step 3: Create the implementation**

Create `TimerEngine.kt`:

```kotlin
package io.github.lespelos.punchtimer.core.timer

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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
    val events: SharedFlow<TimerEvent> = _events

    private data class PhaseSpec(val phase: Phase, val round: Int, val durationMs: Long)

    private var phaseSequence: List<PhaseSpec> = emptyList()
    private var phaseIndex = -1
    private var phaseAnchorMs = 0L
    private var tickJob: Job? = null

    fun start() {
        if (_state.value != WorkoutState.Idle) return
        phaseSequence = buildPhaseSequence(config)
        phaseIndex = -1
        advanceToNextPhase(isInitial = true)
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

    private fun advanceToNextPhase(isInitial: Boolean) {
        phaseIndex++
        val next = phaseSequence.getOrNull(phaseIndex)
        if (next == null) {
            _state.value = WorkoutState.Finished
            _events.tryEmit(TimerEvent.Finished)
            return
        }
        phaseAnchorMs = clock.elapsedRealtimeMs()
        _state.value = WorkoutState.Running(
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
        tickJob = scope.launch {
            while (true) {
                val spec = phaseSequence[phaseIndex]
                val elapsed = clock.elapsedRealtimeMs() - phaseAnchorMs
                val remaining = spec.durationMs - elapsed
                if (remaining <= 0) {
                    advanceToNextPhase(isInitial = false)
                    return@launch
                }
                _state.value = (_state.value as WorkoutState.Running).copy(remainingMs = remaining)
                delay(tickIntervalMs)
            }
        }
    }
}
```

- [ ] **Step 4: Run the tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.TimerEngineTest"`
Expected: PASS (all 4 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngine.kt app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngineTest.kt
git commit -m "feat: implement TimerEngine phase sequencing and completion"
```

---

### Task 6: `TimerEngine` — warning event

Adds the one-shot `WarningReached` event, firing exactly once per phase when `remainingMs` first drops to or below `config.warningOffsetMs`.

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngine.kt`
- Modify: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngineTest.kt`

**Interfaces:**
- Consumes: `TimerEvent.WarningReached` (Task 4), `config.warningOffsetMs` (Task 3).

- [ ] **Step 1: Write the failing tests**

Add to `TimerEngineTest.kt` (inside the `TimerEngineTest` class, after the last existing test):

```kotlin

    @Test
    fun `warning fires exactly once per phase at the configured offset`() = runTest {
        val clock = TestClock(this)
        val events = mutableListOf<TimerEvent>()
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 0, warningOffsetMs = 1_000),
            clock = clock,
            scope = this,
        )
        val collector = launch { engine.events.collect { events += it } }

        engine.start()
        runCurrent()
        advanceTimeBy(3_800) // remaining 1200ms, not yet at the offset
        runCurrent()
        assertEquals(emptyList<TimerEvent>(), events)

        advanceTimeBy(200) // remaining 1000ms, crosses the offset
        runCurrent()
        assertEquals(listOf(TimerEvent.WarningReached), events)

        advanceTimeBy(1_000) // finish the phase
        runCurrent()
        assertEquals(listOf(TimerEvent.WarningReached, TimerEvent.Finished), events)

        collector.cancel()
    }

    @Test
    fun `warning offset greater than the phase duration fires on the first tick`() = runTest {
        val clock = TestClock(this)
        val events = mutableListOf<TimerEvent>()
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 0, warningOffsetMs = 5_000),
            clock = clock,
            scope = this,
        )
        val collector = launch { engine.events.collect { events += it } }

        engine.start()
        runCurrent()

        assertEquals(listOf(TimerEvent.WarningReached), events)
        collector.cancel()
    }
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.TimerEngineTest"`
Expected: FAIL on the two new tests (`events` stays empty — no warning is ever emitted yet).

- [ ] **Step 3: Add the warning check to `TimerEngine.kt`**

Add the field, next to the other `private var` fields:

```kotlin
    private var warningFiredThisPhase = false
```

In `advanceToNextPhase`, reset it right after the `next == null` early-return block, before `phaseAnchorMs = clock.elapsedRealtimeMs()`:

```kotlin
        warningFiredThisPhase = false
        phaseAnchorMs = clock.elapsedRealtimeMs()
```

In `startTicking`'s loop, add the warning check right after the state emission line (`_state.value = (_state.value as WorkoutState.Running).copy(remainingMs = remaining)`) and before `delay(tickIntervalMs)`:

```kotlin
                if (!warningFiredThisPhase && remaining <= config.warningOffsetMs) {
                    warningFiredThisPhase = true
                    _events.tryEmit(TimerEvent.WarningReached)
                }
```

- [ ] **Step 4: Run the tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.TimerEngineTest"`
Expected: PASS (all 6 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngine.kt app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngineTest.kt
git commit -m "feat: add TimerEngine warning event"
```

---

### Task 7: `TimerEngine` — pause and resume

Freezes `remainingMs` on `pause()`; on `resume()`, recomputes the phase anchor from the frozen value so the countdown continues without drift, regardless of how much real (virtual) time passed while paused.

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngine.kt`
- Modify: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngineTest.kt`

**Interfaces:**
- Produces: `fun pause()`, `fun resume()` — consumed by Task 9's no-op tests.

- [ ] **Step 1: Write the failing tests**

Add to `TimerEngineTest.kt`:

```kotlin

    @Test
    fun `pause freezes remainingMs and resume continues without drift`() = runTest {
        val clock = TestClock(this)
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 0),
            clock = clock,
            scope = this,
        )

        engine.start()
        runCurrent()
        advanceTimeBy(2_000)
        runCurrent()
        val beforePause = runningState(engine.state.value)
        assertEquals(3_000L, beforePause.remainingMs)

        engine.pause()
        assertTrue(runningState(engine.state.value).isPaused)

        advanceTimeBy(10_000) // virtual time passes while paused; must not affect remainingMs
        runCurrent()
        val whilePaused = runningState(engine.state.value)
        assertEquals(3_000L, whilePaused.remainingMs)
        assertTrue(whilePaused.isPaused)

        engine.resume()
        assertTrue(!runningState(engine.state.value).isPaused)

        advanceTimeBy(3_000)
        runCurrent()
        assertEquals(WorkoutState.Finished, engine.state.value)
    }

    @Test
    fun `pause and resume from Idle are no-ops`() = runTest {
        val clock = TestClock(this)
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 0),
            clock = clock,
            scope = this,
        )

        engine.pause()
        engine.resume()
        assertEquals(WorkoutState.Idle, engine.state.value)
    }
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.TimerEngineTest"`
Expected: FAIL (compile error — `pause`/`resume` do not exist yet).

- [ ] **Step 3: Add `pause()` and `resume()` to `TimerEngine.kt`**

Add these two methods right after `fun start() { ... }`:

```kotlin

    fun pause() {
        val current = _state.value as? WorkoutState.Running ?: return
        if (current.isPaused) return
        tickJob?.cancel()
        tickJob = null
        _state.value = current.copy(isPaused = true)
    }

    fun resume() {
        val current = _state.value as? WorkoutState.Running ?: return
        if (!current.isPaused) return
        val spec = phaseSequence[phaseIndex]
        phaseAnchorMs = clock.elapsedRealtimeMs() - (spec.durationMs - current.remainingMs)
        _state.value = current.copy(isPaused = false)
        startTicking()
    }
```

- [ ] **Step 4: Run the tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.TimerEngineTest"`
Expected: PASS (all 8 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngine.kt app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngineTest.kt
git commit -m "feat: add TimerEngine pause and resume"
```

---

### Task 8: `TimerEngine` — skip

`skip()` ends the current phase immediately by reusing the exact same transition path as a natural phase-end (`advanceToNextPhase`), rather than being a separate code path.

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngine.kt`
- Modify: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngineTest.kt`

**Interfaces:**
- Produces: `fun skip()` — consumed by Task 9's no-op tests.

- [ ] **Step 1: Write the failing tests**

Add to `TimerEngineTest.kt`:

```kotlin

    @Test
    fun `skip ends the current phase immediately via the normal transition path`() = runTest {
        val clock = TestClock(this)
        val events = mutableListOf<TimerEvent>()
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 2, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 3_000),
            clock = clock,
            scope = this,
        )
        val collector = launch { engine.events.collect { events += it } }

        engine.start()
        runCurrent()
        engine.skip() // Work1 -> Rest1, without waiting 5s
        runCurrent()
        val afterSkip = runningState(engine.state.value)
        assertEquals(Phase.REST, afterSkip.phase)
        assertEquals(3_000L, afterSkip.remainingMs)
        assertEquals(listOf(TimerEvent.PhaseChanged(Phase.REST)), events)

        collector.cancel()
    }

    @Test
    fun `skip on the final phase reaches Finished`() = runTest {
        val clock = TestClock(this)
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 0),
            clock = clock,
            scope = this,
        )

        engine.start()
        runCurrent()
        engine.skip()
        runCurrent()
        assertEquals(WorkoutState.Finished, engine.state.value)
    }

    @Test
    fun `skip from Idle or Finished is a no-op`() = runTest {
        val clock = TestClock(this)
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 0),
            clock = clock,
            scope = this,
        )

        engine.skip()
        assertEquals(WorkoutState.Idle, engine.state.value)

        engine.start()
        runCurrent()
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(WorkoutState.Finished, engine.state.value)

        engine.skip()
        assertEquals(WorkoutState.Finished, engine.state.value)
    }
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.TimerEngineTest"`
Expected: FAIL (compile error — `skip` does not exist yet).

- [ ] **Step 3: Add `skip()` to `TimerEngine.kt`**

Add this method right after `fun resume() { ... }`:

```kotlin

    fun skip() {
        if (_state.value !is WorkoutState.Running) return
        tickJob?.cancel()
        tickJob = null
        advanceToNextPhase(isInitial = false)
    }
```

- [ ] **Step 4: Run the tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.TimerEngineTest"`
Expected: PASS (all 11 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngine.kt app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngineTest.kt
git commit -m "feat: add TimerEngine skip"
```

---

### Task 9: `TimerEngine` — stop and remaining no-op guards

Adds `stop()` (callable from any state, always lands on `Idle`) and tests confirming every documented no-op case from the design spec.

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngine.kt`
- Modify: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngineTest.kt`

**Interfaces:**
- Produces: `fun stop()`.

- [ ] **Step 1: Write the failing tests**

Add to `TimerEngineTest.kt`:

```kotlin

    @Test
    fun `stop from a running phase returns to Idle and cancels the tick job`() = runTest {
        val clock = TestClock(this)
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 0),
            clock = clock,
            scope = this,
        )

        engine.start()
        runCurrent()
        engine.stop()
        assertEquals(WorkoutState.Idle, engine.state.value)

        advanceTimeBy(10_000) // no further state changes even though time passes
        runCurrent()
        assertEquals(WorkoutState.Idle, engine.state.value)
    }

    @Test
    fun `stop while paused returns to Idle`() = runTest {
        val clock = TestClock(this)
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 0),
            clock = clock,
            scope = this,
        )

        engine.start()
        runCurrent()
        engine.pause()
        engine.stop()
        assertEquals(WorkoutState.Idle, engine.state.value)
    }

    @Test
    fun `stop from Idle is a no-op`() = runTest {
        val clock = TestClock(this)
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 0),
            clock = clock,
            scope = this,
        )

        engine.stop()
        assertEquals(WorkoutState.Idle, engine.state.value)
    }

    @Test
    fun `calling start twice does not restart the sequence`() = runTest {
        val clock = TestClock(this)
        val engine = TimerEngine(
            config = WorkoutConfig(rounds = 2, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 1_000),
            clock = clock,
            scope = this,
        )

        engine.start()
        runCurrent()
        advanceTimeBy(1_000) // Work1 -> Rest1
        runCurrent()
        engine.start() // ignored, engine is Running not Idle
        val state = runningState(engine.state.value)
        assertEquals(Phase.REST, state.phase)
        assertEquals(1, state.round)
    }
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.TimerEngineTest"`
Expected: FAIL (compile error — `stop` does not exist yet).

- [ ] **Step 3: Add `stop()` to `TimerEngine.kt`**

Add this method right after `fun skip() { ... }`:

```kotlin

    fun stop() {
        tickJob?.cancel()
        tickJob = null
        phaseSequence = emptyList()
        phaseIndex = -1
        _state.value = WorkoutState.Idle
    }
```

- [ ] **Step 4: Run the full test suite to verify everything passes**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.timer.TimerEngineTest"`
Expected: PASS (all 15 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngine.kt app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TimerEngineTest.kt
git commit -m "feat: add TimerEngine stop and remaining no-op guards"
```

---

### Task 10: `RealtimeClock` — Android adapter

The one Android-dependent file in this sub-issue, kept out of `core/timer` per the design spec so that package stays provably free of Android imports. Thin one-line adapter over `SystemClock`; not unit-testable in a JVM test without Robolectric, so no test here — it's exercised for real in #15/#16.

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/RealtimeClock.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/ClockModule.kt`

**Interfaces:**
- Consumes: `Clock` interface (Task 4).
- Produces: `Clock` binding available via Hilt injection, for `WorkoutService` (#15) to use.

- [ ] **Step 1: Create the adapter**

```kotlin
package io.github.lespelos.punchtimer.di

import android.os.SystemClock
import io.github.lespelos.punchtimer.core.timer.Clock
import javax.inject.Inject

class RealtimeClock
    @Inject
    constructor() : Clock {
        override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
    }
```

- [ ] **Step 2: Create the Hilt module binding it**

```kotlin
package io.github.lespelos.punchtimer.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.lespelos.punchtimer.core.timer.Clock

@Module
@InstallIn(SingletonComponent::class)
abstract class ClockModule {
    @Binds
    abstract fun bindClock(impl: RealtimeClock): Clock
}
```

- [ ] **Step 3: Verify the app compiles**

Run: `./gradlew compileDebugKotlin`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/di/RealtimeClock.kt app/src/main/kotlin/io/github/lespelos/punchtimer/di/ClockModule.kt
git commit -m "feat: add RealtimeClock Hilt binding"
```

---

### Task 11: Final verification

**Files:** none (verification only).

- [ ] **Step 1: Run the full unit test suite**

Run: `./gradlew testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`, all tests green including the full `TimerEngineTest` suite (15 tests), `WorkoutConfigTest` (6 tests), `TimeFormatTest` (6 tests).

- [ ] **Step 2: Run static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: `BUILD SUCCESSFUL`, no violations. If ktlint reports formatting issues, run `./gradlew ktlintFormat` and re-verify.

- [ ] **Step 3: Confirm no Android imports in `core/timer`**

Run: `grep -rn "^import android" app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/`
Expected: no output (empty grep result).

- [ ] **Step 4: Review the diff for scope**

Run: `git diff main --stat`
Expected: only files listed in Tasks 1–10 above.

Do not close issue #13 or push/merge as part of this step — hand off to the user for review per the project's finishing-a-development-branch workflow.
