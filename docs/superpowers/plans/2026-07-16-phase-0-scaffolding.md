# Phase 0 — Scaffolding & CI Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A buildable hello-world Compose Android app with the full toolchain (Kotlin, Compose, Hilt, version catalog, Detekt, ktlint) and a green GitHub Actions CI pipeline producing a debug APK artifact.

**Architecture:** Single Gradle module `:app`, package-per-feature under `io.github.lespelos.punchtimer` (see `docs/MASTER_PLAN.md` §3). This phase only scaffolds; the sole production code is `MainActivity` + theme + one pure-Kotlin utility (`formatDuration`) that seeds the `core/timer` package and proves the unit-test wiring.

**Tech Stack:** Kotlin 2.0.21 · AGP 8.7.3 · Gradle 8.10.2 · Compose BOM 2024.12.01 (Material 3) · Hilt 2.52 via KSP 2.0.21-1.0.27 · Detekt 1.23.7 · ktlint (jlleitschuh plugin 12.1.2) · JUnit 4 · GitHub Actions.

## Global Constraints

- Application ID / namespace: `io.github.lespelos.punchtimer` (decision log 2026-07-16 — never change after Play publication).
- minSdk 26, targetSdk 35, compileSdk 35. Java/Kotlin target 17 (local JDK is 21; cross-compiles fine).
- Android SDK is at `/opt/android-sdk` (platform android-35 and build-tools 35.0.0 already installed, licenses accepted). `local.properties` points there and is **never committed**.
- This machine has **2 GB RAM**: Gradle heap must stay ≤1536m, max 2 workers. First builds download dependencies — give Gradle commands a 600000 ms timeout.
- English everywhere; Conventional Commits; all work on branch `phase-0-scaffolding`, merged to `main` via PR with green CI (repo: `lespelos/punch-timer`).
- Kotlin sources live in `src/{main,test}/kotlin/…` (AGP picks this up by default).
- Update `docs/MASTER_PLAN.md` and `CLAUDE.md` in the same PR (master-plan update protocol).

---

### Task 1: Branch and repository hygiene files

**Files:**
- Create: `.gitignore`
- Create: `.editorconfig`
- Create: `local.properties` (NOT committed — gitignored)

**Interfaces:**
- Produces: branch `phase-0-scaffolding` for all subsequent tasks; `.editorconfig` consumed by ktlint in Task 5; `local.properties` consumed by every Gradle invocation from Task 2 on.

- [ ] **Step 1: Create the working branch**

```bash
cd /root/punch-timer
git checkout -b phase-0-scaffolding
```

- [ ] **Step 2: Write `.gitignore`**

```gitignore
*.iml
.gradle/
build/
local.properties
.idea/
.DS_Store
captures/
.externalNativeBuild/
.cxx/
*.keystore
*.jks
```

- [ ] **Step 3: Write `.editorconfig`**

```editorconfig
root = true

[*]
charset = utf-8
end_of_line = lf
indent_size = 4
indent_style = space
insert_final_newline = true
max_line_length = 120

[*.{kt,kts}]
ktlint_code_style = ktlint_official
ktlint_function_naming_ignore_when_annotated_with = Composable

[*.{yml,yaml,xml,toml}]
indent_size = 2
```

(The `ktlint_function_naming_ignore_when_annotated_with = Composable` line is required: Compose functions are PascalCase, which the ktlint function-naming rule would otherwise reject.)

- [ ] **Step 4: Write `local.properties`** (stays local, gitignored)

```properties
sdk.dir=/opt/android-sdk
```

- [ ] **Step 5: Verify local.properties is ignored, then commit**

```bash
git status --short
```
Expected: `.gitignore` and `.editorconfig` listed as untracked; `local.properties` NOT listed.

```bash
git add .gitignore .editorconfig
git commit -m "chore: add gitignore and editorconfig"
```

---

### Task 2: Gradle skeleton with version catalog and wrapper

**Files:**
- Create: `gradle/libs.versions.toml`
- Create: `settings.gradle.kts`
- Create: `build.gradle.kts` (root)
- Create: `gradle.properties`
- Create: `gradlew`, `gradlew.bat`, `gradle/wrapper/*` (generated)

**Interfaces:**
- Consumes: `local.properties` from Task 1.
- Produces: version catalog aliases used verbatim by Task 3 (`libs.plugins.android.application`, `libs.plugins.kotlin.android`, `libs.plugins.kotlin.compose`, `libs.plugins.ksp`, `libs.plugins.hilt`, `libs.androidx.*`, `libs.hilt.*`, `libs.junit`) and Task 5 (`libs.plugins.detekt`, `libs.plugins.ktlint`); `./gradlew` wrapper used by every later task and by CI.

- [ ] **Step 1: Write `gradle/libs.versions.toml`**

```toml
[versions]
agp = "8.7.3"
kotlin = "2.0.21"
ksp = "2.0.21-1.0.27"
hilt = "2.52"
composeBom = "2024.12.01"
activityCompose = "1.9.3"
coreKtx = "1.15.0"
lifecycleRuntimeKtx = "2.8.7"
junit = "4.13.2"
detekt = "1.23.7"
ktlintPlugin = "12.1.2"

[libraries]
androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
androidx-lifecycle-runtime-ktx = { group = "androidx.lifecycle", name = "lifecycle-runtime-ktx", version.ref = "lifecycleRuntimeKtx" }
androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
androidx-compose-ui = { group = "androidx.compose.ui", name = "ui" }
androidx-compose-material3 = { group = "androidx.compose.material3", name = "material3" }
androidx-compose-ui-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
androidx-compose-ui-tooling = { group = "androidx.compose.ui", name = "ui-tooling" }
hilt-android = { group = "com.google.dagger", name = "hilt-android", version.ref = "hilt" }
hilt-compiler = { group = "com.google.dagger", name = "hilt-android-compiler", version.ref = "hilt" }
junit = { group = "junit", name = "junit", version.ref = "junit" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
hilt = { id = "com.google.dagger.hilt.android", version.ref = "hilt" }
detekt = { id = "io.gitlab.arturbosch.detekt", version.ref = "detekt" }
ktlint = { id = "org.jlleitschuh.gradle.ktlint", version.ref = "ktlintPlugin" }
```

- [ ] **Step 2: Write `settings.gradle.kts`**

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "punch-timer"
include(":app")
```

- [ ] **Step 3: Write root `build.gradle.kts`**

```kotlin
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}
```

- [ ] **Step 4: Write `gradle.properties`** (heap limits are for this 2 GB machine — do not raise)

```properties
org.gradle.jvmargs=-Xmx1536m -XX:MaxMetaspaceSize=384m -Dfile.encoding=UTF-8
org.gradle.workers.max=2
org.gradle.caching=true
android.useAndroidX=true
android.nonTransitiveRClass=true
kotlin.code.style=official
```

- [ ] **Step 5: Create a placeholder app module so Gradle can sync**

`settings.gradle.kts` includes `:app`, which needs at least a directory + build file. Write a minimal placeholder `app/build.gradle.kts` (Task 3 replaces it):

```kotlin
// Placeholder — replaced by the real Android config in the next task.
```

```bash
mkdir -p /root/punch-timer/app
```

- [ ] **Step 6: Generate the wrapper with the system Gradle (8.10.2 is installed)**

```bash
cd /root/punch-timer && gradle wrapper --gradle-version 8.10.2 2>&1 | tail -5
```
Expected: `BUILD SUCCESSFUL`. Creates `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties`.

- [ ] **Step 7: Verify the wrapper works**

```bash
cd /root/punch-timer && ./gradlew help 2>&1 | tail -5
```
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 8: Commit** (the wrapper jar is intentionally committed — standard Gradle practice)

```bash
git add gradle/ settings.gradle.kts build.gradle.kts gradle.properties gradlew gradlew.bat app/build.gradle.kts
git commit -m "chore: add gradle skeleton with version catalog and wrapper"
```

---

### Task 3: Hello-world Compose app module with Hilt

**Files:**
- Modify: `app/build.gradle.kts` (replace placeholder entirely)
- Create: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/PunchTimerApp.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/MainActivity.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/ui/theme/Theme.kt`
- Create: `app/src/main/res/values/strings.xml`
- Create: `app/src/main/res/values/colors.xml`
- Create: `app/src/main/res/values/themes.xml`
- Create: `app/src/main/res/drawable/ic_launcher_foreground.xml`
- Create: `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`

**Interfaces:**
- Consumes: catalog aliases from Task 2.
- Produces: `PunchTimerTheme(content: @Composable () -> Unit)` composable (used by all future screens); namespace `io.github.lespelos.punchtimer`; a working `assembleDebug` consumed by Task 4 (test source set) and CI.

- [ ] **Step 1: Replace `app/build.gradle.kts` entirely with**

```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "io.github.lespelos.punchtimer"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.lespelos.punchtimer"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
}
```

- [ ] **Step 2: Write `app/src/main/AndroidManifest.xml`**

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

  <application
    android:name=".PunchTimerApp"
    android:allowBackup="true"
    android:icon="@mipmap/ic_launcher"
    android:label="@string/app_name"
    android:supportsRtl="true"
    android:theme="@style/Theme.PunchTimer">

    <activity
      android:name=".MainActivity"
      android:exported="true">
      <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
      </intent-filter>
    </activity>

  </application>

</manifest>
```

- [ ] **Step 3: Write `PunchTimerApp.kt`**

```kotlin
package io.github.lespelos.punchtimer

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class PunchTimerApp : Application()
```

- [ ] **Step 4: Write `ui/theme/Theme.kt`**

```kotlin
package io.github.lespelos.punchtimer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

@Composable
fun PunchTimerTheme(content: @Composable () -> Unit) {
    MaterialTheme(content = content)
}
```

- [ ] **Step 5: Write `MainActivity.kt`**

```kotlin
package io.github.lespelos.punchtimer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dagger.hilt.android.AndroidEntryPoint
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PunchTimerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Home()
                }
            }
        }
    }
}

@Composable
private fun Home() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge,
        )
    }
}
```

- [ ] **Step 6: Write the resource files**

`app/src/main/res/values/strings.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
  <string name="app_name">PunchTimer</string>
</resources>
```

`app/src/main/res/values/colors.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
  <color name="ic_launcher_background">#D32F2F</color>
</resources>
```

`app/src/main/res/values/themes.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
  <style name="Theme.PunchTimer" parent="android:Theme.Material.Light.NoActionBar" />
</resources>
```

`app/src/main/res/drawable/ic_launcher_foreground.xml` (placeholder white disc on the red background — real icon is a Phase 8 concern):

```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
  android:width="108dp"
  android:height="108dp"
  android:viewportWidth="108"
  android:viewportHeight="108">
  <path
    android:fillColor="#FFFFFF"
    android:pathData="M30,54 a24,24 0 1,0 48,0 a24,24 0 1,0 -48,0 Z" />
</vector>
```

`app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` (adaptive icon only — minSdk 26 means no legacy PNG fallbacks needed):

```xml
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
  <background android:drawable="@color/ic_launcher_background" />
  <foreground android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
```

- [ ] **Step 7: Build the debug APK** (first build downloads dependencies — use a 600000 ms timeout)

```bash
cd /root/punch-timer && ./gradlew assembleDebug 2>&1 | tail -5
```
Expected: `BUILD SUCCESSFUL`.

```bash
ls -la app/build/outputs/apk/debug/app-debug.apk
```
Expected: the APK file exists.

- [ ] **Step 8: Commit**

```bash
git add app/
git commit -m "feat: hello-world Compose app with Hilt wiring"
```

---

### Task 4: `formatDuration` utility (TDD — proves unit-test wiring)

**Files:**
- Create: `app/src/test/kotlin/io/github/lespelos/punchtimer/core/timer/TimeFormatTest.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/core/timer/TimeFormat.kt`

**Interfaces:**
- Consumes: `:app` module + `testImplementation(libs.junit)` from Task 3.
- Produces: `fun formatDuration(totalSeconds: Int): String` in package `io.github.lespelos.punchtimer.core.timer` — returns `"M:SS"` (e.g. `180` → `"3:00"`), throws `IllegalArgumentException` for negatives. The Phase 2/3 timer UI will consume this.

- [ ] **Step 1: Write the failing test** — `TimeFormatTest.kt`:

```kotlin
package io.github.lespelos.punchtimer.core.timer

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeFormatTest {

    @Test
    fun `zero is formatted with padded seconds`() {
        assertEquals("0:00", formatDuration(0))
    }

    @Test
    fun `seconds below ten are zero-padded`() {
        assertEquals("0:09", formatDuration(9))
    }

    @Test
    fun `exact minutes show zero seconds`() {
        assertEquals("3:00", formatDuration(180))
    }

    @Test
    fun `minutes and seconds are combined`() {
        assertEquals("1:05", formatDuration(65))
    }

    @Test
    fun `over an hour keeps counting minutes`() {
        assertEquals("61:01", formatDuration(3661))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative durations are rejected`() {
        formatDuration(-1)
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

```bash
cd /root/punch-timer && ./gradlew testDebugUnitTest 2>&1 | tail -15
```
Expected: FAIL — compilation error, `formatDuration` unresolved.

- [ ] **Step 3: Write the implementation** — `TimeFormat.kt`:

```kotlin
package io.github.lespelos.punchtimer.core.timer

private const val SECONDS_PER_MINUTE = 60

/**
 * Formats a duration in whole seconds as "M:SS", e.g. 180 -> "3:00".
 * Minutes are not capped (3661 -> "61:01").
 */
fun formatDuration(totalSeconds: Int): String {
    require(totalSeconds >= 0) { "totalSeconds must be >= 0, was $totalSeconds" }
    val minutes = totalSeconds / SECONDS_PER_MINUTE
    val seconds = totalSeconds % SECONDS_PER_MINUTE
    return "%d:%02d".format(minutes, seconds)
}
```

- [ ] **Step 4: Run the tests to verify they pass**

```bash
cd /root/punch-timer && ./gradlew testDebugUnitTest 2>&1 | tail -5
```
Expected: `BUILD SUCCESSFUL`, no failures.

- [ ] **Step 5: Commit**

```bash
git add app/src/test app/src/main/kotlin/io/github/lespelos/punchtimer/core
git commit -m "feat: add formatDuration with unit tests"
```

---

### Task 5: Static analysis — ktlint and Detekt

**Files:**
- Create: `config/detekt/detekt.yml`
- Modify: `app/build.gradle.kts` (add two plugin aliases + detekt block)

**Interfaces:**
- Consumes: catalog aliases `libs.plugins.detekt` / `libs.plugins.ktlint` (Task 2), `.editorconfig` (Task 1).
- Produces: Gradle tasks `ktlintCheck`, `ktlintFormat`, `detekt` — consumed by CI (Task 6) and listed in CLAUDE.md (Task 7).

- [ ] **Step 1: Write `config/detekt/detekt.yml`**

Compose composables are PascalCase functions, which Detekt's `FunctionNaming` would flag — exempt `@Composable`. Everything else builds on Detekt defaults.

```yaml
naming:
  FunctionNaming:
    active: true
    ignoreAnnotated: ['Composable']
```

- [ ] **Step 2: Wire the plugins into `app/build.gradle.kts`**

In the `plugins` block, after `alias(libs.plugins.hilt)`, add:

```kotlin
    alias(libs.plugins.detekt)
    alias(libs.plugins.ktlint)
```

At the bottom of the file (after the `dependencies` block), add:

```kotlin
detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
}
```

- [ ] **Step 3: Run both checks**

```bash
cd /root/punch-timer && ./gradlew ktlintCheck detekt 2>&1 | tail -25
```
Expected: `BUILD SUCCESSFUL`, or a list of findings.

- [ ] **Step 4: Fix any findings**

For ktlint formatting findings run `./gradlew ktlintFormat`, then re-inspect the diff with `git diff`. For Detekt findings, fix the code (do NOT suppress with `@Suppress` or config exemptions — the codebase is 4 files old; if a default rule fires, the code is wrong). Re-run Step 3 until `BUILD SUCCESSFUL`.

- [ ] **Step 5: Verify tests and build still pass, then commit**

```bash
cd /root/punch-timer && ./gradlew testDebugUnitTest assembleDebug 2>&1 | tail -3
```
Expected: `BUILD SUCCESSFUL`.

```bash
git add -A
git commit -m "chore: wire ktlint and detekt static analysis"
```

---

### Task 6: GitHub Actions CI workflow

**Files:**
- Create: `.github/workflows/ci.yml`

**Interfaces:**
- Consumes: Gradle tasks `ktlintCheck`, `detekt` (Task 5), `testDebugUnitTest` (Task 4), `assembleDebug` (Task 3).
- Produces: required check `CI / build` on PRs; artifact `punchtimer-debug` (the debug APK). GitHub-hosted `ubuntu-latest` runners ship the Android SDK preinstalled — no SDK setup step needed.

- [ ] **Step 1: Write `.github/workflows/ci.yml`**

```yaml
name: CI

on:
  pull_request:
  push:
    branches: [main]

concurrency:
  group: ci-${{ github.ref }}
  cancel-in-progress: true

jobs:
  build:
    runs-on: ubuntu-latest
    timeout-minutes: 30
    steps:
      - uses: actions/checkout@v4

      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 21

      - uses: gradle/actions/setup-gradle@v4

      - name: Static analysis
        run: ./gradlew ktlintCheck detekt

      - name: Unit tests
        run: ./gradlew testDebugUnitTest

      - name: Build debug APK
        run: ./gradlew assembleDebug

      - name: Upload debug APK
        uses: actions/upload-artifact@v4
        with:
          name: punchtimer-debug
          path: app/build/outputs/apk/debug/app-debug.apk

      - name: Upload reports on failure
        if: failure()
        uses: actions/upload-artifact@v4
        with:
          name: reports
          path: app/build/reports
```

- [ ] **Step 2: Commit**

```bash
git add .github/
git commit -m "ci: build, test and lint on every PR with APK artifact"
```

---

### Task 7: README and master-plan/CLAUDE.md updates

**Files:**
- Create: `README.md`
- Modify: `docs/MASTER_PLAN.md` (Phase 0 status, current-phase line, decision log)
- Modify: `CLAUDE.md` (Build & test section)

**Interfaces:**
- Consumes: everything built in Tasks 1–6.
- Produces: the documentation state that the master-plan update protocol requires before merge.

- [ ] **Step 1: Write `README.md`**

```markdown
# PunchTimer

Android interval timer for boxing / HIIT / Tabata that **controls your music**:
auto pause/resume between work and rest phases, volume ducking during audio cues.

Kotlin · Jetpack Compose · Hilt. Roadmap and architecture: [`docs/MASTER_PLAN.md`](docs/MASTER_PLAN.md).

## Build

Requirements: JDK 17+ and an Android SDK with platform 35. Point
`local.properties` at the SDK (not committed):

    sdk.dir=/path/to/android-sdk

Commands:

    ./gradlew assembleDebug        # debug APK -> app/build/outputs/apk/debug/
    ./gradlew testDebugUnitTest    # JVM unit tests
    ./gradlew ktlintCheck detekt   # static analysis (ktlintFormat auto-fixes style)

CI (GitHub Actions) runs all three on every PR and uploads the debug APK as
the `punchtimer-debug` artifact.
```

- [ ] **Step 2: Update `docs/MASTER_PLAN.md`**

Three edits:

1. Header status line: change
   `**Current phase: Phase 0 — Scaffolding & CI (not started)**`
   to
   `**Current phase: Phase 1 — Music-control spike (not started)**`
   and update `_Last updated:_` to today's date.
2. Phase 0 heading: change `### Phase 0 — Scaffolding & CI ⬜` to `### Phase 0 — Scaffolding & CI ✅`.
3. Append to the decision-log table:

```markdown
| 2026-07-16 | Application ID = `io.github.lespelos.punchtimer` (GitHub-based reverse domain; no owned domain needed). |
| 2026-07-16 | Toolchain pinned: Kotlin 2.0.21, AGP 8.7.3, Gradle 8.10.2, Compose BOM 2024.12.01, Hilt 2.52 (KSP), JUnit 4, Detekt + ktlint. Versions managed in `gradle/libs.versions.toml`. |
```

(Adjust the date to the actual day of execution.)

- [ ] **Step 3: Update `CLAUDE.md`** — replace the whole `## Build & test` section body (the italic placeholder line) with:

```markdown
- `./gradlew assembleDebug` — debug APK (`app/build/outputs/apk/debug/`)
- `./gradlew testDebugUnitTest` — JVM unit tests
- `./gradlew ktlintCheck detekt` — static analysis; `./gradlew ktlintFormat` auto-fixes style
- Needs `local.properties` with `sdk.dir` (on this machine: `/opt/android-sdk`). Never commit it.
- This machine has 2 GB RAM — do not raise Gradle heap settings in `gradle.properties`; give first builds a 600000 ms timeout.
```

- [ ] **Step 4: Commit**

```bash
git add README.md docs/MASTER_PLAN.md CLAUDE.md
git commit -m "docs: README, mark Phase 0 done, record toolchain decisions"
```

---

### Task 8: PR, green CI, merge

**Files:** none (git/GitHub operations only)

**Interfaces:**
- Consumes: branch `phase-0-scaffolding` with all commits from Tasks 1–7.
- Produces: Phase 0 exit criterion — CI green on `main`.

- [ ] **Step 1: Push the branch**

```bash
cd /root/punch-timer && git push -u origin phase-0-scaffolding
```

- [ ] **Step 2: Open the PR**

```bash
gh pr create --title "Phase 0: scaffolding & CI" --body "$(cat <<'EOF'
Implements Phase 0 of docs/MASTER_PLAN.md: Android project (Kotlin 2.0.21, Compose, Hilt, version catalog), ktlint + Detekt, GitHub Actions CI with debug-APK artifact, README, master-plan updates.

Exit criterion: CI green on a hello-world Compose app.

🤖 Generated with [Claude Code](https://claude.com/claude-code)
EOF
)"
```

- [ ] **Step 3: Watch CI until it finishes**

```bash
gh pr checks --watch
```
Expected: all checks pass. If CI fails: download the failure with `gh run view --log-failed`, fix on the branch, commit, push, and re-watch. Do NOT merge red.

- [ ] **Step 4: Merge and clean up**

```bash
gh pr merge --squash --delete-branch
git checkout main && git pull
```

- [ ] **Step 5: Verify the exit criterion on main**

```bash
gh run list --branch main --limit 1
```
Expected: latest run on `main` is `completed  success`. Phase 0 done.
