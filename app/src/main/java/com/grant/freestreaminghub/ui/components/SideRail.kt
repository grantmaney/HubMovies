package com.grant.freestreaminghub.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.grant.freestreaminghub.ui.theme.Hub

/** The main pages, in the side rail's order. */
enum class Dest(val label: String, val icon: HubIcon) {
    /** Who's watching: the profile's picture; opens "Who's watching?" to switch. */
    Profile("Switch profile", HubIcon.Home),
    Search("Search", HubIcon.Search),
    Home("Home", HubIcon.Home),
    Movies("Movies", HubIcon.Movies),
    Shows("Shows", HubIcon.Shows),
    MyList("My List", HubIcon.MyList),
    Settings("Settings", HubIcon.Settings),
}

/** Width of the folded rail; pages start their content after it. */
val RailWidth = 92.dp

/** Where page content starts (after the rail, plus breathing room). */
val PageStart = RailWidth + 28.dp

/**
 * A main page with the side rail on the left. The rail is a column of icons; when focus moves
 * into it (Left from the first card of a row, or Back), it widens over the page with labels.
 *
 * Back: from the page → the rail; on the rail → Home; on Home's rail → leaves the app.
 * Pages opened from another page ([backToRail] false, e.g. "See all") just go back.
 */
@Composable
fun RailPage(
    current: Dest,
    onNavigate: (Dest) -> Unit,
    backToRail: Boolean = true,
    /** Put focus on the rail (for a page with nothing to focus, e.g. an empty list). */
    focusRail: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    var inRail by remember { mutableStateOf(false) }
    val currentItem = remember { FocusRequester() }
    BackHandler(enabled = backToRail && !inRail) { runCatching { currentItem.requestFocus() } }
    androidx.compose.runtime.LaunchedEffect(focusRail) { if (focusRail) runCatching { currentItem.requestFocus() } }
    BackHandler(enabled = backToRail && inRail && current != Dest.Home) { onNavigate(Dest.Home) }
    HubBackground {
        Box(Modifier.fillMaxSize().padding(start = RailWidth), content = content)
        SideRail(current, onNavigate, currentItem, onFocus = { inRail = it })
    }
}

@Composable
private fun SideRail(current: Dest, onNavigate: (Dest) -> Unit, currentItem: FocusRequester, onFocus: (Boolean) -> Unit) {
    // Whether focus is in the rail. Moving between icons can blink it off for a moment, so the
    // rail only folds once focus has really left.
    var focusedIn by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(focusedIn) {
        if (focusedIn) open = true else { kotlinx.coroutines.delay(90); open = false }
        onFocus(open)
    }
    val width by animateDpAsState(if (open) 300.dp else RailWidth, tween(220), label = "rail")

    Box(
        Modifier
            .zIndex(5f)
            .fillMaxHeight()
            .width(width)
            .background(
                if (open) Brush.horizontalGradient(0f to Hub.Ink, 0.7f to Hub.Ink.copy(alpha = 0.94f), 1f to Color.Transparent)
                else Brush.horizontalGradient(0f to Hub.Ink.copy(alpha = 0.55f), 1f to Color.Transparent),
            )
            .onFocusChanged { focusedIn = it.hasFocus },
    ) {
        LogoMark(Modifier.padding(start = 33.dp, top = 40.dp).size(26.dp))
        Column(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Up/Down step between the rail's own items. (The open rail lies over the page, so a
            // plain "nearest below" search could land on a page key or card under it.)
            val items = remember { Dest.entries.associateWith { FocusRequester() } }
            Dest.entries.forEachIndexed { i, d ->
                RailItem(
                    dest = d,
                    selected = d == current,
                    open = open,
                    modifier = (if (d == current) Modifier.focusRequester(currentItem) else Modifier)
                        .focusRequester(items.getValue(d))
                        .focusProperties {
                            up = Dest.entries.getOrNull(i - 1)?.let { items.getValue(it) } ?: FocusRequester.Cancel
                            down = Dest.entries.getOrNull(i + 1)?.let { items.getValue(it) } ?: FocusRequester.Cancel
                        }
                        // Coming into the folded rail (Left from any card) lands on the page you're
                        // on, not on whichever icon happens to be level with the card.
                        .onFocusChanged { if (it.isFocused && !open && d != current) runCatching { currentItem.requestFocus() } },
                    onClick = { if (d != current) onNavigate(d) },
                )
                if (d == Dest.Profile || d == Dest.Search) Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun RailItem(dest: Dest, selected: Boolean, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = { SoundFx.select(); onClick() },
        modifier = modifier.onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) SoundFx.move()
        },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(16.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Hub.Text,
            contentColor = Hub.TextDim,
            focusedContentColor = Hub.Ink,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Row(
            Modifier.height(52.dp).padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tint = when {
                focused -> Hub.Ink
                selected -> Hub.Violet
                else -> Hub.TextDim
            }
            if (dest == Dest.Profile) {
                // The current profile's picture (ringed when focused) and, open, their name.
                val profile = rememberActiveProfile()
                if (profile != null) {
                    com.grant.freestreaminghub.ui.profiles.Avatar(
                        profile, 30.dp,
                        Modifier.border(2.dp, if (focused) Hub.Ink else Color.Transparent, androidx.compose.foundation.shape.CircleShape),
                    )
                }
            } else {
                Icon(dest.icon, tint, size = 26.dp)
            }
            AnimatedVisibility(open, enter = fadeIn(tween(160)), exit = fadeOut(tween(100))) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(18.dp))
                    Text(
                        if (dest == Dest.Profile) rememberActiveProfile()?.name ?: dest.label else dest.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (focused) Hub.Ink else if (selected) Hub.Text else Hub.TextDim,
                        modifier = Modifier.width(150.dp),
                    )
                }
            }
        }
    }
}

/** Who's watching now (null until the profiles have loaded). */
@Composable
private fun rememberActiveProfile(): com.grant.freestreaminghub.data.Profile? {
    val profiles by com.grant.freestreaminghub.HubApp.library.profiles.collectAsStateWithLifecycle(null)
    val active by com.grant.freestreaminghub.HubApp.library.active.collectAsStateWithLifecycle()
    return profiles?.firstOrNull { it.id == active }
}

/** A page title in the display face, e.g. "Movies". */
@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier, kicker: String? = null) {
    Column(modifier) {
        kicker?.let {
            Text(it.uppercase(), style = MaterialTheme.typography.labelMedium, color = Hub.Violet)
            Spacer(Modifier.height(6.dp))
        }
        Text(text, style = com.grant.freestreaminghub.ui.theme.Display.page, color = Hub.Text)
    }
}

/** A thin amber line: the "marquee light" under whatever has focus. */
@Composable
fun MarqueeBar(visible: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(3.dp)) {
        AnimatedVisibility(visible, enter = fadeIn(tween(140)), exit = fadeOut(tween(120))) {
            Box(Modifier.fillMaxSize().background(Hub.Violet, RoundedCornerShape(2.dp)))
        }
    }
}

/**
 * A text tab (sort orders, seasons, years): white pill when focused, an amber underline under
 * the chosen one.
 */
@Composable
fun TextTab(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = { SoundFx.select(); onClick() },
        modifier = modifier.onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) SoundFx.move()
        },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Hub.Text,
            contentColor = if (selected) Hub.Text else Hub.TextFaint,
            focusedContentColor = Hub.Ink,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            Box(
                Modifier.padding(top = 4.dp).width(22.dp).height(3.dp)
                    .background(if (selected && !focused) Hub.Violet else Color.Transparent, RoundedCornerShape(2.dp)),
            )
        }
    }
}
