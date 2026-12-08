// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.remote

import com.kestrel.feature.music.model.MusicCardItem
import com.kestrel.feature.music.model.MusicCollectionDetail
import com.kestrel.feature.music.model.MusicItemType
import com.kestrel.feature.music.model.MusicMoodChip
import com.kestrel.feature.music.model.MusicSearchFilter
import com.kestrel.feature.music.model.MusicShelf
import com.kestrel.feature.music.model.MusicTrack
import com.kestrel.feature.music.model.ResolvedMusicStreams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class MusicHomeResponse(
    val chips: List<MusicMoodChip> = emptyList(),
    val shelves: List<MusicShelf> = emptyList(),
    val continuationToken: String? = null
)

data class MusicUpNextResult(
    val queue: List<MusicTrack> = emptyList(),
    val relatedItems: List<MusicCardItem> = emptyList(),
    val playlistTitle: String = "",
    val artistSummary: String = ""
)

@Singleton
class YouTubeMusicClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    private data class InnerClientConfig(
        val clientName: String,
        val clientVersion: String,
        val clientId: String,
        val userAgent: String,
        val osName: String? = null,
        val osVersion: String? = null,
        val deviceMake: String? = null,
        val deviceModel: String? = null,
        val androidSdkVersion: String? = null,
        val apiHost: String = YOUTUBE_MUSIC_API,
        val origin: String = YOUTUBE_MUSIC_ORIGIN
    )

    @Volatile
    private var cachedVisitorData: String? = null

    private val webRemixClient = InnerClientConfig(
        clientName = "WEB_REMIX",
        clientVersion = "1.20260213.01.00",
        clientId = "67",
        userAgent = USER_AGENT_WEB,
        apiHost = YOUTUBE_MUSIC_API,
        origin = YOUTUBE_MUSIC_ORIGIN
    )

    private val streamClients = listOf(
        InnerClientConfig(
            clientName = "VISIONOS",
            clientVersion = "0.1",
            clientId = "101",
            userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15",
            osName = "visionOS",
            osVersion = "1.3.21O771",
            deviceMake = "Apple",
            deviceModel = "RealityDevice14,1",
            apiHost = YOUTUBE_MAIN_API,
            origin = YOUTUBE_MAIN_ORIGIN
        ),
        InnerClientConfig(
            clientName = "ANDROID_VR",
            clientVersion = "1.65.10",
            clientId = "28",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            osName = "Android",
            osVersion = "12L",
            deviceMake = "Oculus",
            deviceModel = "Quest 3",
            androidSdkVersion = "32",
            apiHost = YOUTUBE_MAIN_API,
            origin = YOUTUBE_MAIN_ORIGIN
        ),
        InnerClientConfig(
            clientName = "ANDROID_VR",
            clientVersion = "1.43.32",
            clientId = "28",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.43.32 (Linux; U; Android 12; en_US; Quest 3; Build/SQ3A.220605.009.A1; Cronet/107.0.5284.2)",
            osName = "Android",
            osVersion = "12",
            deviceMake = "Oculus",
            deviceModel = "Quest 3",
            androidSdkVersion = "32",
            apiHost = YOUTUBE_MAIN_API,
            origin = YOUTUBE_MAIN_ORIGIN
        ),
        InnerClientConfig(
            clientName = "IOS",
            clientVersion = "21.03.3",
            clientId = "5",
            userAgent = "com.google.ios.youtube/21.03.3 (iPad7,6; U; CPU iPadOS 17_7_10 like Mac OS X; en-US)",
            osName = "iPadOS",
            osVersion = "17.7.10.21H450",
            deviceMake = "Apple",
            deviceModel = "iPad7,6",
            apiHost = YOUTUBE_MAIN_API,
            origin = YOUTUBE_MAIN_ORIGIN
        ),
        InnerClientConfig(
            clientName = "IOS",
            clientVersion = "21.03.1",
            clientId = "5",
            userAgent = "com.google.ios.youtube/21.03.1 (iPhone16,2; U; CPU iOS 18_2 like Mac OS X;)",
            osVersion = "18.2.22C152",
            apiHost = YOUTUBE_MAIN_API,
            origin = YOUTUBE_MAIN_ORIGIN
        ),
        InnerClientConfig(
            clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
            clientVersion = "2.0",
            clientId = "85",
            userAgent = "Mozilla/5.0 (PlayStation; PlayStation 4/12.02) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/15.4 Safari/605.1.15",
            apiHost = YOUTUBE_MAIN_API,
            origin = YOUTUBE_MAIN_ORIGIN
        ),
        InnerClientConfig(
            clientName = "ANDROID",
            clientVersion = "21.03.38",
            clientId = "3",
            userAgent = "com.google.android.youtube/21.03.38 (Linux; U; Android 14) gzip",
            apiHost = YOUTUBE_MAIN_API,
            origin = YOUTUBE_MAIN_ORIGIN
        )
    )

    suspend fun fetchHome(
        browseId: String = "FEmusic_home",
        params: String? = null
    ): Result<MusicHomeResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                putContext(webRemixClient)
                put("browseId", browseId)
                if (!params.isNullOrBlank()) {
                    put("params", params)
                }
            }
            val root = postInnerTube(webRemixClient, "browse", payload)
            val sectionList = root.obj("contents")?.obj("singleColumnBrowseResultsRenderer")
                ?.arr("tabs")?.firstOrNull()?.objOrNull()
                ?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer")
            val chips = parseHomeChips(root)
            val shelves = parseBrowseShelves(root)
            val continuation = extractContinuationToken(sectionList)
            MusicHomeResponse(
                chips = chips,
                shelves = shelves,
                continuationToken = continuation
            )
        }
    }

    suspend fun fetchHomeContinuation(
        continuationToken: String
    ): Result<MusicHomeResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                putContext(webRemixClient)
                put("continuation", continuationToken)
            }
            val root = postInnerTube(webRemixClient, "browse", payload)
            val sectionList = root.obj("continuationContents")?.obj("sectionListContinuation")
                ?: root.obj("contents")?.obj("singleColumnBrowseResultsRenderer")
                    ?.arr("tabs")?.firstOrNull()?.objOrNull()
                    ?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer")
            val shelves = parseSectionListShelves(sectionList)
            val nextToken = extractContinuationToken(sectionList)
            MusicHomeResponse(
                chips = emptyList(),
                shelves = shelves,
                continuationToken = nextToken
            )
        }
    }

    suspend fun search(
        query: String,
        filter: MusicSearchFilter = MusicSearchFilter.ALL
    ): Result<List<MusicShelf>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanQuery = query.trim()
            if (cleanQuery.isEmpty()) return@runCatching emptyList()
            val payload = buildJsonObject {
                putContext(webRemixClient)
                put("query", cleanQuery)
                filter.innerTubeParams?.let { put("params", it) }
            }
            val root = postInnerTube(webRemixClient, "search", payload)
            val primaryShelves = parseSearchShelves(root, filter).toMutableList()
            val totalItems = primaryShelves.sumOf { it.items.size }
            if (filter == MusicSearchFilter.ALL && (primaryShelves.size < 2 || totalItems < 5)) {
                runCatching {
                    val songPayload = buildJsonObject {
                        putContext(webRemixClient)
                        put("query", cleanQuery)
                        MusicSearchFilter.SONGS.innerTubeParams?.let { put("params", it) }
                    }
                    val songRoot = postInnerTube(webRemixClient, "search", songPayload)
                    val extraShelves = parseSearchShelves(songRoot, MusicSearchFilter.SONGS)
                    extraShelves.forEach { extra ->
                        if (primaryShelves.none { it.title.equals(extra.title, ignoreCase = true) }) {
                            primaryShelves.add(extra)
                        }
                    }
                }
            }
            primaryShelves
        }
    }

    suspend fun fetchCollection(
        browseId: String,
        params: String? = null
    ): Result<MusicCollectionDetail> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                putContext(webRemixClient)
                put("browseId", browseId)
                if (!params.isNullOrBlank()) {
                    put("params", params)
                }
            }
            val root = postInnerTube(webRemixClient, "browse", payload)
            parseCollectionDetail(browseId, root)
        }
    }

    suspend fun fetchUpNextAndRelated(
        videoId: String,
        playlistId: String? = null
    ): Result<MusicUpNextResult> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                putContext(webRemixClient)
                put("videoId", videoId)
                if (!playlistId.isNullOrBlank()) {
                    put("playlistId", playlistId)
                }
                put("isAudioOnly", true)
            }
            val root = postInnerTube(webRemixClient, "next", payload)
            val watchNextRenderer = root.obj("contents")
                ?.obj("singleColumnMusicWatchNextResultsRenderer")
                ?.obj("tabbedRenderer")
                ?.obj("watchNextTabbedResultsRenderer")
            val tabs = watchNextRenderer?.arr("tabs").orEmpty()

            val queueTracks = mutableListOf<MusicTrack>()
            var playlistTitle = ""
            var relatedBrowseId: String? = null

            tabs.forEach { tabEl ->
                val tabObj = tabEl.objOrNull()?.obj("tabRenderer") ?: return@forEach
                val panel = tabObj.obj("content")?.obj("musicQueueRenderer")?.obj("content")?.obj("playlistPanelRenderer")
                if (panel != null) {
                    playlistTitle = panel.obj("title")?.let(::extractRunsText).orEmpty()
                    panel.arr("contents").orEmpty().forEach { itemEl ->
                        val pvr = itemEl.objOrNull()?.obj("playlistPanelVideoRenderer") ?: return@forEach
                        parsePlaylistPanelTrack(pvr)?.let(queueTracks::add)
                    }
                }
                val endpoint = tabObj.obj("endpoint")?.obj("browseEndpoint")
                val epId = endpoint?.str("browseId")
                val tabTitle = tabObj.str("title").orEmpty()
                if (!epId.isNullOrBlank() && (tabTitle.contains("Related", true) || epId.startsWith("MPTR"))) {
                    relatedBrowseId = epId
                }
            }

            val relatedItems = mutableListOf<MusicCardItem>()
            var artistSummary = ""
            if (!relatedBrowseId.isNullOrBlank()) {
                runCatching {
                    val relPayload = buildJsonObject {
                        putContext(webRemixClient)
                        put("browseId", relatedBrowseId!!)
                    }
                    val relRoot = postInnerTube(webRemixClient, "browse", relPayload)
                    val relShelves = parseBrowseShelves(relRoot)
                    relShelves.forEach { shelf ->
                        if (relatedItems.size < 16) {
                            relatedItems.addAll(shelf.items)
                        }
                    }
                    artistSummary = findFirstDescriptionText(relRoot).orEmpty()
                }
            }

            if (relatedItems.isEmpty() && queueTracks.size > 1) {
                relatedItems.addAll(
                    queueTracks
                        .filter { it.videoId != videoId }
                        .take(12)
                        .map { t ->
                            MusicCardItem(
                                id = t.videoId,
                                title = t.title,
                                subtitle = t.displaySubtitle,
                                thumbnailUrl = t.thumbnailUrl,
                                type = MusicItemType.VIDEO,
                                videoId = t.videoId,
                                artistId = t.artistId,
                                durationSeconds = t.durationSeconds
                            )
                        }
                )
            }

            MusicUpNextResult(
                queue = queueTracks.distinctBy { it.videoId },
                relatedItems = relatedItems.distinctBy { it.id },
                playlistTitle = playlistTitle,
                artistSummary = artistSummary
            )
        }
    }

    suspend fun resolveStreams(videoId: String): Result<ResolvedMusicStreams> = withContext(Dispatchers.IO) {
        runCatching {
            if (cachedVisitorData.isNullOrBlank()) {
                runCatching { fetchVisitorData() }
            }

            var bestResult: ResolvedMusicStreams? = null
            var lastFailure: String? = null

            for (client in streamClients) {
                val attempt = runCatching {
                    val payload = buildJsonObject {
                        putContext(client)
                        put("videoId", videoId)
                        put("contentCheckOk", true)
                        put("racyCheckOk", true)
                    }
                    val root = postInnerTube(client, "player", payload)
                    val playability = root.obj("playabilityStatus")?.str("status")
                    if (playability != null && playability != "OK") {
                        lastFailure = root.obj("playabilityStatus")?.str("reason") ?: playability
                        return@runCatching null
                    }
                    parsePlayerStreams(videoId, client, root)
                }.getOrNull()

                if (attempt != null && !attempt.audioUrl.isNullOrBlank()) {
                    // Prefer candidates that have BOTH audio and direct/HLS video URL if available,
                    // otherwise keep the first valid audio stream and finish immediately when video is also present.
                    val betterBitrate = attempt.audioBitrateKbps > (bestResult?.audioBitrateKbps ?: 0)
                    val gainsVideo = (!attempt.videoUrl.isNullOrBlank() || !attempt.adaptiveVideoUrl.isNullOrBlank()) &&
                        (bestResult?.videoUrl.isNullOrBlank() && bestResult?.adaptiveVideoUrl.isNullOrBlank())
                    if (bestResult == null || gainsVideo || (betterBitrate && (!attempt.videoUrl.isNullOrBlank() || !attempt.adaptiveVideoUrl.isNullOrBlank()))) {
                        bestResult = attempt
                    }
                    val hasHiResAndVideo = attempt.audioBitrateKbps >= 160 &&
                        (!attempt.videoUrl.isNullOrBlank() || !attempt.adaptiveVideoUrl.isNullOrBlank())
                    if (hasHiResAndVideo) {
                        return@runCatching attempt
                    }
                }
            }

            if (bestResult != null) {
                return@runCatching bestResult
            }

            // Emergency Piped API fallback (as used in Echo-Music YTPlayerUtils)
            val piped = resolveViaPiped(videoId)
            if (piped != null) {
                return@runCatching piped
            }

            error(lastFailure ?: "Unable to resolve playable audio stream for $videoId")
        }
    }

    private fun resolveViaPiped(videoId: String): ResolvedMusicStreams? = runCatching {
        val req = Request.Builder()
            .url("https://pipedapi.kavin.rocks/streams/$videoId")
            .header("User-Agent", USER_AGENT_WEB)
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            val obj = json.parseToJsonElement(body).jsonObject
            val audioStreams = obj.arr("audioStreams").orEmpty()
            var bestAudioUrl: String? = null
            var bestAudioMime: String? = null
            var bestAudioBitrate = -1
            audioStreams.forEach { el ->
                val o = el.objOrNull() ?: return@forEach
                val u = o.str("url") ?: return@forEach
                val br = o.int("bitrate") ?: 0
                if (br > bestAudioBitrate) {
                    bestAudioBitrate = br
                    bestAudioUrl = u
                    bestAudioMime = o.str("mimeType")
                }
            }
            val videoStreams = obj.arr("videoStreams").orEmpty()
            var bestVideoUrl: String? = null
            var bestVideoQuality: String? = null
            var bestHeight = -1
            videoStreams.forEach { el ->
                val o = el.objOrNull() ?: return@forEach
                val videoOnly = o.bool("videoOnly") ?: true
                val u = o.str("url") ?: return@forEach
                val h = o.int("height") ?: 0
                if (!videoOnly && h in 360..1080 && h > bestHeight) {
                    bestHeight = h
                    bestVideoUrl = u
                    bestVideoQuality = o.str("quality")
                }
            }
            val hls = obj.str("hls")
            if (bestVideoUrl == null && !hls.isNullOrBlank()) {
                bestVideoUrl = hls
                bestVideoQuality = "HD"
            }
            if (bestAudioUrl.isNullOrBlank() && bestVideoUrl.isNullOrBlank()) return null
            ResolvedMusicStreams(
                videoId = videoId,
                audioUrl = bestAudioUrl ?: bestVideoUrl,
                audioMimeType = bestAudioMime ?: "audio/mp4",
                audioBitrateKbps = (bestAudioBitrate / 1000).coerceAtLeast(128),
                videoUrl = bestVideoUrl,
                videoQualityLabel = bestVideoQuality,
                durationSeconds = obj.int("duration") ?: 0,
                title = obj.str("title"),
                author = obj.str("uploader"),
                thumbnailUrl = obj.str("thumbnailUrl")
            )
        }
    }.getOrNull()

    private fun parsePlayerStreams(
        videoId: String,
        client: InnerClientConfig,
        root: JsonObject
    ): ResolvedMusicStreams? {
        val streaming = root.obj("streamingData") ?: return null
        val videoDetails = root.obj("videoDetails")

        var bestAudioUrl: String? = null
        var bestAudioMime: String? = null
        var bestAudioCodec = "AAC"
        var bestAudioScore = -1
        var bestAudioKbps = 0
        var bestSampleRate = 48_000
        var bestChannels = 2

        var bestVideoUrl: String? = null
        var bestAdaptiveVideoUrl: String? = null
        var bestVideoQuality: String? = null
        var bestMuxedHeight = -1
        var bestAdaptiveHeight = -1

        val formats = streaming.arr("formats").orEmpty()
        val adaptive = streaming.arr("adaptiveFormats").orEmpty()

        // Muxed formats (video+audio) work for instant playback fallback
        formats.forEach { el ->
            val f = el.objOrNull() ?: return@forEach
            val url = f.str("url") ?: return@forEach
            val height = f.int("height") ?: 0
            val mime = f.str("mimeType").orEmpty()
            if (mime.startsWith("video/") && height in 240..1080 && height > bestMuxedHeight) {
                bestMuxedHeight = height
                bestVideoUrl = url
                bestVideoQuality = f.str("qualityLabel") ?: "${height}p"
            }
        }

        val hlsManifestUrl = streaming.str("hlsManifestUrl")
        if (bestVideoUrl == null && !hlsManifestUrl.isNullOrBlank()) {
            bestVideoUrl = hlsManifestUrl
            bestVideoQuality = "HD"
        }

        // True Hi-Res audio scoring: rank by highest real bitrate + sample rate + itag tier (256kbps Opus/AAC first!)
        adaptive.forEach { el ->
            val f = el.objOrNull() ?: return@forEach
            val url = f.str("url") ?: return@forEach
            val mime = f.str("mimeType").orEmpty()
            if (mime.startsWith("video/")) {
                val height = f.int("height") ?: 0
                val isMp4 = mime.contains("mp4", ignoreCase = true)
                val effectiveHeight = if (isMp4) height + 1 else height
                if (height in 360..1080 && effectiveHeight > bestAdaptiveHeight) {
                    bestAdaptiveHeight = effectiveHeight
                    bestAdaptiveVideoUrl = url
                    if (height > bestMuxedHeight) {
                        bestVideoQuality = f.str("qualityLabel") ?: "${height}p"
                    }
                }
                return@forEach
            }
            if (!mime.startsWith("audio/")) return@forEach
            val bitrate = f.int("bitrate") ?: 0
            val itag = f.int("itag") ?: 0
            val sampleRate = f.str("audioSampleRate")?.toIntOrNull() ?: 48_000
            val channels = f.int("audioChannels") ?: 2
            val isOpus = mime.contains("opus", ignoreCase = true) || mime.contains("webm", ignoreCase = true)
            val isAac = mime.contains("mp4", ignoreCase = true) || mime.contains("mp4a", ignoreCase = true)
            val tierBonus = when (itag) {
                774, 141, 258 -> 50_000 // 256kbps Opus / AAC Hi-Res tier
                251 -> 30_000           // 160kbps Opus VBR
                140 -> 20_000           // 128kbps AAC-LC
                else -> if (isOpus || isAac) 10_000 else 0
            }
            val score = bitrate + tierBonus + (sampleRate / 100)
            if (score > bestAudioScore) {
                bestAudioScore = score
                bestAudioUrl = url
                bestAudioMime = mime.substringBefore(";").trim()
                bestAudioCodec = if (isOpus) "OPUS Hi-Res" else if (isAac) "AAC-LC" else "Audio"
                bestAudioKbps = (bitrate / 1000).coerceAtLeast(128)
                bestSampleRate = sampleRate
                bestChannels = channels
            }
        }

        if (bestAudioUrl == null && !bestVideoUrl.isNullOrBlank()) {
            bestAudioUrl = bestVideoUrl
            bestAudioMime = "audio/mp4"
            bestAudioCodec = "AAC"
            bestAudioKbps = 128
        }

        if (bestAudioUrl.isNullOrBlank()) return null

        val thumbs = videoDetails?.obj("thumbnail")?.arr("thumbnails").orEmpty()
        val bestThumb = thumbs.lastOrNull()?.objOrNull()?.str("url")

        return ResolvedMusicStreams(
            videoId = videoId,
            audioUrl = bestAudioUrl,
            audioMimeType = bestAudioMime ?: "audio/mp4",
            audioCodec = bestAudioCodec,
            audioBitrateKbps = bestAudioKbps,
            audioSampleRateHz = bestSampleRate,
            audioChannels = bestChannels,
            videoUrl = bestVideoUrl ?: bestAdaptiveVideoUrl,
            adaptiveVideoUrl = bestAdaptiveVideoUrl,
            videoQualityLabel = bestVideoQuality,
            requestHeaders = mapOf(
                "User-Agent" to client.userAgent,
                "Origin" to client.origin,
                "Referer" to "${client.origin}/"
            ),
            durationSeconds = videoDetails?.str("lengthSeconds")?.toIntOrNull() ?: 0,
            title = videoDetails?.str("title"),
            author = videoDetails?.str("author"),
            thumbnailUrl = bestThumb
        )
    }

    private fun fetchVisitorData() {
        val payload = buildJsonObject {
            putContext(webRemixClient)
            put("browseId", "FEmusic_home")
        }
        val root = postInnerTube(webRemixClient, "browse", payload)
        val vd = root.obj("responseContext")?.str("visitorData")
        if (!vd.isNullOrBlank()) {
            cachedVisitorData = vd
        }
    }

    private fun postInnerTube(
        client: InnerClientConfig,
        endpoint: String,
        payload: JsonObject
    ): JsonObject {
        val reqBuilder = Request.Builder()
            .url("${client.apiHost}$endpoint?prettyPrint=false")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("User-Agent", client.userAgent)
            .header("X-Goog-Api-Format-Version", "1")
            .header("X-YouTube-Client-Name", client.clientId)
            .header("X-YouTube-Client-Version", client.clientVersion)
            .header("X-Origin", client.origin)
            .header("Referer", "${client.origin}/")
            .header("Accept", "application/json")
            .header("Accept-Language", acceptLanguageHeader())

        cachedVisitorData?.takeIf { it.isNotBlank() }?.let {
            reqBuilder.header("X-Goog-Visitor-Id", it)
        }

        okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("InnerTube $endpoint HTTP ${resp.code}")
            }
            val parsed = json.parseToJsonElement(raw).jsonObject
            val freshVisitor = parsed.obj("responseContext")?.str("visitorData")
            if (!freshVisitor.isNullOrBlank()) {
                cachedVisitorData = freshVisitor
            }
            return parsed
        }
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putContext(client: InnerClientConfig) {
        val locale = Locale.getDefault()
        val gl = locale.country.ifBlank { "US" }
        val hl = locale.language.ifBlank { "en" }
        putJsonObject("context") {
            putJsonObject("client") {
                put("clientName", client.clientName)
                put("clientVersion", client.clientVersion)
                client.osName?.let { put("osName", it) }
                client.osVersion?.let { put("osVersion", it) }
                client.deviceMake?.let { put("deviceMake", it) }
                client.deviceModel?.let { put("deviceModel", it) }
                client.androidSdkVersion?.let { put("androidSdkVersion", it) }
                put("gl", gl)
                put("hl", hl)
                cachedVisitorData?.let { put("visitorData", it) }
            }
            putJsonObject("user") {
                put("lockedSafetyMode", false)
            }
        }
    }

    private fun acceptLanguageHeader(): String {
        val locale = Locale.getDefault()
        val lang = locale.language.ifBlank { "en" }
        val country = locale.country.ifBlank { "US" }
        return "$lang-$country,$lang;q=0.9,en;q=0.8"
    }

    private fun parseHomeChips(root: JsonObject): List<MusicMoodChip> {
        val singleCol = root.obj("contents")?.obj("singleColumnBrowseResultsRenderer") ?: return emptyList()
        val tabContent = singleCol.arr("tabs")?.firstOrNull()?.objOrNull()
            ?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer") ?: return emptyList()
        val chips = tabContent.obj("header")?.obj("chipCloudRenderer")?.arr("chips").orEmpty()
        return chips.mapIndexedNotNull { idx, el ->
            val chipRenderer = el.objOrNull()?.obj("chipCloudChipRenderer") ?: return@mapIndexedNotNull null
            val title = chipRenderer.obj("text")?.let(::extractRunsText)?.takeIf { it.isNotBlank() }
                ?: return@mapIndexedNotNull null
            val ep = chipRenderer.obj("navigationEndpoint")?.obj("browseEndpoint")
            MusicMoodChip(
                id = "chip_${idx}_${title.lowercase(Locale.US)}",
                title = title,
                browseId = ep?.str("browseId") ?: "FEmusic_home",
                params = ep?.str("params")
            )
        }
    }

    private fun extractContinuationToken(sectionList: JsonObject?): String? {
        val conts = sectionList?.arr("continuations").orEmpty()
        for (el in conts) {
            val next = el.objOrNull()?.obj("nextContinuationData")?.str("continuation")
            if (!next.isNullOrBlank()) return next
        }
        return null
    }

    private fun parseBrowseShelves(root: JsonObject): List<MusicShelf> {
        val sectionList = root.obj("contents")?.obj("singleColumnBrowseResultsRenderer")
            ?.arr("tabs")?.firstOrNull()?.objOrNull()
            ?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer")
        return parseSectionListShelves(sectionList)
    }

    private fun parseSectionListShelves(sectionList: JsonObject?): List<MusicShelf> {
        if (sectionList == null) return emptyList()
        val result = mutableListOf<MusicShelf>()
        sectionList.arr("contents").orEmpty().forEachIndexed { index, secEl ->
            val sec = secEl.objOrNull() ?: return@forEachIndexed
            sec.obj("musicCarouselShelfRenderer")?.let { carousel ->
                parseCarouselShelf(carousel, index)?.let(result::add)
            }
            sec.obj("musicShelfRenderer")?.let { shelf ->
                parseListShelf(shelf, index)?.let(result::add)
            }
            sec.obj("gridRenderer")?.let { grid ->
                val gridItems = grid.arr("items").orEmpty().mapNotNull { g ->
                    g.objOrNull()?.obj("musicTwoRowItemRenderer")?.let(::parseTwoRowItem)
                }
                if (gridItems.isNotEmpty()) {
                    val gTitle = grid.obj("header")?.obj("gridHeaderRenderer")?.obj("title")?.let(::extractRunsText)
                        ?.ifBlank { "Explore More" } ?: "Explore More"
                    result.add(
                        MusicShelf(
                            id = "grid_${index}_${gTitle.hashCode()}",
                            title = gTitle,
                            items = gridItems.distinctBy { it.id }
                        )
                    )
                }
            }
        }
        return result
    }

    private fun parseCarouselShelf(carousel: JsonObject, index: Int): MusicShelf? {
        val header = carousel.obj("header")?.obj("musicCarouselShelfBasicHeaderRenderer")
        val title = header?.obj("title")?.let(::extractRunsText)?.takeIf { it.isNotBlank() } ?: return null
        val strapline = header.obj("strapline")?.let(::extractRunsText)
        val moreEp = header.obj("moreContentButton")?.obj("buttonRenderer")?.obj("navigationEndpoint")?.obj("browseEndpoint")

        val items = mutableListOf<MusicCardItem>()
        var hasResponsiveRows = false
        carousel.arr("contents").orEmpty().forEach { el ->
            val o = el.objOrNull() ?: return@forEach
            o.obj("musicTwoRowItemRenderer")?.let { twoRow ->
                parseTwoRowItem(twoRow)?.let(items::add)
            }
            o.obj("musicResponsiveListItemRenderer")?.let { row ->
                hasResponsiveRows = true
                parseResponsiveListItem(row)?.let(items::add)
            }
        }
        if (items.isEmpty()) return null

        val isSongMix = hasResponsiveRows ||
            title.contains("Quick picks", true) ||
            title.contains("mix", true) && items.all { it.type == MusicItemType.SONG || it.type == MusicItemType.VIDEO }

        return MusicShelf(
            id = "shelf_${index}_${title.hashCode()}",
            title = title,
            strapline = strapline,
            browseId = moreEp?.str("browseId"),
            params = moreEp?.str("params"),
            items = items.distinctBy { it.id },
            isTwoColumnCompactList = isSongMix
        )
    }

    private fun parseListShelf(shelf: JsonObject, index: Int): MusicShelf? {
        val title = shelf.obj("title")?.let(::extractRunsText)?.ifBlank { "Tracks" } ?: "Tracks"
        val items = shelf.arr("contents").orEmpty().mapNotNull { el ->
            el.objOrNull()?.obj("musicResponsiveListItemRenderer")?.let(::parseResponsiveListItem)
        }
        if (items.isEmpty()) return null
        return MusicShelf(
            id = "list_${index}_${title.hashCode()}",
            title = title,
            items = items.distinctBy { it.id },
            isTwoColumnCompactList = true
        )
    }

    private fun parseSearchShelves(root: JsonObject, filter: MusicSearchFilter): List<MusicShelf> {
        val rawSections = root.obj("contents")?.obj("tabbedSearchResultsRenderer")
            ?.arr("tabs")?.firstOrNull()?.objOrNull()
            ?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer")
            ?.arr("contents").orEmpty()

        // Flatten optional itemSectionRenderer wrappers that modern InnerTube search responses return
        val sections = buildList {
            rawSections.forEach { el ->
                val obj = el.objOrNull() ?: return@forEach
                val nested = obj.obj("itemSectionRenderer")?.arr("contents")
                if (nested != null) {
                    nested.forEach { add(it) }
                } else {
                    add(el)
                }
            }
        }

        val shelves = mutableListOf<MusicShelf>()
        sections.forEachIndexed { idx, el ->
            val obj = el.objOrNull() ?: return@forEachIndexed
            obj.obj("musicCardShelfRenderer")?.let { card ->
                val headerTitle = card.obj("header")?.obj("musicCardShelfHeaderBasicRenderer")
                    ?.obj("title")?.let(::extractRunsText) ?: "Top result"
                val title = card.obj("title")?.let(::extractRunsText).orEmpty()
                val subtitle = card.obj("subtitle")?.let(::extractRunsText).orEmpty()
                val thumb = extractThumbUrl(card.obj("thumbnail")?.obj("musicThumbnailRenderer"))

                val buttonEp = card.arr("buttons").orEmpty().firstNotNullOfOrNull { btn ->
                    val br = btn.objOrNull()?.obj("buttonRenderer")
                    br?.obj("command") ?: br?.obj("navigationEndpoint")
                }
                val overlayEp = card.obj("thumbnailOverlay")?.obj("musicItemThumbnailOverlayRenderer")
                    ?.obj("content")?.obj("musicPlayButtonRenderer")?.obj("playNavigationEndpoint")
                val ep = card.obj("title")?.arr("runs")?.firstOrNull()?.objOrNull()?.obj("navigationEndpoint")
                    ?: card.obj("onTap")
                    ?: overlayEp
                    ?: buttonEp
                val watch = ep?.obj("watchEndpoint")
                val browse = ep?.obj("browseEndpoint")
                val topItem = if (!watch?.str("videoId").isNullOrBlank() || !browse?.str("browseId").isNullOrBlank()) {
                    val vId = watch?.str("videoId")
                    val bId = browse?.str("browseId")
                    val type = inferTypeFromBrowseOrWatch(bId, vId, subtitle)
                    MusicCardItem(
                        id = vId ?: bId ?: "top_$idx",
                        title = title,
                        subtitle = subtitle,
                        thumbnailUrl = thumb,
                        type = type,
                        videoId = vId,
                        browseId = bId,
                        playlistId = watch?.str("playlistId")
                    )
                } else null

                val extras = card.arr("contents").orEmpty().mapNotNull { c ->
                    c.objOrNull()?.obj("musicResponsiveListItemRenderer")?.let(::parseResponsiveListItem)
                }
                val combined = (listOfNotNull(topItem) + extras).distinctBy { it.id }
                if (combined.isNotEmpty()) {
                    shelves.add(MusicShelf(id = "search_top_$idx", title = headerTitle, items = combined))
                }
            }
            obj.obj("musicShelfRenderer")?.let { shelf ->
                val title = shelf.obj("title")?.let(::extractRunsText)?.ifBlank { filter.label } ?: filter.label
                val items = shelf.arr("contents").orEmpty().mapNotNull { c ->
                    c.objOrNull()?.obj("musicResponsiveListItemRenderer")?.let(::parseResponsiveListItem)
                }
                if (items.isNotEmpty()) {
                    shelves.add(MusicShelf(id = "search_$idx", title = title, items = items.distinctBy { it.id }))
                }
            }
        }
        return shelves
    }

    private fun parseCollectionDetail(browseId: String, root: JsonObject): MusicCollectionDetail {
        val twoCol = root.obj("contents")?.obj("twoColumnBrowseResultsRenderer")
        val singleCol = root.obj("contents")?.obj("singleColumnBrowseResultsRenderer")

        val headerObj = twoCol?.arr("tabs")?.firstOrNull()?.objOrNull()
            ?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer")
            ?.arr("contents")?.firstOrNull()?.objOrNull()
            ?.let { it.obj("musicResponsiveHeaderRenderer") ?: it.obj("musicEditablePlaylistDetailHeaderRenderer")?.obj("header")?.obj("musicResponsiveHeaderRenderer") }
            ?: root.obj("header")?.obj("musicDetailHeaderRenderer")
            ?: root.obj("header")?.obj("musicImmersiveHeaderRenderer")
            ?: root.obj("header")?.obj("musicVisualHeaderRenderer")

        val title = headerObj?.obj("title")?.let(::extractRunsText).orEmpty().ifBlank { "Playlist" }
        val subtitle = headerObj?.obj("subtitle")?.let(::extractRunsText)
            ?: headerObj?.obj("straplineTextOne")?.let(::extractRunsText)
            ?: ""
        val description = headerObj?.obj("description")?.obj("musicDescriptionShelfRenderer")
            ?.obj("description")?.let(::extractRunsText)
            ?: findFirstDescriptionText(root).orEmpty()
        val thumb = extractThumbUrl(
            headerObj?.obj("thumbnail")?.obj("musicThumbnailRenderer")
                ?: headerObj?.obj("thumbnail")?.obj("croppedSquareThumbnailRenderer")
        )

        val secondarySections = twoCol?.obj("secondaryContents")?.obj("sectionListRenderer")?.arr("contents")
            ?: singleCol?.arr("tabs")?.firstOrNull()?.objOrNull()
                ?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer")?.arr("contents")

        val tracks = mutableListOf<MusicTrack>()
        val extraShelves = mutableListOf<MusicShelf>()

        secondarySections.orEmpty().forEachIndexed { idx, el ->
            val sec = el.objOrNull() ?: return@forEachIndexed
            val playlistShelf = sec.obj("musicPlaylistShelfRenderer") ?: sec.obj("musicShelfRenderer")
            if (playlistShelf != null) {
                playlistShelf.arr("contents").orEmpty().forEach { itemEl ->
                    val row = itemEl.objOrNull()?.obj("musicResponsiveListItemRenderer") ?: return@forEach
                    parseResponsiveListItem(row)?.let { card ->
                        card.toTrackOrNull()?.let { track ->
                            tracks.add(
                                track.copy(
                                    thumbnailUrl = track.thumbnailUrl.ifBlank { thumb },
                                    albumTitle = track.albumTitle ?: if (browseId.startsWith("MPREb")) title else null
                                )
                            )
                        }
                    }
                }
            }
            sec.obj("musicCarouselShelfRenderer")?.let { carousel ->
                parseCarouselShelf(carousel, idx)?.let(extraShelves::add)
            }
        }

        val itemType = when {
            browseId.startsWith("UC") -> MusicItemType.ARTIST
            browseId.startsWith("MPREb") -> MusicItemType.ALBUM
            else -> MusicItemType.PLAYLIST
        }

        return MusicCollectionDetail(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            description = description,
            thumbnailUrl = thumb,
            itemType = itemType,
            playlistId = browseId.removePrefix("VL"),
            tracks = tracks.distinctBy { it.videoId },
            shelves = extraShelves
        )
    }

    private fun parseTwoRowItem(renderer: JsonObject): MusicCardItem? {
        val title = renderer.obj("title")?.let(::extractRunsText)?.takeIf { it.isNotBlank() } ?: return null
        val subtitle = renderer.obj("subtitle")?.let(::extractRunsText).orEmpty()
        val thumb = extractThumbUrl(renderer.obj("thumbnailRenderer")?.obj("musicThumbnailRenderer"))
        val nav = renderer.obj("navigationEndpoint") ?: return null
        val watch = nav.obj("watchEndpoint")
        val browse = nav.obj("browseEndpoint")
        val videoId = watch?.str("videoId")
        val browseId = browse?.str("browseId")
        val playlistId = watch?.str("playlistId") ?: browseId?.takeIf { it.startsWith("VL") }?.removePrefix("VL")
        val params = browse?.str("params")
        val type = inferTypeFromBrowseOrWatch(browseId, videoId, subtitle)
        val id = videoId ?: browseId ?: "${type.name}_${title.hashCode()}"
        return MusicCardItem(
            id = id,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumb,
            type = type,
            videoId = videoId,
            browseId = browseId,
            playlistId = playlistId,
            params = params
        )
    }

    private fun parseResponsiveListItem(renderer: JsonObject): MusicCardItem? {
        val flexColumns = renderer.arr("flexColumns").orEmpty()
        val firstRuns = flexColumns.getOrNull(0)?.objOrNull()
            ?.obj("musicResponsiveListItemFlexColumnRenderer")?.obj("text")?.arr("runs").orEmpty()
        val title = firstRuns.joinToString("") { it.objOrNull()?.str("text").orEmpty() }.trim()
        if (title.isBlank()) return null

        val secondRuns = flexColumns.getOrNull(1)?.objOrNull()
            ?.obj("musicResponsiveListItemFlexColumnRenderer")?.obj("text")?.arr("runs").orEmpty()
        val subtitle = secondRuns.joinToString("") { it.objOrNull()?.str("text").orEmpty() }.trim()

        val thumb = extractThumbUrl(renderer.obj("thumbnail")?.obj("musicThumbnailRenderer"))

        val overlayNav = renderer.obj("overlay")?.obj("musicItemThumbnailOverlayRenderer")
            ?.obj("content")?.obj("musicPlayButtonRenderer")?.obj("playNavigationEndpoint")
        val rowNav = renderer.obj("navigationEndpoint")
        val titleNav = firstRuns.firstOrNull()?.objOrNull()?.obj("navigationEndpoint")

        val watch = overlayNav?.obj("watchEndpoint")
            ?: titleNav?.obj("watchEndpoint")
            ?: rowNav?.obj("watchEndpoint")
            ?: renderer.obj("playlistItemData")?.str("videoId")?.let { v ->
                buildJsonObject { put("videoId", v) }
            }
        val browse = rowNav?.obj("browseEndpoint") ?: titleNav?.obj("browseEndpoint")

        val videoId = watch?.str("videoId") ?: renderer.obj("playlistItemData")?.str("videoId")
        val browseId = browse?.str("browseId")
        val artistId = secondRuns.firstNotNullOfOrNull { runEl ->
            val b = runEl.objOrNull()?.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")
            b?.takeIf { it.startsWith("UC") }
        }
        val type = inferTypeFromBrowseOrWatch(browseId, videoId, subtitle)
        val id = videoId ?: browseId ?: "row_${title.hashCode()}"

        val durationText = secondRuns.lastOrNull()?.objOrNull()?.str("text").orEmpty()
        val durationSec = parseDurationSeconds(durationText)

        return MusicCardItem(
            id = id,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumb,
            type = type,
            videoId = videoId,
            browseId = browseId,
            playlistId = watch?.str("playlistId"),
            artistId = artistId,
            params = browse?.str("params"),
            durationSeconds = durationSec
        )
    }

    private fun parsePlaylistPanelTrack(pvr: JsonObject): MusicTrack? {
        val videoId = pvr.str("videoId") ?: pvr.obj("navigationEndpoint")?.obj("watchEndpoint")?.str("videoId")
            ?: return null
        val title = pvr.obj("title")?.let(::extractRunsText)?.takeIf { it.isNotBlank() } ?: return null
        val bylineRuns = pvr.obj("longBylineText")?.arr("runs")
            ?: pvr.obj("shortBylineText")?.arr("runs")
            ?: emptyList()
        val artist = bylineRuns.firstOrNull()?.objOrNull()?.str("text")?.trim().orEmpty()
        val artistId = bylineRuns.firstNotNullOfOrNull {
            it.objOrNull()?.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")?.takeIf { b -> b.startsWith("UC") }
        }
        val thumb = extractThumbUrl(pvr.obj("thumbnail"))
        val durationText = pvr.obj("lengthText")?.let(::extractRunsText).orEmpty()
        return MusicTrack(
            videoId = videoId,
            title = title,
            artist = artist,
            artistId = artistId,
            thumbnailUrl = thumb,
            durationSeconds = parseDurationSeconds(durationText)
        )
    }

    private fun inferTypeFromBrowseOrWatch(
        browseId: String?,
        videoId: String?,
        subtitle: String
    ): MusicItemType {
        return when {
            browseId?.startsWith("UC") == true -> MusicItemType.ARTIST
            browseId?.startsWith("MPREb") == true -> MusicItemType.ALBUM
            browseId?.startsWith("VL") == true || browseId?.startsWith("FEmusic") == true -> MusicItemType.PLAYLIST
            !videoId.isNullOrBlank() -> {
                if (subtitle.contains("views", ignoreCase = true) || subtitle.startsWith("Video", true)) {
                    MusicItemType.VIDEO
                } else {
                    MusicItemType.SONG
                }
            }
            subtitle.contains("Album", true) || subtitle.contains("Single", true) || subtitle.contains("EP", true) -> MusicItemType.ALBUM
            subtitle.contains("Artist", true) -> MusicItemType.ARTIST
            else -> MusicItemType.PLAYLIST
        }
    }

    private fun findFirstDescriptionText(root: JsonObject): String? {
        val tabs = root.obj("contents")?.obj("singleColumnBrowseResultsRenderer")?.arr("tabs") ?: return null
        tabs.forEach { tab ->
            tab.objOrNull()?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer")?.arr("contents")
                ?.forEach { sec ->
                    val desc = sec.objOrNull()?.obj("musicDescriptionShelfRenderer")
                        ?.obj("description")?.let(::extractRunsText)
                    if (!desc.isNullOrBlank()) return desc
                }
        }
        return null
    }

    private fun extractThumbUrl(thumbRenderer: JsonObject?): String {
        val list = thumbRenderer?.obj("thumbnail")?.arr("thumbnails")
            ?: thumbRenderer?.arr("thumbnails")
            ?: return ""
        return list.lastOrNull()?.objOrNull()?.str("url").orEmpty()
    }

    private fun extractRunsText(container: JsonObject): String {
        container.str("simpleText")?.let { return it }
        return container.arr("runs").orEmpty()
            .joinToString("") { it.objOrNull()?.str("text").orEmpty() }
            .trim()
    }

    private fun parseDurationSeconds(raw: String): Int {
        val clean = raw.trim()
        if (!clean.contains(":")) return 0
        val parts = clean.split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0
        }
    }

    private fun JsonElement?.objOrNull(): JsonObject? = this as? JsonObject
    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    companion object {
        private const val USER_AGENT_WEB =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
        private const val YOUTUBE_MUSIC_ORIGIN = "https://music.youtube.com"
        private const val YOUTUBE_MUSIC_API = "$YOUTUBE_MUSIC_ORIGIN/youtubei/v1/"
        private const val YOUTUBE_MAIN_ORIGIN = "https://www.youtube.com"
        private const val YOUTUBE_MAIN_API = "$YOUTUBE_MAIN_ORIGIN/youtubei/v1/"
    }
}
