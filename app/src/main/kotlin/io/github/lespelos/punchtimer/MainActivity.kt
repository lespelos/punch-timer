package io.github.lespelos.punchtimer

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
import io.github.lespelos.punchtimer.core.data.AppSettings
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.ui.navigation.HOME_ROUTE
import io.github.lespelos.punchtimer.ui.navigation.ONBOARDING_ROUTE
import io.github.lespelos.punchtimer.ui.navigation.PunchTimerNavGraph
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme
import kotlinx.coroutines.flow.take
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject
    lateinit var settingsRepository: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val appSettings by settingsRepository.appSettings.collectAsState(initial = AppSettings())
            // take(1): a live collection would make startDestination mutable, triggering a
            // NavGraph rebuild + back-stack reset when onboarding completes
            val hasSeenOnboarding by
                remember { settingsRepository.hasSeenOnboarding.take(1) }
                    .collectAsState(initial = null)
            PunchTimerTheme(theme = appSettings.theme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    hasSeenOnboarding?.let { seen ->
                        PunchTimerNavGraph(startDestination = if (seen) HOME_ROUTE else ONBOARDING_ROUTE)
                    }
                }
            }
        }
    }
}
