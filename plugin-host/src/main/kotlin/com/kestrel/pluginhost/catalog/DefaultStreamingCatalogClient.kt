// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.catalog

import com.kestrel.domain.model.ActorCredit
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.StreamingServiceKeys
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.pluginhost.nuvio.CinemetaCatalogClient
import com.kestrel.pluginhost.nuvio.CinemetaCatalogItem
import com.kestrel.pluginhost.nuvio.CinemetaMetaDetail
import com.kestrel.pluginhost.nuvio.CinemetaVideoItem
import com.kestrel.pluginhost.nuvio.NuvioCatalogProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Silent background metadata & catalog source providing rich Home, Movies, Series,
 * Anime, and streaming service catalogs (Netflix, Apple TV+, Prime Video, Disney+, Max)
 * alongside full Cast, Trailers, Episodes, Logo, and Recommendations metadata.
 */
@Singleton
class DefaultStreamingCatalogClient @Inject constructor(
    okHttpClient: OkHttpClient,
    private val json: Json,
    private val cinemetaCatalogClient: CinemetaCatalogClient
) {
    private val fastClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(7, TimeUnit.SECONDS)
        .build()

    private data class CachedEndpoint(
        val fetchedAtMs: Long,
        val items: List<MediaSummary>
    )

    private data class CatalogFeedSpec(
        val id: String,
        val title: String,
        val url: String,
        val serviceKey: String?,
        val serviceTag: String?,
        val displayStyle: String = "poster",
        val fallbackType: MediaType = MediaType.MOVIE,
        val isAnime: Boolean = false
    )

    private val endpointCache = ConcurrentHashMap<String, CachedEndpoint>()

    fun streamCatalogs(category: String): Flow<CatalogRow> = channelFlow {
        val specs = specsForCategory(category)
        if (specs.isEmpty() && category.equals("anime", ignoreCase = true)) {
            val animeRows = fetchAnimeRows()
            animeRows.forEach { send(it) }
            return@channelFlow
        }
        coroutineScope {
            specs.forEach { spec ->
                launch {
                    val items = withTimeoutOrNull(6_500L) {
                        runCatching { fetchCatalogUrl(spec) }.getOrNull()
                    }.orEmpty()
                    if (items.isNotEmpty()) {
                        send(
                            CatalogRow(
                                id = stableId("default:${category}:${spec.id}"),
                                providerId = CatalogRepository.INTERNAL_STREAMING_PROVIDER_ID,
                                providerName = "",
                                title = spec.title,
                                items = items,
                                hasNextPage = false,
                                serviceKey = spec.serviceKey,
                                displayStyle = spec.displayStyle
                            )
                        )
                    }
                }
            }
            if (category.equals("all", ignoreCase = true)) {
                launch {
                    val animeRows = withTimeoutOrNull(6_500L) {
                        runCatching { fetchAnimeRows() }.getOrNull()
                    }.orEmpty()
                    animeRows.take(2).forEach { send(it) }
                }
            }
            if (category.equals("anime", ignoreCase = true)) {
                launch {
                    val animeRows = withTimeoutOrNull(6_500L) {
                        runCatching { fetchAnimeRows() }.getOrNull()
                    }.orEmpty()
                    animeRows.forEach { send(it) }
                }
            }
        }
    }

    suspend fun fetchTrendingSearches(): List<MediaSummary> = withContext(Dispatchers.IO) {
        val cached = endpointCache["trending_searches"]
        if (cached != null && System.currentTimeMillis() - cached.fetchedAtMs < CACHE_TTL_MS) {
            return@withContext cached.items
        }
        val urls = listOf(
            CatalogFeedSpec(
                id = "trend_nfx_mov",
                title = "Netflix",
                url = "$STREAMING_CATALOG_BASE/catalog/movie/nfx.json",
                serviceKey = StreamingServiceKeys.NETFLIX,
                serviceTag = "Netflix"
            ),
            CatalogFeedSpec(
                id = "trend_cm_mov",
                title = "Popular Movies",
                url = "$CINEMETA_BASE/catalog/movie/top.json",
                serviceKey = null,
                serviceTag = null
            ),
            CatalogFeedSpec(
                id = "trend_atp_mov",
                title = "Apple TV+",
                url = "$STREAMING_CATALOG_BASE/catalog/movie/atp.json",
                serviceKey = StreamingServiceKeys.APPLE_TV,
                serviceTag = "Apple TV+"
            )
        )
        val merged = coroutineScope {
            urls.map { spec ->
                async {
                    withTimeoutOrNull(5_000L) {
                        runCatching { fetchCatalogUrl(spec).take(12) }.getOrNull()
                    }.orEmpty()
                }
            }.awaitAll().flatten().distinctBy { it.url }.take(24)
        }
        if (merged.isNotEmpty()) {
            endpointCache["trending_searches"] = CachedEndpoint(System.currentTimeMillis(), merged)
        }
        merged
    }

    suspend fun searchCatalog(query: String): List<MediaSummary> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val hits = withTimeoutOrNull(6_000L) {
            runCatching { cinemetaCatalogClient.search(trimmed) }.getOrNull()
        }.orEmpty()
        hits.map { item -> mapCinemetaItem(item, serviceKey = null, serviceTag = null) }
    }

    suspend fun loadRichDetails(url: String): Result<MediaDetails> = withContext(Dispatchers.IO) {
        runCatching {
            when {
                url.startsWith("anilist:", ignoreCase = true) -> {
                    val parts = url.removePrefix("anilist:").split(":")
                    val type = parts.getOrNull(0).orEmpty().ifBlank { "series" }
                    val aniId = parts.getOrNull(1).orEmpty().ifBlank { url }
                    val meta = cinemetaCatalogClient.fetchAniListMeta(type, aniId)
                        ?: cinemetaCatalogClient.fetchMeta(type, aniId)
                        ?: error("Metadata unavailable")
                    mapCinemetaDetail(meta, url)
                }
                url.startsWith("kitsu:", ignoreCase = true) -> {
                    val parts = url.removePrefix("kitsu:").split(":")
                    val type = parts.getOrNull(0).orEmpty().ifBlank { "series" }
                    val kitsuId = parts.getOrNull(1).orEmpty().ifBlank { url }
                    val meta = cinemetaCatalogClient.fetchKitsuMeta(type, kitsuId)
                        ?: cinemetaCatalogClient.fetchMeta(type, kitsuId)
                        ?: error("Metadata unavailable")
                    mapCinemetaDetail(meta, url)
                }
                else -> {
                    val parts = url.split("::", limit = 2)
                    val type = if (parts.size == 2) parts[0] else "movie"
                    val id = if (parts.size == 2) parts[1] else url
                    val meta = cinemetaCatalogClient.fetchMeta(type, id)
                        ?: error("Metadata unavailable for $id")
                    mapCinemetaDetail(meta, url)
                }
            }
        }
    }

    private suspend fun fetchAnimeRows(): List<CatalogRow> {
        val profile = NuvioCatalogProfile(
            providerId = CatalogRepository.INTERNAL_STREAMING_PROVIDER_ID,
            internalName = "anime",
            displayName = "Anime",
            description = "anime",
            language = "en",
            supportedTypes = setOf(MediaType.ANIME, MediaType.MOVIE)
        )
        val sections = cinemetaCatalogClient.fetchCatalogsForProvider(profile, page = 1)
        return sections.mapIndexed { idx, sec ->
            val items = sec.items.map { item ->
                mapCinemetaItem(
                    item = item,
                    serviceKey = StreamingServiceKeys.ANIME,
                    serviceTag = "Anime",
                    forceAnimeUrl = true
                )
            }
            CatalogRow(
                id = stableId("default:anime:${sec.id}:$idx"),
                providerId = CatalogRepository.INTERNAL_STREAMING_PROVIDER_ID,
                providerName = "",
                title = sec.title,
                items = items,
                hasNextPage = false,
                serviceKey = StreamingServiceKeys.ANIME,
                displayStyle = if (idx == 0) "landscape_featured" else "poster"
            )
        }.filter { it.items.isNotEmpty() }
    }

    private suspend fun fetchCatalogUrl(spec: CatalogFeedSpec): List<MediaSummary> {
        val cached = endpointCache[spec.url]
        if (cached != null && System.currentTimeMillis() - cached.fetchedAtMs < CACHE_TTL_MS) {
            return cached.items
        }
        val raw = get(spec.url)
        val root = json.parseToJsonElement(raw).jsonObject
        val metas = root["metas"] as? JsonArray ?: return emptyList()
        val items = metas.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj.str("id") ?: obj.str("imdb_id") ?: return@mapNotNull null
            val name = obj.str("name") ?: return@mapNotNull null
            val rawType = obj.str("type") ?: if (spec.fallbackType == MediaType.MOVIE) "movie" else "series"
            val isImdb = id.startsWith("tt", ignoreCase = true)
            val fallbackPoster = if (isImdb) "https://images.metahub.space/poster/medium/$id/img" else null
            val fallbackBg = if (isImdb) "https://images.metahub.space/background/medium/$id/img" else null
            val fallbackLogo = if (isImdb) "https://images.metahub.space/logo/medium/$id/img" else null
            val genres = obj.strList("genres").ifEmpty { obj.strList("genre") }
            val yearStr = obj.str("releaseInfo") ?: obj.primitiveStr("year")
            val ratingVal = obj.primitiveStr("imdbRating")?.toDoubleOrNull()
                ?.takeIf { it > 0.0 }
                ?: (((obj["popularities"] as? JsonObject)?.get("moviedb") as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull())
                    ?.takeIf { it in 1.0..10.0 }
            MediaSummary(
                id = stableId("${CatalogRepository.INTERNAL_STREAMING_PROVIDER_ID}:$rawType:$id"),
                providerId = CatalogRepository.INTERNAL_STREAMING_PROVIDER_ID,
                providerName = "",
                title = name,
                url = "$rawType::$id",
                type = mapMediaType(rawType),
                posterUrl = obj.str("poster") ?: fallbackPoster,
                year = yearStr?.take(4)?.toIntOrNull(),
                rating = ratingVal,
                backdropUrl = obj.str("background") ?: fallbackBg,
                logoUrl = obj.str("logo") ?: fallbackLogo,
                overview = obj.str("description"),
                genres = genres,
                serviceTag = spec.serviceTag
            )
        }.take(24)
        if (items.isNotEmpty()) {
            endpointCache[spec.url] = CachedEndpoint(System.currentTimeMillis(), items)
        }
        return items
    }

    private fun mapCinemetaDetail(meta: CinemetaMetaDetail, rawUrl: String): MediaDetails {
        val episodes = meta.videos
            .sortedWith(compareBy<CinemetaVideoItem>({ it.season ?: 0 }, { it.episode ?: 0 }))
            .mapIndexed { idx, v ->
                val s = v.season ?: 1
                val e = v.episode ?: (idx + 1)
                Episode(
                    id = stableId("default_ep:${v.id}:$s:$e"),
                    name = v.title ?: "Episode $e",
                    season = s,
                    episodeNumber = e,
                    dataUrl = "${meta.type}::${v.id}",
                    posterUrl = v.thumbnail,
                    description = v.overview
                )
            }
        val actorsList = meta.castCredits.takeIf { it.isNotEmpty() }
            ?: meta.cast.map { ActorCredit(name = it) }
        val recs = meta.recommendations.map { rec ->
            mapCinemetaItem(rec, serviceKey = null, serviceTag = null)
        }
        return MediaDetails(
            id = stableId("${CatalogRepository.INTERNAL_STREAMING_PROVIDER_ID}:${meta.id}"),
            providerId = CatalogRepository.INTERNAL_STREAMING_PROVIDER_ID,
            providerName = "Kestrel",
            title = meta.name,
            url = rawUrl,
            type = mapMediaType(meta.type),
            plot = meta.description,
            posterUrl = meta.poster,
            backdropUrl = meta.background ?: meta.poster,
            logoUrl = meta.logo,
            year = meta.releaseInfo?.take(4)?.toIntOrNull(),
            durationMinutes = meta.runtime?.filter(Char::isDigit)?.toIntOrNull(),
            rating = meta.imdbRating?.toDoubleOrNull(),
            contentRating = meta.contentRating,
            showStatus = meta.showStatus,
            director = meta.director,
            tags = meta.genres,
            actors = actorsList,
            trailers = meta.trailers,
            episodes = episodes,
            recommendations = recs,
            playDataUrl = if (episodes.isEmpty()) "${meta.type}::${meta.id}" else episodes.first().dataUrl
        )
    }

    private fun mapCinemetaItem(
        item: CinemetaCatalogItem,
        serviceKey: String?,
        serviceTag: String?,
        forceAnimeUrl: Boolean = false
    ): MediaSummary {
        val url = when (item.sourceKind) {
            "anilist" -> "anilist:${item.type}:${item.id}"
            "kitsu" -> "kitsu:${item.type}:${item.id}"
            else -> "${item.type}::${item.id}"
        }
        val type = if (forceAnimeUrl) MediaType.ANIME else mapMediaType(item.type)
        return MediaSummary(
            id = stableId("${CatalogRepository.INTERNAL_STREAMING_PROVIDER_ID}:${item.sourceKind}:${item.type}:${item.id}"),
            providerId = CatalogRepository.INTERNAL_STREAMING_PROVIDER_ID,
            providerName = "",
            title = item.name,
            url = url,
            type = type,
            posterUrl = item.poster,
            year = item.releaseInfo?.take(4)?.toIntOrNull(),
            rating = item.imdbRating?.toDoubleOrNull(),
            backdropUrl = item.background,
            logoUrl = item.logo,
            overview = item.description,
            genres = item.genres,
            serviceTag = serviceTag
        )
    }

    private fun specsForCategory(category: String): List<CatalogFeedSpec> = when (category.lowercase()) {
        "movies", "movie" -> listOf(
            CatalogFeedSpec(
                id = "pop_movies",
                title = "Popular Movies",
                url = "$CINEMETA_BASE/catalog/movie/top.json",
                serviceKey = null,
                serviceTag = null,
                displayStyle = "landscape_featured",
                fallbackType = MediaType.MOVIE
            ),
            CatalogFeedSpec(
                id = "top_rated_movies",
                title = "Top Rated Films",
                url = "$CINEMETA_BASE/catalog/movie/imdbRating.json",
                serviceKey = null,
                serviceTag = null,
                displayStyle = "landscape_featured",
                fallbackType = MediaType.MOVIE
            ),
            CatalogFeedSpec(
                id = "nfx_movies",
                title = "Netflix Movies",
                url = "$STREAMING_CATALOG_BASE/catalog/movie/nfx.json",
                serviceKey = StreamingServiceKeys.NETFLIX,
                serviceTag = "Netflix",
                fallbackType = MediaType.MOVIE
            ),
            CatalogFeedSpec(
                id = "atp_movies",
                title = "Apple TV+ Originals",
                url = "$STREAMING_CATALOG_BASE/catalog/movie/atp.json",
                serviceKey = StreamingServiceKeys.APPLE_TV,
                serviceTag = "Apple TV+",
                fallbackType = MediaType.MOVIE
            ),
            CatalogFeedSpec(
                id = "amp_movies",
                title = "Prime Video Movies",
                url = "$STREAMING_CATALOG_BASE/catalog/movie/amp.json",
                serviceKey = StreamingServiceKeys.PRIME_VIDEO,
                serviceTag = "Prime Video",
                fallbackType = MediaType.MOVIE
            ),
            CatalogFeedSpec(
                id = "dnp_movies",
                title = "Disney+ Movies",
                url = "$STREAMING_CATALOG_BASE/catalog/movie/dnp.json",
                serviceKey = StreamingServiceKeys.DISNEY_PLUS,
                serviceTag = "Disney+",
                fallbackType = MediaType.MOVIE
            ),
            CatalogFeedSpec(
                id = "hbm_movies",
                title = "Max Movies",
                url = "$STREAMING_CATALOG_BASE/catalog/movie/hbm.json",
                serviceKey = StreamingServiceKeys.MAX,
                serviceTag = "Max",
                fallbackType = MediaType.MOVIE
            )
        )
        "series", "shows" -> listOf(
            CatalogFeedSpec(
                id = "pop_series",
                title = "Popular Series",
                url = "$CINEMETA_BASE/catalog/series/top.json",
                serviceKey = null,
                serviceTag = null,
                displayStyle = "landscape_featured",
                fallbackType = MediaType.TV_SERIES
            ),
            CatalogFeedSpec(
                id = "top_rated_series",
                title = "Critically Acclaimed Series",
                url = "$CINEMETA_BASE/catalog/series/imdbRating.json",
                serviceKey = null,
                serviceTag = null,
                displayStyle = "landscape_featured",
                fallbackType = MediaType.TV_SERIES
            ),
            CatalogFeedSpec(
                id = "nfx_series",
                title = "Netflix Series",
                url = "$STREAMING_CATALOG_BASE/catalog/series/nfx.json",
                serviceKey = StreamingServiceKeys.NETFLIX,
                serviceTag = "Netflix",
                fallbackType = MediaType.TV_SERIES
            ),
            CatalogFeedSpec(
                id = "atp_series",
                title = "Apple TV+ Series",
                url = "$STREAMING_CATALOG_BASE/catalog/series/atp.json",
                serviceKey = StreamingServiceKeys.APPLE_TV,
                serviceTag = "Apple TV+",
                fallbackType = MediaType.TV_SERIES
            ),
            CatalogFeedSpec(
                id = "amp_series",
                title = "Prime Video Series",
                url = "$STREAMING_CATALOG_BASE/catalog/series/amp.json",
                serviceKey = StreamingServiceKeys.PRIME_VIDEO,
                serviceTag = "Prime Video",
                fallbackType = MediaType.TV_SERIES
            ),
            CatalogFeedSpec(
                id = "dnp_series",
                title = "Disney+ Series",
                url = "$STREAMING_CATALOG_BASE/catalog/series/dnp.json",
                serviceKey = StreamingServiceKeys.DISNEY_PLUS,
                serviceTag = "Disney+",
                fallbackType = MediaType.TV_SERIES
            ),
            CatalogFeedSpec(
                id = "hbm_series",
                title = "Max Series",
                url = "$STREAMING_CATALOG_BASE/catalog/series/hbm.json",
                serviceKey = StreamingServiceKeys.MAX,
                serviceTag = "Max",
                fallbackType = MediaType.TV_SERIES
            )
        )
        "anime" -> emptyList()
        else -> listOf(
            CatalogFeedSpec(
                id = "top10_movies",
                title = "Top 10 Trending",
                url = "$STREAMING_CATALOG_BASE/catalog/movie/nfx.json",
                serviceKey = StreamingServiceKeys.NETFLIX,
                serviceTag = "Netflix",
                displayStyle = "landscape_featured",
                fallbackType = MediaType.MOVIE
            ),
            CatalogFeedSpec(
                id = "pop_movies_home",
                title = "Popular Movies",
                url = "$CINEMETA_BASE/catalog/movie/top.json",
                serviceKey = null,
                serviceTag = null,
                displayStyle = "landscape_featured",
                fallbackType = MediaType.MOVIE
            ),
            CatalogFeedSpec(
                id = "atp_home",
                title = "Apple TV+ Originals",
                url = "$STREAMING_CATALOG_BASE/catalog/movie/atp.json",
                serviceKey = StreamingServiceKeys.APPLE_TV,
                serviceTag = "Apple TV+",
                fallbackType = MediaType.MOVIE
            ),
            CatalogFeedSpec(
                id = "nfx_series_home",
                title = "Netflix Series",
                url = "$STREAMING_CATALOG_BASE/catalog/series/nfx.json",
                serviceKey = StreamingServiceKeys.NETFLIX,
                serviceTag = "Netflix",
                fallbackType = MediaType.TV_SERIES
            ),
            CatalogFeedSpec(
                id = "amp_home",
                title = "Prime Video Highlights",
                url = "$STREAMING_CATALOG_BASE/catalog/movie/amp.json",
                serviceKey = StreamingServiceKeys.PRIME_VIDEO,
                serviceTag = "Prime Video",
                fallbackType = MediaType.MOVIE
            ),
            CatalogFeedSpec(
                id = "dnp_home",
                title = "Disney+ Favorites",
                url = "$STREAMING_CATALOG_BASE/catalog/movie/dnp.json",
                serviceKey = StreamingServiceKeys.DISNEY_PLUS,
                serviceTag = "Disney+",
                fallbackType = MediaType.MOVIE
            ),
            CatalogFeedSpec(
                id = "hbm_home",
                title = "Max Hits",
                url = "$STREAMING_CATALOG_BASE/catalog/series/hbm.json",
                serviceKey = StreamingServiceKeys.MAX,
                serviceTag = "Max",
                fallbackType = MediaType.TV_SERIES
            ),
            CatalogFeedSpec(
                id = "top_rated_home",
                title = "Top Rated Films",
                url = "$CINEMETA_BASE/catalog/movie/imdbRating.json",
                serviceKey = null,
                serviceTag = null,
                displayStyle = "landscape_featured",
                fallbackType = MediaType.MOVIE
            )
        )
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.primitiveStr(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }

    private fun JsonObject.strList(key: String): List<String> =
        (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

    private fun get(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .get()
            .build()
        fastClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }

    private fun mapMediaType(type: String): MediaType = when (type.lowercase()) {
        "movie" -> MediaType.MOVIE
        "series", "tv" -> MediaType.TV_SERIES
        "anime" -> MediaType.ANIME
        else -> MediaType.OTHER
    }

    private fun stableId(seed: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val CINEMETA_BASE = "https://v3-cinemeta.strem.io"
        private const val STREAMING_CATALOG_BASE = "https://7a82163c306e-stremio-netflix-catalog-addon.baby-beamup.club"
        private const val CACHE_TTL_MS = 10 * 60 * 1000L
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }
}
