package io.github.lespelos.punchtimer.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.lespelos.punchtimer.core.audio.FakeCallStateSource
import io.github.lespelos.punchtimer.core.timer.TestClock
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private val CONFIG =
    WorkoutConfig(rounds = 1, prepDurationMs = 0, workDurationMs = 60_000, restDurationMs = 0, warningOffsetMs = 0)

@OptIn(ExperimentalCoroutinesApi::class)
class CallPauseCoordinatorTest {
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
        val appStore =
            PreferenceDataStoreFactory.create(
                scope = backgroundScope,
                produceFile = { tempFolder.newFile("app_settings.preferences_pb") },
            )
        return SettingsRepository(workoutStore, musicStore, appStore)
    }

    @Test
    fun `call starting while running and unpaused pauses the workout`() =
        runTest {
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val callStateSource = FakeCallStateSource()
            CallPauseCoordinator(callStateSource, settings, repository, backgroundScope)
            runCurrent()

            repository.start(CONFIG)
            runCurrent()
            callStateSource.setInCall(true)
            runCurrent()

            val state = repository.state.value as WorkoutState.Running
            assertTrue(state.isPaused)
        }

    @Test
    fun `call ending after we paused resumes the workout`() =
        runTest {
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val callStateSource = FakeCallStateSource()
            CallPauseCoordinator(callStateSource, settings, repository, backgroundScope)
            runCurrent()

            repository.start(CONFIG)
            runCurrent()
            callStateSource.setInCall(true)
            runCurrent()
            callStateSource.setInCall(false)
            runCurrent()

            val state = repository.state.value as WorkoutState.Running
            assertFalse(state.isPaused)
        }

    @Test
    fun `call starting while user already paused does not later auto-resume on call end`() =
        runTest {
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val callStateSource = FakeCallStateSource()
            CallPauseCoordinator(callStateSource, settings, repository, backgroundScope)
            runCurrent()

            repository.start(CONFIG)
            runCurrent()
            repository.pause()
            runCurrent()
            callStateSource.setInCall(true)
            runCurrent()
            callStateSource.setInCall(false)
            runCurrent()

            val state = repository.state.value as WorkoutState.Running
            assertTrue(state.isPaused)
        }

    @Test
    fun `call during an idle workout is a no-op`() =
        runTest {
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val callStateSource = FakeCallStateSource()
            CallPauseCoordinator(callStateSource, settings, repository, backgroundScope)
            runCurrent()

            callStateSource.setInCall(true)
            runCurrent()
            callStateSource.setInCall(false)
            runCurrent()

            assertEquals(WorkoutState.Idle, repository.state.value)
        }

    @Test
    fun `disabled setting means a call never pauses the workout`() =
        runTest {
            val settings = createSettingsRepository()
            settings.updatePauseOnCallEnabled(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val callStateSource = FakeCallStateSource()
            CallPauseCoordinator(callStateSource, settings, repository, backgroundScope)
            runCurrent()

            repository.start(CONFIG)
            runCurrent()
            callStateSource.setInCall(true)
            runCurrent()

            val state = repository.state.value as WorkoutState.Running
            assertFalse(state.isPaused)
        }

    @Test
    fun `call ending after the workout was stopped mid-call does not resume it`() =
        runTest {
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val callStateSource = FakeCallStateSource()
            CallPauseCoordinator(callStateSource, settings, repository, backgroundScope)
            runCurrent()

            repository.start(CONFIG)
            runCurrent()
            callStateSource.setInCall(true)
            runCurrent()
            repository.stop()
            runCurrent()
            callStateSource.setInCall(false)
            runCurrent()

            assertEquals(WorkoutState.Idle, repository.state.value)
        }
}
