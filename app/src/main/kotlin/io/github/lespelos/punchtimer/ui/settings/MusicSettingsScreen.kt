package io.github.lespelos.punchtimer.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R

@Composable
fun MusicSettingsScreen(
    onBack: () -> Unit,
    viewModel: MusicSettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    MusicSettingsScreenContent(
        uiState = uiState,
        onBack = onBack,
        onPauseDuringRestChanged = viewModel::onPauseDuringRestChanged,
        onPauseDuringWorkChanged = viewModel::onPauseDuringWorkChanged,
        onDuckingChanged = viewModel::onDuckingChanged,
        onCueSoundsChanged = viewModel::onCueSoundsChanged,
        onWarningOffsetChanged = viewModel::onWarningOffsetChanged,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongParameterList") // Callbacks for all settings controls are needed
fun MusicSettingsScreenContent(
    uiState: MusicSettingsUiState,
    onBack: () -> Unit,
    onPauseDuringRestChanged: (Boolean) -> Unit,
    onPauseDuringWorkChanged: (Boolean) -> Unit,
    onDuckingChanged: (Boolean) -> Unit,
    onCueSoundsChanged: (Boolean) -> Unit,
    onWarningOffsetChanged: (String) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        MusicSettingsBody(
            innerPadding = innerPadding,
            uiState = uiState,
            onPauseDuringRestChanged = onPauseDuringRestChanged,
            onPauseDuringWorkChanged = onPauseDuringWorkChanged,
            onDuckingChanged = onDuckingChanged,
            onCueSoundsChanged = onCueSoundsChanged,
            onWarningOffsetChanged = onWarningOffsetChanged,
        )
    }
}

@Composable
@Suppress("LongParameterList") // Callbacks for all settings controls are needed
private fun MusicSettingsBody(
    innerPadding: PaddingValues,
    uiState: MusicSettingsUiState,
    onPauseDuringRestChanged: (Boolean) -> Unit,
    onPauseDuringWorkChanged: (Boolean) -> Unit,
    onDuckingChanged: (Boolean) -> Unit,
    onCueSoundsChanged: (Boolean) -> Unit,
    onWarningOffsetChanged: (String) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SettingsSwitchRow(
            label = stringResource(R.string.settings_label_pause_rest),
            checked = uiState.pauseDuringRest,
            onCheckedChange = onPauseDuringRestChanged,
        )
        SettingsSwitchRow(
            label = stringResource(R.string.settings_label_pause_work),
            checked = uiState.pauseDuringWork,
            onCheckedChange = onPauseDuringWorkChanged,
        )
        SettingsSwitchRow(
            label = stringResource(R.string.settings_label_ducking),
            checked = uiState.duckingEnabled,
            onCheckedChange = onDuckingChanged,
        )
        SettingsSwitchRow(
            label = stringResource(R.string.settings_label_cue_sounds),
            checked = uiState.cueSoundsEnabled,
            onCheckedChange = onCueSoundsChanged,
        )
        OutlinedTextField(
            value = uiState.warningOffsetText,
            onValueChange = onWarningOffsetChanged,
            label = { Text(stringResource(R.string.settings_label_warning_offset)) },
            isError = uiState.warningOffsetError,
            supportingText = {
                if (uiState.warningOffsetError) Text(stringResource(R.string.settings_error_warning_offset))
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
