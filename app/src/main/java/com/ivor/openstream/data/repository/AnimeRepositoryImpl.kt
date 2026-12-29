package com.ivor.openstream.data.repository

import android.content.SharedPreferences
import android.content.res.Resources
import com.ivor.openstream.data.remote.TmdbApi
import com.ivor.openstream.data.remote.model.AnimeDetailsDto
import com.ivor.openstream.data.remote.model.AnimeDto
import com.ivor.openstream.data.remote.model.SeasonDetailsDto
import com.ivor.openstream.data.settings.AppSettingsStore
import com.ivor.openstream.domain.repository.AnimeRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.ivor.openstream.domain.model.AnimeCatalog
import com.ivor.openstream.domain.model.BrowseGenre
import com.ivor.openstream.domain.model.GenreShelf
import com.ivor.openstream.domain.model.StreamingService
import com.ivor.openstream.di.NetworkModule
import kotlinx.coroutines.awaitAll
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Named

class AnimeRepositoryImpl @Inject constructor(
    private val api: TmdbApi,
    /** Checks with TMDB before answering; for pull to refresh. */
    @Named(NetworkModule.FRESH_TMDB) private val freshApi: TmdbApi,
    private val sharedPreferences: SharedPreferences,
    private val json: Json,
    private val kids: KidsContentFilter,
    private val appSettings: AppSettingsStore
) : AnimeRepository {

    private val HISTORY_KEY = "watch_history_list"

    /** Home's lists as last built, filtered for the profile; the HTTP cache keeps the raw answers on disk. */
    private val catalogCache = ConcurrentHashMap<String, CachedCatalog>()

    override suspend fun getPopularAnime(page: Int): Result<List<AnimeDto>> = runCatching {
        api.getPopularAnime(page = page).results
    }

    override suspend fun getTrendingAnime(timeWindow: String, page: Int): Result<List<AnimeDto>> = runCatching {
        api.getTrendingAnime(timeWindow, page).results
    }

    override suspend fun getTopRatedAnime(page: Int): Result<List<AnimeDto>> = runCatching {
        api.getTopRatedAnime(page).results
    }

    override suspend fun getAiringTodayAnime(page: Int): Result<List<AnimeDto>> = runCatching {
        api.getAiringTodayAnime(page).results
    }

    override suspend fun getCatalog(catalog: AnimeCatalog, forceRefresh: Boolean): Result<List<AnimeDto>> {
        // Kids profiles get their own filtered copy of each list.
        val key = catalogKey(catalog)
        val cached = catalogCache[key]
        val age = cached?.let { System.currentTimeMillis() - it.savedAt }
        if (!forceRefresh && age != null && age in 0L until CATALOG_TTL_MS) return Result.success(cached.items)
        return fetchCatalog(catalog, if (forceRefresh) freshApi else api)
            .onSuccess { items ->
                catalogCache[key] = CachedCatalog(System.currentTimeMillis(), items)
                // Lists used to be kept here; the HTTP cache holds them now.
                if (sharedPreferences.contains(key)) sharedPreferences.edit().remove(key).apply()
            }
            // Offline with nothing in the HTTP cache either: an older list beats an empty Home.
            .recoverCatching { error -> (cached ?: readLegacyCatalog(key))?.items ?: throw error }
    }

    /** A list saved by an older version, until the first successful load replaces it. */
    private fun readLegacyCatalog(key: String): CachedCatalog? = runCatching {
        sharedPreferences.getString(key, null)?.let { json.decodeFromString<CachedCatalog>(it) }
    }.getOrNull()

    override fun clearCachedCatalogs() = catalogCache.clear()

    private fun catalogKey(catalog: AnimeCatalog) =
        if (kids.isActive) "catalog_cache_kids_${catalog.name}" else "catalog_cache_${catalog.name}"

    private suspend fun fetchCatalog(catalog: AnimeCatalog, api: TmdbApi): Result<List<AnimeDto>> = runCatching {
        val anime = mapOf(
            "with_genres" to "$ANIMATION_GENRE",
            "with_original_language" to "ja",
            "include_adult" to "false"
        )
        val movieKids = kids.movieDiscoverParams()
        val tvKids = kids.tvDiscoverParams()
        val results = when (catalog) {
            AnimeCatalog.TRENDING -> api.getTrendingAll("week").results
                // The mixed feed also lists people.
                .filter { it.mediaType == "movie" || it.mediaType == "tv" }
            AnimeCatalog.NEW_EPISODES -> api.getOnTheAir().results
            AnimeCatalog.POPULAR_MOVIES -> api.discoverMovieWith(
                mapOf("sort_by" to "popularity.desc", "vote_count.gte" to "300", "include_adult" to "false") + movieKids
            ).results.map { it.copy(mediaType = "movie") }
            AnimeCatalog.POPULAR_SERIES -> api.discoverTvWith(
                mapOf("sort_by" to "popularity.desc", "vote_count.gte" to "200", "include_adult" to "false") + tvKids
            ).results.map { it.copy(mediaType = "tv") }
            AnimeCatalog.TOP_RATED_MOVIES -> api.discoverMovieWith(
                mapOf("sort_by" to "vote_average.desc", "vote_count.gte" to "3000", "include_adult" to "false") + movieKids
            ).results.map { it.copy(mediaType = "movie") }
            AnimeCatalog.TRENDING_ANIME -> coroutineScope {
                // TMDB's trending feed cannot be filtered server-side, so read a few pages and keep anime.
                (1..3).map { page -> async { api.getTrendingAnime("week", page).results } }
                    .awaitAll()
                    .flatten()
                    .filter { it.originalLanguage == "ja" && it.genreIds.orEmpty().contains(ANIMATION_GENRE) }
            }.ifEmpty { api.discoverTvWith(anime + ("sort_by" to "popularity.desc") + tvKids).results }
            AnimeCatalog.RECENT_ANIME_EPISODES -> {
                // Discover's air_date range matches any episode airing in it, so this is the
                // anime counterpart of "New episodes this week". Anime pages hold a lot of
                // long-dormant shows with a stray special; vote_count keeps the row to real ones.
                val today = java.time.LocalDate.now()
                api.discoverTvWith(
                    anime + mapOf(
                        "air_date.gte" to today.minusDays(RECENT_EPISODE_DAYS).toString(),
                        "air_date.lte" to today.toString(),
                        "sort_by" to "popularity.desc",
                        "vote_count.gte" to "10"
                    ) + tvKids
                ).results.map { it.copy(mediaType = "tv") }
            }
            AnimeCatalog.ANIME_MOVIES -> api.discoverMovieWith(
                anime + mapOf("sort_by" to "popularity.desc", "vote_count.gte" to "100") + movieKids
            ).results.map { it.copy(mediaType = "movie") }
        }
        val moviesPreFiltered = catalog == AnimeCatalog.POPULAR_MOVIES || catalog == AnimeCatalog.TOP_RATED_MOVIES ||
            catalog == AnimeCatalog.ANIME_MOVIES
        kids.filter(
            results.filter { it.posterPath != null }.distinctBy { "${it.mediaType}:${it.id}" },
            moviesPreFiltered = moviesPreFiltered
        )
    }

    override suspend fun getServiceCatalog(service: StreamingService, forceRefresh: Boolean): Result<List<AnimeDto>> {
        val region = watchRegion()
        val key = (if (kids.isActive) "service_kids_" else "service_") + "${service.name}_$region"
        val cached = catalogCache[key]
        if (!forceRefresh && cached != null && System.currentTimeMillis() - cached.savedAt in 0L until CATALOG_TTL_MS) {
            return Result.success(cached.items)
        }
        return fetchServiceCatalog(service, region, if (forceRefresh) freshApi else api)
            .onSuccess { items -> catalogCache[key] = CachedCatalog(System.currentTimeMillis(), items) }
            .recoverCatching { error -> cached?.items ?: throw error }
    }

    private suspend fun fetchServiceCatalog(
        service: StreamingService,
        region: String,
        api: TmdbApi
    ): Result<List<AnimeDto>> = runCatching {
        coroutineScope {
            val common = mapOf(
                "sort_by" to "popularity.desc",
                "include_adult" to "false",
                "watch_region" to region,
                // Pipe means "any of": the service's ids for every region.
                "with_watch_providers" to service.providerIds.joinToString("|"),
                // Included with the subscription, not rented or bought through the service.
                "with_watch_monetization_types" to "flatrate"
            )
            val movies = async {
                api.discoverMovieWith(common + ("vote_count.gte" to "50") + kids.movieDiscoverParams())
                    .results.map { it.copy(mediaType = "movie") }
            }
            val series = async {
                api.discoverTvWith(common + ("vote_count.gte" to "30") + kids.tvDiscoverParams())
                    .results.map { it.copy(mediaType = "tv") }
            }
            val combined = (movies.await() + series.await())
                .filter { it.posterPath != null }
                // Home's rows key their cards by TMDB id, which a movie and a show can share.
                .distinctBy { it.id }
                .sortedByDescending { it.popularity ?: 0.0 }
                .take(SERVICE_ROW_SIZE)
            kids.filter(combined, moviesPreFiltered = true)
        }
    }

    /** The device's country, not the app language's, for TMDB's `watch_region`; US when there is none. */
    private fun watchRegion(): String =
        Resources.getSystem().configuration.locales.get(0)?.country
            ?.takeIf { it.length == 2 && it.all(Char::isLetter) }
            ?.uppercase(Locale.ROOT)
            ?: DEFAULT_WATCH_REGION

    override suspend fun discoverByGenre(genre: BrowseGenre, page: Int): Result<List<AnimeDto>> = runCatching {
        coroutineScope {
            val common = mapOf("sort_by" to "popularity.desc", "include_adult" to "false", "page" to "$page") +
                if (genre.isAnime) mapOf("with_original_language" to "ja") else emptyMap()
            val movies = genre.movieGenreId?.let { id ->
                async {
                    api.discoverMovieWith(common + mapOf("with_genres" to "$id", "vote_count.gte" to "50") + kids.movieDiscoverParams())
                        .results.map { it.copy(mediaType = "movie") }
                }
            }
            val series = genre.tvGenreId?.let { id ->
                async {
                    api.discoverTvWith(common + mapOf("with_genres" to "$id", "vote_count.gte" to "30") + kids.tvDiscoverParams())
                        .results.map { it.copy(mediaType = "tv") }
                }
            }
            val combined = (movies?.await().orEmpty() + series?.await().orEmpty())
                .filter { it.posterPath != null }
                .sortedByDescending { it.popularity ?: 0.0 }
            kids.filter(combined, moviesPreFiltered = true)
        }
    }

    override suspend fun discoverShelf(shelf: GenreShelf): Result<List<AnimeDto>> = runCatching {
        fun filters(genres: String, votes: Int) = buildMap {
            put("sort_by", "popularity.desc")
            put("include_adult", "false")
            put("vote_count.gte", "$votes")
            if (genres.isNotEmpty()) put("with_genres", genres)
            shelf.keywords?.let { put("with_keywords", it) }
            putAll(shelf.filters)
        }
        coroutineScope {
            // A kids profile's own limits come last, so they win over the shelf's.
            val films = shelf.movieGenres?.let { genres ->
                async { api.discoverMovieWith(filters(genres, shelf.votes) + kids.movieDiscoverParams()).results.map { it.copy(mediaType = "movie") } }
            }
            val series = shelf.tvGenres?.let { genres ->
                async { api.discoverTvWith(filters(genres, shelf.votes / 3) + kids.tvDiscoverParams()).results.map { it.copy(mediaType = "tv") } }
            }
            val combined = (films?.await().orEmpty() + series?.await().orEmpty())
                .filter { it.posterPath != null }
                .sortedByDescending { it.popularity ?: 0.0 }
            kids.filter(combined, moviesPreFiltered = true)
        }
    }

    override suspend fun discoverByLength(mediaType: String, minutes: IntRange, anime: Boolean): Result<List<AnimeDto>> = runCatching {
        val isMovie = mediaType == "movie"
        val filters = mapOf(
            "sort_by" to "popularity.desc",
            "include_adult" to "false",
            "with_runtime.gte" to "${minutes.first}",
            "with_runtime.lte" to "${minutes.last}",
            // Fewer people vote on anime films, above all on short ones.
            "vote_count.gte" to if (isMovie && !anime) "100" else if (isMovie) "30" else "50"
        ) + if (anime) mapOf("with_genres" to "$ANIMATION_GENRE", "with_original_language" to "ja") else emptyMap()
        val found = if (isMovie) {
            api.discoverMovieWith(filters + kids.movieDiscoverParams()).results
        } else {
            api.discoverTvWith(filters + kids.tvDiscoverParams()).results
                .filterNot { show -> show.genreIds.orEmpty().any { it in NOT_FOR_AN_EVENING } }
        }
        kids.filter(found.filter { it.posterPath != null }.map { it.copy(mediaType = mediaType) }, moviesPreFiltered = true)
    }

    override suspend fun getShortDetails(id: Int, mediaType: String): Result<AnimeDetailsDto> = runCatching {
        if (mediaType == "movie") api.getMovieDetails(id, appendToResponse = null) else api.getAnimeDetails(id, appendToResponse = null)
    }

    override suspend fun searchAnime(
        query: String,
        page: Int,
        mediaType: String,
        sortBy: String
    ): Result<List<AnimeDto>> = runCatching {
        require(query.isNotBlank()) { "Search query cannot be blank" }

        val (tvShows, movies) = coroutineScope {
            when (mediaType) {
                "tv" -> api.searchTv(query.trim(), page).results to emptyList()
                "movie" -> emptyList<AnimeDto>() to api.searchMovie(query.trim(), page).results
                else -> {
                    val tvRequest = async { api.searchTv(query.trim(), page).results }
                    val movieRequest = async { api.searchMovie(query.trim(), page).results }
                    tvRequest.await() to movieRequest.await()
                }
            }
        }

        kids.filter(
            AnimeSearchResults.prepare(
                tvShows = tvShows,
                movies = movies,
                sortBy = sortBy,
                query = query
            )
        )
    }

    override suspend fun getAnimeDetails(id: Int): Result<AnimeDetailsDto> = runCatching {
        api.getAnimeDetails(id = id)
    }

    override suspend fun getMovieDetails(id: Int): Result<AnimeDetailsDto> = runCatching {
        api.getMovieDetails(id = id)
    }

    override suspend fun getMediaDetails(id: Int, mediaType: String, fresh: Boolean): Result<AnimeDetailsDto> = runCatching {
        val api = if (fresh) freshApi else api
        // Everything the title page shows, in one request (and one cache entry the screens share).
        if (mediaType == "movie") {
            api.getMovieDetails(id = id, appendToResponse = "videos,credits,recommendations")
        } else {
            api.getAnimeDetails(id = id, appendToResponse = "videos,aggregate_credits,recommendations")
        }
    }

    override suspend fun getSeasonDetails(animeId: Int, seasonNumber: Int, fresh: Boolean): Result<SeasonDetailsDto> = runCatching {
        (if (fresh) freshApi else api).getSeasonDetails(id = animeId, seasonNumber = seasonNumber)
    }

    override suspend fun addToWatchHistory(anime: AnimeDto) {
        // "Pause watch history" covers everything that records a title, so it is checked here
        // rather than at each caller (Details, the player).
        if (appSettings.current.pauseWatchHistory) return
        val history = getWatchHistory().toMutableList()
        history.removeIf { it.id == anime.id }
        history.add(0, anime)
        if (history.size > 50) history.removeAt(history.lastIndex)
        
        sharedPreferences.edit().putString(HISTORY_KEY, json.encodeToString(history)).apply()
    }

    override suspend fun getWatchHistory(): List<AnimeDto> {
        val jsonString = sharedPreferences.getString(HISTORY_KEY, null) ?: return emptyList()
        return try {
            json.decodeFromString(jsonString)
        } catch (e: Exception) {
            emptyList()
        }
    }

    override suspend fun clearWatchHistory() {
        sharedPreferences.edit().remove(HISTORY_KEY).apply()
    }

    @kotlinx.serialization.Serializable
    private data class CachedCatalog(val savedAt: Long, val items: List<AnimeDto>)

    private companion object {
        const val ANIMATION_GENRE = 16
        const val CATALOG_TTL_MS = 3 * 60 * 60 * 1000L
        const val SERVICE_ROW_SIZE = 20
        const val RECENT_EPISODE_DAYS = 7L
        const val DEFAULT_WATCH_REGION = "US"

        /** News and talk shows: long lists of episodes nobody starts because they have half an hour. */
        val NOT_FOR_AN_EVENING = setOf(10763, 10767)
    }
}
