package io.github.lespelos.punchtimer

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
import io.github.lespelos.punchtimer.core.data.AppSettings
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.ui.navigation.PunchTimerNavGraph
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject
    lateinit var settingsRepository: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val appSettings by settingsRepository.appSettings.collectAsState(initial = AppSettings())
            PunchTimerTheme(theme = appSettings.theme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    PunchTimerNavGraph()
                }
            }
        }
    }
}
