package com.grant.freestreaminghub.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.grant.freestreaminghub.data.CaptionBackground
import com.grant.freestreaminghub.data.PlaybackPrefs
import com.grant.freestreaminghub.data.SOUND_SYNC_AUTO
import com.grant.freestreaminghub.data.soundSyncLabel
import com.grant.freestreaminghub.ui.theme.Hub
import com.grant.freestreaminghub.ui.theme.Manrope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.onFocusChanged
import com.grant.freestreaminghub.ui.components.SoundFx

/**
 * Playback (and display): a list of rows. OK flips a switch or steps to the next option
 * (e.g. Size: Medium -> Large). The preview shows exactly how captions will look.
 */
@Composable
fun PlaybackSettings(prefs: PlaybackPrefs, onChange: ((PlaybackPrefs) -> PlaybackPrefs) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(top = 40.dp, bottom = 40.dp, end = 48.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Playback", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 8.dp))
        GroupLabel("Video")
        SettingRow("Quality", "Lower uses less data; drops to the next one down when a title doesn't have it", value = prefs.quality.label) { onChange { it.copy(quality = it.quality.next()) } }
        SettingRow(
            "Sound sync",
            "For a soundbar or receiver. Automatic lets the TV line sound up with the picture; if voices still lag, pick a delay (also in the player: Down › Sound sync)",
            value = soundSyncLabel(prefs.soundSyncMs),
        ) { onChange { it.copy(soundSyncMs = nextSoundSync(it.soundSyncMs)) } }
        GroupLabel("Shows")
        SettingRow("Play the next episode", "When the credits start, count down 15 seconds and play it", on = prefs.autoplayNext) { onChange { it.copy(autoplayNext = !it.autoplayNext) } }
        SettingRow("Skip intros and recaps automatically", "Off: a Skip intro button shows instead", on = prefs.autoSkipIntro) { onChange { it.copy(autoSkipIntro = !it.autoSkipIntro) } }
        GroupLabel("Captions")
        CaptionPreview(prefs)
        SettingRow("Captions", "English (CC) adds sound descriptions like [door slams]", value = prefs.captions.label) { onChange { it.copy(captions = it.captions.next()) } }
        SettingRow("Size", value = prefs.captionSize.label) { onChange { it.copy(captionSize = it.captionSize.next()) } }
        SettingRow("Text color", value = prefs.captionColor.label) { onChange { it.copy(captionColor = it.captionColor.next()) } }
        SettingRow("Background", value = prefs.captionBackground.label) { onChange { it.copy(captionBackground = it.captionBackground.next()) } }
        GroupLabel("Display")
        SettingRow("Display size", "How big text and posters are on the TV", value = prefs.displaySize.label) { onChange { it.copy(displaySize = it.displaySize.next()) } }
        SettingRow("UI sounds", "Soft clicks as you move and select", on = prefs.uiSounds) { onChange { it.copy(uiSounds = !it.uiSounds) } }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = Hub.TextFaint, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
}

private val SoundSyncSteps = listOf(SOUND_SYNC_AUTO, 0, 50, 100, 150, 200, 250, 300, 400, 500)

/** The next longer delay (values set in the player land between steps), then back to Automatic. */
private fun nextSoundSync(ms: Int): Int = SoundSyncSteps.firstOrNull { it > ms } ?: SOUND_SYNC_AUTO

private inline fun <reified T : Enum<T>> T.next(): T {
    val all = enumValues<T>()
    return all[(ordinal + 1) % all.size]
}

/** One setting: label (and an optional hint) on the left; a switch or the current value on the right. */
@Composable
private fun SettingRow(label: String, hint: String? = null, on: Boolean? = null, value: String? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = { SoundFx.select(); onClick() },
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) SoundFx.move()
            },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Hub.Surface,
            contentColor = Hub.Text,
            focusedContainerColor = Hub.Text,
            focusedContentColor = Hub.Ink,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(Modifier.padding(horizontal = 22.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (focused) Hub.Ink.copy(alpha = 0.6f) else Hub.TextFaint) }
            }
            when {
                on != null -> Switch(on)
                value != null -> Text("$value  ›", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold))
            }
        }
    }
}

/** A small drawn on/off switch; the knob slides and the track turns mint when on. */
@Composable
private fun Switch(on: Boolean) {
    val x by animateDpAsState(if (on) 20.dp else 0.dp, tween(180), label = "knob")
    val track by animateColorAsState(if (on) Hub.Mint else Hub.TextFaint.copy(alpha = 0.5f), tween(180), label = "track")
    Box(Modifier.size(width = 46.dp, height = 26.dp).background(track, RoundedCornerShape(50)).padding(3.dp)) {
        Box(Modifier.offset(x = x).size(20.dp).background(Color.White, CircleShape))
    }
}

/** A movie-still-like panel with a sample caption drawn in the chosen style. */
@Composable
private fun CaptionPreview(prefs: PlaybackPrefs) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(120.dp)
            .background(Brush.linearGradient(listOf(Color(0xFF3A3F55), Color(0xFF1B1E2A), Color(0xFF4B3B2F))), RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (!prefs.captionsOn) {
            Text("Captions are off", style = MaterialTheme.typography.titleSmall, color = Hub.TextDim, modifier = Modifier.align(Alignment.Center))
        } else {
            val outline = prefs.captionBackground == CaptionBackground.None
            Text(
                "Here's looking at you, kid.",
                style = TextStyle(
                    fontFamily = Manrope,
                    fontWeight = FontWeight.Bold,
                    fontSize = (20 * prefs.captionSize.scale).sp,
                    color = Color(prefs.captionColor.argb),
                    shadow = if (outline) Shadow(Color.Black, blurRadius = 6f) else null,
                ),
                modifier = Modifier
                    .padding(bottom = 14.dp)
                    .background(Color(prefs.captionBackground.argb), RoundedCornerShape(4.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}
