package io.github.lespelos.punchtimer.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.lespelos.punchtimer.R
import io.github.lespelos.punchtimer.core.data.AppTheme
import io.github.lespelos.punchtimer.ui.theme.selectedSegmentColors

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
        onPauseOnCallChanged = viewModel::onPauseOnCallChanged,
        onTtsChanged = viewModel::onTtsChanged,
        onNotificationPermissionRequested = viewModel::onNotificationPermissionRequested,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongParameterList") // Callbacks for all settings controls are needed
fun AppSettingsScreenContent(
    uiState: AppSettingsUiState,
    onBack: () -> Unit,
    onThemeChanged: (AppTheme) -> Unit,
    onHapticsChanged: (Boolean) -> Unit,
    onKeepScreenOnChanged: (Boolean) -> Unit,
    onPauseOnCallChanged: (Boolean) -> Unit,
    onTtsChanged: (Boolean) -> Unit,
    onNotificationPermissionRequested: () -> Unit,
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
            onPauseOnCallChanged = onPauseOnCallChanged,
            onTtsChanged = onTtsChanged,
            onNotificationPermissionRequested = onNotificationPermissionRequested,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress(
    "LongMethod", // Theme row, language row, three switch rows, and the notification row are all needed
    "LongParameterList", // Callbacks for all settings controls are needed
)
private fun AppSettingsBody(
    innerPadding: PaddingValues,
    uiState: AppSettingsUiState,
    onThemeChanged: (AppTheme) -> Unit,
    onHapticsChanged: (Boolean) -> Unit,
    onKeepScreenOnChanged: (Boolean) -> Unit,
    onPauseOnCallChanged: (Boolean) -> Unit,
    onTtsChanged: (Boolean) -> Unit,
    onNotificationPermissionRequested: () -> Unit,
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
                    colors = selectedSegmentColors(),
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
                    colors = selectedSegmentColors(),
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
        SettingsSwitchRow(
            label = stringResource(R.string.app_settings_label_tts),
            checked = uiState.ttsEnabled,
            onCheckedChange = onTtsChanged,
        )
        SettingsSwitchRow(
            label = stringResource(R.string.app_settings_label_pause_on_call),
            checked = uiState.pauseOnCallEnabled,
            onCheckedChange = onPauseOnCallChanged,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            NotificationPermissionRow(
                hasRequestedBefore = uiState.hasRequestedNotificationPermission,
                onPermissionRequested = onNotificationPermissionRequested,
            )
        }
    }
}

@Composable
private fun NotificationPermissionRow(
    hasRequestedBefore: Boolean,
    onPermissionRequested: () -> Unit,
) {
    val context = LocalContext.current

    fun checkGranted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    var isGranted by remember { mutableStateOf(checkGranted()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME, lifecycleOwner) {
        isGranted = checkGranted()
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            isGranted = granted
        }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.app_settings_label_notifications))
        if (isGranted) {
            Text(stringResource(R.string.app_settings_notifications_granted))
        } else {
            TextButton(onClick = {
                val activity = context as Activity
                val canShowRationale =
                    ActivityCompat.shouldShowRequestPermissionRationale(
                        activity,
                        Manifest.permission.POST_NOTIFICATIONS,
                    )
                if (!hasRequestedBefore || canShowRationale) {
                    onPermissionRequested()
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null),
                        ),
                    )
                }
            }) {
                Text(
                    stringResource(
                        if (hasRequestedBefore) {
                            R.string.app_settings_notifications_denied
                        } else {
                            R.string.app_settings_notifications_off
                        },
                    ),
                )
            }
        }
    }
}
