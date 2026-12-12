// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.suwatte

import android.util.Log
import com.kestrel.core.di.IoDispatcher
import com.kestrel.core.network.KestrelCookieJar
import com.kestrel.domain.model.MangaCatalogPage
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaPage
import com.kestrel.domain.model.MangaPluginKind
import com.kestrel.domain.model.MangaSummary
import com.kestrel.domain.model.NovelChapterContent
import com.kestrel.domain.provider.MangaSourceProvider
import com.kestrel.pluginhost.nuvio.NuvioJsEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unified Main-App-Architecture Runtime Engine for:
 * 1. **Suwatte** (`.stt` ZIP archives containing `index.js`) — V7 (`SourcePackage.bootstrap()`, `HttpClient`, `NetworkClient` constructor) + V5/V6 fallback, for both Manga and Novels
 * 2. **Paperback** (v0.9 `index.js` & v0.8 `source.js`) — full `Application.*` + `App.*` host bridge, `initialise()`, v0.9 `DiscoverSection` & `SourceManga` signatures + v0.8 fallback
 * 3. **Aidoku** (`.aix` ZIP archives containing `Payload/main.wasm` + `Payload/source.json`) — real Chicory WebAssembly runtime ([AidokuWasmRuntime]) with graceful HTML fallback
 */
@Singleton
class SuwattePaperbackAidokuEngine @Inject constructor(
    private val jsEngine: NuvioJsEngine,
    private val okHttpClient: OkHttpClient,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val mangaProviders = ConcurrentHashMap<String, MangaSourceProvider>()
    private val novelProviders = ConcurrentHashMap<String, NovelCapableProvider>()

    interface NovelCapableProvider : MangaSourceProvider {
        suspend fun loadNovelChapterContent(chapter: MangaChapter): Result<NovelChapterContent>
    }

    fun registerExtension(ext: MangaExtensionMetadata, localFile: File): MangaSourceProvider {
        val provider: MangaSourceProvider = when (ext.pluginKind) {
            MangaPluginKind.SUWATTE,
            MangaPluginKind.SUWATTE_NOVEL -> {
                val script = extractSuwatteScript(localFile)
                SuwatteProvider(ext, script, jsEngine, ioDispatcher)
            }

            MangaPluginKind.PAPERBACK,
            MangaPluginKind.PAPERBACK_NOVEL -> {
                val script = localFile.readText()
                PaperbackProvider(ext, script, jsEngine, ioDispatcher)
            }

            MangaPluginKind.AIDOKU -> {
                val sourceJson = extractAidokuSourceJson(localFile)
                AidokuProvider(ext, localFile, sourceJson, okHttpClient, ioDispatcher)
            }

            else -> error("Unsupported kind ${ext.pluginKind} for SuwattePaperbackAidokuEngine")
        }

        if (ext.isNovelExtension && provider is NovelCapableProvider) {
            novelProviders[ext.id] = provider
        } else {
            mangaProviders[ext.id] = provider
        }
        return provider
    }

    fun unload(extensionId: String) {
        mangaProviders.remove(extensionId)
        novelProviders.remove(extensionId)
    }

    fun getAllMangaProviders(): List<MangaSourceProvider> = mangaProviders.values.toList()
    fun getAllNovelProviders(): List<NovelCapableProvider> = novelProviders.values.toList()

    fun findMangaProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        mangaProviders[extensionId] ?: mangaProviders.values.firstOrNull {
            it.sourceId == sourceId || it.extensionId == extensionId
        }

    fun findNovelProvider(extensionId: String, sourceId: String): NovelCapableProvider? =
        novelProviders[extensionId] ?: novelProviders.values.firstOrNull {
            it.sourceId == sourceId || it.extensionId == extensionId
        }

    // ==================== 1. SUWATTE (.stt) RUNTIME ====================

    private class SuwatteProvider(
        private val ext: MangaExtensionMetadata,
        private val scriptCode: String,
        private val jsEngine: NuvioJsEngine,
        private val ioDispatcher: CoroutineDispatcher
    ) : NovelCapableProvider {
        override val sourceId: String = "suwatte:${ext.packageName}"
        override val extensionId: String = ext.id
        override val name: String = ext.name
        override val lang: String = ext.lang
        override val baseUrl: String = ext.sources.firstOrNull()?.baseUrl.orEmpty()

        override suspend fun getPopular(page: Int): Result<MangaCatalogPage> =
            queryDirectory(query = "", page = page, sortId = "popular")

        override suspend fun getLatest(page: Int): Result<MangaCatalogPage> =
            queryDirectory(query = "", page = page, sortId = "latest")

        override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> =
            queryDirectory(query = query, page = page, sortId = "")

        private suspend fun queryDirectory(query: String, page: Int, sortId: String): Result<MangaCatalogPage> =
            withContext(ioDispatcher) {
                runCatching {
                    val qJson = JSONObject.quote(query)
                    val sortJson = JSONObject.quote(sortId)
                    val call = """
                        (async function() {
                          try {
                            var target = await __resolveSuwatteTarget();
                            var items = [];
                            var isLast = true;
                            var queryStr = $qJson;
                            var sortMode = $sortJson;
                            var pageNum = $page;

                            if (queryStr && queryStr.length > 0) {
                              if (typeof target.getSearchResults === 'function') {
                                var sr = await target.getSearchResults({ query: queryStr, page: pageNum, filters: {} }, pageNum);
                                if (sr && Array.isArray(sr.items)) { items = sr.items; isLast = !sr.hasNextPage; }
                                else if (sr && Array.isArray(sr.results)) { items = sr.results; isLast = !!sr.isLastPage; }
                                else if (Array.isArray(sr)) { items = sr; }
                              } else if (typeof target.getDirectory === 'function') {
                                var dr = await target.getDirectory({ query: queryStr, page: pageNum });
                                if (dr && Array.isArray(dr.results)) { items = dr.results; isLast = !!dr.isLastPage; }
                                else if (dr && Array.isArray(dr.items)) { items = dr.items; isLast = !dr.hasNextPage; }
                              }
                            } else {
                              // Suwatte V7: getHomePage() -> feeds[] -> getItemList(list, page) or inline items
                              if (typeof target.getHomePage === 'function') {
                                try {
                                  var home = await target.getHomePage();
                                  var feeds = (home && Array.isArray(home.feeds)) ? home.feeds : (Array.isArray(home) ? home : []);
                                  // Pick matching feed (latest vs popular) or first available feed
                                  var picked = null;
                                  for (var fi = 0; fi < feeds.length; fi++) {
                                    var fd = feeds[fi];
                                    var ft = String((fd && (fd.title || fd.id)) || '').toLowerCase();
                                    if (sortMode === 'latest' && (ft.indexOf('latest') >= 0 || ft.indexOf('recent') >= 0 || ft.indexOf('new') >= 0 || ft.indexOf('update') >= 0)) {
                                      picked = fd; break;
                                    }
                                    if (sortMode === 'popular' && (ft.indexOf('popular') >= 0 || ft.indexOf('trending') >= 0 || ft.indexOf('top') >= 0 || ft.indexOf('hot') >= 0)) {
                                      picked = fd; break;
                                    }
                                  }
                                  if (!picked && feeds.length > 0) picked = feeds[0];
                                  var orderedFeeds = picked ? [picked].concat(feeds.filter(function(f){ return f !== picked; })) : feeds;
                                  for (var oi = 0; oi < orderedFeeds.length && items.length === 0; oi++) {
                                    var f = orderedFeeds[oi];
                                    if (!f) continue;
                                    if (f.content && Array.isArray(f.content.items) && f.content.items.length > 0 && pageNum === 1) {
                                      items = f.content.items;
                                      isLast = true;
                                    } else if (f.content && f.content.list && typeof target.getItemList === 'function') {
                                      var lr = await target.getItemList(f.content.list, pageNum);
                                      if (lr && Array.isArray(lr.items) && lr.items.length > 0) {
                                        items = lr.items;
                                        isLast = !lr.hasNextPage;
                                      } else if (Array.isArray(lr) && lr.length > 0) {
                                        items = lr;
                                      }
                                    } else if (Array.isArray(f.items) && f.items.length > 0 && pageNum === 1) {
                                      items = f.items;
                                    }
                                  }
                                } catch (_) {}
                              }
                              // Fallback: V7 getItemList directly with sortMode key
                              if (items.length === 0 && typeof target.getItemList === 'function') {
                                try {
                                  var lr2 = await target.getItemList({ key: sortMode || 'popular', id: sortMode || 'popular' }, pageNum);
                                  if (lr2 && Array.isArray(lr2.items)) { items = lr2.items; isLast = !lr2.hasNextPage; }
                                } catch (_) {}
                              }
                              // Fallback: V5/V6 getDirectory
                              if (items.length === 0 && typeof target.getDirectory === 'function') {
                                try {
                                  var dr2 = await target.getDirectory({ query: '', page: pageNum, listId: sortMode || 'popular', sort: { id: sortMode || 'popular' } });
                                  if (dr2 && Array.isArray(dr2.results)) { items = dr2.results; isLast = !!dr2.isLastPage; }
                                  else if (dr2 && Array.isArray(dr2.items)) { items = dr2.items; isLast = !dr2.hasNextPage; }
                                } catch (_) {}
                              }
                              // Fallback: V5/V6 getSectionsForPage + resolvePageSection
                              if (items.length === 0 && typeof target.getSectionsForPage === 'function') {
                                try {
                                  var secs = await target.getSectionsForPage({ id: 'home' });
                                  if (Array.isArray(secs) && secs.length > 0) {
                                    for (var si = 0; si < secs.length && items.length === 0; si++) {
                                      var sec = secs[si];
                                      if (sec && Array.isArray(sec.items) && sec.items.length > 0) {
                                        items = sec.items;
                                      } else if (sec && typeof target.resolvePageSection === 'function') {
                                        var rsec = await target.resolvePageSection({ id: 'home' }, sec.id);
                                        if (rsec && Array.isArray(rsec.items) && rsec.items.length > 0) items = rsec.items;
                                      }
                                    }
                                  }
                                } catch (_) {}
                              }
                              // Fallback: V7 getSearchResults with empty query
                              if (items.length === 0 && typeof target.getSearchResults === 'function') {
                                try {
                                  var sr2 = await target.getSearchResults({ query: '', page: pageNum, filters: {} }, pageNum);
                                  if (sr2 && Array.isArray(sr2.items)) { items = sr2.items; isLast = !sr2.hasNextPage; }
                                  else if (sr2 && Array.isArray(sr2.results)) { items = sr2.results; isLast = !!sr2.isLastPage; }
                                } catch (_) {}
                              }
                            }
                            __nuvioResult({ items: items, isLastPage: isLast });
                          } catch (e) {
                            __nuvioResult({ items: [], isLastPage: true, error: String((e && e.message) || e) });
                          }
                        })();
                    """.trimIndent()
                    val obj = jsEngine.evaluateCustomScript(
                        pluginId = ext.id,
                        scraperId = ext.packageName,
                        setupScript = buildSuwatteHostSetup(baseUrl),
                        scriptCode = scriptCode,
                        callScript = call,
                        timeoutMs = 30_000L
                    )
                    val arr = obj.optJSONArray("items") ?: JSONArray()
                    val items = (0 until arr.length()).mapNotNull { idx ->
                        val it = arr.optJSONObject(idx) ?: return@mapNotNull null
                        val contentId = it.optString("id")
                            .ifBlank { it.optString("contentId") }
                            .ifBlank { it.optString("slug") }
                            .ifBlank { it.optString("url") }
                        val title = it.optString("title").ifBlank { it.optString("name") }
                        if (contentId.isBlank() || title.isBlank()) return@mapNotNull null
                        val cover = extractCoverUrl(it)
                        MangaSummary(
                            id = "${sourceId}:$contentId",
                            sourceId = sourceId,
                            extensionId = ext.id,
                            sourceName = name,
                            title = title,
                            url = contentId,
                            coverUrl = cover,
                            coverHeaders = buildCoverHeaders(cover, baseUrl)
                        )
                    }
                    if (items.isEmpty()) {
                        val err = obj.optString("error")
                        if (err.isNotBlank()) error(err)
                    }
                    MangaCatalogPage(items = items, hasNextPage = !obj.optBoolean("isLastPage", true) && items.isNotEmpty())
                }
            }

        override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = withContext(ioDispatcher) {
            runCatching {
                val idJson = JSONObject.quote(manga.url)
                val call = """
                    (async function() {
                      try {
                        var target = await __resolveSuwatteTarget();
                        var detail = (typeof target.getContent === 'function') ? await target.getContent($idJson) : {};
                        var chapters = [];
                        if (typeof target.getChapters === 'function') {
                          chapters = await target.getChapters($idJson);
                        } else if (detail && Array.isArray(detail.chapters)) {
                          chapters = detail.chapters;
                        }
                        if (!Array.isArray(chapters) && chapters && Array.isArray(chapters.chapters)) {
                          chapters = chapters.chapters;
                        }
                        __nuvioResult({ detail: detail || {}, chapters: Array.isArray(chapters) ? chapters : [] });
                      } catch (e) {
                        __nuvioResult({ detail: {}, chapters: [], error: String((e && e.message) || e) });
                      }
                    })();
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = ext.id,
                    scraperId = ext.packageName,
                    setupScript = buildSuwatteHostSetup(baseUrl),
                    scriptCode = scriptCode,
                    callScript = call,
                    timeoutMs = 30_000L
                )
                val detail = obj.optJSONObject("detail") ?: JSONObject()
                val chArr = obj.optJSONArray("chapters") ?: JSONArray()
                val genres = mutableListOf<String>()
                val props = detail.optJSONArray("properties") ?: JSONArray()
                for (i in 0 until props.length()) {
                    val tags = props.optJSONObject(i)?.optJSONArray("tags") ?: continue
                    for (t in 0 until tags.length()) {
                        tags.optJSONObject(t)?.optString("title")?.takeIf { it.isNotBlank() }?.let(genres::add)
                    }
                }
                val directTags = detail.optJSONArray("tags") ?: detail.optJSONArray("genres") ?: JSONArray()
                for (i in 0 until directTags.length()) {
                    val v = directTags.opt(i)
                    when (v) {
                        is String -> if (v.isNotBlank()) genres.add(v)
                        is JSONObject -> v.optString("title").ifBlank { v.optString("name") }.takeIf { it.isNotBlank() }?.let(genres::add)
                    }
                }
                val chapters = (0 until chArr.length()).mapNotNull { idx ->
                    val ch = chArr.optJSONObject(idx) ?: return@mapNotNull null
                    val chId = ch.optString("id").ifBlank { ch.optString("chapterId") }.ifBlank { ch.optString("url") }
                    if (chId.isBlank()) return@mapNotNull null
                    val num = ch.optDouble("number", (idx + 1).toDouble()).toFloat()
                    MangaChapter(
                        id = "${sourceId}:ch:$chId",
                        name = ch.optString("title").ifBlank { "Chapter $num" },
                        url = "${manga.url}||$chId",
                        chapterNumber = num
                    )
                }
                val cover = extractCoverUrl(detail) ?: manga.coverUrl
                MangaDetails(
                    summary = manga.copy(
                        title = detail.optString("title").ifBlank { manga.title },
                        coverUrl = cover,
                        author = detail.optJSONArray("creators")?.optString(0)?.takeIf { it.isNotBlank() }
                            ?: detail.optJSONArray("authors")?.optString(0)?.takeIf { it.isNotBlank() }
                            ?: manga.author
                    ),
                    description = detail.optString("summary").ifBlank { detail.optString("description") }.takeIf { it.isNotBlank() },
                    genres = genres.distinct(),
                    chapters = chapters
                )
            }
        }

        override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
            getDetails(manga).map { it.chapters }

        override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> = withContext(ioDispatcher) {
            runCatching {
                val (contentId, chapterId) = splitSuwatteChapter(chapter.url)
                val cidJson = JSONObject.quote(contentId)
                val chidJson = JSONObject.quote(chapterId)
                val call = """
                    (async function() {
                      try {
                        var target = await __resolveSuwatteTarget();
                        var res = null;
                        if (typeof target.getChapterPages === 'function') {
                          res = await target.getChapterPages($cidJson, $chidJson);
                        } else if (typeof target.getChapterData === 'function') {
                          res = await target.getChapterData($cidJson, $chidJson);
                        }
                        var pages = [];
                        if (Array.isArray(res)) pages = res;
                        else if (res && Array.isArray(res.pages)) pages = res.pages;
                        __nuvioResult({ pages: pages });
                      } catch (e) {
                        __nuvioResult({ pages: [], error: String((e && e.message) || e) });
                      }
                    })();
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = ext.id,
                    scraperId = ext.packageName,
                    setupScript = buildSuwatteHostSetup(baseUrl),
                    scriptCode = scriptCode,
                    callScript = call,
                    timeoutMs = 30_000L
                )
                val arr = obj.optJSONArray("pages") ?: JSONArray()
                (0 until arr.length()).mapNotNull { idx ->
                    val raw = arr.opt(idx)
                    val url = when (raw) {
                        is String -> raw
                        is JSONObject -> raw.optString("url").ifBlank { raw.optString("image") }
                        else -> ""
                    }
                    if (url.isBlank()) return@mapNotNull null
                    val hdrs = LinkedHashMap<String, String>()
                    hdrs["User-Agent"] = KestrelCookieJar.getEffectiveUserAgent(url)
                    if (baseUrl.isNotBlank()) hdrs["Referer"] = baseUrl
                    if (raw is JSONObject) {
                        raw.optJSONObject("headers")?.let { h ->
                            h.keys().forEach { k -> hdrs[k] = h.optString(k) }
                        }
                    }
                    MangaPage(index = idx, imageUrl = url, headers = hdrs)
                }
            }
        }

        override suspend fun loadNovelChapterContent(chapter: MangaChapter): Result<NovelChapterContent> =
            withContext(ioDispatcher) {
                runCatching {
                    val (contentId, chapterId) = splitSuwatteChapter(chapter.url)
                    val cidJson = JSONObject.quote(contentId)
                    val chidJson = JSONObject.quote(chapterId)
                    val call = """
                        (async function() {
                          try {
                            var target = await __resolveSuwatteTarget();
                            var text = '';
                            if (typeof target.getChapterText === 'function') {
                              var r = await target.getChapterText($cidJson, $chidJson);
                              text = typeof r === 'string' ? r : ((r && (r.text || r.html || r.content)) || '');
                            } else if (typeof target.getChapterData === 'function') {
                              var d = await target.getChapterData($cidJson, $chidJson);
                              text = (d && (d.text || d.html || d.content)) || '';
                              if (!text && d && Array.isArray(d.pages)) {
                                text = d.pages.map(function(p){ return (typeof p === 'string') ? p : (p.raw || p.text || ''); }).join('\n\n');
                              }
                            }
                            __nuvioResult({ text: String(text || '') });
                          } catch (e) {
                            __nuvioResult({ text: '', error: String((e && e.message) || e) });
                          }
                        })();
                    """.trimIndent()
                    val obj = jsEngine.evaluateCustomScript(
                        pluginId = ext.id,
                        scraperId = ext.packageName,
                        setupScript = buildSuwatteHostSetup(baseUrl),
                        scriptCode = scriptCode,
                        callScript = call,
                        timeoutMs = 30_000L
                    )
                    val rawText = obj.optString("text")
                    val paragraphs = htmlToParagraphs(rawText)
                    require(paragraphs.isNotEmpty()) {
                        obj.optString("error").ifBlank { "No novel text returned by $name" }
                    }
                    NovelChapterContent(
                        chapterId = chapter.id,
                        chapterTitle = chapter.name,
                        chapterNumberLabel = "Chapter ${chapter.chapterNumber.toInt().coerceAtLeast(1)}",
                        paragraphs = paragraphs
                    )
                }
            }

        private fun splitSuwatteChapter(encoded: String): Pair<String, String> =
            if ("||" in encoded) encoded.substringBefore("||") to encoded.substringAfter("||")
            else encoded to encoded
    }

    // ==================== 2. PAPERBACK (v0.8 & v0.9) RUNTIME ====================

    private class PaperbackProvider(
        private val ext: MangaExtensionMetadata,
        private val scriptCode: String,
        private val jsEngine: NuvioJsEngine,
        private val ioDispatcher: CoroutineDispatcher
    ) : NovelCapableProvider {
        override val sourceId: String = "paperback:${ext.packageName}"
        override val extensionId: String = ext.id
        override val name: String = ext.name
        override val lang: String = ext.lang
        override val baseUrl: String = ext.sources.firstOrNull()?.baseUrl.orEmpty()

        override suspend fun getPopular(page: Int): Result<MangaCatalogPage> =
            queryPaperback(query = "", page = page, preferLatest = false)

        override suspend fun getLatest(page: Int): Result<MangaCatalogPage> =
            queryPaperback(query = "", page = page, preferLatest = true)

        override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> =
            queryPaperback(query = query, page = page, preferLatest = false)

        private suspend fun queryPaperback(query: String, page: Int, preferLatest: Boolean): Result<MangaCatalogPage> =
            withContext(ioDispatcher) {
                runCatching {
                    val qJson = JSONObject.quote(query)
                    val prefLatestJs = if (preferLatest) "true" else "false"
                    val call = """
                        (async function() {
                          try {
                            var src = await __resolvePaperbackSource();
                            var results = [];
                            var hasNext = false;
                            var queryStr = $qJson;
                            var pageNum = $page;
                            var meta = pageNum > 1 ? { page: pageNum } : undefined;

                            if (queryStr && queryStr.length > 0 && typeof src.getSearchResults === 'function') {
                              var r = await src.getSearchResults({ title: queryStr, includedTags: [], excludedTags: [], filters: [] }, meta);
                              results = (r && (r.items || r.results)) || (Array.isArray(r) ? r : []);
                              hasNext = !!(r && r.metadata);
                            } else {
                              if (typeof src.getDiscoverSections === 'function' && typeof src.getDiscoverSectionItems === 'function') {
                                try {
                                  var secs = await __pbWithTimeout(Promise.resolve(src.getDiscoverSections()), 12000);
                                  if (Array.isArray(secs) && secs.length > 0) {
                                    // Skip Paperback 0.9 DiscoverSectionType.genres (4) & genre/tag-only sections
                                    var mangaSecs = secs.filter(function(s) {
                                      if (!s) return false;
                                      var t = String(s.type !== undefined ? s.type : '').toLowerCase();
                                      if (s.type === 4 || t === '4' || t === 'genres') return false;
                                      var sid = String(s.id || s.title || '').toLowerCase();
                                      return sid.indexOf('genre') < 0 && sid.indexOf('tag') < 0;
                                    });
                                    if (mangaSecs.length === 0) mangaSecs = secs;
                                    var picked = null;
                                    for (var i = 0; i < mangaSecs.length; i++) {
                                      var st = String((mangaSecs[i] && (mangaSecs[i].title || mangaSecs[i].id)) || '').toLowerCase();
                                      if ($prefLatestJs && (st.indexOf('latest') >= 0 || st.indexOf('recent') >= 0 || st.indexOf('update') >= 0 || st.indexOf('new') >= 0)) {
                                        picked = mangaSecs[i]; break;
                                      }
                                      if (!$prefLatestJs && (st.indexOf('popular') >= 0 || st.indexOf('trending') >= 0 || st.indexOf('hot') >= 0 || st.indexOf('featured') >= 0)) {
                                        picked = mangaSecs[i]; break;
                                      }
                                    }
                                    var ordered = picked ? [picked].concat(mangaSecs.filter(function(s){ return s !== picked; })) : mangaSecs;
                                    for (var oi = 0; oi < ordered.length && results.length === 0; oi++) {
                                      try {
                                        var sr = await __pbWithTimeout(Promise.resolve(src.getDiscoverSectionItems(ordered[oi], meta)), 18000);
                                        var items = (sr && (sr.items || sr.results)) || (Array.isArray(sr) ? sr : []);
                                        if (items.length > 0) {
                                          results = items;
                                          hasNext = !!(sr && sr.metadata);
                                        }
                                      } catch (_) {}
                                    }
                                  }
                                } catch (_) {}
                              }
                              if (results.length === 0 && typeof src.getHomePageSections === 'function') {
                                try {
                                  var collected = [];
                                  await __pbWithTimeout(Promise.resolve(src.getHomePageSections(function(section) {
                                    if (section && Array.isArray(section.items)) {
                                      collected = collected.concat(section.items);
                                    }
                                  })), 18000);
                                  results = collected;
                                } catch (_) {}
                              }
                              if (results.length === 0 && typeof src.getSearchResults === 'function') {
                                try {
                                  var r2 = await __pbWithTimeout(Promise.resolve(src.getSearchResults({ title: '', includedTags: [], excludedTags: [], filters: [] }, meta)), 18000);
                                  results = (r2 && (r2.items || r2.results)) || (Array.isArray(r2) ? r2 : []);
                                  hasNext = !!(r2 && r2.metadata);
                                } catch (_) {}
                              }
                            }

                            __nuvioResult({ items: Array.isArray(results) ? results : [], hasNextPage: hasNext });
                          } catch (e) {
                            __nuvioResult({ items: [], hasNextPage: false, error: String((e && e.message) || e) });
                          }
                        })();
                    """.trimIndent()
                    val obj = jsEngine.evaluateCustomScript(
                        pluginId = ext.id,
                        scraperId = ext.packageName,
                        setupScript = buildPaperbackHostSetup(baseUrl),
                        scriptCode = scriptCode,
                        callScript = call,
                        timeoutMs = 30_000L
                    )
                    val arr = obj.optJSONArray("items") ?: JSONArray()
                    val items = (0 until arr.length()).mapNotNull { idx ->
                        val it = arr.optJSONObject(idx) ?: return@mapNotNull null
                        val id = it.optString("mangaId")
                            .ifBlank { it.optString("id") }
                            .ifBlank { it.optString("url") }
                        val title = when (val t = it.opt("title")) {
                            is JSONObject -> t.optString("text")
                            is String -> t
                            else -> ""
                        }
                        if (id.isBlank() || title.isBlank()) return@mapNotNull null
                        val cover = it.optString("imageUrl")
                            .ifBlank { it.optString("image") }
                            .ifBlank { it.optString("thumbnailUrl") }
                            .takeIf { s -> s.isNotBlank() }
                        MangaSummary(
                            id = "${sourceId}:$id",
                            sourceId = sourceId,
                            extensionId = ext.id,
                            sourceName = name,
                            title = title,
                            url = id,
                            coverUrl = cover,
                            coverHeaders = buildCoverHeaders(cover, baseUrl)
                        )
                    }
                    if (items.isEmpty()) {
                        val err = obj.optString("error")
                        if (err.isNotBlank()) error(err)
                    }
                    MangaCatalogPage(items = items, hasNextPage = obj.optBoolean("hasNextPage", false))
                }
            }

        override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = withContext(ioDispatcher) {
            runCatching {
                val idJson = JSONObject.quote(manga.url)
                val titleJson = JSONObject.quote(manga.title)
                val call = """
                    (async function() {
                      try {
                        var src = await __resolvePaperbackSource();
                        var detail = (typeof src.getMangaDetails === 'function')
                          ? await src.getMangaDetails($idJson)
                          : {};
                        var chapters = [];
                        if (typeof src.getChapters === 'function') {
                          var sourceMangaArg = (detail && detail.mangaId)
                            ? detail
                            : { mangaId: $idJson, mangaInfo: (detail && detail.mangaInfo) || { primaryTitle: $titleJson, secondaryTitles: [], thumbnailUrl: '', synopsis: '', tagGroups: [] } };
                          try {
                            // Paperback v0.9 expects SourceManga object; v0.8 expects string mangaId
                            chapters = await src.getChapters(sourceMangaArg);
                          } catch (e1) {
                            chapters = await src.getChapters($idJson);
                          }
                          if (!Array.isArray(chapters) || chapters.length === 0) {
                            try {
                              var alt = await src.getChapters($idJson);
                              if (Array.isArray(alt) && alt.length > 0) chapters = alt;
                            } catch (_) {}
                          }
                        }
                        __nuvioResult({ detail: detail || {}, chapters: Array.isArray(chapters) ? chapters : [] });
                      } catch (e) {
                        __nuvioResult({ detail: {}, chapters: [], error: String((e && e.message) || e) });
                      }
                    })();
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = ext.id,
                    scraperId = ext.packageName,
                    setupScript = buildPaperbackHostSetup(baseUrl),
                    scriptCode = scriptCode,
                    callScript = call,
                    timeoutMs = 30_000L
                )
                val detail = obj.optJSONObject("detail") ?: JSONObject()
                val info = detail.optJSONObject("mangaInfo") ?: detail
                val chArr = obj.optJSONArray("chapters") ?: JSONArray()
                val chapters = (0 until chArr.length()).mapNotNull { idx ->
                    val ch = chArr.optJSONObject(idx) ?: return@mapNotNull null
                    val chId = ch.optString("chapterId").ifBlank { ch.optString("id") }
                    if (chId.isBlank()) return@mapNotNull null
                    val num = ch.optDouble("chapNum", ch.optDouble("number", (idx + 1).toDouble())).toFloat()
                    MangaChapter(
                        id = "${sourceId}:ch:$chId",
                        name = ch.optString("title").ifBlank { ch.optString("name") }.ifBlank { "Chapter $num" },
                        url = "${manga.url}||$chId",
                        chapterNumber = num
                    )
                }
                val title = info.optString("primaryTitle")
                    .ifBlank { info.optJSONArray("titles")?.optString(0).orEmpty() }
                    .ifBlank { manga.title }
                val cover = info.optString("thumbnailUrl")
                    .ifBlank { info.optString("image") }
                    .takeIf { it.isNotBlank() } ?: manga.coverUrl
                val desc = info.optString("synopsis")
                    .ifBlank { info.optString("desc") }
                    .takeIf { it.isNotBlank() }
                MangaDetails(
                    summary = manga.copy(
                        title = title,
                        coverUrl = cover,
                        author = info.optString("author").takeIf { it.isNotBlank() } ?: manga.author
                    ),
                    artist = info.optString("artist").takeIf { it.isNotBlank() },
                    description = desc,
                    chapters = chapters
                )
            }
        }

        override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
            getDetails(manga).map { it.chapters }

        override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> = withContext(ioDispatcher) {
            runCatching {
                val (mangaId, chapterId) = if ("||" in chapter.url) {
                    chapter.url.substringBefore("||") to chapter.url.substringAfter("||")
                } else {
                    chapter.url to chapter.url
                }
                val midJson = JSONObject.quote(mangaId)
                val chidJson = JSONObject.quote(chapterId)
                val call = """
                    (async function() {
                      try {
                        var src = await __resolvePaperbackSource();
                        var res = null;
                        if (typeof src.getChapterDetails === 'function') {
                          var chObj = { chapterId: $chidJson, id: $chidJson, sourceManga: { mangaId: $midJson } };
                          try {
                            // Paperback v0.9 takes a single Chapter object; v0.8 takes (mangaId, chapterId)
                            if (src.getChapterDetails.length >= 2) {
                              res = await src.getChapterDetails($midJson, $chidJson);
                            } else {
                              res = await src.getChapterDetails(chObj);
                            }
                          } catch (e1) {
                            try {
                              res = await src.getChapterDetails(chObj);
                            } catch (e2) {
                              res = await src.getChapterDetails($midJson, $chidJson);
                            }
                          }
                        }
                        var pages = (res && Array.isArray(res.pages)) ? res.pages : [];
                        __nuvioResult({ pages: pages, text: (res && (res.text || res.html)) || '' });
                      } catch (e) {
                        __nuvioResult({ pages: [], text: '', error: String((e && e.message) || e) });
                      }
                    })();
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = ext.id,
                    scraperId = ext.packageName,
                    setupScript = buildPaperbackHostSetup(baseUrl),
                    scriptCode = scriptCode,
                    callScript = call,
                    timeoutMs = 30_000L
                )
                val arr = obj.optJSONArray("pages") ?: JSONArray()
                (0 until arr.length()).mapNotNull { idx ->
                    val url = arr.optString(idx)
                    if (url.isBlank()) return@mapNotNull null
                    val hdrs = buildMap {
                        put("User-Agent", KestrelCookieJar.getEffectiveUserAgent(url))
                        if (baseUrl.isNotBlank()) put("Referer", baseUrl)
                    }
                    MangaPage(index = idx, imageUrl = url, headers = hdrs)
                }
            }
        }

        override suspend fun loadNovelChapterContent(chapter: MangaChapter): Result<NovelChapterContent> =
            withContext(ioDispatcher) {
                runCatching {
                    val pages = getPages(chapter).getOrDefault(emptyList())
                    val joined = pages.joinToString("\n\n") { it.imageUrl }
                    val paragraphs = htmlToParagraphs(joined)
                    require(paragraphs.isNotEmpty()) { "No novel text returned by $name" }
                    NovelChapterContent(
                        chapterId = chapter.id,
                        chapterTitle = chapter.name,
                        chapterNumberLabel = "Chapter ${chapter.chapterNumber.toInt().coerceAtLeast(1)}",
                        paragraphs = paragraphs
                    )
                }
            }
    }

    // ==================== 3. AIDOKU (.aix) WASM RUNTIME ====================

    private class AidokuProvider(
        private val ext: MangaExtensionMetadata,
        private val aixFile: File,
        private val sourceJson: JSONObject,
        private val okHttpClient: OkHttpClient,
        private val ioDispatcher: CoroutineDispatcher
    ) : MangaSourceProvider {
        override val sourceId: String = "aidoku:${ext.packageName}"
        override val extensionId: String = ext.id
        override val name: String = ext.name
        override val lang: String = ext.lang
        override val baseUrl: String = sourceJson.optJSONObject("info")?.optString("url")
            ?.ifBlank { sourceJson.optJSONObject("info")?.optJSONArray("urls")?.optString(0).orEmpty() }
            ?.ifBlank { ext.sources.firstOrNull()?.baseUrl.orEmpty() }
            .orEmpty()
            .trimEnd('/')

        private val wasmRuntime: AidokuWasmRuntime by lazy {
            AidokuWasmRuntime(aixFile, okHttpClient)
        }

        override suspend fun getPopular(page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
            runCatching {
                val wasmRes = wasmRuntime.getPopularOrHome(page, preferLatest = false)
                if (wasmRes.entries.isNotEmpty()) {
                    MangaCatalogPage(
                        items = wasmRes.entries.map { it.toMangaSummary() },
                        hasNextPage = wasmRes.hasNextPage
                    )
                } else {
                    MangaCatalogPage(emptyList(), false)
                }
            }.recoverCatching { err ->
                Log.w(TAG, "Aidoku WASM getPopular failed for $name: ${err.message}")
                if (baseUrl.isNotBlank() && err.message?.contains("missing", ignoreCase = true) == true) {
                    scrapeGenericCatalog(baseUrl, page)
                } else {
                    throw err
                }
            }
        }

        override suspend fun getLatest(page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
            runCatching {
                val wasmRes = wasmRuntime.getPopularOrHome(page, preferLatest = true)
                if (wasmRes.entries.isNotEmpty()) {
                    MangaCatalogPage(
                        items = wasmRes.entries.map { it.toMangaSummary() },
                        hasNextPage = wasmRes.hasNextPage
                    )
                } else {
                    getPopular(page).getOrThrow()
                }
            }
        }

        override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
            runCatching {
                val wasmRes = wasmRuntime.search(query, page)
                MangaCatalogPage(
                    items = wasmRes.entries.map { it.toMangaSummary() },
                    hasNextPage = wasmRes.hasNextPage
                )
            }
        }

        override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = withContext(ioDispatcher) {
            runCatching {
                val updated = runCatching {
                    wasmRuntime.getMangaUpdate(manga.url, manga.title, needsDetails = true, needsChapters = true)
                }.onFailure {
                    Log.w(TAG, "Aidoku WASM getMangaUpdate failed for $name: ${it.message}")
                }.getOrNull()

                if (updated != null && (updated.chapters.isNotEmpty() || !updated.description.isNullOrBlank())) {
                    val chapters = updated.chapters.mapIndexed { idx, ch ->
                        val chNum = ch.chapterNumber ?: (idx + 1).toFloat()
                        val chName = buildString {
                            if (ch.volumeNumber != null && ch.volumeNumber > 0f) {
                                append("Vol.${ch.volumeNumber.toString().removeSuffix(".0")} ")
                            }
                            append("Ch.${chNum.toString().removeSuffix(".0")}")
                            if (!ch.title.isNullOrBlank()) append(" - ${ch.title}")
                        }
                        MangaChapter(
                            id = "${sourceId}:ch:${ch.key}",
                            name = chName,
                            url = "${manga.url}||${ch.key}",
                            chapterNumber = chNum,
                            dateUploadEpochMs = (ch.dateUploaded ?: 0L) * 1000L,
                            scanlator = ch.scanlators.joinToString(", ").takeIf { it.isNotBlank() }
                        )
                    }
                    return@runCatching MangaDetails(
                        summary = manga.copy(
                            title = updated.title.ifBlank { manga.title },
                            coverUrl = updated.cover?.takeIf { it.isNotBlank() } ?: manga.coverUrl,
                            author = updated.authors.joinToString(", ").takeIf { it.isNotBlank() } ?: manga.author
                        ),
                        artist = updated.artists.joinToString(", ").takeIf { it.isNotBlank() },
                        description = updated.description?.takeIf { it.isNotBlank() },
                        genres = updated.tags,
                        chapters = chapters
                    )
                }

                // Fallback HTML scraping if URL is absolute HTTP(S)
                if (manga.url.startsWith("http://") || manga.url.startsWith("https://")) {
                    val html = fetchHtml(manga.url)
                    val doc = Jsoup.parse(html, manga.url)
                    val desc = doc.selectFirst(".summary__content, .entry-content, .description, [itemprop=description]")?.text()
                    val chapters = doc.select("li.wp-manga-chapter a, .chapter-list a, a[href*=chapter]")
                        .mapIndexedNotNull { idx, a ->
                            val href = a.absUrl("href")
                            val title = a.text().trim()
                            if (href.isBlank() || title.isBlank()) return@mapIndexedNotNull null
                            MangaChapter(
                                id = "${sourceId}:ch:$href",
                                name = title,
                                url = "${manga.url}||$href",
                                chapterNumber = Regex("(\\d+(?:\\.\\d+)?)").find(title)?.groupValues?.get(1)?.toFloatOrNull()
                                    ?: (idx + 1).toFloat()
                            )
                        }.distinctBy { it.url }
                    return@runCatching MangaDetails(summary = manga, description = desc, chapters = chapters)
                }

                MangaDetails(summary = manga, chapters = emptyList())
            }
        }

        override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
            getDetails(manga).map { it.chapters }

        override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> = withContext(ioDispatcher) {
            runCatching {
                val (mangaKey, chapterKey) = if ("||" in chapter.url) {
                    chapter.url.substringBefore("||") to chapter.url.substringAfter("||")
                } else {
                    "" to chapter.url
                }
                val wasmPages = runCatching { wasmRuntime.getPageList(mangaKey, chapterKey) }
                    .onFailure { Log.w(TAG, "Aidoku WASM getPageList failed for $name: ${it.message}") }
                    .getOrNull()
                if (!wasmPages.isNullOrEmpty()) {
                    val mapped = wasmPages.mapIndexedNotNull { idx, pg ->
                        val url = pg.url?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                        val hdrs = LinkedHashMap(pg.headers)
                        if (hdrs.keys.none { it.equals("Referer", true) || it.equals("Authorization", true) }) {
                            val wasmImgHeaders = runCatching {
                                wasmRuntime.getImageHeaders(url)
                            }.getOrDefault(emptyMap())
                            wasmImgHeaders.forEach { (k, v) ->
                                if (k.isNotBlank() && v.isNotBlank() && hdrs.keys.none { it.equals(k, true) }) {
                                    hdrs[k] = v
                                }
                            }
                        }
                        if (hdrs.keys.none { it.equals("User-Agent", true) }) {
                            hdrs["User-Agent"] = KestrelCookieJar.getEffectiveUserAgent(url)
                        }
                        if (baseUrl.startsWith("http") && hdrs.keys.none { it.equals("Referer", true) }) {
                            hdrs["Referer"] = baseUrl
                        }
                        MangaPage(index = idx, imageUrl = url, headers = hdrs)
                    }
                    if (mapped.isNotEmpty()) return@runCatching mapped
                }

                if (chapterKey.startsWith("http://") || chapterKey.startsWith("https://")) {
                    val html = fetchHtml(chapterKey)
                    val doc = Jsoup.parse(html, chapterKey)
                    return@runCatching doc.select(".reading-content img, #readerarea img, .chapter-content img, img[data-src]")
                        .mapIndexedNotNull { idx, img ->
                            val src = img.absUrl("data-src").ifBlank { img.absUrl("src") }
                            if (src.isBlank() || src.startsWith("data:")) return@mapIndexedNotNull null
                            MangaPage(
                                index = idx,
                                imageUrl = src,
                                headers = mapOf(
                                    "User-Agent" to KestrelCookieJar.getEffectiveUserAgent(src),
                                    "Referer" to chapterKey
                                )
                            )
                        }
                }
                emptyList()
            }
        }

        private fun AidokuWasmRuntime.AidokuManga.toMangaSummary(): MangaSummary {
            val cleanCover = cover?.takeIf { it.isNotBlank() }
            return MangaSummary(
                id = "${sourceId}:$key",
                sourceId = sourceId,
                extensionId = ext.id,
                sourceName = name,
                title = title.ifBlank { key },
                url = key,
                coverUrl = cleanCover,
                coverHeaders = buildCoverHeaders(cleanCover, baseUrl)
            )
        }

        private fun scrapeGenericCatalog(url: String, page: Int): MangaCatalogPage {
            val targetUrl = if (page > 1) "$url/page/$page/" else url
            val html = fetchHtml(targetUrl)
            val doc = Jsoup.parse(html, targetUrl)
            val items = doc.select("a:has(img)")
                .mapNotNull { a ->
                    val href = a.absUrl("href")
                    val img = a.selectFirst("img")
                    val cover = img?.absUrl("data-src")?.ifBlank { img.absUrl("src") }
                    val title = a.attr("title").ifBlank { img?.attr("alt").orEmpty() }.ifBlank { a.text() }.trim()
                    if (href.isBlank() || title.length < 2 || cover.isNullOrBlank()) return@mapNotNull null
                    MangaSummary(
                        id = "${sourceId}:$href",
                        sourceId = sourceId,
                        extensionId = ext.id,
                        sourceName = name,
                        title = title,
                        url = href,
                        coverUrl = cover
                    )
                }.distinctBy { it.url }.take(40)
            return MangaCatalogPage(items = items, hasNextPage = items.size >= 12)
        }

        private fun fetchHtml(url: String): String {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", KestrelCookieJar.getEffectiveUserAgent(url))
                .build()
            return okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code} loading $url")
                resp.body?.string().orEmpty()
            }
        }
    }

    companion object {
        private const val TAG = "SuwattePaperbackAidoku"

        private fun buildCoverHeaders(coverUrl: String?, siteBaseUrl: String): Map<String, String> {
            val url = coverUrl?.takeIf { it.startsWith("http") } ?: return emptyMap()
            return buildMap {
                put("User-Agent", KestrelCookieJar.getEffectiveUserAgent(url))
                if (siteBaseUrl.startsWith("http")) {
                    put("Referer", siteBaseUrl)
                }
            }
        }

        private fun extractCoverUrl(obj: JSONObject): String? {
            val direct = obj.opt("coverImage") ?: obj.opt("cover") ?: obj.opt("image") ?: obj.opt("thumbnail")
            return when (direct) {
                is String -> direct.takeIf { it.isNotBlank() }
                is JSONObject -> direct.optString("url").ifBlank { direct.optString("src") }.takeIf { it.isNotBlank() }
                else -> null
            }
        }

        private fun htmlToParagraphs(raw: String): List<String> {
            val doc = Jsoup.parse(raw)
            val pEls = doc.select("p, div, br")
            val fromP = doc.select("p")
                .map { it.text().trim() }
                .filter { it.isNotBlank() }
            if (fromP.isNotEmpty()) return fromP
            return doc.text()
                .split(Regex("\\r?\\n+"))
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .ifEmpty {
                    if (pEls.isEmpty() && raw.isNotBlank()) listOf(raw.trim()) else emptyList()
                }
        }

        private fun extractSuwatteScript(sttFile: File): String {
            val head = ByteArray(2)
            sttFile.inputStream().use { it.read(head) }
            if (head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) {
                ZipFile(sttFile).use { zip ->
                    val entry = zip.getEntry("index.js")
                        ?: zip.entries().asSequence().firstOrNull { it.name.endsWith(".js") }
                        ?: error("Suwatte .stt archive missing index.js")
                    return zip.getInputStream(entry).bufferedReader().use { it.readText() }
                }
            }
            return sttFile.readText()
        }

        private fun extractAidokuSourceJson(aixFile: File): JSONObject = runCatching {
            ZipFile(aixFile).use { zip ->
                val entry = zip.getEntry("Payload/source.json") ?: zip.getEntry("source.json")
                if (entry != null) {
                    JSONObject(zip.getInputStream(entry).bufferedReader().use { it.readText() })
                } else {
                    JSONObject()
                }
            }
        }.getOrElse { JSONObject() }

        private fun buildSuwatteHostSetup(siteBaseUrl: String): String = """
            var global = globalThis;
            var __suwStore = {};
            var __suwUa = ${JSONObject.quote(KestrelCookieJar.getEffectiveUserAgent(siteBaseUrl))};
            global.ObjectStore = {
              get: async function(k) { return __suwStore[k]; },
              set: async function(k, v) { __suwStore[k] = v; },
              remove: async function(k) { delete __suwStore[k]; },
              string: async function(k) { return __suwStore[k] == null ? null : String(__suwStore[k]); },
              boolean: async function(k) { return __suwStore[k] == null ? null : Boolean(__suwStore[k]); },
              number: async function(k) { return __suwStore[k] == null ? null : Number(__suwStore[k]); },
              stringArray: async function(k) { return Array.isArray(__suwStore[k]) ? __suwStore[k] : null; }
            };
            global.SecureStore = global.ObjectStore;

            function __makeHeaderBox(init) {
              var map = {};
              if (init && typeof init === 'object') {
                Object.keys(init).forEach(function(k) {
                  if (init[k] !== undefined && init[k] !== null) map[k] = String(init[k]);
                });
              }
              var box = {
                get: function(k) {
                  var lk = String(k).toLowerCase();
                  var ks = Object.keys(map);
                  for (var i = 0; i < ks.length; i++) if (ks[i].toLowerCase() === lk) return map[ks[i]];
                  return null;
                },
                set: function(k, v) { map[k] = String(v); },
                has: function(k) { return box.get(k) !== null; },
                delete: function(k) {
                  var lk = String(k).toLowerCase();
                  Object.keys(map).forEach(function(ek) { if (ek.toLowerCase() === lk) delete map[ek]; });
                },
                toObject: function() { return Object.assign({}, map); },
                forEach: function(cb) { Object.keys(map).forEach(function(k) { cb(map[k], k); }); }
              };
              Object.keys(map).forEach(function(k) { box[k] = map[k]; });
              return box;
            }

            function __resolveSuwUrl(baseUrl, url) {
              var u = String(url || '');
              if (!baseUrl || /^https?:\/\//i.test(u)) return u;
              var b = String(baseUrl).replace(/\/+$/, '');
              return u.charAt(0) === '/' ? (b + u) : (b + '/' + u);
            }

            function __makeSuwatteClient(cfg) {
              cfg = cfg || {};
              var baseUrl = cfg.baseUrl || cfg.baseURL || '';
              var defaultHeaders = Object.assign({ 'User-Agent': __suwUa }, cfg.headers || {});
              var reqInterceptors = Array.isArray(cfg.requestTransformers) ? cfg.requestTransformers.slice() : [];
              var resInterceptors = Array.isArray(cfg.responseTransformers) ? cfg.responseTransformers.slice() : [];

              async function exec(reqInput) {
                var req = (typeof reqInput === 'string') ? { url: reqInput, method: 'GET' } : Object.assign({}, reqInput || {});
                req.method = (req.method || 'GET').toUpperCase();
                req.url = __resolveSuwUrl(baseUrl, req.url || '');
                var mergedHeaders = Object.assign({}, defaultHeaders, (req.headers && typeof req.headers.toObject === 'function') ? req.headers.toObject() : (req.headers || {}));
                req.headers = __makeHeaderBox(mergedHeaders);

                for (var ri = 0; ri < reqInterceptors.length; ri++) {
                  if (typeof reqInterceptors[ri] === 'function') {
                    var outReq = await reqInterceptors[ri](req);
                    if (outReq) req = outReq;
                  }
                }

                var finalUrl = __resolveSuwUrl(baseUrl, req.url || '');
                if (req.params && typeof req.params === 'object') {
                  var qs = Object.keys(req.params)
                    .filter(function(k) { return req.params[k] !== undefined && req.params[k] !== null; })
                    .map(function(k) { return encodeURIComponent(k) + '=' + encodeURIComponent(String(req.params[k])); })
                    .join('&');
                  if (qs) finalUrl += (finalUrl.indexOf('?') >= 0 ? '&' : '?') + qs;
                }

                var sendHeaders = (req.headers && typeof req.headers.toObject === 'function') ? req.headers.toObject() : (req.headers || {});
                var opts = { method: req.method || 'GET', headers: sendHeaders };
                if (req.body !== undefined && req.body !== null) {
                  opts.body = typeof req.body === 'string' ? req.body : JSON.stringify(req.body);
                }

                var resp = await global.fetch(finalUrl, opts);
                var text = resp ? await resp.text() : '';
                var status = resp ? (resp.status || 200) : 0;
                var rawHdrs = (resp && resp.headers) || {};
                var resObj = {
                  ok: status >= 200 && status < 300,
                  status: status,
                  statusText: (resp && resp.statusText) || '',
                  url: finalUrl,
                  data: text,
                  headers: __makeHeaderBox(rawHdrs),
                  request: req,
                  text: async function() { return text; },
                  json: async function() { return JSON.parse(text || '{}'); }
                };

                for (var si = 0; si < resInterceptors.length; si++) {
                  if (typeof resInterceptors[si] === 'function') {
                    var outRes = await resInterceptors[si](resObj);
                    if (outRes) resObj = outRes;
                  }
                }
                return resObj;
              }

              var client = {
                request: exec,
                get: function(url, config) { return exec(Object.assign({}, config || {}, { url: url, method: 'GET' })); },
                post: function(url, config) { return exec(Object.assign({}, config || {}, { url: url, method: 'POST' })); },
                put: function(url, config) { return exec(Object.assign({}, config || {}, { url: url, method: 'PUT' })); },
                delete: function(url, config) { return exec(Object.assign({}, config || {}, { url: url, method: 'DELETE' })); },
                interceptors: {
                  request: { use: function(fn) { if (typeof fn === 'function') reqInterceptors.push(fn); return reqInterceptors.length - 1; } },
                  response: { use: function(fn) { if (typeof fn === 'function') resInterceptors.push(fn); return resInterceptors.length - 1; } }
                }
              };
              return client;
            }

            // Suwatte V7 HttpClient constructor
            global.HttpClient = function HttpClient(cfg) {
              return __makeSuwatteClient(cfg);
            };
            // Suwatte V5/V6/V7 NetworkClient: works BOTH as `new NetworkClient(cfg)` AND `NetworkClient.get(...)`
            var __defaultSuwClient = __makeSuwatteClient({});
            function NetworkClient(cfg) {
              return __makeSuwatteClient(cfg);
            }
            NetworkClient.request = __defaultSuwClient.request;
            NetworkClient.get = __defaultSuwClient.get;
            NetworkClient.post = __defaultSuwClient.post;
            NetworkClient.put = __defaultSuwClient.put;
            NetworkClient.delete = __defaultSuwClient.delete;
            global.NetworkClient = NetworkClient;

            global.NetworkClientBuilder = function() {
              var reqT = [];
              var resT = [];
              var hdrs = {};
              var b = {
                addRequestInterceptor: function(fn) { if (typeof fn === 'function') reqT.push(fn); return b; },
                addResponseInterceptor: function(fn) { if (typeof fn === 'function') resT.push(fn); return b; },
                setRateLimit: function() { return b; },
                setAuthorizationToken: function(tok) { if (tok) hdrs['Authorization'] = tok; return b; },
                setHeader: function(k, v) { hdrs[k] = v; return b; },
                setMaxRetries: function() { return b; },
                setStatusValidator: function() { return b; },
                build: function() { return __makeSuwatteClient({ headers: hdrs, requestTransformers: reqT, responseTransformers: resT }); }
              };
              return b;
            };

            global.__resolveSuwatteTarget = async function() {
              var pkg = (typeof SourcePackage !== 'undefined' && SourcePackage)
                || global.SourcePackage
                || ((typeof module !== 'undefined' && module.exports) ? module.exports : null);
              if (!pkg) throw new Error('Suwatte bundle did not export SourcePackage');
              if (typeof pkg.bootstrap === 'function') {
                var booted = await pkg.bootstrap();
                if (booted) return booted;
              }
              if (pkg.Target) {
                return typeof pkg.Target === 'function' ? new pkg.Target() : pkg.Target;
              }
              if (pkg.default) {
                if (typeof pkg.default.bootstrap === 'function') return await pkg.default.bootstrap();
                if (pkg.default.Target) return pkg.default.Target;
                return typeof pkg.default === 'function' ? new pkg.default() : pkg.default;
              }
              throw new Error('Suwatte bundle did not export SourcePackage.bootstrap() or SourcePackage.Target');
            };
        """.trimIndent()

        private fun buildPaperbackHostSetup(siteBaseUrl: String): String = """
            var global = globalThis;
            if (!global.__kestrelPbStateByExt) global.__kestrelPbStateByExt = {};
            var __pbState = (global.SCRAPER_SETTINGS && typeof global.SCRAPER_SETTINGS === 'object') ? Object.assign({}, global.SCRAPER_SETTINGS) : {};
            var __pbSecureState = {};
            var __pbInterceptors = [];
            var __pbUa = ${JSONObject.quote(KestrelCookieJar.getEffectiveUserAgent(siteBaseUrl))};

            function __decodeHtmlEntities(str) {
              return String(str || '')
                .replace(/&amp;/g, '&')
                .replace(/&lt;/g, '<')
                .replace(/&gt;/g, '>')
                .replace(/&quot;/g, '"')
                .replace(/&#39;/g, "'")
                .replace(/&#x([0-9a-fA-F]+);/g, function(_, h) { return String.fromCharCode(parseInt(h, 16)); })
                .replace(/&#(\d+);/g, function(_, d) { return String.fromCharCode(parseInt(d, 10)); });
            }

            global.__pbWithTimeout = function(promise, ms) {
              return new Promise(function(resolve, reject) {
                var settled = false;
                var timer = setTimeout(function() {
                  if (!settled) { settled = true; reject(new Error('Paperback source timed out')); }
                }, ms || 22000);
                Promise.resolve(promise).then(function(v) {
                  if (!settled) { settled = true; clearTimeout(timer); resolve(v); }
                }, function(err) {
                  if (!settled) { settled = true; clearTimeout(timer); reject(err); }
                });
              });
            };
            global.DiscoverSectionType = {
              featured: 0,
              prominentCarousel: 1,
              simpleCarousel: 2,
              chapterUpdates: 3,
              genres: 4
            };
            global.ContentRating = {
              EVERYONE: 'EVERYONE',
              MATURE: 'MATURE',
              ADULT: 'ADULT'
            };
            global.BasicRateLimiter = function(id, opts) {
              this.id = id || 'rateLimiter';
              this.opts = opts || {};
              this.interceptRequest = async function(req) { return req; };
              this.interceptResponse = async function(req, res, data) { return data; };
              this.registerInterceptor = function() {
                global.Application.registerInterceptor(this.id, this);
              };
            };
            global.PaperbackInterceptor = function(id) {
              this.id = id || 'interceptor';
              this.interceptRequest = async function(req) { return req; };
              this.interceptResponse = async function(req, res, data) { return data; };
              this.registerInterceptor = function() {
                global.Application.registerInterceptor(this.id, this);
              };
            };
            global.Form = function() {
              this.getSections = function() { return []; };
              this.reloadForm = function() {};
            };
            global.Section = function(props, rows) { return { props: props || {}, rows: rows || [] }; };
            global.LabelRow = function(id, props) { return Object.assign({ id: id, type: 'label' }, props || {}); };
            global.ToggleRow = function(id, props) { return Object.assign({ id: id, type: 'toggle' }, props || {}); };
            global.SelectRow = function(id, props) { return Object.assign({ id: id, type: 'select' }, props || {}); };
            global.InputRow = function(id, props) { return Object.assign({ id: id, type: 'input' }, props || {}); };
            global.ButtonRow = function(id, props) { return Object.assign({ id: id, type: 'button' }, props || {}); };
            global.NavigationRow = function(id, props) { return Object.assign({ id: id, type: 'navigation' }, props || {}); };
            global.OAuthButtonRow = function(id, props) { return Object.assign({ id: id, type: 'oauth' }, props || {}); };
            global.URLBuilder = function(base) {
              this._base = String(base || '').replace(/\/+$/, '');
              this._paths = [];
              this._query = [];
              this.setHost = function(h) { this._base = String(h || '').replace(/\/+$/, ''); return this; };
              this.addPathComponent = function(p) {
                var clean = String(p || '').replace(/^\/+|\/+$/g, '');
                if (clean) this._paths.push(clean);
                return this;
              };
              this.setQueryItem = function(k, v) {
                if (v !== undefined && v !== null) this._query.push([String(k), String(v)]);
                return this;
              };
              this.toString = this.build = function() {
                var u = this._base + (this._paths.length ? '/' + this._paths.join('/') : '');
                if (this._query.length) {
                  u += (u.indexOf('?') >= 0 ? '&' : '?') + this._query.map(function(q) {
                    return encodeURIComponent(q[0]) + '=' + encodeURIComponent(q[1]);
                  }).join('&');
                }
                return u;
              };
            };

            global.Application = {
              Selector: function(target, fn) { return { target: target, fn: fn }; },
              SelectorRegistry: { register: function() {} },
              getDefaultUserAgent: async function() { return __pbUa; },
              sleep: function(secs) { return new Promise(function(r) { setTimeout(r, Math.min(Number(secs || 0), 3) * 1000); }); },
              decodeHTMLEntities: __decodeHtmlEntities,
              arrayBufferToUTF8String: function(buf) {
                if (typeof buf === 'string') return buf;
                if (buf && typeof buf.byteLength === 'number') {
                  if (typeof global.TextDecoder === 'function') {
                    try { return new global.TextDecoder().decode(buf); } catch (_) {}
                  }
                  var bytes = new Uint8Array(buf);
                  var s = '';
                  for (var i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i]);
                  try { return decodeURIComponent(escape(s)); } catch (_) { return s; }
                }
                return String(buf || '');
              },
              utf8StringToArrayBuffer: function(str) {
                var s = String(str || '');
                if (typeof global.TextEncoder === 'function') {
                  try { return new global.TextEncoder().encode(s).buffer; } catch (_) {}
                }
                var buf = new Uint8Array(s.length);
                for (var i = 0; i < s.length; i++) buf[i] = s.charCodeAt(i) & 0xff;
                return buf.buffer;
              },
              base64Encode: function(s) {
                if (typeof btoa === 'function') return btoa(String(s || ''));
                if (global.Buffer) return global.Buffer.from(String(s || ''), 'utf8').toString('base64');
                return String(s || '');
              },
              base64Decode: function(s) {
                if (typeof atob === 'function') return atob(String(s || ''));
                if (global.Buffer) return global.Buffer.from(String(s || ''), 'base64').toString('utf8');
                return String(s || '');
              },
              invalidateSearchFilters: function() {},
              getAllStateKeys: function() { return Object.keys(__pbState); },
              resetAllState: function() { __pbState = {}; },
              getState: function(k) { return __pbState[k]; },
              setState: function(v, k) { __pbState[k] = v; },
              getSecureState: function(k) { return __pbSecureState[k]; },
              setSecureState: function(v, k) { __pbSecureState[k] = v; },
              registerInterceptor: function(id, interceptor) {
                if (interceptor) __pbInterceptors.push({ id: id, interceptor: interceptor });
              },
              unregisterInterceptor: function(id) {
                __pbInterceptors = __pbInterceptors.filter(function(x) { return x.id !== id; });
              },
              registerSearchFilter: function() {},
              unregisterSearchFilter: function() {},
              formDidChange: function() {},
              createForm: function(o) { return o || {}; },
              scheduleRequest: async function(req) {
                var r = Object.assign({}, req || {});
                r.headers = Object.assign({ 'User-Agent': __pbUa }, r.headers || {});
                for (var i = 0; i < __pbInterceptors.length; i++) {
                  var ic = __pbInterceptors[i].interceptor;
                  if (ic && typeof ic.interceptRequest === 'function') {
                    try { r = (await ic.interceptRequest(r)) || r; } catch (_) {}
                  }
                }
                var url = r.url || '';
                if (r.param) url += String(r.param);
                if (r.params !== undefined && r.params !== null) {
                  if (typeof r.params === 'string' && r.params.length > 0) {
                    var sp = r.params;
                    url += (url.indexOf('?') >= 0 ? '&' : '?') + sp.replace(/^[?&]+/, '');
                  } else if (typeof r.params === 'object') {
                    var qParts = [];
                    Object.keys(r.params).forEach(function(pk) {
                      var pv = r.params[pk];
                      if (pv !== undefined && pv !== null) {
                        qParts.push(encodeURIComponent(pk) + '=' + encodeURIComponent(String(pv)));
                      }
                    });
                    if (qParts.length > 0) url += (url.indexOf('?') >= 0 ? '&' : '?') + qParts.join('&');
                  }
                }
                if (r.cookies) {
                  var cookiePairs = [];
                  if (Array.isArray(r.cookies)) {
                    r.cookies.forEach(function(c) {
                      if (c && c.name) cookiePairs.push(c.name + '=' + (c.value || ''));
                    });
                  } else if (typeof r.cookies === 'object') {
                    Object.keys(r.cookies).forEach(function(ck) {
                      cookiePairs.push(ck + '=' + String(r.cookies[ck]));
                    });
                  }
                  if (cookiePairs.length > 0) {
                    r.headers['Cookie'] = r.headers['Cookie']
                      ? (r.headers['Cookie'] + '; ' + cookiePairs.join('; '))
                      : cookiePairs.join('; ');
                  }
                }
                var opts = { method: r.method || 'GET', headers: r.headers || {} };
                if (r.body !== undefined && r.body !== null) {
                  if (typeof r.body === 'string') {
                    opts.body = r.body;
                  } else if (r.body instanceof ArrayBuffer || ArrayBuffer.isView(r.body)) {
                    opts.body = global.Application.arrayBufferToUTF8String(r.body);
                  } else if (r.headers && String(r.headers['Content-Type'] || r.headers['content-type'] || '').indexOf('x-www-form-urlencoded') >= 0) {
                    opts.body = new global.URLSearchParams(r.body).toString();
                  } else {
                    opts.body = JSON.stringify(r.body);
                  }
                }
                var resp = await global.fetch(url, opts);
                var text = resp ? await resp.text() : '';
                var respMeta = {
                  url: (resp && resp.url) || url,
                  status: resp ? (resp.status || 200) : 0,
                  headers: (resp && resp.headers) || {}
                };
                var bufData = global.Application.utf8StringToArrayBuffer(text);
                var data = bufData;
                for (var j = 0; j < __pbInterceptors.length; j++) {
                  var ic2 = __pbInterceptors[j].interceptor;
                  if (ic2 && typeof ic2.interceptResponse === 'function') {
                    try {
                      var outIc = await ic2.interceptResponse(r, respMeta, data);
                      if (outIc !== undefined && outIc !== null) data = outIc;
                    } catch (_) {}
                  }
                }
                return [respMeta, data];
              }
            };

            global.App = {
              createRequest: function(o) { return o || {}; },
              createRequestManager: function() {
                return {
                  schedule: async function(req) {
                    var res = await global.Application.scheduleRequest(req);
                    var strData = typeof res[1] === 'string'
                      ? res[1]
                      : global.Application.arrayBufferToUTF8String(res[1]);
                    return { data: strData, status: res[0].status, headers: res[0].headers };
                  }
                };
              },
              createPartialSourceManga: function(o) { return o || {}; },
              createSourceManga: function(o) { return o || {}; },
              createMangaInfo: function(o) { return o || {}; },
              createChapter: function(o) { return o || {}; },
              createChapterDetails: function(o) { return o || {}; },
              createHomeSection: function(o) { return o || {}; },
              createPagedResults: function(o) { return o || {}; },
              createTag: function(o) { return o || {}; },
              createTagSection: function(o) { return o || {}; },
              createDUISection: function(o) { return o || {}; }
            };

            function __isPaperbackInstance(v) {
              return !!(v && typeof v === 'object' && (
                typeof v.getMangaDetails === 'function' ||
                typeof v.getSearchResults === 'function' ||
                typeof v.getDiscoverSections === 'function' ||
                typeof v.getHomePageSections === 'function'
              ));
            }

            global.__resolvePaperbackSource = async function() {
              var inst = null;
              var containers = [];
              if (typeof source !== 'undefined' && source) containers.push(source);
              if (typeof Sources !== 'undefined' && Sources) containers.push(Sources);
              if (typeof module !== 'undefined' && module.exports) containers.push(module.exports);

              for (var ci = 0; ci < containers.length && !inst; ci++) {
                var c = containers[ci];
                if (__isPaperbackInstance(c)) { inst = c; break; }
                if (c.Target && __isPaperbackInstance(c.Target)) { inst = c.Target; break; }
                if (c.default) {
                  var d = typeof c.default === 'function' ? new c.default(global.cheerio) : c.default;
                  if (__isPaperbackInstance(d)) { inst = d; break; }
                }
                // Paperback 0.9 exports `var source = { AllManga: new Id, AllMangaExtension: Id }`
                var keys = Object.keys(c);
                for (var ki = 0; ki < keys.length; ki++) {
                  var val = c[keys[ki]];
                  if (__isPaperbackInstance(val)) { inst = val; break; }
                }
                if (!inst) {
                  for (var kf = 0; kf < keys.length; kf++) {
                    var fn = c[keys[kf]];
                    if (typeof fn === 'function') {
                      try {
                        var candidate = new fn(global.cheerio);
                        if (__isPaperbackInstance(candidate)) { inst = candidate; break; }
                      } catch (_) {}
                    }
                  }
                }
              }

              if (!inst) throw new Error('Paperback bundle did not export a Source instance');
              if (typeof inst.initialise === 'function') {
                try { await inst.initialise(); } catch (_) {}
              } else if (typeof inst.initialize === 'function') {
                try { await inst.initialize(); } catch (_) {}
              }
              return inst;
            };
        """.trimIndent()
    }
}
