package com.grant.freestreaminghub.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.grant.freestreaminghub.ui.player.PlayerScreen
import com.grant.freestreaminghub.data.TmdbItem
import com.grant.freestreaminghub.ui.browse.BrowseScreen
import com.grant.freestreaminghub.ui.detail.DetailScreen
import com.grant.freestreaminghub.ui.home.HomeScreen
import com.grant.freestreaminghub.ui.search.SearchScreen
import com.grant.freestreaminghub.ui.settings.SettingsScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut

// Type-safe routes: each screen's address is a @Serializable type,
// and its arguments are just constructor parameters.
@Serializable
object HomeRoute

@Serializable
object SearchRoute

@Serializable
object BrowseRoute

@Serializable
object SettingsRoute

/**
 * The in-app player: [url] is the video link, [key] ("movie-1234") names it for resume points,
 * [subtitle] is the small line over the title ("2004 · Movie"), [referer] is sent with the
 * link's requests when its server needs one.
 */
@Serializable
data class PlayerRoute(
    val key: String,
    val title: String,
    val url: String,
    val subtitle: String = "",
    val description: String = "",
    val referer: String = "",
    val startMs: Long = 0,
)

@Serializable
data class DetailRoute(val mediaType: String, val id: Int)

@Composable
fun AppNavigation() {
    // Remembers the back stack. The remote's Back button pops it automatically.
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        enterTransition = { fadeIn(tween(260)) + scaleIn(tween(320), initialScale = 0.97f) },
        exitTransition = { fadeOut(tween(180)) },
        popEnterTransition = { fadeIn(tween(260)) + scaleIn(tween(320), initialScale = 1.03f) },
        popExitTransition = { fadeOut(tween(180)) + scaleOut(tween(220), targetScale = 0.97f) },
    ) {
        // Home and Search both open the same detail screen.
        val openDetail: (TmdbItem) -> Unit = { item ->
            navController.navigate(DetailRoute(item.mediaType ?: "movie", item.id))
        }

        composable<HomeRoute> {
            HomeScreen(
                onItemClick = openDetail,
                onSearchClick = { navController.navigate(SearchRoute) },
                onBrowseClick = { navController.navigate(BrowseRoute) },
                onSettingsClick = { navController.navigate(SettingsRoute) },
            )
        }
        composable<PlayerRoute> {
            PlayerScreen(onExit = { navController.popBackStack() })
        }
        composable<BrowseRoute> {
            BrowseScreen(onItemClick = openDetail)
        }
        composable<SettingsRoute> {
            SettingsScreen(onShowTour = {
                // Home shows the tour again when the flag is off.
                com.grant.freestreaminghub.HubApp.appScope.launch { com.grant.freestreaminghub.HubApp.settings.setTourSeen(false) }
                navController.popBackStack(HomeRoute, inclusive = false)
            })
        }
        composable<SearchRoute> {
            SearchScreen(onItemClick = openDetail)
        }
        composable<DetailRoute> {
            DetailScreen(onItemClick = openDetail, onPlayHere = { navController.navigate(it) })
        }
    }
}
