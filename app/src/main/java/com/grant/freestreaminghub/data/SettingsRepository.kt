package com.grant.freestreaminghub.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class CaptionSize(val label: String, val scale: Float) { Small("Small", 0.8f), Medium("Medium", 1f), Large("Large", 1.3f), Huge("Extra large", 1.65f) }

enum class CaptionColor(val label: String, val argb: Long) {
    White("White", 0xFFFFFFFF), Yellow("Yellow", 0xFFFDE047), Cyan("Cyan", 0xFF67E8F9), Green("Green", 0xFF86EFAC)
}

enum class CaptionBackground(val label: String, val argb: Long) {
    None("None (outline)", 0x00000000), Translucent("See-through", 0x99000000), Solid("Solid black", 0xFF000000)
}

/** Which subtitles play: none, English, or English with sound descriptions ("[door creaks]"). */
enum class CaptionMode(val label: String) { Off("Off"), English("English"), EnglishCC("English (CC)") }

/**
 * The picture quality to ask for. Best picks the highest the title has; the others drop to the
 * next one down when a title doesn't have that one.
 */
enum class VideoQuality(val label: String, val height: Int) {
    Best("Best available", 9999), Q2160("4K", 2160), Q1080("1080p HD", 1080), Q720("720p", 720), Q480("480p (saves data)", 480)
}

/**
 * How big everything on screen is. Compose lays a 1080p TV out as 960x540 "dp"; these shrink
 * the app's dp so more fits. Large is the original size.
 */
enum class DisplaySize(val label: String, val scale: Float) { Compact("Compact", 0.78f), Standard("Standard", 0.86f), Large("Large", 1f) }

/** Player settings. Defaults: 1080p, captions off, next episode plays by itself, intros not skipped automatically. */
data class PlaybackPrefs(
    val quality: VideoQuality = VideoQuality.Q1080,
    val captions: CaptionMode = CaptionMode.Off,
    val captionSize: CaptionSize = CaptionSize.Medium,
    val captionColor: CaptionColor = CaptionColor.White,
    val captionBackground: CaptionBackground = CaptionBackground.Translucent,
    /** Shows: when an episode's credits start, count down 15 s and play the next one. */
    val autoplayNext: Boolean = true,
    /** Shows: jump past intros and recaps without pressing Skip. */
    val autoSkipIntro: Boolean = false,
    /** Soft clicks when moving around and selecting. */
    val uiSounds: Boolean = true,
    /** Size of the whole interface (not a playback setting, but it lives on the same Settings page). */
    val displaySize: DisplaySize = DisplaySize.Standard,
    /**
     * Lip sync with a soundbar or receiver: [SOUND_SYNC_AUTO] lets the TV's video hardware keep
     * picture and sound together; 0 and up holds the picture back that many ms instead.
     */
    val soundSyncMs: Int = SOUND_SYNC_AUTO,
) {
    val captionsOn: Boolean get() = captions != CaptionMode.Off
}

const val SOUND_SYNC_AUTO = -1

/** "Automatic", "Off" or "Picture waits 150 ms" for a [PlaybackPrefs.soundSyncMs]. */
fun soundSyncLabel(ms: Int): String = when {
    ms < 0 -> "Automatic"
    ms == 0 -> "Off"
    else -> "Picture waits $ms ms"
}

/**
 * Small settings saved on the TV with Jetpack DataStore. Reads are Flows, so screens update
 * automatically when a setting changes.
 */
class SettingsRepository(private val store: DataStore<Preferences>) {

    private val qualityKey = stringPreferencesKey("video_quality")
    private val captionsKey = stringPreferencesKey("captions")
    private val captionSizeKey = stringPreferencesKey("caption_size")
    private val captionColorKey = stringPreferencesKey("caption_color")
    private val captionBgKey = stringPreferencesKey("caption_background")
    private val autoplayKey = booleanPreferencesKey("autoplay_next_episode")
    private val autoSkipKey = booleanPreferencesKey("auto_skip_intro")
    private val uiSoundsKey = booleanPreferencesKey("ui_sounds")
    private val displaySizeKey = stringPreferencesKey("display_size")
    private val soundSyncKey = intPreferencesKey("sound_sync_ms")
    private val tourSeenKey = booleanPreferencesKey("tour_seen")
    /** Where the stream site's player lives (learned from the site; saves a page load per Play). */
    private val embedKey = stringPreferencesKey("stream_embed_origin")

    /** Whether the first-start tour has been shown (Settings > About shows it again). */
    val tourSeen: Flow<Boolean> = store.data.map { it[tourSeenKey] ?: false }

    suspend fun setTourSeen(seen: Boolean) {
        store.edit { it[tourSeenKey] = seen }
    }

    val embedOrigin: Flow<String?> = store.data.map { it[embedKey] }

    private val phoneKeysKey = stringPreferencesKey("phone_keys")

    /** Phones and tablets paired with this TV (name → key), for Send to TV. */
    val phoneKeys: Flow<Map<String, String>> = store.data.map { prefs ->
        prefs[phoneKeysKey]?.let { runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(it) }.getOrNull() } ?: emptyMap()
    }

    suspend fun addPhoneKey(device: String, key: String) {
        store.edit { prefs ->
            val now = prefs[phoneKeysKey]?.let { runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(it) }.getOrNull() } ?: emptyMap()
            prefs[phoneKeysKey] = kotlinx.serialization.json.Json.encodeToString(now + (device to key))
        }
    }

    suspend fun removePhoneKey(device: String) {
        store.edit { prefs ->
            val now = prefs[phoneKeysKey]?.let { runCatching { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(it) }.getOrNull() } ?: emptyMap()
            prefs[phoneKeysKey] = kotlinx.serialization.json.Json.encodeToString(now - device)
        }
    }

    suspend fun setEmbedOrigin(origin: String?) {
        store.edit { if (origin == null) it.remove(embedKey) else it[embedKey] = origin }
    }

    val playback: Flow<PlaybackPrefs> = store.data.map(::readPlayback)

    suspend fun updatePlayback(change: (PlaybackPrefs) -> PlaybackPrefs) {
        store.edit { p ->
            val n = change(readPlayback(p))
            p[qualityKey] = n.quality.name
            p[captionsKey] = n.captions.name
            p[captionSizeKey] = n.captionSize.name
            p[captionColorKey] = n.captionColor.name
            p[captionBgKey] = n.captionBackground.name
            p[autoplayKey] = n.autoplayNext
            p[autoSkipKey] = n.autoSkipIntro
            p[uiSoundsKey] = n.uiSounds
            p[displaySizeKey] = n.displaySize.name
            p[soundSyncKey] = n.soundSyncMs
        }
    }

    private fun readPlayback(p: Preferences): PlaybackPrefs {
        val d = PlaybackPrefs()
        return PlaybackPrefs(
            quality = VideoQuality.entries.firstOrNull { it.name == p[qualityKey] } ?: d.quality,
            captions = CaptionMode.entries.firstOrNull { it.name == p[captionsKey] } ?: d.captions,
            captionSize = CaptionSize.entries.firstOrNull { it.name == p[captionSizeKey] } ?: d.captionSize,
            captionColor = CaptionColor.entries.firstOrNull { it.name == p[captionColorKey] } ?: d.captionColor,
            captionBackground = CaptionBackground.entries.firstOrNull { it.name == p[captionBgKey] } ?: d.captionBackground,
            autoplayNext = p[autoplayKey] ?: d.autoplayNext,
            autoSkipIntro = p[autoSkipKey] ?: d.autoSkipIntro,
            uiSounds = p[uiSoundsKey] ?: d.uiSounds,
            displaySize = DisplaySize.entries.firstOrNull { it.name == p[displaySizeKey] } ?: d.displaySize,
            soundSyncMs = p[soundSyncKey] ?: d.soundSyncMs,
        )
    }
}
