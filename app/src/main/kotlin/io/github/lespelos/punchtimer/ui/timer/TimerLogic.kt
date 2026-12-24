package io.github.lespelos.punchtimer.ui.timer

import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig

private const val MS_PER_SECOND = 1_000L
private const val SCALE_FIVE_CHARS = 0.8f
private const val SCALE_SIX_CHARS = 0.65f
private const val SCALE_LONGER = 0.5f
private const val MAX_FULL_SIZE_CHARS = 4
private const val FIVE_CHARS = 5
private const val SIX_CHARS = 6

/** What comes after the current phase, shown under the ring. */
sealed interface NextStep {
    data class Work(
        val seconds: Int,
    ) : NextStep

    data class Rest(
        val seconds: Int,
    ) : NextStep

    data object LastRound : NextStep
}

fun phaseDurationMs(
    phase: Phase,
    config: WorkoutConfig,
): Long =
    when (phase) {
        Phase.PREP -> config.prepDurationMs
        Phase.WORK -> config.workDurationMs
        Phase.REST -> config.restDurationMs
    }

/** Fraction of the ring still filled: 1 at the start of a phase, 0 at its end. */
fun ringProgress(
    remainingMs: Long,
    totalMs: Long,
): Float = if (totalMs <= 0) 0f else (remainingMs.toFloat() / totalMs).coerceIn(0f, 1f)

/** There is no rest after the final round, and a zero rest leads straight into the next work. */
fun nextStep(
    phase: Phase,
    round: Int,
    config: WorkoutConfig,
): NextStep {
    val work = NextStep.Work((config.workDurationMs / MS_PER_SECOND).toInt())
    return when (phase) {
        Phase.PREP, Phase.REST -> work
        Phase.WORK ->
            when {
                round >= config.rounds -> NextStep.LastRound
                config.restDurationMs > 0 -> NextStep.Rest((config.restDurationMs / MS_PER_SECOND).toInt())
                else -> work
            }
    }
}

/** Size factor so a long countdown such as `61:01` stays inside the ring instead of wrapping. */
fun countdownScale(text: String): Float =
    when {
        text.length <= MAX_FULL_SIZE_CHARS -> 1f
        text.length == FIVE_CHARS -> SCALE_FIVE_CHARS
        text.length == SIX_CHARS -> SCALE_SIX_CHARS
        else -> SCALE_LONGER
    }
