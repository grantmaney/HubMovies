package com.grant.freestreaminghub.data

import com.grant.freestreaminghub.HubApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/** One caption: shown from [startMs] to [endMs]. */
data class Cue(val startMs: Long, val endMs: Long, val lines: List<String>)

/** A whole subtitle file, ready to look up by time. [tag] names the file (for its saved timing). */
class SubtitleTrack(val cues: List<Cue>, val tag: String = "") {
    /** The lines to show at [positionMs] (empty = none). Binary search: cues are in time order. */
    fun at(positionMs: Long): List<String> {
        var lo = 0
        var hi = cues.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val c = cues[mid]
            when {
                positionMs < c.startMs -> hi = mid - 1
                positionMs >= c.endMs -> lo = mid + 1
                else -> return c.lines
            }
        }
        return emptyList()
    }
}

/**
 * English subtitles from OpenSubtitles' free public API (no account or key; it asks only for a
 * client name). Looked up by the IMDb id TMDB gives (the show's id plus season/episode for TV).
 * The most downloaded file whose length fits the title wins; files are cached on disk.
 * The app draws the captions itself, so timing can be nudged in the player.
 */
object Subtitles {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Result(
        @SerialName("SubFormat") val format: String = "",
        @SerialName("SubDownloadLink") val link: String = "",
        @SerialName("SubEncoding") val encoding: String? = null,
        @SerialName("SubHearingImpaired") val hearingImpaired: String = "0",
        @SerialName("SubDownloadsCnt") val downloads: String = "0",
        @SerialName("SubLastTS") val lastTs: String = "",
    )

    /**
     * Subtitles for a movie or episode, or null if none were found.
     * [cc] prefers files with sound descriptions ("[door slams]"); [runtimeMin] skips files that
     * clearly belong to a different cut.
     */
    suspend fun load(imdbId: String, season: Int?, episode: Int?, cc: Boolean, runtimeMin: Int?): SubtitleTrack? = withContext(Dispatchers.IO) {
        val digits = imdbId.removePrefix("tt").trimStart('0').ifEmpty { return@withContext null }
        val tag = listOfNotNull(digits, season?.let { "s$it" }, episode?.let { "e$it" }, if (cc) "cc" else "en").joinToString("-")
        val cacheFile = File(HubApp.cacheDir, "subs/$tag.srt")
        if (cacheFile.exists() && cacheFile.length() > 0) return@withContext SubtitleTrack(parseSrt(cacheFile.readText()).cues, tag)
        runCatching {
            val path = if (season != null && episode != null) "episode-$episode/imdbid-$digits/season-$season" else "imdbid-$digits"
            val results = get("https://rest.opensubtitles.org/search/$path/sublanguageid-eng")?.let {
                json.decodeFromString<List<Result>>(String(it))
            }.orEmpty().filter { it.format.equals("srt", true) && it.link.isNotBlank() }
            val fits = results.filter { r -> runtimeMin == null || runtimeMin <= 0 || lengthFits(r.lastTs, runtimeMin) }.ifEmpty { results }
            val ranked = fits.sortedWith(
                compareBy<Result> { (it.hearingImpaired == "1") != cc }.thenByDescending { it.downloads.toLongOrNull() ?: 0 },
            )
            for (r in ranked.take(3)) {
                val raw = get(r.link) ?: continue
                val bytes = runCatching { GZIPInputStream(raw.inputStream()).readBytes() }.getOrDefault(raw)
                val text = String(bytes, charset(r.encoding))
                val track = parseSrt(text)
                if (track.cues.size < 20) continue
                cacheFile.parentFile?.mkdirs()
                cacheFile.writeText(toSrt(track))
                return@withContext SubtitleTrack(track.cues, tag)
            }
            null
        }.getOrNull()
    }

    /** The timing auto-sync found for a subtitle file last time (so Resume starts in sync). */
    fun savedSync(tag: String): SyncFit? = runCatching {
        val (o, k) = File(HubApp.cacheDir, "subs/$tag.sync").readText().trim().split(" ")
        SyncFit(o.toLong(), k.toDouble(), 0.0, 0.0)
    }.getOrNull()

    fun saveSync(tag: String, fit: SyncFit) {
        runCatching { File(HubApp.cacheDir, "subs/$tag.sync").writeText("${fit.offsetMs} ${fit.scale}") }
    }

    private fun charset(name: String?): Charset =
        runCatching { Charset.forName(if (name.isNullOrBlank()) "UTF-8" else name) }.getOrDefault(Charsets.UTF_8)

    /** The last caption should land near the end: between 60% and 110% of the runtime. */
    private fun lengthFits(lastTs: String, runtimeMin: Int): Boolean {
        val p = lastTs.split(":").mapNotNull { it.trim().toIntOrNull() }
        if (p.size != 3) return true
        val min = p[0] * 60 + p[1] + p[2] / 60.0
        return min in runtimeMin * 0.6..runtimeMin * 1.1
    }

    private fun get(url: String): ByteArray? {
        val req = Request.Builder().url(url)
            .header("User-Agent", "TemporaryUserAgent")
            .header("X-User-Agent", "TemporaryUserAgent")
            .build()
        return http.newCall(req).execute().use { r -> if (r.isSuccessful) r.body.bytes() else null }
    }

    private val time = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""")
    // Lines the uploaders add that aren't part of the film.
    private val ads = Regex("""opensubtitles|osdb\.link|subtitles by|synced (and|&) corrected|advertise your product|become vip|www\.|\.com\b|\.org\b""", RegexOption.IGNORE_CASE)
    private val tags = Regex("""<[^>]+>|\{\\[^}]*\}""")

    /** Reads an .srt file: numbered blocks of "start --> end" then text lines. */
    fun parseSrt(text: String): SubtitleTrack {
        val cues = ArrayList<Cue>()
        text.replace("\r", "").replace("﻿", "").split(Regex("\n\\s*\n")).forEach { block ->
            val lines = block.trim().lines()
            val ti = lines.indexOfFirst { "-->" in it }
            if (ti < 0) return@forEach
            val (a, b) = lines[ti].split("-->").map { it.trim() }.takeIf { it.size == 2 } ?: return@forEach
            val start = ms(a) ?: return@forEach
            val end = ms(b) ?: return@forEach
            val body = lines.drop(ti + 1).map { it.replace(tags, "").trim() }.filter { it.isNotEmpty() }
            if (body.isEmpty() || body.any { ads.containsMatchIn(it) }) return@forEach
            cues += Cue(start, end, body)
        }
        cues.sortBy { it.startMs }
        return SubtitleTrack(cues)
    }

    private fun ms(s: String): Long? {
        val m = time.find(s) ?: return null
        val (h, mi, se, f) = m.destructured
        return h.toLong() * 3_600_000 + mi.toLong() * 60_000 + se.toLong() * 1000 + f.padEnd(3, '0').toLong()
    }

    private fun toSrt(t: SubtitleTrack): String = buildString {
        fun fmt(ms: Long) = "%02d:%02d:%02d,%03d".format(ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
        t.cues.forEachIndexed { i, c ->
            append(i + 1).append('\n').append(fmt(c.startMs)).append(" --> ").append(fmt(c.endMs)).append('\n')
            c.lines.forEach { append(it).append('\n') }
            append('\n')
        }
    }
}
