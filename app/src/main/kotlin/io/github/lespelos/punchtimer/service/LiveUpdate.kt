package io.github.lespelos.punchtimer.service

import androidx.compose.ui.graphics.Color

/** What the status-bar chip of a Live Update (Android 16+) shows. */
enum class NotificationChip {
    /** Live countdown of the current phase. */
    COUNTDOWN,

    /** The fixed text "Paused": a countdown would keep running while the workout is not. */
    PAUSED,
}

fun NotificationContent.chip() = if (isPaused) NotificationChip.PAUSED else NotificationChip.COUNTDOWN

private const val MS_PER_SECOND = 1_000L

/**
 * Wall-clock end of the phase for the chip chronometer. Built from the whole seconds the title
 * shows (rounded up), not from the exact remaining time: the chronometer truncates, so the exact
 * value would read one second less than the title.
 */
fun NotificationContent.chipEndOfPhaseMillis(nowMillis: Long): Long = nowMillis + seconds * MS_PER_SECOND

/**
 * Colour of the single progress segment on Android 16+, or null to leave the segment uncoloured:
 * while paused the neutral colour is near-black and would vanish on a dark notification.
 */
fun NotificationContent.progressSegmentColor(): Color? = if (isPaused) null else accentColor()

/** The progress style needs a known phase length; with an unknown config there is no bar at all. */
fun NotificationContent.hasProgress(): Boolean = phaseSeconds > 0

/**
 * Tracks whether the user swiped the notification away. Android asks apps not to repost a Live
 * Update the user dismissed, so the service stops calling `notify` until the next workout; the
 * workout itself keeps running.
 */
class NotificationDismissal {
    var isDismissed = false
        private set

    fun dismiss() {
        isDismissed = true
    }

    fun reset() {
        isDismissed = false
    }
}
