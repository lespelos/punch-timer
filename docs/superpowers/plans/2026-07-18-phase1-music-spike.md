# Phase 1 — Music-control spike Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the throwaway `MusicSpikeActivity` spike app described in issue #1 — Mechanism A (media key dispatch), Mechanism B (MediaSessionManager + NotificationListenerService), and ducking (AudioFocusRequest) — plus a blank results template, so the developer can run the real-device compatibility test matrix afterward.

**Architecture:** All spike code lives in a new self-contained `spike/` package (`MusicSpikeActivity`, `MusicSpikeViewModel`, `SpikeNotificationListenerService`, plus two pure-Kotlin helper files), with its own `LAUNCHER` entry separate from `MainActivity`. No Hilt, no dependency on `core/`, `service/`, `ui/`, or `di/`. Deleting the package + two manifest blocks + one string resource removes it entirely once Phase 1 closes.

**Tech Stack:** Same as the existing project — Kotlin 2.0.21, Compose (Material 3, BOM 2024.12.01), JUnit 4. No new Gradle dependencies: every API used (`AudioManager`, `MediaSessionManager`, `NotificationListenerService`, `AudioFocusRequest`) is a platform API already reachable through the existing Compose dependencies.

## Global Constraints

- Branch: `phase-1-music-spike`, created from `main` (which already has the approved spec at `docs/superpowers/specs/2026-07-18-phase1-music-spike-design.md`).
- All new/changed source stays inside `app/src/main/kotlin/io/github/lespelos/punchtimer/spike/`, `app/src/test/kotlin/io/github/lespelos/punchtimer/spike/`, `app/src/main/AndroidManifest.xml`, and `app/src/main/res/values/strings.xml`. Do not touch `MainActivity.kt`, `core/`, `ui/theme/` (reuse `PunchTimerTheme` as-is), or `di/`.
- No new Gradle dependencies or version-catalog entries needed.
- Build/lint must stay green: `./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug`. Machine has 2 GB RAM — do not raise Gradle heap settings; Phase 0 already primed the dependency cache, but give any Gradle command up to 600000 ms if it needs to re-download anything.
- TDD scope: CLAUDE.md mandates TDD for engine/logic code. This spike is throwaway UI/platform-glue (per the spec's non-goals) so most of it has no automated tests — the two pure-Kotlin helpers (`formatLogEntry`, `audioFocusRequestResultName` / `audioFocusChangeName`) are the exception, get real JUnit tests, and follow the TDD steps below.
- No physical Android device is available in this environment. Verification in this plan is build/lint only (`assembleDebug`, `ktlintCheck`, `detekt`, `testDebugUnitTest`). Running the app and the manual test matrix happens afterward, on the developer's device.
- English everywhere; Conventional Commits.
- Master-plan update protocol: this plan marks Phase 1 as 🟡 in progress in `docs/MASTER_PLAN.md` in the same branch. It does **not** add decision-log or risk-register entries, and does **not** close issue #1 — those depend on real-device results and happen in a follow-up pass (see the spec's "deliverables explicitly deferred" section).

---

### Task 1: Branch, issue task checklist, and `formatLogEntry` utility (TDD)

**Files:**
- Create: `app/src/test/kotlin/io/github/lespelos/punchtimer/spike/LogEntryFormatTest.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/spike/LogEntryFormat.kt`

**Interfaces:**
- Produces: branch `phase-1-music-spike`; `fun formatLogEntry(message: String, epochMillis: Long): String` in package `io.github.lespelos.punchtimer.spike`, returning `"HH:mm:ss  message"`. Consumed by `MusicSpikeViewModel.appendLog()` in Task 2.

- [ ] **Step 1: Create the working branch**

```bash
cd /root/punch-timer && git checkout main && git pull && git checkout -b phase-1-music-spike
```

- [ ] **Step 2: Add a task checklist to issue #1** (master-plan protocol: break the epic into a checklist inside the issue when work starts)

```bash
gh issue edit 1 --body "$(cat <<'EOF'
Part of the roadmap in [`docs/MASTER_PLAN.md`](../blob/main/docs/MASTER_PLAN.md) — read the current phase status there before starting. Break this epic into a task checklist in this issue when work begins.

## Goal
Burn down the biggest technical risk: reliably pausing/resuming/ducking third-party music players. **Throwaway code** — nothing here needs to be production quality.

## Scope
- Bare one-screen app with buttons: send play, send pause, duck, unduck
- Mechanism A: `AudioManager.dispatchMediaKeyEvent` (KEYCODE_MEDIA_PLAY / KEYCODE_MEDIA_PAUSE)
- Mechanism B (fallback): `MediaSessionManager.getActiveSessions` + `NotificationListenerService` permission → transport controls
- Ducking via `AudioFocusRequest` with `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`
- Test matrix on a real device: Spotify, Deezer, YouTube Music (minimum); note behavior when player is backgrounded, killed, or nothing is playing
- Test across screen-locked / Doze conditions

## Exit criteria
- [ ] Per-player compatibility table written
- [ ] Decision recorded in the master plan (decision log): which mechanism ships in the MVP `MediaKeyMusicController`, and what the fallback story is
- [ ] Risk register updated

## Task checklist
- [ ] Build throwaway spike app: Mechanism A (media key dispatch), Mechanism B (MediaSessionManager + NotificationListenerService), ducking (AudioFocusRequest) — `MusicSpikeActivity` (design: `docs/superpowers/specs/2026-07-18-phase1-music-spike-design.md`)
- [ ] Run the manual test matrix on a physical device (Spotify, Deezer, YouTube Music; foreground / backgrounded / killed / screen-locked / after Doze)
- [ ] Fill in `docs/phase1-music-spike-results.md` with results
- [ ] Record the mechanism decision in `docs/MASTER_PLAN.md`'s decision log
- [ ] Update the risk register row for media-key reliability
- [ ] Close this issue
EOF
)"
```

- [ ] **Step 3: Write the failing test** — `LogEntryFormatTest.kt`:

```kotlin
package io.github.lespelos.punchtimer.spike

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class LogEntryFormatTest {

    @Test
    fun `message is prefixed with zero-padded time`() {
        assertEquals("09:05:03  A: dispatched PAUSE", formatLogEntry("A: dispatched PAUSE", epochMillisAt(9, 5, 3)))
    }

    @Test
    fun `midnight is formatted as 00`() {
        assertEquals("00:00:00  boot", formatLogEntry("boot", epochMillisAt(0, 0, 0)))
    }

    @Test
    fun `single-digit values are zero-padded`() {
        assertEquals("01:02:03  x", formatLogEntry("x", epochMillisAt(1, 2, 3)))
    }

    private fun epochMillisAt(hour: Int, minute: Int, second: Int): Long {
        val calendar = Calendar.getInstance()
        calendar.set(1970, Calendar.JANUARY, 1, hour, minute, second)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }
}
```

- [ ] **Step 4: Run the test to verify it fails**

```bash
cd /root/punch-timer && ./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.spike.LogEntryFormatTest" 2>&1 | tail -20
```
Expected: FAIL — compilation error, `formatLogEntry` unresolved.

- [ ] **Step 5: Write the implementation** — `LogEntryFormat.kt`:

```kotlin
package io.github.lespelos.punchtimer.spike

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TIME_PATTERN = "HH:mm:ss"

fun formatLogEntry(message: String, epochMillis: Long): String {
    val time = SimpleDateFormat(TIME_PATTERN, Locale.US).format(Date(epochMillis))
    return "$time  $message"
}
```

- [ ] **Step 6: Run the test to verify it passes**

```bash
cd /root/punch-timer && ./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.spike.LogEntryFormatTest" 2>&1 | tail -10
```
Expected: `BUILD SUCCESSFUL`, no failures.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/spike/LogEntryFormat.kt app/src/test/kotlin/io/github/lespelos/punchtimer/spike/LogEntryFormatTest.kt
git commit -m "feat: add spike event-log timestamp formatting"
```

---

### Task 2: Spike screen scaffolding + Mechanism A (media key dispatch)

**Files:**
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/src/main/res/values/strings.xml`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/spike/MusicSpikeViewModel.kt`
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/spike/MusicSpikeActivity.kt`

**Interfaces:**
- Consumes: `formatLogEntry()` from Task 1.
- Produces: `MusicSpikeViewModel` with `val log: SnapshotStateList<String>` and `fun sendMediaKey(keyCode: Int, label: String)` — Task 3 adds more functions to this same class. `MusicSpikeActivity` with a `MusicSpikeScreen()` composable containing `MechanismASection()` and `EventLogSection()` — Task 3 and Task 4 add more sections to this same file. A second launcher icon "PunchTimer Spike", independent of `MainActivity`.

- [ ] **Step 1: Add the spike string resource** — in `app/src/main/res/values/strings.xml`, add a line after `app_name`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
  <string name="app_name">PunchTimer</string>
  <string name="spike_app_name">PunchTimer Spike</string>
</resources>
```

- [ ] **Step 2: Add the spike activity to the manifest** — in `app/src/main/AndroidManifest.xml`, insert a new `<activity>` block right after the `MainActivity` block's closing `</activity>` tag, before `</application>`:

```xml
    <activity
      android:name=".spike.MusicSpikeActivity"
      android:exported="true"
      android:label="@string/spike_app_name">
      <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
      </intent-filter>
    </activity>
```

The full file should now read:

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

    <activity
      android:name=".spike.MusicSpikeActivity"
      android:exported="true"
      android:label="@string/spike_app_name">
      <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
      </intent-filter>
    </activity>

  </application>

</manifest>
```

- [ ] **Step 3: Write `MusicSpikeViewModel.kt`**

```kotlin
package io.github.lespelos.punchtimer.spike

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import androidx.compose.runtime.mutableStateListOf

class MusicSpikeViewModel(private val appContext: Context) {

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    val log = mutableStateListOf<String>()

    fun sendMediaKey(keyCode: Int, label: String) {
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        appendLog("A: dispatched $label")
    }

    private fun appendLog(message: String) {
        log.add(formatLogEntry(message, System.currentTimeMillis()))
    }
}
```

- [ ] **Step 4: Write `MusicSpikeActivity.kt`**

```kotlin
package io.github.lespelos.punchtimer.spike

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme

class MusicSpikeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PunchTimerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MusicSpikeScreen()
                }
            }
        }
    }
}

@Composable
private fun MusicSpikeScreen() {
    val context = LocalContext.current
    val viewModel = remember { MusicSpikeViewModel(context.applicationContext) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(text = "PunchTimer Spike", style = MaterialTheme.typography.headlineSmall)
        MechanismASection(viewModel)
        EventLogSection(viewModel)
    }
}

@Composable
private fun MechanismASection(viewModel: MusicSpikeViewModel) {
    SectionHeader("Mechanism A — media key dispatch")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { viewModel.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY, "PLAY") }) {
            Text("A: Send PLAY")
        }
        Button(onClick = { viewModel.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE, "PAUSE") }) {
            Text("A: Send PAUSE")
        }
    }
}

@Composable
private fun ColumnScope.EventLogSection(viewModel: MusicSpikeViewModel) {
    SectionHeader("Event log")
    LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
        items(viewModel.log) { entry ->
            Text(text = entry, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(text = title, style = MaterialTheme.typography.titleMedium)
}
```

- [ ] **Step 5: Build and lint**

```bash
cd /root/punch-timer && ./gradlew ktlintCheck detekt assembleDebug 2>&1 | tail -30
```
Expected: `BUILD SUCCESSFUL`. If ktlint reports formatting issues, run `./gradlew ktlintFormat` and inspect the diff with `git diff` before re-running. If Detekt reports findings, fix the code directly (no suppressions).

- [ ] **Step 6: Commit**

```bash
git add app/src/main/AndroidManifest.xml app/src/main/res/values/strings.xml app/src/main/kotlin/io/github/lespelos/punchtimer/spike/MusicSpikeViewModel.kt app/src/main/kotlin/io/github/lespelos/punchtimer/spike/MusicSpikeActivity.kt
git commit -m "feat: add music-control spike screen with mechanism A (media key dispatch)"
```

---

### Task 3: Mechanism B (MediaSessionManager + NotificationListenerService)

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/spike/SpikeNotificationListenerService.kt`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/spike/MusicSpikeViewModel.kt` (replace entire contents)
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/spike/MusicSpikeActivity.kt` (replace entire contents)

**Interfaces:**
- Consumes: `MusicSpikeViewModel` and `MusicSpikeScreen()` from Task 2.
- Produces: `MusicSpikeViewModel.openNotificationAccessSettings(): Intent`, `.refreshSessions()`, `.sendTransportCommand(label: String, command: (MediaController) -> Unit)`, `.sessions: SnapshotStateList<MediaController>`, `.selectedSessionIndex: MutableState<Int>` — Task 4 leaves these untouched. `MechanismBSection()` and `SessionPicker()` composables in `MusicSpikeActivity.kt`.

- [ ] **Step 1: Write `SpikeNotificationListenerService.kt`**

```kotlin
package io.github.lespelos.punchtimer.spike

import android.service.notification.NotificationListenerService

class SpikeNotificationListenerService : NotificationListenerService()
```

- [ ] **Step 2: Add the listener service to the manifest** — insert this `<service>` block after the `MusicSpikeActivity` block's closing `</activity>` tag, before `</application>`:

```xml
    <service
      android:name=".spike.SpikeNotificationListenerService"
      android:exported="true"
      android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE">
      <intent-filter>
        <action android:name="android.service.notification.NotificationListenerService" />
      </intent-filter>
    </service>
```

- [ ] **Step 3: Replace the entire contents of `MusicSpikeViewModel.kt` with**

```kotlin
package io.github.lespelos.punchtimer.spike

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf

class MusicSpikeViewModel(private val appContext: Context) {

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mediaSessionManager =
        appContext.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val listenerComponent = ComponentName(appContext, SpikeNotificationListenerService::class.java)

    val log = mutableStateListOf<String>()
    val sessions = mutableStateListOf<MediaController>()
    val selectedSessionIndex = mutableStateOf(-1)

    fun sendMediaKey(keyCode: Int, label: String) {
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        appendLog("A: dispatched $label")
    }

    fun openNotificationAccessSettings(): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    fun refreshSessions() {
        sessions.clear()
        selectedSessionIndex.value = -1
        try {
            val active = mediaSessionManager.getActiveSessions(listenerComponent)
            sessions.addAll(active)
            val names = active.joinToString { it.packageName }
            appendLog("B: found ${active.size} active session(s): $names")
            if (active.isNotEmpty()) {
                selectedSessionIndex.value = 0
            }
        } catch (e: SecurityException) {
            appendLog("B: notification access not granted (${e.message})")
        }
    }

    fun sendTransportCommand(label: String, command: (MediaController) -> Unit) {
        val session = sessions.getOrNull(selectedSessionIndex.value)
        if (session == null) {
            appendLog("B: no session selected")
            return
        }
        command(session)
        appendLog("B: sent $label to ${session.packageName}")
    }

    private fun appendLog(message: String) {
        log.add(formatLogEntry(message, System.currentTimeMillis()))
    }
}
```

- [ ] **Step 4: Replace the entire contents of `MusicSpikeActivity.kt` with**

```kotlin
package io.github.lespelos.punchtimer.spike

import android.content.Context
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme

class MusicSpikeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PunchTimerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MusicSpikeScreen()
                }
            }
        }
    }
}

@Composable
private fun MusicSpikeScreen() {
    val context = LocalContext.current
    val viewModel = remember { MusicSpikeViewModel(context.applicationContext) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(text = "PunchTimer Spike", style = MaterialTheme.typography.headlineSmall)
        MechanismASection(viewModel)
        MechanismBSection(viewModel, context)
        EventLogSection(viewModel)
    }
}

@Composable
private fun MechanismASection(viewModel: MusicSpikeViewModel) {
    SectionHeader("Mechanism A — media key dispatch")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { viewModel.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY, "PLAY") }) {
            Text("A: Send PLAY")
        }
        Button(onClick = { viewModel.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE, "PAUSE") }) {
            Text("A: Send PAUSE")
        }
    }
}

@Composable
private fun MechanismBSection(viewModel: MusicSpikeViewModel, context: Context) {
    SectionHeader("Mechanism B — MediaSessionManager")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { context.startActivity(viewModel.openNotificationAccessSettings()) }) {
            Text("Grant notification access")
        }
        Button(onClick = { viewModel.refreshSessions() }) {
            Text("B: Refresh sessions")
        }
    }
    SessionPicker(viewModel)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { viewModel.sendTransportCommand("PLAY") { it.transportControls.play() } }) {
            Text("B: Send PLAY")
        }
        Button(onClick = { viewModel.sendTransportCommand("PAUSE") { it.transportControls.pause() } }) {
            Text("B: Send PAUSE")
        }
    }
}

@Composable
private fun SessionPicker(viewModel: MusicSpikeViewModel) {
    var expanded by remember { mutableStateOf(false) }
    val selected = viewModel.sessions.getOrNull(viewModel.selectedSessionIndex.value)
    val label = selected?.packageName ?: "No session selected"

    Button(onClick = { expanded = true }) {
        Text(label)
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        viewModel.sessions.forEachIndexed { index, controller ->
            DropdownMenuItem(
                text = { Text(controller.packageName) },
                onClick = {
                    viewModel.selectedSessionIndex.value = index
                    expanded = false
                },
            )
        }
    }
}

@Composable
private fun ColumnScope.EventLogSection(viewModel: MusicSpikeViewModel) {
    SectionHeader("Event log")
    LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
        items(viewModel.log) { entry ->
            Text(text = entry, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(text = title, style = MaterialTheme.typography.titleMedium)
}
```

- [ ] **Step 5: Build and lint**

```bash
cd /root/punch-timer && ./gradlew ktlintCheck detekt assembleDebug 2>&1 | tail -30
```
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/AndroidManifest.xml app/src/main/kotlin/io/github/lespelos/punchtimer/spike/
git commit -m "feat: add mechanism B (MediaSessionManager + NotificationListenerService)"
```

---

### Task 4: Ducking (AudioFocusRequest) with focus-result naming (TDD)

**Files:**
- Create: `app/src/main/kotlin/io/github/lespelos/punchtimer/spike/AudioFocusNames.kt`
- Create: `app/src/test/kotlin/io/github/lespelos/punchtimer/spike/AudioFocusNamesTest.kt`
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/spike/MusicSpikeViewModel.kt` (replace entire contents)
- Modify: `app/src/main/kotlin/io/github/lespelos/punchtimer/spike/MusicSpikeActivity.kt` (replace entire contents)

**Interfaces:**
- Consumes: `MusicSpikeViewModel` and `MusicSpikeScreen()` from Task 3.
- Produces: `fun audioFocusRequestResultName(result: Int): String` and `fun audioFocusChangeName(change: Int): String`; `MusicSpikeViewModel.duck()` / `.unduck()`; `DuckingSection()` composable. This is the last task that changes these two files — Task 5 and 6 only touch docs.

- [ ] **Step 1: Write the failing test** — `AudioFocusNamesTest.kt`:

```kotlin
package io.github.lespelos.punchtimer.spike

import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioFocusNamesTest {

    @Test
    fun `known request results are named`() {
        assertEquals("GRANTED", audioFocusRequestResultName(AudioManager.AUDIOFOCUS_REQUEST_GRANTED))
        assertEquals("FAILED", audioFocusRequestResultName(AudioManager.AUDIOFOCUS_REQUEST_FAILED))
        assertEquals("DELAYED", audioFocusRequestResultName(AudioManager.AUDIOFOCUS_REQUEST_DELAYED))
    }

    @Test
    fun `unknown request result falls back to its numeric value`() {
        assertEquals("UNKNOWN(99)", audioFocusRequestResultName(99))
    }

    @Test
    fun `known focus changes are named`() {
        assertEquals("AUDIOFOCUS_GAIN", audioFocusChangeName(AudioManager.AUDIOFOCUS_GAIN))
        assertEquals("AUDIOFOCUS_LOSS", audioFocusChangeName(AudioManager.AUDIOFOCUS_LOSS))
        assertEquals("AUDIOFOCUS_LOSS_TRANSIENT", audioFocusChangeName(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT))
        assertEquals(
            "AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK",
            audioFocusChangeName(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK),
        )
    }

    @Test
    fun `unknown focus change falls back to its numeric value`() {
        assertEquals("UNKNOWN(-99)", audioFocusChangeName(-99))
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

```bash
cd /root/punch-timer && ./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.spike.AudioFocusNamesTest" 2>&1 | tail -20
```
Expected: FAIL — compilation error, `audioFocusRequestResultName`/`audioFocusChangeName` unresolved.

- [ ] **Step 3: Write the implementation** — `AudioFocusNames.kt`:

```kotlin
package io.github.lespelos.punchtimer.spike

import android.media.AudioManager

fun audioFocusRequestResultName(result: Int): String =
    when (result) {
        AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> "GRANTED"
        AudioManager.AUDIOFOCUS_REQUEST_FAILED -> "FAILED"
        AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> "DELAYED"
        else -> "UNKNOWN($result)"
    }

fun audioFocusChangeName(change: Int): String =
    when (change) {
        AudioManager.AUDIOFOCUS_GAIN -> "AUDIOFOCUS_GAIN"
        AudioManager.AUDIOFOCUS_LOSS -> "AUDIOFOCUS_LOSS"
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> "AUDIOFOCUS_LOSS_TRANSIENT"
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> "AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK"
        else -> "UNKNOWN($change)"
    }
```

- [ ] **Step 4: Run the test to verify it passes**

```bash
cd /root/punch-timer && ./gradlew testDebugUnitTest --tests "io.github.lespelos.punchtimer.spike.AudioFocusNamesTest" 2>&1 | tail -10
```
Expected: `BUILD SUCCESSFUL`, no failures.

- [ ] **Step 5: Replace the entire contents of `MusicSpikeViewModel.kt` with**

```kotlin
package io.github.lespelos.punchtimer.spike

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf

class MusicSpikeViewModel(private val appContext: Context) {

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mediaSessionManager =
        appContext.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val listenerComponent = ComponentName(appContext, SpikeNotificationListenerService::class.java)

    val log = mutableStateListOf<String>()
    val sessions = mutableStateListOf<MediaController>()
    val selectedSessionIndex = mutableStateOf(-1)

    private var focusRequest: AudioFocusRequest? = null
    private val focusChangeListener =
        AudioManager.OnAudioFocusChangeListener { change ->
            appendLog("Duck: focus changed to ${audioFocusChangeName(change)}")
        }

    fun sendMediaKey(keyCode: Int, label: String) {
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        appendLog("A: dispatched $label")
    }

    fun openNotificationAccessSettings(): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    fun refreshSessions() {
        sessions.clear()
        selectedSessionIndex.value = -1
        try {
            val active = mediaSessionManager.getActiveSessions(listenerComponent)
            sessions.addAll(active)
            val names = active.joinToString { it.packageName }
            appendLog("B: found ${active.size} active session(s): $names")
            if (active.isNotEmpty()) {
                selectedSessionIndex.value = 0
            }
        } catch (e: SecurityException) {
            appendLog("B: notification access not granted (${e.message})")
        }
    }

    fun sendTransportCommand(label: String, command: (MediaController) -> Unit) {
        val session = sessions.getOrNull(selectedSessionIndex.value)
        if (session == null) {
            appendLog("B: no session selected")
            return
        }
        command(session)
        appendLog("B: sent $label to ${session.packageName}")
    }

    fun duck() {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(focusChangeListener)
            .build()
        focusRequest = request
        val result = audioManager.requestAudioFocus(request)
        appendLog("Duck: requestAudioFocus() -> ${audioFocusRequestResultName(result)}")
    }

    fun unduck() {
        val request = focusRequest
        if (request == null) {
            appendLog("Duck: nothing to abandon")
            return
        }
        val result = audioManager.abandonAudioFocusRequest(request)
        appendLog("Duck: abandonAudioFocusRequest() -> ${audioFocusRequestResultName(result)}")
        focusRequest = null
    }

    private fun appendLog(message: String) {
        log.add(formatLogEntry(message, System.currentTimeMillis()))
    }
}
```

- [ ] **Step 6: Replace the entire contents of `MusicSpikeActivity.kt` with**

```kotlin
package io.github.lespelos.punchtimer.spike

import android.content.Context
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme

class MusicSpikeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PunchTimerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MusicSpikeScreen()
                }
            }
        }
    }
}

@Composable
private fun MusicSpikeScreen() {
    val context = LocalContext.current
    val viewModel = remember { MusicSpikeViewModel(context.applicationContext) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(text = "PunchTimer Spike", style = MaterialTheme.typography.headlineSmall)
        MechanismASection(viewModel)
        MechanismBSection(viewModel, context)
        DuckingSection(viewModel)
        EventLogSection(viewModel)
    }
}

@Composable
private fun MechanismASection(viewModel: MusicSpikeViewModel) {
    SectionHeader("Mechanism A — media key dispatch")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { viewModel.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY, "PLAY") }) {
            Text("A: Send PLAY")
        }
        Button(onClick = { viewModel.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE, "PAUSE") }) {
            Text("A: Send PAUSE")
        }
    }
}

@Composable
private fun MechanismBSection(viewModel: MusicSpikeViewModel, context: Context) {
    SectionHeader("Mechanism B — MediaSessionManager")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { context.startActivity(viewModel.openNotificationAccessSettings()) }) {
            Text("Grant notification access")
        }
        Button(onClick = { viewModel.refreshSessions() }) {
            Text("B: Refresh sessions")
        }
    }
    SessionPicker(viewModel)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { viewModel.sendTransportCommand("PLAY") { it.transportControls.play() } }) {
            Text("B: Send PLAY")
        }
        Button(onClick = { viewModel.sendTransportCommand("PAUSE") { it.transportControls.pause() } }) {
            Text("B: Send PAUSE")
        }
    }
}

@Composable
private fun SessionPicker(viewModel: MusicSpikeViewModel) {
    var expanded by remember { mutableStateOf(false) }
    val selected = viewModel.sessions.getOrNull(viewModel.selectedSessionIndex.value)
    val label = selected?.packageName ?: "No session selected"

    Button(onClick = { expanded = true }) {
        Text(label)
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        viewModel.sessions.forEachIndexed { index, controller ->
            DropdownMenuItem(
                text = { Text(controller.packageName) },
                onClick = {
                    viewModel.selectedSessionIndex.value = index
                    expanded = false
                },
            )
        }
    }
}

@Composable
private fun DuckingSection(viewModel: MusicSpikeViewModel) {
    SectionHeader("Ducking")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { viewModel.duck() }) {
            Text("Duck")
        }
        Button(onClick = { viewModel.unduck() }) {
            Text("Unduck")
        }
    }
}

@Composable
private fun ColumnScope.EventLogSection(viewModel: MusicSpikeViewModel) {
    SectionHeader("Event log")
    LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
        items(viewModel.log) { entry ->
            Text(text = entry, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(text = title, style = MaterialTheme.typography.titleMedium)
}
```

- [ ] **Step 7: Build, lint, and run all unit tests**

```bash
cd /root/punch-timer && ./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug 2>&1 | tail -30
```
Expected: `BUILD SUCCESSFUL`, no test failures.

- [ ] **Step 8: Commit**

```bash
git add app/src/main/kotlin/io/github/lespelos/punchtimer/spike/ app/src/test/kotlin/io/github/lespelos/punchtimer/spike/
git commit -m "feat: add ducking via AudioFocusRequest"
```

---

### Task 5: Manual test-results template

**Files:**
- Create: `docs/phase1-music-spike-results.md`

**Interfaces:**
- Produces: a blank compatibility-table template for the developer to fill in after running the manual test protocol on a physical device.

- [ ] **Step 1: Write `docs/phase1-music-spike-results.md`**

```markdown
# Phase 1 — Music-control spike: test results

> Filled in after running the manual test protocol from
> `docs/superpowers/specs/2026-07-18-phase1-music-spike-design.md` on a
> physical device using the `MusicSpikeActivity` ("PunchTimer Spike") app.
> Once complete, feed the findings into `docs/MASTER_PLAN.md`'s decision log
> and risk register, then close issue #1.

**Device:** _(model, Android version, OEM skin — e.g. Pixel 7, Android 15, stock)_
**Date tested:** _(YYYY-MM-DD)_

## Play/pause compatibility

For each cell, record `OK`, `no effect`, `wrong player affected`, or `crash`,
plus a short note where useful. `A` = media key dispatch, `B` = MediaSessionManager.

| Player | Foreground | Backgrounded | Killed | Screen-locked | After ~10 min Doze |
|---|---|---|---|---|---|
| Spotify | A: / B: | A: / B: | A: / B: | A: / B: | A: / B: |
| Deezer | A: / B: | A: / B: | A: / B: | A: / B: | A: / B: |
| YouTube Music | A: / B: | A: / B: | A: / B: | A: / B: | A: / B: |

## Ducking

| Player | Duck lowers volume | Unduck restores volume | Notes |
|---|---|---|---|
| Spotify | | | |
| Deezer | | | |
| YouTube Music | | | |

## Edge cases

- Nothing playing when a command is sent: _(what happened)_
- Multiple players active at once (Mechanism B session list): _(what `B: Refresh sessions` returned)_

## Free-text notes

_(OEM battery-killer behavior, permission friction, anything surprising)_
```

- [ ] **Step 2: Commit**

```bash
git add docs/phase1-music-spike-results.md
git commit -m "docs: add blank Phase 1 spike test-results template"
```

---

### Task 6: Master-plan status update and final verification

**Files:**
- Modify: `docs/MASTER_PLAN.md`

**Interfaces:**
- Consumes: nothing new.
- Produces: `docs/MASTER_PLAN.md` reflecting Phase 1 as in-progress — the master-plan update protocol requirement for this branch.

- [ ] **Step 1: Update the header status line** — change:

```markdown
**Current phase: Phase 1 — Music-control spike (not started)**
_Last updated: 2026-07-17_
```
to:
```markdown
**Current phase: Phase 1 — Music-control spike (in progress)**
_Last updated: 2026-07-18_
```

- [ ] **Step 2: Update the roadmap heading** — change:

```markdown
### Phase 1 — Music-control spike ⬜ — [#1](https://github.com/lespelos/punch-timer/issues/1)
```
to:
```markdown
### Phase 1 — Music-control spike 🟡 — [#1](https://github.com/lespelos/punch-timer/issues/1)
```

- [ ] **Step 3: Run the full verification suite**

```bash
cd /root/punch-timer && ./gradlew ktlintCheck detekt testDebugUnitTest assembleDebug 2>&1 | tail -30
```
Expected: `BUILD SUCCESSFUL`, no test failures.

```bash
ls -la app/build/outputs/apk/debug/app-debug.apk
```
Expected: the APK file exists (this is the file the developer sideloads onto their physical device to run the test matrix).

- [ ] **Step 4: Commit**

```bash
git add docs/MASTER_PLAN.md
git commit -m "docs: mark Phase 1 in progress"
```

---

### Task 7: PR, green CI, merge

**Files:** none (git/GitHub operations only)

**Interfaces:**
- Consumes: branch `phase-1-music-spike` with all commits from Tasks 1–6.
- Produces: the spike app merged to `main`, ready to sideload. Does **not** close issue #1 (exit criteria depend on real-device results, tracked separately).

- [ ] **Step 1: Push the branch**

```bash
cd /root/punch-timer && git push -u origin phase-1-music-spike
```

- [ ] **Step 2: Open the PR**

```bash
gh pr create --title "Phase 1: music-control spike app" --body "$(cat <<'EOF'
Part of #1. Implements the throwaway spike app from docs/superpowers/specs/2026-07-18-phase1-music-spike-design.md: Mechanism A (media key dispatch), Mechanism B (MediaSessionManager + NotificationListenerService), ducking (AudioFocusRequest), and a blank results template.

Not closing #1 — the exit criteria (compatibility table, mechanism decision, risk-register update) depend on running the manual test matrix on a physical device, which happens after this merges.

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
Expected: latest run on `main` is `completed  success`. The spike app is on `main`, ready for the developer to sideload (`app/build/outputs/apk/debug/app-debug.apk` after `./gradlew assembleDebug`) and run the manual test matrix from `docs/phase1-music-spike-results.md`.
