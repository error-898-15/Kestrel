// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.remote

import android.util.Log
import com.kestrel.feature.music.model.AudioQualityOption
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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class MusicHomeResponse(
    val chips: List<MusicMoodChip> = emptyList(),
    val shelves: List<MusicShelf> = emptyList(),
    val continuationToken: String? = null
)

data class MusicSearchResponse(
    val shelves: List<MusicShelf> = emptyList(),
    val continuationToken: String? = null
)

data class MusicUpNextResult(
    val queue: List<MusicTrack> = emptyList(),
    val relatedItems: List<MusicCardItem> = emptyList(),
    val artistSummary: String = "",
    val playlistTitle: String = ""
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
        val apiHost: String = MUSIC_API,
        val origin: String = MUSIC_ORIGIN
    )

    @Volatile
    private var cachedVisitorData: String? = null

    private val webRemixClient = InnerClientConfig(
        clientName = "WEB_REMIX",
        clientVersion = "1.20250901.01.00",
        clientId = "67",
        userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36",
        apiHost = MUSIC_API,
        origin = MUSIC_ORIGIN
    )

    private val playerClients = listOf(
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
            clientName = "VISIONOS",
            clientVersion = "0.1",
            clientId = "101",
            userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15",
            osName = "visionOS",
            osVersion = "2.0",
            deviceMake = "Apple",
            deviceModel = "RealityDevice14,1",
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
            val chips = parseHomeChips(root)
            val sectionList = root.obj("contents")?.obj("singleColumnBrowseResultsRenderer")
                ?.arr("tabs")?.firstOrNull()?.objOrNull()
                ?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer")
            val shelves = parseSectionListShelves(sectionList, pageSeed = 0)
            val continuation = extractContinuationToken(sectionList)
            MusicHomeResponse(
                chips = chips,
                shelves = shelves,
                continuationToken = continuation
            )
        }
    }

    suspend fun fetchHomeContinuation(
        continuationToken: String,
        pageIndex: Int = 1
    ): Result<MusicHomeResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(continuationToken, "UTF-8")
            val querySuffix = "ctoken=$encoded&continuation=$encoded&type=next&prettyPrint=false"
            val payload = buildJsonObject {
                putContext(webRemixClient)
            }
            val root = postInnerTube(
                client = webRemixClient,
                endpoint = "browse",
                payload = payload,
                queryString = querySuffix
            )
            val sectionList = root.obj("continuationContents")?.obj("sectionListContinuation")
                ?: root.obj("contents")?.obj("singleColumnBrowseResultsRenderer")
                    ?.arr("tabs")?.firstOrNull()?.objOrNull()
                    ?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer")
            val shelves = parseSectionListShelves(sectionList, pageSeed = pageIndex * 100)
            val nextContinuation = extractContinuationToken(sectionList)
            MusicHomeResponse(
                chips = emptyList(),
                shelves = shelves,
                continuationToken = nextContinuation
            )
        }
    }

    suspend fun search(
        query: String,
        filter: MusicSearchFilter = MusicSearchFilter.ALL
    ): Result<List<MusicShelf>> = searchPaged(query, filter).map { it.shelves }

    suspend fun searchPaged(
        query: String,
        filter: MusicSearchFilter = MusicSearchFilter.ALL
    ): Result<MusicSearchResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanQuery = query.trim()
            if (cleanQuery.isEmpty()) return@runCatching MusicSearchResponse()
            val payload = buildJsonObject {
                putContext(webRemixClient)
                put("query", cleanQuery)
                filter.innerTubeParams?.let { put("params", it) }
            }
            val root = postInnerTube(webRemixClient, "search", payload)
            val sectionList = root.obj("contents")?.obj("tabbedSearchResultsRenderer")
                ?.arr("tabs")?.firstOrNull()?.objOrNull()
                ?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer")
            val shelves = parseSearchShelves(root, filter)
            val continuation = extractContinuationToken(sectionList)
            MusicSearchResponse(
                shelves = shelves,
                continuationToken = continuation
            )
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
                    parseBrowseShelves(relRoot).forEach { shelf ->
                        relatedItems.addAll(shelf.items)
                    }
                    artistSummary = findFirstDescriptionText(relRoot).orEmpty()
                }
            }

            MusicUpNextResult(
                queue = queueTracks.distinctBy { it.videoId },
                relatedItems = relatedItems.distinctBy { it.id }.take(24),
                artistSummary = artistSummary,
                playlistTitle = playlistTitle
            )
        }
    }

    suspend fun resolveStreams(videoId: String): Result<ResolvedMusicStreams> = withContext(Dispatchers.IO) {
        runCatching {
            if (cachedVisitorData.isNullOrBlank()) {
                runCatching { fetchVisitorData() }
            }
            var bestPartial: ResolvedMusicStreams? = null
            var lastError: Throwable? = null
            for (client in playerClients) {
                try {
                    val payload = buildJsonObject {
                        putContext(client)
                        put("videoId", videoId)
                        put("contentCheckOk", true)
                        put("racyCheckOk", true)
                    }
                    val root = postInnerTube(client, "player", payload)
                    val parsed = parsePlayerStreams(videoId, client, root)
                    if (parsed != null && (!parsed.audioUrl.isNullOrBlank() || !parsed.videoUrl.isNullOrBlank())) {
                        // Prefer a client that gives us BOTH Hi-Res adaptive audio (Opus/AAC >= 160kbps) AND HD video
                        val hasHiResAudio = parsed.audioBitrateKbps >= 145 || parsed.audioCodec.equals("OPUS", true)
                        val hasHdVideo = !parsed.videoAdaptiveUrl.isNullOrBlank() || !parsed.videoUrl.isNullOrBlank()
                        if (hasHiResAudio && hasHdVideo) {
                            return@runCatching parsed
                        }
                        if (bestPartial == null || parsed.audioBitrateKbps > bestPartial.audioBitrateKbps) {
                            bestPartial = parsed
                        }
                    }
                } catch (e: Throwable) {
                    lastError = e
                    Log.w(TAG, "Client ${client.clientName} failed for $videoId: ${e.message}")
                }
            }
            if (bestPartial != null) {
                return@runCatching bestPartial
            }
            // Fallback to Piped public API mirrors when direct InnerTube player rejects IP/session
            for (host in PIPED_HOSTS) {
                val piped = fetchFromPiped(host, videoId)
                if (piped != null) return@runCatching piped
            }
            throw (lastError ?: IllegalStateException("No playable stream found for $videoId"))
        }
    }

    /**
     * Resolves an actual YouTube Music Video stream for any track (even when the original
     * track is an audio-only "Art Track" / album track on YouTube Music).
     */
    suspend fun resolveMusicVideoForTrack(track: MusicTrack): Result<ResolvedMusicStreams> = withContext(Dispatchers.IO) {
        runCatching {
            // 1. First try the current track's own videoId if it already has real video streams
            val primary = resolveStreams(track.videoId).getOrNull()
            val primaryIsMusicVideo = track.isVideoSong &&
                (!primary?.videoAdaptiveUrl.isNullOrBlank() || !primary?.videoUrl.isNullOrBlank())
            if (primaryIsMusicVideo && primary != null) {
                return@runCatching primary.copy(resolvedVideoId = track.videoId)
            }

            // 2. Search YouTube Music Videos for the official music video of this song
            val videoQuery = buildString {
                append(track.title.trim())
                if (track.artist.isNotBlank() && !track.artist.equals("Unknown Artist", true)) {
                    append(" ")
                    append(track.artist.substringBefore(",").substringBefore("&").trim())
                }
                append(" official music video")
            }
            val matchedVideoId = runCatching {
                val searchRes = searchPaged(videoQuery, MusicSearchFilter.VIDEOS).getOrNull()
                searchRes?.shelves
                    ?.flatMap { it.items }
                    ?.firstOrNull { !it.videoId.isNullOrBlank() && it.videoId != track.videoId }
                    ?.videoId
            }.getOrNull()

            if (!matchedVideoId.isNullOrBlank()) {
                val resolvedVideo = resolveStreams(matchedVideoId).getOrNull()
                if (resolvedVideo != null &&
                    (!resolvedVideo.videoAdaptiveUrl.isNullOrBlank() || !resolvedVideo.videoUrl.isNullOrBlank())
                ) {
                    return@runCatching resolvedVideo.copy(resolvedVideoId = matchedVideoId)
                }
            }

            // 3. Fallback to primary track's video stream if available
            if (primary != null &&
                (!primary.videoAdaptiveUrl.isNullOrBlank() || !primary.videoUrl.isNullOrBlank())
            ) {
                return@runCatching primary.copy(resolvedVideoId = track.videoId)
            }
            error("No YouTube video available for ${track.title}")
        }
    }

    private fun fetchFromPiped(host: String, videoId: String): ResolvedMusicStreams? = runCatching {
        val req = Request.Builder()
            .url("$host/streams/$videoId")
            .header("User-Agent", webRemixClient.userAgent)
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return null
            val obj = json.parseToJsonElement(body).jsonObject
            val audioStreams = obj.arr("audioStreams").orEmpty()
            val videoStreams = obj.arr("videoStreams").orEmpty()
            val options = mutableListOf<AudioQualityOption>()
            var bestAudioUrl: String? = null
            var bestAudioMime: String? = null
            var bestAudioCodec = "OPUS"
            var bestAudioBitrate = -1
            var bestAudioSize = 0L

            audioStreams.forEach { el ->
                val o = el.objOrNull() ?: return@forEach
                val u = o.str("url") ?: return@forEach
                val b = o.int("bitrate") ?: 0
                val kbps = (b / 1000).coerceAtLeast(64)
                val mime = o.str("mimeType").orEmpty().ifBlank { "audio/webm" }
                val codec = extractCodecName(mime, o.str("codec"))
                val itag = o.int("itag") ?: 0
                val size = o.long("contentLength") ?: 0L
                val isOpus = codec.equals("OPUS", true)
                val qualityScore = b + if (isOpus) 96_000 else 0
                options.add(
                    AudioQualityOption(
                        itag = itag,
                        label = buildQualityLabel(kbps, codec, isOpus),
                        subtitle = "$codec • $kbps kbps • 48 kHz",
                        codec = codec,
                        bitrateKbps = kbps,
                        sampleRateHz = if (isOpus) 48_000 else 44_100,
                        mimeType = mime.substringBefore(";").trim(),
                        url = u,
                        contentLengthBytes = size,
                        isHiRes = kbps >= 145 || isOpus
                    )
                )
                if (qualityScore > bestAudioBitrate) {
                    bestAudioBitrate = qualityScore
                    bestAudioUrl = u
                    bestAudioMime = mime.substringBefore(";").trim()
                    bestAudioCodec = codec
                    bestAudioSize = size
                }
            }

            var bestVideoUrl: String? = null
            var bestAdaptiveVideoUrl: String? = null
            var bestVideoQuality: String? = null
            var bestMuxedHeight = -1
            var bestAdaptiveHeight = -1

            videoStreams.forEach { el ->
                val o = el.objOrNull() ?: return@forEach
                val u = o.str("url") ?: return@forEach
                val videoOnly = o.bool("videoOnly") ?: false
                val h = o.int("height") ?: 0
                if (!videoOnly && h in 240..1080 && h > bestMuxedHeight) {
                    bestMuxedHeight = h
                    bestVideoUrl = u
                    if (bestAdaptiveHeight <= h) {
                        bestVideoQuality = o.str("quality") ?: "${h}p"
                    }
                } else if (videoOnly && h in 360..1080 && h > bestAdaptiveHeight) {
                    bestAdaptiveHeight = h
                    bestAdaptiveVideoUrl = u
                    bestVideoQuality = o.str("quality") ?: "${h}p"
                }
            }
            val hls = obj.str("hls")
            if (bestVideoUrl == null && !hls.isNullOrBlank()) {
                bestVideoUrl = hls
                bestVideoQuality = "HD"
            }
            if (bestAudioUrl.isNullOrBlank() && bestVideoUrl.isNullOrBlank()) return null

            val sortedOptions = deduplicateQualityOptions(options)
            val topOption = sortedOptions.firstOrNull()
            ResolvedMusicStreams(
                videoId = videoId,
                audioUrl = topOption?.url ?: bestAudioUrl ?: bestVideoUrl,
                audioMimeType = topOption?.mimeType ?: bestAudioMime ?: "audio/mp4",
                audioBitrateKbps = topOption?.bitrateKbps ?: (bestAudioBitrate / 1000).coerceAtLeast(128),
                audioSampleRateHz = topOption?.sampleRateHz ?: 48_000,
                audioCodec = topOption?.codec ?: bestAudioCodec,
                audioChannels = topOption?.channelCount ?: 2,
                audioItag = topOption?.itag ?: 0,
                audioContentLengthBytes = topOption?.contentLengthBytes ?: bestAudioSize,
                audioQualityOptions = sortedOptions,
                videoUrl = bestVideoUrl,
                videoAdaptiveUrl = bestAdaptiveVideoUrl,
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

        var bestVideoUrl: String? = null
        var bestMuxedHeight = -1
        var bestAdaptiveVideoUrl: String? = null
        var bestAdaptiveHeight = -1
        var bestVideoQuality: String? = null

        val formats = streaming.arr("formats").orEmpty()
        val adaptive = streaming.arr("adaptiveFormats").orEmpty()

        // 1. Muxed formats (video+audio) for fast instant fallback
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

        // 2. Adaptive HD video streams (720p/1080p MP4/AVC/VP9) for crisp YouTube video playback merged with Hi-Res audio
        adaptive.forEach { el ->
            val f = el.objOrNull() ?: return@forEach
            val url = f.str("url") ?: return@forEach
            val mime = f.str("mimeType").orEmpty()
            if (!mime.startsWith("video/")) return@forEach
            val height = f.int("height") ?: 0
            val isAvcOrMp4 = mime.contains("mp4", true) || mime.contains("avc1", true)
            if (height in 360..1080) {
                val effectiveHeight = height + if (isAvcOrMp4) 40 else 0
                if (effectiveHeight > bestAdaptiveHeight) {
                    bestAdaptiveHeight = effectiveHeight
                    bestAdaptiveVideoUrl = url
                    bestVideoQuality = f.str("qualityLabel") ?: "${height}p"
                }
            }
        }

        // 3. Adaptive Hi-Res audio streams: prioritize Opus 256k (itag 774) > AAC 256k (itag 141) > Opus 48kHz 160k (itag 251) > AAC 128k (itag 140)
        val audioOptions = mutableListOf<AudioQualityOption>()
        var bestAudioScore = -1
        var bestAudioOpt: AudioQualityOption? = null

        adaptive.forEach { el ->
            val f = el.objOrNull() ?: return@forEach
            val url = f.str("url") ?: return@forEach
            val mime = f.str("mimeType").orEmpty()
            if (!mime.startsWith("audio/")) return@forEach

            val itag = f.int("itag") ?: 0
            val bitrate = f.int("averageBitrate") ?: f.int("bitrate") ?: 0
            val kbps = (bitrate / 1000).coerceAtLeast(48)
            val sampleRate = f.str("audioSampleRate")?.toIntOrNull() ?: f.int("audioSampleRate") ?: 48_000
            val channels = f.int("audioChannels") ?: 2
            val contentLength = f.str("contentLength")?.toLongOrNull() ?: f.long("contentLength") ?: 0L
            val codec = extractCodecName(mime, null)
            val isOpus = codec.equals("OPUS", true)

            // Perceptual fidelity score: Opus at 160kbps 48kHz matches ~256-320kbps MP3/AAC clarity
            val perceptualScore = when (itag) {
                774 -> 500_000 + bitrate // Opus 256kbps Hi-Res
                141 -> 460_000 + bitrate // AAC 256kbps High
                251 -> 380_000 + bitrate // Opus 48kHz ~160kbps (Spotify-grade clarity)
                140 -> 260_000 + bitrate // AAC 44.1kHz 128kbps
                250 -> 180_000 + bitrate // Opus 70kbps
                249 -> 120_000 + bitrate // Opus 50kbps
                else -> bitrate + (if (isOpus) 140_000 else 0) + (if (sampleRate >= 48_000) 20_000 else 0)
            }

            val isHiRes = itag in setOf(774, 141, 251) || (isOpus && kbps >= 120) || kbps >= 192
            val option = AudioQualityOption(
                itag = itag,
                label = buildQualityLabel(kbps, codec, isHiRes),
                subtitle = buildString {
                    append("$codec • $kbps kbps • ${sampleRate / 1000.0} kHz")
                    if (contentLength > 0L) {
                        val mb = contentLength / (1024.0 * 1024.0)
                        append(String.format(Locale.US, " • %.1f MB", mb))
                    }
                },
                codec = codec,
                bitrateKbps = kbps,
                sampleRateHz = sampleRate,
                channelCount = channels,
                mimeType = mime.substringBefore(";").trim(),
                url = url,
                contentLengthBytes = contentLength,
                isHiRes = isHiRes
            )
            audioOptions.add(option)

            if (perceptualScore > bestAudioScore) {
                bestAudioScore = perceptualScore
                bestAudioOpt = option
            }
        }

        val sortedOptions = deduplicateQualityOptions(audioOptions)
        val chosenAudio = bestAudioOpt ?: sortedOptions.firstOrNull()
        val finalAudioUrl = chosenAudio?.url ?: bestVideoUrl
        if (finalAudioUrl.isNullOrBlank()) return null

        val thumbs = videoDetails?.obj("thumbnail")?.arr("thumbnails").orEmpty()
        val bestThumb = thumbs.lastOrNull()?.objOrNull()?.str("url")

        return ResolvedMusicStreams(
            videoId = videoId,
            audioUrl = finalAudioUrl,
            audioMimeType = chosenAudio?.mimeType ?: "audio/mp4",
            audioBitrateKbps = chosenAudio?.bitrateKbps ?: 160,
            audioSampleRateHz = chosenAudio?.sampleRateHz ?: 48_000,
            audioCodec = chosenAudio?.codec ?: "AAC",
            audioChannels = chosenAudio?.channelCount ?: 2,
            audioItag = chosenAudio?.itag ?: 0,
            audioContentLengthBytes = chosenAudio?.contentLengthBytes ?: 0L,
            audioQualityOptions = sortedOptions,
            videoUrl = bestVideoUrl,
            videoAdaptiveUrl = bestAdaptiveVideoUrl,
            videoQualityLabel = bestVideoQuality,
            resolvedVideoId = videoId,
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

    private fun extractCodecName(mime: String, explicitCodec: String?): String {
        val raw = (explicitCodec ?: mime).lowercase(Locale.US)
        return when {
            "opus" in raw -> "OPUS"
            "flac" in raw -> "FLAC"
            "mp4a" in raw || "aac" in raw -> "AAC"
            "vorbis" in raw -> "VORBIS"
            "mp3" in raw || "mpeg" in raw -> "MP3"
            "webm" in raw -> "OPUS"
            else -> "AAC"
        }
    }

    private fun buildQualityLabel(kbps: Int, codec: String, isHiRes: Boolean): String = when {
        isHiRes && kbps >= 220 -> "Hi-Res Lossless ($kbps kbps $codec)"
        isHiRes -> "Hi-Res Audio ($kbps kbps $codec)"
        kbps >= 120 -> "High Quality ($kbps kbps $codec)"
        else -> "Data Saver ($kbps kbps $codec)"
    }

    private fun deduplicateQualityOptions(options: List<AudioQualityOption>): List<AudioQualityOption> {
        return options
            .sortedWith(
                compareByDescending<AudioQualityOption> { it.isHiRes }
                    .thenByDescending { it.bitrateKbps + if (it.codec == "OPUS") 80 else 0 }
            )
            .distinctBy { "${it.codec}_${it.bitrateKbps / 16}" }
            .take(5)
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
        payload: JsonObject,
        queryString: String = "prettyPrint=false"
    ): JsonObject {
        val reqBuilder = Request.Builder()
            .url("${client.apiHost}$endpoint?$queryString")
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

    private fun extractContinuationToken(sectionList: JsonObject?): String? {
        if (sectionList == null) return null
        val conts = sectionList.arr("continuations").orEmpty()
        for (el in conts) {
            val token = el.objOrNull()
                ?.obj("nextContinuationData")
                ?.str("continuation")
            if (!token.isNullOrBlank()) return token
        }
        // Fallback: check continuationItemRenderer inside contents
        val contents = sectionList.arr("contents").orEmpty()
        for (el in contents) {
            val token = el.objOrNull()
                ?.obj("continuationItemRenderer")
                ?.obj("continuationEndpoint")
                ?.obj("continuationCommand")
                ?.str("token")
            if (!token.isNullOrBlank()) return token
        }
        return null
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

    private fun parseBrowseShelves(root: JsonObject): List<MusicShelf> {
        val sectionList = root.obj("contents")?.obj("singleColumnBrowseResultsRenderer")
            ?.arr("tabs")?.firstOrNull()?.objOrNull()
            ?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer")
            ?: return emptyList()
        return parseSectionListShelves(sectionList, pageSeed = 0)
    }

    private fun parseSectionListShelves(sectionList: JsonObject?, pageSeed: Int): List<MusicShelf> {
        if (sectionList == null) return emptyList()
        val result = mutableListOf<MusicShelf>()
        sectionList.arr("contents").orEmpty().forEachIndexed { index, secEl ->
            val sec = secEl.objOrNull() ?: return@forEachIndexed
            val idx = pageSeed + index
            sec.obj("musicCarouselShelfRenderer")?.let { carousel ->
                parseCarouselShelf(carousel, idx)?.let(result::add)
            }
            sec.obj("musicShelfRenderer")?.let { shelf ->
                parseListShelf(shelf, idx)?.let(result::add)
            }
            sec.obj("gridRenderer")?.let { grid ->
                val title = grid.obj("header")?.obj("gridHeaderRenderer")?.obj("title")?.let(::extractRunsText)
                    ?: "Discover"
                val items = grid.arr("items").orEmpty().mapNotNull { gEl ->
                    val go = gEl.objOrNull() ?: return@mapNotNull null
                    go.obj("musicTwoRowItemRenderer")?.let(::parseTwoRowItem)
                        ?: go.obj("musicResponsiveListItemRenderer")?.let(::parseResponsiveListItem)
                }
                if (items.isNotEmpty()) {
                    result.add(
                        MusicShelf(
                            id = "grid_${idx}_${title.hashCode()}",
                            title = title,
                            items = items.distinctBy { it.id },
                            isTwoColumnCompactList = false
                        )
                    )
                }
            }
            sec.obj("itemSectionRenderer")?.let { isr ->
                val loose = mutableListOf<MusicCardItem>()
                isr.arr("contents").orEmpty().forEachIndexed { innerIdx, innerEl ->
                    val inner = innerEl.objOrNull() ?: return@forEachIndexed
                    inner.obj("musicCarouselShelfRenderer")?.let { carousel ->
                        parseCarouselShelf(carousel, idx * 10 + innerIdx)?.let(result::add)
                    }
                    inner.obj("musicShelfRenderer")?.let { shelf ->
                        parseListShelf(shelf, idx * 10 + innerIdx)?.let(result::add)
                    }
                    inner.obj("musicResponsiveListItemRenderer")?.let { row ->
                        parseResponsiveListItem(row)?.let(loose::add)
                    }
                    inner.obj("musicTwoRowItemRenderer")?.let { twoRow ->
                        parseTwoRowItem(twoRow)?.let(loose::add)
                    }
                }
                if (loose.isNotEmpty()) {
                    result.add(
                        MusicShelf(
                            id = "isr_${idx}_${loose.first().id.hashCode()}",
                            title = "More Picks",
                            items = loose.distinctBy { it.id },
                            isTwoColumnCompactList = true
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
            (title.contains("mix", true) && items.all { it.type == MusicItemType.SONG || it.type == MusicItemType.VIDEO })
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

    /**
     * Parses YouTube Music search results cleanly, including the newer `itemSectionRenderer`
     * wrapper layout where Top Search returns `musicCardShelfRenderer` at index 0 followed by
     * 15-25 `itemSectionRenderer` blocks containing `musicResponsiveListItemRenderer` rows.
     */
    private fun parseSearchShelves(root: JsonObject, filter: MusicSearchFilter): List<MusicShelf> {
        val sections = root.obj("contents")?.obj("tabbedSearchResultsRenderer")
            ?.arr("tabs")?.firstOrNull()?.objOrNull()
            ?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer")
            ?.arr("contents").orEmpty()

        val shelves = mutableListOf<MusicShelf>()
        val looseItems = mutableListOf<MusicCardItem>()

        fun parseCardShelf(card: JsonObject, idx: Int) {
            val headerTitle = card.obj("header")?.obj("musicCardShelfHeaderBasicRenderer")
                ?.obj("title")?.let(::extractRunsText) ?: "Top result"
            val title = card.obj("title")?.let(::extractRunsText).orEmpty()
            val subtitle = card.obj("subtitle")?.let(::extractRunsText).orEmpty()
            val thumb = extractThumbUrl(card.obj("thumbnail")?.obj("musicThumbnailRenderer"))
            val ep = card.obj("title")?.arr("runs")?.firstOrNull()?.objOrNull()?.obj("navigationEndpoint")
                ?: card.obj("onTap")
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

        sections.forEachIndexed { idx, el ->
            val obj = el.objOrNull() ?: return@forEachIndexed
            obj.obj("musicCardShelfRenderer")?.let { card ->
                parseCardShelf(card, idx)
            }
            obj.obj("musicShelfRenderer")?.let { shelf ->
                val title = shelf.obj("title")?.let(::extractRunsText)?.ifBlank { filter.label } ?: filter.label
                val items = shelf.arr("contents").orEmpty().mapNotNull { c ->
                    c.objOrNull()?.obj("musicResponsiveListItemRenderer")?.let(::parseResponsiveListItem)
                }
                if (items.isNotEmpty()) {
                    shelves.add(MusicShelf(id = "search_shelf_$idx", title = title, items = items.distinctBy { it.id }))
                }
            }
            obj.obj("musicCarouselShelfRenderer")?.let { carousel ->
                parseCarouselShelf(carousel, idx)?.let(shelves::add)
            }
            // CRITICAL FIX: YouTube Music Top Search wraps results in itemSectionRenderer blocks!
            obj.obj("itemSectionRenderer")?.let { isr ->
                isr.arr("contents").orEmpty().forEachIndexed { innerIdx, innerEl ->
                    val inner = innerEl.objOrNull() ?: return@forEachIndexed
                    inner.obj("musicCardShelfRenderer")?.let { card ->
                        parseCardShelf(card, idx * 10 + innerIdx)
                    }
                    inner.obj("musicShelfRenderer")?.let { shelf ->
                        val title = shelf.obj("title")?.let(::extractRunsText)?.ifBlank { filter.label } ?: filter.label
                        val items = shelf.arr("contents").orEmpty().mapNotNull { c ->
                            c.objOrNull()?.obj("musicResponsiveListItemRenderer")?.let(::parseResponsiveListItem)
                        }
                        if (items.isNotEmpty()) {
                            shelves.add(MusicShelf(id = "search_isr_shelf_${idx}_$innerIdx", title = title, items = items.distinctBy { it.id }))
                        }
                    }
                    inner.obj("musicCarouselShelfRenderer")?.let { carousel ->
                        parseCarouselShelf(carousel, idx * 10 + innerIdx)?.let(shelves::add)
                    }
                    inner.obj("musicResponsiveListItemRenderer")?.let { row ->
                        parseResponsiveListItem(row)?.let(looseItems::add)
                    }
                    inner.obj("musicTwoRowItemRenderer")?.let { twoRow ->
                        parseTwoRowItem(twoRow)?.let(looseItems::add)
                    }
                }
            }
        }

        // Group unwrapped itemSectionRenderer results cleanly by category so Top Search shows Songs, Videos, Albums, Artists, Playlists!
        if (looseItems.isNotEmpty()) {
            val existingIds = shelves.flatMap { it.items }.map { it.id }.toHashSet()
            val fresh = looseItems.distinctBy { it.id }.filterNot { it.id in existingIds }
            if (filter == MusicSearchFilter.ALL) {
                val songs = fresh.filter { it.type == MusicItemType.SONG }
                val videos = fresh.filter { it.type == MusicItemType.VIDEO }
                val albums = fresh.filter { it.type == MusicItemType.ALBUM }
                val artists = fresh.filter { it.type == MusicItemType.ARTIST }
                val playlists = fresh.filter { it.type == MusicItemType.PLAYLIST }
                if (songs.isNotEmpty()) {
                    shelves.add(MusicShelf(id = "search_grp_songs", title = "Songs", items = songs))
                }
                if (videos.isNotEmpty()) {
                    shelves.add(MusicShelf(id = "search_grp_videos", title = "Videos", items = videos))
                }
                if (albums.isNotEmpty()) {
                    shelves.add(MusicShelf(id = "search_grp_albums", title = "Albums", items = albums))
                }
                if (artists.isNotEmpty()) {
                    shelves.add(MusicShelf(id = "search_grp_artists", title = "Artists", items = artists))
                }
                if (playlists.isNotEmpty()) {
                    shelves.add(MusicShelf(id = "search_grp_playlists", title = "Playlists", items = playlists))
                }
            } else if (fresh.isNotEmpty()) {
                shelves.add(MusicShelf(id = "search_grp_${filter.name}", title = filter.label, items = fresh))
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
            ?.let {
                it.obj("musicResponsiveHeaderRenderer")
                    ?: it.obj("musicEditablePlaylistDetailHeaderRenderer")?.obj("header")?.obj("musicResponsiveHeaderRenderer")
            }
            ?: root.obj("header")?.let {
                it.obj("musicDetailHeaderRenderer")
                    ?: it.obj("musicImmersiveHeaderRenderer")
                    ?: it.obj("musicVisualHeaderRenderer")
                    ?: it.obj("musicResponsiveHeaderRenderer")
            }

        val title = headerObj?.obj("title")?.let(::extractRunsText).orEmpty().ifBlank { "Collection" }
        val subtitle = headerObj?.obj("subtitle")?.let(::extractRunsText)
            ?: headerObj?.obj("secondSubtitle")?.let(::extractRunsText)
            ?: ""
        val description = headerObj?.obj("description")?.obj("musicDescriptionShelfRenderer")
            ?.obj("description")?.let(::extractRunsText)
            ?: headerObj?.obj("description")?.let(::extractRunsText)
            ?: ""
        val thumb = extractThumbUrl(
            headerObj?.obj("thumbnail")?.obj("musicThumbnailRenderer")
                ?: headerObj?.obj("thumbnail")?.obj("croppedSquareThumbnailRenderer")
                ?: headerObj?.obj("foregroundThumbnail")?.obj("musicThumbnailRenderer")
        )

        val secondarySections = twoCol?.obj("secondaryContents")?.obj("sectionListRenderer")?.arr("contents")
            ?: singleCol?.arr("tabs")?.firstOrNull()?.objOrNull()
                ?.obj("tabRenderer")?.obj("content")?.obj("sectionListRenderer")?.arr("contents")
            ?: JsonArray(emptyList())

        val tracks = mutableListOf<MusicTrack>()
        val extraShelves = mutableListOf<MusicShelf>()

        secondarySections.forEachIndexed { idx, el ->
            val sec = el.objOrNull() ?: return@forEachIndexed
            val shelf = sec.obj("musicPlaylistShelfRenderer") ?: sec.obj("musicShelfRenderer")
            if (shelf != null) {
                shelf.arr("contents").orEmpty().forEach { itemEl ->
                    val row = itemEl.objOrNull()?.obj("musicResponsiveListItemRenderer") ?: return@forEach
                    parseResponsiveListItem(row)?.let { card ->
                        card.toTrackOrNull()?.let { track ->
                            tracks.add(
                                track.copy(
                                    thumbnailUrl = track.thumbnailUrl.ifBlank { thumb },
                                    albumTitle = track.albumTitle ?: title.takeIf { browseId.startsWith("MPREb") },
                                    albumId = track.albumId ?: browseId.takeIf { browseId.startsWith("MPREb") }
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
        val albumRun = bylineRuns.firstOrNull {
            it.objOrNull()?.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")?.startsWith("MPREb") == true
        }?.objOrNull()
        val albumTitle = albumRun?.str("text")?.trim()
        val albumId = albumRun?.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")
        val thumb = extractThumbUrl(pvr.obj("thumbnail"))
        val durationText = pvr.obj("lengthText")?.let(::extractRunsText).orEmpty()
        return MusicTrack(
            videoId = videoId,
            title = title,
            artist = artist,
            artistId = artistId,
            albumTitle = albumTitle,
            albumId = albumId,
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

    private fun JsonElement.objOrNull(): JsonObject? = this as? JsonObject
    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.content
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()

    companion object {
        private const val TAG = "YouTubeMusicClient"
        private const val MUSIC_API = "https://music.youtube.com/youtubei/v1/"
        private const val MUSIC_ORIGIN = "https://music.youtube.com"
        private const val YOUTUBE_MAIN_API = "https://www.youtube.com/youtubei/v1/"
        private const val YOUTUBE_MAIN_ORIGIN = "https://www.youtube.com"
        private val PIPED_HOSTS = listOf(
            "https://pipedapi.kavin.rocks",
            "https://pipedapi.adminforge.de",
            "https://api.piped.private.coffee"
        )
    }
}
