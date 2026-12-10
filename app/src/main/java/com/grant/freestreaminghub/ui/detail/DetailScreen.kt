package com.grant.freestreaminghub.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.drawWithContent
import com.grant.freestreaminghub.ui.components.HubIcon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.grant.freestreaminghub.ui.PlayerRoute
import com.grant.freestreaminghub.data.TmdbDetail
import com.grant.freestreaminghub.data.StreamTarget
import com.grant.freestreaminghub.data.TmdbImages
import com.grant.freestreaminghub.ui.components.ErrorMessage
import com.grant.freestreaminghub.ui.components.ScrollOnlyWhenNeeded
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.grant.freestreaminghub.ui.components.PrimaryButton
import com.grant.freestreaminghub.ui.components.SecondaryButton
import com.grant.freestreaminghub.data.MatchScores
import androidx.tv.material3.MaterialTheme
import java.util.Locale
import com.grant.freestreaminghub.ui.theme.Hub
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.width
import com.grant.freestreaminghub.data.TmdbCast
import com.grant.freestreaminghub.data.TmdbItem
import com.grant.freestreaminghub.ui.components.PosterCard
import com.grant.freestreaminghub.ui.components.SectionTitle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween

@Composable
fun DetailScreen(onItemClick: (TmdbItem) -> Unit = {}, onPlay: (PlayerRoute) -> Unit = {}, viewModel: DetailViewModel = viewModel { DetailViewModel(createSavedStateHandle()) }) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    com.grant.freestreaminghub.ui.components.HubBackground {
        when (val s = state) {
            DetailUiState.Loading -> Message("Loading…")
            is DetailUiState.Error -> ErrorMessage(
                message = "Couldn't load this title. Check the TV's internet connection.",
                details = s.message,
                onRetry = viewModel::load,
            )
            is DetailUiState.Success -> DetailContent(s, viewModel, onItemClick, onPlay)
        }
    }
}

@Composable
private fun DetailContent(
    state: DetailUiState.Success,
    viewModel: DetailViewModel,
    onItemClick: (TmdbItem) -> Unit,
    onPlay: (PlayerRoute) -> Unit,
) {
    val detail = state.detail
    val selectedSeason by viewModel.selectedSeason.collectAsStateWithLifecycle()
    val episodes by viewModel.episodes.collectAsStateWithLifecycle()
    val onWatchlist by viewModel.onWatchlist.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    val plan = remember(detail, progress) { viewModel.plan(detail, progress) }
    // Find the Play button's video in the background, so Play starts right away.
    LaunchedEffect(plan.target) { viewModel.warmUp(plan.target) }
    fun play(target: StreamTarget, startMs: Long) = onPlay(PlayerRoute(target.mediaType, target.tmdbId, target.season ?: 0, target.episode ?: 0, startMs))

    // Focus goes to Play once, when the page opens.
    val playFocus = remember { FocusRequester() }
    var didFocusPlay by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // The backdrop fades back once you scroll past the top, so lower sections read cleanly.
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 120 } }
    val backdropAlpha by animateFloatAsState(if (scrolled) 0.4f else 1f, tween(450), label = "backdrop")
    Box(modifier = Modifier.fillMaxSize()) {
        // The art fills the top right and melts into the page (as on Home); it stays put while
        // the page scrolls over it.
        AsyncImage(
            model = TmdbImages.backdrop(detail.backdropPath),
            contentDescription = null, // Decorative; the title is read out below.
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxWidth(0.78f)
                .fillMaxHeight(0.92f)
                .graphicsLayer {
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    alpha = backdropAlpha
                }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.55f to Color.Black), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                    drawRect(Brush.verticalGradient(0.4f to Color.Black, 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                },
        )
        ScrollOnlyWhenNeeded {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 44.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(30.dp),
            ) {
                item(key = "hero") {
                    LaunchedEffect(Unit) {
                        if (!didFocusPlay) {
                            runCatching { playFocus.requestFocus() }
                            didFocusPlay = true
                        }
                    }
                    Hero(
                        detail,
                        state.mediaType,
                        below = {
                            plan.note?.let { Text(it, color = Hub.TextDim, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp)) }
                            if (progress != null) {
                                SecondaryButton("Remove from Continue watching", icon = HubIcon.Close, onClick = {
                                    viewModel.forgetProgress()
                                    scope.launch {
                                        kotlinx.coroutines.delay(150)
                                        runCatching { playFocus.requestFocus() }
                                    }
                                })
                            }
                        },
                    ) {
                        PrimaryButton(plan.label, { play(plan.target, plan.startMs) }, Modifier.focusRequester(playFocus), icon = HubIcon.Play)
                        if (plan.startMs > 0) {
                            SecondaryButton("Start over", { play(plan.target, 0) }, icon = HubIcon.Restart)
                        }
                        WatchlistButton(onWatchlist, onClick = viewModel::toggleWatchlist)
                        detail.trailerKey?.let { key -> SecondaryButton("Trailer", { AppLauncher.openTrailer(key) }, icon = HubIcon.Trailer) }
                    }
                }
                if (state.mediaType == "tv" && detail.seasons.isNotEmpty()) {
                    item(key = "episodes") {
                        val p = progress
                        Episodes(
                            seasons = detail.seasons,
                            selectedSeason = selectedSeason,
                            episodes = episodes,
                            playHint = "OK plays the episode",
                            onSeasonClick = viewModel::selectSeason,
                            onEpisodeClick = { ep ->
                                val resume = p?.takeIf { it.season == ep.seasonNumber && it.episode == ep.episodeNumber && it.isResumable }?.positionMs ?: 0
                                play(StreamTarget("tv", detail.id, ep.seasonNumber, ep.episodeNumber), resume)
                            },
                            progressOf = { ep -> p?.takeIf { it.season == ep.seasonNumber && it.episode == ep.episodeNumber && it.isResumable }?.fraction },
                            focusEpisode = p?.takeIf { it.season == selectedSeason }?.episode,
                        )
                    }
                }
                if (detail.cast.isNotEmpty()) {
                    item(key = "cast") { CastRow(detail.cast) }
                }
                val more = detail.recommendations.results.filter { it.posterPath != null }.map { it.copy(mediaType = it.mediaType ?: state.mediaType) }
                if (more.isNotEmpty()) {
                    item(key = "more") { MoreLikeThis(more, onItemClick) }
                }
            }
        }
    }
}

/** Round headshots with name and role. Not clickable (yet), so it's read-only. */
@Composable
private fun CastRow(cast: List<TmdbCast>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Cast", Modifier.padding(start = 56.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 56.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            items(cast, key = { it.id }) { p ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(112.dp)) {
                    Box(Modifier.size(96.dp).clip(CircleShape).background(Hub.SurfaceHigh), contentAlignment = Alignment.Center) {
                        Text(p.name.split(" ").mapNotNull { it.firstOrNull()?.toString() }.take(2).joinToString(""), style = MaterialTheme.typography.titleLarge, color = Hub.TextFaint)
                        AsyncImage(model = TmdbImages.profile(p.profilePath), contentDescription = p.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                    p.role?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Hub.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) }
                }
            }
        }
    }
}

@Composable
private fun MoreLikeThis(items: List<TmdbItem>, onItemClick: (TmdbItem) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 24.dp)) {
        SectionTitle("More like this", Modifier.padding(start = 56.dp))
        LazyRow(modifier = Modifier.focusRestorer(), contentPadding = PaddingValues(horizontal = 56.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            items(items, key = { "${it.mediaType}-${it.id}" }) { item -> PosterCard(item = item, onClick = { onItemClick(item) }, width = 124.dp) }
        }
    }
}

@Composable
private fun Hero(detail: TmdbDetail, mediaType: String, below: @Composable () -> Unit = {}, actions: @Composable () -> Unit) {
    Column(
        modifier = Modifier.padding(start = 56.dp, end = 56.dp).widthIn(max = 640.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // The title in its own logo lettering (or the display face), then the facts in amber.
        com.grant.freestreaminghub.ui.home.TitleArt(
            mediaType, detail.id, detail.displayTitle,
            Modifier.height(124.dp).widthIn(max = 480.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(infoLine(detail, mediaType), style = MaterialTheme.typography.titleSmall, color = Hub.Violet)
        MatchScores.byKey["$mediaType-${detail.id}"]?.let { match ->
            Text("$match% match for you", style = MaterialTheme.typography.titleSmall, color = Hub.Text)
        }
        detail.tagline?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = com.grant.freestreaminghub.ui.theme.Display.accent, color = Hub.TextDim)
        }
        Text(
            text = detail.overview.ifBlank { "No description available." },
            style = MaterialTheme.typography.bodyLarge,
            color = Hub.Text.copy(alpha = 0.88f),
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { actions() }
        below()
    }
}

/** "+ My List" / "✓ In My List". Saved titles show on the My List page (and a row on Home). */
@Composable
private fun WatchlistButton(on: Boolean, onClick: () -> Unit) {
    SecondaryButton(if (on) "In My List" else "My List", onClick, icon = if (on) HubIcon.Check else HubIcon.Plus)
}

/** e.g. "2025  ·  ★ 7.8  ·  2h 5m  ·  Action, Comedy". Missing parts are skipped. */
private fun infoLine(detail: TmdbDetail, mediaType: String): String {
    val parts = mutableListOf<String>()
    detail.year?.let { parts += it }
    if (detail.voteAverage > 0) parts += "★ " + String.format(Locale.US, "%.1f", detail.voteAverage)
    if (mediaType == "tv") {
        detail.numberOfSeasons?.let { parts += if (it == 1) "1 season" else "$it seasons" }
    } else {
        detail.runtime?.takeIf { it > 0 }?.let { parts += formatRuntime(it) }
    }
    if (detail.genres.isNotEmpty()) parts += detail.genres.take(3).joinToString(", ") { it.name }
    return parts.joinToString("   ·   ")
}

/** 125 -> "2h 5m", 45 -> "45m". */
private fun formatRuntime(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

@Composable
private fun Message(text: String) {
    Text(text, color = Hub.TextDim, fontSize = 22.sp, modifier = Modifier.padding(48.dp))
}
