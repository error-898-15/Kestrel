// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.metaaddons

import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.MetaAddons
import com.kestrel.domain.model.SearchContentCategory
import com.kestrel.domain.model.ServicePage
import com.kestrel.domain.model.StreamingServiceFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Endless catalog of a streaming service (Netflix, Prime Video, ...), served by TMDB.
 *
 * Same method as Hikari's streaming-service grid: TMDB `discover` filtered by the service's
 * *watch provider*, movies and series merged into one list, ordered by popularity and paged
 * (20 titles per kind and page, up to 500 pages). There are no genre / category rows, the feed
 * simply keeps going while the user scrolls.
 *
 * Titles use the virtual [MetaAddons.PROVIDER_ID] provider, exactly like the Stremio catalog rows
 * did, so details and playback keep going through [MetaAddonHub.loadVirtualDetails] and the
 * providers the user installed. The title reference is `movie::tmdb:movie:603` or
 * `series::tmdb:tv:1399`.
 */
@Singleton
class TmdbServiceCatalog @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {

    private class Fetched(val items: List<MediaSummary>, val totalPages: Int)

    private val pageCache = ConcurrentHashMap<String, Pair<Long, ServicePage>>()
    private val imdbCache = ConcurrentHashMap<String, String>()
    private val watchProviderCache = ConcurrentHashMap<String, Set<String>>()

    /** True for the services served by this feed (everything except All and Anime). */
    fun supports(service: StreamingServiceFilter): Boolean = SERVICES.containsKey(service)

    /**
     * One page (1-based) of [service]. Never throws: a request that could not be made at all comes
     * back as [ServicePage.failed], so the caller can ask for the same page again later.
     */
    suspend fun page(service: StreamingServiceFilter, page: Int): ServicePage =
        withContext(Dispatchers.IO) {
            val providers = SERVICES[service]
                ?: return@withContext ServicePage(emptyList(), hasMore = false)
            val safePage = page.coerceIn(1, MAX_PAGE)
            val cacheKey = "${service.name}|$safePage"
            val now = System.currentTimeMillis()
            pageCache[cacheKey]?.let { (at, cached) ->
                if (now - at < PAGE_TTL_MS) return@withContext cached
            }

            val (movies, shows) = coroutineScope {
                val m = async { discover(service, providers, "movie", safePage) }
                val t = async { discover(service, providers, "tv", safePage) }
                m.await() to t.await()
            }
            if (movies == null && shows == null) {
                return@withContext ServicePage(emptyList(), hasMore = true, failed = true)
            }

            val merged = interleave(movies?.items.orEmpty(), shows?.items.orEmpty())
            val totalPages = maxOf(movies?.totalPages ?: 0, shows?.totalPages ?: 0).coerceAtMost(MAX_PAGE)
            val result = ServicePage(items = merged, hasMore = safePage < totalPages)
            if (merged.isNotEmpty()) {
                if (pageCache.size > 120) pageCache.clear()
                pageCache[cacheKey] = now to result
            }
            result
        }

    /**
     * IMDb id (`tt...`) of a TMDB title, or null. Providers resolve streams by IMDb id, so a title
     * opened from the feed gets it before its details are built.
     *
     * @param type "movie" or anything else for a series.
     */
    /** Trending movies & series for TV Search discovery before a query is typed. */
    suspend fun trendingAll(page: Int = 1): List<MediaSummary> = withContext(Dispatchers.IO) {
        val safePage = page.coerceIn(1, 20)
        val cacheKey = "TRENDING|$safePage"
        val now = System.currentTimeMillis()
        pageCache[cacheKey]?.let { (at, cached) ->
            if (now - at < PAGE_TTL_MS && cached.items.isNotEmpty()) return@withContext cached.items
        }
        val root = apiGet("/trending/all/week", "language=en-US&page=$safePage")
            ?: return@withContext emptyList()
        val results = root["results"] as? JsonArray ?: return@withContext emptyList()
        val items = parseTmdbResults(results, labelOverride = "TMDB", filterMediaTypes = true)
        if (items.isNotEmpty()) {
            if (pageCache.size > 120) pageCache.clear()
            pageCache[cacheKey] = now to ServicePage(items = items, hasMore = true)
        }
        items
    }

    /** Multi-search across TMDB movies & series, optionally filtered to a streaming service. */
    suspend fun searchMulti(
        query: String,
        service: StreamingServiceFilter,
        page: Int = 1
    ): List<MediaSummary> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val root = apiGet(
            "/search/multi",
            "language=en-US&include_adult=false&page=$page&query=${enc(clean)}"
        ) ?: return@withContext emptyList()
        val results = root["results"] as? JsonArray ?: return@withContext emptyList()
        val label = if (service == StreamingServiceFilter.ALL) "TMDB" else service.label
        val rawParsed = parseTmdbResults(results, labelOverride = label, filterMediaTypes = true)
        if (service == StreamingServiceFilter.ALL || service == StreamingServiceFilter.ANIME) {
            return@withContext rawParsed
        }
        val providerIds = SERVICES[service]?.split('|')?.toSet().orEmpty()
        if (providerIds.isEmpty()) return@withContext rawParsed
        val candidates = rawParsed.take(15)
        val filtered = coroutineScope {
            candidates.map { item ->
                async {
                    val isMovie = item.type == MediaType.MOVIE
                    val kind = if (isMovie) "movie" else "tv"
                    val tmdbId = item.url.substringAfterLast(':')
                    val available = withTimeoutOrNull(2_500L) {
                        hasWatchProvider(kind, tmdbId, providerIds)
                    } == true
                    if (available) item else null
                }
            }.awaitAll().filterNotNull()
        }
        filtered
    }

    /** TMDB category-aware search suggestions for Phone Search (Movies, TV Series, Anime, Asian Drama). */
    suspend fun searchSuggestionsByCategory(
        query: String,
        category: SearchContentCategory,
        page: Int = 1
    ): List<MediaSummary> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val endpoint = when (category) {
            SearchContentCategory.MOVIES -> "/search/movie"
            SearchContentCategory.TV_SERIES,
            SearchContentCategory.ANIME,
            SearchContentCategory.ASIAN_DRAMA -> "/search/tv"
        }
        val root = apiGet(
            endpoint,
            "language=en-US&include_adult=false&page=$page&query=${enc(clean)}"
        ) ?: return@withContext emptyList()
        val results = root["results"] as? JsonArray ?: return@withContext emptyList()
        val forcedMovie = category == SearchContentCategory.MOVIES
        val parsed = parseTmdbResults(
            results = results,
            labelOverride = "TMDB • ${category.displayName}",
            filterMediaTypes = false,
            forcedIsMovie = forcedMovie
        )
        when (category) {
            SearchContentCategory.ANIME -> {
                parsed.filter { item ->
                    item.type == MediaType.ANIME ||
                        item.genres.any { it.equals("Animation", ignoreCase = true) }
                }.ifEmpty { parsed }
            }
            SearchContentCategory.ASIAN_DRAMA -> {
                val asianResults = ArrayList<MediaSummary>(parsed.size)
                val asianLangs = setOf("ko", "ja", "zh", "cn", "th", "tl", "id")
                for (el in results) {
                    val o = el as? JsonObject ?: continue
                    val id = jStr(o, "id") ?: continue
                    val lang = jStr(o, "original_language")?.lowercase(Locale.US) ?: continue
                    if (lang in asianLangs) {
                        val expectedUrlSuffix = ":tv:$id"
                        parsed.firstOrNull { it.url.endsWith(expectedUrlSuffix) }?.let { asianResults.add(it) }
                    }
                }
                asianResults.ifEmpty { parsed }
            }
            else -> parsed
        }
    }

    /** Discover movies/series/anime/Asian dramas for a TMDB genre card. */
    suspend fun discoverByGenre(
        genreId: Int,
        category: SearchContentCategory,
        page: Int = 1
    ): ServicePage = withContext(Dispatchers.IO) {
        val safePage = page.coerceIn(1, MAX_PAGE)
        val cacheKey = "GENRE|${category.name}|$genreId|$safePage"
        val now = System.currentTimeMillis()
        pageCache[cacheKey]?.let { (at, cached) ->
            if (now - at < PAGE_TTL_MS && cached.items.isNotEmpty()) return@withContext cached
        }
        val (kind, isMovie, extraQuery) = when (category) {
            SearchContentCategory.MOVIES -> Triple("movie", true, "&with_genres=$genreId")
            SearchContentCategory.TV_SERIES -> Triple("tv", false, "&with_genres=$genreId")
            SearchContentCategory.ANIME -> Triple("tv", false, "&with_genres=16,$genreId&with_original_language=ja")
            SearchContentCategory.ASIAN_DRAMA -> Triple("tv", false, "&with_genres=$genreId&with_original_language=ko|zh|ja|th")
        }
        var root = apiGet(
            "/discover/$kind",
            "language=en-US&include_adult=false&sort_by=popularity.desc&page=$safePage$extraQuery"
        )
        // Fallback for Anime/Asian combinations with fewer intersections
        var results = root?.get("results") as? JsonArray
        if ((results == null || results.isEmpty()) && category == SearchContentCategory.ANIME) {
            root = apiGet(
                "/discover/tv",
                "language=en-US&include_adult=false&sort_by=popularity.desc&page=$safePage&with_genres=16&with_original_language=ja"
            )
            results = root?.get("results") as? JsonArray
        }
        if (root == null || results == null) {
            return@withContext ServicePage(emptyList(), hasMore = true, failed = true)
        }
        val totalPages = jStr(root, "total_pages")?.toIntOrNull()?.coerceAtMost(MAX_PAGE) ?: 1
        val items = parseTmdbResults(
            results = results,
            labelOverride = "TMDB",
            filterMediaTypes = false,
            forcedIsMovie = isMovie
        )
        val pageResult = ServicePage(items = items, hasMore = safePage < totalPages)
        if (items.isNotEmpty()) {
            if (pageCache.size > 120) pageCache.clear()
            pageCache[cacheKey] = now to pageResult
        }
        pageResult
    }

    /** Fetch representative backdrop artwork URLs for genre cards via live TMDB /discover queries. */
    suspend fun genreArtwork(category: SearchContentCategory): Map<String, String> = withContext(Dispatchers.IO) {
        val specs = listOf(
            "action" to (if (category == SearchContentCategory.MOVIES) 28 else 10759),
            "comedy" to 35,
            "sci_fi" to (if (category == SearchContentCategory.MOVIES) 878 else 10765),
            "horror" to (if (category == SearchContentCategory.MOVIES) 27 else 9648),
            "thriller" to (if (category == SearchContentCategory.MOVIES) 53 else 9648),
            "drama" to 18,
            "romance" to (if (category == SearchContentCategory.MOVIES) 10749 else 18),
            "crime" to 80
        )
        coroutineScope {
            specs.map { (key, gid) ->
                async {
                    val page = discoverByGenre(gid, category, page = 1)
                    val art = page.items.firstOrNull { !it.backdropUrl.isNullOrBlank() }?.backdropUrl
                        ?: page.items.firstOrNull { !it.posterUrl.isNullOrBlank() }?.posterUrl
                    if (art != null) key to art else null
                }
            }.awaitAll().filterNotNull().toMap()
        }
    }

    /** Verified recent movie & TV releases from TMDB for smart content notifications. */
    suspend fun fetchVerifiedNewReleases(): List<MediaSummary> = withContext(Dispatchers.IO) {
        val today = java.time.LocalDate.now(java.time.ZoneOffset.UTC)
        val cutoff = today.minusDays(21)

        fun isRecentVerified(dateStr: String?): Boolean {
            val clean = dateStr?.take(10) ?: return false
            val parsed = runCatching { java.time.LocalDate.parse(clean) }.getOrNull() ?: return false
            return !parsed.isBefore(cutoff) && !parsed.isAfter(today.plusDays(1))
        }

        val (moviesRoot, tvRoot) = coroutineScope {
            val m = async { apiGet("/movie/now_playing", "language=en-US&page=1") }
            val t = async { apiGet("/tv/on_the_air", "language=en-US&page=1") }
            m.await() to t.await()
        }

        val out = ArrayList<MediaSummary>()
        val recentMovieIds = HashSet<String>()
        (moviesRoot?.get("results") as? JsonArray)?.forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val id = jStr(o, "id") ?: return@forEach
            if (isRecentVerified(jStr(o, "release_date"))) recentMovieIds.add(id)
        }
        (moviesRoot?.get("results") as? JsonArray)?.let { arr ->
            parseTmdbResults(arr, labelOverride = "New Movie", filterMediaTypes = false, forcedIsMovie = true)
                .filter { item -> item.url.substringAfterLast(':') in recentMovieIds }
                .forEach { out.add(it) }
        }

        val recentTvIds = HashSet<String>()
        (tvRoot?.get("results") as? JsonArray)?.forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val id = jStr(o, "id") ?: return@forEach
            if (isRecentVerified(jStr(o, "first_air_date"))) recentTvIds.add(id)
        }
        (tvRoot?.get("results") as? JsonArray)?.let { arr ->
            parseTmdbResults(arr, labelOverride = "New Series", filterMediaTypes = false, forcedIsMovie = false)
                .filter { item -> item.url.substringAfterLast(':') in recentTvIds }
                .forEach { out.add(it) }
        }
        out.distinctBy { it.id }.take(12)
    }

    private suspend fun hasWatchProvider(
        kind: String,
        tmdbId: String,
        providerIds: Set<String>
    ): Boolean {
        if (tmdbId.isBlank() || !tmdbId.all { it.isDigit() }) return false
        val cacheKey = "$kind:$tmdbId"
        val regionProviders = watchProviderCache[cacheKey] ?: run {
            val root = apiGet("/$kind/$tmdbId/watch/providers", "") ?: return false
            val results = root["results"] as? JsonObject ?: return false
            val us = results[REGION] as? JsonObject ?: return false
            val found = HashSet<String>()
            for (bucket in listOf("flatrate", "free", "ads")) {
                val arr = us[bucket] as? JsonArray ?: continue
                for (el in arr) {
                    val o = el as? JsonObject ?: continue
                    jStr(o, "provider_id")?.let { found.add(it) }
                }
            }
            if (watchProviderCache.size > 400) watchProviderCache.clear()
            watchProviderCache[cacheKey] = found
            found
        }
        return regionProviders.any { it in providerIds }
    }

    private fun parseTmdbResults(
        results: JsonArray,
        labelOverride: String,
        filterMediaTypes: Boolean,
        forcedIsMovie: Boolean? = null
    ): List<MediaSummary> {
        val items = ArrayList<MediaSummary>(results.size)
        val seen = HashSet<String>()
        for (el in results) {
            val o = el as? JsonObject ?: continue
            val mediaType = jStr(o, "media_type")
            if (filterMediaTypes && forcedIsMovie == null &&
                mediaType != null && mediaType != "movie" && mediaType != "tv"
            ) {
                continue
            }
            val isMovie = forcedIsMovie ?: when (mediaType) {
                "movie" -> true
                "tv" -> false
                else -> o.containsKey("title") && !o.containsKey("name")
            }
            val kind = if (isMovie) "movie" else "tv"
            val id = jStr(o, "id") ?: continue
            val title = jStr(o, "title") ?: jStr(o, "name") ?: continue
            val poster = jStr(o, "poster_path") ?: continue
            if (!seen.add("$kind:$id")) continue
            val backdrop = jStr(o, "backdrop_path")
            val date = jStr(o, "release_date") ?: jStr(o, "first_air_date")
            val genres = parseGenreNames(o["genre_ids"] as? JsonArray, isMovie)
            val isAnimation = genres.any { it.equals("Animation", ignoreCase = true) }
            val origLang = jStr(o, "original_language")
            val resolvedType = when {
                isMovie -> MediaType.MOVIE
                isAnimation && origLang.equals("ja", ignoreCase = true) -> MediaType.ANIME
                else -> MediaType.TV_SERIES
            }
            items.add(
                MediaSummary(
                    id = stableId("${MetaAddons.PROVIDER_ID}:tmdb:$kind:$id"),
                    providerId = MetaAddons.PROVIDER_ID,
                    providerName = labelOverride,
                    title = title,
                    url = "${if (isMovie) "movie" else "series"}::tmdb:$kind:$id",
                    type = resolvedType,
                    posterUrl = IMAGE_BASE + poster,
                    backdropUrl = backdrop?.let { BACKDROP_BASE + it },
                    year = date?.take(4)?.toIntOrNull(),
                    rating = jStr(o, "vote_average")?.toDoubleOrNull()?.takeIf { it > 0.0 },
                    genres = genres
                )
            )
        }
        return items
    }

    private fun parseGenreNames(arr: JsonArray?, isMovie: Boolean): List<String> {
        if (arr == null || arr.isEmpty()) return emptyList()
        val map = if (isMovie) MOVIE_GENRES else TV_GENRES
        return arr.mapNotNull { el ->
            val id = (el as? JsonPrimitive)?.content?.toIntOrNull() ?: return@mapNotNull null
            map[id]
        }.distinct().take(3)
    }

    suspend fun imdbIdOf(type: String, tmdbId: String): String? = withContext(Dispatchers.IO) {
        if (tmdbId.isBlank() || !tmdbId.all { it.isDigit() }) return@withContext null
        val kind = if (type.equals("movie", ignoreCase = true)) "movie" else "tv"
        val cacheKey = "$kind:$tmdbId"
        imdbCache[cacheKey]?.let { return@withContext it }
        val root = apiGet("/$kind/$tmdbId/external_ids", "") ?: return@withContext null
        val imdb = jStr(root, "imdb_id")
            ?.takeIf { it.startsWith("tt", ignoreCase = true) }
            ?.lowercase(Locale.US)
            ?: return@withContext null
        if (imdbCache.size > 400) imdbCache.clear()
        imdbCache[cacheKey] = imdb
        imdb
    }

    // ---------------------------------------------------------------- TMDB discover

    private suspend fun discover(
        service: StreamingServiceFilter,
        providers: String,
        kind: String,
        page: Int
    ): Fetched? {
        // TMDB ignores with_watch_providers without a watch_region and answers with unfiltered
        // populars, so the region is always sent.
        val query = "language=en-US&include_adult=false&sort_by=popularity.desc&page=$page" +
            "&with_watch_providers=${enc(providers)}&watch_region=$REGION"
        val root = apiGet("/discover/$kind", query) ?: return null
        val results = root["results"] as? JsonArray ?: return Fetched(emptyList(), 0)
        val totalPages = jStr(root, "total_pages")?.toIntOrNull() ?: 0
        val isMovie = kind == "movie"

        val items = parseTmdbResults(
            results = results,
            labelOverride = service.label,
            filterMediaTypes = false,
            forcedIsMovie = isMovie
        )
        return Fetched(items, totalPages)
    }

    /** Movie, series, movie, series, ... so both kinds are spread through the feed. */
    private fun interleave(a: List<MediaSummary>, b: List<MediaSummary>): List<MediaSummary> {
        if (a.isEmpty()) return b
        if (b.isEmpty()) return a
        val out = ArrayList<MediaSummary>(a.size + b.size)
        var i = 0
        var j = 0
        while (i < a.size || j < b.size) {
            if (i < a.size) out.add(a[i++])
            if (j < b.size) out.add(b[j++])
        }
        return out
    }

    /** GET on the TMDB API. Every configured key is tried in turn; the first valid answer wins. */
    private suspend fun apiGet(path: String, query: String): JsonObject? {
        for (key in MetaAddonConfig.TMDB_API_KEYS) {
            val url = "${MetaAddonConfig.TMDB_API_BASE}$path?" +
                (if (query.isEmpty()) "" else "$query&") + "api_key=$key"
            val root = getJson(url) ?: continue
            return root
        }
        return null
    }

    private suspend fun getJson(url: String): JsonObject? {
        val request = try {
            Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()
        } catch (e: IllegalArgumentException) {
            return null
        }
        val client = okHttpClient.newBuilder()
            .callTimeout(REQUEST_MS, TimeUnit.MILLISECONDS)
            .build()
        return try {
            client.newCall(request).awaitResponse().use { resp ->
                if (!resp.isSuccessful) {
                    null
                } else {
                    json.parseToJsonElement(resp.body.string()) as? JsonObject
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
        val call = this
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else response.close()
            }
        })
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun stableId(seed: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun jStr(o: JsonObject, key: String): String? {
        val p = o[key] as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        val v = p.content.trim()
        return if (v.isEmpty() || v.equals("null", ignoreCase = true)) null else v
    }

    private companion object {
        const val REGION = "US"
        const val IMAGE_BASE = "https://image.tmdb.org/t/p/w500"
        const val BACKDROP_BASE = "https://image.tmdb.org/t/p/w1280"
        const val MAX_PAGE = 500
        const val PAGE_TTL_MS = 10L * 60 * 1000
        const val REQUEST_MS = 9_000L

        /**
         * TMDB watch-provider ids per service (several ids are OR-ed with `|`). Same ids Hikari uses
         * for its streaming-service grid.
         */
        val SERVICES: Map<StreamingServiceFilter, String> = mapOf(
            StreamingServiceFilter.NETFLIX to "8",
            StreamingServiceFilter.APPLE_TV to "350",
            StreamingServiceFilter.PRIME_VIDEO to "9|119",
            StreamingServiceFilter.DISNEY_PLUS to "337",
            StreamingServiceFilter.MAX to "1899|384"
        )

        val MOVIE_GENRES: Map<Int, String> = mapOf(
            28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy",
            80 to "Crime", 99 to "Documentary", 18 to "Drama", 10751 to "Family",
            14 to "Fantasy", 36 to "History", 27 to "Horror", 10402 to "Music",
            9648 to "Mystery", 10749 to "Romance", 878 to "Sci-Fi",
            10770 to "TV Movie", 53 to "Thriller", 10752 to "War", 37 to "Western"
        )

        val TV_GENRES: Map<Int, String> = mapOf(
            10759 to "Action & Adventure", 16 to "Animation", 35 to "Comedy",
            80 to "Crime", 99 to "Documentary", 18 to "Drama", 10751 to "Family",
            10762 to "Kids", 9648 to "Mystery", 10763 to "News", 10764 to "Reality",
            10765 to "Sci-Fi & Fantasy", 10766 to "Soap", 10767 to "Talk",
            10768 to "War & Politics", 37 to "Western"
        )
    }
}
