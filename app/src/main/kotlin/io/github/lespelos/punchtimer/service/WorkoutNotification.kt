package io.github.lespelos.punchtimer.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.core.timer.formatDuration
import kotlin.math.ceil

private const val MS_PER_SECOND = 1_000.0
const val WORKOUT_NOTIFICATION_ID = 1
private const val WORKOUT_CHANNEL_ID = "workout"
private const val PENDING_INTENT_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

data class NotificationContent(
    val phase: Phase,
    val round: Int,
    val totalRounds: Int,
    val seconds: Int,
    val isPaused: Boolean,
)

fun WorkoutState.toNotificationContent(): NotificationContent? =
    (this as? WorkoutState.Running)?.let {
        NotificationContent(
            phase = it.phase,
            round = it.round,
            totalRounds = it.totalRounds,
            seconds = ceil(it.remainingMs / MS_PER_SECOND).toInt(),
            isPaused = it.isPaused,
        )
    }

/** Suppresses repeat notification updates whose content is unchanged from the last one shown —
 *  this equality check is the "at most 1/second" throttle: [NotificationContent.seconds] only
 *  changes once a second, so unchanged content means nothing worth re-displaying happened. */
class NotificationThrottle {
    private var last: NotificationContent? = null

    fun accept(content: NotificationContent?): NotificationContent? {
        if (content == null || content == last) return null
        last = content
        return content
    }

    fun reset() {
        last = null
    }
}

fun ensureWorkoutNotificationChannel(context: Context) {
    val channel =
        NotificationChannel(
            WORKOUT_CHANNEL_ID,
            context.getString(R.string.workout_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        )
    context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
}

fun buildWorkoutNotification(
    context: Context,
    content: NotificationContent,
): Notification {
    val pauseResumeAction =
        if (content.isPaused) {
            NotificationCompat.Action(
                0,
                context.getString(R.string.workout_notification_resume),
                servicePendingIntent(context, WorkoutService.ACTION_RESUME),
            )
        } else {
            NotificationCompat.Action(
                0,
                context.getString(R.string.workout_notification_pause),
                servicePendingIntent(context, WorkoutService.ACTION_PAUSE),
            )
        }
    val stopAction =
        NotificationCompat.Action(
            0,
            context.getString(R.string.workout_notification_stop),
            servicePendingIntent(context, WorkoutService.ACTION_STOP),
        )

    return NotificationCompat
        .Builder(context, WORKOUT_CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setContentTitle(
            context.getString(
                R.string.workout_notification_title,
                content.phase.name,
                content.round,
                content.totalRounds,
            ),
        ).setContentText(formatDuration(content.seconds))
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .addAction(pauseResumeAction)
        .addAction(stopAction)
        .build()
}

private fun servicePendingIntent(
    context: Context,
    action: String,
): PendingIntent {
    val intent = Intent(context, WorkoutService::class.java).setAction(action)
    return PendingIntent.getService(context, action.hashCode(), intent, PENDING_INTENT_FLAGS)
}
