package com.grant.freestreaminghub.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grant.freestreaminghub.HubApp
import com.grant.freestreaminghub.data.TmdbClient
import com.grant.freestreaminghub.data.TopTen
import kotlinx.coroutines.launch
import com.grant.freestreaminghub.data.TmdbItem
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import com.grant.freestreaminghub.data.UsPopularity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed interface SearchUiState {
    /** Nothing typed yet. */
    data object Idle : SearchUiState
    data object Loading : SearchUiState
    data class Results(val query: String, val items: List<TmdbItem>) : SearchUiState
    data class Error(val message: String) : SearchUiState
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /**
     * A pipeline that reacts to typing:
     * trim -> wait for a 400 ms pause -> skip if unchanged -> search,
     * cancelling any older search that's still running (flatMapLatest).
     */
    val state: StateFlow<SearchUiState> = _query
        .map { it.trim() }
        .debounce(250)
        .distinctUntilChanged()
        .flatMapLatest { q -> if (q.isEmpty()) flow { emit(SearchUiState.Idle) } else search(q) }
        // Eagerly: keep results while this screen is in the back stack, so returning from a
        // detail page shows them instantly instead of searching again.
        .stateIn(viewModelScope, SharingStarted.Eagerly, SearchUiState.Idle)


    fun onQueryChange(newQuery: String) {
        _query.value = newQuery.take(60)
    }

    // The on-screen keyboard's keys.
    fun type(c: Char) = onQueryChange(_query.value + c)
    fun backspace() = onQueryChange(_query.value.dropLast(1))
    fun clear() = onQueryChange("")

    /** Searches that led to a title, newest first. */
    val recent: StateFlow<List<String>> = HubApp.settings.recentSearches.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Remembers the current search (called when one of its results is opened). */
    fun keepQuery() {
        val q = _query.value.trim()
        if (q.length >= 2) viewModelScope.launch { HubApp.settings.addRecentSearch(q) }
    }

    fun clearRecent() {
        viewModelScope.launch { HubApp.settings.clearRecentSearches() }
    }

    /** Before you type: today's US Top 10 shows and movies, alternating. */
    val popular: StateFlow<List<TmdbItem>> = flow {
        val (shows, movies) = coroutineScope {
            val a = async { runCatching { TopTen.load(TopTen.Kind.Shows) }.getOrDefault(emptyList()) }
            val b = async { runCatching { TopTen.load(TopTen.Kind.Movies) }.getOrDefault(emptyList()) }
            a.await() to b.await()
        }
        emit((0 until maxOf(shows.size, movies.size)).flatMap { listOfNotNull(shows.getOrNull(it), movies.getOrNull(it)) })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Results update on every keystroke (after a short pause). The previous results stay on
     * screen while the new ones load, so the grid doesn't flash "Searching…" each time.
     */
    private fun search(q: String) = flow {
        if (lastResults == null) emit(SearchUiState.Loading)
        emit(
            try {
                // Three pages (up to 60 titles) give the ranking a bigger pool to pick the popular ones from.
                val found = coroutineScope {
                    (1..3).map { page -> async { runCatching { TmdbClient.api.searchMulti(q, page = page).results }.getOrDefault(emptyList()) } }
                        .awaitAll().flatten()
                }
                // TMDB matches whole words, so "fro" finds nothing for Frozen. Popular titles whose
                // names start with what you typed fill that gap.
                val prefix = popularPool().filter { it.displayTitle.lowercase().startsWith(q.lowercase()) }
                val pool = (prefix + found).filter { it.mediaType == "movie" || it.mediaType == "tv" }
                    .distinctBy { "${it.mediaType}-${it.id}" }
                SearchUiState.Results(q, rankSearch(q, pool)).also { lastResults = it }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                SearchUiState.Error("${e::class.simpleName}: ${e.message}")
            },
        )
    }

    private var lastResults: SearchUiState.Results? = null

    /** ~300 currently popular movies and shows, fetched once per session for prefix matching. */
    private var pool: List<TmdbItem>? = null

    private suspend fun popularPool(): List<TmdbItem> = pool ?: coroutineScope {
        val api = TmdbClient.api
        val movies = (1..5).map { p -> async { runCatching { api.popularMovies(p).results.map { it.copy(mediaType = "movie") } }.getOrDefault(emptyList()) } }
        val tv = (1..5).map { p -> async { runCatching { api.popularTv(p).results.map { it.copy(mediaType = "tv") } }.getOrDefault(emptyList()) } }
        val trending = async { runCatching { api.trending().results }.getOrDefault(emptyList()) }
        (movies.awaitAll().flatten() + tv.awaitAll().flatten() + trending.await()).also { if (it.isNotEmpty()) pool = it }
    }
}

/**
 * Popular-in-the-US titles first, at every keystroke (UsPopularity), plus how well the name
 * matches what you typed:
 *   + the title (a leading "The" ignored) starts with it
 *   + or every word you typed starts a word in the title ("secret lives" → "The Secret Lives of …")
 *   + a little for an exact title, once you've typed 3+ characters
 * Titles that match none of the words you typed are dropped once you've typed a whole word.
 */
internal fun rankSearch(q: String, items: List<TmdbItem>): List<TmdbItem> {
    val query = q.lowercase().trim()
    val split = Regex("[^\\p{L}\\p{N}]+")
    val typed = query.split(split).filter { it.isNotEmpty() }
    fun words(t: TmdbItem) = t.displayTitle.lowercase().split(split).filter { it.isNotEmpty() }
    fun bare(t: TmdbItem) = words(t).dropWhile { it == "the" || it == "a" || it == "an" }.joinToString(" ")
    fun match(t: TmdbItem): Double {
        val w = words(t)
        val joined = typed.joinToString(" ")
        return when {
            bare(t).startsWith(joined) || w.joinToString(" ").startsWith(joined) -> 1.2 + if (query.length >= 3 && bare(t) == joined) 0.5 else 0.0
            typed.all { p -> w.any { it.startsWith(p) } } -> 0.8
            else -> 0.0
        }
    }
    fun score(t: TmdbItem): Double {
        var s = UsPopularity.score(t) + match(t)
        if (t.posterPath == null) s -= 2.0
        return s
    }
    val pool = if (query.length <= 2) items.filter { t -> words(t).any { it.startsWith(query) } } else items
    return pool.sortedByDescending(::score).take(40)
}
