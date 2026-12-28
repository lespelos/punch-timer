package io.github.lespelos.punchtimer.ui.timer

import io.github.lespelos.punchtimer.core.timer.WorkoutSummary

private const val MS_PER_SECOND = 1_000L
private const val HALF_SECOND_MS = 500L

/** What the workout complete screen shows. [rounds] is 0 while there is nothing to show. */
data class TimerCompleteUiState(
    val rounds: Int = 0,
    val durationSeconds: Int = 0,
    val workSeconds: Int = 0,
    val restSeconds: Int = 0,
    /** False when the workout has no rest to measure (rest of 0, or a single round). */
    val showRest: Boolean = true,
) {
    val hasSummary: Boolean get() = rounds > 0
}

/** The measured time, rounded to the nearest second. */
fun WorkoutSummary.toCompleteUiState() =
    TimerCompleteUiState(
        rounds = config.rounds,
        durationSeconds = durationMs.toWholeSeconds(),
        workSeconds = workMs.toWholeSeconds(),
        restSeconds = restMs.toWholeSeconds(),
        showRest = config.restDurationMs > 0 && config.rounds > 1,
    )

/** Above this many rounds the segments would be too thin to tell apart, so the ring is drawn whole. */
const val MAX_RING_SEGMENTS = 30

/** How many segments the ring is cut into: one per round, or 0 for a continuous ring (a single round,
 *  or more rounds than [MAX_RING_SEGMENTS]). */
fun ringSegmentCount(rounds: Int): Int = if (rounds in 2..MAX_RING_SEGMENTS) rounds else 0

private fun Long.toWholeSeconds(): Int = ((this + HALF_SECOND_MS) / MS_PER_SECOND).toInt()
