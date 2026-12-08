// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.legado

import com.kestrel.domain.model.MangaCatalogPage
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaPage
import com.kestrel.domain.model.MangaSummary
import com.kestrel.domain.model.NovelChapterContent
import com.kestrel.domain.provider.MangaSourceProvider

/**
 * Adapts a Legado 3.0 `LegadoBookSource` into Kestrel's native `MangaSourceProvider`
 * + `NovelChapterContent` reader pipeline so Legado novels work directly inside
 * Kestrel's Novel Catalog, Novel Details, and Novel Reader on both Phone and TV.
 */
class LegadoNovelProvider(
    override val extensionId: String,
    private val bookSource: LegadoBookSource,
    private val engine: LegadoRuleEngine
) : MangaSourceProvider {

    override val sourceId: String = "legado:${bookSource.bookSourceUrl.hashCode()}"
    override val name: String = bookSource.bookSourceName
    override val lang: String = "multi"
    override val baseUrl: String = bookSource.bookSourceUrl

    override suspend fun getPopular(page: Int): Result<MangaCatalogPage> = runCatching {
        val books = engine.explore(bookSource, page).map { it.toSummary() }
        MangaCatalogPage(items = books, hasNextPage = books.size >= 10)
    }

    override suspend fun getLatest(page: Int): Result<MangaCatalogPage> = getPopular(page)

    override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> = runCatching {
        val books = engine.search(bookSource, query, page).map { it.toSummary() }
        MangaCatalogPage(items = books, hasNextPage = books.size >= 10)
    }

    override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = runCatching {
        val detail = engine.getBookDetail(bookSource, manga.url, manga.title)
        val chapters = engine.getChapters(bookSource, detail.tocUrl).mapIndexed { idx, ch ->
            MangaChapter(
                id = "$sourceId:ch:$idx:${ch.url.hashCode()}",
                name = ch.name,
                url = ch.url,
                chapterNumber = (idx + 1).toFloat()
            )
        }
        MangaDetails(
            summary = manga.copy(
                title = detail.name,
                author = detail.author ?: manga.author,
                description = detail.intro ?: manga.description,
                coverUrl = detail.coverUrl ?: manga.coverUrl
            ),
            description = detail.intro,
            genres = detail.genres,
            chapters = chapters
        )
    }

    override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
        getDetails(manga).map { it.chapters }

    override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> =
        Result.success(emptyList())

    suspend fun loadNovelChapter(chapter: MangaChapter): Result<NovelChapterContent> = runCatching {
        val paragraphs = engine.getChapterText(bookSource, chapter.url)
        NovelChapterContent(
            chapterId = chapter.id,
            chapterTitle = chapter.name,
            paragraphs = paragraphs
        )
    }

    private fun LegadoSearchBook.toSummary(): MangaSummary = MangaSummary(
        id = "$sourceId:${bookUrl.hashCode()}",
        extensionId = extensionId,
        sourceId = sourceId,
        sourceName = this@LegadoNovelProvider.name,
        title = name,
        url = bookUrl,
        coverUrl = coverUrl,
        author = author,
        description = intro
    )
}
