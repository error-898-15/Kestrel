@file:Suppress("unused")

package ireader.core.source

import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import ireader.core.http.DEFAULT_USER_AGENT
import ireader.core.source.model.ChapterInfo
import ireader.core.source.model.MangaInfo

/**
 * Binary-compatible shim for `ireader.core.source.CloudflareHttpSource` used by Cloudflare-fronted
 * IReader v2.1+ extensions. Kestrel's [ireader.core.http.KestrelIReaderHttpClients] already performs
 * automatic WebView Cloudflare bypass and cookie sync on both `default` and `cloudflareClient`.
 */
abstract class CloudflareHttpSource(
    deps: Dependencies
) : ParsedHttpSource(deps) {
    open fun getUserAgent(): String = DEFAULT_USER_AGENT
}

class DetailBuilder {
    var nameSelector: String? = null
    var nameAtt: String? = null
    var nameExtractor: ((Element) -> String)? = null
    var coverSelector: String? = null
    var coverAtt: String? = null
    var coverExtractor: ((Element) -> String)? = null
    var authorBookSelector: String? = null
    var authorBookAtt: String? = null
    var authorExtractor: ((Element) -> String)? = null
    var descriptionSelector: String? = null
    var descriptionAtt: String? = null
    var descriptionExtractor: ((Element) -> String)? = null
    var categorySelector: String? = null
    var categoryAtt: String? = null
    var categoryExtractor: ((Element) -> List<String>)? = null
    var statusSelector: String? = null
    var statusAtt: String? = null
    var statusExtractor: ((Element) -> Long)? = null
    var addBaseurlToCoverLink: Boolean = false

    fun build(): SourceFactory.Detail = SourceFactory.Detail(
        nameSelector = nameSelector,
        nameAtt = nameAtt,
        coverSelector = coverSelector,
        coverAtt = coverAtt,
        authorBookSelector = authorBookSelector,
        authorBookAtt = authorBookAtt,
        descriptionSelector = descriptionSelector,
        descriptionBookAtt = descriptionAtt,
        categorySelector = categorySelector,
        categoryAtt = categoryAtt,
        statusSelector = statusSelector,
        statusAtt = statusAtt,
        addBaseurlToCoverLink = addBaseurlToCoverLink
    )
}

class ChaptersBuilder {
    var selector: String? = null
    var nameSelector: String? = null
    var nameAtt: String? = null
    var linkSelector: String? = null
    var linkAtt: String? = null
    var addBaseUrlToLink: Boolean = false
    var reverseChapterList: Boolean = false
    var customParser: ((Document) -> List<ChapterInfo>)? = null

    fun build(): SourceFactory.Chapters = SourceFactory.Chapters(
        selector = selector,
        nameSelector = nameSelector,
        nameAtt = nameAtt,
        linkSelector = linkSelector,
        linkAtt = linkAtt,
        addBaseUrlToLink = addBaseUrlToLink,
        reverseChapterList = reverseChapterList
    )
}

class ContentBuilder {
    var pageTitleSelector: String? = null
    var pageTitleAtt: String? = null
    var pageContentSelector: String? = null
    var pageContentAtt: String? = null
    var customParser: ((Document) -> List<String>)? = null

    fun build(): SourceFactory.Content = SourceFactory.Content(
        pageTitleSelector = pageTitleSelector,
        pageTitleAtt = pageTitleAtt,
        pageContentSelector = pageContentSelector,
        pageContentAtt = pageContentAtt
    )
}

class ExploreFetcherBuilder(
    var key: String = "",
    var endpoint: String = "",
    var selector: String = "",
    var nameSelector: String = "",
    var linkSelector: String = "",
    var coverSelector: String = "",
    var type: SourceFactory.Type = SourceFactory.Type.Others
) {
    var nameAtt: String? = null
    var linkAtt: String? = null
    var coverAtt: String? = null
    var nextPageSelector: String? = null
    var nextPageAtt: String? = null
    var nextPageValue: String? = null
    var addBaseUrlToLink: Boolean = false
    var addBaseurlToCoverLink: Boolean = false
    var maxPage: Int = -1
    var infinitePage: Boolean = false

    fun build(): SourceFactory.BaseExploreFetcher = SourceFactory.BaseExploreFetcher(
        key = key,
        endpoint = endpoint,
        selector = selector,
        nameSelector = nameSelector,
        nameAtt = nameAtt,
        linkSelector = linkSelector,
        linkAtt = linkAtt,
        coverSelector = coverSelector,
        coverAtt = coverAtt,
        nextPageSelector = nextPageSelector,
        nextPageAtt = nextPageAtt,
        nextPageValue = nextPageValue,
        addBaseUrlToLink = addBaseUrlToLink,
        addBaseurlToCoverLink = addBaseurlToCoverLink,
        maxPage = maxPage,
        infinitePage = infinitePage,
        type = type
    )
}

class ExploreFetchersBuilder {
    private val fetchers = mutableListOf<SourceFactory.BaseExploreFetcher>()

    fun fetcher(block: ExploreFetcherBuilder.() -> Unit) {
        fetchers.add(ExploreFetcherBuilder().apply(block).build())
    }

    fun build(): List<SourceFactory.BaseExploreFetcher> = fetchers.toList()
}

fun detail(block: DetailBuilder.() -> Unit): SourceFactory.Detail = DetailBuilder().apply(block).build()
fun chapters(block: ChaptersBuilder.() -> Unit): SourceFactory.Chapters = ChaptersBuilder().apply(block).build()
fun content(block: ContentBuilder.() -> Unit): SourceFactory.Content = ContentBuilder().apply(block).build()
fun exploreFetchers(block: ExploreFetchersBuilder.() -> Unit): List<SourceFactory.BaseExploreFetcher> =
    ExploreFetchersBuilder().apply(block).build()
