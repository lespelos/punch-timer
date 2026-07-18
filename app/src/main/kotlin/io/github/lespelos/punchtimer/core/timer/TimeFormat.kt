package io.github.lespelos.punchtimer.core.timer

import java.util.Locale

private const val SECONDS_PER_MINUTE = 60

/**
 * Formats a duration in whole seconds as "M:SS", e.g. 180 -> "3:00".
 * Minutes are not capped (3661 -> "61:01").
 */
fun formatDuration(totalSeconds: Int): String {
    require(totalSeconds >= 0) { "totalSeconds must be >= 0, was $totalSeconds" }
    val minutes = totalSeconds / SECONDS_PER_MINUTE
    val seconds = totalSeconds % SECONDS_PER_MINUTE
    return String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
}
