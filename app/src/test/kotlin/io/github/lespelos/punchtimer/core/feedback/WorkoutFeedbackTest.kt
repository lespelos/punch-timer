package io.github.lespelos.punchtimer.core.feedback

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

// prep 1s -> work 4s -> rest 2s -> work 4s. warningOffsetMs = 0 never fires (see TimerEngine), so
// phase-change feedback can be asserted without warning ticks mixed in.
private val CONFIG =
    WorkoutConfig(
        rounds = 2,
        prepDurationMs = 1_000,
        workDurationMs = 4_000,
        restDurationMs = 2_000,
        warningOffsetMs = 0,
    )

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutFeedbackTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val haptics = FakeHapticsAdapter()
    private val speech = FakeSpeechAdapter()

    private fun TestScope.createSettingsRepository(): SettingsRepository {
        fun store(name: String) =
            PreferenceDataStoreFactory.create(scope = backgroundScope, produceFile = { tempFolder.newFile(name) })
        return SettingsRepository(
            store("workout_config.preferences_pb"),
            store("music_settings.preferences_pb"),
            store("app_settings.preferences_pb"),
        )
    }

    /** Runs the whole [CONFIG] workout to completion: prep, work 1, rest, work 2. */
    private suspend fun TestScope.runFullWorkout(
        repository: WorkoutStateRepository,
        config: WorkoutConfig = CONFIG,
    ) {
        repository.start(config)
        advanceTimeBy(config.prepDurationMs + config.rounds * config.workDurationMs + config.restDurationMs + 1_000)
        runCurrent()
    }

    @Test
    fun `defaults vibrate on every phase change but do not speak`() =
        runTest {
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            WorkoutFeedback(haptics, speech, createSettingsRepository(), repository, backgroundScope)
            runCurrent()

            runFullWorkout(repository)

            // prep -> work 1, work 1 -> rest, rest -> work 2; the initial prep itself has none.
            assertEquals(List(3) { HapticEffect.PHASE_CHANGE }, haptics.effects)
            assertTrue(speech.announcements.isEmpty())
        }

    @Test
    fun `warning offset reached vibrates with the short warning effect`() =
        runTest {
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            WorkoutFeedback(haptics, speech, createSettingsRepository(), repository, backgroundScope)
            runCurrent()

            runFullWorkout(
                repository,
                CONFIG.copy(rounds = 1, prepDurationMs = 0, workDurationMs = 5_000, warningOffsetMs = 1_000),
            )

            assertTrue(HapticEffect.WARNING in haptics.effects)
        }

    @Test
    fun `first work phase with prep disabled still gets feedback`() =
        runTest {
            val settings = createSettingsRepository()
            settings.updateTtsEnabled(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            WorkoutFeedback(haptics, speech, settings, repository, backgroundScope)
            runCurrent()

            repository.start(CONFIG.copy(prepDurationMs = 0))
            runCurrent()

            assertEquals(listOf(HapticEffect.PHASE_CHANGE), haptics.effects)
            assertEquals(listOf<Announcement>(Announcement.Round(1)), speech.announcements)
        }

    @Test
    fun `haptics disabled means no vibration at all`() =
        runTest {
            val settings = createSettingsRepository()
            settings.updateHapticsEnabled(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            WorkoutFeedback(haptics, speech, settings, repository, backgroundScope)
            runCurrent()

            runFullWorkout(repository)

            assertTrue(haptics.effects.isEmpty())
        }

    @Test
    fun `tts enabled announces each work round and rest, never the initial prep`() =
        runTest {
            val settings = createSettingsRepository()
            settings.updateTtsEnabled(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            WorkoutFeedback(haptics, speech, settings, repository, backgroundScope)
            runCurrent()

            runFullWorkout(repository)

            assertEquals(
                listOf(Announcement.Round(1), Announcement.Rest, Announcement.Round(2)),
                speech.announcements,
            )
        }

    @Test
    fun `tts and haptics are independent toggles`() =
        runTest {
            val settings = createSettingsRepository()
            settings.updateTtsEnabled(true)
            settings.updateHapticsEnabled(false)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            WorkoutFeedback(haptics, speech, settings, repository, backgroundScope)
            runCurrent()

            runFullWorkout(repository)

            assertTrue(haptics.effects.isEmpty())
            assertEquals(3, speech.announcements.size)
        }

    @Test
    fun `skipping a phase gives the same feedback as a natural phase change`() =
        runTest {
            val settings = createSettingsRepository()
            settings.updateTtsEnabled(true)
            val repository = WorkoutStateRepository(TestClock(this), backgroundScope)
            WorkoutFeedback(haptics, speech, settings, repository, backgroundScope)
            runCurrent()

            repository.start(CONFIG)
            runCurrent()
            repository.skip() // prep -> work 1
            runCurrent()

            assertEquals(listOf(HapticEffect.PHASE_CHANGE), haptics.effects)
            assertEquals(listOf<Announcement>(Announcement.Round(1)), speech.announcements)
        }
}
