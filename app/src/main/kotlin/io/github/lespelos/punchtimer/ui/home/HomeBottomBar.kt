package io.github.lespelos.punchtimer.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.timer.formatDuration
import io.github.lespelos.punchtimer.ui.theme.mainButtonColors
import io.github.lespelos.punchtimer.ui.theme.markerColor

private val START_HEIGHT = 76.dp
private val START_SHAPE = RoundedCornerShape(38.dp)
private val STRIP_HEIGHT = 22.dp
private val STRIP_SHAPE = RoundedCornerShape(6.dp)

@Composable
fun HomeBottomBar(
    uiState: HomeUiState,
    onStart: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                SequenceStrip(uiState.stripBlocks, Modifier.weight(1f))
                Text(
                    stringResource(R.string.home_total, formatDuration(uiState.totalSeconds)),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            Button(
                onClick = onStart,
                enabled = uiState.canStart,
                shape = START_SHAPE,
                colors = mainButtonColors(),
                modifier = Modifier.fillMaxWidth().height(START_HEIGHT),
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(32.dp))
                Text(
                    stringResource(R.string.home_action_start),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        }
    }
}

/** Decorative: work/rest blocks proportional to their durations, hidden from TalkBack. */
@Composable
private fun SequenceStrip(
    blocks: List<StripBlock>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .height(STRIP_HEIGHT)
                .clip(STRIP_SHAPE)
                .clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        blocks.forEach { block ->
            Box(
                Modifier
                    .weight(block.seconds.toFloat())
                    .height(STRIP_HEIGHT)
                    .background(markerColor(block.phase)),
            )
        }
    }
}
