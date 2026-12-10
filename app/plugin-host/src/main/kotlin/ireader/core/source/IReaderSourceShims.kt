@file:Suppress("unused", "unused_parameter")

package ireader.core.source

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.request.url
import io.ktor.http.HeadersBuilder
import io.ktor.http.HttpHeaders
import com.kestrel.core.network.KestrelCookieJar
import ireader.core.http.DEFAULT_USER_AGENT
import ireader.core.http.HttpClientsInterface
import ireader.core.http.IReaderCloudflareException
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.security.MessageDigest

class Dependencies(
    val httpClients: HttpClientsInterface,
    val preferences: PreferenceStore,
)

object SourceHelpers {
    fun buildAbsoluteUrl(baseUrl: String, path: String): String {
        val clean = path.trim()
        if (clean.isBlank()) return ""
        if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            return clean
        }
        if (clean.startsWith("//")) return "https:$clean"
        val cleanBase = baseUrl.trimEnd('/')
        if (cleanBase.isBlank()) return clean
        return if (clean.startsWith("/")) "$cleanBase$clean" else "$cleanBase/$clean"
    }
}

private val defaultFallbackClient: HttpClient by lazy {
    HttpClient(OkHttp) {
        followRedirects = true
    }
}

internal fun generateSourceId(key: String): Long {
    val bytes = MessageDigest.getInstance("MD5").digest(key.toByteArray(Charsets.UTF_8))
    return (0..7).map { bytes[it].toLong() and 0xff shl 8 * (7 - it) }
        .reduce(Long::or) and Long.MAX_VALUE
}

interface Source {
    val id: Long
    val name: String
    val lang: String

    suspend fun getMangaDetails(manga: MangaInfo, commands: List<Command<*>>): MangaInfo
    suspend fun getChapterList(manga: MangaInfo, commands: List<Command<*>>): List<ChapterInfo>
    suspend fun getPageList(chapter: ChapterInfo, commands: List<Command<*>>): List<Page>

    suspend fun getChapterListPaged(
        manga: MangaInfo,
        page: Int,
        commands: List<Command<*>>,
    ): ChaptersPageInfo {
        val chapters = getChapterList(manga, commands)
        return ChaptersPageInfo.singlePage(chapters)
    }

    fun supportsPaginatedChapters(): Boolean = false

    suspend fun getRecommendations(
        manga: MangaInfo,
        commands: List<Command<*>>,
    ): List<RecommendationInfo> = emptyList()

    fun supportsRecommendations(): Boolean = false

    fun getCoverRequest(url: String): Pair<String, Map<String, String>> = url to emptyMap()

    fun getCapabilities(): SourceCapabilities = SourceCapabilities(
        supportsPaginatedChapters = supportsPaginatedChapters(),
        supportsRecommendations = supportsRecommendations(),
    )

    fun isValid(): Boolean = name.isNotBlank() && lang.isNotBlank()
}

data class SourceCapabilities(
    val supportsPaginatedChapters: Boolean = false,
    val supportsRecommendations: Boolean = false,
    val supportsSearch: Boolean = true,
    val supportsFilters: Boolean = false,
    val supportsLatest: Boolean = false,
)

interface CatalogSource : Source {
    companion object {
        const val TYPE_NOVEL = 0
        const val TYPE_MANGA = 1
        const val TYPE_MOVIE = 2

        fun getTypeName(type: Int): String = when (type) {
            TYPE_NOVEL -> "Novel"
            TYPE_MANGA -> "Manga"
            TYPE_MOVIE -> "Movie"
            else -> "Unknown"
        }
    }

    override val lang: String

    suspend fun getMangaList(sort: Listing?, page: Int): MangasPageInfo
    suspend fun getMangaList(filters: FilterList, page: Int): MangasPageInfo
    fun getListings(): List<Listing>
    fun getFilters(): FilterList
    fun getCommands(): CommandList

    fun supportsSearch(): Boolean = getFilters().isNotEmpty()
    fun supportsLatest(): Boolean = getListings().isNotEmpty()
    fun hasFilters(): Boolean = getFilters().isNotEmpty()
    fun hasCommands(): Boolean = getCommands().isNotEmpty()
}

abstract class HttpSource(private val dependencies: Dependencies? = null) : CatalogSource {

    abstract val baseUrl: String
    open val versionId: Int = 1
    val eventFlow = MutableSharedFlow<String>()

    override val id: Long by lazy {
        val key = "${name.lowercase()}/$lang/$versionId"
        generateSourceId(key)
    }

    open val client: HttpClient
        get() = dependencies?.httpClients?.cloudflareClient
            ?: dependencies?.httpClients?.default
            ?: defaultFallbackClient

    open val type: Int = CatalogSource.TYPE_NOVEL

    override fun toString(): String = "$name (${lang.uppercase()})"

    open suspend fun getPage(page: PageUrl): PageComplete {
        throw Exception("Incomplete source implementation. Please override getPage when using PageUrl")
    }

    open fun getImageRequest(page: ImageUrl): Pair<HttpClient, HttpRequestBuilder> {
        return client to HttpRequestBuilder().apply { url(page.url) }
    }

    override fun getCoverRequest(url: String): Pair<String, Map<String, String>> {
        val headers = mutableMapOf("User-Agent" to KestrelCookieJar.getEffectiveUserAgent(url.ifBlank { baseUrl }))
        if (baseUrl.isNotBlank()) headers["Referer"] = "${baseUrl.trimEnd('/')}/"
        return url to headers
    }

    override fun getListings(): List<Listing> = emptyList()
    override fun getFilters(): FilterList = emptyList()
    override fun getCommands(): CommandList = emptyList()

    override suspend fun getMangaList(sort: Listing?, page: Int): MangasPageInfo =
        MangasPageInfo.empty()

    override suspend fun getMangaList(filters: FilterList, page: Int): MangasPageInfo =
        MangasPageInfo.empty()

    override suspend fun getMangaDetails(manga: MangaInfo, commands: List<Command<*>>): MangaInfo = manga
    override suspend fun getChapterList(manga: MangaInfo, commands: List<Command<*>>): List<ChapterInfo> = emptyList()
    override suspend fun getPageList(chapter: ChapterInfo, commands: List<Command<*>>): List<Page> = emptyList()
}

abstract class ParsedHttpSource(private val dependencies: Dependencies) : HttpSource(dependencies) {

    override val id: Long by lazy {
        val key = "${name.lowercase()}/$lang/$versionId"
        generateSourceId(key)
    }

    open fun getUserAgent(): String = KestrelCookieJar.getEffectiveUserAgent(baseUrl)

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

    protected open fun detailRequest(manga: MangaInfo): HttpRequestBuilder =
        requestBuilder(manga.key)

    override suspend fun getMangaDetails(manga: MangaInfo, commands: List<Command<*>>): MangaInfo {
        return detailParse(client.get(detailRequest(manga)).asJsoup())
    }

    abstract fun detailParse(document: Document): MangaInfo

    open fun chaptersRequest(book: MangaInfo): HttpRequestBuilder =
        requestBuilder(book.key)

    open fun chaptersSelector(): String = ""
    open fun chapterFromElement(element: Element): ChapterInfo = ChapterInfo("", "")
    open fun chaptersParse(document: Document): List<ChapterInfo> =
        if (chaptersSelector().isBlank()) emptyList()
        else document.select(chaptersSelector()).map { chapterFromElement(it) }

    override suspend fun getChapterList(manga: MangaInfo, commands: List<Command<*>>): List<ChapterInfo> {
        return chaptersParse(client.get(chaptersRequest(manga)).asJsoup())
    }

    open fun contentRequest(chapter: ChapterInfo): HttpRequestBuilder =
        requestBuilder(chapter.key)

    abstract fun pageContentParse(document: Document): List<String>

    open suspend fun getContents(chapter: ChapterInfo): List<String> =
        pageContentParse(client.get(contentRequest(chapter)).asJsoup())

    override suspend fun getPageList(chapter: ChapterInfo, commands: List<Command<*>>): List<Page> {
        return getContents(chapter).map { Text(it) }
    }
}

/**
 * Binary-compatible implementation of IReader's declarative [SourceFactory].
 * Every data class constructor parameter name, type, order, and default matches
 * `ireader.core.source.SourceFactory` in IReader `source-api` so compiled v2.1 APKs
 * invoke synthetic `$default` constructors cleanly without `NoSuchMethodError`.
 */
abstract class SourceFactory(
    private val deps: Dependencies,
) : HttpSource(deps) {

    open val detailFetcher: Detail = Detail()
    open val chapterFetcher: Chapters = Chapters()
    open val contentFetcher: Content = Content()
    open val exploreFetchers: List<BaseExploreFetcher> = listOf()

    class LatestListing() : Listing(name = "Latest")
    class FetcherListing(val key: String, name: String) : Listing(name)

    open fun getCustomBaseUrl(): String = baseUrl

    override fun getListings(): List<Listing> {
        val nonSearchFetchers = exploreFetchers.filter { it.type != Type.Search }
        return if (nonSearchFetchers.isEmpty()) {
            listOf(LatestListing())
        } else {
            nonSearchFetchers.map { FetcherListing(it.key, it.key) }
        }
    }

    override fun getFilters(): FilterList {
        val nonSearch = exploreFetchers.filter { it.type != Type.Search }
        return buildList {
            if (exploreFetchers.any { it.type == Type.Search }) {
                add(Filter.Title())
            }
            if (nonSearch.isNotEmpty()) {
                add(Filter.Sort("Sort By", nonSearch.map { it.key }.toTypedArray()))
            }
        }
    }

    override fun getCommands(): CommandList = listOf(
        Command.Detail.Fetch(),
        Command.Chapter.Fetch(),
        Command.Content.Fetch(),
    )

    open fun bookListParse(
        document: Document,
        elementSelector: String,
        baseExploreFetcher: BaseExploreFetcher,
        parser: (element: Element) -> MangaInfo,
        page: Int,
    ): MangasPageInfo {
        val elements = document.select(elementSelector)
        if (elements.isEmpty() && KestrelCookieJar.isCloudflareOrWafHtml(document.outerHtml())) {
            throw IReaderCloudflareException(
                targetUrl = baseUrl.ifBlank { document.location().orEmpty() },
                message = "Captcha error, please open in webview"
            )
        }
        val books = elements.mapNotNull { element ->
            try {
                parser(element).takeIf { it.title.isNotBlank() && it.key.isNotBlank() }
            } catch (err: LinkageError) {
                throw err
            } catch (_: Throwable) {
                null
            }
        }

        val hasNextPage = when {
            baseExploreFetcher.infinitePage -> books.isNotEmpty()
            baseExploreFetcher.maxPage > 0 -> page < baseExploreFetcher.maxPage && books.isNotEmpty()
            !baseExploreFetcher.nextPageSelector.isNullOrBlank() -> {
                val nextText = selectorReturnerStringType(
                    document,
                    baseExploreFetcher.nextPageSelector,
                    baseExploreFetcher.nextPageAtt
                )
                val expected = baseExploreFetcher.nextPageValue
                if (expected.isNullOrBlank()) {
                    nextText.isNotBlank() || document.selectFirst(baseExploreFetcher.nextPageSelector) != null
                } else {
                    nextText.contains(expected, ignoreCase = true)
                }
            }
            else -> books.isNotEmpty()
        }

        return MangasPageInfo(books, hasNextPage)
    }

    open fun getUserAgent(): String = KestrelCookieJar.getEffectiveUserAgent(baseUrl)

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

    open val page: String = "{page}"
    open val query: String = "{query}"

    open suspend fun getListRequest(
        baseExploreFetcher: BaseExploreFetcher,
        page: Int,
        query: String = "",
    ): Document {
        val url = buildFetcherUrl(baseExploreFetcher, page, query)
        return client.get(requestBuilder(url)).asJsoup()
    }

    protected fun buildFetcherUrl(
        fetcher: BaseExploreFetcher,
        page: Int,
        query: String = "",
    ): String {
        val endpoint = fetcher.endpoint.orEmpty()
        val rawProcessedQuery = fetcher.onQuery(query)
        val processedQuery = if (' ' in rawProcessedQuery) {
            runCatching { URLEncoder.encode(rawProcessedQuery, "UTF-8") }.getOrDefault(rawProcessedQuery)
        } else {
            rawProcessedQuery
        }
        val processedPage = fetcher.onPage(page.toString())
        val resolvedEndpoint = endpoint
            .replace(this@SourceFactory.page, processedPage)
            .replace(this@SourceFactory.query, processedQuery)
        if (resolvedEndpoint.startsWith("http://", ignoreCase = true) ||
            resolvedEndpoint.startsWith("https://", ignoreCase = true)
        ) {
            return resolvedEndpoint
        }
        return buildString {
            append(getCustomBaseUrl().trimEnd('/'))
            if (resolvedEndpoint.isNotEmpty() && !resolvedEndpoint.startsWith("/")) {
                append('/')
            }
            append(resolvedEndpoint)
        }
    }

    open suspend fun getLists(
        baseExploreFetcher: BaseExploreFetcher,
        page: Int,
        query: String = "",
        filters: FilterList,
    ): MangasPageInfo {
        val selector = baseExploreFetcher.selector
            ?: return MangasPageInfo(emptyList(), false)
        val document = getListRequest(baseExploreFetcher, page, query)
        return bookListParse(
            document = document,
            elementSelector = selector,
            baseExploreFetcher = baseExploreFetcher,
            parser = { element -> parseMangaFromElement(element, baseExploreFetcher) },
            page = page,
        )
    }

    protected open fun parseMangaFromElement(
        element: Element,
        fetcher: BaseExploreFetcher,
    ): MangaInfo {
        val title = selectorReturnerStringType(element, fetcher.nameSelector, fetcher.nameAtt)
            .trim()
            .let { fetcher.onName(it, fetcher.key) }

        val url = selectorReturnerStringType(element, fetcher.linkSelector, fetcher.linkAtt)
            .trim()
            .let { fetcher.onLink(it, fetcher.key) }
            .let { if (fetcher.addBaseUrlToLink) buildAbsoluteUrl(it) else it }

        val cover = selectorReturnerStringType(element, fetcher.coverSelector, fetcher.coverAtt)
            .trim()
            .let { fetcher.onCover(it, fetcher.key) }
            .let { if (fetcher.addBaseurlToCoverLink) buildAbsoluteUrl(it) else it }

        return MangaInfo(key = url, title = title, cover = cover)
    }

    protected fun buildAbsoluteUrl(path: String): String =
        SourceHelpers.buildAbsoluteUrl(getCustomBaseUrl(), path)

    override suspend fun getMangaList(sort: Listing?, page: Int): MangasPageInfo {
        val nonSearchFetchers = exploreFetchers.filter { it.type != Type.Search }
        val fetcher = when (sort) {
            is FetcherListing -> nonSearchFetchers.find { it.key == sort.key }
            else -> nonSearchFetchers.firstOrNull()
        } ?: return emptyMangaPage()
        return getLists(fetcher, page, "", emptyList())
    }

    override suspend fun getMangaList(filters: FilterList, page: Int): MangasPageInfo {
        val titleFilter = filters.findInstance<Filter.Title>()
        val sortFilter = filters.findInstance<Filter.Sort>()

        titleFilter?.value?.takeIf { it.isNotBlank() }?.let { q ->
            val searchFetcher = exploreFetchers.firstOrNull { it.type == Type.Search }
                ?: return emptyMangaPage()
            return getLists(searchFetcher, page, q, filters)
        }

        sortFilter?.value?.index?.let { sortIndex ->
            val nonSearchFetchers = exploreFetchers.filter { it.type != Type.Search }
            val sortFetcher = nonSearchFetchers.getOrNull(sortIndex)
                ?: return emptyMangaPage()
            return getLists(sortFetcher, page, "", filters)
        }

        return emptyMangaPage()
    }

    protected fun emptyMangaPage(): MangasPageInfo = MangasPageInfo(emptyList(), false)

    open fun chapterFromElement(element: Element): ChapterInfo {
        val link = selectorReturnerStringType(element, chapterFetcher.linkSelector, chapterFetcher.linkAtt)
            .trim()
            .let { chapterFetcher.onLink(it) }
            .let { if (chapterFetcher.addBaseUrlToLink) buildAbsoluteUrl(it) else it }

        val name = selectorReturnerStringType(element, chapterFetcher.nameSelector, chapterFetcher.nameAtt)
            .trim()
            .let { chapterFetcher.onName(it) }

        val numberText = selectorReturnerStringType(element, chapterFetcher.numberSelector, chapterFetcher.numberAtt)
            .trim()
            .let { chapterFetcher.onNumber(it) }
        val number = numberText.toFloatOrNull() ?: ChapterInfo.extractChapterNumber(name)

        val uploadDateText = selectorReturnerStringType(element, chapterFetcher.uploadDateSelector, chapterFetcher.uploadDateAtt)
            .trim()
        val uploadDate = runCatching { chapterFetcher.uploadDateParser(uploadDateText) }.getOrDefault(0L)

        val translator = selectorReturnerStringType(element, chapterFetcher.translatorSelector, chapterFetcher.translatorAtt)
            .trim()
            .let { chapterFetcher.onTranslator(it) }

        return ChapterInfo(
            key = link,
            name = name,
            dateUpload = uploadDate,
            number = number,
            scanlator = translator,
        )
    }

    open fun chaptersParse(document: Document): List<ChapterInfo> {
        val sel = chapterFetcher.selector ?: return emptyList()
        return document.select(sel).mapNotNull { el ->
            runCatching { chapterFromElement(el) }.getOrNull()?.takeIf {
                it.key.isNotBlank() && it.name.isNotBlank()
            }
        }
    }

    open suspend fun getChapterListRequest(
        manga: MangaInfo,
        commands: List<Command<*>>,
    ): Document {
        return client.get(requestBuilder(manga.key)).asJsoup()
    }

    override suspend fun getChapterList(
        manga: MangaInfo,
        commands: List<Command<*>>,
    ): List<ChapterInfo> = withContext(Dispatchers.IO) {
        commands.findInstance<Command.Chapter.Fetch>()?.let { cmd ->
            if (cmd.html.isNotBlank()) {
                return@withContext applyChapterSorting(chaptersParse(Ksoup.parse(cmd.html)))
            }
        }
        val document = getChapterListRequest(manga, commands)
        val chapters = chaptersParse(document)
        applyChapterSorting(chapters)
    }

    protected open fun applyChapterSorting(chapters: List<ChapterInfo>): List<ChapterInfo> {
        return if (chapterFetcher.reverseChapterList) chapters.reversed() else chapters
    }

    open fun statusParser(text: String): Long = detailFetcher.onStatus(text)

    open fun detailParse(document: Document): MangaInfo {
        val title = selectorReturnerStringType(document, detailFetcher.nameSelector, detailFetcher.nameAtt)
            .trim()
            .let { detailFetcher.onName(it) }

        val cover = selectorReturnerStringType(document, detailFetcher.coverSelector, detailFetcher.coverAtt)
            .trim()
            .let { detailFetcher.onCover(it) }
            .let { if (detailFetcher.addBaseurlToCoverLink) buildAbsoluteUrl(it) else it }

        val author = selectorReturnerStringType(document, detailFetcher.authorBookSelector, detailFetcher.authorBookAtt)
            .trim()
            .let { detailFetcher.onAuthor(it) }

        val status = selectorReturnerStringType(document, detailFetcher.statusSelector, detailFetcher.statusAtt)
            .trim()
            .let { statusParser(it) }

        val description = selectorReturnerListType(document, detailFetcher.descriptionSelector, detailFetcher.descriptionBookAtt)
            .let { detailFetcher.onDescription(it) }
            .filter { it.isNotBlank() }
            .joinToString("\n\n")

        val genres = selectorReturnerListType(document, detailFetcher.categorySelector, detailFetcher.categoryAtt)
            .let { detailFetcher.onCategory(it) }
            .filter { it.isNotBlank() }

        return MangaInfo(
            key = "",
            title = title,
            cover = cover,
            description = description,
            author = author,
            genres = genres,
            status = status,
        )
    }

    open suspend fun getMangaDetailsRequest(
        manga: MangaInfo,
        commands: List<Command<*>>,
    ): Document {
        return client.get(requestBuilder(manga.key)).asJsoup()
    }

    override suspend fun getMangaDetails(manga: MangaInfo, commands: List<Command<*>>): MangaInfo {
        commands.findInstance<Command.Detail.Fetch>()?.let { cmd ->
            if (cmd.html.isNotBlank()) {
                return detailParse(Ksoup.parse(cmd.html)).copy(key = cmd.url.ifBlank { manga.key })
            }
        }
        val document = getMangaDetailsRequest(manga, commands)
        return detailParse(document).copy(key = manga.key)
    }

    open suspend fun getContentRequest(chapter: ChapterInfo, commands: List<Command<*>>): Document {
        return client.get(requestBuilder(chapter.key)).asJsoup()
    }

    open suspend fun getContents(chapter: ChapterInfo, commands: List<Command<*>>): List<Page> {
        return pageContentParse(getContentRequest(chapter, commands))
    }

    open fun pageContentParse(document: Document): List<Page> {
        val content = selectorReturnerListType(document, contentFetcher.pageContentSelector, contentFetcher.pageContentAtt)
            .let { contentFetcher.onContent(it) }
            .filter { it.isNotBlank() }

        val title = selectorReturnerStringType(document, contentFetcher.pageTitleSelector, contentFetcher.pageTitleAtt)
            .trim()
            .let { contentFetcher.onTitle(it) }

        return buildList {
            if (title.isNotBlank()) add(title.toPage())
            addAll(content.map { it.toPage() })
        }
    }

    open fun String.toPage(): Page = Text(this)
    open fun List<String>.toPage(): List<Page> = map { it.toPage() }

    override suspend fun getPageList(chapter: ChapterInfo, commands: List<Command<*>>): List<Page> {
        commands.findInstance<Command.Content.Fetch>()?.let { cmd ->
            if (cmd.html.isNotBlank()) {
                return pageContentParse(Ksoup.parse(cmd.html))
            }
        }
        return getContents(chapter, commands)
    }

    data class BaseExploreFetcher(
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
        val onName: (String, key: String) -> String = { url, _ -> url },
        val coverSelector: String? = null,
        val coverAtt: String? = null,
        val onCover: (String, key: String) -> String = { url, _ -> url },
        val onQuery: (query: String) -> String = { query -> query },
        val onPage: (page: String) -> String = { page -> page },
        val infinitePage: Boolean = false,
        val maxPage: Int = -1,
        val type: Type = Type.Others,
    )

    data class Detail(
        val addBaseurlToCoverLink: Boolean = false,
        val nameSelector: String? = null,
        val nameAtt: String? = null,
        val onName: (String) -> String = { it },
        val coverSelector: String? = null,
        val coverAtt: String? = null,
        val onCover: (String) -> String = { it },
        val descriptionSelector: String? = null,
        val descriptionBookAtt: String? = null,
        val onDescription: (List<String>) -> List<String> = { it },
        val authorBookSelector: String? = null,
        val authorBookAtt: String? = null,
        val onAuthor: (String) -> String = { it },
        val categorySelector: String? = null,
        val categoryAtt: String? = null,
        val onCategory: (List<String>) -> List<String> = { it },
        val statusSelector: String? = null,
        val statusAtt: String? = null,
        val onStatus: (String) -> Long = { MangaInfo.UNKNOWN },
        val type: Type = Type.Detail,
    )

    data class Chapters(
        val selector: String? = null,
        val addBaseUrlToLink: Boolean = false,
        val reverseChapterList: Boolean = false,
        val linkSelector: String? = null,
        val onLink: ((String) -> String) = { it },
        val linkAtt: String? = null,
        val nameSelector: String? = null,
        val nameAtt: String? = null,
        val onName: ((String) -> String) = { it },
        val numberSelector: String? = null,
        val numberAtt: String? = null,
        val onNumber: ((String) -> String) = { it },
        val uploadDateSelector: String? = null,
        val uploadDateAtt: String? = null,
        val uploadDateParser: (String) -> Long = { 0L },
        val translatorSelector: String? = null,
        val translatorAtt: String? = null,
        val onTranslator: ((String) -> String) = { it },
        val type: Type = Type.Chapters,
    )

    data class Content(
        val pageTitleSelector: String? = null,
        val pageTitleAtt: String? = null,
        val onTitle: (String) -> String = { it },
        val pageContentSelector: String? = null,
        val pageContentAtt: String? = null,
        val onContent: (List<String>) -> List<String> = { it },
        val type: Type = Type.Content,
    )

    enum class Type {
        Search,
        Detail,
        Chapters,
        Content,
        Others,
    }

    open fun selectorReturnerStringType(
        document: Document,
        selector: String? = null,
        att: String? = null,
    ): String {
        return try {
            when {
                selector.isNullOrBlank() && !att.isNullOrBlank() -> document.attr(att)
                !selector.isNullOrBlank() && att.isNullOrBlank() -> document.select(selector).text()
                !selector.isNullOrBlank() && !att.isNullOrBlank() -> document.select(selector).attr(att)
                else -> ""
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractImageAttrWithFallback(target: Element?, att: String): String {
        if (target == null) return ""
        val primary = target.attr(att).trim()
        val isPlaceholder = primary.isBlank() ||
            primary.startsWith("data:image/", ignoreCase = true) ||
            primary.endsWith("blank.gif", ignoreCase = true)
        if (!isPlaceholder || !att.equals("src", ignoreCase = true)) {
            return primary
        }
        val fallbackAttrs = listOf("data-src", "data-lazy-src", "data-original", "data-cfsrc", "data-echo")
        for (fb in fallbackAttrs) {
            val v = target.attr(fb).trim()
            if (v.isNotBlank() && !v.startsWith("data:image/", ignoreCase = true)) {
                return v
            }
        }
        val srcset = target.attr("srcset").trim()
        if (srcset.isNotBlank()) {
            val first = srcset.substringBefore(',').trim().substringBefore(' ').trim()
            if (first.isNotBlank() && !first.startsWith("data:image/", ignoreCase = true)) {
                return first
            }
        }
        return primary
    }

    open fun selectorReturnerStringType(
        element: Element,
        selector: String? = null,
        att: String? = null,
    ): String {
        return try {
            when {
                selector.isNullOrBlank() && !att.isNullOrBlank() ->
                    extractImageAttrWithFallback(element, att)
                !selector.isNullOrBlank() && att.isNullOrBlank() -> element.select(selector).text()
                !selector.isNullOrBlank() && !att.isNullOrBlank() -> {
                    val primary = extractImageAttrWithFallback(element.selectFirst(selector), att)
                    if (primary.isNotBlank()) primary else element.select(selector).attr(att)
                }
                else -> ""
            }
        } catch (_: Exception) {
            ""
        }
    }

    open fun selectorReturnerListType(
        element: Element,
        selector: String? = null,
        att: String? = null,
    ): List<String> {
        return try {
            when {
                selector.isNullOrBlank() && !att.isNullOrBlank() -> {
                    val value = element.attr(att)
                    if (value.isNotBlank()) listOf(value) else emptyList()
                }
                !selector.isNullOrBlank() && att.isNullOrBlank() -> {
                    element.select(selector).eachText().filter { it.isNotBlank() }
                }
                !selector.isNullOrBlank() && !att.isNullOrBlank() -> {
                    val value = element.select(selector).attr(att)
                    if (value.isNotBlank()) listOf(value) else emptyList()
                }
                else -> emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    open fun selectorReturnerListType(
        document: Document,
        selector: String? = null,
        att: String? = null,
    ): List<String> {
        return try {
            when {
                selector.isNullOrBlank() && !att.isNullOrBlank() -> {
                    val value = document.attr(att)
                    if (value.isNotBlank()) listOf(value) else emptyList()
                }
                !selector.isNullOrBlank() && att.isNullOrBlank() -> {
                    document.select(selector).mapNotNull {
                        val text = it.text()
                        if (text.isNotBlank()) text else null
                    }
                }
                !selector.isNullOrBlank() && !att.isNullOrBlank() -> {
                    val value = document.select(selector).attr(att)
                    if (value.isNotBlank()) listOf(value) else emptyList()
                }
                else -> emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
