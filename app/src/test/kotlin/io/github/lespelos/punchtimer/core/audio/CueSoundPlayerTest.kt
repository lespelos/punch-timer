package io.github.lespelos.punchtimer.core.audio

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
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

@OptIn(ExperimentalCoroutinesApi::class)
class CueSoundPlayerTest {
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
    fun `construction preloads both cues`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)

            CueSoundPlayer(adapter, settings, repository, backgroundScope)

            assertEquals(listOf(Cue.GONG.rawResId, Cue.BIP.rawResId), adapter.loadedResIds)
        }

    @Test
    fun `event delivered before load completes still plays once loading finishes`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            CueSoundPlayer(adapter, settings, repository, backgroundScope)
            runCurrent() // loads are issued but NOT completed yet — this is the race window

            repository.start(
                WorkoutConfig(
                    rounds = 1,
                    prepDurationMs = 0,
                    workDurationMs = 5_000,
                    restDurationMs = 0,
                    warningOffsetMs = 1_000,
                ),
            )
            advanceTimeBy(4_000) // remaining 1000ms, crosses the warning offset -> WarningReached
            runCurrent()

            assertTrue("play must not happen before load completes", adapter.playedSoundIds.isEmpty())

            adapter.completeAllLoads()
            runCurrent()

            assertEquals(listOf(2), adapter.playedSoundIds) // BIP is issued second (GONG=1, BIP=2)
        }

    @Test
    fun `WarningReached maps to BIP and PhaseChanged maps to GONG, Finished plays nothing`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            CueSoundPlayer(adapter, settings, repository, backgroundScope)
            runCurrent()
            adapter.completeAllLoads()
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
            advanceTimeBy(1_000) // Work1 -> Rest1 (PhaseChanged -> GONG)
            runCurrent()
            advanceTimeBy(1_000) // Rest1 -> Work2 (PhaseChanged -> GONG)
            runCurrent()
            advanceTimeBy(1_000) // Work2 -> Finished (no cue)
            runCurrent()

            assertEquals(listOf(1, 1), adapter.playedSoundIds) // GONG's id (1), played twice; Finished added nothing
        }

    @Test
    fun `a failed load leaves the other cue playable and does not wedge readiness`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            CueSoundPlayer(adapter, settings, repository, backgroundScope)
            runCurrent()

            adapter.completeLoad(0, status = 1) // GONG (loaded first) fails
            adapter.completeLoad(1, status = 0) // BIP loads fine
            runCurrent()

            repository.start(
                WorkoutConfig(
                    rounds = 2,
                    prepDurationMs = 0,
                    workDurationMs = 2_000,
                    restDurationMs = 1_000,
                    warningOffsetMs = 500,
                ),
            )
            // TimerEngine polls every 200ms (DEFAULT_TICK_INTERVAL_MS), it does not check continuously.
            // remaining <= 500 is first observed at the tick landing on elapsed=1_600 (remaining=400),
            // since ticks land on multiples of 200 and elapsed=1_500 itself is never itself sampled.
            advanceTimeBy(1_600) // crosses the warning offset at the next 200ms tick -> WarningReached -> BIP
            runCurrent()
            assertEquals(listOf(2), adapter.playedSoundIds) // BIP still plays fine

            // cumulative elapsed=2_000: Work1 -> Rest1, PhaseChanged -> GONG (failed load, silently no-ops)
            advanceTimeBy(400)
            runCurrent()
            assertEquals(listOf(2), adapter.playedSoundIds) // no new entry: GONG unavailable, readiness wasn't wedged
        }

    @Test
    fun `no cue plays when cueSoundsEnabled is false`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val settings = createSettingsRepository()
            settings.updateCueSoundsEnabled(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            CueSoundPlayer(adapter, settings, repository, backgroundScope)
            runCurrent()
            adapter.completeAllLoads()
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
            advanceTimeBy(1_000) // would be PhaseChanged -> GONG if enabled
            runCurrent()

            assertTrue(adapter.playedSoundIds.isEmpty())
        }
}
