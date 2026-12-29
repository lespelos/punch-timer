package io.github.lespelos.punchtimer.core.audio

import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.timer.Phase

/** One sound per workout event. Declaration order is the preload order (and, in tests, the sound id order). */
enum class Cue(
    val rawResId: Int,
) {
    /** A work phase begins (after prep or after rest). */
    ROUND_START(R.raw.round_start),

    /** A work phase ends and rest begins. */
    ROUND_END(R.raw.round_end),

    /** The warning offset is reached during work. */
    WORK_WARNING(R.raw.work_warning),

    /** The warning offset is reached during rest (or prep). */
    REST_WARNING(R.raw.rest_warning),

    /** One of the last three seconds of any phase. */
    COUNTDOWN_TICK(R.raw.countdown_tick),

    /** The last round ended. */
    WORKOUT_COMPLETE(R.raw.workout_complete),
}

/** The cue for a phase that just began: the bell for work, the end-of-round bell for rest. Prep is only ever the
 *  first phase, which the engine never announces, so it has none. */
internal fun cueForPhaseStart(phase: Phase): Cue? =
    when (phase) {
        Phase.WORK -> Cue.ROUND_START
        Phase.REST -> Cue.ROUND_END
        Phase.PREP -> null
    }

/** Warning during work gets the sharper cue; during rest (or prep) the softer "get ready" one. When the phase is
 *  unknown the work one is the safe default. */
internal fun warningCue(phase: Phase?): Cue =
    if (phase == Phase.REST || phase == Phase.PREP) Cue.REST_WARNING else Cue.WORK_WARNING
