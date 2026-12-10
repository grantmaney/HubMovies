package com.grant.freestreaminghub.data

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.QueryMap

/**
 * TMDB endpoints. Retrofit generates the implementation from these annotations.
 * `suspend` lets callers await the result from a coroutine without blocking a thread.
 */
interface TmdbApi {
    @GET("trending/all/week")
    suspend fun trending(): TmdbPage

    @GET("movie/popular")
    suspend fun popularMovies(@Query("page") page: Int = 1): TmdbPage

    @GET("tv/popular")
    suspend fun popularTv(@Query("page") page: Int = 1): TmdbPage

    /** {id} in the path is filled in from the `id` parameter. */
    // append_to_response bundles trailers, cast and "more like this" into the same request.
    // external_ids gives the IMDb id, which the subtitle and intro databases use.
    @GET("movie/{id}")
    suspend fun movieDetail(@Path("id") id: Int, @Query("append_to_response") extra: String = "videos,credits,recommendations,external_ids"): TmdbDetail

    @GET("tv/{id}")
    suspend fun tvDetail(@Path("id") id: Int, @Query("append_to_response") extra: String = "videos,aggregate_credits,recommendations,external_ids"): TmdbDetail

    /** One season of a show, with its episodes. */
    @GET("tv/{id}/season/{season}")
    suspend fun tvSeason(@Path("id") id: Int, @Path("season") season: Int): TmdbSeason

    /** "People who liked this also liked": TMDB's own recommendations for a title. */
    @GET("movie/{id}/recommendations")
    suspend fun movieRecommendations(@Path("id") id: Int): TmdbPage

    @GET("tv/{id}/recommendations")
    suspend fun tvRecommendations(@Path("id") id: Int): TmdbPage

    /** A title's artwork; used for its logo (the title drawn in its own lettering). */
    @GET("{type}/{id}/images")
    suspend fun images(@Path("type") type: String, @Path("id") id: Int, @Query("include_image_language") langs: String = "en,null"): TmdbImageSet

    /** Movie-only search; [year] narrows it. */
    @GET("search/movie")
    suspend fun searchMovie(@Query("query") query: String, @Query("year") year: String? = null): TmdbPage

    /** Searches movies, TV, and people at once. Retrofit URL-encodes the query text. */
    @GET("search/multi")
    suspend fun searchMulti(
        @Query("query") query: String,
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("page") page: Int = 1,
    ): TmdbPage

    /**
     * Filtered browsing ("discover"). Filters go in as query parameters, e.g.
     * with_genres=35, sort_by=popularity.desc. See DiscoverFilters.
     */
    @GET("discover/movie")
    suspend fun discoverMovies(@QueryMap params: Map<String, String>): TmdbPage

    @GET("discover/tv")
    suspend fun discoverTv(@QueryMap params: Map<String, String>): TmdbPage
}
