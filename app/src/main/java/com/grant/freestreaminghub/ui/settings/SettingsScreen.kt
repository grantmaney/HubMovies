package com.grant.freestreaminghub.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.grant.freestreaminghub.BuildConfig
import com.grant.freestreaminghub.HubApp
import com.grant.freestreaminghub.data.TmdbImages
import com.grant.freestreaminghub.ui.components.ErrorMessage
import com.grant.freestreaminghub.ui.components.SecondaryButton
import com.grant.freestreaminghub.ui.components.SoundFx
import com.grant.freestreaminghub.ui.theme.Hub


private enum class Section(val title: String) { Playback("Playback"), Phones("Phones & tablets"), About("About") }

/** The sections this build has (pairing phones is a TV feature). */
private val shownSections = Section.entries.filter { it != Section.Phones || com.grant.freestreaminghub.data.PhoneLink.supported }

@Composable
fun SettingsScreen(
    onShowTour: () -> Unit = {},
    onNavigate: (com.grant.freestreaminghub.ui.components.Dest) -> Unit = {},
    viewModel: SettingsViewModel = viewModel { SettingsViewModel() },
) {
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf(Section.Playback) }
    val menuItems = remember { shownSections.associateWith { FocusRequester() } }

    com.grant.freestreaminghub.ui.components.RailPage(com.grant.freestreaminghub.ui.components.Dest.Settings, onNavigate) {
    Row(modifier = Modifier.fillMaxSize()) {
        SectionRail(section, menuItems, onSection = { section = it })
        // The right side shows whichever section is focused on the left.
        AnimatedContent(
            targetState = section,
            transitionSpec = { (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 24 }) togetherWith fadeOut(tween(120)) },
            label = "section",
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                // Left from any setting goes back to the Settings menu (the open section), not to the
                // side rail: settings lower on the page sit below the menu's items, so the nearest
                // thing to their left would be the rail.
                .focusProperties {
                    onExit = {
                        if (requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Left &&
                            menuItems.getValue(section).requestFocus()
                        ) cancelFocusChange()
                    }
                }
                .focusGroup(),
        ) { sec ->
            when (sec) {
                Section.Playback -> PlaybackSettings(playback, viewModel::updatePlayback, Modifier.padding(start = 24.dp))
                Section.Phones -> Phones()
                Section.About -> About(onShowTour)
            }
        }
    }
    }
}

/**
 * Left-hand menu. Moving focus onto an item switches the right side to it, and coming back
 * left from the right side always lands on the current section.
 */
@Composable
private fun SectionRail(current: Section, items: Map<Section, FocusRequester>, onSection: (Section) -> Unit) {
    // Focus the menu once when Settings opens.
    var didFocus by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!didFocus) {
            runCatching { items.getValue(Section.Playback).requestFocus() }
            didFocus = true
        }
    }
    Column(
        Modifier
            .width(300.dp)
            .fillMaxHeight()
            .background(Brush.horizontalGradient(listOf(Hub.Surface, Hub.Ink)))
            .padding(start = 28.dp, end = 28.dp, top = 40.dp)
            // Coming in from the right lands on the open section, not whichever item is level with you.
            .focusProperties { onEnter = { if (items.getValue(current).requestFocus()) cancelFocusChange() } }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        com.grant.freestreaminghub.ui.components.PageTitle("Settings", modifier = Modifier.padding(bottom = 22.dp))
        shownSections.forEach { s ->
            val sub = when (s) {
                Section.Playback -> "Quality, captions, episodes, display"
                Section.Phones -> "Reaper on iPhone and iPad"
                Section.About -> "Credits and version"
            }
            RailItem(
                title = s.title,
                subtitle = sub,
                selected = s == current,
                onFocused = { onSection(s) },
                modifier = Modifier.focusRequester(items.getValue(s)),
            )
        }
    }
}

@Composable
private fun RailItem(title: String, subtitle: String?, selected: Boolean, onFocused: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = {},
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) {
                    SoundFx.move()
                    onFocused()
                }
            },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Hub.SurfaceHigh else Color.Transparent,
            contentColor = if (selected) Hub.Text else Hub.TextDim,
            focusedContainerColor = Hub.Text,
            focusedContentColor = Hub.Ink,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 12.dp)) {
            // A mint tick on the left marks the open section.
            Box(
                Modifier
                    .padding(start = 8.dp, end = 12.dp)
                    .size(width = 4.dp, height = 30.dp)
                    .background(if (selected && !focused) Hub.Mint else Color.Transparent, RoundedCornerShape(2.dp)),
            )
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (focused) Hub.Ink.copy(alpha = 0.6f) else Hub.TextFaint) }
            }
        }
    }
}

/** Credits for every data source the app uses (TMDB's terms require its notice). */
@Composable
private fun About(onShowTour: () -> Unit) {
    Column(
        Modifier.padding(start = 24.dp, top = 40.dp, end = 48.dp).widthIn(max = 680.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("About", style = MaterialTheme.typography.headlineSmall)
        Text("Reaper · version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall, color = Hub.TextDim)
        Spacer(Modifier.height(6.dp))
        listOf(
            "Movie and TV data from TMDB (themoviedb.org). This product uses the TMDB API but is not endorsed or certified by TMDB.",
            "Subtitles from OpenSubtitles.org.",
            "Intro and credits times from TheIntroDB and IntroDB (community databases).",
            "Fonts: Manrope and Instrument Serif (SIL Open Font License).",
            "A personal project. Videos come from third-party websites; this app hosts nothing.",
        ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = Hub.TextFaint) }
        Spacer(Modifier.height(12.dp))
        androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            com.grant.freestreaminghub.ui.components.SecondaryButton("Show the welcome tour", onShowTour)
            UpdateCheck()
        }
    }
}

/**
 * Pairing Reaper for iPhone/iPad with this TV: a code shown while this page is open. A paired
 * phone browses and plays by itself, and can send a title to this TV.
 */
@Composable
private fun Phones() {
    androidx.compose.runtime.DisposableEffect(Unit) {
        com.grant.freestreaminghub.data.PhoneLink.startPairing()
        onDispose { com.grant.freestreaminghub.data.PhoneLink.stopPairing() }
    }
    val code by com.grant.freestreaminghub.data.PhoneLink.pairCode.collectAsStateWithLifecycle()
    val devices by com.grant.freestreaminghub.data.PhoneLink.devices.collectAsStateWithLifecycle(emptyList())
    Column(
        Modifier.padding(start = 24.dp, top = 40.dp, end = 48.dp).widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Phones & tablets", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Open Reaper on your iPhone or iPad on the same Wi-Fi as this TV, choose this TV and type the code.",
            style = MaterialTheme.typography.bodyMedium, color = Hub.TextDim,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            code?.chunked(3)?.joinToString("  ") ?: "",
            style = com.grant.freestreaminghub.ui.theme.Display.section.copy(fontSize = 64.sp, letterSpacing = 6.sp),
            color = Hub.Violet,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Once paired, the phone browses and plays on its own (and casts with AirPlay or Chromecast), and Send to TV plays a title here.",
            style = MaterialTheme.typography.bodyMedium, color = Hub.TextFaint,
        )
        if (devices.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("Paired", style = MaterialTheme.typography.titleSmall, color = Hub.TextDim)
            devices.forEach { d ->
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(d, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.widthIn(min = 260.dp))
                    com.grant.freestreaminghub.ui.components.SecondaryButton("Remove", { com.grant.freestreaminghub.data.PhoneLink.forget(d) })
                }
            }
        }
    }
}

/** "Check for updates" with the result beside it (TV builds with a release gist only). */
@Composable
private fun UpdateCheck() {
    if (com.grant.freestreaminghub.data.AppInstaller.updateInfoUrl == null) return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var checked by remember { mutableStateOf<String?>(null) }
    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        com.grant.freestreaminghub.ui.components.SecondaryButton("Check for updates", {
            checked = "Checking…"
            scope.launch {
                com.grant.freestreaminghub.data.Updates.dismissed.value = null
                com.grant.freestreaminghub.data.Updates.check()
                checked = when {
                    com.grant.freestreaminghub.data.Updates.lastCheckOk != true -> "Couldn't check. Try again later."
                    com.grant.freestreaminghub.data.Updates.state.value is com.grant.freestreaminghub.data.Updates.State.Available -> null
                    else -> "You have the newest version."
                }
            }
        })
        checked?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Hub.TextDim) }
    }
}
