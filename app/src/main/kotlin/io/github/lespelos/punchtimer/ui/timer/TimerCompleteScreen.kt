package io.github.lespelos.punchtimer.ui.timer

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.service.WorkoutService
import io.github.lespelos.punchtimer.ui.theme.BarlowCondensedFamily
import io.github.lespelos.punchtimer.ui.theme.mainButtonColors

private const val TITLE_SIZE = 60
private val SCREEN_PADDING = 24.dp
private val MAX_RING_SIZE = 320.dp
private val DONE_MIN_HEIGHT = 72.dp
private val DONE_SHAPE = RoundedCornerShape(36.dp)
private val MIN_TOUCH_TARGET = 48.dp

@Composable
fun TimerCompleteScreen(
    onDone: () -> Unit,
    onStartAgain: () -> Unit,
    viewModel: TimerCompleteViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    // Nothing to show means the process died while this screen was open: there is no summary any more.
    LaunchedEffect(uiState.hasSummary) { if (!uiState.hasSummary) onDone() }
    BackHandler(onBack = onDone)

    TimerCompleteScreenContent(
        uiState = uiState,
        onDone = onDone,
        onStartAgain = {
            val intent =
                Intent(context, WorkoutService::class.java).apply {
                    action = WorkoutService.ACTION_START_AGAIN
                }
            ContextCompat.startForegroundService(context, intent)
            onStartAgain()
        },
    )
}

@Composable
fun TimerCompleteScreenContent(
    uiState: TimerCompleteUiState,
    onDone: () -> Unit,
    onStartAgain: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        // The summary scrolls (small screens, large font); the actions below it always stay reachable.
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val ringSize = minOf(MAX_RING_SIZE, maxWidth - SCREEN_PADDING * 2)
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight)
                        .padding(horizontal = SCREEN_PADDING, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            ) {
                Text(
                    text = stringResource(R.string.timer_complete_title),
                    fontFamily = BarlowCondensedFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = TITLE_SIZE.sp,
                    lineHeight = TITLE_SIZE.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                RoundsRing(rounds = uiState.rounds, ringSize = ringSize)
                SummaryCard(uiState = uiState)
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = SCREEN_PADDING, end = SCREEN_PADDING, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onDone,
                shape = DONE_SHAPE,
                colors = mainButtonColors(),
                modifier = Modifier.fillMaxWidth().heightIn(min = DONE_MIN_HEIGHT),
            ) {
                Text(
                    stringResource(R.string.timer_complete_done),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            TextButton(onClick = onStartAgain, modifier = Modifier.heightIn(min = MIN_TOUCH_TARGET)) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(24.dp))
                Text(
                    stringResource(R.string.timer_complete_start_again),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}
