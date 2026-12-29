package io.github.lespelos.punchtimer.ui.onboarding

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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {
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
    fun `starts on the USP page`() =
        runTest(testDispatcher) {
            val viewModel = OnboardingViewModel(createRepository())
            assertEquals(OnboardingPage.USP, viewModel.uiState.value.page)
        }

    @Test
    fun `onNextFromUspPage moves to the permission page`() =
        runTest(testDispatcher) {
            val viewModel = OnboardingViewModel(createRepository())
            viewModel.onNextFromUspPage()
            assertEquals(OnboardingPage.PERMISSION, viewModel.uiState.value.page)
        }

    @Test
    fun `onNotificationPermissionRequested persists the flag`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = OnboardingViewModel(repository)

            viewModel.onNotificationPermissionRequested()

            assertTrue(repository.hasRequestedNotificationPermission.first())
        }

    @Test
    fun `onOnboardingComplete marks onboarding seen and invokes the callback`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = OnboardingViewModel(repository)
            var callbackInvoked = false

            viewModel.onOnboardingComplete { callbackInvoked = true }

            assertTrue(repository.hasSeenOnboarding.first())
            assertTrue(callbackInvoked)
        }

    @Test
    fun `back from the permission page returns to the USP page`() =
        runTest(testDispatcher) {
            val viewModel = OnboardingViewModel(createRepository())
            viewModel.onNextFromUspPage()

            viewModel.onBackFromPermissionPage()

            assertEquals(OnboardingPage.USP, viewModel.uiState.value.page)
        }

    @Test
    fun `back from the permission page does nothing on the USP page`() =
        runTest(testDispatcher) {
            val viewModel = OnboardingViewModel(createRepository())

            viewModel.onBackFromPermissionPage()

            assertEquals(OnboardingPage.USP, viewModel.uiState.value.page)
        }

    @Test
    fun `onOnboardingComplete marks onboarding seen even from the USP page`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = OnboardingViewModel(repository)

            viewModel.onOnboardingComplete {}

            assertEquals(OnboardingPage.USP, viewModel.uiState.value.page)
            assertTrue(repository.hasSeenOnboarding.first())
        }
}
