package io.github.lespelos.punchtimer.ui.home

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.formatDuration
import io.github.lespelos.punchtimer.ui.theme.phaseColor

private const val SECONDS_PER_MINUTE = 60
private val STEPPER_BUTTON_SIZE = 72.dp
private val ROW_HEIGHT = 80.dp
private val START_HEIGHT = 76.dp
private val STRIP_HEIGHT = 8.dp
private val CARD_SHAPE = RoundedCornerShape(20.dp)

/** Everything the Home screen can ask for; keeps composable signatures short. */
data class HomeActions(
    val onPreset: (HomePreset) -> Unit,
    val onRoundsDecrement: () -> Unit,
    val onRoundsIncrement: () -> Unit,
    val onEditDuration: (Phase) -> Unit,
    val onMusicChoice: (MusicChoice) -> Unit,
    val onStart: () -> Unit,
)

@Composable
fun HomeSetupContent(
    uiState: HomeUiState,
    actions: HomeActions,
) {
    PresetChips(selected = uiState.selectedPreset, onPreset = actions.onPreset)
    RoundsStepper(
        rounds = uiState.rounds,
        canDecrement = uiState.canDecrementRounds,
        canIncrement = uiState.canIncrementRounds,
        onDecrement = actions.onRoundsDecrement,
        onIncrement = actions.onRoundsIncrement,
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DurationRow(Phase.PREP, uiState.prepSeconds) { actions.onEditDuration(Phase.PREP) }
        DurationRow(Phase.WORK, uiState.workSeconds) { actions.onEditDuration(Phase.WORK) }
        DurationRow(Phase.REST, uiState.restSeconds) { actions.onEditDuration(Phase.REST) }
    }
    MusicSelector(selected = uiState.musicChoice, onSelect = actions.onMusicChoice)
}

@Composable
private fun presetLabel(preset: HomePreset): String =
    stringResource(
        when (preset.id) {
            "boxing" -> R.string.home_preset_boxing
            "tabata" -> R.string.home_preset_tabata
            else -> R.string.home_preset_hiit
        },
    )

@Composable
private fun PresetChips(
    selected: HomePreset?,
    onPreset: (HomePreset) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        HOME_PRESETS.forEach { preset ->
            FilterChip(
                selected = preset == selected,
                onClick = { onPreset(preset) },
                label = {
                    Text(
                        presetLabel(preset),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun RoundsStepper(
    rounds: Int,
    canDecrement: Boolean,
    canIncrement: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    val decreaseDescription = stringResource(R.string.home_rounds_decrease)
    val announcement = pluralStringResource(R.plurals.home_rounds_announcement, rounds, rounds)
    Surface(
        shape = CARD_SHAPE,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FilledTonalIconButton(
                onClick = onDecrement,
                enabled = canDecrement,
                modifier = Modifier.size(STEPPER_BUTTON_SIZE),
            ) {
                // `Remove` lives in material-icons-extended (not a dependency); a minus sign is enough.
                Text(
                    "−",
                    fontSize = 36.sp,
                    modifier = Modifier.clearAndSetSemantics { contentDescription = decreaseDescription },
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier =
                    Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) {
                            contentDescription = announcement
                            liveRegion = LiveRegionMode.Polite
                        },
            ) {
                Text(rounds.toString(), fontSize = 84.sp, fontWeight = FontWeight.Bold, lineHeight = 88.sp)
                Text(
                    pluralStringResource(R.plurals.home_rounds_unit, rounds),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            FilledTonalIconButton(
                onClick = onIncrement,
                enabled = canIncrement,
                modifier = Modifier.size(STEPPER_BUTTON_SIZE),
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.home_rounds_increase))
            }
        }
    }
}

private fun phaseLabelRes(phase: Phase): Int =
    when (phase) {
        Phase.PREP -> R.string.home_row_prep
        Phase.WORK -> R.string.home_row_work
        Phase.REST -> R.string.home_row_rest
    }

private fun spokenDuration(
    resources: Resources,
    totalSeconds: Int,
): String {
    val minutes = totalSeconds / SECONDS_PER_MINUTE
    val seconds = totalSeconds % SECONDS_PER_MINUTE
    val parts = mutableListOf<String>()
    if (minutes > 0) parts += resources.getQuantityString(R.plurals.duration_picker_minutes_state, minutes, minutes)
    if (seconds > 0 || minutes == 0) {
        parts += resources.getQuantityString(R.plurals.duration_picker_seconds_state, seconds, seconds)
    }
    return parts.joinToString(" ")
}

@Composable
private fun DurationRow(
    phase: Phase,
    seconds: Int,
    onClick: () -> Unit,
) {
    val label = stringResource(phaseLabelRes(phase))
    val description =
        stringResource(R.string.home_row_description, label, spokenDuration(LocalContext.current.resources, seconds))
    Surface(
        shape = CARD_SHAPE,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier =
            Modifier
                .fillMaxWidth()
                .height(ROW_HEIGHT)
                .clip(CARD_SHAPE)
                .clickable(onClick = onClick)
                .semantics(mergeDescendants = true) {
                    contentDescription = description
                    role = Role.Button
                },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(width = 6.dp, height = 40.dp)
                    .clip(CircleShape)
                    .background(phaseColor(phase)),
            )
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 12.dp).weight(1f),
            )
            Text(formatDuration(seconds), fontSize = 42.sp, fontWeight = FontWeight.Bold)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
private fun MusicSelector(
    selected: MusicChoice?,
    onSelect: (MusicChoice) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.home_music_label), style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            MusicChoice.entries.forEachIndexed { index, choice ->
                SegmentedButton(
                    selected = choice == selected,
                    onClick = { onSelect(choice) },
                    shape = SegmentedButtonDefaults.itemShape(index, MusicChoice.entries.size),
                ) {
                    Text(
                        stringResource(
                            when (choice) {
                                MusicChoice.DURING_REST -> R.string.home_music_during_rest
                                MusicChoice.DURING_WORK -> R.string.home_music_during_work
                                MusicChoice.NEVER -> R.string.home_music_never
                            },
                        ),
                    )
                }
            }
        }
    }
}

@Composable
fun HomeBottomBar(
    uiState: HomeUiState,
    onStart: () -> Unit,
) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SequenceStrip(uiState.stripBlocks)
            Text(
                stringResource(R.string.home_total, formatDuration(uiState.totalSeconds)),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Button(
                onClick = onStart,
                enabled = uiState.canStart,
                modifier = Modifier.fillMaxWidth().height(START_HEIGHT),
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(32.dp))
                Text(
                    stringResource(R.string.home_action_start),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

/** Decorative: work/rest blocks proportional to their durations, hidden from TalkBack. */
@Composable
private fun SequenceStrip(blocks: List<StripBlock>) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(STRIP_HEIGHT)
                .clip(CircleShape)
                .clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        blocks.forEach { block ->
            Box(
                Modifier
                    .weight(block.seconds.toFloat())
                    .height(STRIP_HEIGHT)
                    .background(phaseColor(block.phase)),
            )
        }
    }
}
