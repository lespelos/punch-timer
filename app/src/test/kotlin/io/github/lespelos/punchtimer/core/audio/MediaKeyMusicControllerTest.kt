package io.github.lespelos.punchtimer.core.audio

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.lespelos.punchtimer.core.data.FakeWorkoutSnapshotStore
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.TestClock
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val PAUSE = 127 // android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
private const val PLAY = 126 // android.view.KeyEvent.KEYCODE_MEDIA_PLAY

@OptIn(ExperimentalCoroutinesApi::class)
class MediaKeyMusicControllerTest {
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
    fun `pauseDuringRest alone pauses on REST and resumes on WORK`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val controller = MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            controller.onPhaseChange(Phase.PREP)
            controller.onPhaseChange(Phase.WORK)
            controller.onPhaseChange(Phase.REST)
            controller.onPhaseChange(Phase.WORK)

            assertEquals(listOf(PAUSE, PLAY), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `pauseDuringWork alone pauses on WORK and resumes on REST`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(false) // override the true default so only pauseDuringWork is on
            settings.updatePauseDuringWork(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val controller = MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            controller.onPhaseChange(Phase.PREP)
            controller.onPhaseChange(Phase.WORK)
            controller.onPhaseChange(Phase.REST)
            controller.onPhaseChange(Phase.WORK)

            assertEquals(listOf(PAUSE, PLAY, PAUSE), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `both toggles on stays paused across WORK and REST, only resumes on PREP`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(true)
            settings.updatePauseDuringWork(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val controller = MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            controller.onPhaseChange(Phase.PREP)
            controller.onPhaseChange(Phase.WORK)
            controller.onPhaseChange(Phase.REST)
            controller.onPhaseChange(Phase.WORK)
            controller.onPhaseChange(Phase.PREP)

            assertEquals(listOf(PAUSE, PLAY), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `both toggles off never touches playback`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val controller = MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            controller.onPhaseChange(Phase.PREP)
            controller.onPhaseChange(Phase.WORK)
            controller.onPhaseChange(Phase.REST)
            controller.onPhaseChange(Phase.WORK)

            assertEquals(emptyList<Int>(), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `repeated onPhaseChange into the same desired state sends no extra key events`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val controller = MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            controller.onPhaseChange(Phase.REST)
            controller.onPhaseChange(Phase.REST)
            controller.onPhaseChange(Phase.REST)

            assertEquals(listOf(PAUSE), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `duck and unduck call the adapter directly`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            val controller = MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            controller.duck()
            controller.unduck()

            assertEquals(1, adapter.duckRequestCount)
            assertEquals(1, adapter.duckAbandonCount)
        }

    @Test
    fun `PhaseChanged triggers duck then unduck after the hold delay when ducking is enabled`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository() // defaults: duckingEnabled=true, cueSoundsEnabled=true
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            repository.start(
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 1_000,
                    restDurationMs = 1_000,
                    warningOffsetMs = 0,
                ),
            )
            advanceTimeBy(1_000) // Work1 -> Rest1: PhaseChanged fires
            runCurrent()

            assertEquals(1, adapter.duckRequestCount)
            assertEquals(0, adapter.duckAbandonCount) // hold delay hasn't elapsed yet

            advanceTimeBy(1_500) // DUCK_HOLD_MS elapses
            runCurrent()

            assertEquals(1, adapter.duckAbandonCount)
        }

    @Test
    fun `ducking is skipped when duckingEnabled is false`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updateDuckingEnabled(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            repository.start(
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 1_000,
                    restDurationMs = 1_000,
                    warningOffsetMs = 0,
                ),
            )
            advanceTimeBy(1_000)
            runCurrent()

            assertEquals(0, adapter.duckRequestCount)
        }

    @Test
    fun `ducking is skipped when cueSoundsEnabled is false`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updateCueSoundsEnabled(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            repository.start(
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 1_000,
                    restDurationMs = 1_000,
                    warningOffsetMs = 0,
                ),
            )
            advanceTimeBy(1_000)
            runCurrent()

            assertEquals(0, adapter.duckRequestCount)
        }

    @Test
    fun `resumes playback when the workout is stopped while paused by us`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            repository.start(
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 1_000,
                    restDurationMs = 1_000,
                    warningOffsetMs = 0,
                ),
            )
            advanceTimeBy(1_000) // Work1 -> Rest1: PAUSE
            runCurrent()
            assertEquals(listOf(PAUSE), adapter.dispatchedKeyCodes)

            repository.stop() // user stops mid-REST
            runCurrent()

            assertEquals(listOf(PAUSE, PLAY), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `resumes playback when the workout finishes naturally while paused by us`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(false)
            settings.updatePauseDuringWork(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            repository.start(
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 400,
                    workDurationMs = 1_000,
                    restDurationMs = 0,
                    warningOffsetMs = 0,
                ),
            )
            advanceTimeBy(400) // PREP -> WORK: PhaseChanged fires, PAUSE dispatched
            runCurrent()
            assertEquals(listOf(PAUSE), adapter.dispatchedKeyCodes)

            advanceTimeBy(1_000) // WORK -> Finished directly (rounds=1: no REST after the final round)
            runCurrent()

            assertEquals(listOf(PAUSE, PLAY), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `initial phase pause state is applied when prepDurationMs is zero`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(false)
            settings.updatePauseDuringWork(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            repository.start(
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 1_000,
                    restDurationMs = 1_000,
                    warningOffsetMs = 0,
                ),
            )
            // With prepDurationMs = 0, buildPhaseSequence opens the workout directly in WORK and
            // TimerEngine never fires PhaseChanged for this first phase (advanceToNextPhase(isInitial =
            // true)). The controller must still apply the desired pause state for it via the
            // Idle -> Running transition, not only via PhaseChanged.
            runCurrent()

            assertEquals(listOf(PAUSE), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `no PLAY is sent when the workout finishes with nothing paused by us`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()

            repository.start(
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 0,
                    workDurationMs = 1_000,
                    restDurationMs = 0,
                    warningOffsetMs = 0,
                ),
            )
            advanceTimeBy(1_000) // Work -> Finished directly (rounds=1: no REST after the final round)
            runCurrent()

            assertEquals(emptyList<Int>(), adapter.dispatchedKeyCodes)
        }

    private val twoRounds =
        WorkoutConfig(
            rounds = 2,
            prepDurationMs = 0,
            workDurationMs = 5_000,
            restDurationMs = 3_000,
            warningOffsetMs = 0,
        )

    @Test
    fun `pausing the workout pauses the music and resuming resumes it`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository() // rest toggle on by default: WORK itself plays music
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()
            repository.start(twoRounds)
            runCurrent()
            assertEquals(emptyList<Int>(), adapter.dispatchedKeyCodes)

            repository.pause()
            runCurrent()
            assertEquals(listOf(PAUSE), adapter.dispatchedKeyCodes)

            repository.resume()
            runCurrent()
            assertEquals(listOf(PAUSE, PLAY), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `with both pause toggles off, pausing the workout never touches the music`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            settings.updatePauseDuringRest(false)
            settings.updatePauseDuringWork(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()
            repository.start(twoRounds)
            runCurrent()

            repository.pause()
            runCurrent()
            repository.resume()
            runCurrent()

            assertEquals(emptyList<Int>(), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `pausing during a phase that already pauses the music sends no extra key and stays paused on resume`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()
            repository.start(twoRounds)
            runCurrent()
            repository.skip() // WORK -> REST: the rest toggle pauses the music
            runCurrent()
            assertEquals(listOf(PAUSE), adapter.dispatchedKeyCodes)

            repository.pause()
            runCurrent()
            repository.resume()
            runCurrent()

            assertEquals(listOf(PAUSE), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `stopping a paused workout resumes the music exactly once`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()
            repository.start(twoRounds)
            runCurrent()
            repository.pause()
            runCurrent()

            repository.stop()
            runCurrent()

            assertEquals(listOf(PAUSE, PLAY), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `skipping out of a paused rest resumes the music through the un-paused work phase`() =
        runTest {
            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            MediaKeyMusicController(adapter, settings, repository, backgroundScope)
            runCurrent()
            repository.start(twoRounds)
            runCurrent()
            repository.skip() // REST: PAUSE
            runCurrent()
            repository.pause()
            runCurrent()

            repository.skip() // back to WORK, un-paused by the engine
            runCurrent()

            assertEquals(listOf(PAUSE, PLAY), adapter.dispatchedKeyCodes)
        }

    @Test
    fun `a paused workout restored after process death pauses the music`() =
        runTest {
            val store = FakeWorkoutSnapshotStore()
            val first = WorkoutStateRepository(TestClock(this), backgroundScope, store)
            first.start(twoRounds)
            runCurrent()
            first.pause()
            runCurrent()

            val adapter = FakeMediaSessionAdapter()
            val settings = createSettingsRepository()
            val restored = WorkoutStateRepository(TestClock(this), backgroundScope, store)
            MediaKeyMusicController(adapter, settings, restored, backgroundScope)
            runCurrent()
            assertTrue(restored.restore())
            runCurrent()

            assertEquals(listOf(PAUSE), adapter.dispatchedKeyCodes)
        }
}
