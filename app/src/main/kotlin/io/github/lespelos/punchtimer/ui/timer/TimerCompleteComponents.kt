package io.github.lespelos.punchtimer.ui.timer

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.formatDuration
import io.github.lespelos.punchtimer.ui.theme.BarlowCondensedFamily
import io.github.lespelos.punchtimer.ui.theme.PhaseWork
import io.github.lespelos.punchtimer.ui.theme.markerColor

private val COMPLETE_RING_DESIGN_SIZE = 320.dp
private val COMPLETE_RING_STROKE = 34.dp
private const val ROUNDS_NUMBER_TO_RING = 136f / 320f
private const val NARROW_NUMBER_SCALE = 0.7f
private const val TWO_DIGITS = 2
private const val FULL_CIRCLE_DEGREES = 360f
private const val START_ANGLE = -90f

// Share of each segment's slot left empty as the gap between two segments.
private const val GAP_SHARE = 0.18f
private val CARD_SHAPE = RoundedCornerShape(28.dp)
private val MARKER_SHAPE = RoundedCornerShape(4.dp)
private val MARKER_SIZE = 12.dp
private val TIME_SIZE = 44.dp
private const val LABEL_SIZE = 16

// From this font scale the three columns no longer fit side by side: they are stacked instead.
private const val STACK_FROM_FONT_SCALE = 1.3f

/** [segments] arcs separated by small gaps, or one whole circle when [segments] is 0. */
private fun DrawScope.drawSegmentedRing(
    color: Color,
    segments: Int,
    strokeWidth: Float,
) {
    val stroke = Stroke(width = strokeWidth)
    val inset = strokeWidth / 2
    val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
    val slot = if (segments == 0) FULL_CIRCLE_DEGREES else FULL_CIRCLE_DEGREES / segments
    val gap = if (segments == 0) 0f else slot * GAP_SHARE
    repeat(maxOf(segments, 1)) { index ->
        drawArc(
            color = color,
            startAngle = START_ANGLE + index * slot + gap / 2,
            sweepAngle = slot - gap,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = stroke,
        )
    }
}

/** One red segment per round with the number of rounds in the centre. The segments are decoration; the
 *  number and its label are read as one phrase ("12 rounds"). */
@Composable
internal fun RoundsRing(
    rounds: Int,
    ringSize: Dp,
    modifier: Modifier = Modifier,
    color: Color = PhaseWork,
) {
    val scale = ringSize / COMPLETE_RING_DESIGN_SIZE
    val segments = ringSegmentCount(rounds)
    val label = pluralStringResource(R.plurals.home_rounds_unit, rounds)
    val announcement = pluralStringResource(R.plurals.home_rounds_announcement, rounds, rounds)
    // Dp.toSp() divides out the font scale: the number keeps its pixel size at 200 % text, like the countdown.
    val digits = if (rounds.toString().length > TWO_DIGITS) NARROW_NUMBER_SCALE else 1f
    val numberSize = with(LocalDensity.current) { (ringSize * ROUNDS_NUMBER_TO_RING * digits).toSp() }
    Box(modifier = modifier.size(ringSize), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(ringSize).clearAndSetSemantics { }) {
            drawSegmentedRing(color, segments, (COMPLETE_RING_STROKE * scale).toPx())
        }
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = announcement },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = rounds.toString(),
                fontFamily = BarlowCondensedFamily,
                fontWeight = FontWeight.Bold,
                fontSize = numberSize,
                lineHeight = numberSize,
                maxLines = 1,
                modifier = Modifier.clearAndSetSemantics { },
            )
            Text(
                text = label,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
    }
}

/** Duration, work and rest as they were measured. Rest is left out when the workout has none. Side by
 *  side normally, stacked at large font scales. */
@Composable
internal fun SummaryCard(
    uiState: TimerCompleteUiState,
    modifier: Modifier = Modifier,
) {
    val stacked = LocalDensity.current.fontScale >= STACK_FROM_FONT_SCALE
    val items =
        buildList {
            val ink = MaterialTheme.colorScheme.onSurface
            add(SummaryItem(R.string.timer_complete_summary_duration, uiState.durationSeconds, ink))
            add(SummaryItem(R.string.timer_complete_summary_work, uiState.workSeconds, markerColor(Phase.WORK)))
            if (uiState.showRest) {
                add(SummaryItem(R.string.timer_complete_summary_rest, uiState.restSeconds, markerColor(Phase.REST)))
            }
        }
    Surface(
        shape = CARD_SHAPE,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        if (stacked) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items.forEach { SummaryRow(it) }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Top,
            ) {
                items.forEach { SummaryColumn(it, Modifier.weight(1f)) }
            }
        }
    }
}

private class SummaryItem(
    @StringRes val label: Int,
    val seconds: Int,
    val marker: Color,
)

@Composable
private fun SummaryItem.description(): String =
    stringResource(R.string.timer_complete_summary_description, stringResource(label), formatDuration(seconds))

// The time keeps its pixel size whatever the font scale (Dp.toSp() divides it out); only labels scale.
@Composable
private fun timeTextSize() = with(LocalDensity.current) { TIME_SIZE.toSp() }

@Composable
private fun SummaryTime(
    seconds: Int,
    modifier: Modifier = Modifier,
) {
    Text(
        text = formatDuration(seconds),
        style = TextStyle(fontFeatureSettings = "tnum"),
        fontFamily = BarlowCondensedFamily,
        fontWeight = FontWeight.Bold,
        fontSize = timeTextSize(),
        lineHeight = timeTextSize(),
        maxLines = 1,
        modifier = modifier,
    )
}

@Composable
private fun SummaryLabel(item: SummaryItem) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(MARKER_SIZE).clip(MARKER_SHAPE).background(item.marker))
        Text(
            text = stringResource(item.label),
            fontWeight = FontWeight.SemiBold,
            fontSize = LABEL_SIZE.sp,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun SummaryColumn(
    item: SummaryItem,
    modifier: Modifier = Modifier,
) {
    val description = item.description()
    Column(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SummaryTime(item.seconds)
        Box(Modifier.padding(top = 4.dp)) { SummaryLabel(item) }
    }
}

@Composable
private fun SummaryRow(item: SummaryItem) {
    val description = item.description()
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = description },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SummaryLabel(item)
        SummaryTime(item.seconds)
    }
}
