package io.github.lespelos.punchtimer.ui.home

/**
 * Typed Home state, derived from the persisted config (DataStore is the single source of truth).
 * [loaded] stays false until the stored config has been read, which keeps Start disabled.
 */
data class HomeUiState(
    val loaded: Boolean = false,
    val rounds: Int = MIN_ROUNDS,
    val prepSeconds: Int = 0,
    val workSeconds: Int = 1,
    val restSeconds: Int = 0,
    /** Null when both pause booleans are on (set in Settings): no option shown selected. */
    val musicChoice: MusicChoice? = null,
) {
    val canStart: Boolean get() = loaded
    val totalSeconds: Int get() = totalSeconds(rounds, prepSeconds, workSeconds, restSeconds)
    val selectedPreset: HomePreset? get() = matchingPreset(rounds, prepSeconds, workSeconds, restSeconds)
    val canDecrementRounds: Boolean get() = rounds > MIN_ROUNDS
    val canIncrementRounds: Boolean get() = rounds < MAX_ROUNDS
    val stripBlocks: List<StripBlock> get() = stripBlocks(rounds, workSeconds, restSeconds)
}
