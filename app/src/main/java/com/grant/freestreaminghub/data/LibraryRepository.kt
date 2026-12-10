package com.grant.freestreaminghub.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Where the viewer is in a movie or show. [id] is "movie-5255" or "tv-1399"; a show keeps one
 * record for the episode watched last ([season], [episode]).
 */
data class WatchProgress(
    val id: String,
    val title: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val season: Int? = null,
    val episode: Int? = null,
) {
    val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    /** Worth offering "Resume": past the opening minute and not at the credits. */
    val isResumable: Boolean get() = positionMs > 60_000 && (durationMs <= 0 || positionMs < durationMs - 120_000)
    /** Watched to the end (or into the credits). */
    val isFinished: Boolean get() = durationMs > 0 && positionMs >= durationMs - 120_000
    /** A show's next episode, saved when the one before it ended (not started yet). */
    val isUpNext: Boolean get() = mediaType == "tv" && durationMs == 0L && season != null
    /** Belongs on Continue watching: a film part-way through, or a show you're in the middle of. */
    val isOpen: Boolean get() = isResumable || (mediaType == "tv" && season != null && !isFinished)
    val mediaType: String get() = id.substringBefore("-")
    val tmdbId: Int? get() = id.substringAfter("-").toIntOrNull()
    /** "S2 E4", or null for movies. */
    val episodeLabel: String? get() = if (season != null && episode != null) "S$season E$episode" else null

    /** "S5 E1 · 23 min left", "1 h 12 min left", "Next: S2 E4". */
    val leftLabel: String
        get() {
            val ep = episodeLabel
            if (!isResumable) return if (ep != null) "Next: $ep" else "Start"
            val min = ((durationMs - positionMs) / 60_000).coerceAtLeast(1)
            val left = if (min >= 60) "${min / 60} h ${min % 60} min left" else "$min min left"
            return listOfNotNull(ep, left).joinToString("  ·  ")
        }
}

/** A movie or show the viewer saved. Enough to draw a poster without another request. */
data class SavedTitle(val mediaType: String, val id: Int, val title: String, val posterPath: String?, val at: Long) {
    val key: String get() = "$mediaType-$id"
    fun toItem() = TmdbItem(id = id, mediaType = mediaType, title = title, posterPath = posterPath)
}

/**
 * Personal data kept only on this TV: the watchlist and where you are in what you've watched
 * (which drives Continue watching and "Top picks for you"). Each record is one tab-separated
 * string in a string set.
 */
class LibraryRepository(private val store: DataStore<Preferences>) {
    private val progressKey = stringSetPreferencesKey("progress")
    private val watchlistKey = stringSetPreferencesKey("watchlist")
    private val historyKey = stringSetPreferencesKey("history")
    private val startedKey = stringSetPreferencesKey("started")

    // ---- Resume points ----

    /** Newest first. Records from older versions (classics, other ids) are skipped. */
    val progress: Flow<List<WatchProgress>> = store.data.map { p ->
        p[progressKey].orEmpty().mapNotNull(::decodeProgress)
            .filter { (it.mediaType == "movie" || it.mediaType == "tv") && it.tmdbId != null }
            .sortedByDescending { it.updatedAt }
    }

    /** Saves where playback is; keeps the 60 most recent titles. */
    suspend fun saveProgress(p: WatchProgress) = edit(progressKey) { set ->
        val rest = set.filterNot { it.startsWith("${p.id}\t") }
        val line = listOf(p.id, p.positionMs, p.durationMs, clean(p.title), p.updatedAt, "", p.season ?: "", p.episode ?: "").joinToString("\t")
        (rest + line).mapNotNull { raw -> decodeProgress(raw)?.let { it to raw } }
            .sortedByDescending { it.first.updatedAt }.take(60).map { it.second }.toSet()
    }

    /** Removes a title's resume point (e.g. "Remove from Continue watching"). */
    suspend fun removeProgress(id: String) = edit(progressKey) { set -> set.filterNot { it.startsWith("$id\t") }.toSet() }

    // ---- Watchlist ----

    val watchlist: Flow<List<SavedTitle>> = store.data.map { p ->
        p[watchlistKey].orEmpty().mapNotNull(::decodeTitle).sortedByDescending { it.at }
    }

    suspend fun setOnWatchlist(item: SavedTitle, on: Boolean) = edit(watchlistKey) { set ->
        val rest = set.filterNot { decodeTitle(it)?.key == item.key }.toSet()
        if (on) rest + encodeTitle(item) else rest
    }

    /**
     * Data older versions kept that isn't used anymore (opened-title history, titles started in
     * streaming apps). Cleared once at start-up.
     */
    suspend fun clearOldData() = store.edit {
        it.remove(historyKey)
        it.remove(startedKey)
    }

    // ---- helpers ----

    private suspend fun edit(key: Preferences.Key<Set<String>>, change: (Set<String>) -> Set<String>) {
        store.edit { it[key] = change(it[key].orEmpty()) }
    }

    private fun clean(s: String) = s.replace("\t", " ").replace("\n", " ")

    private fun encodeTitle(t: SavedTitle) =
        listOf(t.mediaType, t.id, clean(t.title), t.posterPath.orEmpty(), t.at).joinToString("\t")

    private fun decodeTitle(raw: String): SavedTitle? {
        val p = raw.split("\t")
        if (p.size < 5) return null
        return SavedTitle(p[0], p[1].toIntOrNull() ?: return null, p[2], p[3].ifBlank { null }, p[4].toLongOrNull() ?: 0)
    }

    // id, position, duration, title, updatedAt, (unused, was year), season, episode
    private fun decodeProgress(raw: String): WatchProgress? {
        val p = raw.split("\t")
        if (p.size < 5) return null
        return WatchProgress(
            id = p[0],
            title = p[3],
            positionMs = p[1].toLongOrNull() ?: return null,
            durationMs = p[2].toLongOrNull() ?: 0,
            updatedAt = p[4].toLongOrNull() ?: 0,
            season = p.getOrNull(6)?.toIntOrNull(),
            episode = p.getOrNull(7)?.toIntOrNull(),
        )
    }
}
