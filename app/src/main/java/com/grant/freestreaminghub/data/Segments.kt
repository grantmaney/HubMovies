package com.grant.freestreaminghub.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** A stretch of an episode, in milliseconds ([endMs] null = to the end). */
data class Span(val startMs: Long, val endMs: Long?) {
    fun contains(t: Long) = t >= startMs && (endMs == null || t < endMs)
}

/** Where an episode's intro, recap and credits are, as far as anyone has marked them. */
data class EpisodeSegments(val intro: Span? = null, val recap: Span? = null, val credits: Span? = null)

/**
 * Intro, recap and credits times for TV episodes, from two free community databases (no keys):
 * TheIntroDB (by TMDB id) and IntroDB (by IMDb id). The first answer for each part wins. Episodes
 * nobody has marked get nothing, and the player then offers Next episode near the end instead.
 */
object Segments {
    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = HashMap<String, EpisodeSegments>()

    suspend fun load(tmdbId: Int, imdbId: String?, season: Int, episode: Int): EpisodeSegments = withContext(Dispatchers.IO) {
        val key = "$tmdbId-$season-$episode"
        synchronized(cache) { cache[key] }?.let { return@withContext it }
        val result = coroutineScope {
            val a = async { runCatching { theIntroDb(tmdbId, season, episode) }.getOrNull() }
            val b = async { imdbId?.let { runCatching { introDb(it, season, episode) }.getOrNull() } }
            val x = a.await() ?: EpisodeSegments()
            val y = b.await() ?: EpisodeSegments()
            EpisodeSegments(intro = x.intro ?: y.intro, recap = x.recap ?: y.recap, credits = x.credits ?: y.credits)
        }
        synchronized(cache) { cache[key] = result }
        result
    }

    // {"intro":[{"start_ms":5008,"end_ms":106018}],"recap":[...],"credits":[{"start_ms":3251127,"end_ms":null}]}
    private fun theIntroDb(tmdbId: Int, season: Int, episode: Int): EpisodeSegments? {
        val o = get("https://api.theintrodb.org/v2/media?tmdb_id=$tmdbId&season=$season&episode=$episode") ?: return null
        fun span(name: String) = (o[name] as? JsonArray)?.firstOrNull()?.let { spanOf(it, "start_ms", "end_ms") }
        return EpisodeSegments(span("intro"), span("recap"), span("credits"))
    }

    // {"intro":{"start_ms":6000,"end_ms":105000,...},"recap":null,"outro":{...}}
    private fun introDb(imdbId: String, season: Int, episode: Int): EpisodeSegments? {
        val o = get("https://api.introdb.app/segments?imdb_id=$imdbId&season=$season&episode=$episode") ?: return null
        fun span(name: String) = o[name]?.let { spanOf(it, "start_ms", "end_ms") }
        return EpisodeSegments(span("intro"), span("recap"), span("outro"))
    }

    private fun spanOf(el: JsonElement, start: String, end: String): Span? {
        val o = el as? JsonObject ?: return null
        val s = (o[start] as? JsonPrimitive)?.longOrNull ?: return null
        val e = (o[end] as? JsonPrimitive)?.longOrNull
        if (e != null && e <= s) return null
        return Span(s, e)
    }

    private fun get(url: String): JsonObject? {
        val req = Request.Builder().url(url).header("User-Agent", "HubMovies/1.0").header("Accept", "application/json").build()
        return http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) null else runCatching { json.parseToJsonElement(r.body.string()) as? JsonObject }.getOrNull()
        }
    }
}
