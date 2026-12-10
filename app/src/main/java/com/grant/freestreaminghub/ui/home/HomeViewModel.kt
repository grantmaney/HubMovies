package com.grant.freestreaminghub.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grant.freestreaminghub.HubApp
import com.grant.freestreaminghub.data.MatchScores
import com.grant.freestreaminghub.data.Recommender
import com.grant.freestreaminghub.data.TmdbClient
import com.grant.freestreaminghub.data.TopTen
import com.grant.freestreaminghub.data.TmdbItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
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
    /** Wide picture cards (Continue watching) instead of posters. */
    val wide: Boolean = false,
    /** Per-card second line on wide cards ("S5 E1 · 23 min left"). */
    val subtitles: Map<String, String> = emptyMap(),
    /** Adds a "See all" card at the end that opens the full list. */
    val seeAll: (() -> Unit)? = null,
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
            wide = true,
            subtitles = open.associate { (t, p) -> t.key to p.leftLabel },
        )
    }

    private suspend fun full(titles: List<SavedTitle>) = TitleDetails.full(titles)

    /** Saved titles, newest first. */
    private val watchlistRow: Flow<HomeRow?> = HubApp.library.watchlist.map { list ->
        if (list.isEmpty()) null else HomeRow("My List", items = full(list))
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
        }.filter { !it.isEmpty }
    }

    private companion object {
        const val TRENDING = "Trending this week"
    }
}
