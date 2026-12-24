package io.github.lespelos.punchtimer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.data.AppTheme
import io.github.lespelos.punchtimer.core.timer.formatDuration
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme
import io.github.lespelos.punchtimer.ui.theme.mainButtonColors
import kotlinx.coroutines.launch

private val ACTION_HEIGHT = 56.dp
private val MIN_TOUCH_TARGET = 48.dp
private const val DONE_WEIGHT = 1.6f
private const val LARGE_FONT_SCALE = 1.5f

@Suppress("MagicNumber") // Preview sample data
private val WORK_QUICK_PICKS = listOf(20, 60, 120, 180)

@Suppress("MagicNumber") // Preview sample data
private val PREP_QUICK_PICKS = listOf(0, 5, 10, 30)

/**
 * Bottom sheet to pick a duration in minutes and seconds (wheels, quick picks, Cancel/Done).
 *
 * Stateless towards the caller: nothing is reported until the user presses Done ([onConfirm] with the chosen number
 * of seconds). Cancel, system back, swiping down and tapping outside all call [onDismiss] and save nothing.
 * The sheet opens on [initialSeconds]; a value that is not a multiple of 5 s is shown exactly and kept if the user
 * presses Done without scrolling. Done is disabled below [minSeconds] (1 for work, 0 for prep/rest).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongParameterList") // Public API fixed by the issue
fun DurationPickerSheet(
    title: String,
    initialSeconds: Int,
    minSeconds: Int,
    quickPicksSeconds: List<Int>,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var selectedSeconds by rememberSaveable(initialSeconds) { mutableIntStateOf(clampPickerSeconds(initialSeconds)) }
    val secondsValues = remember(initialSeconds) { secondsWheelValues(initialSeconds) }

    fun hideThen(action: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { if (!sheetState.isVisible) action() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        DurationPickerContent(
            title = title,
            selectedSeconds = selectedSeconds,
            minSeconds = minSeconds,
            quickPicksSeconds = quickPicksSeconds,
            secondsValues = secondsValues,
            onSelectedChange = { selectedSeconds = it },
            onConfirm = { hideThen { onConfirm(selectedSeconds) } },
            onCancel = { hideThen(onDismiss) },
        )
    }
}

/** Sheet body, separate from [ModalBottomSheet] so it can be previewed. */
@Composable
@Suppress("LongParameterList") // Stateless body: all state and callbacks are hoisted
internal fun DurationPickerContent(
    title: String,
    selectedSeconds: Int,
    minSeconds: Int,
    quickPicksSeconds: List<Int>,
    secondsValues: List<Int>,
    onSelectedChange: (Int) -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Scrollable so the actions stay reachable at 200% font scale on a small screen.
    Column(
        modifier =
            modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
        )
        Wheels(selectedSeconds, secondsValues, onSelectedChange)
        QuickPicks(quickPicksSeconds, onPick = onSelectedChange)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.weight(1f).heightIn(min = ACTION_HEIGHT),
            ) { Text(stringResource(R.string.duration_picker_cancel)) }
            Button(
                onClick = onConfirm,
                colors = mainButtonColors(),
                enabled = isConfirmEnabled(selectedSeconds, minSeconds),
                modifier = Modifier.weight(DONE_WEIGHT).heightIn(min = ACTION_HEIGHT),
            ) { Text(stringResource(R.string.duration_picker_done)) }
        }
    }
}

@Composable
private fun Wheels(
    selectedSeconds: Int,
    secondsValues: List<Int>,
    onSelectedChange: (Int) -> Unit,
) {
    val resources = LocalContext.current.resources
    val minutesPlural = R.plurals.duration_picker_minutes_state
    val secondsPlural = R.plurals.duration_picker_seconds_state
    val minutes = minutesOf(selectedSeconds)
    val seconds = secondsOf(selectedSeconds)
    Box(contentAlignment = Alignment.Center) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(WHEEL_ITEM_HEIGHT)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(24.dp)),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DurationWheel(
                label = stringResource(R.string.duration_picker_minutes_label),
                unit = stringResource(R.string.duration_picker_minutes_unit),
                values = MINUTE_VALUES,
                selected = minutes,
                format = Int::toString,
                stateDescription = resources.getQuantityString(minutesPlural, minutes, minutes),
                increaseLabel = stringResource(R.string.duration_picker_increase),
                decreaseLabel = stringResource(R.string.duration_picker_decrease),
                onSelect = { onSelectedChange(withMinutes(selectedSeconds, it)) },
                modifier = Modifier.weight(1f),
            )
            DurationWheel(
                label = stringResource(R.string.duration_picker_seconds_label),
                unit = stringResource(R.string.duration_picker_seconds_unit),
                values = secondsValues,
                selected = seconds,
                format = ::padSeconds,
                stateDescription = resources.getQuantityString(secondsPlural, seconds, seconds),
                increaseLabel = stringResource(R.string.duration_picker_increase),
                decreaseLabel = stringResource(R.string.duration_picker_decrease),
                onSelect = { onSelectedChange(withSeconds(selectedSeconds, it)) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun QuickPicks(
    quickPicksSeconds: List<Int>,
    onPick: (Int) -> Unit,
) {
    // Four buttons side by side do not fit at large font scales: fall back to two rows of two.
    val perRow = if (LocalDensity.current.fontScale >= LARGE_FONT_SCALE) 2 else quickPicksSeconds.size.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        quickPicksSeconds.chunked(perRow).forEach { rowPicks ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                rowPicks.forEach { seconds ->
                    OutlinedButton(
                        onClick = { onPick(clampPickerSeconds(seconds)) },
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        modifier = Modifier.weight(1f).heightIn(min = MIN_TOUCH_TARGET),
                    ) { Text(text = formatDuration(seconds), maxLines = 1) }
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 412)
@Composable
@Suppress("UnusedPrivateMember") // Used by Compose preview system
private fun DurationPickerContentLightPreview() {
    PickerPreview(theme = AppTheme.LIGHT, initialSeconds = 180, minSeconds = 1, quickPicks = WORK_QUICK_PICKS)
}

@Preview(showBackground = true, widthDp = 412)
@Composable
@Suppress("UnusedPrivateMember") // Used by Compose preview system
private fun DurationPickerContentDarkPreview() {
    PickerPreview(theme = AppTheme.DARK, initialSeconds = 47, minSeconds = 0, quickPicks = PREP_QUICK_PICKS)
}

@Composable
private fun PickerPreview(
    theme: AppTheme,
    initialSeconds: Int,
    minSeconds: Int,
    quickPicks: List<Int>,
) {
    PunchTimerTheme(theme = theme) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            DurationPickerContent(
                title = "Work duration",
                selectedSeconds = initialSeconds,
                minSeconds = minSeconds,
                quickPicksSeconds = quickPicks,
                secondsValues = secondsWheelValues(initialSeconds),
                onSelectedChange = {},
                onConfirm = {},
                onCancel = {},
            )
        }
    }
}
