# Audio Focus Loss Handling (Calls) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Auto-pause the workout timer for the duration of an incoming/active phone call (configurable, default on) and resume it correctly when the call ends, without ever leaving the workout or the ducking state inconsistent.

**Architecture:** A new `CallStateSource` interface (`core/audio`), backed by `AudioManager.mode` (a real `OnModeChangedListener` on API 31+, light polling below that — no permission needed either way), is completely decoupled from `MusicController`/`AudioFocusRequest`/ducking. A new self-starting `CallPauseCoordinator` singleton (`core/data`, same construction-only-injection pattern as `CueSoundPlayer`/`MediaKeyMusicController`) collects it alongside `WorkoutStateRepository.state` and a new `pauseOnCallEnabled` toggle in `AppSettings`, pausing/resuming the workout around a call while tracking whether *it* was the one that paused (mirrors `MediaKeyMusicController`'s `pausedByUs` pattern) so a user's own manual pause is never overridden. Separately, `AndroidMediaSessionAdapter`'s existing duck-focus `AudioFocusRequest` gets a real `OnAudioFocusChangeListener` (currently a no-op) so a focus loss during a duck burst doesn't leave a stale request reference behind.

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, AndroidX DataStore (Preferences), kotlinx-coroutines (`callbackFlow`, `Flow`), JUnit 4 + kotlinx-coroutines-test.

**Spec:** `docs/superpowers/specs/2026-08-13-audio-focus-call-handling-design.md`

## Global Constraints

- English everywhere: code, comments, docs, commit messages.
- Conventional Commits (`feat:`, `test:`, `docs:`, …) on every commit.
- `TimerEngine` stays pure Kotlin, timing math uses `elapsedRealtime` deltas, music players only touched through `MusicController` — none of that is touched by this plan, noted only because it's a project-wide rule. This plan deliberately does **not** touch `MusicController`/`pausedByUs` at all (see spec).
- TDD for engine/logic code (`SettingsRepository`, `CallPauseCoordinator`, `AppSettingsViewModel` — all covered by JVM unit tests here). `AndroidCallStateSource` and the `AndroidMediaSessionAdapter` listener fix are Android-glue with no fake seam (same standing precedent as `AndroidMediaSessionAdapter`/`WorkoutWakeLock` today) — verified on-device, not unit-tested. No instrumented Compose UI tests exist anywhere in this project yet (no CI emulator step); the new Settings row is verified manually on-device.
- Run `./gradlew ktlintCheck detekt` after every task before committing; `./gradlew ktlintFormat` auto-fixes style violations.
- `compileSdk = 36`, `minSdk = 26`, `targetSdk = 35` (`app/build.gradle.kts`) — the `AudioManager.OnModeChangedListener` gate in this plan is `Build.VERSION_CODES.S` (API 31), since that API doesn't exist below it; the polling fallback covers `minSdk` 26 through 30.
- This machine has 4 GB RAM — do not raise Gradle heap settings in `gradle.properties`. Give first builds a 600000 ms timeout.
- Needs `local.properties` with `sdk.dir` (on this machine: `/opt/android-sdk`).

---

### Task 1: `AppSettings` + `SettingsRepository` — `pauseOnCallEnabled`

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/AppSettings.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepository.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepositoryTest.kt`

**Interfaces:**
- Produces: `AppSettings.pauseOnCallEnabled: Boolean` (default `true`), `SettingsRepository.appSettings: Flow<AppSettings>` (now including the new field), `suspend fun SettingsRepository.updatePauseOnCallEnabled(enabled: Boolean)` — all consumed by Task 2 (`CallPauseCoordinator`) and Task 6 (`AppSettingsViewModel`).

- [ ] **Step 1: Write the failing tests**

Add these two test methods to `SettingsRepositoryTest` (inside the existing `class SettingsRepositoryTest { ... }` body, same style as the other `appSettings`-related tests):

```kotlin
    @Test
    fun `pauseOnCallEnabled defaults to true`() =
        runBlocking {
            val job = Job()
            val repository =
                createRepository(
                    CoroutineScope(Dispatchers.IO + job),
                    File(tempFolder.root, "workout_config.preferences_pb"),
                    File(tempFolder.root, "music_settings.preferences_pb"),
                    File(tempFolder.root, "app_settings.preferences_pb"),
                )

            assertEquals(true, repository.appSettings.first().pauseOnCallEnabled)
            job.cancelAndJoin()
        }

    @Test
    fun `updatePauseOnCallEnabled persists across a fresh DataStore instance on the same file`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val appFile = File(tempFolder.root, "app_settings.preferences_pb")
            val job1 = Job()
            createRepository(CoroutineScope(Dispatchers.IO + job1), workoutFile, musicFile, appFile)
                .updatePauseOnCallEnabled(false)
            job1.cancelAndJoin()

            val job2 = Job()
            val reopened =
                reopenRepositoryAfterRelease(CoroutineScope(Dispatchers.IO + job2), workoutFile, musicFile, appFile)
            assertEquals(false, reopened.appSettings.first().pauseOnCallEnabled)
            job2.cancelAndJoin()
        }
```

Also update the existing `every field round-trips together across a fresh set of DataStore instances` test so it actually proves this new field round-trips too (currently it would pass vacuously since both sides would share the same default). In `repository1`'s update calls, add:

```kotlin
            repository1.updatePauseOnCallEnabled(false)
```

right after `repository1.updateKeepScreenOnEnabled(false)`. Then in the final `AppSettings(...)` assertion, add the field:

```kotlin
            assertEquals(
                AppSettings(theme = AppTheme.LIGHT, hapticsEnabled = false, keepScreenOnEnabled = false, pauseOnCallEnabled = false),
                repository2.appSettings.first(),
            )
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.SettingsRepositoryTest"`
Expected: FAIL — `pauseOnCallEnabled`/`updatePauseOnCallEnabled` are unresolved references, and the modified round-trip test fails to compile for the same reason.

- [ ] **Step 3: Add the field to `AppSettings.kt`**

```kotlin
data class AppSettings(
    val theme: AppTheme = AppTheme.SYSTEM,
    val hapticsEnabled: Boolean = true,
    val keepScreenOnEnabled: Boolean = true,
    val pauseOnCallEnabled: Boolean = true,
)
```

- [ ] **Step 4: Wire it through `SettingsRepository.kt`**

Add a new key next to the existing app-settings keys (after `keepScreenOnEnabledKey`):

```kotlin
private val pauseOnCallEnabledKey = booleanPreferencesKey("pause_on_call_enabled")
```

Add the field to the `appSettings` flow's mapping (after `keepScreenOnEnabled = ...`):

```kotlin
                    pauseOnCallEnabled = prefs[pauseOnCallEnabledKey] ?: defaultAppSettings.pauseOnCallEnabled,
```

Add a new update function next to `updateKeepScreenOnEnabled` (before `markOnboardingSeen`):

```kotlin
        suspend fun updatePauseOnCallEnabled(enabled: Boolean) =
            updatePreference(appSettingsStore, pauseOnCallEnabledKey, enabled)
```

- [ ] **Step 5: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.SettingsRepositoryTest"`
Expected: PASS (all tests, including the pre-existing ones).

- [ ] **Step 6: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS. If ktlint fails on formatting only, run `./gradlew ktlintFormat` then re-run `ktlintCheck`.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/AppSettings.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepository.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepositoryTest.kt
git commit -m "feat: add pauseOnCallEnabled to AppSettings"
```

---

### Task 2: `CallStateSource` + `CallPauseCoordinator` — pause/resume decision logic

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/CallStateSource.kt`
- Create: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/FakeCallStateSource.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/CallPauseCoordinator.kt`
- Test: Create `app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/CallPauseCoordinatorTest.kt`

**Interfaces:**
- Consumes: `AppSettings.pauseOnCallEnabled`, `SettingsRepository.appSettings: Flow<AppSettings>`, `SettingsRepository.updatePauseOnCallEnabled` (Task 1); `WorkoutStateRepository.state: StateFlow<WorkoutState>`, `.pause()`, `.resume()`, `.start()`, `.stop()` (existing); `ApplicationScope` qualifier (existing).
- Produces: `interface CallStateSource { val isInCall: Flow<Boolean> }`, `class CallPauseCoordinator @Inject constructor(callStateSource: CallStateSource, settingsRepository: SettingsRepository, repository: WorkoutStateRepository, @ApplicationScope scope: CoroutineScope)` — consumed by Task 3 (real `CallStateSource` impl bound against the interface) and Task 5 (`WorkoutService` injects `CallPauseCoordinator`).

- [ ] **Step 1: Create the `CallStateSource` interface**

```kotlin
// app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/CallStateSource.kt
package io.github.lespelos.punchtimer.core.audio

import kotlinx.coroutines.flow.Flow

interface CallStateSource {
    val isInCall: Flow<Boolean>
}
```

- [ ] **Step 2: Create the test fake**

```kotlin
// app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/FakeCallStateSource.kt
package io.github.lespelos.punchtimer.core.audio

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeCallStateSource : CallStateSource {
    private val _isInCall = MutableStateFlow(false)
    override val isInCall: Flow<Boolean> = _isInCall

    fun setInCall(inCall: Boolean) {
        _isInCall.value = inCall
    }
}
```

- [ ] **Step 3: Write the failing tests for `CallPauseCoordinator`**

```kotlin
// app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/CallPauseCoordinatorTest.kt
package io.github.lespelos.punchtimer.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.lespelos.punchtimer.core.audio.FakeCallStateSource
import io.github.lespelos.punchtimer.core.timer.TestClock
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private val CONFIG =
    WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 60_000, restDurationMs = 0, warningOffsetMs = 0)

@OptIn(ExperimentalCoroutinesApi::class)
class CallPauseCoordinatorTest {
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
        val appStore =
            PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { tempFolder.newFile("app_settings.preferences_pb") },
            )
        return SettingsRepository(workoutStore, musicStore, appStore)
    }

    @Test
    fun `call starting while running and unpaused pauses the workout`() =
        runTest {
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val callStateSource = FakeCallStateSource()
            CallPauseCoordinator(callStateSource, settings, repository, backgroundScope)
            runCurrent()

            repository.start(CONFIG)
            runCurrent()
            callStateSource.setInCall(true)
            runCurrent()

            val state = repository.state.value as WorkoutState.Running
            assertTrue(state.isPaused)
        }

    @Test
    fun `call ending after we paused resumes the workout`() =
        runTest {
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val callStateSource = FakeCallStateSource()
            CallPauseCoordinator(callStateSource, settings, repository, backgroundScope)
            runCurrent()

            repository.start(CONFIG)
            runCurrent()
            callStateSource.setInCall(true)
            runCurrent()
            callStateSource.setInCall(false)
            runCurrent()

            val state = repository.state.value as WorkoutState.Running
            assertFalse(state.isPaused)
        }

    @Test
    fun `call starting while user already paused does not later auto-resume on call end`() =
        runTest {
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val callStateSource = FakeCallStateSource()
            CallPauseCoordinator(callStateSource, settings, repository, backgroundScope)
            runCurrent()

            repository.start(CONFIG)
            runCurrent()
            repository.pause()
            runCurrent()
            callStateSource.setInCall(true)
            runCurrent()
            callStateSource.setInCall(false)
            runCurrent()

            val state = repository.state.value as WorkoutState.Running
            assertTrue(state.isPaused)
        }

    @Test
    fun `call during an idle workout is a no-op`() =
        runTest {
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val callStateSource = FakeCallStateSource()
            CallPauseCoordinator(callStateSource, settings, repository, backgroundScope)
            runCurrent()

            callStateSource.setInCall(true)
            runCurrent()
            callStateSource.setInCall(false)
            runCurrent()

            assertEquals(WorkoutState.Idle, repository.state.value)
        }

    @Test
    fun `disabled setting means a call never pauses the workout`() =
        runTest {
            val settings = createSettingsRepository()
            settings.updatePauseOnCallEnabled(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val callStateSource = FakeCallStateSource()
            CallPauseCoordinator(callStateSource, settings, repository, backgroundScope)
            runCurrent()

            repository.start(CONFIG)
            runCurrent()
            callStateSource.setInCall(true)
            runCurrent()

            val state = repository.state.value as WorkoutState.Running
            assertFalse(state.isPaused)
        }

    @Test
    fun `call ending after the workout was stopped mid-call does not resume it`() =
        runTest {
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val callStateSource = FakeCallStateSource()
            CallPauseCoordinator(callStateSource, settings, repository, backgroundScope)
            runCurrent()

            repository.start(CONFIG)
            runCurrent()
            callStateSource.setInCall(true)
            runCurrent()
            repository.stop()
            runCurrent()
            callStateSource.setInCall(false)
            runCurrent()

            assertEquals(WorkoutState.Idle, repository.state.value)
        }
}
```

- [ ] **Step 4: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.CallPauseCoordinatorTest"`
Expected: FAIL to compile — `CallPauseCoordinator` is an unresolved reference.

- [ ] **Step 5: Implement `CallPauseCoordinator`**

```kotlin
// app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/CallPauseCoordinator.kt
package io.github.lespelos.punchtimer.core.data

import io.github.lespelos.punchtimer.core.audio.CallStateSource
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Self-starting like [io.github.lespelos.punchtimer.core.audio.CueSoundPlayer]: constructing it
 *  (via Hilt injection into [io.github.lespelos.punchtimer.service.WorkoutService]) is what
 *  subscribes it to [CallStateSource.isInCall]. Auto-pauses/resumes the workout timer around a
 *  phone call, entirely independent of
 *  [io.github.lespelos.punchtimer.core.audio.MusicController]/`pausedByUs` - the user's music app
 *  reacts to the call's own audio focus request on its own, with no involvement from this class. */
@Singleton
class CallPauseCoordinator
    @Inject
    constructor(
        callStateSource: CallStateSource,
        settingsRepository: SettingsRepository,
        private val repository: WorkoutStateRepository,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val pauseOnCallEnabled =
            settingsRepository.appSettings
                .map { it.pauseOnCallEnabled }
                .stateIn(scope, SharingStarted.Eagerly, true)

        // Only one flow (isInCall) ever drives writes to this field, all from the single collector
        // below - no cross-coroutine interleaving risk to guard against, unlike
        // MediaKeyMusicController's pausedByUs (which two independently-scheduled flows write to).
        private var pausedByCall = false

        init {
            scope.launch {
                callStateSource.isInCall.collect { inCall -> handleCallStateChange(inCall) }
            }
        }

        private suspend fun handleCallStateChange(inCall: Boolean) {
            val state = repository.state.value
            if (inCall) {
                if (pauseOnCallEnabled.value && state is WorkoutState.Running && !state.isPaused) {
                    repository.pause()
                    pausedByCall = true
                }
            } else if (pausedByCall) {
                pausedByCall = false
                val current = repository.state.value
                if (current is WorkoutState.Running && current.isPaused) {
                    repository.resume()
                }
            }
        }
    }
```

- [ ] **Step 6: Run tests to verify they pass, and lint**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.CallPauseCoordinatorTest"`
Expected: PASS (all six tests).

Run: `./gradlew ktlintCheck detekt`
Expected: PASS. If ktlint fails on formatting only, run `./gradlew ktlintFormat` then re-run `ktlintCheck`.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/CallStateSource.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/FakeCallStateSource.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/CallPauseCoordinator.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/CallPauseCoordinatorTest.kt
git commit -m "feat: add CallPauseCoordinator to pause/resume the workout around a call"
```

---

### Task 3: `AndroidCallStateSource` — real `AudioManager.mode`-backed implementation

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/AndroidCallStateSource.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/CallStateModule.kt`

**Interfaces:**
- Consumes: `CallStateSource` (Task 2).
- Produces: `AndroidCallStateSource` bound to `CallStateSource` via Hilt — consumed transitively by `CallPauseCoordinator` (Task 2) once `WorkoutService` injects it (Task 5).

No unit test for this task (Android-glue with no fake seam — same standing precedent as `AndroidMediaSessionAdapter`/`WorkoutWakeLock`); verified by a full build and later on-device.

- [ ] **Step 1: Create `AndroidCallStateSource.kt`**

```kotlin
// app/src/main/kotlin/io/github/lespelos/punchtimer/di/AndroidCallStateSource.kt
package io.github.lespelos.punchtimer.di

import android.content.Context
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lespelos.punchtimer.core.audio.CallStateSource
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import javax.inject.Inject

private const val POLL_INTERVAL_MS = 1_000L

private fun Int.isCallMode() =
    this == AudioManager.MODE_RINGTONE ||
        this == AudioManager.MODE_IN_CALL ||
        this == AudioManager.MODE_IN_COMMUNICATION ||
        this == AudioManager.MODE_CALL_SCREENING

/** Detects a phone call via [AudioManager.mode] rather than [android.telephony.TelephonyManager] -
 *  needs no permission (unlike TelephonyManager's call-state APIs) and is completely decoupled from
 *  [io.github.lespelos.punchtimer.core.audio.MusicController]'s [android.media.AudioFocusRequest]-
 *  based ducking (#56 design spec: a continuous focus hold to detect calls at any point in the
 *  workout would keep the user's music ducked for the whole workout, not just around cues). */
class AndroidCallStateSource
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : CallStateSource {
        private val audioManager = context.getSystemService(AudioManager::class.java)

        override val isInCall: Flow<Boolean> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                callbackFlow {
                    val listener = AudioManager.OnModeChangedListener { mode -> trySend(mode.isCallMode()) }
                    trySend(audioManager.mode.isCallMode())
                    audioManager.addOnModeChangedListener(ContextCompat.getMainExecutor(context), listener)
                    awaitClose { audioManager.removeOnModeChangedListener(listener) }
                }
            } else {
                // No push-based API below API 31. Polling a plain getter is not comparable in cost
                // to a wake lock or a continuous AudioFocusRequest.
                flow {
                    while (currentCoroutineContext().isActive) {
                        emit(audioManager.mode.isCallMode())
                        delay(POLL_INTERVAL_MS)
                    }
                }
            }.distinctUntilChanged()
    }
```

- [ ] **Step 2: Create `CallStateModule.kt`**

```kotlin
// app/src/main/kotlin/io/github/lespelos/punchtimer/di/CallStateModule.kt
package io.github.lespelos.punchtimer.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.lespelos.punchtimer.core.audio.CallStateSource

@Module
@InstallIn(SingletonComponent::class)
abstract class CallStateModule {
    @Binds
    abstract fun bindCallStateSource(impl: AndroidCallStateSource): CallStateSource
}
```

- [ ] **Step 3: Build to verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS. If ktlint fails on formatting (e.g. import ordering), run `./gradlew ktlintFormat` then re-run `ktlintCheck`.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/di/AndroidCallStateSource.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/di/CallStateModule.kt
git commit -m "feat: add AudioManager.mode-backed CallStateSource implementation"
```

---

### Task 4: Fix `AndroidMediaSessionAdapter`'s duck-focus listener

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/AndroidMediaSessionAdapter.kt`

**Interfaces:** No signature changes — `MediaSessionAdapter`'s public API (`dispatchMediaKey`, `requestDuck`, `abandonDuck`) is unchanged.

Unrelated to call detection, but still in the issue's exit criteria ("music not left paused/ducked indefinitely after the interrupting app releases focus"). No unit test (this class has none today, same precedent as Task 3); verified by a full build and later on-device (e.g. a call arriving during a duck burst).

- [ ] **Step 1: Replace the no-op listener**

In `requestDuck()`, replace:

```kotlin
                    // Required by AudioFocusRequest.Builder even though we don't react to focus
                    // changes ourselves - reacting to transient loss (e.g. calls) is Phase 4 scope
                    // (risk register: "Audio-focus loss (calls)").
                    .setOnAudioFocusChangeListener { }
```

with:

```kotlin
                    // If something else (e.g. a call) preempts this request outright, null out our
                    // own reference so a later abandonDuck() is a safe no-op instead of operating on
                    // a request the OS already invalidated (#56). Transient variants don't revoke a
                    // MAY_DUCK request the same way, so only AUDIOFOCUS_LOSS is handled here.
                    .setOnAudioFocusChangeListener { focusChange ->
                        if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
                            focusRequest = null
                        }
                    }
```

- [ ] **Step 2: Build to verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/di/AndroidMediaSessionAdapter.kt
git commit -m "fix: clear stale duck focus request on AUDIOFOCUS_LOSS"
```

---

### Task 5: Wire `CallPauseCoordinator` into `WorkoutService`

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutService.kt`

**Interfaces:** No new public API — this task only triggers Hilt construction of the Task 2/3 singleton chain.

Pure DI wiring, same pattern as the existing `cuePlayer`/`musicController` fields — no dedicated test (those two have none either).

- [ ] **Step 1: Add the field**

Add this import alongside the existing ones:

```kotlin
import io.github.lespelos.punchtimer.core.data.CallPauseCoordinator
```

Add this field directly after the existing `musicController` field:

```kotlin
    // Never referenced directly below - injecting it is what makes Hilt construct this singleton,
    // which is what subscribes it to CallStateSource.isInCall and SettingsRepository.appSettings.
    // Nothing else in the app injects CallPauseCoordinator, so without this field a call would
    // never pause/resume the workout.
    @Inject
    lateinit var callPauseCoordinator: CallPauseCoordinator
```

- [ ] **Step 2: Build to verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Run the full unit test suite**

Run: `./gradlew testDebugUnitTest`
Expected: PASS (everything, including all pre-existing tests — this task doesn't change behavior tests can observe, but confirms nothing else broke).

- [ ] **Step 4: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutService.kt
git commit -m "feat: wire CallPauseCoordinator into WorkoutService"
```

---

### Task 6: `AppSettingsUiState` + `AppSettingsViewModel` — `pauseOnCallEnabled`

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsUiState.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsViewModel.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsViewModelTest.kt`

**Interfaces:**
- Consumes: `AppSettings.pauseOnCallEnabled`, `SettingsRepository.updatePauseOnCallEnabled` (Task 1).
- Produces: `AppSettingsUiState.pauseOnCallEnabled: Boolean`, `AppSettingsViewModel.onPauseOnCallChanged(enabled: Boolean)` — consumed by Task 7 (`AppSettingsScreen`).

- [ ] **Step 1: Write the failing tests**

Add these two test methods to `AppSettingsViewModelTest` (inside the existing class body, same style as the haptics/keep-screen-on tests):

```kotlin
    @Test
    fun `initial state loads pauseOnCallEnabled`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updatePauseOnCallEnabled(false)

            val viewModel = AppSettingsViewModel(repository)
            val state = viewModel.uiState.first { it.isLoaded }

            assertFalse(state.pauseOnCallEnabled)
        }

    @Test
    fun `toggling pause on call updates state and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = AppSettingsViewModel(repository)
            viewModel.uiState.first { it.isLoaded }

            viewModel.onPauseOnCallChanged(false)

            assertFalse(viewModel.uiState.value.pauseOnCallEnabled)
            assertFalse(repository.appSettings.first { !it.pauseOnCallEnabled }.pauseOnCallEnabled)
        }
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.settings.AppSettingsViewModelTest"`
Expected: FAIL — `pauseOnCallEnabled`/`onPauseOnCallChanged` are unresolved references.

- [ ] **Step 3: Add the field to `AppSettingsUiState.kt`**

```kotlin
data class AppSettingsUiState(
    val theme: AppTheme = AppTheme.SYSTEM,
    val hapticsEnabled: Boolean = true,
    val keepScreenOnEnabled: Boolean = true,
    val pauseOnCallEnabled: Boolean = true,
    val hasRequestedNotificationPermission: Boolean = false,
    val isLoaded: Boolean = false,
)
```

- [ ] **Step 4: Load and expose it in `AppSettingsViewModel.kt`**

In the `init` block, add `pauseOnCallEnabled = app.pauseOnCallEnabled` to the `_uiState.update { it.copy(...) }` call, alongside `keepScreenOnEnabled = app.keepScreenOnEnabled`:

```kotlin
                _uiState.update {
                    it.copy(
                        theme = app.theme,
                        hapticsEnabled = app.hapticsEnabled,
                        keepScreenOnEnabled = app.keepScreenOnEnabled,
                        pauseOnCallEnabled = app.pauseOnCallEnabled,
                        hasRequestedNotificationPermission = hasRequestedNotificationPermission,
                        isLoaded = true,
                    )
                }
```

Add a new method next to `onKeepScreenOnChanged`:

```kotlin
        fun onPauseOnCallChanged(enabled: Boolean) {
            _uiState.update { it.copy(pauseOnCallEnabled = enabled) }
            viewModelScope.launch { settingsRepository.updatePauseOnCallEnabled(enabled) }
        }
```

- [ ] **Step 5: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.settings.AppSettingsViewModelTest"`
Expected: PASS (all tests, including the pre-existing ones).

- [ ] **Step 6: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS. If ktlint fails on formatting only, run `./gradlew ktlintFormat` then re-run `ktlintCheck`.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsUiState.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsViewModel.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsViewModelTest.kt
git commit -m "feat: load and update pauseOnCallEnabled in AppSettingsViewModel"
```

---

### Task 7: `AppSettingsScreen` — new Switch row

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsScreen.kt`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:** Consumes `AppSettingsUiState.pauseOnCallEnabled` and `AppSettingsViewModel.onPauseOnCallChanged` (Task 6); consumes the existing `SettingsSwitchRow` composable (`app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/SettingsSwitchRow.kt`, unchanged).

No automated test (no instrumented Compose UI tests exist in this project — same standing precedent as every other Composable-only change). Verified manually on-device as part of this issue's device-verification pass (Task 8 references this).

- [ ] **Step 1: Add the string resource**

In `app/src/main/res/values/strings.xml`, add this line directly after `app_settings_label_keep_screen_on`:

```xml
  <string name="app_settings_label_pause_on_call">Pause workout during calls</string>
```

- [ ] **Step 2: Thread the new callback through `AppSettingsScreen.kt`**

In `AppSettingsScreen` (the top-level `@Composable fun AppSettingsScreen`), add `onPauseOnCallChanged = viewModel::onPauseOnCallChanged` to the `AppSettingsScreenContent(...)` call, alongside `onKeepScreenOnChanged = viewModel::onKeepScreenOnChanged`.

In `AppSettingsScreenContent`, add a new parameter `onPauseOnCallChanged: (Boolean) -> Unit` (next to `onKeepScreenOnChanged`), and pass it through to `AppSettingsBody(...)`.

In `AppSettingsBody`, add the same new parameter `onPauseOnCallChanged: (Boolean) -> Unit`, and add a new row directly after the `keepScreenOnEnabled` `SettingsSwitchRow` call and before the `Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU` block:

```kotlin
        SettingsSwitchRow(
            label = stringResource(R.string.app_settings_label_pause_on_call),
            checked = uiState.pauseOnCallEnabled,
            onCheckedChange = onPauseOnCallChanged,
        )
```

- [ ] **Step 3: Build to verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Run the full unit test suite**

Run: `./gradlew testDebugUnitTest`
Expected: PASS (everything).

- [ ] **Step 5: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS. If ktlint fails on formatting (e.g. the now-longer parameter lists), run `./gradlew ktlintFormat` then re-run `ktlintCheck`.

- [ ] **Step 6: Assemble the debug APK**

Run: `./gradlew assembleDebug`
Expected: BUILD SUCCESSFUL. This is the build to sideload/install for the manual on-device verification referenced in Task 8.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsScreen.kt \
        app/src/main/res/values/strings.xml
git commit -m "feat: add pause-on-call Switch row to AppSettingsScreen"
```

---

### Task 8: Update `MASTER_PLAN.md` decision log

**Files:**
- Modify: `docs/MASTER_PLAN.md`

Required by the project's update protocol: any scope/architecture decision gets a dated decision-log entry in the same PR as the work. The exact entry text was already drafted during brainstorming — see the design spec's own "Decision log entry" section.

- [ ] **Step 1: Add the decision log entry**

Open `docs/MASTER_PLAN.md`, find the decision log table (the dated-entry rows that already include the 2026-08-13 entry about #55's device verification), and add a new row:

```markdown
| 2026-08-13 | Audio focus loss handling / calls design (#56, `docs/superpowers/specs/2026-08-13-audio-focus-call-handling-design.md`): pivoted away from the issue's original `AudioFocusRequest`-based framing after design review found that detecting a call at any point in the workout (not just during existing duck bursts) requires holding audio focus continuously, which would keep any focus-respecting music app ducked for the whole workout rather than just around cues — rejected as incompatible with #41's ducking design. Calls are instead detected via `AudioManager.mode` (`CallStateSource`/`AndroidCallStateSource`), which needs no permission and no audio focus, decoupled entirely from `MusicController`. A new `CallPauseCoordinator` singleton auto-pauses/resumes the workout timer around a call, gated by a new `pauseOnCallEnabled` toggle (default on) in #54's `AppSettingsScreen`; music itself is left to the user's player, which already reacts to the call's own focus request independently. The general "another app takes over playback" (non-call) scenario has no equivalent fix and moved to the ideas backlog. Separately, `AndroidMediaSessionAdapter`'s duck-focus listener (previously a no-op) now clears its stale request reference on `AUDIOFOCUS_LOSS`, closing the issue's "music not left ducked indefinitely" exit criterion. |
```

(Match the exact table row formatting of the surrounding entries.)

Also add this row to the risk register's Ideas backlog section (§5), matching the existing bullet style:

```markdown
- "Another app takes over playback" (non-call, permanent `AUDIOFOCUS_LOSS`) is not handled by #56's call-pause feature — no fix compatible with the ducking design (#41) without holding audio focus continuously, which would duck the user's music for the whole workout. Revisit only if a mechanism is found that doesn't have that side effect.
```

- [ ] **Step 2: Update the "Current phase" line**

Find the line near the top of `docs/MASTER_PLAN.md`:

```markdown
**Current phase: Phase 4 — Robustness & polish** _(epic #4 decomposed into 5 sub-issues; #54 and #55 done, both device-verified; #56 audio focus loss handling next)_
_Last updated: 2026-08-13_
```

Update it to reflect #56 now being implemented (leave "device-verified, exit criteria checked" for #56 itself unchecked until manual device verification actually happens post-merge — same pattern #54/#55 followed):

```markdown
**Current phase: Phase 4 — Robustness & polish** _(epic #4 decomposed into 5 sub-issues; #54, #55, and #56 implemented; #56 pending device verification before its exit criteria are checked; #57 in-workout experience next)_
_Last updated: 2026-08-13_
```

(If the actual date this step runs is later than 2026-08-13, use that day's date instead, both in the decision log entry and the "Last updated" line.)

- [ ] **Step 3: Commit**

```bash
git add docs/MASTER_PLAN.md
git commit -m "docs: record #56 audio focus / call handling design decision"
```

---

## After all tasks: PR

Open a PR from this branch (`feat-4.3`) to `main` with `Closes #56` in the description, so the issue auto-closes on merge — same as #54/#55. Leave #56's exit-criteria checkboxes in the GitHub issue unchecked until manual on-device verification has actually happened (a real or simulated incoming call, both with the setting on and off, ideally on an API 31+ device for the push-based path); check them off (and confirm via an issue comment, same pattern as #54/#55) once that's done.
