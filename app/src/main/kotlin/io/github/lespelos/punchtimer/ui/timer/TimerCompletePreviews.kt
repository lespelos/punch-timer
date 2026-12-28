@file:Suppress(
    "UnusedPrivateMember", // used by the Compose preview system
    "MagicNumber", // sample data
    "TooManyFunctions", // one preview per state
)

package io.github.lespelos.punchtimer.ui.timer

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import io.github.lespelos.punchtimer.core.data.AppTheme
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme

private val TwelveRounds =
    TimerCompleteUiState(rounds = 12, durationSeconds = 2_830, workSeconds = 2_160, restSeconds = 660)

@Composable
private fun PreviewScreen(
    state: TimerCompleteUiState,
    theme: AppTheme = AppTheme.LIGHT,
) {
    PunchTimerTheme(theme = theme) {
        TimerCompleteScreenContent(uiState = state, onDone = {}, onStartAgain = {})
    }
}

// The dark preview of the 12-round screen lives with the other dark previews (DarkThemePreviews.kt).

@Preview(name = "12 rounds", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun TimerCompleteLightPreview() = PreviewScreen(TwelveRounds)

@Preview(name = "1 round", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun TimerCompleteOneRoundPreview() =
    PreviewScreen(
        TimerCompleteUiState(rounds = 1, durationSeconds = 190, workSeconds = 180, restSeconds = 0, showRest = false),
    )

@Preview(name = "99 rounds, dark", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun TimerComplete99RoundsPreview() =
    PreviewScreen(
        TimerCompleteUiState(rounds = 99, durationSeconds = 23_410, workSeconds = 17_820, restSeconds = 5_580),
        theme = AppTheme.DARK,
    )

@Preview(name = "No rest", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun TimerCompleteNoRestPreview() =
    PreviewScreen(
        TimerCompleteUiState(
            rounds = 8,
            durationSeconds = 1_450,
            workSeconds = 1_440,
            restSeconds = 0,
            showRest = false,
        ),
    )

@Preview(name = "Small phone 360x640, 200% font", showBackground = true, widthDp = 360, heightDp = 640, fontScale = 2f)
@Composable
private fun TimerCompleteSmallLargeFontPreview() = PreviewScreen(TwelveRounds)
