package io.github.lespelos.punchtimer.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.lespelos.punchtimer.ui.home.HomeScreen
import io.github.lespelos.punchtimer.ui.onboarding.OnboardingScreen
import io.github.lespelos.punchtimer.ui.settings.SettingsScreen
import io.github.lespelos.punchtimer.ui.timer.TimerCompleteScreen
import io.github.lespelos.punchtimer.ui.timer.TimerScreen

const val HOME_ROUTE = "home"
const val ONBOARDING_ROUTE = "onboarding"
const val TIMER_ROUTE = "timer"
const val TIMER_COMPLETE_ROUTE = "timer_complete"
const val SETTINGS_ROUTE = "settings"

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
                onSettingsClick = { navController.navigate(SETTINGS_ROUTE) },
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
            TimerCompleteScreen(
                onDone = { navController.popBackStack(HOME_ROUTE, inclusive = false) },
                // The finished screen is replaced, not stacked under the new workout: back from the Timer
                // asks to end the workout, and from Home leaves the app.
                onStartAgain = {
                    navController.navigate(TIMER_ROUTE) {
                        popUpTo(HOME_ROUTE)
                        launchSingleTop = true
                    }
                },
            )
        }
        composable(SETTINGS_ROUTE) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}
