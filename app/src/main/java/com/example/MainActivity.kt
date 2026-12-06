package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.screens.alarm_edit.AlarmEditScreen
import com.example.ui.screens.alarm_edit.AlarmEditViewModel
import com.example.ui.screens.history.HistoryScreen
import com.example.ui.screens.history.HistoryViewModel
import com.example.ui.screens.home.HomeScreen
import com.example.ui.screens.home.HomeViewModel
import com.example.ui.screens.bedtime.BedtimeScreen
import com.example.ui.screens.onboarding.OnboardingScreen
import com.example.ui.screens.reliability.ReliabilityScreen
import com.example.ui.screens.test.TestModeScreen
import com.example.ui.theme.RepRiseTheme

class MainActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        (application as RepRiseApp).runHealthCheck("app opened")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as RepRiseApp

        setContent {
            RepRiseTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    RepRiseNavHost(app = app)
                }
            }
        }
    }
}

@Composable
fun RepRiseNavHost(app: RepRiseApp) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = "home"
    ) {
        composable("home") {
            val homeFactory = HomeViewModel.Factory(
                context = app.applicationContext,
                alarmRepository = app.alarmRepository,
                historyRepository = app.historyRepository
            )
            val homeViewModel = ViewModelProvider(navController.currentBackStackEntry!!, homeFactory)[HomeViewModel::class.java]

            HomeScreen(
                viewModel = homeViewModel,
                onNavigateToCreateAlarm = { navController.navigate("alarm_edit/0") },
                onNavigateToEditAlarm = { alarmId -> navController.navigate("alarm_edit/$alarmId") },
                onNavigateToStats = { navController.navigate("stats") },
                onNavigateToPermissions = { navController.navigate("onboarding") },
                onNavigateToReliability = { navController.navigate("reliability") },
                onNavigateToBedtime = { navController.navigate("bedtime") },
                onNavigateToTest = { navController.navigate("test") }
            )
        }

        composable(
            route = "alarm_edit/{alarmId}",
            arguments = listOf(navArgument("alarmId") { type = NavType.LongType })
        ) { backStackEntry ->
            val alarmId = backStackEntry.arguments?.getLong("alarmId") ?: 0L
            val editFactory = AlarmEditViewModel.Factory(
                context = app.applicationContext,
                alarmId = alarmId,
                alarmRepository = app.alarmRepository
            )
            val editViewModel = ViewModelProvider(backStackEntry, editFactory)[AlarmEditViewModel::class.java]

            AlarmEditScreen(
                viewModel = editViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable("stats") { backStackEntry ->
            val statsFactory = HistoryViewModel.Factory(historyRepository = app.historyRepository)
            val statsViewModel = ViewModelProvider(backStackEntry, statsFactory)[HistoryViewModel::class.java]

            HistoryScreen(
                viewModel = statsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable("reliability") {
            ReliabilityScreen(onNavigateBack = { navController.popBackStack() })
        }

        composable("test") {
            TestModeScreen(onNavigateBack = { navController.popBackStack() })
        }

        composable("bedtime") {
            BedtimeScreen(onNavigateBack = { navController.popBackStack() })
        }

        composable("onboarding") {
            OnboardingScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
