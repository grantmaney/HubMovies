package com.grant.freestreaminghub.data

import com.grant.freestreaminghub.HubApp
import java.io.File
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Today's Top 10 movies and shows in the US, from JustWatch's US popularity chart (what people in
 * the US are looking at across all streaming services, updated daily; free, no key). JustWatch
 * gives TMDB ids, so posters and details come from TMDB. Saved for the day, so it's fetched
 * once a day at most.
 */
object TopTen {
    enum class Kind(val jw: String, val tmdb: String) { Movies("MOVIE", "movie"), Shows("SHOW", "tv") }

    // Its own client, with no keys (nothing of ours goes to JustWatch).
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load(kind: Kind): List<TmdbItem> = withContext(Dispatchers.IO) {
        val file = File(HubApp.cacheDir, "top10/${kind.name}-${LocalDate.now()}.json")
        runCatching { json.decodeFromString(ListSerializer(TmdbItem.serializer()), file.readText()) }
            .getOrNull()?.takeIf { it.size >= 5 }?.let { return@withContext it }
        val ids = chart(kind)
        val items = coroutineScope {
            ids.map { id ->
                async {
                    runCatching {
                        val d = if (kind == Kind.Shows) TmdbClient.api.tvDetail(id, "") else TmdbClient.api.movieDetail(id, "")
                        TmdbItem(
                            id = id, mediaType = kind.tmdb, title = d.title, name = d.name, overview = d.overview,
                            posterPath = d.posterPath, backdropPath = d.backdropPath,
                            releaseDate = d.releaseDate, firstAirDate = d.firstAirDate, voteAverage = d.voteAverage,
                        )
                    }.getOrNull()
                }
            }.awaitAll().filterNotNull().filter { it.posterPath != null }.take(10)
        }
        if (items.size >= 5) {
            file.parentFile?.mkdirs()
            // Older days' lists aren't needed any more.
            file.parentFile?.listFiles()?.filter { it.name.startsWith(kind.name) && it != file }?.forEach { it.delete() }
            file.writeText(json.encodeToString(ListSerializer(TmdbItem.serializer()), items))
        }
        items
    }

    /** TMDB ids of the top titles, best first (a few spare in case one has no TMDB page). */
    private fun chart(kind: Kind): List<Int> {
        val query = "query P(\$country: Country!, \$first: Int!, \$filter: TitleFilter, \$sortBy: PopularTitlesSorting!) " +
            "{ popularTitles(country: \$country, first: \$first, filter: \$filter, sortBy: \$sortBy) " +
            "{ edges { node { content(country: \$country, language: \"en\") { externalIds { tmdbId } } } } } }"
        val body = JsonObject(
            mapOf(
                "query" to kotlinx.serialization.json.JsonPrimitive(query),
                "variables" to json.parseToJsonElement(
                    """{"country":"US","first":14,"sortBy":"POPULAR","filter":{"objectTypes":["${kind.jw}"]}}""",
                ),
            ),
        ).toString()
        val req = Request.Builder()
            .url("https://apis.justwatch.com/graphql")
            .header("User-Agent", BROWSER_UA)
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        val text = http.newCall(req).execute().use { r -> if (r.isSuccessful) r.body.string() else error("JustWatch ${r.code}") }
        return json.parseToJsonElement(text).jsonObject["data"]!!.jsonObject["popularTitles"]!!.jsonObject["edges"]!!.jsonArray
            .mapNotNull { e ->
                e.jsonObject["node"]?.jsonObject?.get("content")?.jsonObject?.get("externalIds")?.jsonObject
                    ?.get("tmdbId")?.jsonPrimitive?.content?.toIntOrNull()
            }
            .distinct()
    }
}
