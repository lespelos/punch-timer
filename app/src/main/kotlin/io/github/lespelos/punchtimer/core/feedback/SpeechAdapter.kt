package io.github.lespelos.punchtimer.core.feedback

/** What to say, independent of language: the Android adapter maps each case to a string resource,
 *  so [WorkoutFeedback] stays JVM-testable without a `Context`. */
sealed interface Announcement {
    data class Round(
        val round: Int,
    ) : Announcement

    data object Rest : Announcement
}

interface SpeechAdapter {
    /** Speaks [announcement], interrupting any announcement still in progress. */
    fun speak(announcement: Announcement)
}
