package com.grant.freestreaminghub.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.grant.freestreaminghub.ui.components.HubIcon
import com.grant.freestreaminghub.ui.components.Icon
import com.grant.freestreaminghub.ui.components.SoundFx
import com.grant.freestreaminghub.ui.components.rememberFocus
import com.grant.freestreaminghub.ui.theme.Hub

/** a–z, then 1–9, 0: six to a row. */
private val Keys = ('a'..'z').toList() + ('1'..'9').toList() + '0'

/**
 * The A–Z keyboard drawn on screen (6 columns, digits, space, delete, clear, and the mic when the
 * TV can listen), as TV design guides suggest: every letter is a few presses away, no system
 * keyboard covering the page. Used by Search and the profile name editor.
 */
@Composable
fun OnScreenKeyboard(
    onKey: (Char) -> Unit,
    onSpace: () -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    onVoice: (() -> Unit)?,
    focusMemory: FocusMemory,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Keys.chunked(6).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { c ->
                    KeyCap(46.dp, onClick = { onKey(c) }, modifier = Modifier.rememberFocus("key-$c", focusMemory)) {
                        Text(c.uppercase(), style = MaterialTheme.typography.titleMedium, color = it)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            KeyCap(96.dp, onClick = onSpace, modifier = Modifier.rememberFocus("key-space", focusMemory)) { Icon(HubIcon.Space, it, size = 22.dp) }
            KeyCap(96.dp, onClick = onDelete, modifier = Modifier.rememberFocus("key-del", focusMemory)) { Icon(HubIcon.Backspace, it, size = 22.dp) }
            KeyCap(96.dp, onClick = onClear, modifier = Modifier.rememberFocus("key-clear", focusMemory)) {
                Text("Clear", style = MaterialTheme.typography.titleSmall, color = it)
            }
        }
        if (onVoice != null) {
            KeyCap(296.dp, onClick = onVoice, modifier = Modifier.rememberFocus("key-voice", focusMemory)) { color ->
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
private fun KeyCap(width: Dp, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable (Color) -> Unit) {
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

