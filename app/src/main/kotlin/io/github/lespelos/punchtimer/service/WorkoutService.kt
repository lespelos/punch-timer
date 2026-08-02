package io.github.lespelos.punchtimer.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.AndroidEntryPoint
import io.github.lespelos.punchtimer.core.audio.CueSoundPlayer
import io.github.lespelos.punchtimer.core.audio.MusicController
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val MS_PER_SECOND = 1_000L
private const val DEFAULT_ROUNDS = 1
private const val DEFAULT_PREP_SECONDS = 10
private const val DEFAULT_WORK_SECONDS = 180
private const val DEFAULT_REST_SECONDS = 60

@AndroidEntryPoint
class WorkoutService : Service() {
    @Inject
    lateinit var repository: WorkoutStateRepository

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

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val throttle = NotificationThrottle()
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
        if (intent == null) {
            // OS restarted us after a process kill (START_STICKY). There is no workout to
            // restore in this issue's scope (Phase 4 owns process-death restore) - self-stop
            // rather than risk a ForegroundServiceDidNotStartInTimeException from lingering
            // without ever calling startForeground().
            stopSelf()
            return START_STICKY
        }
        when (intent.action) {
            ACTION_START -> handleStart(intent)
            ACTION_PAUSE -> serviceScope.launch { repository.pause() }
            ACTION_RESUME -> serviceScope.launch { repository.resume() }
            ACTION_STOP ->
                serviceScope.launch {
                    repository.stop()
                    stopForegroundAndSelf()
                }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        wakeLock.unregister()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun handleStart(intent: Intent) {
        val config =
            WorkoutConfig(
                rounds = intent.getIntExtra(EXTRA_ROUNDS, DEFAULT_ROUNDS),
                prepDurationMs = intent.getIntExtra(EXTRA_PREP_SECONDS, DEFAULT_PREP_SECONDS) * MS_PER_SECOND,
                workDurationMs = intent.getIntExtra(EXTRA_WORK_SECONDS, DEFAULT_WORK_SECONDS) * MS_PER_SECOND,
                restDurationMs = intent.getIntExtra(EXTRA_REST_SECONDS, DEFAULT_REST_SECONDS) * MS_PER_SECOND,
            )
        serviceScope.launch { repository.start(config) }
    }

    private fun handleState(state: WorkoutState) {
        wakeLock.setWorkoutActive(state is WorkoutState.Running && !state.isPaused)
        when (state) {
            is WorkoutState.Running -> {
                val content = throttle.accept(state.toNotificationContent()) ?: return
                val notification = buildWorkoutNotification(this, content)
                if (!isForeground) {
                    startForeground(WORKOUT_NOTIFICATION_ID, notification)
                    isForeground = true
                } else {
                    NotificationManagerCompat.from(this).notify(WORKOUT_NOTIFICATION_ID, notification)
                }
            }
            WorkoutState.Finished -> stopForegroundAndSelf()
            WorkoutState.Idle -> Unit // explicit stop already tears the service down, above
        }
    }

    private fun stopForegroundAndSelf() {
        throttle.reset() // so a subsequent start's first content is never suppressed as "unchanged"
        if (isForeground) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForeground = false
        }
        stopSelf()
    }

    companion object {
        const val ACTION_START = "io.github.lespelos.punchtimer.action.START"
        const val ACTION_PAUSE = "io.github.lespelos.punchtimer.action.PAUSE"
        const val ACTION_RESUME = "io.github.lespelos.punchtimer.action.RESUME"
        const val ACTION_STOP = "io.github.lespelos.punchtimer.action.STOP"
        const val EXTRA_ROUNDS = "rounds"
        const val EXTRA_PREP_SECONDS = "prepSeconds"
        const val EXTRA_WORK_SECONDS = "workSeconds"
        const val EXTRA_REST_SECONDS = "restSeconds"
    }
}
