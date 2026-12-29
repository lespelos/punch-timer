@file:Suppress(
    "MagicNumber", // illustration geometry and sample data
    "TooManyFunctions", // one small composable per illustration part
    "LongParameterList", // page layout takes the copy, the indicator state and two slots
)

package io.github.lespelos.punchtimer.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.formatDuration
import io.github.lespelos.punchtimer.ui.theme.BarlowCondensedFamily
import io.github.lespelos.punchtimer.ui.theme.Ink
import io.github.lespelos.punchtimer.ui.theme.LightPalette
import io.github.lespelos.punchtimer.ui.theme.PhaseWork
import io.github.lespelos.punchtimer.ui.theme.phaseColor

private val ILLUSTRATION_MIN_HEIGHT = 96.dp
private val ILLUSTRATION_MAX_HEIGHT = 340.dp

/**
 * Shared page layout: the illustration takes the leftover height (so it shrinks before the text), the text scrolls,
 * and [actions] stay outside the scroll area, always reachable.
 */
@Composable
fun OnboardingPageLayout(
    pageIndex: Int,
    pageCount: Int,
    title: String,
    body: String,
    illustration: @Composable () -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .heightIn(min = ILLUSTRATION_MIN_HEIGHT, max = ILLUSTRATION_MAX_HEIGHT),
            ) {
                illustration()
            }
            Column(
                modifier =
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = title,
                    fontFamily = BarlowCondensedFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 34.sp,
                    lineHeight = 36.sp,
                    modifier = Modifier.clearAndSetSemantics { contentDescription = title },
                )
                Text(text = body, style = MaterialTheme.typography.bodyLarge)
            }
            if (pageCount > 1) {
                PageIndicator(
                    pageIndex = pageIndex,
                    pageCount = pageCount,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 12.dp),
                )
            }
            Column(
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                content = actions,
            )
        }
    }
}

/** Two (or more) dots, the current one a red pill. Read as one phrase by TalkBack. */
@Composable
fun PageIndicator(
    pageIndex: Int,
    pageCount: Int,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.onboarding_page_indicator, pageIndex + 1, pageCount)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { index ->
            val active = index == pageIndex
            Box(
                modifier =
                    Modifier
                        .height(8.dp)
                        .width(if (active) 28.dp else 8.dp)
                        .clip(CircleShape)
                        .background(if (active) PhaseWork else MaterialTheme.colorScheme.outline),
            )
        }
    }
}

// Sound-bar heights (share of the bar area) of the two work bands; decorative and static.
private val FIRST_BAND_BARS = listOf(0.45f, 0.7f, 1f, 0.6f, 0.85f)
private val SECOND_BAND_BARS = listOf(0.8f, 0.55f, 1f, 0.7f, 0.5f)
private const val REST_DOTS = 5

/** Page 1: music plays in the two rounds and stops in the rest between them. Hidden from TalkBack. */
@Composable
fun MusicIllustration(modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxSize().clearAndSetSemantics { }) {
        MusicBand(
            label = stringResource(R.string.onboarding_illustration_round, 1),
            caption = stringResource(R.string.onboarding_illustration_music),
            phase = Phase.WORK,
            modifier = Modifier.weight(1f),
        ) { SoundBars(FIRST_BAND_BARS) }
        MusicBand(
            label = stringResource(R.string.timer_phase_rest),
            caption = stringResource(R.string.onboarding_illustration_silence),
            phase = Phase.REST,
            modifier = Modifier.weight(1f),
        ) { SilenceDots() }
        MusicBand(
            label = stringResource(R.string.onboarding_illustration_round, 2),
            caption = stringResource(R.string.onboarding_illustration_music),
            phase = Phase.WORK,
            modifier = Modifier.weight(1f),
        ) { SoundBars(SECOND_BAND_BARS) }
    }
}

@Composable
private fun MusicBand(
    label: String,
    caption: String,
    phase: Phase,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxHeight()
                .background(phaseColor(phase))
                .padding(vertical = 14.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BandText(label, 22.sp, FontWeight.Bold, condensed = true)
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
        BandText(caption, 14.sp, FontWeight.SemiBold, condensed = false)
    }
}

@Composable
private fun BandText(
    text: String,
    size: TextUnit,
    weight: FontWeight,
    condensed: Boolean,
) {
    Text(
        text = text,
        color = Color.White,
        fontSize = size,
        fontWeight = weight,
        fontFamily = if (condensed) BarlowCondensedFamily else MaterialTheme.typography.bodyLarge.fontFamily,
        maxLines = 1,
    )
}

@Composable
private fun SoundBars(heights: List<Float>) {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        heights.forEach { fraction ->
            Box(
                modifier =
                    Modifier
                        .width(8.dp)
                        .fillMaxHeight(fraction)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(Color.White),
            )
        }
    }
}

@Composable
private fun SilenceDots() {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(REST_DOTS) { Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(Color.White)) }
    }
}

private const val SAMPLE_CLOCK = "18:42"
private const val SAMPLE_LEFT_SECONDS = 137
private const val SAMPLE_PHASE_SECONDS = 180
private const val SAMPLE_ROUND = 3
private const val SAMPLE_ROUNDS = 12
private const val SAMPLE_REST_SECONDS = 60

/**
 * Page 2: lock-screen clock and a sample workout notification. Built from the real notification strings
 * (see `WorkoutNotification.kt`) so it stays in step with them. Hidden from TalkBack.
 */
@Composable
fun NotificationIllustration(modifier: Modifier = Modifier) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(Ink)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .clearAndSetSemantics { },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = SAMPLE_CLOCK,
            color = Color.White,
            fontFamily = BarlowCondensedFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 64.sp,
            lineHeight = 64.sp,
            maxLines = 1,
        )
        SampleNotificationCard()
    }
}

@Composable
private fun SampleNotificationCard() {
    // Fixed light card on the ink area, like the mockup, in both themes.
    val palette = LightPalette
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_notification),
                contentDescription = null,
                tint = PhaseWork,
                modifier = Modifier.size(18.dp),
            )
            Text(stringResource(R.string.app_name), color = palette.outline, fontSize = 12.sp)
        }
        Text(
            text =
                stringResource(
                    R.string.workout_notification_title_running,
                    formatDuration(SAMPLE_LEFT_SECONDS),
                    stringResource(R.string.timer_phase_work),
                ),
            color = palette.text,
            fontFamily = BarlowCondensedFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
        )
        Text(
            text =
                stringResource(
                    R.string.workout_notification_text_next_rest,
                    SAMPLE_ROUND,
                    SAMPLE_ROUNDS,
                    formatDuration(SAMPLE_REST_SECONDS),
                ),
            color = palette.text,
            fontSize = 13.sp,
        )
        SampleProgressBar(sampleProgressFraction(SAMPLE_LEFT_SECONDS, SAMPLE_PHASE_SECONDS), palette.divider)
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            listOf(R.string.workout_notification_pause, R.string.workout_notification_stop).forEach { label ->
                Text(stringResource(label), color = palette.redText, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SampleProgressBar(
    fraction: Float,
    track: Color,
) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape)
                .background(track),
    ) {
        Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(fraction).background(PhaseWork))
    }
}
