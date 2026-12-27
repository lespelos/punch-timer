package io.github.lespelos.punchtimer.core.timer

/** What a finished workout actually took: the config it was started with and the time really spent in
 *  each phase type (measured from `elapsedRealtime`, so a skipped phase counts only up to the skip and
 *  paused time counts for nothing). */
data class WorkoutSummary(
    val config: WorkoutConfig,
    val prepMs: Long,
    val workMs: Long,
    val restMs: Long,
) {
    /** Prep + work + rest; exceeds `workMs + restMs` by the prep time. */
    val durationMs: Long get() = prepMs + workMs + restMs
}
