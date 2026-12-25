package io.github.lespelos.punchtimer.ui.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import io.github.lespelos.punchtimer.core.data.AppTheme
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
 * Same shared-TestDispatcher pattern as HomeViewModelTest (2026-08-02 decision log): the repository's backing
 * CoroutineScope must run on the same TestDispatcher instance used for Dispatchers.Main.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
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
    fun `initial state loads every persisted setting`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updateTheme(AppTheme.DARK)
            repository.updateHapticsEnabled(false)
            repository.updateKeepScreenOnEnabled(false)
            repository.updatePauseOnCallEnabled(false)
            repository.updateTtsEnabled(true)
            repository.updateCueSoundsEnabled(false)
            repository.updateDuckingEnabled(false)
            repository.updateWarningOffset(15_000)
            repository.markNotificationPermissionRequested()

            val state = SettingsViewModel(repository).uiState.first { it.isLoaded }

            assertEquals(AppTheme.DARK, state.theme)
            assertFalse(state.hapticsEnabled)
            assertFalse(state.keepScreenOnEnabled)
            assertFalse(state.pauseOnCallEnabled)
            assertTrue(state.ttsEnabled)
            assertFalse(state.cueSoundsEnabled)
            assertFalse(state.duckingEnabled)
            assertEquals(15_000L, state.warningOffsetMs)
            assertTrue(state.hasRequestedNotificationPermission)
        }

    @Test
    fun `defaults are loaded when nothing was stored`() =
        runTest(testDispatcher) {
            val state = SettingsViewModel(createRepository()).uiState.first { it.isLoaded }

            assertEquals(AppTheme.SYSTEM, state.theme)
            assertTrue(state.cueSoundsEnabled)
            assertTrue(state.duckingEnabled)
            assertFalse(state.ttsEnabled)
            assertEquals(10_000L, state.warningOffsetMs)
        }

    @Test
    fun `an off-list warning offset is loaded as it is`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updateWarningOffset(12_000)

            val state = SettingsViewModel(repository).uiState.first { it.isLoaded }

            assertEquals(12_000L, state.warningOffsetMs)
            assertEquals(12_000L, repository.workoutConfig.first().warningOffsetMs)
        }

    @Test
    fun `changing theme updates state and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.first { it.isLoaded }

            viewModel.onThemeChanged(AppTheme.LIGHT)

            assertEquals(AppTheme.LIGHT, viewModel.uiState.value.theme)
            assertEquals(AppTheme.LIGHT, repository.appSettings.first { it.theme == AppTheme.LIGHT }.theme)
        }

    @Test
    fun `toggling app switches updates state and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.first { it.isLoaded }

            viewModel.onHapticsChanged(false)
            viewModel.onKeepScreenOnChanged(false)
            viewModel.onPauseOnCallChanged(false)
            viewModel.onTtsChanged(true)

            val state = viewModel.uiState.value
            assertFalse(state.hapticsEnabled)
            assertFalse(state.keepScreenOnEnabled)
            assertFalse(state.pauseOnCallEnabled)
            assertTrue(state.ttsEnabled)
            val stored = repository.appSettings.first()
            assertFalse(stored.hapticsEnabled)
            assertFalse(stored.keepScreenOnEnabled)
            assertFalse(stored.pauseOnCallEnabled)
            assertTrue(stored.ttsEnabled)
        }

    @Test
    fun `toggling cue sounds persists and leaves the ducking value alone`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.first { it.isLoaded }

            viewModel.onCueSoundsChanged(false)

            assertFalse(viewModel.uiState.value.cueSoundsEnabled)
            assertTrue(viewModel.uiState.value.duckingEnabled)
            val stored = repository.musicSettings.first()
            assertFalse(stored.cueSoundsEnabled)
            assertTrue(stored.duckingEnabled)
        }

    @Test
    fun `toggling ducking updates state and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.first { it.isLoaded }

            viewModel.onDuckingChanged(false)

            assertFalse(viewModel.uiState.value.duckingEnabled)
            assertFalse(repository.musicSettings.first { !it.duckingEnabled }.duckingEnabled)
        }

    @Test
    fun `picking a warning offset updates state and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.first { it.isLoaded }

            viewModel.onWarningOffsetChanged(30_000L)

            assertEquals(30_000L, viewModel.uiState.value.warningOffsetMs)
            assertEquals(30_000L, repository.workoutConfig.first { it.warningOffsetMs == 30_000L }.warningOffsetMs)
        }

    @Test
    fun `picking none stores zero`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.first { it.isLoaded }

            viewModel.onWarningOffsetChanged(0L)

            assertEquals(0L, repository.workoutConfig.first { it.warningOffsetMs == 0L }.warningOffsetMs)
        }

    @Test
    fun `no change on this page touches the pause music values owned by Home`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.updateMusicPauseMode(pauseDuringRest = false, pauseDuringWork = true)
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.first { it.isLoaded }

            viewModel.onCueSoundsChanged(false)
            viewModel.onDuckingChanged(false)
            viewModel.onWarningOffsetChanged(5_000L)
            viewModel.onThemeChanged(AppTheme.DARK)

            val stored = repository.musicSettings.first()
            assertFalse(stored.pauseDuringRest)
            assertTrue(stored.pauseDuringWork)
        }

    @Test
    fun `onNotificationPermissionRequested updates state and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = SettingsViewModel(repository)
            viewModel.uiState.first { it.isLoaded }

            viewModel.onNotificationPermissionRequested()

            assertTrue(viewModel.uiState.value.hasRequestedNotificationPermission)
            assertTrue(repository.hasRequestedNotificationPermission.first())
        }
}
