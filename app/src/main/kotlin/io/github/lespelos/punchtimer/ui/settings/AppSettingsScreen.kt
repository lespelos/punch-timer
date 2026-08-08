package io.github.lespelos.punchtimer.ui.settings

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.hilt.navigation.compose.hiltViewModel
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.data.AppTheme

@Composable
fun AppSettingsScreen(
    onBack: () -> Unit,
    viewModel: AppSettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    AppSettingsScreenContent(
        uiState = uiState,
        onBack = onBack,
        onThemeChanged = viewModel::onThemeChanged,
        onHapticsChanged = viewModel::onHapticsChanged,
        onKeepScreenOnChanged = viewModel::onKeepScreenOnChanged,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsScreenContent(
    uiState: AppSettingsUiState,
    onBack: () -> Unit,
    onThemeChanged: (AppTheme) -> Unit,
    onHapticsChanged: (Boolean) -> Unit,
    onKeepScreenOnChanged: (Boolean) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_settings_title)) },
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
        AppSettingsBody(
            innerPadding = innerPadding,
            uiState = uiState,
            onThemeChanged = onThemeChanged,
            onHapticsChanged = onHapticsChanged,
            onKeepScreenOnChanged = onKeepScreenOnChanged,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod") // Theme row, language row, and two switch rows are all needed
private fun AppSettingsBody(
    innerPadding: PaddingValues,
    uiState: AppSettingsUiState,
    onThemeChanged: (AppTheme) -> Unit,
    onHapticsChanged: (Boolean) -> Unit,
    onKeepScreenOnChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var languageTag by remember { mutableStateOf(currentLanguageTag()) }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.app_settings_label_theme))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val options =
                listOf(
                    AppTheme.SYSTEM to stringResource(R.string.app_settings_theme_system),
                    AppTheme.LIGHT to stringResource(R.string.app_settings_theme_light),
                    AppTheme.DARK to stringResource(R.string.app_settings_theme_dark),
                )
            options.forEachIndexed { index, (theme, label) ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    selected = uiState.theme == theme,
                    onClick = { onThemeChanged(theme) },
                ) {
                    Text(label)
                }
            }
        }

        Text(stringResource(R.string.app_settings_label_language))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val options =
                listOf(
                    null to stringResource(R.string.app_settings_language_system),
                    "en" to stringResource(R.string.app_settings_language_english),
                )
            options.forEachIndexed { index, (tag, label) ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    selected = languageTag == tag,
                    onClick = {
                        languageTag = tag
                        (context as? Activity)?.let { applyLanguage(it, tag) }
                    },
                ) {
                    Text(label)
                }
            }
        }

        SettingsSwitchRow(
            label = stringResource(R.string.app_settings_label_haptics),
            checked = uiState.hapticsEnabled,
            onCheckedChange = onHapticsChanged,
        )
        SettingsSwitchRow(
            label = stringResource(R.string.app_settings_label_keep_screen_on),
            checked = uiState.keepScreenOnEnabled,
            onCheckedChange = onKeepScreenOnChanged,
        )
    }
}
