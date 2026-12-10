package com.grant.freestreaminghub.ui.mylist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.grant.freestreaminghub.HubApp
import com.grant.freestreaminghub.data.TmdbImages
import com.grant.freestreaminghub.data.TmdbItem
import com.grant.freestreaminghub.ui.components.Dest
import com.grant.freestreaminghub.ui.components.PageStart
import com.grant.freestreaminghub.ui.components.PageTitle
import com.grant.freestreaminghub.ui.components.PosterCard
import com.grant.freestreaminghub.ui.components.RailPage
import com.grant.freestreaminghub.ui.components.RailWidth
import com.grant.freestreaminghub.ui.components.SectionTitle
import com.grant.freestreaminghub.ui.components.WideCard
import com.grant.freestreaminghub.ui.components.rememberFocus
import com.grant.freestreaminghub.ui.components.rememberFocusMemory
import com.grant.freestreaminghub.ui.home.TitleDetails
import com.grant.freestreaminghub.ui.home.savedTitle
import com.grant.freestreaminghub.ui.theme.Hub
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** One in-progress title: its card details and "S5 E1 · 23 min left". */
data class Watching(val item: TmdbItem, val line: String, val fraction: Float?)

data class MyListState(val loaded: Boolean = false, val watching: List<Watching> = emptyList(), val saved: List<TmdbItem> = emptyList())

class MyListViewModel : ViewModel() {
    val state: StateFlow<MyListState> = combine(HubApp.library.progress, HubApp.library.watchlist) { progress, list ->
        val open = progress.filter { it.isOpen }.mapNotNull { p -> p.savedTitle()?.let { it to p } }
        val items = TitleDetails.full(open.map { it.first })
        MyListState(
            loaded = true,
            watching = items.zip(open) { item, (_, p) -> Watching(item, p.leftLabel, p.fraction.takeIf { p.isResumable }) },
            saved = TitleDetails.full(list),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MyListState())
}

/** Everything that's yours: what you're watching (wide cards) and what you saved (posters). */
@Composable
fun MyListScreen(onItemClick: (TmdbItem) -> Unit, onNavigate: (Dest) -> Unit, vm: MyListViewModel = viewModel { MyListViewModel() }) {
    val s by vm.state.collectAsStateWithLifecycle()
    // The first card gets focus once the list has loaded (keyed, so it isn't picked from the empty
    // list shown while loading).
    val first = s.watching.firstOrNull()?.item?.let { "${it.mediaType}-${it.id}" }
        ?: s.saved.firstOrNull()?.let { "saved-${it.mediaType}-${it.id}" }
    val focusMemory = androidx.compose.runtime.key(s.loaded) { rememberFocusMemory(initialKey = first) }
    val edge = PageStart - RailWidth
    // Nothing to focus on an empty list: start on the rail instead.
    RailPage(Dest.MyList, onNavigate, focusRail = s.loaded && first == null) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(132.dp),
            contentPadding = PaddingValues(start = edge, end = 48.dp, top = 40.dp, bottom = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                PageTitle("My List", kicker = "Yours", modifier = Modifier.padding(bottom = 18.dp))
            }
            if (s.loaded && s.watching.isEmpty() && s.saved.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "Nothing here yet. Titles you start watching, and ones you add with \"+ My List\" on a title's page, show up here.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Hub.TextDim,
                        modifier = Modifier.width(620.dp),
                    )
                }
            }
            if (s.watching.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        SectionTitle("Continue watching")
                        LazyRow(contentPadding = PaddingValues(top = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            items(s.watching, key = { "${it.item.mediaType}-${it.item.id}" }) { w ->
                                WideCard(
                                    image = TmdbImages.backdropCard(w.item.backdropPath) ?: TmdbImages.poster(w.item.posterPath),
                                    title = w.item.displayTitle,
                                    subtitle = w.line,
                                    onClick = { onItemClick(w.item) },
                                    modifier = Modifier.rememberFocus("${w.item.mediaType}-${w.item.id}", focusMemory),
                                    width = 290.dp,
                                    progress = w.fraction,
                                )
                            }
                        }
                    }
                }
            }
            if (s.saved.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Spacer(Modifier.height(8.dp))
                        SectionTitle("Saved", subtitle = "${s.saved.size} title${if (s.saved.size == 1) "" else "s"}")
                        Spacer(Modifier.height(12.dp))
                    }
                }
                items(s.saved, key = { "saved-${it.mediaType}-${it.id}" }) { item ->
                    PosterCard(
                        item = item,
                        onClick = { onItemClick(item) },
                        modifier = Modifier.rememberFocus("saved-${item.mediaType}-${item.id}", focusMemory),
                        width = null,
                    )
                }
            }
        }
    }
}
