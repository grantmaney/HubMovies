package com.grant.freestreaminghub.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.grant.freestreaminghub.data.Logos
import com.grant.freestreaminghub.data.TmdbImages
import com.grant.freestreaminghub.data.TmdbItem
import com.grant.freestreaminghub.ui.components.CaptionSpaceShort
import com.grant.freestreaminghub.ui.components.CardShape
import com.grant.freestreaminghub.ui.components.FocusMemory
import com.grant.freestreaminghub.ui.components.MarqueeBar
import com.grant.freestreaminghub.ui.components.PageStart
import com.grant.freestreaminghub.ui.components.PositionFocusedItem
import com.grant.freestreaminghub.ui.components.PosterCard
import com.grant.freestreaminghub.ui.components.RailWidth
import com.grant.freestreaminghub.ui.components.SectionTitle
import com.grant.freestreaminghub.ui.components.SoundFx
import com.grant.freestreaminghub.ui.components.WideCard
import com.grant.freestreaminghub.ui.components.hubCardBorder
import com.grant.freestreaminghub.ui.components.hubCardGlow
import com.grant.freestreaminghub.ui.components.rememberFocus
import com.grant.freestreaminghub.ui.theme.Display
import com.grant.freestreaminghub.ui.theme.Hub
import com.grant.freestreaminghub.ui.theme.Serif
import java.util.Locale
import kotlinx.coroutines.delay

/** What the hero shows: the focused title's art and text. */
internal data class Featured(
    val mediaType: String,
    val id: Int,
    val title: String,
    val meta: String,
    val overview: String,
    val imageUrl: String?,
)

internal fun TmdbItem.toFeatured() = Featured(
    mediaType = mediaType ?: "movie",
    id = id,
    title = displayTitle,
    meta = listOfNotNull(
        (releaseDate ?: firstAirDate)?.take(4)?.takeIf { it.isNotBlank() },
        if (mediaType == "tv") "Series" else "Movie",
        voteAverage.takeIf { it > 0 }?.let { "★ " + String.format(Locale.US, "%.1f", it) },
    ).joinToString("   ·   "),
    overview = overview,
    imageUrl = TmdbImages.backdrop(backdropPath) ?: TmdbImages.poster(posterPath),
)

/** Poster size in shelves. */
private val ShelfPoster = 120.dp

/**
 * A page of shelves under a hero (Home, Movies, Shows). The hero follows the focused card: its
 * art fills the top right and fades into the page, and its title is set in the film's own logo
 * when it has one. Rows you're not in dim, so the one you're in stands out.
 */
@Composable
internal fun ShelfPage(
    rows: List<HomeRow>,
    focusMemory: FocusMemory,
    onItemClick: (TmdbItem) -> Unit,
    onLongPress: (Pair<String, String>) -> Unit = {},
    longPressRow: String? = null,
) {
    val initial = rows.firstOrNull()?.items?.firstOrNull()?.toFeatured()
    var focused by remember { mutableStateOf(initial) }
    var featured by remember { mutableStateOf(initial) }
    // Waits a moment so fast scrolling doesn't flicker images.
    LaunchedEffect(focused) {
        delay(220)
        featured = focused
    }
    Box(Modifier.fillMaxSize()) {
        HeroArt(featured?.imageUrl)
        Column(Modifier.fillMaxSize()) {
            HeroText(featured)
            // The focused row glides to the top of the lower part of the screen.
            // (Offset: the row's heading stays in view above the focused card.)
            PositionFocusedItem(parentFraction = 0f, offset = 50.dp) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 60.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(rows, key = { it.title }) { row ->
                        Shelf(row, onItemClick, if (row.title == longPressRow) onLongPress else null, onFocused = { focused = it }, focusMemory = focusMemory)
                    }
                    item(key = "attribution") {
                        Text(
                            "Movie and TV data from TMDB. This product uses the TMDB API but is not endorsed or " +
                                "certified by TMDB. Top 10 charts from JustWatch.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Hub.TextFaint,
                            modifier = Modifier.padding(start = PageStart - RailWidth, end = 48.dp, top = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * The hero's art: fills the top right and melts into the page (it fades out to the left and
 * bottom, a "mask"). Cross-fades when the focused title changes.
 */
@Composable
private fun HeroArt(url: String?) {
    Box(Modifier.fillMaxWidth().fillMaxHeight(0.7f)) {
        AnimatedContent(
            targetState = url,
            transitionSpec = { fadeIn(tween(500)) togetherWith fadeOut(tween(500)) },
            label = "hero",
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxWidth(0.74f)
                .fillMaxHeight()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.5f to Color.Black), blendMode = BlendMode.DstIn)
                    drawRect(Brush.verticalGradient(0.45f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
        ) { u ->
            AsyncImage(model = u, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun HeroText(featured: Featured?) {
    Column(
        modifier = Modifier.padding(start = PageStart - RailWidth, top = 22.dp).width(560.dp).height(206.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        if (featured == null) return@Column
        TitleArt(featured.mediaType, featured.id, featured.title, Modifier.height(92.dp).widthIn(max = 400.dp))
        Spacer(Modifier.height(12.dp))
        Text(featured.meta, style = MaterialTheme.typography.titleSmall, color = Hub.Violet)
        Spacer(Modifier.height(8.dp))
        Text(
            featured.overview,
            style = MaterialTheme.typography.bodyMedium,
            color = Hub.TextDim,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
    }
}

/**
 * A title in its own logo lettering (bottom-left aligned in the box), or in the display face
 * when there's no logo. Used by heroes and title pages.
 */
@Composable
internal fun TitleArt(mediaType: String, id: Int, title: String, modifier: Modifier, style: TextStyle = Display.hero) {
    var logo by remember(mediaType, id) { mutableStateOf<String?>(null) }
    var looked by remember(mediaType, id) { mutableStateOf(false) }
    LaunchedEffect(mediaType, id) {
        logo = Logos.get(mediaType, id)
        looked = true
    }
    Box(modifier, contentAlignment = Alignment.BottomStart) {
        val url = logo
        when {
            url != null -> AsyncImage(
                model = url,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomStart,
                modifier = Modifier.fillMaxSize(),
            )
            looked -> Text(title, style = style, color = Hub.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** One shelf: a serif heading and a row of cards. */
@Composable
private fun Shelf(
    row: HomeRow,
    onItemClick: (TmdbItem) -> Unit,
    onLongPress: ((Pair<String, String>) -> Unit)?,
    onFocused: (Featured) -> Unit,
    focusMemory: FocusMemory,
) {
    var inRow by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (inRow) 1f else 0.55f, tween(220), label = "row")
    Column(
        Modifier.graphicsLayer { this.alpha = alpha }.onFocusChanged { inRow = it.hasFocus },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        SectionTitle(row.title, Modifier.padding(start = PageStart - RailWidth))
        // Pin the focused card at the left margin; pressing Right slides the row under it.
        PositionFocusedItem(parentFraction = 0f, offset = PageStart - RailWidth) {
            LazyRow(
                // Right stops at the row's end; Left from the first card goes to the side rail.
                modifier = Modifier.focusProperties {
                    onExit = { if (requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
                },
                contentPadding = PaddingValues(start = PageStart - RailWidth, end = 48.dp, top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(if (row.ranked) 34.dp else 18.dp),
            ) {
                itemsIndexed(row.items, key = { _, it -> "${it.mediaType}-${it.id}" }) { index, item ->
                    val key = "${item.mediaType}-${item.id}"
                    val cardModifier = Modifier
                        .rememberFocus("${row.title}/$key", focusMemory)
                        .onFocusChanged { if (it.isFocused) onFocused(item.toFeatured()) }
                    val longPress = onLongPress?.let { { it(item.displayTitle to key) } }
                    when {
                        row.wide -> WideCard(
                            image = TmdbImages.backdropCard(item.backdropPath) ?: TmdbImages.poster(item.posterPath),
                            title = item.displayTitle,
                            subtitle = row.subtitles[key],
                            onClick = { onItemClick(item) },
                            modifier = cardModifier,
                            width = 290.dp,
                            progress = row.progress[key],
                            onLongClick = longPress,
                        )
                        row.ranked -> Ranked(index + 1) {
                            PosterCard(item, { onItemClick(item) }, cardModifier, width = ShelfPoster, meta = false)
                        }
                        else -> PosterCard(
                            item, { onItemClick(item) }, cardModifier,
                            width = ShelfPoster,
                            badge = row.badges[key] ?: row.badge,
                            progress = row.progress[key],
                            onLongClick = longPress,
                            meta = false,
                        )
                    }
                }
                row.seeAll?.let { open -> item(key = "see-all") { SeeAllCard(open) } }
            }
        }
    }
}

/** A Top 10 entry: a tall serif numeral behind the poster's left edge, like a cinema marquee. */
@Composable
private fun Ranked(rank: Int, poster: @Composable () -> Unit) {
    Box {
        val numeral = TextStyle(fontFamily = Serif, fontSize = 118.sp, lineHeight = 118.sp, letterSpacing = (-4).sp)
        val place = Modifier.align(Alignment.BottomStart).offset(x = (-30).dp, y = (-CaptionSpaceShort + 26.dp)).zIndex(2f)
        Text("$rank", style = numeral.copy(drawStyle = Stroke(width = 9f), color = Hub.Ink), modifier = place)
        Text("$rank", style = numeral.copy(color = Hub.Text), modifier = place)
        Box(Modifier.zIndex(1f)) { poster() }
    }
}

/** The last card of a shelf: opens the whole list. */
@Composable
private fun SeeAllCard(onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.width(ShelfPoster)) {
        Card(
            onClick = { SoundFx.select(); onClick() },
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) SoundFx.move()
            },
            shape = CardDefaults.shape(CardShape),
            colors = CardDefaults.colors(containerColor = Hub.Surface, focusedContainerColor = Hub.SurfaceHigh),
            scale = CardDefaults.scale(focusedScale = 1.07f),
            border = hubCardBorder(),
            glow = hubCardGlow(),
        ) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Hub.SurfaceHigh, Hub.Surface))), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("See all", style = Display.section, color = if (focused) Hub.Violet else Hub.Text)
                    Text("→", style = MaterialTheme.typography.headlineSmall, color = Hub.TextDim)
                }
            }
        }
        Column(Modifier.fillMaxWidth().heightIn(min = CaptionSpaceShort).padding(top = 10.dp)) { MarqueeBar(focused) }
    }
}
