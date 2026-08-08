# App-wide settings — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Persist app-wide preferences (theme, language, haptics, keep-screen-on) so #57 (in-workout experience) and #55 (onboarding) have settings to read, closing out Phase 4 sub-issue #54.

**Architecture:** A fourth DataStore file (`app_settings.preferences_pb`) backs a new `AppSettings` type on `SettingsRepository`, following #40's one-update-function-per-field pattern. Theme applies live via Compose recomposition. Language is handled entirely outside that DataStore, through `AppCompatDelegate`'s own per-app-language persistence (`androidx.appcompat`, a new dependency), applied via an unconditional `activity.recreate()`. A new `SettingsHubScreen` sits between Home and the two settings screens (existing Music & sound, new App settings).

**Tech Stack:** Kotlin, Jetpack Compose (Material3), Hilt, DataStore, `androidx.appcompat` (per-app language API), JUnit4 + kotlinx-coroutines-test (JVM unit tests, no Robolectric/instrumented tests).

**Spec:** `docs/superpowers/specs/2026-08-06-app-wide-settings-design.md`

## Global Constraints

- English everywhere: code, comments, commit messages.
- Conventional Commits format for every commit (`feat:`, `fix:`, `test:`, `docs:`, `chore:`).
- TDD for logic code (`SettingsRepository`, `AppSettingsViewModel`): write the failing test before the implementation. UI-only Compose code (screens, `Theme.kt`, `MainActivity` wiring) and Android-framework glue with no fake seam (the language mechanism) have no automated test — this project has no Robolectric/instrumented test infra (standing deferral since #42/#43/#44).
- Every task that touches Kotlin source **must** run `./gradlew ktlintCheck detekt` as an explicit step before committing — do not assume it's implied by the test run.
- This dev machine has 4GB RAM: do not raise Gradle heap settings in `gradle.properties`; allow generous timeouts (10 min+) for Gradle invocations, especially the first one in a fresh shell.
- `docs/MASTER_PLAN.md` must be updated (decision log) in the same branch as this work — done in the final task.
- No instrumented Compose UI tests (`androidTest`) — standing deferral, not revisited here.
- Working branch: `worktree-worktree-app-wide-settings-54` (already created off `main`, currently holds only the design-spec commit).

---

## File Structure

```
gradle/libs.versions.toml                                        — modify: add appcompat version + library entry
app/build.gradle.kts                                              — modify: add appcompat dependency

app/src/main/kotlin/.../core/data/AppSettings.kt                  — create: AppTheme enum + AppSettings data class
app/src/main/kotlin/.../di/AppSettingsStore.kt                    — create: Hilt qualifier annotation
app/src/main/kotlin/.../di/SettingsDataStoreModule.kt              — modify: add provideAppSettingsStore()
app/src/main/kotlin/.../core/data/SettingsRepository.kt            — modify: appSettings flow + 3 update fns, 3rd constructor param
app/src/test/kotlin/.../core/data/SettingsRepositoryTest.kt        — modify: new tests + 3rd store param threaded through
app/src/test/kotlin/.../core/audio/MediaKeyMusicControllerTest.kt  — modify: thread 3rd store param (mechanical, no new tests)
app/src/test/kotlin/.../core/audio/CueSoundPlayerTest.kt           — modify: thread 3rd store param (mechanical, no new tests)
app/src/test/kotlin/.../ui/timer/TimerViewModelTest.kt             — modify: thread 3rd store param (mechanical, no new tests)
app/src/test/kotlin/.../ui/timer/TimerCompleteViewModelTest.kt     — modify: thread 3rd store param (mechanical, no new tests)
app/src/test/kotlin/.../ui/home/HomeViewModelTest.kt                — modify: thread 3rd store param (mechanical, no new tests)
app/src/test/kotlin/.../ui/settings/MusicSettingsViewModelTest.kt   — modify: thread 3rd store param (mechanical, no new tests)

app/src/main/kotlin/.../ui/theme/Theme.kt                          — modify: PunchTimerTheme(theme: AppTheme, content) reactive
app/src/main/kotlin/.../MainActivity.kt                            — modify (Task 2, then again Task 4)

app/src/main/kotlin/.../ui/settings/AppSettingsUiState.kt          — create
app/src/main/kotlin/.../ui/settings/AppSettingsViewModel.kt        — create
app/src/test/kotlin/.../ui/settings/AppSettingsViewModelTest.kt    — create

app/src/main/AndroidManifest.xml                                   — modify: AppLocalesMetadataHolderService entry
app/src/main/res/values/themes.xml                                 — modify: AppCompat DayNight parent
app/src/main/kotlin/.../ui/settings/AppLocale.kt                   — create: currentLanguageTag() + applyLanguage()

app/src/main/kotlin/.../ui/settings/SettingsSwitchRow.kt           — create: shared switch-row composable (extracted)
app/src/main/kotlin/.../ui/settings/MusicSettingsScreen.kt         — modify: use shared SettingsSwitchRow, drop its own copy
app/src/main/kotlin/.../ui/settings/AppSettingsScreen.kt           — create
app/src/main/kotlin/.../ui/settings/SettingsHubScreen.kt           — create

app/src/main/res/values/strings.xml                                — modify: new strings, spread across Tasks 5/6
app/src/main/kotlin/.../ui/navigation/PunchTimerNavGraph.kt        — modify: rename route, add 2 new routes/screens

docs/MASTER_PLAN.md                                                 — modify: decision log (final task)
```

`.../` abbreviates `io/github/lespelos/punchtimer/` throughout this plan.

---

### Task 1: `AppSettings` domain model + `SettingsRepository` extension

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/AppSettings.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/AppSettingsStore.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/SettingsDataStoreModule.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepository.kt`
- Modify: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepositoryTest.kt`
- Modify: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/MediaKeyMusicControllerTest.kt`
- Modify: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/CueSoundPlayerTest.kt`
- Modify: `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerViewModelTest.kt`
- Modify: `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerCompleteViewModelTest.kt`
- Modify: `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/home/HomeViewModelTest.kt`
- Modify: `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/settings/MusicSettingsViewModelTest.kt`

**Interfaces:**
- Produces: `enum class AppTheme { SYSTEM, LIGHT, DARK }`; `data class AppSettings(theme: AppTheme = AppTheme.SYSTEM, hapticsEnabled: Boolean = true, keepScreenOnEnabled: Boolean = true)`; `SettingsRepository(workoutConfigStore, musicSettingsStore, appSettingsStore)` — **the constructor gains a required 3rd parameter**, which is why every other file that constructs `SettingsRepository` directly needs a matching one-line update in this same task (otherwise the whole `test` source set fails to compile and no task's tests can run); `SettingsRepository.appSettings: Flow<AppSettings>`; `updateTheme(AppTheme)`, `updateHapticsEnabled(Boolean)`, `updateKeepScreenOnEnabled(Boolean)` — consumed by Task 3's `AppSettingsViewModel` and Task 2's `MainActivity`.

This is the widest-reaching task in the plan (adding a required constructor parameter to a class 7 test files construct directly), but every non-test-file edit beyond `SettingsRepository.kt` itself is a mechanical one-line addition — no test file gains new test cases here except `SettingsRepositoryTest.kt`.

- [ ] **Step 1: Write the failing tests**

Replace the full contents of `SettingsRepositoryTest.kt`:

```kotlin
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
                AppSettings(theme = AppTheme.LIGHT, hapticsEnabled = false, keepScreenOnEnabled = false),
                repository2.appSettings.first(),
            )
            job2.cancelAndJoin()
        }
}
```

- [ ] **Step 2: Run tests to verify they fail to compile**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.SettingsRepositoryTest"`
Expected: FAIL — compile errors (`AppSettings`, `AppTheme` unresolved; `SettingsRepository(...)` 3-arg constructor doesn't exist yet).

- [ ] **Step 3: Create `AppSettings.kt`**

```kotlin
package io.github.lespelos.punchtimer.core.data

enum class AppTheme { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val theme: AppTheme = AppTheme.SYSTEM,
    val hapticsEnabled: Boolean = true,
    val keepScreenOnEnabled: Boolean = true,
)
```

- [ ] **Step 4: Create the `AppSettingsStore` Hilt qualifier**

```kotlin
// app/src/main/kotlin/io/github/lespelos/punchtimer/di/AppSettingsStore.kt
package io.github.lespelos.punchtimer.di

import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppSettingsStore
```

- [ ] **Step 5: Add the DataStore provider**

In `SettingsDataStoreModule.kt`, insert this function directly after `provideMusicSettingsStore` (before the closing `}` of the `object SettingsDataStoreModule` block):

```kotlin
    @Provides
    @Singleton
    @AppSettingsStore
    fun provideAppSettingsStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            produceFile = { context.preferencesDataStoreFile("app_settings") },
        )
```

- [ ] **Step 6: Replace the full contents of `SettingsRepository.kt`**

```kotlin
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

private val defaultMusicSettings = MusicSettings()
private val defaultAppSettings = AppSettings()

@Singleton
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
                )
            }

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
    }
```

- [ ] **Step 7: Fix the other 6 test files' `SettingsRepository(...)` call sites**

Each of these constructs `SettingsRepository` directly and will fail to compile against the new 3-arg constructor. Each fix is the same shape: add a third `app_settings.preferences_pb`-backed store and pass it through.

In `MediaKeyMusicControllerTest.kt`, replace the `createSettingsRepository` helper (lines 27–39):

```kotlin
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
```

In `CueSoundPlayerTest.kt`, replace the identical `createSettingsRepository` helper (lines 24–36) with the same body as above.

In `TimerViewModelTest.kt`, replace the `createSettingsRepository` helper (lines 68–75):

```kotlin
    private fun createSettingsRepository(): SettingsRepository {
        settingsRepositoryJob = Job()
        val scope = CoroutineScope(testDispatcher + settingsRepositoryJob)
        return SettingsRepository(
            workoutConfigStore = createStore(scope, File(tempFolder.root, "workout_config.preferences_pb")),
            musicSettingsStore = createStore(scope, File(tempFolder.root, "music_settings.preferences_pb")),
            appSettingsStore = createStore(scope, File(tempFolder.root, "app_settings.preferences_pb")),
        )
    }
```

In `TimerCompleteViewModelTest.kt`, replace the `createRepository` helper (lines 50–57):

```kotlin
    private fun createRepository(): SettingsRepository {
        repositoryJob = Job()
        val scope = CoroutineScope(testDispatcher + repositoryJob)
        return SettingsRepository(
            workoutConfigStore = createStore(scope, File(tempFolder.root, "workout_config.preferences_pb")),
            musicSettingsStore = createStore(scope, File(tempFolder.root, "music_settings.preferences_pb")),
            appSettingsStore = createStore(scope, File(tempFolder.root, "app_settings.preferences_pb")),
        )
    }
```

In `HomeViewModelTest.kt`, replace the `createRepository` helper (lines 73–80) with the same body as `TimerCompleteViewModelTest.kt` above.

In `MusicSettingsViewModelTest.kt`, replace the `createRepository` helper (lines 57–64) with the same body as `TimerCompleteViewModelTest.kt` above.

- [ ] **Step 8: Run the full test suite**

Run: `./gradlew testDebugUnitTest`
Expected: PASS — every existing test still green, plus all `SettingsRepositoryTest` cases (10 total: 3 defaults, 4 persistence round-trips, 1 both-toggles, 1 unrecognized-theme fallback, 1 full-round-trip).

- [ ] **Step 9: Lint and static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS. If ktlint fails on formatting only, run `./gradlew ktlintFormat` and re-check.

- [ ] **Step 10: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/AppSettings.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/di/AppSettingsStore.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/di/SettingsDataStoreModule.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepository.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepositoryTest.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/MediaKeyMusicControllerTest.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/audio/CueSoundPlayerTest.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerViewModelTest.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/ui/timer/TimerCompleteViewModelTest.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/ui/home/HomeViewModelTest.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/ui/settings/MusicSettingsViewModelTest.kt
git commit -m "feat: add AppSettings to SettingsRepository"
```

---

### Task 2: Reactive theme application

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/theme/Theme.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/MainActivity.kt`

**Interfaces:**
- Consumes: `AppSettings`, `AppTheme` (Task 1), `SettingsRepository.appSettings: Flow<AppSettings>` (Task 1).
- Produces: `PunchTimerTheme(theme: AppTheme, content: @Composable () -> Unit)` — signature change (previously took no `theme` param); `MainActivity` is the only caller and is updated in this same task.

No automated test — Compose UI with no instrumented test infra (Global Constraints). Verified by compiling and, if a device/emulator is available, visually confirming the Light/Dark/System options actually change the app's colors (do this in Task 5 once the Settings UI to trigger it exists — this task alone isn't independently exercisable from the UI yet).

- [ ] **Step 1: Rewrite `Theme.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import io.github.lespelos.punchtimer.core.data.AppTheme

@Composable
fun PunchTimerTheme(
    theme: AppTheme,
    content: @Composable () -> Unit,
) {
    val useDarkTheme =
        when (theme) {
            AppTheme.SYSTEM -> isSystemInDarkTheme()
            AppTheme.LIGHT -> false
            AppTheme.DARK -> true
        }
    val colorScheme = if (useDarkTheme) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = colorScheme, content = content)
}
```

- [ ] **Step 2: Wire `SettingsRepository` into `MainActivity`**

Replace the full contents of `MainActivity.kt`:

```kotlin
package io.github.lespelos.punchtimer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
import io.github.lespelos.punchtimer.core.data.AppSettings
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.ui.navigation.PunchTimerNavGraph
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var settingsRepository: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val appSettings by settingsRepository.appSettings.collectAsState(initial = AppSettings())
            PunchTimerTheme(theme = appSettings.theme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    PunchTimerNavGraph()
                }
            }
        }
    }
}
```

`@Inject lateinit var` field injection works here because `MainActivity` is `@AndroidEntryPoint` — Hilt populates it before `onCreate` runs, same mechanism the app already relies on elsewhere for constructor injection.

- [ ] **Step 3: Verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: SUCCESS.

- [ ] **Step 4: Lint and static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/theme/Theme.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/MainActivity.kt
git commit -m "feat: apply AppTheme reactively at the Compose theming root"
```

---

### Task 3: `AppSettingsUiState` + `AppSettingsViewModel`

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsUiState.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsViewModel.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsViewModelTest.kt`

**Interfaces:**
- Consumes: `SettingsRepository` (`appSettings: Flow<AppSettings>`, `updateTheme(AppTheme)`, `updateHapticsEnabled(Boolean)`, `updateKeepScreenOnEnabled(Boolean)` — Task 1).
- Produces: `AppSettingsUiState(theme: AppTheme, hapticsEnabled: Boolean, keepScreenOnEnabled: Boolean, isLoaded: Boolean)`. `AppSettingsViewModel.uiState: StateFlow<AppSettingsUiState>`, plus `onThemeChanged(AppTheme)`, `onHapticsChanged(Boolean)`, `onKeepScreenOnChanged(Boolean)` — consumed by Task 5's `AppSettingsScreen`.

Every field in `AppSettingsUiState` already has a meaningful default that matches the repository's own persisted default (unlike `MusicSettingsUiState.warningOffsetText`, which starts `""` and only becomes non-empty after a real load) — so there is no natural "not yet loaded" signal to await in tests. `isLoaded` is an explicit flag added for exactly that purpose, flipped to `true` once the initial `.first()` read completes; it is not used by the UI itself, only by tests.

- [ ] **Step 1: Write the failing test**

```kotlin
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
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.settings.AppSettingsViewModelTest"`
Expected: FAIL — compile error, `AppSettingsUiState`/`AppSettingsViewModel` unresolved references.

- [ ] **Step 3: Create `AppSettingsUiState.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.settings

import io.github.lespelos.punchtimer.core.data.AppTheme

data class AppSettingsUiState(
    val theme: AppTheme = AppTheme.SYSTEM,
    val hapticsEnabled: Boolean = true,
    val keepScreenOnEnabled: Boolean = true,
    val isLoaded: Boolean = false,
)
```

- [ ] **Step 4: Create `AppSettingsViewModel.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lespelos.punchtimer.core.data.AppTheme
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppSettingsViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(AppSettingsUiState())
        val uiState: StateFlow<AppSettingsUiState> = _uiState.asStateFlow()

        init {
            viewModelScope.launch {
                val app = settingsRepository.appSettings.first()
                _uiState.update {
                    it.copy(
                        theme = app.theme,
                        hapticsEnabled = app.hapticsEnabled,
                        keepScreenOnEnabled = app.keepScreenOnEnabled,
                        isLoaded = true,
                    )
                }
            }
        }

        fun onThemeChanged(theme: AppTheme) {
            _uiState.update { it.copy(theme = theme) }
            viewModelScope.launch { settingsRepository.updateTheme(theme) }
        }

        fun onHapticsChanged(enabled: Boolean) {
            _uiState.update { it.copy(hapticsEnabled = enabled) }
            viewModelScope.launch { settingsRepository.updateHapticsEnabled(enabled) }
        }

        fun onKeepScreenOnChanged(enabled: Boolean) {
            _uiState.update { it.copy(keepScreenOnEnabled = enabled) }
            viewModelScope.launch { settingsRepository.updateKeepScreenOnEnabled(enabled) }
        }
    }
```

- [ ] **Step 5: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.settings.AppSettingsViewModelTest"`
Expected: PASS, all 4 tests green.

- [ ] **Step 6: Lint and static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsUiState.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsViewModel.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsViewModelTest.kt
git commit -m "feat: add AppSettingsViewModel"
```

---

### Task 4: Language mechanism — `AppCompatDelegate` plumbing

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/src/main/res/values/themes.xml`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/MainActivity.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppLocale.kt`

**Interfaces:**
- Produces: `currentLanguageTag(): String?` (`null` = system default), `applyLanguage(activity: Activity, languageTag: String?)` — consumed by Task 5's `AppSettingsScreen`.

`AppCompatDelegate`'s per-app-language mechanism needs the hosting `Activity` to be an `AppCompatActivity` to correctly re-apply a previously-persisted locale when the app cold-starts (its locale-wrapping hook is installed in `AppCompatActivity.attachBaseContext`, not on plain `ComponentActivity`) — without this, a language choice would appear to work in the moment (thanks to the explicit `recreate()` call in `applyLanguage`) but silently fail to survive an actual process restart, which is one of this issue's two language exit criteria. `AppCompatActivity` requires an AppCompat-descendant window theme, which `themes.xml`'s current `android:Theme.Material.Light.NoActionBar` parent is not — both changes are made together in this task since neither works without the other. This is Android-framework glue with no fake seam, so it has no automated test — verify manually per Step 7 below.

- [ ] **Step 1: Add the `appcompat` dependency**

In `gradle/libs.versions.toml`, add this line to the `[versions]` section, directly after `coreKtx`:

```toml
appcompat = "1.7.0"
```

Add this line to the `[libraries]` section, directly after `androidx-core-ktx`:

```toml
androidx-appcompat = { group = "androidx.appcompat", name = "appcompat", version.ref = "appcompat" }
```

In `app/build.gradle.kts`, add this line directly after `implementation(libs.androidx.core.ktx)`:

```kotlin
    implementation(libs.androidx.appcompat)
```

- [ ] **Step 2: Declare the auto-backup metadata service**

In `AndroidManifest.xml`, insert this block directly after the `.service.WorkoutService` entry, before the closing `</application>` tag:

```xml
    <service
      android:name="androidx.appcompat.app.AppLocalesMetadataHolderService"
      android:enabled="false"
      android:exported="false">
      <meta-data
        android:name="autoStoreLocales"
        android:value="true" />
    </service>
```

This is `androidx.appcompat`'s documented opt-in for its per-app-language storage to participate in Android Auto Backup — a placeholder service that is never started, only inspected by the OS for its metadata.

- [ ] **Step 3: Switch the window theme to an AppCompat-descendant**

Replace the full contents of `themes.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
  <style name="Theme.PunchTimer" parent="Theme.AppCompat.DayNight.NoActionBar" />
</resources>
```

This theme only governs the pre-Compose window background (the brief flash before Compose takes over) — it is not the app's actual color scheme, which `PunchTimerTheme` (Task 2) already fully owns. `DayNight` is a reasonable default for that flash now that the app is theme-aware, but is not load-bearing for anything else.

- [ ] **Step 4: Switch `MainActivity` to `AppCompatActivity`**

In `MainActivity.kt`, replace:

```kotlin
import androidx.activity.ComponentActivity
```

with:

```kotlin
import androidx.appcompat.app.AppCompatActivity
```

And replace:

```kotlin
class MainActivity : ComponentActivity() {
```

with:

```kotlin
class MainActivity : AppCompatActivity() {
```

`androidx.activity.compose.setContent` (already imported, unchanged) works on any `ComponentActivity` subclass, which `AppCompatActivity` is — no other change to this file is needed.

- [ ] **Step 5: Create `AppLocale.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.settings

import android.app.Activity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

fun currentLanguageTag(): String? = AppCompatDelegate.getApplicationLocales().toLanguageTags().ifEmpty { null }

fun applyLanguage(
    activity: Activity,
    languageTag: String?,
) {
    val locales =
        if (languageTag == null) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(languageTag)
        }
    AppCompatDelegate.setApplicationLocales(locales)
    activity.recreate()
}
```

An empty `LocaleListCompat` is `AppCompatDelegate`'s documented way to clear an override back to the system default; `getApplicationLocales().toLanguageTags()` returns `""` (not null) when no override is set, hence the `.ifEmpty { null }` conversion to this file's `null`-means-system convention.

- [ ] **Step 6: Verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: SUCCESS. (A theme/`AppCompatActivity` mismatch is a **runtime** crash — `IllegalStateException: You need to use a Theme.AppCompat theme (or descendant) with this activity` — not a compile error, so a clean compile here does not by itself prove Step 3/4 are correct together; Step 7 is what actually proves it.)

- [ ] **Step 7: Manual runtime verification**

If a device/emulator is available, install and launch the app (`/run` skill, or `./gradlew installDebug` + launch manually) and confirm it starts without crashing — this is the concrete check that `Theme.PunchTimer`'s new AppCompat parent and `MainActivity`'s new `AppCompatActivity` base class are compatible. If no device is available, note this explicitly as an unverified step in the PR description rather than silently skipping it — unlike other manual-check steps in this plan, a failure here is a launch-time crash, not a cosmetic gap.

- [ ] **Step 8: Lint and static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS.

- [ ] **Step 9: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/src/main/AndroidManifest.xml \
        app/src/main/res/values/themes.xml app/src/main/kotlin/io/github/lespelos/punchtimer/MainActivity.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppLocale.kt
git commit -m "feat: add per-app language mechanism via AppCompatDelegate"
```

---

### Task 5: Shared `SettingsSwitchRow` + `AppSettingsScreen`

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/SettingsSwitchRow.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/MusicSettingsScreen.kt`
- Modify: `app/src/main/res/values/strings.xml`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsScreen.kt`

**Interfaces:**
- Consumes: `AppSettingsUiState`, `AppSettingsViewModel` (Task 3); `AppTheme` (Task 1); `currentLanguageTag()`, `applyLanguage()` (Task 4).
- Produces: `SettingsSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit)` (now package-visible, used by both settings screens); `AppSettingsScreen(onBack: () -> Unit, viewModel: AppSettingsViewModel = hiltViewModel())` — consumed by Task 7's nav graph.

No JVM test for this task (Compose UI, no instrumented test infra — see Global Constraints).

- [ ] **Step 1: Extract the shared `SettingsSwitchRow`**

`MusicSettingsScreen.kt` already has a private `SettingsSwitchRow` composable; `AppSettingsScreen` needs the identical control, so it moves to its own file instead of being duplicated.

Create `SettingsSwitchRow.kt`:

```kotlin
package io.github.lespelos.punchtimer.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

@Composable
fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
```

Replace the full contents of `MusicSettingsScreen.kt` (removes its own private `SettingsSwitchRow` and the now-unused `Row`/`Switch`/`Alignment`/`fillMaxWidth` imports — the shared one above is used instead, resolved automatically since both files are in the same `io.github.lespelos.punchtimer.ui.settings` package):

```kotlin
package io.github.lespelos.punchtimer.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R

@Composable
fun MusicSettingsScreen(
    onBack: () -> Unit,
    viewModel: MusicSettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    MusicSettingsScreenContent(
        uiState = uiState,
        onBack = onBack,
        onPauseDuringRestChanged = viewModel::onPauseDuringRestChanged,
        onPauseDuringWorkChanged = viewModel::onPauseDuringWorkChanged,
        onDuckingChanged = viewModel::onDuckingChanged,
        onCueSoundsChanged = viewModel::onCueSoundsChanged,
        onWarningOffsetChanged = viewModel::onWarningOffsetChanged,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongParameterList") // Callbacks for all settings controls are needed
fun MusicSettingsScreenContent(
    uiState: MusicSettingsUiState,
    onBack: () -> Unit,
    onPauseDuringRestChanged: (Boolean) -> Unit,
    onPauseDuringWorkChanged: (Boolean) -> Unit,
    onDuckingChanged: (Boolean) -> Unit,
    onCueSoundsChanged: (Boolean) -> Unit,
    onWarningOffsetChanged: (String) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        MusicSettingsBody(
            innerPadding = innerPadding,
            uiState = uiState,
            onPauseDuringRestChanged = onPauseDuringRestChanged,
            onPauseDuringWorkChanged = onPauseDuringWorkChanged,
            onDuckingChanged = onDuckingChanged,
            onCueSoundsChanged = onCueSoundsChanged,
            onWarningOffsetChanged = onWarningOffsetChanged,
        )
    }
}

@Composable
@Suppress("LongParameterList") // Callbacks for all settings controls are needed
private fun MusicSettingsBody(
    innerPadding: PaddingValues,
    uiState: MusicSettingsUiState,
    onPauseDuringRestChanged: (Boolean) -> Unit,
    onPauseDuringWorkChanged: (Boolean) -> Unit,
    onDuckingChanged: (Boolean) -> Unit,
    onCueSoundsChanged: (Boolean) -> Unit,
    onWarningOffsetChanged: (String) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SettingsSwitchRow(
            label = stringResource(R.string.settings_label_pause_rest),
            checked = uiState.pauseDuringRest,
            onCheckedChange = onPauseDuringRestChanged,
        )
        SettingsSwitchRow(
            label = stringResource(R.string.settings_label_pause_work),
            checked = uiState.pauseDuringWork,
            onCheckedChange = onPauseDuringWorkChanged,
        )
        SettingsSwitchRow(
            label = stringResource(R.string.settings_label_ducking),
            checked = uiState.duckingEnabled,
            onCheckedChange = onDuckingChanged,
        )
        SettingsSwitchRow(
            label = stringResource(R.string.settings_label_cue_sounds),
            checked = uiState.cueSoundsEnabled,
            onCheckedChange = onCueSoundsChanged,
        )
        OutlinedTextField(
            value = uiState.warningOffsetText,
            onValueChange = onWarningOffsetChanged,
            label = { Text(stringResource(R.string.settings_label_warning_offset)) },
            isError = uiState.warningOffsetError,
            supportingText = {
                if (uiState.warningOffsetError) Text(stringResource(R.string.settings_error_warning_offset))
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
}
```

- [ ] **Step 2: Add new strings**

In `strings.xml`, insert these lines directly after `<string name="settings_error_warning_offset">Must be 0 or greater</string>` (i.e. right before the `timer_phase_prep` line):

```xml
  <string name="app_settings_title">App settings</string>
  <string name="app_settings_label_theme">Theme</string>
  <string name="app_settings_theme_system">System</string>
  <string name="app_settings_theme_light">Light</string>
  <string name="app_settings_theme_dark">Dark</string>
  <string name="app_settings_label_language">Language</string>
  <string name="app_settings_language_system">System default</string>
  <string name="app_settings_language_english">English</string>
  <string name="app_settings_label_haptics">Haptics</string>
  <string name="app_settings_label_keep_screen_on">Keep screen on during workout</string>
```

- [ ] **Step 3: Create `AppSettingsScreen.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.settings

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.data.AppTheme

@Composable
fun AppSettingsScreen(
    onBack: () -> Unit,
    viewModel: AppSettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    AppSettingsScreenContent(
        uiState = uiState,
        onBack = onBack,
        onThemeChanged = viewModel::onThemeChanged,
        onHapticsChanged = viewModel::onHapticsChanged,
        onKeepScreenOnChanged = viewModel::onKeepScreenOnChanged,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsScreenContent(
    uiState: AppSettingsUiState,
    onBack: () -> Unit,
    onThemeChanged: (AppTheme) -> Unit,
    onHapticsChanged: (Boolean) -> Unit,
    onKeepScreenOnChanged: (Boolean) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        AppSettingsBody(
            innerPadding = innerPadding,
            uiState = uiState,
            onThemeChanged = onThemeChanged,
            onHapticsChanged = onHapticsChanged,
            onKeepScreenOnChanged = onKeepScreenOnChanged,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppSettingsBody(
    innerPadding: PaddingValues,
    uiState: AppSettingsUiState,
    onThemeChanged: (AppTheme) -> Unit,
    onHapticsChanged: (Boolean) -> Unit,
    onKeepScreenOnChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var languageTag by remember { mutableStateOf(currentLanguageTag()) }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(innerPadding)
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.app_settings_label_theme))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val options =
                listOf(
                    AppTheme.SYSTEM to stringResource(R.string.app_settings_theme_system),
                    AppTheme.LIGHT to stringResource(R.string.app_settings_theme_light),
                    AppTheme.DARK to stringResource(R.string.app_settings_theme_dark),
                )
            options.forEachIndexed { index, (theme, label) ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    selected = uiState.theme == theme,
                    onClick = { onThemeChanged(theme) },
                ) {
                    Text(label)
                }
            }
        }

        Text(stringResource(R.string.app_settings_label_language))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val options =
                listOf(
                    null to stringResource(R.string.app_settings_language_system),
                    "en" to stringResource(R.string.app_settings_language_english),
                )
            options.forEachIndexed { index, (tag, label) ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    selected = languageTag == tag,
                    onClick = {
                        languageTag = tag
                        (context as? Activity)?.let { applyLanguage(it, tag) }
                    },
                ) {
                    Text(label)
                }
            }
        }

        SettingsSwitchRow(
            label = stringResource(R.string.app_settings_label_haptics),
            checked = uiState.hapticsEnabled,
            onCheckedChange = onHapticsChanged,
        )
        SettingsSwitchRow(
            label = stringResource(R.string.app_settings_label_keep_screen_on),
            checked = uiState.keepScreenOnEnabled,
            onCheckedChange = onKeepScreenOnChanged,
        )
    }
}
```

The language row updates its own local `languageTag` state before calling `applyLanguage` (which immediately calls `activity.recreate()`) purely so the selected segment highlights instantly; the recreate that follows re-derives the same value from `currentLanguageTag()` on the fresh composition regardless.

- [ ] **Step 4: Verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: SUCCESS. (Not reachable from the UI yet — no nav route points to it until Task 7.)

- [ ] **Step 5: Full unit test suite**

Run: `./gradlew testDebugUnitTest`
Expected: PASS — confirms the `MusicSettingsScreen.kt` rewrite in Step 1 didn't change any behavior the existing test suite covers (it's UI-only, so no test directly exercises it, but a broken import would still fail compilation, which fails the whole test task).

- [ ] **Step 6: Lint and static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/SettingsSwitchRow.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/MusicSettingsScreen.kt \
        app/src/main/res/values/strings.xml \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsScreen.kt
git commit -m "feat: add AppSettingsScreen"
```

---

### Task 6: `SettingsHubScreen`

**Files:**
- Modify: `app/src/main/res/values/strings.xml`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/SettingsHubScreen.kt`

**Interfaces:**
- Produces: `SettingsHubScreen(onBack: () -> Unit, onMusicSettingsClick: () -> Unit, onAppSettingsClick: () -> Unit)` — consumed by Task 7's nav graph.

No JVM test for this task (static Compose navigation, no ViewModel, no instrumented test infra).

- [ ] **Step 1: Add new strings**

In `strings.xml`, insert these lines directly after `<string name="app_settings_label_keep_screen_on">Keep screen on during workout</string>` (added in Task 5):

```xml
  <string name="settings_hub_title">Settings</string>
  <string name="settings_hub_music">Music &amp; sound</string>
  <string name="settings_hub_app">App settings</string>
```

- [ ] **Step 2: Create `SettingsHubScreen.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.lespelos.punchtimer.R

@Composable
fun SettingsHubScreen(
    onBack: () -> Unit,
    onMusicSettingsClick: () -> Unit,
    onAppSettingsClick: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_hub_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_hub_music)) },
                modifier = Modifier.fillMaxWidth().clickable(onClick = onMusicSettingsClick),
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_hub_app)) },
                modifier = Modifier.fillMaxWidth().clickable(onClick = onAppSettingsClick),
            )
        }
    }
}
```

- [ ] **Step 3: Verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: SUCCESS.

- [ ] **Step 4: Lint and static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/res/values/strings.xml \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/SettingsHubScreen.kt
git commit -m "feat: add SettingsHubScreen"
```

---

### Task 7: Nav wiring — Home gear icon → Settings hub

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/navigation/PunchTimerNavGraph.kt`

**Interfaces:**
- Consumes: `SettingsHubScreen` (Task 6), `AppSettingsScreen` (Task 5), existing `MusicSettingsScreen` (unchanged interface), existing `HomeScreen` (unchanged — its `onSettingsClick: () -> Unit` parameter already exists from #44 and needs no change, only what it's wired to at the call site changes).

No JVM test for this task (Compose navigation wiring, no instrumented test infra).

- [ ] **Step 1: Rewrite the nav graph**

Replace the full contents of `PunchTimerNavGraph.kt`:

```kotlin
package io.github.lespelos.punchtimer.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.lespelos.punchtimer.ui.home.HomeScreen
import io.github.lespelos.punchtimer.ui.settings.AppSettingsScreen
import io.github.lespelos.punchtimer.ui.settings.MusicSettingsScreen
import io.github.lespelos.punchtimer.ui.settings.SettingsHubScreen
import io.github.lespelos.punchtimer.ui.timer.TimerCompleteScreen
import io.github.lespelos.punchtimer.ui.timer.TimerScreen

const val HOME_ROUTE = "home"
const val TIMER_ROUTE = "timer"
const val TIMER_COMPLETE_ROUTE = "timer_complete"
const val SETTINGS_HUB_ROUTE = "settings_hub"
const val MUSIC_SETTINGS_ROUTE = "settings/music"
const val APP_SETTINGS_ROUTE = "settings/app"

@Composable
fun PunchTimerNavGraph(navController: NavHostController = rememberNavController()) {
    NavHost(navController = navController, startDestination = HOME_ROUTE) {
        composable(HOME_ROUTE) {
            HomeScreen(
                onStarted = { navController.navigate(TIMER_ROUTE) },
                onSettingsClick = { navController.navigate(SETTINGS_HUB_ROUTE) },
            )
        }
        composable(TIMER_ROUTE) {
            TimerScreen(
                onWorkoutComplete = {
                    navController.navigate(TIMER_COMPLETE_ROUTE) { popUpTo(HOME_ROUTE) }
                },
                onWorkoutStopped = {
                    navController.popBackStack(HOME_ROUTE, inclusive = false)
                },
            )
        }
        composable(TIMER_COMPLETE_ROUTE) {
            TimerCompleteScreen(onDone = { navController.popBackStack(HOME_ROUTE, inclusive = false) })
        }
        composable(SETTINGS_HUB_ROUTE) {
            SettingsHubScreen(
                onBack = { navController.popBackStack() },
                onMusicSettingsClick = { navController.navigate(MUSIC_SETTINGS_ROUTE) },
                onAppSettingsClick = { navController.navigate(APP_SETTINGS_ROUTE) },
            )
        }
        composable(MUSIC_SETTINGS_ROUTE) {
            MusicSettingsScreen(onBack = { navController.popBackStack() })
        }
        composable(APP_SETTINGS_ROUTE) {
            AppSettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}
```

Only `onSettingsClick`'s target route constant changes at the `HomeScreen(...)` call site (`SETTINGS_HUB_ROUTE` instead of the old `SETTINGS_ROUTE`) — `HomeScreen.kt` itself needs no change, since it already exposes `onSettingsClick` generically from #44.

- [ ] **Step 2: Verify it compiles**

Run: `./gradlew compileDebugKotlin`
Expected: SUCCESS.

- [ ] **Step 3: Full unit test suite**

Run: `./gradlew testDebugUnitTest`
Expected: PASS — every test added across Tasks 1 and 3, plus all pre-existing tests, still green.

- [ ] **Step 4: Debug APK build**

Run: `./gradlew assembleDebug`
Expected: SUCCESS. Allow up to 600000ms (10 min) on this machine's 4GB RAM if it's the first build in a fresh Gradle daemon.

- [ ] **Step 5: Lint and static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS.

- [ ] **Step 6: Manual smoke check (if a device/emulator is available)**

Confirm the full flow: Home's gear icon opens a "Settings" hub listing "Music & sound" and "App settings"; each opens its screen with a working back arrow. On App settings, confirm Theme (System/Light/Dark) actually changes the app's colors live with no restart, and Language (System default/English) briefly flashes and reopens the screen without crashing. Kill and relaunch the app to confirm the theme and language choices both survived. Not required to complete this task if no device is available — note in the PR description if skipped, since this is the concrete verification of this issue's "applies without a fresh install" and "persists across restart" exit criteria for theme and language.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/navigation/PunchTimerNavGraph.kt
git commit -m "feat: wire settings hub and app settings screen into navigation"
```

---

### Task 8: Update `docs/MASTER_PLAN.md`

**Files:**
- Modify: `docs/MASTER_PLAN.md`

**Interfaces:** None — documentation only.

- [ ] **Step 1: Add the decision log entry**

In `docs/MASTER_PLAN.md`, add this row as the last entry in the "## 7. Decision log" table:

```markdown
| 2026-08-06 | App-wide settings design (#54, `docs/superpowers/specs/2026-08-06-app-wide-settings-design.md`): a fourth DataStore file (`app_settings.preferences_pb`) holds `AppTheme` (enum, System/Light/Dark) + `hapticsEnabled` + `keepScreenOnEnabled`, following #40's one-update-function-per-field pattern. Language is deliberately excluded from this DataStore — `AppCompatDelegate.setApplicationLocales()`/`getApplicationLocales()` (new `androidx.appcompat` dependency) already persists the per-app language choice itself, so this issue reads/writes through it directly rather than duplicating that state; this also required switching `MainActivity` from `ComponentActivity` to `AppCompatActivity` (and `themes.xml`'s parent to an AppCompat-descendant) since `AppCompatDelegate`'s locale-restore-on-cold-start hook is installed via `AppCompatActivity.attachBaseContext`. Theme applies live via Compose recomposition (`PunchTimerTheme` now takes a real `AppTheme` and picks a Material 3 baseline `lightColorScheme()`/`darkColorScheme()`); language applies via an unconditional `activity.recreate()` after `setApplicationLocales()`, on all supported API levels rather than branching on SDK version — simpler than the SDK-version fallback the issue text originally anticipated, and it satisfies "applies without a fresh install" directly. Only "System default" and "English" are offered for now (no translated string resources exist yet). A new `SettingsHubScreen` (Home's gear icon now opens this instead of Music & sound directly) lists "Music & sound" and "App settings" as two entries, keeping Home's icon uncluttered and scaling for future settings groups. |
```

- [ ] **Step 2: Update the "Last updated" date**

`docs/MASTER_PLAN.md` line 7 currently reads:

```markdown
_Last updated: 2026-08-06_
```

This is already today's date (no change needed if the PR lands same-day; otherwise update it to the actual landing date). Leave the "Current phase" line (line 6, "epic #4 decomposed into 5 sub-issues, none started") and issue #54's exit-criteria checkboxes untouched: theme/language "apply without a fresh install" and "persist across restart" are exactly what Task 7 Step 6's manual device check verifies, and this plan cannot itself confirm that check ran — checking those boxes and closing #54 is a follow-up action for whoever completes that device verification, not something this commit should claim.

- [ ] **Step 3: Commit**

```bash
git add docs/MASTER_PLAN.md
git commit -m "docs: update master plan for #54 (app-wide settings)"
```

- [ ] **Step 4: Final full verification**

Run, in order:
```bash
./gradlew ktlintCheck detekt
./gradlew testDebugUnitTest
./gradlew assembleDebug
```
Expected: all three SUCCESS. This is the final gate before considering the branch ready for review/PR — do not open a PR or merge as part of this plan; that's a separate, explicit step for the user (per this project's standing instruction not to auto-merge, and CLAUDE.md's requirement that specs/plans and their implementation go out via pull request).

---

## Self-Review Notes

- **Spec coverage:** data layer + DI (Task 1), reactive theme (Task 2), `AppSettingsViewModel` (Task 3), language mechanism incl. the `AppCompatActivity`/`themes.xml` prerequisite the spec didn't spell out but the mechanism requires (Task 4), `AppSettingsScreen` incl. the `SettingsSwitchRow` extraction (Task 5), `SettingsHubScreen` (Task 6), nav wiring (Task 7), decision log (Task 8). Every exit criterion in issue #54 maps to a task: persistence → Task 1 (tested), theme/language apply → Tasks 2 & 4 (manually verified in Task 7 Step 6), spec+plan committed → this document plus the design spec, both already committed.
- **Placeholder scan:** no TBD/TODO; every code step is a complete file or complete new function body; every test has real assertions.
- **Type consistency:** `AppSettings`/`AppTheme` (Task 1) field names and enum values match usage in `SettingsRepositoryTest` (Task 1), `AppSettingsViewModel`/`AppSettingsUiState` (Task 3), `Theme.kt`/`MainActivity` (Task 2), and `AppSettingsScreen` (Task 5) exactly. `AppSettingsViewModel`'s method names (`onThemeChanged`, `onHapticsChanged`, `onKeepScreenOnChanged`) used in Task 5's screen match Task 3's definitions. `currentLanguageTag()`/`applyLanguage()` (Task 4) signatures match their call sites in Task 5. `SettingsRepository`'s 3-arg constructor (Task 1) is used consistently in every test file that constructs it, across Tasks 1 and 3.
