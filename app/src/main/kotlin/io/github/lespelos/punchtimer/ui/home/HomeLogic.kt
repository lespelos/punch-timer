package io.github.lespelos.punchtimer.ui.home

import io.github.lespelos.punchtimer.core.data.MusicSettings
import io.github.lespelos.punchtimer.core.timer.Phase

/** Pure helpers behind the Home screen (presets, total, strip, music choice); no Android or Compose imports. */

const val MIN_ROUNDS = 1
const val MAX_ROUNDS = 99
const val MAX_STRIP_ROUNDS = 30

/** A built-in workout preset. Kept in [HOME_PRESETS] only, so Phase 5 (#5) can replace the list. */
data class HomePreset(
    val id: String,
    val rounds: Int,
    val prepSeconds: Int,
    val workSeconds: Int,
    val restSeconds: Int,
)

val HOME_PRESETS: List<HomePreset> =
    listOf(
        HomePreset("boxing", rounds = 12, prepSeconds = 10, workSeconds = 180, restSeconds = 60),
        HomePreset("tabata", rounds = 8, prepSeconds = 10, workSeconds = 20, restSeconds = 10),
        HomePreset("hiit", rounds = 10, prepSeconds = 10, workSeconds = 40, restSeconds = 20),
    )

/** `prep + rounds × work + (rounds − 1) × rest`: no rest after the final round, as in `TimerEngine`. */
fun totalSeconds(
    rounds: Int,
    prepSeconds: Int,
    workSeconds: Int,
    restSeconds: Int,
): Int = prepSeconds + rounds * workSeconds + (rounds - 1).coerceAtLeast(0) * restSeconds

/** The preset whose four values all match, or null. */
fun matchingPreset(
    rounds: Int,
    prepSeconds: Int,
    workSeconds: Int,
    restSeconds: Int,
): HomePreset? =
    HOME_PRESETS.firstOrNull {
        it.rounds == rounds &&
            it.prepSeconds == prepSeconds &&
            it.workSeconds == workSeconds &&
            it.restSeconds == restSeconds
    }

/** `+` never lowers a stored value above [MAX_ROUNDS]; the button is disabled there anyway. */
fun incrementRounds(rounds: Int): Int = if (rounds >= MAX_ROUNDS) rounds else rounds + 1

fun decrementRounds(rounds: Int): Int = (rounds - 1).coerceAtLeast(MIN_ROUNDS)

/** One block of the decorative sequence strip. */
data class StripBlock(
    val phase: Phase,
    val seconds: Int,
)

/** Alternating work/rest blocks; draws at most [MAX_STRIP_ROUNDS] rounds, skips zero rests and the trailing rest. */
fun stripBlocks(
    rounds: Int,
    workSeconds: Int,
    restSeconds: Int,
): List<StripBlock> {
    val drawn = rounds.coerceIn(MIN_ROUNDS, MAX_STRIP_ROUNDS)
    return buildList {
        for (round in 1..drawn) {
            add(StripBlock(Phase.WORK, workSeconds))
            val isLastOfWorkout = round == rounds
            if (!isLastOfWorkout && restSeconds > 0) add(StripBlock(Phase.REST, restSeconds))
        }
    }
}

/** The three options of the "Pause music" selector. */
enum class MusicChoice(
    val pauseDuringRest: Boolean,
    val pauseDuringWork: Boolean,
) {
    DURING_REST(pauseDuringRest = true, pauseDuringWork = false),
    DURING_WORK(pauseDuringRest = false, pauseDuringWork = true),
    NEVER(pauseDuringRest = false, pauseDuringWork = false),
}

/** Null when both booleans are on (reachable from Settings): no option is shown selected. */
fun musicChoiceOf(settings: MusicSettings): MusicChoice? =
    MusicChoice.entries.firstOrNull {
        it.pauseDuringRest == settings.pauseDuringRest && it.pauseDuringWork == settings.pauseDuringWork
    }
