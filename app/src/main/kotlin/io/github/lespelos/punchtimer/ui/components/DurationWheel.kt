package io.github.lespelos.punchtimer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlin.math.abs

internal val WHEEL_ITEM_HEIGHT: Dp = 64.dp
internal const val WHEEL_VISIBLE_ITEMS = 5

/** Empty items before and after the values so the first and last value can reach the centre slot. */
private const val SPACER_ITEMS = WHEEL_VISIBLE_ITEMS / 2
private const val CENTER_TEXT_DP = 56f
private const val NEAR_TEXT_DP = 34f
private const val FAR_TEXT_DP = 26f
private const val UNIT_TEXT_SP = 17

/**
 * A snapping vertical wheel of [values], five rows visible, the centre one selected. Scrolling snaps to a value
 * ([onSelect] fires once scrolling settles), tapping a visible neighbour selects it.
 *
 * Numbers are sized in dp (not sp) so a large system font scale cannot overflow the fixed-height rows; the unit label
 * and everything else around the wheels still scales.
 */
@Suppress("LongParameterList") // Label, value and accessibility strings are all needed
@Composable
internal fun DurationWheel(
    label: String,
    unit: String,
    values: List<Int>,
    selected: Int,
    format: (Int) -> String,
    stateDescription: String,
    increaseLabel: String,
    decreaseLabel: String,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedIndex = values.indexOf(selected).coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentValues by rememberUpdatedState(values)
    val liveCentered by remember { derivedStateOf { listState.centeredLazyIndex() } }

    // User scrolling -> selection, only once the wheel has settled.
    LaunchedEffect(listState) {
        snapshotFlow { if (listState.isScrollInProgress) NONE else listState.centeredLazyIndex() }
            .filter { it != NONE }
            .distinctUntilChanged()
            .collect { lazyIndex ->
                val index = (lazyIndex - SPACER_ITEMS).coerceIn(0, currentValues.lastIndex)
                currentOnSelect(currentValues[index])
            }
    }
    // Selection changed from outside (tap, quick pick, accessibility action) -> scroll the wheel to it.
    LaunchedEffect(selectedIndex) {
        val centered = listState.centeredLazyIndex() - SPACER_ITEMS
        if (!listState.isScrollInProgress && centered != selectedIndex) {
            listState.animateScrollToItem(selectedIndex)
        }
    }

    LazyColumn(
        state = listState,
        flingBehavior = rememberSnapFlingBehavior(listState, SnapPosition.Center),
        modifier =
            modifier
                .height(WHEEL_ITEM_HEIGHT * WHEEL_VISIBLE_ITEMS)
                .semantics {
                    contentDescription = label
                    this.stateDescription = stateDescription
                    customActions =
                        listOf(
                            CustomAccessibilityAction(increaseLabel) {
                                values.getOrNull(selectedIndex + 1)?.let(onSelect)
                                true
                            },
                            CustomAccessibilityAction(decreaseLabel) {
                                values.getOrNull(selectedIndex - 1)?.let(onSelect)
                                true
                            },
                        )
                },
    ) {
        items(SPACER_ITEMS) { Box(Modifier.height(WHEEL_ITEM_HEIGHT)) }
        items(values.size) { index ->
            val value = values[index]
            WheelCell(
                text = format(value),
                unit = unit,
                distanceFromCenter = abs(index + SPACER_ITEMS - liveCentered),
                onClick = { onSelect(value) },
            )
        }
        items(SPACER_ITEMS) { Box(Modifier.height(WHEEL_ITEM_HEIGHT)) }
    }
}

@Composable
private fun WheelCell(
    text: String,
    unit: String,
    distanceFromCenter: Int,
    onClick: () -> Unit,
) {
    val isCenter = distanceFromCenter == 0
    val sizeDp =
        when (distanceFromCenter) {
            0 -> CENTER_TEXT_DP
            1 -> NEAR_TEXT_DP
            else -> FAR_TEXT_DP
        }
    val textSize = with(LocalDensity.current) { sizeDp.dp.toSp() }
    // Neighbours stay fully opaque (onSurfaceVariant) so they keep a readable contrast against the sheet.
    val colors = MaterialTheme.colorScheme
    val color = if (isCenter) colors.onPrimaryContainer else colors.onSurfaceVariant
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(WHEEL_ITEM_HEIGHT)
                // The wheel node carries the accessibility semantics (value + actions); cells are touch-only.
                .clearAndSetSemantics {}
                .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = color,
            fontSize = textSize,
            lineHeight = textSize,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        if (isCenter) {
            Text(
                text = " $unit",
                color = color,
                fontSize = UNIT_TEXT_SP.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private const val NONE = -1

/** Index (in the lazy list, spacers included) of the item whose centre is closest to the viewport centre. */
private fun LazyListState.centeredLazyIndex(): Int {
    val info = layoutInfo
    val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo
        .minByOrNull { abs(it.offset + it.size / 2 - viewportCenter) }
        ?.index ?: NONE
}
