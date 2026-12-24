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
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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
            appSettingsStore = createStore(scope, File(tempFolder.root, "app_settings.preferences_pb")),
        )
    }

    @Test
    fun `renders countdown, phase and round from a running workout, rounded up to the next second`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)

            workoutRepository.start(
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 3_000,
                    warningOffsetMs = 0,
                ),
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
    fun `keepScreenOn follows the app-wide keep-screen-on setting`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)
            runCurrent()
            assertTrue(viewModel.uiState.value.keepScreenOn) // setting defaults to on

            settingsRepository.updateKeepScreenOnEnabled(false)
            runCurrent()

            assertFalse(viewModel.uiState.value.keepScreenOn)
        }

    @Test
    fun `pause and resume toggle isPaused via the repository`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)

            workoutRepository.start(
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 0,
                    warningOffsetMs = 0,
                ),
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
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 3_000,
                    warningOffsetMs = 0,
                ),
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
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 3_000,
                    warningOffsetMs = 0,
                ),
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
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 0,
                    warningOffsetMs = 2_000,
                ),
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
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 5_000,
                    warningOffsetMs = 1_000,
                ),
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
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 5_000,
                    warningOffsetMs = 1_000,
                ),
            )
            runCurrent()
            advanceTimeBy(4_000) // WarningReached in Work1 (remaining == 1_000)
            runCurrent()
            assertTrue(viewModel.uiState.value.isDucking)

            advanceTimeBy(1_000) // t=5_000: Work1 -> Rest1, PhaseChanged retriggers before first hold ends (t=5_500)
            runCurrent()
            assertTrue(viewModel.uiState.value.isDucking)

            advanceTimeBy(1_000) // t=6_000: only 1_000ms since retrigger at t=5_000 - extended window hasn't elapsed
            runCurrent()
            assertTrue(viewModel.uiState.value.isDucking)

            advanceTimeBy(500) // t=6_500: exactly DUCK_HOLD_MS (1_500ms) since the retrigger
            runCurrent()
            assertFalse(viewModel.uiState.value.isDucking)
        }

    @Test
    fun `Finished emits NavigateToComplete, resets the repository to Idle, and does not also emit NavigateToHome`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)
            val navEvents = mutableListOf<TimerNavEvent>()
            val collector = launch { viewModel.navEvents.collect { navEvents += it } }

            workoutRepository.start(
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 0,
                    workDurationMs = 1_000,
                    restDurationMs = 0,
                    warningOffsetMs = 0,
                ),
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
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 0,
                    warningOffsetMs = 0,
                ),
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
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 0,
                    warningOffsetMs = 0,
                ),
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

    private val ringConfig =
        WorkoutConfig(
            rounds = 2,
            prepDurationMs = 2_000,
            workDurationMs = 10_000,
            restDurationMs = 4_000,
            warningOffsetMs = 0,
        )

    @Test
    fun `ring progress follows the remaining time of each phase, is frozen while paused and full after a skip`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val viewModel = TimerViewModel(workoutRepository, createSettingsRepository())

            workoutRepository.start(ringConfig)
            runCurrent()
            assertEquals(1f, viewModel.uiState.value.progress, 0f) // prep, full

            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(0.5f, viewModel.uiState.value.progress, 0.05f)

            viewModel.onPauseResumeClick()
            runCurrent()
            val frozen = viewModel.uiState.value.progress
            advanceTimeBy(5_000)
            runCurrent()
            assertEquals(frozen, viewModel.uiState.value.progress, 0f)

            viewModel.onPauseResumeClick()
            viewModel.onSkipClick() // PREP -> WORK
            runCurrent()
            assertEquals(Phase.WORK, viewModel.uiState.value.phase)
            assertEquals(1f, viewModel.uiState.value.progress, 0f)
        }

    @Test
    fun `next step is derived from the config the workout was started with`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)

            workoutRepository.start(ringConfig)
            runCurrent()
            assertEquals(NextStep.Work(10), viewModel.uiState.value.nextStep) // prep

            // Changing the saved settings mid-workout must not change what the running workout shows.
            settingsRepository.updateWorkoutSetup(
                rounds = 9,
                prepDurationMs = 1_000,
                workDurationMs = 99_000,
                restDurationMs = 77_000,
            )
            runCurrent()

            workoutRepository.skip() // WORK round 1
            runCurrent()
            assertEquals(NextStep.Rest(4), viewModel.uiState.value.nextStep)

            workoutRepository.skip() // REST
            runCurrent()
            assertEquals(NextStep.Work(10), viewModel.uiState.value.nextStep)

            workoutRepository.skip() // WORK round 2 (last)
            runCurrent()
            assertEquals(NextStep.LastRound, viewModel.uiState.value.nextStep)
        }

    @Test
    fun `opening the stop dialog pauses a running workout and Keep going resumes it`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val viewModel = TimerViewModel(workoutRepository, createSettingsRepository())
            workoutRepository.start(ringConfig)
            runCurrent()

            viewModel.onStopClick()
            runCurrent()
            assertTrue(viewModel.uiState.value.showStopConfirmation)
            assertTrue(viewModel.uiState.value.isPaused)

            viewModel.onCancelStop()
            runCurrent()
            assertFalse(viewModel.uiState.value.showStopConfirmation)
            assertFalse(viewModel.uiState.value.isPaused)
        }

    @Test
    fun `closing the stop dialog keeps a workout that was already paused paused`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val viewModel = TimerViewModel(workoutRepository, createSettingsRepository())
            workoutRepository.start(ringConfig)
            runCurrent()
            viewModel.onPauseResumeClick()
            runCurrent()

            viewModel.onStopClick()
            viewModel.onCancelStop()
            runCurrent()

            assertFalse(viewModel.uiState.value.showStopConfirmation)
            assertTrue(viewModel.uiState.value.isPaused)
        }

    @Test
    fun `a second Stop click while the dialog is open does not forget that the workout was running`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val viewModel = TimerViewModel(workoutRepository, createSettingsRepository())
            workoutRepository.start(ringConfig)
            runCurrent()

            viewModel.onStopClick()
            runCurrent()
            viewModel.onStopClick() // e.g. system back while the dialog is showing
            runCurrent()
            viewModel.onCancelStop()
            runCurrent()

            assertFalse(viewModel.uiState.value.isPaused)
        }

    @Test
    fun `ending the workout from the dialog stops it without resuming`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val viewModel = TimerViewModel(workoutRepository, createSettingsRepository())
            workoutRepository.start(ringConfig)
            runCurrent()

            viewModel.onStopClick()
            runCurrent()
            viewModel.onConfirmStop()
            runCurrent()

            assertEquals(WorkoutState.Idle, workoutRepository.state.value)
            assertFalse(viewModel.uiState.value.showStopConfirmation)
        }

    @Test
    fun `isMusicPausedByUs is also true while the workout is paused, when music control is on`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            settingsRepository.updatePauseDuringWork(false)
            settingsRepository.updatePauseDuringRest(true)
            runCurrent()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)
            workoutRepository.start(ringConfig.copy(prepDurationMs = 0))
            runCurrent()
            assertFalse(viewModel.uiState.value.isMusicPausedByUs) // WORK plays music

            viewModel.onPauseResumeClick()
            runCurrent()
            assertTrue(viewModel.uiState.value.isMusicPausedByUs)

            viewModel.onPauseResumeClick()
            runCurrent()
            assertFalse(viewModel.uiState.value.isMusicPausedByUs)
        }

    @Test
    fun `isMusicPausedByUs stays false while paused when both pause toggles are off`() =
        runTest(testDispatcher) {
            val workoutRepository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val settingsRepository = createSettingsRepository()
            settingsRepository.updatePauseDuringWork(false)
            settingsRepository.updatePauseDuringRest(false)
            runCurrent()
            val viewModel = TimerViewModel(workoutRepository, settingsRepository)
            workoutRepository.start(ringConfig.copy(prepDurationMs = 0))
            runCurrent()

            viewModel.onPauseResumeClick()
            runCurrent()

            assertTrue(viewModel.uiState.value.isPaused)
            assertFalse(viewModel.uiState.value.isMusicPausedByUs)
        }
}
