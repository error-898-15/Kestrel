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
    override val hasCatalog: Boolean = true

    private fun buildProfile(): NuvioCatalogProfile {
        val values = settingsStore?.getValues(pluginId).orEmpty()
        val tmdbKey = values["tmdbApiKey"]
            ?: values["tmdb_api_key"]
            ?: values["TMDB_API_KEY"]
        return NuvioCatalogProfile(
            providerId = providerId,
            internalName = plugin.internalName,
            displayName = plugin.displayName,
            description = plugin.description,
            language = plugin.language,
            supportedTypes = supportedTypes,
            customTmdbApiKey = tmdbKey?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> =
        sandbox.execute(pluginId) {
            val safePage = page.coerceAtLeast(1)
            val scriptCode = plugin.localFilePath?.let { path ->
                val f = File(path)
                if (f.exists()) f.readText() else null
            }
            if (scriptCode != null && (
                    scriptCode.contains("getCatalog") ||
                    scriptCode.contains("getHome")
                )
            ) {
                val customOut = runCatching {
                    engine.executeGetCatalog(
                        pluginId = pluginId,
                        scraperId = plugin.internalName,
                        scriptCode = scriptCode,
                        page = safePage
                    )
                }.getOrNull()
                if (customOut != null && customOut.optBoolean("hasCustomCatalog", false)) {
                    val customRows = parseCustomCatalogSections(customOut.optJSONArray("sections"))
                    if (customRows.isNotEmpty()) {
                        return@execute customRows
                    }
                }
            }
            if (safePage > 5) return@execute emptyList()
            catalogClient.fetchCatalogsForProvider(buildProfile(), safePage).map { section ->
                CatalogRow(
                    id = stableId("$providerId:${section.id}:$safePage"),
                    providerId = providerId,
                    providerName = name,
                    title = section.title,
                    items = section.items.map { mapCatalogItem(it) },
                    hasNextPage = section.items.size >= 10 && safePage < 5
                )
            }
        }

    override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> =
        sandbox.execute(pluginId) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) return@execute emptyList()
            val safePage = page.coerceAtLeast(1)
            val scriptCode = plugin.localFilePath?.let { path ->
                val f = File(path)
                if (f.exists()) f.readText() else null
            }
            if (scriptCode != null && Regex("\\bsearch\\b").containsMatchIn(scriptCode)) {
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
            catalogClient.searchForProvider(trimmed, buildProfile(), safePage)
                .map { mapCatalogItem(it) }
        }

    override suspend fun load(url: String): Result<MediaDetails> =
        sandbox.execute(pluginId) {
            when {
                url.startsWith("nuvio:") -> loadCustomNuvioDetails(url)
                url.startsWith("anilist:") -> loadAniListToken(url)
                url.startsWith("kitsu:") -> loadKitsuToken(url)
                url.startsWith("tmdbmeta:") -> loadTmdbMetaToken(url)
                url.startsWith("cinemeta:") -> loadCinemetaToken(url)
                else -> MediaDetails(
                    id = stableId("$providerId:$url"),
                    providerId = providerId,
                    providerName = name,
                    title = url,
                    url = url,
                    type = MediaType.MOVIE,
                    playDataUrl = url
                )
            }
        }

    private suspend fun loadCustomNuvioDetails(url: String): MediaDetails {
        val rawId = url.removePrefix("nuvio:")
        val scriptCode = plugin.localFilePath?.let { path ->
            val f = File(path)
            if (f.exists()) f.readText() else null
        }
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

        if (custom != null && custom.optBoolean("hasDetails", false)) {
            val title = custom.optString("title").ifBlank { rawId }
            val typeStr = custom.optString("type", "movie")
            val episodes = parseEpisodesArray(custom.optJSONArray("episodes"))
            return MediaDetails(
                id = stableId("$providerId:$rawId"),
                providerId = providerId,
                providerName = name,
                title = title,
                url = url,
                type = when (typeStr.lowercase()) {
                    "movie" -> MediaType.MOVIE
                    "anime" -> MediaType.ANIME
                    else -> MediaType.TV_SERIES
                },
                plot = custom.optString("description").ifBlank { null },
                posterUrl = custom.optString("poster").ifBlank { null },
                backdropUrl = custom.optString("background").ifBlank { null },
                year = custom.optInt("year").takeIf { it > 0 },
                rating = custom.optDouble("rating").takeIf { it > 0.0 },
                episodes = episodes,
                playDataUrl = episodes.firstOrNull()?.dataUrl ?: rawId
            )
        }
        return catalogClient.fetchMeta("movie", rawId)?.let { mapCinemetaDetail(it, url) }
            ?: MediaDetails(
                id = stableId("$providerId:$rawId"),
                providerId = providerId,
                providerName = name,
                title = rawId,
                url = url,
                type = MediaType.MOVIE,
                playDataUrl = rawId
            )
    }

    private suspend fun loadAniListToken(url: String): MediaDetails {
        val parts = url.removePrefix("anilist:").split(":")
        val type = parts.getOrNull(0).orEmpty().ifBlank { "series" }
        val aniId = parts.getOrNull(1).orEmpty().ifBlank { url }
        val cm = catalogClient.fetchAniListMeta(type, aniId)
            ?: catalogClient.fetchMeta(type, aniId)
            ?: error("Anime metadata unavailable")
        return mapCinemetaDetail(cm, url)
    }

    private suspend fun loadKitsuToken(url: String): MediaDetails {
        val parts = url.removePrefix("kitsu:").split(":")
        val type = parts.getOrNull(0).orEmpty().ifBlank { "series" }
        val kitsuId = parts.getOrNull(1).orEmpty().ifBlank { url }
        val cm = catalogClient.fetchKitsuMeta(type, kitsuId)
            ?: catalogClient.fetchMeta(type, kitsuId)
            ?: error("Anime metadata unavailable")
        return mapCinemetaDetail(cm, url)
    }

    private suspend fun loadTmdbMetaToken(url: String): MediaDetails {
        val parts = url.removePrefix("tmdbmeta:").split(":")
        val type = parts.getOrNull(0).orEmpty().ifBlank { "movie" }
        val tmdbId = parts.getOrNull(1).orEmpty()
        val cm = catalogClient.fetchMeta(type, tmdbId) ?: error("TMDB metadata unavailable for $tmdbId")
        return mapCinemetaDetail(cm, url)
    }

    private suspend fun loadCinemetaToken(url: String): MediaDetails {
        val parts = url.removePrefix("cinemeta:").split(":")
        val type = parts.getOrNull(0).orEmpty().ifBlank { "movie" }
        val id = parts.getOrNull(1).orEmpty()
        val cm = catalogClient.fetchMeta(type, id) ?: error("Cinemeta metadata unavailable for $id")
        return mapCinemetaDetail(cm, url)
    }

    override suspend fun getLinks(data: String): Result<ResolvedLinks> =
        getLinks(data = data, timeoutMs = 30_000L)

    override suspend fun getLinks(data: String, timeoutMs: Long): Result<ResolvedLinks> =
        sandbox.execute(pluginId, timeoutMs = timeoutMs.coerceAtLeast(5_000L)) {
            val scriptCode = plugin.localFilePath?.let { path ->
                val f = File(path)
                if (f.exists()) f.readText() else null
            } ?: error("Nuvio scraper script missing")

            val target = parseStreamTarget(data)
            val tmdbId = target.directTmdbId ?: catalogClient.resolveExternalIds(
                title = "",
                mediaType = if (target.isMovie) MediaType.MOVIE else MediaType.TV_SERIES,
                rawMediaUrl = target.idHint,
                originDataUrl = data,
                tmdbApiKey = buildProfile().customTmdbApiKey
            ).tmdbId ?: error("Could not resolve a TMDB id for this title")

            val out = engine.executeGetStreams(
                pluginId = pluginId,
                scraperId = plugin.internalName,
                scriptCode = scriptCode,
                tmdbId = tmdbId,
                mediaType = if (target.isMovie) "movie" else "tv",
                season = target.season,
                episode = target.episode
            )
            val sources = mutableListOf<StreamSource>()
            val subtitles = mutableListOf<SubtitleTrack>()
            val streamsArr = out.optJSONArray("streams") ?: JSONArray()
            for (i in 0 until streamsArr.length()) {
                val sObj = streamsArr.optJSONObject(i) ?: continue
                val streamUrl = sObj.optString("url")
                if (streamUrl.isNotBlank()) {
                    val label = sObj.optString("name").ifBlank { sObj.optString("title") }.ifBlank { "Source ${i + 1}" }
                    val qScore = sObj.optInt("qualityScore", 0).let { if (it <= 0) parseQuality(label) else it }
                    val headers = parseHeaders(sObj.optJSONObject("headers"))
                    sources.add(
                        StreamSource(
                            id = stableId("$providerId:$streamUrl:$i"),
                            providerId = providerId,
                            providerName = name,
                            extractorName = label,
                            url = streamUrl,
                            qualityLabel = sObj.optString("qualityLabel").ifBlank { if (qScore > 0) "${qScore}p" else "Auto" },
                            qualityScore = qScore,
                            format = when {
                                streamUrl.contains(".m3u8", true) -> StreamFormat.HLS
                                streamUrl.contains(".mpd", true) -> StreamFormat.DASH
                                streamUrl.contains(".mp4", true) -> StreamFormat.MP4
                                else -> StreamFormat.OTHER
                            },
                            headers = headers,
                            referer = headers["Referer"] ?: headers["referer"]
                        )
                    )
                }
            }
            val subsArr = out.optJSONArray("subtitles") ?: JSONArray()
            for (i in 0 until subsArr.length()) {
                val subObj = subsArr.optJSONObject(i) ?: continue
                val subUrl = subObj.optString("url")
                if (subUrl.isNotBlank()) {
                    subtitles.add(
                        SubtitleTrack(
                            url = subUrl,
                            language = subObj.optString("lang").ifBlank { "und" },
                            label = subObj.optString("label").ifBlank { null }
                        )
                    )
                }
            }
            ResolvedLinks(
                streams = sources.sortedByDescending { it.qualityScore },
                subtitles = subtitles.distinctBy { it.url }
            )
        }

    private data class StreamTarget(
        val isMovie: Boolean,
        val directTmdbId: String?,
        val idHint: String?,
        val season: Int?,
        val episode: Int?
    )

    /**
     * Episode / play tokens look like "movie::tt0111161", "series::tt0944947:1:2",
     * "anime::ani:21:5", "anime::kitsu:7442:3" or "series::<tmdbId>".
     */
    private fun parseStreamTarget(data: String): StreamTarget {
        val type = data.substringBefore("::", missingDelimiterValue = "movie").lowercase()
        val rawId = data.substringAfter("::", missingDelimiterValue = data)
        val isMovie = type == "movie"
        val parts = rawId.split(":")
        return when {
            rawId.startsWith("ani:", ignoreCase = true) -> StreamTarget(
                isMovie = false,
                directTmdbId = null,
                idHint = "anilist:${parts.getOrNull(1).orEmpty()}",
                season = 1,
                episode = parts.getOrNull(2)?.toIntOrNull() ?: 1
            )
            rawId.startsWith("kitsu:", ignoreCase = true) -> StreamTarget(
                isMovie = false,
                directTmdbId = null,
                idHint = "kitsu:${parts.getOrNull(1).orEmpty()}",
                season = 1,
                episode = parts.getOrNull(2)?.toIntOrNull() ?: 1
            )
            rawId.startsWith("tmdb:", ignoreCase = true) -> StreamTarget(
                isMovie = isMovie,
                directTmdbId = parts.getOrNull(1)?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) },
                idHint = null,
                season = if (isMovie) null else parts.getOrNull(2)?.toIntOrNull(),
                episode = if (isMovie) null else parts.getOrNull(3)?.toIntOrNull()
            )
            rawId.isNotEmpty() && rawId.all(Char::isDigit) -> StreamTarget(
                isMovie = isMovie,
                directTmdbId = rawId,
                idHint = null,
                season = null,
                episode = null
            )
            else -> StreamTarget(
                isMovie = isMovie,
                directTmdbId = null,
                idHint = parts.firstOrNull(),
                season = if (isMovie) null else parts.getOrNull(1)?.toIntOrNull(),
                episode = if (isMovie) null else parts.getOrNull(2)?.toIntOrNull()
            )
        }
    }

    private fun mapCatalogItem(item: CinemetaCatalogItem): MediaSummary {
        val url = when (item.sourceKind) {
            "anilist" -> "anilist:${item.type}:${item.id}"
            "kitsu" -> "kitsu:${item.type}:${item.id}"
            else -> if (item.id.all(Char::isDigit)) "tmdbmeta:${item.type}:${item.id}" else "cinemeta:${item.type}:${item.id}"
        }
        val type = when (item.type.lowercase()) {
            "movie" -> MediaType.MOVIE
            "anime" -> MediaType.ANIME
            else -> MediaType.TV_SERIES
        }
        val isImdb = item.id.startsWith("tt", ignoreCase = true)
        val poster = item.poster ?: if (isImdb) "https://images.metahub.space/poster/medium/${item.id}/img" else null
        val bg = if (isImdb) "https://images.metahub.space/background/medium/${item.id}/img" else null
        val logo = if (isImdb) "https://images.metahub.space/logo/medium/${item.id}/img" else null
        return MediaSummary(
            id = stableId("$providerId:${item.sourceKind}:${item.type}:${item.id}"),
            providerId = providerId,
            providerName = name,
            title = item.name,
            url = url,
            type = type,
            posterUrl = poster,
            year = item.releaseInfo?.take(4)?.toIntOrNull(),
            rating = item.imdbRating?.toDoubleOrNull(),
            backdropUrl = bg,
            logoUrl = logo
        )
    }

    private fun mapCinemetaDetail(cm: CinemetaMetaDetail, rawUrl: String): MediaDetails {
        val episodes = cm.videos.mapIndexed { idx, v ->
            Episode(
                id = stableId("$providerId:${v.id}"),
                name = v.title ?: "Episode ${v.episode ?: (idx + 1)}",
                season = v.season ?: 1,
                episodeNumber = v.episode ?: (idx + 1),
                dataUrl = "${cm.type}::${v.id}",
                posterUrl = v.thumbnail,
                description = v.overview
            )
        }
        return MediaDetails(
            id = stableId("$providerId:${cm.id}"),
            providerId = providerId,
            providerName = name,
            title = cm.name,
            url = rawUrl,
            type = when (cm.type.lowercase()) {
                "movie" -> MediaType.MOVIE
                "anime" -> MediaType.ANIME
                else -> MediaType.TV_SERIES
            },
            plot = cm.description,
            posterUrl = cm.poster,
            backdropUrl = cm.background ?: cm.poster,
            logoUrl = cm.logo,
            year = cm.releaseInfo?.take(4)?.toIntOrNull(),
            durationMinutes = cm.runtime?.filter(Char::isDigit)?.toIntOrNull(),
            rating = cm.imdbRating?.toDoubleOrNull(),
            actors = cm.cast.map { ActorCredit(name = it) },
            episodes = episodes,
            playDataUrl = if (episodes.isEmpty()) "${cm.type}::${cm.id}" else episodes.first().dataUrl
        )
    }

    private fun parseCustomCatalogSections(arr: JSONArray?): List<CatalogRow> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val secTitle = obj.optString("title").ifBlank { "Catalog" }
            val itemsArr = obj.optJSONArray("items") ?: return@mapNotNull null
            val items = parseCustomSummaryArray(itemsArr)
            if (items.isEmpty()) return@mapNotNull null
            CatalogRow(
                id = stableId("$providerId:$secTitle"),
                providerId = providerId,
                providerName = name,
                title = secTitle,
                items = items,
                hasNextPage = false
            )
        }
    }

    private fun parseCustomSummaryArray(arr: JSONArray?): List<MediaSummary> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = obj.optString("id") ?: obj.optString("url") ?: return@mapNotNull null
            val t = obj.optString("title").ifBlank { obj.optString("name") } ?: return@mapNotNull null
            val u = obj.optString("url").ifBlank { "nuvio:$id" }
            MediaSummary(
                id = stableId("$providerId:$id"),
                providerId = providerId,
                providerName = name,
                title = t,
                url = u,
                type = when (obj.optString("type").lowercase()) {
                    "movie" -> MediaType.MOVIE
                    "anime" -> MediaType.ANIME
                    else -> MediaType.TV_SERIES
                },
                posterUrl = obj.optString("poster").ifBlank { null },
                year = obj.optInt("year").takeIf { it > 0 },
                rating = obj.optDouble("rating").takeIf { it > 0.0 }
            )
        }
    }

    private fun parseEpisodesArray(arr: JSONArray?): List<Episode> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapIndexed { idx, i ->
            val obj = arr.optJSONObject(i) ?: return@mapIndexed null
            val id = obj.optString("id").ifBlank { "ep_$idx" }
            Episode(
                id = stableId("$providerId:$id"),
                name = obj.optString("title").ifBlank { obj.optString("name") }.ifBlank { "Episode ${idx + 1}" },
                season = obj.optInt("season", 1),
                episodeNumber = obj.optInt("episode", idx + 1),
                dataUrl = obj.optString("dataUrl").ifBlank { obj.optString("url") }.ifBlank { id },
                posterUrl = obj.optString("thumbnail").ifBlank { obj.optString("poster") }.ifBlank { null },
                description = obj.optString("description").ifBlank { null }
            )
        }.filterNotNull()
    }

    private fun parseQuality(text: String): Int {
        val match = Regex("(\\d{3,4})p").find(text)
        return match?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    private fun parseHeaders(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val map = HashMap<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optString(k)
            if (k.isNotBlank() && v.isNotBlank()) {
                map[k] = v
            }
        }
        return map
    }

    private fun stableId(seed: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }
}
