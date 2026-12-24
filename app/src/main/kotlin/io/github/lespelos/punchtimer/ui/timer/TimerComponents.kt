package io.github.lespelos.punchtimer.ui.timer

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.formatDuration
import io.github.lespelos.punchtimer.ui.theme.BarlowCondensedFamily
import io.github.lespelos.punchtimer.ui.theme.DangerRed
import io.github.lespelos.punchtimer.ui.theme.Ink

/** Design size of the ring (the maquette's 364dp); everything inside it scales from this. */
internal val RING_DESIGN_SIZE = 364.dp
private val RING_DESIGN_STROKE = 20.dp
private const val RING_TRACK_ALPHA = 0.25f
private const val COUNTDOWN_TO_RING = 142f / 364f
private const val FULL_CIRCLE_DEGREES = 360f
private const val START_ANGLE = -90f

internal val MAIN_BUTTON_SIZE = 136.dp
internal val SIDE_BUTTON_SIZE = 72.dp
private val SIDE_BUTTON_COLUMN_WIDTH = 88.dp
private val SIDE_BUTTON_BORDER = 2.5.dp
private val MUSIC_ROW_HEIGHT = 32.dp

/** Title and subtitle as one polite live region: TalkBack announces a change of phase, round or
 *  paused state, and never the per-second countdown. */
@Composable
internal fun PhaseHeader(
    title: String,
    subtitle: String,
    contentColor: Color,
    titleSize: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            color = contentColor,
            fontFamily = BarlowCondensedFamily,
            fontWeight = FontWeight.Bold,
            fontSize = titleSize.sp,
            lineHeight = titleSize.sp,
            maxLines = 1,
        )
        Text(
            text = subtitle.ifEmpty { " " }, // keeps the height when there is no round (prep)
            color = contentColor,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** The ring plus the countdown. [progress] is the filled fraction (1 = full); the countdown keeps a
 *  constant pixel size whatever the font scale and shrinks for long values such as `61:01`. */
@Composable
internal fun CountdownRing(
    progress: Float,
    remainingSeconds: Int,
    contentColor: Color,
    ringSize: Dp,
    modifier: Modifier = Modifier,
) {
    val text = formatDuration(remainingSeconds)
    // Dp.toSp() divides out the font scale, so the number keeps its size in pixels at 200 % text.
    val countdownSize = with(LocalDensity.current) { (ringSize * COUNTDOWN_TO_RING * countdownScale(text)).toSp() }
    val strokeWidth = RING_DESIGN_STROKE * (ringSize / RING_DESIGN_SIZE)
    Box(modifier = modifier.size(ringSize), contentAlignment = Alignment.Center) {
        // Decorative: the countdown text carries the information.
        Canvas(modifier = Modifier.size(ringSize).clearAndSetSemantics { }) {
            val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
            val inset = stroke.width / 2
            val arcSize = Size(size.width - stroke.width, size.height - stroke.width)
            drawArc(
                color = contentColor.copy(alpha = RING_TRACK_ALPHA),
                startAngle = 0f,
                sweepAngle = FULL_CIRCLE_DEGREES,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = stroke,
            )
            if (progress > 0f) {
                drawArc(
                    color = contentColor,
                    startAngle = START_ANGLE,
                    sweepAngle = FULL_CIRCLE_DEGREES * progress,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = stroke,
                )
            }
        }
        Text(
            text = text,
            color = contentColor,
            fontFamily = BarlowCondensedFamily,
            fontWeight = FontWeight.Bold,
            fontSize = countdownSize,
            lineHeight = countdownSize,
            style = TextStyle(fontFeatureSettings = "tnum"), // tabular figures: digits do not move
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun NextStepText(
    nextStep: NextStep?,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    val text =
        when (nextStep) {
            is NextStep.Work -> stringResource(R.string.timer_next_work, formatDuration(nextStep.seconds))
            is NextStep.Rest -> stringResource(R.string.timer_next_rest, formatDuration(nextStep.seconds))
            NextStep.LastRound -> stringResource(R.string.timer_last_round)
            null -> " "
        }
    Text(
        text = text,
        color = contentColor,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

/** Music status; always occupies its height so the layout does not jump when it appears. */
@Composable
internal fun MusicStatus(
    isMusicPausedByUs: Boolean,
    isDucking: Boolean,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    val label =
        when {
            isDucking -> stringResource(R.string.timer_music_status_ducking)
            isMusicPausedByUs -> stringResource(R.string.timer_music_status_paused)
            else -> null
        }
    Row(
        modifier = modifier.height(MUSIC_ROW_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (label != null) {
            val icon = if (isDucking) R.drawable.ic_timer_music else R.drawable.ic_timer_music_off
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(22.dp),
            )
            Text(text = label, color = contentColor, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        }
    }
}

/** Stop (left), Pause/Resume (centre, the big one) and Skip (right), far apart to avoid slips. */
@Composable
@Suppress("LongParameterList") // three callbacks plus the two colours of the screen
internal fun ControlRow(
    isPaused: Boolean,
    contentColor: Color,
    backgroundColor: Color,
    onPauseResumeClick: () -> Unit,
    onSkipClick: () -> Unit,
    onStopClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        SideControl(
            iconRes = R.drawable.ic_timer_stop,
            label = stringResource(R.string.timer_control_stop),
            description = stringResource(R.string.timer_control_stop_description),
            contentColor = contentColor,
            onClick = onStopClick,
        )
        MainControl(isPaused, contentColor, backgroundColor, onPauseResumeClick)
        SideControl(
            iconRes = R.drawable.ic_timer_skip,
            label = stringResource(R.string.timer_control_skip),
            description = stringResource(R.string.timer_control_skip_description),
            contentColor = contentColor,
            onClick = onSkipClick,
        )
    }
}

@Composable
internal fun MainControl(
    isPaused: Boolean,
    contentColor: Color,
    backgroundColor: Color,
    onClick: () -> Unit,
) {
    val description = stringResource(if (isPaused) R.string.timer_control_resume else R.string.timer_control_pause)
    Box(
        modifier =
            Modifier
                .size(MAIN_BUTTON_SIZE)
                .clip(CircleShape)
                .background(contentColor)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(if (isPaused) R.drawable.ic_timer_play else R.drawable.ic_timer_pause),
            contentDescription = null,
            tint = backgroundColor,
            modifier = Modifier.size(68.dp),
        )
    }
}

@Composable
private fun SideControl(
    @DrawableRes iconRes: Int,
    label: String,
    description: String,
    contentColor: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.widthIn(min = SIDE_BUTTON_COLUMN_WIDTH),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(SIDE_BUTTON_SIZE)
                    .clip(CircleShape)
                    .border(SIDE_BUTTON_BORDER, contentColor, CircleShape)
                    .clickable(role = Role.Button, onClick = onClick)
                    .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(32.dp),
            )
        }
        // The icon button already announces its description; the visible label is for sighted users.
        Text(
            text = label,
            color = contentColor,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

/** Maquette dialog: the workout is already paused while it is open, so the prominent action is to
 *  keep going. Back and a tap outside also mean `Keep going`. */
@Composable
internal fun StopConfirmationDialog(
    onConfirm: () -> Unit,
    onKeepGoing: () -> Unit,
) {
    Dialog(onDismissRequest = onKeepGoing) {
        Surface(shape = RoundedCornerShape(32.dp), color = Color.White, contentColor = Ink) {
            Column(
                modifier =
                    Modifier
                        .widthIn(max = 340.dp)
                        .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = stringResource(R.string.timer_stop_dialog_title),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.timer_stop_dialog_message),
                    fontSize = 18.sp,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Button(
                    onClick = onKeepGoing,
                    shape = RoundedCornerShape(32.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                ) {
                    Text(
                        text = stringResource(R.string.timer_stop_dialog_cancel),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                TextButton(
                    onClick = onConfirm,
                    colors = ButtonDefaults.textButtonColors(contentColor = DangerRed),
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    Text(
                        text = stringResource(R.string.timer_stop_dialog_confirm),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

internal fun phaseTitleRes(phase: Phase): Int =
    when (phase) {
        Phase.PREP -> R.string.timer_phase_prep
        Phase.WORK -> R.string.timer_phase_work
        Phase.REST -> R.string.timer_phase_rest
    }
