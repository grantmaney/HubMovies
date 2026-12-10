package com.grant.freestreaminghub.data

import com.grant.freestreaminghub.HubApp
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A video link the PC's scraper (scripts/movie_scraper.py) found for a title. [referer] must be
 * sent with the playlist request (its server refuses requests without it). [expires] is when the
 * link stops working (seconds since 1970), about 6 hours after the scrape.
 */
@Serializable
data class ScrapedStream(
    val title: String,
    val year: String? = null,
    val url: String,
    val referer: String = "",
    val expires: Long? = null,
    val quality: String? = null,
)

@Serializable
private data class ScrapedFile(val streams: Map<String, ScrapedStream> = emptyMap())

/** Reads streams.json, which the scraper writes into the app's data folder. */
object ScrapedStreams {
    private val json = Json { ignoreUnknownKeys = true }

    private val file: File get() = File(HubApp.dataDir, "streams.json")

    /** A working link for [key] ("movie-5255"), or null. Reads the file each time (it's small). Call off the main thread. */
    fun find(key: String): ScrapedStream? {
        val all = runCatching { json.decodeFromString<ScrapedFile>(file.readText()).streams }.getOrNull() ?: return null
        val s = all[key] ?: return null
        // A minute of slack so the link doesn't run out while the player opens.
        val alive = s.expires == null || s.expires * 1000 > System.currentTimeMillis() + 60_000
        return s.takeIf { alive }
    }
}
