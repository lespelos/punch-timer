package io.github.lespelos.punchtimer

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import io.github.lespelos.punchtimer.core.data.AppSettings
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.service.WorkoutService
import io.github.lespelos.punchtimer.ui.navigation.HOME_ROUTE
import io.github.lespelos.punchtimer.ui.navigation.ONBOARDING_ROUTE
import io.github.lespelos.punchtimer.ui.navigation.PunchTimerNavGraph
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var workoutRepository: WorkoutStateRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoreWorkoutIfAny()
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

    // A workout that was running when the process died is rebuilt here (or already was, by the
    // OS-restarted service) and the foreground service re-attached to it; HomeScreen then routes to
    // the Timer screen as soon as the repository reports it Running. Done from the foreground
    // activity, which is always allowed to start a foreground service, as a fallback for a restart
    // the OS did not perform (or Android 12+ refused to start in the background).
    private fun restoreWorkoutIfAny() {
        lifecycleScope.launch {
            if (workoutRepository.restore()) {
                val intent =
                    Intent(this@MainActivity, WorkoutService::class.java).apply {
                        action = WorkoutService.ACTION_RESTORE
                    }
                ContextCompat.startForegroundService(this@MainActivity, intent)
            }
        }
    }
}
