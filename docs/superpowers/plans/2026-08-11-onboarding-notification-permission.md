# Onboarding + Notification Permission Flow Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship a 2-page first-run onboarding flow (music-control USP, then a `POST_NOTIFICATIONS` permission ask on API 33+) that never dead-ends a user who skips or denies, plus a way to grant the permission later from the app-wide Settings screen.

**Architecture:** Two new persisted booleans (`hasSeenOnboarding`, `hasRequestedNotificationPermission`) extend #54's existing `app_settings` DataStore via `SettingsRepository`. A new `onboarding` package holds the two page Composables, a host `OnboardingScreen`, and an `OnboardingViewModel` that owns page state and the two persistence writes. `MainActivity` reads `hasSeenOnboarding` as nullable state to choose `PunchTimerNavGraph`'s start destination before first render. `AppSettingsScreen` (from #54) gains a notification-permission row that live-checks OS permission state and either re-launches the OS dialog or deep-links to system settings, using the new `hasRequestedNotificationPermission` flag to tell those two cases apart.

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, AndroidX DataStore (Preferences), AndroidX Activity Result API, AndroidX Navigation Compose, JUnit 4 + kotlinx-coroutines-test.

## Global Constraints

- English everywhere: code, comments, docs, commit messages.
- Conventional Commits (`feat:`, `test:`, `docs:`, …) on every commit.
- `TimerEngine` stays pure Kotlin, timing math uses `elapsedRealtime` deltas, music players only touched through `MusicController` — none of that is touched by this plan, noted only because it's a project-wide rule.
- TDD for engine/logic code (`SettingsRepository`, `OnboardingViewModel`, `AppSettingsViewModel` — all covered by JVM unit tests here). No instrumented Compose UI tests exist anywhere in this project yet (no CI emulator step) — this plan doesn't add the first one; Composable-only changes are verified manually on-device instead, same precedent as #54's language row.
- Run `./gradlew ktlintCheck detekt` after every task before committing; `./gradlew ktlintFormat` auto-fixes style violations.
- `compileSdk = 36`, `minSdk = 26`, `targetSdk = 35` (`app/build.gradle.kts`) — every `Build.VERSION.SDK_INT` gate in this plan is against `minSdk` 26, since `POST_NOTIFICATIONS` is only a runtime permission from API 33 (`Build.VERSION_CODES.TIRAMISU`) onward.
- This machine has 4 GB RAM — do not raise Gradle heap settings in `gradle.properties`. Give first builds a 600000 ms timeout.
- Needs `local.properties` with `sdk.dir` (on this machine: `/opt/android-sdk`).

---

### Task 1: `SettingsRepository` — onboarding + permission-request flags

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepository.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepositoryTest.kt`

**Interfaces:**
- Produces: `SettingsRepository.hasSeenOnboarding: Flow<Boolean>`, `SettingsRepository.hasRequestedNotificationPermission: Flow<Boolean>`, `suspend fun SettingsRepository.markOnboardingSeen()`, `suspend fun SettingsRepository.markNotificationPermissionRequested()` — all consumed by Task 2 (`OnboardingViewModel`), Task 4 (`MainActivity`), and Task 5 (`AppSettingsViewModel`).

- [ ] **Step 1: Write the failing tests**

Add these four test methods to `SettingsRepositoryTest` (inside the existing `class SettingsRepositoryTest { ... }` body, same style as the other `appSettings`-related tests):

```kotlin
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
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.SettingsRepositoryTest"`
Expected: FAIL — `hasSeenOnboarding`, `markOnboardingSeen`, `hasRequestedNotificationPermission`, `markNotificationPermissionRequested` are unresolved references.

- [ ] **Step 3: Implement the two flags in `SettingsRepository.kt`**

Add two new keys next to the existing app-settings keys (after `keepScreenOnEnabledKey`):

```kotlin
private val hasSeenOnboardingKey = booleanPreferencesKey("has_seen_onboarding")
private val hasRequestedNotificationPermissionKey = booleanPreferencesKey("has_requested_notification_permission")
```

Add two new flows next to `appSettings` (after its closing `}`):

```kotlin
        val hasSeenOnboarding: Flow<Boolean> =
            appSettingsStore.data.map { prefs -> prefs[hasSeenOnboardingKey] ?: false }

        val hasRequestedNotificationPermission: Flow<Boolean> =
            appSettingsStore.data.map { prefs -> prefs[hasRequestedNotificationPermissionKey] ?: false }
```

Add two new update functions next to `updateKeepScreenOnEnabled` (at the end of the class body, before the closing brace):

```kotlin
        suspend fun markOnboardingSeen() = updatePreference(appSettingsStore, hasSeenOnboardingKey, true)

        suspend fun markNotificationPermissionRequested() =
            updatePreference(appSettingsStore, hasRequestedNotificationPermissionKey, true)
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.core.data.SettingsRepositoryTest"`
Expected: PASS (all tests, including the pre-existing ones).

- [ ] **Step 5: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS. If ktlint fails on formatting only, run `./gradlew ktlintFormat` then re-run `ktlintCheck`.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepository.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/core/data/SettingsRepositoryTest.kt
git commit -m "feat: add onboarding-seen and notification-permission-requested flags to SettingsRepository"
```

---

### Task 2: `OnboardingViewModel` — page state and persistence

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/onboarding/OnboardingUiState.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/onboarding/OnboardingViewModel.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/onboarding/OnboardingViewModelTest.kt`

**Interfaces:**
- Consumes: `SettingsRepository.hasSeenOnboarding`, `SettingsRepository.hasRequestedNotificationPermission`, `SettingsRepository.markOnboardingSeen()`, `SettingsRepository.markNotificationPermissionRequested()` (Task 1).
- Produces: `OnboardingPage` enum (`USP`, `PERMISSION`), `OnboardingUiState(val page: OnboardingPage)`, `OnboardingViewModel.uiState: StateFlow<OnboardingUiState>`, `OnboardingViewModel.onNextFromUspPage()`, `OnboardingViewModel.onNotificationPermissionRequested()`, `OnboardingViewModel.onOnboardingComplete(onDone: () -> Unit)` — all consumed by Task 3's Composables.

- [ ] **Step 1: Write the failing tests**

Create `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/onboarding/OnboardingViewModelTest.kt`:

```kotlin
package io.github.lespelos.punchtimer.ui.onboarding

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {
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
    fun `starts on the USP page`() =
        runTest(testDispatcher) {
            val viewModel = OnboardingViewModel(createRepository())
            assertEquals(OnboardingPage.USP, viewModel.uiState.value.page)
        }

    @Test
    fun `onNextFromUspPage moves to the permission page`() =
        runTest(testDispatcher) {
            val viewModel = OnboardingViewModel(createRepository())
            viewModel.onNextFromUspPage()
            assertEquals(OnboardingPage.PERMISSION, viewModel.uiState.value.page)
        }

    @Test
    fun `onNotificationPermissionRequested persists the flag`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = OnboardingViewModel(repository)

            viewModel.onNotificationPermissionRequested()

            assertTrue(repository.hasRequestedNotificationPermission.first())
        }

    @Test
    fun `onOnboardingComplete marks onboarding seen and invokes the callback`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = OnboardingViewModel(repository)
            var callbackInvoked = false

            viewModel.onOnboardingComplete { callbackInvoked = true }

            assertTrue(repository.hasSeenOnboarding.first())
            assertTrue(callbackInvoked)
        }

    @Test
    fun `onOnboardingComplete marks onboarding seen even from the USP page`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = OnboardingViewModel(repository)

            viewModel.onOnboardingComplete {}

            assertEquals(OnboardingPage.USP, viewModel.uiState.value.page)
            assertTrue(repository.hasSeenOnboarding.first())
        }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.onboarding.OnboardingViewModelTest"`
Expected: FAIL to compile — `OnboardingViewModel`, `OnboardingPage` don't exist yet.

- [ ] **Step 3: Create `OnboardingUiState.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.onboarding

enum class OnboardingPage { USP, PERMISSION }

data class OnboardingUiState(
    val page: OnboardingPage = OnboardingPage.USP,
)
```

- [ ] **Step 4: Create `OnboardingViewModel.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(OnboardingUiState())
        val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

        fun onNextFromUspPage() {
            _uiState.update { it.copy(page = OnboardingPage.PERMISSION) }
        }

        fun onNotificationPermissionRequested() {
            viewModelScope.launch { settingsRepository.markNotificationPermissionRequested() }
        }

        fun onOnboardingComplete(onDone: () -> Unit) {
            viewModelScope.launch {
                settingsRepository.markOnboardingSeen()
                onDone()
            }
        }
    }
```

- [ ] **Step 5: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.onboarding.OnboardingViewModelTest"`
Expected: PASS.

- [ ] **Step 6: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS (or `ktlintFormat` then re-check).

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/onboarding/OnboardingUiState.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/onboarding/OnboardingViewModel.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/ui/onboarding/OnboardingViewModelTest.kt
git commit -m "feat: add OnboardingViewModel with page state and completion persistence"
```

---

### Task 3: Onboarding screens (USP page, permission page, host)

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/onboarding/OnboardingUspPage.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/onboarding/OnboardingPermissionPage.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/onboarding/OnboardingScreen.kt`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
- Consumes: `OnboardingViewModel`, `OnboardingPage` (Task 2).
- Produces: `@Composable fun OnboardingScreen(onOnboardingComplete: () -> Unit, viewModel: OnboardingViewModel = hiltViewModel())` — consumed by Task 4's nav graph.

No unit tests in this task — Compose UI code with no fake seam for the OS permission dialog, same standing deferral as every other screen in this project (no instrumented-test/CI-emulator step exists; see `AppSettingsScreen.kt`, which likewise has no corresponding UI test file). Verified manually on-device as part of this issue's exit criteria.

- [ ] **Step 1: Add onboarding strings**

Add these lines to `app/src/main/res/values/strings.xml`, just before the closing `</resources>` tag:

```xml
  <string name="onboarding_usp_title">We handle your music</string>
  <string name="onboarding_usp_body">PunchTimer automatically pauses and resumes your music between rounds, and ducks the volume for audio cues — so you never have to touch your player mid-workout.</string>
  <string name="onboarding_action_next">Next</string>
  <string name="onboarding_action_skip">Skip</string>
  <string name="onboarding_permission_title">Stay on track</string>
  <string name="onboarding_permission_body">Allow notifications to see your workout’s live status — round, phase, and time remaining — right from your lock screen.</string>
  <string name="onboarding_action_enable_notifications">Enable notifications</string>
  <string name="onboarding_action_not_now">Not now</string>
```

- [ ] **Step 2: Create `OnboardingUspPage.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.lespelos.punchtimer.R

@Composable
fun OnboardingUspPage(
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    Scaffold { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onSkip, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.onboarding_action_skip))
            }
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.onboarding_usp_title), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.onboarding_usp_body), style = MaterialTheme.typography.bodyLarge)
            }
            Button(onClick = onNext, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.onboarding_action_next))
            }
        }
    }
}
```

- [ ] **Step 3: Create `OnboardingPermissionPage.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.onboarding

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.lespelos.punchtimer.R

@Composable
fun OnboardingPermissionPage(
    onPermissionRequested: () -> Unit,
    onComplete: () -> Unit,
) {
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            onComplete()
        }

    Scaffold { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    stringResource(R.string.onboarding_permission_title),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(stringResource(R.string.onboarding_permission_body), style = MaterialTheme.typography.bodyLarge)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        onPermissionRequested()
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.onboarding_action_enable_notifications))
                }
                TextButton(onClick = onComplete, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.onboarding_action_not_now))
                }
            }
        }
    }
}
```

- [ ] **Step 4: Create `OnboardingScreen.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.onboarding

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel

@Composable
fun OnboardingScreen(
    onOnboardingComplete: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val skipPermissionPage = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU

    when (uiState.page) {
        OnboardingPage.USP -> {
            val advance: () -> Unit =
                if (skipPermissionPage) {
                    { viewModel.onOnboardingComplete(onOnboardingComplete) }
                } else {
                    viewModel::onNextFromUspPage
                }
            OnboardingUspPage(onNext = advance, onSkip = advance)
        }
        OnboardingPage.PERMISSION -> {
            OnboardingPermissionPage(
                onPermissionRequested = viewModel::onNotificationPermissionRequested,
                onComplete = { viewModel.onOnboardingComplete(onOnboardingComplete) },
            )
        }
    }
}
```

- [ ] **Step 5: Build to verify it compiles**

Run: `./gradlew assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS (or `ktlintFormat` then re-check).

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/onboarding/OnboardingUspPage.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/onboarding/OnboardingPermissionPage.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/onboarding/OnboardingScreen.kt \
        app/src/main/res/values/strings.xml
git commit -m "feat: add onboarding USP and notification-permission pages"
```

---

### Task 4: Wire onboarding into the nav graph and app start

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/navigation/PunchTimerNavGraph.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/MainActivity.kt`

**Interfaces:**
- Consumes: `OnboardingScreen` (Task 3), `SettingsRepository.hasSeenOnboarding` (Task 1).
- Produces: `ONBOARDING_ROUTE` constant, `PunchTimerNavGraph(navController, startDestination)` — the `startDestination` parameter is new and defaults to `HOME_ROUTE`, so no other call site changes.

No unit tests — no nav-graph or `MainActivity` test file exists anywhere in this project to extend (verified: no test file references `PunchTimerNavGraph` or `MainActivity`). Verified manually on-device: fresh install shows onboarding, subsequent launches go straight to Home.

- [ ] **Step 1: Add the onboarding route and thread `startDestination` through `PunchTimerNavGraph.kt`**

Replace the top of the file (constants and function signature) — the existing content is:

```kotlin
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
```

Replace it with:

```kotlin
import io.github.lespelos.punchtimer.ui.home.HomeScreen
import io.github.lespelos.punchtimer.ui.onboarding.OnboardingScreen
import io.github.lespelos.punchtimer.ui.settings.AppSettingsScreen
import io.github.lespelos.punchtimer.ui.settings.MusicSettingsScreen
import io.github.lespelos.punchtimer.ui.settings.SettingsHubScreen
import io.github.lespelos.punchtimer.ui.timer.TimerCompleteScreen
import io.github.lespelos.punchtimer.ui.timer.TimerScreen

const val HOME_ROUTE = "home"
const val ONBOARDING_ROUTE = "onboarding"
const val TIMER_ROUTE = "timer"
const val TIMER_COMPLETE_ROUTE = "timer_complete"
const val SETTINGS_HUB_ROUTE = "settings_hub"
const val MUSIC_SETTINGS_ROUTE = "settings/music"
const val APP_SETTINGS_ROUTE = "settings/app"

@Composable
fun PunchTimerNavGraph(
    navController: NavHostController = rememberNavController(),
    startDestination: String = HOME_ROUTE,
) {
    NavHost(navController = navController, startDestination = startDestination) {
        composable(ONBOARDING_ROUTE) {
            OnboardingScreen(
                onOnboardingComplete = {
                    navController.navigate(HOME_ROUTE) {
                        popUpTo(ONBOARDING_ROUTE) { inclusive = true }
                    }
                },
            )
        }
```

- [ ] **Step 2: Update `MainActivity.kt` to gate the start destination**

Current content:

```kotlin
package io.github.lespelos.punchtimer

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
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
class MainActivity : AppCompatActivity() {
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

Replace it with:

```kotlin
package io.github.lespelos.punchtimer

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
import io.github.lespelos.punchtimer.core.data.AppSettings
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.ui.navigation.HOME_ROUTE
import io.github.lespelos.punchtimer.ui.navigation.ONBOARDING_ROUTE
import io.github.lespelos.punchtimer.ui.navigation.PunchTimerNavGraph
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject
    lateinit var settingsRepository: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val appSettings by settingsRepository.appSettings.collectAsState(initial = AppSettings())
            val hasSeenOnboarding by settingsRepository.hasSeenOnboarding.collectAsState(initial = null)
            PunchTimerTheme(theme = appSettings.theme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    hasSeenOnboarding?.let { seen ->
                        PunchTimerNavGraph(startDestination = if (seen) HOME_ROUTE else ONBOARDING_ROUTE)
                    }
                }
            }
        }
    }
}
```

The `hasSeenOnboarding?.let { ... }` guard is why `initial = null` matters here — unlike `appSettings` (which has a safe default), rendering `PunchTimerNavGraph` before the real value arrives would either flash Home before redirecting, or show onboarding on every launch. Nothing renders inside `Surface` until the first real DataStore emission arrives, which is fast enough (same-process, already-warm DataStore) not to need a placeholder/splash composable.

- [ ] **Step 3: Build to verify it compiles**

Run: `./gradlew assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Run the full unit test suite to confirm nothing else broke**

Run: `./gradlew testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS (or `ktlintFormat` then re-check).

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/navigation/PunchTimerNavGraph.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/MainActivity.kt
git commit -m "feat: gate app start destination on hasSeenOnboarding"
```

- [ ] **Step 7: Manual device verification**

Install the debug APK on a real device (or emulator) that has never run PunchTimer before (uninstall first if it's already installed): `adb uninstall io.github.lespelos.punchtimer; ./gradlew installDebug`. Confirm:
1. The USP page appears first, `Skip` and `Next` both lead to the permission page (on API 33+ devices) or straight to Home (below API 33).
2. On the permission page, `Enable notifications` triggers the real OS dialog; `Not now` and the OS dialog's own Deny both proceed straight to Home.
3. Force-stop and relaunch the app — it now opens straight to Home, no onboarding.

---

### Task 5: `AppSettingsViewModel` — track `hasRequestedNotificationPermission`

**Files:**
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsUiState.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsViewModel.kt`
- Test: `app/src/test/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsViewModelTest.kt`

**Interfaces:**
- Consumes: `SettingsRepository.hasRequestedNotificationPermission`, `SettingsRepository.markNotificationPermissionRequested()` (Task 1).
- Produces: `AppSettingsUiState.hasRequestedNotificationPermission: Boolean`, `AppSettingsViewModel.onNotificationPermissionRequested()` — consumed by Task 6's `AppSettingsScreen`.

- [ ] **Step 1: Write the failing tests**

Add these two test methods to `AppSettingsViewModelTest` (inside the existing class body):

```kotlin
    @Test
    fun `initial state loads hasRequestedNotificationPermission`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            repository.markNotificationPermissionRequested()

            val viewModel = AppSettingsViewModel(repository)
            val state = viewModel.uiState.first { it.isLoaded }

            assertEquals(true, state.hasRequestedNotificationPermission)
        }

    @Test
    fun `onNotificationPermissionRequested updates state and persists`() =
        runTest(testDispatcher) {
            val repository = createRepository()
            val viewModel = AppSettingsViewModel(repository)
            viewModel.uiState.first { it.isLoaded }

            viewModel.onNotificationPermissionRequested()

            assertEquals(true, viewModel.uiState.value.hasRequestedNotificationPermission)
            assertEquals(true, repository.hasRequestedNotificationPermission.first())
        }
```

Add `import org.junit.Assert.assertEquals` is already present in this file; no new imports needed for these two tests.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.settings.AppSettingsViewModelTest"`
Expected: FAIL to compile — `hasRequestedNotificationPermission` and `onNotificationPermissionRequested` don't exist yet.

- [ ] **Step 3: Extend `AppSettingsUiState.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.settings

import io.github.lespelos.punchtimer.core.data.AppTheme

data class AppSettingsUiState(
    val theme: AppTheme = AppTheme.SYSTEM,
    val hapticsEnabled: Boolean = true,
    val keepScreenOnEnabled: Boolean = true,
    val hasRequestedNotificationPermission: Boolean = false,
    val isLoaded: Boolean = false,
)
```

- [ ] **Step 4: Extend `AppSettingsViewModel.kt`**

Replace the `init` block's body and add a new method — the existing `init` block:

```kotlin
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
```

becomes:

```kotlin
        init {
            viewModelScope.launch {
                val app = settingsRepository.appSettings.first()
                val hasRequestedNotificationPermission = settingsRepository.hasRequestedNotificationPermission.first()
                _uiState.update {
                    it.copy(
                        theme = app.theme,
                        hapticsEnabled = app.hapticsEnabled,
                        keepScreenOnEnabled = app.keepScreenOnEnabled,
                        hasRequestedNotificationPermission = hasRequestedNotificationPermission,
                        isLoaded = true,
                    )
                }
            }
        }
```

Add a new method after `onKeepScreenOnChanged` (before the class's closing brace):

```kotlin
        fun onNotificationPermissionRequested() {
            _uiState.update { it.copy(hasRequestedNotificationPermission = true) }
            viewModelScope.launch { settingsRepository.markNotificationPermissionRequested() }
        }
```

- [ ] **Step 5: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.ui.settings.AppSettingsViewModelTest"`
Expected: PASS (all tests, including the pre-existing ones).

- [ ] **Step 6: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS (or `ktlintFormat` then re-check).

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsUiState.kt \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsViewModel.kt \
        app/src/test/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsViewModelTest.kt
git commit -m "feat: track hasRequestedNotificationPermission in AppSettingsViewModel"
```

---

### Task 6: Notification-permission row in `AppSettingsScreen`

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsScreen.kt`
- Modify: `app/src/main/res/values/strings.xml`

**Interfaces:**
- Consumes: `AppSettingsUiState.hasRequestedNotificationPermission`, `AppSettingsViewModel.onNotificationPermissionRequested()` (Task 5).

No unit test — this is Compose UI reading live OS permission state (`ContextCompat.checkSelfPermission`, `ActivityCompat.shouldShowRequestPermissionRationale`) with no fake seam, same standing deferral as the rest of `AppSettingsScreen.kt` (its theme/language/haptics/screen-on rows have no UI test file either — only the ViewModel is unit-tested). Verified manually on-device.

- [ ] **Step 1: Add the `lifecycle-runtime-compose` dependency**

This is needed for `LocalLifecycleOwner` + `LifecycleEventEffect`, to re-check the OS permission state when the user returns to this screen from the system permission dialog or system app settings (neither triggers a normal recomposition on its own).

In `gradle/libs.versions.toml`, add a new library entry right after `androidx-lifecycle-viewmodel-compose` (reusing the existing `lifecycleRuntimeKtx` version ref — lifecycle artifacts version together):

```toml
androidx-lifecycle-runtime-compose = { group = "androidx.lifecycle", name = "lifecycle-runtime-compose", version.ref = "lifecycleRuntimeKtx" }
```

In `app/build.gradle.kts`, add the implementation line right after `implementation(libs.androidx.lifecycle.viewmodel.compose)`:

```kotlin
    implementation(libs.androidx.lifecycle.runtime.compose)
```

- [ ] **Step 2: Add the notification-permission strings**

Add these lines to `app/src/main/res/values/strings.xml`, just before the closing `</resources>` tag:

```xml
  <string name="app_settings_label_notifications">Workout notifications</string>
  <string name="app_settings_notifications_granted">Granted</string>
  <string name="app_settings_notifications_denied">Denied — tap to enable</string>
```

- [ ] **Step 3: Thread the new state and callback from `AppSettingsScreen` down to `AppSettingsBody`**

The current `AppSettingsScreen` function:

```kotlin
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
```

becomes:

```kotlin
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
        onNotificationPermissionRequested = viewModel::onNotificationPermissionRequested,
    )
}
```

The current `AppSettingsScreenContent` function:

```kotlin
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
```

becomes:

```kotlin
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsScreenContent(
    uiState: AppSettingsUiState,
    onBack: () -> Unit,
    onThemeChanged: (AppTheme) -> Unit,
    onHapticsChanged: (Boolean) -> Unit,
    onKeepScreenOnChanged: (Boolean) -> Unit,
    onNotificationPermissionRequested: () -> Unit,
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
            onNotificationPermissionRequested = onNotificationPermissionRequested,
        )
    }
}
```

- [ ] **Step 4: Add the row to `AppSettingsBody` and the new `NotificationPermissionRow` composable**

The current `AppSettingsBody` function signature and its final two rows:

```kotlin
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod") // Theme row, language row, and two switch rows are all needed
private fun AppSettingsBody(
    innerPadding: PaddingValues,
    uiState: AppSettingsUiState,
    onThemeChanged: (AppTheme) -> Unit,
    onHapticsChanged: (Boolean) -> Unit,
    onKeepScreenOnChanged: (Boolean) -> Unit,
) {
```

...

```kotlin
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

Replace the signature with:

```kotlin
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod") // Theme row, language row, two switch rows, and the notification row are all needed
private fun AppSettingsBody(
    innerPadding: PaddingValues,
    uiState: AppSettingsUiState,
    onThemeChanged: (AppTheme) -> Unit,
    onHapticsChanged: (Boolean) -> Unit,
    onKeepScreenOnChanged: (Boolean) -> Unit,
    onNotificationPermissionRequested: () -> Unit,
) {
```

Replace the closing rows block with:

```kotlin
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            NotificationPermissionRow(
                hasRequestedBefore = uiState.hasRequestedNotificationPermission,
                onPermissionRequested = onNotificationPermissionRequested,
            )
        }
    }
}

@Composable
private fun NotificationPermissionRow(
    hasRequestedBefore: Boolean,
    onPermissionRequested: () -> Unit,
) {
    val context = LocalContext.current
    fun checkGranted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    var isGranted by remember { mutableStateOf(checkGranted()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME, lifecycleOwner) {
        isGranted = checkGranted()
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            isGranted = granted
        }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.app_settings_label_notifications))
        if (isGranted) {
            Text(stringResource(R.string.app_settings_notifications_granted))
        } else {
            TextButton(onClick = {
                val activity = context as Activity
                val canShowRationale =
                    ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
                if (!hasRequestedBefore || canShowRationale) {
                    onPermissionRequested()
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null),
                        ),
                    )
                }
            }) {
                Text(stringResource(R.string.app_settings_notifications_denied))
            }
        }
    }
}
```

- [ ] **Step 5: Add the new imports**

Add these imports to `AppSettingsScreen.kt`, alongside the existing ones (keep the existing block's alphabetical-ish grouping by adding each to its matching prefix group):

```kotlin
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
```

(`android.app.Activity` was already imported for the language row's `LocalContext.current as Activity` cast; `androidx.compose.runtime.mutableStateOf`/`remember` and `androidx.compose.foundation.layout.Row` are also already imported for the existing language `SingleChoiceSegmentedButtonRow`/language state — check the existing import list first and only add what's actually missing.)

- [ ] **Step 6: Build to verify it compiles**

Run: `./gradlew assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Run the full unit test suite to confirm nothing else broke**

Run: `./gradlew testDebugUnitTest`
Expected: PASS.

- [ ] **Step 8: Lint**

Run: `./gradlew ktlintCheck detekt`
Expected: PASS (or `ktlintFormat` then re-check).

- [ ] **Step 9: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts \
        app/src/main/kotlin/io/github/lespelos/punchtimer/ui/settings/AppSettingsScreen.kt \
        app/src/main/res/values/strings.xml
git commit -m "feat: add notification-permission row to AppSettingsScreen"
```

- [ ] **Step 10: Manual device verification**

On a real device running API 33+:
1. Deny the notification permission during onboarding (or via `Not now`). Open Settings → App settings — the row shows "Denied — tap to enable". Tap it: the OS dialog reappears. Deny it again.
2. Tap the row again: this time (permanently denied) it deep-links to the system app-info screen instead of showing the OS dialog. Grant the permission there, return to the app — the row now shows "Granted" without needing to leave and re-enter the screen twice (the `ON_RESUME` refresh should catch it on return).
3. On a device below API 33 (or an emulator image on API < 33), confirm the row doesn't appear in Settings at all.

---

### Task 7: Update `MASTER_PLAN.md` decision log

**Files:**
- Modify: `docs/MASTER_PLAN.md`

This is required by the project's update protocol: any scope/architecture decision gets a dated decision-log entry in the same PR as the work. The exact entry text was already drafted during brainstorming — see the design spec's own "Decision log entry" section.

- [ ] **Step 1: Add the decision log entry**

Open `docs/MASTER_PLAN.md`, find the decision log section (the dated-entry table/list that already has the 2026-08-06 entry about #54 and the Phase 4 decomposition), and add a new entry dated 2026-08-11:

```markdown
| 2026-08-11 | Onboarding + notification permission design (#55, `docs/superpowers/specs/2026-08-11-onboarding-notification-permission-design.md`): 2-page onboarding (USP pitch, then permission ask on API 33+ only) gated by a new `hasSeenOnboarding` flag in #54's `app_settings` DataStore; `MainActivity` reads it as nullable state before choosing `PunchTimerNavGraph`'s start destination, to avoid a Home flash before redirecting. A second flag, `hasRequestedNotificationPermission`, is set the moment the OS dialog is ever triggered (onboarding or Settings) — needed because Android's `shouldShowRequestPermissionRationale()` can't otherwise distinguish "never asked" from "permanently denied." Scope grew during design review to add a notification-permission row to #54's `AppSettingsScreen` (API 33+ only), so a user who skips or denies during onboarding isn't dead-ended — it re-launches the OS dialog when still possible, otherwise deep-links to system app settings. |
```

Match the exact table row / list-item formatting of the surrounding entries (check the file for whether it's a Markdown table or a bulleted list before pasting this in).

- [ ] **Step 2: Update the "Current phase" line**

Find the line near the top of `docs/MASTER_PLAN.md`:

```markdown
**Current phase: Phase 4 — Robustness & polish** _(epic #4 decomposed into 5 sub-issues; #54 app-wide settings done and device-verified, exit criteria checked; #55 onboarding + notification permission next)_
_Last updated: 2026-08-11_
```

Update it to reflect #55 now being implemented (leave "device-verified, exit criteria checked" for #55 itself unchecked until manual device verification actually happens post-merge — same pattern #54 followed):

```markdown
**Current phase: Phase 4 — Robustness & polish** _(epic #4 decomposed into 5 sub-issues; #54 and #55 implemented; #55 pending device verification before its exit criteria are checked; #56 audio focus loss handling next)_
_Last updated: 2026-08-11_
```

(If the actual date this step runs is later than 2026-08-11, use that day's date instead, both in the decision log entry and the "Last updated" line.)

- [ ] **Step 3: Commit**

```bash
git add docs/MASTER_PLAN.md
git commit -m "docs: record #55 onboarding + notification permission design decision"
```

---

## After all tasks: PR

Open a PR from this branch (`featt-4.2`) to `main` with `Closes #55` in the description, so the issue auto-closes on merge — same as #54. Leave #55's exit-criteria checkboxes in the GitHub issue unchecked until the manual device verification in Task 4 Step 7 and Task 6 Step 10 has actually happened on a real device; check them off (and confirm via an issue comment, same pattern as #54) once that's done.
