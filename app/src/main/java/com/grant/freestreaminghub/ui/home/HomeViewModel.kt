package com.grant.freestreaminghub.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grant.freestreaminghub.HubApp
import com.grant.freestreaminghub.data.Discover
import com.grant.freestreaminghub.data.DiscoverFilters
import com.grant.freestreaminghub.data.MatchScores
import com.grant.freestreaminghub.data.MediaFilter
import com.grant.freestreaminghub.data.SortOption
import com.grant.freestreaminghub.data.Recommender
import com.grant.freestreaminghub.data.TmdbClient
import com.grant.freestreaminghub.data.TopTen
import com.grant.freestreaminghub.data.TmdbItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import com.grant.freestreaminghub.data.SavedTitle
import com.grant.freestreaminghub.data.WatchProgress

/**
 * One horizontal row of TMDB posters on the home screen.
 * [badge] is drawn on every poster; [progress] ("movie-1234" -> 0..1) draws resume bars.
 */
data class HomeRow(
    val title: String,
    val items: List<TmdbItem> = emptyList(),
    val badge: String? = null,
    val progress: Map<String, Float> = emptyMap(),
    /** Per-poster badges ("type-id" -> text), e.g. "97% MATCH". Wins over [badge]. */
    val badges: Map<String, String> = emptyMap(),
    /** A Top 10: a big rank number beside each poster. */
    val ranked: Boolean = false,
) {
    val isEmpty: Boolean get() = items.isEmpty()
}

/** Everything the home screen can be showing. */
sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Success(val rows: List<HomeRow>) : HomeUiState
    data class Error(val message: String) : HomeUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel : ViewModel() {
    private val retries = MutableStateFlow(0)
    private var lastSuccess: HomeUiState.Success? = null

    /**
     * Rebuilds the rows when Retry is pressed. transformLatest cancels a load that's still
     * running if a newer one starts.
     */
    private val remoteState: Flow<HomeUiState> =
        retries
            .transformLatest {
                // Keep showing the old rows while refreshing, instead of flashing "Loading…".
                if (lastSuccess == null) emit(HomeUiState.Loading)
                emit(
                    try {
                        HomeUiState.Success(fetchRows())
                            .also { lastSuccess = it }
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        // Only the exception's type and message; never request headers.
                        lastSuccess ?: HomeUiState.Error("${e::class.simpleName}: ${e.message}")
                    },
                )
            }

    /**
     * Everything started and not finished, newest first, with a progress bar. A show stays on
     * the row after an episode ends when there's a next one (badge "S1 E3").
     */
    private val continueRow: Flow<HomeRow?> = HubApp.library.progress.map { progress ->
        val open = progress.filter { it.isOpen }.mapNotNull { p -> p.savedTitle()?.let { it to p } }.take(20)
        if (open.isEmpty()) return@map null
        HomeRow(
            title = "Continue watching",
            items = full(open.map { it.first }),
            progress = open.filter { it.second.isResumable }.associate { (t, p) -> t.key to p.fraction },
            badges = open.mapNotNull { (t, p) -> p.episodeLabel?.let { t.key to it } }.toMap(),
        )
    }

    private fun WatchProgress.savedTitle(): SavedTitle? {
        val id = tmdbId ?: return null
        return SavedTitle(mediaType, id, title, null, updatedAt)
    }

    // Saved titles only keep a name and poster. Fill in the rest (backdrop, year, rating,
    // description) for the hero, once per title per session, all at the same time.
    private val details = java.util.concurrent.ConcurrentHashMap<String, TmdbItem>()

    private suspend fun full(titles: List<SavedTitle>): List<TmdbItem> = coroutineScope {
        titles.map { t ->
            async {
                details[t.key] ?: runCatching {
                    val d = if (t.mediaType == "tv") TmdbClient.api.tvDetail(t.id, "") else TmdbClient.api.movieDetail(t.id, "")
                    TmdbItem(
                        id = t.id, mediaType = t.mediaType, title = t.title,
                        posterPath = t.posterPath ?: d.posterPath, backdropPath = d.backdropPath, overview = d.overview,
                        releaseDate = d.releaseDate, firstAirDate = d.firstAirDate, voteAverage = d.voteAverage,
                    )
                }.getOrNull()?.also { details[t.key] = it } ?: t.toItem()
            }
        }.awaitAll()
    }

    /** Saved titles, newest first. */
    private val watchlistRow: Flow<HomeRow?> = HubApp.library.watchlist.map { list ->
        if (list.isEmpty()) null else HomeRow("My watchlist", items = full(list))
    }

    /**
     * Remote rows plus local rows that stay live: "Continue watching" on top, and
     * "My watchlist" after the personalized rows.
     */
    val state: StateFlow<HomeUiState> = combine(remoteState, continueRow, watchlistRow) { remote, cont, watch ->
        if (remote !is HomeUiState.Success) return@combine remote
        val rows = remote.rows.toMutableList()
        watch?.let { rows.add(rows.indexOfFirst { it.title == TRENDING }.let { i -> if (i < 0) 0 else i + 1 }, it) }
        cont?.let { rows.add(0, it) }
        remote.copy(rows = rows)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState.Loading)

    fun load() {
        retries.value++
    }

    /**
     * "Surprise me": a random well-rated title from what Home is showing, avoiding the last
     * few surprises.
     */
    fun surprise(): TmdbItem? {
        val rows = (state.value as? HomeUiState.Success)?.rows.orEmpty().filter { it.title != "Continue watching" }
        val pool = rows.flatMap { it.items }.distinctBy { "${it.mediaType}-${it.id}" }
        val good = pool.filter { it.voteAverage >= 7.0 && "${it.mediaType}-${it.id}" !in recentSurprises }.ifEmpty { pool }
        return good.randomOrNull()?.also {
            recentSurprises.add("${it.mediaType}-${it.id}")
            if (recentSurprises.size > 10) recentSurprises.removeAt(0)
        }
    }

    private val recentSurprises = mutableListOf<String>()

    /** Takes a title ("tv-1234") off Continue watching (forgets its resume point). */
    fun removeFromContinue(titleKey: String) {
        HubApp.appScope.launch { HubApp.library.removeProgress(titleKey) }
    }

    /** Fetches all rows at the same time. */
    private suspend fun fetchRows(): List<HomeRow> = coroutineScope {
        val api = TmdbClient.api
        val forYou = async {
            runCatching {
                // Based only on what you watch here (most recent first).
                val watched = HubApp.library.progress.first().mapNotNull { it.savedTitle() }
                val watchlist = HubApp.library.watchlist.first()
                if (watched.isEmpty()) null else Recommender.build(watched, exclude = watchlist.map { it.key }.toSet())
            }.getOrNull()
        }
        val topShows = async { runCatching { TopTen.load(TopTen.Kind.Shows) }.getOrNull() }
        val topFilms = async { runCatching { TopTen.load(TopTen.Kind.Movies) }.getOrNull() }
        val trending = async { api.trending().results.filter { it.mediaType != "person" } }
        val movies = async { api.popularMovies().results.map { it.copy(mediaType = "movie") } }
        val tv = async { api.popularTv().results.map { it.copy(mediaType = "tv") } }
        val topMovies = async { runCatching { Discover.page(DiscoverFilters(media = MediaFilter.Movies, sort = SortOption.TopRated)).items }.getOrNull() }
        val topTv = async { runCatching { Discover.page(DiscoverFilters(media = MediaFilter.Tv, sort = SortOption.TopRated)).items }.getOrNull() }
        val fy = forYou.await()
        // Match scores are shown on a title's page, not on the posters.
        fy?.topPicks?.forEach { MatchScores.byKey["${it.item.mediaType}-${it.item.id}"] = it.match }
        val picks = fy?.topPicks?.map { it.item }.orEmpty()
        buildList {
            if (picks.isNotEmpty()) add(HomeRow("Top picks for you", items = picks))
            topShows.await()?.let { add(HomeRow("Top 10 shows in the U.S. today", it, ranked = true)) }
            topFilms.await()?.let { add(HomeRow("Top 10 movies in the U.S. today", it, ranked = true)) }
            add(HomeRow(TRENDING, trending.await()))
            add(HomeRow("Popular movies", movies.await()))
            add(HomeRow("Popular shows", tv.await()))
            topMovies.await()?.let { add(HomeRow("Top rated movies", it)) }
            topTv.await()?.let { add(HomeRow("Top rated shows", it)) }
        }.filter { !it.isEmpty }
    }

    private companion object {
        const val TRENDING = "Trending this week"
    }
}
