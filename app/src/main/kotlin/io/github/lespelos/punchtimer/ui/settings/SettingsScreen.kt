@file:Suppress("TooManyFunctions") // one small composable per group of settings

package io.github.lespelos.punchtimer.ui.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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

private val LANGUAGE_TAGS = listOf<String?>(null, "en")

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var languageTag by remember { mutableStateOf(currentLanguageTag()) }
    var sheet by remember { mutableStateOf<SettingsSheet?>(null) }
    val notifications =
        rememberNotificationPermission(
            hasRequestedBefore = uiState.hasRequestedNotificationPermission,
            onPermissionRequested = viewModel::onNotificationPermissionRequested,
        )

    SettingsScreenContent(
        uiState = uiState,
        notificationsAvailable = notifications.isAvailable,
        notificationsOn = notifications.isGranted,
        languageTag = languageTag,
        callbacks =
            SettingsCallbacks(
                onBack = onBack,
                onCueSoundsChanged = viewModel::onCueSoundsChanged,
                onDuckingChanged = viewModel::onDuckingChanged,
                onTtsChanged = viewModel::onTtsChanged,
                onWarningClick = { sheet = SettingsSheet.Warning },
                onHapticsChanged = viewModel::onHapticsChanged,
                onKeepScreenOnChanged = viewModel::onKeepScreenOnChanged,
                onPauseOnCallChanged = viewModel::onPauseOnCallChanged,
                onNotificationClick = notifications.onClick,
                onThemeChanged = viewModel::onThemeChanged,
                onLanguageClick = { sheet = SettingsSheet.Language },
            ),
    )

    when (sheet) {
        SettingsSheet.Warning ->
            WarningSheet(
                currentMs = uiState.warningOffsetMs,
                onSelect = viewModel::onWarningOffsetChanged,
                onDismiss = { sheet = null },
            )
        SettingsSheet.Language ->
            LanguageSheet(
                currentTag = languageTag,
                onSelect = { tag ->
                    languageTag = tag
                    (context as? Activity)?.let { applyLanguage(it, tag) }
                },
                onDismiss = { sheet = null },
            )
        null -> Unit
    }
}

private enum class SettingsSheet { Warning, Language }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreenContent(
    uiState: SettingsUiState,
    notificationsAvailable: Boolean,
    notificationsOn: Boolean,
    languageTag: String?,
    callbacks: SettingsCallbacks,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.settings_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            SoundCuesSection(uiState, callbacks)
            DuringWorkoutSection(uiState, notificationsAvailable, notificationsOn, callbacks)
            AppSection(uiState, languageTag, callbacks)
        }
    }
}

@Composable
private fun SoundCuesSection(
    uiState: SettingsUiState,
    callbacks: SettingsCallbacks,
) {
    SettingsSection(stringResource(R.string.settings_section_sound_cues))
    SettingsSwitchRow(
        label = stringResource(R.string.settings_cue_sounds),
        supporting = stringResource(R.string.settings_cue_sounds_hint),
        checked = uiState.cueSoundsEnabled,
        onCheckedChange = callbacks.onCueSoundsChanged,
    )
    // Ducking does nothing without cue sounds: the row is disabled, its stored value is left alone.
    SettingsSwitchRow(
        label = stringResource(R.string.settings_ducking),
        supporting = stringResource(R.string.settings_ducking_hint),
        checked = uiState.duckingEnabled,
        onCheckedChange = callbacks.onDuckingChanged,
        enabled = uiState.cueSoundsEnabled,
    )
    SettingsSwitchRow(
        label = stringResource(R.string.settings_tts),
        supporting = stringResource(R.string.settings_tts_hint),
        checked = uiState.ttsEnabled,
        onCheckedChange = callbacks.onTtsChanged,
    )
    SettingsValueRow(
        label = stringResource(R.string.settings_warning),
        supporting = stringResource(R.string.settings_warning_hint),
        value = warningSummaryText(uiState.warningOffsetMs),
        onClick = callbacks.onWarningClick,
    )
}

@Composable
private fun DuringWorkoutSection(
    uiState: SettingsUiState,
    notificationsAvailable: Boolean,
    notificationsOn: Boolean,
    callbacks: SettingsCallbacks,
) {
    SettingsSection(stringResource(R.string.settings_section_workout))
    SettingsSwitchRow(
        label = stringResource(R.string.settings_haptics),
        supporting = stringResource(R.string.settings_haptics_hint),
        checked = uiState.hapticsEnabled,
        onCheckedChange = callbacks.onHapticsChanged,
    )
    SettingsSwitchRow(
        label = stringResource(R.string.settings_keep_screen_on),
        supporting = stringResource(R.string.settings_keep_screen_on_hint),
        checked = uiState.keepScreenOnEnabled,
        onCheckedChange = callbacks.onKeepScreenOnChanged,
    )
    SettingsSwitchRow(
        label = stringResource(R.string.settings_pause_on_call),
        supporting = stringResource(R.string.settings_pause_on_call_hint),
        checked = uiState.pauseOnCallEnabled,
        onCheckedChange = callbacks.onPauseOnCallChanged,
    )
    if (notificationsAvailable) {
        SettingsValueRow(
            label = stringResource(R.string.settings_notification),
            supporting = stringResource(R.string.settings_notification_hint),
            value = stringResource(if (notificationsOn) R.string.settings_value_on else R.string.settings_value_off),
            onClick = callbacks.onNotificationClick,
        )
    }
}

@Composable
private fun AppSection(
    uiState: SettingsUiState,
    languageTag: String?,
    callbacks: SettingsCallbacks,
) {
    SettingsSection(stringResource(R.string.settings_section_app))
    Text(
        text = stringResource(R.string.settings_theme),
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp, bottom = 8.dp).semantics { heading() },
    )
    ThemeSelector(selected = uiState.theme, onSelect = callbacks.onThemeChanged)
    SettingsValueRow(
        label = stringResource(R.string.settings_language),
        supporting = null,
        value = languageLabel(languageTag),
        onClick = callbacks.onLanguageClick,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeSelector(
    selected: AppTheme,
    onSelect: (AppTheme) -> Unit,
) {
    val options =
        listOf(
            AppTheme.SYSTEM to stringResource(R.string.settings_theme_system),
            AppTheme.LIGHT to stringResource(R.string.settings_theme_light),
            AppTheme.DARK to stringResource(R.string.settings_theme_dark),
        )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (theme, label) ->
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                colors = selectedSegmentColors(),
                selected = selected == theme,
                onClick = { onSelect(theme) },
            ) {
                Text(label)
            }
        }
    }
}

@Composable
private fun warningSummaryText(offsetMs: Long): String =
    when (val summary = warningSummary(offsetMs)) {
        WarningSummary.None -> stringResource(R.string.settings_warning_none)
        is WarningSummary.Seconds -> stringResource(R.string.settings_warning_value, summary.value.toString())
        is WarningSummary.Decimal -> stringResource(R.string.settings_warning_value, summary.text)
    }

@Composable
private fun languageLabel(tag: String?): String =
    stringResource(if (tag == "en") R.string.settings_language_english else R.string.settings_language_system)

@Composable
private fun WarningSheet(
    currentMs: Long,
    onSelect: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    SettingsOptionSheet(
        title = stringResource(R.string.settings_warning_sheet_title),
        explanation = stringResource(R.string.settings_warning_sheet_hint),
        options = warningSheetOptions(currentMs),
        selected = currentMs,
        onSelect = onSelect,
        onDismiss = onDismiss,
    )
}

@Composable
internal fun warningSheetOptions(currentMs: Long): List<SheetOption<Long>> =
    warningChoicesMs(currentMs).map { ms ->
        val label =
            when (val summary = warningSummary(ms)) {
                WarningSummary.None -> stringResource(R.string.settings_warning_none)
                is WarningSummary.Seconds ->
                    pluralStringResource(
                        R.plurals.settings_warning_choice_seconds,
                        summary.value.toInt(),
                        summary.value.toInt(),
                    )
                is WarningSummary.Decimal -> stringResource(R.string.settings_warning_choice_decimal, summary.text)
            }
        SheetOption(ms, label)
    }

@Composable
private fun LanguageSheet(
    currentTag: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    SettingsOptionSheet(
        title = stringResource(R.string.settings_language),
        explanation = null,
        options = languageSheetOptions(),
        selected = currentTag,
        onSelect = onSelect,
        onDismiss = onDismiss,
    )
}

@Composable
internal fun languageSheetOptions(): List<SheetOption<String?>> =
    LANGUAGE_TAGS.map { tag -> SheetOption(tag, languageLabel(tag)) }

/** State and actions of the "Workout notification" row (Android 13+ runtime permission). */
private class NotificationPermissionState(
    val isAvailable: Boolean,
    val isGranted: Boolean,
    val onClick: () -> Unit,
)

@Composable
private fun rememberNotificationPermission(
    hasRequestedBefore: Boolean,
    onPermissionRequested: () -> Unit,
): NotificationPermissionState {
    val context = LocalContext.current
    val isAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun checkGranted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    var isGranted by remember { mutableStateOf(!isAvailable || checkGranted()) }
    // Refresh when coming back from the system settings.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME, LocalLifecycleOwner.current) {
        isGranted = !isAvailable || checkGranted()
    }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            isGranted = granted
        }

    return NotificationPermissionState(
        isAvailable = isAvailable,
        isGranted = isGranted,
        onClick = {
            val activity = context as Activity
            val canShowRationale =
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
            if (!isGranted && (!hasRequestedBefore || canShowRationale)) {
                onPermissionRequested()
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                context.openAppDetailsSettings()
            }
        },
    )
}

private fun Context.openAppDetailsSettings() {
    startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
    )
}
