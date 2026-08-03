package io.github.lespelos.punchtimer.ui.home

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.service.WorkoutService

@Composable
private fun rememberHomeContentModifier(): Modifier =
    Modifier
        .fillMaxSize()
        .safeDrawingPadding()
        .verticalScroll(rememberScrollState())
        .imePadding()
        .padding(16.dp)

@Composable
fun HomeScreen(
    onStarted: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val numberKeyboard = KeyboardOptions(keyboardType = KeyboardType.Number)
    Column(
        modifier = rememberHomeContentModifier(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = uiState.roundsText,
            onValueChange = viewModel::onRoundsChanged,
            label = { Text(stringResource(R.string.home_label_rounds)) },
            isError = uiState.roundsError,
            supportingText = { if (uiState.roundsError) Text(stringResource(R.string.home_error_rounds)) },
            keyboardOptions = numberKeyboard,
        )
        OutlinedTextField(
            value = uiState.prepText,
            onValueChange = viewModel::onPrepChanged,
            label = { Text(stringResource(R.string.home_label_prep)) },
            isError = uiState.prepError,
            supportingText = { if (uiState.prepError) Text(stringResource(R.string.home_error_prep)) },
            keyboardOptions = numberKeyboard,
        )
        OutlinedTextField(
            value = uiState.workText,
            onValueChange = viewModel::onWorkChanged,
            label = { Text(stringResource(R.string.home_label_work)) },
            isError = uiState.workError,
            supportingText = { if (uiState.workError) Text(stringResource(R.string.home_error_work)) },
            keyboardOptions = numberKeyboard,
        )
        OutlinedTextField(
            value = uiState.restText,
            onValueChange = viewModel::onRestChanged,
            label = { Text(stringResource(R.string.home_label_rest)) },
            isError = uiState.restError,
            supportingText = { if (uiState.restError) Text(stringResource(R.string.home_error_rest)) },
            keyboardOptions = numberKeyboard,
        )
        Button(
            enabled = uiState.canStart,
            onClick = {
                val intent =
                    Intent(context, WorkoutService::class.java).apply {
                        action = WorkoutService.ACTION_START
                    }
                ContextCompat.startForegroundService(context, intent)
                onStarted()
            },
        ) {
            Text(stringResource(R.string.home_action_start))
        }
    }
}
