package com.grant.freestreaminghub.ui.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grant.freestreaminghub.data.TmdbItem
import com.grant.freestreaminghub.ui.components.Dest
import com.grant.freestreaminghub.ui.components.ErrorMessage
import com.grant.freestreaminghub.ui.components.RailPage
import com.grant.freestreaminghub.ui.components.rememberFocusMemory
import com.grant.freestreaminghub.ui.home.HomeUiState
import com.grant.freestreaminghub.ui.home.ShelfPage
import com.grant.freestreaminghub.ui.home.ShelvesLoading

/** The Movies or Shows page (side rail), shelves under a hero like Home. */
@Composable
fun CatalogScreen(
    kind: Kind,
    onItemClick: (TmdbItem) -> Unit,
    onSeeAll: (SeeAll) -> Unit,
    onNavigate: (Dest) -> Unit,
) {
    val vm: CatalogViewModel = viewModel(key = kind.name) { CatalogViewModel(kind, onSeeAll) }
    val state by vm.state.collectAsStateWithLifecycle()
    RailPage(if (kind == Kind.Movies) Dest.Movies else Dest.Shows, onNavigate) {
        when (val s = state) {
            HomeUiState.Loading -> ShelvesLoading()
            is HomeUiState.Error -> ErrorMessage(
                message = "Couldn't load ${kind.noun}. Check the TV's internet connection.",
                details = s.message,
                onRetry = vm::load,
            )
            is HomeUiState.Success -> {
                val first = s.rows.firstOrNull()?.let { r -> r.items.firstOrNull()?.let { "${r.title}/${it.mediaType}-${it.id}" } }
                ShelfPage(s.rows, rememberFocusMemory(initialKey = first), onItemClick)
            }
        }
    }
}
