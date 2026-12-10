package com.grant.freestreaminghub.data

import java.time.LocalDate
import kotlin.math.ln

/**
 * How popular a title is likely to be with US viewers right now. TMDB's popularity counts the
 * whole world (and is noisy: a 1999 Finnish show can outscore a current Hulu hit), so it's adjusted:
 *  - made in English, from the US: a boost (English from elsewhere: a smaller one);
 *    not in English: a penalty, smaller for worldwide hits with thousands of ratings
 *  - new: a boost (brand-new shows have few ratings yet)
 *  - number of ratings counts a little (long-term popularity)
 * Scores only compare with each other; log scales keep one huge number from swamping the rest.
 */
object UsPopularity {
    fun score(t: TmdbItem, today: LocalDate = LocalDate.now()): Double {
        var s = ln(1 + t.popularity) + 0.25 * ln(1.0 + t.voteCount)
        s += when {
            t.originalLanguage == null -> 0.0
            // Fewer points off for worldwide hits with thousands of ratings (Squid Game is big here too).
            t.originalLanguage != "en" -> -2.5 + minOf(2.0, 0.8 * ln(1.0 + t.voteCount / 500.0))
            t.originCountry.isEmpty() || "US" in t.originCountry -> 1.0
            else -> 0.6
        }
        val year = (t.releaseDate ?: t.firstAirDate)?.take(4)?.toIntOrNull()
        if (year != null) {
            val age = today.year - year
            s += when {
                age <= 1 -> 1.2
                age <= 3 -> 0.8
                age <= 10 -> 0.3
                age > 30 -> -0.3
                else -> 0.0
            }
        }
        return s
    }
}
