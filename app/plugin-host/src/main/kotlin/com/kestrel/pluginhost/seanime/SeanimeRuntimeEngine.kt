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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Main-App-Architecture Seanime Extension Engine (Goja-compatible JS & TypeScript Runtime).
 *
 * Supports authentic Seanime marketplace extensions:
 * - `onlinestream-provider`, `anime-torrent-provider`, `custom-source` -> Home tab ([SourceProvider])
 * - `manga-provider` -> Manga tab ([MangaSourceProvider])
 */
@Singleton
class SeanimeRuntimeEngine @Inject constructor(
    private val jsEngine: NuvioJsEngine,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val mangaProviders = ConcurrentHashMap<String, MangaSourceProvider>()

    fun createVideoProvider(plugin: PluginMetadata, scriptFile: File): SourceProvider =
        SeanimeVideoAdapter(
            plugin = plugin,
            scriptCode = transpileTypeScriptToJs(scriptFile.readText()),
            jsEngine = jsEngine,
            ioDispatcher = ioDispatcher
        )

    fun registerMangaProvider(ext: MangaExtensionMetadata, scriptFile: File): MangaSourceProvider {
        val provider = SeanimeMangaAdapter(
            ext = ext,
            scriptCode = transpileTypeScriptToJs(scriptFile.readText()),
            jsEngine = jsEngine,
            ioDispatcher = ioDispatcher
        )
        mangaProviders[ext.id] = provider
        return provider
    }

    fun unloadManga(extensionId: String) {
        mangaProviders.remove(extensionId)
    }

    fun getAllMangaProviders(): List<MangaSourceProvider> = mangaProviders.values.toList()

    fun findMangaProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        mangaProviders[extensionId] ?: mangaProviders.values.firstOrNull {
            it.sourceId == sourceId || it.extensionId == extensionId
        }

    private class SeanimeVideoAdapter(
        private val plugin: PluginMetadata,
        private val scriptCode: String,
        private val jsEngine: NuvioJsEngine,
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

        override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> = withContext(ioDispatcher) {
            runCatching {
                // First try getLatest() (supported by Seanime torrent providers like ACG.RIP / Acgnx / AniBT)
                val latestItems = fetchLatestFromProvider()
                if (latestItems.isNotEmpty()) {
                    return@runCatching listOf(
                        CatalogRow(
                            id = "${providerId}_latest",
                            providerId = providerId,
                            providerName = name,
                            title = "Latest on $name",
                            items = latestItems,
                            hasNextPage = false
                        )
                    )
                }
                val seedQueries = listOf("a", "one", "naruto", "solo")
                for (q in seedQueries) {
                    val items = search(q, page).getOrDefault(emptyList())
                    if (items.isNotEmpty()) {
                        return@runCatching listOf(
                            CatalogRow(
                                id = "${providerId}_featured",
                                providerId = providerId,
                                providerName = name,
                                title = "Featured on $name",
                                items = items,
                                hasNextPage = false
                            )
                        )
                    }
                }
                emptyList()
            }
        }

        private suspend fun fetchLatestFromProvider(): List<MediaSummary> {
            val call = """
                (async function() {
                  try {
                    var p = __createSeanimeProvider();
                    var res = [];
                    if (typeof p.getLatest === 'function') {
                      res = await p.getLatest();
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
                    callScript = call
                )
            }.getOrNull() ?: return emptyList()
            return parseVideoItems(obj.optJSONArray("items") ?: JSONArray())
        }

        override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> = withContext(ioDispatcher) {
            runCatching {
                val qJson = JSONObject.quote(query)
                val call = """
                    (async function() {
                      try {
                        var p = __createSeanimeProvider();
                        var res = null;
                        var mediaObj = {
                          id: 0,
                          romajiTitle: $qJson,
                          englishTitle: $qJson,
                          synonyms: [],
                          isAdult: false,
                          format: 'TV',
                          episodeCount: 0
                        };
                        if (typeof p.search === 'function') {
                          try {
                            res = await p.search({ query: $qJson, dub: false, media: mediaObj });
                          } catch (e1) {
                            res = await p.search($qJson);
                          }
                        } else if (typeof p.smartSearch === 'function') {
                          res = await p.smartSearch({ query: $qJson, media: mediaObj, episodeNumber: 1, batch: false, anIDB: false });
                        }
                        if (!Array.isArray(res) && res && Array.isArray(res.results)) {
                          res = res.results;
                        }
                        __nuvioResult({ items: Array.isArray(res) ? res : [] });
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
                    callScript = call
                )
                val items = parseVideoItems(obj.optJSONArray("items") ?: JSONArray())
                if (items.isEmpty()) {
                    val err = obj.optString("error")
                    if (err.isNotBlank()) error(err)
                }
                items
            }
        }

        private fun parseVideoItems(arr: JSONArray): List<MediaSummary> {
            return (0 until arr.length()).mapNotNull { idx ->
                val it = arr.optJSONObject(idx) ?: return@mapNotNull null
                val title = it.optString("title")
                    .ifBlank { it.optString("name") }
                    .trim()
                if (title.isBlank()) return@mapNotNull null

                // Detect Seanime anime-torrent-provider result objects
                val magnet = it.optString("magnetLink")
                val infoHash = it.optString("infoHash")
                val downloadUrl = it.optString("downloadUrl")
                val link = it.optString("link")
                val isTorrent = magnet.isNotBlank() || infoHash.isNotBlank() || downloadUrl.isNotBlank() ||
                    it.has("seeders") || it.has("formattedSize")

                val itemUrl = if (isTorrent) {
                    "torrent::" + it.toString()
                } else {
                    it.optString("id")
                        .ifBlank { it.optString("url") }
                        .ifBlank { link }
                        .ifBlank { title }
                }

                val poster = it.optString("image")
                    .ifBlank { it.optString("cover") }
                    .ifBlank { it.optString("poster") }
                    .takeIf { s -> s.isNotBlank() }

                MediaSummary(
                    id = "${providerId}:${itemUrl.hashCode()}",
                    providerId = providerId,
                    providerName = name,
                    title = title,
                    url = itemUrl,
                    type = MediaType.ANIME,
                    posterUrl = poster
                )
            }
        }

        override suspend fun loadDetails(url: String): Result<MediaDetails> = withContext(ioDispatcher) {
            runCatching {
                // Direct torrent result item from a Seanime anime-torrent-provider
                if (url.startsWith("torrent::")) {
                    val rawJson = url.removePrefix("torrent::")
                    val t = runCatching { JSONObject(rawJson) }.getOrElse { JSONObject() }
                    val title = t.optString("name").ifBlank { t.optString("title") }.ifBlank { name }
                    val size = t.optString("formattedSize")
                    val seeders = t.optInt("seeders", -1)
                    val desc = buildString {
                        if (size.isNotBlank()) append("Size: $size")
                        if (seeders >= 0) {
                            if (isNotEmpty()) append(" • ")
                            append("Seeders: $seeders")
                        }
                        val releaseGroup = t.optString("releaseGroup")
                        if (releaseGroup.isNotBlank()) {
                            if (isNotEmpty()) append(" • ")
                            append(releaseGroup)
                        }
                    }.ifBlank { "Torrent release via $name" }
                    return@runCatching MediaDetails(
                        id = "${providerId}:${url.hashCode()}",
                        providerId = providerId,
                        providerName = name,
                        title = title,
                        url = url,
                        type = MediaType.ANIME,
                        plot = desc,
                        playDataUrl = url
                    )
                }

                val urlJson = JSONObject.quote(url)
                val call = """
                    (async function() {
                      try {
                        var p = __createSeanimeProvider();
                        var eps = [];
                        if (typeof p.findEpisodes === 'function') {
                          eps = await p.findEpisodes($urlJson);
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
                    callScript = call
                )
                val epsArr = obj.optJSONArray("episodes") ?: JSONArray()
                val serversArr = obj.optJSONArray("servers") ?: JSONArray()
                val serverList = (0 until serversArr.length())
                    .mapNotNull { serversArr.optString(it).takeIf { s -> s.isNotBlank() } }
                val episodes = (0 until epsArr.length()).mapNotNull { idx ->
                    val ep = epsArr.optJSONObject(idx) ?: return@mapNotNull null
                    val epId = ep.optString("id").ifBlank { ep.optString("url") }
                    if (epId.isBlank()) return@mapNotNull null
                    val epNum = ep.optInt("number", idx + 1)
                    val epPayload = JSONObject()
                        .put("episode", ep)
                        .put("servers", JSONArray(serverList))
                        .toString()
                    Episode(
                        id = "${providerId}:ep:$epId",
                        name = ep.optString("title").ifBlank { "Episode $epNum" },
                        episodeNumber = epNum,
                        seasonNumber = 1,
                        dataUrl = epPayload
                    )
                }
                MediaDetails(
                    id = "${providerId}:$url",
                    providerId = providerId,
                    providerName = name,
                    title = url.substringAfterLast('/').ifBlank { name },
                    url = url,
                    type = MediaType.ANIME,
                    episodes = episodes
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
                              try { magnet = (await p.getTorrentMagnetLink(torrent)) || ''; } catch (_) {}
                            }
                            var hash = torrent.infoHash || '';
                            if (!hash && typeof p.getTorrentInfoHash === 'function') {
                              try { hash = (await p.getTorrentInfoHash(torrent)) || ''; } catch (_) {}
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
                        callScript = call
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
                    .ifEmpty { listOf("default") }

                val call = """
                    (async function() {
                      try {
                        var p = __createSeanimeProvider();
                        var ep = $epJson;
                        var serverNames = ${JSONArray(servers)};
                        var out = [];
                        for (var i = 0; i < serverNames.length; i++) {
                          try {
                            var srv = await p.findEpisodeServer(ep, serverNames[i]);
                            if (srv) out.push(srv);
                          } catch (_) {}
                        }
                        if (out.length === 0) {
                          try {
                            var defSrv = await p.findEpisodeServer(ep, '');
                            if (defSrv) out.push(defSrv);
                          } catch (_) {}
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
                    callScript = call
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
                        if (streamUrl.isBlank()) continue
                        val typeStr = vs.optString("type").lowercase()
                        val fmt = when {
                            typeStr == "m3u8" || streamUrl.contains(".m3u8", true) -> StreamFormat.HLS
                            typeStr == "dash" || streamUrl.contains(".mpd", true) -> StreamFormat.DASH
                            typeStr == "mp4" || streamUrl.contains(".mp4", true) -> StreamFormat.MP4
                            else -> StreamFormat.OTHER
                        }
                        val qual = vs.optString("quality").ifBlank { "Auto" }
                        val qScore = Regex("(\\d{3,4})").find(qual)?.groupValues?.get(1)?.toIntOrNull() ?: 0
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
                                headers = commonHeaders,
                                referer = commonHeaders["Referer"] ?: commonHeaders["referer"]
                            )
                        )
                        val subs = vs.optJSONArray("subtitles") ?: JSONArray()
                        for (s in 0 until subs.length()) {
                            val sub = subs.optJSONObject(s) ?: continue
                            val subUrl = sub.optString("url")
                            if (subUrl.isNotBlank()) {
                                subtitles.add(
                                    SubtitleTrack(
                                        url = subUrl,
                                        language = sub.optString("language").ifBlank { "en" },
                                        label = sub.optString("language").ifBlank { "Subtitle" }
                                    )
                                )
                            }
                        }
                    }
                }
                ResolvedLinks(streams = streams, subtitles = subtitles)
            }
        }
    }

    private class SeanimeMangaAdapter(
        private val ext: MangaExtensionMetadata,
        private val scriptCode: String,
        private val jsEngine: NuvioJsEngine,
        private val ioDispatcher: CoroutineDispatcher
    ) : MangaSourceProvider {
        override val sourceId: String = "seanime:${ext.packageName}"
        override val extensionId: String = ext.id
        override val name: String = ext.name
        override val lang: String = ext.lang
        override val baseUrl: String = ext.sources.firstOrNull()?.baseUrl.orEmpty()
        override val supportsLatest: Boolean = true

        override suspend fun getPopular(page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
            runCatching {
                for (seed in listOf("a", "one", "solo", "dragon")) {
                    val pageRes = search(seed, page).getOrNull()
                    if (pageRes != null && pageRes.items.isNotEmpty()) return@runCatching pageRes
                }
                MangaCatalogPage(emptyList(), false)
            }
        }

        override suspend fun getLatest(page: Int): Result<MangaCatalogPage> = getPopular(page)

        override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
            runCatching {
                val qJson = JSONObject.quote(query)
                val call = """
                    (async function() {
                      try {
                        var p = __createSeanimeProvider();
                        var res = [];
                        if (typeof p.search === 'function') {
                          try {
                            res = await p.search({ query: $qJson });
                          } catch (e1) {
                            res = await p.search($qJson);
                          }
                        }
                        if (!Array.isArray(res) && res && Array.isArray(res.results)) {
                          res = res.results;
                        }
                        __nuvioResult({ items: Array.isArray(res) ? res : [] });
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
                    callScript = call
                )
                val arr = obj.optJSONArray("items") ?: JSONArray()
                val items = (0 until arr.length()).mapNotNull { idx ->
                    val it = arr.optJSONObject(idx) ?: return@mapNotNull null
                    val id = it.optString("id").ifBlank { it.optString("url") }
                    val title = it.optString("title").ifBlank { it.optString("name") }
                    if (id.isBlank() || title.isBlank()) return@mapNotNull null
                    MangaSummary(
                        id = "${sourceId}:$id",
                        sourceId = sourceId,
                        extensionId = ext.id,
                        sourceName = name,
                        title = title,
                        url = id,
                        coverUrl = it.optString("image").ifBlank { it.optString("cover") }.takeIf { s -> s.isNotBlank() }
                    )
                }
                if (items.isEmpty()) {
                    val err = obj.optString("error")
                    if (err.isNotBlank()) error(err)
                }
                MangaCatalogPage(items = items, hasNextPage = false)
            }
        }

        override suspend fun getMangaDetails(manga: MangaSummary): Result<MangaDetails> = withContext(ioDispatcher) {
            runCatching {
                val chapters = getChapters(manga).getOrDefault(emptyList())
                MangaDetails(summary = manga, chapters = chapters)
            }
        }

        override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
            withContext(ioDispatcher) {
                runCatching {
                    val urlJson = JSONObject.quote(manga.url)
                    val call = """
                        (async function() {
                          try {
                            var p = __createSeanimeProvider();
                            var res = await p.findChapters($urlJson);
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
                        callScript = call
                    )
                    val arr = obj.optJSONArray("chapters") ?: JSONArray()
                    (0 until arr.length()).mapNotNull { idx ->
                        val ch = arr.optJSONObject(idx) ?: return@mapNotNull null
                        val id = ch.optString("id").ifBlank { ch.optString("url") }
                        if (id.isBlank()) return@mapNotNull null
                        val chNum = ch.optString("chapter").toFloatOrNull()
                            ?: ch.optDouble("chapter", Double.NaN).takeIf { !it.isNaN() }?.toFloat()
                            ?: (idx + 1).toFloat()
                        MangaChapter(
                            id = "${sourceId}:ch:$id",
                            name = ch.optString("title").ifBlank { "Chapter ${ch.optString("chapter").ifBlank { "${idx + 1}" }}" },
                            url = id,
                            chapterNumber = chNum
                        )
                    }
                }
            }

        override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> =
            withContext(ioDispatcher) {
                runCatching {
                    val urlJson = JSONObject.quote(chapter.url)
                    val call = """
                        (async function() {
                          try {
                            var p = __createSeanimeProvider();
                            var res = await p.findChapterPages($urlJson);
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
                        callScript = call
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
        /**
         * Brace- and string-aware TypeScript-to-JavaScript transpiler for Seanime `.ts` extensions.
         *
         * Safely handles:
         * - `/// <reference .../>` directives
         * - `declare ...` ambient blocks/statements
         * - `interface Foo { ... }` with arbitrarily nested braces
         * - `type Foo<T> = ...;` including multi-line object and union types
         * - `enum Foo { A = "a", B = 1 }` -> `const Foo = { A: "a", B: 1 };`
         * - `class Provider implements AnimeTorrentProvider` -> `class Provider`
         * - `public`/`private`/`protected`/`readonly`/`override`/`abstract` modifiers
         * - Class field type annotations (both uninitialized `foo: string;` and initialized `foo: string = ""`)
         * - Parameter type annotations, optional `?`, return types (`): Promise<Foo[]> {` and `): Foo =>`)
         * - `as Type` assertions and `export` keywords
         *
         * Preserves string literals, template literals, comments, and regexes without corrupting them.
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
              var ${'$'} = global.cheerio.load(String(html || ''));
              function wrap(sel) {
                var obj = function(q) { return wrap(${'$'}(q)); };
                obj.find = obj.Find = function(q) { return wrap(sel.find(q)); };
                obj.text = obj.Text = function() { return sel.text(); };
                obj.html = obj.Html = function() { return sel.html() || ''; };
                obj.attr = obj.Attr = function(k) {
                  var v = sel.attr(k);
                  return v === undefined || v === null ? '' : String(v);
                };
                obj.attrs = obj.Attrs = function() { return (sel[0] && sel[0].attribs) || {}; };
                obj.first = obj.First = function() { return wrap(sel.first()); };
                obj.last = obj.Last = function() { return wrap(sel.last()); };
                obj.eq = obj.Eq = function(i) { return wrap(sel.eq(i)); };
                obj.length = obj.Length = function() { return sel.length; };
                obj.children = obj.Children = function(q) { return wrap(q ? sel.children(q) : sel.children()); };
                obj.parent = obj.Parent = function() { return wrap(sel.parent()); };
                obj.next = obj.Next = function(q) { return wrap(q ? sel.next(q) : sel.next()); };
                obj.prev = obj.Prev = function(q) { return wrap(q ? sel.prev(q) : sel.prev()); };
                obj.siblings = obj.Siblings = function(q) { return wrap(q ? sel.siblings(q) : sel.siblings()); };
                obj.filter = obj.Filter = function(q) { return wrap(sel.filter(q)); };
                obj.not = obj.Not = function(q) { return wrap(sel.not(q)); };
                obj.is = obj.Is = function(q) { return sel.is(q); };
                obj.hasClass = obj.HasClass = function(c) { return sel.hasClass(c); };
                obj.each = obj.Each = function(cb) {
                  sel.each(function(idx, el) { cb(idx, wrap(${'$'}(el))); });
                  return obj;
                };
                obj.map = obj.Map = function(cb) {
                  var out = [];
                  sel.each(function(idx, el) { out.push(cb(idx, wrap(${'$'}(el)))); });
                  return out;
                };
                return obj;
              }
              return wrap(${'$'}('html'));
            };
        """.trimIndent()
    }
}
