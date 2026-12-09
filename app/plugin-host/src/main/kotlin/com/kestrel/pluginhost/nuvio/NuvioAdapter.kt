// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.nuvio

import com.kestrel.domain.model.ActorCredit
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.pluginhost.PluginSandbox
import com.kestrel.pluginhost.settings.ProviderSettingsStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Adapts a user-enabled Nuvio JS scraper into Kizaku's [SourceProvider].
 *
 * Real Nuvio plugins are stream-server providers driven by numeric TMDB IDs (catalogs and
 * metadata come from TMDB). Therefore [hasCatalog] is ONLY `true` when the installed JS script
 * explicitly exports `getCatalog()` or `getHome()`. Fake Cinemeta/AniList fallback catalogs
 * are never fabricated for Nuvio plugins.
 */
class NuvioAdapter(
    private val plugin: PluginMetadata,
    private val engine: NuvioJsEngine,
    private val catalogClient: CinemetaCatalogClient,
    private val sandbox: PluginSandbox,
    private val settingsStore: ProviderSettingsStore? = null
) : SourceProvider {

    override val pluginId: String = plugin.id
    override val providerId: String = "${plugin.id}:${plugin.internalName}"
    override val name: String = plugin.displayName
    override val language: String = plugin.language
    override val repoType: RepoType = RepoType.NUVIO

    override val supportedTypes: Set<MediaType> = plugin.tvTypes.map {
        when (it.lowercase()) {
            "movie" -> MediaType.MOVIE
            "series", "tv", "tvseries" -> MediaType.TV_SERIES
            "anime" -> MediaType.ANIME
            else -> MediaType.OTHER
        }
    }.toSet().ifEmpty { setOf(MediaType.MOVIE, MediaType.TV_SERIES) }

    @Volatile
    private var cachedScriptLastMod: Long = -1L
    @Volatile
    private var cachedScriptLength: Long = -1L
    @Volatile
    private var cachedScriptText: String? = null

    private fun readScriptCached(): String? {
        val path = plugin.localFilePath ?: return null
        val file = File(path)
        if (!file.exists() || file.length() <= 0L) return null
        val lastMod = file.lastModified()
        val len = file.length()
        val existing = cachedScriptText
        if (existing != null && cachedScriptLastMod == lastMod && cachedScriptLength == len) {
            return existing
        }
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        cachedScriptLastMod = lastMod
        cachedScriptLength = len
        cachedScriptText = text
        return text
    }

    fun hasNativeScriptCatalog(): Boolean {
        val code = readScriptCached() ?: return false
        return CATALOG_EXPORT_REGEX.containsMatchIn(code)
    }

    // Every installed Nuvio plugin is selectable on Home (uses its own JS catalog if present,
    // or live TMDB discovery catalogs backed by this Nuvio plugin's real stream servers).
    override val hasCatalog: Boolean = true

    private fun configuredTmdbKey(): String? {
        val values = settingsStore?.getValues(pluginId).orEmpty()
        return (values["tmdbApiKey"] ?: values["tmdb_api_key"] ?: values["TMDB_API_KEY"])
            ?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun buildCatalogProfile(): NuvioCatalogProfile = NuvioCatalogProfile(
        providerId = providerId,
        internalName = plugin.internalName,
        displayName = plugin.displayName,
        description = plugin.description,
        language = plugin.language,
        supportedTypes = supportedTypes,
        customTmdbApiKey = configuredTmdbKey()
    )

    override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> =
        sandbox.execute(pluginId) {
            val safePage = page.coerceAtLeast(1)
            val scriptCode = readScriptCached()
            if (scriptCode != null && CATALOG_EXPORT_REGEX.containsMatchIn(scriptCode)) {
                val customOut = runCatching {
                    engine.executeGetCatalog(
                        pluginId = pluginId,
                        scraperId = plugin.internalName,
                        scriptCode = scriptCode,
                        page = safePage
                    )
                }.getOrNull()
                if (customOut != null && customOut.optBoolean("hasCustomCatalog", false)) {
                    val rows = parseCustomCatalogSections(customOut.optJSONArray("sections"))
                    if (rows.isNotEmpty()) return@execute rows
                }
            }
            // Stream-server Nuvio plugins browse real live TMDB catalogs and resolve servers via getStreams(tmdbId)
            val tmdbSections = catalogClient.fetchLiveTmdbCatalogs(buildCatalogProfile(), safePage)
            tmdbSections.mapNotNull { section ->
                val summaries = section.items.map { mapTmdbSummary(it) }
                if (summaries.isEmpty()) null
                else CatalogRow(
                    id = stableId("$providerId:${section.id}:$safePage"),
                    providerId = providerId,
                    providerName = name,
                    title = "$name • ${section.title}",
                    items = summaries,
                    hasNextPage = summaries.size >= 15
                )
            }
        }

    override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> =
        sandbox.execute(pluginId) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) return@execute emptyList()
            val safePage = page.coerceAtLeast(1)
            val scriptCode = readScriptCached()
            if (scriptCode != null && SEARCH_EXPORT_REGEX.containsMatchIn(scriptCode)) {
                val customOut = runCatching {
                    engine.executeSearch(
                        pluginId = pluginId,
                        scraperId = plugin.internalName,
                        scriptCode = scriptCode,
                        query = trimmed,
                        page = safePage
                    )
                }.getOrNull()
                if (customOut != null && customOut.optBoolean("hasCustomSearch", false)) {
                    val items = parseCustomSummaryArray(customOut.optJSONArray("items"))
                    if (items.isNotEmpty()) return@execute items
                }
            }
            catalogClient.searchLiveTmdb(trimmed, safePage, configuredTmdbKey())
                .map { mapTmdbSummary(it) }
        }

    override suspend fun load(url: String): Result<MediaDetails> =
        sandbox.execute(pluginId) {
            when {
                url.startsWith("nuvio:") -> loadCustomNuvioDetails(url)
                else -> loadTmdbBackedDetails(url)
            }
        }

    private fun mapTmdbSummary(item: CinemetaCatalogItem): MediaSummary {
        val tmdbId = item.moviedbId?.takeIf { it.isNotBlank() } ?: item.id
        val isMovie = item.type.equals("movie", ignoreCase = true)
        val kindToken = if (isMovie) "movie" else "tv"
        val mediaType = when {
            isMovie -> MediaType.MOVIE
            item.genres.any { it.equals("Animation", ignoreCase = true) } &&
                MediaType.ANIME in supportedTypes -> MediaType.ANIME
            else -> MediaType.TV_SERIES
        }
        return MediaSummary(
            id = stableId("$providerId:tmdb:$kindToken:$tmdbId"),
            providerId = providerId,
            providerName = name,
            title = item.name,
            url = "tmdb:$kindToken:$tmdbId",
            type = mediaType,
            posterUrl = item.poster,
            year = item.releaseInfo?.take(4)?.toIntOrNull(),
            rating = item.imdbRating?.toDoubleOrNull(),
            genres = item.genres.take(3),
            backdropUrl = item.backdrop
        )
    }

    private suspend fun loadTmdbBackedDetails(url: String): MediaDetails {
        val rawTarget = parseTarget(url)
        val resolvedId = resolveNumericTmdbIdIfNeeded(rawTarget)
        val isMovie = rawTarget.mediaType.equals("movie", ignoreCase = true)
        val kindToken = if (isMovie) "movie" else "tv"
        val tmdbMeta = if (resolvedId.all(Char::isDigit) && resolvedId.isNotEmpty()) {
            runCatching { catalogClient.fetchTmdbMeta(kindToken, resolvedId, configuredTmdbKey()) }.getOrNull()
        } else {
            null
        }
        if (tmdbMeta != null) {
            val tmdbId = tmdbMeta.moviedbId?.takeIf { it.isNotBlank() } ?: resolvedId
            val episodes = if (!isMovie) {
                tmdbMeta.videos.mapIndexed { idx, v ->
                    val s = v.season ?: 1
                    val e = v.episode ?: (idx + 1)
                    Episode(
                        id = stableId("$providerId:$tmdbId:s${s}e$e"),
                        name = v.title ?: "Episode $e",
                        season = s,
                        episodeNumber = e,
                        dataUrl = "tmdb:$tmdbId:tv:$s:$e",
                        posterUrl = v.thumbnail,
                        description = v.overview
                    )
                }
            } else {
                emptyList()
            }
            val mediaType = if (isMovie) MediaType.MOVIE else MediaType.TV_SERIES
            return MediaDetails(
                id = stableId("$providerId:tmdb:$kindToken:$tmdbId"),
                providerId = providerId,
                providerName = name,
                title = tmdbMeta.name,
                url = url,
                type = mediaType,
                plot = tmdbMeta.description,
                posterUrl = tmdbMeta.poster,
                backdropUrl = tmdbMeta.background ?: tmdbMeta.poster,
                logoUrl = tmdbMeta.logo,
                year = tmdbMeta.releaseInfo?.take(4)?.toIntOrNull(),
                durationMinutes = tmdbMeta.runtime?.filter(Char::isDigit)?.toIntOrNull(),
                rating = tmdbMeta.imdbRating?.toDoubleOrNull(),
                tags = tmdbMeta.genres,
                actors = tmdbMeta.cast.map { ActorCredit(name = it) },
                episodes = episodes,
                playDataUrl = if (episodes.isEmpty()) "tmdb:$tmdbId:$kindToken" else episodes.first().dataUrl
            )
        }
        val kind = if (isMovie) MediaType.MOVIE else MediaType.TV_SERIES
        return MediaDetails(
            id = stableId("$providerId:$url"),
            providerId = providerId,
            providerName = name,
            title = url,
            url = url,
            type = kind,
            playDataUrl = buildToken(rawTarget.copy(tmdbId = resolvedId))
        )
    }

    private suspend fun loadCustomNuvioDetails(url: String): MediaDetails {
        val rawId = url.removePrefix("nuvio:")
        val scriptCode = readScriptCached()
        val custom = if (scriptCode != null) {
            runCatching {
                engine.executeGetDetails(
                    pluginId = pluginId,
                    scraperId = plugin.internalName,
                    scriptCode = scriptCode,
                    itemUrlOrId = rawId
                )
            }.getOrNull()
        } else null

        val detailsObj = if (custom != null && custom.optBoolean("hasCustomDetails", false)) {
            custom.optJSONObject("details")
        } else null

        if (detailsObj != null) {
            val title = detailsObj.optString("title").ifBlank { detailsObj.optString("name").ifBlank { rawId } }
            val rawType = detailsObj.optString("type", "movie")
            val mediaKind = if (rawType.equals("movie", ignoreCase = true)) "movie" else "tv"
            val explicitTmdb = detailsObj.optString("tmdbId")
                .ifBlank { detailsObj.optString("moviedb_id") }
                .takeIf { it.isNotBlank() && it.all(Char::isDigit) }
            val idSeed = explicitTmdb ?: rawId
            val epsArr = detailsObj.optJSONArray("episodes")
            val episodes = mutableListOf<Episode>()
            if (epsArr != null) {
                for (i in 0 until epsArr.length()) {
                    val ep = epsArr.optJSONObject(i) ?: continue
                    val s = ep.optInt("season", 1)
                    val e = ep.optInt("episode", ep.optInt("number", i + 1))
                    val epData = ep.optString("dataUrl").ifBlank {
                        ep.optString("url").ifBlank { "tmdb:$idSeed:$mediaKind:$s:$e" }
                    }
                    episodes.add(
                        Episode(
                            id = stableId("$providerId:$idSeed:$s:$e"),
                            name = ep.optString("name").ifBlank { ep.optString("title").ifBlank { "Episode $e" } },
                            season = s,
                            episodeNumber = e,
                            dataUrl = epData,
                            posterUrl = ep.optString("poster").ifBlank { ep.optString("thumbnail") }.takeIf { it.isNotBlank() },
                            description = ep.optString("description").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
            val directPlay = detailsObj.optString("playDataUrl").ifBlank {
                detailsObj.optString("url").takeIf { it.startsWith("tmdb:") }.orEmpty()
            }.ifBlank { "tmdb:$idSeed:$mediaKind" }

            return MediaDetails(
                id = stableId("$providerId:$rawId"),
                providerId = providerId,
                providerName = name,
                title = title,
                url = url,
                type = mapMediaType(rawType),
                plot = detailsObj.optString("description").ifBlank { detailsObj.optString("plot") }.takeIf { it.isNotBlank() },
                posterUrl = detailsObj.optString("poster").ifBlank { detailsObj.optString("posterUrl") }.takeIf { it.isNotBlank() },
                backdropUrl = detailsObj.optString("backdrop").ifBlank { detailsObj.optString("background") }.takeIf { it.isNotBlank() },
                year = detailsObj.optString("year").take(4).toIntOrNull(),
                rating = detailsObj.optString("rating").toDoubleOrNull(),
                episodes = episodes,
                playDataUrl = if (episodes.isEmpty()) directPlay else episodes.first().dataUrl
            )
        }

        return MediaDetails(
            id = stableId("$providerId:$url"),
            providerId = providerId,
            providerName = name,
            title = rawId,
            url = url,
            type = MediaType.MOVIE,
            playDataUrl = "tmdb:$rawId:movie"
        )
    }

    override suspend fun getLinks(data: String): Result<ResolvedLinks> =
        getLinks(data = data, timeoutMs = 30_000L)

    override suspend fun getLinks(data: String, timeoutMs: Long): Result<ResolvedLinks> =
        sandbox.execute(pluginId, timeoutMs = timeoutMs.coerceAtLeast(5_000L)) {
            val scriptCode = readScriptCached() ?: error("Nuvio scraper file is not installed")
            val rawTarget = parseTarget(data)
            val resolvedTmdbId = resolveNumericTmdbIdIfNeeded(rawTarget)
            val target = rawTarget.copy(tmdbId = resolvedTmdbId)

            val firstTimeout = (timeoutMs - 1_500L).coerceAtLeast(4_000L)
            val primaryOutput = engine.executeGetStreams(
                pluginId = pluginId,
                scraperId = plugin.internalName,
                scriptCode = scriptCode,
                tmdbId = target.tmdbId,
                mediaType = target.mediaType,
                season = target.season,
                episode = target.episode,
                timeoutMs = firstTimeout
            )
            val primaryParsed = parseStreamsOutput(primaryOutput)
            if (primaryParsed.streams.isNotEmpty()) {
                return@execute primaryParsed
            }

            // Nuvio scrapers vary between checking mediaType === "tv" and mediaType === "series".
            val altMediaType = when (target.mediaType.lowercase()) {
                "tv" -> "series"
                "series" -> "tv"
                else -> null
            }
            if (altMediaType != null) {
                val altOutput = runCatching {
                    engine.executeGetStreams(
                        pluginId = pluginId,
                        scraperId = plugin.internalName,
                        scriptCode = scriptCode,
                        tmdbId = target.tmdbId,
                        mediaType = altMediaType,
                        season = target.season,
                        episode = target.episode,
                        timeoutMs = (firstTimeout / 2L).coerceAtLeast(4_000L)
                    )
                }.getOrNull()
                if (altOutput != null) {
                    val altParsed = parseStreamsOutput(altOutput)
                    if (altParsed.streams.isNotEmpty()) {
                        return@execute altParsed
                    }
                }
            }

            if (primaryOutput.has("error") && !primaryOutput.has("streams")) {
                error(primaryOutput.optString("error"))
            }
            primaryParsed
        }

    private suspend fun resolveNumericTmdbIdIfNeeded(target: NuvioTarget): String {
        val id = target.tmdbId.trim()
        if (id.all(Char::isDigit) && id.isNotEmpty()) return id
        val values = settingsStore?.getValues(pluginId).orEmpty()
        val tmdbKey = values["tmdbApiKey"] ?: values["tmdb_api_key"] ?: values["TMDB_API_KEY"]
        val mediaType = if (target.mediaType.equals("movie", ignoreCase = true)) MediaType.MOVIE else MediaType.TV_SERIES
        val resolved = runCatching {
            catalogClient.resolveExternalIds(
                title = "",
                mediaType = mediaType,
                rawMediaUrl = id,
                originDataUrl = id,
                tmdbApiKey = tmdbKey
            )
        }.getOrNull()
        return resolved?.tmdbId?.takeIf { it.isNotBlank() } ?: id
    }

    private fun parseStreamsOutput(output: JSONObject): ResolvedLinks {
        val streamsArr = output.optJSONArray("streams")
        val streams = mutableListOf<StreamSource>()
        val subtitles = mutableListOf<SubtitleTrack>()

        if (streamsArr != null) {
            for (i in 0 until streamsArr.length()) {
                val obj = streamsArr.optJSONObject(i) ?: continue
                val streamUrl = listOf("url", "streamUrl", "stream", "proxy_url", "file", "link", "src", "videoUrl")
                    .firstNotNullOfOrNull { key ->
                        if (!obj.isNull(key)) obj.optString(key).trim().takeIf { it.isNotBlank() } else null
                    }
                    ?: continue

                if (!streamUrl.startsWith("http://", ignoreCase = true) &&
                    !streamUrl.startsWith("https://", ignoreCase = true)
                ) {
                    continue
                }

                val mergedHeaders = LinkedHashMap<String, String>()
                obj.optJSONObject("headers")?.toStringMap()?.let { mergedHeaders.putAll(it) }
                val hints = obj.optJSONObject("behaviorHints")
                hints?.optJSONObject("headers")?.toStringMap()?.let { mergedHeaders.putAll(it) }
                hints?.optJSONObject("proxyHeaders")?.optJSONObject("request")?.toStringMap()?.let {
                    mergedHeaders.putAll(it)
                }
                listOf("referer", "Referer", "referrer").forEach { rk ->
                    if (!obj.isNull(rk)) {
                        val rv = obj.optString(rk).trim()
                        if (rv.isNotBlank() && mergedHeaders.keys.none { it.equals("referer", ignoreCase = true) }) {
                            mergedHeaders["Referer"] = rv
                        }
                    }
                }
                if (!obj.isNull("origin")) {
                    val ov = obj.optString("origin").trim()
                    if (ov.isNotBlank() && mergedHeaders.keys.none { it.equals("origin", ignoreCase = true) }) {
                        mergedHeaders["Origin"] = ov
                    }
                }
                listOf("userAgent", "user-agent", "User-Agent").forEach { uk ->
                    if (!obj.isNull(uk)) {
                        val uv = obj.optString(uk).trim()
                        if (uv.isNotBlank() && mergedHeaders.keys.none { it.equals("user-agent", ignoreCase = true) }) {
                            mergedHeaders["User-Agent"] = uv
                        }
                    }
                }

                val rawQuality = listOf("quality", "resolution", "label", "title", "name")
                    .firstNotNullOfOrNull { k ->
                        if (!obj.isNull(k)) obj.optString(k).trim().takeIf { it.isNotBlank() } else null
                    }.orEmpty()

                val combinedSearchText = listOfNotNull(
                    rawQuality,
                    obj.optString("title").takeIf { !obj.isNull("title") },
                    obj.optString("name").takeIf { !obj.isNull("name") },
                    obj.optString("description").takeIf { !obj.isNull("description") }
                ).joinToString(" ")

                val qualityScore = when {
                    combinedSearchText.contains("4K", ignoreCase = true) ||
                        combinedSearchText.contains("2160", ignoreCase = true) -> 2160
                    else -> Regex("(\\d{3,4})p", RegexOption.IGNORE_CASE)
                        .find(combinedSearchText)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                }
                val qualityLabel = when {
                    !obj.isNull("quality") && obj.optString("quality").isNotBlank() -> obj.optString("quality").trim()
                    qualityScore >= 2160 -> "2160p"
                    qualityScore > 0 -> "${qualityScore}p"
                    else -> "Auto"
                }

                val lowerUrl = streamUrl.lowercase()
                val declaredType = listOf("type", "format")
                    .firstNotNullOfOrNull { k -> if (!obj.isNull(k)) obj.optString(k).lowercase() else null }
                    .orEmpty()
                val format = when {
                    ".m3u8" in lowerUrl || "m3u8" in declaredType || declaredType == "hls" -> StreamFormat.HLS
                    ".mpd" in lowerUrl || "mpd" in declaredType || declaredType == "dash" -> StreamFormat.DASH
                    ".mp4" in lowerUrl || ".mkv" in lowerUrl || ".webm" in lowerUrl || declaredType == "mp4" -> StreamFormat.MP4
                    else -> StreamFormat.OTHER
                }

                val itemSubsList = mutableListOf<SubtitleTrack>()
                listOf("subtitles", "captions", "tracks").forEach { subKey ->
                    val itemSubs = obj.optJSONArray(subKey)
                    if (itemSubs != null) {
                        for (s in 0 until itemSubs.length()) {
                            val subObj = itemSubs.optJSONObject(s) ?: continue
                            val subUrl = listOf("url", "file", "src")
                                .firstNotNullOfOrNull { k ->
                                    if (!subObj.isNull(k)) subObj.optString(k).trim().takeIf { it.isNotBlank() } else null
                                } ?: continue
                            val lang = listOf("lang", "language", "srclang")
                                .firstNotNullOfOrNull { k ->
                                    if (!subObj.isNull(k)) subObj.optString(k).trim().takeIf { it.isNotBlank() } else null
                                } ?: "und"
                            val label = if (!subObj.isNull("label")) subObj.optString("label").ifBlank { lang } else lang
                            val track = SubtitleTrack(url = subUrl, language = lang, label = label)
                            itemSubsList.add(track)
                            subtitles.add(track)
                        }
                    }
                }

                val rawTitle = if (!obj.isNull("title")) obj.optString("title").trim() else ""
                val rawName = if (!obj.isNull("name")) obj.optString("name").trim() else ""
                val rawServer = if (!obj.isNull("server")) obj.optString("server").trim() else ""
                val extractorLabel = listOf(rawTitle, rawName, rawServer)
                    .firstOrNull { it.isNotBlank() && !it.equals(name, ignoreCase = true) }
                    ?: rawName.ifBlank { rawServer }.ifBlank { name }

                streams.add(
                    StreamSource(
                        id = stableId("$providerId:$streamUrl:$i"),
                        providerId = providerId,
                        providerName = name,
                        extractorName = extractorLabel,
                        url = streamUrl,
                        qualityLabel = qualityLabel,
                        qualityScore = qualityScore,
                        format = format,
                        headers = mergedHeaders,
                        referer = mergedHeaders["Referer"] ?: mergedHeaders["referer"],
                        subtitles = itemSubsList
                    )
                )
            }
        }

        return ResolvedLinks(
            streams = streams.distinctBy { it.url }.sortedByDescending { it.qualityScore },
            subtitles = subtitles.distinctBy { it.url }
        )
    }

    private fun parseCustomCatalogSections(sectionsArr: JSONArray?): List<CatalogRow> {
        if (sectionsArr == null) return emptyList()
        val rows = mutableListOf<CatalogRow>()
        for (i in 0 until sectionsArr.length()) {
            val sec = sectionsArr.optJSONObject(i) ?: continue
            val secId = sec.optString("id").ifBlank { "sec_$i" }
            val title = sec.optString("title").ifBlank { sec.optString("name").ifBlank { name } }
            val items = parseCustomSummaryArray(sec.optJSONArray("items"))
            if (items.isNotEmpty()) {
                rows.add(
                    CatalogRow(
                        id = stableId("$providerId:$secId:$i"),
                        providerId = providerId,
                        providerName = name,
                        title = title,
                        items = items,
                        hasNextPage = sec.optBoolean("hasNextPage", items.size >= 10)
                    )
                )
            }
        }
        return rows
    }

    private fun parseCustomSummaryArray(itemsArr: JSONArray?): List<MediaSummary> {
        if (itemsArr == null) return emptyList()
        val list = mutableListOf<MediaSummary>()
        for (i in 0 until itemsArr.length()) {
            val obj = itemsArr.optJSONObject(i) ?: continue
            val title = obj.optString("title").ifBlank { obj.optString("name") }
            if (title.isBlank()) continue
            val itemUrl = obj.optString("url")
                .ifBlank { obj.optString("id") }
                .ifBlank { obj.optString("tmdbId") }
            if (itemUrl.isBlank()) continue

            val rawType = obj.optString("type", "movie")
            val token = if (itemUrl.startsWith("nuvio:") || itemUrl.startsWith("tmdb:")) itemUrl else "nuvio:$itemUrl"
            list.add(
                MediaSummary(
                    id = stableId("$providerId:$token:$i"),
                    providerId = providerId,
                    providerName = name,
                    title = title,
                    url = token,
                    type = mapMediaType(rawType),
                    posterUrl = obj.optString("poster").ifBlank { obj.optString("posterUrl") }.takeIf { it.isNotBlank() },
                    year = obj.optString("year").ifBlank { obj.optString("releaseInfo") }.take(4).toIntOrNull(),
                    rating = obj.optString("rating").ifBlank { obj.optString("imdbRating") }.toDoubleOrNull()
                )
            )
        }
        return list
    }

    private fun mapMediaType(type: String): MediaType = when (type.lowercase()) {
        "movie" -> MediaType.MOVIE
        "series", "tv" -> MediaType.TV_SERIES
        "anime" -> MediaType.ANIME
        else -> MediaType.OTHER
    }

    private data class NuvioTarget(
        val tmdbId: String,
        val mediaType: String,
        val season: Int?,
        val episode: Int?
    )

    private fun buildToken(t: NuvioTarget): String =
        if (t.season != null && t.episode != null) {
            "tmdb:${t.tmdbId}:${t.mediaType}:${t.season}:${t.episode}"
        } else {
            "tmdb:${t.tmdbId}:${t.mediaType}"
        }

    private fun parseTarget(data: String): NuvioTarget {
        val trimmed = data.trim()
        // Handle TMDB catalog tokens like "movie::tmdb:movie:603", "series::tmdb:tv:1399:1:2", "movie::tmdb:603"
        val stremioStyle = Regex("""(?i)^(movie|series|tv|anime)::tmdb:(?:(movie|series|tv):)?(\d{1,9})(?::(\d+):(\d+))?$""")
            .matchEntire(trimmed)
        if (stremioStyle != null) {
            val rawKind = stremioStyle.groupValues[2].ifBlank { stremioStyle.groupValues[1] }.lowercase()
            val kind = if (rawKind == "movie") "movie" else "tv"
            return NuvioTarget(
                tmdbId = stremioStyle.groupValues[3],
                mediaType = kind,
                season = stremioStyle.groupValues[4].toIntOrNull(),
                episode = stremioStyle.groupValues[5].toIntOrNull()
            )
        }

        // Handle "tmdb:movie:603" / "tmdb:tv:1399:1:2"
        val typedTmdb = Regex("""(?i)^tmdb:(movie|series|tv):(\d{1,9})(?::(\d+):(\d+))?$""")
            .matchEntire(trimmed)
        if (typedTmdb != null) {
            val kind = if (typedTmdb.groupValues[1].equals("movie", ignoreCase = true)) "movie" else "tv"
            return NuvioTarget(
                tmdbId = typedTmdb.groupValues[2],
                mediaType = kind,
                season = typedTmdb.groupValues[3].toIntOrNull(),
                episode = typedTmdb.groupValues[4].toIntOrNull()
            )
        }

        // Standard Kestrel Nuvio token: "tmdb:<id>:<movie|tv>[:<season>:<episode>]"
        val parts = trimmed.removePrefix("tmdb:").split(":")
        return when {
            parts.size >= 4 -> NuvioTarget(
                tmdbId = parts[0],
                mediaType = parts[1].ifBlank { "tv" },
                season = parts[2].toIntOrNull(),
                episode = parts[3].toIntOrNull()
            )
            parts.size >= 2 -> NuvioTarget(
                tmdbId = parts[0],
                mediaType = parts[1].ifBlank { "movie" },
                season = null,
                episode = null
            )
            else -> NuvioTarget(tmdbId = trimmed.removePrefix("tmdb:"), mediaType = "movie", season = null, episode = null)
        }
    }

    private fun JSONObject.toStringMap(): Map<String, String> {
        val out = mutableMapOf<String, String>()
        keys().forEach { k ->
            if (!isNull(k)) {
                val v = optString(k).trim()
                if (v.isNotBlank()) out[k] = v
            }
        }
        return out
    }

    private fun stableId(seed: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    private companion object {
        val CATALOG_EXPORT_REGEX = Regex(
            """(?m)(?:module\.exports\s*=[\s\S]{0,200}\b(?:getCatalog|getHome)\b|exports\.(?:getCatalog|getHome)\b|export\s+(?:async\s+)?function\s+(?:getCatalog|getHome)\b)"""
        )
        val SEARCH_EXPORT_REGEX = Regex(
            """(?m)(?:module\.exports\s*=[\s\S]{0,200}\bsearch\b|exports\.search\b|export\s+(?:async\s+)?function\s+search\b)"""
        )
    }
}
