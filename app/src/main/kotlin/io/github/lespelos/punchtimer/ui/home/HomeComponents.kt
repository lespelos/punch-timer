package io.github.lespelos.punchtimer.ui.home

import android.content.res.Resources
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import io.github.lespelos.punchtimer.ui.theme.BarlowCondensedFamily
import io.github.lespelos.punchtimer.ui.theme.markerColor

private const val SECONDS_PER_MINUTE = 60
private val STEPPER_BUTTON_SIZE = 72.dp
private val ROW_HEIGHT = 80.dp
private val CARD_SHAPE = RoundedCornerShape(28.dp)
private val PILL_SHAPE = RoundedCornerShape(24.dp)
private val MARKER_SHAPE = RoundedCornerShape(8.dp)
private val MARKER_WIDTH = 16.dp
private val MARKER_HEIGHT = 32.dp
private val CHEVRON_SIZE = 20.dp
private val CONTROL_HEIGHT = 48.dp
private val CHIP_BORDER = 2.dp
private val SEGMENT_BORDER = 1.5.dp
private const val DISABLED_ALPHA = 0.38f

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
    Column {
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
            val isSelected = preset == selected
            val scheme = MaterialTheme.colorScheme
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .weight(1f)
                        .height(CONTROL_HEIGHT)
                        .clip(PILL_SHAPE)
                        .background(if (isSelected) scheme.onSurface else scheme.surface)
                        .border(CHIP_BORDER, if (isSelected) scheme.onSurface else scheme.outline, PILL_SHAPE)
                        .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onPreset(preset) }),
            ) {
                Text(
                    presetLabel(preset),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSelected) scheme.surface else scheme.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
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
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FilledIconButton(
                onClick = onDecrement,
                enabled = canDecrement,
                colors = stepperColors(),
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
                Text(
                    rounds.toString(),
                    fontFamily = BarlowCondensedFamily,
                    fontSize = 84.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 88.sp,
                )
                Text(
                    pluralStringResource(R.plurals.home_rounds_unit, rounds),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            FilledIconButton(
                onClick = onIncrement,
                enabled = canIncrement,
                colors = stepperColors(),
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
private fun stepperColors() =
    IconButtonDefaults.filledIconButtonColors(
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        disabledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = DISABLED_ALPHA),
        disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_ALPHA),
    )

@Composable
private fun DurationRow(
    phase: Phase,
    seconds: Int,
    onClick: () -> Unit,
) {
    val label = stringResource(phaseLabelRes(phase))
    val description =
        stringResource(R.string.home_row_description, label, spokenDuration(LocalContext.current.resources, seconds))
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .semantics(mergeDescendants = true) {
                    contentDescription = description
                    role = Role.Button
                },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(ROW_HEIGHT),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(width = MARKER_WIDTH, height = MARKER_HEIGHT)
                    .clip(MARKER_SHAPE)
                    .background(markerColor(phase)),
            )
            Text(
                label,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 14.dp).weight(1f),
            )
            Text(
                formatDuration(seconds),
                fontFamily = BarlowCondensedFamily,
                fontSize = 42.sp,
                fontWeight = FontWeight.Bold,
            )
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(start = 4.dp).size(CHEVRON_SIZE),
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun MusicSelector(
    selected: MusicChoice?,
    onSelect: (MusicChoice) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.home_music_label),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(PILL_SHAPE)
                    .border(SEGMENT_BORDER, scheme.outline, PILL_SHAPE)
                    .selectableGroup(),
        ) {
            MusicChoice.entries.forEach { choice ->
                val isSelected = choice == selected
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(CONTROL_HEIGHT)
                            .background(if (isSelected) scheme.onSurface else scheme.surface)
                            .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(choice) }),
                ) {
                    Text(
                        stringResource(
                            when (choice) {
                                MusicChoice.DURING_REST -> R.string.home_music_during_rest
                                MusicChoice.DURING_WORK -> R.string.home_music_during_work
                                MusicChoice.NEVER -> R.string.home_music_never
                            },
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) scheme.surface else scheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
