package com.grant.freestreaminghub.ui.search

import com.grant.freestreaminghub.data.TmdbItem
import org.junit.Assert.assertEquals
import org.junit.Test

/** Search order: popular with US viewers first (numbers taken from real TMDB results, 2026-12-10). */
class SearchRankTest {
    private fun tv(id: Int, name: String, pop: Double, votes: Int, lang: String, country: String, date: String) =
        TmdbItem(id, "tv", name = name, posterPath = "/p.jpg", popularity = pop, voteCount = votes,
            originalLanguage = lang, originCountry = listOf(country), firstAirDate = date)

    @Test
    fun usHitsBeatForeignNoise() {
        val items = listOf(
            tv(1, "Secret Lives", 130.4, 24, "fi", "FI", "1999-01-25"),
            tv(2, "The Secret Lives of Mormon Wives", 11.7, 41, "en", "US", "2024-09-06"),
            tv(3, "The Secret Lives of Mormon Wives: Orange County", 3.3, 3, "en", "US", "2026-11-12"),
            tv(4, "Secret Lives", 2.9, 0, "en", "GB", "1995-02-23"),
        )
        assertEquals(listOf(2, 3), rankSearch("secret lives", items).take(2).map { it.id })
    }

    @Test
    fun worldwideHitsStayOnTop() {
        val items = listOf(
            tv(1, "Squidbillies", 35.6, 91, "en", "US", "2005-10-16"),
            tv(2, "Squid Game", 69.5, 18015, "ko", "KR", "2021-09-17"),
        )
        assertEquals(2, rankSearch("squid", items).first().id)
    }
}
