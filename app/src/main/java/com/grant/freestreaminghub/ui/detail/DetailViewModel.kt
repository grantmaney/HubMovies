package com.grant.freestreaminghub.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.grant.freestreaminghub.HubApp
import com.grant.freestreaminghub.data.SavedTitle
import com.grant.freestreaminghub.data.StreamTarget
import com.grant.freestreaminghub.data.Streams
import com.grant.freestreaminghub.data.TmdbClient
import com.grant.freestreaminghub.data.TmdbDetail
import com.grant.freestreaminghub.data.TmdbEpisode
import com.grant.freestreaminghub.data.WatchProgress
import com.grant.freestreaminghub.ui.DetailRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DetailUiState {
    data object Loading : DetailUiState
    data class Success(val detail: TmdbDetail, val mediaType: String) : DetailUiState
    data class Error(val message: String) : DetailUiState
}

/** The episode list for the selected season of a TV show. */
sealed interface EpisodesUiState {
    data object Loading : EpisodesUiState
    data class Loaded(val episodes: List<TmdbEpisode>) : EpisodesUiState
    data class Error(val message: String) : EpisodesUiState
}

/** What the big Play button does: which movie/episode, from where, and its label. */
data class PlayPlan(val target: StreamTarget, val startMs: Long, val label: String, val note: String? = null)

/**
 * Navigation puts the route's arguments into SavedStateHandle;
 * toRoute() turns them back into a DetailRoute.
 */
class DetailViewModel(savedStateHandle: SavedStateHandle) : ViewModel() {
    private val route = savedStateHandle.toRoute<DetailRoute>()
    private val key = "${route.mediaType}-${route.id}"

    private val _state = MutableStateFlow<DetailUiState>(DetailUiState.Loading)
    val state: StateFlow<DetailUiState> = _state.asStateFlow()

    /** Season currently shown (TV only), or null before details load / for movies. */
    private val _selectedSeason = MutableStateFlow<Int?>(null)
    val selectedSeason: StateFlow<Int?> = _selectedSeason.asStateFlow()

    private val _episodes = MutableStateFlow<EpisodesUiState>(EpisodesUiState.Loading)
    val episodes: StateFlow<EpisodesUiState> = _episodes.asStateFlow()

    // Seasons already fetched, so switching back to one is instant (and saves API calls).
    private val seasonCache = mutableMapOf<Int, List<TmdbEpisode>>()
    private var seasonJob: Job? = null
    private var warmJob: Job? = null

    /** Where the viewer is in this title (a show: the episode watched last), or null. */
    val progress: StateFlow<WatchProgress?> = HubApp.library.progress
        .map { list -> list.firstOrNull { it.id == key } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        load()
    }

    /** Whether this title is on the watchlist. */
    val onWatchlist: StateFlow<Boolean> = HubApp.library.watchlist
        .map { list -> list.any { it.mediaType == route.mediaType && it.id == route.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun toggleWatchlist() {
        val detail = (state.value as? DetailUiState.Success)?.detail ?: return
        val add = !onWatchlist.value
        viewModelScope.launch { HubApp.library.setOnWatchlist(detail.toSaved(route.mediaType), add) }
    }

    /** "Start over" / removing it from Continue watching. */
    fun forgetProgress() {
        HubApp.appScope.launch { HubApp.library.removeProgress(key) }
    }

    /**
     * The Play button: resume where you stopped, the next episode after one you finished, or
     * the start (a show's first episode).
     */
    fun plan(detail: TmdbDetail, p: WatchProgress?): PlayPlan {
        if (route.mediaType != "tv") {
            val target = StreamTarget("movie", route.id)
            return if (p != null && p.isResumable) {
                PlayPlan(target, p.positionMs, "Resume", note = minutesLeft(p))
            } else {
                PlayPlan(target, 0, "Play")
            }
        }
        if (p?.season != null && p.episode != null && !p.isFinished) {
            val target = StreamTarget("tv", route.id, p.season, p.episode)
            val ep = "S${p.season} E${p.episode}"
            return when {
                p.isResumable -> PlayPlan(target, p.positionMs, "Resume $ep", note = minutesLeft(p))
                p.isUpNext -> PlayPlan(target, 0, "Play $ep", note = "Next episode")
                // Started but barely watched: that episode again from the start.
                else -> PlayPlan(target, 0, "Play $ep")
            }
        }
        val first = detail.defaultSeason() ?: 1
        return PlayPlan(StreamTarget("tv", route.id, first, 1), 0, "Play S$first E1")
    }

    private fun minutesLeft(p: WatchProgress): String? {
        if (p.durationMs <= 0) return null
        val min = ((p.durationMs - p.positionMs) / 60_000).coerceAtLeast(1)
        return if (min >= 60) "${min / 60} h ${min % 60} min left" else "$min min left"
    }

    /**
     * Starts finding the Play button's stream in the background a moment after the page opens,
     * so pressing Play usually starts the video at once. Cancelled if you leave the page.
     */
    fun warmUp(target: StreamTarget) {
        if (Streams.cached(target) != null) return
        warmJob?.cancel()
        warmJob = viewModelScope.launch {
            delay(700)
            runCatching { Streams.find(target) }
        }
    }

    /** Shows a season's episodes, fetching them the first time. */
    fun selectSeason(seasonNumber: Int) {
        if (_selectedSeason.value == seasonNumber && _episodes.value is EpisodesUiState.Loaded) return
        _selectedSeason.value = seasonNumber
        seasonCache[seasonNumber]?.let {
            _episodes.value = EpisodesUiState.Loaded(it)
            return
        }
        _episodes.value = EpisodesUiState.Loading
        seasonJob?.cancel() // Only the latest selection matters.
        seasonJob = viewModelScope.launch {
            _episodes.value = try {
                val episodes = TmdbClient.api.tvSeason(route.id, seasonNumber).episodes
                seasonCache[seasonNumber] = episodes
                EpisodesUiState.Loaded(episodes)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                EpisodesUiState.Error("${e::class.simpleName}: ${e.message}")
            }
        }
    }

    fun load() {
        _state.value = DetailUiState.Loading
        viewModelScope.launch {
            _state.value = try {
                val api = TmdbClient.api
                val isTv = route.mediaType == "tv"
                val loaded = if (isTv) api.tvDetail(route.id) else api.movieDetail(route.id)
                // Shows open on the season you're watching (else season 1).
                if (isTv) (progress.value?.season?.takeIf { s -> loaded.seasons.any { it.seasonNumber == s } } ?: loaded.defaultSeason())?.let { selectSeason(it) }
                DetailUiState.Success(loaded, route.mediaType)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                DetailUiState.Error("${e::class.simpleName}: ${e.message}")
            }
        }
    }
}

private fun TmdbDetail.toSaved(mediaType: String) =
    SavedTitle(mediaType, id, displayTitle, posterPath, System.currentTimeMillis())

/** Season 1 if it exists, else the first real season, else Specials (season 0). */
fun TmdbDetail.defaultSeason(): Int? {
    val numbers = seasons.map { it.seasonNumber }
    return when {
        1 in numbers -> 1
        else -> numbers.filter { it > 0 }.minOrNull() ?: numbers.firstOrNull()
    }
}
