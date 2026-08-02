# Home / workout setup screen Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace `MainActivity`'s debug harness with a real Home/config screen backed by `SettingsRepository`, plus the app's first Compose navigation graph.

**Architecture:** New `ui/home/` package (`HomeUiState`, `HomeViewModel`, `HomeScreen`) and `ui/navigation/` package (single-destination `NavHost`). `WorkoutService` switches from receiving `WorkoutConfig` via Intent extras to reading it directly from `SettingsRepository`, since the ViewModel now write-throughs every field edit before Start is ever pressed.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), Hilt, `androidx.navigation:navigation-compose`, `androidx.hilt:hilt-navigation-compose`, `androidx.lifecycle:lifecycle-viewmodel-compose`, DataStore (via existing `SettingsRepository`), JUnit4 + `kotlinx-coroutines-test`.

## Global Constraints

- English everywhere: code, comments, docs, commit messages.
- Conventional Commits (`feat:`, `fix:`, `docs:`, …) for every commit in this plan.
- `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug` must pass before each commit — mirrors CI (`.github/workflows/ci.yml`). Every task in this plan is ordered so this command succeeds after each one — no task leaves a dangling reference to a symbol a later task deletes.
- No Robolectric anywhere in this codebase — all new unit tests are plain JVM (real `SettingsRepository` backed by `PreferenceDataStoreFactory` pointed at a `TemporaryFolder` file, matching `SettingsRepositoryTest`'s existing pattern).
- Durations are entered/displayed as raw seconds (`Int`), not `mm:ss`.
- Each field write-throughs to `SettingsRepository` as soon as it holds a valid value; an invalid edit updates the UI's error state but never touches `SettingsRepository`, leaving the last valid persisted value untouched.
- Home is the *only* nav destination this plan adds — no placeholder Timer/Settings/Complete routes.
- First Gradle build this session may need up to 600000 ms — this machine has 4 GB RAM (`CLAUDE.md`).
- Source set is `app/src/main/kotlin/...` / `app/src/test/kotlin/...` (not `java/`).
- Package root: `io.github.lespelos.punchtimer`.

---

### Task 1: `HomeUiState` + `HomeViewModel`

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/home/HomeUiState.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/home/HomeViewModel.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/home/HomeViewModelTest.kt`

**Interfaces:**
- Consumes (existing, `core/data/SettingsRepository.kt`): `val workoutConfig: Flow<WorkoutConfig>`, `suspend fun updateRounds(rounds: Int)`, `suspend fun updatePrepDuration(durationMs: Long)`, `suspend fun updateWorkDuration(durationMs: Long)`, `suspend fun updateRestDuration(durationMs: Long)`. `WorkoutConfig` invariants (`core/timer/WorkoutConfig.kt`): `rounds >= 1`, `prepDurationMs >= 0`, `workDurationMs > 0`, `restDurationMs >= 0`.
- Produces: `HomeUiState` data class; `HomeViewModel` with `val uiState: StateFlow<HomeUiState>` and `fun onRoundsChanged(text: String)` / `fun onPrepChanged(text: String)` / `fun onWorkChanged(text: String)` / `fun onRestChanged(text: String)` — Task 2 (`HomeScreen`) binds directly to these.

- [ ] **Step 1: Add the `lifecycle-viewmodel-compose` dependency**

In `gradle/libs.versions.toml`, add to `[versions]` (after `lifecycleRuntimeKtx = "2.10.0"`):

```toml
lifecycleViewmodelCompose = "2.10.0"
```

Add to `[libraries]` (after `androidx-lifecycle-runtime-ktx = ...`):

```toml
androidx-lifecycle-viewmodel-compose = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-compose", version.ref = "lifecycleViewmodelCompose" }
```

In `app/build.gradle.kts`, add to the `dependencies` block (after `implementation(libs.androidx.lifecycle.runtime.ktx)`):

```kotlin
implementation(libs.androidx.lifecycle.viewmodel.compose)
```

- [ ] **Step 2: Create `HomeUiState`**

```kotlin
package io.github.lespelos.punchtimer.ui.home

data class HomeUiState(
    val roundsText: String = "",
    val prepText: String = "",
    val workText: String = "",
    val restText: String = "",
    val roundsError: Boolean = false,
    val prepError: Boolean = false,
    val workError: Boolean = false,
    val restError: Boolean = false,
) {
    val canStart: Boolean
        get() = !roundsError && !prepError && !workError && !restError
}
```

- [ ] **Step 3: Write the failing `HomeViewModelTest`**

```kotlin
package io.github.lespelos.punchtimer.ui.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var repositoryJob: Job

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        repositoryJob.cancel()
    }

    private fun createStore(
        scope: CoroutineScope,
        file: File,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })

    private fun createRepository(): SettingsRepository {
        repositoryJob = Job()
        val scope = CoroutineScope(Dispatchers.IO + repositoryJob)
        return SettingsRepository(
            workoutConfigStore = createStore(scope, File(tempFolder.root, "workout_config.preferences_pb")),
            musicSettingsStore = createStore(scope, File(tempFolder.root, "music_settings.preferences_pb")),
        )
    }

    @Test
    fun `initial state loads persisted config`() =
        runBlocking {
            val repository = createRepository()
            repository.updateRounds(6)
            repository.updatePrepDuration(5_000)
            repository.updateWorkDuration(120_000)
            repository.updateRestDuration(30_000)

            val viewModel = HomeViewModel(repository)
            val state = viewModel.uiState.first { it.roundsText.isNotEmpty() }

            assertEquals("6", state.roundsText)
            assertEquals("5", state.prepText)
            assertEquals("120", state.workText)
            assertEquals("30", state.restText)
            assertTrue(state.canStart)
        }

    @Test
    fun `valid rounds edit clears error and persists`() =
        runBlocking {
            val repository = createRepository()
            val viewModel = HomeViewModel(repository)
            viewModel.uiState.first { it.roundsText.isNotEmpty() }

            viewModel.onRoundsChanged("5")

            assertEquals("5", viewModel.uiState.value.roundsText)
            assertFalse(viewModel.uiState.value.roundsError)
            assertEquals(5, repository.workoutConfig.first { it.rounds == 5 }.rounds)
        }

    @Test
    fun `non-numeric rounds sets error and does not persist`() =
        runBlocking {
            val repository = createRepository()
            repository.updateRounds(4)
            val viewModel = HomeViewModel(repository)
            viewModel.uiState.first { it.roundsText.isNotEmpty() }

            viewModel.onRoundsChanged("abc")

            assertEquals("abc", viewModel.uiState.value.roundsText)
            assertTrue(viewModel.uiState.value.roundsError)
            assertFalse(viewModel.uiState.value.canStart)
            assertEquals(4, repository.workoutConfig.first().rounds)
        }

    @Test
    fun `rounds of zero sets error and does not persist`() =
        runBlocking {
            val repository = createRepository()
            repository.updateRounds(4)
            val viewModel = HomeViewModel(repository)
            viewModel.uiState.first { it.roundsText.isNotEmpty() }

            viewModel.onRoundsChanged("0")

            assertTrue(viewModel.uiState.value.roundsError)
            assertEquals(4, repository.workoutConfig.first().rounds)
        }

    @Test
    fun `work duration of zero sets error and does not persist`() =
        runBlocking {
            val repository = createRepository()
            repository.updateWorkDuration(180_000)
            val viewModel = HomeViewModel(repository)
            viewModel.uiState.first { it.workText.isNotEmpty() }

            viewModel.onWorkChanged("0")

            assertTrue(viewModel.uiState.value.workError)
            assertFalse(viewModel.uiState.value.canStart)
            assertEquals(180_000L, repository.workoutConfig.first().workDurationMs)
        }

    @Test
    fun `prep and rest accept zero`() =
        runBlocking {
            val repository = createRepository()
            val viewModel = HomeViewModel(repository)
            viewModel.uiState.first { it.prepText.isNotEmpty() }

            viewModel.onPrepChanged("0")
            viewModel.onRestChanged("0")

            assertFalse(viewModel.uiState.value.prepError)
            assertFalse(viewModel.uiState.value.restError)
            assertEquals(0L, repository.workoutConfig.first { it.prepDurationMs == 0L }.prepDurationMs)
            assertEquals(0L, repository.workoutConfig.first { it.restDurationMs == 0L }.restDurationMs)
        }

    @Test
    fun `canStart is false when any single field is invalid`() =
        runBlocking {
            val repository = createRepository()
            val viewModel = HomeViewModel(repository)
            viewModel.uiState.first { it.restText.isNotEmpty() }

            viewModel.onRestChanged("-1")

            assertTrue(viewModel.uiState.value.restError)
            assertFalse(viewModel.uiState.value.canStart)
        }
}
```

- [ ] **Step 4: Run the test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.home.HomeViewModelTest"`
Expected: FAIL — compile error, `HomeViewModel` is unresolved.

- [ ] **Step 5: Implement `HomeViewModel`**

```kotlin
package io.github.lespelos.punchtimer.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val MS_PER_SECOND = 1_000L

@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(HomeUiState())
        val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

        init {
            viewModelScope.launch {
                val config = settingsRepository.workoutConfig.first()
                _uiState.update {
                    it.copy(
                        roundsText = config.rounds.toString(),
                        prepText = (config.prepDurationMs / MS_PER_SECOND).toString(),
                        workText = (config.workDurationMs / MS_PER_SECOND).toString(),
                        restText = (config.restDurationMs / MS_PER_SECOND).toString(),
                    )
                }
            }
        }

        fun onRoundsChanged(text: String) {
            val rounds = text.toIntOrNull()
            val valid = rounds != null && rounds >= 1
            _uiState.update { it.copy(roundsText = text, roundsError = !valid) }
            if (valid) {
                viewModelScope.launch { settingsRepository.updateRounds(rounds!!) }
            }
        }

        fun onPrepChanged(text: String) {
            val durationMs = parseSeconds(text, minInclusive = 0)
            _uiState.update { it.copy(prepText = text, prepError = durationMs == null) }
            if (durationMs != null) {
                viewModelScope.launch { settingsRepository.updatePrepDuration(durationMs) }
            }
        }

        fun onWorkChanged(text: String) {
            val durationMs = parseSeconds(text, minInclusive = 1)
            _uiState.update { it.copy(workText = text, workError = durationMs == null) }
            if (durationMs != null) {
                viewModelScope.launch { settingsRepository.updateWorkDuration(durationMs) }
            }
        }

        fun onRestChanged(text: String) {
            val durationMs = parseSeconds(text, minInclusive = 0)
            _uiState.update { it.copy(restText = text, restError = durationMs == null) }
            if (durationMs != null) {
                viewModelScope.launch { settingsRepository.updateRestDuration(durationMs) }
            }
        }

        private fun parseSeconds(
            text: String,
            minInclusive: Int,
        ): Long? {
            val seconds = text.toIntOrNull() ?: return null
            if (seconds < minInclusive) return null
            return seconds * MS_PER_SECOND
        }
    }
```

- [ ] **Step 6: Run the test to verify it passes**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.home.HomeViewModelTest"`
Expected: PASS, all 7 tests green.

- [ ] **Step 7: Full verification**

Run: `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 8: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts \
  app/src/main/kotlin/io/github/lespelos/punchtimer/ui/home/HomeUiState.kt \
  app/src/main/kotlin/io/github/lespelos/punchtimer/ui/home/HomeViewModel.kt \
  app/src/test/kotlin/io/github/lespelos/punchtimer/ui/home/HomeViewModelTest.kt
git commit -m "feat: add HomeViewModel backed by SettingsRepository (#42)"
```

---

### Task 2: `HomeScreen` composable

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`
- Modify: `app/src/main/res/values/strings.xml`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/home/HomeScreen.kt`

**Interfaces:**
- Consumes: `HomeViewModel` (Task 1) — `uiState: StateFlow<HomeUiState>`, `onRoundsChanged`/`onPrepChanged`/`onWorkChanged`/`onRestChanged(text: String)`. `WorkoutService.ACTION_START` (existing).
- Produces: `@Composable fun HomeScreen(viewModel: HomeViewModel = hiltViewModel())` — Task 3's `PunchTimerNavGraph` calls this with no arguments.

Note: this screen sends `ACTION_START` with **no** Intent extras — `WorkoutService` still reads the old `EXTRA_*`-based config at this point (that switch is Task 4, deliberately ordered last so no intermediate commit ever references a symbol a later task deletes). Until Task 4 lands, starting a workout from this screen runs with `WorkoutService`'s hardcoded extras defaults (1 round / 10s prep / 180s work / 60s rest) rather than your configured values — expected and temporary, not a bug to fix in this task.

- [ ] **Step 1: Add the `hilt-navigation-compose` dependency**

In `gradle/libs.versions.toml`, add to `[versions]`:

```toml
hiltNavigationCompose = "1.4.0"
```

Add to `[libraries]`:

```toml
androidx-hilt-navigation-compose = { group = "androidx.hilt", name = "hilt-navigation-compose", version.ref = "hiltNavigationCompose" }
```

In `app/build.gradle.kts`, add to `dependencies`:

```kotlin
implementation(libs.androidx.hilt.navigation.compose)
```

- [ ] **Step 2: Add Home screen strings**

In `app/src/main/res/values/strings.xml`, add before the closing `</resources>` (leave the existing `debug_*` entries in place for now — Task 3 removes them):

```xml
  <string name="home_label_rounds">Rounds</string>
  <string name="home_label_prep">Prep (s)</string>
  <string name="home_label_work">Work (s)</string>
  <string name="home_label_rest">Rest (s)</string>
  <string name="home_action_start">Start</string>
  <string name="home_error_rounds">Must be at least 1</string>
  <string name="home_error_prep">Must be 0 or greater</string>
  <string name="home_error_work">Must be greater than 0</string>
  <string name="home_error_rest">Must be 0 or greater</string>
```

- [ ] **Step 3: Create `HomeScreen`**

```kotlin
package io.github.lespelos.punchtimer.ui.home

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.service.WorkoutService

@Composable
fun HomeScreen(viewModel: HomeViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val numberKeyboard = KeyboardOptions(keyboardType = KeyboardType.Number)

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = uiState.roundsText,
            onValueChange = viewModel::onRoundsChanged,
            label = { Text(stringResource(R.string.home_label_rounds)) },
            isError = uiState.roundsError,
            supportingText = {
                if (uiState.roundsError) Text(stringResource(R.string.home_error_rounds))
            },
            keyboardOptions = numberKeyboard,
        )
        OutlinedTextField(
            value = uiState.prepText,
            onValueChange = viewModel::onPrepChanged,
            label = { Text(stringResource(R.string.home_label_prep)) },
            isError = uiState.prepError,
            supportingText = {
                if (uiState.prepError) Text(stringResource(R.string.home_error_prep))
            },
            keyboardOptions = numberKeyboard,
        )
        OutlinedTextField(
            value = uiState.workText,
            onValueChange = viewModel::onWorkChanged,
            label = { Text(stringResource(R.string.home_label_work)) },
            isError = uiState.workError,
            supportingText = {
                if (uiState.workError) Text(stringResource(R.string.home_error_work))
            },
            keyboardOptions = numberKeyboard,
        )
        OutlinedTextField(
            value = uiState.restText,
            onValueChange = viewModel::onRestChanged,
            label = { Text(stringResource(R.string.home_label_rest)) },
            isError = uiState.restError,
            supportingText = {
                if (uiState.restError) Text(stringResource(R.string.home_error_rest))
            },
            keyboardOptions = numberKeyboard,
        )

        Button(
            enabled = uiState.canStart,
            onClick = {
                val intent =
                    Intent(context, WorkoutService::class.java).apply {
                        action = WorkoutService.ACTION_START
                    }
                ContextCompat.startForegroundService(context, intent)
            },
        ) {
            Text(stringResource(R.string.home_action_start))
        }
    }
}
```

- [ ] **Step 4: Full verification**

Run: `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL. (`HomeScreen` is not referenced from `MainActivity` yet — that's fine, it compiles standalone. `MainActivity`'s debug harness is untouched and still builds/runs exactly as before.)

- [ ] **Step 5: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/src/main/res/values/strings.xml \
  app/src/main/kotlin/io/github/lespelos/punchtimer/ui/home/HomeScreen.kt
git commit -m "feat: add HomeScreen composable (#42)"
```

---

### Task 3: Navigation graph + `MainActivity` rewrite

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/navigation/PunchTimerNavGraph.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/MainActivity.kt`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
- Consumes: `HomeScreen()` (Task 2).
- Produces: `@Composable fun PunchTimerNavGraph(navController: NavHostController = rememberNavController())`, `const val HOME_ROUTE`.

After this task, `MainActivity` no longer references `WorkoutService.EXTRA_ROUNDS`/`EXTRA_PREP_SECONDS`/`EXTRA_WORK_SECONDS`/`EXTRA_REST_SECONDS` at all (the whole debug harness that used them is deleted) — that's what makes it safe for Task 4 to remove those constants from `WorkoutService` next.

- [ ] **Step 1: Add the `navigation-compose` dependency**

In `gradle/libs.versions.toml`, add to `[versions]`:

```toml
navigationCompose = "2.9.7"
```

Add to `[libraries]`:

```toml
androidx-navigation-compose = { group = "androidx.navigation", name = "navigation-compose", version.ref = "navigationCompose" }
```

In `app/build.gradle.kts`, add to `dependencies`:

```kotlin
implementation(libs.androidx.navigation.compose)
```

- [ ] **Step 2: Create `PunchTimerNavGraph`**

```kotlin
package io.github.lespelos.punchtimer.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.lespelos.punchtimer.ui.home.HomeScreen

const val HOME_ROUTE = "home"

@Composable
fun PunchTimerNavGraph(navController: NavHostController = rememberNavController()) {
    NavHost(navController = navController, startDestination = HOME_ROUTE) {
        composable(HOME_ROUTE) { HomeScreen() }
    }
}
```

- [ ] **Step 3: Rewrite `MainActivity`**

Replace the full contents of `app/src/main/kotlin/io/github/lespelos/punchtimer/MainActivity.kt`:

```kotlin
package io.github.lespelos.punchtimer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
import io.github.lespelos.punchtimer.ui.navigation.PunchTimerNavGraph
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PunchTimerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    PunchTimerNavGraph()
                }
            }
        }
    }
}
```

This deletes `DebugWorkoutScreen`, `debugStateText`, the `WorkoutStateRepository` injection, and the `MS_PER_SECOND` constant that lived in this file — none of it is reachable from the new nav graph. This is also the point where starting a workout from the running app switches from the old debug harness to the real Home screen — but see Task 2's note: it'll still run with `WorkoutService`'s hardcoded defaults, not your configured values, until Task 4.

- [ ] **Step 4: Remove the now-unused debug strings**

In `app/src/main/res/values/strings.xml`, remove these 8 lines (the `home_*` strings added in Task 2 stay):

```xml
  <string name="debug_label_rounds">Rounds</string>
  <string name="debug_label_prep">Prep (s)</string>
  <string name="debug_label_work">Work (s)</string>
  <string name="debug_label_rest">Rest (s)</string>
  <string name="debug_action_start">Start Workout</string>
  <string name="debug_action_pause">Pause</string>
  <string name="debug_action_resume">Resume</string>
  <string name="debug_action_stop">Stop</string>
```

- [ ] **Step 5: Full verification**

Run: `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/src/main/res/values/strings.xml \
  app/src/main/kotlin/io/github/lespelos/punchtimer/ui/navigation/PunchTimerNavGraph.kt \
  app/src/main/kotlin/io/github/lespelos/punchtimer/MainActivity.kt
git commit -m "feat: wire Home screen into a Compose nav graph, remove debug harness (#42)"
```

---

### Task 4: `WorkoutService` reads config from `SettingsRepository`

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutService.kt`

**Interfaces:**
- Consumes (existing): `SettingsRepository.workoutConfig: Flow<WorkoutConfig>`.
- Produces: `WorkoutService.handleStart()` takes no `Intent` argument; `EXTRA_ROUNDS` / `EXTRA_PREP_SECONDS` / `EXTRA_WORK_SECONDS` / `EXTRA_REST_SECONDS` are removed from the companion object. Safe now — Task 3 already deleted `MainActivity`'s only references to them, and `HomeScreen` (Task 2) never sent them in the first place.

No new automated test: this codebase has no existing test coverage for `WorkoutService`'s `onStartCommand`/`handleStart` (it's a `Service`, and the project deliberately avoids Robolectric — see `SettingsRepositoryTest`/`WorkoutStateRepositoryTest`, which test the pure-Kotlin/DataStore layers directly instead). This task is verified by the full build plus your own manual on-device Start per the issue's exit criteria (Task 5, Step 4).

- [ ] **Step 1: Replace the Intent-extras config with a `SettingsRepository` read**

In `app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutService.kt`:

Remove this import:
```kotlin
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
```

Add these imports:
```kotlin
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import kotlinx.coroutines.flow.first
```

Remove the top-of-file constants (no longer used anywhere):
```kotlin
private const val MS_PER_SECOND = 1_000L
private const val DEFAULT_ROUNDS = 1
private const val DEFAULT_PREP_SECONDS = 10
private const val DEFAULT_WORK_SECONDS = 180
private const val DEFAULT_REST_SECONDS = 60
```

Add a new `@Inject` field, next to the existing `repository` field:
```kotlin
@Inject
lateinit var settingsRepository: SettingsRepository
```

Change the `onStartCommand` dispatch from `ACTION_START -> handleStart(intent)` to:
```kotlin
ACTION_START -> handleStart()
```

Replace `handleStart`:
```kotlin
private fun handleStart() {
    serviceScope.launch {
        val config = settingsRepository.workoutConfig.first()
        repository.start(config)
    }
}
```

Remove the four `EXTRA_*` constants from the companion object, leaving:
```kotlin
companion object {
    const val ACTION_START = "io.github.lespelos.punchtimer.action.START"
    const val ACTION_PAUSE = "io.github.lespelos.punchtimer.action.PAUSE"
    const val ACTION_RESUME = "io.github.lespelos.punchtimer.action.RESUME"
    const val ACTION_STOP = "io.github.lespelos.punchtimer.action.STOP"
}
```

- [ ] **Step 2: Full verification**

Run: `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/service/WorkoutService.kt
git commit -m "feat: WorkoutService reads WorkoutConfig from SettingsRepository (#42)"
```

---

### Task 5: Master plan update + final verification

**Files:**
- Modify: `docs/MASTER_PLAN.md`

**Interfaces:** None — documentation only.

- [ ] **Step 1: Add the decision log entry**

In `docs/MASTER_PLAN.md`, add a new row at the end of the `## 7. Decision log` table (after the 2026-08-01 `#41` final-review entry):

```markdown
| 2026-08-02 | Home/config screen design (#42, `docs/superpowers/specs/2026-08-02-home-config-screen-design.md`): first Compose screen/ViewModel/nav graph in the codebase — adds `navigation-compose`, `hilt-navigation-compose`, `lifecycle-viewmodel-compose`. Nav graph has a single Home destination for this issue only (no placeholder Timer route); debug harness deleted outright rather than kept as a stopgap. `WorkoutService.handleStart()` switched from raw Intent-extra config passing to reading `SettingsRepository.workoutConfig` directly, since the ViewModel now write-throughs every field edit — incidentally fixes `warningOffsetMs` silently never reaching the service. Instrumented Compose UI tests deferred (no CI emulator step, dev machine RAM corrected 2GB→4GB but still not a comfortable emulator host); ViewModel gets JVM unit tests only, mirroring `SettingsRepositoryTest`'s real-DataStore-in-`TemporaryFolder` pattern. Durations entered as raw seconds, not `mm:ss`. |
```

Also add this new idea to `## 5. Ideas backlog (unscheduled)` (append as a new bullet):

```markdown
- Instrumented Compose UI test infra (`androidTest` + `createComposeRule`), deferred from #42: no CI emulator step exists and this dev machine's 4GB RAM isn't a comfortable emulator host alongside Gradle/Kotlin daemons — revisit if/when either constraint changes.
```

- [ ] **Step 2: Final full verification**

Run: `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Commit**

```bash
git add docs/MASTER_PLAN.md
git commit -m "docs: record Home/config screen decisions (#42)"
```

- [ ] **Step 4: Manual verification (not automatable — do this yourself, not as an agent step)**

Sideload the debug APK (`app/build/outputs/apk/debug/app-debug.apk`) and confirm the first exit criterion from issue #42: edit the four fields, background or kill the app, relaunch, and confirm the values you entered are still there. Then tap Start and confirm `WorkoutService`'s notification appears with the configured rounds/durations. Do **not** check off the issue's exit criteria checkboxes or close #42 until you've done this yourself.
