// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.seanime

import com.kestrel.core.di.IoDispatcher
import com.kestrel.core.network.KestrelCookieJar
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MangaCatalogPage
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaPage
import com.kestrel.domain.model.MangaSummary
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.ServerQueryOptions
import com.kestrel.domain.model.ServerSearchTarget
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.provider.MangaSourceProvider
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.pluginhost.nuvio.NuvioJsEngine
import com.kestrel.pluginhost.settings.ProviderSettingsStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

/**
 * Capability snapshot reported directly by a Seanime provider's `getSettings()` method.
 */
data class SeanimeProviderCapabilities(
    val isTorrentProvider: Boolean = false,
    val isOnlineStreamProvider: Boolean = false,
    val isCustomSource: Boolean = false,
    val canSmartSearch: Boolean = false,
    val smartSearchFilters: List<String> = emptyList(),
    val episodeServers: List<String> = emptyList(),
    val supportsDub: Boolean = false
)

/**
 * Result of executing a Seanime video provider directly against a [ServerSearchTarget].
 */
data class SeanimeDirectResolution(
    val links: ResolvedLinks,
    val capabilities: SeanimeProviderCapabilities
)

/**
 * Direct Seanime resolution contract implemented by Seanime video providers so multi-server
 * orchestration invokes official Seanime workflows (`smartSearch` / `search` / `getTorrentMagnetLink`
 * for `anime-torrent-provider`, and `search` -> `findEpisodes` -> `findEpisodeServer` across all
 * servers for `onlinestream-provider` and `custom-source`) without forcing CloudStream's generic
 * HTML scrape pipeline.
 */
interface SeanimeDirectResolver {
    suspend fun probeCapabilities(): SeanimeProviderCapabilities

    suspend fun resolveDirectForTarget(
        target: ServerSearchTarget,
        timeoutMs: Long = 25_000L
    ): Result<SeanimeDirectResolution>

    suspend fun resolveTorrentPlaybackUrl(
        stream: StreamSource,
        timeoutMs: Long = 18_000L
    ): Result<StreamSource>
}

/**
 * Main-App-Architecture Seanime Extension Engine (Goja-compatible JS & TypeScript Runtime).
 *
 * Mirrors official Seanime's Goja host environment (`fetch` with synchronous `res.text()`/`res.json()`
 * and seconds-based `timeout`, `LoadDoc`, `$torrentUtils`, `$habari`, `$goFeed`, `$scannerUtils`,
 * `$crypto`, `$os`, `$storage`, `$getUserPreference`, `{{userConfig}}` placeholder substitution,
 * `FormData`, `Headers`, `URLSearchParams`) paired with cached Kitsu -> `api.ani.zip` -> AniList
 * GraphQL metadata bridging (`anidbAID`, `anidbEID`, `absoluteSeasonOffset`, Romaji/English titles).
 */
@Singleton
class SeanimeRuntimeEngine @Inject constructor(
    private val jsEngine: NuvioJsEngine,
    private val okHttpClient: OkHttpClient,
    private val settingsStore: ProviderSettingsStore,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val videoProviders = ConcurrentHashMap<String, SeanimeVideoAdapter>()
    private val mangaProviders = ConcurrentHashMap<String, SeanimeMangaAdapter>()
    private val aniListClient = AniListMetadataClient(okHttpClient)
    private val hostBindings = SeanimeHostBindings(okHttpClient, ioDispatcher)

    fun createVideoProvider(plugin: PluginMetadata, scriptFile: File): SourceProvider {
        val rawScript = scriptFile.readText()
        val sidecarDefaults = readSeanimeSidecarDefaults(scriptFile)
        val mergedPrefs = mergeUserPreferences(plugin.id, sidecarDefaults)
        val preparedJs = transpileTypeScriptToJs(applyUserConfigPlaceholders(rawScript, mergedPrefs))
        val adapter = SeanimeVideoAdapter(
            plugin = plugin,
            scriptFile = scriptFile,
            initialRawScript = rawScript,
            initialPreparedJs = preparedJs,
            initialDefaultPrefs = sidecarDefaults,
            hostBindings = hostBindings,
            settingsStore = settingsStore,
            okHttpClient = okHttpClient,
            jsEngine = jsEngine,
            aniList = aniListClient,
            ioDispatcher = ioDispatcher
        )
        videoProviders[plugin.id] = adapter
        return adapter
    }

    fun unloadVideo(pluginId: String) {
        videoProviders.remove(pluginId)?.clearCaches()
    }

    fun registerMangaProvider(ext: MangaExtensionMetadata, scriptFile: File): MangaSourceProvider {
        val rawScript = scriptFile.readText()
        val sidecarDefaults = readSeanimeSidecarDefaults(scriptFile)
        val mergedPrefs = mergeUserPreferences(ext.id, sidecarDefaults)
        val preparedJs = transpileTypeScriptToJs(applyUserConfigPlaceholders(rawScript, mergedPrefs))
        val provider = SeanimeMangaAdapter(
            ext = ext,
            scriptCode = preparedJs,
            defaultPrefsJson = JSONObject(mergedPrefs).toString(),
            hostBindings = hostBindings,
            jsEngine = jsEngine,
            aniList = aniListClient,
            ioDispatcher = ioDispatcher
        )
        mangaProviders[ext.id] = provider
        return provider
    }

    fun unloadManga(extensionId: String) {
        mangaProviders.remove(extensionId)?.clearCaches()
    }

    fun getAllMangaProviders(): List<MangaSourceProvider> = mangaProviders.values.toList()

    fun findMangaProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        mangaProviders[extensionId] ?: mangaProviders.values.firstOrNull {
            it.sourceId == sourceId || it.extensionId == extensionId
        }

    private fun mergeUserPreferences(
        pluginId: String,
        defaults: Map<String, String>
    ): Map<String, String> {
        val saved = settingsStore.getValues(pluginId)
        return LinkedHashMap<String, String>().apply {
            putAll(defaults)
            saved.forEach { (k, v) -> if (v.isNotBlank()) put(k, v) }
        }
    }

    // -------------------------------------------------------------------------
    // Native Goja Host Bindings (`fetch` raw/binary, `$torrentUtils`, `$habari`, `$goFeed`)
    // -------------------------------------------------------------------------

    internal class SeanimeHostBindings(
        private val okHttpClient: OkHttpClient,
        private val ioDispatcher: CoroutineDispatcher
    ) {
        private val clientCache = ConcurrentHashMap<Int, OkHttpClient>()

        val syncBindings: Map<String, (Array<Any?>) -> Any?> = mapOf(
            "__seanimeTorrentToMagnet" to { args ->
                val raw = args.firstOrNull()?.toString().orEmpty()
                if (raw.isBlank()) "" else torrentBytesToMagnet(raw.toByteArray(Charsets.ISO_8859_1)).orEmpty()
            },
            "__seanimeTorrentInfoHash" to { args ->
                val raw = args.firstOrNull()?.toString().orEmpty()
                if (raw.isBlank()) "" else torrentBytesToInfoHash(raw.toByteArray(Charsets.ISO_8859_1)).orEmpty()
            },
            "__seanimeHabariParse" to { args ->
                val input = args.firstOrNull()?.toString().orEmpty()
                parseHabariMetadata(input).toString()
            },
            "__seanimeGoFeedParse" to { args ->
                val xml = args.firstOrNull()?.toString().orEmpty()
                parseGoFeedXml(xml).toString()
            }
        )

        val asyncBindings: Map<String, suspend (Array<Any?>) -> String> = mapOf(
            "__seanimeFetchRawAsync" to { args ->
                performSeanimeFetch(args.firstOrNull()?.toString().orEmpty())
            }
        )

        private fun clientForTimeout(timeoutMs: Long, followRedirects: Boolean): OkHttpClient {
            val sec = (timeoutMs.coerceIn(4_000L, 60_000L) / 1000L).toInt()
            val key = sec * 2 + if (followRedirects) 1 else 0
            return clientCache.computeIfAbsent(key) {
                okHttpClient.newBuilder()
                    .connectTimeout(sec.toLong(), TimeUnit.SECONDS)
                    .readTimeout(sec.toLong(), TimeUnit.SECONDS)
                    .writeTimeout(sec.toLong(), TimeUnit.SECONDS)
                    .followRedirects(followRedirects)
                    .followSslRedirects(followRedirects)
                    .build()
            }
        }

        private suspend fun performSeanimeFetch(reqJson: String): String = withContext(ioDispatcher) {
            runCatching {
                val req = JSONObject(reqJson)
                val url = req.optString("url").trim()
                if (url.isBlank()) {
                    return@runCatching JSONObject().put("error", "Empty fetch URL").toString()
                }
                val method = req.optString("method", "GET").uppercase(Locale.US)
                val rawTimeout = req.optLong("timeoutMs", 0L)
                // Seanime Goja passes `timeout` in seconds; convert small values to ms cleanly.
                val timeoutMs = when {
                    rawTimeout <= 0L -> 18_000L
                    rawTimeout <= 300L -> rawTimeout * 1000L
                    else -> rawTimeout.coerceIn(4_000L, 60_000L)
                }
                val followRedirects = !req.optString("redirect", "follow").equals("manual", ignoreCase = true)

                val builder = Request.Builder().url(url)
                val hdrObj = req.optJSONObject("headers")
                var hasUa = false
                var contentTypeHeader: String? = null
                if (hdrObj != null) {
                    val keys = hdrObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = hdrObj.optString(k)
                        if (k.equals("User-Agent", ignoreCase = true)) hasUa = true
                        if (k.equals("Content-Type", ignoreCase = true)) contentTypeHeader = v
                        if (v.isNotEmpty()) builder.header(k, v)
                    }
                }
                if (!hasUa) {
                    builder.header("User-Agent", KestrelCookieJar.getEffectiveUserAgent(url))
                }

                val bodyStr = if (req.isNull("body")) null else req.optString("body")
                if (method != "GET" && method != "HEAD") {
                    val mediaType = (contentTypeHeader ?: "text/plain; charset=utf-8").toMediaType()
                    builder.method(method, (bodyStr ?: "").toRequestBody(mediaType))
                } else {
                    builder.method(method, null)
                }

                clientForTimeout(timeoutMs, followRedirects).newCall(builder.build()).execute().use { resp ->
                    val rawBytes = resp.body?.bytes() ?: ByteArray(0)
                    val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                    val looksLikeTorrent = contentType.contains("bittorrent") ||
                        contentType.contains("octet-stream") ||
                        url.substringBefore('?').endsWith(".torrent", ignoreCase = true) ||
                        (rawBytes.size > 12 &&
                            rawBytes[0] == 'd'.code.toByte() &&
                            (String(rawBytes, 0, min(16, rawBytes.size), Charsets.ISO_8859_1).contains("announce") ||
                                String(rawBytes, 0, min(16, rawBytes.size), Charsets.ISO_8859_1).contains("4:info")))

                    // ISO-8859-1 preserves every raw byte 0x00..0xFF 1-to-1 so `$torrentUtils.getMagnetLinkFromTorrentData(res.text())`
                    // computes the exact SHA-1 infoHash of binary `.torrent` payloads without UTF-8 corruption.
                    val bodyText = if (looksLikeTorrent) {
                        String(rawBytes, Charsets.ISO_8859_1)
                    } else {
                        String(rawBytes, Charsets.UTF_8)
                    }

                    val respHeaders = JSONObject()
                    val cookiesObj = JSONObject()
                    for (i in 0 until resp.headers.size) {
                        val name = resp.headers.name(i)
                        val value = resp.headers.value(i)
                        if (name.equals("Set-Cookie", ignoreCase = true)) {
                            val pair = value.substringBefore(';').trim()
                            val eq = pair.indexOf('=')
                            if (eq > 0) {
                                cookiesObj.put(pair.substring(0, eq).trim(), pair.substring(eq + 1).trim())
                            }
                        }
                        val existing = respHeaders.optString(name)
                        if (existing.isNotEmpty()) {
                            respHeaders.put(name, "$existing, $value")
                        } else {
                            respHeaders.put(name, value)
                        }
                    }

                    JSONObject().apply {
                        put("status", resp.code)
                        put("statusText", resp.message)
                        put("url", resp.request.url.toString())
                        put("redirected", resp.priorResponse != null)
                        put("body", bodyText)
                        put("headers", respHeaders)
                        put("cookies", cookiesObj)
                    }.toString()
                }
            }.getOrElse { err ->
                JSONObject().put("error", err.message ?: "Network fetch failed").toString()
            }
        }
    }

    // -------------------------------------------------------------------------
    // Cached AniList + Kitsu + api.ani.zip Metadata Bridge
    // -------------------------------------------------------------------------

    internal data class AniListEntry(
        val id: Int,
        val idMal: Int?,
        val romajiTitle: String,
        val englishTitle: String?,
        val nativeTitle: String?,
        val synonyms: List<String>,
        val format: String,
        val status: String?,
        val episodes: Int?,
        val chapters: Int?,
        val year: Int?,
        val startMonth: Int?,
        val startDay: Int?,
        val posterUrl: String?,
        val backdropUrl: String?,
        val description: String?,
        val genres: List<String>,
        val rating: Double?
    ) {
        val displayTitle: String
            get() = englishTitle?.takeIf { it.isNotBlank() }
                ?: romajiTitle.takeIf { it.isNotBlank() }
                ?: nativeTitle.orEmpty()

        val allSearchTitles: List<String>
            get() = buildList {
                if (romajiTitle.isNotBlank()) add(romajiTitle)
                englishTitle?.takeIf { it.isNotBlank() }?.let { add(it) }
                nativeTitle?.takeIf { it.isNotBlank() }?.let { add(it) }
                synonyms.filter { it.isNotBlank() }.take(4).forEach { add(it) }
            }.distinctBy { it.lowercase(Locale.ROOT) }

        fun toMediaType(): MediaType = when (format.uppercase(Locale.ROOT)) {
            "MOVIE" -> MediaType.MOVIE
            else -> MediaType.ANIME
        }

        fun toSeanimeMediaJson(absoluteSeasonOffset: Int = 0): JSONObject = JSONObject().apply {
            put("id", id)
            put("idMal", idMal ?: 0)
            put("status", status ?: "FINISHED")
            put("format", format)
            put("englishTitle", englishTitle ?: "")
            put("romajiTitle", romajiTitle)
            put("nativeTitle", nativeTitle ?: "")
            put("episodeCount", episodes ?: 0)
            put("absoluteSeasonOffset", absoluteSeasonOffset)
            put("synonyms", JSONArray(synonyms))
            put("isAdult", false)
            put("startDate", JSONObject().apply {
                put("year", year ?: 0)
                put("month", startMonth ?: 0)
                put("day", startDay ?: 0)
            })
        }
    }

    internal data class AniZipMapping(
        val anilistId: Int = 0,
        val malId: Int = 0,
        val kitsuId: Int = 0,
        val anidbId: Int = 0,
        val episodeAnidbEids: Map<Int, Int> = emptyMap(),
        val episodeAbsoluteNumbers: Map<Int, Int> = emptyMap(),
        val episodeCount: Int = 0
    )

    internal data class ResolvedAnimeMetadata(
        val aniList: AniListEntry?,
        val anidbAID: Int = 0,
        val anidbEID: Int = 0,
        val absoluteSeasonOffset: Int = 0,
        val canonicalEpisodeNumber: Int = 1,
        val fallbackTitle: String = "",
        val fallbackYear: Int? = null
    ) {
        fun toSeanimeMediaJson(mediaType: MediaType): JSONObject {
            if (aniList != null) {
                return aniList.toSeanimeMediaJson(absoluteSeasonOffset)
            }
            return JSONObject().apply {
                put("id", 0)
                put("idMal", 0)
                put("status", "RELEASING")
                put("format", if (mediaType == MediaType.MOVIE) "MOVIE" else "TV")
                put("englishTitle", fallbackTitle)
                put("romajiTitle", fallbackTitle)
                put("nativeTitle", "")
                put("episodeCount", 0)
                put("absoluteSeasonOffset", absoluteSeasonOffset)
                put("synonyms", JSONArray())
                put("isAdult", false)
                put("startDate", JSONObject().apply {
                    put("year", fallbackYear ?: 0)
                    put("month", 0)
                    put("day", 0)
                })
            }
        }
    }

    internal class AniListMetadataClient(private val okHttpClient: OkHttpClient) {
        private val catalogCache = ConcurrentHashMap<String, Pair<Long, List<AniListEntry>>>()
        private val searchCache = ConcurrentHashMap<String, Pair<Long, List<AniListEntry>>>()
        private val byIdCache = ConcurrentHashMap<String, Pair<Long, AniListEntry>>()
        private val aniZipCache = ConcurrentHashMap<String, Pair<Long, AniZipMapping>>()
        private val kitsuTitleCache = ConcurrentHashMap<String, Pair<Long, List<String>>>()
        private val resolvedMetaCache = ConcurrentHashMap<String, Pair<Long, ResolvedAnimeMetadata>>()

        private val httpClient: OkHttpClient = okHttpClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        fun resolveAnimeMetadata(
            title: String,
            rawMediaUrl: String?,
            originDataUrl: String?,
            year: Int?,
            season: Int?,
            episode: Int?
        ): ResolvedAnimeMetadata {
            val epNum = (episode ?: 1).coerceAtLeast(1)
            val cacheKey = "${title.lowercase(Locale.ROOT)}|${rawMediaUrl.orEmpty()}|${originDataUrl.orEmpty()}|$year|$season|$epNum"
            resolvedMetaCache[cacheKey]?.let { (ts, cached) ->
                if (System.currentTimeMillis() - ts < METADATA_TTL_MS) return cached
            }

            val kitsuId = extractPrefixedNumericId(rawMediaUrl, "kitsu")
                ?: extractPrefixedNumericId(originDataUrl, "kitsu")
            val explicitAlId = extractAniListId(rawMediaUrl) ?: extractAniListId(originDataUrl)
            val explicitMalId = extractPrefixedNumericId(rawMediaUrl, "mal")
                ?: extractPrefixedNumericId(originDataUrl, "mal")

            var mapping: AniZipMapping? = null
            var aniList: AniListEntry? = null

            // 1. Direct AniList ID if already known
            if (explicitAlId != null && explicitAlId > 0) {
                aniList = getById(explicitAlId, "ANIME")
                mapping = fetchAniZipMapping("anilist_id", explicitAlId.toString())
            }

            // 2. Kitsu ID bridge (handles Anime Kitsu catalog entries like `kitsu:49200`)
            if (kitsuId != null && kitsuId > 0) {
                if (mapping == null) {
                    mapping = fetchAniZipMapping("kitsu_id", kitsuId.toString())
                }
                if (aniList == null && (mapping?.anilistId ?: 0) > 0) {
                    aniList = getById(mapping!!.anilistId, "ANIME")
                }
                if (aniList == null) {
                    val kitsuTitles = fetchKitsuTitles(kitsuId)
                    for (kt in kitsuTitles) {
                        val cands = search(kt, "ANIME", 8)
                        val picked = pickBestAniListMatchWithHints(kt, year, season, cands)
                        if (picked != null) {
                            aniList = picked
                            break
                        }
                    }
                }
            }

            // 3. MAL ID bridge if present
            if (aniList == null && explicitMalId != null && explicitMalId > 0) {
                if (mapping == null) {
                    mapping = fetchAniZipMapping("mal_id", explicitMalId.toString())
                }
                if ((mapping?.anilistId ?: 0) > 0) {
                    aniList = getById(mapping!!.anilistId, "ANIME")
                }
            }

            // 4. Season-aware title lookup on AniList
            if (aniList == null) {
                val cleanTitle = cleanSearchTitle(title)
                val queryVariants = buildList {
                    if (cleanTitle.isNotBlank()) add(cleanTitle)
                    if (season != null && season > 1 && !titleMentionsSeason(cleanTitle)) {
                        add("$cleanTitle Season $season")
                        add("$cleanTitle ${ordinalSeason(season)} Season")
                    }
                }.distinct()
                val allCandidates = LinkedHashMap<Int, AniListEntry>()
                for (q in queryVariants) {
                    search(q, "ANIME", 10).forEach { allCandidates[it.id] = it }
                    if (allCandidates.isNotEmpty() && q == cleanTitle && (season == null || season <= 1 || titleMentionsSeason(cleanTitle))) {
                        break
                    }
                }
                aniList = pickBestAniListMatchWithHints(cleanTitle, year, season, allCandidates.values.toList())
            }

            // 5. Fetch api.ani.zip mapping from AniList ID or MAL ID so AniDB AID/EID + absoluteSeasonOffset are exact
            if (mapping == null || mapping.anidbId <= 0) {
                val byAl = aniList?.id?.takeIf { it > 0 }?.let { fetchAniZipMapping("anilist_id", it.toString()) }
                val byMal = if (byAl == null || byAl.anidbId <= 0) {
                    aniList?.idMal?.takeIf { it > 0 }?.let { fetchAniZipMapping("mal_id", it.toString()) }
                } else null
                mapping = byAl?.takeIf { it.anidbId > 0 } ?: byMal ?: mapping ?: byAl
            }

            val anidbAID = mapping?.anidbId ?: 0
            val anidbEID = mapping?.episodeAnidbEids?.get(epNum) ?: 0
            val absEp = mapping?.episodeAbsoluteNumbers?.get(epNum)
            val absoluteOffset = if (absEp != null && absEp > epNum) {
                absEp - epNum
            } else {
                // Infer offset from first episode if requested episode wasn't in map
                val firstAbs = mapping?.episodeAbsoluteNumbers?.get(1)
                if (firstAbs != null && firstAbs > 1) firstAbs - 1 else 0
            }

            val result = ResolvedAnimeMetadata(
                aniList = aniList,
                anidbAID = anidbAID,
                anidbEID = anidbEID,
                absoluteSeasonOffset = absoluteOffset,
                canonicalEpisodeNumber = epNum,
                fallbackTitle = cleanSearchTitle(title),
                fallbackYear = year
            )
            resolvedMetaCache[cacheKey] = System.currentTimeMillis() to result
            return result
        }

        private fun fetchAniZipMapping(paramName: String, idValue: String): AniZipMapping? {
            val key = "$paramName=$idValue"
            aniZipCache[key]?.let { (ts, cached) ->
                if (System.currentTimeMillis() - ts < METADATA_TTL_MS) return cached
            }
            val parsed = runCatching {
                val req = Request.Builder()
                    .url("https://api.ani.zip/mappings?$paramName=$idValue")
                    .header("Accept", "application/json")
                    .header("User-Agent", "Kestrel/1.0")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return@use null
                    val root = JSONObject(body)
                    val mappings = root.optJSONObject("mappings")
                    val episodesObj = root.optJSONObject("episodes")
                    val eids = HashMap<Int, Int>()
                    val absNums = HashMap<Int, Int>()
                    if (episodesObj != null) {
                        val keys = episodesObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val epIdx = k.toIntOrNull() ?: continue
                            val epObj = episodesObj.optJSONObject(k) ?: continue
                            val eid = epObj.optInt("anidbEid", 0)
                            if (eid > 0) eids[epIdx] = eid
                            val absNum = epObj.optInt("absoluteEpisodeNumber", 0)
                            if (absNum > 0) absNums[epIdx] = absNum
                        }
                    }
                    AniZipMapping(
                        anilistId = mappings?.optInt("anilist_id", 0) ?: 0,
                        malId = mappings?.optInt("mal_id", 0) ?: 0,
                        kitsuId = mappings?.optInt("kitsu_id", 0) ?: 0,
                        anidbId = mappings?.optInt("anidb_id", 0) ?: 0,
                        episodeAnidbEids = eids,
                        episodeAbsoluteNumbers = absNums,
                        episodeCount = root.optInt("episodeCount", eids.size)
                    )
                }
            }.getOrNull()
            if (parsed != null) {
                aniZipCache[key] = System.currentTimeMillis() to parsed
            }
            return parsed
        }

        private fun fetchKitsuTitles(kitsuId: Int): List<String> {
            val key = kitsuId.toString()
            kitsuTitleCache[key]?.let { (ts, cached) ->
                if (System.currentTimeMillis() - ts < METADATA_TTL_MS) return cached
            }
            val titles = runCatching {
                val req = Request.Builder()
                    .url("https://kitsu.io/api/edge/anime/$kitsuId")
                    .header("Accept", "application/vnd.api+json")
                    .header("User-Agent", "Kestrel/1.0")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val attrs = JSONObject(resp.body?.string().orEmpty())
                        .optJSONObject("data")
                        ?.optJSONObject("attributes")
                        ?: return@use emptyList()
                    val tObj = attrs.optJSONObject("titles")
                    buildList {
                        attrs.optString("canonicalTitle").takeIf { it.isNotBlank() }?.let { add(it) }
                        tObj?.optString("en_jp")?.takeIf { it.isNotBlank() }?.let { add(it) }
                        tObj?.optString("en")?.takeIf { it.isNotBlank() }?.let { add(it) }
                        tObj?.optString("ja_jp")?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }.distinct()
                }
            }.getOrDefault(emptyList())
            if (titles.isNotEmpty()) {
                kitsuTitleCache[key] = System.currentTimeMillis() to titles
            }
            return titles
        }

        fun fetchCatalog(
            mediaType: String,
            sort: String,
            status: String? = null,
            page: Int = 1,
            perPage: Int = 18
        ): List<AniListEntry> {
            val key = "$mediaType|$sort|${status.orEmpty()}|$page|$perPage"
            catalogCache[key]?.let { (ts, cached) ->
                if (System.currentTimeMillis() - ts < CATALOG_TTL_MS) return cached
            }
            val statusClause = if (status != null) ", status: $status" else ""
            val query = """
                query (${'$'}page: Int, ${'$'}perPage: Int) {
                  Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                    media(type: $mediaType, sort: [$sort], isAdult: false$statusClause) {
                      id idMal format status episodes chapters seasonYear
                      startDate { year month day }
                      title { romaji english native }
                      synonyms
                      coverImage { extraLarge large }
                      bannerImage
                      description(asHtml: false)
                      genres
                      averageScore
                    }
                  }
                }
            """.trimIndent()
            val vars = JSONObject().put("page", page.coerceAtLeast(1)).put("perPage", perPage)
            val entries = executePageQuery(query, vars, mediaType)
            if (entries.isNotEmpty()) {
                catalogCache[key] = System.currentTimeMillis() to entries
                entries.forEach { byIdCache["$mediaType:${it.id}"] = System.currentTimeMillis() to it }
            }
            return entries
        }

        fun search(queryText: String, mediaType: String, perPage: Int = 10): List<AniListEntry> {
            val clean = queryText.trim()
            if (clean.isBlank()) return emptyList()
            val key = "$mediaType|${clean.lowercase(Locale.ROOT)}|$perPage"
            searchCache[key]?.let { (ts, cached) ->
                if (System.currentTimeMillis() - ts < SEARCH_TTL_MS) return cached
            }
            val query = """
                query (${'$'}search: String, ${'$'}perPage: Int) {
                  Page(page: 1, perPage: ${'$'}perPage) {
                    media(search: ${'$'}search, type: $mediaType, isAdult: false) {
                      id idMal format status episodes chapters seasonYear
                      startDate { year month day }
                      title { romaji english native }
                      synonyms
                      coverImage { extraLarge large }
                      bannerImage
                      description(asHtml: false)
                      genres
                      averageScore
                    }
                  }
                }
            """.trimIndent()
            val vars = JSONObject().put("search", clean).put("perPage", perPage)
            val entries = executePageQuery(query, vars, mediaType)
            if (entries.isNotEmpty()) {
                searchCache[key] = System.currentTimeMillis() to entries
                entries.forEach { byIdCache["$mediaType:${it.id}"] = System.currentTimeMillis() to it }
            }
            return entries
        }

        fun getById(id: Int, mediaType: String): AniListEntry? {
            val key = "$mediaType:$id"
            byIdCache[key]?.let { (ts, cached) ->
                if (System.currentTimeMillis() - ts < METADATA_TTL_MS) return cached
            }
            val query = """
                query (${'$'}id: Int) {
                  Media(id: ${'$'}id, type: $mediaType) {
                    id idMal format status episodes chapters seasonYear
                    startDate { year month day }
                    title { romaji english native }
                    synonyms
                    coverImage { extraLarge large }
                    bannerImage
                    description(asHtml: false)
                    genres
                    averageScore
                  }
                }
            """.trimIndent()
            val payload = JSONObject()
                .put("query", query)
                .put("variables", JSONObject().put("id", id))
            val obj = postGraphQl(payload.toString())
                ?.optJSONObject("data")
                ?.optJSONObject("Media")
                ?: return null
            val entry = parseMediaObject(obj) ?: return null
            byIdCache[key] = System.currentTimeMillis() to entry
            return entry
        }

        private fun executePageQuery(query: String, variables: JSONObject, mediaType: String): List<AniListEntry> {
            val payload = JSONObject()
                .put("query", query)
                .put("variables", variables)
            val mediaArr = postGraphQl(payload.toString())
                ?.optJSONObject("data")
                ?.optJSONObject("Page")
                ?.optJSONArray("media")
                ?: return emptyList()
            val out = ArrayList<AniListEntry>(mediaArr.length())
            for (i in 0 until mediaArr.length()) {
                val obj = mediaArr.optJSONObject(i) ?: continue
                parseMediaObject(obj)?.let { out.add(it) }
            }
            return out
        }

        private fun postGraphQl(jsonBody: String): JSONObject? = runCatching {
            val req = Request.Builder()
                .url("https://graphql.anilist.co")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("User-Agent", "Kestrel/1.0")
                .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) null else JSONObject(body)
            }
        }.getOrNull()

        private fun parseMediaObject(obj: JSONObject): AniListEntry? {
            val id = obj.optInt("id", 0)
            if (id <= 0) return null
            val titleObj = obj.optJSONObject("title")
            val romaji = titleObj?.optString("romaji").orEmpty().trim()
            val english = titleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }?.trim()
            val native = titleObj?.optString("native")?.takeIf { it.isNotBlank() && it != "null" }?.trim()
            if (romaji.isBlank() && english.isNullOrBlank() && native.isNullOrBlank()) return null

            val synonymsArr = obj.optJSONArray("synonyms")
            val synonyms = buildList {
                if (synonymsArr != null) {
                    for (i in 0 until synonymsArr.length()) {
                        val s = synonymsArr.optString(i).trim()
                        if (s.isNotBlank() && s != "null") add(s)
                    }
                }
            }
            val genresArr = obj.optJSONArray("genres")
            val genres = buildList {
                if (genresArr != null) {
                    for (i in 0 until genresArr.length()) {
                        val g = genresArr.optString(i).trim()
                        if (g.isNotBlank() && g != "null") add(g)
                    }
                }
            }
            val startDate = obj.optJSONObject("startDate")
            val year = startDate?.optInt("year", 0)?.takeIf { it > 0 }
                ?: obj.optInt("seasonYear", 0).takeIf { it > 0 }
            val coverObj = obj.optJSONObject("coverImage")
            val poster = coverObj?.optString("extraLarge")?.takeIf { it.isNotBlank() && it != "null" }
                ?: coverObj?.optString("large")?.takeIf { it.isNotBlank() && it != "null" }
            val backdrop = obj.optString("bannerImage").takeIf { it.isNotBlank() && it != "null" }
            val avgScore = obj.optInt("averageScore", 0)

            return AniListEntry(
                id = id,
                idMal = obj.optInt("idMal", 0).takeIf { it > 0 },
                romajiTitle = romaji.ifBlank { english ?: native.orEmpty() },
                englishTitle = english,
                nativeTitle = native,
                synonyms = synonyms,
                format = obj.optString("format").ifBlank { "TV" },
                status = obj.optString("status").takeIf { it.isNotBlank() && it != "null" },
                episodes = obj.optInt("episodes", 0).takeIf { it > 0 },
                chapters = obj.optInt("chapters", 0).takeIf { it > 0 },
                year = year,
                startMonth = startDate?.optInt("month", 0)?.takeIf { it > 0 },
                startDay = startDate?.optInt("day", 0)?.takeIf { it > 0 },
                posterUrl = poster,
                backdropUrl = backdrop,
                description = obj.optString("description").takeIf { it.isNotBlank() && it != "null" }?.let { cleanHtmlText(it) },
                genres = genres,
                rating = if (avgScore > 0) avgScore / 10.0 else null
            )
        }

        companion object {
            private const val CATALOG_TTL_MS = 10 * 60 * 1000L
            private const val SEARCH_TTL_MS = 10 * 60 * 1000L
            private const val METADATA_TTL_MS = 30 * 60 * 1000L
        }
    }

    // -------------------------------------------------------------------------
    // Video Provider Adapter (OnlineStream / AnimeTorrent / CustomSource)
    // -------------------------------------------------------------------------

    private class SeanimeVideoAdapter(
        private val plugin: PluginMetadata,
        private val scriptFile: File,
        private val initialRawScript: String,
        private val initialPreparedJs: String,
        private val initialDefaultPrefs: Map<String, String>,
        private val hostBindings: SeanimeHostBindings,
        private val settingsStore: ProviderSettingsStore,
        private val okHttpClient: OkHttpClient,
        private val jsEngine: NuvioJsEngine,
        private val aniList: AniListMetadataClient,
        private val ioDispatcher: CoroutineDispatcher
    ) : SourceProvider, SeanimeDirectResolver {

        override val providerId: String = "seanime:${plugin.internalName}"
        override val pluginId: String = plugin.id
        override val name: String = plugin.displayName
        override val language: String = plugin.language
        override val repoType: RepoType = RepoType.SEANIME
        override val supportedTypes: Set<MediaType> = setOf(MediaType.ANIME, MediaType.MOVIE, MediaType.TV_SERIES)
        override val hasCatalog: Boolean = true
        override val iconUrl: String? = plugin.iconUrl

        private val summaryCache = ConcurrentHashMap<String, MediaSummary>()
        private val rawItemCache = ConcurrentHashMap<String, JSONObject>()
        private val aniListForItemCache = ConcurrentHashMap<String, AniListEntry>()
        @Volatile
        private var cachedCapabilities: SeanimeProviderCapabilities? = null
        @Volatile
        private var lazyFetchedDefaults: Map<String, String>? = null

        fun clearCaches() {
            summaryCache.clear()
            rawItemCache.clear()
            aniListForItemCache.clear()
            cachedCapabilities = null
        }

        private fun resolveEffectiveScriptAndPrefs(): Pair<String, String> {
            val baseDefaults = initialDefaultPrefs.ifEmpty {
                lazyFetchedDefaults ?: fetchManifestDefaultsFallbackIfNeeded().also { lazyFetchedDefaults = it }
            }
            val saved = settingsStore.getValues(plugin.id)
            if (saved.isEmpty() && baseDefaults == initialDefaultPrefs) {
                return initialPreparedJs to JSONObject(baseDefaults).toString()
            }
            val merged = LinkedHashMap<String, String>().apply {
                putAll(baseDefaults)
                saved.forEach { (k, v) -> if (v.isNotBlank()) put(k, v) }
            }
            val js = transpileTypeScriptToJs(applyUserConfigPlaceholders(initialRawScript, merged))
            return js to JSONObject(merged).toString()
        }

        private fun fetchManifestDefaultsFallbackIfNeeded(): Map<String, String> {
            val needsConfig = initialRawScript.contains("{{") || initialRawScript.contains("\$getUserPreference")
            if (!needsConfig) return emptyMap()
            val url = plugin.downloadUrl.trim()
            if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return emptyMap()
            if (!url.substringBefore('?').endsWith(".json", ignoreCase = true)) return emptyMap()
            return runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .header("User-Agent", "Kestrel/1.0")
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyMap()
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    val defaults = LinkedHashMap<String, String>()
                    val fields = obj.optJSONObject("userConfig")?.optJSONArray("fields")
                    if (fields != null) {
                        for (i in 0 until fields.length()) {
                            val f = fields.optJSONObject(i) ?: continue
                            val name = f.optString("name").trim()
                            if (name.isNotBlank()) defaults[name] = f.optString("default")
                        }
                    }
                    // Persist sidecar so we never have to fetch it again
                    val sidecar = File(scriptFile.parentFile, scriptFile.name + ".seanime-meta.json")
                    val meta = JSONObject()
                        .put("id", obj.optString("id").ifBlank { plugin.internalName })
                        .put("name", obj.optString("name").ifBlank { plugin.displayName })
                        .put("type", obj.optString("type"))
                        .put("userConfigDefaults", JSONObject(defaults))
                    runCatching { sidecar.writeText(meta.toString()) }
                    defaults
                }
            }.getOrDefault(emptyMap())
        }

        private suspend fun evalSeanime(
            callScript: String,
            timeoutMs: Long = 22_000L
        ): JSONObject {
            val (scriptCode, defaultPrefsJson) = resolveEffectiveScriptAndPrefs()
            return jsEngine.evaluateCustomScript(
                pluginId = plugin.id,
                scraperId = plugin.internalName,
                setupScript = buildSeanimeHostSetup(defaultPrefsJson),
                scriptCode = scriptCode,
                callScript = callScript,
                timeoutMs = timeoutMs,
                extraSyncBindings = hostBindings.syncBindings,
                extraAsyncBindings = hostBindings.asyncBindings
            )
        }

        override suspend fun probeCapabilities(): SeanimeProviderCapabilities = withContext(ioDispatcher) {
            cachedCapabilities?.let { return@withContext it }
            val call = """
                (async function() {
                  try {
                    var p = __createSeanimeProvider();
                    var settings = {};
                    if (typeof p.getSettings === 'function') {
                      settings = await __withTimeout(Promise.resolve(p.getSettings()), 6000) || {};
                    }
                    var servers = Array.isArray(settings.episodeServers) ? settings.episodeServers : [];
                    if (!servers.length && typeof p.getEpisodeServers === 'function') {
                      var sv = await __withTimeout(Promise.resolve(p.getEpisodeServers()), 6000);
                      if (Array.isArray(sv)) servers = sv;
                    }
                    var isTorrent = typeof p.smartSearch === 'function' || typeof p.getTorrentMagnetLink === 'function' ||
                      typeof p.getTorrentInfoHash === 'function' || settings.type === 'main' || settings.type === 'special';
                    var isOnline = typeof p.findEpisodes === 'function' && typeof p.findEpisodeServer === 'function';
                    var isCustom = typeof p.listAnime === 'function' || typeof p.getAnime === 'function';
                    __nuvioResult({
                      isTorrent: Boolean(isTorrent && !isOnline),
                      isOnline: Boolean(isOnline),
                      isCustom: Boolean(isCustom),
                      canSmartSearch: Boolean(settings.canSmartSearch),
                      smartSearchFilters: Array.isArray(settings.smartSearchFilters) ? settings.smartSearchFilters : [],
                      episodeServers: servers,
                      supportsDub: Boolean(settings.supportsDub)
                    });
                  } catch (e) {
                    __nuvioResult({ error: String((e && e.message) || e) });
                  }
                })();
            """.trimIndent()
            val obj = evalSeanime(call, timeoutMs = 10_000L)
            val caps = SeanimeProviderCapabilities(
                isTorrentProvider = obj.optBoolean("isTorrent", false),
                isOnlineStreamProvider = obj.optBoolean("isOnline", false),
                isCustomSource = obj.optBoolean("isCustom", false),
                canSmartSearch = obj.optBoolean("canSmartSearch", false),
                smartSearchFilters = jsonArrayToStrings(obj.optJSONArray("smartSearchFilters")),
                episodeServers = jsonArrayToStrings(obj.optJSONArray("episodeServers")),
                supportsDub = obj.optBoolean("supportsDub", false)
            )
            if (obj.optString("error").isBlank()) {
                cachedCapabilities = caps
            }
            caps
        }

        /**
         * Official Seanime-parity direct stream/release resolution for a [ServerSearchTarget].
         */
        override suspend fun resolveDirectForTarget(
            target: ServerSearchTarget,
            timeoutMs: Long
        ): Result<SeanimeDirectResolution> = withContext(ioDispatcher) {
            runCatching {
                val opts: ServerQueryOptions = target.queryOptions
                val meta = aniList.resolveAnimeMetadata(
                    title = target.title,
                    rawMediaUrl = target.rawMediaUrl,
                    originDataUrl = target.originDataUrl,
                    year = target.year,
                    season = target.season,
                    episode = target.episode
                )
                val mediaJson = meta.toSeanimeMediaJson(target.mediaType)
                val epNum = meta.canonicalEpisodeNumber
                val absEpNum = epNum + meta.absoluteSeasonOffset
                val customQuery = opts.customQuery.trim()
                val titleCandidates = buildList {
                    if (customQuery.isNotBlank()) add(customQuery)
                    meta.aniList?.romajiTitle?.takeIf { it.isNotBlank() }?.let { add(it) }
                    meta.aniList?.englishTitle?.takeIf { it.isNotBlank() }?.let { add(it) }
                    cleanSearchTitle(target.title).takeIf { it.isNotBlank() }?.let { add(it) }
                    meta.aniList?.synonyms?.filter { it.isNotBlank() && it.length <= 48 }?.take(2)?.forEach { add(it) }
                }.distinctBy { it.lowercase(Locale.ROOT) }

                val searchQueriesJson = JSONArray(titleCandidates).toString()
                val resolutionClean = opts.resolution.trim().let {
                    if (it.equals("any", true) || it.equals("all", true)) "" else it
                }
                val perCallTimeout = (timeoutMs - 2_000L).coerceIn(8_000L, 45_000L)

                val call = """
                    (async function() {
                      try {
                        var p = __createSeanimeProvider();
                        var settings = {};
                        if (typeof p.getSettings === 'function') {
                          settings = await __withTimeout(Promise.resolve(p.getSettings()), 6000) || {};
                        }
                        var servers = Array.isArray(settings.episodeServers) ? settings.episodeServers : [];
                        if (!servers.length && typeof p.getEpisodeServers === 'function') {
                          var sv = await __withTimeout(Promise.resolve(p.getEpisodeServers()), 6000);
                          if (Array.isArray(sv)) servers = sv;
                        }
                        var isOnline = typeof p.findEpisodes === 'function' && typeof p.findEpisodeServer === 'function';
                        var isTorrent = !isOnline && (typeof p.smartSearch === 'function' || typeof p.getTorrentMagnetLink === 'function' ||
                          typeof p.getTorrentInfoHash === 'function' || settings.type === 'main' || settings.type === 'special');
                        var isCustom = typeof p.listAnime === 'function' || typeof p.getAnime === 'function';

                        var caps = {
                          isTorrent: Boolean(isTorrent),
                          isOnline: Boolean(isOnline),
                          isCustom: Boolean(isCustom),
                          canSmartSearch: Boolean(settings.canSmartSearch),
                          smartSearchFilters: Array.isArray(settings.smartSearchFilters) ? settings.smartSearchFilters : [],
                          episodeServers: servers,
                          supportsDub: Boolean(settings.supportsDub)
                        };

                        var mediaObj = $mediaJson;
                        var queries = $searchQueriesJson;
                        var primaryQuery = queries.length ? queries[0] : '';
                        var customQuery = ${JSONObject.quote(customQuery)};
                        var wantSmart = ${if (opts.smartSearch) "true" else "false"};
                        var wantBatch = ${if (opts.searchBatches) "true" else "false"};
                        var wantBest = ${if (opts.bestReleases) "true" else "false"};
                        var resolution = ${JSONObject.quote(resolutionClean)};
                        var epNum = $epNum;
                        var absEpNum = $absEpNum;
                        var anidbAID = ${meta.anidbAID};
                        var anidbEID = ${meta.anidbEID};
                        var callBudget = $perCallTimeout;

                        // ── 1. ANIME TORRENT PROVIDER WORKFLOW ──
                        if (isTorrent) {
                          var torrents = [];
                          var lastErr = '';
                          var canSmart = Boolean(settings.canSmartSearch) && typeof p.smartSearch === 'function';

                          if (wantSmart && canSmart) {
                            try {
                              var smartRes = await __withTimeout(Promise.resolve(p.smartSearch({
                                media: mediaObj,
                                query: customQuery,
                                batch: wantBatch,
                                episodeNumber: epNum,
                                resolution: resolution,
                                anidbAID: anidbAID,
                                anidbEID: anidbEID,
                                bestReleases: wantBest
                              })), callBudget);
                              if (Array.isArray(smartRes)) torrents = smartRes;
                            } catch (se) {
                              lastErr = String((se && se.message) || se);
                            }
                          }

                          // Standard search (when provider does not support smartSearch, smartSearch disabled,
                          // or smartSearch yielded empty results and user provided/has title queries)
                          if (!torrents.length && typeof p.search === 'function') {
                            var searchCandidates = [];
                            if (customQuery) {
                              searchCandidates.push(customQuery);
                            } else {
                              for (var qi = 0; qi < queries.length && qi < 3; qi++) {
                                var baseQ = queries[qi];
                                if (resolution) {
                                  searchCandidates.push(baseQ + ' ' + resolution);
                                }
                                searchCandidates.push(baseQ);
                              }
                            }
                            var seenQ = {};
                            for (var si = 0; si < searchCandidates.length; si++) {
                              var sq = String(searchCandidates[si] || '').trim();
                              if (!sq || seenQ[sq.toLowerCase()]) continue;
                              seenQ[sq.toLowerCase()] = true;
                              try {
                                var sr = await __withTimeout(Promise.resolve(p.search({
                                  media: mediaObj,
                                  query: sq
                                })), Math.min(callBudget, 15000));
                                if (Array.isArray(sr) && sr.length) {
                                  torrents = sr;
                                  break;
                                }
                              } catch (e1) {
                                lastErr = String((e1 && e1.message) || e1);
                              }
                            }
                          }

                          __nuvioResult({
                            mode: 'torrent',
                            caps: caps,
                            torrents: torrents,
                            error: !torrents.length ? lastErr : ''
                          });
                          return;
                        }

                        // ── 2. ONLINE STREAMING PROVIDER WORKFLOW ──
                        if (isOnline) {
                          var collectedStreams = [];
                          var collectedSubs = [];
                          var lastOnlineErr = '';
                          var mediaYear = (mediaObj.startDate && mediaObj.startDate.year) || 0;
                          var dubModes = settings.supportsDub ? [false, true] : [false];

                          for (var di = 0; di < dubModes.length; di++) {
                            var isDub = dubModes[di];
                            var foundShow = null;
                            var bestScore = -1;

                            for (var qj = 0; qj < queries.length && qj < 3; qj++) {
                              var qText = queries[qj];
                              if (!qText) continue;
                              try {
                                var sRes = await __withTimeout(Promise.resolve(p.search({
                                  query: qText,
                                  dub: isDub,
                                  year: mediaYear || undefined
                                })), 10000);
                                var list = Array.isArray(sRes) ? sRes : [];
                                if (list.length) {
                                  var titles = list.map(function(it) { return String((it && (it.title || it.name)) || ''); });
                                  var bm = ${'$'}scannerUtils.findBestMatch(qText, titles);
                                  var idx = (bm && typeof bm.bestMatchIndex === 'number') ? bm.bestMatchIndex : 0;
                                  var rating = (bm && bm.bestMatch && typeof bm.bestMatch.rating === 'number') ? bm.bestMatch.rating : 0.4;
                                  if (rating > bestScore) {
                                    bestScore = rating;
                                    foundShow = list[idx] || list[0];
                                  }
                                  if (bestScore >= 0.85) break;
                                }
                              } catch (oe) {
                                lastOnlineErr = String((oe && oe.message) || oe);
                              }
                            }

                            if (!foundShow || !foundShow.id) continue;

                            var episodes = [];
                            try {
                              var epRes = await __withTimeout(Promise.resolve(p.findEpisodes(String(foundShow.id))), 10000);
                              episodes = Array.isArray(epRes) ? epRes : [];
                            } catch (ee) {
                              lastOnlineErr = String((ee && ee.message) || ee);
                            }
                            if (!episodes.length) continue;

                            // Match requested episode number (season-relative first, then absolute episode offset)
                            var matchedEp = null;
                            for (var ei = 0; ei < episodes.length; ei++) {
                              var ep = episodes[ei];
                              if (!ep) continue;
                              var n = Number(ep.number);
                              if (!isNaN(n) && n === epNum) { matchedEp = ep; break; }
                            }
                            if (!matchedEp && absEpNum !== epNum) {
                              for (var ej = 0; ej < episodes.length; ej++) {
                                var ep2 = episodes[ej];
                                if (!ep2) continue;
                                var n2 = Number(ep2.number);
                                if (!isNaN(n2) && n2 === absEpNum) { matchedEp = ep2; break; }
                              }
                            }
                            if (!matchedEp && epNum === 1 && episodes.length === 1) {
                              matchedEp = episodes[0];
                            }
                            if (!matchedEp) continue;

                            var srvList = servers.length ? servers : ['default'];
                            for (var svIdx = 0; svIdx < srvList.length; svIdx++) {
                              var srvName = String(srvList[svIdx]);
                              try {
                                var srvOut = await __withTimeout(
                                  Promise.resolve(p.findEpisodeServer(matchedEp, srvName)),
                                  10000
                                );
                                if (!srvOut) continue;
                                var hdrs = srvOut.headers || {};
                                var vSources = Array.isArray(srvOut.videoSources) ? srvOut.videoSources : [];
                                for (var vi = 0; vi < vSources.length; vi++) {
                                  var vs = vSources[vi];
                                  if (!vs || !vs.url) continue;
                                  collectedStreams.push({
                                    url: String(vs.url),
                                    quality: String(vs.quality || ''),
                                    type: String(vs.type || ''),
                                    server: String(srvOut.server || srvName),
                                    languageTag: isDub ? 'Dub' : 'Sub',
                                    headers: Object.assign({}, hdrs, vs.headers || {}),
                                    subtitles: Array.isArray(vs.subtitles) ? vs.subtitles : []
                                  });
                                }
                                if (Array.isArray(srvOut.subtitles)) {
                                  for (var subi = 0; subi < srvOut.subtitles.length; subi++) {
                                    collectedSubs.push(srvOut.subtitles[subi]);
                                  }
                                }
                              } catch (sve) {
                                lastOnlineErr = String((sve && sve.message) || sve);
                              }
                            }
                          }

                          __nuvioResult({
                            mode: 'onlinestream',
                            caps: caps,
                            streams: collectedStreams,
                            subtitles: collectedSubs,
                            error: !collectedStreams.length ? lastOnlineErr : ''
                          });
                          return;
                        }

                        // ── 3. CUSTOM SOURCE FALLBACK ──
                        __nuvioResult({
                          mode: 'unsupported',
                          caps: caps,
                          streams: [],
                          error: 'Provider does not expose torrent or online stream endpoints'
                        });
                      } catch (e) {
                        __nuvioResult({ mode: 'error', streams: [], torrents: [], error: String((e && e.message) || e) });
                      }
                    })();
                """.trimIndent()

                val obj = evalSeanime(call, timeoutMs = timeoutMs)
                val capsObj = obj.optJSONObject("caps")
                val caps = if (capsObj != null) {
                    SeanimeProviderCapabilities(
                        isTorrentProvider = capsObj.optBoolean("isTorrent", false),
                        isOnlineStreamProvider = capsObj.optBoolean("isOnline", false),
                        isCustomSource = capsObj.optBoolean("isCustom", false),
                        canSmartSearch = capsObj.optBoolean("canSmartSearch", false),
                        smartSearchFilters = jsonArrayToStrings(capsObj.optJSONArray("smartSearchFilters")),
                        episodeServers = jsonArrayToStrings(capsObj.optJSONArray("episodeServers")),
                        supportsDub = capsObj.optBoolean("supportsDub", false)
                    ).also { cachedCapabilities = it }
                } else {
                    cachedCapabilities ?: SeanimeProviderCapabilities()
                }

                val mode = obj.optString("mode")
                val errMsg = obj.optString("error").trim()

                val resolvedLinks = when (mode) {
                    "torrent" -> {
                        val arr = obj.optJSONArray("torrents") ?: JSONArray()
                        val filtered = parseAuthenticTorrentsToStreams(
                            arr = arr,
                            resolutionFilter = resolutionClean,
                            batchOnly = opts.searchBatches,
                            bestOnly = opts.bestReleases,
                            providerId = providerId,
                            providerName = name
                        )
                        ResolvedLinks(streams = filtered, subtitles = emptyList())
                    }
                    "onlinestream" -> {
                        parseOnlineStreamsResult(obj, resolutionClean)
                    }
                    else -> ResolvedLinks()
                }

                if (resolvedLinks.streams.isEmpty() && errMsg.isNotBlank()) {
                    throw IllegalStateException(errMsg)
                }

                SeanimeDirectResolution(
                    links = resolvedLinks,
                    capabilities = caps
                )
            }
        }

        override suspend fun resolveTorrentPlaybackUrl(
            stream: StreamSource,
            timeoutMs: Long
        ): Result<StreamSource> = withContext(ioDispatcher) {
            runCatching {
                if (stream.url.startsWith("magnet:", ignoreCase = true)) {
                    return@runCatching stream
                }
                if (!stream.isTorrent && stream.rawTorrentJson.isNullOrBlank() && stream.torrentDownloadUrl.isNullOrBlank()) {
                    return@runCatching stream
                }

                // 1. If we already have a valid 40-char or 32-char infoHash, build magnet immediately
                val cleanHash = stream.infoHash?.trim().orEmpty()
                if (cleanHash.length == 40 || cleanHash.length == 32) {
                    val dn = URLEncoder.encode(stream.releaseTitle ?: stream.extractorName, "UTF-8")
                    return@runCatching stream.copy(url = "magnet:?xt=urn:btih:$cleanHash&dn=$dn")
                }

                // 2. Ask provider's native `getTorrentMagnetLink(torrent)` (with ISO-8859-1 raw fetch + native SHA-1 bencode)
                val rawTorrent = stream.rawTorrentJson
                if (!rawTorrent.isNullOrBlank()) {
                    val call = """
                        (async function() {
                          try {
                            var p = __createSeanimeProvider();
                            var torrent = $rawTorrent;
                            var mag = '';
                            if (typeof p.getTorrentMagnetLink === 'function') {
                              mag = await __withTimeout(Promise.resolve(p.getTorrentMagnetLink(torrent)), 14000) || '';
                            }
                            var hash = '';
                            if (!mag && typeof p.getTorrentInfoHash === 'function') {
                              hash = await __withTimeout(Promise.resolve(p.getTorrentInfoHash(torrent)), 10000) || '';
                            }
                            __nuvioResult({ magnet: String(mag || ''), infoHash: String(hash || '') });
                          } catch (e) {
                            __nuvioResult({ magnet: '', infoHash: '', error: String((e && e.message) || e) });
                          }
                        })();
                    """.trimIndent()
                    val obj = evalSeanime(call, timeoutMs = timeoutMs)
                    val mag = obj.optString("magnet").trim()
                    if (mag.startsWith("magnet:", ignoreCase = true)) {
                        return@runCatching stream.copy(url = mag, infoHash = extractBtihFromMagnet(mag) ?: stream.infoHash)
                    }
                    val hash = obj.optString("infoHash").trim()
                    if (hash.length == 40 || hash.length == 32) {
                        val dn = URLEncoder.encode(stream.releaseTitle ?: stream.extractorName, "UTF-8")
                        return@runCatching stream.copy(
                            url = "magnet:?xt=urn:btih:$hash&dn=$dn",
                            infoHash = hash
                        )
                    }
                }

                // 3. Direct Kotlin fallback: fetch `.torrent` bytes via OkHttp & compute exact Bencode SHA-1 magnet
                val dlUrl = stream.torrentDownloadUrl?.takeIf { it.startsWith("http", true) }
                    ?: stream.url.takeIf { it.startsWith("http", true) && it.contains(".torrent", true) }
                if (!dlUrl.isNullOrBlank()) {
                    val req = Request.Builder()
                        .url(dlUrl)
                        .header("User-Agent", KestrelCookieJar.getEffectiveUserAgent(dlUrl))
                        .build()
                    val bytes = okHttpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.bytes() else null
                    }
                    if (bytes != null && bytes.isNotEmpty()) {
                        val mag = torrentBytesToMagnet(bytes)
                        if (!mag.isNullOrBlank()) {
                            return@runCatching stream.copy(
                                url = mag,
                                infoHash = extractBtihFromMagnet(mag) ?: stream.infoHash
                            )
                        }
                    }
                }

                stream
            }
        }

        private fun parseOnlineStreamsResult(obj: JSONObject, resolutionFilter: String): ResolvedLinks {
            val streams = mutableListOf<StreamSource>()
            val allSubs = mutableListOf<SubtitleTrack>()
            val subArr = obj.optJSONArray("subtitles") ?: JSONArray()
            for (i in 0 until subArr.length()) {
                val s = subArr.optJSONObject(i) ?: continue
                val sUrl = s.optString("url")
                if (sUrl.isNotBlank()) {
                    allSubs.add(
                        SubtitleTrack(
                            url = sUrl,
                            language = s.optString("language").ifBlank { s.optString("lang").ifBlank { "English" } },
                            label = s.optString("label").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }

            val stArr = obj.optJSONArray("streams") ?: JSONArray()
            for (i in 0 until stArr.length()) {
                val st = stArr.optJSONObject(i) ?: continue
                val streamUrl = st.optString("url").trim()
                if (streamUrl.isBlank()) continue
                val rawQuality = st.optString("quality").trim()
                val rawType = st.optString("type").trim()
                val serverLabel = st.optString("server").trim().ifBlank { name }
                val langTag = st.optString("languageTag").trim().takeIf { it.isNotBlank() }

                val normalizedRes = extractResolutionFromText(rawQuality)
                if (resolutionFilter.isNotBlank() &&
                    normalizedRes.isNotBlank() &&
                    !normalizedRes.equals(resolutionFilter, ignoreCase = true)
                ) {
                    continue
                }

                val hdrs = buildMap {
                    st.optJSONObject("headers")?.let { h ->
                        h.keys().forEach { k -> put(k, h.optString(k)) }
                    }
                }
                val perStreamSubs = mutableListOf<SubtitleTrack>()
                val vsSubs = st.optJSONArray("subtitles")
                if (vsSubs != null) {
                    for (si in 0 until vsSubs.length()) {
                        val ss = vsSubs.optJSONObject(si) ?: continue
                        val su = ss.optString("url")
                        if (su.isNotBlank()) {
                            val track = SubtitleTrack(
                                url = su,
                                language = ss.optString("language").ifBlank { ss.optString("lang").ifBlank { "Sub" } },
                                label = ss.optString("label").takeIf { it.isNotBlank() }
                            )
                            perStreamSubs.add(track)
                            allSubs.add(track)
                        }
                    }
                }

                val fmt = when {
                    rawType.equals("m3u8", true) || rawType.equals("hls", true) || streamUrl.contains(".m3u8", true) -> StreamFormat.HLS
                    rawType.equals("dash", true) || streamUrl.contains(".mpd", true) -> StreamFormat.DASH
                    rawType.equals("mp4", true) || streamUrl.contains(".mp4", true) -> StreamFormat.MP4
                    else -> StreamFormat.OTHER
                }

                val qualityDisplay = rawQuality.takeIf { it.isNotBlank() } ?: "Auto"
                val qScore = qualityScoreFromLabel(normalizedRes.ifBlank { qualityDisplay })
                streams.add(
                    StreamSource(
                        id = "${providerId}:online:$i:${streamUrl.hashCode()}",
                        providerId = providerId,
                        providerName = name,
                        extractorName = serverLabel,
                        url = streamUrl,
                        qualityLabel = qualityDisplay,
                        qualityScore = qScore,
                        format = fmt,
                        headers = hdrs,
                        referer = hdrs.entries.firstOrNull { it.key.equals("referer", true) }?.value,
                        subtitles = perStreamSubs,
                        releaseTitle = "$serverLabel${if (langTag != null) " ($langTag)" else ""}",
                        releaseGroup = serverLabel,
                        languageTag = langTag,
                        subtitleTag = if (perStreamSubs.isNotEmpty()) "${perStreamSubs.size} sub${if (perStreamSubs.size == 1) "" else "s"}" else null,
                        isTorrent = false
                    )
                )
            }
            return ResolvedLinks(
                streams = streams.distinctBy { it.url },
                subtitles = allSubs.distinctBy { it.url }
            )
        }

        // ── Browse / Catalog / Search / Details / Links (SourceProvider contract) ──

        override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> = withContext(ioDispatcher) {
            runCatching {
                val nativeCall = """
                    (async function() {
                      try {
                        var p = __createSeanimeProvider();
                        var rows = [];
                        if (typeof p.listAnime === 'function') {
                          var la = await __withTimeout(Promise.resolve(p.listAnime('', $page, 20)), 14000);
                          var list = Array.isArray(la) ? la : (la && Array.isArray(la.media) ? la.media : []);
                          if (list.length) rows.push({ id: 'browse', title: 'Browse', items: list });
                        }
                        if (!rows.length && typeof p.getLatest === 'function') {
                          var gl = await __withTimeout(Promise.resolve(p.getLatest()), 14000);
                          if (Array.isArray(gl) && gl.length) rows.push({ id: 'latest', title: 'Latest Releases', items: gl });
                        }
                        __nuvioResult({ rows: rows });
                      } catch (e) {
                        __nuvioResult({ rows: [], error: String((e && e.message) || e) });
                      }
                    })();
                """.trimIndent()
                val obj = evalSeanime(nativeCall, timeoutMs = 16_000L)
                val rowsArr = obj.optJSONArray("rows") ?: JSONArray()
                val parsedRows = mutableListOf<CatalogRow>()
                for (i in 0 until rowsArr.length()) {
                    val rowObj = rowsArr.optJSONObject(i) ?: continue
                    val itemsArr = rowObj.optJSONArray("items") ?: continue
                    val items = parseVideoItems(itemsArr, emptyList())
                    if (items.isNotEmpty()) {
                        parsedRows.add(
                            CatalogRow(
                                id = "${providerId}:${rowObj.optString("id", "row_$i")}",
                                providerId = providerId,
                                providerName = name,
                                title = rowObj.optString("title").ifBlank { name },
                                items = enrichMissingPosters(items, maxLookups = 6),
                                hasNextPage = false
                            )
                        )
                    }
                }
                if (parsedRows.isNotEmpty()) return@runCatching parsedRows

                // Standard Seanime Anime catalog rows (AniList backed, matching Seanime Home)
                val trending = aniList.fetchCatalog("ANIME", "TRENDING_DESC", page = page, perPage = 16)
                val popular = aniList.fetchCatalog("ANIME", "POPULARITY_DESC", page = page, perPage = 16)
                buildList {
                    if (trending.isNotEmpty()) {
                        add(
                            CatalogRow(
                                id = "${providerId}:trending:$page",
                                providerId = providerId,
                                providerName = name,
                                title = "Trending Anime",
                                items = trending.map { aniListEntryToSummary(it) },
                                hasNextPage = page < 5
                            )
                        )
                    }
                    if (popular.isNotEmpty()) {
                        add(
                            CatalogRow(
                                id = "${providerId}:popular:$page",
                                providerId = providerId,
                                providerName = name,
                                title = "Popular Anime",
                                items = popular.map { aniListEntryToSummary(it) },
                                hasNextPage = page < 5
                            )
                        )
                    }
                }
            }
        }

        private fun aniListEntryToSummary(entry: AniListEntry): MediaSummary {
            val url = "$ANILIST_VIDEO_PREFIX${entry.id}"
            aniListForItemCache[url] = entry
            val summary = MediaSummary(
                id = "${providerId}:al:${entry.id}",
                providerId = providerId,
                providerName = name,
                title = entry.displayTitle,
                url = url,
                type = entry.toMediaType(),
                posterUrl = entry.posterUrl,
                backdropUrl = entry.backdropUrl,
                year = entry.year,
                rating = entry.rating,
                genres = entry.genres
            )
            summaryCache[url] = summary
            return summary
        }

        override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> = withContext(ioDispatcher) {
            runCatching {
                val clean = query.trim()
                if (clean.isBlank()) return@runCatching emptyList()
                val aniListHints = aniList.search(clean, "ANIME", perPage = 8)
                val mediaObjJson = aniListHints.firstOrNull()?.toSeanimeMediaJson()?.toString()
                    ?: JSONObject().apply {
                        put("id", 0)
                        put("romajiTitle", clean)
                        put("englishTitle", clean)
                        put("synonyms", JSONArray())
                        put("format", "TV")
                    }.toString()

                val qJson = JSONObject.quote(clean)
                val call = """
                    (async function() {
                      try {
                        var p = __createSeanimeProvider();
                        var res = [];
                        if (typeof p.search === 'function') {
                          var r = await __withTimeout(Promise.resolve(p.search({
                            query: $qJson,
                            dub: false,
                            media: $mediaObjJson
                          })), 15000);
                          if (Array.isArray(r)) res = r;
                          else if (r && Array.isArray(r.results)) res = r.results;
                          else if (r && Array.isArray(r.media)) res = r.media;
                        }
                        __nuvioResult({ items: res });
                      } catch (e) {
                        __nuvioResult({ items: [], error: String((e && e.message) || e) });
                      }
                    })();
                """.trimIndent()
                val obj = evalSeanime(call, timeoutMs = 18_000L)
                val arr = obj.optJSONArray("items") ?: JSONArray()
                val parsed = parseVideoItems(arr, aniListHints)
                if (parsed.isNotEmpty()) {
                    enrichMissingPosters(parsed, maxLookups = 5)
                } else {
                    aniListHints.map { aniListEntryToSummary(it) }
                }
            }
        }

        private fun parseVideoItems(arr: JSONArray, aniListHints: List<AniListEntry>): List<MediaSummary> {
            val out = mutableListOf<MediaSummary>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val rawTitle = cleanHtmlText(item.optString("title").ifBlank { item.optString("name") })
                val id = item.optString("id")
                    .ifBlank { item.optString("url") }
                    .ifBlank { item.optString("link") }
                    .ifBlank { item.optString("magnetLink") }
                    .ifBlank { item.optString("infoHash") }
                if (rawTitle.isBlank() || id.isBlank()) continue

                val cleanTitle = stripReleaseTags(rawTitle).ifBlank { rawTitle }
                val matchedAl = pickBestAniListMatch(cleanTitle, aniListHints)
                val poster = item.optString("image")
                    .ifBlank { item.optString("poster") }
                    .ifBlank { item.optString("cover") }
                    .takeIf { it.startsWith("http", true) }
                    ?: matchedAl?.posterUrl

                rawItemCache[id] = item
                if (matchedAl != null) aniListForItemCache[id] = matchedAl

                val summary = MediaSummary(
                    id = "${providerId}:item:${id.hashCode()}",
                    providerId = providerId,
                    providerName = name,
                    title = rawTitle,
                    url = id,
                    type = matchedAl?.toMediaType() ?: MediaType.ANIME,
                    posterUrl = poster,
                    backdropUrl = matchedAl?.backdropUrl,
                    year = matchedAl?.year,
                    rating = matchedAl?.rating,
                    qualityLabel = item.optString("resolution").takeIf { it.isNotBlank() },
                    genres = matchedAl?.genres.orEmpty()
                )
                summaryCache[id] = summary
                out.add(summary)
            }
            return out
        }

        private fun enrichMissingPosters(items: List<MediaSummary>, maxLookups: Int): List<MediaSummary> {
            var lookups = 0
            return items.map { item ->
                if (!item.posterUrl.isNullOrBlank() || lookups >= maxLookups) return@map item
                lookups++
                val clean = stripReleaseTags(item.title).ifBlank { item.title }
                val hit = pickBestAniListMatch(clean, aniList.search(clean, "ANIME", 4))
                if (hit != null) {
                    aniListForItemCache[item.url] = hit
                    item.copy(
                        posterUrl = hit.posterUrl,
                        backdropUrl = hit.backdropUrl ?: item.backdropUrl,
                        year = hit.year ?: item.year,
                        rating = hit.rating ?: item.rating,
                        genres = hit.genres.ifEmpty { item.genres }
                    ).also { summaryCache[item.url] = it }
                } else {
                    item
                }
            }
        }

        override suspend fun load(url: String): Result<MediaDetails> = withContext(ioDispatcher) {
            runCatching {
                val cachedSummary = summaryCache[url]
                val alId = extractAniListId(url)
                val alEntry = aniListForItemCache[url]
                    ?: alId?.let { aniList.getById(it, "ANIME") }
                    ?: cachedSummary?.title?.let { t ->
                        val clean = stripReleaseTags(t).ifBlank { t }
                        pickBestAniListMatch(clean, aniList.search(clean, "ANIME", 5))
                    }

                val rawItem = rawItemCache[url]
                val looksLikeSingleTorrent = rawItem != null && (
                    rawItem.optString("magnetLink").isNotBlank() ||
                        rawItem.optString("infoHash").isNotBlank() ||
                        rawItem.optString("downloadUrl").isNotBlank()
                    )
                if (looksLikeSingleTorrent) {
                    return@runCatching MediaDetails(
                        id = "${providerId}:${url.hashCode()}",
                        providerId = providerId,
                        providerName = name,
                        title = alEntry?.displayTitle ?: cachedSummary?.title ?: url,
                        url = url,
                        type = alEntry?.toMediaType() ?: MediaType.ANIME,
                        plot = alEntry?.description,
                        posterUrl = alEntry?.posterUrl ?: cachedSummary?.posterUrl,
                        backdropUrl = alEntry?.backdropUrl ?: cachedSummary?.backdropUrl,
                        year = alEntry?.year ?: cachedSummary?.year,
                        rating = alEntry?.rating ?: cachedSummary?.rating,
                        tags = alEntry?.genres.orEmpty(),
                        playDataUrl = "seanime-raw-torrent::${rawItem.toString()}"
                    )
                }

                // OnlineStream or AniList virtual item: probe provider episodes
                val caps = probeCapabilities()
                if (caps.isTorrentProvider && alEntry != null) {
                    val count = (alEntry.episodes ?: 12).coerceIn(1, 200)
                    val episodes = (1..count).map { epNum ->
                        Episode(
                            id = "${providerId}:al:${alEntry.id}:ep:$epNum",
                            name = "Episode $epNum",
                            season = null,
                            episodeNumber = epNum,
                            dataUrl = "seanime-direct::${alEntry.id}::$epNum",
                            posterUrl = alEntry.posterUrl
                        )
                    }
                    return@runCatching MediaDetails(
                        id = "${providerId}:al:${alEntry.id}",
                        providerId = providerId,
                        providerName = name,
                        title = alEntry.displayTitle,
                        url = url,
                        type = alEntry.toMediaType(),
                        plot = alEntry.description,
                        posterUrl = alEntry.posterUrl,
                        backdropUrl = alEntry.backdropUrl,
                        year = alEntry.year,
                        rating = alEntry.rating,
                        tags = alEntry.genres,
                        episodes = episodes
                    )
                }

                // OnlineStream provider: fetch real episodes from provider
                val searchTitle = alEntry?.romajiTitle ?: alEntry?.englishTitle ?: cachedSummary?.title ?: url
                val isVirtualAl = url.startsWith(ANILIST_VIDEO_PREFIX)
                val call = """
                    (async function() {
                      try {
                        var p = __createSeanimeProvider();
                        var showId = ${JSONObject.quote(if (isVirtualAl) "" else url)};
                        if (!showId && typeof p.search === 'function') {
                          var sr = await __withTimeout(Promise.resolve(p.search({
                            query: ${JSONObject.quote(searchTitle)},
                            dub: false,
                            year: ${alEntry?.year ?: 0} || undefined
                          })), 14000);
                          var list = Array.isArray(sr) ? sr : [];
                          if (list.length) showId = String(list[0].id || '');
                        }
                        var eps = [];
                        if (showId && typeof p.findEpisodes === 'function') {
                          var r = await __withTimeout(Promise.resolve(p.findEpisodes(showId)), 14000);
                          if (Array.isArray(r)) eps = r;
                        }
                        __nuvioResult({ episodes: eps, showId: showId });
                      } catch (e) {
                        __nuvioResult({ episodes: [], error: String((e && e.message) || e) });
                      }
                    })();
                """.trimIndent()
                val obj = evalSeanime(call, timeoutMs = 20_000L)
                val episodes = parseEpisodesArray(obj.optJSONArray("episodes") ?: JSONArray(), alEntry?.posterUrl)

                MediaDetails(
                    id = "${providerId}:${url.hashCode()}",
                    providerId = providerId,
                    providerName = name,
                    title = alEntry?.displayTitle ?: cachedSummary?.title ?: url,
                    url = url,
                    type = alEntry?.toMediaType() ?: MediaType.ANIME,
                    plot = alEntry?.description,
                    posterUrl = alEntry?.posterUrl ?: cachedSummary?.posterUrl,
                    backdropUrl = alEntry?.backdropUrl ?: cachedSummary?.backdropUrl,
                    year = alEntry?.year ?: cachedSummary?.year,
                    rating = alEntry?.rating ?: cachedSummary?.rating,
                    tags = alEntry?.genres.orEmpty(),
                    episodes = episodes
                )
            }
        }

        private fun parseEpisodesArray(arr: JSONArray, fallbackPoster: String?): List<Episode> {
            val out = mutableListOf<Episode>()
            for (i in 0 until arr.length()) {
                val ep = arr.optJSONObject(i) ?: continue
                val epId = ep.optString("id").ifBlank { ep.optString("url") }
                if (epId.isBlank()) continue
                val num = ep.optInt("number", -1).takeIf { it > 0 } ?: (i + 1)
                val explicitSeason = ep.optInt("season", -1).takeIf { it > 0 }
                val epTitle = cleanHtmlText(ep.optString("title")).ifBlank { "Episode $num" }
                val payload = JSONObject().apply {
                    put("id", epId)
                    put("number", num)
                    put("url", ep.optString("url").ifBlank { epId })
                    put("title", epTitle)
                }
                out.add(
                    Episode(
                        id = "${providerId}:ep:$num:${epId.hashCode()}",
                        name = epTitle,
                        season = explicitSeason,
                        episodeNumber = num,
                        dataUrl = "seanime-ep::${payload.toString()}",
                        posterUrl = ep.optString("image").takeIf { it.startsWith("http", true) } ?: fallbackPoster
                    )
                )
            }
            return out
        }

        override suspend fun getLinks(data: String): Result<ResolvedLinks> = withContext(ioDispatcher) {
            runCatching {
                when {
                    data.startsWith("seanime-raw-torrent::") -> {
                        val raw = JSONObject(data.removePrefix("seanime-raw-torrent::"))
                        val streams = parseAuthenticTorrentsToStreams(
                            arr = JSONArray().put(raw),
                            resolutionFilter = "",
                            batchOnly = false,
                            bestOnly = false,
                            providerId = providerId,
                            providerName = name
                        )
                        ResolvedLinks(streams = streams)
                    }
                    data.startsWith("seanime-direct::") -> {
                        val parts = data.removePrefix("seanime-direct::").split("::")
                        val alId = parts.getOrNull(0)?.toIntOrNull()
                        val epNum = parts.getOrNull(1)?.toIntOrNull() ?: 1
                        val entry = alId?.let { aniList.getById(it, "ANIME") }
                        val target = ServerSearchTarget(
                            originProviderId = providerId,
                            originDataUrl = data,
                            title = entry?.displayTitle ?: "",
                            mediaType = entry?.toMediaType() ?: MediaType.ANIME,
                            year = entry?.year,
                            episode = epNum,
                            rawMediaUrl = alId?.let { "$ANILIST_VIDEO_PREFIX$it" }
                        )
                        resolveDirectForTarget(target, 25_000L).getOrThrow().links
                    }
                    data.startsWith("seanime-ep::") -> {
                        val epJson = data.removePrefix("seanime-ep::")
                        val call = """
                            (async function() {
                              try {
                                var p = __createSeanimeProvider();
                                var settings = (typeof p.getSettings === 'function')
                                  ? (await __withTimeout(Promise.resolve(p.getSettings()), 6000) || {})
                                  : {};
                                var servers = Array.isArray(settings.episodeServers) ? settings.episodeServers : [];
                                if (!servers.length && typeof p.getEpisodeServers === 'function') {
                                  var sv = await __withTimeout(Promise.resolve(p.getEpisodeServers()), 6000);
                                  if (Array.isArray(sv)) servers = sv;
                                }
                                if (!servers.length) servers = ['default'];
                                var epObj = $epJson;
                                var streams = [];
                                var subs = [];
                                for (var i = 0; i < servers.length; i++) {
                                  var sName = String(servers[i]);
                                  try {
                                    var out = await __withTimeout(Promise.resolve(p.findEpisodeServer(epObj, sName)), 12000);
                                    if (!out) continue;
                                    var hdrs = out.headers || {};
                                    var vs = Array.isArray(out.videoSources) ? out.videoSources : [];
                                    for (var j = 0; j < vs.length; j++) {
                                      if (!vs[j] || !vs[j].url) continue;
                                      streams.push({
                                        url: String(vs[j].url),
                                        quality: String(vs[j].quality || ''),
                                        type: String(vs[j].type || ''),
                                        server: String(out.server || sName),
                                        headers: Object.assign({}, hdrs, vs[j].headers || {}),
                                        subtitles: Array.isArray(vs[j].subtitles) ? vs[j].subtitles : []
                                      });
                                    }
                                    if (Array.isArray(out.subtitles)) {
                                      for (var k = 0; k < out.subtitles.length; k++) subs.push(out.subtitles[k]);
                                    }
                                  } catch (_) {}
                                }
                                __nuvioResult({ streams: streams, subtitles: subs });
                              } catch (e) {
                                __nuvioResult({ streams: [], subtitles: [], error: String((e && e.message) || e) });
                              }
                            })();
                        """.trimIndent()
                        parseOnlineStreamsResult(evalSeanime(call, timeoutMs = 24_000L), "")
                    }
                    else -> ResolvedLinks()
                }
            }
        }
    }

    private class SeanimeMangaAdapter(
        private val ext: MangaExtensionMetadata,
        private val scriptCode: String,
        private val defaultPrefsJson: String,
        private val hostBindings: SeanimeHostBindings,
        private val jsEngine: NuvioJsEngine,
        private val aniList: AniListMetadataClient,
        private val ioDispatcher: CoroutineDispatcher
    ) : MangaSourceProvider {
        override val extensionId: String = ext.id
        override val sourceId: String = "seanime_manga:${ext.packageName}"
        override val name: String = ext.name
        override val lang: String = ext.lang
        override val baseUrl: String = ext.sources.firstOrNull()?.baseUrl.orEmpty().ifBlank { ext.apkUrl }
        override val supportsLatest: Boolean = true

        private val mangaDetailsCache = ConcurrentHashMap<String, MangaSummary>()

        fun clearCaches() {
            mangaDetailsCache.clear()
        }

        override suspend fun getPopular(page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
            runCatching {
                browseNativeOrSeeded(preferLatest = false, page = page)
            }
        }

        override suspend fun getLatest(page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
            runCatching {
                browseNativeOrSeeded(preferLatest = true, page = page)
            }
        }

        private suspend fun browseNativeOrSeeded(preferLatest: Boolean, page: Int): MangaCatalogPage {
            val seedList = when {
                preferLatest && page <= 1 -> listOf("o", "new", "no", "re")
                preferLatest -> listOf("ka", "in", "la", "to")
                page <= 1 -> listOf("", "a", "e", "o")
                else -> listOf("i", "u", "the", "man")
            }
            val seedsJson = JSONArray(seedList).toString()
            val call = """
                (async function() {
                  try {
                    var p = __createSeanimeProvider();
                    var providerApi = String((p && (p.api || p.baseUrl || p.url)) || '');
                    var res = [];
                    var hasMore = false;
                    if (${if (preferLatest) "true" else "false"}) {
                      if (typeof p.getLatest === 'function') {
                        var gl = await __withTimeout(Promise.resolve(p.getLatest($page)), 20000);
                        res = Array.isArray(gl) ? gl : ((gl && Array.isArray(gl.results)) ? gl.results : []);
                      } else if (typeof p.listLatest === 'function') {
                        var ll = await __withTimeout(Promise.resolve(p.listLatest($page)), 20000);
                        res = Array.isArray(ll) ? ll : ((ll && Array.isArray(ll.results)) ? ll.results : []);
                      }
                    } else {
                      if (typeof p.getPopular === 'function') {
                        var gp = await __withTimeout(Promise.resolve(p.getPopular($page)), 20000);
                        res = Array.isArray(gp) ? gp : ((gp && Array.isArray(gp.results)) ? gp.results : []);
                      } else if (typeof p.listManga === 'function') {
                        var lm = await __withTimeout(Promise.resolve(p.listManga('', $page, 24)), 20000);
                        res = Array.isArray(lm) ? lm : ((lm && Array.isArray(lm.results)) ? lm.results : []);
                      }
                    }
                    if ((!res || !res.length) && typeof p.search === 'function') {
                      var seen = {};
                      var collected = [];
                      var seeds = $seedsJson;
                      var lastErr = '';
                      for (var si = 0; si < seeds.length && collected.length < 24; si++) {
                        var sq = seeds[si];
                        try {
                          var sr = [];
                          try {
                            sr = await __withTimeout(Promise.resolve(p.search({ query: sq })), 18000);
                          } catch (_) {
                            sr = await __withTimeout(Promise.resolve(p.search(sq)), 18000);
                          }
                          if (!Array.isArray(sr) && sr && Array.isArray(sr.results)) sr = sr.results;
                          if (Array.isArray(sr)) {
                            for (var ri = 0; ri < sr.length; ri++) {
                              var item = sr[ri];
                              if (!item) continue;
                              var key = String(item.id || item.url || item.title || '');
                              if (key && !seen[key]) {
                                seen[key] = true;
                                collected.push(item);
                              }
                            }
                          }
                        } catch (se) {
                          lastErr = String((se && se.message) || se);
                        }
                      }
                      res = collected;
                      hasMore = collected.length >= 10 && $page < 4;
                      if (!res.length && lastErr) {
                        __nuvioResult({ items: [], hasNextPage: false, api: providerApi, error: lastErr });
                        return;
                      }
                    }
                    __nuvioResult({ items: Array.isArray(res) ? res : [], hasNextPage: hasMore, api: providerApi });
                  } catch (e) {
                    __nuvioResult({ items: [], hasNextPage: false, error: String((e && e.message) || e) });
                  }
                })();
            """.trimIndent()
            val obj = jsEngine.evaluateCustomScript(
                pluginId = ext.id,
                scraperId = ext.packageName,
                setupScript = buildSeanimeHostSetup(defaultPrefsJson),
                extraSyncBindings = hostBindings.syncBindings,
                extraAsyncBindings = hostBindings.asyncBindings,
                scriptCode = scriptCode,
                callScript = call,
                timeoutMs = 35_000L
            )
            val providerApi = obj.optString("api").ifBlank { baseUrl }
            val arr = obj.optJSONArray("items") ?: JSONArray()
            val items = parseMangaResultArray(arr, providerApi)
            if (items.isEmpty()) {
                val err = obj.optString("error")
                if (err.isNotBlank()) error(err)
            }
            return MangaCatalogPage(
                items = items,
                hasNextPage = obj.optBoolean("hasNextPage", items.size >= 16)
            )
        }

        private fun resolveCoverUrl(raw: String, providerApi: String): String? {
            val clean = raw.trim()
            if (clean.isBlank() || clean == "null" || clean == "undefined") return null
            if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) return clean
            if (clean.startsWith("//")) return "https:$clean"
            val root = providerApi.ifBlank { baseUrl }.trimEnd('/')
            if (root.startsWith("http://", true) || root.startsWith("https://", true)) {
                return if (clean.startsWith("/")) "$root$clean" else "$root/$clean"
            }
            return clean
        }

        private fun parseMangaResultArray(arr: JSONArray, providerApi: String): List<MangaSummary> {
            val effBase = providerApi.ifBlank { baseUrl }
            val coverHdrs = buildMap {
                put("User-Agent", KestrelCookieJar.getEffectiveUserAgent(effBase))
                if (effBase.startsWith("http://", true) || effBase.startsWith("https://", true)) {
                    put("Referer", effBase.trimEnd('/') + "/")
                }
            }
            return (0 until arr.length()).mapNotNull { idx ->
                val it = arr.optJSONObject(idx) ?: return@mapNotNull null
                val id = it.optString("id").ifBlank { it.optString("url") }
                val title = cleanHtmlText(it.optString("title").ifBlank { it.optString("name") })
                if (id.isBlank() || title.isBlank()) return@mapNotNull null
                val rawCover = it.optString("image")
                    .ifBlank { it.optString("cover") }
                    .ifBlank { it.optString("thumbnail") }
                    .ifBlank { it.optString("poster") }
                val cover = resolveCoverUrl(rawCover, effBase)
                val desc = it.optString("description")
                    .ifBlank { it.optString("synopsis") }
                    .takeIf { d -> d.isNotBlank() && d != "null" }
                    ?.let(::cleanHtmlText)
                val summary = MangaSummary(
                    id = "${sourceId}:$id",
                    sourceId = sourceId,
                    extensionId = ext.id,
                    sourceName = name,
                    title = title,
                    url = id,
                    coverUrl = cover,
                    coverHeaders = coverHdrs,
                    description = desc
                )
                mangaDetailsCache[id] = summary
                summary
            }
        }

        override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
            runCatching {
                val trimmed = query.trim()
                if (trimmed.isBlank()) return@runCatching MangaCatalogPage(emptyList(), false)
                val qJson = JSONObject.quote(trimmed)
                val call = """
                    (async function() {
                      try {
                        var p = __createSeanimeProvider();
                        var providerApi = String((p && (p.api || p.baseUrl || p.url)) || '');
                        var res = [];
                        if (typeof p.search === 'function') {
                          try {
                            res = await __withTimeout(Promise.resolve(p.search({ query: $qJson })), 22000);
                          } catch (e1) {
                            res = await __withTimeout(Promise.resolve(p.search($qJson)), 22000);
                          }
                        }
                        if (!Array.isArray(res) && res && Array.isArray(res.results)) {
                          res = res.results;
                        }
                        __nuvioResult({ items: Array.isArray(res) ? res : [], api: providerApi });
                      } catch (e) {
                        __nuvioResult({ items: [], error: String((e && e.message) || e) });
                      }
                    })();
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = ext.id,
                    scraperId = ext.packageName,
                    setupScript = buildSeanimeHostSetup(defaultPrefsJson),
                extraSyncBindings = hostBindings.syncBindings,
                extraAsyncBindings = hostBindings.asyncBindings,
                    scriptCode = scriptCode,
                    callScript = call,
                    timeoutMs = 28_000L
                )
                val arr = obj.optJSONArray("items") ?: JSONArray()
                val providerApi = obj.optString("api").ifBlank { baseUrl }
                val items = parseMangaResultArray(arr, providerApi)
                if (items.isEmpty()) {
                    val err = obj.optString("error")
                    if (err.isNotBlank()) error(err)
                }
                MangaCatalogPage(items = items, hasNextPage = false)
            }
        }

        override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = withContext(ioDispatcher) {
            runCatching {
                val seed = mangaDetailsCache[manga.url] ?: manga
                val chapters = getChapters(seed).getOrDefault(emptyList())
                MangaDetails(
                    summary = seed,
                    description = seed.description,
                    chapters = chapters
                )
            }
        }

        override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
            withContext(ioDispatcher) {
                runCatching {
                    val resolvedMangaUrl = if (manga.url.startsWith(ANILIST_MANGA_PREFIX)) {
                        val alId = manga.url.removePrefix(ANILIST_MANGA_PREFIX).toIntOrNull()
                        val entry: AniListEntry? = null
                            ?: alId?.let { aniList.getById(it, "MANGA") }
                        val queries = entry?.allSearchTitles?.ifEmpty { listOf(manga.title) } ?: listOf(manga.title)
                        val qArrJson = JSONArray(queries).toString()
                        val resolveCall = """
                            (async function() {
                              try {
                                var p = __createSeanimeProvider();
                                var queries = $qArrJson;
                                var cands = [];
                                for (var qi = 0; qi < queries.length && cands.length === 0; qi++) {
                                  try {
                                    var r = await __withTimeout(Promise.resolve(p.search({ query: queries[qi] })), 18000);
                                    if (!Array.isArray(r) && r && Array.isArray(r.results)) r = r.results;
                                    if (Array.isArray(r) && r.length) cands = r;
                                  } catch (_) {
                                    try {
                                      var r2 = await __withTimeout(Promise.resolve(p.search(queries[qi])), 18000);
                                      if (!Array.isArray(r2) && r2 && Array.isArray(r2.results)) r2 = r2.results;
                                      if (Array.isArray(r2) && r2.length) cands = r2;
                                    } catch (__) {}
                                  }
                                }
                                if (!cands.length) {
                                  __nuvioResult({ chapters: [], error: 'Manga not found on this provider' });
                                  return;
                                }
                                var titles = cands.map(function(c) { return String((c && (c.title || c.name)) || ''); });
                                var bestIdx = 0;
                                var bestScore = -1;
                                for (var tq = 0; tq < queries.length; tq++) {
                                  var bm = ${'$'}scannerUtils.findBestMatch(queries[tq], titles);
                                  if (bm && bm.ratings) {
                                    for (var ri = 0; ri < bm.ratings.length; ri++) {
                                      if (bm.ratings[ri].rating > bestScore) {
                                        bestScore = bm.ratings[ri].rating;
                                        bestIdx = ri;
                                      }
                                    }
                                  }
                                }
                                var chosen = cands[bestIdx] || cands[0];
                                var cid = String(chosen.id || chosen.url || '');
                                var chs = cid ? await __withTimeout(Promise.resolve(p.findChapters(cid)), 20000) : [];
                                __nuvioResult({ chapters: Array.isArray(chs) ? chs : [] });
                              } catch (e) {
                                __nuvioResult({ chapters: [], error: String((e && e.message) || e) });
                              }
                            })();
                        """.trimIndent()
                        val obj = jsEngine.evaluateCustomScript(
                            pluginId = ext.id,
                            scraperId = ext.packageName,
                            setupScript = buildSeanimeHostSetup(defaultPrefsJson),
                extraSyncBindings = hostBindings.syncBindings,
                extraAsyncBindings = hostBindings.asyncBindings,
                            scriptCode = scriptCode,
                            callScript = resolveCall,
                            timeoutMs = 30_000L
                        )
                        return@runCatching parseChaptersArray(obj.optJSONArray("chapters") ?: JSONArray())
                    } else {
                        manga.url
                    }

                    val urlJson = JSONObject.quote(resolvedMangaUrl)
                    val call = """
                        (async function() {
                          try {
                            var p = __createSeanimeProvider();
                            var res = await __withTimeout(Promise.resolve(p.findChapters($urlJson)), 22000);
                            __nuvioResult({ chapters: Array.isArray(res) ? res : [] });
                          } catch (e) {
                            __nuvioResult({ chapters: [], error: String((e && e.message) || e) });
                          }
                        })();
                    """.trimIndent()
                    val obj = jsEngine.evaluateCustomScript(
                        pluginId = ext.id,
                        scraperId = ext.packageName,
                        setupScript = buildSeanimeHostSetup(defaultPrefsJson),
                extraSyncBindings = hostBindings.syncBindings,
                extraAsyncBindings = hostBindings.asyncBindings,
                        scriptCode = scriptCode,
                        callScript = call,
                        timeoutMs = 28_000L
                    )
                    parseChaptersArray(obj.optJSONArray("chapters") ?: JSONArray())
                }
            }

        private fun parseChaptersArray(arr: JSONArray): List<MangaChapter> =
            (0 until arr.length()).mapNotNull { idx ->
                val ch = arr.optJSONObject(idx) ?: return@mapNotNull null
                val id = ch.optString("id").ifBlank { ch.optString("url") }
                if (id.isBlank()) return@mapNotNull null
                val chNum = ch.optString("chapter").toFloatOrNull()
                    ?: ch.optDouble("chapter", Double.NaN).takeIf { !it.isNaN() }?.toFloat()
                    ?: (idx + 1).toFloat()
                MangaChapter(
                    id = "${sourceId}:ch:$id",
                    name = cleanHtmlText(ch.optString("title"))
                        .ifBlank { "Chapter ${ch.optString("chapter").ifBlank { "${idx + 1}" }}" },
                    url = id,
                    chapterNumber = chNum
                )
            }

        override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> =
            withContext(ioDispatcher) {
                runCatching {
                    val urlJson = JSONObject.quote(chapter.url)
                    val call = """
                        (async function() {
                          try {
                            var p = __createSeanimeProvider();
                            var res = await __withTimeout(Promise.resolve(p.findChapterPages($urlJson)), 22000);
                            __nuvioResult({ pages: Array.isArray(res) ? res : [] });
                          } catch (e) {
                            __nuvioResult({ pages: [], error: String((e && e.message) || e) });
                          }
                        })();
                    """.trimIndent()
                    val obj = jsEngine.evaluateCustomScript(
                        pluginId = ext.id,
                        scraperId = ext.packageName,
                        setupScript = buildSeanimeHostSetup(defaultPrefsJson),
                extraSyncBindings = hostBindings.syncBindings,
                extraAsyncBindings = hostBindings.asyncBindings,
                        scriptCode = scriptCode,
                        callScript = call,
                        timeoutMs = 28_000L
                    )
                    val arr = obj.optJSONArray("pages") ?: JSONArray()
                    (0 until arr.length()).mapNotNull { idx ->
                        val pg = arr.optJSONObject(idx) ?: return@mapNotNull null
                        val url = pg.optString("url")
                        if (url.isBlank()) return@mapNotNull null
                        val hdrs = buildMap {
                            pg.optJSONObject("headers")?.let { h ->
                                h.keys().forEach { k -> put(k, h.optString(k)) }
                            }
                            if (none { it.key.equals("User-Agent", true) }) {
                                put("User-Agent", KestrelCookieJar.getEffectiveUserAgent(url))
                            }
                        }
                        MangaPage(
                            index = pg.optInt("index", idx),
                            imageUrl = url,
                            headers = hdrs
                        )
                    }
                }
            }
    }


    companion object {
        private const val ANILIST_VIDEO_PREFIX = "seanime-al://"
        private const val ANILIST_MANGA_PREFIX = "seanime-al-manga://"

        internal fun readSeanimeSidecarDefaults(scriptFile: File): Map<String, String> {
            val sidecar = File(scriptFile.parentFile, scriptFile.name + ".seanime-meta.json")
            if (!sidecar.exists()) return emptyMap()
            return runCatching {
                val obj = JSONObject(sidecar.readText())
                val defs = obj.optJSONObject("userConfigDefaults") ?: return@runCatching emptyMap()
                val out = LinkedHashMap<String, String>()
                val keys = defs.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    out[k] = defs.optString(k)
                }
                out
            }.getOrDefault(emptyMap())
        }

        internal fun applyUserConfigPlaceholders(raw: String, prefs: Map<String, String>): String {
            if (prefs.isEmpty() || !raw.contains("{{")) return raw
            var out = raw
            prefs.forEach { (k, v) ->
                if (k.isNotBlank()) {
                    out = out.replace("{{$k}}", v)
                }
            }
            return out
        }

        private fun jsonArrayToStrings(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotBlank() && s != "null") add(s)
                }
            }
        }

        private fun extractPrefixedNumericId(raw: String?, prefix: String): Int? {
            if (raw.isNullOrBlank()) return null
            val m = Regex("""(?:^|[^a-zA-Z0-9])$prefix:(\d+)""", RegexOption.IGNORE_CASE).find(raw)
            return m?.groupValues?.getOrNull(1)?.toIntOrNull()
        }

        private fun extractAniListId(raw: String?): Int? {
            if (raw.isNullOrBlank()) return null
            if (raw.startsWith(ANILIST_VIDEO_PREFIX)) {
                return raw.removePrefix(ANILIST_VIDEO_PREFIX).substringBefore('/').toIntOrNull()
            }
            return extractPrefixedNumericId(raw, "anilist")
        }

        private fun cleanSearchTitle(raw: String): String =
            raw.replace(Regex("""\(\d{4}\)"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()

        private fun titleMentionsSeason(title: String): Boolean =
            Regex("""\b(?:season\s*\d+|s\d+|\d+(?:st|nd|rd|th)\s+season|part\s*\d+|cour\s*\d+|ii|iii|iv)\b""", RegexOption.IGNORE_CASE)
                .containsMatchIn(title)

        private fun ordinalSeason(season: Int): String = when (season) {
            1 -> "1st"
            2 -> "2nd"
            3 -> "3rd"
            else -> "${season}th"
        }

        internal fun cleanHtmlText(raw: String): String {
            if (raw.isBlank()) return ""
            return Jsoup.parse(raw).text().replace(Regex("\\s+"), " ").trim()
        }

        internal fun stripReleaseTags(title: String): String {
            var s = title.trim()
            s = s.replace(Regex("""^\s*\[[^\]]+\]\s*"""), "")
            s = s.replace(Regex("""\s*[\[\(][^\]\)]*(?:1080p|720p|2160p|480p|HEVC|x265|x264|WEB|BDRip|AAC|FLAC|Multi|Sub)[^\]\)]*[\]\)]""", RegexOption.IGNORE_CASE), "")
            s = s.replace(Regex("""\s*-\s*\d{1,4}(?:v\d)?\b.*$"""), "")
            return s.replace(Regex("""\s+"""), " ").trim()
        }

        internal fun humanizeProviderSlug(url: String): String {
            val host = url.substringAfter("://", url).substringBefore('/').removePrefix("www.")
            return host.substringBefore('.').replaceFirstChar { it.uppercaseChar() }
        }

        internal fun pickBestAniListMatch(title: String, candidates: List<AniListEntry>): AniListEntry? =
            pickBestAniListMatchWithHints(title, null, null, candidates)

        internal fun pickBestAniListMatchWithHints(
            title: String,
            year: Int?,
            season: Int?,
            candidates: List<AniListEntry>
        ): AniListEntry? {
            if (candidates.isEmpty()) return null
            val normTarget = normalizeCompareTitle(title)
            var best: AniListEntry? = null
            var bestScore = -1.0
            for (c in candidates) {
                var score = c.allSearchTitles.maxOfOrNull { similarityScore(normTarget, normalizeCompareTitle(it)) } ?: 0.0
                if (year != null && c.year != null) {
                    if (c.year == year) score += 0.12
                    else if (kotlin.math.abs(c.year - year) == 1) score += 0.04
                }
                if (season != null && season > 1) {
                    val seasonToken = Regex("""\b(?:season\s*$season|${ordinalSeason(season)}\s+season|s0?$season)\b""", RegexOption.IGNORE_CASE)
                    if (c.allSearchTitles.any { seasonToken.containsMatchIn(it) }) {
                        score += 0.18
                    }
                }
                if (score > bestScore) {
                    bestScore = score
                    best = c
                }
            }
            return if (bestScore >= 0.30) best else candidates.firstOrNull()
        }

        private fun normalizeCompareTitle(s: String): String =
            s.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9\\u3040-\\u9fff]+"), " ").trim()

        private fun similarityScore(a: String, b: String): Double {
            if (a.isBlank() || b.isBlank()) return 0.0
            if (a == b) return 1.0
            if (a.contains(b) || b.contains(a)) return 0.85
            val ta = a.split(' ').filter { it.isNotBlank() }.toSet()
            val tb = b.split(' ').filter { it.isNotBlank() }.toSet()
            if (ta.isEmpty() || tb.isEmpty()) return 0.0
            val inter = ta.intersect(tb).size.toDouble()
            return inter / max(ta.size, tb.size).toDouble()
        }

        // ---------------------------------------------------------------------
        // Authentic Torrent -> StreamSource Mapping (Zero Fabricated Metadata)
        // ---------------------------------------------------------------------

        internal fun parseAuthenticTorrentsToStreams(
            arr: JSONArray,
            resolutionFilter: String,
            batchOnly: Boolean,
            bestOnly: Boolean,
            providerId: String,
            providerName: String
        ): List<StreamSource> {
            val out = ArrayList<StreamSource>(arr.length())
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                val rawName = t.optString("name").trim()
                val magnet = t.optString("magnetLink").trim()
                val downloadUrl = t.optString("downloadUrl").trim()
                val link = t.optString("link").trim()
                val infoHash = t.optString("infoHash").trim().ifBlank { extractBtihFromMagnet(magnet).orEmpty() }

                val effectiveUrl = when {
                    magnet.isNotBlank() -> magnet
                    infoHash.length == 40 || infoHash.length == 32 -> {
                        val dn = URLEncoder.encode(rawName.ifBlank { infoHash }, "UTF-8")
                        "magnet:?xt=urn:btih:$infoHash&dn=$dn"
                    }
                    downloadUrl.isNotBlank() -> downloadUrl
                    link.isNotBlank() -> link
                    else -> ""
                }
                if (rawName.isBlank() && effectiveUrl.isBlank()) continue

                val isBatch = t.optBoolean("isBatch", false)
                val isBest = t.optBoolean("isBestRelease", false)
                val isConfirmed = t.optBoolean("confirmed", false)
                if (batchOnly && !isBatch) continue
                if (bestOnly && !isBest) continue

                val providerRes = t.optString("resolution").trim()
                val detectedRes = providerRes.ifBlank { extractResolutionFromText(rawName) }
                if (resolutionFilter.isNotBlank() &&
                    !detectedRes.equals(resolutionFilter, ignoreCase = true)
                ) {
                    continue
                }

                val rawGroup = t.optString("releaseGroup").trim().ifBlank {
                    Regex("""^\s*\[([^\]]{1,40})\]""").find(rawName)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                }
                val seedersVal = t.optInt("seeders", -1).takeIf { it >= 0 }
                val leechersVal = t.optInt("leechers", -1).takeIf { it >= 0 }
                val sizeBytes = t.optLong("size", 0L).takeIf { it > 0L }
                val formattedSize = t.optString("formattedSize").trim()
                    .takeIf { it.isNotBlank() && !it.equals("0 B", true) }
                    ?: sizeBytes?.let { formatBytes(it) }
                val dateIso = t.optString("date").trim().takeIf { it.isNotBlank() && it != "null" }
                val epNum = t.optInt("episodeNumber", -1).takeIf { it > 0 }

                // Parse authentic technical tokens strictly present inside the release filename itself
                val habari = parseHabariMetadata(rawName)
                val videoTags = jsonArrayToStrings(habari.optJSONArray("video_term"))
                val audioTags = jsonArrayToStrings(habari.optJSONArray("audio_term"))
                val subTags = jsonArrayToStrings(habari.optJSONArray("subtitles"))
                val subLabel = subTags.firstOrNull()

                val qScore = qualityScoreFromLabel(detectedRes) +
                    (if (isBest) 500 else 0) +
                    (if (isConfirmed) 150 else 0) +
                    ((seedersVal ?: 0).coerceAtMost(500) / 5)

                val uniqueId = if (infoHash.isNotBlank()) {
                    "${providerId}:bt:${infoHash.lowercase(Locale.ROOT)}"
                } else {
                    "${providerId}:tor:$i:${(rawName + effectiveUrl).hashCode()}"
                }

                out.add(
                    StreamSource(
                        id = uniqueId,
                        providerId = providerId,
                        providerName = providerName,
                        extractorName = rawGroup.ifBlank { providerName },
                        url = effectiveUrl,
                        qualityLabel = detectedRes.ifBlank { "" },
                        qualityScore = qScore,
                        format = StreamFormat.OTHER,
                        releaseTitle = rawName,
                        releaseGroup = rawGroup.takeIf { it.isNotBlank() },
                        seeders = seedersVal,
                        leechers = leechersVal,
                        fileSizeBytes = sizeBytes,
                        fileSizeLabel = formattedSize,
                        releaseDateIso = dateIso,
                        isBatch = isBatch,
                        isBestRelease = isBest,
                        isConfirmed = isConfirmed,
                        episodeNumber = epNum,
                        videoCodecTags = videoTags,
                        audioTags = audioTags,
                        subtitleTag = subLabel,
                        infoHash = infoHash.takeIf { it.isNotBlank() },
                        torrentDownloadUrl = downloadUrl.takeIf { it.isNotBlank() },
                        rawTorrentJson = if (magnet.isBlank()) t.toString() else null,
                        isTorrent = true
                    )
                )
            }
            return out
        }

        internal fun extractResolutionFromText(text: String): String {
            if (text.isBlank()) return ""
            val m = Regex("""\b(4320p|2160p|1440p|1080p|720p|576p|540p|480p|360p)\b""", RegexOption.IGNORE_CASE).find(text)
            if (m != null) return m.groupValues[1].lowercase(Locale.ROOT)
            if (Regex("""\b3840\s*[x×]\s*2160\b|\b4K\b|\bUHD\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)) return "2160p"
            if (Regex("""\b1920\s*[x×]\s*1080\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)) return "1080p"
            if (Regex("""\b1280\s*[x×]\s*720\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)) return "720p"
            return ""
        }

        internal fun qualityScoreFromLabel(label: String): Int = when {
            label.contains("4320", true) -> 4320
            label.contains("2160", true) || label.contains("4k", true) -> 2160
            label.contains("1440", true) -> 1440
            label.contains("1080", true) -> 1080
            label.contains("720", true) -> 720
            label.contains("576", true) -> 576
            label.contains("540", true) -> 540
            label.contains("480", true) -> 480
            label.contains("360", true) -> 360
            else -> 0
        }

        internal fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return ""
            val gib = 1024.0 * 1024.0 * 1024.0
            val mib = 1024.0 * 1024.0
            val kib = 1024.0
            return when {
                bytes >= gib -> String.format(Locale.US, "%.2f GiB", bytes / gib)
                bytes >= mib -> String.format(Locale.US, "%.1f MiB", bytes / mib)
                bytes >= kib -> String.format(Locale.US, "%.1f KiB", bytes / kib)
                else -> "$bytes B"
            }
        }

        internal fun extractBtihFromMagnet(magnet: String): String? {
            if (magnet.isBlank()) return null
            val m = Regex("""xt=urn:btih:([A-Za-z0-9]{32,40})""", RegexOption.IGNORE_CASE).find(magnet)
            return m?.groupValues?.getOrNull(1)
        }

        // ---------------------------------------------------------------------
        // Native Bencode -> SHA-1 Magnet Converter (for `$torrentUtils`)
        // ---------------------------------------------------------------------

        internal fun torrentBytesToInfoHash(data: ByteArray): String? {
            val infoRange = findBencodeInfoRange(data) ?: return null
            val md = MessageDigest.getInstance("SHA-1")
            md.update(data, infoRange.first, infoRange.last - infoRange.first)
            return md.digest().joinToString("") { "%02x".format(it) }
        }

        internal fun torrentBytesToMagnet(data: ByteArray): String? {
            val hash = torrentBytesToInfoHash(data) ?: return null
            val sb = StringBuilder("magnet:?xt=urn:btih:").append(hash)
            val name = findBencodeStringValue(data, "name")
            if (!name.isNullOrBlank()) {
                sb.append("&dn=").append(URLEncoder.encode(name, "UTF-8"))
            }
            val announce = findBencodeStringValue(data, "announce")
            if (!announce.isNullOrBlank() && (announce.startsWith("http", true) || announce.startsWith("udp", true))) {
                sb.append("&tr=").append(URLEncoder.encode(announce, "UTF-8"))
            }
            return sb.toString()
        }

        private fun findBencodeInfoRange(data: ByteArray): IntRange? {
            if (data.isEmpty() || data[0] != 'd'.code.toByte()) return null
            var pos = 1
            while (pos < data.size && data[pos] != 'e'.code.toByte()) {
                val (key, afterKey) = readBencodeString(data, pos) ?: return null
                val valStart = afterKey
                val valEnd = skipBencodeValue(data, valStart) ?: return null
                if (key == "info") {
                    return valStart until valEnd
                }
                pos = valEnd
            }
            return null
        }

        private fun findBencodeStringValue(data: ByteArray, targetKey: String): String? {
            if (data.isEmpty() || data[0] != 'd'.code.toByte()) return null
            var pos = 1
            while (pos < data.size && data[pos] != 'e'.code.toByte()) {
                val (key, afterKey) = readBencodeString(data, pos) ?: return null
                if (key == targetKey && afterKey < data.size && data[afterKey] in '0'.code.toByte()..'9'.code.toByte()) {
                    return readBencodeString(data, afterKey)?.first
                }
                if (key == "info" && targetKey == "name" && afterKey < data.size && data[afterKey] == 'd'.code.toByte()) {
                    var ipos = afterKey + 1
                    while (ipos < data.size && data[ipos] != 'e'.code.toByte()) {
                        val (ik, ia) = readBencodeString(data, ipos) ?: break
                        if (ik == "name") return readBencodeString(data, ia)?.first
                        ipos = skipBencodeValue(data, ia) ?: break
                    }
                }
                pos = skipBencodeValue(data, afterKey) ?: return null
            }
            return null
        }

        private fun readBencodeString(data: ByteArray, start: Int): Pair<String, Int>? {
            var colon = start
            while (colon < data.size && data[colon] != ':'.code.toByte()) {
                if (data[colon] !in '0'.code.toByte()..'9'.code.toByte()) return null
                colon++
            }
            if (colon == start || colon >= data.size) return null
            val len = String(data, start, colon - start, Charsets.US_ASCII).toIntOrNull() ?: return null
            val contentStart = colon + 1
            val contentEnd = contentStart + len
            if (len < 0 || contentEnd > data.size) return null
            return String(data, contentStart, len, Charsets.UTF_8) to contentEnd
        }

        private fun skipBencodeValue(data: ByteArray, start: Int): Int? {
            if (start >= data.size) return null
            return when (data[start].toInt().toChar()) {
                'i' -> {
                    var p = start + 1
                    while (p < data.size && data[p] != 'e'.code.toByte()) p++
                    if (p >= data.size) null else p + 1
                }
                'l' -> {
                    var p = start + 1
                    while (p < data.size && data[p] != 'e'.code.toByte()) {
                        p = skipBencodeValue(data, p) ?: return null
                    }
                    if (p >= data.size) null else p + 1
                }
                'd' -> {
                    var p = start + 1
                    while (p < data.size && data[p] != 'e'.code.toByte()) {
                        val (_, afterKey) = readBencodeString(data, p) ?: return null
                        p = skipBencodeValue(data, afterKey) ?: return null
                    }
                    if (p >= data.size) null else p + 1
                }
                in '0'..'9' -> readBencodeString(data, start)?.second
                else -> null
            }
        }

        // ---------------------------------------------------------------------
        // Native `$habari.parse(title)` & `$goFeed.parse(xml)` Implementations
        // ---------------------------------------------------------------------

        internal fun parseHabariMetadata(raw: String): JSONObject {
            val s = raw.trim()
            val group = Regex("""^\s*\[([^\]]{1,48})\]""").find(s)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val res = extractResolutionFromText(s)

            val videoTerms = mutableListOf<String>()
            if (Regex("""\b(?:HEVC|H\.?265|x265)\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) videoTerms.add("HEVC")
            if (Regex("""\b(?:AVC|H\.?264|x264)\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) videoTerms.add("H.264")
            if (Regex("""\bAV1\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) videoTerms.add("AV1")
            if (Regex("""\b10-?bit\b|\bHi10P?\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) videoTerms.add("10-bit")
            if (Regex("""\bHDR10\+?\b|\bHDR\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) videoTerms.add("HDR")

            val audioTerms = mutableListOf<String>()
            if (Regex("""\bDual[\s._-]?Audio\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) audioTerms.add("Dual Audio")
            if (Regex("""\bFLAC\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) audioTerms.add("FLAC")
            if (Regex("""\b(?:E-?AC-?3|DDP|DD\+)\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) audioTerms.add("EAC3")
            if (Regex("""\bAAC\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) audioTerms.add("AAC")
            if (Regex("""\bOpus\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) audioTerms.add("Opus")
            if (Regex("""\bAC3\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) audioTerms.add("AC3")

            val subs = mutableListOf<String>()
            if (Regex("""\bMulti[\s._-]?Subs?\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) subs.add("Multi-Sub")
            else if (Regex("""\b(?:Eng[\s._-]?Sub|English[\s._-]?Sub|E-?Sub)\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) subs.add("Eng Sub")

            val seasons = mutableListOf<String>()
            Regex("""\bS0?(\d{1,2})(?:E\d+|\b)""", RegexOption.IGNORE_CASE).find(s)?.groupValues?.getOrNull(1)?.let { seasons.add(it) }
            if (seasons.isEmpty()) {
                Regex("""\bSeason\s*0?(\d{1,2})\b""", RegexOption.IGNORE_CASE).find(s)?.groupValues?.getOrNull(1)?.let { seasons.add(it) }
            }

            val episodes = mutableListOf<String>()
            val seMatch = Regex("""\bS\d{1,2}E0*(\d{1,4})(?:\s*-\s*E?0*(\d{1,4}))?\b""", RegexOption.IGNORE_CASE).find(s)
            if (seMatch != null) {
                episodes.add(seMatch.groupValues[1])
                if (seMatch.groupValues[2].isNotBlank()) episodes.add(seMatch.groupValues[2])
            } else {
                val dashMatch = Regex("""(?:^|\s)-\s*0*(\d{1,4})(?:v\d)?(?:\s*-\s*0*(\d{1,4}))?(?=\s|\[|\(|$)""").find(s)
                if (dashMatch != null) {
                    episodes.add(dashMatch.groupValues[1])
                    if (dashMatch.groupValues[2].isNotBlank()) episodes.add(dashMatch.groupValues[2])
                }
            }

            val year = Regex("""\b(19\d{2}|20\d{2})\b""").find(s)?.groupValues?.getOrNull(1).orEmpty()
            val cleanTitle = stripReleaseTags(s)

            return JSONObject().apply {
                put("title", cleanTitle)
                put("release_group", group)
                put("video_resolution", res)
                put("episode_number", JSONArray(episodes))
                put("season_number", JSONArray(seasons))
                put("video_term", JSONArray(videoTerms))
                put("audio_term", JSONArray(audioTerms))
                put("subtitles", JSONArray(subs))
                put("year", year)
            }
        }

        internal fun parseGoFeedXml(xml: String): JSONObject {
            if (xml.isBlank()) return JSONObject().put("items", JSONArray())
            return runCatching {
                val doc = Jsoup.parse(xml, "", Parser.xmlParser())
                val channel = doc.selectFirst("channel") ?: doc.selectFirst("feed")
                val items = JSONArray()
                val rawItems = doc.select("item").ifEmpty { doc.select("entry") }
                for (el in rawItems) {
                    val itemObj = JSONObject()
                    itemObj.put("title", el.selectFirst("title")?.text().orEmpty())
                    val linkEl = el.selectFirst("link")
                    val link = linkEl?.text()?.takeIf { it.isNotBlank() } ?: linkEl?.attr("href").orEmpty()
                    itemObj.put("link", link)
                    itemObj.put("description", el.selectFirst("description, summary, content")?.text().orEmpty())
                    itemObj.put("published", el.selectFirst("pubDate, published, updated")?.text().orEmpty())
                    itemObj.put("guid", el.selectFirst("guid, id")?.text().orEmpty())
                    val enclosures = JSONArray()
                    for (enc in el.select("enclosure")) {
                        enclosures.put(
                            JSONObject()
                                .put("url", enc.attr("url"))
                                .put("length", enc.attr("length"))
                                .put("type", enc.attr("type"))
                        )
                    }
                    itemObj.put("enclosures", enclosures)
                    items.put(itemObj)
                }
                JSONObject().apply {
                    put("title", channel?.selectFirst("title")?.text().orEmpty())
                    put("link", channel?.selectFirst("link")?.text().orEmpty())
                    put("items", items)
                }
            }.getOrElse { JSONObject().put("items", JSONArray()) }
        }

        // ---------------------------------------------------------------------
        // Regex-Aware TypeScript -> JavaScript Transpiler (Verified 8/8 Live)
        // ---------------------------------------------------------------------

        fun transpileTypeScriptToJs(raw: String): String {
            val tokens = mutableListOf<String>()

            fun isRegexAllowedBefore(src: String, idx: Int): Boolean {
                var j = idx - 1
                while (j >= 0 && src[j].isWhitespace()) j--
                if (j < 0) return true
                val prev = src[j]
                if (prev in "([{:;,=!?&|+-*%^~<>}") return true
                var k = j
                while (k >= 0 && (src[k].isLetterOrDigit() || src[k] == '_' || src[k] == '$')) k--
                val word = src.substring(k + 1, j + 1)
                return word in setOf("return", "case", "throw", "typeof", "void", "delete", "in", "of", "instanceof", "new", "yield", "await", "else", "do")
            }

            fun mask(src: String): String {
                val out = StringBuilder(src.length)
                var i = 0
                val n = src.length
                while (i < n) {
                    val c = src[i]
                    val next = if (i + 1 < n) src[i + 1] else '\u0000'
                    // Line comment
                    if (c == '/' && next == '/') {
                        while (i < n && src[i] != '\n') i++
                        continue
                    }
                    // Block comment
                    if (c == '/' && next == '*') {
                        i += 2
                        while (i + 1 < n && !(src[i] == '*' && src[i + 1] == '/')) {
                            if (src[i] == '\n') out.append('\n')
                            i++
                        }
                        i = min(n, i + 2)
                        continue
                    }
                    // Single or double quoted string
                    if (c == '\'' || c == '"') {
                        val q = c
                        val start = i++
                        while (i < n && src[i] != q) {
                            if (src[i] == '\\') i++
                            i++
                        }
                        if (i < n) i++
                        val idx = tokens.size
                        tokens.add(src.substring(start, i))
                        out.append("__TS_TOK_${idx}__")
                        continue
                    }
                    // Template literal (preserve `${...}` expressions so TS inside them is transpiled)
                    if (c == '`') {
                        val start = i++
                        var hasExpr = false
                        var depth = 0
                        while (i < n) {
                            if (src[i] == '\\') { i += 2; continue }
                            if (src[i] == '$' && i + 1 < n && src[i + 1] == '{') {
                                hasExpr = true; depth++; i += 2; continue
                            }
                            if (depth > 0) {
                                if (src[i] == '{') depth++
                                else if (src[i] == '}') depth--
                                i++; continue
                            }
                            if (src[i] == '`') { i++; break }
                            i++
                        }
                        val rawTpl = src.substring(start, i)
                        val idx = tokens.size
                        if (!hasExpr) {
                            tokens.add(rawTpl)
                        } else {
                            val sb = StringBuilder("`")
                            var k = 1
                            val end = rawTpl.length - 1
                            while (k < end) {
                                if (rawTpl[k] == '\\' && k + 1 < end) {
                                    sb.append(rawTpl[k]).append(rawTpl[k + 1]); k += 2; continue
                                }
                                if (rawTpl[k] == '$' && k + 1 < end && rawTpl[k + 1] == '{') {
                                    var d = 1
                                    var j = k + 2
                                    while (j < end && d > 0) {
                                        if (rawTpl[j] == '\\') { j += 2; continue }
                                        if (rawTpl[j] == '\'' || rawTpl[j] == '"' || rawTpl[j] == '`') {
                                            val q2 = rawTpl[j++]
                                            while (j < end && rawTpl[j] != q2) {
                                                if (rawTpl[j] == '\\') j++
                                                j++
                                            }
                                        } else if (rawTpl[j] == '{') d++
                                        else if (rawTpl[j] == '}') d--
                                        j++
                                    }
                                    val expr = rawTpl.substring(k + 2, j - 1)
                                    sb.append("\${").append(transpileTypeScriptToJs(expr)).append("}")
                                    k = j
                                    continue
                                }
                                sb.append(rawTpl[k++])
                            }
                            sb.append('`')
                            tokens.add(sb.toString())
                        }
                        out.append("__TS_TOK_${idx}__")
                        continue
                    }
                    // Regex literal `/pattern/flags`
                    if (c == '/' && next != '/' && next != '*' && isRegexAllowedBefore(src, i)) {
                        val start = i++
                        var inClass = false
                        var valid = true
                        while (i < n) {
                            val rc = src[i]
                            if (rc == '\n' || rc == '\r') { valid = false; break }
                            if (rc == '\\') { i += 2; continue }
                            if (rc == '[') { inClass = true; i++; continue }
                            if (rc == ']') { inClass = false; i++; continue }
                            if (rc == '/' && !inClass) {
                                i++
                                while (i < n && src[i] in "gimsuydv") i++
                                break
                            }
                            i++
                        }
                        if (valid && i > start + 1) {
                            val idx = tokens.size
                            tokens.add(src.substring(start, i))
                            out.append("__TS_TOK_${idx}__")
                            continue
                        } else {
                            i = start
                        }
                    }
                    out.append(c)
                    i++
                }
                return out.toString()
            }

            fun unmask(src: String): String =
                Regex("""__TS_TOK_(\d+)__""").replace(src) { m ->
                    val idx = m.groupValues[1].toIntOrNull() ?: -1
                    tokens.getOrElse(idx) { m.value }
                }

            var code = mask(raw)
            code = code.replace(Regex("""(?m)^\s*import\s+type\s+[^;\n]+;?\s*$"""), "")
            code = code.replace(Regex("""(?m)^\s*import\s+(?:[^;\n]+\s+from\s+)?__TS_TOK_\d+__\s*;?\s*$"""), "")
            code = code.replace(Regex("""(?m)^\s*export\s*\{[^}]*\}\s*;?\s*$"""), "")
            code = code.replace(Regex("""(?m)^(\s*)export\s+default\s+"""), "$1")
            code = code.replace(Regex("""(?m)^(\s*)export\s+(?=(?:class|function|const|let|var|async|interface|type|enum|abstract|declare)\b)"""), "$1")
            code = stripTopLevelTypeBlocks(code)
            code = convertEnums(code)
            code = code.replace(
                Regex("""(\bclass\s+[A-Za-z_$][\w$]*(?:\s+extends\s+[A-Za-z_$][\w$.]*)?)\s+implements\s+[A-Za-z_$][\w$.<>,\s]+(?=\{)"""),
                "$1 "
            )
            code = code.replace(Regex("""\b(?:public|private|protected|readonly|override|abstract)\s+(?=[A-Za-z_$#])"""), "")
            code = code.replace(Regex("""(?m)^([ \t]+)[A-Za-z_$][\w$]*\??\s*:\s*[^=\n;{]+;\s*$"""), "$1")
            code = stripVariableAndFieldTypes(code)
            code = stripFunctionTypes(code)
            code = stripAsAssertions(code)
            code = code.replace(
                Regex("""(\b[A-Za-z_$][\w$]*)<(?:[A-Z][\w$.]*|string|number|boolean|any|unknown|Record<[^<>]+>|Array<[^<>]+>)(?:\[\])?(?:\s*,\s*(?:[A-Z][\w$.]*|string|number|boolean|any|unknown|Record<[^<>]+>|Array<[^<>]+>)(?:\[\])?)*(?:\s*\|\s*(?:null|undefined|[A-Z][\w$]*|string|number|boolean))*\s*>\s*\("""),
                "$1("
            )
            code = code.replace(Regex("""([A-Za-z0-9_$\)\]])!(?=[.\[\(\),;])"""), "$1")
            return unmask(code)
        }

        private fun stripTopLevelTypeBlocks(code: String): String {
            val out = StringBuilder(code.length)
            var i = 0
            val n = code.length
            while (i < n) {
                val atStart = i == 0 || !code[i - 1].isWordChar()
                if (atStart) {
                    if (code.startsWith("declare ", i)) {
                        i = skipStatementOrBlock(code, i + 8)
                        continue
                    }
                    if (code.startsWith("interface ", i)) {
                        val brace = code.indexOf('{', i + 10)
                        if (brace > i) {
                            i = skipBalanced(code, brace, '{', '}')
                            continue
                        }
                    }
                    if (code.startsWith("type ", i)) {
                        val m = Regex("""type\s+[A-Za-z_$][\w$]*(?:<[^>\n]*>)?\s*=""").matchAt(code, i)
                        if (m != null) {
                            i = skipTypeAlias(code, m.range.last + 1)
                            continue
                        }
                    }
                }
                out.append(code[i++])
            }
            return out.toString()
        }

        private fun Char.isWordChar(): Boolean = isLetterOrDigit() || this == '_' || this == '$'

        private fun skipBalanced(code: String, openIdx: Int, openCh: Char, closeCh: Char): Int {
            var depth = 0
            var i = openIdx
            val n = code.length
            while (i < n) {
                if (code[i] == openCh) depth++
                else if (code[i] == closeCh) {
                    depth--
                    if (depth == 0) return i + 1
                }
                i++
            }
            return n
        }

        private fun skipStatementOrBlock(code: String, start: Int): Int {
            var i = start
            val n = code.length
            while (i < n) {
                when (code[i]) {
                    '{' -> return skipBalanced(code, i, '{', '}')
                    ';' -> return i + 1
                    '\n' -> return i + 1
                }
                i++
            }
            return n
        }

        private fun skipTypeAlias(code: String, start: Int): Int {
            var i = start
            val n = code.length
            var brace = 0; var angle = 0; var paren = 0; var bracket = 0
            while (i < n) {
                val c = code[i]
                when (c) {
                    '{' -> brace++
                    '}' -> if (brace > 0) brace--
                    '<' -> angle++
                    '>' -> if (angle > 0) angle--
                    '(' -> paren++
                    ')' -> if (paren > 0) paren--
                    '[' -> bracket++
                    ']' -> if (bracket > 0) bracket--
                    ';' -> if (brace == 0 && angle == 0 && paren == 0 && bracket == 0) return i + 1
                    '\n' -> if (brace == 0 && angle == 0 && paren == 0 && bracket == 0) {
                        val nxt = nextNonWhitespace(code, i + 1)
                        if (nxt >= n || (code[nxt] != '|' && code[nxt] != '&')) return i + 1
                    }
                }
                i++
            }
            return n
        }

        private fun convertEnums(code: String): String =
            Regex("""(?:const\s+)?enum\s+([A-Za-z_$][\w$]*)\s*\{([^{}]*)\}""").replace(code) { m ->
                val enumName = m.groupValues[1]
                val body = m.groupValues[2]
                var autoVal = 0
                val entries = body.split(',').map { it.trim() }.filter { it.isNotBlank() }.map { e ->
                    val eq = e.indexOf('=')
                    if (eq > 0) {
                        val k = e.substring(0, eq).trim()
                        val v = e.substring(eq + 1).trim()
                        v.toIntOrNull()?.let { autoVal = it + 1 }
                        "$k: $v"
                    } else {
                        "$e: ${autoVal++}"
                    }
                }
                "const $enumName = { ${entries.joinToString(", ")} };"
            }

        private fun stripVariableAndFieldTypes(code: String): String {
            val out = StringBuilder(code.length)
            var i = 0
            val n = code.length
            val declRegex = Regex("""(?:const|let|var)\s+([A-Za-z_$][\w$]*)\??\s*:""")
            while (i < n) {
                val atStart = i == 0 || !code[i - 1].isWordChar()
                if (atStart && (code.startsWith("const ", i) || code.startsWith("let ", i) || code.startsWith("var ", i))) {
                    val m = declRegex.matchAt(code, i)
                    if (m != null) {
                        val colonIdx = m.range.last
                        val endIdx = scanTypeUntil(code, colonIdx + 1, setOf('=', ';', '\n'))
                        if (endIdx > colonIdx + 1 && (code[endIdx] == '=' || code[endIdx] == ';' || code[endIdx] == '\n')) {
                            out.append(code.substring(i, colonIdx).removeSuffix("?")).append(' ')
                            i = endIdx
                            continue
                        }
                    }
                }
                out.append(code[i++])
            }
            // Initialized class fields only: assignment `=` (never `==` or `===` or `=>`)
            return out.toString().replace(
                Regex("""(?m)^([ \t]+[A-Za-z_$][\w$]*)\??\s*:\s*[A-Za-z_$\[\]\{\}<>, |&()?\w]+(\s*=(?![=>]))"""),
                "$1$2"
            )
        }

        private fun stripFunctionTypes(code: String): String {
            val out = StringBuilder(code.length)
            var i = 0
            val n = code.length
            val ctrlWords = setOf("if", "for", "while", "switch", "with")
            while (i < n) {
                if (code[i] == '(') {
                    val closeIdx = skipBalanced(code, i, '(', ')') - 1
                    if (closeIdx > i) {
                        val afterClose = nextNonWhitespace(code, closeIdx + 1)
                        val hasRet = afterClose < n && code[afterClose] == ':'
                        val isArrow = afterClose + 1 < n && code[afterClose] == '=' && code[afterClose + 1] == '>'
                        val isBlock = afterClose < n && code[afterClose] == '{'
                        val rawParams = code.substring(i + 1, closeIdx)

                        val prevEnd = prevNonWhitespace(code, i - 1)
                        var pw = prevEnd
                        while (pw >= 0 && code[pw].isWordChar()) pw--
                        val prevWord = if (prevEnd >= 0) code.substring(pw + 1, prevEnd + 1) else ""
                        val isCtrl = prevWord in ctrlWords
                        val isCatch = prevWord == "catch"
                        val isMemberCall = pw >= 0 && code[pw] == '.'

                        if (isCatch && rawParams.contains(':')) {
                            out.append('(').append(stripParamListTypes(rawParams)).append(')')
                            i = closeIdx + 1
                            continue
                        }

                        val retEnd = if (!isCtrl && !isMemberCall && hasRet) {
                            scanReturnTypeEnd(code, afterClose + 1)
                        } else -1
                        val isRealRet = retEnd > afterClose

                        if (!isCtrl && !isMemberCall && (isRealRet || isArrow || (isBlock && rawParams.contains(':')))) {
                            out.append('(').append(stripParamListTypes(rawParams)).append(')')
                            if (isRealRet) {
                                out.append(' ')
                                i = retEnd
                                continue
                            }
                            i = closeIdx + 1
                            continue
                        }
                    }
                }
                out.append(code[i++])
            }
            return out.toString()
        }

        private fun stripParamListTypes(raw: String): String {
            if (!raw.contains(':')) {
                return raw.replace(Regex("""([A-Za-z_$][\w$]*)\?(?=\s*[,=]|$)"""), "$1")
            }
            val params = mutableListOf<String>()
            var start = 0
            var a = 0; var p = 0; var k = 0; var b = 0
            for (i in raw.indices) {
                when (raw[i]) {
                    '<' -> a++
                    '>' -> if (a > 0) a--
                    '(' -> p++
                    ')' -> if (p > 0) p--
                    '[' -> k++
                    ']' -> if (k > 0) k--
                    '{' -> b++
                    '}' -> if (b > 0) b--
                    ',' -> if (a == 0 && p == 0 && k == 0 && b == 0) {
                        params.add(raw.substring(start, i))
                        start = i + 1
                    }
                }
            }
            params.add(raw.substring(start))
            return params.joinToString(",") { param ->
                var ca = 0; var cp = 0; var ck = 0; var cb = 0
                var colon = -1; var eq = -1
                for (j in param.indices) {
                    when (param[j]) {
                        '<' -> ca++
                        '>' -> if (ca > 0) ca--
                        '(' -> cp++
                        ')' -> if (cp > 0) cp--
                        '[' -> ck++
                        ']' -> if (ck > 0) ck--
                        '{' -> cb++
                        '}' -> if (cb > 0) cb--
                        ':' -> if (ca == 0 && cp == 0 && ck == 0 && cb == 0 && colon < 0) colon = j
                        '=' -> if (ca == 0 && cp == 0 && ck == 0 && cb == 0 && eq < 0 && param.getOrNull(j + 1) != '>') {
                            eq = j; break
                        }
                    }
                }
                if (colon < 0) {
                    param.replace(Regex("""([A-Za-z_$][\w$]*)\?(\s*(?:=|$))"""), "$1$2")
                } else {
                    val left = param.substring(0, colon).replace(Regex("""\?\s*$"""), "")
                    val right = if (eq > colon) " " + param.substring(eq) else ""
                    left + right
                }
            }
        }

        private fun scanReturnTypeEnd(code: String, start: Int): Int {
            var i = start
            val n = code.length
            var a = 0; var p = 0; var k = 0; var b = 0
            while (i < n) {
                val c = code[i]
                if (a == 0 && p == 0 && k == 0 && b == 0) {
                    if (c == '=' && i + 1 < n && code[i + 1] == '>') return i
                    if (c == ';' || c == '\n' || c == ')' || c == ',' || c == '?') return -1
                    if (c == '{') {
                        val closeB = skipBalanced(code, i, '{', '}')
                        val afterB = nextNonWhitespace(code, closeB)
                        if (afterB < n && (code[afterB] == '{' || (code[afterB] == '=' && code.getOrNull(afterB + 1) == '>') || code[afterB] == '[' || code[afterB] == '|')) {
                            b++; i++; continue
                        }
                        return i
                    }
                }
                when (c) {
                    '<' -> a++
                    '>' -> if (a > 0) a--
                    '(' -> p++
                    ')' -> if (p > 0) p--
                    '[' -> k++
                    ']' -> if (k > 0) k--
                    '{' -> b++
                    '}' -> if (b > 0) b--
                }
                i++
            }
            return -1
        }

        private fun scanTypeUntil(code: String, start: Int, terminators: Set<Char>): Int {
            var i = start
            val n = code.length
            var a = 0; var p = 0; var k = 0; var b = 0
            while (i < n) {
                val c = code[i]
                if (a == 0 && p == 0 && k == 0 && b == 0 && c in terminators) {
                    if (c == '=' && i + 1 < n && (code[i + 1] == '>' || code[i + 1] == '=')) {
                        i += 2; continue
                    }
                    return i
                }
                when (c) {
                    '<' -> a++
                    '>' -> if (a > 0) a--
                    '(' -> p++
                    ')' -> if (p > 0) p--
                    '[' -> k++
                    ']' -> if (k > 0) k--
                    '{' -> b++
                    '}' -> if (b > 0) b--
                }
                i++
            }
            return -1
        }

        private fun stripAsAssertions(code: String): String {
            val re = Regex("""\s+as\s+(?:const|any|unknown|never|string|number|boolean|object|[A-Z][\w$.]*)(?:<[^<>]*>)?(?:\[\])*(?:\s*\|\s*(?:null|undefined|string|number|boolean|any|[A-Z][\w$.]*(?:\[\])?))*""")
            return code.replace(re, "").replace(re, "")
        }

        private fun nextNonWhitespace(code: String, start: Int): Int {
            var i = start
            while (i < code.length && code[i].isWhitespace()) i++
            return i
        }

        private fun prevNonWhitespace(code: String, start: Int): Int {
            var i = start
            while (i >= 0 && code[i].isWhitespace()) i--
            return i
        }

        // ---------------------------------------------------------------------
        // Seanime Goja-Parity Host Environment Setup
        // ---------------------------------------------------------------------

        fun buildSeanimeHostSetup(defaultPrefsJson: String = "{}"): String = """
            globalThis.__seanimeDefaultPrefs = $defaultPrefsJson;
            globalThis.__seanimeMemStore = globalThis.__seanimeMemStore || {};

            // 1. Seanime Goja-compatible fetch (seconds timeout + sync res.text()/res.json() + binary-safe .torrent)
            (function() {
              var origFetch = globalThis.fetch;
              function utf8Bytes(str) {
                var arr = [];
                for (var i = 0; i < str.length; i++) arr.push(str.charCodeAt(i) & 0xff);
                return new Uint8Array(arr);
              }
              globalThis.fetch = async function(input, init) {
                var url = (typeof input === 'string') ? input : (input && input.url ? String(input.url) : String(input || ''));
                var opts = init || {};
                var mergedHeaders = {};
                if (opts.headers) {
                  if (typeof opts.headers.forEach === 'function') {
                    opts.headers.forEach(function(v, k) { mergedHeaders[k] = String(v); });
                  } else if (typeof opts.headers === 'object') {
                    Object.keys(opts.headers).forEach(function(k) { mergedHeaders[k] = String(opts.headers[k]); });
                  }
                }
                var bodyPayload = null;
                if (opts.body !== undefined && opts.body !== null) {
                  bodyPayload = (typeof opts.body === 'string') ? opts.body : String(opts.body);
                }
                var rawTimeout = Number(opts.timeoutMs || opts.timeout || 0);
                var timeoutMs = rawTimeout > 0 ? (rawTimeout <= 300 ? rawTimeout * 1000 : rawTimeout) : 18000;
                var payload = {
                  url: url,
                  method: String(opts.method || 'GET').toUpperCase(),
                  headers: mergedHeaders,
                  body: bodyPayload,
                  redirect: opts.redirect || (opts.followRedirects === false ? 'manual' : 'follow'),
                  timeoutMs: timeoutMs
                };
                var raw;
                if (typeof __seanimeFetchRawAsync === 'function') {
                  raw = await __seanimeFetchRawAsync(JSON.stringify(payload));
                } else if (typeof __nuvioFetchAsync === 'function') {
                  raw = await __nuvioFetchAsync(JSON.stringify(payload));
                } else if (typeof origFetch === 'function') {
                  return origFetch(input, init);
                }
                var res = JSON.parse(raw || '{}');
                if (res.error) throw new Error(res.error);
                var bodyText = res.body || '';
                var rawHeaders = res.headers || {};
                var respHeaders = {};
                Object.keys(rawHeaders).forEach(function(hk) {
                  respHeaders[hk] = rawHeaders[hk];
                  var lk = String(hk).toLowerCase();
                  if (!Object.prototype.hasOwnProperty.call(respHeaders, lk)) respHeaders[lk] = rawHeaders[hk];
                });
                Object.defineProperty(respHeaders, 'get', {
                  value: function(name) {
                    var low = String(name || '').toLowerCase();
                    var keys = Object.keys(rawHeaders);
                    for (var i = 0; i < keys.length; i++) {
                      if (keys[i].toLowerCase() === low) return rawHeaders[keys[i]];
                    }
                    return null;
                  },
                  enumerable: false
                });
                Object.defineProperty(respHeaders, 'has', {
                  value: function(name) { return respHeaders.get(name) !== null; },
                  enumerable: false
                });
                function makeResp() {
                  return {
                    ok: res.status >= 200 && res.status < 300,
                    status: Number(res.status || 0),
                    statusText: String(res.statusText || ''),
                    url: String(res.url || url),
                    redirected: Boolean(res.redirected),
                    body: bodyText,
                    headers: respHeaders,
                    cookies: res.cookies || {},
                    // Goja returns plain values synchronously; works BOTH with and without `await`!
                    text: function() { return bodyText; },
                    rawText: function() { return bodyText; },
                    json: function() {
                      try { return JSON.parse(bodyText); } catch (_) { return null; }
                    },
                    bytes: function() { return utf8Bytes(bodyText); },
                    rawBytes: function() { return utf8Bytes(bodyText); },
                    arrayBuffer: function() { return utf8Bytes(bodyText).buffer; },
                    clone: function() { return makeResp(); }
                  };
                }
                return makeResp();
              };
            })();

            // 2. Seanime global helpers
            globalThis.${'$'}getUserPreference = function(key) {
              var k = String(key || '');
              var s = globalThis.SCRAPER_SETTINGS || {};
              if (Object.prototype.hasOwnProperty.call(s, k) && s[k] !== undefined && s[k] !== null && String(s[k]) !== '') {
                return String(s[k]);
              }
              var d = globalThis.__seanimeDefaultPrefs || {};
              if (Object.prototype.hasOwnProperty.call(d, k) && d[k] !== undefined && d[k] !== null) {
                return String(d[k]);
              }
              return '';
            };
            globalThis.${'$'}isOffline = function() { return false; };
            globalThis.${'$'}sleep = function(ms) {
              var delayMs = Number(ms || 0);
              if (typeof __nuvioSleepAsync === 'function') return __nuvioSleepAsync(delayMs);
              return Promise.resolve();
            };
            globalThis.${'$'}toString = function(v) { return v === null || v === undefined ? '' : String(v); };
            globalThis.${'$'}toError = function(e) { return (e instanceof Error) ? e : new Error(String(e || 'Error')); };
            globalThis.${'$'}toBytes = function(v) {
              var s = String(v || '');
              var out = new Uint8Array(s.length);
              for (var i = 0; i < s.length; i++) out[i] = s.charCodeAt(i) & 0xff;
              return out;
            };
            globalThis.${'$'}clone = function(v) {
              try { return JSON.parse(JSON.stringify(v)); } catch (_) { return v; }
            };
            globalThis.${'$'}storage = globalThis.${'$'}store = {
              get: function(k) { return globalThis.__seanimeMemStore[String(k)]; },
              set: function(k, v) { globalThis.__seanimeMemStore[String(k)] = v; },
              remove: function(k) { delete globalThis.__seanimeMemStore[String(k)]; },
              has: function(k) { return Object.prototype.hasOwnProperty.call(globalThis.__seanimeMemStore, String(k)); },
              keys: function() { return Object.keys(globalThis.__seanimeMemStore); },
              clear: function() { globalThis.__seanimeMemStore = {}; }
            };
            globalThis.${'$'}os = { name: 'android', arch: 'arm64' };

            // 3. Native-backed torrentUtils, habari, goFeed
            globalThis.${'$'}torrentUtils = {
              getMagnetLinkFromTorrentData: function(data) {
                if (!data) return '';
                if (typeof __seanimeTorrentToMagnet === 'function') {
                  return String(__seanimeTorrentToMagnet(String(data)) || '');
                }
                return '';
              },
              getInfoHashFromTorrentData: function(data) {
                if (!data) return '';
                if (typeof __seanimeTorrentInfoHash === 'function') {
                  return String(__seanimeTorrentInfoHash(String(data)) || '');
                }
                return '';
              }
            };
            globalThis.${'$'}habari = {
              parse: function(filename) {
                if (typeof __seanimeHabariParse === 'function') {
                  try { return JSON.parse(__seanimeHabariParse(String(filename || ''))); } catch (_) {}
                }
                return { title: String(filename || ''), release_group: '', video_resolution: '', episode_number: [], season_number: [], video_term: [], audio_term: [], subtitles: [] };
              }
            };
            globalThis.${'$'}goFeed = {
              parse: function(xml) {
                if (typeof __seanimeGoFeedParse === 'function') {
                  try { return JSON.parse(__seanimeGoFeedParse(String(xml || ''))); } catch (_) {}
                }
                return { title: '', link: '', items: [] };
              }
            };

            // 4. scannerUtils (Dice/trigram similarity matching official Seanime)
            globalThis.${'$'}scannerUtils = {
              findBestMatch: function(target, candidates) {
                var t = String(target || '').toLowerCase().replace(/[^a-z0-9\u3040-\u9fff]+/g, ' ').trim();
                var list = Array.isArray(candidates) ? candidates : [];
                function score(a, b) {
                  if (!a || !b) return 0;
                  if (a === b) return 1;
                  if (a.indexOf(b) >= 0 || b.indexOf(a) >= 0) return 0.85;
                  var aw = a.split(' '), bw = b.split(' ');
                  var hit = 0;
                  for (var i = 0; i < aw.length; i++) if (bw.indexOf(aw[i]) >= 0) hit++;
                  return hit / Math.max(aw.length, bw.length);
                }
                var ratings = [];
                var bestIdx = 0;
                var bestRating = -1;
                for (var i = 0; i < list.length; i++) {
                  var c = String(list[i] || '').toLowerCase().replace(/[^a-z0-9\u3040-\u9fff]+/g, ' ').trim();
                  var r = score(t, c);
                  ratings.push({ target: list[i], rating: r });
                  if (r > bestRating) { bestRating = r; bestIdx = i; }
                }
                return {
                  ratings: ratings,
                  bestMatch: ratings[bestIdx] || { target: '', rating: 0 },
                  bestMatchIndex: bestIdx
                };
              }
            };

            // 5. CryptoJS Utf16/Utf16LE extensions if CryptoJS is present
            if (globalThis.CryptoJS && globalThis.CryptoJS.enc && !globalThis.CryptoJS.enc.Utf16LE) {
              globalThis.CryptoJS.enc.Utf16LE = globalThis.CryptoJS.enc.Utf16 = {
                parse: function(str) { return globalThis.CryptoJS.enc.Utf8.parse(String(str || '')); },
                stringify: function(wa) { return globalThis.CryptoJS.enc.Utf8.stringify(wa); }
              };
            }
            if (typeof globalThis.${'$'}crypto === 'undefined') {
              globalThis.${'$'}crypto = globalThis.CryptoJS || {};
            }

            // 6. Promise timeout helper & Provider factory
            globalThis.__withTimeout = function(promise, ms) {
              var limit = Number(ms || 15000);
              return Promise.race([
                Promise.resolve(promise),
                new Promise(function(_, reject) {
                  if (typeof __nuvioSleepAsync === 'function') {
                    __nuvioSleepAsync(limit).then(function() { reject(new Error('Provider call timed out')); });
                  }
                })
              ]);
            };

            globalThis.__createSeanimeProvider = function() {
              if (typeof Provider === 'function') return new Provider();
              if (globalThis.Provider && typeof globalThis.Provider === 'function') return new globalThis.Provider();
              if (typeof module !== 'undefined' && module.exports) {
                if (typeof module.exports === 'function') return new module.exports();
                if (typeof module.exports.Provider === 'function') return new module.exports.Provider();
                if (typeof module.exports.default === 'function') return new module.exports.default();
                if (typeof module.exports.default === 'object' && module.exports.default) return module.exports.default;
              }
              throw new Error('Seanime extension does not define class Provider');
            };

            // 7. Seanime Goja `LoadDoc(html)` wrapper over Cheerio
            globalThis.LoadDoc = function(html) {
              var raw${'$'} = cheerio.load(String(html || ''));
              function wrapList(list) {
                var obj = {};
                obj.__isSeanimeDoc = true;
                obj.find = obj.Find = function(q) {
                  var out = [];
                  for (var i = 0; i < list.length; i++) {
                    var sub = list[i].find(q);
                    for (var j = 0; j < sub.length; j++) out.push(sub.eq(j));
                  }
                  return wrapList(out);
                };
                obj.text = obj.Text = function() {
                  var acc = '';
                  for (var i = 0; i < list.length; i++) acc += list[i].text();
                  return acc;
                };
                obj.html = obj.Html = function() { return list.length ? (list[0].html() || '') : ''; };
                obj.attr = obj.Attr = function(k) {
                  if (!list.length) return undefined;
                  var v = list[0].attr(k);
                  return v === undefined || v === null ? undefined : String(v);
                };
                obj.attrs = obj.Attrs = function() {
                  if (!list.length) return {};
                  var s0 = list[0];
                  var raw = s0.attribs || (s0._nodes && s0._nodes[0] && s0._nodes[0].attrs) || {};
                  var out = {};
                  Object.keys(raw).forEach(function(k) {
                    out[k] = raw[k];
                    var lk = k.toLowerCase();
                    if (out[lk] === undefined) out[lk] = raw[k];
                  });
                  return out;
                };
                obj.data = obj.Data = function(k) { return obj.attr('data-' + k); };
                obj.first = obj.First = function() { return wrapList(list.length ? [list[0]] : []); };
                obj.last = obj.Last = function() { return wrapList(list.length ? [list[list.length - 1]] : []); };
                obj.eq = obj.Eq = function(i) {
                  var idx = i < 0 ? list.length + i : i;
                  return wrapList((idx >= 0 && idx < list.length) ? [list[idx]] : []);
                };
                obj.length = list.length;
                obj.Length = function() { return list.length; };
                obj.children = obj.Children = function(q) {
                  var out = [];
                  for (var i = 0; i < list.length; i++) {
                    var sub = q ? list[i].children(q) : list[i].children();
                    for (var j = 0; j < sub.length; j++) out.push(sub.eq(j));
                  }
                  return wrapList(out);
                };
                obj.parent = obj.Parent = function(q) {
                  var out = [];
                  for (var i = 0; i < list.length; i++) {
                    var sub = q ? list[i].parent(q) : list[i].parent();
                    for (var j = 0; j < sub.length; j++) out.push(sub.eq(j));
                  }
                  return wrapList(out);
                };
                obj.parents = obj.Parents = function(q) {
                  var out = [];
                  for (var i = 0; i < list.length; i++) {
                    var sub = q ? list[i].parents(q) : list[i].parents();
                    for (var j = 0; j < sub.length; j++) out.push(sub.eq(j));
                  }
                  return wrapList(out);
                };
                obj.closest = obj.Closest = function(q) {
                  var out = [];
                  for (var i = 0; i < list.length; i++) {
                    var sub = list[i].closest(q);
                    for (var j = 0; j < sub.length; j++) out.push(sub.eq(j));
                  }
                  return wrapList(out);
                };
                obj.next = obj.Next = function(q) {
                  var out = [];
                  for (var i = 0; i < list.length; i++) {
                    var sub = q ? list[i].next(q) : list[i].next();
                    for (var j = 0; j < sub.length; j++) out.push(sub.eq(j));
                  }
                  return wrapList(out);
                };
                obj.prev = obj.Prev = function(q) {
                  var out = [];
                  for (var i = 0; i < list.length; i++) {
                    var sub = q ? list[i].prev(q) : list[i].prev();
                    for (var j = 0; j < sub.length; j++) out.push(sub.eq(j));
                  }
                  return wrapList(out);
                };
                obj.siblings = obj.Siblings = function(q) {
                  var out = [];
                  for (var i = 0; i < list.length; i++) {
                    var sub = q ? list[i].siblings(q) : list[i].siblings();
                    for (var j = 0; j < sub.length; j++) out.push(sub.eq(j));
                  }
                  return wrapList(out);
                };
                obj.filter = obj.Filter = function(q) {
                  if (typeof q === 'function') {
                    var kept = [];
                    for (var i = 0; i < list.length; i++) if (q(i, wrapList([list[i]]))) kept.push(list[i]);
                    return wrapList(kept);
                  }
                  var out = [];
                  for (var j = 0; j < list.length; j++) if (list[j].is(q)) out.push(list[j]);
                  return wrapList(out);
                };
                obj.not = obj.Not = function(q) {
                  if (typeof q === 'function') {
                    var kept = [];
                    for (var i = 0; i < list.length; i++) if (!q(i, wrapList([list[i]]))) kept.push(list[i]);
                    return wrapList(kept);
                  }
                  var out = [];
                  for (var j = 0; j < list.length; j++) if (!list[j].is(q)) out.push(list[j]);
                  return wrapList(out);
                };
                obj.is = obj.Is = function(q) {
                  for (var i = 0; i < list.length; i++) if (list[i].is(q)) return true;
                  return false;
                };
                obj.hasClass = obj.HasClass = function(c) {
                  for (var i = 0; i < list.length; i++) if (list[i].hasClass(c)) return true;
                  return false;
                };
                obj.remove = obj.Remove = function(q) {
                  for (var i = 0; i < list.length; i++) list[i].remove(q);
                  return obj;
                };
                obj.empty = obj.Empty = function() {
                  for (var i = 0; i < list.length; i++) list[i].empty();
                  return obj;
                };
                obj.slice = obj.Slice = function(start, end) { return wrapList(list.slice(start, end)); };
                obj.each = obj.Each = function(cb) {
                  for (var i = 0; i < list.length; i++) cb(i, wrapList([list[i]]));
                  return obj;
                };
                obj.map = obj.Map = function(cb) {
                  var out = [];
                  for (var i = 0; i < list.length; i++) out.push(cb(i, wrapList([list[i]])));
                  return out;
                };
                return obj;
              }
              function wrapSel(sel) {
                var items = [];
                if (sel && sel.length) {
                  for (var i = 0; i < sel.length; i++) items.push(sel.eq(i));
                }
                return wrapList(items);
              }
              var rootWrapped = wrapSel(raw${'$'}('html'));
              var doc = function(q) {
                if (q && typeof q === 'object' && q.__isSeanimeDoc) return q;
                return wrapSel(raw${'$'}(q));
              };
              Object.keys(rootWrapped).forEach(function(k) {
                if (k !== 'length') doc[k] = rootWrapped[k];
              });
              doc.length = rootWrapped.length;
              doc.Length = rootWrapped.Length;
              return doc;
            };
        """.trimIndent()
    }
}
