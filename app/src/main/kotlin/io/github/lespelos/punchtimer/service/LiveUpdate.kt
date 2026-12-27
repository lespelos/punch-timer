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

private const val ROUND_UP_TO_SECOND_MS = 999L

/**
 * Wall-clock end of the phase for the system countdown (notification header and status-bar chip).
 * The title rounds the remaining time up to whole seconds, while the system rounds it down. Adding
 * 999 ms to the exact end turns the system's rounding down into the title's rounding up, whatever
 * the time the system takes to display the notification.
 */
fun chipEndOfPhaseMillis(
    nowMillis: Long,
    remainingMs: Long,
): Long = nowMillis + remainingMs + ROUND_UP_TO_SECOND_MS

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
