package io.github.lespelos.punchtimer.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.AndroidEntryPoint
import io.github.lespelos.punchtimer.core.audio.CueSoundPlayer
import io.github.lespelos.punchtimer.core.audio.MusicController
import io.github.lespelos.punchtimer.core.data.CallPauseCoordinator
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.feedback.WorkoutFeedback
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class WorkoutService : Service() {
    @Inject
    lateinit var repository: WorkoutStateRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    // Never referenced directly below - injecting it is what makes Hilt construct this singleton,
    // which is what subscribes it (in its own init block) to repository.events. Nothing else in
    // the app injects CueSoundPlayer, so without this field cues would never play.
    @Inject
    lateinit var cuePlayer: CueSoundPlayer

    // Never referenced directly below - injecting it is what makes Hilt construct this singleton,
    // which is what subscribes it (in its own init block) to repository.events/.state and
    // SettingsRepository.musicSettings. Nothing else in the app injects MusicController, so without
    // this field music would never pause/resume/duck.
    @Inject
    lateinit var musicController: MusicController

    // Never referenced directly below - injecting it is what makes Hilt construct this singleton,
    // which is what subscribes it to CallStateSource.isInCall and SettingsRepository.appSettings.
    // Nothing else in the app injects CallPauseCoordinator, so without this field a call would
    // never pause/resume the workout.
    @Inject
    lateinit var callPauseCoordinator: CallPauseCoordinator

    // Never referenced directly below - injecting it is what makes Hilt construct this singleton,
    // which is what subscribes it to repository.events/.state and SettingsRepository.appSettings.
    // Nothing else in the app injects WorkoutFeedback, so without this field phase changes would
    // never vibrate or be announced.
    @Inject
    lateinit var workoutFeedback: WorkoutFeedback

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val throttle = NotificationThrottle()
    private val dismissal = NotificationDismissal()
    private lateinit var wakeLock: WorkoutWakeLock
    private var isForeground = false

    override fun onCreate() {
        super.onCreate()
        ensureWorkoutNotificationChannel(this)
        wakeLock = WorkoutWakeLock(this)
        wakeLock.register()
        serviceScope.launch {
            repository.state.collect { state -> handleState(state) }
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent == null || intent.action == ACTION_RESTORE) {
            // intent == null: the OS restarted us after a process kill (START_STICKY). ACTION_RESTORE:
            // MainActivity found a workout to restore on launch. Either way, rebuild it from the
            // persisted snapshot; the state collector in onCreate then promotes us to foreground.
            handleRestore()
            return START_STICKY
        }
        when (intent.action) {
            ACTION_START ->
                if (repository.state.value !is WorkoutState.Running) {
                    dismissal.reset()
                    handleStart(again = false)
                }
            ACTION_START_AGAIN ->
                if (repository.state.value !is WorkoutState.Running) {
                    dismissal.reset()
                    handleStart(again = true)
                }
            ACTION_NOTIFICATION_DISMISSED ->
                // The workout, sounds and foreground service go on; only notify() stops. A stray
                // delete intent with no workout running must not leave a service lingering.
                if (repository.state.value is WorkoutState.Running) dismissal.dismiss() else stopSelf()
            ACTION_PAUSE -> serviceScope.launch { repository.pause() }
            ACTION_RESUME -> serviceScope.launch { repository.resume() }
            ACTION_STOP -> serviceScope.launch { repository.stop() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        wakeLock.unregister()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // `again`: the workout that just finished is repeated with the config it ran with, not whatever the
    // settings say now (falling back to them if there is none, e.g. after a process kill).
    private fun handleStart(again: Boolean) {
        serviceScope.launch {
            val config =
                repository.finishedWorkout.value
                    ?.config
                    ?.takeIf { again }
                    ?: settingsRepository.workoutConfig.first()
            repository.start(config)
        }
    }

    private fun handleRestore() {
        serviceScope.launch {
            // Nothing (usable) to restore: self-stop rather than linger without ever calling
            // startForeground(), which would risk a ForegroundServiceDidNotStartInTimeException.
            if (!repository.restore()) stopSelf()
        }
    }

    private suspend fun handleState(state: WorkoutState) {
        wakeLock.setWorkoutActive(state is WorkoutState.Running && !state.isPaused)
        when (state) {
            is WorkoutState.Running -> {
                val content = throttle.accept(state.toNotificationContent(repository.activeConfig.value)) ?: return
                // Wall-clock end of the phase for the chip; kept out of NotificationContent so the
                // throttle does not let every tick through. The timer itself runs on elapsedRealtime.
                val endOfPhase = chipEndOfPhaseMillis(System.currentTimeMillis(), state.remainingMs)
                val notification = buildWorkoutNotification(this, content, endOfPhase)
                if (!isForeground) {
                    try {
                        startForeground(WORKOUT_NOTIFICATION_ID, notification)
                    } catch (e: IllegalStateException) {
                        // Android 12+ may refuse a foreground start from the background (e.g. a
                        // restart after a process kill). The restored workout keeps running in-process
                        // and MainActivity retries from the foreground on the next launch.
                        Log.w(TAG, "startForeground refused", e)
                        stopSelf()
                        return
                    }
                    isForeground = true
                } else if (!dismissal.isDismissed) {
                    NotificationManagerCompat.from(this).notify(WORKOUT_NOTIFICATION_ID, notification)
                }
            }
            WorkoutState.Finished -> {
                stopForegroundAndSelf()
                repository.stop()
            }
            WorkoutState.Idle -> if (isForeground) stopForegroundAndSelf()
        }
    }

    private fun stopForegroundAndSelf() {
        dismissal.reset()
        throttle.reset() // so a subsequent start's first content is never suppressed as "unchanged"
        if (isForeground) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForeground = false
        }
        stopSelf()
    }

    companion object {
        const val ACTION_START = "io.github.lespelos.punchtimer.action.START"
        const val ACTION_START_AGAIN = "io.github.lespelos.punchtimer.action.START_AGAIN"
        const val ACTION_PAUSE = "io.github.lespelos.punchtimer.action.PAUSE"
        const val ACTION_RESUME = "io.github.lespelos.punchtimer.action.RESUME"
        const val ACTION_STOP = "io.github.lespelos.punchtimer.action.STOP"
        const val ACTION_NOTIFICATION_DISMISSED = "io.github.lespelos.punchtimer.action.NOTIFICATION_DISMISSED"
        const val ACTION_RESTORE = "io.github.lespelos.punchtimer.action.RESTORE"
        private const val TAG = "WorkoutService"
    }
}
