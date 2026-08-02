package io.github.lespelos.punchtimer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
import io.github.lespelos.punchtimer.ui.navigation.PunchTimerNavGraph
import io.github.lespelos.punchtimer.ui.theme.PunchTimerTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PunchTimerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    PunchTimerNavGraph()
                }
            }
        }
    }
}
