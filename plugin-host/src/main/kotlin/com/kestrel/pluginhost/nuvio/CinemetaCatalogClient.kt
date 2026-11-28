// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.nuvio

import com.kestrel.domain.model.ActorCredit
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.TrailerInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class CinemetaCatalogItem(
    val id: String,
    val type: String,
    val name: String,
    val poster: String?,
    val releaseInfo: String?,
    val imdbRating: String?,
    val moviedbId: String?,
    val sourceKind: String = "cinemeta",
    val background: String? = null,
    val logo: String? = null,
    val description: String? = null,
    val genres: List<String> = emptyList()
)

data class CinemetaCatalogSection(
    val id: String,
    val title: String,
    val items: List<CinemetaCatalogItem>
)

data class CinemetaVideoItem(
    val id: String,
    val title: String?,
    val season: Int?,
    val episode: Int?,
    val thumbnail: String?,
    val overview: String?
)

data class CinemetaMetaDetail(
    val id: String,
    val moviedbId: String?,
    val type: String,
    val name: String,
    val poster: String?,
    val background: String?,
    val logo: String?,
    val description: String?,
    val releaseInfo: String?,
    val runtime: String?,
    val imdbRating: String?,
    val genres: List<String>,
    val cast: List<String>,
    val videos: List<CinemetaVideoItem>,
    val director: String? = null,
    val trailers: List<TrailerInfo> = emptyList(),
    val castCredits: List<ActorCredit> = emptyList(),
    val recommendations: List<CinemetaCatalogItem> = emptyList(),
    val contentRating: String? = null,
    val showStatus: String? = null
)

data class ResolvedExternalIds(
    val tmdbId: String? = null,
    val imdbId: String? = null
)

enum class NuvioNiche {
    ANIME,
    BOLLYWOOD_HINDI,
    SOUTH_INDIAN,
    ASIAN_DRAMA,
    FRENCH,
    LATINO_SPANISH,
    PERSIAN,
    GENERAL
}

data class NuvioCatalogProfile(
    val providerId: String,
    val internalName: String,
    val displayName: String,
    val description: String,
    val language: String,
    val supportedTypes: Set<MediaType>,
    val customTmdbApiKey: String? = null
)

/**
 * Metadata & catalog client for Nuvio JS scrapers.
 * Provides niche-aware, type-filtered, per-provider rotated catalogs across
 * Cinemeta, IndiaStreams, AniList, Anime Kitsu, and optional user TMDB keys,
 * while resolving numeric TMDB IDs (moviedb_id / ARM) for playback.
 */
@Singleton
class CinemetaCatalogClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    private data class CachedCatalogs(
        val fetchedAtMs: Long,
        val sections: List<CinemetaCatalogSection>
    )

    private data class CachedEndpoint(
        val fetchedAtMs: Long,
        val items: List<CinemetaCatalogItem>
    )

    private enum class FeedSource {
        CINEMETA,
        INDIASTREAMS,
        KITSU,
        ANILIST_TRENDING,
        ANILIST_POPULAR,
        ANILIST_SCORE,
        ANILIST_AIRING,
        ANILIST_NEW,
        ANILIST_MOVIE_POPULAR,
        ANILIST_MOVIE_SCORE
    }

    private data class RowDescriptor(
        val id: String,
        val mediaType: MediaType,
        val title: String,
        val source: FeedSource,
        val catalogType: String = "movie",
        val catalogId: String = "top",
        val genre: String? = null
    )

    private val providerCatalogCache = ConcurrentHashMap<String, CachedCatalogs>()
    private val endpointCache = ConcurrentHashMap<String, CachedEndpoint>()
    private val metaCache = ConcurrentHashMap<String, CinemetaMetaDetail>()
    private val armTmdbCache = ConcurrentHashMap<String, Pair<String?, String?>>()
    private val externalIdCache = ConcurrentHashMap<String, ResolvedExternalIds>()

    @Volatile
    private var cachedDefaultCatalogs: CachedCatalogs? = null

    fun classifyNiche(
        internalName: String,
        displayName: String,
        description: String,
        language: String,
        supportedTypes: Set<MediaType>
    ): NuvioNiche {
        val text = "$internalName $displayName $description".lowercase()
        val lang = language.trim().lowercase()
        if (ANIME_KEYWORDS.any { it in text } ||
            (supportedTypes == setOf(MediaType.ANIME))
        ) {
            return NuvioNiche.ANIME
        }
        if (SOUTH_INDIAN_KEYWORDS.any { it in text } ||
            lang in setOf("ta", "te", "ml", "kn")
        ) {
            return NuvioNiche.SOUTH_INDIAN
        }
        if (HINDI_KEYWORDS.any { it in text } || lang == "hi") {
            return NuvioNiche.BOLLYWOOD_HINDI
        }
        if (KDRAMA_KEYWORDS.any { it in text } || lang in setOf("ko", "zh")) {
            return NuvioNiche.ASIAN_DRAMA
        }
        if (FRENCH_KEYWORDS.any { it in text } || lang == "fr") {
            return NuvioNiche.FRENCH
        }
        if (LATINO_KEYWORDS.any { it in text } || lang in setOf("es", "pt")) {
            return NuvioNiche.LATINO_SPANISH
        }
        if ("persian" in text || lang == "fa") {
            return NuvioNiche.PERSIAN
        }
        return NuvioNiche.GENERAL
    }

    suspend fun fetchCatalogsForProvider(
        profile: NuvioCatalogProfile,
        page: Int = 1
    ): List<CinemetaCatalogSection> {
        val safePage = page.coerceAtLeast(1)
        val cacheKey = "${profile.providerId}:$safePage"
        val cached = providerCatalogCache[cacheKey]
        if (cached != null &&
            System.currentTimeMillis() - cached.fetchedAtMs < CACHE_TTL_MS &&
            cached.sections.isNotEmpty()
        ) {
            return cached.sections
        }
        val niche = classifyNiche(
            internalName = profile.internalName,
            displayName = profile.displayName,
            description = profile.description,
            language = profile.language,
            supportedTypes = profile.supportedTypes
        )
        val tmdbKey = profile.customTmdbApiKey?.trim()?.takeIf { it.isNotEmpty() }
        if (tmdbKey != null && safePage <= 5) {
            val tmdbSections = runCatching {
                fetchTmdbNicheCatalogs(profile, niche, safePage, tmdbKey)
            }.getOrDefault(emptyList())
            if (tmdbSections.isNotEmpty()) {
                providerCatalogCache[cacheKey] = CachedCatalogs(System.currentTimeMillis(), tmdbSections)
                return tmdbSections
            }
        }
        val pool = selectPoolForNiche(niche, profile.supportedTypes)
        val offset = (profile.providerId.hashCode() and 0x7fffffff)
        val windowSize = if (pool.size <= 4) pool.size else 4
        val selected = rotatedWindow(pool, windowSize, offset)
        var sections = fetchRowDescriptors(selected, safePage)
        if (sections.isEmpty()) {
            val fallbackPool = filterBySupportedTypes(GENERAL_POOL, profile.supportedTypes)
            val fallbackSelected = rotatedWindow(fallbackPool, fallbackPool.size.coerceAtMost(4), offset)
            sections = fetchRowDescriptors(fallbackSelected, safePage)
        }
        if (sections.isNotEmpty()) {
            providerCatalogCache[cacheKey] = CachedCatalogs(System.currentTimeMillis(), sections)
        }
        return sections
    }

    suspend fun fetchHomeCatalogs(): List<CinemetaCatalogSection> {
        val cached = cachedDefaultCatalogs
        if (cached != null && System.currentTimeMillis() - cached.fetchedAtMs < CACHE_TTL_MS && cached.sections.isNotEmpty()) {
            return cached.sections
        }
        val descriptors = listOf(
            RowDescriptor("movie:top", MediaType.MOVIE, "Popular Movies", FeedSource.CINEMETA, "movie", "top"),
            RowDescriptor("series:top", MediaType.TV_SERIES, "Popular Series", FeedSource.CINEMETA, "series", "top"),
            RowDescriptor("movie:imdbRating", MediaType.MOVIE, "Top Rated Movies", FeedSource.CINEMETA, "movie", "imdbRating"),
            RowDescriptor("series:imdbRating", MediaType.TV_SERIES, "Top Rated Series", FeedSource.CINEMETA, "series", "imdbRating")
        )
        val sections = fetchRowDescriptors(descriptors, page = 1)
        if (sections.isNotEmpty()) {
            cachedDefaultCatalogs = CachedCatalogs(System.currentTimeMillis(), sections)
        }
        return sections
    }

    suspend fun searchForProvider(
        query: String,
        profile: NuvioCatalogProfile,
        page: Int = 1
    ): List<CinemetaCatalogItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val niche = classifyNiche(
            internalName = profile.internalName,
            displayName = profile.displayName,
            description = profile.description,
            language = profile.language,
            supportedTypes = profile.supportedTypes
        )
        if (niche == NuvioNiche.ANIME) {
            val animeResults = coroutineScope {
                val aniDeferred = async { runCatching { searchAniList(trimmed, page) }.getOrDefault(emptyList()) }
                val kitsuDeferred = async {
                    if (page == 1) runCatching { searchKitsu(trimmed) }.getOrDefault(emptyList()) else emptyList()
                }
                (aniDeferred.await() + kitsuDeferred.await()).distinctBy { "${it.sourceKind}:${it.id}" }
            }
            if (animeResults.isNotEmpty()) return animeResults
        }
        if (page > 1) return emptyList()
        return search(trimmed)
    }

    suspend fun search(query: String): List<CinemetaCatalogItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val encoded = encode(trimmed)
        return coroutineScope {
            listOf("movie", "series").map { type ->
                async {
                    runCatching {
                        fetchStremioCatalogEndpoint(
                            url = "$CINEMETA_BASE_URL/catalog/$type/top/search=$encoded.json",
                            sourceKind = "cinemeta"
                        )
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten().distinctBy { "${it.type}:${it.id}" }
        }
    }

    suspend fun fetchMeta(type: String, id: String): CinemetaMetaDetail? {
        val key = "$type:$id"
        metaCache[key]?.let { return it }
        val encodedType = encode(type)
        val encodedId = encode(id)
        val raw = runCatching { get("$CINEMETA_BASE_URL/meta/$encodedType/$encodedId.json") }.getOrNull()
            ?: return null
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val metaObj = root["meta"] as? JsonObject ?: return null
        val videos = (metaObj["videos"] as? JsonArray).orEmpty().mapNotNull { el ->
            val v = el as? JsonObject ?: return@mapNotNull null
            val vid = v.str("id") ?: return@mapNotNull null
            CinemetaVideoItem(
                id = vid,
                title = v.str("title") ?: v.str("name"),
                season = v.intVal("season") ?: v.intVal("number"),
                episode = v.intVal("episode"),
                thumbnail = v.str("thumbnail"),
                overview = v.str("overview")
            )
        }
        val resolvedId = metaObj.str("id") ?: id
        val resolvedTitle = metaObj.str("name") ?: id
        val trailers = buildList<TrailerInfo> {
            (metaObj["trailerStreams"] as? JsonArray).orEmpty().forEach { el ->
                val o = el as? JsonObject ?: return@forEach
                val yt = o.str("ytId") ?: return@forEach
                add(
                    TrailerInfo(
                        url = "https://www.youtube.com/watch?v=$yt",
                        title = o.str("title") ?: "$resolvedTitle Trailer",
                        thumbnailUrl = "https://img.youtube.com/vi/$yt/hqdefault.jpg"
                    )
                )
            }
            (metaObj["trailers"] as? JsonArray).orEmpty().forEachIndexed { idx, el ->
                val o = el as? JsonObject ?: return@forEachIndexed
                val yt = o.str("source") ?: return@forEachIndexed
                if (none { it.url.endsWith(yt) }) {
                    add(
                        TrailerInfo(
                            url = "https://www.youtube.com/watch?v=$yt",
                            title = if (idx == 0) "$resolvedTitle Trailer" else (o.str("type") ?: "Trailer ${idx + 1}"),
                            thumbnailUrl = "https://img.youtube.com/vi/$yt/hqdefault.jpg"
                        )
                    )
                }
            }
        }
        val castCredits = ((metaObj["app_extras"] as? JsonObject)?.get("cast") as? JsonArray).orEmpty()
            .mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val actorName = o.str("name") ?: return@mapNotNull null
                ActorCredit(name = actorName, role = o.str("character"), imageUrl = o.str("photo"))
            }
        val resolvedYear = (metaObj.str("releaseInfo") ?: metaObj.primitiveStr("year"))?.take(4)?.toIntOrNull()
        val resolvedTypeStr = metaObj.str("type") ?: type
        var moviedbId = metaObj.primitiveStr("moviedb_id")
        if (moviedbId.isNullOrBlank() && resolvedId.startsWith("tt", ignoreCase = true)) {
            moviedbId = resolveTmdbIdForImdb(
                imdbId = resolvedId,
                title = resolvedTitle,
                year = resolvedYear,
                isMovie = resolvedTypeStr.equals("movie", ignoreCase = true),
                tmdbApiKey = null
            )
        }
        val detail = CinemetaMetaDetail(
            id = resolvedId,
            moviedbId = moviedbId,
            type = resolvedTypeStr,
            name = resolvedTitle,
            poster = metaObj.str("poster"),
            background = metaObj.str("background"),
            logo = metaObj.str("logo"),
            description = metaObj.str("description"),
            releaseInfo = metaObj.str("releaseInfo"),
            runtime = metaObj.str("runtime"),
            imdbRating = metaObj.primitiveStr("imdbRating"),
            genres = metaObj.strList("genres"),
            cast = metaObj.strList("cast"),
            videos = videos,
            director = metaObj.strList("director").takeIf { it.isNotEmpty() }?.joinToString(", ")
                ?: metaObj.str("director"),
            trailers = trailers,
            castCredits = castCredits,
            contentRating = metaObj.str("certification") ?: metaObj.str("contentRating"),
            showStatus = metaObj.str("status")
        )
        metaCache[key] = detail
        return detail
    }

    suspend fun fetchAniListMeta(type: String, id: String): CinemetaMetaDetail? {
        val aniId = id.toIntOrNull() ?: return null
        val query = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                id
                title { romaji english native }
                coverImage { extraLarge large }
                bannerImage
                description
                seasonYear
                duration
                averageScore
                genres
                episodes
              }
            }
        """.trimIndent()
        val payload = JsonObject(mapOf("query" to JsonPrimitive(query), "variables" to JsonObject(mapOf("id" to JsonPrimitive(aniId)))))
        val raw = runCatching { postJson(ANILIST_URL, payload) }.getOrNull() ?: return null
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val data = root["data"] as? JsonObject ?: return null
        val media = data["Media"] as? JsonObject ?: return null
        val titleObj = media["title"] as? JsonObject
        val title = titleObj?.str("english") ?: titleObj?.str("romaji") ?: "Anime $aniId"
        val coverObj = media["coverImage"] as? JsonObject
        val poster = coverObj?.str("extraLarge") ?: coverObj?.str("large")
        val banner = media.str("bannerImage")
        val desc = media.str("description")?.let { Jsoup.parse(it).text() }
        val score = media.intVal("averageScore")
        val score10 = score?.let { (it / 10.0).toString() }
        val epCount = media.intVal("episodes") ?: 12
        val videos = (1..epCount).map { epNum ->
            CinemetaVideoItem(
                id = "ani:$aniId:$epNum",
                title = "Episode $epNum",
                season = 1,
                episode = epNum,
                thumbnail = poster,
                overview = null
            )
        }
        return CinemetaMetaDetail(
            id = "anilist:$aniId",
            moviedbId = null,
            type = type,
            name = title,
            poster = poster,
            background = banner,
            logo = null,
            description = desc,
            releaseInfo = media.primitiveStr("seasonYear"),
            runtime = media.intVal("duration")?.toString(),
            imdbRating = score10,
            genres = media.strList("genres"),
            cast = emptyList(),
            videos = videos
        )
    }

    suspend fun fetchKitsuMeta(type: String, id: String): CinemetaMetaDetail? {
        val url = "https://kitsu.io/api/edge/anime/$id"
        val raw = runCatching { get(url) }.getOrNull() ?: return null
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val data = root["data"] as? JsonObject ?: return null
        val attrs = data["attributes"] as? JsonObject ?: return null
        val title = attrs.str("canonicalTitle") ?: attrs.str("titles")?.let { (it as? JsonObject)?.str("en") } ?: "Anime $id"
        val poster = (attrs["posterImage"] as? JsonObject)?.str("large") ?: (attrs["posterImage"] as? JsonObject)?.str("original")
        val banner = (attrs["coverImage"] as? JsonObject)?.str("large") ?: (attrs["coverImage"] as? JsonObject)?.str("original")
        val desc = attrs.str("synopsis")
        val epCount = attrs.intVal("episodeCount") ?: 12
        val scoreVal = attrs.primitiveStr("averageRating")?.toDoubleOrNull()?.let { (it / 10.0).toString() }
        val videos = (1..epCount).map { epNum ->
            CinemetaVideoItem(
                id = "kitsu:$id:$epNum",
                title = "Episode $epNum",
                season = 1,
                episode = epNum,
                thumbnail = poster,
                overview = null
            )
        }
        return CinemetaMetaDetail(
            id = "kitsu:$id",
            moviedbId = null,
            type = type,
            name = title,
            poster = poster,
            background = banner,
            logo = null,
            description = desc,
            releaseInfo = attrs.str("startDate")?.take(4),
            runtime = attrs.intVal("episodeLength")?.toString(),
            imdbRating = scoreVal,
            genres = emptyList(),
            cast = emptyList(),
            videos = videos
        )
    }

    suspend fun resolveExternalIds(
        title: String,
        year: Int? = null,
        mediaType: MediaType = MediaType.MOVIE,
        rawMediaUrl: String? = null,
        originDataUrl: String? = null,
        tmdbApiKey: String? = null
    ): ResolvedExternalIds {
        val isMovie = mediaType == MediaType.MOVIE
        val hints = listOfNotNull(originDataUrl, rawMediaUrl)
        var imdbId: String? = hints.firstNotNullOfOrNull { s ->
            Regex("(tt\\d{5,12})", RegexOption.IGNORE_CASE).find(s)?.groupValues?.get(1)
        }
        var tmdbId: String? = null
        for (s in hints) {
            when {
                s.startsWith("tmdb:", ignoreCase = true) -> {
                    val seg = s.removePrefix("tmdb:").substringBefore(":").trim()
                    if (seg.all(Char::isDigit) && seg.isNotEmpty()) tmdbId = seg
                }
                s.startsWith("tmdbmeta:", ignoreCase = true) -> {
                    val seg = s.split(":").getOrNull(2)?.trim()
                    if (!seg.isNullOrBlank() && seg.all(Char::isDigit)) tmdbId = seg
                }
                s.startsWith("cinemeta:", ignoreCase = true) -> {
                    val parts = s.split(":")
                    val seg = parts.getOrNull(2)?.trim()
                    if (!seg.isNullOrBlank() && seg.all(Char::isDigit)) tmdbId = seg
                }
                s.startsWith("anilist:", ignoreCase = true) -> {
                    val parts = s.split(":")
                    val aniId = parts.getOrNull(1)?.trim().orEmpty()
                    val hint = parts.getOrNull(2)?.trim()
                    if (!hint.isNullOrBlank() && hint.all(Char::isDigit)) tmdbId = hint
                    if ((tmdbId == null || imdbId == null) && aniId.isNotBlank()) {
                        val (armT, armI) = resolveArmIds("anilist", aniId)
                        if (tmdbId == null) tmdbId = armT
                        if (imdbId == null) imdbId = armI
                    }
                }
                s.startsWith("kitsu:", ignoreCase = true) -> {
                    val parts = s.split(":")
                    val kId = parts.getOrNull(1)?.removePrefix("kitsu:")?.trim().orEmpty()
                    val hint = parts.getOrNull(2)?.trim()
                    if (!hint.isNullOrBlank() && hint.all(Char::isDigit)) tmdbId = hint
                    if ((tmdbId == null || imdbId == null) && kId.isNotBlank()) {
                        val (armT, armI) = resolveArmIds("kitsu", kId)
                        if (tmdbId == null) tmdbId = armT
                        if (imdbId == null) imdbId = armI
                    }
                }
            }
            if (tmdbId != null && imdbId != null) break
        }
        val cleanTitle = cleanSearchTitle(title)
        val cacheKey = listOf(
            imdbId.orEmpty(),
            tmdbId.orEmpty(),
            cleanTitle.lowercase(Locale.US),
            year?.toString().orEmpty(),
            mediaType.name
        ).joinToString("|")
        externalIdCache[cacheKey]?.let { cached ->
            if (!cached.tmdbId.isNullOrBlank() && !cached.imdbId.isNullOrBlank()) return cached
        }
        if (imdbId == null && cleanTitle.isNotBlank()) {
            val cmMatch = findBestCinemetaMatch(cleanTitle, year, isMovie)
            if (cmMatch != null) {
                imdbId = cmMatch.id.takeIf { it.startsWith("tt", ignoreCase = true) }
                if (tmdbId == null) {
                    tmdbId = cmMatch.moviedbId?.takeIf { it.all(Char::isDigit) }
                }
            }
            if (imdbId == null) {
                imdbId = searchImdbSuggestionId(cleanTitle, year, isMovie)
            }
        }
        if (tmdbId == null && imdbId != null) {
            tmdbId = resolveTmdbIdForImdb(
                imdbId = imdbId,
                title = cleanTitle,
                year = year,
                isMovie = isMovie,
                tmdbApiKey = tmdbApiKey
            )
        }
        if (tmdbId == null && cleanTitle.isNotBlank()) {
            tmdbId = if (!tmdbApiKey.isNullOrBlank()) {
                searchTmdbApiByTitle(cleanTitle, year, isMovie, tmdbApiKey)
            } else {
                null
            } ?: searchTmdbWebByTitle(cleanTitle, year, isMovie)
        }
        if (imdbId == null && tmdbId != null) {
            imdbId = resolveImdbIdForTmdb(
                tmdbId = tmdbId,
                title = cleanTitle,
                year = year,
                isMovie = isMovie,
                tmdbApiKey = tmdbApiKey
            )
        }
        val resolved = ResolvedExternalIds(tmdbId = tmdbId, imdbId = imdbId)
        if (tmdbId != null || imdbId != null) {
            externalIdCache[cacheKey] = resolved
        }
        return resolved
    }

    private suspend fun resolveTmdbIdForImdb(
        imdbId: String,
        title: String,
        year: Int?,
        isMovie: Boolean,
        tmdbApiKey: String?
    ): String? {
        if (!tmdbApiKey.isNullOrBlank()) {
            val apiHit = findTmdbIdByImdbApi(imdbId, isMovie, tmdbApiKey)
            if (!apiHit.isNullOrBlank()) return apiHit
        }
        val cmType = if (isMovie) "movie" else "series"
        val cmRaw = runCatching { get("$CINEMETA_BASE_URL/meta/$cmType/${encode(imdbId)}.json") }.getOrNull()
        if (!cmRaw.isNullOrBlank()) {
            val metaObj = runCatching {
                json.parseToJsonElement(cmRaw).jsonObject["meta"] as? JsonObject
            }.getOrNull()
            val cmTmdb = metaObj?.primitiveStr("moviedb_id")?.takeIf { it.all(Char::isDigit) }
            if (!cmTmdb.isNullOrBlank()) return cmTmdb
        }
        val wikidataHit = queryWikidataTmdbByImdb(imdbId, isMovie)
        if (!wikidataHit.isNullOrBlank()) return wikidataHit
        val armHit = resolveArmIds("imdb", imdbId).first
        if (!armHit.isNullOrBlank()) return armHit
        if (title.isNotBlank()) {
            return searchTmdbWebByTitle(title, year, isMovie)
        }
        return null
    }

    private suspend fun resolveImdbIdForTmdb(
        tmdbId: String,
        title: String,
        year: Int?,
        isMovie: Boolean,
        tmdbApiKey: String?
    ): String? {
        if (!tmdbApiKey.isNullOrBlank()) {
            val apiHit = findImdbIdByTmdbApi(tmdbId, isMovie, tmdbApiKey)
            if (!apiHit.isNullOrBlank()) return apiHit
        }
        val wikidataHit = queryWikidataImdbByTmdb(tmdbId, isMovie)
        if (!wikidataHit.isNullOrBlank()) return wikidataHit
        return null
    }

    private suspend fun findTmdbIdByImdbApi(imdbId: String, isMovie: Boolean, apiKey: String): String? {
        val type = if (isMovie) "movie" else "tv"
        val url = "https://api.themoviedb.org/3/find/$imdbId?api_key=$apiKey&external_source=imdb_id"
        val raw = runCatching { get(url) }.getOrNull() ?: return null
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val key = if (isMovie) "movie_results" else "tv_results"
        val arr = root[key] as? JsonArray ?: return null
        val first = arr.firstOrNull() as? JsonObject ?: return null
        return first.primitiveStr("id")
    }

    private suspend fun findImdbIdByTmdbApi(tmdbId: String, isMovie: Boolean, apiKey: String): String? {
        val type = if (isMovie) "movie" else "tv"
        val url = "https://api.themoviedb.org/3/$type/$tmdbId/external_ids?api_key=$apiKey"
        val raw = runCatching { get(url) }.getOrNull() ?: return null
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        return root.primitiveStr("imdb_id")
    }

    private suspend fun searchTmdbApiByTitle(title: String, year: Int?, isMovie: Boolean, apiKey: String): String? {
        val type = if (isMovie) "movie" else "tv"
        val encoded = encode(title)
        val yearParam = if (year != null) {
            if (isMovie) "&primary_release_year=$year" else "&first_air_date_year=$year"
        } else ""
        val url = "https://api.themoviedb.org/3/search/$type?api_key=$apiKey&query=$encoded$yearParam"
        val raw = runCatching { get(url) }.getOrNull() ?: return null
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val arr = root["results"] as? JsonArray ?: return null
        val first = arr.firstOrNull() as? JsonObject ?: return null
        return first.primitiveStr("id")
    }

    private suspend fun searchTmdbWebByTitle(title: String, year: Int?, isMovie: Boolean): String? {
        val type = if (isMovie) "movie" else "tv"
        val encoded = encode(title)
        val url = "https://www.themoviedb.org/search?query=$encoded"
        val html = runCatching { getHtml(url) }.getOrNull() ?: return null
        val doc = Jsoup.parse(html)
        val card = doc.select(".results.flex_results .card.style_1, .search_results .media_item").first()
            ?: doc.select("a[href*=\"/$type/\"]").first() ?: return null
        val href = card.attr("href").ifBlank { card.select("a").attr("href") }
        val segs = href.split("/")
        return segs.lastOrNull { it.all(Char::isDigit) }
    }

    private suspend fun queryWikidataTmdbByImdb(imdbId: String, isMovie: Boolean): String? {
        val prop = if (isMovie) "P4947" else "P4983"
        val sparql = "SELECT ?val WHERE { ?item wdt:P345 \"$imdbId\" . ?item wdt:$prop ?val . }"
        val url = "https://query.wikidata.org/sparql?query=${encode(sparql)}&format=json"
        val raw = runCatching { get(url) }.getOrNull() ?: return null
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val bindings = ((root["results"] as? JsonObject)?.get("bindings") as? JsonArray).orEmpty()
        val first = bindings.firstOrNull() as? JsonObject
        val valObj = first?.get("val") as? JsonObject
        return valObj?.str("value")?.takeIf { it.all(Char::isDigit) }
    }

    private suspend fun queryWikidataImdbByTmdb(tmdbId: String, isMovie: Boolean): String? {
        val prop = if (isMovie) "P4947" else "P4983"
        val sparql = "SELECT ?imdb WHERE { ?item wdt:$prop \"$tmdbId\" . ?item wdt:P345 ?imdb . }"
        val url = "https://query.wikidata.org/sparql?query=${encode(sparql)}&format=json"
        val raw = runCatching { get(url) }.getOrNull() ?: return null
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val bindings = ((root["results"] as? JsonObject)?.get("bindings") as? JsonArray).orEmpty()
        val first = bindings.firstOrNull() as? JsonObject
        val imdbObj = first?.get("imdb") as? JsonObject
        return imdbObj?.str("value")?.takeIf { it.startsWith("tt", ignoreCase = true) }
    }

    private suspend fun findBestCinemetaMatch(title: String, year: Int?, isMovie: Boolean): CinemetaCatalogItem? {
        val encoded = encode(title)
        val type = if (isMovie) "movie" else "series"
        val results = runCatching {
            fetchStremioCatalogEndpoint("$CINEMETA_BASE_URL/catalog/$type/top/search=$encoded.json", "cinemeta")
        }.getOrDefault(emptyList())
        if (results.isEmpty()) return null
        val normTarget = normalizeTitle(title)
        var best: CinemetaCatalogItem? = null
        var bestScore = -1
        for (item in results) {
            val normItem = normalizeTitle(item.name)
            var score = 0
            if (normItem == normTarget) score += 100
            else if (normItem.contains(normTarget) || normTarget.contains(normItem)) score += 50
            else continue
            if (year != null && item.releaseInfo != null) {
                val y = item.releaseInfo.take(4).toIntOrNull()
                if (y != null) {
                    val diff = kotlin.math.abs(year - y)
                    if (diff == 0) score += 40 else if (diff == 1) score += 15
                }
            }
            if (score > bestScore) {
                bestScore = score
                best = item
            }
        }
        return best ?: results.firstOrNull()
    }

    private suspend fun searchImdbSuggestionId(title: String, year: Int?, isMovie: Boolean): String? {
        val slug = cleanSearchTitle(title)
        if (slug.isBlank()) return null
        val firstChar = slug.firstOrNull()?.takeIf { it.isLetterOrDigit() }?.lowercaseChar() ?: 'x'
        val url = "https://v3.sg.media-imdb.com/suggestion/$firstChar/${URLEncoder.encode(slug, "UTF-8")}.json"
        val raw = runCatching { get(url) }.getOrNull() ?: return null
        val arr = runCatching { json.parseToJsonElement(raw).jsonObject["d"] as? JsonArray }.getOrNull()
            ?: return null
        val normTarget = normalizeTitle(title)
        var bestId: String? = null
        var bestScore = -1
        for (el in arr) {
            val o = el as? JsonObject ?: continue
            val id = o.str("id")?.takeIf { it.startsWith("tt", ignoreCase = true) } ?: continue
            val label = o.str("l").orEmpty()
            val qid = o.str("qid").orEmpty().lowercase(Locale.US)
            val y = o.intVal("y")
            var score = 0
            val normLabel = normalizeTitle(label)
            if (normLabel == normTarget) score += 100
            else if (normLabel.contains(normTarget) || normTarget.contains(normLabel)) score += 50
            if (isMovie && qid == "movie") score += 25
            if (!isMovie && (qid == "tvseries" || qid == "tvminiseries")) score += 25
            if (year != null && y != null) {
                val diff = kotlin.math.abs(year - y)
                if (diff == 0) score += 40 else if (diff == 1) score += 15
            }
            if (score > bestScore) {
                bestScore = score
                bestId = id
            }
        }
        return bestId
    }

    private suspend fun searchAniList(query: String, page: Int): List<CinemetaCatalogItem> {
        val gql = """
            query (${'$'}page: Int, ${'$'}search: String) {
              Page(page: ${'$'}page, perPage: 20) {
                media(search: ${'$'}search, type: ANIME) {
                  id
                  title { romaji english }
                  coverImage { large }
                  bannerImage
                  seasonYear
                  averageScore
                }
              }
            }
        """.trimIndent()
        val payload = JsonObject(mapOf("query" to JsonPrimitive(gql), "variables" to JsonObject(mapOf("page" to JsonPrimitive(page), "search" to JsonPrimitive(query)))))
        val raw = runCatching { postJson(ANILIST_URL, payload) }.getOrNull() ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyList()
        val data = root["data"] as? JsonObject ?: return emptyList()
        val pageObj = data["Page"] as? JsonObject ?: return emptyList()
        val mediaList = pageObj["media"] as? JsonArray ?: return emptyList()
        return mediaList.mapNotNull { el ->
            val m = el as? JsonObject ?: return@mapNotNull null
            val id = m.intVal("id")?.toString() ?: return@mapNotNull null
            val tObj = m["title"] as? JsonObject
            val name = tObj?.str("english") ?: tObj?.str("romaji") ?: "Anime $id"
            val poster = (m["coverImage"] as? JsonObject)?.str("large")
            val banner = m.str("bannerImage")
            val year = m.primitiveStr("seasonYear")
            val score = m.intVal("averageScore")?.let { (it / 10.0).toString() }
            CinemetaCatalogItem(
                id = id,
                type = "anime",
                name = name,
                poster = poster,
                releaseInfo = year,
                imdbRating = score,
                moviedbId = null,
                background = banner,
                sourceKind = "anilist"
            )
        }
    }

    private suspend fun searchKitsu(query: String): List<CinemetaCatalogItem> {
        val url = "https://kitsu.io/api/edge/anime?filter[text]=${encode(query)}&page[limit]=12"
        val raw = runCatching { get(url) }.getOrNull() ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyList()
        val data = root["data"] as? JsonArray ?: return emptyList()
        return data.mapNotNull { el ->
            val item = el as? JsonObject ?: return@mapNotNull null
            val id = item.str("id") ?: return@mapNotNull null
            val attrs = item["attributes"] as? JsonObject ?: return@mapNotNull null
            val name = attrs.str("canonicalTitle") ?: attrs.str("titles")?.let { (it as? JsonObject)?.str("en") } ?: "Anime $id"
            val poster = (attrs["posterImage"] as? JsonObject)?.str("large")
            val banner = (attrs["coverImage"] as? JsonObject)?.str("large")
            val year = attrs.str("startDate")?.take(4)
            val score = attrs.primitiveStr("averageRating")?.toDoubleOrNull()?.let { (it / 10.0).toString() }
            CinemetaCatalogItem(
                id = id,
                type = "anime",
                name = name,
                poster = poster,
                releaseInfo = year,
                imdbRating = score,
                moviedbId = null,
                background = banner,
                sourceKind = "kitsu"
            )
        }
    }

    private suspend fun fetchAniListCatalog(
        sort: String,
        status: String?,
        format: String?,
        page: Int
    ): List<CinemetaCatalogItem> {
        val gql = """
            query (${'$'}page: Int, ${'$'}sort: [MediaSort], ${'$'}status: MediaStatus, ${'$'}format: MediaFormat) {
              Page(page: ${'$'}page, perPage: 20) {
                media(sort: ${'$'}sort, status: ${'$'}status, format: ${'$'}format, type: ANIME) {
                  id
                  title { romaji english }
                  coverImage { large }
                  bannerImage
                  seasonYear
                  averageScore
                }
              }
            }
        """.trimIndent()
        val vars = buildMap {
            put("page", JsonPrimitive(page))
            put("sort", JsonArray(listOf(JsonPrimitive(sort))))
            if (!status.isNullOrBlank()) put("status", JsonPrimitive(status))
            if (!format.isNullOrBlank()) put("format", JsonPrimitive(format))
        }
        val payload = JsonObject(mapOf("query" to JsonPrimitive(gql), "variables" to JsonObject(vars)))
        val raw = runCatching { postJson(ANILIST_URL, payload) }.getOrNull() ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyList()
        val data = root["data"] as? JsonObject ?: return emptyList()
        val pageObj = data["Page"] as? JsonObject ?: return emptyList()
        val mediaList = pageObj["media"] as? JsonArray ?: return emptyList()
        return mediaList.mapNotNull { el ->
            val m = el as? JsonObject ?: return@mapNotNull null
            val id = m.intVal("id")?.toString() ?: return@mapNotNull null
            val tObj = m["title"] as? JsonObject
            val name = tObj?.str("english") ?: tObj?.str("romaji") ?: "Anime $id"
            val poster = (m["coverImage"] as? JsonObject)?.str("large")
            val banner = m.str("bannerImage")
            val year = m.primitiveStr("seasonYear")
            val score = m.intVal("averageScore")?.let { (it / 10.0).toString() }
            CinemetaCatalogItem(
                id = id,
                type = "anime",
                name = name,
                poster = poster,
                releaseInfo = year,
                imdbRating = score,
                moviedbId = null,
                background = banner,
                sourceKind = "anilist"
            )
        }
    }

    private suspend fun fetchTmdbNicheCatalogs(
        profile: NuvioCatalogProfile,
        niche: NuvioNiche,
        page: Int,
        apiKey: String
    ): List<CinemetaCatalogSection> {
        val type = if (niche == NuvioNiche.ANIME) "tv" else "movie"
        val sort = when (niche) {
            NuvioNiche.ANIME -> "popularity.desc"
            NuvioNiche.SOUTH_INDIAN, NuvioNiche.BOLLYWOOD_HINDI -> "vote_count.desc"
            else -> "popularity.desc"
        }
        val withOriginalLanguage = when (niche) {
            NuvioNiche.SOUTH_INDIAN -> "ta|te|ml|kn"
            NuvioNiche.BOLLYWOOD_HINDI -> "hi"
            NuvioNiche.ASIAN_DRAMA -> "ko|zh|ja"
            NuvioNiche.FRENCH -> "fr"
            NuvioNiche.LATINO_SPANISH -> "es|pt"
            NuvioNiche.PERSIAN -> "fa"
            else -> null
        }
        val url = buildString {
            append("https://api.themoviedb.org/3/discover/$type?api_key=$apiKey&sort_by=$sort&page=$page")
            if (withOriginalLanguage != null) {
                append("&with_original_language=$withOriginalLanguage")
            }
        }
        val raw = runCatching { get(url) }.getOrNull() ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyList()
        val results = root["results"] as? JsonArray ?: return emptyList()
        val items = results.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val tmdbId = obj.primitiveStr("id") ?: return@mapNotNull null
            val title = obj.str("title") ?: obj.str("name") ?: return@mapNotNull null
            val posterPath = obj.str("poster_path")
            val poster = if (!posterPath.isNullOrBlank()) "https://image.tmdb.org/t/p/w500$posterPath" else null
            val release = obj.str("release_date") ?: obj.str("first_air_date")
            val rating = obj.primitiveStr("vote_average")
            CinemetaCatalogItem(
                id = tmdbId,
                type = if (type == "tv") "series" else "movie",
                name = title,
                poster = poster,
                releaseInfo = release,
                imdbRating = rating,
                moviedbId = tmdbId,
                sourceKind = "cinemeta"
            )
        }
        if (items.isEmpty()) return emptyList()
        val titleText = when (niche) {
            NuvioNiche.ANIME -> "Trending Anime (TMDB)"
            NuvioNiche.SOUTH_INDIAN -> "South Indian Hits (TMDB)"
            NuvioNiche.BOLLYWOOD_HINDI -> "Bollywood Highlights (TMDB)"
            NuvioNiche.ASIAN_DRAMA -> "Asian Dramas (TMDB)"
            NuvioNiche.FRENCH -> "French Cinema (TMDB)"
            NuvioNiche.LATINO_SPANISH -> "Latino Cinema (TMDB)"
            NuvioNiche.PERSIAN -> "Persian Cinema (TMDB)"
            NuvioNiche.GENERAL -> "Trending Highlights (TMDB)"
        }
        return listOf(CinemetaCatalogSection(id = "tmdb_niche_$page", title = titleText, items = items))
    }

    // ---- row / pool helpers -------------------------------------------------------------------

    private fun selectPoolForNiche(niche: NuvioNiche, types: Set<MediaType>): List<RowDescriptor> {
        val base = when (niche) {
            NuvioNiche.ANIME -> ANIME_POOL
            NuvioNiche.BOLLYWOOD_HINDI, NuvioNiche.SOUTH_INDIAN -> INDIAN_POOL
            NuvioNiche.ASIAN_DRAMA -> ASIAN_DRAMA_POOL
            else -> GENERAL_POOL
        }
        return filterBySupportedTypes(base, types)
            .ifEmpty { filterBySupportedTypes(GENERAL_POOL, types) }
            .ifEmpty { GENERAL_POOL }
    }

    private fun filterBySupportedTypes(pool: List<RowDescriptor>, types: Set<MediaType>): List<RowDescriptor> {
        if (types.isEmpty()) return pool
        return pool.filter { d ->
            d.mediaType in types ||
                (d.mediaType == MediaType.ANIME && (MediaType.TV_SERIES in types || MediaType.MOVIE in types)) ||
                (d.mediaType == MediaType.TV_SERIES && MediaType.ANIME in types)
        }
    }

    private fun <T> rotatedWindow(pool: List<T>, size: Int, offset: Int): List<T> {
        if (pool.isEmpty() || size <= 0) return emptyList()
        val take = size.coerceAtMost(pool.size)
        val start = offset % pool.size
        return List(take) { i -> pool[(start + i) % pool.size] }
    }

    private suspend fun fetchRowDescriptors(
        descriptors: List<RowDescriptor>,
        page: Int
    ): List<CinemetaCatalogSection> = coroutineScope {
        descriptors.map { d ->
            async {
                runCatching {
                    val items = fetchRowItems(d, page)
                    if (items.isEmpty()) null else CinemetaCatalogSection(id = d.id, title = d.title, items = items)
                }.getOrNull()
            }
        }.awaitAll().filterNotNull()
    }

    private suspend fun fetchRowItems(d: RowDescriptor, page: Int): List<CinemetaCatalogItem> = when (d.source) {
        FeedSource.CINEMETA ->
            fetchStremioCatalogEndpoint(stremioCatalogUrl(CINEMETA_BASE_URL, d, page), "cinemeta")
        FeedSource.INDIASTREAMS ->
            fetchStremioCatalogEndpoint(stremioCatalogUrl(INDIASTREAMS_BASE_URL, d, page), "cinemeta")
        FeedSource.KITSU ->
            fetchStremioCatalogEndpoint(stremioCatalogUrl(KITSU_BASE_URL, d, page), "kitsu")
        FeedSource.ANILIST_TRENDING -> fetchAniListCatalog("TRENDING_DESC", null, null, page)
        FeedSource.ANILIST_POPULAR -> fetchAniListCatalog("POPULARITY_DESC", null, null, page)
        FeedSource.ANILIST_SCORE -> fetchAniListCatalog("SCORE_DESC", null, null, page)
        FeedSource.ANILIST_AIRING -> fetchAniListCatalog("POPULARITY_DESC", "RELEASING", null, page)
        FeedSource.ANILIST_NEW -> fetchAniListCatalog("START_DATE_DESC", "RELEASING", null, page)
        FeedSource.ANILIST_MOVIE_POPULAR -> fetchAniListCatalog("POPULARITY_DESC", null, "MOVIE", page)
        FeedSource.ANILIST_MOVIE_SCORE -> fetchAniListCatalog("SCORE_DESC", null, "MOVIE", page)
    }

    private fun stremioCatalogUrl(base: String, d: RowDescriptor, page: Int): String {
        val extras = buildList {
            d.genre?.let { add("genre=${encode(it)}") }
            if (page > 1) add("skip=${(page - 1) * STREMIO_PAGE_SIZE}")
        }
        val extraPath = if (extras.isEmpty()) "" else "/" + extras.joinToString("&")
        return "$base/catalog/${d.catalogType}/${d.catalogId}$extraPath.json"
    }

    private suspend fun fetchStremioCatalogEndpoint(url: String, sourceKind: String): List<CinemetaCatalogItem> {
        val cached = endpointCache[url]
        if (cached != null && System.currentTimeMillis() - cached.fetchedAtMs < CACHE_TTL_MS) {
            return cached.items
        }
        val raw = get(url)
        val root = json.parseToJsonElement(raw).jsonObject
        val metas = root["metas"] as? JsonArray ?: return emptyList()
        val items = metas.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val rawId = obj.str("id") ?: obj.str("imdb_id") ?: return@mapNotNull null
            val itemName = obj.str("name") ?: return@mapNotNull null
            CinemetaCatalogItem(
                id = if (sourceKind == "kitsu") rawId.removePrefix("kitsu:") else rawId,
                type = obj.str("type") ?: "movie",
                name = itemName,
                poster = obj.str("poster"),
                releaseInfo = obj.str("releaseInfo") ?: obj.primitiveStr("year"),
                imdbRating = obj.primitiveStr("imdbRating"),
                moviedbId = obj.primitiveStr("moviedb_id"),
                sourceKind = sourceKind,
                background = obj.str("background"),
                logo = obj.str("logo"),
                description = obj.str("description"),
                genres = obj.strList("genres").ifEmpty { obj.strList("genre") }
            )
        }.take(30)
        if (items.isNotEmpty()) {
            endpointCache[url] = CachedEndpoint(System.currentTimeMillis(), items)
        }
        return items
    }

    // ---- id / title helpers ---------------------------------------------------------------------

    /** Maps an AniList / Kitsu / IMDb id to (tmdbId, imdbId) through the ARM id-mapping service. */
    private suspend fun resolveArmIds(source: String, id: String): Pair<String?, String?> {
        val key = "$source:$id"
        armTmdbCache[key]?.let { return it }
        val url = "https://arm.haglund.dev/api/v2/ids?source=${encode(source)}&id=${encode(id)}"
        val raw = runCatching { get(url) }.getOrNull() ?: return null to null
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null to null
        val tmdb = root.primitiveStr("themoviedb")?.takeIf { it.all(Char::isDigit) }
        val imdb = root.primitiveStr("imdb")?.takeIf { it.startsWith("tt", ignoreCase = true) }
        val result: Pair<String?, String?> = tmdb to imdb
        if (tmdb != null || imdb != null) armTmdbCache[key] = result
        return result
    }

    private fun cleanSearchTitle(raw: String): String =
        raw.replace(Regex("\\[[^\\]]*]|\\([^)]*\\)"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun normalizeTitle(raw: String): String =
        raw.lowercase(Locale.US)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .get()
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} from $url")
            resp.body?.string().orEmpty()
        }
    }

    private suspend fun getHtml(url: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,*/*")
            .get()
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} from $url")
            resp.body?.string().orEmpty()
        }
    }

    private suspend fun postJson(url: String, jsonBody: JsonObject): String = withContext(Dispatchers.IO) {
        val body = json.encodeToString(JsonObject.serializer(), jsonBody)
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .post(body)
            .build()
        okHttpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} from $url")
            resp.body?.string().orEmpty()
        }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.primitiveStr(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }

    private fun JsonObject.intVal(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.strList(key: String): List<String> =
        (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

    companion object {
        private const val CINEMETA_BASE_URL = "https://v3-cinemeta.strem.io"
        private const val INDIASTREAMS_BASE_URL = "https://indiastreams.rdata.in"
        private const val KITSU_BASE_URL = "https://anime-kitsu.strem.fun"
        private const val ANILIST_URL = "https://graphql.anilist.co"
        private const val CACHE_TTL_MS = 5 * 60 * 1000L
        private const val STREMIO_PAGE_SIZE = 50
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        private val ANIME_KEYWORDS = listOf(
            "anime", "hianime", "anidb", "anikoto", "allanime", "animekai", "animepahe",
            "animelok", "animesdigital", "allwish", "all-wish", "toonhub", "kurage",
            "cartoon", "otaku", "donghua"
        )
        private val HINDI_KEYWORDS = listOf(
            "desi", "hindi", "hindmoviez", "bollywood", "hdmovie2", "flixindia",
            "moviesdrive", "movieblast", "movies4u", "allmovieland", "vegamovies",
            "hdhub", "4khdhub", "einthusan", "moonflix", "ctgmovies", "hdghar",
            "movieshunt", "zinkmovie"
        )
        private val SOUTH_INDIAN_KEYWORDS = listOf(
            "tamil", "tamilblasters", "tamilian", "tamilmv", "isaidub", "moviesda",
            "telugu", "malayalam", "kannada"
        )
        private val KDRAMA_KEYWORDS = listOf(
            "dramafull", "kdrama", "kisskh", "dramacool", "dorama", "asian drama"
        )
        private val FRENCH_KEYWORDS = listOf(
            "movix", "nakios", "purstream", "wiflix", "vostfr", "frenchstream",
            "streamingvf", "papadustream", "french"
        )
        private val LATINO_KEYWORDS = listOf(
            "latino", "cuevana", "pelis", "cinecalidad"
        )

        private val ANIME_POOL = listOf(
            RowDescriptor("anime_trending", MediaType.ANIME, "Trending Anime", FeedSource.ANILIST_TRENDING),
            RowDescriptor("anime_popular", MediaType.ANIME, "Popular Anime", FeedSource.ANILIST_POPULAR),
            RowDescriptor("anime_score", MediaType.ANIME, "Top Rated Anime", FeedSource.ANILIST_SCORE),
            RowDescriptor("anime_airing", MediaType.ANIME, "Top Airing Anime", FeedSource.ANILIST_AIRING),
            RowDescriptor("anime_new", MediaType.ANIME, "New Anime", FeedSource.ANILIST_NEW),
            RowDescriptor("anime_mov_pop", MediaType.MOVIE, "Popular Anime Movies", FeedSource.ANILIST_MOVIE_POPULAR),
            RowDescriptor("anime_mov_top", MediaType.MOVIE, "Top Rated Anime Movies", FeedSource.ANILIST_MOVIE_SCORE),
            RowDescriptor("kitsu_trending", MediaType.ANIME, "Kitsu Trending Anime", FeedSource.KITSU, "anime", "kitsu-anime-trending"),
            RowDescriptor("kitsu_airing", MediaType.ANIME, "Kitsu Top Airing", FeedSource.KITSU, "anime", "kitsu-anime-airing")
        )

        private val INDIAN_POOL = listOf(
            RowDescriptor("in_trending_mov", MediaType.MOVIE, "Trending Movies in India", FeedSource.INDIASTREAMS, "movie", "trendingmovies"),
            RowDescriptor("in_trending_tv", MediaType.TV_SERIES, "Trending Series in India", FeedSource.INDIASTREAMS, "series", "trendingtv"),
            RowDescriptor("in_hstzee_mov", MediaType.MOVIE, "Hotstar, SonyLiv & Zee5 Movies", FeedSource.INDIASTREAMS, "movie", "hstzee"),
            RowDescriptor("in_hstzee_tv", MediaType.TV_SERIES, "Hotstar, SonyLiv & Zee5 Series", FeedSource.INDIASTREAMS, "series", "hstzeetv"),
            RowDescriptor("in_nfxprm_mov", MediaType.MOVIE, "Popular on Netflix & Prime", FeedSource.INDIASTREAMS, "movie", "nfxprm"),
            RowDescriptor("in_nfxprm_tv", MediaType.TV_SERIES, "Series on Netflix & Prime", FeedSource.INDIASTREAMS, "series", "nfxprmtv"),
            RowDescriptor("in_rec_mov", MediaType.MOVIE, "Recommended Indian Movies", FeedSource.INDIASTREAMS, "movie", "recmov"),
            RowDescriptor("in_rec_tv", MediaType.TV_SERIES, "Recommended Indian Series", FeedSource.INDIASTREAMS, "series", "atpmub")
        )

        private val ASIAN_DRAMA_POOL = listOf(
            RowDescriptor("cm_series_drama", MediaType.TV_SERIES, "Drama Series", FeedSource.CINEMETA, "series", "top", "Drama"),
            RowDescriptor("cm_series_romance", MediaType.TV_SERIES, "Romance Series", FeedSource.CINEMETA, "series", "top", "Romance"),
            RowDescriptor("cm_series_mystery", MediaType.TV_SERIES, "Mystery & Thriller Series", FeedSource.CINEMETA, "series", "top", "Mystery"),
            RowDescriptor("cm_series_new", MediaType.TV_SERIES, "New Series", FeedSource.CINEMETA, "series", "year"),
            RowDescriptor("cm_movie_drama", MediaType.MOVIE, "Drama Movies", FeedSource.CINEMETA, "movie", "top", "Drama"),
            RowDescriptor("cm_movie_romance", MediaType.MOVIE, "Romance Movies", FeedSource.CINEMETA, "movie", "top", "Romance"),
            RowDescriptor("cm_series_top", MediaType.TV_SERIES, "Popular Series", FeedSource.CINEMETA, "series", "top"),
            RowDescriptor("cm_series_rated", MediaType.TV_SERIES, "Top Rated Series", FeedSource.CINEMETA, "series", "imdbRating")
        )

        private val GENERAL_POOL = listOf(
            RowDescriptor("cm_mov_top", MediaType.MOVIE, "Popular Movies", FeedSource.CINEMETA, "movie", "top"),
            RowDescriptor("cm_tv_top", MediaType.TV_SERIES, "Popular Series", FeedSource.CINEMETA, "series", "top"),
            RowDescriptor("cm_mov_rated", MediaType.MOVIE, "Top Rated Movies", FeedSource.CINEMETA, "movie", "imdbRating"),
            RowDescriptor("cm_tv_rated", MediaType.TV_SERIES, "Top Rated Series", FeedSource.CINEMETA, "series", "imdbRating"),
            RowDescriptor("cm_mov_new", MediaType.MOVIE, "New Movies", FeedSource.CINEMETA, "movie", "year"),
            RowDescriptor("cm_tv_new", MediaType.TV_SERIES, "New Series", FeedSource.CINEMETA, "series", "year"),
            RowDescriptor("cm_mov_action", MediaType.MOVIE, "Action Movies", FeedSource.CINEMETA, "movie", "top", "Action"),
            RowDescriptor("cm_tv_action", MediaType.TV_SERIES, "Action Series", FeedSource.CINEMETA, "series", "top", "Action"),
            RowDescriptor("cm_mov_scifi", MediaType.MOVIE, "Sci-Fi Movies", FeedSource.CINEMETA, "movie", "top", "Sci-Fi"),
            RowDescriptor("cm_tv_scifi", MediaType.TV_SERIES, "Sci-Fi Series", FeedSource.CINEMETA, "series", "top", "Sci-Fi"),
            RowDescriptor("cm_mov_thriller", MediaType.MOVIE, "Thriller Movies", FeedSource.CINEMETA, "movie", "top", "Thriller"),
            RowDescriptor("cm_tv_crime", MediaType.TV_SERIES, "Crime Series", FeedSource.CINEMETA, "series", "top", "Crime"),
            RowDescriptor("cm_mov_comedy", MediaType.MOVIE, "Comedy Movies", FeedSource.CINEMETA, "movie", "top", "Comedy"),
            RowDescriptor("cm_tv_drama", MediaType.TV_SERIES, "Drama Series", FeedSource.CINEMETA, "series", "top", "Drama"),
            RowDescriptor("cm_mov_adventure", MediaType.MOVIE, "Adventure Movies", FeedSource.CINEMETA, "movie", "top", "Adventure"),
            RowDescriptor("cm_mov_horror", MediaType.MOVIE, "Horror Movies", FeedSource.CINEMETA, "movie", "top", "Horror")
        )
    }
}
