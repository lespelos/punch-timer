package io.github.lespelos.punchtimer.ui.home

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.service.WorkoutService
import io.github.lespelos.punchtimer.ui.components.DurationPickerSheet
import io.github.lespelos.punchtimer.ui.theme.BarlowCondensedFamily

private val SCREEN_PADDING = 24.dp
private val SECTION_SPACING = 16.dp

@Suppress("MagicNumber") // Quick-pick sample durations in seconds
private fun quickPicksFor(phase: Phase): List<Int> =
    when (phase) {
        Phase.PREP -> listOf(0, 5, 10, 30)
        Phase.WORK -> listOf(20, 60, 120, 180)
        Phase.REST -> listOf(0, 10, 30, 60)
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onStarted: () -> Unit,
    onSettingsClick: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val isWorkoutRunning by viewModel.isWorkoutRunning.collectAsState()
    // A running workout (typically one restored after process death) belongs on the Timer screen.
    LaunchedEffect(isWorkoutRunning) { if (isWorkoutRunning) onStarted() }

    var editingPhase by rememberSaveable { mutableStateOf<Phase?>(null) }
    val actions =
        HomeActions(
            onPreset = viewModel::onPresetSelected,
            onRoundsDecrement = viewModel::onRoundsDecrement,
            onRoundsIncrement = viewModel::onRoundsIncrement,
            onEditDuration = { editingPhase = it },
            onMusicChoice = viewModel::onMusicChoiceSelected,
            onStart = {
                val intent =
                    Intent(context, WorkoutService::class.java).apply {
                        action = WorkoutService.ACTION_START
                    }
                ContextCompat.startForegroundService(context, intent)
                onStarted()
            },
        )

    Scaffold(
        topBar = { HomeTopBar(onSettingsClick) },
        bottomBar = { HomeBottomBar(uiState = uiState, onStart = actions.onStart) },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(SCREEN_PADDING),
            verticalArrangement = Arrangement.spacedBy(SECTION_SPACING),
        ) {
            HomeSetupContent(uiState = uiState, actions = actions)
        }
    }

    editingPhase?.let { phase ->
        DurationPickerSheet(
            title = stringResource(pickerTitleRes(phase)),
            initialSeconds = uiState.secondsOf(phase),
            minSeconds = if (phase == Phase.WORK) 1 else 0,
            quickPicksSeconds = quickPicksFor(phase),
            onConfirm = { seconds ->
                viewModel.onDurationChanged(phase, seconds)
                editingPhase = null
            },
            onDismiss = { editingPhase = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopBar(onSettingsClick: () -> Unit) {
    TopAppBar(
        title = {
            Text(
                stringResource(R.string.app_name),
                fontFamily = BarlowCondensedFamily,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
            )
        },
        actions = {
            IconButton(onClick = onSettingsClick) {
                Icon(
                    Icons.Default.Settings,
                    contentDescription = stringResource(R.string.home_action_settings),
                )
            }
        },
    )
}

private fun pickerTitleRes(phase: Phase): Int =
    when (phase) {
        Phase.PREP -> R.string.duration_picker_title_prep
        Phase.WORK -> R.string.duration_picker_title_work
        Phase.REST -> R.string.duration_picker_title_rest
    }

private fun HomeUiState.secondsOf(phase: Phase): Int =
    when (phase) {
        Phase.PREP -> prepSeconds
        Phase.WORK -> workSeconds
        Phase.REST -> restSeconds
    }
