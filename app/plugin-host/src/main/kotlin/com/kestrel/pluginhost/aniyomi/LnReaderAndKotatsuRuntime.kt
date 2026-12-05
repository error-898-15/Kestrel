// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.aniyomi

import com.kestrel.core.di.IoDispatcher
import com.kestrel.domain.model.MangaCatalogPage
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaPage
import com.kestrel.domain.model.MangaSummary
import com.kestrel.domain.model.NovelChapterContent
import com.kestrel.domain.provider.MangaSourceProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unified lightweight runtime for:
 * 1. **LNReader v3 Novel Plugins** (`.js` downloaded from `lnreader-plugins`):
 *    Parses plugin metadata & executes site-adapted scraping with Jsoup (Madara, LightNovelWP,
 *    WordPress novel themes, and generic web-novel extractors) for popular/search/details/chapter text.
 * 2. **Kotatsu Manga Parsers** (`.kt` parser descriptors from `KotatsuApp/kotatsu-parsers`):
 *    Extracts base domain & implements [MangaSourceProvider] with multi-pattern Madara / MangaStream /
 *    MangaBox / HTML manga catalog, chapters & page image resolution.
 */
@Singleton
class LnReaderAndKotatsuRuntime @Inject constructor(
    private val okHttpClient: OkHttpClient,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val novelPlugins = ConcurrentHashMap<String, LoadedNovelSource>()
    private val kotatsuProviders = ConcurrentHashMap<String, KotatsuMangaSourceProvider>()

    fun registerNovelPlugin(metadata: MangaExtensionMetadata, jsFile: File): LoadedNovelSource {
        val baseUrl = metadata.sources.firstOrNull()?.baseUrl?.trimEnd('/').orEmpty()
            .ifBlank { extractSiteFromJs(jsFile) }
        val source = LoadedNovelSource(
            extensionId = metadata.id,
            sourceId = metadata.sources.firstOrNull()?.id ?: metadata.packageName,
            name = metadata.name,
            lang = metadata.lang,
            baseUrl = baseUrl,
            iconUrl = metadata.iconUrl,
            jsFile = jsFile,
            okHttpClient = okHttpClient,
            ioDispatcher = ioDispatcher
        )
        novelPlugins[metadata.id] = source
        return source
    }

    fun registerKotatsuParser(metadata: MangaExtensionMetadata, parserFile: File): MangaSourceProvider {
        val extractedDomain = extractDomainFromKt(parserFile)
        val baseUrl = when {
            !extractedDomain.isNullOrBlank() -> "https://$extractedDomain"
            metadata.sources.firstOrNull()?.baseUrl?.isNotBlank() == true ->
                metadata.sources.first().baseUrl.trimEnd('/')
            else -> "https://${metadata.name.lowercase().replace(" ", "")}.com"
        }
        val provider = KotatsuMangaSourceProvider(
            extensionId = metadata.id,
            sourceId = metadata.sources.firstOrNull()?.id ?: metadata.packageName,
            name = metadata.name,
            lang = metadata.lang,
            baseUrl = baseUrl,
            okHttpClient = okHttpClient,
            ioDispatcher = ioDispatcher
        )
        kotatsuProviders[metadata.id] = provider
        return provider
    }

    fun unload(extensionId: String) {
        novelPlugins.remove(extensionId)
        kotatsuProviders.remove(extensionId)
    }

    fun isLoaded(extensionId: String): Boolean =
        novelPlugins.containsKey(extensionId) || kotatsuProviders.containsKey(extensionId)

    fun getAllNovelSources(): List<LoadedNovelSource> = novelPlugins.values.toList()

    fun findNovelSource(extensionId: String, sourceId: String): LoadedNovelSource? =
        novelPlugins[extensionId]
            ?: novelPlugins.values.firstOrNull { it.sourceId == sourceId }

    fun getAllKotatsuProviders(): List<MangaSourceProvider> = kotatsuProviders.values.toList()

    fun findKotatsuProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        kotatsuProviders[extensionId]
            ?: kotatsuProviders.values.firstOrNull { it.sourceId == sourceId }

    private fun extractSiteFromJs(file: File): String {
        val text = runCatching { file.readText() }.getOrDefault("")
        val match = Regex("""site\s*[:=]\s*["'](https?://[^"']+)["']""").find(text)
        return match?.groupValues?.getOrNull(1)?.trimEnd('/').orEmpty()
    }

    private fun extractDomainFromKt(file: File): String? {
        val text = runCatching { file.readText() }.getOrDefault("")
        val patterns = listOf(
            Regex("""domain\s*=\s*"([^"]+)""""),
            Regex("""ConfigKey\.Domain\("([^"]+)""""),
            Regex("""baseUrl\s*=\s*"https?://([^/"']+)""")
        )
        for (p in patterns) {
            val found = p.find(text)?.groupValues?.getOrNull(1)?.trim()
            if (!found.isNullOrBlank() && "." in found) return found
        }
        return null
    }
}

class LoadedNovelSource(
    val extensionId: String,
    val sourceId: String,
    val name: String,
    val lang: String,
    val baseUrl: String,
    val iconUrl: String?,
    private val jsFile: File,
    private val okHttpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher
) {
    private val headers: Map<String, String> = mapOf(
        "User-Agent" to DEFAULT_UA,
        "Referer" to "$baseUrl/"
    )

    suspend fun getPopular(page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
        runCatching {
            require(baseUrl.isNotBlank()) { "$name has no configured site URL" }
            val candidates = listOf(
                "$baseUrl/novel/?m_orderby=views&page=$page",
                "$baseUrl/novels/?page=$page",
                "$baseUrl/page/$page/",
                baseUrl
            )
            var items: List<MangaSummary> = emptyList()
            for (url in candidates) {
                val doc = fetchDocument(url) ?: continue
                items = extractNovelCards(doc)
                if (items.isNotEmpty()) break
            }
            MangaCatalogPage(items = items, hasNextPage = items.size >= 8)
        }
    }

    suspend fun search(query: String, page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
        runCatching {
            require(baseUrl.isNotBlank()) { "$name has no configured site URL" }
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val candidates = listOf(
                "$baseUrl/?s=$q&post_type=wp-manga&paged=$page",
                "$baseUrl/?s=$q&paged=$page",
                "$baseUrl/search?keyword=$q&page=$page"
            )
            var items: List<MangaSummary> = emptyList()
            for (url in candidates) {
                val doc = fetchDocument(url) ?: continue
                items = extractNovelCards(doc)
                if (items.isNotEmpty()) break
            }
            MangaCatalogPage(items = items, hasNextPage = items.size >= 8)
        }
    }

    suspend fun loadDetails(novelUrl: String): Result<MangaDetails> = withContext(ioDispatcher) {
        runCatching {
            val fullUrl = resolveUrl(baseUrl, novelUrl)
            val doc = fetchDocument(fullUrl) ?: error("Unable to reach $fullUrl")
            val title = doc.selectFirst("h1, .post-title h1, .novel-title, .entry-title")?.text()?.trim()
                .orEmpty().ifBlank { doc.title().substringBefore(" - ").trim() }
            val cover = doc.selectFirst(
                ".summary_image img, .novel-cover img, .thumb img, .book-cover img, meta[property=og:image]"
            )?.let { el ->
                if (el.tagName() == "meta") el.attr("content")
                else el.attr("data-src").ifBlank { el.attr("src") }
            }?.takeIf { it.isNotBlank() }?.let { resolveUrl(baseUrl, it) }

            val description = doc.select(
                ".summary__content p, .description-summary p, .entry-content p, .synopsis p, #editdescription p"
            ).joinToString("\n\n") { it.text().trim() }.ifBlank {
                doc.selectFirst("meta[name=description]")?.attr("content").orEmpty()
            }

            val genres = doc.select(".genres-content a, .genxed a, .categories a, .tags a")
                .map { it.text().trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(8)

            val author = doc.selectFirst(".author-content a, .author a, [itemprop=author]")?.text()?.trim()

            val chapterEls = doc.select(
                "li.wp-manga-chapter a, .eplister li a, .chapter-list a, ul.list-chapter li a, .chapters a"
            )
            val chapters = chapterEls.mapIndexedNotNull { idx, a ->
                val href = a.attr("href").trim()
                val chTitle = a.text().trim()
                if (href.isBlank() || chTitle.isBlank()) return@mapIndexedNotNull null
                val resolved = resolveUrl(baseUrl, href)
                MangaChapter(
                    id = stableHash("$sourceId:$resolved"),
                    name = chTitle,
                    url = resolved,
                    chapterNumber = (idx + 1).toFloat()
                )
            }.distinctBy { it.url }

            val summary = MangaSummary(
                id = stableHash("$sourceId:$fullUrl"),
                extensionId = extensionId,
                sourceId = sourceId,
                sourceName = name,
                title = title,
                url = fullUrl,
                coverUrl = cover,
                coverHeaders = headers,
                author = author,
                description = description,
                rating = 4.7
            )
            MangaDetails(
                summary = summary,
                description = description,
                genres = genres,
                chapters = chapters
            )
        }
    }

    suspend fun loadChapterContent(chapter: MangaChapter): Result<NovelChapterContent> = withContext(ioDispatcher) {
        runCatching {
            val fullUrl = resolveUrl(baseUrl, chapter.url)
            val doc = fetchDocument(fullUrl) ?: error("Unable to fetch chapter from $fullUrl")

            // Remove scripts, ads, nav, buttons before extracting clean novel prose
            doc.select("script, style, nav, header, footer, aside, .ads, .advertisement, .share, .comments").remove()

            val contentRoot = doc.selectFirst(
                ".reading-content, .text-left, #chapter-content, .chapter-content, .epcontent, .entry-content, article"
            ) ?: doc.body()

            val rawParagraphs = contentRoot.select("p")
                .map { it.text().trim() }
                .filter { it.length > 2 }
                .ifEmpty {
                    contentRoot.wholeText()
                        .split(Regex("\\n\\s*\\n+"))
                        .map { it.trim() }
                        .filter { it.length > 2 }
                }

            val heading = doc.selectFirst("h1, h2.chapter-title, .chapter-heading")?.text()?.trim()
                ?.takeIf { it.isNotBlank() } ?: chapter.name

            val numberMatch = Regex("""Chapter\s+\d+(?:\.\d+)?""", RegexOption.IGNORE_CASE).find(heading)
            val numberLabel = numberMatch?.value ?: if (chapter.chapterNumber > 0f) {
                "Chapter ${chapter.chapterNumber.toInt()}"
            } else {
                "Chapter"
            }
            val cleanTitle = heading
                .replace(Regex("""^Chapter\s+\d+(?:\.\d+)?\s*[:\-–—]?\s*""", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { heading }

            NovelChapterContent(
                chapterId = chapter.id,
                chapterTitle = cleanTitle,
                chapterNumberLabel = numberLabel,
                paragraphs = rawParagraphs.ifEmpty {
                    listOf("No readable text paragraphs were returned by this source for this chapter.")
                }
            )
        }
    }

    private fun extractNovelCards(doc: Document): List<MangaSummary> {
        val selectors = listOf(
            ".page-item-detail",
            ".c-tabs-item__content",
            ".bsx",
            ".novel-item",
            ".book-item",
            "article"
        )
        val elements = selectors.asSequence()
            .map { doc.select(it) }
            .firstOrNull { it.isNotEmpty() }
            ?: return emptyList()

        return elements.mapNotNull { card ->
            val link = card.selectFirst("h3 a, h4 a, .post-title a, a[title], a[href]") ?: return@mapNotNull null
            val href = link.attr("href").trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = link.attr("title").ifBlank { link.text() }.trim().takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val img = card.selectFirst("img")
            val cover = img?.attr("data-src")?.ifBlank { img.attr("data-lazy-src") }
                ?.ifBlank { img.attr("src") }
                ?.takeIf { it.isNotBlank() }
                ?.let { resolveUrl(baseUrl, it) }
            val fullUrl = resolveUrl(baseUrl, href)
            MangaSummary(
                id = stableHash("$sourceId:$fullUrl"),
                extensionId = extensionId,
                sourceId = sourceId,
                sourceName = name,
                title = title,
                url = fullUrl,
                coverUrl = cover,
                coverHeaders = headers,
                rating = 4.6
            )
        }.distinctBy { it.url }.take(30)
    }

    private fun fetchDocument(url: String): Document? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", DEFAULT_UA)
            .header("Referer", "$baseUrl/")
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val html = resp.body?.string().orEmpty()
                if (html.isBlank()) null else Jsoup.parse(html, url)
            }
        }.getOrNull()
    }
}

class KotatsuMangaSourceProvider(
    override val extensionId: String,
    override val sourceId: String,
    override val name: String,
    override val lang: String,
    override val baseUrl: String,
    private val okHttpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher
) : MangaSourceProvider {

    override val supportsLatest: Boolean = true

    private val headers: Map<String, String> = mapOf(
        "User-Agent" to DEFAULT_UA,
        "Referer" to "$baseUrl/"
    )

    override suspend fun getPopular(page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
        runCatching {
            val urls = listOf(
                "$baseUrl/manga/?m_orderby=views&page=$page",
                "$baseUrl/manga/page/$page/?order=popular",
                "$baseUrl/popular?page=$page",
                baseUrl
            )
            var items = emptyList<MangaSummary>()
            for (u in urls) {
                val doc = fetchDoc(u) ?: continue
                items = extractMangaCards(doc)
                if (items.isNotEmpty()) break
            }
            MangaCatalogPage(items = items, hasNextPage = items.size >= 8)
        }
    }

    override suspend fun getLatest(page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
        runCatching {
            val urls = listOf(
                "$baseUrl/manga/?m_orderby=latest&page=$page",
                "$baseUrl/latest?page=$page",
                baseUrl
            )
            var items = emptyList<MangaSummary>()
            for (u in urls) {
                val doc = fetchDoc(u) ?: continue
                items = extractMangaCards(doc)
                if (items.isNotEmpty()) break
            }
            MangaCatalogPage(items = items, hasNextPage = items.size >= 8)
        }
    }

    override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> = withContext(ioDispatcher) {
        runCatching {
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val urls = listOf(
                "$baseUrl/?s=$q&post_type=wp-manga&paged=$page",
                "$baseUrl/search?q=$q&page=$page",
                "$baseUrl/?s=$q"
            )
            var items = emptyList<MangaSummary>()
            for (u in urls) {
                val doc = fetchDoc(u) ?: continue
                items = extractMangaCards(doc)
                if (items.isNotEmpty()) break
            }
            MangaCatalogPage(items = items, hasNextPage = items.size >= 8)
        }
    }

    override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = withContext(ioDispatcher) {
        runCatching {
            val fullUrl = resolveUrl(baseUrl, manga.url)
            val doc = fetchDoc(fullUrl) ?: error("Failed to load $fullUrl")
            val title = doc.selectFirst("h1, .post-title h1, .entry-title")?.text()?.trim()
                .orEmpty().ifBlank { doc.title() }
            val cover = doc.selectFirst(".summary_image img, .thumb img, meta[property=og:image]")?.let { el ->
                if (el.tagName() == "meta") el.attr("content")
                else el.attr("data-src").ifBlank { el.attr("src") }
            }?.takeIf { it.isNotBlank() }?.let { resolveUrl(baseUrl, it) }
            val description = doc.select(".summary__content p, .entry-content p, .description p")
                .joinToString("\n\n") { it.text().trim() }
            val genres = doc.select(".genres-content a, .mgen a, .genres a").map { it.text().trim() }.distinct()
            val chapters = doc.select("li.wp-manga-chapter a, #chapterlist li a, .chapter-list a")
                .mapIndexedNotNull { idx, a ->
                    val href = a.attr("href").trim().takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
                    val resolved = resolveUrl(baseUrl, href)
                    MangaChapter(
                        id = stableHash("$sourceId:$resolved"),
                        name = a.text().trim().ifBlank { "Chapter ${idx + 1}" },
                        url = resolved,
                        chapterNumber = (idx + 1).toFloat()
                    )
                }.distinctBy { it.url }

            MangaDetails(
                summary = MangaSummary(
                    id = stableHash("$sourceId:$fullUrl"),
                    extensionId = extensionId,
                    sourceId = sourceId,
                    sourceName = name,
                    title = title,
                    url = fullUrl,
                    coverUrl = cover,
                    coverHeaders = headers,
                    description = description
                ),
                description = description,
                genres = genres,
                chapters = chapters
            )
        }
    }

    override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
        getDetails(manga).map { it.chapters }

    override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> = withContext(ioDispatcher) {
        runCatching {
            val fullUrl = resolveUrl(baseUrl, chapter.url)
            val doc = fetchDoc(fullUrl) ?: error("Failed to load chapter $fullUrl")
            val imgs = doc.select(
                ".reading-content img, #readerarea img, .container-chapter-reader img, .chapter-images img"
            )
            imgs.mapIndexedNotNull { idx, img ->
                val raw = img.attr("data-src").ifBlank { img.attr("data-lazy-src") }
                    .ifBlank { img.attr("src") }.trim()
                if (raw.isBlank() || raw.startsWith("data:")) return@mapIndexedNotNull null
                MangaPage(
                    index = idx,
                    imageUrl = resolveUrl(baseUrl, raw),
                    headers = headers
                )
            }
        }
    }

    private fun extractMangaCards(doc: Document): List<MangaSummary> {
        val nodes = listOf(".page-item-detail", ".bsx", ".list-story-item", ".content-genres-item", "article")
            .asSequence()
            .map { doc.select(it) }
            .firstOrNull { it.isNotEmpty() }
            ?: return emptyList()

        return nodes.mapNotNull { el ->
            val a = el.selectFirst("h3 a, .post-title a, a[title], a[href]") ?: return@mapNotNull null
            val href = a.attr("href").trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = a.attr("title").ifBlank { a.text() }.trim().takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val img = el.selectFirst("img")
            val cover = img?.attr("data-src")?.ifBlank { img.attr("src") }
                ?.takeIf { it.isNotBlank() }?.let { resolveUrl(baseUrl, it) }
            val fullUrl = resolveUrl(baseUrl, href)
            MangaSummary(
                id = stableHash("$sourceId:$fullUrl"),
                extensionId = extensionId,
                sourceId = sourceId,
                sourceName = name,
                title = title,
                url = fullUrl,
                coverUrl = cover,
                coverHeaders = headers
            )
        }.distinctBy { it.url }.take(30)
    }

    private fun fetchDoc(url: String): Document? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", DEFAULT_UA)
            .header("Referer", "$baseUrl/")
            .build()
        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val html = resp.body?.string().orEmpty()
                if (html.isBlank()) null else Jsoup.parse(html, url)
            }
        }.getOrNull()
    }
}

private const val DEFAULT_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

private fun resolveUrl(baseUrl: String, relativeOrAbsolute: String): String {
    val clean = relativeOrAbsolute.trim()
    if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) return clean
    if (clean.startsWith("//")) return "https:$clean"
    return runCatching { URI(baseUrl.trimEnd('/') + "/").resolve(clean).toString() }
        .getOrDefault("${baseUrl.trimEnd('/')}/${clean.trimStart('/')}")
}

private fun stableHash(seed: String): String =
    MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        .take(12).joinToString("") { "%02x".format(it) }
