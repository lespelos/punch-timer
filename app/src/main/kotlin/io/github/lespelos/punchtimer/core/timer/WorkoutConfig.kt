package io.github.lespelos.punchtimer.core.timer

data class WorkoutConfig(
    val rounds: Int,
    val prepDurationMs: Long,
    val workDurationMs: Long,
    val restDurationMs: Long,
    val warningOffsetMs: Long = DEFAULT_WARNING_OFFSET_MS,
) {
    init {
        require(rounds >= 1) { "rounds must be >= 1, was $rounds" }
        require(prepDurationMs >= 0) { "prepDurationMs must be >= 0, was $prepDurationMs" }
        require(workDurationMs > 0) { "workDurationMs must be > 0, was $workDurationMs" }
        require(restDurationMs >= 0) { "restDurationMs must be >= 0, was $restDurationMs" }
        require(warningOffsetMs >= 0) { "warningOffsetMs must be >= 0, was $warningOffsetMs" }
    }

    companion object {
        const val DEFAULT_WARNING_OFFSET_MS = 10_000L
    }
}
