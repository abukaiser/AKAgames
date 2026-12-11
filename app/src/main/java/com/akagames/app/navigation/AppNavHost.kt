package com.akagames.app.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.akagames.app.GameRegistry
import com.akagames.app.home.HomeScreen
import com.akagames.app.settings.SettingsScreen

object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val GAME = "game/{gameId}"
    fun game(id: String) = "game/$id"
}

/** One route serves every registered game; the registry maps the ID to its screen. */
@Composable
fun AppNavHost(navController: NavHostController = rememberNavController()) {
    val backToGames: () -> Unit = {
        if (!navController.popBackStack(Routes.HOME, inclusive = false)) {
            navController.navigate(Routes.HOME)
        }
    }
    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                onOpenGame = { id -> navController.navigate(Routes.game(id)) { launchSingleTop = true } },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
        composable(
            route = Routes.GAME,
            arguments = listOf(navArgument("gameId") { type = NavType.StringType }),
        ) { entry ->
            val game = GameRegistry.find(entry.arguments?.getString("gameId"))
            if (game == null) {
                LaunchedEffect(Unit) { backToGames() }
            } else {
                key(game.id) { game.content(backToGames) }
            }
        }
    }
}
