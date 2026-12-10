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
 * + `NovelChapterContent` (and `getPages` for `bookSourceType == 2` Legado Manga sources)
 * so Legado sources work directly inside Kestrel's Novel and Manga readers with full cover headers.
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
    override val supportsLatest: Boolean = false

    private fun buildHeaders(): Map<String, String> = buildMap {
        put(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 14; Kestrel) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        )
        if (baseUrl.startsWith("http://", ignoreCase = true) ||
            baseUrl.startsWith("https://", ignoreCase = true)
        ) {
            val cleanBase = baseUrl.trimEnd('/')
            put("Referer", "$cleanBase/")
        }
    }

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
                coverUrl = detail.coverUrl ?: manga.coverUrl,
                coverHeaders = manga.coverHeaders.ifEmpty { buildHeaders() }
            ),
            description = detail.intro,
            genres = detail.genres,
            chapters = chapters
        )
    }

    override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
        getDetails(manga).map { it.chapters }

    override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> = runCatching {
        val hdrs = buildHeaders()
        engine.getChapterImages(bookSource, chapter.url).mapIndexed { index, url ->
            MangaPage(
                index = index,
                imageUrl = url,
                headers = hdrs
            )
        }
    }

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
        coverHeaders = buildHeaders(),
        author = author,
        description = intro
    )
}
