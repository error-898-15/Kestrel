// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.anymex

import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MangaCatalogPage
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaPage
import com.kestrel.domain.model.MangaSummary
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.NovelChapterContent
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.provider.MangaSourceProvider
import com.kestrel.domain.provider.SourceProvider
import org.jsoup.Jsoup

/**
 * Video / Anime `SourceProvider` backed by an AnymeX (Mangayomi / Sora) JS extension.
 * Feeds directly into Kestrel's Home catalog, Search, Details, and ExoPlayer/Media3 pipeline.
 */
class AnymeXAnimeAdapter(
    override val pluginId: String,
    private val descriptor: AnymeXSourceDescriptor,
    private val scriptCode: String,
    private val engine: AnymeXJsEngine
) : SourceProvider {

    override val providerId: String = "anymex:${descriptor.id}"
    override val name: String = descriptor.name
    override val language: String = descriptor.lang
    override val repoType: RepoType = RepoType.ANYMEX
    override val supportedTypes: Set<MediaType> = setOf(MediaType.ANIME, MediaType.TV_SERIES, MediaType.MOVIE)
    override val hasCatalog: Boolean = true
    override val iconUrl: String? = descriptor.iconUrl

    override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> = runCatching {
        val popular = engine.getPopular(descriptor, scriptCode, page)
        val latest = runCatching { engine.getLatest(descriptor, scriptCode, page) }.getOrDefault(emptyList())
        buildList {
            if (popular.isNotEmpty()) {
                add(
                    CatalogRow(
                        id = "$providerId:popular",
                        providerId = providerId,
                        providerName = name,
                        title = "$name · Popular",
                        items = popular.map { it.toMediaSummary() },
                        hasNextPage = popular.size >= 10
                    )
                )
            }
            if (latest.isNotEmpty()) {
                add(
                    CatalogRow(
                        id = "$providerId:latest",
                        providerId = providerId,
                        providerName = name,
                        title = "$name · Latest Releases",
                        items = latest.map { it.toMediaSummary() },
                        hasNextPage = latest.size >= 10
                    )
                )
            }
        }
    }

    override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> = runCatching {
        engine.search(descriptor, scriptCode, query, page).map { it.toMediaSummary() }
    }

    override suspend fun load(url: String): Result<MediaDetails> = runCatching {
        val detail = engine.getDetail(descriptor, scriptCode, url)
        val episodes = detail.chapters.reversed().mapIndexed { index, ch ->
            Episode(
                id = "$providerId:ep:$index:${ch.url.hashCode()}",
                name = ch.name,
                season = 1,
                episodeNumber = index + 1,
                dataUrl = ch.url
            )
        }
        MediaDetails(
            id = "$providerId:${url.hashCode()}",
            providerId = providerId,
            providerName = name,
            title = detail.name,
            url = url,
            type = MediaType.ANIME,
            plot = detail.description,
            posterUrl = detail.imageUrl,
            director = detail.author,
            tags = detail.genre,
            episodes = episodes,
            playDataUrl = episodes.firstOrNull()?.dataUrl
        )
    }

    override suspend fun getLinks(data: String): Result<ResolvedLinks> = runCatching {
        val videos = engine.getVideoList(descriptor, scriptCode, data)
        val allSubtitles = mutableListOf<SubtitleTrack>()
        val streams = videos.mapIndexed { idx, video ->
            val subs = video.subtitles.map {
                SubtitleTrack(url = it.file, language = it.label, label = it.label, headers = video.headers)
            }
            allSubtitles.addAll(subs)
            val format = when {
                video.url.contains(".m3u8", ignoreCase = true) -> StreamFormat.HLS
                video.url.contains(".mpd", ignoreCase = true) -> StreamFormat.DASH
                video.url.contains(".mp4", ignoreCase = true) -> StreamFormat.MP4
                else -> StreamFormat.OTHER
            }
            StreamSource(
                id = "$providerId:stream:$idx:${video.url.hashCode()}",
                providerId = providerId,
                providerName = name,
                extractorName = "AnymeX (${descriptor.format})",
                url = video.url,
                qualityLabel = video.quality,
                qualityScore = inferQualityScore(video.quality),
                format = format,
                headers = video.headers,
                referer = video.headers["Referer"] ?: descriptor.baseUrl,
                subtitles = subs
            )
        }
        ResolvedLinks(streams = streams, subtitles = allSubtitles.distinctBy { it.url })
    }

    private fun AnymeXMediaItem.toMediaSummary(): MediaSummary = MediaSummary(
        id = "$providerId:${link.hashCode()}",
        providerId = providerId,
        providerName = name,
        title = this.name,
        url = link,
        type = MediaType.ANIME,
        posterUrl = imageUrl
    )

    private fun inferQualityScore(label: String): Int = when {
        "2160" in label || "4k" in label.lowercase() -> 2160
        "1080" in label -> 1080
        "720" in label -> 720
        "480" in label -> 480
        else -> 720
    }
}

/**
 * Manga & Novel `MangaSourceProvider` backed by an AnymeX (Mangayomi JS) extension.
 */
class AnymeXMangaNovelAdapter(
    override val extensionId: String,
    private val descriptor: AnymeXSourceDescriptor,
    private val scriptCode: String,
    private val engine: AnymeXJsEngine
) : MangaSourceProvider {

    override val sourceId: String = "anymex:${descriptor.id}"
    override val name: String = descriptor.name
    override val lang: String = descriptor.lang
    override val baseUrl: String = descriptor.baseUrl

    override suspend fun getPopular(page: Int): Result<MangaCatalogPage> = runCatching {
        val items = engine.getPopular(descriptor, scriptCode, page).map { it.toMangaSummary() }
        MangaCatalogPage(items = items, hasNextPage = items.size >= 10)
    }

    override suspend fun getLatest(page: Int): Result<MangaCatalogPage> = runCatching {
        val items = engine.getLatest(descriptor, scriptCode, page).map { it.toMangaSummary() }
        MangaCatalogPage(items = items, hasNextPage = items.size >= 10)
    }

    override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> = runCatching {
        val items = engine.search(descriptor, scriptCode, query, page).map { it.toMangaSummary() }
        MangaCatalogPage(items = items, hasNextPage = items.size >= 10)
    }

    override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = runCatching {
        val detail = engine.getDetail(descriptor, scriptCode, manga.url)
        val chapters = detail.chapters.mapIndexed { idx, ch ->
            MangaChapter(
                id = "$sourceId:ch:$idx:${ch.url.hashCode()}",
                name = ch.name,
                url = ch.url,
                chapterNumber = (detail.chapters.size - idx).toFloat(),
                scanlator = ch.scanlator
            )
        }
        MangaDetails(
            summary = manga.copy(
                title = detail.name.ifBlank { manga.title },
                coverUrl = detail.imageUrl ?: manga.coverUrl,
                author = detail.author ?: manga.author,
                description = detail.description ?: manga.description
            ),
            artist = detail.artist,
            description = detail.description,
            genres = detail.genre,
            chapters = chapters
        )
    }

    override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> =
        getDetails(manga).map { it.chapters }

    override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> = runCatching {
        engine.getPageList(descriptor, scriptCode, chapter.url).mapIndexed { idx, p ->
            MangaPage(index = idx, imageUrl = p.url, headers = p.headers)
        }
    }

    suspend fun getNovelChapterContent(chapter: MangaChapter): Result<NovelChapterContent> = runCatching {
        val rawHtml = engine.getHtmlContent(descriptor, scriptCode, chapter.name, chapter.url)
        val doc = Jsoup.parse(rawHtml)
        doc.select("script, style, iframe, ins").remove()
        val pTags = doc.select("p").map { it.text().trim() }.filter { it.isNotBlank() }
        val paragraphs = if (pTags.size >= 2) {
            pTags
        } else {
            doc.body().wholeText()
                .split(Regex("""\r?\n+"""))
                .map { it.trim() }
                .filter { it.isNotBlank() }
        }
        NovelChapterContent(
            chapterId = chapter.id,
            chapterTitle = chapter.name,
            paragraphs = paragraphs
        )
    }

    private fun AnymeXMediaItem.toMangaSummary(): MangaSummary = MangaSummary(
        id = "$sourceId:${link.hashCode()}",
        extensionId = extensionId,
        sourceId = sourceId,
        sourceName = this@AnymeXMangaNovelAdapter.name,
        title = this.name,
        url = link,
        coverUrl = imageUrl
    )
}
