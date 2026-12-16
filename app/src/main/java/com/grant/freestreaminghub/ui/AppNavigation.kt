package com.grant.freestreaminghub.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.grant.freestreaminghub.HubApp
import com.grant.freestreaminghub.data.Genre
import com.grant.freestreaminghub.data.SortOption
import com.grant.freestreaminghub.data.TmdbItem
import com.grant.freestreaminghub.ui.browse.BrowseScreen
import com.grant.freestreaminghub.ui.catalog.CatalogScreen
import com.grant.freestreaminghub.ui.catalog.Kind
import com.grant.freestreaminghub.ui.catalog.SeeAll
import com.grant.freestreaminghub.ui.components.Dest
import com.grant.freestreaminghub.ui.detail.DetailScreen
import com.grant.freestreaminghub.ui.home.HomeScreen
import com.grant.freestreaminghub.ui.mylist.MyListScreen
import com.grant.freestreaminghub.ui.player.PlayerScreen
import com.grant.freestreaminghub.ui.search.SearchScreen
import com.grant.freestreaminghub.ui.settings.SettingsScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

// Type-safe routes: each screen's address is a @Serializable type,
// and its arguments are just constructor parameters.
@Serializable
object HomeRoute

@Serializable
object SearchRoute

/**
 * The Movies and Shows pages. Two routes, not one with a kind: the side rail saves and restores
 * pages by route, so a shared route made Shows reopen Movies (or do nothing) and vice versa.
 */
@Serializable
object MoviesRoute

@Serializable
object ShowsRoute

/** "See all": every title of a kind, optionally one genre, in a sort order (enum names). */
@Serializable
data class BrowseRoute(val kind: String, val genre: String? = null, val sort: String = "Popular")

@Serializable
object MyListRoute

@Serializable
object SettingsRoute

/**
 * The player: a movie, or one episode of a show ([season]/[episode] are 0 for movies).
 * It finds the video itself; [startMs] is where to start (a resume point, or 0).
 */
@Serializable
data class PlayerRoute(
    val mediaType: String,
    val id: Int,
    val season: Int = 0,
    val episode: Int = 0,
    val startMs: Long = 0,
)

@Serializable
data class DetailRoute(val mediaType: String, val id: Int)

@Composable
fun AppNavigation() {
    val profiles by HubApp.library.profiles.collectAsStateWithLifecycle(null)
    val active by HubApp.library.active.collectAsStateWithLifecycle()
    // "Who's watching?": at start when 2+ people use this TV (one profile goes straight in),
    // and from the rail's profile picture. fromRail: Back returns to the app instead of leaving.
    var picking by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var fromRail by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val list = profiles
    androidx.compose.foundation.layout.Box {
        when {
            list == null -> com.grant.freestreaminghub.ui.components.HubBackground {}
            (picking ?: (list.size > 1).also { picking = it }) -> com.grant.freestreaminghub.ui.profiles.ProfileGate(
                profiles = list,
                activeId = active,
                onPick = { id ->
                    scope.launch {
                        HubApp.library.setActive(id)
                        com.grant.freestreaminghub.data.MatchScores.byKey.clear()
                        picking = false
                    }
                },
                onBack = if (fromRail) ({ picking = false }) else null,
            )
            // Keyed on the profile: switching rebuilds every page (fresh Continue watching, picks).
            else -> key(active) {
                ProfileNav(onSwitchProfile = { fromRail = true; picking = true })
            }
        }
        // A newer version on offer (TVs that got the app with Downloader): its steps over any page.
        com.grant.freestreaminghub.ui.components.UpdateHost()
    }
}

/** Every page for the profile that's watching. */
@Composable
private fun ProfileNav(onSwitchProfile: () -> Unit) {
    // Remembers the back stack. The remote's Back button pops it automatically.
    val navController = rememberNavController()

    // Send to TV from a paired phone: open the player for that title (also one that came in
    // while the app was starting up).
    androidx.compose.runtime.LaunchedEffect(Unit) {
        fun open(r: com.grant.freestreaminghub.data.PlayRequest) {
            navController.navigate(PlayerRoute(r.mediaType, r.id, r.season, r.episode, r.startMs)) {
                // A player already open makes way for the new title.
                popUpTo(HomeRoute) { inclusive = false }
            }
        }
        com.grant.freestreaminghub.data.PhoneLink.take()?.let(::open)
        com.grant.freestreaminghub.data.PhoneLink.playRequests.collect {
            com.grant.freestreaminghub.data.PhoneLink.take()?.let(::open)
        }
    }
    NavHost(
        navController = navController,
        startDestination = HomeRoute,
        enterTransition = { fadeIn(tween(260)) + scaleIn(tween(320), initialScale = 0.98f) },
        exitTransition = { fadeOut(tween(180)) },
        popEnterTransition = { fadeIn(tween(260)) + scaleIn(tween(320), initialScale = 1.02f) },
        popExitTransition = { fadeOut(tween(180)) + scaleOut(tween(220), targetScale = 0.98f) },
    ) {
        val openDetail: (TmdbItem) -> Unit = { item ->
            navController.navigate(DetailRoute(item.mediaType ?: "movie", item.id))
        }
        // The side rail: each main page sits right above Home in the back stack, so Back from
        // any of them returns Home, and switching pages doesn't pile up history.
        val go: (Dest) -> Unit = { d ->
            if (d == Dest.Profile) {
                onSwitchProfile()
            } else if (d == Dest.Home) {
                navController.popBackStack(HomeRoute, inclusive = false)
            } else {
                val route: Any = when (d) {
                    Dest.Search -> SearchRoute
                    Dest.Movies -> MoviesRoute
                    Dest.Shows -> ShowsRoute
                    Dest.MyList -> MyListRoute
                    Dest.Settings -> SettingsRoute
                    Dest.Home, Dest.Profile -> HomeRoute
                }
                navController.navigate(route) {
                    popUpTo(HomeRoute) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
        val seeAll: (SeeAll) -> Unit = { s ->
            navController.navigate(BrowseRoute(s.kind.name, s.genre?.name, s.sort.name))
        }

        composable<HomeRoute> {
            HomeScreen(onItemClick = openDetail, onNavigate = go)
        }
        composable<SearchRoute> {
            SearchScreen(onItemClick = openDetail, onNavigate = go)
        }
        composable<MoviesRoute> {
            CatalogScreen(Kind.Movies, onItemClick = openDetail, onSeeAll = seeAll, onNavigate = go)
        }
        composable<ShowsRoute> {
            CatalogScreen(Kind.Shows, onItemClick = openDetail, onSeeAll = seeAll, onNavigate = go)
        }
        composable<BrowseRoute> { entry ->
            val r = entry.toRoute<BrowseRoute>()
            val start = SeeAll(
                Kind.valueOf(r.kind),
                r.genre?.let { g -> Genre.entries.firstOrNull { it.name == g } },
                SortOption.entries.firstOrNull { it.name == r.sort } ?: SortOption.Popular,
            )
            BrowseScreen(start, onItemClick = openDetail, onNavigate = go)
        }
        composable<MyListRoute> {
            MyListScreen(onItemClick = openDetail, onNavigate = go)
        }
        composable<SettingsRoute> {
            SettingsScreen(
                onShowTour = {
                    // Home shows the tour again when the flag is off.
                    HubApp.appScope.launch { HubApp.settings.setTourSeen(false) }
                    navController.popBackStack(HomeRoute, inclusive = false)
                },
                onNavigate = go,
            )
        }
        composable<PlayerRoute> {
            PlayerScreen(onExit = { navController.popBackStack() })
        }
        composable<DetailRoute> {
            DetailScreen(onItemClick = openDetail, onPlay = { navController.navigate(it) })
        }
    }
}
