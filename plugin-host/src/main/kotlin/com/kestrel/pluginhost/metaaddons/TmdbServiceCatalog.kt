// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.metaaddons

import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.MetaAddons
import com.kestrel.domain.model.ServicePage
import com.kestrel.domain.model.StreamingServiceFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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

        val items = ArrayList<MediaSummary>(results.size)
        val seen = HashSet<String>()
        for (el in results) {
            val o = el as? JsonObject ?: continue
            val id = jStr(o, "id") ?: continue
            val title = jStr(o, "title") ?: jStr(o, "name") ?: continue
            // An artless cell reads as a hole in the grid, so titles without a poster are skipped.
            val poster = jStr(o, "poster_path") ?: continue
            if (!seen.add(id)) continue
            val date = jStr(o, "release_date") ?: jStr(o, "first_air_date")
            items.add(
                MediaSummary(
                    id = stableId("${MetaAddons.PROVIDER_ID}:tmdb:$kind:$id"),
                    providerId = MetaAddons.PROVIDER_ID,
                    providerName = service.label,
                    title = title,
                    url = "${if (isMovie) "movie" else "series"}::tmdb:$kind:$id",
                    type = if (isMovie) MediaType.MOVIE else MediaType.TV_SERIES,
                    posterUrl = IMAGE_BASE + poster,
                    year = date?.take(4)?.toIntOrNull(),
                    rating = jStr(o, "vote_average")?.toDoubleOrNull()?.takeIf { it > 0.0 }
                )
            )
        }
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
    }
}
