@file:Suppress("unused")

package ireader.core.source.simple

import ireader.core.source.Dependencies
import ireader.core.source.HttpSource
import ireader.core.source.model.ChapterInfo
import ireader.core.source.model.Command
import ireader.core.source.model.Filter
import ireader.core.source.model.FilterList
import ireader.core.source.model.Listing
import ireader.core.source.model.MangaInfo
import ireader.core.source.model.MangasPageInfo
import ireader.core.source.model.Page
import ireader.core.source.model.Text

enum class NovelStatus {
    UNKNOWN,
    ONGOING,
    COMPLETED,
    LICENSED,
    PUBLISHING_FINISHED,
    CANCELLED,
    ON_HIATUS
}

data class Novel(
    val title: String,
    val url: String,
    val coverUrl: String = "",
    val author: String = "",
    val description: String = "",
    val genres: List<String> = emptyList(),
    val status: NovelStatus = NovelStatus.UNKNOWN
) {
    fun toMangaInfo(): MangaInfo = MangaInfo(
        key = url,
        title = title,
        author = author,
        description = description,
        genres = genres,
        status = when (status) {
            NovelStatus.ONGOING -> MangaInfo.ONGOING
            NovelStatus.COMPLETED -> MangaInfo.COMPLETED
            NovelStatus.LICENSED -> MangaInfo.LICENSED
            NovelStatus.PUBLISHING_FINISHED -> MangaInfo.PUBLISHING_FINISHED
            NovelStatus.CANCELLED -> MangaInfo.CANCELLED
            NovelStatus.ON_HIATUS -> MangaInfo.ON_HIATUS
            NovelStatus.UNKNOWN -> MangaInfo.UNKNOWN
        },
        cover = coverUrl
    )
}

data class Chapter(
    val title: String,
    val url: String,
    val number: Float = -1f,
    val dateUpload: Long = 0L
) {
    fun toChapterInfo(): ChapterInfo = ChapterInfo(
        key = url,
        name = title,
        number = number,
        dateUpload = dateUpload
    )
}

data class ChapterContent(
    val paragraphs: List<String>
)

data class NovelListResult(
    val novels: List<Novel>,
    val hasNextPage: Boolean = false
)

/**
 * Binary-compatible base class for modern IReader `SimpleNovelSource` extensions.
 */
abstract class SimpleNovelSource(
    deps: Dependencies
) : HttpSource(deps) {
    class PopularListing : Listing("Popular")
    class LatestListing : Listing("Latest")

    open suspend fun getPopularNovels(page: Int): NovelListResult = NovelListResult(emptyList(), false)
    open suspend fun getLatestNovels(page: Int): NovelListResult = getPopularNovels(page)
    open suspend fun searchNovels(query: String, page: Int): NovelListResult = NovelListResult(emptyList(), false)
    open suspend fun getNovelDetails(novelUrl: String): Novel = Novel(title = "", url = novelUrl)
    open suspend fun getChapterList(novelUrl: String): List<Chapter> = emptyList()
    open suspend fun getChapterContent(chapterUrl: String): ChapterContent = ChapterContent(emptyList())

    override fun getListings(): List<Listing> = listOf(PopularListing(), LatestListing())

    override suspend fun getMangaList(sort: Listing?, page: Int): MangasPageInfo {
        val res = if (sort is LatestListing || sort?.name.equals("Latest", ignoreCase = true)) {
            getLatestNovels(page)
        } else {
            getPopularNovels(page)
        }
        return MangasPageInfo(res.novels.map { it.toMangaInfo() }, res.hasNextPage)
    }

    override suspend fun getMangaList(filters: FilterList, page: Int): MangasPageInfo {
        val query = filters.filterIsInstance<Filter.Title>().firstOrNull()?.value.orEmpty().trim()
        val res = if (query.isNotEmpty()) {
            searchNovels(query, page)
        } else {
            getPopularNovels(page)
        }
        return MangasPageInfo(res.novels.map { it.toMangaInfo() }, res.hasNextPage)
    }

    override suspend fun getMangaDetails(manga: MangaInfo, commands: List<Command<*>>): MangaInfo {
        val detail = getNovelDetails(manga.key)
        return detail.toMangaInfo().let {
            it.copy(
                key = it.key.ifBlank { manga.key },
                title = it.title.ifBlank { manga.title },
                cover = it.cover.ifBlank { manga.cover }
            )
        }
    }

    override suspend fun getChapterList(manga: MangaInfo, commands: List<Command<*>>): List<ChapterInfo> =
        getChapterList(manga.key).map { it.toChapterInfo() }

    override suspend fun getPageList(chapter: ChapterInfo, commands: List<Command<*>>): List<Page> =
        getChapterContent(chapter.key).paragraphs.map { Text(it) }
}
