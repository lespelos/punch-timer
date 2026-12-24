package io.github.lespelos.punchtimer.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.di.AppSettingsStore
import io.github.lespelos.punchtimer.di.MusicSettingsStore
import io.github.lespelos.punchtimer.di.WorkoutConfigStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private const val DEFAULT_ROUNDS = 1
private const val DEFAULT_PREP_DURATION_MS = 10_000L
private const val DEFAULT_WORK_DURATION_MS = 180_000L
private const val DEFAULT_REST_DURATION_MS = 60_000L

private val roundsKey = intPreferencesKey("rounds")
private val prepDurationKey = longPreferencesKey("prep_duration_ms")
private val workDurationKey = longPreferencesKey("work_duration_ms")
private val restDurationKey = longPreferencesKey("rest_duration_ms")
private val warningOffsetKey = longPreferencesKey("warning_offset_ms")

private val pauseDuringRestKey = booleanPreferencesKey("pause_during_rest")
private val pauseDuringWorkKey = booleanPreferencesKey("pause_during_work")
private val duckingEnabledKey = booleanPreferencesKey("ducking_enabled")
private val cueSoundsEnabledKey = booleanPreferencesKey("cue_sounds_enabled")

private val themeKey = stringPreferencesKey("theme")
private val hapticsEnabledKey = booleanPreferencesKey("haptics_enabled")
private val keepScreenOnEnabledKey = booleanPreferencesKey("keep_screen_on_enabled")
private val pauseOnCallEnabledKey = booleanPreferencesKey("pause_on_call_enabled")
private val ttsEnabledKey = booleanPreferencesKey("tts_enabled")

private val hasSeenOnboardingKey = booleanPreferencesKey("has_seen_onboarding")
private val hasRequestedNotificationPermissionKey = booleanPreferencesKey("has_requested_notification_permission")

private val defaultMusicSettings = MusicSettings()
private val defaultAppSettings = AppSettings()

@Singleton
@Suppress("TooManyFunctions") // one small update fn per persisted field, following the established pattern
class SettingsRepository
    @Inject
    constructor(
        @WorkoutConfigStore private val workoutConfigStore: DataStore<Preferences>,
        @MusicSettingsStore private val musicSettingsStore: DataStore<Preferences>,
        @AppSettingsStore private val appSettingsStore: DataStore<Preferences>,
    ) {
        val workoutConfig: Flow<WorkoutConfig> =
            workoutConfigStore.data.map { prefs ->
                WorkoutConfig(
                    rounds = prefs[roundsKey] ?: DEFAULT_ROUNDS,
                    prepDurationMs = prefs[prepDurationKey] ?: DEFAULT_PREP_DURATION_MS,
                    workDurationMs = prefs[workDurationKey] ?: DEFAULT_WORK_DURATION_MS,
                    restDurationMs = prefs[restDurationKey] ?: DEFAULT_REST_DURATION_MS,
                    warningOffsetMs = prefs[warningOffsetKey] ?: WorkoutConfig.DEFAULT_WARNING_OFFSET_MS,
                )
            }

        val musicSettings: Flow<MusicSettings> =
            musicSettingsStore.data.map { prefs ->
                MusicSettings(
                    pauseDuringRest = prefs[pauseDuringRestKey] ?: defaultMusicSettings.pauseDuringRest,
                    pauseDuringWork = prefs[pauseDuringWorkKey] ?: defaultMusicSettings.pauseDuringWork,
                    duckingEnabled = prefs[duckingEnabledKey] ?: defaultMusicSettings.duckingEnabled,
                    cueSoundsEnabled = prefs[cueSoundsEnabledKey] ?: defaultMusicSettings.cueSoundsEnabled,
                )
            }

        val appSettings: Flow<AppSettings> =
            appSettingsStore.data.map { prefs ->
                AppSettings(
                    theme =
                        prefs[themeKey]?.let { raw -> AppTheme.entries.find { it.name == raw } }
                            ?: defaultAppSettings.theme,
                    hapticsEnabled = prefs[hapticsEnabledKey] ?: defaultAppSettings.hapticsEnabled,
                    keepScreenOnEnabled = prefs[keepScreenOnEnabledKey] ?: defaultAppSettings.keepScreenOnEnabled,
                    pauseOnCallEnabled = prefs[pauseOnCallEnabledKey] ?: defaultAppSettings.pauseOnCallEnabled,
                    ttsEnabled = prefs[ttsEnabledKey] ?: defaultAppSettings.ttsEnabled,
                )
            }

        val hasSeenOnboarding: Flow<Boolean> =
            appSettingsStore.data.map { prefs -> prefs[hasSeenOnboardingKey] ?: false }

        val hasRequestedNotificationPermission: Flow<Boolean> =
            appSettingsStore.data.map { prefs -> prefs[hasRequestedNotificationPermissionKey] ?: false }

        private suspend fun <T> updatePreference(
            store: DataStore<Preferences>,
            key: Preferences.Key<T>,
            value: T,
        ) {
            store.edit { it[key] = value }
        }

        suspend fun updateRounds(rounds: Int) = updatePreference(workoutConfigStore, roundsKey, rounds)

        suspend fun updatePrepDuration(durationMs: Long) =
            updatePreference(workoutConfigStore, prepDurationKey, durationMs)

        suspend fun updateWorkDuration(durationMs: Long) =
            updatePreference(workoutConfigStore, workDurationKey, durationMs)

        suspend fun updateRestDuration(durationMs: Long) =
            updatePreference(workoutConfigStore, restDurationKey, durationMs)

        /** Writes the four workout fields in one DataStore transaction (used when applying a preset). */
        suspend fun updateWorkoutSetup(
            rounds: Int,
            prepDurationMs: Long,
            workDurationMs: Long,
            restDurationMs: Long,
        ) {
            workoutConfigStore.edit {
                it[roundsKey] = rounds
                it[prepDurationKey] = prepDurationMs
                it[workDurationKey] = workDurationMs
                it[restDurationKey] = restDurationMs
            }
        }

        /** Writes both pause booleans in one DataStore transaction (used by Home's music selector). */
        suspend fun updateMusicPauseMode(
            pauseDuringRest: Boolean,
            pauseDuringWork: Boolean,
        ) {
            musicSettingsStore.edit {
                it[pauseDuringRestKey] = pauseDuringRest
                it[pauseDuringWorkKey] = pauseDuringWork
            }
        }

        suspend fun updateWarningOffset(offsetMs: Long) =
            updatePreference(workoutConfigStore, warningOffsetKey, offsetMs)

        suspend fun updatePauseDuringRest(enabled: Boolean) =
            updatePreference(musicSettingsStore, pauseDuringRestKey, enabled)

        suspend fun updatePauseDuringWork(enabled: Boolean) =
            updatePreference(musicSettingsStore, pauseDuringWorkKey, enabled)

        suspend fun updateDuckingEnabled(enabled: Boolean) =
            updatePreference(musicSettingsStore, duckingEnabledKey, enabled)

        suspend fun updateCueSoundsEnabled(enabled: Boolean) =
            updatePreference(musicSettingsStore, cueSoundsEnabledKey, enabled)

        suspend fun updateTheme(theme: AppTheme) = updatePreference(appSettingsStore, themeKey, theme.name)

        suspend fun updateHapticsEnabled(enabled: Boolean) =
            updatePreference(appSettingsStore, hapticsEnabledKey, enabled)

        suspend fun updateKeepScreenOnEnabled(enabled: Boolean) =
            updatePreference(appSettingsStore, keepScreenOnEnabledKey, enabled)

        suspend fun updatePauseOnCallEnabled(enabled: Boolean) =
            updatePreference(appSettingsStore, pauseOnCallEnabledKey, enabled)

        suspend fun updateTtsEnabled(enabled: Boolean) = updatePreference(appSettingsStore, ttsEnabledKey, enabled)

        suspend fun markOnboardingSeen() = updatePreference(appSettingsStore, hasSeenOnboardingKey, true)

        suspend fun markNotificationPermissionRequested() =
            updatePreference(appSettingsStore, hasRequestedNotificationPermissionKey, true)
    }
