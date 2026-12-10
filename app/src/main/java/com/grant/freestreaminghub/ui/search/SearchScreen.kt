package com.grant.freestreaminghub.ui.search

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.grant.freestreaminghub.data.TmdbItem
import com.grant.freestreaminghub.ui.components.Dest
import com.grant.freestreaminghub.ui.components.HubIcon
import com.grant.freestreaminghub.ui.components.Icon
import com.grant.freestreaminghub.ui.components.PageStart
import com.grant.freestreaminghub.ui.components.PosterCard
import com.grant.freestreaminghub.ui.components.RailPage
import com.grant.freestreaminghub.ui.components.RailWidth
import com.grant.freestreaminghub.ui.components.SoundFx
import com.grant.freestreaminghub.ui.components.rememberFocus
import com.grant.freestreaminghub.ui.components.rememberFocusMemory
import com.grant.freestreaminghub.ui.theme.Display
import com.grant.freestreaminghub.ui.theme.Hub
import com.grant.freestreaminghub.ui.theme.Manrope

/** The keyboard's letters and digits, six to a row (A–Z, like Apple TV's: easiest with arrows). */
private val Keys = ('a'..'z').toList() + ('1'..'9').toList() + '0'

/**
 * Search, built for a remote: an A–Z keyboard on the left (or the mic, or recent searches), and
 * results updating on the right with every letter. Before you type, the right side shows what's
 * popular in the US today. A real keyboard (or the Windows app) can type straight in.
 */
@Composable
fun SearchScreen(
    onItemClick: (TmdbItem) -> Unit,
    onNavigate: (Dest) -> Unit,
    viewModel: SearchViewModel = viewModel { SearchViewModel() },
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val popular by viewModel.popular.collectAsStateWithLifecycle()
    val voice = rememberVoiceInput { viewModel.onQueryChange(it.lowercase()) }
    val focusMemory = rememberFocusMemory(initialKey = "key-a")
    // A key held down on a real keyboard also arrives as a "typed" event: count it once.
    var lastDown by remember { mutableStateOf<Char?>(null) }
    val open: (TmdbItem) -> Unit = { viewModel.keepQuery(); onItemClick(it) }

    RailPage(Dest.Search, onNavigate) {
        Row(
            Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { e ->
                    val c = e.utf16CodePoint.toChar().lowercaseChar().let { if (it == '_') ' ' else it }
                    val printable = c.isLetterOrDigit() || c == ' ' || c == '\''
                    when {
                        e.key == Key.Backspace && e.type == KeyEventType.KeyDown -> { viewModel.backspace(); true }
                        printable && e.type == KeyEventType.KeyDown -> { viewModel.type(c); lastDown = c; true }
                        printable && e.type == KeyEventType.Unknown -> {
                            if (lastDown == c) lastDown = null else viewModel.type(c)
                            true
                        }
                        else -> false
                    }
                },
        ) {
            Column(Modifier.padding(start = PageStart - RailWidth, top = 40.dp).width(296.dp)) {
                QueryLine(query)
                Spacer(Modifier.height(20.dp))
                Keyboard(
                    onKey = viewModel::type,
                    onSpace = { viewModel.type(' ') },
                    onDelete = viewModel::backspace,
                    onClear = viewModel::clear,
                    onVoice = voice,
                    focusMemory = focusMemory,
                )
                if (recent.isNotEmpty()) {
                    Spacer(Modifier.height(26.dp))
                    Text("Recent", style = MaterialTheme.typography.labelMedium, color = Hub.TextFaint, modifier = Modifier.padding(start = 12.dp))
                    Spacer(Modifier.height(4.dp))
                    recent.take(4).forEach { r ->
                        LineButton(r, onClick = { viewModel.onQueryChange(r) }, modifier = Modifier.rememberFocus("recent-$r", focusMemory))
                    }
                    LineButton("Clear recent", onClick = viewModel::clearRecent, dim = true)
                }
            }
            Spacer(Modifier.width(40.dp))
            Column(Modifier.weight(1f).fillMaxHeight().padding(top = 40.dp)) {
                val results = (state as? SearchUiState.Results)
                val heading = when {
                    query.isBlank() -> "Popular searches"
                    state is SearchUiState.Error -> "Couldn't search. Check the TV's internet connection."
                    results != null && results.items.isEmpty() -> "Nothing found for “${results.query}”"
                    results != null -> "Results"
                    else -> "Searching…"
                }
                Text(heading, style = Display.accent, color = if (query.isBlank()) Hub.Violet else Hub.TextDim)
                Spacer(Modifier.height(14.dp))
                val items = if (query.isBlank()) popular else results?.items.orEmpty()
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(96.dp),
                    contentPadding = PaddingValues(end = 48.dp, top = 6.dp, bottom = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(items, key = { _, it -> "${it.mediaType}-${it.id}" }) { _, item ->
                        PosterCard(
                            item = item,
                            onClick = { open(item) },
                            modifier = Modifier.rememberFocus("${item.mediaType}-${item.id}", focusMemory),
                            width = null,
                        )
                    }
                }
            }
        }
    }
}

/** What you've typed, large, with a blinking amber caret (or a hint when empty). */
@Composable
private fun QueryLine(query: String) {
    val blink by rememberInfiniteTransition(label = "caret").animateFloat(
        1f, 0f, infiniteRepeatable(tween(530), RepeatMode.Reverse), label = "caret",
    )
    Column(Modifier.padding(horizontal = 12.dp)) {
        Row(Modifier.height(50.dp), verticalAlignment = Alignment.CenterVertically) {
            if (query.isEmpty()) {
                Text("Search", style = Display.page.copy(fontSize = 40.sp), color = Hub.TextFaint)
            } else {
                Text(
                    query,
                    style = MaterialTheme.typography.headlineMedium.copy(fontFamily = Manrope, fontWeight = FontWeight.SemiBold),
                    color = Hub.Text,
                    maxLines = 1,
                    overflow = TextOverflow.StartEllipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Box(Modifier.padding(start = 3.dp).width(3.dp).height(32.dp).graphicsLayer { alpha = blink }.background(Hub.Violet))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Hub.Line))
    }
}

@Composable
private fun Keyboard(
    onKey: (Char) -> Unit,
    onSpace: () -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    onVoice: (() -> Unit)?,
    focusMemory: com.grant.freestreaminghub.ui.components.FocusMemory,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Keys.chunked(6).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { c ->
                    Key(46.dp, onClick = { onKey(c) }, modifier = Modifier.rememberFocus("key-$c", focusMemory)) {
                        Text(c.uppercase(), style = MaterialTheme.typography.titleMedium, color = it)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Key(96.dp, onClick = onSpace, modifier = Modifier.rememberFocus("key-space", focusMemory)) { Icon(HubIcon.Space, it, size = 22.dp) }
            Key(96.dp, onClick = onDelete, modifier = Modifier.rememberFocus("key-del", focusMemory)) { Icon(HubIcon.Backspace, it, size = 22.dp) }
            Key(96.dp, onClick = onClear, modifier = Modifier.rememberFocus("key-clear", focusMemory)) {
                Text("Clear", style = MaterialTheme.typography.titleSmall, color = it)
            }
        }
        if (onVoice != null) {
            Key(296.dp, onClick = onVoice, modifier = Modifier.rememberFocus("key-voice", focusMemory)) { color ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(HubIcon.Mic, color, size = 22.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Say it", style = MaterialTheme.typography.titleSmall, color = color)
                }
            }
        }
    }
}

/** One keyboard key: dim glass, white when focused. [content] gets the color to draw in. */
@Composable
private fun Key(width: Dp, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable (Color) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = { SoundFx.tick(); onClick() },
        modifier = modifier.size(width = width, height = 42.dp).onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) SoundFx.move()
        },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(9.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Hub.Text.copy(alpha = 0.06f),
            focusedContainerColor = Hub.Text,
            contentColor = Hub.Text,
            focusedContentColor = Hub.Ink,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content(if (focused) Hub.Ink else Hub.TextDim) }
    }
}

/** A recent search (or "Clear recent"): a plain line of text that lights up when focused. */
@Composable
private fun LineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, dim: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = { SoundFx.select(); onClick() },
        modifier = modifier.fillMaxWidth().onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) SoundFx.move()
        },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(9.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Hub.Text,
            contentColor = if (dim) Hub.TextFaint else Hub.TextDim,
            focusedContentColor = Hub.Ink,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Text(
            text,
            style = if (dim) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}
