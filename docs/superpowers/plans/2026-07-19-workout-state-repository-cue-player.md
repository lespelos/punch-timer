# WorkoutStateRepository + CueSoundPlayer Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implement `WorkoutStateRepository` (single source of truth for workout state, owns `TimerEngine` internally) and `CueSoundPlayer` (preloads and plays gong/bip cues on `TimerEvent`s, handling the `SoundPool` load race), per issue [#14](https://github.com/lespelos/punch-timer/issues/14).

**Architecture:** Two Hilt `@Singleton`s living in a new `@ApplicationScope` `CoroutineScope`, independent of `WorkoutService` (#15, not yet built). `WorkoutStateRepository` creates a fresh `TimerEngine` per `start(config)` call and relays its `state`/`events` flows into its own. `CueSoundPlayer` self-starts a collector on `repository.events` from an `init` block and plays cues through a `SoundPoolAdapter` interface (introduced in this plan for JVM-testability — `android.media.SoundPool` is a final Android class with no JVM unit-test story in this project, so all cue-playing logic runs against the interface; only its real Android-backed implementation touches `SoundPool` directly, mirroring the existing `Clock`/`RealtimeClock` split from #13).

**Tech Stack:** Kotlin, Hilt (`@Singleton`, `@Inject`, `@Binds`, `@Provides`), `kotlinx-coroutines-core`/`-test`, JUnit4, `android.media.SoundPool` (production-only, behind `SoundPoolAdapter`).

## Global Constraints

- Package `core/` code (repository, audio contract, `Cue`) has zero `android.*` imports — same rule #13 established for `core/timer`; only `di/` classes touch the Android SDK.
- No Android-key-timing tricks: the repository relays `TimerEngine`, which already uses `elapsedRealtime` deltas — nothing new to get right here.
- No new entries needed in `gradle/libs.versions.toml` — `SoundPool` is a platform API; `kotlinx-coroutines-core`/`-test` are already present from #13.
- English everywhere (code, comments, commits); Conventional Commits (`feat:`, `test:`, `chore:`, …).
- `./gradlew ktlintCheck detekt` must pass; 4-space indent, `max_line_length = 120` (from `.editorconfig`).
- TDD for all logic code: write the failing test, confirm it fails, implement, confirm it passes, then commit.
- This machine has 2 GB RAM: never raise Gradle heap settings; give any `assembleDebug` run a 600000 ms timeout. `testDebugUnitTest`/`ktlintCheck`/`detekt` are lighter JVM tasks and don't need that timeout.
- Reuse the existing `TestClock` (`app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TestClock.kt`) for all virtual-time tests — do not write a second fake clock.

---

### Task 1: `@ApplicationScope` qualifier and its `CoroutineScope` provider

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/ApplicationScope.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/AppCoroutineScopeModule.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/di/AppCoroutineScopeModuleTest.kt`

**Interfaces:**
- Produces: `@ApplicationScope` (qualifier annotation, `di` package) and `AppCoroutineScopeModule.provideApplicationScope(): CoroutineScope` — both `WorkoutStateRepository` (Task 2) and `CueSoundPlayer` (Task 5) take a `@ApplicationScope CoroutineScope` constructor parameter of this type.

- [ ] **Step 1: Write the failing test**

```kotlin
package io.github.lespelos.punchtimer.di

import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCoroutineScopeModuleTest {
    @Test
    fun `a failing child coroutine does not cancel the scope`() =
        runBlocking {
            val scope = AppCoroutineScopeModule.provideApplicationScope()

            // Expected: this prints a stack trace to stderr (default uncaught-exception
            // handling for a coroutine with no handler) — that's normal, not a test failure.
            val failingChild = scope.launch { throw IllegalStateException("boom") }
            failingChild.join()

            assertTrue("SupervisorJob scope must survive a child failure", scope.isActive)

            val secondChild = scope.launch { /* no-op: proves the scope still accepts new work */ }
            secondChild.join()
            assertTrue(secondChild.isCompleted)

            scope.cancel()
        }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.di.AppCoroutineScopeModuleTest"`
Expected: FAIL — compilation error, `AppCoroutineScopeModule` is unresolved.

- [ ] **Step 3: Write minimal implementation**

```kotlin
// ApplicationScope.kt
package io.github.lespelos.punchtimer.di

import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
```

```kotlin
// AppCoroutineScopeModule.kt
package io.github.lespelos.punchtimer.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppCoroutineScopeModule {
    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.di.AppCoroutineScopeModuleTest"`
Expected: PASS (1 test; stderr shows the expected `IllegalStateException: boom` stack trace).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/di/ApplicationScope.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/di/AppCoroutineScopeModule.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/di/AppCoroutineScopeModuleTest.kt
git commit -m "feat: add ApplicationScope CoroutineScope for app-lifetime singletons"
```

---

### Task 2: `WorkoutStateRepository`

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/WorkoutStateRepository.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/WorkoutStateRepositoryTest.kt`

**Interfaces:**
- Consumes: `io.github.lespelos.punchtimer.core.timer.Clock`, `.TimerEngine(config: WorkoutConfig, clock: Clock, scope: CoroutineScope)`, `.WorkoutConfig`, `.WorkoutState`, `.TimerEvent` (all from #13, unchanged); `io.github.lespelos.punchtimer.di.ApplicationScope`.
- Produces: `WorkoutStateRepository(clock: Clock, scope: CoroutineScope)` with `val state: StateFlow<WorkoutState>`, `val events: SharedFlow<TimerEvent>`, `fun start(config: WorkoutConfig)`, `fun pause()`, `fun resume()`, `fun skip()`, `fun stop()`. Task 5 (`CueSoundPlayer`) takes a `WorkoutStateRepository` and reads its `events`.

- [ ] **Step 1: Write the failing tests**

```kotlin
package io.github.lespelos.punchtimer.core.data

import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.TestClock
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutStateRepositoryTest {
    @Test
    fun `start relays engine state ticks faithfully`() =
        runTest {
            val repository = WorkoutStateRepository(TestClock(this), this)

            repository.start(
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 0,
                    warningOffsetMs = 0,
                ),
            )
            runCurrent()
            val initial = repository.state.value as WorkoutState.Running
            assertEquals(Phase.WORK, initial.phase)
            assertEquals(5_000L, initial.remainingMs)

            advanceTimeBy(5_000)
            runCurrent()
            assertEquals(WorkoutState.Finished, repository.state.value)
        }

    @Test
    fun `start relays engine events faithfully`() =
        runTest {
            val repository = WorkoutStateRepository(TestClock(this), this)
            val events = mutableListOf<TimerEvent>()
            val collector = launch { repository.events.collect { events += it } }

            repository.start(
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 1_000,
                    restDurationMs = 1_000,
                    warningOffsetMs = 0,
                ),
            )
            runCurrent()
            advanceTimeBy(1_000) // Work1 -> Rest1
            runCurrent()
            advanceTimeBy(1_000) // Rest1 -> Work2
            runCurrent()
            advanceTimeBy(1_000) // Work2 -> Finished
            runCurrent()

            collector.cancel()
            assertEquals(
                listOf(TimerEvent.PhaseChanged(Phase.REST), TimerEvent.PhaseChanged(Phase.WORK), TimerEvent.Finished),
                events,
            )
        }

    @Test
    fun `pause resume skip delegate to the active engine`() =
        runTest {
            val repository = WorkoutStateRepository(TestClock(this), this)

            repository.start(
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 3_000,
                    warningOffsetMs = 0,
                ),
            )
            runCurrent()

            repository.pause()
            assertTrue((repository.state.value as WorkoutState.Running).isPaused)

            repository.resume()
            assertTrue(!(repository.state.value as WorkoutState.Running).isPaused)

            repository.skip()
            runCurrent()
            assertEquals(Phase.REST, (repository.state.value as WorkoutState.Running).phase)
        }

    @Test
    fun `stop returns to Idle and halts the relay`() =
        runTest {
            val repository = WorkoutStateRepository(TestClock(this), this)

            repository.start(
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 0,
                    warningOffsetMs = 0,
                ),
            )
            runCurrent()

            repository.stop()
            assertEquals(WorkoutState.Idle, repository.state.value)

            advanceTimeBy(10_000)
            runCurrent()
            assertEquals(WorkoutState.Idle, repository.state.value) // no leaked tick job resurrects state
        }

    @Test
    fun `start while already running cleanly replaces the previous engine`() =
        runTest {
            val repository = WorkoutStateRepository(TestClock(this), this)

            repository.start(
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 0,
                    warningOffsetMs = 0,
                ),
            )
            runCurrent()
            assertEquals(Phase.WORK, (repository.state.value as WorkoutState.Running).phase)

            repository.start(
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 2_000,
                    workDurationMs = 3_000,
                    restDurationMs = 0,
                    warningOffsetMs = 0,
                ),
            )
            runCurrent()
            val afterRestart = repository.state.value as WorkoutState.Running
            assertEquals(Phase.PREP, afterRestart.phase)
            assertEquals(2_000L, afterRestart.remainingMs)

            advanceTimeBy(10_000) // the old engine's ticks, if leaked, would corrupt this
            runCurrent()
            assertEquals(WorkoutState.Finished, repository.state.value) // only the new engine's own sequence
        }

    @Test
    fun `control methods with no active workout are no-ops`() =
        runTest {
            val repository = WorkoutStateRepository(TestClock(this), this)

            repository.pause()
            repository.resume()
            repository.skip()
            repository.stop()

            assertEquals(WorkoutState.Idle, repository.state.value)
        }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.WorkoutStateRepositoryTest"`
Expected: FAIL — compilation error, `WorkoutStateRepository` is unresolved.

- [ ] **Step 3: Write minimal implementation**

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

        fun start(config: WorkoutConfig) {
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

        fun pause() = engine?.pause() ?: Unit

        fun resume() = engine?.resume() ?: Unit

        fun skip() = engine?.skip() ?: Unit

        fun stop() {
            relayJob?.cancel()
            relayJob = null
            engine?.stop()
            engine = null
            _state.value = WorkoutState.Idle
        }
    }
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.WorkoutStateRepositoryTest"`
Expected: PASS (6 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/WorkoutStateRepository.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/WorkoutStateRepositoryTest.kt
git commit -m "feat: add WorkoutStateRepository owning TimerEngine lifecycle"
```

---

### Task 3: `SoundPoolAdapter` contract and Android implementation

No JVM unit test for the Android-backed implementation — `android.media.SoundPool` is a final framework class unavailable on the JVM test classpath, same reason `RealtimeClock` (#13) has no dedicated test. The interface is exercised indirectly through Task 5's `CueSoundPlayerTest` via a fake.

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/SoundPoolAdapter.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/AndroidSoundPoolAdapter.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/SoundPoolModule.kt`

**Interfaces:**
- Produces: `interface SoundPoolAdapter { fun load(rawResId: Int): Int; fun play(soundId: Int); fun setOnLoadCompleteListener(listener: (soundId: Int, status: Int) -> Unit) }`. Task 5's `CueSoundPlayer` and its test's `FakeSoundPoolAdapter` both implement/consume this exact interface.

- [ ] **Step 1: Write the interface**

```kotlin
package io.github.lespelos.punchtimer.core.audio

interface SoundPoolAdapter {
    fun load(rawResId: Int): Int

    fun play(soundId: Int)

    fun setOnLoadCompleteListener(listener: (soundId: Int, status: Int) -> Unit)
}
```

- [ ] **Step 2: Write the Android-backed implementation**

```kotlin
package io.github.lespelos.punchtimer.di

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lespelos.punchtimer.core.audio.SoundPoolAdapter
import javax.inject.Inject

private const val MAX_STREAMS = 2
private const val NORMAL_PRIORITY = 1
private const val NO_LOOP = 0
private const val NORMAL_RATE = 1f
private const val FULL_VOLUME = 1f

class AndroidSoundPoolAdapter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : SoundPoolAdapter {
        private val soundPool =
            SoundPool.Builder()
                .setMaxStreams(MAX_STREAMS)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .build()

        override fun load(rawResId: Int): Int = soundPool.load(context, rawResId, NORMAL_PRIORITY)

        override fun play(soundId: Int) {
            soundPool.play(soundId, FULL_VOLUME, FULL_VOLUME, NORMAL_PRIORITY, NO_LOOP, NORMAL_RATE)
        }

        override fun setOnLoadCompleteListener(listener: (soundId: Int, status: Int) -> Unit) {
            soundPool.setOnLoadCompleteListener { _, sampleId, status -> listener(sampleId, status) }
        }
    }
```

- [ ] **Step 3: Write the Hilt binding module**

```kotlin
package io.github.lespelos.punchtimer.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.lespelos.punchtimer.core.audio.SoundPoolAdapter

@Module
@InstallIn(SingletonComponent::class)
abstract class SoundPoolModule {
    @Binds
    abstract fun bindSoundPoolAdapter(impl: AndroidSoundPoolAdapter): SoundPoolAdapter
}
```

- [ ] **Step 4: Verify the module compiles**

Run: `./gradlew compileDebugKotlin`
Expected: BUILD SUCCESSFUL (no tests to run for this task; this only proves the Hilt graph and Android APIs are wired correctly).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/SoundPoolAdapter.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/di/AndroidSoundPoolAdapter.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/di/SoundPoolModule.kt
git commit -m "feat: add SoundPoolAdapter contract and Android-backed implementation"
```

---

### Task 4: `Cue` enum and placeholder audio resources

Real gong/bip audio files are expected from the project owner before or during this implementation (per the design spec's out-of-scope note). This task creates minimal placeholder `res/raw` files so the build compiles and tests can run now; swapping them for final assets later is a drop-in file replacement, no code change.

**Files:**
- Create: `app/src/main/res/raw/gong.wav`
- Create: `app/src/main/res/raw/bip.wav`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/Cue.kt`

**Interfaces:**
- Produces: `enum class Cue(val rawResId: Int) { GONG, BIP }`. Task 5's `CueSoundPlayer` iterates `Cue.entries` and reads `.rawResId`.

- [ ] **Step 1: Generate placeholder silent WAV files**

```bash
mkdir -p app/src/main/res/raw
python3 - <<'EOF'
import struct
import wave


def write_silence(path: str, duration_s: float = 0.15, sample_rate: int = 8000) -> None:
    n_samples = int(duration_s * sample_rate)
    with wave.open(path, "w") as f:
        f.setnchannels(1)
        f.setsampwidth(2)
        f.setframerate(sample_rate)
        f.writeframes(struct.pack(f"<{n_samples}h", *([0] * n_samples)))


write_silence("app/src/main/res/raw/gong.wav")
write_silence("app/src/main/res/raw/bip.wav")
EOF
```

Verify: `ls -la app/src/main/res/raw/` shows `gong.wav` and `bip.wav`, each a few hundred bytes.

- [ ] **Step 2: Write the `Cue` enum**

```kotlin
package io.github.lespelos.punchtimer.core.audio

import io.github.lespelos.punchtimer.R

enum class Cue(val rawResId: Int) {
    GONG(R.raw.gong),
    BIP(R.raw.bip),
}
```

- [ ] **Step 3: Verify it compiles (R.raw.gong / R.raw.bip must resolve)**

Run: `./gradlew compileDebugKotlin`
Expected: BUILD SUCCESSFUL. If it fails with an unresolved `R.raw.gong`/`R.raw.bip`, re-check Step 1 created the files under `app/src/main/res/raw/` with exactly those base names.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/res/raw/gong.wav app/src/main/res/raw/bip.wav \
        app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/Cue.kt
git commit -m "chore: add placeholder cue audio resources and Cue enum"
```

---

### Task 5: `CueSoundPlayer`

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/CueSoundPlayer.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/FakeSoundPoolAdapter.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/CueSoundPlayerTest.kt`

**Interfaces:**
- Consumes: `SoundPoolAdapter` (Task 3), `Cue` (Task 4), `WorkoutStateRepository` (Task 2, its `events: SharedFlow<TimerEvent>`), `io.github.lespelos.punchtimer.di.ApplicationScope`.
- Produces: `CueSoundPlayer(soundPool: SoundPoolAdapter, repository: WorkoutStateRepository, scope: CoroutineScope)` — no public API beyond construction; self-starting, side-effect only. Nothing later in this plan depends on it.

- [ ] **Step 1: Write the fake test double**

```kotlin
package io.github.lespelos.punchtimer.core.audio

class FakeSoundPoolAdapter : SoundPoolAdapter {
    val loadedResIds = mutableListOf<Int>()
    val playedSoundIds = mutableListOf<Int>()
    private val issuedSoundIds = mutableListOf<Int>()
    private var onLoadComplete: ((soundId: Int, status: Int) -> Unit)? = null
    private var nextSoundId = 1

    override fun load(rawResId: Int): Int {
        val id = nextSoundId++
        loadedResIds += rawResId
        issuedSoundIds += id
        return id
    }

    override fun play(soundId: Int) {
        playedSoundIds += soundId
    }

    override fun setOnLoadCompleteListener(listener: (soundId: Int, status: Int) -> Unit) {
        onLoadComplete = listener
    }

    /** Completes every load issued so far, in issue order, with [status] (0 = success). */
    fun completeAllLoads(status: Int = 0) {
        issuedSoundIds.forEach { onLoadComplete?.invoke(it, status) }
    }

    /** Completes a single load by its issue order (0 = first `load()` call). */
    fun completeLoad(index: Int, status: Int = 0) {
        onLoadComplete?.invoke(issuedSoundIds[index], status)
    }
}
```

- [ ] **Step 2: Write the failing tests**

```kotlin
package io.github.lespelos.punchtimer.core.audio

import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.TestClock
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CueSoundPlayerTest {
    @Test
    fun `construction preloads both cues`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val repository = WorkoutStateRepository(TestClock(this), this)

            CueSoundPlayer(adapter, repository, this)

            assertEquals(listOf(Cue.GONG.rawResId, Cue.BIP.rawResId), adapter.loadedResIds)
        }

    @Test
    fun `event delivered before load completes still plays once loading finishes`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val repository = WorkoutStateRepository(TestClock(this), this)
            CueSoundPlayer(adapter, repository, this)
            runCurrent() // loads are issued but NOT completed yet — this is the race window

            repository.start(
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 0,
                    warningOffsetMs = 1_000,
                ),
            )
            advanceTimeBy(4_000) // remaining 1000ms, crosses the warning offset -> WarningReached
            runCurrent()

            assertTrue("play must not happen before load completes", adapter.playedSoundIds.isEmpty())

            adapter.completeAllLoads()
            runCurrent()

            assertEquals(listOf(2), adapter.playedSoundIds) // BIP is issued second (GONG=1, BIP=2)
        }

    @Test
    fun `WarningReached maps to BIP and PhaseChanged maps to GONG, Finished plays nothing`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val repository = WorkoutStateRepository(TestClock(this), this)
            CueSoundPlayer(adapter, repository, this)
            runCurrent()
            adapter.completeAllLoads()
            runCurrent()

            repository.start(
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 1_000,
                    restDurationMs = 1_000,
                    warningOffsetMs = 0,
                ),
            )
            advanceTimeBy(1_000) // Work1 -> Rest1 (PhaseChanged -> GONG)
            runCurrent()
            advanceTimeBy(1_000) // Rest1 -> Work2 (PhaseChanged -> GONG)
            runCurrent()
            advanceTimeBy(1_000) // Work2 -> Finished (no cue)
            runCurrent()

            assertEquals(listOf(1, 1), adapter.playedSoundIds) // GONG's id (1), played twice; Finished added nothing
        }

    @Test
    fun `a failed load leaves the other cue playable and does not wedge readiness`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val repository = WorkoutStateRepository(TestClock(this), this)
            CueSoundPlayer(adapter, repository, this)
            runCurrent()

            adapter.completeLoad(0, status = 1) // GONG (loaded first) fails
            adapter.completeLoad(1, status = 0) // BIP loads fine
            runCurrent()

            repository.start(
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 2_000,
                    restDurationMs = 1_000,
                    warningOffsetMs = 500,
                ),
            )
            advanceTimeBy(1_500) // remaining 500ms, crosses the warning offset -> WarningReached -> BIP
            runCurrent()
            assertEquals(listOf(2), adapter.playedSoundIds) // BIP still plays fine

            advanceTimeBy(500) // Work1 -> Rest1, PhaseChanged -> GONG (failed load, silently no-ops)
            runCurrent()
            assertEquals(listOf(2), adapter.playedSoundIds) // no new entry: GONG unavailable, readiness wasn't wedged
        }
}
```

- [ ] **Step 3: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.audio.CueSoundPlayerTest"`
Expected: FAIL — compilation error, `CueSoundPlayer` is unresolved.

- [ ] **Step 4: Write minimal implementation**

```kotlin
package io.github.lespelos.punchtimer.core.audio

import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.di.ApplicationScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val LOAD_SUCCESS_STATUS = 0

@Singleton
class CueSoundPlayer
    @Inject
    constructor(
        private val soundPool: SoundPoolAdapter,
        repository: WorkoutStateRepository,
        @ApplicationScope scope: CoroutineScope,
    ) {
        private val soundIds = mutableMapOf<Cue, Int?>()
        private val readyDeferred = CompletableDeferred<Unit>()
        private var pendingLoads = Cue.entries.size

        init {
            val cueBySoundId = mutableMapOf<Int, Cue>()
            soundPool.setOnLoadCompleteListener { soundId, status ->
                val cue = cueBySoundId[soundId] ?: return@setOnLoadCompleteListener
                soundIds[cue] = if (status == LOAD_SUCCESS_STATUS) soundId else null
                pendingLoads--
                if (pendingLoads == 0) readyDeferred.complete(Unit)
            }
            Cue.entries.forEach { cue ->
                val soundId = soundPool.load(cue.rawResId)
                cueBySoundId[soundId] = cue
            }

            scope.launch {
                repository.events.collect { event ->
                    when (event) {
                        is TimerEvent.WarningReached -> play(Cue.BIP)
                        is TimerEvent.PhaseChanged -> play(Cue.GONG)
                        is TimerEvent.Finished -> Unit
                    }
                }
            }
        }

        private suspend fun play(cue: Cue) {
            readyDeferred.await()
            soundIds[cue]?.let { soundPool.play(it) }
        }
    }
```

- [ ] **Step 5: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.audio.CueSoundPlayerTest"`
Expected: PASS (4 tests).

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/CueSoundPlayer.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/FakeSoundPoolAdapter.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/CueSoundPlayerTest.kt
git commit -m "feat: add CueSoundPlayer with suspend-until-ready SoundPool load-race handling"
```

---

### Task 6: Full verification

**Files:** none (verification only).

- [ ] **Step 1: Run the full unit test suite**

Run: `./gradlew testDebugUnitTest`
Expected: BUILD SUCCESSFUL, all tests pass (existing #13 tests + this plan's new tests).

- [ ] **Step 2: Run static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: BUILD SUCCESSFUL. If ktlint reports formatting violations, run `./gradlew ktlintFormat`, review the diff, and re-run `ktlintCheck`.

- [ ] **Step 3: Confirm the debug APK still assembles**

Run: `./gradlew assembleDebug` (timeout: 600000 ms, per this machine's 2 GB RAM constraint)
Expected: BUILD SUCCESSFUL — confirms the new `res/raw` files and Hilt bindings don't break packaging.

- [ ] **Step 4: Commit any formatting fixes**

If Step 2 required `ktlintFormat` changes:

```bash
git add -u
git commit -m "chore: apply ktlint formatting"
```

If no formatting changes were needed, skip this step — there is nothing to commit.
