package io.github.lespelos.punchtimer.ui.settings

import java.util.Locale

private const val MS_PER_SECOND = 1_000L

/** Warning offsets offered by the sheet, in seconds. 0 is "None": `TimerEngine` never fires a warning for it. */
@Suppress("MagicNumber") // the five choices of the design
private val WARNING_CHOICES_SECONDS = listOf(0L, 5L, 10L, 15L, 30L)

/**
 * The offsets (ms) shown in the warning sheet. A stored value that is not in the list (12 s, for example) is added in
 * order so it is displayed selected and kept until the user picks another one.
 */
fun warningChoicesMs(currentMs: Long): List<Long> =
    (WARNING_CHOICES_SECONDS.map { it * MS_PER_SECOND } + currentMs).distinct().sorted()

/** What the Warning row shows; the UI maps it to a string resource. */
sealed interface WarningSummary {
    data object None : WarningSummary

    data class Seconds(
        val value: Long,
    ) : WarningSummary

    /** A stored value that is not a whole number of seconds, shown with one decimal. */
    data class Decimal(
        val text: String,
    ) : WarningSummary
}

fun warningSummary(offsetMs: Long): WarningSummary =
    when {
        offsetMs <= 0L -> WarningSummary.None
        offsetMs % MS_PER_SECOND == 0L -> WarningSummary.Seconds(offsetMs / MS_PER_SECOND)
        else -> WarningSummary.Decimal(String.format(Locale.ROOT, "%.1f", offsetMs.toDouble() / MS_PER_SECOND))
    }
