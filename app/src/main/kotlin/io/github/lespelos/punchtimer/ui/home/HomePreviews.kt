package io.github.lespelos.punchtimer.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.lespelos.punchtimer.core.data.AppTheme
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme

private val NO_ACTIONS = HomeActions({}, {}, {}, {}, {}, {})

@Preview(showBackground = true, widthDp = 360, heightDp = 780)
@Composable
@Suppress("UnusedPrivateMember") // Used by Compose preview system
private fun HomeLightPreview() {
    HomePreview(AppTheme.LIGHT, previewState(HOME_PRESETS[0]))
}

@Preview(showBackground = true, widthDp = 360, heightDp = 780)
@Composable
@Suppress("UnusedPrivateMember", "MagicNumber") // Used by Compose preview system; sample data
private fun HomeDarkPreview() {
    HomePreview(AppTheme.DARK, previewState(HOME_PRESETS[1]).copy(workSeconds = 47, musicChoice = MusicChoice.NEVER))
}

private fun previewState(preset: HomePreset) =
    HomeUiState(
        loaded = true,
        rounds = preset.rounds,
        prepSeconds = preset.prepSeconds,
        workSeconds = preset.workSeconds,
        restSeconds = preset.restSeconds,
        musicChoice = MusicChoice.DURING_REST,
    )

@Composable
private fun HomePreview(
    theme: AppTheme,
    state: HomeUiState,
) {
    PunchTimerTheme(theme = theme) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    HomeSetupContent(uiState = state, actions = NO_ACTIONS)
                }
                HomeBottomBar(uiState = state, onStart = {})
            }
        }
    }
}
