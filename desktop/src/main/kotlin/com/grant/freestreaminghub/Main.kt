package com.grant.freestreaminghub

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.tv.material3.DesktopPointer
import com.grant.freestreaminghub.ui.AppNavigation
import com.grant.freestreaminghub.ui.components.SoundFx
import com.grant.freestreaminghub.ui.theme.FreeStreamingHubTheme
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent

/**
 * Hub Movies for Windows: the TV app's screens in a window (built like Sports LIVE for Windows).
 * The TV lays its 1080p screen out as 960x540 "dp"; the window does the same at any size, so
 * everything looks just like the TV.
 *
 * Keyboard: arrows move, Enter (or Space) selects, Esc goes back, F11 full screen.
 * Mouse: pointing at something selects it like moving to it with the remote, clicking presses
 * it, the mouse's back button goes back.
 */
fun main() {
    HubApp.init()
    application {
        val state = rememberWindowState(size = DpSize(1280.dp, 760.dp), placement = WindowPlacement.Maximized)
        val icon = remember { javaClass.getResourceAsStream("/mipmap-xxxhdpi/ic_launcher.png")?.use { BitmapPainter(org.jetbrains.skia.Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap()) } }
        Window(
            onCloseRequest = ::exitApplication,
            title = "Hub Movies",
            icon = icon,
            state = state,
            onPreviewKeyEvent = { e ->
                DesktopPointer.clear()
                when {
                    e.type != KeyEventType.KeyDown -> false
                    e.key == Key.F11 -> {
                        state.placement = if (state.placement == WindowPlacement.Fullscreen) WindowPlacement.Maximized else WindowPlacement.Fullscreen
                        true
                    }
                    e.key == Key.Escape -> {
                        // Like the remote's Back: the click sound, then the screen's own back handling.
                        SoundFx.back()
                        false
                    }
                    else -> false
                }
            },
        ) {
            // The mouse's back button (the thumb button) works like Esc.
            LaunchedEffect(window) {
                val backButton = object : MouseAdapter() {
                    override fun mousePressed(e: MouseEvent) {
                        if (e.button == 4) pressEscape(window)
                    }
                }
                window.contentPane.components.forEach { it.addMouseListener(backButton) }
            }
            App()
        }
    }
}

/**
 * Scrolling like the TV: Android TV moves a focused item to a spot 30% in from the start of its
 * row or page; the desktop's default scrolls only until the item touches the edge, which leaves
 * the highlighted card clipped there. Focus the mouse gave doesn't scroll at all: that item is
 * already under the pointer.
 */
@OptIn(ExperimentalFoundationApi::class)
private val TvScrolling = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        if (DesktopPointer.recent()) return 0f
        val target = 0.3f * containerSize
        val lead = if (size <= containerSize && containerSize - target < size) containerSize - size else target
        return offset - lead
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun App() {
    // Wait for the saved settings (a few ms) so the first frame already has your display size.
    val loaded by HubApp.settings.playback.collectAsState(null)
    val prefs = loaded ?: return
    val focusManager = LocalFocusManager.current
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // Arrow keys move between items like the remote's D-pad (on the desktop Compose only
            // does this for Tab). Screens and text boxes that handle an arrow themselves get it first.
            .onKeyEvent { e ->
                val direction = when (e.key) {
                    Key.DirectionUp -> FocusDirection.Up
                    Key.DirectionDown -> FocusDirection.Down
                    Key.DirectionLeft -> FocusDirection.Left
                    Key.DirectionRight -> FocusDirection.Right
                    else -> null
                }
                if (direction == null || e.type != KeyEventType.KeyDown) return@onKeyEvent false
                focusManager.moveFocus(direction)
                true
            },
    ) {
        // Fit a 960x540 dp "TV screen" in the window, then apply Display size (Settings).
        val tvDensity = minOf(constraints.maxWidth / 960f, constraints.maxHeight / 540f)
        val base = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(tvDensity * prefs.displaySize.scale, base.fontScale),
            LocalBringIntoViewSpec provides TvScrolling,
        ) {
            FreeStreamingHubTheme {
                AppNavigation()
            }
        }
    }
}

/** Sends the window an Esc key press, so every screen's Back handling runs. */
private fun pressEscape(window: java.awt.Window) {
    val target = window.focusOwner ?: window
    val now = System.currentTimeMillis()
    for (id in listOf(java.awt.event.KeyEvent.KEY_PRESSED, java.awt.event.KeyEvent.KEY_RELEASED)) {
        target.dispatchEvent(java.awt.event.KeyEvent(target, id, now, 0, java.awt.event.KeyEvent.VK_ESCAPE, java.awt.event.KeyEvent.CHAR_UNDEFINED))
    }
}
