# Timer Screen Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the active-workout Timer screen (issue #43): a big countdown with phase color coding, pause/skip/stop controls, a music-status indicator, and navigation to a completion placeholder on finish.

**Architecture:** A new `TimerViewModel` (Hilt) injects the existing `WorkoutStateRepository` and `SettingsRepository` singletons directly (no `Intent`/`WorkoutService` involvement for controls), combining their flows into a single `TimerUiState` plus a one-shot `TimerNavEvent` stream. `TimerScreen` (Compose) renders that state with a phase-colored background and delegates rendering to a stateless, previewable `TimerScreenContent`. Two small existing-file changes round it out: `WorkoutService` reactively tears itself down on any `Idle`/`Finished` state (not just its own `ACTION_STOP` handler), and `MediaKeyMusicController.DUCK_HOLD_MS` becomes `internal` so the ViewModel's ducking-flash indicator shares one source of truth for the hold duration instead of duplicating the literal.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), Hilt, kotlinx-coroutines (StateFlow/SharedFlow), JUnit4 + kotlinx-coroutines-test (no Robolectric, no mocking framework).

## Global Constraints

- English everywhere: code, comments, commit messages.
- Conventional Commits (`feat:`, `fix:`, `docs:`, …) for every commit in this plan.
- `TimerEngine` stays pure Kotlin, no Android imports — not touched by this plan.
- Timing math uses `elapsedRealtime` deltas, never tick counting — not touched by this plan (already implemented in `TimerEngine`).
- Music players are only touched through the `MusicController` interface — this plan does not add methods to that interface; it only widens one constant's visibility on the existing implementation.
- UI observes `WorkoutStateRepository` StateFlows — `TimerViewModel` must derive all workout-related UI state from `WorkoutStateRepository.state`, not from any other source.
- TDD for engine/logic code (the `TimerViewModel` tasks below) — write the failing test before the implementation. Compose UI tasks (composables, nav graph) have no JVM-testable logic of their own and follow the existing precedent (`HomeScreen`/`PunchTimerNavGraph` have no dedicated tests) — verified by build success and the plan's own manual-verification steps instead.
- CI must pass before merge: `./gradlew testDebugUnitTest` and `./gradlew ktlintCheck detekt` after every task.
- `local.properties` needs `sdk.dir=/opt/android-sdk` (already present on this machine). Do not raise Gradle heap settings (4GB RAM machine); give the first build of a session up to 600000ms.

---

## File Structure

```
app/src/main/kotlin/io/github/lespelos/punchtimer/
├── core/audio/MediaKeyMusicController.kt      Modify: DUCK_HOLD_MS visibility
├── service/WorkoutService.kt                   Modify: reactive Idle teardown
├── ui/theme/Color.kt                           Create: phase colors + mapping
├── ui/timer/
│   ├── TimerUiState.kt                         Create: UI state data class
│   ├── TimerNavEvent.kt                        Create: one-shot nav events
│   ├── TimerViewModel.kt                       Create: state derivation + controls
│   ├── TimerScreen.kt                          Create: stateful entry + stateless content + sub-composables
│   └── TimerCompleteScreen.kt                  Create: placeholder completion screen (#44 fills in content later)
├── ui/home/HomeScreen.kt                        Modify: onStarted navigation callback
├── ui/navigation/PunchTimerNavGraph.kt          Modify: TIMER_ROUTE, TIMER_COMPLETE_ROUTE
└── res/values/strings.xml                       Modify: timer_* strings

app/src/test/kotlin/io/github/lespelos/punchtimer/
├── ui/theme/ColorTest.kt                        Create
└── ui/timer/TimerViewModelTest.kt               Create
```

---

### Task 1: `WorkoutService` reactively tears down on `Idle`

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutService.kt`

**Interfaces:**
- Consumes: existing `WorkoutStateRepository.state: StateFlow<WorkoutState>`, existing `stopForegroundAndSelf()` private method (unchanged).
- Produces: no new public API. Behavior change only — every task after this one relies on `Idle` (however it's reached — the notification's `ACTION_STOP`, or a future `TimerViewModel` calling `repository.stop()` directly) tearing down the foreground service the same way `Finished` already does.

There is no dedicated JVM test for `WorkoutService` today (an Android `Service` isn't constructible in a plain JVM unit test without Robolectric, which this project doesn't use) — this task is verified by the existing test suite still passing and by code review; full behavioral verification happens in the manual full-workout check the issue's own exit criteria requires.

- [ ] **Step 1: Make the change**

In `WorkoutService.kt`, find `handleState`:

```kotlin
    private fun handleState(state: WorkoutState) {
        wakeLock.setWorkoutActive(state is WorkoutState.Running && !state.isPaused)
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
```

Change the `WorkoutState.Idle` branch:

```kotlin
            WorkoutState.Finished -> stopForegroundAndSelf()
            WorkoutState.Idle -> if (isForeground) stopForegroundAndSelf()
```

Then find `onStartCommand`'s `ACTION_STOP` branch:

```kotlin
            ACTION_STOP ->
                serviceScope.launch {
                    repository.stop()
                    stopForegroundAndSelf()
                }
```

Simplify it, since the `handleState` collector above now reacts to the resulting `Idle` itself:

```kotlin
            ACTION_STOP -> serviceScope.launch { repository.stop() }
```

The initial unconditional `WorkoutState.Idle -> stopForegroundAndSelf()` was found during implementation to fire on the `StateFlow`'s initial-value replay at service creation (before a workout has started, since `Idle` is the repository's default state), which would call `stopSelf()` before `ACTION_START` ever gets to start the workout. The shipped version guards with `if (isForeground)` — `isForeground` is only ever `true` once a workout has genuinely started (inside the `Running` branch's `startForeground()` call), so the pre-start replay is correctly a no-op, while a genuine stop after a real `Running` phase still tears the service down as intended. This unifies the notification's Stop action, the Timer screen's own Stop confirmation, and an externally-finished workout through the single `handleState` reaction.

- [ ] **Step 2: Run the existing test suite to confirm no regression**

Run: `./gradlew testDebugUnitTest`
Expected: PASS (no test exercises `WorkoutService` directly, so this is a compile-and-no-regression check on the rest of the suite, e.g. `WorkoutNotificationTest`, `WorkoutStateRepositoryTest`).

- [ ] **Step 3: Build the debug APK to confirm it compiles**

Run: `./gradlew assembleDebug`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutService.kt
git commit -m "fix: WorkoutService reactively tears down on Idle, not just Finished"
```

---

### Task 2: Phase colors (`ui/theme/Color.kt`)

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/theme/Color.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/theme/ColorTest.kt`

**Interfaces:**
- Consumes: `io.github.lespelos.punchtimer.core.timer.Phase` (existing enum: `PREP`, `WORK`, `REST`).
- Produces: `val PhaseWork/PhaseRest/PhasePrep/OnPhaseWork/OnPhaseRest/OnPhasePrep: Color`, `fun phaseColor(phase: Phase): Color`, `fun onPhaseColor(phase: Phase): Color` — consumed by `TimerScreen.kt` (Task 5).

- [ ] **Step 1: Write the failing test**

```kotlin
package io.github.lespelos.punchtimer.ui.theme

import io.github.lespelos.punchtimer.core.timer.Phase
import org.junit.Assert.assertEquals
import org.junit.Test

class ColorTest {
    @Test
    fun `phaseColor maps work to red, rest to green, prep to amber`() {
        assertEquals(PhaseWork, phaseColor(Phase.WORK))
        assertEquals(PhaseRest, phaseColor(Phase.REST))
        assertEquals(PhasePrep, phaseColor(Phase.PREP))
    }

    @Test
    fun `onPhaseColor gives a contrasting text color per phase`() {
        assertEquals(OnPhaseWork, onPhaseColor(Phase.WORK))
        assertEquals(OnPhaseRest, onPhaseColor(Phase.REST))
        assertEquals(OnPhasePrep, onPhaseColor(Phase.PREP))
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.theme.ColorTest"`
Expected: FAIL to compile — `Color.kt` doesn't exist yet.

- [ ] **Step 3: Write the implementation**

```kotlin
package io.github.lespelos.punchtimer.ui.theme

import androidx.compose.ui.graphics.Color
import io.github.lespelos.punchtimer.core.timer.Phase

val PhaseWork = Color(0xFFD32F2F)
val PhaseRest = Color(0xFF2E7D32)
val PhasePrep = Color(0xFFF9A825)

val OnPhaseWork = Color.White
val OnPhaseRest = Color.White
val OnPhasePrep = Color.Black

fun phaseColor(phase: Phase): Color =
    when (phase) {
        Phase.WORK -> PhaseWork
        Phase.REST -> PhaseRest
        Phase.PREP -> PhasePrep
    }

fun onPhaseColor(phase: Phase): Color =
    when (phase) {
        Phase.WORK -> OnPhaseWork
        Phase.REST -> OnPhaseRest
        Phase.PREP -> OnPhasePrep
    }
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.theme.ColorTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/theme/Color.kt app/src/test/kotlin/io/github/lespelos/punchtimer/ui/theme/ColorTest.kt
git commit -m "feat: add work/rest/prep phase colors to the theme"
```

---

### Task 3: `TimerViewModel` — countdown, phase, round, controls, music status, ducking

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerUiState.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerViewModel.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/MediaKeyMusicController.kt` (widen `DUCK_HOLD_MS` visibility)
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerViewModelTest.kt`

**Interfaces:**
- Consumes: `WorkoutStateRepository` (`state: StateFlow<WorkoutState>`, `events: SharedFlow<TimerEvent>`, `suspend fun pause()/resume()/skip()`), `SettingsRepository.musicSettings: Flow<MusicSettings>`, `io.github.lespelos.punchtimer.core.audio.DUCK_HOLD_MS: Long` (widened here).
- Produces: `data class TimerUiState(isStarting, phase, round, totalRounds, remainingSeconds, isPaused, isMusicPausedByUs, isDucking, showStopConfirmation)`; `class TimerViewModel(repository, settingsRepository) : ViewModel()` with `val uiState: StateFlow<TimerUiState>`, `fun onPauseResumeClick()`, `fun onSkipClick()` — consumed by Task 4 (navigation/stop) and Task 5 (composables). Navigation events and the Stop confirmation dialog's own click handlers (`onStopClick`/`onCancelStop`/`onConfirmStop`) are added in Task 4, not here.

- [ ] **Step 1: Widen `DUCK_HOLD_MS` visibility**

In `app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/MediaKeyMusicController.kt`, change:

```kotlin
private const val DUCK_HOLD_MS = 1_500L
```

to:

```kotlin
internal const val DUCK_HOLD_MS = 1_500L
```

This is a visibility-only change (no behavior change) — it lets `TimerViewModel` reference the same constant for its ducking-flash hold instead of duplicating the `1500L` literal.

- [ ] **Step 2: Write `TimerUiState`**

```kotlin
package io.github.lespelos.punchtimer.ui.timer

import io.github.lespelos.punchtimer.core.timer.Phase

data class TimerUiState(
    val isStarting: Boolean = true,
    val phase: Phase = Phase.PREP,
    val round: Int = 1,
    val totalRounds: Int = 1,
    val remainingSeconds: Int = 0,
    val isPaused: Boolean = false,
    val isMusicPausedByUs: Boolean = false,
    val isDucking: Boolean = false,
    val showStopConfirmation: Boolean = false,
)
```

- [ ] **Step 3: Write the failing tests**

```kotlin
package io.github.lespelos.punchtimer.ui.timer

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import io.github.lespelos.punchtimer.core.audio.DUCK_HOLD_MS
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.TestClock
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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

/** Same shared-TestDispatcher pattern as `HomeViewModelTest` (see the master plan's
 *  2026-08-02 decision log entry): the `SettingsRepository`'s backing `CoroutineScope`
 *  is built on the *same* `TestDispatcher` instance used for `Dispatchers.Main`, so
 *  `runTest` can observe every coroutine involved instead of racing a real dispatcher. */
@OptIn(ExperimentalCoroutinesApi::class)
class TimerViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var settingsRepositoryJob: Job

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        // Cancel the settings repository's job before resetting Main: TimerViewModel keeps a
        // continuous collector alive on musicSettings (unlike HomeViewModel's one-shot read), so
        // cancelling after Main is already unset leaves that collector's resumption with nowhere
        // to dispatch to, throwing CompletionHandlerException.
        if (::settingsRepositoryJob.isInitialized) {
            settingsRepositoryJob.cancel()
        }
        Dispatchers.resetMain()
    }

    private fun createStore(
        scope: CoroutineScope,
        file: File,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })

    private fun createSettingsRepository(): SettingsRepository {
        settingsRepositoryJob = Job()
        val scope = CoroutineScope(testDispatcher + settingsRepositoryJob)
        return SettingsRepository(
            workoutConfigStore = createStore(scope, File(tempFolder.root, "workout_config.preferences_pb")),
            musicSettingsStore = createStore(scope, File(tempFolder.root, "music_settings.preferences_pb")),
        )
    }

    @Test
    fun `renders countdown, phase and round from a running workout, rounded up to the next second`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)

            workoutRepository.start(
                WorkoutConfig(rounds = 2, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 3_000, warningOffsetMs = 0),
            )
            runCurrent()
            advanceTimeBy(200) // remainingMs becomes 4_800
            runCurrent()

            val state = viewModel.uiState.value
            assertFalse(state.isStarting)
            assertEquals(Phase.WORK, state.phase)
            assertEquals(1, state.round)
            assertEquals(2, state.totalRounds)
            assertEquals(5, state.remainingSeconds) // ceil(4_800 / 1_000.0) == 5, not floor's 4
            assertFalse(state.isPaused)
        }

    @Test
    fun `pause and resume toggle isPaused via the repository`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)

            workoutRepository.start(
                WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 0, warningOffsetMs = 0),
            )
            runCurrent()

            viewModel.onPauseResumeClick()
            runCurrent()
            assertTrue(viewModel.uiState.value.isPaused)

            viewModel.onPauseResumeClick()
            runCurrent()
            assertFalse(viewModel.uiState.value.isPaused)
        }

    @Test
    fun `skip advances to the next phase via the repository`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)

            workoutRepository.start(
                WorkoutConfig(rounds = 2, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 3_000, warningOffsetMs = 0),
            )
            runCurrent()

            viewModel.onSkipClick()
            runCurrent()

            assertEquals(Phase.REST, viewModel.uiState.value.phase)
        }

    @Test
    fun `isMusicPausedByUs follows pauseDuringWork and pauseDuringRest settings per phase`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            settingsRepository.updatePauseDuringWork(true)
            settingsRepository.updatePauseDuringRest(false)
            runCurrent()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)

            workoutRepository.start(
                WorkoutConfig(rounds = 2, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 3_000, warningOffsetMs = 0),
            )
            runCurrent()
            assertTrue(viewModel.uiState.value.isMusicPausedByUs)

            workoutRepository.skip()
            runCurrent()
            assertFalse(viewModel.uiState.value.isMusicPausedByUs)
        }

    @Test
    fun `ducking flashes true on WarningReached then clears after the hold`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)

            workoutRepository.start(
                // warningOffsetMs (2_000) comfortably exceeds DUCK_HOLD_MS (1_500), so the hold
                // clears at t=4_500, well before the phase itself ends at t=5_000 - no PhaseChanged
                // falls inside the hold window to retrigger it (that retrigger behavior is
                // intentional and covered separately by the next test below).
                WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 0, warningOffsetMs = 2_000),
            )
            runCurrent()
            advanceTimeBy(3_000) // remaining hits 2_000 == warningOffsetMs -> WarningReached
            runCurrent()
            assertTrue(viewModel.uiState.value.isDucking)

            advanceTimeBy(DUCK_HOLD_MS)
            runCurrent()
            assertFalse(viewModel.uiState.value.isDucking)
        }

    @Test
    fun `ducking does not flash when cue sounds are disabled`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            settingsRepository.updateCueSoundsEnabled(false)
            runCurrent()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)

            workoutRepository.start(
                WorkoutConfig(rounds = 2, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 5_000, warningOffsetMs = 1_000),
            )
            runCurrent()
            advanceTimeBy(4_000)
            runCurrent()

            assertFalse(viewModel.uiState.value.isDucking)
        }

    @Test
    fun `a second ducking trigger before the hold expires extends the window instead of clearing early`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)

            workoutRepository.start(
                WorkoutConfig(rounds = 2, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 5_000, warningOffsetMs = 1_000),
            )
            runCurrent()
            advanceTimeBy(4_000) // WarningReached in Work1 (remaining == 1_000)
            runCurrent()
            assertTrue(viewModel.uiState.value.isDucking)

            advanceTimeBy(1_000) // t=5_000: Work1 -> Rest1, PhaseChanged retriggers before the first hold (would end at t=5_500) elapses
            runCurrent()
            assertTrue(viewModel.uiState.value.isDucking)

            advanceTimeBy(1_000) // t=6_000: only 1_000ms since the retrigger at t=5_000 - the extended window hasn't elapsed
            runCurrent()
            assertTrue(viewModel.uiState.value.isDucking)

            advanceTimeBy(500) // t=6_500: exactly DUCK_HOLD_MS (1_500ms) since the retrigger
            runCurrent()
            assertFalse(viewModel.uiState.value.isDucking)
        }
}
```

- [ ] **Step 4: Run the tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.timer.TimerViewModelTest"`
Expected: FAIL to compile — `TimerViewModel` doesn't exist yet.

- [ ] **Step 5: Write `TimerViewModel`**

```kotlin
package io.github.lespelos.punchtimer.ui.timer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lespelos.punchtimer.core.audio.DUCK_HOLD_MS
import io.github.lespelos.punchtimer.core.data.MusicSettings
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.ceil

private const val MS_PER_SECOND = 1_000.0

@HiltViewModel
class TimerViewModel
    @Inject
    constructor(
        private val repository: WorkoutStateRepository,
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(TimerUiState())
        val uiState: StateFlow<TimerUiState> = _uiState.asStateFlow()

        private var duckJob: Job? = null

        init {
            viewModelScope.launch {
                combine(repository.state, settingsRepository.musicSettings) { state, settings ->
                    state to settings
                }.collect { (state, settings) -> handleState(state, settings) }
            }
            viewModelScope.launch {
                repository.events.collect { event -> handleEvent(event) }
            }
        }

        private fun handleState(
            state: WorkoutState,
            settings: MusicSettings,
        ) {
            when (state) {
                is WorkoutState.Running ->
                    _uiState.update {
                        it.copy(
                            isStarting = false,
                            phase = state.phase,
                            round = state.round,
                            totalRounds = state.totalRounds,
                            remainingSeconds = ceil(state.remainingMs / MS_PER_SECOND).toInt(),
                            isPaused = state.isPaused,
                            isMusicPausedByUs = desiredPauseState(state.phase, settings),
                        )
                    }
                WorkoutState.Idle -> Unit // Task 4 adds navigation handling here
                WorkoutState.Finished -> Unit // Task 4 adds navigation handling here
            }
        }

        private fun handleEvent(event: TimerEvent) {
            when (event) {
                is TimerEvent.PhaseChanged -> flashDucking()
                TimerEvent.WarningReached -> flashDucking()
                TimerEvent.Finished -> Unit
            }
        }

        private fun flashDucking() {
            duckJob?.cancel()
            duckJob =
                viewModelScope.launch {
                    val settings = settingsRepository.musicSettings.first()
                    if (!settings.duckingEnabled || !settings.cueSoundsEnabled) return@launch
                    _uiState.update { it.copy(isDucking = true) }
                    delay(DUCK_HOLD_MS)
                    _uiState.update { it.copy(isDucking = false) }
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

        fun onPauseResumeClick() {
            viewModelScope.launch {
                if (_uiState.value.isPaused) repository.resume() else repository.pause()
            }
        }

        fun onSkipClick() {
            viewModelScope.launch { repository.skip() }
        }
    }
```

- [ ] **Step 6: Run the tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.timer.TimerViewModelTest"`
Expected: PASS (all 7 tests)

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/audio/MediaKeyMusicController.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerUiState.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerViewModel.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerViewModelTest.kt
git commit -m "feat: TimerViewModel state derivation, controls, music status and ducking indicator"
```

---

### Task 4: `TimerViewModel` — navigation events and Stop confirmation

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerNavEvent.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerViewModel.kt`
- Modify: `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerViewModelTest.kt`

**Interfaces:**
- Consumes: `WorkoutStateRepository.suspend fun stop()` (existing); `TimerUiState.showStopConfirmation` (Task 3).
- Produces: `sealed interface TimerNavEvent { NavigateToComplete, NavigateToHome }`; `TimerViewModel.navEvents: SharedFlow<TimerNavEvent>`, `fun onStopClick()`, `fun onCancelStop()`, `fun onConfirmStop()` — consumed by Task 5 (`TimerScreen`'s `LaunchedEffect` and `BackHandler`/dialog wiring).

- [ ] **Step 1: Write the failing tests**

Add to `TimerViewModelTest.kt` (new imports: `io.github.lespelos.punchtimer.core.timer.WorkoutState`, `kotlinx.coroutines.launch`):

```kotlin
    @Test
    fun `Finished emits NavigateToComplete, resets the repository to Idle, and does not also emit NavigateToHome`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)
            val navEvents = mutableListOf<TimerNavEvent>()
            val collector = launch { viewModel.navEvents.collect { navEvents += it } }

            workoutRepository.start(
                WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 1_000, restDurationMs = 0, warningOffsetMs = 0),
            )
            runCurrent()
            advanceTimeBy(1_000)
            runCurrent()

            collector.cancel()
            assertEquals(listOf(TimerNavEvent.NavigateToComplete), navEvents)
            assertEquals(WorkoutState.Idle, workoutRepository.state.value)
        }

    @Test
    fun `an externally-stopped workout (Idle after Running) emits NavigateToHome`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)
            val navEvents = mutableListOf<TimerNavEvent>()
            val collector = launch { viewModel.navEvents.collect { navEvents += it } }

            workoutRepository.start(
                WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 0, warningOffsetMs = 0),
            )
            runCurrent()

            workoutRepository.stop() // simulates the notification's Stop action, external to this ViewModel
            runCurrent()

            collector.cancel()
            assertEquals(listOf(TimerNavEvent.NavigateToHome), navEvents)
        }

    @Test
    fun `Idle observed before any Running state does not emit a nav event`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)
            val navEvents = mutableListOf<TimerNavEvent>()
            val collector = launch { viewModel.navEvents.collect { navEvents += it } }

            runCurrent() // the ViewModel observes the initial Idle state, having never seen Running

            collector.cancel()
            assertTrue(navEvents.isEmpty())
            assertTrue(viewModel.uiState.value.isStarting)
        }

    @Test
    fun `stop confirmation shows on Stop click, cancel dismisses it, confirm stops the workout`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)

            workoutRepository.start(
                WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 5_000, restDurationMs = 0, warningOffsetMs = 0),
            )
            runCurrent()

            viewModel.onStopClick()
            assertTrue(viewModel.uiState.value.showStopConfirmation)

            viewModel.onCancelStop()
            assertFalse(viewModel.uiState.value.showStopConfirmation)
            assertTrue(workoutRepository.state.value is WorkoutState.Running)

            viewModel.onStopClick()
            viewModel.onConfirmStop()
            runCurrent()

            assertFalse(viewModel.uiState.value.showStopConfirmation)
            assertEquals(WorkoutState.Idle, workoutRepository.state.value)
        }
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.timer.TimerViewModelTest"`
Expected: FAIL to compile — `TimerNavEvent` doesn't exist yet, `navEvents`/`onStopClick`/`onCancelStop`/`onConfirmStop` don't exist on `TimerViewModel` yet.

- [ ] **Step 3: Write `TimerNavEvent`**

```kotlin
package io.github.lespelos.punchtimer.ui.timer

sealed interface TimerNavEvent {
    data object NavigateToComplete : TimerNavEvent

    data object NavigateToHome : TimerNavEvent
}
```

- [ ] **Step 4: Modify `TimerViewModel`**

Add imports: `kotlinx.coroutines.flow.MutableSharedFlow`, `kotlinx.coroutines.flow.SharedFlow`, `kotlinx.coroutines.flow.asSharedFlow`.

Add fields, right after `val uiState: StateFlow<TimerUiState> = _uiState.asStateFlow()`:

```kotlin
        private val _navEvents = MutableSharedFlow<TimerNavEvent>(extraBufferCapacity = 1)
        val navEvents: SharedFlow<TimerNavEvent> = _navEvents.asSharedFlow()

        private var hasSeenRunning = false
```

Replace `handleState` (now `suspend`, since `Finished`'s branch calls `repository.stop()` directly):

```kotlin
        private suspend fun handleState(
            state: WorkoutState,
            settings: MusicSettings,
        ) {
            when (state) {
                is WorkoutState.Running -> {
                    hasSeenRunning = true
                    _uiState.update {
                        it.copy(
                            isStarting = false,
                            phase = state.phase,
                            round = state.round,
                            totalRounds = state.totalRounds,
                            remainingSeconds = ceil(state.remainingMs / MS_PER_SECOND).toInt(),
                            isPaused = state.isPaused,
                            isMusicPausedByUs = desiredPauseState(state.phase, settings),
                        )
                    }
                }
                WorkoutState.Idle ->
                    if (hasSeenRunning) {
                        _navEvents.tryEmit(TimerNavEvent.NavigateToHome)
                    }
                WorkoutState.Finished -> {
                    // Reset before calling stop() below, since stop() synchronously sets the
                    // repository's state back to Idle - this collector will be re-invoked with
                    // that Idle almost immediately, and hasSeenRunning must already be false by
                    // then so the Idle branch above does not also emit NavigateToHome.
                    hasSeenRunning = false
                    _navEvents.tryEmit(TimerNavEvent.NavigateToComplete)
                    repository.stop()
                }
            }
        }
```

Add, after `onSkipClick`:

```kotlin
        fun onStopClick() {
            _uiState.update { it.copy(showStopConfirmation = true) }
        }

        fun onCancelStop() {
            _uiState.update { it.copy(showStopConfirmation = false) }
        }

        fun onConfirmStop() {
            _uiState.update { it.copy(showStopConfirmation = false) }
            viewModelScope.launch { repository.stop() }
        }
```

- [ ] **Step 5: Run the tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.timer.TimerViewModelTest"`
Expected: PASS (all 10 tests)

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerNavEvent.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerViewModel.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerViewModelTest.kt
git commit -m "feat: TimerViewModel navigation events and Stop confirmation"
```

---

### Task 5: Timer screen composables

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerScreen.kt`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
- Consumes: `TimerViewModel` (Tasks 3-4), `phaseColor`/`onPhaseColor` (Task 2), `io.github.lespelos.punchtimer.core.timer.formatDuration(Int): String` (existing).
- Produces: `@Composable fun TimerScreen(onWorkoutComplete: () -> Unit, onWorkoutStopped: () -> Unit, viewModel: TimerViewModel = hiltViewModel())` — consumed by Task 6 (nav graph). Also `@Composable fun TimerScreenContent(...)` (stateless, previewable — public (not `private`), so it can be exercised directly by `@Preview` functions in the same file — no other task depends on it directly, but it isn't visibility-restricted).

No JVM-testable logic here (Compose UI, no instrumented tests per the existing project convention — see Global Constraints). Verified by `assembleDebug` succeeding and, per the issue's own exit criterion, a manual full-workout run later.

- [ ] **Step 1: Add strings**

In `app/src/main/res/values/strings.xml`, add before `</resources>`:

```xml
  <string name="timer_phase_prep">PREP</string>
  <string name="timer_phase_work">WORK</string>
  <string name="timer_phase_rest">REST</string>
  <string name="timer_round_indicator">%1$s — Round %2$d/%3$d</string>
  <string name="timer_music_status_paused">Music paused</string>
  <string name="timer_music_status_ducking">Ducking audio</string>
  <string name="timer_control_pause">Pause</string>
  <string name="timer_control_resume">Resume</string>
  <string name="timer_control_skip">Skip</string>
  <string name="timer_control_stop">Stop</string>
  <string name="timer_stop_dialog_title">End workout?</string>
  <string name="timer_stop_dialog_message">Progress will be lost.</string>
  <string name="timer_stop_dialog_confirm">End</string>
  <string name="timer_stop_dialog_cancel">Cancel</string>
```

- [ ] **Step 2: Write `TimerScreen.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.timer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.formatDuration
import io.github.lespelos.punchtimer.ui.theme.onPhaseColor
import io.github.lespelos.punchtimer.ui.theme.phaseColor

private val COUNTDOWN_FONT_SIZE = 96.sp

@Composable
fun TimerScreen(
    onWorkoutComplete: () -> Unit,
    onWorkoutStopped: () -> Unit,
    viewModel: TimerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.navEvents.collect { event ->
            when (event) {
                TimerNavEvent.NavigateToComplete -> onWorkoutComplete()
                TimerNavEvent.NavigateToHome -> onWorkoutStopped()
            }
        }
    }

    BackHandler(enabled = !uiState.isStarting) { viewModel.onStopClick() }

    TimerScreenContent(
        uiState = uiState,
        onPauseResumeClick = viewModel::onPauseResumeClick,
        onSkipClick = viewModel::onSkipClick,
        onStopClick = viewModel::onStopClick,
        onConfirmStop = viewModel::onConfirmStop,
        onCancelStop = viewModel::onCancelStop,
    )
}

@Composable
fun TimerScreenContent(
    uiState: TimerUiState,
    onPauseResumeClick: () -> Unit,
    onSkipClick: () -> Unit,
    onStopClick: () -> Unit,
    onConfirmStop: () -> Unit,
    onCancelStop: () -> Unit,
) {
    if (uiState.isStarting) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val textColor = onPhaseColor(uiState.phase)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(phaseColor(uiState.phase))
                .safeDrawingPadding()
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RoundIndicator(uiState.phase, uiState.round, uiState.totalRounds, textColor)
        CountdownDisplay(uiState.remainingSeconds, textColor)
        MusicStatusChip(uiState.isMusicPausedByUs, uiState.isDucking, textColor)
        ControlRow(
            isPaused = uiState.isPaused,
            onPauseResumeClick = onPauseResumeClick,
            onSkipClick = onSkipClick,
            onStopClick = onStopClick,
        )
    }

    if (uiState.showStopConfirmation) {
        StopConfirmationDialog(onConfirm = onConfirmStop, onDismiss = onCancelStop)
    }
}

@Composable
private fun CountdownDisplay(
    remainingSeconds: Int,
    textColor: Color,
) {
    Text(text = formatDuration(remainingSeconds), color = textColor, fontSize = COUNTDOWN_FONT_SIZE)
}

@Composable
private fun RoundIndicator(
    phase: Phase,
    round: Int,
    totalRounds: Int,
    textColor: Color,
) {
    val phaseName =
        stringResource(
            when (phase) {
                Phase.PREP -> R.string.timer_phase_prep
                Phase.WORK -> R.string.timer_phase_work
                Phase.REST -> R.string.timer_phase_rest
            },
        )
    Text(text = stringResource(R.string.timer_round_indicator, phaseName, round, totalRounds), color = textColor)
}

@Composable
private fun MusicStatusChip(
    isMusicPausedByUs: Boolean,
    isDucking: Boolean,
    textColor: Color,
) {
    val label =
        when {
            isDucking -> stringResource(R.string.timer_music_status_ducking)
            isMusicPausedByUs -> stringResource(R.string.timer_music_status_paused)
            else -> null
        }
    if (label != null) {
        Text(text = label, color = textColor)
    }
}

@Composable
private fun ControlRow(
    isPaused: Boolean,
    onPauseResumeClick: () -> Unit,
    onSkipClick: () -> Unit,
    onStopClick: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onPauseResumeClick) {
            Text(stringResource(if (isPaused) R.string.timer_control_resume else R.string.timer_control_pause))
        }
        Button(onClick = onSkipClick) {
            Text(stringResource(R.string.timer_control_skip))
        }
        Button(onClick = onStopClick) {
            Text(stringResource(R.string.timer_control_stop))
        }
    }
}

@Composable
private fun StopConfirmationDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.timer_stop_dialog_title)) },
        text = { Text(stringResource(R.string.timer_stop_dialog_message)) },
        confirmButton = { Button(onClick = onConfirm) { Text(stringResource(R.string.timer_stop_dialog_confirm)) } },
        dismissButton = { Button(onClick = onDismiss) { Text(stringResource(R.string.timer_stop_dialog_cancel)) } },
    )
}

private fun previewState(
    phase: Phase,
    isMusicPausedByUs: Boolean = false,
    isDucking: Boolean = false,
) = TimerUiState(
    isStarting = false,
    phase = phase,
    round = 3,
    totalRounds = 8,
    remainingSeconds = 42,
    isMusicPausedByUs = isMusicPausedByUs,
    isDucking = isDucking,
)

@Preview(showBackground = true)
@Composable
private fun TimerScreenWorkPreview() {
    PunchTimerTheme {
        TimerScreenContent(
            uiState = previewState(Phase.WORK, isMusicPausedByUs = true),
            onPauseResumeClick = {},
            onSkipClick = {},
            onStopClick = {},
            onConfirmStop = {},
            onCancelStop = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TimerScreenRestPreview() {
    PunchTimerTheme {
        TimerScreenContent(
            uiState = previewState(Phase.REST, isDucking = true),
            onPauseResumeClick = {},
            onSkipClick = {},
            onStopClick = {},
            onConfirmStop = {},
            onCancelStop = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TimerScreenPrepPreview() {
    PunchTimerTheme {
        TimerScreenContent(
            uiState = previewState(Phase.PREP),
            onPauseResumeClick = {},
            onSkipClick = {},
            onStopClick = {},
            onConfirmStop = {},
            onCancelStop = {},
        )
    }
}
```

Add two more imports at the top of the file: `androidx.compose.ui.tooling.preview.Preview` and `io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme`.

- [ ] **Step 3: Build to confirm it compiles**

Run: `./gradlew assembleDebug`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Run ktlint/detekt**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS. If ktlint flags formatting, run `./gradlew ktlintFormat` and re-check.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerScreen.kt app/src/main/res/values/strings.xml
git commit -m "feat: Timer screen composables (countdown, round, music status, controls, stop dialog)"
```

---

### Task 6: Nav graph wiring, Home Start navigation, completion placeholder

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerCompleteScreen.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/navigation/PunchTimerNavGraph.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/home/HomeScreen.kt`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
- Consumes: `TimerScreen` (Task 5), existing `HOME_ROUTE`.
- Produces: `const val TIMER_ROUTE`, `const val TIMER_COMPLETE_ROUTE`; `@Composable fun TimerCompleteScreen(onDone: () -> Unit)`; `HomeScreen(onStarted: () -> Unit, viewModel: HomeViewModel = hiltViewModel())` (new required parameter). Nothing else in the app calls `HomeScreen` directly except `PunchTimerNavGraph`, so this is not a breaking change to any other call site.

No JVM-testable logic here (nav graph wiring, no dedicated test — same convention as the rest of this plan's Compose-only tasks).

- [ ] **Step 1: Add completion-placeholder strings**

In `app/src/main/res/values/strings.xml`, add before `</resources>`:

```xml
  <string name="timer_complete_title">Workout complete</string>
  <string name="timer_complete_done">Done</string>
```

- [ ] **Step 2: Write `TimerCompleteScreen.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.timer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.lespelos.punchtimer.R

@Composable
fun TimerCompleteScreen(onDone: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.timer_complete_title))
        Button(onClick = onDone) {
            Text(stringResource(R.string.timer_complete_done))
        }
    }
}
```

(Content beyond this placeholder — stats, ads, in-app review prompt — is #44's scope, per the design spec.)

- [ ] **Step 3: Modify `HomeScreen.kt`**

Change the function signature:

```kotlin
@Composable
fun HomeScreen(viewModel: HomeViewModel = hiltViewModel()) {
```

to:

```kotlin
@Composable
fun HomeScreen(
    onStarted: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
```

Change the Start button's `onClick`:

```kotlin
            onClick = {
                val intent =
                    Intent(context, WorkoutService::class.java).apply {
                        action = WorkoutService.ACTION_START
                    }
                ContextCompat.startForegroundService(context, intent)
            },
```

to:

```kotlin
            onClick = {
                val intent =
                    Intent(context, WorkoutService::class.java).apply {
                        action = WorkoutService.ACTION_START
                    }
                ContextCompat.startForegroundService(context, intent)
                onStarted()
            },
```

- [ ] **Step 4: Modify `PunchTimerNavGraph.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.lespelos.punchtimer.ui.home.HomeScreen
import io.github.lespelos.punchtimer.ui.timer.TimerCompleteScreen
import io.github.lespelos.punchtimer.ui.timer.TimerScreen

const val HOME_ROUTE = "home"
const val TIMER_ROUTE = "timer"
const val TIMER_COMPLETE_ROUTE = "timer_complete"

@Composable
fun PunchTimerNavGraph(navController: NavHostController = rememberNavController()) {
    NavHost(navController = navController, startDestination = HOME_ROUTE) {
        composable(HOME_ROUTE) {
            HomeScreen(onStarted = { navController.navigate(TIMER_ROUTE) })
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
    }
}
```

- [ ] **Step 5: Run the full unit test suite**

Run: `./gradlew testDebugUnitTest`
Expected: PASS (all tests, including `HomeViewModelTest` and `TimerViewModelTest`)

- [ ] **Step 6: Build the debug APK**

Run: `./gradlew assembleDebug`
Expected: BUILD SUCCESSFUL

- [ ] **Step 7: Run ktlint/detekt**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS. If ktlint flags formatting, run `./gradlew ktlintFormat` and re-check.

- [ ] **Step 8: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerCompleteScreen.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/navigation/PunchTimerNavGraph.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/home/HomeScreen.kt \
        app/src/main/res/values/strings.xml
git commit -m "feat: wire Timer and completion-placeholder routes into the nav graph"
```

---

## After all tasks: manual verification (per issue #43's own exit criterion)

This cannot be automated in this plan — it needs your device:

1. `./gradlew assembleDebug`, sideload the APK.
2. Set a short workout (e.g. 2 rounds, 5s prep, 10s work, 5s rest) from the Home screen, tap Start.
3. Confirm the Timer screen appears, background color/countdown/round update in sync with the notification.
4. Test Pause, Resume, Skip.
5. Test Stop (confirm dialog appears, cancelling stays, confirming returns to Home).
6. Test Android back button during a workout (same confirmation as Stop).
7. Let a workout finish naturally — confirm it lands on the "Workout complete" placeholder and `Done` returns to Home.
8. Stop the workout from the persistent notification while the Timer screen is open in the foreground — confirm the screen navigates back to Home on its own.
9. With `pauseDuringWork`/`pauseDuringRest`/`duckingEnabled` set in the (not-yet-built, #44) settings — for now, check the DataStore defaults (`pauseDuringRest = true`, `pauseDuringWork = false`, `duckingEnabled = true`) — confirm the music-status chip matches real player behavior (paused during Rest, ducking flashes near the T-warning and phase changes).

Once this is confirmed, update `docs/MASTER_PLAN.md`: check off #43's exit criteria, and add a decision-log entry noting the completed design (this plan's spec) and any findings from this manual pass.
