package io.github.lespelos.punchtimer.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createStore(
        scope: CoroutineScope,
        file: File,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })

    private fun createRepository(
        scope: CoroutineScope,
        workoutConfigFile: File,
        musicSettingsFile: File,
        appSettingsFile: File,
    ): SettingsRepository =
        SettingsRepository(
            workoutConfigStore = createStore(scope, workoutConfigFile),
            musicSettingsStore = createStore(scope, musicSettingsFile),
            appSettingsStore = createStore(scope, appSettingsFile),
        )

    /**
     * DataStore tracks "active files" in a process-wide registry and throws
     * `IllegalStateException` if a new DataStore is opened on a file whose previous DataStore
     * hasn't fully released it yet. `Job.cancelAndJoin()` waits for the cancelled scope's Job to
     * reach a terminal state, but DataStore's own internal release of that registry entry can
     * complete asynchronously slightly after that join returns — a narrow, genuine race in the
     * library's teardown, independent of anything under test here. A short bounded retry absorbs
     * that race without weakening what the test actually verifies (that the value round-trips
     * across a fresh DataStore instance on the same file).
     */
    private suspend fun reopenRepositoryAfterRelease(
        scope: CoroutineScope,
        workoutConfigFile: File,
        musicSettingsFile: File,
        appSettingsFile: File,
    ): SettingsRepository {
        var attempt = 0
        while (true) {
            try {
                return createRepository(scope, workoutConfigFile, musicSettingsFile, appSettingsFile)
            } catch (e: IllegalStateException) {
                attempt++
                if (attempt >= 20) throw e
                delay(25)
            }
        }
    }

    @Test
    fun `workoutConfig defaults match WorkoutService's current hardcoded values`() =
        runBlocking {
            val job = Job()
            val repository =
                createRepository(
                    CoroutineScope(Dispatchers.IO + job),
                    File(tempFolder.root, "workout_config.preferences_pb"),
                    File(tempFolder.root, "music_settings.preferences_pb"),
                    File(tempFolder.root, "app_settings.preferences_pb"),
                )

            val config = repository.workoutConfig.first()

            assertEquals(
                WorkoutConfig(rounds = 1, prepDurationMs = 10_000, workDurationMs = 180_000, restDurationMs = 60_000),
                config,
            )
            job.cancelAndJoin()
        }

    @Test
    fun `musicSettings defaults match MusicSettings' own defaults`() =
        runBlocking {
            val job = Job()
            val repository =
                createRepository(
                    CoroutineScope(Dispatchers.IO + job),
                    File(tempFolder.root, "workout_config.preferences_pb"),
                    File(tempFolder.root, "music_settings.preferences_pb"),
                    File(tempFolder.root, "app_settings.preferences_pb"),
                )

            assertEquals(MusicSettings(), repository.musicSettings.first())
            job.cancelAndJoin()
        }

    @Test
    fun `appSettings defaults match AppSettings' own defaults`() =
        runBlocking {
            val job = Job()
            val repository =
                createRepository(
                    CoroutineScope(Dispatchers.IO + job),
                    File(tempFolder.root, "workout_config.preferences_pb"),
                    File(tempFolder.root, "music_settings.preferences_pb"),
                    File(tempFolder.root, "app_settings.preferences_pb"),
                )

            assertEquals(AppSettings(), repository.appSettings.first())
            job.cancelAndJoin()
        }

    @Test
    fun `updateRounds persists across a fresh DataStore instance on the same file`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val appFile = File(tempFolder.root, "app_settings.preferences_pb")
            val job1 = Job()
            createRepository(CoroutineScope(Dispatchers.IO + job1), workoutFile, musicFile, appFile).updateRounds(8)
            job1.cancelAndJoin()

            val job2 = Job()
            val reopened =
                reopenRepositoryAfterRelease(CoroutineScope(Dispatchers.IO + job2), workoutFile, musicFile, appFile)
            assertEquals(8, reopened.workoutConfig.first().rounds)
            job2.cancelAndJoin()
        }

    @Test
    fun `updateWarningOffset persists across a fresh DataStore instance on the same file`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val appFile = File(tempFolder.root, "app_settings.preferences_pb")
            val job1 = Job()
            createRepository(CoroutineScope(Dispatchers.IO + job1), workoutFile, musicFile, appFile)
                .updateWarningOffset(15_000)
            job1.cancelAndJoin()

            val job2 = Job()
            val reopened =
                reopenRepositoryAfterRelease(CoroutineScope(Dispatchers.IO + job2), workoutFile, musicFile, appFile)
            assertEquals(15_000L, reopened.workoutConfig.first().warningOffsetMs)
            job2.cancelAndJoin()
        }

    @Test
    fun `updateDuckingEnabled persists across a fresh DataStore instance on the same file`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val appFile = File(tempFolder.root, "app_settings.preferences_pb")
            val job1 = Job()
            createRepository(CoroutineScope(Dispatchers.IO + job1), workoutFile, musicFile, appFile)
                .updateDuckingEnabled(false)
            job1.cancelAndJoin()

            val job2 = Job()
            val reopened =
                reopenRepositoryAfterRelease(CoroutineScope(Dispatchers.IO + job2), workoutFile, musicFile, appFile)
            assertEquals(false, reopened.musicSettings.first().duckingEnabled)
            job2.cancelAndJoin()
        }

    @Test
    fun `both pause toggles can be enabled independently and simultaneously`() =
        runBlocking {
            val job = Job()
            val repository =
                createRepository(
                    CoroutineScope(Dispatchers.IO + job),
                    File(tempFolder.root, "workout_config.preferences_pb"),
                    File(tempFolder.root, "music_settings.preferences_pb"),
                    File(tempFolder.root, "app_settings.preferences_pb"),
                )

            repository.updatePauseDuringRest(true)
            repository.updatePauseDuringWork(true)

            val settings = repository.musicSettings.first()
            assertEquals(true, settings.pauseDuringRest)
            assertEquals(true, settings.pauseDuringWork)
            job.cancelAndJoin()
        }

    @Test
    fun `updateTheme persists across a fresh DataStore instance on the same file`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val appFile = File(tempFolder.root, "app_settings.preferences_pb")
            val job1 = Job()
            createRepository(CoroutineScope(Dispatchers.IO + job1), workoutFile, musicFile, appFile)
                .updateTheme(AppTheme.DARK)
            job1.cancelAndJoin()

            val job2 = Job()
            val reopened =
                reopenRepositoryAfterRelease(CoroutineScope(Dispatchers.IO + job2), workoutFile, musicFile, appFile)
            assertEquals(AppTheme.DARK, reopened.appSettings.first().theme)
            job2.cancelAndJoin()
        }

    @Test
    fun `an unrecognized persisted theme value falls back to SYSTEM instead of throwing`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val appFile = File(tempFolder.root, "app_settings.preferences_pb")
            val job = Job()
            val scope = CoroutineScope(Dispatchers.IO + job)
            val appStore = createStore(scope, appFile)
            appStore.edit { it[stringPreferencesKey("theme")] = "SEPIA" }

            val repository =
                SettingsRepository(
                    workoutConfigStore = createStore(scope, workoutFile),
                    musicSettingsStore = createStore(scope, musicFile),
                    appSettingsStore = appStore,
                )

            assertEquals(AppTheme.SYSTEM, repository.appSettings.first().theme)
            job.cancelAndJoin()
        }

    @Test
    fun `updateHapticsEnabled and updateKeepScreenOnEnabled persist independently`() =
        runBlocking {
            val job = Job()
            val repository =
                createRepository(
                    CoroutineScope(Dispatchers.IO + job),
                    File(tempFolder.root, "workout_config.preferences_pb"),
                    File(tempFolder.root, "music_settings.preferences_pb"),
                    File(tempFolder.root, "app_settings.preferences_pb"),
                )

            repository.updateHapticsEnabled(false)
            repository.updateKeepScreenOnEnabled(false)

            val settings = repository.appSettings.first()
            assertEquals(false, settings.hapticsEnabled)
            assertEquals(false, settings.keepScreenOnEnabled)
            job.cancelAndJoin()
        }

    @Test
    fun `every field round-trips together across a fresh set of DataStore instances`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val appFile = File(tempFolder.root, "app_settings.preferences_pb")
            val job1 = Job()
            val repository1 = createRepository(CoroutineScope(Dispatchers.IO + job1), workoutFile, musicFile, appFile)

            repository1.updateRounds(6)
            repository1.updatePrepDuration(5_000)
            repository1.updateWorkDuration(120_000)
            repository1.updateRestDuration(30_000)
            repository1.updateWarningOffset(15_000)
            repository1.updatePauseDuringRest(false)
            repository1.updatePauseDuringWork(true)
            repository1.updateDuckingEnabled(false)
            repository1.updateCueSoundsEnabled(false)
            repository1.updateTheme(AppTheme.LIGHT)
            repository1.updateHapticsEnabled(false)
            repository1.updateKeepScreenOnEnabled(false)
            repository1.updatePauseOnCallEnabled(false)
            repository1.updateTtsEnabled(true)
            job1.cancelAndJoin()

            val job2 = Job()
            val repository2 =
                reopenRepositoryAfterRelease(CoroutineScope(Dispatchers.IO + job2), workoutFile, musicFile, appFile)

            assertEquals(
                WorkoutConfig(
                    rounds = 6,
                    prepDurationMs = 5_000,
                    workDurationMs = 120_000,
                    restDurationMs = 30_000,
                    warningOffsetMs = 15_000,
                ),
                repository2.workoutConfig.first(),
            )
            assertEquals(
                MusicSettings(
                    pauseDuringRest = false,
                    pauseDuringWork = true,
                    duckingEnabled = false,
                    cueSoundsEnabled = false,
                ),
                repository2.musicSettings.first(),
            )
            assertEquals(
                AppSettings(
                    theme = AppTheme.LIGHT,
                    hapticsEnabled = false,
                    keepScreenOnEnabled = false,
                    pauseOnCallEnabled = false,
                    ttsEnabled = true,
                ),
                repository2.appSettings.first(),
            )
            job2.cancelAndJoin()
        }

    @Test
    fun `ttsEnabled defaults to false and persists across a fresh DataStore instance`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val appFile = File(tempFolder.root, "app_settings.preferences_pb")
            val job1 = Job()
            val repository1 = createRepository(CoroutineScope(Dispatchers.IO + job1), workoutFile, musicFile, appFile)
            assertEquals(false, repository1.appSettings.first().ttsEnabled)
            repository1.updateTtsEnabled(true)
            job1.cancelAndJoin()

            val job2 = Job()
            val reopened =
                reopenRepositoryAfterRelease(CoroutineScope(Dispatchers.IO + job2), workoutFile, musicFile, appFile)
            assertEquals(true, reopened.appSettings.first().ttsEnabled)
            job2.cancelAndJoin()
        }

    @Test
    fun `hasSeenOnboarding defaults to false`() =
        runBlocking {
            val job = Job()
            val repository =
                createRepository(
                    CoroutineScope(Dispatchers.IO + job),
                    File(tempFolder.root, "workout_config.preferences_pb"),
                    File(tempFolder.root, "music_settings.preferences_pb"),
                    File(tempFolder.root, "app_settings.preferences_pb"),
                )

            assertEquals(false, repository.hasSeenOnboarding.first())
            job.cancelAndJoin()
        }

    @Test
    fun `markOnboardingSeen persists across a fresh DataStore instance on the same file`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val appFile = File(tempFolder.root, "app_settings.preferences_pb")
            val job1 = Job()
            createRepository(CoroutineScope(Dispatchers.IO + job1), workoutFile, musicFile, appFile)
                .markOnboardingSeen()
            job1.cancelAndJoin()

            val job2 = Job()
            val reopened =
                reopenRepositoryAfterRelease(CoroutineScope(Dispatchers.IO + job2), workoutFile, musicFile, appFile)
            assertEquals(true, reopened.hasSeenOnboarding.first())
            job2.cancelAndJoin()
        }

    @Test
    fun `hasRequestedNotificationPermission defaults to false`() =
        runBlocking {
            val job = Job()
            val repository =
                createRepository(
                    CoroutineScope(Dispatchers.IO + job),
                    File(tempFolder.root, "workout_config.preferences_pb"),
                    File(tempFolder.root, "music_settings.preferences_pb"),
                    File(tempFolder.root, "app_settings.preferences_pb"),
                )

            assertEquals(false, repository.hasRequestedNotificationPermission.first())
            job.cancelAndJoin()
        }

    @Test
    fun `markNotificationPermissionRequested persists across a fresh DataStore instance on the same file`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val appFile = File(tempFolder.root, "app_settings.preferences_pb")
            val job1 = Job()
            createRepository(CoroutineScope(Dispatchers.IO + job1), workoutFile, musicFile, appFile)
                .markNotificationPermissionRequested()
            job1.cancelAndJoin()

            val job2 = Job()
            val reopened =
                reopenRepositoryAfterRelease(CoroutineScope(Dispatchers.IO + job2), workoutFile, musicFile, appFile)
            assertEquals(true, reopened.hasRequestedNotificationPermission.first())
            job2.cancelAndJoin()
        }

    @Test
    fun `pauseOnCallEnabled defaults to true`() =
        runBlocking {
            val job = Job()
            val repository =
                createRepository(
                    CoroutineScope(Dispatchers.IO + job),
                    File(tempFolder.root, "workout_config.preferences_pb"),
                    File(tempFolder.root, "music_settings.preferences_pb"),
                    File(tempFolder.root, "app_settings.preferences_pb"),
                )

            assertEquals(true, repository.appSettings.first().pauseOnCallEnabled)
            job.cancelAndJoin()
        }

    @Test
    fun `updatePauseOnCallEnabled persists across a fresh DataStore instance on the same file`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val appFile = File(tempFolder.root, "app_settings.preferences_pb")
            val job1 = Job()
            createRepository(CoroutineScope(Dispatchers.IO + job1), workoutFile, musicFile, appFile)
                .updatePauseOnCallEnabled(false)
            job1.cancelAndJoin()

            val job2 = Job()
            val reopened =
                reopenRepositoryAfterRelease(CoroutineScope(Dispatchers.IO + job2), workoutFile, musicFile, appFile)
            assertEquals(false, reopened.appSettings.first().pauseOnCallEnabled)
            job2.cancelAndJoin()
        }
}
