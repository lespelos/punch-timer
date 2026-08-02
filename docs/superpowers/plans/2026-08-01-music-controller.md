# MusicController Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implement the `MusicController` abstraction and its MVP implementation `MediaKeyMusicController` (media-key dispatch + audio-focus ducking), wired into `WorkoutService`, per issue [#41](https://github.com/lespelos/punch-timer/issues/41).

**Architecture:** `MusicController` interface (`onPhaseChange(phase)`, `duck()`, `unduck()`) in `core/audio`, zero Android imports. `MediaKeyMusicController` self-starts like `CueSoundPlayer` — its `init` block collects `WorkoutStateRepository.events`/`.state` and `SettingsRepository.musicSettings`, deciding pause/resume per phase and gating ducking around cue playback with a fixed hold delay. All actual `AudioManager` access goes through a new `MediaSessionAdapter` interface (mirrors `SoundPoolAdapter`), implemented by `AndroidMediaSessionAdapter` in `di/`, so the controller's decision logic stays JVM-testable with a fake, no Robolectric.

**Tech Stack:** Kotlin, Hilt (`@Singleton`, `@Inject`, `@Binds`), `kotlinx-coroutines-core`/`-test`, JUnit4, `androidx.datastore:datastore-preferences` (via the existing `SettingsRepository`).

## Global Constraints

- Package `core/audio/` code (`MusicController.kt`, `MediaKeyMusicController.kt`, `MediaSessionAdapter.kt`) has zero `android.*` imports — same rule established for `core/timer` and `core/data`. Only `di/AndroidMediaSessionAdapter.kt` touches `AudioManager`/`KeyEvent`/`AudioFocusRequest`.
- Pause/resume uses explicit `KEYCODE_MEDIA_PAUSE` (127) / `KEYCODE_MEDIA_PLAY` (126) key codes, never the `PLAY_PAUSE` toggle — `dispatchMediaKeyEvent` gives no feedback on real player state, so toggling risks flipping the wrong direction.
- Ducking hold is a fixed `DUCK_HOLD_MS` delay after `duck()`, not a real cue-completion signal (`SoundPool` has none) — accepted per the design spec.
- `MediaKeyMusicController` is `@Singleton` and self-starting in its `init` block, exactly like `CueSoundPlayer` — nothing external calls its collectors; injecting the field into `WorkoutService` is what makes Hilt construct it and start them.
- `WorkoutService` depends on the `MusicController` **interface**, never `MediaKeyMusicController` directly — this is what makes the "`MusicController` abstraction from day 1" architecture decision (master plan §3) real.
- English everywhere (code, comments, commits); Conventional Commits (`feat:`, `test:`, `chore:`, `docs:`, …).
- `./gradlew ktlintCheck detekt` must pass; 4-space indent, `max_line_length = 120` (`.editorconfig`). Run `./gradlew ktlintFormat` first if a check fails on style, then re-verify.
- TDD for all logic code in `core/audio/MediaKeyMusicController.kt`: write the failing test, confirm it fails, implement, confirm it passes, then commit. `di/AndroidMediaSessionAdapter.kt` is untested Android glue (no unit test, consistent with the existing untested `AndroidSoundPoolAdapter`) — verified via `compileDebugKotlin` only.
- No Robolectric — matches the rest of `core/`. `SettingsRepository` in tests is real, backed by a JUnit `TemporaryFolder`-provided `DataStore<Preferences>` file (same pattern as `SettingsRepositoryTest`), not mocked.
- This machine has 2 GB RAM: never raise Gradle heap settings in `gradle.properties`. `assembleDebug` needs a 600000 ms timeout if run; `testDebugUnitTest`/`compileDebugKotlin`/`ktlintCheck`/`detekt` are lighter and don't need it.

---

### Task 1: `MediaSessionAdapter` — interface, Android implementation, DI binding, fake

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/MediaSessionAdapter.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/AndroidMediaSessionAdapter.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/MusicControllerModule.kt`
- Create: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/FakeMediaSessionAdapter.kt`

**Interfaces:**
- Produces: `interface MediaSessionAdapter { fun dispatchMediaKey(keyCode: Int); fun requestDuck(); fun abandonDuck() }` — Task 2's `MediaKeyMusicController` constructor takes this type; `FakeMediaSessionAdapter` (also produced here) implements it for tests.

This task has no failing-test step of its own — it's Android-integration glue (real `AudioManager` calls) that the project doesn't unit-test without Robolectric, mirroring `AndroidSoundPoolAdapter`. It's verified by compiling and by Task 2's tests exercising the fake.

- [ ] **Step 1: Create the `MediaSessionAdapter` interface**

```kotlin
package io.github.lespelos.punchtimer.core.audio

interface MediaSessionAdapter {
    fun dispatchMediaKey(keyCode: Int)

    fun requestDuck()

    fun abandonDuck()
}
```

- [ ] **Step 2: Create the real `AndroidMediaSessionAdapter`**

```kotlin
package io.github.lespelos.punchtimer.di

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.view.KeyEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lespelos.punchtimer.core.audio.MediaSessionAdapter
import javax.inject.Inject

class AndroidMediaSessionAdapter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : MediaSessionAdapter {
        private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        private var focusRequest: AudioFocusRequest? = null

        override fun dispatchMediaKey(keyCode: Int) {
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }

        override fun requestDuck() {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            val attributes =
                AudioAttributes
                    .Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            val request =
                AudioFocusRequest
                    .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attributes)
                    // Required by AudioFocusRequest.Builder even though we don't react to focus
                    // changes ourselves - reacting to transient loss (e.g. calls) is Phase 4 scope
                    // (risk register: "Audio-focus loss (calls)").
                    .setOnAudioFocusChangeListener { }
                    .build()
            focusRequest = request
            audioManager.requestAudioFocus(request)
        }

        override fun abandonDuck() {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            focusRequest = null
        }
    }
```

- [ ] **Step 3: Create `MusicControllerModule` with the adapter binding**

```kotlin
package io.github.lespelos.punchtimer.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.lespelos.punchtimer.core.audio.MediaSessionAdapter

@Module
@InstallIn(SingletonComponent::class)
abstract class MusicControllerModule {
    @Binds
    abstract fun bindMediaSessionAdapter(impl: AndroidMediaSessionAdapter): MediaSessionAdapter
}
```

- [ ] **Step 4: Create `FakeMediaSessionAdapter` (test double, consumed by Task 2)**

```kotlin
package io.github.lespelos.punchtimer.core.audio

class FakeMediaSessionAdapter : MediaSessionAdapter {
    val dispatchedKeyCodes = mutableListOf<Int>()
    var duckRequestCount = 0
    var duckAbandonCount = 0

    override fun dispatchMediaKey(keyCode: Int) {
        dispatchedKeyCodes += keyCode
    }

    override fun requestDuck() {
        duckRequestCount++
    }

    override fun abandonDuck() {
        duckAbandonCount++
    }
}
```

- [ ] **Step 5: Verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 6: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: BUILD SUCCESSFUL (run `./gradlew ktlintFormat` first and re-check if ktlint fails on style)

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/MediaSessionAdapter.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/di/AndroidMediaSessionAdapter.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/di/MusicControllerModule.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/FakeMediaSessionAdapter.kt
git commit -m "feat: add MediaSessionAdapter and its AudioManager-backed implementation"
```

---

### Task 2: `MusicController` interface + `MediaKeyMusicController`

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/MusicController.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/MediaKeyMusicController.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/MediaKeyMusicControllerTest.kt`

**Interfaces:**
- Consumes: `MediaSessionAdapter` (Task 1) — `dispatchMediaKey(keyCode: Int)`, `requestDuck()`, `abandonDuck()`. `FakeMediaSessionAdapter` (Task 1) for tests. `SettingsRepository.musicSettings: Flow<MusicSettings>` and `updatePauseDuringRest`/`updatePauseDuringWork`/`updateDuckingEnabled`/`updateCueSoundsEnabled` (existing, `core/data/SettingsRepository.kt`). `WorkoutStateRepository` — `events: SharedFlow<TimerEvent>`, `state: StateFlow<WorkoutState>`, `start(config)`, `stop()` (existing, `core/data/WorkoutStateRepository.kt`). `TestClock` (existing, `core/timer/TestClock.kt`).
- Produces: `interface MusicController { fun onPhaseChange(phase: Phase); fun duck(); fun unduck() }`. `class MediaKeyMusicController @Inject constructor(adapter: MediaSessionAdapter, settingsRepository: SettingsRepository, repository: WorkoutStateRepository, @ApplicationScope scope: CoroutineScope) : MusicController`. Task 3's `MusicControllerModule` binds `MusicController` to this type; Task 3's `WorkoutService` injects the `MusicController` interface.

This is one cohesive component with several test-first cycles (pause/resume, ducking, gating, end-of-workout resume) rather than one — split by behavior below, but all land as a single implementation before the final commit, since the class isn't meaningfully separable at intermediate points (e.g. "pauses but never ducks" isn't a real deliverable of #41).

- [ ] **Step 1: Write the failing pause/resume matrix test**

```kotlin
package io.github.lespelos.punchtimer.core.audio

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.TestClock
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val PAUSE = 127 // android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
private const val PLAY = 126 // android.view.KeyEvent.KEYCODE_MEDIA_PLAY

@OptIn(ExperimentalCoroutinesApi::class)
class MediaKeyMusicControllerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun TestScope.createSettingsRepository(): SettingsRepository {
        val workoutStore =
            PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { tempFolder.newFile("workout_config.preferences_pb") },
            )
        val musicStore =
            PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { tempFolder.newFile("music_settings.preferences_pb") },
            )
        return SettingsRepository(workoutStore, musicStore)
    }

    @Test
    fun `pauseDuringRest alone pauses on REST and resumes on WORK`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val controller = MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            controller.onPhaseChange(Phase.PREP)
            controller.onPhaseChange(Phase.WORK)
            controller.onPhaseChange(Phase.REST)
            controller.onPhaseChange(Phase.WORK)

            assertEquals(listOf(PAUSE, PLAY), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `pauseDuringWork alone pauses on WORK and resumes on REST`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(false) // override the true default so only pauseDuringWork is on
            settings.updatePauseDuringWork(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val controller = MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            controller.onPhaseChange(Phase.PREP)
            controller.onPhaseChange(Phase.WORK)
            controller.onPhaseChange(Phase.REST)
            controller.onPhaseChange(Phase.WORK)

            assertEquals(listOf(PAUSE, PLAY, PAUSE), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `both toggles on stays paused across WORK and REST, only resumes on PREP`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(true)
            settings.updatePauseDuringWork(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val controller = MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            controller.onPhaseChange(Phase.PREP)
            controller.onPhaseChange(Phase.WORK)
            controller.onPhaseChange(Phase.REST)
            controller.onPhaseChange(Phase.WORK)
            controller.onPhaseChange(Phase.PREP)

            assertEquals(listOf(PAUSE, PLAY), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `both toggles off never touches playback`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val controller = MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            controller.onPhaseChange(Phase.PREP)
            controller.onPhaseChange(Phase.WORK)
            controller.onPhaseChange(Phase.REST)
            controller.onPhaseChange(Phase.WORK)

            assertEquals(emptyList<Int>(), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `repeated onPhaseChange into the same desired state sends no extra key events`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val controller = MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            controller.onPhaseChange(Phase.REST)
            controller.onPhaseChange(Phase.REST)
            controller.onPhaseChange(Phase.REST)

            assertEquals(listOf(PAUSE), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `duck and unduck call the adapter directly`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val controller = MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            controller.duck()
            controller.unduck()

            assertEquals(1, adapter.duckRequestCount)
            assertEquals(1, adapter.duckAbandonCount)
        }

    @Test
    fun `PhaseChanged triggers duck then unduck after the hold delay when ducking is enabled`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository() // defaults: duckingEnabled=true, cueSoundsEnabled=true
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            repository.start(
                WorkoutConfig(rounds = 2, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 1_000, warningOffsetMs = 0),
            )
            advanceTimeBy(1_000) // Work1 -> Rest1: PhaseChanged fires
            runCurrent()

            assertEquals(1, adapter.duckRequestCount)
            assertEquals(0, adapter.duckAbandonCount) // hold delay hasn't elapsed yet

            advanceTimeBy(1_500) // DUCK_HOLD_MS elapses
            runCurrent()

            assertEquals(1, adapter.duckAbandonCount)
        }

    @Test
    fun `ducking is skipped when duckingEnabled is false`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updateDuckingEnabled(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            repository.start(
                WorkoutConfig(rounds = 2, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 1_000, warningOffsetMs = 0),
            )
            advanceTimeBy(1_000)
            runCurrent()

            assertEquals(0, adapter.duckRequestCount)
        }

    @Test
    fun `ducking is skipped when cueSoundsEnabled is false`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updateCueSoundsEnabled(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            repository.start(
                WorkoutConfig(rounds = 2, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 1_000, warningOffsetMs = 0),
            )
            advanceTimeBy(1_000)
            runCurrent()

            assertEquals(0, adapter.duckRequestCount)
        }

    @Test
    fun `resumes playback when the workout is stopped while paused by us`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            repository.start(
                WorkoutConfig(rounds = 2, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 1_000, warningOffsetMs = 0),
            )
            advanceTimeBy(1_000) // Work1 -> Rest1: PAUSE
            runCurrent()
            assertEquals(listOf(PAUSE), adapter.dispatchedKeyCodes)

            repository.stop() // user stops mid-REST
            runCurrent()

            assertEquals(listOf(PAUSE, PLAY), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `no PLAY is sent when the workout finishes with nothing paused by us`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            repository.start(
                WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 0, warningOffsetMs = 0),
            )
            advanceTimeBy(1_000) // Work -> Finished directly (rounds=1: no REST after the final round)
            runCurrent()

            assertEquals(emptyList<Int>(), adapter.dispatchedKeyCodes)
        }
}
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "*MediaKeyMusicControllerTest*"`
Expected: FAIL to compile — `MusicController` and `MediaKeyMusicController` don't exist yet.

- [ ] **Step 3: Create the `MusicController` interface**

```kotlin
package io.github.lespelos.punchtimer.core.audio

import io.github.lespelos.punchtimer.core.timer.Phase

interface MusicController {
    fun onPhaseChange(phase: Phase)

    fun duck()

    fun unduck()
}
```

- [ ] **Step 4: Implement `MediaKeyMusicController`**

```kotlin
package io.github.lespelos.punchtimer.core.audio

import io.github.lespelos.punchtimer.core.data.MusicSettings
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val KEYCODE_MEDIA_PLAY = 126 // android.view.KeyEvent.KEYCODE_MEDIA_PLAY
private const val KEYCODE_MEDIA_PAUSE = 127 // android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
private const val DUCK_HOLD_MS = 1_500L

/** Self-starting like [CueSoundPlayer]: constructing it (via Hilt injection into
 *  [io.github.lespelos.punchtimer.service.WorkoutService]) is what subscribes it to
 *  [WorkoutStateRepository]'s events/state and [SettingsRepository]'s music settings. */
@Singleton
class MediaKeyMusicController
    @Inject
    constructor(
        private val adapter: MediaSessionAdapter,
        settingsRepository: SettingsRepository,
        repository: WorkoutStateRepository,
        @ApplicationScope private val scope: CoroutineScope,
    ) : MusicController {
        private val currentSettings =
            settingsRepository.musicSettings.stateIn(scope, SharingStarted.Eagerly, MusicSettings())

        private var pausedByUs = false

        init {
            scope.launch {
                repository.events.collect { event ->
                    when (event) {
                        is TimerEvent.PhaseChanged -> {
                            onPhaseChange(event.newPhase)
                            scheduleDuck()
                        }
                        TimerEvent.WarningReached -> scheduleDuck()
                        TimerEvent.Finished -> Unit
                    }
                }
            }
            scope.launch {
                repository.state.collect { state ->
                    when (state) {
                        WorkoutState.Idle, WorkoutState.Finished -> resumeIfPausedByUs()
                        is WorkoutState.Running -> Unit
                    }
                }
            }
        }

        override fun onPhaseChange(phase: Phase) {
            val desired = desiredPauseState(phase, currentSettings.value)
            if (desired && !pausedByUs) {
                adapter.dispatchMediaKey(KEYCODE_MEDIA_PAUSE)
                pausedByUs = true
            } else if (!desired && pausedByUs) {
                adapter.dispatchMediaKey(KEYCODE_MEDIA_PLAY)
                pausedByUs = false
            }
        }

        override fun duck() = adapter.requestDuck()

        override fun unduck() = adapter.abandonDuck()

        private fun resumeIfPausedByUs() {
            if (pausedByUs) {
                adapter.dispatchMediaKey(KEYCODE_MEDIA_PLAY)
                pausedByUs = false
            }
        }

        private fun scheduleDuck() {
            val settings = currentSettings.value
            if (!settings.duckingEnabled || !settings.cueSoundsEnabled) return
            duck()
            scope.launch {
                delay(DUCK_HOLD_MS)
                unduck()
            }
        }

        private fun desiredPauseState(
            phase: Phase,
            settings: MusicSettings,
        ): Boolean =
            when (phase) {
                Phase.WORK -> settings.pauseDuringWork
                Phase.REST -> settings.pauseDuringRest
                Phase.PREP -> false
            }
    }
```

- [ ] **Step 5: Run the tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "*MediaKeyMusicControllerTest*"`
Expected: PASS (11 tests)

- [ ] **Step 6: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: BUILD SUCCESSFUL (run `./gradlew ktlintFormat` first and re-check if ktlint fails on style)

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/MusicController.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/MediaKeyMusicController.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/MediaKeyMusicControllerTest.kt
git commit -m "feat: add MediaKeyMusicController with pause/resume and ducking behavior"
```

---

### Task 3: Wire `MusicController` into `WorkoutService`

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/MusicControllerModule.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutService.kt`

**Interfaces:**
- Consumes: `MusicController` (Task 2), `MediaKeyMusicController` (Task 2).

No new test — `WorkoutService` has no existing unit test suite (it's Android `Service` integration code, verified by the existing device-verification process per the master plan). Verified by compiling and by the full existing test suite still passing.

- [ ] **Step 1: Add the `MusicController` binding to `MusicControllerModule`**

Modify `app/src/main/kotlin/io/github/lespelos/punchtimer/di/MusicControllerModule.kt`:

```kotlin
package io.github.lespelos.punchtimer.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.lespelos.punchtimer.core.audio.MediaKeyMusicController
import io.github.lespelos.punchtimer.core.audio.MediaSessionAdapter
import io.github.lespelos.punchtimer.core.audio.MusicController

@Module
@InstallIn(SingletonComponent::class)
abstract class MusicControllerModule {
    @Binds
    abstract fun bindMediaSessionAdapter(impl: AndroidMediaSessionAdapter): MediaSessionAdapter

    @Binds
    abstract fun bindMusicController(impl: MediaKeyMusicController): MusicController
}
```

- [ ] **Step 2: Inject `MusicController` into `WorkoutService`**

Modify `app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutService.kt` — add the import and field, matching the existing `cuePlayer` force-construction comment style:

```kotlin
import io.github.lespelos.punchtimer.core.audio.CueSoundPlayer
import io.github.lespelos.punchtimer.core.audio.MusicController
```

```kotlin
    // Never referenced directly below - injecting it is what makes Hilt construct this singleton,
    // which is what subscribes it (in its own init block) to repository.events/.state and
    // SettingsRepository.musicSettings. Nothing else in the app injects MusicController, so without
    // this field music would never pause/resume/duck.
    @Inject
    lateinit var musicController: MusicController
```
placed directly after the existing `cuePlayer` field (`app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutService.kt:33-34`).

- [ ] **Step 3: Verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Run the full unit test suite**

Run: `./gradlew testDebugUnitTest`
Expected: BUILD SUCCESSFUL, all tests pass (no regressions)

- [ ] **Step 5: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: BUILD SUCCESSFUL

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/di/MusicControllerModule.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutService.kt
git commit -m "feat: wire MusicController into WorkoutService"
```

---

### Task 4: Update `docs/MASTER_PLAN.md`

**Files:**
- Modify: `docs/MASTER_PLAN.md`

Mandatory per the plan's own update protocol (§9) — a decision-log entry in the same PR as the work, since #41's design changed the issue's literal phase-change-only scope (added end-of-workout resume) and made an implementation choice (fixed-delay ducking, adapter interface) worth recording.

- [ ] **Step 1: Add the decision log entry**

Add a new row at the end of the table in `docs/MASTER_PLAN.md`'s §7 Decision log (after the 2026-07-31 `SettingsRepository` entry):

```markdown
| 2026-08-01 | `MusicController` design (#41, `docs/superpowers/specs/2026-08-01-music-controller-design.md`): pause/resume modeled as a per-phase desired-state comparison against an internally tracked `pausedByUs` flag (handles `MusicSettings`' independent `pauseDuringRest`/`pauseDuringWork` booleans, including both-on/both-off, without special-casing). Ducking uses a fixed ~1500ms hold after `duck()` rather than a real cue-completion signal, since `SoundPool` (via `CueSoundPlayer`) has no completion callback — accepted as simple and sufficient for MVP over extending `CueSoundPlayer`'s already-shipped, tested API. `AudioManager` access goes through a new `MediaSessionAdapter` interface (mirrors `SoundPoolAdapter`) so `MediaKeyMusicController` stays JVM-testable with a fake, consistent with the rest of `core/` avoiding Robolectric. Controller resumes music on workout end (`Finished`/`Idle`) if it left playback paused, beyond the issue's literal phase-change scope, to match the "auto pause/resume" USP framing rather than leaving music stuck paused after a workout. |
```

- [ ] **Step 2: Commit**

```bash
git add docs/MASTER_PLAN.md
git commit -m "docs: record MusicController design decisions (#41)"
```
