package com.grant.freestreaminghub.ui.home

import com.grant.freestreaminghub.data.SavedTitle
import com.grant.freestreaminghub.data.TmdbClient
import com.grant.freestreaminghub.data.TmdbItem
import com.grant.freestreaminghub.data.WatchProgress
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Saved titles only keep a name (and maybe a poster). This fills in the rest (backdrop, year,
 * rating, description) for heroes and wide cards, once per title per session, all at once.
 */
internal object TitleDetails {
    private val details = ConcurrentHashMap<String, TmdbItem>()

    suspend fun full(titles: List<SavedTitle>): List<TmdbItem> = coroutineScope {
        titles.map { t ->
            async {
                details[t.key] ?: runCatching {
                    val d = if (t.mediaType == "tv") TmdbClient.api.tvDetail(t.id, "") else TmdbClient.api.movieDetail(t.id, "")
                    TmdbItem(
                        id = t.id, mediaType = t.mediaType, title = t.title,
                        posterPath = t.posterPath ?: d.posterPath, backdropPath = d.backdropPath, overview = d.overview,
                        releaseDate = d.releaseDate, firstAirDate = d.firstAirDate, voteAverage = d.voteAverage,
                    )
                }.getOrNull()?.also { details[t.key] = it } ?: t.toItem()
            }
        }.awaitAll()
    }
}

/** The saved title a progress entry belongs to (null for entries without a TMDB id). */
internal fun WatchProgress.savedTitle(): SavedTitle? {
    val id = tmdbId ?: return null
    return SavedTitle(mediaType, id, title, null, updatedAt)
}
