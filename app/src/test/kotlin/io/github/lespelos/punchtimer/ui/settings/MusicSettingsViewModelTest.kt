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
            appSettingsStore = createStore(scope, File(tempFolder.root, "app_settings.preferences_pb")),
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
