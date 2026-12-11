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
                val seedQueries = listOf("a", "one", "naruto")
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

        override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> =
            withContext(ioDispatcher) {
                runCatching {
                    val call = """
                        (async function() {
                          var p = new Provider();
                          var res = await p.search({ query: ${JSONObject.quote(query)}, dub: false, media: { id: 0, format: 'TV', englishTitle: ${JSONObject.quote(query)}, romajiTitle: ${JSONObject.quote(query)}, synonyms: [] } });
                          return { items: Array.isArray(res) ? res : (res && res.results ? res.results : []) };
                        })()
                    """.trimIndent()
                    val obj = jsEngine.evaluateCustomScript(
                        pluginId = plugin.id,
                        scraperId = plugin.internalName,
                        setupScript = buildSeanimeHostSetup(),
                        scriptCode = scriptCode,
                        callScript = call
                    )
                    val arr = obj.optJSONArray("items") ?: JSONArray()
                    (0 until arr.length()).mapNotNull { idx ->
                        val item = arr.optJSONObject(idx) ?: return@mapNotNull null
                        val id = item.optString("id").ifBlank { item.optString("url") }
                        val title = item.optString("title").ifBlank { item.optString("name") }
                        if (id.isBlank() || title.isBlank()) return@mapNotNull null
                        MediaSummary(
                            id = "${providerId}:$id",
                            providerId = providerId,
                            providerName = name,
                            title = title,
                            url = item.optString("url").ifBlank { id },
                            type = MediaType.ANIME,
                            posterUrl = item.optString("image").ifBlank { item.optString("cover") }.takeIf { it.isNotBlank() }
                        )
                    }
                }
            }

        override suspend fun load(url: String): Result<MediaDetails> = withContext(ioDispatcher) {
            runCatching {
                val call = """
                    (async function() {
                      var p = new Provider();
                      var eps = await p.findEpisodes(${JSONObject.quote(url)});
                      var settings = typeof p.getSettings === 'function' ? p.getSettings() : {};
                      return { episodes: Array.isArray(eps) ? eps : [], servers: (settings && settings.episodeServers) || [] };
                    })()
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = plugin.id,
                    scraperId = plugin.internalName,
                    setupScript = buildSeanimeHostSetup(),
                    scriptCode = scriptCode,
                    callScript = call
                )
                val serversArr = obj.optJSONArray("servers") ?: JSONArray()
                val defaultServer = (0 until serversArr.length())
                    .mapNotNull { serversArr.optString(it).takeIf(String::isNotBlank) }
                    .firstOrNull() ?: "default"
                val arr = obj.optJSONArray("episodes") ?: JSONArray()
                val episodes = (0 until arr.length()).mapNotNull { idx ->
                    val ep = arr.optJSONObject(idx) ?: return@mapNotNull null
                    val epId = ep.optString("id").ifBlank { ep.optString("url") }
                    if (epId.isBlank()) return@mapNotNull null
                    val epNum = ep.optInt("number", idx + 1)
                    val payload = JSONObject()
                        .put("id", epId)
                        .put("url", ep.optString("url").ifBlank { epId })
                        .put("number", epNum)
                        .put("server", defaultServer)
                        .toString()
                    Episode(
                        id = epId,
                        name = ep.optString("title").ifBlank { "Episode $epNum" },
                        season = 1,
                        episodeNumber = epNum,
                        dataUrl = payload
                    )
                }
                MediaDetails(
                    id = url,
                    providerId = providerId,
                    providerName = name,
                    title = url.substringAfterLast('/').replace('-', ' ').ifBlank { name },
                    url = url,
                    type = MediaType.ANIME,
                    episodes = episodes
                )
            }
        }

        override suspend fun getLinks(data: String): Result<ResolvedLinks> = withContext(ioDispatcher) {
            runCatching {
                val epObj = runCatching { JSONObject(data) }.getOrElse { JSONObject().put("id", data).put("url", data).put("number", 1).put("server", "default") }
                val serverName = epObj.optString("server").ifBlank { "default" }
                val call = """
                    (async function() {
                      var p = new Provider();
                      var settings = typeof p.getSettings === 'function' ? p.getSettings() : {};
                      var servers = (settings && Array.isArray(settings.episodeServers) && settings.episodeServers.length)
                        ? settings.episodeServers : [${JSONObject.quote(serverName)}];
                      var allSources = [];
                      var allSubs = [];
                      for (var i = 0; i < Math.min(servers.length, 3); i++) {
                        try {
                          var res = await p.findEpisodeServer($epObj, servers[i]);
                          if (!res) continue;
                          var hdrs = res.headers || {};
                          var vs = Array.isArray(res.videoSources) ? res.videoSources : [];
                          for (var j = 0; j < vs.length; j++) {
                            var s = vs[j];
                            if (s && s.url) {
                              allSources.push({
                                url: s.url,
                                quality: s.quality || servers[i] || 'Auto',
                                type: s.type || '',
                                server: res.server || servers[i],
                                headers: hdrs
                              });
                              if (Array.isArray(s.subtitles)) {
                                for (var k = 0; k < s.subtitles.length; k++) allSubs.push(s.subtitles[k]);
                              }
                            }
                          }
                        } catch (_) {}
                      }
                      return { sources: allSources, subtitles: allSubs };
                    })()
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = plugin.id,
                    scraperId = plugin.internalName,
                    setupScript = buildSeanimeHostSetup(),
                    scriptCode = scriptCode,
                    callScript = call
                )
                val sourcesArr = obj.optJSONArray("sources") ?: JSONArray()
                val streams = (0 until sourcesArr.length()).mapNotNull { idx ->
                    val s = sourcesArr.optJSONObject(idx) ?: return@mapNotNull null
                    val url = s.optString("url")
                    if (url.isBlank()) return@mapNotNull null
                    val hdrsObj = s.optJSONObject("headers")
                    val headers = buildMap {
                        hdrsObj?.keys()?.forEach { k -> put(k, hdrsObj.optString(k)) }
                    }
                    val typeStr = s.optString("type").lowercase()
                    val fmt = when {
                        typeStr == "m3u8" || url.contains(".m3u8", true) -> StreamFormat.HLS
                        typeStr == "mp4" || url.contains(".mp4", true) -> StreamFormat.MP4
                        typeStr == "dash" || url.contains(".mpd", true) -> StreamFormat.DASH
                        else -> StreamFormat.OTHER
                    }
                    StreamSource(
                        id = "${providerId}_s_$idx",
                        providerId = providerId,
                        providerName = name,
                        extractorName = s.optString("server").ifBlank { name },
                        url = url,
                        qualityLabel = s.optString("quality").ifBlank { "Auto" },
                        format = fmt,
                        headers = headers,
                        referer = headers["Referer"]
                    )
                }
                val subsArr = obj.optJSONArray("subtitles") ?: JSONArray()
                val subtitles = (0 until subsArr.length()).mapNotNull { idx ->
                    val sub = subsArr.optJSONObject(idx) ?: return@mapNotNull null
                    val subUrl = sub.optString("url")
                    if (subUrl.isBlank()) return@mapNotNull null
                    SubtitleTrack(
                        url = subUrl,
                        language = sub.optString("language").ifBlank { "en" },
                        label = sub.optString("language").ifBlank { "Subtitle" }
                    )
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
        override val sourceId: String = "seanime_manga:${ext.packageName}"
        override val extensionId: String = ext.id
        override val name: String = ext.name
        override val lang: String = ext.lang
        override val baseUrl: String = ext.sources.firstOrNull()?.baseUrl.orEmpty()

        override suspend fun getPopular(page: Int): Result<MangaCatalogPage> =
            search("a", page)

        override suspend fun getLatest(page: Int): Result<MangaCatalogPage> =
            search("one", page)

        override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> =
            withContext(ioDispatcher) {
                runCatching {
                    val call = """
                        (async function() {
                          var p = new Provider();
                          var res = await p.search({ query: ${JSONObject.quote(query)} });
                          return { items: Array.isArray(res) ? res : [] };
                        })()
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
                        val item = arr.optJSONObject(idx) ?: return@mapNotNull null
                        val id = item.optString("id")
                        val title = item.optString("title")
                        if (id.isBlank() || title.isBlank()) return@mapNotNull null
                        MangaSummary(
                            id = "${sourceId}:$id",
                            extensionId = extensionId,
                            sourceId = sourceId,
                            sourceName = name,
                            title = title,
                            url = id,
                            coverUrl = item.optString("image").takeIf { it.isNotBlank() }
                        )
                    }
                    MangaCatalogPage(items = items, hasNextPage = false)
                }
            }

        override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> =
            getChapters(manga).map { chapters ->
                MangaDetails(
                    summary = manga,
                    description = manga.description.orEmpty(),
                    genres = emptyList(),
                    chapters = chapters
                )
            }

        override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
            withContext(ioDispatcher) {
                runCatching {
                    val call = """
                        (async function() {
                          var p = new Provider();
                          var res = await p.findChapters(${JSONObject.quote(manga.url)});
                          return { chapters: Array.isArray(res) ? res : [] };
                        })()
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
                        val chNum = ch.optString("chapter").toFloatOrNull() ?: (idx + 1).toFloat()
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
                    val call = """
                        (async function() {
                          var p = new Provider();
                          var res = await p.findChapterPages(${JSONObject.quote(chapter.url)});
                          return { pages: Array.isArray(res) ? res : [] };
                        })()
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
         * Strips TypeScript type-only syntax (interfaces, type aliases, parameter/return types,
         * `as Type` assertions, access modifiers) so Seanime `.ts` extensions run natively in QuickJS.
         */
        fun transpileTypeScriptToJs(raw: String): String {
            var code = raw
            // Remove triple-slash reference directives
            code = code.replace(Regex("""(?m)^\s*///\s*<reference[^\r\n]*$"""), "")
            // Remove standalone `interface Foo { ... }` blocks (non-nested braces)
            code = code.replace(Regex("""(?ms)^\s*(?:export\s+)?interface\s+\w+[^{]*\{[^{}]*\}"""), "")
            // Remove single-line `type Foo = ...;`
            code = code.replace(Regex("""(?m)^\s*(?:export\s+)?type\s+\w+\s*=[^\r\n;]+;?\s*$"""), "")
            // Strip access modifiers & readonly inside classes
            code = code.replace(Regex("""\b(?:public|private|protected|readonly)\s+(?=[A-Za-z_$])"""), "")
            // Strip `: Type` on parameters and typed local declarations (conservative pattern)
            code = code.replace(Regex("""(\b[A-Za-z_$][\w$]*\??)\s*:\s*(?:string|number|boolean|any|void|unknown|never|Record<[^>]+>|Array<[^>]+>|Promise<[^>]+>|[A-Z][\w$]*(?:\[\])?(?:\s*\|\s*(?:null|undefined|string|number|boolean|[A-Z][\w$]*))*)"""), "$1")
            // Strip return types after `): ReturnType {`
            code = code.replace(Regex("""\)\s*:\s*(?:Promise<[^>]+>|[A-Z][\w$<>[\]| ]*|string|number|boolean|any|void)\s*\{"""), ") {")
            // Strip `as Type` assertions
            code = code.replace(Regex("""\s+as\s+(?:string|number|boolean|any|unknown|[A-Z][\w$]*(?:\[\])?)"""), "")
            return code
        }

        fun buildSeanimeHostSetup(): String = """
            var global = globalThis;
            var __seanimeStore = {};
            global.${'$'}storage = {
              get: function(k) { return __seanimeStore[k]; },
              set: function(k, v) { __seanimeStore[k] = v; },
              remove: function(k) { delete __seanimeStore[k]; },
              clear: function() { __seanimeStore = {}; }
            };
            global.LoadDoc = function(html) {
              var ${'$'} = global.cheerio.load(String(html || ''));
              function wrap(sel) {
                var obj = function(q) { return wrap(${'$'}(q)); };
                obj.find = obj.Find = function(q) { return wrap(sel.find(q)); };
                obj.text = obj.Text = function() { return sel.text(); };
                obj.html = obj.Html = function() { return sel.html() || ''; };
                obj.attr = obj.Attr = function(k) { return sel.attr(k) || ''; };
                obj.attrs = obj.Attrs = function() { return (sel[0] && sel[0].attribs) || {}; };
                obj.first = obj.First = function() { return wrap(sel.first()); };
                obj.last = obj.Last = function() { return wrap(sel.last()); };
                obj.eq = obj.Eq = function(i) { return wrap(sel.eq(i)); };
                obj.length = obj.Length = function() { return sel.length; };
                obj.children = obj.Children = function(q) { return wrap(q ? sel.children(q) : sel.children()); };
                obj.parent = obj.Parent = function() { return wrap(sel.parent()); };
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
