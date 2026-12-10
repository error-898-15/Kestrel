@file:Suppress("unused", "unused_parameter")
package ireader.core.source

import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.request.url
import io.ktor.http.HeadersBuilder
import io.ktor.http.HttpHeaders
import ireader.core.http.DEFAULT_USER_AGENT
import ireader.core.http.HttpClientsInterface
import ireader.core.prefs.PreferenceStore
import ireader.core.source.model.ChapterInfo
import ireader.core.source.model.ChaptersPageInfo
import ireader.core.source.model.Command
import ireader.core.source.model.CommandList
import ireader.core.source.model.Filter
import ireader.core.source.model.FilterList
import ireader.core.source.model.ImageUrl
import ireader.core.source.model.Listing
import ireader.core.source.model.MangaInfo
import ireader.core.source.model.MangasPageInfo
import ireader.core.source.model.Page
import ireader.core.source.model.PageComplete
import ireader.core.source.model.PageUrl
import ireader.core.source.model.RecommendationInfo
import ireader.core.source.model.Text
import kotlinx.coroutines.flow.MutableSharedFlow
import java.net.URLEncoder

class Dependencies(
    val httpClients: HttpClientsInterface,
    val preferences: PreferenceStore
)

interface Source {
    val id: Long
    val name: String
    val lang: String

    suspend fun getMangaDetails(manga: MangaInfo, commands: List<Command<*>>): MangaInfo
    suspend fun getChapterList(manga: MangaInfo, commands: List<Command<*>>): List<ChapterInfo>
    suspend fun getChapterListPaged(
        manga: MangaInfo,
        page: Int,
        commands: List<Command<*>>
    ): ChaptersPageInfo = ChaptersPageInfo.singlePage(getChapterList(manga, commands))

    suspend fun getChapterPageCount(manga: MangaInfo): Int = 1
    fun supportsPaginatedChapters(): Boolean = false
    suspend fun getPageList(chapter: ChapterInfo, commands: List<Command<*>>): List<Page>
    fun getRegex(): Regex = Regex("")
    fun getSourceKey(): String = "$name-$lang-$id"
    fun matchesId(sourceId: Long): Boolean = this.id == sourceId
    suspend fun getRecommendations(manga: MangaInfo, commands: List<Command<*>>): List<RecommendationInfo> =
        emptyList()
}

interface CatalogSource : Source {
    companion object {
        const val TYPE_NOVEL = 0
        const val TYPE_MANGA = 1
        const val TYPE_MOVIE = 2
    }

    override val lang: String
    suspend fun getMangaList(sort: Listing?, page: Int): MangasPageInfo
    suspend fun getMangaList(filters: FilterList, page: Int): MangasPageInfo
    fun getListings(): List<Listing>
    fun getFilters(): FilterList
    fun getCommands(): CommandList
}

data class SourceCapabilities(
    val supportsLatest: Boolean = true,
    val supportsSearch: Boolean = true,
    val supportsFilters: Boolean = true
)

abstract class HttpSource(private val dependencies: Dependencies? = null) : CatalogSource {
    abstract val baseUrl: String
    open val versionId: Int = 1
    val eventFlow = MutableSharedFlow<String>()

    override val id: Long by lazy {
        generateSourceId("${name.lowercase()}/$lang/$versionId")
    }

    open val client: HttpClient
        get() = dependencies?.httpClients?.default ?: defaultFallbackClient

    open val type: Int = CatalogSource.TYPE_NOVEL

    override fun toString(): String = "$name (${lang.uppercase()})"

    open suspend fun getPage(page: PageUrl): PageComplete {
        throw UnsupportedOperationException("getPage not implemented")
    }

    open fun getImageRequest(page: ImageUrl): Pair<HttpClient, HttpRequestBuilder> =
        client to HttpRequestBuilder().apply { url(page.url) }

    open fun getCoverRequest(url: String): Pair<HttpClient, HttpRequestBuilder> =
        client to HttpRequestBuilder().apply { url(url) }

    override fun getListings(): List<Listing> = emptyList()
    override fun getCommands(): CommandList = emptyList()
    override fun getFilters(): FilterList = emptyList()

    protected fun getAbsoluteUrl(path: String): String = when {
        path.startsWith("http://") || path.startsWith("https://") -> path
        path.startsWith("//") -> "https:$path"
        path.startsWith("/") -> "${baseUrl.trimEnd('/')}$path"
        else -> "${baseUrl.trimEnd('/')}/$path"
    }

    protected suspend fun emitEvent(event: String) {
        eventFlow.emit(event)
    }

    open suspend fun isAvailable(): Boolean = true
    open fun getCapabilities(): SourceCapabilities = SourceCapabilities()

    companion object {
        val defaultFallbackClient: HttpClient by lazy { HttpClient() }
        fun generateSourceId(key: String): Long {
            var hash = 0L
            for (c in key) hash = 31 * hash + c.code
            return hash and Long.MAX_VALUE
        }
    }
}

abstract class ParsedHttpSource(private val dependencies: Dependencies) : HttpSource(dependencies) {
    open fun getUserAgent(): String = DEFAULT_USER_AGENT

    open fun HttpRequestBuilder.headersBuilder(
        block: HeadersBuilder.() -> Unit = {
            append(HttpHeaders.UserAgent, getUserAgent())
            append(HttpHeaders.CacheControl, "max-age=0")
        }
    ) {
        headers(block)
    }

    fun requestBuilder(
        url: String,
        block: HeadersBuilder.() -> Unit = {
            append(HttpHeaders.UserAgent, getUserAgent())
            append(HttpHeaders.CacheControl, "max-age=0")
        }
    ): HttpRequestBuilder = HttpRequestBuilder().apply {
        url(url)
        headers(block)
    }

    protected open fun detailRequest(manga: MangaInfo): HttpRequestBuilder = requestBuilder(manga.key)

    override suspend fun getMangaDetails(manga: MangaInfo, commands: List<Command<*>>): MangaInfo =
        detailParse(client.get(detailRequest(manga)).asJsoup())

    open fun chaptersRequest(book: MangaInfo): HttpRequestBuilder = requestBuilder(book.key)

    override suspend fun getChapterList(manga: MangaInfo, commands: List<Command<*>>): List<ChapterInfo> =
        chaptersParse(client.get(chaptersRequest(manga)).asJsoup())

    override suspend fun getPageList(chapter: ChapterInfo, commands: List<Command<*>>): List<Page> =
        getContents(chapter).map { Text(it) }

    open suspend fun getContents(chapter: ChapterInfo): List<String> =
        pageContentParse(client.get(contentRequest(chapter)).asJsoup())

    open fun contentRequest(chapter: ChapterInfo): HttpRequestBuilder = requestBuilder(chapter.key)

    abstract fun chapterFromElement(element: Element): ChapterInfo
    abstract fun chaptersSelector(): String
    open fun chaptersParse(document: Document): List<ChapterInfo> =
        document.select(chaptersSelector()).map { chapterFromElement(it) }

    abstract fun pageContentParse(document: Document): List<String>
    abstract fun detailParse(document: Document): MangaInfo

    fun bookListParse(
        document: Document,
        elementSelector: String,
        nextPageSelector: String?,
        parser: (element: Element) -> MangaInfo
    ): MangasPageInfo {
        val books = document.select(elementSelector).map(parser)
        val hasNextPage = nextPageSelector?.let { document.select(it).firstOrNull() } != null
        return MangasPageInfo(books, hasNextPage)
    }
}

abstract class SourceFactory(
    private val deps: Dependencies
) : HttpSource(deps) {
    open val detailFetcher: Detail = Detail()
    open val chapterFetcher: Chapters = Chapters()
    open val contentFetcher: Content = Content()
    open val exploreFetchers: List<BaseExploreFetcher> = listOf()

    class LatestListing : Listing(name = "Latest")
    class FetcherListing(val key: String, name: String) : Listing(name)

    open fun getCustomBaseUrl(): String = baseUrl
    open fun getUserAgent(): String = DEFAULT_USER_AGENT
    open val page: String = "{page}"
    open val query: String = "{query}"

    open fun HttpRequestBuilder.headersBuilder(
        block: HeadersBuilder.() -> Unit = {
            append(HttpHeaders.UserAgent, getUserAgent())
            append(HttpHeaders.CacheControl, "max-age=0")
        }
    ) {
        headers(block)
    }

    open fun requestBuilder(
        url: String,
        block: HeadersBuilder.() -> Unit = {
            append(HttpHeaders.UserAgent, getUserAgent())
            append(HttpHeaders.CacheControl, "max-age=0")
        }
    ): HttpRequestBuilder = HttpRequestBuilder().apply {
        url(url)
        headers(block)
    }

    override fun getListings(): List<Listing> {
        val nonSearch = exploreFetchers.filter { it.type != Type.Search }
        return if (nonSearch.isNotEmpty()) {
            nonSearch.map { FetcherListing(it.key, it.key.replaceFirstChar { c -> c.uppercase() }) }
        } else {
            listOf(LatestListing())
        }
    }

    override fun getFilters(): FilterList = listOf(Filter.Title())

    open suspend fun getListRequest(
        baseExploreFetcher: BaseExploreFetcher,
        page: Int,
        query: String = ""
    ): Document {
        val encodedQuery = runCatching { URLEncoder.encode(baseExploreFetcher.onQuery(query), "UTF-8") }
            .getOrDefault(query)
        val pageStr = baseExploreFetcher.onPage(page.toString())
        val rawEndpoint = (baseExploreFetcher.endpoint ?: "")
            .replace(this.page, pageStr)
            .replace(this.query, encodedQuery)
        val targetUrl = if (rawEndpoint.startsWith("http://") || rawEndpoint.startsWith("https://")) {
            rawEndpoint
        } else {
            "${getCustomBaseUrl().trimEnd('/')}/${rawEndpoint.trimStart('/')}"
        }
        return client.get(requestBuilder(targetUrl)).asJsoup()
    }

    override suspend fun getMangaList(sort: Listing?, page: Int): MangasPageInfo {
        val fetcher = when (sort) {
            is FetcherListing -> exploreFetchers.firstOrNull { it.key == sort.key }
            else -> null
        } ?: exploreFetchers.firstOrNull { it.type != Type.Search }
            ?: exploreFetchers.firstOrNull()
            ?: return MangasPageInfo.empty()
        val doc = getListRequest(fetcher, page, "")
        return parseExploreDocument(doc, fetcher, page)
    }

    override suspend fun getMangaList(filters: FilterList, page: Int): MangasPageInfo {
        val queryText = filters.filterIsInstance<Filter.Title>().firstOrNull()?.value
            ?: filters.filterIsInstance<Filter.Text>().firstOrNull()?.value
            ?: ""
        if (queryText.isNotBlank()) {
            val searchFetcher = exploreFetchers.firstOrNull { it.type == Type.Search }
                ?: return MangasPageInfo.empty()
            val doc = getListRequest(searchFetcher, page, queryText)
            return parseExploreDocument(doc, searchFetcher, page)
        }
        return getMangaList(getListings().firstOrNull(), page)
    }

    open fun bookListParse(
        document: Document,
        elementSelector: String,
        baseExploreFetcher: BaseExploreFetcher,
        parser: (element: Element) -> MangaInfo,
        page: Int
    ): MangasPageInfo {
        val books = document.select(elementSelector).mapNotNull { el ->
            runCatching { parser(el) }.getOrNull()?.takeIf { it.isValid() }
        }
        val hasNext = when {
            baseExploreFetcher.infinitePage -> books.isNotEmpty()
            baseExploreFetcher.maxPage != -1 -> page < baseExploreFetcher.maxPage
            else -> {
                val txt = selectorString(document, baseExploreFetcher.nextPageSelector, baseExploreFetcher.nextPageAtt).trim()
                baseExploreFetcher.nextPageValue?.let { it == txt } ?: txt.isNotBlank()
            }
        }
        return MangasPageInfo(books, hasNext)
    }

    private fun parseExploreDocument(
        doc: Document,
        fetcher: BaseExploreFetcher,
        page: Int
    ): MangasPageInfo {
        val sel = fetcher.selector ?: return MangasPageInfo.empty()
        return bookListParse(doc, sel, fetcher, { el ->
            val rawLink = selectorString(el, fetcher.linkSelector, fetcher.linkAtt)
            val resolvedLink = if (fetcher.addBaseUrlToLink) getAbsoluteUrl(rawLink) else rawLink
            val link = fetcher.onLink(resolvedLink, fetcher.key)
            val rawName = selectorString(el, fetcher.nameSelector, fetcher.nameAtt)
            val name = fetcher.onName(rawName, fetcher.key)
            val rawCover = selectorString(el, fetcher.coverSelector, fetcher.coverAtt)
            val resolvedCover = if (fetcher.addBaseurlToCoverLink) getAbsoluteUrl(rawCover) else rawCover
            val cover = fetcher.onCover(resolvedCover, fetcher.key)
            MangaInfo(key = link, title = name, cover = cover)
        }, page)
    }

    override suspend fun getMangaDetails(manga: MangaInfo, commands: List<Command<*>>): MangaInfo {
        val doc = client.get(requestBuilder(getAbsoluteUrl(manga.key))).asJsoup()
        return detailParse(doc).let { parsed ->
            parsed.copy(
                key = manga.key,
                title = parsed.title.ifBlank { manga.title },
                cover = parsed.cover.ifBlank { manga.cover }
            )
        }
    }

    open fun detailParse(document: Document): MangaInfo {
        val d = detailFetcher
        val name = d.onName(selectorString(document, d.nameSelector, d.nameAtt))
        val rawCover = selectorString(document, d.coverSelector, d.coverAtt)
        val cover = d.onCover(if (d.addBaseurlToCoverLink) getAbsoluteUrl(rawCover) else rawCover)
        val desc = d.onDescription(selectorList(document, d.descriptionSelector, d.descriptionAtt)).joinToString("\n")
        val author = d.onAuthor(selectorString(document, d.authorBookSelector, d.authorBookAtt))
        val genres = d.onCategory(selectorList(document, d.categorySelector, d.categoryAtt))
        val status = d.onStatus(selectorString(document, d.statusSelector, d.statusAtt))
        return MangaInfo(
            key = "",
            title = name,
            cover = cover,
            description = desc,
            author = author,
            genres = genres,
            status = status
        )
    }

    override suspend fun getChapterList(manga: MangaInfo, commands: List<Command<*>>): List<ChapterInfo> {
        val doc = client.get(requestBuilder(getAbsoluteUrl(manga.key))).asJsoup()
        return chaptersParse(doc)
    }

    open fun chaptersParse(document: Document): List<ChapterInfo> {
        val c = chapterFetcher
        val sel = c.selector ?: return emptyList()
        val list = document.select(sel).mapNotNull { el ->
            val rawLink = selectorString(el, c.linkSelector, c.linkAtt)
            val link = c.onLink(if (c.addBaseUrlToLink) getAbsoluteUrl(rawLink) else rawLink)
            val name = c.onName(selectorString(el, c.nameSelector, c.nameAtt))
            if (link.isBlank() && name.isBlank()) return@mapNotNull null
            val numStr = c.onNumber(selectorString(el, c.numberSelector, c.numberAtt))
            val num = numStr.toFloatOrNull() ?: ChapterInfo.extractChapterNumber(name)
            val dateStr = selectorString(el, c.uploadDateSelector, c.uploadDateAtt)
            val scanlator = c.onTranslator(selectorString(el, c.translatorSelector, c.translatorAtt))
            ChapterInfo(
                key = link,
                name = name,
                number = num,
                dateUpload = if (dateStr.isNotBlank()) c.uploadDateParser(dateStr) else 0L,
                scanlator = scanlator
            )
        }
        return if (c.reverseChapterList) list.reversed() else list
    }

    override suspend fun getPageList(chapter: ChapterInfo, commands: List<Command<*>>): List<Page> {
        val doc = client.get(requestBuilder(getAbsoluteUrl(chapter.key))).asJsoup()
        return pageContentParse(doc).map { Text(it) }
    }

    open fun pageContentParse(document: Document): List<String> {
        val c = contentFetcher
        val title = c.onTitle(selectorString(document, c.pageTitleSelector, c.pageTitleAtt))
        val paragraphs = c.onContent(selectorList(document, c.pageContentSelector, c.pageContentAtt))
        return buildList {
            if (title.isNotBlank()) add(title)
            addAll(paragraphs.filter { it.isNotBlank() })
        }
    }

    protected fun selectorString(root: Element, selector: String?, att: String?): String {
        val target = if (selector.isNullOrBlank()) root else root.selectFirst(selector) ?: return ""
        return if (!att.isNullOrBlank()) target.attr(att) else target.text()
    }

    protected fun selectorList(root: Element, selector: String?, att: String?): List<String> {
        if (selector.isNullOrBlank()) return emptyList()
        return root.select(selector).mapNotNull { el ->
            val v = if (!att.isNullOrBlank()) el.attr(att) else el.text()
            v.trim().takeIf { it.isNotEmpty() }
        }
    }

    enum class Type { Search, Others }

    open class Detail(
        val nameSelector: String? = null,
        val nameAtt: String? = null,
        val onName: (String) -> String = { it },
        val coverSelector: String? = null,
        val coverAtt: String? = null,
        val onCover: (String) -> String = { it },
        val addBaseurlToCoverLink: Boolean = false,
        val descriptionSelector: String? = null,
        val descriptionAtt: String? = null,
        val onDescription: (List<String>) -> List<String> = { it },
        val authorBookSelector: String? = null,
        val authorBookAtt: String? = null,
        val onAuthor: (String) -> String = { it },
        val categorySelector: String? = null,
        val categoryAtt: String? = null,
        val onCategory: (List<String>) -> List<String> = { it },
        val statusSelector: String? = null,
        val statusAtt: String? = null,
        val onStatus: (String) -> Long = { MangaInfo.parseStatus(it) },
        val type: Type = Type.Others
    )

    open class Chapters(
        val selector: String? = null,
        val addBaseUrlToLink: Boolean = false,
        val reverseChapterList: Boolean = false,
        val linkSelector: String? = null,
        val linkAtt: String? = null,
        val onLink: (String) -> String = { it },
        val nameSelector: String? = null,
        val nameAtt: String? = null,
        val onName: (String) -> String = { it },
        val numberSelector: String? = null,
        val numberAtt: String? = null,
        val onNumber: (String) -> String = { it },
        val uploadDateSelector: String? = null,
        val uploadDateAtt: String? = null,
        val uploadDateParser: (String) -> Long = { 0L },
        val translatorSelector: String? = null,
        val translatorAtt: String? = null,
        val onTranslator: (String) -> String = { it },
        val type: Type = Type.Others
    )

    open class Content(
        val pageTitleSelector: String? = null,
        val pageTitleAtt: String? = null,
        val onTitle: (String) -> String = { it },
        val pageContentSelector: String? = null,
        val pageContentAtt: String? = null,
        val onContent: (List<String>) -> List<String> = { it },
        val type: Type = Type.Others
    )

    open class BaseExploreFetcher(
        val key: String,
        val endpoint: String? = null,
        val selector: String? = null,
        val addBaseUrlToLink: Boolean = false,
        val nextPageSelector: String? = null,
        val nextPageAtt: String? = null,
        val nextPageValue: String? = null,
        val addBaseurlToCoverLink: Boolean = false,
        val linkSelector: String? = null,
        val linkAtt: String? = null,
        val onLink: (url: String, key: String) -> String = { url, _ -> url },
        val nameSelector: String? = null,
        val nameAtt: String? = null,
        val onName: (name: String, key: String) -> String = { name, _ -> name },
        val coverSelector: String? = null,
        val coverAtt: String? = null,
        val onCover: (cover: String, key: String) -> String = { cover, _ -> cover },
        val onQuery: (query: String) -> String = { it },
        val onPage: (page: String) -> String = { it },
        val infinitePage: Boolean = false,
        val maxPage: Int = -1,
        val type: Type = Type.Others
    )
}
