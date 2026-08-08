package io.github.lespelos.punchtimer.spike

import android.content.Context
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.lespelos.punchtimer.core.data.AppTheme
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme

class MusicSpikeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PunchTimerTheme(theme = AppTheme.SYSTEM) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MusicSpikeScreen()
                }
            }
        }
    }
}

@Composable
private fun MusicSpikeScreen() {
    val context = LocalContext.current
    val viewModel = remember { MusicSpikeViewModel(context.applicationContext) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(text = "PunchTimer Spike", style = MaterialTheme.typography.headlineSmall)
        MechanismASection(viewModel)
        MechanismBSection(viewModel, context)
        DuckingSection(viewModel)
        EventLogSection(viewModel)
    }
}

@Composable
private fun MechanismASection(viewModel: MusicSpikeViewModel) {
    SectionHeader("Mechanism A — media key dispatch")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { viewModel.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY, "PLAY") }) {
            Text("A: Send PLAY")
        }
        Button(onClick = { viewModel.sendMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE, "PAUSE") }) {
            Text("A: Send PAUSE")
        }
    }
}

@Composable
private fun MechanismBSection(
    viewModel: MusicSpikeViewModel,
    context: Context,
) {
    SectionHeader("Mechanism B — MediaSessionManager")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { context.startActivity(viewModel.openNotificationAccessSettings()) }) {
            Text("Grant notification access")
        }
        Button(onClick = { viewModel.refreshSessions() }) {
            Text("B: Refresh sessions")
        }
    }
    SessionPicker(viewModel)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { viewModel.sendTransportCommand("PLAY") { it.transportControls.play() } }) {
            Text("B: Send PLAY")
        }
        Button(onClick = { viewModel.sendTransportCommand("PAUSE") { it.transportControls.pause() } }) {
            Text("B: Send PAUSE")
        }
    }
}

@Composable
private fun SessionPicker(viewModel: MusicSpikeViewModel) {
    var expanded by remember { mutableStateOf(false) }
    val selected = viewModel.sessions.getOrNull(viewModel.selectedSessionIndex.value)
    val label = selected?.packageName ?: "No session selected"

    Button(onClick = { expanded = true }) {
        Text(label)
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        viewModel.sessions.forEachIndexed { index, controller ->
            DropdownMenuItem(
                text = { Text(controller.packageName) },
                onClick = {
                    viewModel.selectedSessionIndex.value = index
                    expanded = false
                },
            )
        }
    }
}

@Composable
private fun DuckingSection(viewModel: MusicSpikeViewModel) {
    SectionHeader("Ducking")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { viewModel.duck() }) {
            Text("Duck")
        }
        Button(onClick = { viewModel.unduck() }) {
            Text("Unduck")
        }
    }
}

@Composable
private fun ColumnScope.EventLogSection(viewModel: MusicSpikeViewModel) {
    SectionHeader("Event log")
    LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
        items(viewModel.log) { entry ->
            Text(text = entry, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(text = title, style = MaterialTheme.typography.titleMedium)
}
