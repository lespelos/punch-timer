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

    // FakeSoundPoolAdapter hands out sound ids 1, 2, ... in `load()` order, and the player loads
    // `Cue.entries` in declaration order, so a cue's sound id is its ordinal + 1.
    private fun soundId(cue: Cue) = cue.ordinal + 1

    private fun ids(vararg cues: Cue) = cues.map(::soundId)

    private fun FakeSoundPoolAdapter.playedWithoutTicks() = playedSoundIds.filter { it != soundId(Cue.COUNTDOWN_TICK) }

    private fun config(
        rounds: Int = 2,
        prepMs: Long = 0,
        workMs: Long = 10_000,
        restMs: Long = 10_000,
        warningOffsetMs: Long = 0,
    ) = WorkoutConfig(
        rounds = rounds,
        prepDurationMs = prepMs,
        workDurationMs = workMs,
        restDurationMs = restMs,
        warningOffsetMs = warningOffsetMs,
    )

    private fun TestScope.readyPlayer(
        adapter: FakeSoundPoolAdapter,
        settings: SettingsRepository = createSettingsRepository(),
    ): WorkoutStateRepository {
        val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
        CueSoundPlayer(adapter, settings, repository, backgroundScope)
        runCurrent()
        adapter.completeAllLoads()
        runCurrent()
        return repository
    }

    @Test
    fun `construction preloads every cue in declaration order`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)

            CueSoundPlayer(adapter, settings, repository, backgroundScope)

            assertEquals(Cue.entries.map { it.rawResId }, adapter.loadedResIds)
            assertEquals(6, adapter.loadedResIds.size)
        }

    @Test
    fun `event delivered before load completes still plays once loading finishes`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            CueSoundPlayer(adapter, settings, repository, backgroundScope)
            runCurrent() // loads are issued but NOT completed yet: this is the race window

            repository.start(config(rounds = 1, workMs = 5_000, restMs = 0, warningOffsetMs = 4_000))
            advanceTimeBy(1_000) // remaining 4000ms, crosses the warning offset -> WarningReached
            runCurrent()

            assertTrue("play must not happen before load completes", adapter.playedSoundIds.isEmpty())

            adapter.completeAllLoads()
            runCurrent()

            assertEquals(ids(Cue.WORK_WARNING), adapter.playedSoundIds)
        }

    @Test
    fun `work to rest plays ROUND_END and rest to work plays ROUND_START`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val repository = readyPlayer(adapter)

            repository.start(config(workMs = 5_000, restMs = 5_000))
            advanceTimeBy(5_000) // Work1 -> Rest1
            runCurrent()
            advanceTimeBy(5_000) // Rest1 -> Work2
            runCurrent()

            assertEquals(ids(Cue.ROUND_END, Cue.ROUND_START), adapter.playedWithoutTicks())
        }

    @Test
    fun `prep to work plays ROUND_START`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val repository = readyPlayer(adapter)

            repository.start(config(prepMs = 5_000))
            advanceTimeBy(5_000) // Prep -> Work1
            runCurrent()

            assertEquals(ids(Cue.ROUND_START), adapter.playedWithoutTicks())
        }

    @Test
    fun `finishing the workout plays WORKOUT_COMPLETE`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val repository = readyPlayer(adapter)

            repository.start(config(rounds = 1, workMs = 5_000, restMs = 0))
            advanceTimeBy(5_000) // Work1 -> Finished (no rest after the final round)
            runCurrent()

            assertEquals(ids(Cue.WORKOUT_COMPLETE), adapter.playedWithoutTicks())
        }

    @Test
    fun `warning in work plays WORK_WARNING and warning in rest plays REST_WARNING`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val repository = readyPlayer(adapter)

            repository.start(config(workMs = 10_000, restMs = 10_000, warningOffsetMs = 5_000))
            advanceTimeBy(5_000) // Work1 remaining 5000: warning
            runCurrent()
            advanceTimeBy(5_000) // Work1 -> Rest1
            runCurrent()
            advanceTimeBy(5_000) // Rest1 remaining 5000: warning
            runCurrent()

            assertEquals(
                ids(Cue.WORK_WARNING, Cue.ROUND_END, Cue.REST_WARNING),
                adapter.playedWithoutTicks(),
            )
        }

    @Test
    fun `last three seconds of a phase each play one COUNTDOWN_TICK`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val repository = readyPlayer(adapter)

            repository.start(config(rounds = 1, workMs = 10_000, restMs = 0))
            advanceTimeBy(6_500) // remaining 3500: not yet
            runCurrent()
            assertTrue(adapter.playedSoundIds.isEmpty())

            advanceTimeBy(500) // remaining 3000
            runCurrent()
            advanceTimeBy(1_000) // remaining 2000
            runCurrent()
            advanceTimeBy(1_000) // remaining 1000
            runCurrent()
            assertEquals(ids(Cue.COUNTDOWN_TICK, Cue.COUNTDOWN_TICK, Cue.COUNTDOWN_TICK), adapter.playedSoundIds)

            advanceTimeBy(1_000) // Work1 -> Finished: no fourth tick, only the complete cue
            runCurrent()
            assertEquals(
                ids(Cue.COUNTDOWN_TICK, Cue.COUNTDOWN_TICK, Cue.COUNTDOWN_TICK, Cue.WORKOUT_COMPLETE),
                adapter.playedSoundIds,
            )
        }

    @Test
    fun `no tick while the workout is paused and none repeated after resume`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val repository = readyPlayer(adapter)

            repository.start(config(rounds = 1, workMs = 10_000, restMs = 0))
            advanceTimeBy(7_000) // remaining 3000: first tick
            runCurrent()
            repository.pause()
            runCurrent()
            advanceTimeBy(5_000)
            runCurrent()
            repository.resume()
            runCurrent()

            assertEquals(ids(Cue.COUNTDOWN_TICK), adapter.playedSoundIds)
        }

    @Test
    fun `a failed load leaves the other cues playable and does not wedge readiness`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val settings = createSettingsRepository()
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            CueSoundPlayer(adapter, settings, repository, backgroundScope)
            runCurrent()

            adapter.completeLoad(Cue.ROUND_END.ordinal, status = 1) // ROUND_END fails
            Cue.entries.filter { it != Cue.ROUND_END }.forEach { adapter.completeLoad(it.ordinal, status = 0) }
            runCurrent()

            repository.start(config(workMs = 5_000, restMs = 5_000, warningOffsetMs = 4_000))
            advanceTimeBy(1_000) // Work1 remaining 4000: warning
            runCurrent()
            assertEquals(ids(Cue.WORK_WARNING), adapter.playedSoundIds)

            advanceTimeBy(4_000) // Work1 -> Rest1: ROUND_END failed to load, silently no-ops (ticks aside)
            runCurrent()
            assertEquals(ids(Cue.WORK_WARNING), adapter.playedWithoutTicks())
        }

    @Test
    fun `no cue plays when cueSoundsEnabled is false`() =
        runTest {
            val adapter = FakeSoundPoolAdapter()
            val settings = createSettingsRepository()
            settings.updateCueSoundsEnabled(false)
            val repository = readyPlayer(adapter, settings)

            repository.start(config(rounds = 1, workMs = 5_000, restMs = 0, warningOffsetMs = 4_000))
            advanceTimeBy(5_000) // warning, ticks and Finished would all play if enabled
            runCurrent()

            assertTrue(adapter.playedSoundIds.isEmpty())
        }
}
