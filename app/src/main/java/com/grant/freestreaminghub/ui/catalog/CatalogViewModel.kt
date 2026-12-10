package com.grant.freestreaminghub.ui.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grant.freestreaminghub.data.Discover
import com.grant.freestreaminghub.data.DiscoverFilters
import com.grant.freestreaminghub.data.Genre
import com.grant.freestreaminghub.data.MediaFilter
import com.grant.freestreaminghub.data.SortOption
import com.grant.freestreaminghub.data.TopTen
import com.grant.freestreaminghub.ui.home.HomeRow
import com.grant.freestreaminghub.ui.home.HomeUiState
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Which catalog page: Movies or Shows. */
enum class Kind(val media: MediaFilter, val noun: String, val genres: List<Genre>) {
    Movies(
        MediaFilter.Movies, "movies",
        listOf(Genre.Action, Genre.Comedy, Genre.Drama, Genre.Thriller, Genre.Horror, Genre.SciFi, Genre.Animation,
            Genre.Family, Genre.Romance, Genre.Crime, Genre.Mystery, Genre.Fantasy, Genre.Documentary, Genre.War),
    ),
    Shows(
        MediaFilter.Tv, "shows",
        listOf(Genre.Drama, Genre.Comedy, Genre.Crime, Genre.Reality, Genre.SciFi, Genre.Action, Genre.Animation,
            Genre.Mystery, Genre.Kids, Genre.Family, Genre.Documentary, Genre.War),
    ),
}

/** Where a "See all" card leads: the full grid for these filters. */
data class SeeAll(val kind: Kind, val genre: Genre?, val sort: SortOption)

/**
 * The Movies or Shows page: today's US Top 10, then popular / new / top rated, then one shelf
 * per genre. Every shelf except the Top 10 ends in "See all".
 */
class CatalogViewModel(private val kind: Kind, private val onSeeAll: (SeeAll) -> Unit) : ViewModel() {
    private val _state = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.value = runCatching { HomeUiState.Success(fetch()) }.getOrElse { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                HomeUiState.Error("${e::class.simpleName}: ${e.message}")
            }
        }
    }

    private suspend fun fetch(): List<HomeRow> = coroutineScope {
        fun shelf(title: String, genre: Genre?, sort: SortOption) = async {
            runCatching { Discover.page(DiscoverFilters(media = kind.media, genre = genre, sort = sort)).items }.getOrNull()
                ?.takeIf { it.size >= 4 }
                ?.let { HomeRow(title, it.take(20), seeAll = { onSeeAll(SeeAll(kind, genre, sort)) }) }
        }
        val top = async {
            runCatching { TopTen.load(if (kind == Kind.Shows) TopTen.Kind.Shows else TopTen.Kind.Movies) }.getOrNull()
                ?.let { HomeRow("Top 10 ${kind.noun} in the U.S. today", it, ranked = true) }
        }
        val fixed = listOf(
            shelf("Popular ${kind.noun}", null, SortOption.Popular),
            shelf("New ${kind.noun}", null, SortOption.Newest),
            shelf("Top rated", null, SortOption.TopRated),
        )
        val genres = kind.genres.map { g -> shelf(g.label, g, SortOption.Popular) }
        val rows = listOfNotNull(top.await()) + (fixed + genres).awaitAll().filterNotNull()
        if (rows.isEmpty()) error("nothing loaded")
        rows
    }
}
