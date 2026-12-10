package com.grant.freestreaminghub.data

import com.grant.freestreaminghub.BuildConfig
import com.grant.freestreaminghub.HubApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/** A movie, or one episode of a show, to find a stream for. */
data class StreamTarget(val mediaType: String, val tmdbId: Int, val season: Int? = null, val episode: Int? = null) {
    val isTv: Boolean get() = mediaType == "tv"
    /** "movie-5255" / "tv-1399": the resume-point id. */
    val key: String get() = "$mediaType-$tmdbId"

    // The player page for this title (on the player's own site), and the stream site's watch page.
    internal val embedPath: String get() = if (isTv) "tv/$tmdbId/$season/$episode" else "movie/$tmdbId"
    internal val sitePath: String get() = if (isTv) "watch/tv/$tmdbId?season=$season&episode=$episode" else "watch/movie/$tmdbId"
}

/**
 * What the hidden browser caught on a player page: the player's data (JSON text, with the list
 * of video links) and the address of the frame it came from (whose site the links need as Referer).
 */
data class PageCatch(val json: String, val frameOrigin: String)

/** One picture quality of a stream; [height] is 1080 for 1080p (0 when the player didn't say). */
data class StreamSource(val height: Int, val url: String) {
    val label: String get() = qualityLabel(height)
}

fun qualityLabel(height: Int): String = when {
    height >= 2160 -> "4K"
    height >= 1080 -> "1080p HD"
    height >= 720 -> "720p HD"
    height > 0 -> "${height}p"
    else -> "Auto"
}

/** A title's stream: every quality (best first), the Referer its server wants, and preview thumbnails. */
data class FoundStream(
    val sources: List<StreamSource>,
    val referer: String,
    /** A WebVTT file of preview images (sprite sheets), for the timeline; null if none. */
    val thumbnails: String?,
    val foundAt: Long,
) {
    /** The quality the viewer asked for, or the best one below it (or the lowest there is). */
    fun pick(want: VideoQuality): StreamSource =
        sources.firstOrNull { it.height in 1..want.height } ?: sources.last()

    /** The next quality down from [current], to try when one fails. */
    fun below(current: StreamSource): StreamSource? = sources.getOrNull(sources.indexOf(current) + 1)
}

/**
 * Finds a title's video on the stream site (STREAM_SITE_URL), right when Play is pressed:
 *
 * 1. Opens the site's player page for the title in a hidden browser (StreamPage: a WebView on
 *    the TV), with images, fonts and video downloads blocked so it's quick.
 * 2. The player fetches its list of video links (encrypted) and decrypts it with JSON.parse;
 *    a small script added to the page catches the result.
 * 3. The first time, it goes through the stream site's own watch page and learns where its
 *    player lives; after that it opens the player directly (about 1.5 s).
 *
 * Links stay valid about 6 hours, so a find is reused for 4 hours (e.g. Resume, or the next
 * episode found a few minutes early).
 */
object Streams {
    private const val REUSE_MS = 4 * 3600_000L
    private val cache = ConcurrentHashMap<StreamTarget, FoundStream>()
    private val json = Json { ignoreUnknownKeys = true }
    // One hidden browser at a time.
    private val lock = Mutex()

    /** False when local.properties has no STREAM_FEED_URL (Play then explains that). */
    val configured: Boolean get() = BuildConfig.STREAM_SITE_URL.startsWith("http")

    fun cached(target: StreamTarget): FoundStream? =
        cache[target]?.takeIf { System.currentTimeMillis() - it.foundAt < REUSE_MS }

    /** The stream for [target], or null if the site doesn't have it (or didn't answer). */
    suspend fun find(target: StreamTarget, fresh: Boolean = false): FoundStream? {
        if (!configured) return null
        if (!fresh) cached(target)?.let { return it }
        return lock.withLock {
            if (!fresh) cached(target)?.let { return@withLock it }
            val site = BuildConfig.STREAM_SITE_URL
            val known = HubApp.settings.embedOrigin.first()
            // Straight to the player when we know where it is.
            var caught = known?.let { StreamPage.capture("$it/${target.embedPath}?autoplay=true", 12_000) }
            if (caught == null) {
                // The site's watch page, which has the player inside it (slower: a full page).
                caught = StreamPage.capture("$site/${target.sitePath}", 25_000) ?: return@withLock null
                val siteOrigin = origin(site)
                if (caught.frameOrigin != siteOrigin && caught.frameOrigin.startsWith("http")) {
                    HubApp.settings.setEmbedOrigin(caught.frameOrigin)
                }
            }
            parse(caught)?.also { cache[target] = it }
        }
    }

    /** Forgets a find (its links stopped working). */
    fun forget(target: StreamTarget) {
        cache.remove(target)
    }

    internal fun parse(c: PageCatch): FoundStream? {
        val root = runCatching { json.parseToJsonElement(c.json) as? JsonObject }.getOrNull() ?: return null
        val base = c.frameOrigin.trimEnd('/') + "/"
        val sources = (root["sources"] as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val url = (o["url"] as? JsonPrimitive)?.contentOrNull ?: (o["file"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val q = (o["quality"] as? JsonPrimitive)?.contentOrNull ?: (o["label"] as? JsonPrimitive)?.contentOrNull ?: ""
            StreamSource(Regex("\\d{3,4}").find(q)?.value?.toIntOrNull() ?: 0, resolve(base, url))
        }.distinctBy { it.url }.sortedByDescending { it.height }
        if (sources.isEmpty()) return null
        val thumbs = (root["thumbnail"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { resolve(base, it) }
        return FoundStream(sources, referer = base, thumbnails = thumbs, foundAt = System.currentTimeMillis())
    }

    private fun resolve(base: String, url: String) = runCatching { URI(base).resolve(url).toString() }.getOrDefault(url)

    private fun origin(url: String) = runCatching { URI(url).let { "${it.scheme}://${it.host}" } }.getOrDefault(url)
}
