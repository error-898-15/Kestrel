// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.metaaddons

import com.kestrel.domain.model.ActorCredit
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.MetaAddons
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.model.TrailerInfo
import com.kestrel.pluginhost.nuvio.CinemetaCatalogClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
 * Metadata + catalog engine built on Stremio addons (see [MetaAddonConfig]).
 *
 *  1. [enrich]: fills plot, artwork, logo, cast (with photos), director, rating, age rating, trailers
 *     and episode data (names, thumbnails, overviews, air dates) of any opened title.
 *     Playback identity (ids, urls, episode data urls) is never touched.
 *  2. [serviceRows]: catalog rows of a streaming service (Netflix, Prime Video, ...).
 *  3. [loadVirtualDetails]: details of a title that came from a service catalog (no installed
 *     provider owns it). Playback for those titles is resolved through the installed providers.
 *
 * Everything is manifest driven, defensive (any addon failing is just skipped) and cached.
 */
@Singleton
class MetaAddonHub @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val cinemeta: CinemetaCatalogClient
) {

    // ---------------------------------------------------------------- internal models

    private class LoadedAddon(
        val name: String,
        val baseUrl: String,
        val manifest: JsonObject,
        val fetchedAt: Long
    )

    private class CatalogDesc(val type: String, val id: String, val name: String, val supportsSkip: Boolean)

    private class ExtIds(val imdb: String?, val tmdb: String?, val kitsu: String? = null)

    private class Endpoint(val name: String, val base: String, val prefixes: List<String>)

    private class ParsedVideo(
        val season: Int?,
        val episode: Int?,
        val title: String?,
        val overview: String?,
        val thumbnail: String?,
        val airMs: Long?,
        val rating: Double?,
        val runtime: Int?
    )

    private class ParsedDoc(
        val source: String,
        val name: String?,
        val description: String?,
        val poster: String?,
        val background: String?,
        val logo: String?,
        val year: Int?,
        val runtime: Int?,
        val imdbRating: Double?,
        val genres: List<String>,
        val cast: List<ActorCredit>,
        val directors: List<String>,
        val trailers: List<TrailerInfo>,
        val certification: String?,
        val status: String?,
        val videos: List<ParsedVideo>,
        val recommendations: List<MediaSummary>,
        val imdbId: String?,
        /** True for docs that describe a single season (Kitsu lists every season as its own entry). */
        val seasonLocal: Boolean = false
    )

    private class RatingHint(val imdb: Double?, val age: String?)

    private class CachedDocs(val at: Long, val docs: List<ParsedDoc>)

    private class OrderedRow(val order: Int, val row: CatalogRow)

    private class VideoIndex(
        val byKey: Map<Long, ParsedVideo>,
        val absolute: Map<Int, ParsedVideo>,
        val seasonLocal: Boolean
    )

    /** Trailers (YouTubio / Streailer) and similar titles (More Like This) found for one title. */
    private class Extras(val trailers: List<TrailerInfo>, val similar: List<MediaSummary>) {
        fun isEmpty(): Boolean = trailers.isEmpty() && similar.isEmpty()
    }

    private class ServiceCodes(val streamingCatalogsId: String, val plusCode: String)

    /** A title split into its searchable base name and the season it names ("Show Season 2"). */
    private class SeasonTitle(val base: String, val season: Int?)

    // ---------------------------------------------------------------- caches

    private val manifests = ConcurrentHashMap<String, LoadedAddon>()
    private val manifestMisses = ConcurrentHashMap<String, Long>()
    private val docCache = ConcurrentHashMap<String, CachedDocs>()
    private val idCache = ConcurrentHashMap<String, ExtIds>()
    private val rowCache = ConcurrentHashMap<StreamingServiceFilter, Pair<Long, List<CatalogRow>>>()

    // ================================================================ PUBLIC API

    /** Catalog rows for one streaming service, served by the Stremio catalog addons. */
    suspend fun serviceRows(service: StreamingServiceFilter): List<CatalogRow> =
        withContext(Dispatchers.IO) {
            val codes = SERVICE_CODES[service]
            if (codes == null && service != StreamingServiceFilter.ANIME) return@withContext emptyList()
            val now = System.currentTimeMillis()
            val cached = rowCache[service]
            if (cached != null && now - cached.first < ROW_TTL_MS) return@withContext cached.second
            val rows = withTimeoutOrNull(SERVICE_BUDGET_MS) {
                if (codes == null) buildAnimeRows() else buildServiceRows(service, codes)
            }.orEmpty()
            if (rows.isNotEmpty()) rowCache[service] = now to rows
            rows
        }

    /** Fills metadata of [details] from the addons. Returns [details] itself when nothing changed. */
    suspend fun enrich(details: MediaDetails): MediaDetails = withContext(Dispatchers.IO) {
        if (details.providerId == MetaAddons.PROVIDER_ID) return@withContext details
        if (details.type == MediaType.LIVE || details.title.isBlank()) return@withContext details
        val result = withTimeoutOrNull(ENRICH_BUDGET_MS) { enrichInternal(details) }
        result ?: details
    }

    /** Details of a title that came from a service catalog (url format: `movie::tt123`). */
    suspend fun loadVirtualDetails(url: String): Result<MediaDetails> = withContext(Dispatchers.IO) {
        try {
            val parts = url.split("::", limit = 2)
            val rawType = if (parts.size == 2) parts[0].trim().lowercase(Locale.US) else "movie"
            val rawId = (if (parts.size == 2) parts[1] else url).trim()
            if (rawId.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Missing media reference"))
            }
            val type = if (rawType == "movie") "movie" else "series"
            val ids = idsFromStremioId(rawId)

            // Anime catalog titles (Kitsu) carry a kitsu id and are described by the Kitsu addon.
            if (rawType == "anime" || ids.kitsu != null) {
                return@withContext loadAnimeVirtual(url, rawId, ids)
            }

            var usedType = type
            var docs = withTimeoutOrNull(VIRTUAL_BUDGET_MS) { fetchDocs(type, ids, null) }.orEmpty()
            if (docs.isEmpty()) {
                val other = if (type == "movie") "series" else "movie"
                val alt = withTimeoutOrNull(VIRTUAL_BUDGET_MS) { fetchDocs(other, ids, null) }.orEmpty()
                if (alt.isNotEmpty()) {
                    docs = alt
                    usedType = other
                }
            }
            if (docs.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("No metadata addon returned data for $rawId")
                )
            }

            val imdb = ids.imdb ?: docs.firstNotNullOfOrNull { it.imdbId }
            val ratings = if (imdb != null && docs.none { it.imdbRating != null }) {
                withTimeoutOrNull(RATINGS_BUDGET_MS) { ratingsFor(usedType, imdb) }
            } else {
                null
            }
            val playId = imdb ?: rawId
            val title = docs.firstNotNullOfOrNull { it.name } ?: rawId
            val mediaType = if (usedType == "movie") MediaType.MOVIE else MediaType.TV_SERIES

            val skeleton = MediaDetails(
                id = stableId("${MetaAddons.PROVIDER_ID}:$rawId"),
                providerId = MetaAddons.PROVIDER_ID,
                providerName = MetaAddons.PROVIDER_NAME,
                title = title,
                url = url,
                type = mediaType,
                playDataUrl = "$usedType::$playId"
            )
            val merged = applyDocs(skeleton, docs, ratings)
            val episodes = if (usedType == "series") buildEpisodes(playId, docs) else emptyList()
            val finalDetails = merged.copy(
                episodes = episodes,
                playDataUrl = episodes.firstOrNull()?.dataUrl ?: "$usedType::$playId"
            )
            val extras = fetchExtras(usedType, ExtIds(imdb, ids.tmdb), finalDetails.title, finalDetails.year)
            Result.success(withExtras(finalDetails, extras))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ================================================================ ENRICHMENT

    private suspend fun enrichInternal(details: MediaDetails): MediaDetails {
        val split = splitSeasonTitle(details.title)
        val ids = idsFor(details, split)
        val anime = isAnime(details)
        if (ids.imdb == null && ids.tmdb == null && ids.kitsu == null && !anime) return details

        // Anime metadata (Kitsu), trailers (YouTubio) and similar titles (More Like This) are
        // looked up in parallel with the general metadata addons below.
        val extrasType = if (details.type == MediaType.MOVIE) "movie" else "series"
        val trailerYear = if (split.season != null) null else details.year
        val (kitsuMeta, extras) = coroutineScope {
            val kitsuJob = async {
                if (anime) {
                    withTimeoutOrNull(SOURCE_BUDGET_MS) {
                        kitsuDoc(ids, listOf(details.title, split.base), details.year)
                    }
                } else {
                    null
                }
            }
            val extrasJob = async { fetchExtras(extrasType, ids, split.base, trailerYear) }
            kitsuJob.await() to extrasJob.await()
        }

        var docs: List<ParsedDoc> = emptyList()
        var usedType = "series"
        for (type in typeOrder(details)) {
            val found = fetchDocs(type, ids, split.base)
            if (found.isNotEmpty()) {
                docs = found
                usedType = type
                break
            }
        }
        if (kitsuMeta != null) docs = listOf(kitsuMeta) + docs

        val imdb = ids.imdb ?: docs.firstNotNullOfOrNull { it.imdbId }
        val docRating = docs.filter { it.source != KITSU_SOURCE }.firstNotNullOfOrNull { it.imdbRating }
        val docAge = docs.firstNotNullOfOrNull { it.certification }
        val needsRatings = imdb != null &&
            ((docRating == null && details.rating == null) || (docAge == null && details.contentRating == null))
        val ratings = if (needsRatings && imdb != null) {
            withTimeoutOrNull(RATINGS_BUDGET_MS) { ratingsFor(usedType, imdb) }
        } else {
            null
        }
        if (docs.isEmpty() && ratings == null && extras.isEmpty()) return details
        val merged = if (docs.isEmpty() && ratings == null) {
            details
        } else {
            applyDocs(details, docs, ratings, split.season)
        }
        return withExtras(merged, extras)
    }

    private fun isAnime(d: MediaDetails): Boolean =
        d.type == MediaType.ANIME || d.type == MediaType.OVA || d.tags.any { it.equals("anime", ignoreCase = true) }

    private suspend fun idsFor(details: MediaDetails, split: SeasonTitle): ExtIds {
        idCache[details.id]?.let { return it }
        val hints = ArrayList<String>()
        hints.add(details.url)
        details.playDataUrl?.let { hints.add(it) }
        details.episodes.take(2).forEach { hints.add(it.dataUrl) }

        val imdbHint = hints.firstNotNullOfOrNull { IMDB_REGEX.find(it)?.value?.lowercase(Locale.US) }
        val tmdbHint = hints.firstNotNullOfOrNull { TMDB_HINT_REGEX.find(it)?.groupValues?.get(1) }
        val kitsuHint = hints.firstNotNullOfOrNull { KITSU_HINT_REGEX.find(it)?.groupValues?.get(1) }

        var imdb = imdbHint
        var tmdb = tmdbHint
        if (imdb == null) {
            val resolved = withTimeoutOrNull(ID_RESOLVE_BUDGET_MS) {
                try {
                    cinemeta.resolveExternalIds(
                        title = split.base,
                        // A later season airs years after the show's first year, so the year of a
                        // "Season N" entry would only confuse the lookup.
                        year = if (split.season != null) null else details.year,
                        mediaType = details.type,
                        rawMediaUrl = details.url,
                        originDataUrl = details.playDataUrl ?: details.url
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            }
            if (resolved != null) {
                imdb = resolved.imdbId?.takeIf { it.isNotBlank() }?.lowercase(Locale.US)
                if (tmdb == null) tmdb = resolved.tmdbId?.takeIf { it.isNotBlank() && it.all(Char::isDigit) }
            }
        }
        val out = ExtIds(imdb, tmdb, kitsuHint)
        if (imdb != null || tmdb != null || kitsuHint != null) idCache[details.id] = out
        return out
    }

    private fun idsFromStremioId(raw: String): ExtIds {
        val imdb = IMDB_REGEX.find(raw)?.value?.lowercase(Locale.US)
        val tmdb = Regex("(?i)tmdb:(?:movie:|series:|tv:)?(\\d{1,9})").find(raw)?.groupValues?.get(1)
        val kitsu = KITSU_HINT_REGEX.find(raw)?.groupValues?.get(1)
        return ExtIds(imdb, tmdb, kitsu)
    }

    private fun typeOrder(d: MediaDetails): List<String> = when {
        d.type == MediaType.MOVIE -> listOf("movie", "series")
        d.episodes.isEmpty() && d.type != MediaType.TV_SERIES -> listOf("movie", "series")
        else -> listOf("series", "movie")
    }

    /**
     * Anime sources list every season as its own title ("Black Clover Season 2"). Metadata is looked
     * up under the base name; the season number is kept so episodes can be matched to that season.
     */
    private fun splitSeasonTitle(title: String): SeasonTitle {
        val m = SEASON_SUFFIX_REGEX.find(title.trim()) ?: return SeasonTitle(title.trim(), null)
        val season = (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull()
        val base = title.trim().substring(0, m.range.first).trim().trimEnd('-', ':', '–', '—').trim()
        if (season == null || base.length < 2) return SeasonTitle(title.trim(), null)
        return SeasonTitle(base, season)
    }

    // ================================================================ DOC FETCHING

    private suspend fun fetchDocs(type: String, ids: ExtIds, title: String?): List<ParsedDoc> {
        val key = "$type|${ids.imdb}|${ids.tmdb}"
        val now = System.currentTimeMillis()
        val cached = docCache[key]
        if (cached != null && now - cached.at < DOC_TTL_MS) return cached.docs

        val docs: List<ParsedDoc> = coroutineScope {
            val manifestJobs = MetaAddonConfig.METADATA_ADDON_URLS.map { url ->
                async { withTimeoutOrNull(SOURCE_BUDGET_MS) { docFromManifest(url, type, ids, title) } }
            }
            val cinemetaJob = async {
                withTimeoutOrNull(SOURCE_BUDGET_MS) {
                    docFromEndpoint(
                        Endpoint("Cinemeta", MetaAddonConfig.CINEMETA_BASE_URL, listOf("tt")),
                        type,
                        ids,
                        title
                    )
                }
            }
            (manifestJobs + cinemetaJob).awaitAll().filterNotNull()
        }
        if (docs.isNotEmpty()) {
            if (docCache.size > 80) docCache.clear()
            docCache[key] = CachedDocs(now, docs)
        }
        return docs
    }

    private suspend fun docFromManifest(manifestUrl: String, type: String, ids: ExtIds, title: String?): ParsedDoc? {
        val addon = manifestOf(manifestUrl) ?: return null
        if (!declaresResource(addon, "meta") || !supportsType(addon, "meta", type)) return null
        return docFromEndpoint(Endpoint(addon.name, addon.baseUrl, metaPrefixes(addon)), type, ids, title)
    }

    private suspend fun docFromEndpoint(endpoint: Endpoint, type: String, ids: ExtIds, title: String?): ParsedDoc? {
        for (candidate in candidateIds(type, ids, endpoint.prefixes).take(3)) {
            val root = fetchJson("${endpoint.base}/meta/${enc(type)}/${enc(candidate)}.json", ATTEMPT_MS) ?: continue
            val meta = root["meta"] as? JsonObject ?: continue
            if (!isTrusted(meta, candidate, ids, title)) continue
            return parseDoc(endpoint.name, meta)
        }
        return null
    }

    private fun candidateIds(type: String, ids: ExtIds, prefixes: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        val imdb = ids.imdb
        val tmdb = ids.tmdb
        if (imdb != null && (prefixes.isEmpty() || prefixes.any { imdb.startsWith(it, ignoreCase = true) })) {
            out.add(imdb)
        }
        if (tmdb != null) {
            if (prefixes.any { it.equals("tmdb:", ignoreCase = true) }) out.add("tmdb:$tmdb")
            if (prefixes.any { it.startsWith("tmdb:$type:", ignoreCase = true) }) out.add("tmdb:$type:$tmdb")
        }
        if (imdb != null) out.add(imdb)
        return out.toList()
    }

    /** A doc is trusted when it echoes an id we asked for, or (title known) names our title back. */
    private fun isTrusted(doc: JsonObject, requestedId: String, ids: ExtIds, title: String?): Boolean {
        val sent = ArrayList<String>()
        sent.add(requestedId.lowercase(Locale.US))
        ids.imdb?.let { sent.add(it.lowercase(Locale.US)) }
        ids.tmdb?.let {
            sent.add(it)
            sent.add("tmdb:$it")
        }
        val echoed = listOfNotNull(
            jStr(doc, "id"),
            jStr(doc, "imdb_id"),
            jStr(doc, "imdbId"),
            jStr(doc, "_tmdbId"),
            jStr(doc, "tmdb_id"),
            jStr(doc, "moviedb_id")
        ).map { it.lowercase(Locale.US) }
        if (echoed.any { e -> sent.any { s -> e == s || e.endsWith(":$s") } }) return true
        val name = jStr(doc, "name") ?: return false
        return title != null && titleSimilarity(title, name) >= 0.6
    }

    // ================================================================ DOC PARSING

    private fun parseDoc(source: String, doc: JsonObject, seasonLocal: Boolean = false): ParsedDoc {
        val extras = doc["app_extras"] as? JsonObject
        val rawId = jStr(doc, "id")
        val imdbId = jStr(doc, "imdb_id")?.takeIf { it.startsWith("tt", ignoreCase = true) }
            ?: rawId?.takeIf { it.startsWith("tt", ignoreCase = true) && IMDB_REGEX.matches(it) }
        val year = (jStr(doc, "releaseInfo") ?: jStr(doc, "year") ?: jStr(doc, "released"))
            ?.take(4)?.toIntOrNull()
        val genres = LinkedHashSet<String>()
        jStrings(doc, "genres").forEach { genres.add(it) }
        if (genres.isEmpty()) jStrings(doc, "genre").forEach { genres.add(it) }
        if (genres.isEmpty()) {
            val links = doc["links"] as? JsonArray
            if (links != null) {
                for (el in links) {
                    val o = el as? JsonObject ?: continue
                    if (jStr(o, "category").equals("genres", ignoreCase = true)) {
                        jStr(o, "name")?.let { genres.add(it) }
                    }
                }
            }
        }
        val cert = jStr(doc, "certification")
            ?: jStr(doc, "contentRating")
            ?: jStr(doc, "rated")
            ?: (extras?.let { jStr(it, "certification") })
        val status = jStr(doc, "status") ?: (extras?.let { jStr(it, "status") })
        return ParsedDoc(
            source = source,
            name = jStr(doc, "name"),
            description = jStr(doc, "description"),
            poster = jStr(doc, "poster"),
            background = jStr(doc, "background") ?: jStr(doc, "backdrop"),
            logo = jStr(doc, "logo"),
            year = year,
            runtime = parseRuntime(jStr(doc, "runtime") ?: jStr(doc, "duration")),
            imdbRating = jStr(doc, "imdbRating")?.toDoubleOrNull()?.takeIf { it > 0.0 },
            genres = genres.take(8),
            cast = parseCast(doc),
            directors = parseDirectors(doc),
            trailers = parseTrailers(doc),
            certification = cert,
            status = status,
            videos = parseVideos(doc),
            recommendations = parseRecommendations(doc, rawId),
            imdbId = imdbId?.lowercase(Locale.US),
            seasonLocal = seasonLocal
        )
    }

    private fun parseCast(doc: JsonObject): List<ActorCredit> {
        val out = LinkedHashMap<String, ActorCredit>()

        fun add(name: String?, role: String?, image: String?) {
            val n = name?.trim().orEmpty()
            if (n.isEmpty() || n.equals("null", ignoreCase = true)) return
            val key = n.lowercase(Locale.US)
            val r = role?.trim()?.takeIf { it.isNotEmpty() }
            val img = image?.trim()?.takeIf { it.isNotEmpty() }?.let { fullImage(it) }
            val cur = out[key]
            out[key] = if (cur == null) {
                ActorCredit(name = n, role = r, imageUrl = img)
            } else {
                cur.copy(role = cur.role ?: r, imageUrl = cur.imageUrl ?: img)
            }
        }

        fun addArray(arr: JsonArray?) {
            if (arr == null) return
            for (el in arr) {
                when (el) {
                    is JsonObject -> add(
                        jStr(el, "name"),
                        jStr(el, "character") ?: jStr(el, "role"),
                        jStr(el, "photo") ?: jStr(el, "profile") ?: jStr(el, "image") ?: jStr(el, "profile_path")
                    )
                    is JsonPrimitive -> if (el !is JsonNull) add(el.content, null, null)
                    else -> {}
                }
            }
        }

        val extras = doc["app_extras"] as? JsonObject
        addArray(extras?.get("cast") as? JsonArray)
        when (val c = doc["cast"]) {
            is JsonArray -> addArray(c)
            is JsonPrimitive -> if (c !is JsonNull) {
                for (part in c.content.split(',')) add(part, null, null)
            }
            else -> {}
        }
        val links = doc["links"] as? JsonArray
        if (links != null) {
            for (el in links) {
                val o = el as? JsonObject ?: continue
                val cat = jStr(o, "category")?.lowercase(Locale.US)
                if (cat == "cast" || cat == "actor" || cat == "actors") add(jStr(o, "name"), null, null)
            }
        }
        return out.values.take(30)
    }

    private fun parseDirectors(doc: JsonObject): List<String> {
        val out = LinkedHashSet<String>()
        jStrings(doc, "director").forEach { out.add(it) }
        val extras = doc["app_extras"] as? JsonObject
        val extraDirectors = extras?.get("directors") as? JsonArray
        if (extraDirectors != null) {
            for (el in extraDirectors) {
                when (el) {
                    is JsonObject -> jStr(el, "name")?.let { out.add(it) }
                    is JsonPrimitive -> if (el !is JsonNull && el.content.isNotBlank()) out.add(el.content.trim())
                    else -> {}
                }
            }
        }
        val links = doc["links"] as? JsonArray
        if (links != null) {
            for (el in links) {
                val o = el as? JsonObject ?: continue
                val cat = jStr(o, "category")?.lowercase(Locale.US)
                if (cat == "director" || cat == "directors") jStr(o, "name")?.let { out.add(it) }
            }
        }
        return out.filter { it.isNotBlank() }.take(4)
    }

    private fun parseTrailers(doc: JsonObject): List<TrailerInfo> {
        val out = LinkedHashMap<String, TrailerInfo>()

        fun add(rawKey: String?, title: String?) {
            val key = youtubeKey(rawKey) ?: return
            if (out.containsKey(key)) return
            out[key] = TrailerInfo(
                url = "https://www.youtube.com/watch?v=$key",
                title = title?.takeIf { it.isNotBlank() } ?: "Trailer",
                thumbnailUrl = "https://img.youtube.com/vi/$key/hqdefault.jpg"
            )
        }

        val trailers = doc["trailers"] as? JsonArray
        if (trailers != null) {
            for (el in trailers) {
                val o = el as? JsonObject ?: continue
                val site = jStr(o, "site")
                if (site != null && !site.equals("youtube", ignoreCase = true)) continue
                add(
                    jStr(o, "source") ?: jStr(o, "key") ?: jStr(o, "ytId") ?: jStr(o, "ytid"),
                    jStr(o, "name") ?: jStr(o, "title") ?: jStr(o, "type")
                )
            }
        }
        val streams = doc["trailerStreams"] as? JsonArray
        if (streams != null) {
            for (el in streams) {
                val o = el as? JsonObject ?: continue
                add(jStr(o, "ytId") ?: jStr(o, "ytid") ?: jStr(o, "source"), jStr(o, "title") ?: jStr(o, "name"))
            }
        }
        val list = out.values.take(8)
        if (list.size > 1 && list.all { it.title.equals("Trailer", ignoreCase = true) }) {
            return list.mapIndexed { idx, t -> t.copy(title = "Trailer ${idx + 1}") }
        }
        return list
    }

    private fun parseVideos(doc: JsonObject): List<ParsedVideo> {
        val arr = doc["videos"] as? JsonArray ?: return emptyList()
        val out = ArrayList<ParsedVideo>(arr.size)
        for (el in arr) {
            val o = el as? JsonObject ?: continue
            val season = jInt(o, "season")
            val episode = jInt(o, "episode") ?: jInt(o, "number")
            if (episode == null) continue
            val thumb = jStr(o, "thumbnail")?.takeIf {
                !it.contains("missing_thumbnail", ignoreCase = true) &&
                    !it.contains("missing-thumbnail", ignoreCase = true)
            }
            out.add(
                ParsedVideo(
                    season = season,
                    episode = episode,
                    title = jStr(o, "title") ?: jStr(o, "name"),
                    overview = jStr(o, "overview") ?: jStr(o, "description"),
                    thumbnail = thumb,
                    airMs = parseEpoch(jStr(o, "released") ?: jStr(o, "firstAired") ?: jStr(o, "air_date")),
                    rating = (jStr(o, "rating") ?: jStr(o, "imdbRating") ?: jStr(o, "vote_average"))
                        ?.toDoubleOrNull()?.takeIf { it > 0.0 },
                    runtime = parseRuntime(jStr(o, "runtime"))
                )
            )
        }
        return out
    }

    private fun parseRecommendations(doc: JsonObject, selfId: String?): List<MediaSummary> {
        val arr = (doc["recommendations"] as? JsonArray)
            ?: (doc["similar"] as? JsonArray)
            ?: (doc["moreLikeThis"] as? JsonArray)
            ?: return emptyList()
        val out = ArrayList<MediaSummary>()
        val seen = HashSet<String>()
        for (el in arr) {
            if (out.size >= 20) break
            val o = el as? JsonObject ?: continue
            val id = jStr(o, "id") ?: continue
            if (id == selfId || !seen.add(id)) continue
            val name = jStr(o, "name") ?: jStr(o, "title") ?: continue
            val poster = jStr(o, "poster") ?: jStr(o, "background") ?: continue
            val rawType = (jStr(o, "type") ?: "series").lowercase(Locale.US)
            val type = if (rawType == "movie" || rawType == "movies" || rawType == "film") "movie" else "series"
            out.add(
                MediaSummary(
                    id = stableId("${MetaAddons.PROVIDER_ID}:rec:$id"),
                    providerId = MetaAddons.PROVIDER_ID,
                    providerName = MetaAddons.PROVIDER_NAME,
                    title = name,
                    url = "$type::$id",
                    type = if (type == "movie") MediaType.MOVIE else MediaType.TV_SERIES,
                    posterUrl = poster,
                    year = (jStr(o, "releaseInfo") ?: jStr(o, "released"))?.take(4)?.toIntOrNull(),
                    rating = jStr(o, "imdbRating")?.toDoubleOrNull()?.takeIf { it > 0.0 }
                )
            )
        }
        return out
    }

    // ================================================================ MERGING

    /**
     * [seasonHint] is set when the title names a later season ("Show Season 2"). The addon docs then
     * describe the whole show, so the provider's own season text / poster / year are kept and the
     * docs only fill what is missing; cast, trailers, logo, ratings and episodes still come from them.
     */
    private fun applyDocs(
        base: MediaDetails,
        docs: List<ParsedDoc>,
        ratings: RatingHint?,
        seasonHint: Int? = null
    ): MediaDetails {
        if (docs.isEmpty() && ratings == null) return base

        val keepOwn = seasonHint != null && seasonHint > 1
        val plot = docs.firstNotNullOfOrNull { it.description }
        val poster = docs.firstNotNullOfOrNull { it.poster }
        val backdrop = docs.firstNotNullOfOrNull { it.background }
        val logo = docs.firstNotNullOfOrNull { it.logo }
        val year = docs.firstNotNullOfOrNull { it.year }
        val runtime = docs.firstNotNullOfOrNull { it.runtime }
        val rating = docs.firstOrNull { it.source != KITSU_SOURCE && it.imdbRating != null }?.imdbRating
            ?: ratings?.imdb
            ?: docs.firstNotNullOfOrNull { it.imdbRating }
        val cert = docs.firstNotNullOfOrNull { it.certification } ?: ratings?.age
        val status = docs.firstNotNullOfOrNull { it.status }
        val genres = docs.firstOrNull { it.genres.isNotEmpty() }?.genres
        val directors = docs.firstOrNull { it.directors.isNotEmpty() }?.directors

        return base.copy(
            plot = if (keepOwn && !base.plot.isNullOrBlank()) base.plot else (plot ?: base.plot),
            posterUrl = if (keepOwn && !base.posterUrl.isNullOrBlank()) base.posterUrl else (poster ?: base.posterUrl),
            backdropUrl = if (keepOwn && !base.backdropUrl.isNullOrBlank()) base.backdropUrl else (backdrop ?: base.backdropUrl),
            logoUrl = logo ?: base.logoUrl,
            year = if (keepOwn && base.year != null) base.year else (year ?: base.year),
            durationMinutes = if (keepOwn && base.durationMinutes != null) base.durationMinutes else (runtime ?: base.durationMinutes),
            rating = rating ?: base.rating,
            contentRating = cert ?: base.contentRating,
            showStatus = status ?: base.showStatus,
            director = directors?.joinToString(", ") ?: base.director,
            tags = genres ?: base.tags,
            actors = mergeActors(base.actors, docs),
            trailers = mergeTrailers(base.trailers, docs),
            recommendations = if (base.recommendations.isNotEmpty()) {
                base.recommendations
            } else {
                docs.firstOrNull { it.recommendations.isNotEmpty() }?.recommendations ?: base.recommendations
            },
            episodes = enrichEpisodes(base.episodes, docs, seasonHint)
        )
    }

    private fun mergeActors(existing: List<ActorCredit>, docs: List<ParsedDoc>): List<ActorCredit> {
        val addon = LinkedHashMap<String, ActorCredit>()
        for (d in docs) {
            for (a in d.cast) {
                val key = a.name.trim().lowercase(Locale.US)
                if (key.isEmpty()) continue
                val cur = addon[key]
                addon[key] = if (cur == null) a else cur.copy(role = cur.role ?: a.role, imageUrl = cur.imageUrl ?: a.imageUrl)
            }
        }
        if (addon.isEmpty()) return existing
        val out = ArrayList<ActorCredit>(addon.values.take(24))
        for (a in existing) {
            if (out.size >= 36) break
            if (!addon.containsKey(a.name.trim().lowercase(Locale.US))) out.add(a)
        }
        return out
    }

    private fun mergeTrailers(existing: List<TrailerInfo>, docs: List<ParsedDoc>): List<TrailerInfo> {
        val out = LinkedHashMap<String, TrailerInfo>()
        for (d in docs) for (t in d.trailers) out.putIfAbsent(t.url, t)
        if (out.isEmpty()) return existing
        for (t in existing) out.putIfAbsent(t.url, t)
        return out.values.take(10)
    }

    private fun videoKey(season: Int, episode: Int): Long = season * 10_000L + episode

    private fun indexVideos(videos: List<ParsedVideo>, seasonLocal: Boolean = false): VideoIndex {
        val byKey = HashMap<Long, ParsedVideo>()
        for (v in videos) {
            val e = v.episode ?: continue
            byKey.putIfAbsent(videoKey(v.season ?: 1, e), v)
        }
        val ordered = videos
            .filter { (it.season ?: 1) > 0 && it.episode != null }
            .sortedWith(compareBy<ParsedVideo>({ it.season ?: 1 }, { it.episode ?: 0 }))
        val absolute = HashMap<Int, ParsedVideo>()
        ordered.forEachIndexed { i, v -> absolute[i + 1] = v }
        return VideoIndex(byKey, absolute, seasonLocal)
    }

    private fun matchVideo(idx: VideoIndex, ep: Episode, seasonHint: Int?): ParsedVideo? {
        val n = ep.episodeNumber ?: return null
        // A single-season doc (Kitsu) is matched on the episode number alone.
        if (idx.seasonLocal) return idx.byKey[videoKey(1, n)] ?: idx.absolute[n]
        val s = ep.season
        return when {
            s != null -> idx.byKey[videoKey(s, n)]
            // "Show Season 2": numbering restarts at 1 inside that season, so never fall back to
            // absolute numbering (that would hand season 1 thumbnails to season 2 episodes).
            seasonHint != null && seasonHint > 1 -> idx.byKey[videoKey(seasonHint, n)]
            else -> idx.byKey[videoKey(1, n)] ?: idx.absolute[n]
        }
    }

    private fun isGenericEpisodeName(name: String): Boolean {
        val n = name.trim()
        if (n.isEmpty()) return true
        return Regex("(?i)^(episode|ep\\.?|e)\\s*\\d+$").matches(n) || Regex("^\\d+$").matches(n)
    }

    /**
     * Fills episode names (only generic ones), thumbnails, overviews, ratings, runtime and air dates
     * from the addons. Episode ids / data urls / numbering stay exactly as the provider gave them.
     * A doc is only used when it matches a decent share of the provider's episodes.
     */
    private fun enrichEpisodes(eps: List<Episode>, docs: List<ParsedDoc>, seasonHint: Int? = null): List<Episode> {
        if (eps.isEmpty()) return eps
        val indexes = ArrayList<VideoIndex>()
        for (d in docs) {
            if (d.videos.isEmpty()) continue
            if (d.seasonLocal) {
                // Only trust a single-season doc when the provider's list is one season of similar size.
                if (eps.mapNotNull { it.season }.distinct().size > 1) continue
                if (seasonHint != null && seasonHint > 1 && d.videos.size > eps.size * 3 / 2 + 2) continue
            }
            val idx = indexVideos(d.videos, d.seasonLocal)
            val matched = eps.count { matchVideo(idx, it, seasonHint) != null }
            if (matched * 100 >= eps.size * 40) indexes.add(idx)
        }
        if (indexes.isEmpty()) return eps

        var changed = false
        val out = eps.map { ep ->
            val vs = indexes.mapNotNull { matchVideo(it, ep, seasonHint) }
            if (vs.isEmpty()) {
                ep
            } else {
                val updated = ep.copy(
                    name = if (isGenericEpisodeName(ep.name)) {
                        vs.firstNotNullOfOrNull { it.title } ?: ep.name
                    } else {
                        ep.name
                    },
                    posterUrl = vs.firstNotNullOfOrNull { it.thumbnail } ?: ep.posterUrl,
                    description = vs.firstNotNullOfOrNull { it.overview } ?: ep.description,
                    runtimeMinutes = ep.runtimeMinutes ?: vs.firstNotNullOfOrNull { it.runtime },
                    rating = vs.firstNotNullOfOrNull { it.rating } ?: ep.rating,
                    airDateEpochMs = ep.airDateEpochMs ?: vs.firstNotNullOfOrNull { it.airMs }
                )
                if (updated != ep) changed = true
                updated
            }
        }
        return if (changed) out else eps
    }

    private fun buildEpisodes(playId: String, docs: List<ParsedDoc>): List<Episode> {
        val primary = docs.firstOrNull { it.videos.isNotEmpty() }?.videos ?: return emptyList()
        val sorted = primary
            .filter { (it.season ?: 1) > 0 && it.episode != null }
            .sortedWith(compareBy<ParsedVideo>({ it.season ?: 1 }, { it.episode ?: 0 }))
        val seen = HashSet<Long>()
        val base = ArrayList<Episode>(sorted.size)
        for (v in sorted) {
            val s = v.season ?: 1
            val e = v.episode ?: continue
            if (!seen.add(videoKey(s, e))) continue
            base.add(
                Episode(
                    id = stableId("${MetaAddons.PROVIDER_ID}:$playId:$s:$e"),
                    name = v.title ?: "Episode $e",
                    season = s,
                    episodeNumber = e,
                    dataUrl = "series::$playId:$s:$e",
                    posterUrl = v.thumbnail,
                    description = v.overview,
                    runtimeMinutes = v.runtime,
                    rating = v.rating,
                    airDateEpochMs = v.airMs
                )
            )
        }
        return enrichEpisodes(base, docs)
    }

    // ================================================================ RATINGS ADDON

    /**
     * Reads the ratings addon's `stream` resource and pulls an IMDb score / age rating out of its
     * text. That addon needs its own configuration to answer, so a miss is normal and silent.
     */
    private suspend fun ratingsFor(type: String, imdb: String): RatingHint? {
        val addon = manifestOf(MetaAddonConfig.RATINGS_URL) ?: return null
        if (!declaresResource(addon, "stream")) return null
        val root = fetchJson("${addon.baseUrl}/stream/${enc(type)}/${enc(imdb)}.json", ATTEMPT_MS) ?: return null
        val streams = root["streams"] as? JsonArray ?: return null
        val text = StringBuilder()
        for (el in streams) {
            val o = el as? JsonObject ?: continue
            for (k in listOf("name", "title", "description")) {
                jStr(o, k)?.let { text.append(it).append('\n') }
            }
        }
        if (text.isBlank()) return null
        val body = text.toString()
        val score = Regex("(?i)imdb[^0-9\\n]{0,8}(\\d{1,2}(?:\\.\\d)?)").find(body)
            ?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it > 0.0 && it <= 10.0 }
        val age = Regex("\\b(TV-(?:Y7|Y|G|PG|14|MA)|NC-17|PG-13)\\b").find(body)?.groupValues?.get(1)
        if (score == null && age == null) return null
        return RatingHint(score, age)
    }

    // ================================================================ SERVICE CATALOGS

    private suspend fun buildServiceRows(service: StreamingServiceFilter, codes: ServiceCodes): List<CatalogRow> =
        coroutineScope {
            val gate = Semaphore(6)
            val streamingCatalogs = async { manifestOf(MetaAddonConfig.STREAMING_CATALOGS_URL) }
            val plus = async { manifestOf(MetaAddonConfig.STREAMING_CATALOGS_PLUS_URL) }
            val jobs = ArrayList<Deferred<OrderedRow?>>()

            val scAddon = streamingCatalogs.await()
            if (scAddon != null && declaresResource(scAddon, "catalog")) {
                for (cat in catalogsOf(scAddon)) {
                    if (!cat.id.equals(codes.streamingCatalogsId, ignoreCase = true)) continue
                    val isMovie = cat.type.equals("movie", ignoreCase = true)
                    val title = "${service.label} · ${if (isMovie) "Movies" else "Series"} · Trending"
                    val order = if (isMovie) 0 else 1
                    jobs.add(async { gate.withPermit { fetchRow(scAddon, cat, service, title, order) } })
                }
            }

            val plusAddon = plus.await()
            if (plusAddon != null && declaresResource(plusAddon, "catalog")) {
                for (cat in catalogsOf(plusAddon)) {
                    val m = PLUS_PROVIDER_REGEX.find(cat.id) ?: continue
                    if (!m.groupValues[1].equals(codes.plusCode, ignoreCase = true)) continue
                    val kindOrder = when (m.groupValues[2].lowercase(Locale.US)) {
                        "popular" -> 0
                        "recent" -> 1
                        "top" -> 2
                        else -> 3
                    }
                    val typeOrder = if (cat.type.equals("movie", ignoreCase = true)) 0 else 1
                    val order = 10 + kindOrder * 2 + typeOrder
                    jobs.add(async { gate.withPermit { fetchRow(plusAddon, cat, service, cat.name, order) } })
                }
            }

            jobs.awaitAll().filterNotNull().sortedBy { it.order }.map { it.row }
        }

    private fun catalogsOf(addon: LoadedAddon): List<CatalogDesc> {
        val arr = addon.manifest["catalogs"] as? JsonArray ?: return emptyList()
        val out = ArrayList<CatalogDesc>()
        for (el in arr) {
            val o = el as? JsonObject ?: continue
            val id = jStr(o, "id") ?: continue
            val type = jStr(o, "type") ?: continue
            // Catalogs that need an extra parameter (search, last-videos, ...) cannot be browsed.
            var requiresExtra = false
            var skip = false
            val extra = o["extra"] as? JsonArray
            if (extra != null) {
                for (e in extra) {
                    val eo = e as? JsonObject ?: continue
                    if (eo["isRequired"]?.toString() == "true") requiresExtra = true
                    if (jStr(eo, "name").equals("skip", ignoreCase = true)) skip = true
                }
            }
            val extraRequired = (o["extraRequired"] as? JsonArray)?.isNotEmpty() == true
            if (requiresExtra || extraRequired) continue
            out.add(CatalogDesc(type = type, id = id, name = jStr(o, "name") ?: id, supportsSkip = skip))
        }
        return out
    }

    private suspend fun fetchRow(
        addon: LoadedAddon,
        cat: CatalogDesc,
        service: StreamingServiceFilter,
        title: String,
        order: Int
    ): OrderedRow? {
        val items = ArrayList<MediaSummary>()
        val seen = HashSet<String>()
        var rawCount = 0

        fun collect(root: JsonObject): Int {
            val metas = root["metas"] as? JsonArray ?: return 0
            for (el in metas) {
                val o = el as? JsonObject ?: continue
                rawCount++
                if (items.size >= MAX_ROW_ITEMS) continue
                val id = jStr(o, "id") ?: continue
                val name = jStr(o, "name") ?: continue
                if (!seen.add(id)) continue
                val rawType = (jStr(o, "type") ?: cat.type).lowercase(Locale.US)
                val kind = when (rawType) {
                    "movie" -> "movie"
                    "anime" -> "anime"
                    else -> "series"
                }
                items.add(
                    MediaSummary(
                        id = stableId("${MetaAddons.PROVIDER_ID}:$id"),
                        providerId = MetaAddons.PROVIDER_ID,
                        providerName = service.label,
                        title = name,
                        url = "$kind::$id",
                        type = when (kind) {
                            "movie" -> MediaType.MOVIE
                            "anime" -> MediaType.ANIME
                            else -> MediaType.TV_SERIES
                        },
                        posterUrl = jStr(o, "poster"),
                        year = (jStr(o, "releaseInfo") ?: jStr(o, "year") ?: jStr(o, "released"))
                            ?.take(4)?.toIntOrNull(),
                        rating = jStr(o, "imdbRating")?.toDoubleOrNull()?.takeIf { it > 0.0 }
                    )
                )
            }
            return metas.size
        }

        val first = fetchJson("${addon.baseUrl}/catalog/${enc(cat.type)}/${enc(cat.id)}.json", CATALOG_MS) ?: return null
        var lastCount = collect(first)
        // Load a few more pages so every row is long enough to scroll through.
        var page = 0
        while (cat.supportsSkip && lastCount > 0 && items.size < MAX_ROW_ITEMS && page < EXTRA_PAGES) {
            val next = fetchJson(
                "${addon.baseUrl}/catalog/${enc(cat.type)}/${enc(cat.id)}/skip=$rawCount.json",
                PAGE_MS
            ) ?: break
            val before = items.size
            lastCount = collect(next)
            if (items.size == before) break
            page++
        }
        if (items.isEmpty()) return null
        val rowId = stableId("${MetaAddons.PROVIDER_ID}:${service.name}:${addon.name}:${cat.type}:${cat.id}")
        return OrderedRow(
            order,
            CatalogRow(
                id = rowId,
                providerId = MetaAddons.PROVIDER_ID,
                providerName = service.label,
                title = title,
                items = items
            )
        )
    }

    /** Anime rows (Trending, Top Airing, Most Popular, Highest Rated) from the Kitsu addon. */
    private suspend fun buildAnimeRows(): List<CatalogRow> = coroutineScope {
        val addon = manifestOf(MetaAddonConfig.KITSU_URL) ?: return@coroutineScope emptyList()
        if (!declaresResource(addon, "catalog")) return@coroutineScope emptyList()
        val gate = Semaphore(4)
        val jobs = catalogsOf(addon)
            .filter { it.type.equals("anime", ignoreCase = true) }
            .mapIndexed { index, cat ->
                async { gate.withPermit { fetchRow(addon, cat, StreamingServiceFilter.ANIME, cat.name, index) } }
            }
        jobs.awaitAll().filterNotNull().sortedBy { it.order }.map { it.row }
    }

    // ================================================================ ANIME (KITSU)

    /**
     * Finds the Kitsu entry of an anime and returns its metadata. A known kitsu id is used as is;
     * otherwise the Kitsu catalog is searched by [titles] and the closest name wins.
     */
    private suspend fun kitsuDoc(ids: ExtIds, titles: List<String>, year: Int?): ParsedDoc? {
        val addon = manifestOf(MetaAddonConfig.KITSU_URL) ?: return null
        if (!declaresResource(addon, "meta")) return null
        var kitsuId: String? = ids.kitsu?.let { "kitsu:$it" }
        if (kitsuId == null) {
            if (!declaresResource(addon, "catalog")) return null
            for (query in titles.map { it.trim() }.filter { it.length >= 2 }.distinct().take(2)) {
                val root = fetchJson(
                    "${addon.baseUrl}/catalog/anime/${enc("kitsu-anime-list")}/search=${enc(query)}.json",
                    ATTEMPT_MS
                ) ?: continue
                val metas = root["metas"] as? JsonArray ?: continue
                var best: String? = null
                var bestScore = 0.0
                for (el in metas.take(10)) {
                    val o = el as? JsonObject ?: continue
                    val id = jStr(o, "id") ?: continue
                    val name = jStr(o, "name") ?: continue
                    var score = titleSimilarity(query, name)
                    val y = (jStr(o, "releaseInfo") ?: jStr(o, "year") ?: jStr(o, "released"))
                        ?.take(4)?.toIntOrNull()
                    if (year != null && y != null && kotlin.math.abs(y - year) <= 1) score += 0.1
                    if (score > bestScore) {
                        best = id
                        bestScore = score
                    }
                }
                if (best != null && bestScore >= 0.6) {
                    kitsuId = best
                    break
                }
            }
        }
        val id = kitsuId ?: return null
        val root = fetchJson("${addon.baseUrl}/meta/anime/${enc(id)}.json", ATTEMPT_MS) ?: return null
        val meta = root["meta"] as? JsonObject ?: return null
        return parseDoc(KITSU_SOURCE, meta, seasonLocal = true)
    }

    /** Details of an anime that came from the Kitsu catalog rows (url format: `anime::kitsu:123`). */
    private suspend fun loadAnimeVirtual(url: String, rawId: String, ids: ExtIds): Result<MediaDetails> {
        val kitsuNumeric = ids.kitsu
            ?: return Result.failure(IllegalStateException("Unsupported anime reference $rawId"))
        val kitsu = withTimeoutOrNull(VIRTUAL_BUDGET_MS) { kitsuDoc(ids, emptyList(), null) }
            ?: return Result.failure(IllegalStateException("No metadata addon returned data for $rawId"))
        // Cast, production info and artwork of the whole franchise come from the other addons.
        val others = kitsu.imdbId?.let { imdb ->
            withTimeoutOrNull(VIRTUAL_BUDGET_MS) { fetchDocs("series", ExtIds(imdb, null), kitsu.name) }.orEmpty()
        }.orEmpty()
        val docs = listOf(kitsu) + others
        val playId = "kitsu:$kitsuNumeric"
        val title = kitsu.name ?: rawId
        val skeleton = MediaDetails(
            id = stableId("${MetaAddons.PROVIDER_ID}:$playId"),
            providerId = MetaAddons.PROVIDER_ID,
            providerName = MetaAddons.PROVIDER_NAME,
            title = title,
            url = url,
            type = MediaType.ANIME,
            playDataUrl = "series::$playId"
        )
        val merged = applyDocs(skeleton, docs, null)
        val episodes = buildEpisodes(playId, docs)
        val finalDetails = merged.copy(
            episodes = episodes,
            playDataUrl = episodes.firstOrNull()?.dataUrl ?: "movie::$playId"
        )
        val extras = fetchExtras("series", ExtIds(kitsu.imdbId, null, kitsuNumeric), title, kitsu.year)
        return Result.success(withExtras(finalDetails, extras))
    }

    // ================================================================ TRAILERS + SIMILAR TITLES

    private suspend fun fetchExtras(type: String, ids: ExtIds, title: String, year: Int?): Extras = coroutineScope {
        val trailers = async {
            withTimeoutOrNull(TRAILER_BUDGET_MS) { trailersFor(type, ids, title, year) }.orEmpty()
        }
        val similar = async {
            withTimeoutOrNull(SIMILAR_BUDGET_MS) { similarFor(type, ids) }.orEmpty()
        }
        Extras(trailers.await(), similar.await())
    }

    /** Trailers go first, similar titles are added after the recommendations the title already has. */
    private fun withExtras(d: MediaDetails, x: Extras): MediaDetails {
        if (x.isEmpty()) return d
        val trailers = LinkedHashMap<String, TrailerInfo>()
        x.trailers.forEach { trailers.putIfAbsent(it.url, it) }
        d.trailers.forEach { trailers.putIfAbsent(it.url, it) }
        val recs = ArrayList<MediaSummary>(d.recommendations)
        val seen = HashSet<String>()
        d.recommendations.forEach { seen.add(it.url) }
        for (r in x.similar) {
            if (recs.size >= MAX_RECOMMENDATIONS) break
            if (seen.add(r.url)) recs.add(r)
        }
        return d.copy(trailers = trailers.values.take(10), recommendations = recs)
    }

    private suspend fun trailersFor(type: String, ids: ExtIds, title: String, year: Int?): List<TrailerInfo> {
        val fromYoutubio = youtubioTrailers(title, year)
        if (fromYoutubio.isNotEmpty()) return fromYoutubio
        return streailerTrailers(type, ids)
    }

    /** Searches YouTube through the YouTubio catalog for the official trailer of [title]. */
    private suspend fun youtubioTrailers(title: String, year: Int?): List<TrailerInfo> {
        if (title.isBlank()) return emptyList()
        val addon = manifestOf(MetaAddonConfig.YOUTUBIO_URL) ?: return emptyList()
        if (!declaresResource(addon, "catalog")) return emptyList()
        val query = listOfNotNull(title.trim(), year?.toString(), "official trailer").joinToString(" ")
        val root = fetchJson(
            "${addon.baseUrl}/catalog/YouTube/${enc("yt_id::ytsearch")}/search=${enc(query)}.json",
            CATALOG_MS
        ) ?: return emptyList()
        val metas = root["metas"] as? JsonArray ?: return emptyList()
        val wanted = normTitle(title)
        val out = ArrayList<TrailerInfo>()
        for (el in metas) {
            if (out.size >= 3) break
            val o = el as? JsonObject ?: continue
            val rawId = jStr(o, "id") ?: continue
            val key = youtubeKey(rawId.removePrefix("yt_id:")) ?: continue
            val name = jStr(o, "name") ?: continue
            val n = normTitle(name)
            val isTrailer = n.contains("trailer") || n.contains("teaser") || n.contains("official preview")
            if (!isTrailer || !n.contains(wanted)) continue
            if (TRAILER_NOISE_REGEX.containsMatchIn(n)) continue
            out.add(
                TrailerInfo(
                    url = "https://www.youtube.com/watch?v=$key",
                    title = name,
                    thumbnailUrl = "https://img.youtube.com/vi/$key/hqdefault.jpg"
                )
            )
        }
        return out
    }

    /** Fallback trailer source: the Streailer `stream` resource answers with YouTube trailers. */
    private suspend fun streailerTrailers(type: String, ids: ExtIds): List<TrailerInfo> {
        val addon = manifestOf(MetaAddonConfig.STREAILER_URL) ?: return emptyList()
        if (!declaresResource(addon, "stream")) return emptyList()
        val id = ids.imdb
            ?: ids.tmdb?.let { "tmdb:$it" }
            ?: ids.kitsu?.let { "kitsu:$it" }
            ?: return emptyList()
        val root = fetchJson("${addon.baseUrl}/stream/${enc(type)}/${enc(id)}.json", ATTEMPT_MS) ?: return emptyList()
        val streams = root["streams"] as? JsonArray ?: return emptyList()
        val out = LinkedHashMap<String, TrailerInfo>()
        for (el in streams) {
            if (out.size >= 3) break
            val o = el as? JsonObject ?: continue
            val key = youtubeKey(
                jStr(o, "ytId") ?: jStr(o, "ytid") ?: jStr(o, "externalUrl") ?: jStr(o, "url")
            ) ?: continue
            if (out.containsKey(key)) continue
            out[key] = TrailerInfo(
                url = "https://www.youtube.com/watch?v=$key",
                title = (jStr(o, "title") ?: jStr(o, "name"))?.lineSequence()?.firstOrNull()?.trim()
                    ?.takeIf { it.isNotEmpty() } ?: "Trailer",
                thumbnailUrl = "https://img.youtube.com/vi/$key/hqdefault.jpg"
            )
        }
        return out.values.toList()
    }

    /**
     * Reads the More Like This `stream` resource (a list of recommended titles) and turns each one
     * into a poster card using Cinemeta. Needs an IMDb id; silently returns nothing otherwise.
     */
    private suspend fun similarFor(type: String, ids: ExtIds): List<MediaSummary> {
        val imdb = ids.imdb ?: return emptyList()
        val addon = manifestOf(MetaAddonConfig.MORE_LIKE_THIS_URL) ?: return emptyList()
        if (!declaresResource(addon, "stream")) return emptyList()
        val root = fetchJson("${addon.baseUrl}/stream/${enc(type)}/${enc(imdb)}.json", ATTEMPT_MS) ?: return emptyList()
        val streams = root["streams"] as? JsonArray ?: return emptyList()

        val wanted = LinkedHashMap<String, String>()
        for (el in streams) {
            val o = el as? JsonObject ?: continue
            val blob = listOf("externalUrl", "url", "name", "title", "description")
                .mapNotNull { jStr(o, it) }
                .joinToString(" ")
            val id = IMDB_REGEX.find(blob)?.value?.lowercase(Locale.US) ?: continue
            if (id == imdb.lowercase(Locale.US)) continue
            val kind = DETAIL_TYPE_REGEX.find(blob)?.groupValues?.get(1)?.lowercase(Locale.US) ?: type
            wanted.putIfAbsent(id, kind)
            if (wanted.size >= MAX_SIMILAR) break
        }
        if (wanted.isEmpty()) return emptyList()

        val gate = Semaphore(5)
        val found: List<MediaSummary?> = coroutineScope {
            wanted.entries.map { (id, kind) ->
                async {
                    gate.withPermit {
                        val meta = fetchJson(
                            "${MetaAddonConfig.CINEMETA_BASE_URL}/meta/${enc(kind)}/${enc(id)}.json",
                            ATTEMPT_MS
                        )?.get("meta") as? JsonObject
                        val name = meta?.let { jStr(it, "name") }
                        val poster = meta?.let { jStr(it, "poster") }
                        if (meta == null || name == null || poster == null) {
                            null
                        } else {
                            MediaSummary(
                                id = stableId("${MetaAddons.PROVIDER_ID}:rec:$id"),
                                providerId = MetaAddons.PROVIDER_ID,
                                providerName = MetaAddons.PROVIDER_NAME,
                                title = name,
                                url = "$kind::$id",
                                type = if (kind == "movie") MediaType.MOVIE else MediaType.TV_SERIES,
                                posterUrl = poster,
                                year = (jStr(meta, "releaseInfo") ?: jStr(meta, "year"))?.take(4)?.toIntOrNull(),
                                rating = jStr(meta, "imdbRating")?.toDoubleOrNull()?.takeIf { it > 0.0 }
                            )
                        }
                    }
                }
            }.awaitAll()
        }
        return found.filterNotNull()
    }

    // ================================================================ MANIFESTS

    private suspend fun manifestOf(url: String): LoadedAddon? {
        val now = System.currentTimeMillis()
        val cached = manifests[url]
        if (cached != null && now - cached.fetchedAt < MANIFEST_TTL_MS) return cached
        val missAt = manifestMisses[url]
        if (missAt != null && now - missAt < MANIFEST_RETRY_MS) return cached
        val root = fetchJson(normalizeManifestUrl(url), MANIFEST_MS)
        if (root == null) {
            manifestMisses[url] = now
            return cached
        }
        manifestMisses.remove(url)
        val loaded = LoadedAddon(
            name = jStr(root, "name") ?: url,
            baseUrl = baseUrlOf(url),
            manifest = root,
            fetchedAt = now
        )
        manifests[url] = loaded
        return loaded
    }

    private fun normalizeManifestUrl(raw: String): String {
        var u = raw.trim()
        if (u.startsWith("stremio://", ignoreCase = true)) u = "https://" + u.substring("stremio://".length)
        if (!u.contains("://")) u = "https://$u"
        val noQuery = u.substringBefore('?')
        return if (noQuery.endsWith("/manifest.json", ignoreCase = true)) u else noQuery.trimEnd('/') + "/manifest.json"
    }

    private fun baseUrlOf(raw: String): String {
        val u = normalizeManifestUrl(raw).substringBefore('?').trimEnd('/')
        return u.removeSuffix("/manifest.json").trimEnd('/')
    }

    private fun declaresResource(addon: LoadedAddon, resource: String): Boolean {
        val arr = addon.manifest["resources"] as? JsonArray ?: return false
        for (el in arr) {
            when (el) {
                is JsonPrimitive -> if (el !is JsonNull && el.content.equals(resource, ignoreCase = true)) return true
                is JsonObject -> if (jStr(el, "name").equals(resource, ignoreCase = true)) return true
                else -> {}
            }
        }
        return false
    }

    private fun supportsType(addon: LoadedAddon, resource: String, type: String): Boolean {
        val arr = addon.manifest["resources"] as? JsonArray
        if (arr != null) {
            for (el in arr) {
                val o = el as? JsonObject ?: continue
                if (!jStr(o, "name").equals(resource, ignoreCase = true)) continue
                val types = jStrings(o, "types")
                if (types.isNotEmpty()) return types.any { it.equals(type, ignoreCase = true) }
            }
        }
        val top = jStrings(addon.manifest, "types")
        return top.isEmpty() || top.any { it.equals(type, ignoreCase = true) }
    }

    private fun metaPrefixes(addon: LoadedAddon): List<String> {
        val arr = addon.manifest["resources"] as? JsonArray
        if (arr != null) {
            for (el in arr) {
                val o = el as? JsonObject ?: continue
                if (!jStr(o, "name").equals("meta", ignoreCase = true)) continue
                val own = jStrings(o, "idPrefixes")
                if (own.isNotEmpty()) return own
            }
        }
        return jStrings(addon.manifest, "idPrefixes")
    }

    // ================================================================ HTTP

    private suspend fun fetchJson(url: String, timeoutMs: Long): JsonObject? {
        val request = try {
            Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json, text/plain, */*")
                .get()
                .build()
        } catch (e: IllegalArgumentException) {
            return null
        }
        val client = okHttpClient.newBuilder()
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()
        return try {
            client.newCall(request).awaitResponse().use { resp ->
                if (!resp.isSuccessful) {
                    null
                } else {
                    val body = resp.body.string()
                    json.parseToJsonElement(body) as? JsonObject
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

    // ================================================================ SMALL HELPERS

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

    private fun jInt(o: JsonObject, key: String): Int? = jStr(o, key)?.toDoubleOrNull()?.toInt()

    private fun jStrings(o: JsonObject, key: String): List<String> {
        return when (val v = o[key]) {
            is JsonArray -> v.mapNotNull { el ->
                val p = el as? JsonPrimitive
                if (p == null || p is JsonNull) {
                    null
                } else {
                    p.content.trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                }
            }
            is JsonPrimitive -> if (v is JsonNull) {
                emptyList()
            } else {
                v.content.split(',').map { it.trim() }.filter { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            }
            else -> emptyList()
        }
    }

    private fun fullImage(path: String): String = when {
        path.startsWith("http://") || path.startsWith("https://") -> path
        path.startsWith("//") -> "https:$path"
        path.startsWith("/") -> "https://image.tmdb.org/t/p/w185$path"
        else -> path
    }

    private fun youtubeKey(raw: String?): String? {
        val v = raw?.trim().orEmpty()
        if (v.isEmpty()) return null
        val fromUrl = Regex("(?:v=|youtu\\.be/|embed/)([A-Za-z0-9_-]{6,})").find(v)?.groupValues?.get(1)
        if (fromUrl != null) return fromUrl
        return v.takeIf { Regex("^[A-Za-z0-9_-]{6,20}$").matches(it) }
    }

    private fun parseRuntime(raw: String?): Int? {
        val v = raw?.trim().orEmpty()
        if (v.isEmpty()) return null
        v.toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        var minutes = 0
        Regex("(?i)(\\d+)\\s*h").find(v)?.let { minutes += (it.groupValues[1].toIntOrNull() ?: 0) * 60 }
        Regex("(?i)(\\d+)\\s*m(?!s)").find(v)?.let { minutes += it.groupValues[1].toIntOrNull() ?: 0 }
        if (minutes == 0) {
            Regex("(\\d+)").find(v)?.let { minutes = it.groupValues[1].toIntOrNull() ?: 0 }
        }
        return minutes.takeIf { it > 0 }
    }

    private fun parseEpoch(raw: String?): Long? {
        val v = raw?.trim().orEmpty()
        if (v.isEmpty()) return null
        return try {
            java.time.Instant.parse(v).toEpochMilli()
        } catch (e: Exception) {
            try {
                java.time.LocalDate.parse(v.take(10))
                    .atStartOfDay(java.time.ZoneOffset.UTC)
                    .toInstant()
                    .toEpochMilli()
            } catch (e2: Exception) {
                null
            }
        }
    }

    private fun normTitle(s: String): String = s.lowercase(Locale.US)
        .replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun titleSimilarity(a: String, b: String): Double {
        val x = normTitle(a)
        val y = normTitle(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        if (x.contains(y) || y.contains(x)) return 0.85
        val tx = x.split(' ').toSet()
        val ty = y.split(' ').toSet()
        val union = tx.union(ty).size.toDouble()
        if (union == 0.0) return 0.0
        return tx.intersect(ty).size.toDouble() / union
    }

    companion object {
        private val IMDB_REGEX = Regex("tt\\d{5,12}", RegexOption.IGNORE_CASE)
        private val TMDB_HINT_REGEX = Regex("(?i)(?:^|[^a-z])tmdb:(\\d{1,9})")
        private val KITSU_HINT_REGEX = Regex("(?i)(?:^|[^a-z])kitsu[:/](\\d{1,9})")
        private val DETAIL_TYPE_REGEX = Regex("(?i)/detail/(movie|series)/")
        private val TRAILER_NOISE_REGEX = Regex("\\b(reaction|review|explained|breakdown|recap|ending|theory|fan made|fanmade)\\b")
        private const val KITSU_SOURCE = "Kitsu"
        private val PLUS_PROVIDER_REGEX = Regex("^provider_([a-z0-9]+)_([a-z]+)_", RegexOption.IGNORE_CASE)

        /** "... Season 2", "... 2nd Season", optionally wrapped in brackets, at the end of a title. */
        private val SEASON_SUFFIX_REGEX = Regex(
            "(?i)\\s*[\\(\\[]?\\s*(?:season\\s*(\\d{1,2})|(\\d{1,2})(?:st|nd|rd|th)\\s+season)\\s*[\\)\\]]?\\s*$"
        )

        private val SERVICE_CODES: Map<StreamingServiceFilter, ServiceCodes> = mapOf(
            StreamingServiceFilter.NETFLIX to ServiceCodes("nfx", "nfx"),
            StreamingServiceFilter.APPLE_TV to ServiceCodes("atp", "atv"),
            StreamingServiceFilter.PRIME_VIDEO to ServiceCodes("amp", "prv"),
            StreamingServiceFilter.DISNEY_PLUS to ServiceCodes("dnp", "dnp"),
            StreamingServiceFilter.MAX to ServiceCodes("hbm", "max")
        )

        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        private const val MANIFEST_TTL_MS = 6L * 60 * 60 * 1000
        private const val MANIFEST_RETRY_MS = 90L * 1000
        private const val DOC_TTL_MS = 6L * 60 * 60 * 1000
        private const val ROW_TTL_MS = 10L * 60 * 1000

        private const val MANIFEST_MS = 7_000L
        private const val ATTEMPT_MS = 5_000L
        private const val CATALOG_MS = 9_000L
        private const val SOURCE_BUDGET_MS = 14_000L
        private const val ID_RESOLVE_BUDGET_MS = 10_000L
        private const val RATINGS_BUDGET_MS = 5_000L
        private const val ENRICH_BUDGET_MS = 32_000L
        private const val VIRTUAL_BUDGET_MS = 16_000L
        private const val SERVICE_BUDGET_MS = 32_000L
        private const val MAX_ROW_ITEMS = 100
        private const val EXTRA_PAGES = 2
        private const val PAGE_MS = 6_000L
        private const val TRAILER_BUDGET_MS = 10_000L
        private const val SIMILAR_BUDGET_MS = 10_000L
        private const val MAX_SIMILAR = 12
        private const val MAX_RECOMMENDATIONS = 30
    }
}
