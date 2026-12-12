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
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.provider.MangaSourceProvider
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.pluginhost.nuvio.NuvioJsEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

/**
 * Main-App-Architecture Seanime Extension Engine (Goja-compatible JS & TypeScript Runtime).
 *
 * Mirrors official Seanime's Goja host environment (`LoadDoc`, `$scannerUtils`, `$crypto`, `$os`,
 * `$storage`, `$getUserPreference`, `FormData`, `Headers`, `URLSearchParams`) paired with cached
 * AniList GraphQL catalog & metadata enrichment so every Seanime marketplace extension:
 * - `onlinestream-provider`, `anime-torrent-provider`, `custom-source` -> Home/Browse (`SourceProvider`)
 * - `manga-provider` -> Manga tab (`MangaSourceProvider`)
 * loads rich artwork, synopsis, ratings, genres, episodes/chapters, and playable streams/pages.
 */
@Singleton
class SeanimeRuntimeEngine @Inject constructor(
    private val jsEngine: NuvioJsEngine,
    private val okHttpClient: OkHttpClient,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val videoProviders = ConcurrentHashMap<String, SeanimeVideoAdapter>()
    private val mangaProviders = ConcurrentHashMap<String, SeanimeMangaAdapter>()
    private val aniListClient = AniListMetadataClient(okHttpClient)

    fun createVideoProvider(plugin: PluginMetadata, scriptFile: File): SourceProvider {
        val adapter = SeanimeVideoAdapter(
            plugin = plugin,
            scriptCode = transpileTypeScriptToJs(scriptFile.readText()),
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
        val provider = SeanimeMangaAdapter(
            ext = ext,
            scriptCode = transpileTypeScriptToJs(scriptFile.readText()),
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

    // -------------------------------------------------------------------------
    // Cached AniList GraphQL metadata client (gives Seanime providers real
    // Home catalogs, HD posters, backdrops, synopses, years, genres, and
    // authentic `opts.media` objects just like official Seanime!)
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

        val searchQueries: List<String>
            get() = buildList {
                englishTitle?.trim()?.takeIf { it.isNotBlank() }?.let(::add)
                romajiTitle.trim().takeIf { it.isNotBlank() }?.let(::add)
                synonyms.map { it.trim() }.filter { it.length >= 3 }.take(2).forEach(::add)
                nativeTitle?.trim()?.takeIf { it.isNotBlank() }?.let(::add)
            }.distinctBy { it.lowercase(Locale.ROOT) }

        fun toMediaType(): MediaType = when (format.uppercase(Locale.ROOT)) {
            "MOVIE" -> MediaType.MOVIE
            else -> MediaType.ANIME
        }

        fun toSeanimeMediaJson(): JSONObject = JSONObject().apply {
            put("id", id)
            if (idMal != null && idMal > 0) put("idMal", idMal)
            put("status", status ?: "FINISHED")
            put("format", format.ifBlank { "TV" })
            put("englishTitle", englishTitle ?: romajiTitle)
            put("romajiTitle", romajiTitle.ifBlank { englishTitle.orEmpty() })
            put("episodeCount", episodes ?: 0)
            put("absoluteSeasonOffset", 0)
            put("synonyms", JSONArray(synonyms))
            put("isAdult", false)
            put("startDate", JSONObject().apply {
                if (year != null) put("year", year)
                if (startMonth != null) put("month", startMonth)
                if (startDay != null) put("day", startDay)
            })
        }
    }

    internal class AniListMetadataClient(private val okHttpClient: OkHttpClient) {
        private data class CacheEntry<T>(val value: T, val expiresAtMs: Long)

        private val catalogCache = ConcurrentHashMap<String, CacheEntry<List<AniListEntry>>>()
        private val searchCache = ConcurrentHashMap<String, CacheEntry<List<AniListEntry>>>()
        private val byIdCache = ConcurrentHashMap<String, AniListEntry>()

        private val gqlClient: OkHttpClient by lazy {
            okHttpClient.newBuilder()
                .callTimeout(10, TimeUnit.SECONDS)
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .build()
        }

        fun fetchCatalog(
            mediaType: String, // "ANIME" or "MANGA"
            page: Int,
            sort: String = "TRENDING_DESC",
            formatFilter: String? = null
        ): List<AniListEntry> {
            val key = "$mediaType:$page:$sort:${formatFilter.orEmpty()}"
            val now = System.currentTimeMillis()
            catalogCache[key]?.takeIf { it.expiresAtMs > now }?.let { return it.value }

            val formatClause = if (!formatFilter.isNullOrBlank()) ", format: $formatFilter" else ""
            val query = """
                query (${'$'}page: Int, ${'$'}perPage: Int) {
                  Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                    media(type: $mediaType, sort: [$sort], isAdult: false$formatClause) {
                      id
                      idMal
                      format
                      status
                      episodes
                      chapters
                      seasonYear
                      startDate { year month day }
                      averageScore
                      genres
                      description(asHtml: false)
                      bannerImage
                      coverImage { extraLarge large }
                      title { romaji english native }
                      synonyms
                    }
                  }
                }
            """.trimIndent()
            val variables = JSONObject().put("page", page.coerceAtLeast(1)).put("perPage", 20)
            val entries = executePageQuery(query, variables, mediaType)
            if (entries.isNotEmpty()) {
                catalogCache[key] = CacheEntry(entries, now + TTL_MS)
                entries.forEach { byIdCache["$mediaType:${it.id}"] = it }
            }
            return entries
        }

        fun search(queryText: String, mediaType: String, perPage: Int = 10): List<AniListEntry> {
            val trimmed = queryText.trim()
            if (trimmed.isBlank()) return emptyList()
            val key = "$mediaType:${trimmed.lowercase(Locale.ROOT)}:$perPage"
            val now = System.currentTimeMillis()
            searchCache[key]?.takeIf { it.expiresAtMs > now }?.let { return it.value }

            val query = """
                query (${'$'}search: String, ${'$'}perPage: Int) {
                  Page(page: 1, perPage: ${'$'}perPage) {
                    media(type: $mediaType, search: ${'$'}search, sort: [SEARCH_MATCH, POPULARITY_DESC], isAdult: false) {
                      id
                      idMal
                      format
                      status
                      episodes
                      chapters
                      seasonYear
                      startDate { year month day }
                      averageScore
                      genres
                      description(asHtml: false)
                      bannerImage
                      coverImage { extraLarge large }
                      title { romaji english native }
                      synonyms
                    }
                  }
                }
            """.trimIndent()
            val variables = JSONObject().put("search", trimmed).put("perPage", perPage)
            val entries = executePageQuery(query, variables, mediaType)
            if (entries.isNotEmpty()) {
                searchCache[key] = CacheEntry(entries, now + TTL_MS)
                entries.forEach { byIdCache["$mediaType:${it.id}"] = it }
            }
            return entries
        }

        fun getById(id: Int, mediaType: String): AniListEntry? {
            if (id <= 0) return null
            byIdCache["$mediaType:$id"]?.let { return it }
            val query = """
                query (${'$'}id: Int) {
                  Media(id: ${'$'}id, type: $mediaType) {
                    id
                    idMal
                    format
                    status
                    episodes
                    chapters
                    seasonYear
                    startDate { year month day }
                    averageScore
                    genres
                    description(asHtml: false)
                    bannerImage
                    coverImage { extraLarge large }
                    title { romaji english native }
                    synonyms
                  }
                }
            """.trimIndent()
            val body = JSONObject()
                .put("query", query)
                .put("variables", JSONObject().put("id", id))
                .toString()
            val root = postGraphQl(body) ?: return null
            val mediaObj = root.optJSONObject("data")?.optJSONObject("Media") ?: return null
            val parsed = parseMediaObject(mediaObj) ?: return null
            byIdCache["$mediaType:${parsed.id}"] = parsed
            return parsed
        }

        private fun executePageQuery(query: String, variables: JSONObject, mediaType: String): List<AniListEntry> {
            val body = JSONObject()
                .put("query", query)
                .put("variables", variables)
                .toString()
            val root = postGraphQl(body) ?: return emptyList()
            val arr = root.optJSONObject("data")
                ?.optJSONObject("Page")
                ?.optJSONArray("media")
                ?: return emptyList()
            return (0 until arr.length()).mapNotNull { idx ->
                arr.optJSONObject(idx)?.let(::parseMediaObject)
            }
        }

        private fun postGraphQl(jsonBody: String): JSONObject? = runCatching {
            val req = Request.Builder()
                .url(ANILIST_GQL_URL)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("User-Agent", "Kestrel/1.0")
                .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            gqlClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val text = resp.body?.string().orEmpty()
                if (text.isBlank()) null else JSONObject(text)
            }
        }.getOrNull()

        private fun parseMediaObject(obj: JSONObject): AniListEntry? {
            val id = obj.optInt("id", 0)
            if (id <= 0) return null
            val titleObj = obj.optJSONObject("title")
            val romaji = cleanHtmlText(titleObj?.optString("romaji").orEmpty())
            val english = cleanHtmlText(titleObj?.optString("english").orEmpty()).takeIf { it.isNotBlank() }
            val nativeTitle = cleanHtmlText(titleObj?.optString("native").orEmpty()).takeIf { it.isNotBlank() }
            if (romaji.isBlank() && english.isNullOrBlank() && nativeTitle.isNullOrBlank()) return null

            val synArr = obj.optJSONArray("synonyms") ?: JSONArray()
            val synonyms = (0 until synArr.length())
                .mapNotNull { cleanHtmlText(synArr.optString(it)).takeIf { s -> s.isNotBlank() } }
            val genreArr = obj.optJSONArray("genres") ?: JSONArray()
            val genres = (0 until genreArr.length())
                .mapNotNull { genreArr.optString(it).takeIf { s -> s.isNotBlank() } }

            val startDate = obj.optJSONObject("startDate")
            val year = obj.optInt("seasonYear", 0).takeIf { it > 0 }
                ?: startDate?.optInt("year", 0)?.takeIf { it > 0 }
            val startMonth = startDate?.optInt("month", 0)?.takeIf { it > 0 }
            val startDay = startDate?.optInt("day", 0)?.takeIf { it > 0 }

            val coverObj = obj.optJSONObject("coverImage")
            val poster = coverObj?.optString("extraLarge")?.takeIf { it.isNotBlank() && it != "null" }
                ?: coverObj?.optString("large")?.takeIf { it.isNotBlank() && it != "null" }
            val banner = obj.optString("bannerImage").takeIf { it.isNotBlank() && it != "null" }
            val desc = obj.optString("description")
                .takeIf { it.isNotBlank() && it != "null" }
                ?.let(::cleanHtmlText)
                ?.takeIf { it.isNotBlank() }
            val score = obj.optInt("averageScore", 0).takeIf { it > 0 }?.let { it / 10.0 }

            return AniListEntry(
                id = id,
                idMal = obj.optInt("idMal", 0).takeIf { it > 0 },
                romajiTitle = romaji.ifBlank { english ?: nativeTitle.orEmpty() },
                englishTitle = english,
                nativeTitle = nativeTitle,
                synonyms = synonyms,
                format = obj.optString("format").ifBlank { "TV" },
                status = obj.optString("status").takeIf { it.isNotBlank() && it != "null" },
                episodes = obj.optInt("episodes", 0).takeIf { it > 0 },
                chapters = obj.optInt("chapters", 0).takeIf { it > 0 },
                year = year,
                startMonth = startMonth,
                startDay = startDay,
                posterUrl = poster,
                backdropUrl = banner,
                description = desc,
                genres = genres,
                rating = score
            )
        }

        companion object {
            private const val ANILIST_GQL_URL = "https://graphql.anilist.co"
            private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
            private const val TTL_MS = 15 * 60 * 1000L
        }
    }

    // -------------------------------------------------------------------------
    // Video / Anime / Movie / Torrent / Custom-Source Adapter
    // -------------------------------------------------------------------------

    private class SeanimeVideoAdapter(
        private val plugin: PluginMetadata,
        private val scriptCode: String,
        private val jsEngine: NuvioJsEngine,
        private val aniList: AniListMetadataClient,
        private val ioDispatcher: CoroutineDispatcher
    ) : SourceProvider {
        override val providerId: String = "seanime:${plugin.internalName}"
        override val pluginId: String = plugin.id
        override val name: String = plugin.displayName
        override val language: String = plugin.language
        override val repoType: RepoType = RepoType.SEANIME
        override val supportedTypes: Set<MediaType> = setOf(MediaType.ANIME, MediaType.MOVIE, MediaType.TV_SERIES)
        override val hasCatalog: Boolean = true
        override val iconUrl: String? = plugin.iconUrl

        private data class CachedVideoItem(
            val title: String,
            val posterUrl: String?,
            val backdropUrl: String?,
            val plot: String?,
            val year: Int?,
            val rating: Double?,
            val genres: List<String>,
            val type: MediaType,
            val aniList: AniListEntry? = null
        )

        private val itemCache = ConcurrentHashMap<String, CachedVideoItem>()

        fun clearCaches() {
            itemCache.clear()
        }

        override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> = withContext(ioDispatcher) {
            runCatching {
                val rows = mutableListOf<CatalogRow>()

                // 1. Call native Seanime catalog methods (`listAnime`, `getLatest`, `getPopular`, `getTrending`) directly on this provider.
                val nativeItems = fetchNativeCatalogFromProvider(page)
                if (nativeItems.isNotEmpty()) {
                    rows.add(
                        CatalogRow(
                            id = "${providerId}_native_$page",
                            providerId = providerId,
                            providerName = name,
                            title = "Catalog on $name",
                            items = nativeItems,
                            hasNextPage = nativeItems.size >= 15
                        )
                    )
                }

                if (rows.isNotEmpty()) return@runCatching rows

                // 2. For OnlineStreaming / Torrent providers without a listAnime/getPopular method,
                //    query the provider's own `search()` directly with real discovery seeds.
                //    NEVER fabricate fake AniList catalogs!
                val seedQueries = if (page <= 1) {
                    listOf("a", "e", "one", "naruto", "solo")
                } else {
                    listOf("o", "the", "dragon", "bleach")
                }
                val collected = LinkedHashMap<String, MediaSummary>()
                for (q in seedQueries) {
                    val found = search(q, page).getOrDefault(emptyList())
                    for (item in found) {
                        collected.putIfAbsent(item.url, item)
                    }
                    if (collected.size >= 18) break
                }
                if (collected.isNotEmpty()) {
                    rows.add(
                        CatalogRow(
                            id = "${providerId}_featured_$page",
                            providerId = providerId,
                            providerName = name,
                            title = "Catalog on $name",
                            items = collected.values.toList(),
                            hasNextPage = page < 3 && collected.size >= 8
                        )
                    )
                }
                rows
            }
        }

        private fun aniListEntryToSummary(entry: AniListEntry): MediaSummary {
            val url = "$ANILIST_VIDEO_PREFIX${entry.id}"
            itemCache[url] = CachedVideoItem(
                title = entry.displayTitle,
                posterUrl = entry.posterUrl,
                backdropUrl = entry.backdropUrl,
                plot = entry.description,
                year = entry.year,
                rating = entry.rating,
                genres = entry.genres,
                type = entry.toMediaType(),
                aniList = entry
            )
            return MediaSummary(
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
        }

        private suspend fun fetchNativeCatalogFromProvider(page: Int): List<MediaSummary> {
            val call = """
                (async function() {
                  try {
                    var p = __createSeanimeProvider();
                    var res = [];
                    if (typeof p.listAnime === 'function') {
                      var la = await __withTimeout(Promise.resolve(p.listAnime('', $page, 20)), 20000);
                      res = (la && Array.isArray(la.media)) ? la.media : (Array.isArray(la) ? la : []);
                    } else if (typeof p.getLatest === 'function' && $page <= 1) {
                      var gl = await __withTimeout(Promise.resolve(p.getLatest()), 20000);
                      res = Array.isArray(gl) ? gl : [];
                    } else if (typeof p.getPopular === 'function') {
                      var gp = await __withTimeout(Promise.resolve(p.getPopular($page)), 20000);
                      res = Array.isArray(gp) ? gp : (gp && Array.isArray(gp.results) ? gp.results : []);
                    }
                    __nuvioResult({ items: Array.isArray(res) ? res : [] });
                  } catch (e) {
                    __nuvioResult({ items: [], error: String((e && e.message) || e) });
                  }
                })();
            """.trimIndent()
            val obj = runCatching {
                jsEngine.evaluateCustomScript(
                    pluginId = plugin.id,
                    scraperId = plugin.internalName,
                    setupScript = buildSeanimeHostSetup(),
                    scriptCode = scriptCode,
                    callScript = call,
                    timeoutMs = 25_000L
                )
            }.getOrNull() ?: return emptyList()
            val rawArr = obj.optJSONArray("items") ?: JSONArray()
            if (rawArr.length() == 0) return emptyList()
            val parsed = parseVideoItems(rawArr, aniListHints = emptyList())
            return enrichMissingPosters(parsed, maxLookups = 6)
        }

        override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> = withContext(ioDispatcher) {
            runCatching {
                val trimmed = query.trim()
                if (trimmed.isBlank()) return@runCatching emptyList()

                // Fetch AniList matches first so we pass authentic `opts.media` (with real AniList ID,
                // idMal, romajiTitle, englishTitle, synonyms, format, startDate) into the Seanime script!
                val aniMatches = aniList.search(trimmed, mediaType = "ANIME", perPage = 10)
                val primaryMedia = aniMatches.firstOrNull()
                val mediaJsonStr = primaryMedia?.toSeanimeMediaJson()?.toString() ?: JSONObject().apply {
                    put("id", 0)
                    put("romajiTitle", trimmed)
                    put("englishTitle", trimmed)
                    put("synonyms", JSONArray())
                    put("isAdult", false)
                    put("format", "TV")
                    put("episodeCount", 0)
                    put("startDate", JSONObject())
                }.toString()

                val altQueries = buildList {
                    add(trimmed)
                    primaryMedia?.englishTitle?.let(::add)
                    primaryMedia?.romajiTitle?.let(::add)
                }.distinctBy { it.lowercase(Locale.ROOT) }.take(3)

                val altQueriesJson = JSONArray(altQueries).toString()
                val qJson = JSONObject.quote(trimmed)
                val call = """
                    (async function() {
                      try {
                        var p = __createSeanimeProvider();
                        var mediaObj = $mediaJsonStr;
                        var queries = $altQueriesJson;
                        var res = [];
                        var lastErr = '';
                        if (typeof p.listAnime === 'function') {
                          try {
                            var la = await __withTimeout(Promise.resolve(p.listAnime($qJson, $page, 20)), 22000);
                            res = (la && Array.isArray(la.media)) ? la.media : (Array.isArray(la) ? la : []);
                          } catch (e0) { lastErr = String((e0 && e0.message) || e0); }
                        }
                        if ((!res || !res.length) && typeof p.search === 'function') {
                          for (var qi = 0; qi < queries.length && (!res || !res.length); qi++) {
                            var qStr = queries[qi];
                            try {
                              var r1 = await __withTimeout(Promise.resolve(p.search({ query: qStr, dub: false, media: mediaObj })), 22000);
                              if (!Array.isArray(r1) && r1 && Array.isArray(r1.results)) r1 = r1.results;
                              if (Array.isArray(r1) && r1.length) { res = r1; break; }
                            } catch (e1) {
                              lastErr = String((e1 && e1.message) || e1);
                              try {
                                var r2 = await __withTimeout(Promise.resolve(p.search(qStr)), 22000);
                                if (!Array.isArray(r2) && r2 && Array.isArray(r2.results)) r2 = r2.results;
                                if (Array.isArray(r2) && r2.length) { res = r2; break; }
                              } catch (e2) {
                                lastErr = String((e2 && e2.message) || e2);
                              }
                            }
                          }
                          if ((!res || !res.length)) {
                            try {
                              var rDub = await __withTimeout(Promise.resolve(p.search({ query: queries[0], dub: true, media: mediaObj })), 18000);
                              if (!Array.isArray(rDub) && rDub && Array.isArray(rDub.results)) rDub = rDub.results;
                              if (Array.isArray(rDub) && rDub.length) res = rDub;
                            } catch (_) {}
                          }
                        }
                        if ((!res || !res.length) && typeof p.smartSearch === 'function') {
                          try {
                            var sr = await __withTimeout(Promise.resolve(p.smartSearch({
                              query: queries[0],
                              media: mediaObj,
                              episodeNumber: 1,
                              batch: false,
                              anIDB: false
                            })), 22000);
                            if (Array.isArray(sr) && sr.length) res = sr;
                          } catch (e3) { lastErr = String((e3 && e3.message) || e3); }
                        }
                        if (!Array.isArray(res) && res && Array.isArray(res.results)) {
                          res = res.results;
                        }
                        __nuvioResult({ items: Array.isArray(res) ? res : [], error: lastErr });
                      } catch (e) {
                        __nuvioResult({ items: [], error: String((e && e.message) || e) });
                      }
                    })();
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = plugin.id,
                    scraperId = plugin.internalName,
                    setupScript = buildSeanimeHostSetup(),
                    scriptCode = scriptCode,
                    callScript = call,
                    timeoutMs = 30_000L
                )
                val items = parseVideoItems(obj.optJSONArray("items") ?: JSONArray(), aniMatches)
                if (items.isEmpty()) {
                    val err = obj.optString("error")
                    if (err.isNotBlank()) error(err)
                }
                items
            }
        }

        private fun parseVideoItems(arr: JSONArray, aniListHints: List<AniListEntry>): List<MediaSummary> {
            return (0 until arr.length()).mapNotNull { idx ->
                val it = arr.optJSONObject(idx) ?: return@mapNotNull null

                // Handle Seanime Custom Source `AL_BaseAnime` items (`title: { english, romaji }`, `coverImage: { large }`)
                val titleObj = it.optJSONObject("title")
                val rawTitle = if (titleObj != null) {
                    titleObj.optString("english")
                        .ifBlank { titleObj.optString("romaji") }
                        .ifBlank { titleObj.optString("userPreferred") }
                        .ifBlank { titleObj.optString("native") }
                } else {
                    it.optString("title").ifBlank { it.optString("name") }
                }
                val title = cleanHtmlText(rawTitle)
                if (title.isBlank()) return@mapNotNull null

                // Detect Seanime anime-torrent-provider result
                val isTorrent = it.has("magnetLink") || it.has("infoHash") || it.has("downloadUrl") || it.has("seeders")
                val itemUrl = if (isTorrent) {
                    "torrent::$it"
                } else {
                    it.optString("id").ifBlank { it.optString("url") }
                }
                if (itemUrl.isBlank()) return@mapNotNull null

                val coverObj = it.optJSONObject("coverImage")
                val nativePoster = (coverObj?.optString("extraLarge")
                    ?.takeIf { s -> s.isNotBlank() && s != "null" }
                    ?: coverObj?.optString("large")?.takeIf { s -> s.isNotBlank() && s != "null" }
                    ?: it.optString("image").ifBlank { it.optString("poster") }.ifBlank { it.optString("cover") })
                    .takeIf { s -> s.isNotBlank() && s != "null" }
                val nativeBanner = it.optString("bannerImage").takeIf { s -> s.isNotBlank() && s != "null" }
                val nativeDesc = it.optString("description")
                    .takeIf { s -> s.isNotBlank() && s != "null" }
                    ?.let(::cleanHtmlText)
                val nativeYear = it.optInt("seasonYear", 0).takeIf { y -> y > 0 }
                    ?: it.optInt("year", 0).takeIf { y -> y > 0 }
                val nativeFormat = it.optString("format").uppercase(Locale.ROOT)

                val matchedAni = if (nativePoster == null || nativeDesc == null) {
                    pickBestAniListMatch(title, aniListHints)
                } else null
                val poster = nativePoster ?: matchedAni?.posterUrl
                val backdrop = nativeBanner ?: matchedAni?.backdropUrl
                val year = nativeYear ?: matchedAni?.year
                val rating = it.optInt("averageScore", 0).takeIf { s -> s > 0 }?.let { s -> s / 10.0 }
                    ?: matchedAni?.rating
                val genresArr = it.optJSONArray("genres")
                val nativeGenres = if (genresArr != null) {
                    (0 until genresArr.length()).mapNotNull { gIdx ->
                        genresArr.optString(gIdx).takeIf { g -> g.isNotBlank() }
                    }
                } else emptyList()
                val genres = nativeGenres.ifEmpty { matchedAni?.genres ?: emptyList() }
                val mediaType = when {
                    nativeFormat == "MOVIE" -> MediaType.MOVIE
                    matchedAni != null -> matchedAni.toMediaType()
                    else -> MediaType.ANIME
                }

                itemCache[itemUrl] = CachedVideoItem(
                    title = title,
                    posterUrl = poster,
                    backdropUrl = backdrop,
                    plot = nativeDesc ?: matchedAni?.description,
                    year = year,
                    rating = rating,
                    genres = genres,
                    type = mediaType,
                    aniList = matchedAni
                )

                MediaSummary(
                    id = "${providerId}:${itemUrl.hashCode()}",
                    providerId = providerId,
                    providerName = name,
                    title = title,
                    url = itemUrl,
                    type = mediaType,
                    posterUrl = poster,
                    backdropUrl = backdrop,
                    year = year,
                    rating = rating,
                    genres = genres
                )
            }
        }

        private fun enrichMissingPosters(items: List<MediaSummary>, maxLookups: Int): List<MediaSummary> {
            var lookups = 0
            return items.map { item ->
                if (!item.posterUrl.isNullOrBlank() || lookups >= maxLookups) return@map item
                val cleanQuery = stripReleaseTags(item.title)
                if (cleanQuery.length < 2) return@map item
                lookups++
                val match = aniList.search(cleanQuery, mediaType = "ANIME", perPage = 3).firstOrNull()
                    ?: return@map item
                val enriched = item.copy(
                    posterUrl = match.posterUrl,
                    backdropUrl = item.backdropUrl ?: match.backdropUrl,
                    year = item.year ?: match.year,
                    rating = item.rating ?: match.rating,
                    genres = item.genres.ifEmpty { match.genres },
                    type = match.toMediaType()
                )
                itemCache[item.url] = CachedVideoItem(
                    title = item.title,
                    posterUrl = enriched.posterUrl,
                    backdropUrl = enriched.backdropUrl,
                    plot = match.description,
                    year = enriched.year,
                    rating = enriched.rating,
                    genres = enriched.genres,
                    type = enriched.type,
                    aniList = match
                )
                enriched
            }
        }

        override suspend fun load(url: String): Result<MediaDetails> = withContext(ioDispatcher) {
            runCatching {
                // 1. Direct torrent item from an anime-torrent-provider
                if (url.startsWith("torrent::")) {
                    val rawJson = url.removePrefix("torrent::")
                    val t = runCatching { JSONObject(rawJson) }.getOrElse { JSONObject() }
                    val cached = itemCache[url]
                    val title = cleanHtmlText(
                        cached?.title
                            ?: t.optString("name").ifBlank { t.optString("title") }.ifBlank { name }
                    )
                    val ani = cached?.aniList
                        ?: aniList.search(stripReleaseTags(title), mediaType = "ANIME", perPage = 3).firstOrNull()
                    val size = t.optString("formattedSize")
                    val seeders = t.optInt("seeders", -1)
                    val releaseGroup = t.optString("releaseGroup")
                    val torrentMeta = buildString {
                        if (size.isNotBlank()) append("Size: $size")
                        if (seeders >= 0) {
                            if (isNotEmpty()) append(" • ")
                            append("Seeders: $seeders")
                        }
                        if (releaseGroup.isNotBlank()) {
                            if (isNotEmpty()) append(" • ")
                            append(releaseGroup)
                        }
                    }
                    val plot = buildString {
                        if (torrentMeta.isNotBlank()) append(torrentMeta)
                        if (!ani?.description.isNullOrBlank()) {
                            if (isNotEmpty()) append("\n\n")
                            append(ani?.description)
                        }
                    }.ifBlank { "Torrent release via $name" }
                    return@runCatching MediaDetails(
                        id = "${providerId}:${url.hashCode()}",
                        providerId = providerId,
                        providerName = name,
                        title = title,
                        url = url,
                        type = ani?.toMediaType() ?: MediaType.ANIME,
                        plot = plot,
                        posterUrl = cached?.posterUrl ?: ani?.posterUrl,
                        backdropUrl = cached?.backdropUrl ?: ani?.backdropUrl,
                        year = cached?.year ?: ani?.year,
                        rating = cached?.rating ?: ani?.rating,
                        tags = cached?.genres?.ifEmpty { ani?.genres.orEmpty() } ?: ani?.genres.orEmpty(),
                        playDataUrl = url
                    )
                }

                // 2. AniList-backed catalog item (`seanime-al://<id>`): resolve show ID on this provider
                //    using the authentic Seanime `search(opts)` -> bestMatch -> `findEpisodes(id)` flow!
                if (url.startsWith(ANILIST_VIDEO_PREFIX)) {
                    val alId = url.removePrefix(ANILIST_VIDEO_PREFIX).toIntOrNull()
                        ?: error("Invalid Seanime AniList identifier")
                    val entry = itemCache[url]?.aniList ?: aniList.getById(alId, "ANIME")
                        ?: error("Could not load AniList metadata for #$alId")
                    return@runCatching loadFromAniListEntry(url, entry)
                }

                // 3. Direct provider show ID/URL (from direct provider search):
                //    preserve full cached metadata (never fall back to raw URL slug like `pxx27`!)
                //    and enrich via AniList if needed.
                val cached = itemCache[url]
                val resolvedTitle = cached?.title?.takeIf { it.isNotBlank() }
                    ?: humanizeProviderSlug(url).ifBlank { name }
                val aniMeta = cached?.aniList ?: run {
                    if (resolvedTitle != name && resolvedTitle.length >= 2) {
                        aniList.search(stripReleaseTags(resolvedTitle), mediaType = "ANIME", perPage = 3)
                            .let { pickBestAniListMatch(resolvedTitle, it) }
                    } else null
                }

                val urlJson = JSONObject.quote(url)
                val call = """
                    (async function() {
                      try {
                        var p = __createSeanimeProvider();
                        var eps = [];
                        if (typeof p.findEpisodes === 'function') {
                          eps = await __withTimeout(Promise.resolve(p.findEpisodes($urlJson)), 22000);
                        }
                        var settings = (typeof p.getSettings === 'function') ? p.getSettings() : {};
                        __nuvioResult({
                          episodes: Array.isArray(eps) ? eps : [],
                          servers: (settings && Array.isArray(settings.episodeServers)) ? settings.episodeServers : []
                        });
                      } catch (e) {
                        __nuvioResult({ episodes: [], servers: [], error: String((e && e.message) || e) });
                      }
                    })();
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = plugin.id,
                    scraperId = plugin.internalName,
                    setupScript = buildSeanimeHostSetup(),
                    scriptCode = scriptCode,
                    callScript = call,
                    timeoutMs = 28_000L
                )
                val fallbackThumb = cached?.backdropUrl ?: aniMeta?.backdropUrl ?: cached?.posterUrl ?: aniMeta?.posterUrl
                val episodes = parseEpisodesArray(
                    epsArr = obj.optJSONArray("episodes") ?: JSONArray(),
                    serversArr = obj.optJSONArray("servers") ?: JSONArray(),
                    fallbackPoster = fallbackThumb
                )
                val finalPoster = cached?.posterUrl ?: aniMeta?.posterUrl
                val finalBackdrop = cached?.backdropUrl ?: aniMeta?.backdropUrl ?: finalPoster
                MediaDetails(
                    id = "${providerId}:$url",
                    providerId = providerId,
                    providerName = name,
                    title = resolvedTitle,
                    url = url,
                    type = cached?.type ?: aniMeta?.toMediaType() ?: MediaType.ANIME,
                    plot = cached?.plot ?: aniMeta?.description,
                    posterUrl = finalPoster,
                    backdropUrl = finalBackdrop,
                    year = cached?.year ?: aniMeta?.year,
                    rating = cached?.rating ?: aniMeta?.rating,
                    tags = cached?.genres?.ifEmpty { aniMeta?.genres.orEmpty() } ?: aniMeta?.genres.orEmpty(),
                    showStatus = aniMeta?.status,
                    episodes = episodes
                )
            }
        }

        private suspend fun loadFromAniListEntry(url: String, entry: AniListEntry): MediaDetails {
            val mediaJson = entry.toSeanimeMediaJson().toString()
            val queriesJson = JSONArray(entry.searchQueries).toString()
            val call = """
                (async function() {
                  try {
                    var p = __createSeanimeProvider();
                    var mediaObj = $mediaJson;
                    var queries = $queriesJson;
                    var settings = (typeof p.getSettings === 'function') ? p.getSettings() : {};
                    var servers = (settings && Array.isArray(settings.episodeServers)) ? settings.episodeServers : [];

                    // Path A: OnlineStream provider (`search` -> best match -> `findEpisodes`)
                    if (typeof p.findEpisodes === 'function') {
                      var candidates = [];
                      for (var qi = 0; qi < queries.length && candidates.length === 0; qi++) {
                        var q = queries[qi];
                        var dubModes = [false, true];
                        for (var di = 0; di < dubModes.length && candidates.length === 0; di++) {
                          try {
                            var r = await __withTimeout(Promise.resolve(p.search({ query: q, dub: dubModes[di], media: mediaObj })), 18000);
                            if (!Array.isArray(r) && r && Array.isArray(r.results)) r = r.results;
                            if (Array.isArray(r) && r.length) candidates = r;
                          } catch (_) {
                            if (di === 0) {
                              try {
                                var rStr = await __withTimeout(Promise.resolve(p.search(q)), 18000);
                                if (!Array.isArray(rStr) && rStr && Array.isArray(rStr.results)) rStr = rStr.results;
                                if (Array.isArray(rStr) && rStr.length) candidates = rStr;
                              } catch (__) {}
                            }
                          }
                        }
                      }
                      if (candidates.length === 0) {
                        __nuvioResult({ kind: 'stream', episodes: [], servers: servers, error: 'Title not found on this provider' });
                        return;
                      }
                      var titles = candidates.map(function(c) { return String((c && (c.title || c.name)) || ''); });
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
                      var chosen = candidates[bestIdx] || candidates[0];
                      var chosenId = String(chosen.id || chosen.url || '');
                      var eps = [];
                      if (chosenId) {
                        eps = await __withTimeout(Promise.resolve(p.findEpisodes(chosenId)), 20000);
                      }
                      __nuvioResult({
                        kind: 'stream',
                        matchedTitle: chosen.title || chosen.name || '',
                        episodes: Array.isArray(eps) ? eps : [],
                        servers: servers
                      });
                      return;
                    }

                    // Path B: Anime Torrent provider (`smartSearch` / `search`)
                    var torrents = [];
                    if (typeof p.smartSearch === 'function') {
                      try {
                        var sr = await __withTimeout(Promise.resolve(p.smartSearch({
                          query: queries[0] || mediaObj.romajiTitle || '',
                          media: mediaObj,
                          episodeNumber: 1,
                          batch: false,
                          anIDB: false
                        })), 20000);
                        if (Array.isArray(sr) && sr.length) torrents = sr;
                      } catch (_) {}
                    }
                    if (torrents.length === 0 && typeof p.search === 'function') {
                      for (var tqi = 0; tqi < queries.length && torrents.length === 0; tqi++) {
                        try {
                          var tr = await __withTimeout(Promise.resolve(p.search({ query: queries[tqi], media: mediaObj })), 20000);
                          if (Array.isArray(tr) && tr.length) torrents = tr;
                        } catch (_) {}
                      }
                    }
                    __nuvioResult({ kind: 'torrent', torrents: torrents, servers: servers });
                  } catch (e) {
                    __nuvioResult({ kind: 'stream', episodes: [], torrents: [], servers: [], error: String((e && e.message) || e) });
                  }
                })();
            """.trimIndent()

            val obj = jsEngine.evaluateCustomScript(
                pluginId = plugin.id,
                scraperId = plugin.internalName,
                setupScript = buildSeanimeHostSetup(),
                scriptCode = scriptCode,
                callScript = call,
                timeoutMs = 30_000L
            )

            val fallbackThumb = entry.backdropUrl ?: entry.posterUrl
            val episodes = if (obj.optString("kind") == "torrent") {
                val tArr = obj.optJSONArray("torrents") ?: JSONArray()
                (0 until tArr.length()).mapNotNull { idx ->
                    val t = tArr.optJSONObject(idx) ?: return@mapNotNull null
                    val tName = cleanHtmlText(t.optString("name").ifBlank { t.optString("title") })
                    if (tName.isBlank()) return@mapNotNull null
                    val size = t.optString("formattedSize")
                    val seeders = t.optInt("seeders", 0)
                    val desc = buildString {
                        if (size.isNotBlank()) append(size)
                        if (seeders > 0) {
                            if (isNotEmpty()) append(" • ")
                            append("${seeders}S")
                        }
                    }.takeIf { it.isNotBlank() }
                    Episode(
                        id = "${providerId}:tor:${entry.id}:$idx",
                        name = tName,
                        season = 1,
                        episodeNumber = idx + 1,
                        dataUrl = "torrent::$t",
                        posterUrl = fallbackThumb,
                        description = desc
                    )
                }
            } else {
                parseEpisodesArray(
                    epsArr = obj.optJSONArray("episodes") ?: JSONArray(),
                    serversArr = obj.optJSONArray("servers") ?: JSONArray(),
                    fallbackPoster = fallbackThumb
                )
            }

            return MediaDetails(
                id = "${providerId}:al:${entry.id}",
                providerId = providerId,
                providerName = name,
                title = entry.displayTitle,
                url = url,
                type = entry.toMediaType(),
                plot = entry.description,
                posterUrl = entry.posterUrl,
                backdropUrl = entry.backdropUrl ?: entry.posterUrl,
                year = entry.year,
                rating = entry.rating,
                tags = entry.genres,
                showStatus = entry.status,
                episodes = episodes
            )
        }

        private fun parseEpisodesArray(
            epsArr: JSONArray,
            serversArr: JSONArray,
            fallbackPoster: String?
        ): List<Episode> {
            val serverList = (0 until serversArr.length())
                .mapNotNull { serversArr.optString(it).takeIf { s -> s.isNotBlank() } }
            return (0 until epsArr.length()).mapNotNull { idx ->
                val ep = epsArr.optJSONObject(idx) ?: return@mapNotNull null
                val epId = ep.optString("id").ifBlank { ep.optString("url") }
                if (epId.isBlank()) return@mapNotNull null
                val epNum = ep.optInt("number", idx + 1)
                val epTitle = cleanHtmlText(ep.optString("title")).ifBlank { "Episode $epNum" }
                val epPoster = ep.optString("image")
                    .ifBlank { ep.optString("thumbnail") }
                    .takeIf { it.isNotBlank() && it != "null" }
                    ?: fallbackPoster
                val epPayload = JSONObject()
                    .put("episode", ep)
                    .put("servers", JSONArray(serverList))
                    .toString()
                Episode(
                    id = "${providerId}:ep:$epId",
                    name = epTitle,
                    episodeNumber = epNum,
                    season = 1,
                    dataUrl = epPayload,
                    posterUrl = epPoster
                )
            }
        }

        override suspend fun getLinks(data: String): Result<ResolvedLinks> = withContext(ioDispatcher) {
            runCatching {
                // Torrent resolution path for Seanime anime-torrent-provider
                if (data.startsWith("torrent::")) {
                    val rawJson = data.removePrefix("torrent::")
                    val call = """
                        (async function() {
                          try {
                            var p = __createSeanimeProvider();
                            var torrent = $rawJson;
                            var magnet = torrent.magnetLink || '';
                            if (!magnet && typeof p.getTorrentMagnetLink === 'function') {
                              try { magnet = (await __withTimeout(Promise.resolve(p.getTorrentMagnetLink(torrent)), 15000)) || ''; } catch (_) {}
                            }
                            var hash = torrent.infoHash || '';
                            if (!hash && typeof p.getTorrentInfoHash === 'function') {
                              try { hash = (await __withTimeout(Promise.resolve(p.getTorrentInfoHash(torrent)), 15000)) || ''; } catch (_) {}
                            }
                            if (!magnet && hash) {
                              magnet = 'magnet:?xt=urn:btih:' + hash + '&dn=' + encodeURIComponent(torrent.name || '');
                            }
                            __nuvioResult({
                              magnet: magnet,
                              downloadUrl: torrent.downloadUrl || '',
                              name: torrent.name || '',
                              size: torrent.formattedSize || '',
                              seeders: torrent.seeders || 0
                            });
                          } catch (e) {
                            __nuvioResult({ error: String((e && e.message) || e) });
                          }
                        })();
                    """.trimIndent()
                    val res = jsEngine.evaluateCustomScript(
                        pluginId = plugin.id,
                        scraperId = plugin.internalName,
                        setupScript = buildSeanimeHostSetup(),
                        scriptCode = scriptCode,
                        callScript = call,
                        timeoutMs = 25_000L
                    )
                    val streams = mutableListOf<StreamSource>()
                    val magnet = res.optString("magnet")
                    val dlUrl = res.optString("downloadUrl")
                    val label = buildString {
                        append(res.optString("size").ifBlank { "Torrent" })
                        val seeders = res.optInt("seeders", 0)
                        if (seeders > 0) append(" • ${seeders}S")
                    }
                    if (magnet.isNotBlank()) {
                        streams.add(
                            StreamSource(
                                id = "${providerId}_magnet",
                                providerId = providerId,
                                providerName = name,
                                extractorName = name,
                                url = magnet,
                                qualityLabel = label,
                                qualityScore = 720,
                                format = StreamFormat.OTHER
                            )
                        )
                    }
                    if (dlUrl.isNotBlank()) {
                        streams.add(
                            StreamSource(
                                id = "${providerId}_torrent",
                                providerId = providerId,
                                providerName = name,
                                extractorName = "$name (.torrent)",
                                url = dlUrl,
                                qualityLabel = label,
                                qualityScore = 720,
                                format = StreamFormat.OTHER
                            )
                        )
                    }
                    return@runCatching ResolvedLinks(streams = streams)
                }

                // OnlineStream episode server resolution path
                val payload = runCatching { JSONObject(data) }.getOrElse {
                    JSONObject().put("episode", JSONObject().put("id", data).put("url", data))
                }
                val epJson = payload.optJSONObject("episode")?.toString()
                    ?: JSONObject().put("id", data).put("url", data).toString()
                val serversArr = payload.optJSONArray("servers") ?: JSONArray()
                val servers = (0 until serversArr.length())
                    .mapNotNull { serversArr.optString(it).takeIf { s -> s.isNotBlank() } }

                val call = """
                    (async function() {
                      try {
                        var p = __createSeanimeProvider();
                        var ep = $epJson;
                        var serverNames = ${JSONArray(servers)};
                        if (!serverNames || !serverNames.length) {
                          var st = (typeof p.getSettings === 'function') ? p.getSettings() : {};
                          if (st && Array.isArray(st.episodeServers)) serverNames = st.episodeServers.slice();
                        }
                        if (!serverNames || !serverNames.length) serverNames = ['default', ''];
                        var out = [];
                        for (var i = 0; i < serverNames.length; i++) {
                          try {
                            var srv = await __withTimeout(Promise.resolve(p.findEpisodeServer(ep, serverNames[i])), 14000);
                            if (srv && Array.isArray(srv.videoSources) && srv.videoSources.length > 0) {
                              out.push(srv);
                            }
                          } catch (_) {}
                        }
                        if (out.length === 0) {
                          var fallbacks = ['default', ''];
                          for (var fi = 0; fi < fallbacks.length && out.length === 0; fi++) {
                            try {
                              var defSrv = await __withTimeout(Promise.resolve(p.findEpisodeServer(ep, fallbacks[fi])), 14000);
                              if (defSrv && Array.isArray(defSrv.videoSources) && defSrv.videoSources.length > 0) {
                                out.push(defSrv);
                              }
                            } catch (_) {}
                          }
                        }
                        __nuvioResult({ servers: out });
                      } catch (e) {
                        __nuvioResult({ servers: [], error: String((e && e.message) || e) });
                      }
                    })();
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = plugin.id,
                    scraperId = plugin.internalName,
                    setupScript = buildSeanimeHostSetup(),
                    scriptCode = scriptCode,
                    callScript = call,
                    timeoutMs = 30_000L
                )
                val resolvedArr = obj.optJSONArray("servers") ?: JSONArray()
                val streams = mutableListOf<StreamSource>()
                val subtitles = mutableListOf<SubtitleTrack>()
                for (i in 0 until resolvedArr.length()) {
                    val srv = resolvedArr.optJSONObject(i) ?: continue
                    val srvName = srv.optString("server").ifBlank { name }
                    val commonHeaders = buildMap {
                        srv.optJSONObject("headers")?.let { h ->
                            h.keys().forEach { k -> put(k, h.optString(k)) }
                        }
                    }
                    val sources = srv.optJSONArray("videoSources") ?: JSONArray()
                    for (j in 0 until sources.length()) {
                        val vs = sources.optJSONObject(j) ?: continue
                        val streamUrl = vs.optString("url")
                            .ifBlank { vs.optString("file") }
                            .ifBlank { vs.optString("src") }
                        if (streamUrl.isBlank()) continue
                        val typeStr = vs.optString("type").lowercase(Locale.ROOT)
                        val fmt = when {
                            typeStr == "m3u8" || typeStr == "hls" || streamUrl.contains(".m3u8", true) -> StreamFormat.HLS
                            typeStr == "dash" || streamUrl.contains(".mpd", true) -> StreamFormat.DASH
                            typeStr == "mp4" || streamUrl.contains(".mp4", true) -> StreamFormat.MP4
                            else -> StreamFormat.OTHER
                        }
                        val qual = vs.optString("quality").ifBlank { "Auto" }
                        val qScore = Regex("(\\d{3,4})").find(qual)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                        val itemHeaders = buildMap {
                            putAll(commonHeaders)
                            vs.optJSONObject("headers")?.let { vh ->
                                vh.keys().forEach { k -> put(k, vh.optString(k)) }
                            }
                        }
                        val itemSubs = mutableListOf<SubtitleTrack>()
                        val subs = vs.optJSONArray("subtitles") ?: vs.optJSONArray("tracks") ?: JSONArray()
                        for (s in 0 until subs.length()) {
                            val sub = subs.optJSONObject(s) ?: continue
                            val subUrl = sub.optString("url").ifBlank { sub.optString("file") }
                            if (subUrl.isNotBlank()) {
                                val track = SubtitleTrack(
                                    url = subUrl,
                                    language = sub.optString("language").ifBlank { "en" },
                                    label = sub.optString("label")
                                        .ifBlank { sub.optString("language") }
                                        .ifBlank { "Subtitle" }
                                )
                                itemSubs.add(track)
                                subtitles.add(track)
                            }
                        }
                        streams.add(
                            StreamSource(
                                id = "${providerId}_${i}_$j",
                                providerId = providerId,
                                providerName = name,
                                extractorName = srvName,
                                url = streamUrl,
                                qualityLabel = qual,
                                qualityScore = qScore,
                                format = fmt,
                                headers = itemHeaders,
                                referer = itemHeaders["Referer"] ?: itemHeaders["referer"],
                                subtitles = itemSubs
                            )
                        )
                    }
                }
                ResolvedLinks(streams = streams, subtitles = subtitles)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Manga Adapter (Seanime `manga-provider`)
    // -------------------------------------------------------------------------

    private class SeanimeMangaAdapter(
        private val ext: MangaExtensionMetadata,
        private val scriptCode: String,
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
                setupScript = buildSeanimeHostSetup(),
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
                    setupScript = buildSeanimeHostSetup(),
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
                        val queries = entry?.searchQueries?.ifEmpty { listOf(manga.title) } ?: listOf(manga.title)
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
                            setupScript = buildSeanimeHostSetup(),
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
                        setupScript = buildSeanimeHostSetup(),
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
                        setupScript = buildSeanimeHostSetup(),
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

        internal fun cleanHtmlText(raw: String): String {
            if (raw.isBlank()) return ""
            return runCatching {
                Jsoup.parse(raw).text().replace(Regex("\\s+"), " ").trim()
            }.getOrElse { raw.trim() }
        }

        internal fun stripReleaseTags(title: String): String {
            return title
                .replace(Regex("\\[[^\\]]*]"), " ")
                .replace(Regex("\\([^)]*(?:1080p|720p|480p|WEBRip|BluRay|HEVC|x264|x265|AAC|FLAC|Sub|Dub|VOSTFR|VF)[^)]*\\)", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("\\b(?:S\\d{1,2}E\\d{1,3}|EP?\\s*\\d{1,4}|-\\s*\\d{1,4}\\b|1080p|720p|480p|4K|VOSTFR|MULTI|FRENCH|DUB|SUB)\\b", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("[._]+"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(80)
        }

        internal fun humanizeProviderSlug(url: String): String {
            val cleaned = url.substringBefore('?').substringBefore('#').trimEnd('/')
            val lastSeg = cleaned.substringAfterLast('/')
            if (lastSeg.isBlank()) return ""
            return lastSeg.replace('-', ' ').replace('_', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        internal fun pickBestAniListMatch(title: String, candidates: List<AniListEntry>): AniListEntry? {
            if (candidates.isEmpty()) return null
            val normTarget = normalizeCompareTitle(stripReleaseTags(title))
            if (normTarget.isBlank()) return candidates.firstOrNull()
            var best: AniListEntry? = null
            var bestScore = 0.0
            for (cand in candidates) {
                val candTitles = cand.searchQueries.map(::normalizeCompareTitle).filter { it.isNotBlank() }
                val score = candTitles.maxOfOrNull { similarityScore(normTarget, it) } ?: 0.0
                if (score > bestScore) {
                    bestScore = score
                    best = cand
                }
            }
            return if (bestScore >= 0.42) best else null
        }

        private fun normalizeCompareTitle(s: String): String =
            s.lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

        private fun similarityScore(a: String, b: String): Double {
            if (a == b) return 1.0
            if (a.isBlank() || b.isBlank()) return 0.0
            if (a.contains(b) || b.contains(a)) {
                return 0.75 + 0.25 * (min(a.length, b.length).toDouble() / max(a.length, b.length).toDouble())
            }
            val tokA = a.split(' ').filter { it.length > 1 }.toSet()
            val tokB = b.split(' ').filter { it.length > 1 }.toSet()
            if (tokA.isEmpty() || tokB.isEmpty()) return 0.0
            val overlap = tokA.intersect(tokB).size.toDouble()
            return (2.0 * overlap) / (tokA.size + tokB.size).toDouble()
        }

        /**
         * Brace- and string-aware TypeScript-to-JavaScript transpiler for Seanime `.ts` extensions.
         */
        fun transpileTypeScriptToJs(raw: String): String {
            // Protect string literals, template literals (plain parts), and comments via placeholders
            val protectedTokens = mutableListOf<String>()
            fun mask(src: String): String {
                val out = StringBuilder(src.length)
                var i = 0
                val n = src.length
                while (i < n) {
                    val c = src[i]
                    when {
                        // Line comment
                        c == '/' && i + 1 < n && src[i + 1] == '/' -> {
                            val start = i
                            i += 2
                            while (i < n && src[i] != '\n') i++
                            val comment = src.substring(start, i)
                            // Drop triple-slash reference directives completely
                            if (!comment.trimStart().startsWith("///")) {
                                val idx = protectedTokens.size
                                protectedTokens.add(comment)
                                out.append("__TS_TOK_${idx}__")
                            }
                        }
                        // Block comment
                        c == '/' && i + 1 < n && src[i + 1] == '*' -> {
                            val start = i
                            i += 2
                            while (i + 1 < n && !(src[i] == '*' && src[i + 1] == '/')) i++
                            i = (i + 2).coerceAtMost(n)
                            val idx = protectedTokens.size
                            protectedTokens.add(src.substring(start, i))
                            out.append("__TS_TOK_${idx}__")
                        }
                        // Single or double quoted string
                        c == '\'' || c == '"' -> {
                            val quote = c
                            val start = i
                            i++
                            while (i < n && src[i] != quote) {
                                if (src[i] == '\\' && i + 1 < n) i += 2 else i++
                            }
                            if (i < n) i++
                            val idx = protectedTokens.size
                            protectedTokens.add(src.substring(start, i))
                            out.append("__TS_TOK_${idx}__")
                        }
                        // Template literal (preserve whole literal including ${...} expressions safely if simple,
                        // or mask static segments)
                        c == '`' -> {
                            val start = i
                            i++
                            var braceDepth = 0
                            while (i < n) {
                                val ch = src[i]
                                if (ch == '\\' && i + 1 < n) {
                                    i += 2
                                    continue
                                }
                                if (ch == '$' && i + 1 < n && src[i + 1] == '{') {
                                    braceDepth++
                                    i += 2
                                    continue
                                }
                                if (ch == '}' && braceDepth > 0) {
                                    braceDepth--
                                    i++
                                    continue
                                }
                                if (ch == '`' && braceDepth == 0) {
                                    i++
                                    break
                                }
                                i++
                            }
                            val idx = protectedTokens.size
                            protectedTokens.add(src.substring(start, i))
                            out.append("__TS_TOK_${idx}__")
                        }
                        else -> {
                            out.append(c)
                            i++
                        }
                    }
                }
                return out.toString()
            }

            fun unmask(src: String): String {
                var result = src
                for (i in protectedTokens.lastIndex downTo 0) {
                    result = result.replace("__TS_TOK_${i}__", protectedTokens[i])
                }
                return result
            }

            var code = mask(raw)

            // 0. Strip ESM import statements & export-list trailers that Goja/Seanime strips at compile time
            code = code.replace(Regex("""(?m)^\s*import\s+type\s+[^;\n]+;?\s*$"""), "")
            code = code.replace(Regex("""(?m)^\s*import\s+(?:[^;\n]+\s+from\s+)?__TS_TOK_\d+__\s*;?\s*$"""), "")
            code = code.replace(Regex("""(?m)^\s*export\s*\{[^}]*\}\s*;?\s*$"""), "")

            // 1. Strip `export` / `export default` prefixes
            code = code.replace(Regex("""(?m)^(\s*)export\s+default\s+"""), "$1")
            code = code.replace(Regex("""(?m)^(\s*)export\s+(?=(?:class|function|const|let|var|async|interface|type|enum|abstract|declare)\b)"""), "$1")

            // 2. Remove `interface ... { ... }`, `declare ...`, and `type Foo = ...;` using brace-aware scanning
            code = stripTopLevelTypeBlocks(code)

            // 3. Convert simple TypeScript `enum Name { A = ..., B }` into `const Name = { A: ..., B: 1 }`
            code = convertEnums(code)

            // 4. Strip `implements Foo, Bar<T>` from class declarations
            code = code.replace(
                Regex("""(\bclass\s+[A-Za-z_$][\w$]*(?:\s+extends\s+[A-Za-z_$][\w$.]*)?)\s+implements\s+[A-Za-z_$][\w$.<>,\s]+(?=\{)"""),
                "$1 "
            )

            // 5. Strip access & property modifiers inside classes
            code = code.replace(Regex("""\b(?:public|private|protected|readonly|override|abstract)\s+(?=[A-Za-z_$#])"""), "")

            // 6. Strip uninitialized typed class properties: `    apiUrl?: string;` or `    items: Foo[];`
            code = code.replace(
                Regex("""(?m)^([ \t]+)[A-Za-z_$][\w$]*\??\s*:\s*[^=\n;{]+;\s*$"""),
                "$1"
            )

            // 7. Strip type annotation on initialized class fields and variable declarations:
            //    `const x: Type = ...` / `let y: Record<string, any>[] = ...` / `  apiUrl: string = ...`
            code = stripVariableAndFieldTypes(code)

            // 8. Strip parameter & return type annotations using balanced parentheses/angles/braces
            code = stripFunctionTypes(code)

            // 9. Strip `as Type` assertions (e.g., `x as string`, `x as Record<string, any>`, `x as Foo[]`, `x as const`)
            code = stripAsAssertions(code)

            // 10. Strip generic call type args like `JSON.parse<MyType>(...)` or `Array<string>(...)`
            code = code.replace(
                Regex("""(\b[A-Za-z_$][\w$]*)<(?:[A-Z][\w$.]*|string|number|boolean|any|unknown|Record<[^<>]+>|Array<[^<>]+>)(?:\[\])?(?:\s*\|\s*(?:null|undefined|[A-Z][\w$]*|string|number|boolean))*\s*>\s*\("""),
                "$1("
            )

            // 11. Strip non-null assertion postfix `!` right before `.`, `[`, `(`, `)`, `,`, `;`
            //     (carefully avoiding `!=`, `!==`, `!expr`)
            code = code.replace(Regex("""([A-Za-z0-9_$\)\]])!(?=[.\[\(\),;])"""), "$1")

            return unmask(code)
        }

        private fun stripTopLevelTypeBlocks(code: String): String {
            val out = StringBuilder(code.length)
            var i = 0
            val n = code.length
            while (i < n) {
                val lineStart = i == 0 || code[i - 1] == '\n'
                if (lineStart) {
                    var j = i
                    while (j < n && (code[j] == ' ' || code[j] == '\t')) j++
                    val rest = code.substring(j)
                    when {
                        rest.startsWith("interface ") || rest.startsWith("interface\t") -> {
                            val brace = code.indexOf('{', j)
                            if (brace >= 0) {
                                i = skipBalanced(code, brace, '{', '}')
                                continue
                            }
                        }
                        rest.startsWith("declare ") -> {
                            i = skipStatementOrBlock(code, j)
                            continue
                        }
                        rest.startsWith("type ") && Regex("""^type\s+[A-Za-z_$][\w$]*(?:<[^>=]+>)?\s*=""").containsMatchIn(rest) -> {
                            i = skipTypeAlias(code, j)
                            continue
                        }
                    }
                }
                out.append(code[i])
                i++
            }
            return out.toString()
        }

        private fun skipBalanced(code: String, openIdx: Int, openCh: Char, closeCh: Char): Int {
            var depth = 0
            var i = openIdx
            val n = code.length
            while (i < n) {
                val c = code[i]
                if (c == openCh) depth++
                else if (c == closeCh) {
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
                    '\n' -> {
                        val nextNonWs = nextNonWhitespace(code, i + 1)
                        if (nextNonWs >= n || code[nextNonWs] != '{') return i + 1
                    }
                }
                i++
            }
            return n
        }

        private fun skipTypeAlias(code: String, start: Int): Int {
            val eq = code.indexOf('=', start)
            if (eq < 0) return code.indexOf('\n', start).let { if (it < 0) code.length else it + 1 }
            var i = eq + 1
            val n = code.length
            var braceDepth = 0
            var parenDepth = 0
            var bracketDepth = 0
            var angleDepth = 0
            while (i < n) {
                val c = code[i]
                when (c) {
                    '{' -> braceDepth++
                    '}' -> {
                        if (braceDepth > 0) braceDepth--
                        if (braceDepth == 0 && parenDepth == 0 && bracketDepth == 0) {
                            var k = i + 1
                            while (k < n && (code[k] == ' ' || code[k] == '\t')) k++
                            if (k < n && code[k] == ';') return k + 1
                            if (k < n && (code[k] == '\n' || code[k] == '\r')) return k
                        }
                    }
                    '(' -> parenDepth++
                    ')' -> if (parenDepth > 0) parenDepth--
                    '[' -> bracketDepth++
                    ']' -> if (bracketDepth > 0) bracketDepth--
                    '<' -> angleDepth++
                    '>' -> if (angleDepth > 0) angleDepth--
                    ';' -> if (braceDepth == 0 && parenDepth == 0 && bracketDepth == 0) return i + 1
                    '\n' -> if (braceDepth == 0 && parenDepth == 0 && bracketDepth == 0 && angleDepth == 0) {
                        val prev = prevNonWhitespace(code, i - 1)
                        val next = nextNonWhitespace(code, i + 1)
                        val continues = (prev >= 0 && (code[prev] == '|' || code[prev] == '&' || code[prev] == '=')) ||
                            (next < n && (code[next] == '|' || code[next] == '&'))
                        if (!continues) return i + 1
                    }
                }
                i++
            }
            return n
        }

        private fun convertEnums(code: String): String {
            val regex = Regex("""(?:const\s+)?enum\s+([A-Za-z_$][\w$]*)\s*\{([^{}]*)\}""")
            return regex.replace(code) { m ->
                val enumName = m.groupValues[1]
                val body = m.groupValues[2]
                var autoVal = 0
                val entries = body.split(',').mapNotNull { rawEntry ->
                    val entry = rawEntry.trim()
                    if (entry.isBlank()) return@mapNotNull null
                    val eqIdx = entry.indexOf('=')
                    if (eqIdx > 0) {
                        val k = entry.substring(0, eqIdx).trim()
                        val v = entry.substring(eqIdx + 1).trim()
                        v.toIntOrNull()?.let { autoVal = it + 1 }
                        "$k: $v"
                    } else {
                        val v = autoVal++
                        "$entry: $v"
                    }
                }
                "const $enumName = { ${entries.joinToString(", ")} };"
            }
        }

        private fun stripVariableAndFieldTypes(code: String): String {
            val out = StringBuilder(code.length)
            var i = 0
            val n = code.length
            val declRegex = Regex("""(?:(?:const|let|var)\s+)?([A-Za-z_$][\w$]*)\??\s*:""")
            while (i < n) {
                val isDeclStart = if (code.startsWith("const ", i) || code.startsWith("let ", i) || code.startsWith("var ", i)) {
                    i == 0 || !code[i - 1].isJavaIdentifierPart()
                } else {
                    false
                }
                if (isDeclStart) {
                    val m = declRegex.find(code, i)
                    if (m != null && m.range.first == i) {
                        val colonIdx = m.range.last
                        // Scan type expression until `=` or `;` or `\n` at balanced depth
                        val typeEnd = scanTypeUntil(code, colonIdx + 1, setOf('=', ';', '\n'))
                        if (typeEnd > colonIdx + 1 && typeEnd < n && (code[typeEnd] == '=' || code[typeEnd] == ';')) {
                            val beforeColon = code.substring(i, colonIdx).removeSuffix("?")
                            out.append(beforeColon).append(' ')
                            i = typeEnd
                            continue
                        }
                    }
                }
                out.append(code[i])
                i++
            }
            // Also strip class field initializers like `  privateUrl: string = "...";`
            return out.toString().replace(
                Regex("""(?m)^([ \t]+[A-Za-z_$][\w$]*)\??\s*:\s*[A-Za-z_$][\w$<>\[\]| &?{},.\s]*?(\s*=)"""),
                "$1$2"
            )
        }

        private fun stripFunctionTypes(code: String): String {
            val out = StringBuilder(code.length)
            var i = 0
            val n = code.length
            while (i < n) {
                if (code[i] == '(') {
                    val closeIdx = findMatchingParen(code, i)
                    if (closeIdx > i) {
                        val afterClose = nextNonWhitespace(code, closeIdx + 1)
                        val hasReturnType = afterClose < n && code[afterClose] == ':'
                        val prevIdx = prevNonWhitespace(code, i - 1)
                        val looksLikeFuncHeader = hasReturnType || isLikelyFuncHeader(code, i, closeIdx)
                        if (looksLikeFuncHeader) {
                            val rawParams = code.substring(i + 1, closeIdx)
                            val cleanedParams = stripParamListTypes(rawParams)
                            out.append('(').append(cleanedParams).append(')')
                            if (hasReturnType) {
                                // Scan return type until `{` or `=>`
                                val retEnd = scanReturnTypeEnd(code, afterClose + 1)
                                if (retEnd > afterClose) {
                                    out.append(' ')
                                    i = retEnd
                                    continue
                                }
                            }
                            i = closeIdx + 1
                            continue
                        }
                    }
                }
                out.append(code[i])
                i++
            }
            return out.toString()
        }

        private fun isLikelyFuncHeader(code: String, openParen: Int, closeParen: Int): Boolean {
            val after = nextNonWhitespace(code, closeParen + 1)
            if (after >= code.length) return false
            if (code[after] == '{') {
                // Distinguish `if (x) {`, `for (...) {`, `while (...) {`, `switch (...) {`, `catch (...) {`
                val prevEnd = prevNonWhitespace(code, openParen - 1)
                if (prevEnd >= 0) {
                    var start = prevEnd
                    while (start >= 0 && (code[start].isLetterOrDigit() || code[start] == '_' || code[start] == '$')) start--
                    val word = code.substring(start + 1, prevEnd + 1)
                    if (word in setOf("if", "for", "while", "switch", "catch", "with")) return false
                }
                return true
            }
            if (after + 1 < code.length && code[after] == '=' && code[after + 1] == '>') return true
            return false
        }

        private fun stripParamListTypes(params: String): String {
            if (params.isBlank() || !params.contains(':')) return params
            // Split top-level comma-separated parameters
            val parts = mutableListOf<String>()
            var depth = 0
            var angle = 0
            var start = 0
            for (i in params.indices) {
                when (params[i]) {
                    '(', '[', '{' -> depth++
                    ')', ']', '}' -> if (depth > 0) depth--
                    '<' -> angle++
                    '>' -> if (angle > 0) angle--
                    ',' -> if (depth == 0 && angle == 0) {
                        parts.add(params.substring(start, i))
                        start = i + 1
                    }
                }
            }
            parts.add(params.substring(start))

            return parts.joinToString(", ") { part ->
                val trimmed = part.trim()
                if (trimmed.isEmpty()) return@joinToString ""
                // Strip leading access modifiers in constructor params
                val noMod = trimmed.replace(Regex("""^(?:public|private|protected|readonly)\s+"""), "")
                // Find first top-level `:` (not inside `{}` / `[]` / `()` / `=`)
                var d = 0
                var colonPos = -1
                var eqPos = -1
                for (k in noMod.indices) {
                    val ch = noMod[k]
                    when (ch) {
                        '{', '[', '(' -> d++
                        '}', ']', ')' -> if (d > 0) d--
                        ':' -> if (d == 0 && colonPos < 0 && eqPos < 0) colonPos = k
                        '=' -> if (d == 0 && eqPos < 0) eqPos = k
                    }
                }
                if (colonPos < 0) {
                    noMod.replace(Regex("""^(\.\.\.)?([A-Za-z_$][\w$]*)\?"""), "$1$2")
                } else {
                    val namePart = noMod.substring(0, colonPos).trim().removeSuffix("?")
                    if (eqPos > colonPos) {
                        val defaultPart = noMod.substring(eqPos)
                        "$namePart $defaultPart"
                    } else {
                        namePart
                    }
                }
            }
        }

        private fun scanReturnTypeEnd(code: String, start: Int): Int {
            var i = start
            val n = code.length
            var angle = 0
            var paren = 0
            var bracket = 0
            var brace = 0
            while (i < n) {
                val c = code[i]
                when {
                    c == '<' -> angle++
                    c == '>' -> {
                        if (i > 0 && code[i - 1] == '=' && angle == 0 && paren == 0 && bracket == 0 && brace == 0) {
                            return i - 1 // points at `=>`
                        }
                        if (angle > 0) angle--
                    }
                    c == '(' -> paren++
                    c == ')' -> if (paren > 0) paren--
                    c == '[' -> bracket++
                    c == ']' -> if (bracket > 0) bracket--
                    c == '{' -> {
                        if (angle == 0 && paren == 0 && bracket == 0 && brace == 0) {
                            // Could be inline object return type `{ a: string }` followed by `{` body,
                            // OR the function body `{` itself. Peek ahead past matching `}`.
                            val close = skipBalanced(code, i, '{', '}')
                            val after = nextNonWhitespace(code, close)
                            if (after < n && (code[after] == '{' || (after + 1 < n && code[after] == '=' && code[after + 1] == '>'))) {
                                i = close
                                continue
                            }
                            return i
                        }
                        brace++
                    }
                    c == '}' -> if (brace > 0) brace--
                    c == ';' && angle == 0 && paren == 0 && bracket == 0 && brace == 0 -> return -1
                }
                i++
            }
            return -1
        }

        private fun scanTypeUntil(code: String, start: Int, terminators: Set<Char>): Int {
            var i = start
            val n = code.length
            var angle = 0
            var paren = 0
            var bracket = 0
            var brace = 0
            while (i < n) {
                val c = code[i]
                if (angle == 0 && paren == 0 && bracket == 0 && brace == 0 && c in terminators) {
                    return i
                }
                when (c) {
                    '<' -> angle++
                    '>' -> if (angle > 0) angle--
                    '(' -> paren++
                    ')' -> if (paren > 0) paren--
                    '[' -> bracket++
                    ']' -> if (bracket > 0) bracket--
                    '{' -> brace++
                    '}' -> if (brace > 0) brace--
                }
                i++
            }
            return -1
        }

        private fun stripAsAssertions(code: String): String {
            // Safely strip ` as SomeType`, ` as Record<string, any>`, ` as Foo[]`, ` as const`
            val asRegex = Regex("""\s+as\s+(?:const|any|unknown|never|string|number|boolean|object|[A-Z][\w$.]*)(?:<[^<>]*>)?(?:\[\])*(?:\s*\|\s*(?:null|undefined|string|number|boolean|any|[A-Z][\w$.]*(?:\[\])?))*""")
            var out = code
            // Run twice to catch `x as unknown as Foo`
            repeat(2) {
                out = asRegex.replace(out, "")
            }
            return out
        }

        private fun findMatchingParen(code: String, openIdx: Int): Int {
            var depth = 0
            for (i in openIdx until code.length) {
                when (code[i]) {
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
            return -1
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

        fun buildSeanimeHostSetup(): String = """
            var global = globalThis;
            var __seanimeStore = {};
            var __seanimePrefs = {};
            global.${'$'}storage = {
              get: function(k) { return __seanimeStore[k]; },
              set: function(k, v) { __seanimeStore[k] = v; },
              remove: function(k) { delete __seanimeStore[k]; },
              has: function(k) { return Object.prototype.hasOwnProperty.call(__seanimeStore, k); },
              keys: function() { return Object.keys(__seanimeStore); },
              clear: function() { __seanimeStore = {}; }
            };
            global.${'$'}getUserPreference = function(k) {
              return __seanimePrefs[k] !== undefined ? __seanimePrefs[k] : '';
            };
            global.${'$'}getUserPreferences = function() {
              return Object.assign({}, __seanimePrefs);
            };
            global.${'$'}os = { arch: 'arm64', platform: 'android' };
            global.__withTimeout = function(promise, ms) {
              return new Promise(function(resolve, reject) {
                var settled = false;
                var timer = setTimeout(function() {
                  if (!settled) { settled = true; reject(new Error('Provider timed out')); }
                }, ms || 22000);
                Promise.resolve(promise).then(function(v) {
                  if (!settled) { settled = true; clearTimeout(timer); resolve(v); }
                }, function(err) {
                  if (!settled) { settled = true; clearTimeout(timer); reject(err); }
                });
              });
            };
            global.__createSeanimeProvider = function() {
              if (typeof Provider === 'function') return new Provider();
              if (typeof global.Provider === 'function') return new global.Provider();
              if (typeof module !== 'undefined' && module.exports) {
                if (typeof module.exports.Provider === 'function') return new module.exports.Provider();
                if (typeof module.exports.default === 'function') return new module.exports.default();
                if (typeof module.exports === 'function') return new module.exports();
                if (typeof module.exports === 'object' && module.exports) return module.exports;
              }
              throw new Error('Seanime script did not define class Provider');
            };
            (function() {
              function normTitle(s) {
                return String(s || '').toLowerCase().replace(/[^a-z0-9\s]/g, ' ').replace(/\s+/g, ' ').trim();
              }
              function levenshtein(a, b) {
                a = String(a || ''); b = String(b || '');
                if (a === b) return 0;
                if (!a.length) return b.length;
                if (!b.length) return a.length;
                var prev = [], curr = [];
                for (var j = 0; j <= b.length; j++) prev[j] = j;
                for (var i = 1; i <= a.length; i++) {
                  curr[0] = i;
                  for (var j2 = 1; j2 <= b.length; j2++) {
                    var cost = a.charAt(i - 1) === b.charAt(j2 - 1) ? 0 : 1;
                    curr[j2] = Math.min(curr[j2 - 1] + 1, prev[j2] + 1, prev[j2 - 1] + cost);
                  }
                  var tmp = prev; prev = curr; curr = tmp;
                }
                return prev[b.length];
              }
              function diceCoeff(a, b) {
                a = normTitle(a); b = normTitle(b);
                if (!a && !b) return 1;
                if (!a || !b) return 0;
                if (a === b) return 1;
                if (a.length < 2 || b.length < 2) return a === b ? 1 : 0;
                var bigrams = {};
                for (var i = 0; i < a.length - 1; i++) {
                  var bg = a.slice(i, i + 2);
                  bigrams[bg] = (bigrams[bg] || 0) + 1;
                }
                var hits = 0;
                for (var j = 0; j < b.length - 1; j++) {
                  var bg2 = b.slice(j, j + 2);
                  if (bigrams[bg2] > 0) { bigrams[bg2]--; hits++; }
                }
                return (2 * hits) / ((a.length - 1) + (b.length - 1));
              }
              global.${'$'}scannerUtils = {
                normalizeTitle: normTitle,
                levenshteinDistance: levenshtein,
                getLevenshteinDistance: levenshtein,
                findBestMatch: function(target, candidates) {
                  var list = Array.isArray(candidates) ? candidates : [];
                  var ratings = [];
                  var best = { value: list[0] || '', rating: 0 };
                  for (var i = 0; i < list.length; i++) {
                    var c = String(list[i] || '');
                    var r = diceCoeff(target, c);
                    ratings.push({ value: c, rating: r });
                    if (r > best.rating) best = { value: c, rating: r };
                  }
                  return { bestMatch: best, ratings: ratings };
                }
              };
            })();
            global.${'$'}crypto = {
              md5: function(s) { return global.CryptoJS ? global.CryptoJS.MD5(String(s || '')).toString() : ''; },
              sha1: function(s) { return global.CryptoJS ? global.CryptoJS.SHA1(String(s || '')).toString() : ''; },
              sha256: function(s) { return global.CryptoJS ? global.CryptoJS.SHA256(String(s || '')).toString() : ''; },
              sha512: function(s) { return global.CryptoJS ? global.CryptoJS.SHA512(String(s || '')).toString() : ''; },
              hmacSha256: function(msg, key) { return global.CryptoJS ? global.CryptoJS.HmacSHA256(String(msg || ''), String(key || '')).toString() : ''; },
              base64Encode: function(s) {
                if (typeof global.btoa === 'function') return global.btoa(String(s || ''));
                if (global.Buffer) return global.Buffer.from(String(s || ''), 'utf8').toString('base64');
                return '';
              },
              base64Decode: function(s) {
                if (typeof global.atob === 'function') return global.atob(String(s || ''));
                if (global.Buffer) return global.Buffer.from(String(s || ''), 'base64').toString('utf8');
                return '';
              },
              aesDecrypt: function(cipher, key, iv) {
                if (!global.CryptoJS) return '';
                try {
                  var cfg = iv ? { iv: global.CryptoJS.enc.Utf8.parse(String(iv)) } : undefined;
                  return global.CryptoJS.AES.decrypt(String(cipher), cfg ? global.CryptoJS.enc.Utf8.parse(String(key)) : String(key), cfg).toString(global.CryptoJS.enc.Utf8);
                } catch (_) { return ''; }
              }
            };
            if (typeof global.Headers === 'undefined') {
              global.Headers = function(init) {
                this._map = {};
                if (init && typeof init === 'object') {
                  var keys = Object.keys(init);
                  for (var i = 0; i < keys.length; i++) this._map[keys[i].toLowerCase()] = String(init[keys[i]]);
                }
                this.get = function(k) { var v = this._map[String(k).toLowerCase()]; return v === undefined ? null : v; };
                this.set = function(k, v) { this._map[String(k).toLowerCase()] = String(v); };
                this.append = function(k, v) {
                  var lk = String(k).toLowerCase();
                  this._map[lk] = this._map[lk] ? (this._map[lk] + ', ' + String(v)) : String(v);
                };
                this.has = function(k) { return Object.prototype.hasOwnProperty.call(this._map, String(k).toLowerCase()); };
                this.delete = function(k) { delete this._map[String(k).toLowerCase()]; };
                this.forEach = function(cb) {
                  var ks = Object.keys(this._map);
                  for (var j = 0; j < ks.length; j++) cb(this._map[ks[j]], ks[j], this);
                };
              };
            }
            if (typeof global.FormData === 'undefined') {
              global.FormData = function() {
                this._pairs = [];
                this.append = function(k, v) { this._pairs.push([String(k), String(v)]); };
                this.set = function(k, v) {
                  this._pairs = this._pairs.filter(function(p) { return p[0] !== String(k); });
                  this._pairs.push([String(k), String(v)]);
                };
                this.get = function(k) {
                  for (var i = 0; i < this._pairs.length; i++) if (this._pairs[i][0] === String(k)) return this._pairs[i][1];
                  return null;
                };
                this.toString = function() {
                  return this._pairs.map(function(p) { return encodeURIComponent(p[0]) + '=' + encodeURIComponent(p[1]); }).join('&');
                };
              };
            }
            if (typeof global.URLSearchParams === 'undefined') {
              global.URLSearchParams = function(init) {
                var pairs = [];
                if (typeof init === 'string') {
                  var s = init.charAt(0) === '?' ? init.slice(1) : init;
                  if (s) s.split('&').forEach(function(p) {
                    var idx = p.indexOf('=');
                    if (idx >= 0) pairs.push([decodeURIComponent(p.slice(0, idx).replace(/\+/g, ' ')), decodeURIComponent(p.slice(idx + 1).replace(/\+/g, ' '))]);
                    else if (p) pairs.push([decodeURIComponent(p.replace(/\+/g, ' ')), '']);
                  });
                } else if (init && typeof init === 'object') {
                  Object.keys(init).forEach(function(k) { pairs.push([k, String(init[k])]); });
                }
                this.append = function(k, v) { pairs.push([String(k), String(v)]); };
                this.set = function(k, v) {
                  var found = false;
                  pairs = pairs.filter(function(p) {
                    if (p[0] === String(k)) { if (!found) { p[1] = String(v); found = true; return true; } return false; }
                    return true;
                  });
                  if (!found) pairs.push([String(k), String(v)]);
                };
                this.get = function(k) {
                  for (var i = 0; i < pairs.length; i++) if (pairs[i][0] === String(k)) return pairs[i][1];
                  return null;
                };
                this.has = function(k) { return this.get(k) !== null; };
                this.delete = function(k) { pairs = pairs.filter(function(p) { return p[0] !== String(k); }); };
                this.toString = function() {
                  return pairs.map(function(p) { return encodeURIComponent(p[0]) + '=' + encodeURIComponent(p[1]); }).join('&');
                };
              };
            }
            global.LoadDoc = function(html) {
              var raw${'$'} = global.cheerio.load(String(html || ''));
              function wrapList(items) {
                var list = Array.isArray(items) ? items : [];
                var obj = {};
                obj.find = obj.Find = function(q) {
                  var out = [];
                  for (var i = 0; i < list.length; i++) {
                    var sub = list[i].find(q);
                    for (var j = 0; j < sub.length; j++) out.push(sub.eq(j));
                  }
                  return wrapList(out);
                };
                obj.text = obj.Text = function() {
                  return list.map(function(s) { return s.text(); }).join('');
                };
                obj.html = obj.Html = function() {
                  return list.length ? (list[0].html() || '') : '';
                };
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
                  var ks = Object.keys(raw);
                  for (var i = 0; i < ks.length; i++) {
                    out[ks[i]] = raw[ks[i]];
                    var lk = ks[i].toLowerCase();
                    if (out[lk] === undefined) out[lk] = raw[ks[i]];
                  }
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
                    for (var i = 0; i < list.length; i++) {
                      if (q(i, wrapList([list[i]]))) kept.push(list[i]);
                    }
                    return wrapList(kept);
                  }
                  var out = [];
                  for (var j = 0; j < list.length; j++) {
                    if (list[j].is(q)) out.push(list[j]);
                  }
                  return wrapList(out);
                };
                obj.not = obj.Not = function(q) {
                  if (typeof q === 'function') {
                    var kept = [];
                    for (var i = 0; i < list.length; i++) {
                      if (!q(i, wrapList([list[i]]))) kept.push(list[i]);
                    }
                    return wrapList(kept);
                  }
                  var out = [];
                  for (var j = 0; j < list.length; j++) {
                    if (!list[j].is(q)) out.push(list[j]);
                  }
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
                obj.slice = obj.Slice = function(start, end) {
                  return wrapList(list.slice(start, end));
                };
                obj.each = obj.Each = function(cb) {
                  for (var i = 0; i < list.length; i++) {
                    cb(i, wrapList([list[i]]));
                  }
                  return obj;
                };
                obj.map = obj.Map = function(cb) {
                  var out = [];
                  for (var i = 0; i < list.length; i++) {
                    out.push(cb(i, wrapList([list[i]])));
                  }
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
              var doc = function(q) { return wrapSel(raw${'$'}(q)); };
              var methodKeys = Object.keys(rootWrapped);
              for (var mk = 0; mk < methodKeys.length; mk++) {
                var k = methodKeys[mk];
                if (k !== 'length') doc[k] = rootWrapped[k];
              }
              doc.length = rootWrapped.length;
              doc.Length = rootWrapped.Length;
              return doc;
            };
        """.trimIndent()
    }
}
