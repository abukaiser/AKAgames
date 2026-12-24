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
import com.akagames.app.about.AboutScreen
import com.akagames.app.settings.SettingsScreen
import com.akagames.app.ui.LocalAppSettings
import com.akagames.app.ui.MenuRoutes
import com.akagames.app.ui.updates.UpdateViewModel

object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings?section={section}"
    const val ABOUT = MenuRoutes.ABOUT
    const val GAME = "game/{gameId}"
    fun game(id: String) = "game/$id"
}

/** One route serves every registered game; the registry maps the ID to its screen. */
@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    /** In-app updates, owned by the activity so a download survives leaving Settings. */
    updates: UpdateViewModel? = null,
) {
    val backToGames: () -> Unit = {
        if (!navController.popBackStack(Routes.HOME, inclusive = false)) {
            navController.navigate(Routes.HOME)
        }
    }
    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                onOpenGame = { id -> navController.navigate(Routes.game(id)) { launchSingleTop = true } },
                onNavigate = { route -> navController.navigate(route) { launchSingleTop = true } },
            )
        }
        composable(
            route = Routes.SETTINGS,
            arguments = listOf(navArgument("section") { type = NavType.StringType; defaultValue = "" }),
        ) { entry ->
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onRoute = { route -> navController.navigate(route) { launchSingleTop = true } },
                updates = updates,
                section = entry.arguments?.getString("section"),
            )
        }
        composable(Routes.ABOUT) {
            AboutScreen(onBack = { navController.popBackStack() })
        }
        composable(
            route = Routes.GAME,
            arguments = listOf(navArgument("gameId") { type = NavType.StringType }),
        ) { entry ->
            val game = GameRegistry.find(entry.arguments?.getString("gameId"))
            // Locked games never open, however this route was reached.
            if (game == null || game.id !in LocalAppSettings.current.activeGames) {
                LaunchedEffect(Unit) { backToGames() }
            } else {
                key(game.id) { game.content(backToGames) }
            }
        }
    }
}
