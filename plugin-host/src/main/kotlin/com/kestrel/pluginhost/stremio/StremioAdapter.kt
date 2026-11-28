// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.stremio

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
import com.kestrel.domain.model.TrailerInfo
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.pluginhost.PluginSandbox
import com.kestrel.pluginhost.nuvio.CinemetaCatalogClient
import com.kestrel.pluginhost.settings.ProviderSettingsStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.security.MessageDigest

class StremioAdapter(
    private val plugin: PluginMetadata,
    private val manifest: StremioAddonManifest,
    private val client: StremioClient,
    private val sandbox: PluginSandbox,
    private val settingsStore: ProviderSettingsStore? = null,
    private val cinemetaCatalogClient: CinemetaCatalogClient? = null
) : SourceProvider {
    override val pluginId: String = plugin.id
    override val providerId: String = "${plugin.id}:${manifest.id.ifBlank { plugin.internalName }}"
    override val name: String = manifest.name.ifBlank { plugin.displayName }
    override val language: String = plugin.language
    override val repoType: RepoType = RepoType.STREMIO
    override val supportedTypes: Set<MediaType> = manifest.types.map {
        mapStremioType(it)
    }.toSet().ifEmpty { setOf(MediaType.MOVIE, MediaType.TV_SERIES) }
    override val hasCatalog: Boolean = manifest.catalogs.isNotEmpty()

    private val baseUrl: String = client.baseUrlOf(plugin.downloadUrl)

    private fun customHeaders(): Map<String, String> =
        settingsStore?.getHeaders(pluginId).orEmpty()

    private fun declaresMetaResource(): Boolean {
        if (manifest.resources.isEmpty()) return false
        return manifest.resources.any { el ->
            when (el) {
                is JsonPrimitive -> el.contentOrNull.equals("meta", ignoreCase = true)
                is kotlinx.serialization.json.JsonObject ->
                    (el["name"] as? JsonPrimitive)?.contentOrNull.equals("meta", ignoreCase = true)
                else -> false
            }
        }
    }

    override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> =
        sandbox.execute(pluginId) {
            if (page > 1 || manifest.catalogs.isEmpty()) return@execute emptyList()
            val headers = customHeaders()
            coroutineScope {
                manifest.catalogs.take(8).map { catalog ->
                    async {
                        val res = runCatching {
                            client.fetchCatalog(baseUrl, catalog.type, catalog.id, customHeaders = headers)
                        }.getOrNull()
                        val items = res?.metas.orEmpty().map { meta ->
                            mapMetaPreview(meta)
                        }
                        CatalogRow(
                            id = stableId("$providerId:${catalog.type}:${catalog.id}"),
                            providerId = providerId,
                            providerName = name,
                            title = catalog.name.ifBlank { "${catalog.type} • ${catalog.id}" },
                            items = items,
                            hasNextPage = false
                        )
                    }
                }.awaitAll().filter { it.items.isNotEmpty() }
            }
        }

    override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> =
        sandbox.execute(pluginId) {
            if (page > 1) return@execute emptyList()
            val headers = customHeaders()
            coroutineScope {
                manifest.catalogs.take(6).map { catalog ->
                    async {
                        runCatching {
                            client.fetchCatalog(
                                baseUrl = baseUrl,
                                type = catalog.type,
                                catalogId = catalog.id,
                                searchQuery = query,
                                customHeaders = headers
                            )
                        }.getOrNull()?.metas.orEmpty().map { mapMetaPreview(it) }
                    }
                }.awaitAll().flatten().distinctBy { it.url }
            }
        }

    override suspend fun load(url: String): Result<MediaDetails> =
        sandbox.execute(pluginId) {
            val (type, id) = parseMetaToken(url)
            val headers = customHeaders()
            val addonMeta = if (declaresMetaResource()) {
                runCatching { client.fetchMeta(baseUrl, type, id, headers).meta }.getOrNull()
            } else {
                null
            }
            val richCm = if (id.startsWith("tt", ignoreCase = true) && cinemetaCatalogClient != null) {
                runCatching { cinemetaCatalogClient.fetchMeta(type, id) }.getOrNull()
            } else null

            val meta = addonMeta ?: if (richCm == null && id.startsWith("tt", ignoreCase = true)) {
                runCatching {
                    client.fetchMeta(CINEMETA_BASE_URL, type, id).meta
                }.getOrNull()
            } else {
                null
            }

            if (meta == null && richCm == null) {
                error("$name returned no meta for $id")
            }

            val resolvedId = meta?.id ?: richCm?.id ?: id
            val resolvedType = meta?.type ?: richCm?.type ?: type
            val resolvedTitle = meta?.name ?: richCm?.name ?: id

            val episodes = if (meta != null && meta.videos.isNotEmpty()) {
                meta.videos.mapIndexed { idx, v ->
                    Episode(
                        id = stableId("$providerId:${v.id}"),
                        name = v.title ?: v.name ?: "Episode ${v.episode ?: (idx + 1)}",
                        season = v.season,
                        episodeNumber = v.episode ?: (idx + 1),
                        dataUrl = "$resolvedType::${v.id}",
                        posterUrl = v.thumbnail,
                        description = v.overview
                    )
                }
            } else {
                richCm?.videos.orEmpty().mapIndexed { idx, v ->
                    Episode(
                        id = stableId("$providerId:${v.id}"),
                        name = v.title ?: "Episode ${v.episode ?: (idx + 1)}",
                        season = v.season,
                        episodeNumber = v.episode ?: (idx + 1),
                        dataUrl = "$resolvedType::${v.id}",
                        posterUrl = v.thumbnail,
                        description = v.overview
                    )
                }
            }

            val directorStr = when (val d = meta?.director) {
                is JsonPrimitive -> d.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
                is JsonArray -> d.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
                    .takeIf { it.isNotEmpty() }?.joinToString(", ")
                else -> null
            } ?: richCm?.director

            val trailersList = buildList {
                meta?.trailerStreams.orEmpty().forEach { ts ->
                    val yt = ts.ytId?.takeIf { it.isNotBlank() } ?: return@forEach
                    add(
                        TrailerInfo(
                            url = "https://www.youtube.com/watch?v=$yt",
                            title = ts.title?.ifBlank { null } ?: "$resolvedTitle Trailer",
                            thumbnailUrl = "https://img.youtube.com/vi/$yt/hqdefault.jpg"
                        )
                    )
                }
                meta?.trailers.orEmpty().forEachIndexed { idx, tr ->
                    val yt = tr.source?.takeIf { it.isNotBlank() } ?: return@forEachIndexed
                    if (none { it.url.endsWith(yt) }) {
                        add(
                            TrailerInfo(
                                url = "https://www.youtube.com/watch?v=$yt",
                                title = if (idx == 0) "$resolvedTitle Trailer" else (tr.type ?: "Trailer ${idx + 1}"),
                                thumbnailUrl = "https://img.youtube.com/vi/$yt/hqdefault.jpg"
                            )
                        )
                    }
                }
                if (isEmpty() && richCm != null) {
                    addAll(richCm.trailers)
                }
            }

            val actorsList = richCm?.castCredits?.takeIf { it.isNotEmpty() }
                ?: meta?.cast.orEmpty().map { ActorCredit(name = it) }

            val recsList = richCm?.recommendations.orEmpty().map { rec ->
                MediaSummary(
                    id = stableId("$providerId:rec:${rec.id}"),
                    providerId = providerId,
                    providerName = name,
                    title = rec.name,
                    url = "${rec.type}::${rec.id}",
                    type = mapStremioType(rec.type),
                    posterUrl = rec.poster,
                    year = rec.releaseInfo?.take(4)?.toIntOrNull(),
                    rating = rec.imdbRating?.toDoubleOrNull()
                )
            }

            val fallbackBg = if (resolvedId.startsWith("tt", ignoreCase = true)) {
                "https://images.metahub.space/background/medium/$resolvedId/img"
            } else null
            val fallbackLogo = if (resolvedId.startsWith("tt", ignoreCase = true)) {
                "https://images.metahub.space/logo/medium/$resolvedId/img"
            } else null

            MediaDetails(
                id = stableId("$providerId:$resolvedId"),
                providerId = providerId,
                providerName = name,
                title = resolvedTitle,
                url = url,
                type = mapStremioType(resolvedType),
                plot = meta?.description ?: richCm?.description,
                posterUrl = meta?.poster ?: richCm?.poster,
                backdropUrl = meta?.background ?: richCm?.background ?: fallbackBg ?: meta?.poster,
                logoUrl = meta?.logo ?: richCm?.logo ?: fallbackLogo,
                year = (meta?.releaseInfo ?: richCm?.releaseInfo)?.take(4)?.toIntOrNull(),
                durationMinutes = (meta?.runtime ?: richCm?.runtime)?.filter(Char::isDigit)?.toIntOrNull(),
                rating = (meta?.imdbRating ?: richCm?.imdbRating)?.toDoubleOrNull(),
                contentRating = meta?.certification ?: richCm?.contentRating,
                showStatus = meta?.status ?: richCm?.showStatus,
                director = directorStr,
                tags = meta?.genres?.takeIf { it.isNotEmpty() } ?: richCm?.genres.orEmpty(),
                actors = actorsList,
                trailers = trailersList,
                episodes = episodes,
                recommendations = recsList,
                playDataUrl = if (episodes.isEmpty()) "$resolvedType::$resolvedId" else episodes.first().dataUrl
            )
        }

    override suspend fun getLinks(data: String): Result<ResolvedLinks> =
        getLinks(data = data, timeoutMs = 25_000L)

    override suspend fun getLinks(data: String, timeoutMs: Long): Result<ResolvedLinks> =
        sandbox.execute(pluginId, timeoutMs = timeoutMs.coerceAtLeast(5_000L)) {
            val (type, id) = parseMetaToken(data)
            val response = client.fetchStreams(baseUrl, type, id, customHeaders())
            val streams = mutableListOf<StreamSource>()
            val subtitles = mutableListOf<SubtitleTrack>()
            response.streams.forEachIndexed { idx, dto ->
                val directUrl = dto.url
                if (!directUrl.isNullOrBlank()) {
                    val headers = dto.behaviorHints?.proxyHeaders?.request.orEmpty()
                    val label = dto.name ?: dto.title ?: "Stream ${idx + 1}"
                    val qualityScore = Regex("(\\d{3,4})p").find(label + " " + dto.description.orEmpty())
                        ?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    val format = when {
                        ".m3u8" in directUrl.lowercase() -> StreamFormat.HLS
                        ".mpd" in directUrl.lowercase() -> StreamFormat.DASH
                        ".mp4" in directUrl.lowercase() -> StreamFormat.MP4
                        else -> StreamFormat.OTHER
                    }
                    streams.add(
                        StreamSource(
                            id = stableId("$providerId:$directUrl:$idx"),
                            providerId = providerId,
                            providerName = name,
                            extractorName = label,
                            url = directUrl,
                            qualityLabel = if (qualityScore > 0) "${qualityScore}p" else "Auto",
                            qualityScore = qualityScore,
                            format = format,
                            headers = headers,
                            referer = headers["Referer"] ?: headers["referer"]
                        )
                    )
                }
                dto.subtitles.forEach { sub ->
                    if (sub.url.isNotBlank()) {
                        subtitles.add(SubtitleTrack(url = sub.url, language = sub.lang, label = sub.lang))
                    }
                }
            }
            ResolvedLinks(
                streams = streams.sortedByDescending { it.qualityScore },
                subtitles = subtitles.distinctBy { it.url }
            )
        }

    private fun mapMetaPreview(meta: StremioMetaPreview): MediaSummary {
        val fallbackBg = if (meta.id.startsWith("tt", ignoreCase = true)) {
            "https://images.metahub.space/background/medium/${meta.id}/img"
        } else null
        val fallbackLogo = if (meta.id.startsWith("tt", ignoreCase = true)) {
            "https://images.metahub.space/logo/medium/${meta.id}/img"
        } else null
        return MediaSummary(
            id = stableId("$providerId:${meta.id}"),
            providerId = providerId,
            providerName = name,
            title = meta.name,
            url = "${meta.type}::${meta.id}",
            type = mapStremioType(meta.type),
            posterUrl = meta.poster,
            year = meta.releaseInfo?.take(4)?.toIntOrNull(),
            rating = meta.imdbRating?.toDoubleOrNull(),
            backdropUrl = meta.background ?: fallbackBg,
            logoUrl = meta.logo ?: fallbackLogo,
            overview = meta.description,
            genres = meta.genres
        )
    }

    private fun parseMetaToken(token: String): Pair<String, String> {
        val parts = token.split("::", limit = 2)
        return if (parts.size == 2) parts[0] to parts[1] else "movie" to token
    }

    private fun mapStremioType(type: String): MediaType = when (type.lowercase()) {
        "movie" -> MediaType.MOVIE
        "series" -> MediaType.TV_SERIES
        "anime" -> MediaType.ANIME
        "tv", "channel" -> MediaType.LIVE
        else -> MediaType.OTHER
    }

    private fun stableId(seed: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val CINEMETA_BASE_URL = "https://v3-cinemeta.strem.io"
    }
}
