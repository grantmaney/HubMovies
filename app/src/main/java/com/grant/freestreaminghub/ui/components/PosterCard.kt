package com.grant.freestreaminghub.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.grant.freestreaminghub.data.TmdbImages
import com.grant.freestreaminghub.data.TmdbItem
import com.grant.freestreaminghub.ui.theme.Hub
import com.grant.freestreaminghub.ui.theme.litEdge

val CardShape = RoundedCornerShape(10.dp)

/** Cards have no ring: focus is the lift, full brightness and the amber bar under the card. */
@Composable
fun hubCardBorder() = CardDefaults.border(focusedBorder = Border.None)

@Composable
fun hubCardGlow() = CardDefaults.glow(focusedGlow = Glow.None)

/** Space under a card for its marquee bar and caption (kept even when not focused, so rows don't jump). */
val CaptionSpace = 58.dp
/** The same, for a name without the year line (rows under a hero, which shows the details). */
val CaptionSpaceShort = 40.dp

/**
 * A focusable poster ("spotlight" focus): it lifts and brightens, an amber line lights up under
 * it and its name and year appear. [width] null fills the parent's width (grids).
 * [modifier] goes on the card itself (focus requesters and memory belong there).
 * [badge] adds a label (e.g. "S1 E3"); [progress] (0..1) adds a progress bar along the bottom.
 */
@Composable
fun PosterCard(
    item: TmdbItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = 140.dp,
    badge: String? = null,
    progress: Float? = null,
    onLongClick: (() -> Unit)? = null,
    caption: Boolean = true,
    meta: Boolean = true,
) {
    var focused by remember { mutableStateOf(false) }
    val dim by animateFloatAsState(if (focused) 1f else 0.88f, tween(180), label = "dim")
    Column(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()) {
        Card(
            onClick = { SoundFx.select(); onClick() },
            onLongClick = onLongClick,
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .graphicsLayer { alpha = dim }
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) SoundFx.move()
                },
            shape = CardDefaults.shape(shape = CardShape),
            scale = CardDefaults.scale(focusedScale = 1.07f),
            border = hubCardBorder(),
            glow = hubCardGlow(),
        ) {
            Box(Modifier.fillMaxSize().background(Hub.Surface).litEdge(), contentAlignment = Alignment.Center) {
                // Under the image, so it shows while loading or when there's no poster.
                Text(
                    item.displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = Hub.TextDim,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(10.dp),
                )
                AsyncImage(
                    model = TmdbImages.poster(item.posterPath),
                    contentDescription = item.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (badge != null) Badge(badge, Modifier.align(Alignment.TopStart).padding(7.dp))
                if (progress != null) {
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(28.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))))
                    ProgressBar(progress, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp))
                }
            }
        }
        if (caption) Caption(focused, item.displayTitle, if (meta) posterMeta(item) else null)
    }
}

/** The amber bar and a name/meta pair under a focused card. */
@Composable
fun Caption(focused: Boolean, title: String, meta: String?) {
    Column(Modifier.fillMaxWidth().height(if (meta != null) CaptionSpace else CaptionSpaceShort).padding(top = 10.dp)) {
        MarqueeBar(focused, Modifier.padding(horizontal = 2.dp))
        val a by animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "cap")
        Spacer(Modifier.height(6.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = Hub.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.graphicsLayer { alpha = a },
        )
        meta?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = Hub.TextFaint, maxLines = 1, modifier = Modifier.graphicsLayer { alpha = a })
        }
    }
}

/** "2024 · Series" */
fun posterMeta(item: TmdbItem): String = listOfNotNull(
    (item.releaseDate ?: item.firstAirDate)?.take(4)?.takeIf { it.isNotBlank() },
    when (item.mediaType) { "tv" -> "Series"; "movie" -> "Movie"; else -> null },
).joinToString("  ·  ")

/**
 * A wide picture card (16:9): Continue watching, episodes, "See all". [image] is a TMDB still
 * or backdrop URL; [title]/[subtitle] sit in the caption; [overlay] draws over the picture.
 */
@Composable
fun WideCard(
    image: String?,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 300.dp,
    progress: Float? = null,
    badge: String? = null,
    onLongClick: (() -> Unit)? = null,
    alwaysCaption: Boolean = true,
    overlay: @Composable (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val dim by animateFloatAsState(if (focused) 1f else 0.88f, tween(180), label = "dim")
    Column(Modifier.width(width)) {
        Card(
            onClick = { SoundFx.select(); onClick() },
            onLongClick = onLongClick,
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .graphicsLayer { alpha = dim }
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) SoundFx.move()
                },
            shape = CardDefaults.shape(shape = CardShape),
            scale = CardDefaults.scale(focusedScale = 1.05f),
            border = hubCardBorder(),
            glow = hubCardGlow(),
        ) {
            Box(Modifier.fillMaxSize().background(Hub.Surface).litEdge()) {
                AsyncImage(model = image, contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                overlay?.invoke()
                if (badge != null) Badge(badge, Modifier.align(Alignment.TopStart).padding(9.dp))
                if (progress != null) {
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(36.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)))))
                    ProgressBar(progress, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp))
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            MarqueeBar(focused, Modifier.padding(horizontal = 2.dp))
            val a by animateFloatAsState(if (focused || alwaysCaption) 1f else 0f, tween(160), label = "cap")
            Spacer(Modifier.height(7.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (focused) Hub.Text else Hub.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = a })
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Hub.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = a }) }
        }
    }
}
