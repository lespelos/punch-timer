package io.github.lespelos.punchtimer

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.core.timer.formatDuration
import io.github.lespelos.punchtimer.service.WorkoutService
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var repository: WorkoutStateRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PunchTimerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    DebugWorkoutScreen(repository)
                }
            }
        }
    }
}

@Composable
private fun DebugWorkoutScreen(repository: WorkoutStateRepository) {
    val context = LocalContext.current
    val state by repository.state.collectAsState()
    var rounds by remember { mutableStateOf("12") }
    var prepSeconds by remember { mutableStateOf("10") }
    var workSeconds by remember { mutableStateOf("180") }
    var restSeconds by remember { mutableStateOf("60") }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = rounds,
            onValueChange = { rounds = it },
            label = { Text(stringResource(R.string.debug_label_rounds)) },
        )
        OutlinedTextField(
            value = prepSeconds,
            onValueChange = { prepSeconds = it },
            label = { Text(stringResource(R.string.debug_label_prep)) },
        )
        OutlinedTextField(
            value = workSeconds,
            onValueChange = { workSeconds = it },
            label = { Text(stringResource(R.string.debug_label_work)) },
        )
        OutlinedTextField(
            value = restSeconds,
            onValueChange = { restSeconds = it },
            label = { Text(stringResource(R.string.debug_label_rest)) },
        )

        Button(onClick = {
            val intent =
                Intent(context, WorkoutService::class.java).apply {
                    action = WorkoutService.ACTION_START
                    putExtra(WorkoutService.EXTRA_ROUNDS, rounds.toInt())
                    putExtra(WorkoutService.EXTRA_PREP_SECONDS, prepSeconds.toInt())
                    putExtra(WorkoutService.EXTRA_WORK_SECONDS, workSeconds.toInt())
                    putExtra(WorkoutService.EXTRA_REST_SECONDS, restSeconds.toInt())
                }
            ContextCompat.startForegroundService(context, intent)
        }) {
            Text(stringResource(R.string.debug_action_start))
        }

        val isPaused = (state as? WorkoutState.Running)?.isPaused == true
        Button(onClick = {
            val action = if (isPaused) WorkoutService.ACTION_RESUME else WorkoutService.ACTION_PAUSE
            context.startService(Intent(context, WorkoutService::class.java).setAction(action))
        }) {
            Text(stringResource(if (isPaused) R.string.debug_action_resume else R.string.debug_action_pause))
        }

        Button(onClick = {
            context.startService(Intent(context, WorkoutService::class.java).setAction(WorkoutService.ACTION_STOP))
        }) {
            Text(stringResource(R.string.debug_action_stop))
        }

        Text(text = debugStateText(state))
    }
}

private fun debugStateText(state: WorkoutState): String =
    when (state) {
        WorkoutState.Idle -> "Idle"
        WorkoutState.Finished -> "Finished"
        is WorkoutState.Running -> {
            val remaining = formatDuration((state.remainingMs / MS_PER_SECOND).toInt())
            val pausedSuffix = if (state.isPaused) " (paused)" else ""
            "${state.phase} · Round ${state.round}/${state.totalRounds} · $remaining$pausedSuffix"
        }
    }

private const val MS_PER_SECOND = 1_000L
