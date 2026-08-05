# Music & sound settings + completion screen — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship the Music & sound settings screen and a real session summary on the completion screen, closing out epic #3's remaining sub-issue (#44).

**Architecture:** Two new Compose screens (`MusicSettingsScreen`, plus a rewritten `TimerCompleteScreen`) each backed by a `@HiltViewModel` following the exact write-through pattern already established by `HomeViewModel`/`TimerViewModel` (#42/#43). New `settings` nav route reached via a gear icon on Home. One pre-existing bug fixed: `CueSoundPlayer` never read `MusicSettings.cueSoundsEnabled`.

**Tech Stack:** Kotlin, Jetpack Compose (Material3), Hilt, DataStore (via `SettingsRepository`), JUnit4 + kotlinx-coroutines-test (JVM unit tests, no Robolectric/instrumented tests).

**Spec:** `docs/superpowers/specs/2026-08-05-music-settings-completion-screen-design.md`

## Global Constraints

- English everywhere: code, comments, commit messages.
- Conventional Commits format for every commit (`feat:`, `fix:`, `test:`, `docs:`, `chore:`).
- TDD for logic code (`CueSoundPlayer`, both new ViewModels): write the failing test before the implementation.
- Every task that touches Kotlin source **must** run `./gradlew ktlintCheck detekt` as an explicit step before committing — do not assume it's implied by the test run.
- This dev machine has 4GB RAM: do not raise Gradle heap settings in `gradle.properties`; allow generous timeouts (10 min+) for Gradle invocations, especially the first one in a fresh shell.
- `docs/MASTER_PLAN.md` must be updated (decision log + status) in the same PR as this work — done in the final task.
- No instrumented Compose UI tests (`androidTest`) — standing deferral from #42/#43, not revisited here.
- Working branch: `worktree-music-settings-completion-44` (already created off `main`).

---

## File Structure

```
gradle/libs.versions.toml                                  — modify: add material-icons-core library entry
app/build.gradle.kts                                        — modify: add material-icons-core dependency

app/src/main/kotlin/.../core/audio/CueSoundPlayer.kt         — modify: gate play() on cueSoundsEnabled
app/src/test/kotlin/.../core/audio/CueSoundPlayerTest.kt     — modify: new settings param + 1 new test

app/src/main/kotlin/.../ui/settings/MusicSettingsUiState.kt      — create
app/src/main/kotlin/.../ui/settings/MusicSettingsViewModel.kt    — create
app/src/test/kotlin/.../ui/settings/MusicSettingsViewModelTest.kt — create
app/src/main/kotlin/.../ui/settings/MusicSettingsScreen.kt        — create

app/src/main/kotlin/.../ui/home/HomeScreen.kt                — modify: TopAppBar + gear IconButton + onSettingsClick param
app/src/main/kotlin/.../ui/navigation/PunchTimerNavGraph.kt  — modify: add SETTINGS_ROUTE

app/src/main/kotlin/.../ui/timer/TimerCompleteUiState.kt      — create
app/src/main/kotlin/.../ui/timer/TimerCompleteViewModel.kt    — create
app/src/test/kotlin/.../ui/timer/TimerCompleteViewModelTest.kt — create
app/src/main/kotlin/.../ui/timer/TimerCompleteScreen.kt        — modify: render summary via ViewModel

app/src/main/res/values/strings.xml                          — modify: new strings, spread across tasks 2/3/4/6
docs/MASTER_PLAN.md                                           — modify: decision log + phase status (final task)
```

`.../` abbreviates `io/github/lespelos/punchtimer/` throughout this plan.

---

### Task 1: Fix `CueSoundPlayer` to respect `cueSoundsEnabled`

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/CueSoundPlayer.kt`
- Modify: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/CueSoundPlayerTest.kt`

**Interfaces:**
- Consumes: `SettingsRepository` (existing, `core/data/SettingsRepository.kt`), `MusicSettings` (existing, `core/data/MusicSettings.kt`).
- Produces: `CueSoundPlayer(soundPool: SoundPoolAdapter, settingsRepository: SettingsRepository, repository: WorkoutStateRepository, scope: CoroutineScope)` — constructor signature changes (new second parameter). No other file besides this test currently constructs `CueSoundPlayer` directly (Hilt field-injects it in `WorkoutService`), so no other call sites need updating.

- [ ] **Step 1: Write the failing test**

Add a `TemporaryFolder` rule, a `createSettingsRepository()` helper (mirroring the existing pattern in `MediaKeyMusicControllerTest.kt`), thread `settings` through all 4 existing `CueSoundPlayer(...)` construction calls, and add one new test. Replace the full contents of `CueSoundPlayerTest.kt` with:

```kotlin
package io.github.lespelos.punchtimer.core.audio

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.TestClock
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class CueSoundPlayerTest {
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
    fun `construction preloads both cues`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)

            CueSoundPlayer(adapter, settings, repository, backgroundScope)

            assertEquals(listOf(Cue.GONG.rawResId, Cue.BIP.rawResId), adapter.loadedResIds)
        }

    @Test
    fun `event delivered before load completes still plays once loading finishes`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            CueSoundPlayer(adapter, settings, repository, backgroundScope)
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
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            CueSoundPlayer(adapter, settings, repository, backgroundScope)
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
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            CueSoundPlayer(adapter, settings, repository, backgroundScope)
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
            // TimerEngine polls every 200ms (DEFAULT_TICK_INTERVAL_MS), it does not check continuously.
            // remaining <= 500 is first observed at the tick landing on elapsed=1_600 (remaining=400),
            // since ticks land on multiples of 200 and elapsed=1_500 itself is never itself sampled.
            advanceTimeBy(1_600) // crosses the warning offset at the next 200ms tick -> WarningReached -> BIP
            runCurrent()
            assertEquals(listOf(2), adapter.playedSoundIds) // BIP still plays fine

            // cumulative elapsed=2_000: Work1 -> Rest1, PhaseChanged -> GONG (failed load, silently no-ops)
            advanceTimeBy(400)
            runCurrent()
            assertEquals(listOf(2), adapter.playedSoundIds) // no new entry: GONG unavailable, readiness wasn't wedged
        }

    @Test
    fun `no cue plays when cueSoundsEnabled is false`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val settings = createSettingsRepository()
            settings.updateCueSoundsEnabled(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            CueSoundPlayer(adapter, settings, repository, backgroundScope)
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
            advanceTimeBy(1_000) // would be PhaseChanged -> GONG if enabled
            runCurrent()

            assertTrue(adapter.playedSoundIds.isEmpty())
        }
}
```

- [ ] **Step 2: Run tests to verify they fail to compile**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.audio.CueSoundPlayerTest"`
Expected: FAIL — compile error, `CueSoundPlayer(adapter, repository, backgroundScope)` no longer matches any constructor once you also update `CueSoundPlayer.kt` in the next step, or (if you run this before touching `CueSoundPlayer.kt`) the test itself fails to compile because `updateCueSoundsEnabled`/the extra argument don't line up yet. Either way, confirm it's RED before proceeding.

- [ ] **Step 3: Implement the fix**

Replace the full contents of `CueSoundPlayer.kt`:

```kotlin
package io.github.lespelos.punchtimer.core.audio

import io.github.lespelos.punchtimer.core.data.MusicSettings
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.di.ApplicationScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val LOAD_SUCCESS_STATUS = 0

@Singleton
class CueSoundPlayer
    @Inject
    constructor(
        private val soundPool: SoundPoolAdapter,
        settingsRepository: SettingsRepository,
        repository: WorkoutStateRepository,
        @ApplicationScope scope: CoroutineScope,
    ) {
        private val soundIds = mutableMapOf<Cue, Int?>()
        private val readyDeferred = CompletableDeferred<Unit>()
        private var pendingLoads = Cue.entries.size

        private val musicSettings =
            settingsRepository.musicSettings.stateIn(scope, SharingStarted.Eagerly, MusicSettings())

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
            if (!musicSettings.value.cueSoundsEnabled) return
            readyDeferred.await()
            soundIds[cue]?.let { soundPool.play(it) }
        }
    }
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.audio.CueSoundPlayerTest"`
Expected: PASS, all 6 tests green.

- [ ] **Step 5: Lint and static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS. If ktlint fails on formatting only, run `./gradlew ktlintFormat` and re-check.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/CueSoundPlayer.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/CueSoundPlayerTest.kt
git commit -m "fix: gate CueSoundPlayer cue playback on cueSoundsEnabled"
```

---

### Task 2: `MusicSettingsUiState` + `MusicSettingsViewModel`

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/MusicSettingsUiState.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/MusicSettingsViewModel.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/settings/MusicSettingsViewModelTest.kt`

**Interfaces:**
- Consumes: `SettingsRepository` (`musicSettings: Flow<MusicSettings>`, `workoutConfig: Flow<WorkoutConfig>`, `updatePauseDuringRest/Work/DuckingEnabled/CueSoundsEnabled(Boolean)`, `updateWarningOffset(Long)` — all existing, unchanged).
- Produces: `MusicSettingsUiState(pauseDuringRest, pauseDuringWork, duckingEnabled, cueSoundsEnabled: Boolean, warningOffsetText: String, warningOffsetError: Boolean)`. `MusicSettingsViewModel.uiState: StateFlow<MusicSettingsUiState>`, plus `onPauseDuringRestChanged(Boolean)`, `onPauseDuringWorkChanged(Boolean)`, `onDuckingChanged(Boolean)`, `onCueSoundsChanged(Boolean)`, `onWarningOffsetChanged(String)` — consumed by Task 3's `MusicSettingsScreen`.

- [ ] **Step 1: Write the failing test**

Create `MusicSettingsViewModelTest.kt` (this references `MusicSettingsUiState`/`MusicSettingsViewModel`, which don't exist yet — that's expected, it's what makes the test fail to compile):

```kotlin
package io.github.lespelos.punchtimer.ui.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Same shared-TestDispatcher pattern as HomeViewModelTest (2026-08-02 decision log): the
 * repository's backing CoroutineScope must run on the same TestDispatcher instance used for
 * Dispatchers.Main so runTest's scheduler can observe DataStore's internal actor work.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MusicSettingsViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repositoryJob: Job

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        if (::repositoryJob.isInitialized) {
            repositoryJob.cancel()
        }
    }

    private fun createStore(
        scope: CoroutineScope,
        file: File,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })

    private fun createRepository(): SettingsRepository {
        repositoryJob = Job()
        val scope = CoroutineScope(testDispatcher + repositoryJob)
        return SettingsRepository(
            workoutConfigStore = createStore(scope, File(tempFolder.root, "workout_config.preferences_pb")),
            musicSettingsStore = createStore(scope, File(tempFolder.root, "music_settings.preferences_pb")),
        )
    }

    @Test
    fun `initial state loads persisted settings`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updatePauseDuringRest(false)
            repository.updatePauseDuringWork(true)
            repository.updateDuckingEnabled(false)
            repository.updateCueSoundsEnabled(false)
            repository.updateWarningOffset(15_000)

            val viewModel = MusicSettingsViewModel(repository)
            val state = viewModel.uiState.first { it.warningOffsetText.isNotEmpty() }

            assertFalse(state.pauseDuringRest)
            assertTrue(state.pauseDuringWork)
            assertFalse(state.duckingEnabled)
            assertFalse(state.cueSoundsEnabled)
            assertEquals("15", state.warningOffsetText)
        }

    @Test
    fun `toggling pauseDuringRest updates state and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = MusicSettingsViewModel(repository)
            viewModel.uiState.first { it.warningOffsetText.isNotEmpty() }

            viewModel.onPauseDuringRestChanged(false)

            assertFalse(viewModel.uiState.value.pauseDuringRest)
            assertFalse(repository.musicSettings.first { !it.pauseDuringRest }.pauseDuringRest)
        }

    @Test
    fun `toggling cueSoundsEnabled updates state and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = MusicSettingsViewModel(repository)
            viewModel.uiState.first { it.warningOffsetText.isNotEmpty() }

            viewModel.onCueSoundsChanged(false)

            assertFalse(viewModel.uiState.value.cueSoundsEnabled)
            assertFalse(repository.musicSettings.first { !it.cueSoundsEnabled }.cueSoundsEnabled)
        }

    @Test
    fun `valid warning offset edit clears error and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = MusicSettingsViewModel(repository)
            viewModel.uiState.first { it.warningOffsetText.isNotEmpty() }

            viewModel.onWarningOffsetChanged("20")

            assertEquals("20", viewModel.uiState.value.warningOffsetText)
            assertFalse(viewModel.uiState.value.warningOffsetError)
            assertEquals(20_000L, repository.workoutConfig.first { it.warningOffsetMs == 20_000L }.warningOffsetMs)
        }

    @Test
    fun `non-numeric warning offset sets error and does not persist`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updateWarningOffset(10_000)
            val viewModel = MusicSettingsViewModel(repository)
            viewModel.uiState.first { it.warningOffsetText.isNotEmpty() }

            viewModel.onWarningOffsetChanged("abc")

            assertEquals("abc", viewModel.uiState.value.warningOffsetText)
            assertTrue(viewModel.uiState.value.warningOffsetError)
            assertEquals(10_000L, repository.workoutConfig.first().warningOffsetMs)
        }

    @Test
    fun `negative warning offset sets error and does not persist`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updateWarningOffset(10_000)
            val viewModel = MusicSettingsViewModel(repository)
            viewModel.uiState.first { it.warningOffsetText.isNotEmpty() }

            viewModel.onWarningOffsetChanged("-1")

            assertTrue(viewModel.uiState.value.warningOffsetError)
            assertEquals(10_000L, repository.workoutConfig.first().warningOffsetMs)
        }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.settings.MusicSettingsViewModelTest"`
Expected: FAIL — compile error, `MusicSettingsUiState`/`MusicSettingsViewModel` unresolved references.

- [ ] **Step 3: Create `MusicSettingsUiState.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.settings

data class MusicSettingsUiState(
    val pauseDuringRest: Boolean = true,
    val pauseDuringWork: Boolean = false,
    val duckingEnabled: Boolean = true,
    val cueSoundsEnabled: Boolean = true,
    val warningOffsetText: String = "",
    val warningOffsetError: Boolean = false,
)
```

- [ ] **Step 4: Create `MusicSettingsViewModel.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val MS_PER_SECOND = 1_000L

@HiltViewModel
class MusicSettingsViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(MusicSettingsUiState())
        val uiState: StateFlow<MusicSettingsUiState> = _uiState.asStateFlow()

        init {
            viewModelScope.launch {
                val music = settingsRepository.musicSettings.first()
                val config = settingsRepository.workoutConfig.first()
                _uiState.update {
                    it.copy(
                        pauseDuringRest = music.pauseDuringRest,
                        pauseDuringWork = music.pauseDuringWork,
                        duckingEnabled = music.duckingEnabled,
                        cueSoundsEnabled = music.cueSoundsEnabled,
                        warningOffsetText = (config.warningOffsetMs / MS_PER_SECOND).toString(),
                    )
                }
            }
        }

        fun onPauseDuringRestChanged(enabled: Boolean) {
            _uiState.update { it.copy(pauseDuringRest = enabled) }
            viewModelScope.launch { settingsRepository.updatePauseDuringRest(enabled) }
        }

        fun onPauseDuringWorkChanged(enabled: Boolean) {
            _uiState.update { it.copy(pauseDuringWork = enabled) }
            viewModelScope.launch { settingsRepository.updatePauseDuringWork(enabled) }
        }

        fun onDuckingChanged(enabled: Boolean) {
            _uiState.update { it.copy(duckingEnabled = enabled) }
            viewModelScope.launch { settingsRepository.updateDuckingEnabled(enabled) }
        }

        fun onCueSoundsChanged(enabled: Boolean) {
            _uiState.update { it.copy(cueSoundsEnabled = enabled) }
            viewModelScope.launch { settingsRepository.updateCueSoundsEnabled(enabled) }
        }

        fun onWarningOffsetChanged(text: String) {
            val seconds = text.toIntOrNull()
            val valid = seconds != null && seconds >= 0
            _uiState.update { it.copy(warningOffsetText = text, warningOffsetError = !valid) }
            if (valid) {
                viewModelScope.launch { settingsRepository.updateWarningOffset(seconds!! * MS_PER_SECOND) }
            }
        }
    }
```

- [ ] **Step 5: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.settings.MusicSettingsViewModelTest"`
Expected: PASS, all 6 tests green.

- [ ] **Step 6: Lint and static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/MusicSettingsUiState.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/MusicSettingsViewModel.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/ui/settings/MusicSettingsViewModelTest.kt
git commit -m "feat: add MusicSettingsViewModel"
```

---

### Task 3: `MusicSettingsScreen` composable

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`
- Modify: `app/src/main/res/values/strings.xml`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/MusicSettingsScreen.kt`

**Interfaces:**
- Consumes: `MusicSettingsUiState`, `MusicSettingsViewModel` (Task 2).
- Produces: `MusicSettingsScreen(onBack: () -> Unit, viewModel: MusicSettingsViewModel = hiltViewModel())` — consumed by Task 4's nav graph wiring.

No JVM test for this task (Compose UI, no instrumented test infra — see Global Constraints). Verified by `assembleDebug` compiling and, if you have a device/emulator available, `/run`-ing the app to confirm the screen renders — not required to complete this task, but do it if convenient.

- [ ] **Step 1: Add the `material-icons-core` dependency**

`material3` does not transitively include `material-icons-core` — this is the first screen in the app to use `Icons.Default.*`/`Icons.AutoMirrored.Filled.*`. Verified empirically against the resolved `material3-android-1.4.0.aar`: its module metadata declares no `material-icons-core` dependency, and its `TopAppBar`/icon-adjacent APIs assume icons are supplied separately.

In `gradle/libs.versions.toml`, add this line to the `[libraries]` section, directly after `androidx-compose-material3`:

```toml
androidx-compose-material-icons-core = { group = "androidx.compose.material", name = "material-icons-core" }
```

In `app/build.gradle.kts`, add this line directly after `implementation(libs.androidx.compose.material3)`:

```kotlin
    implementation(libs.androidx.compose.material.icons.core)
```

No version is specified for either — both are managed by the existing `libs.androidx.compose.bom` platform entry already applied in `app/build.gradle.kts`.

- [ ] **Step 2: Add new strings**

In `app/src/main/res/values/strings.xml`, insert these lines directly after `<string name="home_error_rest">Must be 0 or greater</string>` (i.e. right before the `timer_phase_prep` line):

```xml
  <string name="settings_title">Music &amp; sound</string>
  <string name="settings_back">Back</string>
  <string name="settings_label_pause_rest">Pause during rest</string>
  <string name="settings_label_pause_work">Pause during work</string>
  <string name="settings_label_ducking">Duck audio for cues</string>
  <string name="settings_label_cue_sounds">Cue sounds</string>
  <string name="settings_label_warning_offset">Warning offset (s)</string>
  <string name="settings_error_warning_offset">Must be 0 or greater</string>
```

(`&amp;` is the required XML escape for a literal `&` in an Android string resource.)

- [ ] **Step 3: Create `MusicSettingsScreen.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R

@Composable
fun MusicSettingsScreen(
    onBack: () -> Unit,
    viewModel: MusicSettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    MusicSettingsScreenContent(
        uiState = uiState,
        onBack = onBack,
        onPauseDuringRestChanged = viewModel::onPauseDuringRestChanged,
        onPauseDuringWorkChanged = viewModel::onPauseDuringWorkChanged,
        onDuckingChanged = viewModel::onDuckingChanged,
        onCueSoundsChanged = viewModel::onCueSoundsChanged,
        onWarningOffsetChanged = viewModel::onWarningOffsetChanged,
    )
}

@Composable
@Suppress("LongParameterList") // Callbacks for all settings controls are needed
fun MusicSettingsScreenContent(
    uiState: MusicSettingsUiState,
    onBack: () -> Unit,
    onPauseDuringRestChanged: (Boolean) -> Unit,
    onPauseDuringWorkChanged: (Boolean) -> Unit,
    onDuckingChanged: (Boolean) -> Unit,
    onCueSoundsChanged: (Boolean) -> Unit,
    onWarningOffsetChanged: (String) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        MusicSettingsBody(
            innerPadding = innerPadding,
            uiState = uiState,
            onPauseDuringRestChanged = onPauseDuringRestChanged,
            onPauseDuringWorkChanged = onPauseDuringWorkChanged,
            onDuckingChanged = onDuckingChanged,
            onCueSoundsChanged = onCueSoundsChanged,
            onWarningOffsetChanged = onWarningOffsetChanged,
        )
    }
}

@Composable
@Suppress("LongParameterList") // Callbacks for all settings controls are needed
private fun MusicSettingsBody(
    innerPadding: PaddingValues,
    uiState: MusicSettingsUiState,
    onPauseDuringRestChanged: (Boolean) -> Unit,
    onPauseDuringWorkChanged: (Boolean) -> Unit,
    onDuckingChanged: (Boolean) -> Unit,
    onCueSoundsChanged: (Boolean) -> Unit,
    onWarningOffsetChanged: (String) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(innerPadding)
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SettingsSwitchRow(
            label = stringResource(R.string.settings_label_pause_rest),
            checked = uiState.pauseDuringRest,
            onCheckedChange = onPauseDuringRestChanged,
        )
        SettingsSwitchRow(
            label = stringResource(R.string.settings_label_pause_work),
            checked = uiState.pauseDuringWork,
            onCheckedChange = onPauseDuringWorkChanged,
        )
        SettingsSwitchRow(
            label = stringResource(R.string.settings_label_ducking),
            checked = uiState.duckingEnabled,
            onCheckedChange = onDuckingChanged,
        )
        SettingsSwitchRow(
            label = stringResource(R.string.settings_label_cue_sounds),
            checked = uiState.cueSoundsEnabled,
            onCheckedChange = onCueSoundsChanged,
        )
        OutlinedTextField(
            value = uiState.warningOffsetText,
            onValueChange = onWarningOffsetChanged,
            label = { Text(stringResource(R.string.settings_label_warning_offset)) },
            isError = uiState.warningOffsetError,
            supportingText = {
                if (uiState.warningOffsetError) Text(stringResource(R.string.settings_error_warning_offset))
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
```

- [ ] **Step 4: Verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: SUCCESS. (This screen isn't reachable yet — no nav route points to it until Task 4 — so there's nothing to exercise beyond a clean compile here.)

- [ ] **Step 5: Lint and static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/src/main/res/values/strings.xml \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/MusicSettingsScreen.kt
git commit -m "feat: add MusicSettingsScreen"
```

---

### Task 4: Nav wiring — Home gear icon → Settings route

**Files:**
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/home/HomeScreen.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/navigation/PunchTimerNavGraph.kt`

**Interfaces:**
- Consumes: `MusicSettingsScreen(onBack, viewModel)` (Task 3), existing `HomeScreen`/`HomeViewModel` (unchanged besides the new param).
- Produces: `HomeScreen(onStarted: () -> Unit, onSettingsClick: () -> Unit, viewModel: HomeViewModel = hiltViewModel())` — the `onSettingsClick` parameter is new and has no default, so every existing call site (only `PunchTimerNavGraph.kt`) must be updated in this same task. `SETTINGS_ROUTE` constant added to the nav graph.

No JVM test for this task (Compose navigation wiring, no instrumented test infra).

- [ ] **Step 1: Add the settings icon string**

In `app/src/main/res/values/strings.xml`, insert this line directly after `<string name="home_action_start">Start</string>`:

```xml
  <string name="home_action_settings">Settings</string>
```

- [ ] **Step 2: Add the gear icon to `HomeScreen`**

Replace the full contents of `HomeScreen.kt`:

```kotlin
package io.github.lespelos.punchtimer.ui.home

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.service.WorkoutService

@Composable
private fun rememberHomeContentModifier(innerPadding: PaddingValues): Modifier =
    Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .verticalScroll(rememberScrollState())
        .imePadding()
        .padding(16.dp)

@Composable
fun HomeScreen(
    onStarted: () -> Unit,
    onSettingsClick: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val numberKeyboard = KeyboardOptions(keyboardType = KeyboardType.Number)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = onSettingsClick) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = stringResource(R.string.home_action_settings),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = rememberHomeContentModifier(innerPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = uiState.roundsText,
                onValueChange = viewModel::onRoundsChanged,
                label = { Text(stringResource(R.string.home_label_rounds)) },
                isError = uiState.roundsError,
                supportingText = { if (uiState.roundsError) Text(stringResource(R.string.home_error_rounds)) },
                keyboardOptions = numberKeyboard,
            )
            OutlinedTextField(
                value = uiState.prepText,
                onValueChange = viewModel::onPrepChanged,
                label = { Text(stringResource(R.string.home_label_prep)) },
                isError = uiState.prepError,
                supportingText = { if (uiState.prepError) Text(stringResource(R.string.home_error_prep)) },
                keyboardOptions = numberKeyboard,
            )
            OutlinedTextField(
                value = uiState.workText,
                onValueChange = viewModel::onWorkChanged,
                label = { Text(stringResource(R.string.home_label_work)) },
                isError = uiState.workError,
                supportingText = { if (uiState.workError) Text(stringResource(R.string.home_error_work)) },
                keyboardOptions = numberKeyboard,
            )
            OutlinedTextField(
                value = uiState.restText,
                onValueChange = viewModel::onRestChanged,
                label = { Text(stringResource(R.string.home_label_rest)) },
                isError = uiState.restError,
                supportingText = { if (uiState.restError) Text(stringResource(R.string.home_error_rest)) },
                keyboardOptions = numberKeyboard,
            )
            Button(
                enabled = uiState.canStart,
                onClick = {
                    val intent =
                        Intent(context, WorkoutService::class.java).apply {
                            action = WorkoutService.ACTION_START
                        }
                    ContextCompat.startForegroundService(context, intent)
                    onStarted()
                },
            ) {
                Text(stringResource(R.string.home_action_start))
            }
        }
    }
}
```

Note: `.safeDrawingPadding()` moves from a manual modifier call to being handled by `Scaffold`'s default `contentWindowInsets` (which is `WindowInsets.safeDrawing` and already accounts for the `TopAppBar` consuming the top inset) — this is the standard idiom once a screen has a `Scaffold`/`topBar`, not a behavior change worth calling out beyond this note.

- [ ] **Step 3: Wire the settings route into the nav graph**

Replace the full contents of `PunchTimerNavGraph.kt`:

```kotlin
package io.github.lespelos.punchtimer.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.lespelos.punchtimer.ui.home.HomeScreen
import io.github.lespelos.punchtimer.ui.settings.MusicSettingsScreen
import io.github.lespelos.punchtimer.ui.timer.TimerCompleteScreen
import io.github.lespelos.punchtimer.ui.timer.TimerScreen

const val HOME_ROUTE = "home"
const val TIMER_ROUTE = "timer"
const val TIMER_COMPLETE_ROUTE = "timer_complete"
const val SETTINGS_ROUTE = "settings"

@Composable
fun PunchTimerNavGraph(navController: NavHostController = rememberNavController()) {
    NavHost(navController = navController, startDestination = HOME_ROUTE) {
        composable(HOME_ROUTE) {
            HomeScreen(
                onStarted = { navController.navigate(TIMER_ROUTE) },
                onSettingsClick = { navController.navigate(SETTINGS_ROUTE) },
            )
        }
        composable(TIMER_ROUTE) {
            TimerScreen(
                onWorkoutComplete = {
                    navController.navigate(TIMER_COMPLETE_ROUTE) { popUpTo(HOME_ROUTE) }
                },
                onWorkoutStopped = {
                    navController.popBackStack(HOME_ROUTE, inclusive = false)
                },
            )
        }
        composable(TIMER_COMPLETE_ROUTE) {
            TimerCompleteScreen(onDone = { navController.popBackStack(HOME_ROUTE, inclusive = false) })
        }
        composable(SETTINGS_ROUTE) {
            MusicSettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}
```

- [ ] **Step 4: Verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: SUCCESS.

- [ ] **Step 5: Lint and static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS.

- [ ] **Step 6: Manual smoke check (if a device/emulator is available)**

Use the `/run` skill (or `./gradlew installDebug` + launch manually) to confirm: Home shows a gear icon top-right; tapping it opens the Music & sound settings screen with 4 switches + 1 text field; the back arrow returns to Home. Not required to complete this task if no device is available, but do it if convenient — note in the task's final commit message or PR description if it was skipped.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/res/values/strings.xml \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/home/HomeScreen.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/navigation/PunchTimerNavGraph.kt
git commit -m "feat: wire Music & sound settings screen into navigation"
```

---

### Task 5: `TimerCompleteUiState` + `TimerCompleteViewModel`

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerCompleteUiState.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerCompleteViewModel.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerCompleteViewModelTest.kt`

**Interfaces:**
- Consumes: `SettingsRepository.workoutConfig: Flow<WorkoutConfig>` (existing).
- Produces: `TimerCompleteUiState(rounds: Int, totalDurationSeconds: Int)`, `TimerCompleteViewModel.uiState: StateFlow<TimerCompleteUiState>` — consumed by Task 6's `TimerCompleteScreen`.

- [ ] **Step 1: Write the failing test**

Create `TimerCompleteViewModelTest.kt`:

```kotlin
package io.github.lespelos.punchtimer.ui.timer

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class TimerCompleteViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var repositoryJob: Job

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        if (::repositoryJob.isInitialized) {
            repositoryJob.cancel()
        }
    }

    private fun createStore(
        scope: CoroutineScope,
        file: File,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })

    private fun createRepository(): SettingsRepository {
        repositoryJob = Job()
        val scope = CoroutineScope(testDispatcher + repositoryJob)
        return SettingsRepository(
            workoutConfigStore = createStore(scope, File(tempFolder.root, "workout_config.preferences_pb")),
            musicSettingsStore = createStore(scope, File(tempFolder.root, "music_settings.preferences_pb")),
        )
    }

    @Test
    fun `summary reflects rounds and total duration excluding trailing rest`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updateRounds(3)
            repository.updatePrepDuration(10_000)
            repository.updateWorkDuration(60_000)
            repository.updateRestDuration(20_000)

            val viewModel = TimerCompleteViewModel(repository)
            val state = viewModel.uiState.first { it.rounds != 0 }

            assertEquals(3, state.rounds)
            // 10s prep + 3*60s work + 2*20s rest = 230s
            assertEquals(230, state.totalDurationSeconds)
        }

    @Test
    fun `single round excludes all rest from the total`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updateRounds(1)
            repository.updatePrepDuration(0)
            repository.updateWorkDuration(180_000)
            repository.updateRestDuration(60_000)

            val viewModel = TimerCompleteViewModel(repository)
            val state = viewModel.uiState.first { it.rounds != 0 }

            assertEquals(1, state.rounds)
            assertEquals(180, state.totalDurationSeconds)
        }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.timer.TimerCompleteViewModelTest"`
Expected: FAIL — compile error, `TimerCompleteUiState`/`TimerCompleteViewModel` unresolved references.

- [ ] **Step 3: Create `TimerCompleteUiState.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.timer

data class TimerCompleteUiState(
    val rounds: Int = 0,
    val totalDurationSeconds: Int = 0,
)
```

- [ ] **Step 4: Create `TimerCompleteViewModel.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.timer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val MS_PER_SECOND = 1_000L

@HiltViewModel
class TimerCompleteViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(TimerCompleteUiState())
        val uiState: StateFlow<TimerCompleteUiState> = _uiState.asStateFlow()

        init {
            viewModelScope.launch {
                val config = settingsRepository.workoutConfig.first()
                val totalMs =
                    config.prepDurationMs +
                        config.rounds * config.workDurationMs +
                        (config.rounds - 1).coerceAtLeast(0) * config.restDurationMs
                _uiState.update {
                    it.copy(rounds = config.rounds, totalDurationSeconds = (totalMs / MS_PER_SECOND).toInt())
                }
            }
        }
    }
```

- [ ] **Step 5: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.timer.TimerCompleteViewModelTest"`
Expected: PASS, both tests green.

- [ ] **Step 6: Lint and static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerCompleteUiState.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerCompleteViewModel.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerCompleteViewModelTest.kt
git commit -m "feat: add TimerCompleteViewModel"
```

---

### Task 6: Render the session summary on `TimerCompleteScreen`

**Files:**
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerCompleteScreen.kt`

**Interfaces:**
- Consumes: `TimerCompleteUiState`, `TimerCompleteViewModel` (Task 5), existing `formatDuration(Int): String` (`core/timer/TimeFormat.kt`, unchanged).
- Produces: `TimerCompleteScreen(onDone: () -> Unit, viewModel: TimerCompleteViewModel = hiltViewModel())` — same call signature as before from the nav graph's perspective (`viewModel` has a default), so `PunchTimerNavGraph.kt`'s existing `TimerCompleteScreen(onDone = ...)` call needs no change.

No JVM test for this task (Compose UI only).

- [ ] **Step 1: Add new strings**

In `app/src/main/res/values/strings.xml`, insert these lines directly after `<string name="timer_complete_done">Done</string>`:

```xml
  <string name="timer_complete_rounds">%1$d rounds</string>
  <string name="timer_complete_duration">Total: %1$s</string>
```

- [ ] **Step 2: Rewrite `TimerCompleteScreen.kt`**

Replace the full contents:

```kotlin
package io.github.lespelos.punchtimer.ui.timer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.timer.formatDuration

@Composable
fun TimerCompleteScreen(
    onDone: () -> Unit,
    viewModel: TimerCompleteViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    TimerCompleteScreenContent(uiState = uiState, onDone = onDone)
}

@Composable
fun TimerCompleteScreenContent(
    uiState: TimerCompleteUiState,
    onDone: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.timer_complete_title))
        Text(stringResource(R.string.timer_complete_rounds, uiState.rounds))
        Text(stringResource(R.string.timer_complete_duration, formatDuration(uiState.totalDurationSeconds)))
        Button(onClick = onDone) {
            Text(stringResource(R.string.timer_complete_done))
        }
    }
}
```

- [ ] **Step 3: Verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: SUCCESS.

- [ ] **Step 4: Lint and static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS.

- [ ] **Step 5: Full unit test suite**

Run: `./gradlew testDebugUnitTest`
Expected: PASS — every test added across Tasks 1, 2, 5, plus all pre-existing tests, still green.

- [ ] **Step 6: Debug APK build**

Run: `./gradlew assembleDebug`
Expected: SUCCESS. Allow up to 600000ms (10 min) on this machine's 4GB RAM if it's the first build in a fresh Gradle daemon.

- [ ] **Step 7: Manual smoke check (if a device/emulator is available)**

Complete a short workout (e.g. 2 rounds, 5s work/5s rest) through to the end and confirm the completion screen shows the correct round count and total duration. Not required to complete this task if no device is available.

- [ ] **Step 8: Commit**

```bash
git add app/src/main/res/values/strings.xml \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerCompleteScreen.kt
git commit -m "feat: show session summary on the completion screen"
```

---

### Task 7: Update `docs/MASTER_PLAN.md`

**Files:**
- Modify: `docs/MASTER_PLAN.md`

**Interfaces:** None — documentation only.

- [ ] **Step 1: Add the decision log entry**

In `docs/MASTER_PLAN.md`, add this row as the last entry in the "## 7. Decision log" table (after the 2026-08-04 GPP row):

```markdown
| 2026-08-05 | Music & sound settings + completion screen design (#44, `docs/superpowers/specs/2026-08-05-music-settings-completion-screen-design.md`): settings screen is four independent `Switch` toggles + one raw-seconds warning-offset field, following #42/#43's established write-through ViewModel pattern; reached via a new gear `IconButton`/`TopAppBar` on Home (the app's first back-navigable screen). Completion screen's "session summary" is derived from `SettingsRepository.workoutConfig` (rounds + computed total duration, no trailing rest) rather than actual runtime state, since `WorkoutState.Finished` carries no data and threading real state to a separate screen's ViewModel isn't justified for a "basic" summary — real per-session actuals deferred to Phase 5+ history/stats. Also fixes a pre-existing gap surfaced by the new cue-sounds toggle: `CueSoundPlayer.play()` previously ignored `MusicSettings.cueSoundsEnabled` entirely (only ducking read it), so cue sounds always played regardless of the setting; now gated the same way `MediaKeyMusicController` already gates ducking. Added the `androidx.compose.material:material-icons-core` dependency — the first icon usage in the app, not transitively pulled in by `material3`. |
```

- [ ] **Step 2: Update the "Current phase" line and Phase 3 status**

`docs/MASTER_PLAN.md` line 6 currently reads:

```markdown
**Current phase: Phase 3R — Internal distribution** _(Phase 3 epic #3 paused with #44 remaining; resumes after Phase 3R)_
_Last updated: 2026-08-04_
```

This code change closes #44's *build* scope, but epic #3's exit criteria (`docs/MASTER_PLAN.md` §4, Phase 3 row) are dogfooding criteria — "sideloaded APK used for a real training session; music pauses/resumes/ducks per settings" — that only the user can verify on a device, not something this PR can claim as done. Do **not** close issue #44 or #3, and do not change the "Current phase" line in this task: leave both as-is, and leave the exit-criteria checkboxes in issue #44 unchecked. Only the decision log entry and the "Last updated" date change:

Replace:
```markdown
_Last updated: 2026-08-04_
```
with:
```markdown
_Last updated: 2026-08-05_
```

- [ ] **Step 3: Commit**

```bash
git add docs/MASTER_PLAN.md
git commit -m "docs: update master plan for #44 (music settings + completion screen)"
```

- [ ] **Step 4: Final full verification**

Run, in order:
```bash
./gradlew ktlintCheck detekt
./gradlew testDebugUnitTest
./gradlew assembleDebug
```
Expected: all three SUCCESS. This is the final gate before considering the branch ready for review/PR — do not open a PR or merge as part of this plan; that's a separate, explicit step for the user (per this project's standing instruction not to auto-merge, and CLAUDE.md's requirement that specs/plans and their implementation go out via pull request).

---

## Self-Review Notes

- **Spec coverage:** every spec section has a task — package layout (Tasks 2–6), `MusicSettings` fix (Task 1), screen composition/nav (Tasks 3–4), completion summary (Tasks 5–6), testing (a test task precedes every logic-bearing implementation task), error handling (covered inline in Tasks 2/5's validation), decision log (Task 7).
- **Placeholder scan:** no TBD/TODO; every code step is a complete file or complete new function body; every test has real assertions.
- **Type consistency:** `MusicSettingsUiState`/`MusicSettingsViewModel` field names and method signatures used in Task 3's screen match Task 2's definitions exactly (`onPauseDuringRestChanged(Boolean)`, etc.). `TimerCompleteUiState.rounds`/`totalDurationSeconds` used in Task 6 match Task 5's definitions. `CueSoundPlayer`'s new constructor parameter order (`soundPool, settingsRepository, repository, scope`) is consistent between Task 1's implementation and its test call sites.
