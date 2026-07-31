# SettingsRepository Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implement `SettingsRepository` (DataStore-backed persistence for workout config and music/sound preferences), per issue [#40](https://github.com/lespelos/punch-timer/issues/40).

**Architecture:** Two separate Preferences DataStore files (`workout_config.preferences_pb`, `music_settings.preferences_pb`), each bound through a Hilt qualifier in a new `di/SettingsDataStoreModule.kt`. A single `@Singleton` `SettingsRepository` exposes `Flow<WorkoutConfig>` (the existing `core.timer.WorkoutConfig`) and a new `Flow<MusicSettings>`, plus one suspend update function per field (9 total). Ships standalone — no consumer wiring in this issue; `WorkoutService`/`MainActivity` keep their current hardcoded defaults until #42.

**Tech Stack:** Kotlin, `androidx.datastore:datastore-preferences` 1.2.1, Hilt (`@Singleton`, `@Inject`, `@Provides`), `kotlinx-coroutines-core`, JUnit4 (`TemporaryFolder` rule, no Robolectric).

## Global Constraints

- Package `core/data/` code (`MusicSettings`, `SettingsRepository`) has zero `android.*` imports — same rule established for `core/timer` — only `di/SettingsDataStoreModule.kt` touches the Android SDK (`Context`).
- `SettingsRepository` does not validate or normalize `MusicSettings` field combinations (e.g. both pause toggles on is valid and representable) — it persists whatever is set.
- `WorkoutConfig`'s own `init {}` validation (existing, `core/timer/WorkoutConfig.kt`) is the only validation on read; don't duplicate it in `SettingsRepository`.
- Defaults: `rounds=1, prepDurationMs=10_000, workDurationMs=180_000, restDurationMs=60_000, warningOffsetMs=10_000` (mirrors `WorkoutService`'s current hardcoded constants and `WorkoutConfig.DEFAULT_WARNING_OFFSET_MS`); `pauseDuringRest=true, pauseDuringWork=false, duckingEnabled=true, cueSoundsEnabled=true`.
- English everywhere (code, comments, commits); Conventional Commits (`feat:`, `test:`, `chore:`, `docs:`, …).
- `./gradlew ktlintCheck detekt` must pass; 4-space indent, `max_line_length = 120` (from `.editorconfig`).
- TDD for all logic code: write the failing test, confirm it fails, implement, confirm it passes, then commit.
- This machine has 2 GB RAM: never raise Gradle heap settings; give any `assembleDebug` run a 600000 ms timeout. `testDebugUnitTest`/`compileDebugKotlin`/`ktlintCheck`/`detekt` are lighter JVM tasks and don't need that timeout.
- DataStore-Preferences unit tests need no Robolectric — `PreferenceDataStoreFactory.create(produceFile = { file })` and `DataStore<Preferences>.data`/`.edit{}` have no Android-framework dependency; only the `Context.dataStore`/`Context.preferencesDataStoreFile` convenience extensions (used only in `di/SettingsDataStoreModule.kt`, production code, not tests) do.
- When a test reopens a DataStore file with a second instance, always `cancelAndJoin()` the first instance's backing `Job` before creating the second — two live `DataStore` instances writing the same file concurrently is a real race, not just a style preference.

---

### Task 1: `MusicSettings` data class

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/MusicSettings.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/MusicSettingsTest.kt`

**Interfaces:**
- Produces: `data class MusicSettings(pauseDuringRest: Boolean = true, pauseDuringWork: Boolean = false, duckingEnabled: Boolean = true, cueSoundsEnabled: Boolean = true)`. Task 3's `SettingsRepository.musicSettings: Flow<MusicSettings>` constructs this type; Task 4's update functions write its fields.

- [ ] **Step 1: Write the failing test**

```kotlin
package io.github.lespelos.punchtimer.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicSettingsTest {
    @Test
    fun `default construction matches the documented defaults`() {
        val settings = MusicSettings()

        assertTrue(settings.pauseDuringRest)
        assertFalse(settings.pauseDuringWork)
        assertTrue(settings.duckingEnabled)
        assertTrue(settings.cueSoundsEnabled)
    }

    @Test
    fun `both pause toggles can be set independently of each other`() {
        val bothOn = MusicSettings(pauseDuringRest = true, pauseDuringWork = true)
        val bothOff = MusicSettings(pauseDuringRest = false, pauseDuringWork = false)

        assertEquals(true, bothOn.pauseDuringRest)
        assertEquals(true, bothOn.pauseDuringWork)
        assertEquals(false, bothOff.pauseDuringRest)
        assertEquals(false, bothOff.pauseDuringWork)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.MusicSettingsTest"`
Expected: FAIL — compilation error, `MusicSettings` is unresolved.

- [ ] **Step 3: Write minimal implementation**

```kotlin
package io.github.lespelos.punchtimer.core.data

data class MusicSettings(
    val pauseDuringRest: Boolean = true,
    val pauseDuringWork: Boolean = false,
    val duckingEnabled: Boolean = true,
    val cueSoundsEnabled: Boolean = true,
)
```

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.MusicSettingsTest"`
Expected: PASS (2 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/MusicSettings.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/MusicSettingsTest.kt
git commit -m "feat: add MusicSettings data class"
```

---

### Task 2: DataStore dependency and Hilt wiring

No JVM unit test — `SettingsDataStoreModule` needs a real Android `Context` to build a file path, same reason `AndroidSoundPoolAdapter`/`RealtimeClock` have no dedicated test. Verified by compiling instead.

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/WorkoutConfigStore.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/MusicSettingsStore.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/di/SettingsDataStoreModule.kt`

**Interfaces:**
- Produces: `@WorkoutConfigStore` and `@MusicSettingsStore` qualifier annotations (`di` package), and Hilt-provided `@WorkoutConfigStore DataStore<Preferences>` / `@MusicSettingsStore DataStore<Preferences>` singletons. Task 3's `SettingsRepository` constructor takes both as `@Inject` parameters (production wiring only — its unit tests construct `DataStore<Preferences>` directly via `PreferenceDataStoreFactory.create`, bypassing Hilt entirely).

- [ ] **Step 1: Add the dependency to the version catalog**

In `gradle/libs.versions.toml`, add to `[versions]` (e.g. after the last line, `kotlinxCoroutines = "1.11.0"`):

```toml
datastorePreferences = "1.2.1"
```

Add to `[libraries]` (e.g. after `androidx-compose-ui-tooling`):

```toml
androidx-datastore-preferences = { group = "androidx.datastore", name = "datastore-preferences", version.ref = "datastorePreferences" }
```

- [ ] **Step 2: Add the dependency to the app module**

In `app/build.gradle.kts`, in the `dependencies { }` block, after `implementation(libs.androidx.compose.ui.tooling.preview)`:

```kotlin
implementation(libs.androidx.datastore.preferences)
```

- [ ] **Step 3: Write the qualifier annotations**

```kotlin
// di/WorkoutConfigStore.kt
package io.github.lespelos.punchtimer.di

import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class WorkoutConfigStore
```

```kotlin
// di/MusicSettingsStore.kt
package io.github.lespelos.punchtimer.di

import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class MusicSettingsStore
```

- [ ] **Step 4: Write the Hilt module**

```kotlin
package io.github.lespelos.punchtimer.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SettingsDataStoreModule {
    @Provides
    @Singleton
    @WorkoutConfigStore
    fun provideWorkoutConfigStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            produceFile = { context.preferencesDataStoreFile("workout_config") },
        )

    @Provides
    @Singleton
    @MusicSettingsStore
    fun provideMusicSettingsStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            produceFile = { context.preferencesDataStoreFile("music_settings") },
        )
}
```

- [ ] **Step 5: Verify the module compiles**

Run: `./gradlew compileDebugKotlin`
Expected: BUILD SUCCESSFUL — confirms the new dependency resolves and the Hilt graph accepts the two qualified bindings (no other class injects them yet, so this only checks compilation, not wiring correctness — Task 3's tests exercise the actual DataStore behavior).

- [ ] **Step 6: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts \
        app/src/main/kotlin/io/github/lespelos/punchtimer/di/WorkoutConfigStore.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/di/MusicSettingsStore.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/di/SettingsDataStoreModule.kt
git commit -m "feat: add datastore-preferences dependency and settings DataStore bindings"
```

---

### Task 3: `SettingsRepository` — `workoutConfig` flow and its update functions

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepository.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepositoryTest.kt`

**Interfaces:**
- Consumes: `io.github.lespelos.punchtimer.core.timer.WorkoutConfig` (existing, unchanged); `MusicSettings` (Task 1); `@WorkoutConfigStore`/`@MusicSettingsStore DataStore<Preferences>` (Task 2, production only — tests build `DataStore<Preferences>` directly).
- Produces: `SettingsRepository(workoutConfigStore: DataStore<Preferences>, musicSettingsStore: DataStore<Preferences>)` with `val workoutConfig: Flow<WorkoutConfig>`, `val musicSettings: Flow<MusicSettings>`, `suspend fun updateRounds(rounds: Int)`, `suspend fun updatePrepDuration(durationMs: Long)`, `suspend fun updateWorkDuration(durationMs: Long)`, `suspend fun updateRestDuration(durationMs: Long)`, `suspend fun updateWarningOffset(offsetMs: Long)`. Task 4 adds the `MusicSettings` update functions to this same class/file.

- [ ] **Step 1: Write the failing tests**

```kotlin
package io.github.lespelos.punchtimer.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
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
    ): SettingsRepository =
        SettingsRepository(
            workoutConfigStore = createStore(scope, workoutConfigFile),
            musicSettingsStore = createStore(scope, musicSettingsFile),
        )

    @Test
    fun `workoutConfig defaults match WorkoutService's current hardcoded values`() =
        runBlocking {
            val job = Job()
            val repository =
                createRepository(
                    CoroutineScope(Dispatchers.IO + job),
                    File(tempFolder.root, "workout_config.preferences_pb"),
                    File(tempFolder.root, "music_settings.preferences_pb"),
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
                )

            assertEquals(MusicSettings(), repository.musicSettings.first())
            job.cancelAndJoin()
        }

    @Test
    fun `updateRounds persists across a fresh DataStore instance on the same file`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val job1 = Job()
            createRepository(CoroutineScope(Dispatchers.IO + job1), workoutFile, musicFile).updateRounds(8)
            job1.cancelAndJoin()

            val job2 = Job()
            val reopened = createRepository(CoroutineScope(Dispatchers.IO + job2), workoutFile, musicFile)
            assertEquals(8, reopened.workoutConfig.first().rounds)
            job2.cancelAndJoin()
        }

    @Test
    fun `updateWarningOffset persists across a fresh DataStore instance on the same file`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val job1 = Job()
            createRepository(CoroutineScope(Dispatchers.IO + job1), workoutFile, musicFile).updateWarningOffset(15_000)
            job1.cancelAndJoin()

            val job2 = Job()
            val reopened = createRepository(CoroutineScope(Dispatchers.IO + job2), workoutFile, musicFile)
            assertEquals(15_000L, reopened.workoutConfig.first().warningOffsetMs)
            job2.cancelAndJoin()
        }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.SettingsRepositoryTest"`
Expected: FAIL — compilation error, `SettingsRepository` is unresolved.

- [ ] **Step 3: Write minimal implementation**

```kotlin
package io.github.lespelos.punchtimer.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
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

private val defaultMusicSettings = MusicSettings()

@Singleton
class SettingsRepository
    @Inject
    constructor(
        @WorkoutConfigStore private val workoutConfigStore: DataStore<Preferences>,
        @MusicSettingsStore private val musicSettingsStore: DataStore<Preferences>,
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

        suspend fun updateRounds(rounds: Int) {
            workoutConfigStore.edit { it[roundsKey] = rounds }
        }

        suspend fun updatePrepDuration(durationMs: Long) {
            workoutConfigStore.edit { it[prepDurationKey] = durationMs }
        }

        suspend fun updateWorkDuration(durationMs: Long) {
            workoutConfigStore.edit { it[workDurationKey] = durationMs }
        }

        suspend fun updateRestDuration(durationMs: Long) {
            workoutConfigStore.edit { it[restDurationKey] = durationMs }
        }

        suspend fun updateWarningOffset(offsetMs: Long) {
            workoutConfigStore.edit { it[warningOffsetKey] = offsetMs }
        }
    }
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.SettingsRepositoryTest"`
Expected: PASS (4 tests).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepository.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepositoryTest.kt
git commit -m "feat: add SettingsRepository with WorkoutConfig persistence"
```

---

### Task 4: `SettingsRepository` — `MusicSettings` update functions

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepository.kt`
- Modify: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepositoryTest.kt`

**Interfaces:**
- Consumes: everything from Task 3 (same file, same class, same test helpers).
- Produces: adds `suspend fun updatePauseDuringRest(enabled: Boolean)`, `suspend fun updatePauseDuringWork(enabled: Boolean)`, `suspend fun updateDuckingEnabled(enabled: Boolean)`, `suspend fun updateCueSoundsEnabled(enabled: Boolean)` to `SettingsRepository`. Nothing later in this plan depends on these beyond the tests in this task — #41–#44 are the actual consumers, out of scope here.

- [ ] **Step 1: Write the failing tests**

Add to `SettingsRepositoryTest.kt`, inside the `SettingsRepositoryTest` class (after the existing tests):

```kotlin
    @Test
    fun `updateDuckingEnabled persists across a fresh DataStore instance on the same file`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val job1 = Job()
            createRepository(CoroutineScope(Dispatchers.IO + job1), workoutFile, musicFile).updateDuckingEnabled(false)
            job1.cancelAndJoin()

            val job2 = Job()
            val reopened = createRepository(CoroutineScope(Dispatchers.IO + job2), workoutFile, musicFile)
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
                )

            repository.updatePauseDuringRest(true)
            repository.updatePauseDuringWork(true)

            val settings = repository.musicSettings.first()
            assertEquals(true, settings.pauseDuringRest)
            assertEquals(true, settings.pauseDuringWork)
            job.cancelAndJoin()
        }

    @Test
    fun `every field round-trips together across a fresh set of DataStore instances`() =
        runBlocking {
            val workoutFile = File(tempFolder.root, "workout_config.preferences_pb")
            val musicFile = File(tempFolder.root, "music_settings.preferences_pb")
            val job1 = Job()
            val repository1 = createRepository(CoroutineScope(Dispatchers.IO + job1), workoutFile, musicFile)

            repository1.updateRounds(6)
            repository1.updatePrepDuration(5_000)
            repository1.updateWorkDuration(120_000)
            repository1.updateRestDuration(30_000)
            repository1.updateWarningOffset(15_000)
            repository1.updatePauseDuringRest(false)
            repository1.updatePauseDuringWork(true)
            repository1.updateDuckingEnabled(false)
            repository1.updateCueSoundsEnabled(false)
            job1.cancelAndJoin()

            val job2 = Job()
            val repository2 = createRepository(CoroutineScope(Dispatchers.IO + job2), workoutFile, musicFile)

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
            job2.cancelAndJoin()
        }
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.SettingsRepositoryTest"`
Expected: FAIL — compilation error, `updateDuckingEnabled`/`updatePauseDuringRest`/`updatePauseDuringWork`/`updateCueSoundsEnabled` are unresolved.

- [ ] **Step 3: Write minimal implementation**

Add to the `SettingsRepository` class in `SettingsRepository.kt`, after `updateWarningOffset`:

```kotlin
        suspend fun updatePauseDuringRest(enabled: Boolean) {
            musicSettingsStore.edit { it[pauseDuringRestKey] = enabled }
        }

        suspend fun updatePauseDuringWork(enabled: Boolean) {
            musicSettingsStore.edit { it[pauseDuringWorkKey] = enabled }
        }

        suspend fun updateDuckingEnabled(enabled: Boolean) {
            musicSettingsStore.edit { it[duckingEnabledKey] = enabled }
        }

        suspend fun updateCueSoundsEnabled(enabled: Boolean) {
            musicSettingsStore.edit { it[cueSoundsEnabledKey] = enabled }
        }
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.SettingsRepositoryTest"`
Expected: PASS (7 tests total in this file).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepository.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepositoryTest.kt
git commit -m "feat: add MusicSettings persistence to SettingsRepository"
```

---

### Task 5: Full verification

**Files:** none (verification only).

- [ ] **Step 1: Run the full unit test suite**

Run: `./gradlew testDebugUnitTest`
Expected: BUILD SUCCESSFUL, all tests pass (existing suite + this plan's 9 new tests).

- [ ] **Step 2: Run static analysis**

Run: `./gradlew ktlintCheck detekt`
Expected: BUILD SUCCESSFUL. If ktlint reports formatting violations, run `./gradlew ktlintFormat`, review the diff, and re-run `ktlintCheck`.

- [ ] **Step 3: Confirm the debug APK still assembles**

Run: `./gradlew assembleDebug` (timeout: 600000 ms, per this machine's 2 GB RAM constraint)
Expected: BUILD SUCCESSFUL — confirms the new dependency and Hilt bindings don't break packaging.

- [ ] **Step 4: Commit any formatting fixes**

If Step 2 required `ktlintFormat` changes:

```bash
git add -u
git commit -m "chore: apply ktlint formatting"
```

If no formatting changes were needed, skip this step — there is nothing to commit.
