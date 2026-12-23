package io.github.lespelos.punchtimer.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.lespelos.punchtimer.ui.home.HomeScreen
import io.github.lespelos.punchtimer.ui.onboarding.OnboardingScreen
import io.github.lespelos.punchtimer.ui.settings.AppSettingsScreen
import io.github.lespelos.punchtimer.ui.settings.MusicSettingsScreen
import io.github.lespelos.punchtimer.ui.settings.SettingsHubScreen
import io.github.lespelos.punchtimer.ui.timer.TimerCompleteScreen
import io.github.lespelos.punchtimer.ui.timer.TimerScreen

const val HOME_ROUTE = "home"
const val ONBOARDING_ROUTE = "onboarding"
const val TIMER_ROUTE = "timer"
const val TIMER_COMPLETE_ROUTE = "timer_complete"
const val SETTINGS_HUB_ROUTE = "settings_hub"
const val MUSIC_SETTINGS_ROUTE = "settings/music"
const val APP_SETTINGS_ROUTE = "settings/app"

@Composable
fun PunchTimerNavGraph(
    navController: NavHostController = rememberNavController(),
    startDestination: String = HOME_ROUTE,
) {
    NavHost(navController = navController, startDestination = startDestination) {
        composable(ONBOARDING_ROUTE) {
            OnboardingScreen(
                onOnboardingComplete = {
                    navController.navigate(HOME_ROUTE) {
                        popUpTo(ONBOARDING_ROUTE) { inclusive = true }
                        launchSingleTop = true
                    }
                },
            )
        }
        composable(HOME_ROUTE) {
            HomeScreen(
                // singleTop: Home both navigates on Start and when it sees a running workout.
                onStarted = { navController.navigate(TIMER_ROUTE) { launchSingleTop = true } },
                onSettingsClick = { navController.navigate(SETTINGS_HUB_ROUTE) },
            )
        }
        composable(TIMER_ROUTE) {
            TimerScreen(
                onWorkoutComplete = {
                    navController.navigate(TIMER_COMPLETE_ROUTE) { popUpTo(HOME_ROUTE) }
                },
                onWorkoutStopped = {
                    navController.popBackStack(HOME_ROUTE, inclusive = false)
                },
            )
        }
        composable(TIMER_COMPLETE_ROUTE) {
            TimerCompleteScreen(onDone = { navController.popBackStack(HOME_ROUTE, inclusive = false) })
        }
        composable(SETTINGS_HUB_ROUTE) {
            SettingsHubScreen(
                onBack = { navController.popBackStack() },
                onMusicSettingsClick = { navController.navigate(MUSIC_SETTINGS_ROUTE) },
                onAppSettingsClick = { navController.navigate(APP_SETTINGS_ROUTE) },
            )
        }
        composable(MUSIC_SETTINGS_ROUTE) {
            MusicSettingsScreen(onBack = { navController.popBackStack() })
        }
        composable(APP_SETTINGS_ROUTE) {
            AppSettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}
