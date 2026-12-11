// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.suwatte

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
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unified Main-App-Architecture Runtime Engine for:
 * - **Suwatte** (`.stt` JavaScript runner bundles via `SourcePackage.Target` + `NetworkClient` + `ObjectStore`)
 * - **Paperback** (v0.8 `Sources.*` / `App.*` and v0.9 `source.*` / `Application.*` bundles)
 * - **Aidoku** (`.aix` archive extractor + `Payload/source.json` + Madara/MangaStream/HeanCMS/generic HTML+API bridge)
 *
 * Automatically supports both Manga (`getPages`) and Novel (`loadNovelChapterContent`) extensions so
 * Manga sources route to Kestrel's Manga tab and Novel sources route to Kestrel's Novel tab.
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
            MangaPluginKind.SUWATTE_NOVEL -> SuwatteProvider(
                ext = ext,
                scriptCode = localFile.readText(),
                jsEngine = jsEngine,
                ioDispatcher = ioDispatcher
            )

            MangaPluginKind.PAPERBACK,
            MangaPluginKind.PAPERBACK_NOVEL -> PaperbackProvider(
                ext = ext,
                scriptCode = localFile.readText(),
                jsEngine = jsEngine,
                ioDispatcher = ioDispatcher
            )

            MangaPluginKind.AIDOKU -> AidokuProvider(
                ext = ext,
                aixFile = localFile,
                okHttpClient = okHttpClient,
                ioDispatcher = ioDispatcher
            )

            else -> error("Unsupported ecosystem ${ext.pluginKind} for SuwattePaperbackAidokuEngine")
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
                    val call = """
                        (async function() {
                          var target = __resolveSuwatteTarget();
                          var req = { query: ${JSONObject.quote(query)}, page: $page, listId: ${JSONObject.quote(sortId)} };
                          var res = null;
                          if (typeof target.getDirectory === 'function') {
                            res = await target.getDirectory(req);
                          }
                          var items = (res && Array.isArray(res.results)) ? res.results : [];
                          if (!items.length && !req.query && typeof target.getSectionsForPage === 'function' && typeof target.resolvePageSection === 'function') {
                            var sections = await target.getSectionsForPage({ id: 'home' });
                            if (Array.isArray(sections) && sections.length) {
                              var resolved = await target.resolvePageSection({ id: 'home' }, sections[0].id);
                              if (resolved && Array.isArray(resolved.items)) items = resolved.items;
                            }
                          }
                          return { items: items, isLastPage: Boolean(res && res.isLastPage) };
                        })()
                    """.trimIndent()
                    val obj = jsEngine.evaluateCustomScript(
                        pluginId = ext.id,
                        scraperId = ext.packageName,
                        setupScript = buildSuwatteHostSetup(baseUrl),
                        scriptCode = scriptCode,
                        callScript = call
                    )
                    val arr = obj.optJSONArray("items") ?: JSONArray()
                    val items = (0 until arr.length()).mapNotNull { idx ->
                        val it = arr.optJSONObject(idx) ?: return@mapNotNull null
                        val cid = it.optString("id").ifBlank { it.optString("contentId") }
                        val title = it.optString("title")
                        if (cid.isBlank() || title.isBlank()) return@mapNotNull null
                        val cover = it.optString("cover").takeIf { c -> c.isNotBlank() }
                        MangaSummary(
                            id = "${sourceId}:$cid",
                            extensionId = extensionId,
                            sourceId = sourceId,
                            sourceName = name,
                            title = title,
                            url = cid,
                            coverUrl = cover,
                            coverHeaders = defaultHeaders(cover ?: baseUrl)
                        )
                    }
                    MangaCatalogPage(items = items, hasNextPage = !obj.optBoolean("isLastPage", true) && items.isNotEmpty())
                }
            }

        override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = withContext(ioDispatcher) {
            runCatching {
                val call = """
                    (async function() {
                      var target = __resolveSuwatteTarget();
                      var content = typeof target.getContent === 'function' ? await target.getContent(${JSONObject.quote(manga.url)}) : {};
                      var chapters = typeof target.getChapters === 'function' ? await target.getChapters(${JSONObject.quote(manga.url)}) : [];
                      return { content: content || {}, chapters: Array.isArray(chapters) ? chapters : [] };
                    })()
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = ext.id,
                    scraperId = ext.packageName,
                    setupScript = buildSuwatteHostSetup(baseUrl),
                    scriptCode = scriptCode,
                    callScript = call
                )
                val content = obj.optJSONObject("content") ?: JSONObject()
                val chArr = obj.optJSONArray("chapters") ?: JSONArray()
                val chapters = (0 until chArr.length()).mapNotNull { idx ->
                    val ch = chArr.optJSONObject(idx) ?: return@mapNotNull null
                    val chId = ch.optString("chapterId").ifBlank { ch.optString("id") }
                    if (chId.isBlank()) return@mapNotNull null
                    val number = ch.optDouble("number", (idx + 1).toDouble()).toFloat()
                    MangaChapter(
                        id = "${sourceId}:ch:$chId",
                        name = ch.optString("title").ifBlank { "Chapter ${if (number % 1f == 0f) number.toInt() else number}" },
                        url = "${manga.url}:::$chId",
                        chapterNumber = number
                    )
                }
                val genres = mutableListOf<String>()
                val props = content.optJSONArray("properties")
                if (props != null) {
                    for (i in 0 until props.length()) {
                        val tags = props.optJSONObject(i)?.optJSONArray("tags") ?: continue
                        for (j in 0 until tags.length()) {
                            tags.optJSONObject(j)?.optString("title")?.takeIf { it.isNotBlank() }?.let { genres.add(it) }
                        }
                    }
                }
                MangaDetails(
                    summary = manga.copy(
                        title = content.optString("title").ifBlank { manga.title },
                        coverUrl = content.optString("cover").ifBlank { manga.coverUrl.orEmpty() }.takeIf { it.isNotBlank() },
                        description = content.optString("summary").ifBlank { manga.description.orEmpty() }
                    ),
                    description = content.optString("summary").ifBlank { manga.description.orEmpty() },
                    genres = genres.distinct(),
                    chapters = chapters
                )
            }
        }

        override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
            getDetails(manga).map { it.chapters }

        override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> = withContext(ioDispatcher) {
            runCatching {
                val parts = chapter.url.split(":::", limit = 2)
                val contentId = parts.getOrNull(0).orEmpty()
                val chapterId = parts.getOrNull(1) ?: chapter.url
                val call = """
                    (async function() {
                      var target = __resolveSuwatteTarget();
                      var data = await target.getChapterData(${JSONObject.quote(contentId)}, ${JSONObject.quote(chapterId)});
                      return data || {};
                    })()
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = ext.id,
                    scraperId = ext.packageName,
                    setupScript = buildSuwatteHostSetup(baseUrl),
                    scriptCode = scriptCode,
                    callScript = call
                )
                val pagesArr = obj.optJSONArray("pages") ?: JSONArray()
                (0 until pagesArr.length()).mapNotNull { idx ->
                    val pg = pagesArr.optJSONObject(idx) ?: return@mapNotNull null
                    val url = pg.optString("url")
                    if (url.isBlank()) return@mapNotNull null
                    MangaPage(index = idx, imageUrl = url, headers = defaultHeaders(url))
                }
            }
        }

        override suspend fun loadNovelChapterContent(chapter: MangaChapter): Result<NovelChapterContent> =
            withContext(ioDispatcher) {
                runCatching {
                    val parts = chapter.url.split(":::", limit = 2)
                    val contentId = parts.getOrNull(0).orEmpty()
                    val chapterId = parts.getOrNull(1) ?: chapter.url
                    val call = """
                        (async function() {
                          var target = __resolveSuwatteTarget();
                          var data = await target.getChapterData(${JSONObject.quote(contentId)}, ${JSONObject.quote(chapterId)});
                          return data || {};
                        })()
                    """.trimIndent()
                    val obj = jsEngine.evaluateCustomScript(
                        pluginId = ext.id,
                        scraperId = ext.packageName,
                        setupScript = buildSuwatteHostSetup(baseUrl),
                        scriptCode = scriptCode,
                        callScript = call
                    )
                    val rawHtml = obj.optString("text")
                    val paragraphs = htmlToParagraphs(rawHtml)
                    NovelChapterContent(
                        chapterId = chapter.id,
                        chapterTitle = chapter.name,
                        chapterNumberLabel = "Chapter ${chapter.chapterNumber.toInt().coerceAtLeast(1)}",
                        paragraphs = paragraphs.ifEmpty { listOf("No text returned by $name for this chapter.") }
                    )
                }
            }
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

        override suspend fun getPopular(page: Int): Result<MangaCatalogPage> = query("", page)
        override suspend fun getLatest(page: Int): Result<MangaCatalogPage> = query("", page)
        override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> = query(query, page)

        private suspend fun query(query: String, page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
            runCatching {
                val call = """
                    (async function() {
                      var src = __resolvePaperbackSource();
                      var items = [];
                      var hasNext = false;
                      if (${JSONObject.quote(query)} && typeof src.getSearchResults === 'function') {
                        var sr = await src.getSearchResults({ title: ${JSONObject.quote(query)}, query: ${JSONObject.quote(query)}, filters: [] }, { page: $page });
                        items = (sr && (sr.results || sr.items)) || [];
                        hasNext = Boolean(sr && sr.metadata);
                      } else if (typeof src.getHomePageSections === 'function') {
                        var collected = [];
                        await src.getHomePageSections(function(sec) {
                          if (sec && Array.isArray(sec.items)) {
                            for (var i = 0; i < sec.items.length; i++) collected.push(sec.items[i]);
                          }
                        });
                        items = collected;
                      } else if (typeof src.getDiscoverSections === 'function' && typeof src.getDiscoverSectionItems === 'function') {
                        var secs = await src.getDiscoverSections();
                        if (Array.isArray(secs) && secs.length) {
                          var dRes = await src.getDiscoverSectionItems(secs[0], { page: $page });
                          items = (dRes && dRes.items) || [];
                          hasNext = Boolean(dRes && dRes.metadata);
                        }
                      } else if (typeof src.getSearchResults === 'function') {
                        var fb = await src.getSearchResults({ title: '', query: '', filters: [] }, { page: $page });
                        items = (fb && (fb.results || fb.items)) || [];
                      }
                      return { items: items, hasNext: hasNext };
                    })()
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = ext.id,
                    scraperId = ext.packageName,
                    setupScript = buildPaperbackHostSetup(baseUrl),
                    scriptCode = scriptCode,
                    callScript = call
                )
                val arr = obj.optJSONArray("items") ?: JSONArray()
                val items = (0 until arr.length()).mapNotNull { idx ->
                    val it = arr.optJSONObject(idx) ?: return@mapNotNull null
                    val id = it.optString("mangaId").ifBlank { it.optString("id") }
                    val title = it.optString("title").ifBlank {
                        it.optJSONObject("title")?.optString("text").orEmpty()
                    }
                    if (id.isBlank() || title.isBlank()) return@mapNotNull null
                    val cover = it.optString("image").ifBlank { it.optString("imageUrl") }.takeIf { c -> c.isNotBlank() }
                    MangaSummary(
                        id = "${sourceId}:$id",
                        extensionId = extensionId,
                        sourceId = sourceId,
                        sourceName = name,
                        title = title,
                        url = id,
                        coverUrl = cover,
                        coverHeaders = defaultHeaders(cover ?: baseUrl)
                    )
                }.distinctBy { it.url }
                MangaCatalogPage(items = items, hasNextPage = obj.optBoolean("hasNext", false) && items.isNotEmpty())
            }
        }

        override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = withContext(ioDispatcher) {
            runCatching {
                val call = """
                    (async function() {
                      var src = __resolvePaperbackSource();
                      var details = typeof src.getMangaDetails === 'function' ? await src.getMangaDetails(${JSONObject.quote(manga.url)}) : {};
                      var chapters = typeof src.getChapters === 'function' ? await src.getChapters(${JSONObject.quote(manga.url)}) : [];
                      return { details: details || {}, chapters: Array.isArray(chapters) ? chapters : [] };
                    })()
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = ext.id,
                    scraperId = ext.packageName,
                    setupScript = buildPaperbackHostSetup(baseUrl),
                    scriptCode = scriptCode,
                    callScript = call
                )
                val details = obj.optJSONObject("details") ?: JSONObject()
                val chArr = obj.optJSONArray("chapters") ?: JSONArray()
                val chapters = (0 until chArr.length()).mapNotNull { idx ->
                    val ch = chArr.optJSONObject(idx) ?: return@mapNotNull null
                    val chId = ch.optString("id").ifBlank { ch.optString("chapterId") }
                    if (chId.isBlank()) return@mapNotNull null
                    val num = ch.optDouble("chapNum", ch.optDouble("chapterNumber", (idx + 1).toDouble())).toFloat()
                    MangaChapter(
                        id = "${sourceId}:ch:$chId",
                        name = ch.optString("name").ifBlank { ch.optString("title") }.ifBlank { "Chapter ${num.toInt()}" },
                        url = "${manga.url}:::$chId",
                        chapterNumber = num
                    )
                }
                val desc = details.optString("desc").ifBlank { details.optString("synopsis") }
                MangaDetails(
                    summary = manga.copy(
                        author = details.optString("author").takeIf { it.isNotBlank() } ?: manga.author,
                        description = desc.ifBlank { manga.description.orEmpty() }
                    ),
                    description = desc.ifBlank { manga.description.orEmpty() },
                    genres = emptyList(),
                    chapters = chapters
                )
            }
        }

        override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
            getDetails(manga).map { it.chapters }

        override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> = withContext(ioDispatcher) {
            runCatching {
                val parts = chapter.url.split(":::", limit = 2)
                val mangaId = parts.getOrNull(0).orEmpty()
                val chapterId = parts.getOrNull(1) ?: chapter.url
                val call = """
                    (async function() {
                      var src = __resolvePaperbackSource();
                      var res = typeof src.getChapterDetails === 'function'
                        ? await src.getChapterDetails(${JSONObject.quote(mangaId)}, ${JSONObject.quote(chapterId)})
                        : {};
                      return res || {};
                    })()
                """.trimIndent()
                val obj = jsEngine.evaluateCustomScript(
                    pluginId = ext.id,
                    scraperId = ext.packageName,
                    setupScript = buildPaperbackHostSetup(baseUrl),
                    scriptCode = scriptCode,
                    callScript = call
                )
                val pagesArr = obj.optJSONArray("pages") ?: JSONArray()
                (0 until pagesArr.length()).mapNotNull { idx ->
                    val raw = pagesArr.opt(idx)
                    val url = when (raw) {
                        is String -> raw
                        is JSONObject -> raw.optString("url")
                        else -> ""
                    }
                    if (url.isBlank()) return@mapNotNull null
                    MangaPage(index = idx, imageUrl = url, headers = defaultHeaders(url))
                }
            }
        }

        override suspend fun loadNovelChapterContent(chapter: MangaChapter): Result<NovelChapterContent> =
            getPages(chapter).map { pages ->
                NovelChapterContent(
                    chapterId = chapter.id,
                    chapterTitle = chapter.name,
                    chapterNumberLabel = "Chapter ${chapter.chapterNumber.toInt().coerceAtLeast(1)}",
                    paragraphs = pages.map { it.imageUrl }.ifEmpty { listOf("No readable text returned by $name.") }
                )
            }
    }

    // ==================== 3. AIDOKU (.aix) ARCHIVE ENGINE ====================

    private class AidokuProvider(
        private val ext: MangaExtensionMetadata,
        private val aixFile: File,
        private val okHttpClient: OkHttpClient,
        private val ioDispatcher: CoroutineDispatcher
    ) : MangaSourceProvider {
        private val sourceMeta: JSONObject by lazy { readAidokuSourceJson(aixFile) }
        private val infoObj: JSONObject? get() = sourceMeta.optJSONObject("info")

        override val sourceId: String = "aidoku:${ext.packageName}"
        override val extensionId: String = ext.id
        override val name: String = infoObj?.optString("name")?.takeIf { it.isNotBlank() } ?: ext.name
        override val lang: String = ext.lang
        override val baseUrl: String = (infoObj?.optString("url")?.takeIf { it.isNotBlank() }
            ?: infoObj?.optJSONArray("urls")?.optString(0)?.takeIf { it.isNotBlank() }
            ?: ext.sources.firstOrNull()?.baseUrl.orEmpty()).trimEnd('/')

        override suspend fun getPopular(page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
            runCatching {
                require(baseUrl.startsWith("http")) { "Aidoku extension $name has no baseUrl" }
                val candidates = listOf(
                    "$baseUrl/manga/?page=$page&order=popular",
                    "$baseUrl/page/$page/?s=&post_type=wp-manga&m_orderby=views",
                    "$baseUrl/manga/page/$page/?m_orderby=views",
                    "$baseUrl/popular?page=$page",
                    "$baseUrl/"
                )
                for (url in candidates) {
                    val items = scrapeMangaList(url)
                    if (items.isNotEmpty()) {
                        return@runCatching MangaCatalogPage(items = items, hasNextPage = true)
                    }
                }
                MangaCatalogPage(emptyList(), false)
            }
        }

        override suspend fun getLatest(page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
            runCatching {
                require(baseUrl.startsWith("http")) { "Aidoku extension $name has no baseUrl" }
                val candidates = listOf(
                    "$baseUrl/manga/?page=$page&order=update",
                    "$baseUrl/page/$page/?s=&post_type=wp-manga&m_orderby=latest",
                    "$baseUrl/latest?page=$page",
                    "$baseUrl/"
                )
                for (url in candidates) {
                    val items = scrapeMangaList(url)
                    if (items.isNotEmpty()) {
                        return@runCatching MangaCatalogPage(items = items, hasNextPage = true)
                    }
                }
                MangaCatalogPage(emptyList(), false)
            }
        }

        override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
            runCatching {
                require(baseUrl.startsWith("http")) { "Aidoku extension $name has no baseUrl" }
                val enc = URLEncoder.encode(query, "UTF-8")
                val candidates = listOf(
                    "$baseUrl/?s=$enc&post_type=wp-manga",
                    "$baseUrl/?s=$enc",
                    "$baseUrl/search?q=$enc&page=$page",
                    "$baseUrl/manga/?title=$enc&page=$page"
                )
                for (url in candidates) {
                    val items = scrapeMangaList(url)
                    if (items.isNotEmpty()) {
                        return@runCatching MangaCatalogPage(items = items, hasNextPage = false)
                    }
                }
                MangaCatalogPage(emptyList(), false)
            }
        }

        override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = withContext(ioDispatcher) {
            runCatching {
                val html = fetchHtml(manga.url)
                val doc = Jsoup.parse(html, manga.url)
                val desc = doc.selectFirst(".summary__content, .entry-content, .description-summary, [itemprop=description]")
                    ?.text()?.trim().orEmpty()
                val genres = doc.select(".genres-content a, .mgen a, .tags a")
                    .map { it.text().trim() }.filter { it.isNotBlank() }.distinct()
                val chapterEls = doc.select("li.wp-manga-chapter a, #chapterlist li a, .eplister li a, .chapter-list a, a[href*=chapter]")
                val chapters = chapterEls.mapIndexedNotNull { idx, a ->
                    val href = a.absUrl("href").ifBlank { a.attr("href") }
                    val chName = a.text().trim()
                    if (href.isBlank() || chName.isBlank()) return@mapIndexedNotNull null
                    val numMatch = Regex("""(\d+(?:\.\d+)?)""").find(chName)
                    MangaChapter(
                        id = "${sourceId}:ch:${href.hashCode()}",
                        name = chName,
                        url = href,
                        chapterNumber = numMatch?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: (chapterEls.size - idx).toFloat()
                    )
                }.distinctBy { it.url }
                MangaDetails(
                    summary = manga.copy(description = desc.ifBlank { manga.description.orEmpty() }),
                    description = desc.ifBlank { manga.description.orEmpty() },
                    genres = genres,
                    chapters = chapters
                )
            }
        }

        override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
            getDetails(manga).map { it.chapters }

        override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> = withContext(ioDispatcher) {
            runCatching {
                val html = fetchHtml(chapter.url)
                val doc = Jsoup.parse(html, chapter.url)
                val imgs = doc.select(".reading-content img, #readerarea img, .page-break img, .chapter-content img, img.wp-manga-chapter-img")
                val urls = imgs.mapNotNull { img ->
                    val raw = img.attr("data-src").ifBlank {
                        img.attr("data-lazy-src").ifBlank { img.attr("src") }
                    }.trim()
                    if (raw.isBlank() || raw.startsWith("data:")) null
                    else if (raw.startsWith("http")) raw
                    else "$baseUrl/${raw.trimStart('/')}"
                }.distinct()
                urls.mapIndexed { idx, imgUrl ->
                    MangaPage(index = idx, imageUrl = imgUrl, headers = defaultHeaders(imgUrl, referer = chapter.url))
                }
            }
        }

        private fun scrapeMangaList(url: String): List<MangaSummary> {
            val html = runCatching { fetchHtml(url) }.getOrNull() ?: return emptyList()
            val doc = Jsoup.parse(html, url)
            val cards = doc.select(".page-item-detail, .bsx, .c-tabs-item__content, .manga-item, .listupd .bs, article")
            val seen = LinkedHashSet<String>()
            val out = mutableListOf<MangaSummary>()
            for (card in cards) {
                val link = card.selectFirst("h3 a, h5 a, .post-title a, a[title], a[href]") ?: continue
                val href = link.absUrl("href").ifBlank { link.attr("href") }
                if (href.isBlank() || !seen.add(href)) continue
                val title = link.attr("title").ifBlank { card.selectFirst(".tt, h3, h5, .post-title")?.text().orEmpty() }
                    .ifBlank { link.text() }.trim()
                if (title.length < 2) continue
                val img = card.selectFirst("img")
                val cover = img?.attr("data-src")?.ifBlank { img.attr("data-lazy-src").ifBlank { img.attr("src") } }
                    ?.trim()?.takeIf { it.startsWith("http") }
                out.add(
                    MangaSummary(
                        id = "${sourceId}:${href.hashCode()}",
                        extensionId = extensionId,
                        sourceId = sourceId,
                        sourceName = name,
                        title = title,
                        url = href,
                        coverUrl = cover,
                        coverHeaders = defaultHeaders(cover ?: url, referer = "$baseUrl/")
                    )
                )
                if (out.size >= 30) break
            }
            return out
        }

        private fun fetchHtml(url: String): String {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", KestrelCookieJar.getEffectiveUserAgent(url))
                .header("Referer", "$baseUrl/")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code} fetching $url")
                return resp.body?.string().orEmpty()
            }
        }
    }

    companion object {
        private fun defaultHeaders(url: String, referer: String? = null): Map<String, String> = buildMap {
            put("User-Agent", KestrelCookieJar.getEffectiveUserAgent(url))
            if (!referer.isNullOrBlank()) put("Referer", referer)
        }

        private fun htmlToParagraphs(raw: String): List<String> {
            if (raw.isBlank()) return emptyList()
            if (!raw.contains("<")) {
                return raw.split(Regex("\r?\n+")).map { it.trim() }.filter { it.isNotBlank() }
            }
            val doc = Jsoup.parseBodyFragment(raw)
            doc.select("script, style, iframe").remove()
            doc.select("br").after("\n")
            val ps = doc.select("p").flatMap { it.wholeText().split(Regex("\r?\n+")) }
                .map { it.trim() }.filter { it.length > 1 }
            return ps.ifEmpty {
                doc.body().wholeText().split(Regex("\r?\n+")).map { it.trim() }.filter { it.length > 1 }
            }
        }

        private fun readAidokuSourceJson(aixFile: File): JSONObject = runCatching {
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
            function __makeSuwatteClient() {
              async function exec(req) {
                var url = typeof req === 'string' ? req : (req.url || '');
                if (req && req.params && typeof req.params === 'object') {
                  var qs = Object.keys(req.params).filter(function(k){ return req.params[k] != null; })
                    .map(function(k){ return encodeURIComponent(k) + '=' + encodeURIComponent(String(req.params[k])); }).join('&');
                  if (qs) url += (url.indexOf('?') >= 0 ? '&' : '?') + qs;
                }
                var headers = Object.assign({ 'User-Agent': ${JSONObject.quote(KestrelCookieJar.getEffectiveUserAgent(siteBaseUrl))} }, (req && req.headers) || {});
                var opts = { method: (req && req.method) || 'GET', headers: headers };
                if (req && req.body != null) opts.body = typeof req.body === 'string' ? req.body : JSON.stringify(req.body);
                var resp = await global.fetch(url, opts);
                var text = resp ? await resp.text() : '';
                return { data: text, status: resp ? resp.status : 0, headers: (resp && resp.headers) || {}, request: req };
              }
              return {
                request: exec,
                get: function(url, config) { return exec(Object.assign({}, config || {}, { url: url, method: 'GET' })); },
                post: function(url, config) { return exec(Object.assign({}, config || {}, { url: url, method: 'POST' })); }
              };
            }
            global.NetworkClient = __makeSuwatteClient();
            global.NetworkClientBuilder = function() {
              var b = {
                addRequestInterceptor: function() { return b; },
                addResponseInterceptor: function() { return b; },
                setRateLimit: function() { return b; },
                setAuthorizationToken: function() { return b; },
                setMaxRetries: function() { return b; },
                setStatusValidator: function() { return b; },
                build: function() { return __makeSuwatteClient(); }
              };
              return b;
            };
            global.__resolveSuwatteTarget = function() {
              if (typeof SourcePackage !== 'undefined' && SourcePackage && SourcePackage.Target) return SourcePackage.Target;
              if (global.SourcePackage && global.SourcePackage.Target) return global.SourcePackage.Target;
              if (typeof module !== 'undefined' && module.exports && module.exports.Target) return module.exports.Target;
              throw new Error('Suwatte bundle did not export SourcePackage.Target');
            };
        """.trimIndent()

        private fun buildPaperbackHostSetup(siteBaseUrl: String): String = """
            var global = globalThis;
            var __pbState = {};
            global.Application = {
              scheduleRequest: async function(req) {
                var url = req.url || '';
                var headers = Object.assign({ 'User-Agent': ${JSONObject.quote(KestrelCookieJar.getEffectiveUserAgent(siteBaseUrl))} }, req.headers || {});
                var opts = { method: req.method || 'GET', headers: headers };
                if (req.body != null) opts.body = typeof req.body === 'string' ? req.body : JSON.stringify(req.body);
                var resp = await global.fetch(url, opts);
                var text = resp ? await resp.text() : '';
                return [{ status: resp ? resp.status : 0, headers: (resp && resp.headers) || {} }, text];
              },
              arrayBufferToUTF8String: function(buf) { return typeof buf === 'string' ? buf : String(buf || ''); },
              getState: function(k) { return __pbState[k]; },
              setState: function(v, k) { __pbState[k] = v; },
              registerInterceptor: function() {}
            };
            global.App = {
              createRequest: function(o) { return o || {}; },
              createRequestManager: function() {
                return {
                  schedule: async function(req) {
                    var res = await global.Application.scheduleRequest(req);
                    return { data: res[1], status: res[0].status, headers: res[0].headers };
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
            global.__resolvePaperbackSource = function() {
              if (typeof Sources !== 'undefined' && Sources) {
                var keys = Object.keys(Sources);
                for (var i = 0; i < keys.length; i++) {
                  var v = Sources[keys[i]];
                  if (typeof v === 'function') return new v(global.cheerio);
                  if (v && typeof v === 'object' && typeof v.getMangaDetails === 'function') return v;
                }
              }
              if (typeof source !== 'undefined' && source) {
                if (source.Target) return source.Target;
                if (source.default) return typeof source.default === 'function' ? new source.default(global.cheerio) : source.default;
                if (typeof source.getMangaDetails === 'function') return source;
              }
              if (typeof module !== 'undefined' && module.exports) {
                var exp = module.exports;
                if (exp.Target) return exp.Target;
                if (exp.default) return typeof exp.default === 'function' ? new exp.default(global.cheerio) : exp.default;
              }
              throw new Error('Paperback bundle did not export a Source instance');
            };
        """.trimIndent()
    }
}
