package io.github.lespelos.punchtimer.ui.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * `HomeViewModel` derives its state from the repository's DataStore flows and writes through
 * `viewModelScope.launch`. As in the earlier Home/Timer ViewModel tests (decision log, 2026-08-02/03),
 * the repository's backing scope is built on the *same* `TestDispatcher` used for `Dispatchers.Main`,
 * so `runTest` observes every coroutine involved (the DataStore actor included) and nothing races.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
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
        // Cancel before resetMain: the VM's continuous collectors need Main to resume on cancellation.
        if (::repositoryJob.isInitialized) {
            repositoryJob.cancel()
        }
        Dispatchers.resetMain()
    }

    private val shortWorkout =
        WorkoutConfig(
            rounds = 1,
            prepDurationMs = 0,
            workDurationMs = 60_000,
            restDurationMs = 0,
        )

    // Shares the test dispatcher so the repository's engine ticks are driven by this test's scheduler.
    private val workoutRepository by lazy {
        WorkoutStateRepository({ 0L }, CoroutineScope(testDispatcher + SupervisorJob()))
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
            appSettingsStore = createStore(scope, File(tempFolder.root, "app_settings.preferences_pb")),
        )
    }

    private suspend fun HomeViewModel.loaded(): HomeUiState = uiState.first { it.loaded }

    @Test
    fun `start is disabled until the stored config has loaded`() =
        runTest(testDispatcher) {
            assertFalse(HomeUiState().canStart)
            assertTrue(HomeViewModel(createRepository(), workoutRepository).loaded().canStart)
        }

    @Test
    fun `initial state loads persisted config`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updateWorkoutSetup(6, 5_000, 120_000, 30_000)

            val state = HomeViewModel(repository, workoutRepository).loaded()

            assertEquals(6, state.rounds)
            assertEquals(5, state.prepSeconds)
            assertEquals(120, state.workSeconds)
            assertEquals(30, state.restSeconds)
            assertTrue(state.canStart)
        }

    @Test
    fun `defaults load when nothing is stored`() =
        runTest(testDispatcher) {
            val state = HomeViewModel(createRepository(), workoutRepository).loaded()

            assertEquals(1, state.rounds)
            assertEquals(MusicChoice.DURING_REST, state.musicChoice)
        }

    @Test
    fun `selecting a preset writes all four values`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = HomeViewModel(repository, workoutRepository)
            viewModel.loaded()

            viewModel.onPresetSelected(HOME_PRESETS[1])

            val config = repository.workoutConfig.first { it.rounds == 8 }
            assertEquals(10_000L, config.prepDurationMs)
            assertEquals(20_000L, config.workDurationMs)
            assertEquals(10_000L, config.restDurationMs)
            assertEquals(HOME_PRESETS[1], viewModel.uiState.value.selectedPreset)
        }

    @Test
    fun `changing a value deselects the preset and setting it back reselects it`() =
        runTest(testDispatcher) {
            val viewModel = HomeViewModel(createRepository(), workoutRepository)
            viewModel.loaded()
            viewModel.onPresetSelected(HOME_PRESETS[0])
            assertEquals(HOME_PRESETS[0], viewModel.uiState.value.selectedPreset)

            viewModel.onWorkChanged(170)
            assertNull(viewModel.uiState.value.selectedPreset)

            viewModel.onWorkChanged(180)
            assertEquals(HOME_PRESETS[0], viewModel.uiState.value.selectedPreset)
        }

    @Test
    fun `total follows the state and matches the presets`() =
        runTest(testDispatcher) {
            val viewModel = HomeViewModel(createRepository(), workoutRepository)
            viewModel.loaded()

            viewModel.onPresetSelected(HOME_PRESETS[0])
            assertEquals(47 * 60 + 10, viewModel.uiState.value.totalSeconds)
            viewModel.onPresetSelected(HOME_PRESETS[1])
            assertEquals(4 * 60, viewModel.uiState.value.totalSeconds)
            viewModel.onPresetSelected(HOME_PRESETS[2])
            assertEquals(9 * 60 + 50, viewModel.uiState.value.totalSeconds)
            repeat(HOME_PRESETS[2].rounds) { viewModel.onRoundsDecrement() }
            assertEquals(1, viewModel.uiState.value.rounds)
            assertEquals(10 + 40, viewModel.uiState.value.totalSeconds)
        }

    @Test
    fun `rounds stay within 1 and 99 and persist`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = HomeViewModel(repository, workoutRepository)
            viewModel.loaded()

            viewModel.onRoundsDecrement()
            assertEquals(1, viewModel.uiState.value.rounds)
            assertFalse(viewModel.uiState.value.canDecrementRounds)

            viewModel.onRoundsIncrement()
            assertEquals(2, repository.workoutConfig.first { it.rounds == 2 }.rounds)

            repeat(200) { viewModel.onRoundsIncrement() }
            assertEquals(99, viewModel.uiState.value.rounds)
            assertFalse(viewModel.uiState.value.canIncrementRounds)
        }

    @Test
    fun `stored rounds above 99 display and are untouched until a button is pressed`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updateRounds(120)
            val viewModel = HomeViewModel(repository, workoutRepository)

            assertEquals(120, viewModel.loaded().rounds)
            assertFalse(viewModel.uiState.value.canIncrementRounds)
            assertEquals(120, repository.workoutConfig.first().rounds)

            viewModel.onRoundsDecrement()
            assertEquals(119, repository.workoutConfig.first { it.rounds == 119 }.rounds)
        }

    @Test
    fun `duration edits persist and keep the other fields`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updateWorkoutSetup(5, 10_000, 180_000, 60_000)
            val viewModel = HomeViewModel(repository, workoutRepository)
            viewModel.loaded()

            viewModel.onPrepChanged(0)
            viewModel.onWorkChanged(47)
            viewModel.onRestChanged(0)

            val config = repository.workoutConfig.first { it.prepDurationMs == 0L && it.restDurationMs == 0L }
            assertEquals(5, config.rounds)
            assertEquals(47_000L, config.workDurationMs)
        }

    @Test
    fun `work duration never goes below one second`() =
        runTest(testDispatcher) {
            val viewModel = HomeViewModel(createRepository(), workoutRepository)
            viewModel.loaded()

            viewModel.onWorkChanged(0)

            assertEquals(1, viewModel.uiState.value.workSeconds)
        }

    @Test
    fun `music choices write both booleans`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = HomeViewModel(repository, workoutRepository)
            viewModel.loaded()

            viewModel.onMusicChoiceSelected(MusicChoice.DURING_WORK)
            var music = repository.musicSettings.first { it.pauseDuringWork }
            assertFalse(music.pauseDuringRest)
            assertEquals(MusicChoice.DURING_WORK, viewModel.uiState.value.musicChoice)

            viewModel.onMusicChoiceSelected(MusicChoice.NEVER)
            music = repository.musicSettings.first { !it.pauseDuringWork }
            assertFalse(music.pauseDuringRest)
            assertEquals(MusicChoice.NEVER, viewModel.uiState.value.musicChoice)

            viewModel.onMusicChoiceSelected(MusicChoice.DURING_REST)
            music = repository.musicSettings.first { it.pauseDuringRest }
            assertFalse(music.pauseDuringWork)
        }

    @Test
    fun `both booleans on shows no option and leaves the data alone`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updatePauseDuringRest(true)
            repository.updatePauseDuringWork(true)

            val state = HomeViewModel(repository, workoutRepository).loaded()

            assertNull(state.musicChoice)
            val music = repository.musicSettings.first()
            assertTrue(music.pauseDuringRest)
            assertTrue(music.pauseDuringWork)
        }

    @Test
    fun `isWorkoutRunning follows the workout repository state`() =
        runTest(testDispatcher) {
            val viewModel = HomeViewModel(createRepository(), workoutRepository)
            assertFalse(viewModel.isWorkoutRunning.value)

            workoutRepository.start(shortWorkout)
            assertTrue(viewModel.isWorkoutRunning.first { it })

            workoutRepository.stop()
            assertFalse(viewModel.isWorkoutRunning.first { !it })
        }

    @Test
    fun `isWorkoutRunning is already true when home opens onto a restored workout`() =
        runTest(testDispatcher) {
            workoutRepository.start(shortWorkout)

            val viewModel = HomeViewModel(createRepository(), workoutRepository)

            assertTrue(viewModel.isWorkoutRunning.value)
            workoutRepository.stop()
        }
}
