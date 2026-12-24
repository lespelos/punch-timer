package io.github.lespelos.punchtimer.ui.timer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.ui.theme.OnPhasePaused
import io.github.lespelos.punchtimer.ui.theme.PhasePaused
import io.github.lespelos.punchtimer.ui.theme.onPhaseColor
import io.github.lespelos.punchtimer.ui.theme.phaseColor

private const val TITLE_SIZE_NORMAL = 72
private const val TITLE_SIZE_COMPACT = 48
private val COMPACT_HEIGHT = 700.dp
private val PORTRAIT_SIDE_PADDING = 24.dp

// Vertical space the ring cannot use in portrait: title, round, next step, music, controls, paddings.
private val PORTRAIT_RESERVED_HEIGHT = 400.dp
private val MIN_RING_SIZE = 180.dp

@Composable
fun TimerScreen(
    onWorkoutComplete: () -> Unit,
    onWorkoutStopped: () -> Unit,
    viewModel: TimerViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.navEvents.collect { event ->
            when (event) {
                TimerNavEvent.NavigateToComplete -> onWorkoutComplete()
                TimerNavEvent.NavigateToHome -> onWorkoutStopped()
            }
        }
    }

    BackHandler(enabled = !uiState.isStarting) { viewModel.onStopClick() }
    KeepScreenOnEffect(enabled = uiState.keepScreenOn && !uiState.isStarting)

    TimerScreenContent(
        uiState = uiState,
        onPauseResumeClick = viewModel::onPauseResumeClick,
        onSkipClick = viewModel::onSkipClick,
        onStopClick = viewModel::onStopClick,
        onConfirmStop = viewModel::onConfirmStop,
        onCancelStop = viewModel::onCancelStop,
    )
}

@Composable
@Suppress("LongParameterList") // Callbacks for all control actions are needed
fun TimerScreenContent(
    uiState: TimerUiState,
    onPauseResumeClick: () -> Unit,
    onSkipClick: () -> Unit,
    onStopClick: () -> Unit,
    onConfirmStop: () -> Unit,
    onCancelStop: () -> Unit,
) {
    if (uiState.isStarting) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val background = if (uiState.isPaused) PhasePaused else phaseColor(uiState.phase)
    val content = if (uiState.isPaused) OnPhasePaused else onPhaseColor(uiState.phase)
    val parts = TimerParts(uiState, content, background, onPauseResumeClick, onSkipClick, onStopClick)

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(background).safeDrawingPadding(),
    ) {
        if (maxWidth > maxHeight) {
            LandscapeLayout(parts, maxHeight)
        } else {
            PortraitLayout(parts, maxWidth, maxHeight)
        }
    }

    if (uiState.showStopConfirmation) {
        StopConfirmationDialog(onConfirm = onConfirmStop, onKeepGoing = onCancelStop)
    }
}

/** What both layouts show, so portrait and landscape only differ in how they arrange it. */
private class TimerParts(
    val uiState: TimerUiState,
    val content: Color,
    val background: Color,
    val onPauseResumeClick: () -> Unit,
    val onSkipClick: () -> Unit,
    val onStopClick: () -> Unit,
)

@Composable
private fun TimerParts.Header(
    titleSize: Int,
    modifier: Modifier = Modifier,
) {
    PhaseHeader(
        title = headerTitle(uiState),
        subtitle = headerSubtitle(uiState),
        contentColor = content,
        titleSize = titleSize,
        modifier = modifier,
    )
}

@Composable
private fun TimerParts.Ring(size: Dp) {
    CountdownRing(
        progress = uiState.progress,
        remainingSeconds = uiState.remainingSeconds,
        contentColor = content,
        ringSize = size,
    )
}

@Composable
private fun TimerParts.Controls(modifier: Modifier = Modifier) {
    ControlRow(
        isPaused = uiState.isPaused,
        contentColor = content,
        backgroundColor = background,
        onPauseResumeClick = onPauseResumeClick,
        onSkipClick = onSkipClick,
        onStopClick = onStopClick,
        modifier = modifier,
    )
}

/** Text and ring scroll if the font is huge; the controls are pinned below and never hidden. */
@Composable
private fun PortraitLayout(
    parts: TimerParts,
    width: Dp,
    height: Dp,
) {
    val ringSize = minOf(RING_DESIGN_SIZE, width - PORTRAIT_SIDE_PADDING * 2, height - PORTRAIT_RESERVED_HEIGHT)
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = PORTRAIT_SIDE_PADDING, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            parts.Header(titleSize = if (height < COMPACT_HEIGHT) TITLE_SIZE_COMPACT else TITLE_SIZE_NORMAL)
            Spacer(Modifier.height(16.dp))
            parts.Ring(ringSize.coerceAtLeast(MIN_RING_SIZE))
            Spacer(Modifier.height(16.dp))
            NextStepText(parts.uiState.nextStep, parts.content)
            Spacer(Modifier.height(8.dp))
            MusicStatus(parts.uiState.isMusicPausedByUs, parts.uiState.isDucking, parts.content)
        }
        Spacer(Modifier.height(12.dp))
        parts.Controls()
    }
}

/** Text left, ring in the middle, controls right: nothing needs scrolling at 360dp of height. */
@Composable
private fun LandscapeLayout(
    parts: TimerParts,
    height: Dp,
) {
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            parts.Header(titleSize = TITLE_SIZE_COMPACT)
            NextStepText(parts.uiState.nextStep, parts.content)
            MusicStatus(parts.uiState.isMusicPausedByUs, parts.uiState.isDucking, parts.content)
        }
        parts.Ring(minOf(RING_DESIGN_SIZE, height - 24.dp).coerceAtLeast(MIN_RING_SIZE))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            parts.Controls()
        }
    }
}

@Composable
private fun headerTitle(uiState: TimerUiState): String =
    stringResource(if (uiState.isPaused) R.string.timer_phase_paused else phaseTitleRes(uiState.phase))

/** Running: `Round 3 of 12` (nothing during prep). Paused: `Work, round 3 of 12`. */
@Composable
private fun headerSubtitle(uiState: TimerUiState): String {
    val phaseName = stringResource(phaseTitleRes(uiState.phase))
    return when {
        uiState.phase == Phase.PREP -> if (uiState.isPaused) phaseName else ""
        uiState.isPaused ->
            stringResource(R.string.timer_paused_subtitle, phaseName, uiState.round, uiState.totalRounds)
        else -> stringResource(R.string.timer_round_of, uiState.round, uiState.totalRounds)
    }
}

/** Holds the screen awake for as long as [enabled] is true (the window's `FLAG_KEEP_SCREEN_ON`, via
 *  [View.keepScreenOn]); released again on toggle-off and when the Timer screen leaves composition. */
@Composable
private fun KeepScreenOnEffect(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}
