package io.github.lespelos.punchtimer.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat

private const val WAKE_LOCK_TAG = "PunchTimer:workout"

// Continuously re-acquired (see update()) roughly every tick while a workout is active with the
// screen off, so this is never actually reached in normal operation - it only bounds how long the
// CPU could stay awake if something stops calling setWorkoutActive/update entirely (e.g. a stalled
// dispatcher), rather than needing to cover a full workout's duration.
private const val WAKE_LOCK_TIMEOUT_MS = 60_000L

/** Holds a partial wake lock only while a workout is actively running (not paused) AND the screen
 *  is off. Those are the two conditions under which the tick loop's `delay()` - a `Handler`
 *  callback under the hood - would otherwise stall until something else wakes the CPU, delaying
 *  phase-change audio cues and notification updates by however long the CPU slept (issue #16:
 *  observed as tens of seconds to over a minute of drift on a screen-off run). Screen-on periods
 *  never need it: the CPU doesn't sleep while the screen is on. */
class WorkoutWakeLock(
    private val context: Context,
) {
    private val powerManager = context.getSystemService(PowerManager::class.java)
    private val wakeLock =
        powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
            setReferenceCounted(false)
        }

    private var screenOn = powerManager.isInteractive
    private var workoutActive = false

    private val screenReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                screenOn = intent.action == Intent.ACTION_SCREEN_ON
                update()
            }
        }

    fun register() {
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
        ContextCompat.registerReceiver(context, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun unregister() {
        context.unregisterReceiver(screenReceiver)
        if (wakeLock.isHeld) wakeLock.release()
    }

    fun setWorkoutActive(active: Boolean) {
        workoutActive = active
        update()
    }

    private fun update() {
        val shouldHold = workoutActive && !screenOn
        if (shouldHold) {
            wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS)
        } else if (wakeLock.isHeld) {
            wakeLock.release()
        }
    }
}
