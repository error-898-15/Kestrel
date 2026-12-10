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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.jsoup.Jsoup
import java.util.concurrent.ConcurrentHashMap

/**
 * Video `SourceProvider` backed by AnymeX JS extensions (Sora Model 1 & Mangayomi Anime/Movie/TV Model 2).
 */
class AnymeXAnimeAdapter(
    override val pluginId: String,
    private val descriptor: AnymeXSourceDescriptor,
    private val scriptCode: String,
    private val engine: AnymeXJsEngine,
    tvTypes: List<String> = emptyList()
) : SourceProvider {

    override val providerId: String = "anymex:${descriptor.id}"
    override val name: String = descriptor.name
    override val repoType: RepoType = RepoType.ANYMEX
    override val language: String = descriptor.lang

    override val supportedTypes: Set<MediaType> = buildSet {
        tvTypes.forEach { raw ->
            when {
                raw.equals("Movie", true) -> add(MediaType.MOVIE)
                raw.equals("TvSeries", true) || raw.equals("Series", true) || raw.equals("Tv", true) ->
                    add(MediaType.TV_SERIES)
                raw.equals("Anime", true) -> add(MediaType.ANIME)
            }
        }
        if (isEmpty()) {
            add(MediaType.ANIME)
            add(MediaType.MOVIE)
            add(MediaType.TV_SERIES)
        }
    }

    private val primaryMediaType: MediaType = when {
        MediaType.ANIME in supportedTypes && supportedTypes.size == 1 -> MediaType.ANIME
        MediaType.MOVIE in supportedTypes && MediaType.ANIME !in supportedTypes -> MediaType.MOVIE
        MediaType.TV_SERIES in supportedTypes && MediaType.ANIME !in supportedTypes -> MediaType.TV_SERIES
        else -> MediaType.ANIME
    }

    // Every installed AnymeX / Sora video provider is selectable on Home and browses live titles from its own source.
    override val hasCatalog: Boolean = true
    override val iconUrl: String? = descriptor.iconUrl

    private val requestHeaders: Map<String, String> = buildMap {
        put("User-Agent", DEFAULT_UA)
        if (descriptor.baseUrl.isNotBlank()) {
            put("Referer", "${descriptor.baseUrl.trimEnd('/')}/")
        }
    }

    // Preserves real titles and posters from catalog/search when a Sora module's extractDetails omits them.
    private val recentItems = ConcurrentHashMap<String, AnymeXMediaItem>()

    override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> = runCatching {
        if (!hasCatalog) return@runCatching emptyList()

        if (descriptor.format.equals("SORA", ignoreCase = true)) {
            val sections = engine.getSoraCatalogRows(descriptor, scriptCode, page)
            return@runCatching sections.mapIndexedNotNull { idx, section ->
                if (section.items.isEmpty()) return@mapIndexedNotNull null
                section.items.forEach { recentItems[it.link] = it }
                val typeOverride = when (section.mediaTypeHint) {
                    "movie" -> MediaType.MOVIE
                    "tv" -> MediaType.TV_SERIES
                    else -> null
                }
                val slug = section.title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                CatalogRow(
                    id = "$providerId:sora:${slug.ifBlank { idx.toString() }}",
                    providerId = providerId,
                    providerName = name,
                    title = "$name · ${section.title}",
                    items = section.items.map {
                        it.toMediaSummary(extraGenre = section.extraGenre, mediaTypeOverride = typeOverride)
                    },
                    hasNextPage = false
                )
            }
        }

        val (popular, latest, declaredGenres) = coroutineScope {
            val popTask = async { runCatching { engine.getPopular(descriptor, scriptCode, page) } }
            val latestTask = async { runCatching { engine.getLatest(descriptor, scriptCode, page) }.getOrDefault(emptyList()) }
            val genreTask = async {
                if (page == 1) runCatching { engine.getFilterGenres(descriptor, scriptCode) }.getOrDefault(emptyList())
                else emptyList()
            }
            Triple(popTask.await(), latestTask.await(), genreTask.await())
        }

        val popularItems = popular.getOrNull().orEmpty()
        popularItems.forEach { recentItems[it.link] = it }
        latest.forEach { recentItems[it.link] = it }
        if (popularItems.isEmpty() && latest.isEmpty()) {
            popular.exceptionOrNull()?.let { throw it }
        }

        val genreRows = if (page == 1 && declaredGenres.isNotEmpty()) {
            coroutineScope {
                declaredGenres.take(4).map { genreName ->
                    async {
                        val items = runCatching {
                            engine.search(descriptor, scriptCode, query = "", page = 1, genreFilter = genreName)
                        }.getOrDefault(emptyList())
                        if (items.isNotEmpty()) {
                            items.forEach { recentItems[it.link] = it }
                            CatalogRow(
                                id = "$providerId:genre:${genreName.lowercase()}",
                                providerId = providerId,
                                providerName = name,
                                title = "$name · $genreName",
                                items = items.map { it.toMediaSummary(extraGenre = genreName) },
                                hasNextPage = items.size >= 10
                            )
                        } else null
                    }
                }.awaitAll().filterNotNull()
            }
        } else {
            emptyList()
        }

        buildList {
            if (popularItems.isNotEmpty()) {
                add(
                    CatalogRow(
                        id = "$providerId:popular",
                        providerId = providerId,
                        providerName = name,
                        title = "$name · Popular",
                        items = popularItems.map { it.toMediaSummary() },
                        hasNextPage = popularItems.size >= 10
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
            addAll(genreRows)
        }
    }

    override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> = runCatching {
        val trimmed = query.trim()
        val items = if (trimmed.startsWith("genre:", ignoreCase = true)) {
            val genreName = trimmed.substringAfter(":").trim()
            engine.search(descriptor, scriptCode, query = "", page = page, genreFilter = genreName)
        } else {
            engine.search(descriptor, scriptCode, query = trimmed, page = page)
        }
        items.forEach { recentItems[it.link] = it }
        items.map { it.toMediaSummary() }
    }

    override suspend fun load(url: String): Result<MediaDetails> = runCatching {
        val detail = engine.getDetail(descriptor, scriptCode, url)
        val cached = recentItems[url]
        val rawChapters = detail.chapters
        val orderedChapters = if (rawChapters.size >= 2) {
            val firstNum = extractEpisodeNumber(rawChapters.first().name)
            val lastNum = extractEpisodeNumber(rawChapters.last().name)
            if (firstNum != null && lastNum != null && firstNum > lastNum) {
                rawChapters.reversed()
            } else {
                rawChapters
            }
        } else {
            rawChapters
        }
        val episodes = orderedChapters.mapIndexed { index, ch ->
            Episode(
                id = "$providerId:ep:$index:${ch.url.hashCode()}",
                name = ch.name,
                season = 1,
                episodeNumber = index + 1,
                dataUrl = ch.url
            )
        }
        val resolvedTitle = detail.name.takeIf { it.isNotBlank() }
            ?: cached?.name?.takeIf { it.isNotBlank() }
            ?: deriveTitleFromUrl(url)
        val resolvedPoster = detail.imageUrl?.takeIf { it.isNotBlank() } ?: cached?.imageUrl
        val resolvedType = when {
            url.contains("/movie/", ignoreCase = true) -> MediaType.MOVIE
            url.contains("/tv/", ignoreCase = true) -> MediaType.TV_SERIES
            else -> primaryMediaType
        }
        MediaDetails(
            id = "$providerId:${url.hashCode()}",
            providerId = providerId,
            providerName = name,
            title = resolvedTitle,
            url = url,
            type = resolvedType,
            plot = detail.description,
            posterUrl = resolvedPoster,
            posterHeaders = requestHeaders,
            director = detail.author,
            tags = detail.genre.ifEmpty { cached?.genres.orEmpty() },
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
            val serverLabel = video.quality.trim().ifBlank { "$name Server ${idx + 1}" }
            StreamSource(
                id = "$providerId:stream:$idx:${video.url.hashCode()}",
                providerId = providerId,
                providerName = name,
                extractorName = serverLabel,
                url = video.url,
                qualityLabel = extractQualityLabel(video.quality),
                qualityScore = inferQualityScore(video.quality),
                format = format,
                headers = video.headers,
                referer = video.headers["Referer"] ?: video.headers["referer"] ?: descriptor.baseUrl.takeIf { it.isNotBlank() },
                subtitles = subs
            )
        }
        ResolvedLinks(streams = streams.distinctBy { it.url }, subtitles = allSubtitles.distinctBy { it.url })
    }

    private fun AnymeXMediaItem.toMediaSummary(
        extraGenre: String? = null,
        mediaTypeOverride: MediaType? = null
    ): MediaSummary {
        val mergedGenres = buildList {
            addAll(genres)
            if (!extraGenre.isNullOrBlank() && none { it.equals(extraGenre, ignoreCase = true) }) {
                add(extraGenre)
            }
        }
        val inferredType = mediaTypeOverride ?: when {
            link.contains("/movie/", ignoreCase = true) -> MediaType.MOVIE
            link.contains("/tv/", ignoreCase = true) -> MediaType.TV_SERIES
            else -> primaryMediaType
        }
        return MediaSummary(
            id = "$providerId:${link.hashCode()}",
            providerId = providerId,
            providerName = name,
            title = this.name,
            url = link,
            type = inferredType,
            posterUrl = imageUrl,
            posterHeaders = requestHeaders,
            genres = mergedGenres
        )
    }

    private fun deriveTitleFromUrl(url: String): String {
        val cleaned = url.substringBefore('?').substringBefore('#').trimEnd('/')
        val segment = cleaned.substringAfterLast('/').ifBlank { name }
        return segment
            .replace(Regex("[-_]+"), " ")
            .trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            .ifBlank { name }
    }

    private fun extractEpisodeNumber(label: String): Float? =
        Regex("""(\d+(?:\.\d+)?)""").find(label)?.groupValues?.getOrNull(1)?.toFloatOrNull()

    private fun extractQualityLabel(raw: String): String {
        val m = Regex("""(2160p|4K|1440p|1080p|720p|480p|360p)""", RegexOption.IGNORE_CASE).find(raw)
        return m?.groupValues?.getOrNull(1)?.uppercase() ?: raw.ifBlank { "Auto" }
    }

    private fun inferQualityScore(label: String): Int = when {
        "2160" in label || "4k" in label.lowercase() -> 2160
        "1440" in label -> 1440
        "1080" in label -> 1080
        "720" in label -> 720
        "480" in label -> 480
        "360" in label -> 360
        else -> 720
    }

    private companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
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

    override val sourceId: String = "anymex:${descriptor.id}:${descriptor.lang.lowercase()}"
    override val name: String = descriptor.name
    override val lang: String = descriptor.lang
    override val baseUrl: String = descriptor.baseUrl

    private val coverHeaders: Map<String, String> = buildMap {
        put("User-Agent", DEFAULT_UA)
        if (descriptor.baseUrl.isNotBlank()) {
            put("Referer", "${descriptor.baseUrl.trimEnd('/')}/")
        }
    }

    suspend fun getGenres(): List<String> =
        runCatching { engine.getFilterGenres(descriptor, scriptCode) }.getOrDefault(emptyList())

    override suspend fun getPopular(page: Int): Result<MangaCatalogPage> = runCatching {
        val popularResult = runCatching { engine.getPopular(descriptor, scriptCode, page) }
        val popularItems = popularResult.getOrNull().orEmpty()
        if (popularItems.isNotEmpty()) {
            return@runCatching MangaCatalogPage(
                items = popularItems.map { it.toMangaSummary() },
                hasNextPage = popularItems.size >= 10
            )
        }
        val popErr = popularResult.exceptionOrNull()
        val popMsg = popErr?.message.orEmpty().lowercase()
        val fatalNetwork = popErr != null && (
            "timed out" in popMsg ||
                "timeout" in popMsg ||
                "unable to resolve host" in popMsg ||
                "failed to connect" in popMsg ||
                "cloudflare" in popMsg ||
                "captcha" in popMsg
            )
        if (!fatalNetwork) {
            // Some AnymeX manga/novel sources only populate getLatestUpdates; try it before surfacing an error.
            val latestItems = runCatching { engine.getLatest(descriptor, scriptCode, page) }.getOrDefault(emptyList())
            if (latestItems.isNotEmpty()) {
                return@runCatching MangaCatalogPage(
                    items = latestItems.map { it.toMangaSummary() },
                    hasNextPage = latestItems.size >= 10
                )
            }
        }
        popErr?.let { throw it }
        MangaCatalogPage(items = emptyList(), hasNextPage = false)
    }

    override suspend fun getLatest(page: Int): Result<MangaCatalogPage> = runCatching {
        val items = engine.getLatest(descriptor, scriptCode, page).map { it.toMangaSummary() }
        MangaCatalogPage(items = items, hasNextPage = items.size >= 10)
    }

    override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> = runCatching {
        val trimmed = query.trim()
        val items = if (trimmed.startsWith("genre:", ignoreCase = true)) {
            val genreName = trimmed.substringAfter(":").trim()
            engine.search(descriptor, scriptCode, query = "", page = page, genreFilter = genreName)
        } else {
            engine.search(descriptor, scriptCode, query = trimmed, page = page)
        }
        MangaCatalogPage(items = items.map { it.toMangaSummary() }, hasNextPage = items.size >= 10)
    }

    override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = runCatching {
        val detail = engine.getDetail(descriptor, scriptCode, manga.url)
        val rawChapters = detail.chapters
        val isNovel = descriptor.itemType == 2
        val orderedChapters = if (isNovel && rawChapters.size >= 2) {
            val firstNum = extractNum(rawChapters.first().name)
            val lastNum = extractNum(rawChapters.last().name)
            if (firstNum != null && lastNum != null && firstNum > lastNum) {
                rawChapters.reversed()
            } else {
                rawChapters
            }
        } else {
            rawChapters
        }
        val chapters = orderedChapters.mapIndexed { idx, ch ->
            val chNum = if (isNovel) (idx + 1).toFloat() else (orderedChapters.size - idx).toFloat()
            MangaChapter(
                id = "$sourceId:ch:$idx:${ch.url.hashCode()}",
                name = ch.name,
                url = ch.url,
                chapterNumber = chNum,
                scanlator = ch.scanlator
            )
        }
        MangaDetails(
            summary = manga.copy(
                title = detail.name.ifBlank { manga.title },
                coverUrl = detail.imageUrl?.takeIf { it.isNotBlank() } ?: manga.coverUrl,
                coverHeaders = if (manga.coverHeaders.isNotEmpty()) manga.coverHeaders else coverHeaders,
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
            MangaPage(
                index = idx,
                imageUrl = p.url,
                headers = if (p.headers.isNotEmpty()) p.headers else coverHeaders
            )
        }
    }

    suspend fun getNovelChapterContent(chapter: MangaChapter): Result<NovelChapterContent> = runCatching {
        val raw = engine.getHtmlContent(descriptor, scriptCode, chapter.name, chapter.url)
        require(raw.isNotBlank()) { "Chapter returned empty content" }

        val containsHtmlTags = Regex("""<\s*(?:p|div|br|h[1-6]|article|section|span)\b""", RegexOption.IGNORE_CASE)
            .containsMatchIn(raw)

        val paragraphs = if (!containsHtmlTags) {
            // Extensions like AllNovelFull/iReader return plain text separated by newlines from cleanHtmlContent()
            raw.replace("\r\n", "\n")
                .split(Regex("""\n+"""))
                .map { it.trim() }
                .filter { it.isNotBlank() }
        } else {
            val normalizedHtml = raw
                .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            val doc = Jsoup.parse(normalizedHtml)
            doc.select("script, style, iframe, ins, noscript, .ads, .advertisement, .ad-container").remove()
            val pTags = doc.select("p").map { it.text().trim() }.filter { it.isNotBlank() }
            if (pTags.size >= 2) {
                pTags
            } else {
                doc.body().wholeText()
                    .split(Regex("""\r?\n+"""))
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
            }
        }
        NovelChapterContent(
            chapterId = chapter.id,
            chapterTitle = chapter.name,
            paragraphs = paragraphs.ifEmpty { listOf(Jsoup.parse(raw).text().trim()).filter { it.isNotBlank() } }
        )
    }

    private fun extractNum(label: String): Float? =
        Regex("""(\d+(?:\.\d+)?)""").find(label)?.groupValues?.getOrNull(1)?.toFloatOrNull()

    private fun AnymeXMediaItem.toMangaSummary(): MangaSummary = MangaSummary(
        id = "$sourceId:${link.hashCode()}",
        extensionId = extensionId,
        sourceId = sourceId,
        sourceName = this@AnymeXMangaNovelAdapter.name,
        title = this.name,
        url = link,
        coverUrl = imageUrl,
        coverHeaders = coverHeaders
    )

    private companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
