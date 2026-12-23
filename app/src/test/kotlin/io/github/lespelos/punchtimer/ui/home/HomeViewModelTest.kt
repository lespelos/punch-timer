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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * `HomeViewModel` fires-and-forgets writes via `viewModelScope.launch`, which write through to a
 * real DataStore actor. Awaiting that write from a test requires the write's coroutine to be on a
 * dispatcher the test can actually track to completion.
 *
 * Earlier attempts paired a `TestDispatcher` (or `Dispatchers.Unconfined`) for `Main` with a
 * *real* `Dispatchers.IO`-backed `CoroutineScope` for the repository's DataStore (mirroring
 * `SettingsRepositoryTest`, which is fine there because that test has no `Main` indirection and
 * awaits each write directly). That combination is provably racy here — reproduced empirically
 * with an isolated loop harness at a consistent 15-25% hang rate — because `runTest`'s scheduler
 * only tracks coroutines dispatched through *its own* `TestCoroutineScheduler`; work that hops to
 * a genuinely different real dispatcher (the DataStore's internal collector/actor bookkeeping on
 * `Dispatchers.IO`) is invisible to it, so `Flow.first { predicate }` can race the actor's
 * internal state transitions and hang forever.
 *
 * The fix: build the repository's backing `CoroutineScope` on the *same* `TestDispatcher`
 * instance used for `Dispatchers.Main`, so every coroutine involved — the ViewModel's
 * `viewModelScope.launch`, the DataStore's internal actor, and this test's own
 * `Flow.first { predicate }` collectors — is scheduled through one shared, single scheduler that
 * `runTest` can fully observe.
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
        Dispatchers.resetMain()
        if (::repositoryJob.isInitialized) {
            repositoryJob.cancel()
        }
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

    @Test
    fun `initial state loads persisted config`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updateRounds(6)
            repository.updatePrepDuration(5_000)
            repository.updateWorkDuration(120_000)
            repository.updateRestDuration(30_000)

            val viewModel = HomeViewModel(repository, workoutRepository)
            val state = viewModel.uiState.first { it.roundsText.isNotEmpty() }

            assertEquals("6", state.roundsText)
            assertEquals("5", state.prepText)
            assertEquals("120", state.workText)
            assertEquals("30", state.restText)
            assertTrue(state.canStart)
        }

    @Test
    fun `valid rounds edit clears error and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = HomeViewModel(repository, workoutRepository)
            viewModel.uiState.first { it.roundsText.isNotEmpty() }

            viewModel.onRoundsChanged("5")

            assertEquals("5", viewModel.uiState.value.roundsText)
            assertFalse(viewModel.uiState.value.roundsError)
            assertEquals(5, repository.workoutConfig.first { it.rounds == 5 }.rounds)
        }

    @Test
    fun `non-numeric rounds sets error and does not persist`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updateRounds(4)
            val viewModel = HomeViewModel(repository, workoutRepository)
            viewModel.uiState.first { it.roundsText.isNotEmpty() }

            viewModel.onRoundsChanged("abc")

            assertEquals("abc", viewModel.uiState.value.roundsText)
            assertTrue(viewModel.uiState.value.roundsError)
            assertFalse(viewModel.uiState.value.canStart)
            assertEquals(4, repository.workoutConfig.first().rounds)
        }

    @Test
    fun `rounds of zero sets error and does not persist`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updateRounds(4)
            val viewModel = HomeViewModel(repository, workoutRepository)
            viewModel.uiState.first { it.roundsText.isNotEmpty() }

            viewModel.onRoundsChanged("0")

            assertTrue(viewModel.uiState.value.roundsError)
            assertEquals(4, repository.workoutConfig.first().rounds)
        }

    @Test
    fun `work duration of zero sets error and does not persist`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updateWorkDuration(180_000)
            val viewModel = HomeViewModel(repository, workoutRepository)
            viewModel.uiState.first { it.workText.isNotEmpty() }

            viewModel.onWorkChanged("0")

            assertTrue(viewModel.uiState.value.workError)
            assertFalse(viewModel.uiState.value.canStart)
            assertEquals(180_000L, repository.workoutConfig.first().workDurationMs)
        }

    @Test
    fun `prep and rest accept zero`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = HomeViewModel(repository, workoutRepository)
            viewModel.uiState.first { it.prepText.isNotEmpty() }

            viewModel.onPrepChanged("0")
            viewModel.onRestChanged("0")

            assertFalse(viewModel.uiState.value.prepError)
            assertFalse(viewModel.uiState.value.restError)
            assertEquals(0L, repository.workoutConfig.first { it.prepDurationMs == 0L }.prepDurationMs)
            assertEquals(0L, repository.workoutConfig.first { it.restDurationMs == 0L }.restDurationMs)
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

    @Test
    fun `canStart is false when any single field is invalid`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = HomeViewModel(repository, workoutRepository)
            viewModel.uiState.first { it.restText.isNotEmpty() }

            viewModel.onRestChanged("-1")

            assertTrue(viewModel.uiState.value.restError)
            assertFalse(viewModel.uiState.value.canStart)
        }
}
