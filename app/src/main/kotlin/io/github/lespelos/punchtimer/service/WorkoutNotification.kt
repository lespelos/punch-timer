package io.github.lespelos.punchtimer.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import io.github.lespelos.punchtimer.MainActivity
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.core.timer.formatDuration
import io.github.lespelos.punchtimer.ui.theme.PhasePaused
import io.github.lespelos.punchtimer.ui.theme.PhasePrep
import io.github.lespelos.punchtimer.ui.theme.PhaseRest
import io.github.lespelos.punchtimer.ui.theme.PhaseWork
import io.github.lespelos.punchtimer.ui.timer.NextStep
import io.github.lespelos.punchtimer.ui.timer.nextStep
import io.github.lespelos.punchtimer.ui.timer.phaseDurationMs
import kotlin.math.ceil

private const val MS_PER_SECOND = 1_000.0
private const val MS_PER_MILLI = 1_000L
const val WORKOUT_NOTIFICATION_ID = 1
private const val WORKOUT_CHANNEL_ID = "workout"
private const val PENDING_INTENT_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

/**
 * What the notification shows. [phaseSeconds] and [next] come from the config the workout was
 * started with; both are absent (0 / null) if that config is not known, and the notification then
 * shows no progress bar and no next step.
 */
data class NotificationContent(
    val phase: Phase,
    val round: Int,
    val totalRounds: Int,
    val seconds: Int,
    val isPaused: Boolean,
    val phaseSeconds: Int = 0,
    val next: NextStep? = null,
)

fun WorkoutState.toNotificationContent(config: WorkoutConfig? = null): NotificationContent? =
    (this as? WorkoutState.Running)?.let {
        NotificationContent(
            phase = it.phase,
            round = it.round,
            totalRounds = it.totalRounds,
            seconds = ceil(it.remainingMs / MS_PER_SECOND).toInt(),
            isPaused = it.isPaused,
            phaseSeconds = config?.let { c -> (phaseDurationMs(it.phase, c) / MS_PER_MILLI).toInt() } ?: 0,
            next = config?.let { c -> nextStep(it.phase, it.round, c) },
        )
    }

/** Resolves the notification strings; the Android implementation reads `strings.xml`. */
interface NotificationStrings {
    fun phaseLabel(phase: Phase): String

    fun runningTitle(
        time: String,
        phaseLabel: String,
    ): String

    fun pausedTitle(time: String): String

    fun prepText(workTime: String): String

    fun roundNextWork(
        round: Int,
        total: Int,
        workTime: String,
    ): String

    fun roundNextRest(
        round: Int,
        total: Int,
        restTime: String,
    ): String

    fun roundLast(
        round: Int,
        total: Int,
    ): String

    fun round(
        round: Int,
        total: Int,
    ): String

    fun pausedText(
        phaseLabel: String,
        round: Int,
        total: Int,
    ): String
}

data class NotificationText(
    val title: String,
    val text: String,
)

fun NotificationContent.toText(strings: NotificationStrings): NotificationText {
    val time = formatDuration(seconds)
    val label = strings.phaseLabel(phase)
    if (isPaused) {
        return NotificationText(strings.pausedTitle(time), strings.pausedText(label, round, totalRounds))
    }
    val text =
        when (val step = next) {
            null -> strings.round(round, totalRounds)
            NextStep.LastRound -> strings.roundLast(round, totalRounds)
            is NextStep.Work ->
                if (phase == Phase.PREP) {
                    strings.prepText(formatDuration(step.seconds))
                } else {
                    strings.roundNextWork(round, totalRounds, formatDuration(step.seconds))
                }
            is NextStep.Rest -> strings.roundNextRest(round, totalRounds, formatDuration(step.seconds))
        }
    return NotificationText(strings.runningTitle(time, label), text)
}

/** Progress colour: amber for prep, red for work, green for rest, neutral while paused. */
fun NotificationContent.accentColor(): Color =
    when {
        isPaused -> PhasePaused
        phase == Phase.PREP -> PhasePrep
        phase == Phase.WORK -> PhaseWork
        else -> PhaseRest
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
        ).apply { lockscreenVisibility = Notification.VISIBILITY_PUBLIC }
    context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
}

fun buildWorkoutNotification(
    context: Context,
    content: NotificationContent,
    endOfPhaseMillis: Long,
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

    val text = content.toText(AndroidNotificationStrings(context))
    val builder =
        NotificationCompat
            .Builder(context, WORKOUT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(text.title)
            .setContentText(text.text)
            .setColor(content.accentColor().toArgb())
            .setContentIntent(openAppPendingIntent(context))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setDeleteIntent(servicePendingIntent(context, WorkoutService.ACTION_NOTIFICATION_DISMISSED))
            .setRequestPromotedOngoing(true)
            .addAction(pauseResumeAction)
            .addAction(stopAction)
    // The bar shows the time left, like the ring on the timer screen.
    if (content.hasProgress()) {
        val left = content.seconds.coerceIn(0, content.phaseSeconds)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            // API 36+: one coloured segment, so the bar colour does not depend on how setColor is applied.
            val segment = NotificationCompat.ProgressStyle.Segment(content.phaseSeconds)
            content.progressSegmentColor()?.let { segment.setColor(it.toArgb()) }
            builder.setStyle(
                NotificationCompat
                    .ProgressStyle()
                    .setProgressSegments(listOf(segment))
                    .setProgress(left),
            )
        } else {
            builder.setProgress(content.phaseSeconds, left, false)
        }
    }
    applyChip(context, builder, content, endOfPhaseMillis)
    return builder.build()
}

/** Status-bar chip of a Live Update. Ignored by systems that do not promote the notification. */
private fun applyChip(
    context: Context,
    builder: NotificationCompat.Builder,
    content: NotificationContent,
    endOfPhaseMillis: Long,
) {
    when (content.chip()) {
        NotificationChip.COUNTDOWN ->
            builder
                .setWhen(endOfPhaseMillis)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        NotificationChip.PAUSED ->
            builder
                .setShowWhen(false)
                .setShortCriticalText(context.getString(R.string.workout_notification_chip_paused))
    }
}

private class AndroidNotificationStrings(
    private val context: Context,
) : NotificationStrings {
    override fun phaseLabel(phase: Phase) =
        context.getString(
            when (phase) {
                Phase.PREP -> R.string.timer_phase_prep
                Phase.WORK -> R.string.timer_phase_work
                Phase.REST -> R.string.timer_phase_rest
            },
        )

    override fun runningTitle(
        time: String,
        phaseLabel: String,
    ) = context.getString(R.string.workout_notification_title_running, time, phaseLabel)

    override fun pausedTitle(time: String) = context.getString(R.string.workout_notification_title_paused, time)

    override fun prepText(workTime: String) = context.getString(R.string.workout_notification_text_prep, workTime)

    override fun roundNextWork(
        round: Int,
        total: Int,
        workTime: String,
    ) = context.getString(R.string.workout_notification_text_next_work, round, total, workTime)

    override fun roundNextRest(
        round: Int,
        total: Int,
        restTime: String,
    ) = context.getString(R.string.workout_notification_text_next_rest, round, total, restTime)

    override fun roundLast(
        round: Int,
        total: Int,
    ) = context.getString(R.string.workout_notification_text_last_round, round, total)

    override fun round(
        round: Int,
        total: Int,
    ) = context.getString(R.string.workout_notification_text_round, round, total)

    override fun pausedText(
        phaseLabel: String,
        round: Int,
        total: Int,
    ) = context.getString(R.string.workout_notification_text_paused, phaseLabel, round, total)
}

/** Single-top launch of the one activity: brings the running workout forward without a second instance. */
private fun openAppPendingIntent(context: Context): PendingIntent {
    val intent =
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    return PendingIntent.getActivity(context, 0, intent, PENDING_INTENT_FLAGS)
}

private fun servicePendingIntent(
    context: Context,
    action: String,
): PendingIntent {
    val intent = Intent(context, WorkoutService::class.java).setAction(action)
    return PendingIntent.getService(context, action.hashCode(), intent, PENDING_INTENT_FLAGS)
}
