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
            appSettingsStore = createStore(scope, File(tempFolder.root, "app_settings.preferences_pb")),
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
