package com.grant.freestreaminghub.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.concurrent.TimeUnit

/** One preview picture: part of a sprite sheet image ([x], [y], [w], [h] in its pixels). */
data class Thumb(val startMs: Long, val endMs: Long, val image: String, val x: Int, val y: Int, val w: Int, val h: Int)

/** The preview pictures for a stream's timeline (one every ~10 s), found by time. */
class ThumbTrack(private val thumbs: List<Thumb>) {
    fun at(ms: Long): Thumb? {
        if (thumbs.isEmpty()) return null
        var lo = 0
        var hi = thumbs.lastIndex
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (thumbs[mid].startMs <= ms) lo = mid else hi = mid - 1
        }
        return thumbs[lo]
    }
    val images: List<String> get() = thumbs.map { it.image }.distinct()
}

/** Reads the stream's WebVTT preview file ("…/thumbs.vtt": time ranges pointing into sprite sheets). */
object Thumbnails {
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
    private val range = Regex("""([\d:.]+)\s*-->\s*([\d:.]+)""")

    suspend fun load(vttUrl: String, referer: String): ThumbTrack? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(vttUrl)
                .header("Referer", referer)
                .header("User-Agent", BROWSER_UA)
                .build()
            val text = http.newCall(req).execute().use { if (it.isSuccessful) it.body.string() else null } ?: return@runCatching null
            parse(text, vttUrl)
        }.getOrNull()
    }

    fun parse(text: String, vttUrl: String): ThumbTrack? {
        // Image paths in the file are relative to the folder the stream lives in.
        val base = URI(vttUrl.substringBefore('?')).resolve("..")
        val out = ArrayList<Thumb>()
        val lines = text.replace("\r", "").lines()
        var i = 0
        while (i < lines.size) {
            val m = range.find(lines[i])
            if (m != null && i + 1 < lines.size) {
                val target = lines[i + 1].trim()
                val img = target.substringBefore("#xywh=")
                val xywh = target.substringAfter("#xywh=", "").split(",").mapNotNull { it.trim().toIntOrNull() }
                if (img.isNotEmpty() && xywh.size == 4) {
                    val url = if (img.startsWith("http")) img else base.resolve(img).toString()
                    out += Thumb(ms(m.groupValues[1]), ms(m.groupValues[2]), url, xywh[0], xywh[1], xywh[2], xywh[3])
                }
                i += 2
            } else {
                i++
            }
        }
        return if (out.isEmpty()) null else ThumbTrack(out.sortedBy { it.startMs })
    }

    private fun ms(s: String): Long {
        val p = s.split(":")
        val sec = p.last().toDoubleOrNull() ?: 0.0
        val min = p.getOrNull(p.size - 2)?.toLongOrNull() ?: 0
        val hr = if (p.size >= 3) p[0].toLongOrNull() ?: 0 else 0
        return hr * 3_600_000 + min * 60_000 + (sec * 1000).toLong()
    }
}

/** The User-Agent sent with stream requests (the video servers refuse unknown clients). */
const val BROWSER_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"
