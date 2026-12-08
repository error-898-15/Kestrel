// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.homeserver

import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.HomeServerConfig
import com.kestrel.domain.model.HomeServerType
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.provider.SourceProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder

/**
 * Unified Home Server `SourceProvider` supporting Jellyfin, Emby, Plex, Komga/Kavita, and WebDAV.
 * Feeds directly into Kestrel's Phone & TV Home rows, Universal Search, Details, and ExoPlayer/Media3.
 */
class HomeServerSourceProvider(
    private val config: HomeServerConfig,
    private val okHttpClient: OkHttpClient,
    private val json: Json
) : SourceProvider {

    override val providerId: String = "homeserver:${config.id}"
    override val pluginId: String = "homeserver:${config.id}"
    override val name: String = config.name
    override val language: String = "all"
    override val repoType: RepoType = RepoType.HOME_SERVER
    override val supportedTypes: Set<MediaType> = setOf(
        MediaType.MOVIE,
        MediaType.TV_SERIES,
        MediaType.ANIME,
        MediaType.DOCUMENTARY
    )
    override val hasCatalog: Boolean = true

    private val cleanBase: String = config.baseUrl.trimEnd('/')

    override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> = withContext(Dispatchers.IO) {
        runCatching {
            when (config.type) {
                HomeServerType.JELLYFIN, HomeServerType.EMBY -> fetchJellyfinEmbyCatalog()
                HomeServerType.PLEX -> fetchPlexCatalog()
                HomeServerType.WEBDAV, HomeServerType.KOMGA_KAVITA -> fetchWebDavOrKomgaCatalog()
            }
        }
    }

    override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val q = URLEncoder.encode(query, "UTF-8")
            when (config.type) {
                HomeServerType.JELLYFIN, HomeServerType.EMBY -> {
                    val url = "$cleanBase/Users/${config.userId}/Items?SearchTerm=$q&Recursive=true&IncludeItemTypes=Movie,Series&Fields=PrimaryImageAspectRatio,Overview&Limit=30"
                    val root = fetchJsonObject(url)
                    parseJellyfinItems(root["Items"] as? JsonArray)
                }
                HomeServerType.PLEX -> {
                    val url = "$cleanBase/hubs/search?query=$q&X-Plex-Token=${config.accessToken}"
                    val root = fetchJsonObject(url)
                    val hubs = ((root["MediaContainer"] as? JsonObject)?.get("Hub") as? JsonArray).orEmpty()
                    hubs.flatMap { hub ->
                        val hObj = hub as? JsonObject ?: return@flatMap emptyList()
                        parsePlexItems(hObj["Metadata"] as? JsonArray)
                    }
                }
                HomeServerType.WEBDAV, HomeServerType.KOMGA_KAVITA -> {
                    fetchWebDavOrKomgaCatalog().flatMap { it.items }
                        .filter { it.title.contains(query, ignoreCase = true) }
                }
            }
        }
    }

    override suspend fun load(url: String): Result<MediaDetails> = withContext(Dispatchers.IO) {
        runCatching {
            when (config.type) {
                HomeServerType.JELLYFIN, HomeServerType.EMBY -> loadJellyfinDetails(url)
                HomeServerType.PLEX -> loadPlexDetails(url)
                HomeServerType.WEBDAV, HomeServerType.KOMGA_KAVITA -> {
                    val title = url.substringAfterLast('/').substringBeforeLast('.')
                    MediaDetails(
                        id = "$providerId:${url.hashCode()}",
                        providerId = providerId,
                        providerName = name,
                        title = title,
                        url = url,
                        type = MediaType.MOVIE,
                        playDataUrl = url
                    )
                }
            }
        }
    }

    override suspend fun getLinks(data: String): Result<ResolvedLinks> = withContext(Dispatchers.IO) {
        runCatching {
            when (config.type) {
                HomeServerType.JELLYFIN, HomeServerType.EMBY -> resolveJellyfinStreams(data)
                HomeServerType.PLEX -> resolvePlexStreams(data)
                HomeServerType.WEBDAV, HomeServerType.KOMGA_KAVITA -> {
                    val headers = if (config.username.isNotBlank()) {
                        mapOf("Authorization" to Credentials.basic(config.username, config.accessToken))
                    } else emptyMap()
                    ResolvedLinks(
                        streams = listOf(
                            StreamSource(
                                id = "$providerId:direct:${data.hashCode()}",
                                providerId = providerId,
                                providerName = name,
                                extractorName = config.type.displayName,
                                url = data,
                                qualityLabel = "Direct Stream",
                                qualityScore = 1080,
                                format = if (data.endsWith(".m3u8", true)) StreamFormat.HLS else StreamFormat.MP4,
                                headers = headers
                            )
                        )
                    )
                }
            }
        }
    }

    suspend fun reportPlaybackProgress(itemId: String, positionMs: Long, isPaused: Boolean) {
        if (!config.syncWatchProgress) return
        if (config.type != HomeServerType.JELLYFIN && config.type != HomeServerType.EMBY) return
        withContext(Dispatchers.IO) {
            runCatching {
                val ticks = positionMs * 10_000L
                val payload = """{"ItemId":"$itemId","PositionTicks":$ticks,"IsPaused":$isPaused}"""
                val req = Request.Builder()
                    .url("$cleanBase/Sessions/Playing/Progress")
                    .headers(buildAuthHeaders())
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                okHttpClient.newCall(req).execute().close()
            }
        }
    }

    private fun fetchJellyfinEmbyCatalog(): List<CatalogRow> {
        val enabledLibs = config.libraries.filter { it.isEnabled }
        val rows = mutableListOf<CatalogRow>()

        // Continue Watching (Resume)
        runCatching {
            val resumeUrl = "$cleanBase/Users/${config.userId}/Items/Resume?Limit=18&Fields=PrimaryImageAspectRatio,Overview"
            val resumeItems = parseJellyfinItems(fetchJsonObject(resumeUrl)["Items"] as? JsonArray)
            if (resumeItems.isNotEmpty()) {
                rows.add(CatalogRow("$providerId:resume", providerId, name, "${config.name} · Continue Watching", resumeItems))
            }
        }

        // Per-library Latest rows
        enabledLibs.forEach { lib ->
            runCatching {
                val url = "$cleanBase/Users/${config.userId}/Items/Latest?ParentId=${lib.id}&Limit=24&Fields=PrimaryImageAspectRatio,Overview"
                val arr = fetchJsonArray(url)
                val items = parseJellyfinItems(arr)
                if (items.isNotEmpty()) {
                    rows.add(CatalogRow("$providerId:${lib.id}", providerId, name, "${config.name} · ${lib.name}", items))
                }
            }
        }
        return rows
    }

    private fun loadJellyfinDetails(itemId: String): MediaDetails {
        val obj = fetchJsonObject("$cleanBase/Users/${config.userId}/Items/$itemId")
        val typeStr = obj.str("Type").orEmpty()
        val isSeries = typeStr.equals("Series", ignoreCase = true)
        val episodes = if (isSeries) {
            val epRoot = fetchJsonObject("$cleanBase/Shows/$itemId/Episodes?UserId=${config.userId}&Fields=Overview")
            (epRoot["Items"] as? JsonArray).orEmpty().mapNotNull { el ->
                val ep = el as? JsonObject ?: return@mapNotNull null
                val epId = ep.str("Id") ?: return@mapNotNull null
                Episode(
                    id = "$providerId:ep:$epId",
                    name = ep.str("Name") ?: "Episode",
                    season = ep.int("ParentIndexNumber") ?: 1,
                    episodeNumber = ep.int("IndexNumber") ?: 1,
                    dataUrl = epId,
                    posterUrl = "$cleanBase/Items/$epId/Images/Primary?maxWidth=640&api_key=${config.accessToken}",
                    description = ep.str("Overview")
                )
            }
        } else emptyList()

        return MediaDetails(
            id = "$providerId:$itemId",
            providerId = providerId,
            providerName = name,
            title = obj.str("Name") ?: "Untitled",
            url = itemId,
            type = if (isSeries) MediaType.TV_SERIES else MediaType.MOVIE,
            plot = obj.str("Overview"),
            posterUrl = "$cleanBase/Items/$itemId/Images/Primary?maxWidth=600&api_key=${config.accessToken}",
            backdropUrl = "$cleanBase/Items/$itemId/Images/Backdrop/0?maxWidth=1920&api_key=${config.accessToken}",
            year = obj.int("ProductionYear"),
            rating = obj.dbl("CommunityRating"),
            episodes = episodes,
            playDataUrl = if (isSeries) episodes.firstOrNull()?.dataUrl else itemId
        )
    }

    private fun resolveJellyfinStreams(itemId: String): ResolvedLinks {
        val authHeaders = buildAuthHeadersMap()
        val maxBitrate = config.maxBitrateMbps * 1_000_000
        val streams = mutableListOf<StreamSource>()

        if (config.preferDirectPlay) {
            streams.add(
                StreamSource(
                    id = "$providerId:direct:$itemId",
                    providerId = providerId,
                    providerName = name,
                    extractorName = "${config.type.displayName} Direct Play",
                    url = "$cleanBase/Videos/$itemId/stream?static=true&api_key=${config.accessToken}",
                    qualityLabel = "Original · Direct Play",
                    qualityScore = 2160,
                    format = StreamFormat.MP4,
                    headers = authHeaders
                )
            )
        }
        streams.add(
            StreamSource(
                id = "$providerId:hls:$itemId",
                providerId = providerId,
                providerName = name,
                extractorName = "${config.type.displayName} HLS Transcode",
                url = "$cleanBase/Videos/$itemId/master.m3u8?MediaSourceId=$itemId&DeviceId=${config.deviceId}&VideoBitrate=$maxBitrate&api_key=${config.accessToken}",
                qualityLabel = "HLS · Up to ${config.maxBitrateMbps} Mbps",
                qualityScore = 1080,
                format = StreamFormat.HLS,
                headers = authHeaders
            )
        )
        return ResolvedLinks(streams = streams)
    }

    private fun fetchPlexCatalog(): List<CatalogRow> {
        val rows = mutableListOf<CatalogRow>()
        config.libraries.filter { it.isEnabled }.forEach { lib ->
            runCatching {
                val root = fetchJsonObject("$cleanBase/library/sections/${lib.id}/recentlyAdded?X-Plex-Container-Size=24")
                val items = parsePlexItems((root["MediaContainer"] as? JsonObject)?.get("Metadata") as? JsonArray)
                if (items.isNotEmpty()) {
                    rows.add(CatalogRow("$providerId:${lib.id}", providerId, name, "${config.name} · ${lib.name}", items))
                }
            }
        }
        return rows
    }

    private fun loadPlexDetails(ratingKey: String): MediaDetails {
        val root = fetchJsonObject("$cleanBase/library/metadata/$ratingKey")
        val meta = ((root["MediaContainer"] as? JsonObject)?.get("Metadata") as? JsonArray)
            ?.firstOrNull() as? JsonObject
        val typeStr = meta?.str("type").orEmpty()
        val isShow = typeStr.equals("show", ignoreCase = true)
        val episodes = if (isShow) {
            val epRoot = fetchJsonObject("$cleanBase/library/metadata/$ratingKey/allLeaves")
            ((epRoot["MediaContainer"] as? JsonObject)?.get("Metadata") as? JsonArray).orEmpty().mapNotNull { el ->
                val ep = el as? JsonObject ?: return@mapNotNull null
                val epKey = ep.str("ratingKey") ?: return@mapNotNull null
                val partKey = (((ep["Media"] as? JsonArray)?.firstOrNull() as? JsonObject)
                    ?.get("Part") as? JsonArray)?.firstOrNull()?.jsonObject?.str("key")
                Episode(
                    id = "$providerId:ep:$epKey",
                    name = ep.str("title") ?: "Episode",
                    season = ep.int("parentIndex") ?: 1,
                    episodeNumber = ep.int("index") ?: 1,
                    dataUrl = partKey ?: epKey,
                    description = ep.str("summary")
                )
            }
        } else emptyList()

        val directPartKey = (((meta?.get("Media") as? JsonArray)?.firstOrNull() as? JsonObject)
            ?.get("Part") as? JsonArray)?.firstOrNull()?.jsonObject?.str("key")

        val thumb = meta?.str("thumb")?.let { "$cleanBase$it?X-Plex-Token=${config.accessToken}" }
        val art = meta?.str("art")?.let { "$cleanBase$it?X-Plex-Token=${config.accessToken}" }
        return MediaDetails(
            id = "$providerId:$ratingKey",
            providerId = providerId,
            providerName = name,
            title = meta?.str("title") ?: "Untitled",
            url = ratingKey,
            type = if (isShow) MediaType.TV_SERIES else MediaType.MOVIE,
            plot = meta?.str("summary"),
            posterUrl = thumb,
            backdropUrl = art,
            year = meta?.int("year"),
            rating = meta?.dbl("rating"),
            episodes = episodes,
            playDataUrl = directPartKey ?: episodes.firstOrNull()?.dataUrl
        )
    }

    private fun resolvePlexStreams(partKeyOrRatingKey: String): ResolvedLinks {
        val streamUrl = if (partKeyOrRatingKey.startsWith("/")) {
            "$cleanBase$partKeyOrRatingKey?X-Plex-Token=${config.accessToken}"
        } else {
            "$cleanBase/video/:/transcode/universal/start.m3u8?path=/library/metadata/$partKeyOrRatingKey&X-Plex-Token=${config.accessToken}"
        }
        return ResolvedLinks(
            streams = listOf(
                StreamSource(
                    id = "$providerId:plex:${partKeyOrRatingKey.hashCode()}",
                    providerId = providerId,
                    providerName = name,
                    extractorName = "Plex Server",
                    url = streamUrl,
                    qualityLabel = if (partKeyOrRatingKey.startsWith("/")) "Direct Play" else "Plex HLS",
                    qualityScore = 1080,
                    format = if (streamUrl.contains(".m3u8")) StreamFormat.HLS else StreamFormat.MP4,
                    headers = mapOf("X-Plex-Token" to config.accessToken)
                )
            )
        )
    }

    private fun fetchWebDavOrKomgaCatalog(): List<CatalogRow> {
        val items = mutableListOf<MediaSummary>()
        val req = Request.Builder()
            .url(cleanBase)
            .apply {
                if (config.username.isNotBlank()) {
                    header("Authorization", Credentials.basic(config.username, config.accessToken))
                }
            }
            .get()
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            val videoRegex = Regex("""href=["']([^"']+\.(?:mp4|mkv|webm|m3u8))["']""", RegexOption.IGNORE_CASE)
            videoRegex.findAll(body).forEach { m ->
                val href = m.groupValues[1]
                val full = if (href.startsWith("http")) href else "$cleanBase/${href.trimStart('/')}"
                val title = href.substringAfterLast('/').substringBeforeLast('.')
                items.add(
                    MediaSummary(
                        id = "$providerId:${full.hashCode()}",
                        providerId = providerId,
                        providerName = name,
                        title = title,
                        url = full,
                        type = MediaType.MOVIE
                    )
                )
            }
        }
        return if (items.isEmpty()) emptyList() else listOf(
            CatalogRow("$providerId:files", providerId, name, "${config.name} · Media Files", items)
        )
    }

    private fun parseJellyfinItems(arr: JsonArray?): List<MediaSummary> {
        if (arr == null) return emptyList()
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj.str("Id") ?: return@mapNotNull null
            val typeStr = obj.str("Type").orEmpty()
            MediaSummary(
                id = "$providerId:$id",
                providerId = providerId,
                providerName = name,
                title = obj.str("Name") ?: return@mapNotNull null,
                url = id,
                type = if (typeStr.equals("Series", true)) MediaType.TV_SERIES else MediaType.MOVIE,
                posterUrl = "$cleanBase/Items/$id/Images/Primary?maxWidth=500&api_key=${config.accessToken}",
                backdropUrl = "$cleanBase/Items/$id/Images/Backdrop/0?maxWidth=1280&api_key=${config.accessToken}",
                year = obj.int("ProductionYear"),
                rating = obj.dbl("CommunityRating")
            )
        }
    }

    private fun parsePlexItems(arr: JsonArray?): List<MediaSummary> {
        if (arr == null) return emptyList()
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val key = obj.str("ratingKey") ?: return@mapNotNull null
            val typeStr = obj.str("type").orEmpty()
            MediaSummary(
                id = "$providerId:$key",
                providerId = providerId,
                providerName = name,
                title = obj.str("title") ?: return@mapNotNull null,
                url = key,
                type = if (typeStr.equals("show", true)) MediaType.TV_SERIES else MediaType.MOVIE,
                posterUrl = obj.str("thumb")?.let { "$cleanBase$it?X-Plex-Token=${config.accessToken}" },
                year = obj.int("year"),
                rating = obj.dbl("rating")
            )
        }
    }

    private fun fetchJsonObject(url: String): JsonObject {
        val req = Request.Builder().url(url).headers(buildAuthHeaders()).get().build()
        return okHttpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            json.parseToJsonElement(body).jsonObject
        }
    }

    private fun fetchJsonArray(url: String): JsonArray {
        val req = Request.Builder().url(url).headers(buildAuthHeaders()).get().build()
        return okHttpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            json.parseToJsonElement(body).jsonArray
        }
    }

    private fun buildAuthHeadersMap(): Map<String, String> = when (config.type) {
        HomeServerType.JELLYFIN, HomeServerType.EMBY -> mapOf(
            "Accept" to "application/json",
            "X-Emby-Token" to config.accessToken,
            "Authorization" to """MediaBrowser Client="Kestrel", Device="Android", DeviceId="${config.deviceId}", Version="1.0", Token="${config.accessToken}""""
        )
        HomeServerType.PLEX -> mapOf(
            "Accept" to "application/json",
            "X-Plex-Token" to config.accessToken,
            "X-Plex-Client-Identifier" to config.deviceId
        )
        else -> mapOf("Accept" to "application/json")
    }

    private fun buildAuthHeaders() = okhttp3.Headers.Builder().apply {
        buildAuthHeadersMap().forEach { (k, v) -> add(k, v) }
    }.build()

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.dbl(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
}
