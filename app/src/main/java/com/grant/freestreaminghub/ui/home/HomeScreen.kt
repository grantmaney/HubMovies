package com.grant.freestreaminghub.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grant.freestreaminghub.HubApp
import com.grant.freestreaminghub.data.TmdbItem
import com.grant.freestreaminghub.ui.components.Dest
import com.grant.freestreaminghub.ui.components.ErrorMessage
import com.grant.freestreaminghub.ui.components.PageStart
import com.grant.freestreaminghub.ui.components.RailPage
import com.grant.freestreaminghub.ui.components.RailWidth
import com.grant.freestreaminghub.ui.components.Shimmer
import com.grant.freestreaminghub.ui.components.rememberFocusMemory
import com.grant.freestreaminghub.ui.detail.GetAppDialog
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    onItemClick: (TmdbItem) -> Unit,
    onNavigate: (Dest) -> Unit,
    viewModel: HomeViewModel = viewModel { HomeViewModel() },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Set by a long-press on a Continue watching card: (title, "movie-1234").
    var removing by remember { mutableStateOf<Pair<String, String>?>(null) }
    RailPage(Dest.Home, onNavigate) {
        when (val s = state) {
            HomeUiState.Loading -> ShelvesLoading()
            is HomeUiState.Error -> ErrorMessage(
                message = "Couldn't load the catalog. Check the TV's internet connection.",
                details = s.message,
                onRetry = viewModel::load,
            )
            is HomeUiState.Success -> {
                val first = s.rows.firstOrNull()?.let { r -> r.items.firstOrNull()?.let { "${r.title}/${it.mediaType}-${it.id}" } }
                val focusMemory = rememberFocusMemory(initialKey = first)
                ShelfPage(s.rows, focusMemory, onItemClick, onLongPress = { removing = it }, longPressRow = "Continue watching")
            }
        }
    }
    // First start: the tour, over a loaded Home (starts as "seen" so it never flashes up).
    val tourSeen by HubApp.settings.tourSeen.collectAsStateWithLifecycle(initialValue = true)
    var tourStep by rememberSaveable { mutableIntStateOf(0) }
    if (!tourSeen && state is HomeUiState.Success) {
        val finish = { HubApp.appScope.launch { HubApp.settings.setTourSeen(true) }; tourStep = 0 }
        TourCard(
            index = tourStep.coerceIn(0, TourSteps.lastIndex),
            onStep = { tourStep = it },
            onSkip = { finish() },
        )
    }
    removing?.let { (title, key) ->
        GetAppDialog(
            title = "Remove from Continue watching?",
            message = "\"$title\" will be taken off your Continue watching row. You can still find it with Search.",
            confirmLabel = "Remove",
            onConfirm = {
                viewModel.removeFromContinue(key)
                removing = null
            },
            onDismiss = { removing = null },
        )
    }
}

/** Placeholder shelves while a shelf page loads. */
@Composable
internal fun ShelvesLoading() {
    Column(Modifier.fillMaxSize().padding(start = PageStart - RailWidth, top = 60.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) {
        Shimmer(Modifier.width(380.dp).height(80.dp), RoundedCornerShape(10.dp))
        Shimmer(Modifier.width(520.dp).height(40.dp), RoundedCornerShape(8.dp))
        Spacer(Modifier.height(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Shimmer(Modifier.width(240.dp).height(28.dp), RoundedCornerShape(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                repeat(7) { Shimmer(Modifier.size(width = 130.dp, height = 195.dp), RoundedCornerShape(10.dp)) }
            }
        }
    }
}
