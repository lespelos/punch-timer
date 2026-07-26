package io.github.lespelos.punchtimer.spike

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf

class MusicSpikeViewModel(
    private val appContext: Context,
) {
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mediaSessionManager =
        appContext.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val listenerComponent = ComponentName(appContext, SpikeNotificationListenerService::class.java)

    val log = mutableStateListOf<String>()
    val sessions = mutableStateListOf<MediaController>()
    val selectedSessionIndex = mutableStateOf(-1)

    private var focusRequest: AudioFocusRequest? = null
    private val focusChangeListener =
        AudioManager.OnAudioFocusChangeListener { change ->
            appendLog("Duck: focus changed to ${audioFocusChangeName(change)}")
        }

    fun sendMediaKey(
        keyCode: Int,
        label: String,
    ) {
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        appendLog("A: dispatched $label")
    }

    fun openNotificationAccessSettings(): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    fun refreshSessions() {
        sessions.clear()
        selectedSessionIndex.value = -1
        try {
            val active = mediaSessionManager.getActiveSessions(listenerComponent)
            sessions.addAll(active)
            val names = active.joinToString { it.packageName }
            appendLog("B: found ${active.size} active session(s): $names")
            if (active.isNotEmpty()) {
                selectedSessionIndex.value = 0
            }
        } catch (e: SecurityException) {
            appendLog("B: notification access not granted (${e.message})")
        }
    }

    fun sendTransportCommand(
        label: String,
        command: (MediaController) -> Unit,
    ) {
        val session = sessions.getOrNull(selectedSessionIndex.value)
        if (session == null) {
            appendLog("B: no session selected")
            return
        }
        command(session)
        appendLog("B: sent $label to ${session.packageName}")
    }

    fun duck() {
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        val attributes =
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        val request =
            AudioFocusRequest
                .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
        focusRequest = request
        val result = audioManager.requestAudioFocus(request)
        appendLog("Duck: requestAudioFocus() -> ${audioFocusRequestResultName(result)}")
    }

    fun unduck() {
        val request = focusRequest
        if (request == null) {
            appendLog("Duck: nothing to abandon")
            return
        }
        val result = audioManager.abandonAudioFocusRequest(request)
        appendLog("Duck: abandonAudioFocusRequest() -> ${audioFocusRequestResultName(result)}")
        focusRequest = null
    }

    private fun appendLog(message: String) {
        log.add(formatLogEntry(message, System.currentTimeMillis()))
    }
}
