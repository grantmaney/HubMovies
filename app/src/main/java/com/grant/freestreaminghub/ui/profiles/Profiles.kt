package com.grant.freestreaminghub.ui.profiles

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.grant.freestreaminghub.HubApp
import com.grant.freestreaminghub.data.LibraryRepository
import com.grant.freestreaminghub.data.Profile
import com.grant.freestreaminghub.ui.components.HubBackground
import com.grant.freestreaminghub.ui.components.HubIcon
import com.grant.freestreaminghub.ui.components.Icon
import com.grant.freestreaminghub.ui.components.LogoMark
import com.grant.freestreaminghub.ui.components.MarqueeBar
import com.grant.freestreaminghub.ui.components.OnScreenKeyboard
import com.grant.freestreaminghub.ui.components.SecondaryButton
import com.grant.freestreaminghub.ui.components.SoundFx
import com.grant.freestreaminghub.ui.components.rememberFocusMemory
import com.grant.freestreaminghub.ui.theme.Display
import com.grant.freestreaminghub.ui.theme.Hub
import kotlinx.coroutines.launch

/** Avatar colors: warm theater lights, each a soft two-tone gradient. */
private val AvatarColors = listOf(
    Color(0xFFF2B33D) to Color(0xFFE07A2E), // marquee amber
    Color(0xFFE8705F) to Color(0xFFB8405A), // velvet red
    Color(0xFF5FC2B0) to Color(0xFF2E7F8C), // teal
    Color(0xFF8D8BF0) to Color(0xFF5A4FC4), // violet
    Color(0xFF6FA8E6) to Color(0xFF3A6CC0), // night blue
    Color(0xFFE59AC8) to Color(0xFFB25D9C), // rose
)
const val MaxProfiles = 6

/** A profile's picture: their initial, in the display face, on their color. */
@Composable
fun Avatar(profile: Profile, size: Dp, modifier: Modifier = Modifier) {
    val (a, b) = AvatarColors[profile.color.mod(AvatarColors.size)]
    Box(
        modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(a, b))),
        contentAlignment = Alignment.Center,
    ) {
        Text(profile.initial, style = Display.hero.copy(fontSize = (size.value * 0.52f).sp), color = Hub.Ink)
    }
}

/**
 * "Who's watching?": everyone on this TV as big round pictures; OK picks one. "Add profile" makes
 * a new one; "Manage profiles" switches to editing (OK then opens a profile's editor).
 * [onBack] null = Back leaves the app (the start-up screen); otherwise Back returns to it.
 */
@Composable
fun ProfileGate(profiles: List<Profile>, activeId: String, onPick: (String) -> Unit, onBack: (() -> Unit)?) {
    var managing by remember { mutableStateOf(false) }
    // The editor: null = closed, Profile("", …) = adding a new one.
    var editing by remember { mutableStateOf<Profile?>(null) }
    val scope = rememberCoroutineScope()

    editing?.let { p ->
        ProfileEditor(
            profile = p,
            canDelete = p.id.isNotEmpty() && profiles.size > 1,
            onSave = { name, color ->
                scope.launch {
                    val id = HubApp.library.saveProfile(name, color, p.id.ifEmpty { null })
                    editing = null
                    // A brand-new profile starts watching right away (as other streamers do).
                    if (p.id.isEmpty()) onPick(id)
                }
            },
            onDelete = { scope.launch { HubApp.library.deleteProfile(p.id); editing = null } },
            onCancel = { editing = null },
        )
        return
    }

    BackHandler(enabled = managing || onBack != null) { if (managing) managing = false else onBack?.invoke() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(managing, profiles.size) { runCatching { focus.requestFocus() } }

    HubBackground {
        LogoMark(Modifier.padding(start = 56.dp, top = 44.dp).size(30.dp))
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(if (managing) "Manage profiles" else "Who's watching?", style = Display.page, color = Hub.Text)
            Spacer(Modifier.height(10.dp))
            Text(
                if (managing) "Pick a profile to rename it, change its color or remove it."
                else "Everyone gets their own Continue watching, My List and picks.",
                style = MaterialTheme.typography.bodyLarge,
                color = Hub.TextDim,
            )
            Spacer(Modifier.height(48.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                profiles.forEach { p ->
                    Tile(
                        label = p.name,
                        hint = if (managing) "Edit" else null,
                        modifier = if (p.id == activeId) Modifier.focusRequester(focus) else Modifier,
                        onClick = { if (managing) editing = p else onPick(p.id) },
                    ) { Avatar(p, TileSize) }
                }
                if (profiles.size < MaxProfiles && !managing) {
                    Tile(label = "Add profile", onClick = { editing = Profile("", "", profiles.size % AvatarColors.size) }) {
                        Box(
                            Modifier.size(TileSize).clip(CircleShape).border(2.dp, Hub.Line, CircleShape).background(Hub.Surface),
                            contentAlignment = Alignment.Center,
                        ) { Icon(HubIcon.Plus, Hub.TextDim, size = 44.dp) }
                    }
                }
            }
            Spacer(Modifier.height(56.dp))
            SecondaryButton(if (managing) "Done" else "Manage profiles", { managing = !managing })
        }
    }
}

private val TileSize = 132.dp

/** A round tile with its name underneath: lifts and gets the amber bar when focused. */
@Composable
private fun Tile(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, hint: String? = null, picture: @Composable () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.1f else 1f, tween(160), label = "tile")
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(TileSize + 24.dp)) {
        Surface(
            onClick = { SoundFx.select(); onClick() },
            modifier = modifier.onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) SoundFx.move()
            },
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        ) {
            Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (focused) 1f else 0.72f }) { picture() }
        }
        Spacer(Modifier.height(18.dp))
        MarqueeBar(focused, Modifier.width(56.dp))
        Spacer(Modifier.height(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = if (focused) Hub.Text else Hub.TextDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        hint?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = Hub.Violet) }
    }
}

/** Name (on-screen keyboard), color, and Save / Remove. A new profile has an empty id. */
@Composable
private fun ProfileEditor(profile: Profile, canDelete: Boolean, onSave: (String, Int) -> Unit, onDelete: () -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf(profile.name) }
    var color by remember { mutableIntStateOf(profile.color) }
    var confirmDelete by remember { mutableStateOf(false) }
    // The buttons swap when asking to confirm: keep the focus on the first one.
    val buttonFocus = remember { FocusRequester() }
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(confirmDelete) { if (confirmDelete || asked) runCatching { buttonFocus.requestFocus() }; asked = asked || confirmDelete }
    BackHandler { if (confirmDelete) confirmDelete = false else onCancel() }
    val focusMemory = rememberFocusMemory(initialKey = "key-a")
    var lastDown by remember { mutableStateOf<Char?>(null) }
    val type: (Char) -> Unit = { c -> if (name.length < LibraryRepository.MAX_NAME) name += if (name.isEmpty() || name.endsWith(" ")) c.uppercase() else c.toString() }

    HubBackground {
        Row(
            Modifier
                .fillMaxSize()
                .padding(start = 120.dp, end = 96.dp)
                // A real keyboard (Windows app, phone remote) types too.
                .onPreviewKeyEvent { e ->
                    val c = e.utf16CodePoint.toChar()
                    val printable = c.isLetterOrDigit() || c == ' '
                    when {
                        e.key == Key.Backspace && e.type == KeyEventType.KeyDown -> { name = name.dropLast(1); true }
                        printable && e.type == KeyEventType.KeyDown -> { type(c.lowercaseChar()); lastDown = c.lowercaseChar(); true }
                        printable && e.type == KeyEventType.Unknown -> {
                            if (lastDown == c.lowercaseChar()) lastDown = null else type(c.lowercaseChar())
                            true
                        }
                        else -> false
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Preview: the picture as it'll look, the name, the colors.
            Column(Modifier.width(420.dp)) {
                Text(if (profile.id.isEmpty()) "Add profile" else "Edit profile", style = Display.page, color = Hub.Text)
                Spacer(Modifier.height(32.dp))
                Avatar(Profile("", name.ifEmpty { "?" }, color), 150.dp)
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name.ifEmpty { "Name" }, style = Display.section, color = if (name.isEmpty()) Hub.TextFaint else Hub.Text)
                    Box(Modifier.padding(start = 3.dp).width(2.dp).height(30.dp).background(Hub.Violet))
                }
                Spacer(Modifier.height(28.dp))
                Text("Color", style = MaterialTheme.typography.labelMedium, color = Hub.TextFaint)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AvatarColors.indices.forEach { i ->
                        Swatch(i, selected = i == color, onClick = { color = i })
                    }
                }
            }
            Spacer(Modifier.width(64.dp))
            Column {
                OnScreenKeyboard(
                    onKey = type,
                    onSpace = { if (name.isNotEmpty() && !name.endsWith(" ")) type(' ') },
                    onDelete = { name = name.dropLast(1) },
                    onClear = { name = "" },
                    onVoice = null,
                    focusMemory = focusMemory,
                )
                Spacer(Modifier.height(28.dp))
                // Down from the buttons stays put (the color dots sit a little lower on the left).
                Row(
                    Modifier.focusProperties { onExit = { if (requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Down) cancelFocusChange() } }.focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (confirmDelete) {
                        SecondaryButton("Remove ${name.ifEmpty { "profile" }}", onDelete, Modifier.focusRequester(buttonFocus), primary = true)
                        SecondaryButton("Keep", { confirmDelete = false })
                    } else {
                        SecondaryButton("Save", { onSave(name, color) }, Modifier.focusRequester(buttonFocus), primary = true, icon = HubIcon.Check)
                        SecondaryButton("Cancel", onCancel)
                        if (canDelete) SecondaryButton("Remove", { confirmDelete = true })
                    }
                }
                if (confirmDelete) {
                    Spacer(Modifier.height(12.dp))
                    Text("Their Continue watching, My List and searches go too.", style = MaterialTheme.typography.bodyMedium, color = Hub.TextDim)
                }
            }
        }
    }
}

@Composable
private fun Swatch(index: Int, selected: Boolean, onClick: () -> Unit) {
    val (a, b) = AvatarColors[index]
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = { SoundFx.tick(); onClick() },
        modifier = Modifier.onFocusChanged { focused = it.isFocused; if (it.isFocused) SoundFx.move() },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.15f),
    ) {
        Box(
            Modifier
                .size(42.dp)
                .border(if (focused) 3.dp else if (selected) 2.dp else 0.dp, if (focused) Hub.Text else Hub.Violet.copy(alpha = if (selected) 1f else 0f), CircleShape)
                .padding(5.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(a, b))),
            contentAlignment = Alignment.Center,
        ) { if (selected) Icon(HubIcon.Check, Hub.Ink, size = 18.dp) }
    }
}
