package com.grant.freestreaminghub.ui.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.grant.freestreaminghub.data.Decade
import com.grant.freestreaminghub.data.DiscoverFilters
import com.grant.freestreaminghub.data.SortOption
import com.grant.freestreaminghub.data.TmdbItem
import com.grant.freestreaminghub.ui.catalog.Kind
import com.grant.freestreaminghub.ui.catalog.SeeAll
import com.grant.freestreaminghub.ui.components.Dest
import com.grant.freestreaminghub.ui.components.FocusMemory
import com.grant.freestreaminghub.ui.components.PageStart
import com.grant.freestreaminghub.ui.components.PageTitle
import com.grant.freestreaminghub.ui.components.PosterCard
import com.grant.freestreaminghub.ui.components.RailPage
import com.grant.freestreaminghub.ui.components.RailWidth
import com.grant.freestreaminghub.ui.components.TextTab
import com.grant.freestreaminghub.ui.components.rememberFocus
import com.grant.freestreaminghub.ui.components.rememberFocusMemory
import com.grant.freestreaminghub.ui.theme.Hub

/**
 * "See all": every movie or show for a genre (or a whole list), as a grid. Sort and decade are
 * tabs at the top (no pop-up dialogs): Up from the grid reaches them, Left/Right switches.
 */
@Composable
fun BrowseScreen(start: SeeAll, onItemClick: (TmdbItem) -> Unit, onNavigate: (Dest) -> Unit) {
    val vm: BrowseViewModel = viewModel {
        BrowseViewModel(DiscoverFilters(media = start.kind.media, genre = start.genre, sort = start.sort))
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val f = state.filters
    val focusMemory = rememberFocusMemory(initialKey = "sort-${f.sort.name}")
    val noun = if (start.kind == Kind.Movies) "Movies" else "Shows"
    RailPage(if (start.kind == Kind.Movies) Dest.Movies else Dest.Shows, onNavigate, backToRail = false) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(132.dp),
            contentPadding = PaddingValues(start = PageStart - RailWidth, end = 48.dp, top = 40.dp, bottom = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(bottom = 14.dp)) {
                    PageTitle(start.genre?.label ?: "All ${noun.lowercase()}", kicker = noun)
                    Spacer(Modifier.height(18.dp))
                    Tabs(
                        SortOption.entries, f.sort, { it.label }, "sort", focusMemory,
                        onPick = { vm.setFilters(f.copy(sort = it)) },
                    )
                    Tabs(
                        listOf<Decade?>(null) + Decade.entries, f.decade, { it?.label ?: "Any year" }, "decade", focusMemory,
                        onPick = { vm.setFilters(f.copy(decade = it)) },
                    )
                    Spacer(Modifier.height(4.dp))
                    val status = when {
                        state.error != null -> "Couldn't load: ${state.error}"
                        state.loading && state.items.isEmpty() -> "Loading…"
                        state.items.isEmpty() -> "Nothing here. Try another year."
                        else -> null
                    }
                    status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Hub.TextDim, modifier = Modifier.padding(top = 10.dp)) }
                }
            }
            itemsIndexed(state.items, key = { _, it -> "${it.mediaType}-${it.id}" }) { index, item ->
                // Ask for the next page when the viewer gets within ~2 rows of the end.
                if (index >= state.items.size - 14) LaunchedEffect(state.items.size) { vm.loadMore() }
                PosterCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    modifier = Modifier.rememberFocus("${item.mediaType}-${item.id}", focusMemory),
                    width = null,
                )
            }
        }
    }
}

/** A line of text tabs; the chosen one is underlined in amber. */
@Composable
private fun <T> Tabs(options: List<T>, selected: T, label: (T) -> String, keyPrefix: String, focusMemory: FocusMemory, onPick: (T) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
        items(options, key = { "$keyPrefix-${label(it)}" }) { o ->
            TextTab(
                label(o),
                selected = o == selected,
                onClick = { onPick(o) },
                modifier = Modifier.rememberFocus("$keyPrefix-${(o as? Enum<*>)?.name ?: label(o)}", focusMemory),
            )
        }
    }
}
