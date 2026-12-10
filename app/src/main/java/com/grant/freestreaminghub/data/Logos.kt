package com.grant.freestreaminghub.data

import java.util.concurrent.ConcurrentHashMap

/**
 * Title logos (the name in the film's own lettering, as on its poster) for heroes and title
 * pages. Remembered for the session; "" means "has none" so it isn't asked for again.
 */
object Logos {
    private val cache = ConcurrentHashMap<String, String>()

    /** The logo's image URL, or null (then the title is set in the display font). */
    suspend fun get(mediaType: String, id: Int): String? {
        val key = "$mediaType-$id"
        cache[key]?.let { return it.ifEmpty { null } }
        val url = runCatching {
            val logos = TmdbClient.api.images(if (mediaType == "tv") "tv" else "movie", id).logos
            // English first, then best rated; very tall logos look odd in a wide hero.
            logos.filter { it.aspectRatio >= 1.2 }
                .sortedWith(compareBy<TmdbImageFile> { it.language != "en" }.thenByDescending { it.voteAverage })
                .firstOrNull()?.let { TmdbImages.titleLogo(it.filePath) }
        }.getOrElse { return null } // Network trouble: try again next time.
        cache[key] = url ?: ""
        return url
    }
}
