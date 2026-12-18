// app/src/test/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsViewModelTest.kt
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class AppSettingsViewModelTest {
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
            repository.updateTheme(AppTheme.DARK)
            repository.updateHapticsEnabled(false)
            repository.updateKeepScreenOnEnabled(false)

            val viewModel = AppSettingsViewModel(repository)
            val state = viewModel.uiState.first { it.isLoaded }

            assertEquals(AppTheme.DARK, state.theme)
            assertFalse(state.hapticsEnabled)
            assertFalse(state.keepScreenOnEnabled)
        }

    @Test
    fun `changing theme updates state and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = AppSettingsViewModel(repository)
            viewModel.uiState.first { it.isLoaded }

            viewModel.onThemeChanged(AppTheme.LIGHT)

            assertEquals(AppTheme.LIGHT, viewModel.uiState.value.theme)
            assertEquals(AppTheme.LIGHT, repository.appSettings.first { it.theme == AppTheme.LIGHT }.theme)
        }

    @Test
    fun `toggling haptics updates state and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = AppSettingsViewModel(repository)
            viewModel.uiState.first { it.isLoaded }

            viewModel.onHapticsChanged(false)

            assertFalse(viewModel.uiState.value.hapticsEnabled)
            assertFalse(repository.appSettings.first { !it.hapticsEnabled }.hapticsEnabled)
        }

    @Test
    fun `toggling keep screen on updates state and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = AppSettingsViewModel(repository)
            viewModel.uiState.first { it.isLoaded }

            viewModel.onKeepScreenOnChanged(false)

            assertFalse(viewModel.uiState.value.keepScreenOnEnabled)
            assertFalse(repository.appSettings.first { !it.keepScreenOnEnabled }.keepScreenOnEnabled)
        }

    @Test
    fun `toggling tts updates state and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = AppSettingsViewModel(repository)
            val initial = viewModel.uiState.first { it.isLoaded }
            assertFalse(initial.ttsEnabled)

            viewModel.onTtsChanged(true)

            assertEquals(true, viewModel.uiState.value.ttsEnabled)
            assertEquals(true, repository.appSettings.first { it.ttsEnabled }.ttsEnabled)
        }

    @Test
    fun `initial state loads hasRequestedNotificationPermission`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.markNotificationPermissionRequested()

            val viewModel = AppSettingsViewModel(repository)
            val state = viewModel.uiState.first { it.isLoaded }

            assertEquals(true, state.hasRequestedNotificationPermission)
        }

    @Test
    fun `onNotificationPermissionRequested updates state and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = AppSettingsViewModel(repository)
            viewModel.uiState.first { it.isLoaded }

            viewModel.onNotificationPermissionRequested()

            assertEquals(true, viewModel.uiState.value.hasRequestedNotificationPermission)
            assertEquals(true, repository.hasRequestedNotificationPermission.first())
        }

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
}
