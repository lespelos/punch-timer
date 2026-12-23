package io.github.lespelos.punchtimer.service

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import io.github.lespelos.punchtimer.core.data.WorkoutSnapshotStore
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutSnapshot
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Service-lifecycle tests for process-death restore (#58), run against the real app graph on a
 * device/emulator: `./gradlew connectedDebugAndroidTest`.
 *
 * A test cannot kill its own process (instrumentation shares it), so "the process died" is
 * simulated at the only seam that matters: the repository is empty (as in a fresh process) while the
 * persisted snapshot is what the dead process left behind, and the service is (re)started the way the
 * OS or [io.github.lespelos.punchtimer.MainActivity] would. A real kill is on the PR's manual checklist.
 */
@RunWith(AndroidJUnit4::class)
class WorkoutServiceLifecycleTest {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface TestEntryPoint {
        fun repository(): WorkoutStateRepository

        fun snapshotStore(): WorkoutSnapshotStore
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var repository: WorkoutStateRepository
    private lateinit var store: WorkoutSnapshotStore

    // 10s prep, then (60s work, 30s rest) x 3 with no trailing rest: indices 0..5.
    private val config =
        WorkoutConfig(
            rounds = 3,
            prepDurationMs = 10_000,
            workDurationMs = 60_000,
            restDurationMs = 30_000,
            warningOffsetMs = 5_000,
        )

    @Before
    fun setUp() {
        val entryPoint = EntryPointAccessors.fromApplication(context, TestEntryPoint::class.java)
        repository = entryPoint.repository()
        store = entryPoint.snapshotStore()
        resetToFreshProcess()
    }

    @After
    fun tearDown() {
        resetToFreshProcess()
    }

    /** Idle repository, no persisted workout, service stopped. */
    private fun resetToFreshProcess() =
        runBlocking {
            context.stopService(Intent(context, WorkoutService::class.java))
            repository.stop()
            store.clear()
        }

    private fun now() = SystemClock.elapsedRealtime()

    private fun seedSnapshot(
        phaseIndex: Int,
        elapsedInPhaseMs: Long,
        pausedRemainingMs: Long? = null,
    ) = runBlocking {
        val savedAt = now()
        store.save(
            WorkoutSnapshot(
                config = config,
                phaseIndex = phaseIndex,
                phaseAnchorMs = savedAt - elapsedInPhaseMs,
                pausedRemainingMs = pausedRemainingMs,
                savedAtMs = savedAt,
            ),
        )
    }

    /** What the OS (null intent, START_STICKY) or MainActivity would send to bring the service back. */
    private fun restoreService() {
        val intent = Intent(context, WorkoutService::class.java).setAction(WorkoutService.ACTION_RESTORE)
        ContextCompat.startForegroundService(context, intent)
    }

    private fun sendAction(action: String) {
        val intent = Intent(context, WorkoutService::class.java).setAction(action)
        ContextCompat.startForegroundService(context, intent)
    }

    private fun awaitState(predicate: (WorkoutState) -> Boolean): WorkoutState =
        runBlocking { withTimeout(AWAIT_TIMEOUT_MS) { repository.state.first(predicate) } }

    @Suppress("DEPRECATION") // getRunningServices still reports an app's own services
    private fun serviceInfo(): ActivityManager.RunningServiceInfo? {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return manager.getRunningServices(Int.MAX_VALUE).firstOrNull {
            it.service.className == WorkoutService::class.java.name
        }
    }

    private fun awaitServiceInForeground() {
        val deadline = now() + AWAIT_TIMEOUT_MS
        while (now() < deadline) {
            if (serviceInfo()?.foreground == true) return
            Thread.sleep(POLL_MS)
        }
        throw AssertionError("WorkoutService never reached the foreground")
    }

    private fun awaitServiceStopped() {
        val deadline = now() + AWAIT_TIMEOUT_MS
        while (now() < deadline) {
            if (serviceInfo() == null) return
            Thread.sleep(POLL_MS)
        }
        throw AssertionError("WorkoutService is still running")
    }

    @Test
    fun restoreMidWorkoutResumesTheSamePhaseWithElapsedTimeAccountedFor() {
        seedSnapshot(phaseIndex = 1, elapsedInPhaseMs = 20_000) // WORK r1, 20s in

        restoreService()

        val running = awaitState { it is WorkoutState.Running } as WorkoutState.Running
        assertEquals(Phase.WORK, running.phase)
        assertEquals(1, running.round)
        assertEquals(3, running.totalRounds)
        assertFalse(running.isPaused)
        // 40s were left when seeded; allow generous slack for scheduling on a slow emulator.
        assertTrue("remaining was ${running.remainingMs}", running.remainingMs in 30_000L..40_000L)
    }

    @Test
    fun restoredWorkoutPromotesTheServiceToForeground() {
        seedSnapshot(phaseIndex = 1, elapsedInPhaseMs = 5_000)

        restoreService()

        awaitServiceInForeground()
    }

    @Test
    fun restoreFastForwardsThroughPhasesThatElapsedWhileTheProcessWasDead() {
        // WORK r1 started 100s ago: 60s work + 30s rest are over, 10s into WORK r2.
        seedSnapshot(phaseIndex = 1, elapsedInPhaseMs = 100_000)

        restoreService()

        val running = awaitState { it is WorkoutState.Running } as WorkoutState.Running
        assertEquals(Phase.WORK, running.phase)
        assertEquals(2, running.round)
        assertTrue("remaining was ${running.remainingMs}", running.remainingMs in 40_000L..50_000L)
    }

    @Test
    fun restoredPausedWorkoutStaysPausedWithItsRemainingTime() {
        seedSnapshot(phaseIndex = 3, elapsedInPhaseMs = 0, pausedRemainingMs = 42_000)

        restoreService()

        val running = awaitState { it is WorkoutState.Running } as WorkoutState.Running
        assertEquals(Phase.WORK, running.phase)
        assertEquals(2, running.round)
        assertTrue(running.isPaused)
        assertEquals(42_000L, running.remainingMs)
    }

    @Test
    fun restoreOfAWorkoutThatAlreadyEndedLeavesTheAppIdleAndStopsTheService() {
        // 5 minutes into a workout that only lasts 10 + 3x60 + 2x30 = 250s.
        seedSnapshot(phaseIndex = 1, elapsedInPhaseMs = 300_000)

        // Plain startService: nothing to restore means the service never calls startForeground(), so a
        // foreground start (which promises one) would be the wrong way to exercise this path.
        context.startService(Intent(context, WorkoutService::class.java).setAction(WorkoutService.ACTION_RESTORE))

        awaitServiceStopped()
        assertEquals(WorkoutState.Idle, repository.state.value)
        assertNull(runBlocking { store.load() })
    }

    @Test
    fun restoreWithNoSnapshotLeavesTheAppIdleAndStopsTheService() {
        context.startService(Intent(context, WorkoutService::class.java).setAction(WorkoutService.ACTION_RESTORE))

        awaitServiceStopped()
        assertEquals(WorkoutState.Idle, repository.state.value)
    }

    @Test
    fun startPersistsASnapshotAndStopClearsItAndStopsTheService() {
        sendAction(WorkoutService.ACTION_START)
        awaitState { it is WorkoutState.Running }
        awaitServiceInForeground()

        awaitPersisted { it.pausedRemainingMs == null }
        assertNotNull(runBlocking { store.load() })

        sendAction(WorkoutService.ACTION_STOP)

        awaitState { it is WorkoutState.Idle }
        awaitServiceStopped()
        assertNull(runBlocking { store.load() })
    }

    @Test
    fun aWorkoutPausedThroughTheServiceIsRestoredPausedAfterProcessDeath() {
        sendAction(WorkoutService.ACTION_START)
        awaitState { it is WorkoutState.Running }
        sendAction(WorkoutService.ACTION_PAUSE)
        val paused = awaitState { it is WorkoutState.Running && it.isPaused } as WorkoutState.Running
        awaitPersisted { it.pausedRemainingMs != null }
        val persisted = runBlocking { store.load() }!!

        // "Process death": a fresh process has an empty repository and the snapshot on disk.
        runBlocking {
            context.stopService(Intent(context, WorkoutService::class.java))
            repository.stop()
            store.save(persisted)
        }
        awaitServiceStopped()
        restoreService()

        val restored = awaitState { it is WorkoutState.Running } as WorkoutState.Running
        assertTrue(restored.isPaused)
        assertEquals(paused.phase, restored.phase)
        assertEquals(paused.remainingMs, restored.remainingMs)
    }

    private fun awaitPersisted(predicate: (WorkoutSnapshot) -> Boolean) {
        val deadline = now() + AWAIT_TIMEOUT_MS
        while (now() < deadline) {
            val snapshot = runBlocking { store.load() }
            if (snapshot != null && predicate(snapshot)) return
            Thread.sleep(POLL_MS)
        }
        throw AssertionError("snapshot never matched the expected state")
    }

    private companion object {
        const val AWAIT_TIMEOUT_MS = 10_000L
        const val POLL_MS = 100L
    }
}
