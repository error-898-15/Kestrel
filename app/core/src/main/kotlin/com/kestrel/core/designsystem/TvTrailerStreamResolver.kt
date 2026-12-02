// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Direct playable media stream resolved for native Android TV ExoPlayer trailer playback.
 * Never loads Chromium WebView or heavy YouTube IFrame JS.
 */
internal data class ResolvedTvTrailerStream(
    val sourceKey: String,
    val kind: Kind,
    val videoUrl: String,
    val audioUrl: String? = null,
    val userAgent: String = DEFAULT_STREAM_UA,
    val headers: Map<String, String> = emptyMap(),
    val expiresAtMs: Long = System.currentTimeMillis() + DEFAULT_TTL_MS
) {
    enum class Kind {
        HLS,
        DASH,
        PROGRESSIVE,
        MERGED_VIDEO_AUDIO
    }

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs >= expiresAtMs

    companion object {
        const val DEFAULT_TTL_MS = 20 * 60 * 1000L // 20 min safety window
        const val DEFAULT_STREAM_UA =
            "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    }
}

/**
 * Fast, lightweight, zero-WebView stream resolver for Android TV hero trailers.
 *
 * Design goals:
 * - Runs 100% off the main thread on [Dispatchers.IO].
 * - Single-flight deduplication: prefetching during D-pad dwell shares the exact in-flight
 *   request with playback start (zero duplicate network calls).
 * - Aggressive in-memory TTL cache respecting YouTube `expire=` URL parameters so revisiting
 *   any poster resolves in 0ms.
 * - Hardware-decoder friendly stream selection for Android TV: caps video at 720p and prefers
 *   H.264 (`avc1`) or native adaptive HLS so budget Android TV boxes decode via hardware
 *   MediaCodec with zero lag and instant first frame.
 */
internal object TvTrailerStreamResolver {

    private const val INNERTUBE_PLAYER_URL = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
    private const val NEGATIVE_CACHE_TTL_MS = 90_000L
    private const val MAX_CACHE_ENTRIES = 120
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * Dedicated lightweight OkHttpClient with pooled TLS connections and tight timeouts
     * so slow/unreachable endpoints never stall TV trailer startup.
     */
    internal val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(6, 3, TimeUnit.MINUTES))
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .callTimeout(9, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private data class CacheEntry(
        val stream: ResolvedTvTrailerStream?,
        val expiresAtMs: Long
    )

    private val streamCache = ConcurrentHashMap<String, CacheEntry>()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<ResolvedTvTrailerStream?>>()

    private data class InnerTubeClientProfile(
        val clientName: String,
        val clientVersion: String,
        val clientIdHeader: String,
        val userAgent: String,
        val osName: String,
        val osVersion: String,
        val deviceMake: String? = null,
        val deviceModel: String? = null,
        val androidSdkVersion: Int? = null,
        val embedUrl: String? = null
    )

    // Ordered by speed, reliability without PO-token/JS-deciphering, and Android TV hardware decode friendliness.
    private val innerTubeProfiles = listOf(
        InnerTubeClientProfile(
            clientName = "ANDROID_VR",
            clientVersion = "1.60.19",
            clientIdHeader = "28",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            osName = "Android",
            osVersion = "12L",
            deviceMake = "Oculus",
            deviceModel = "Quest 3",
            androidSdkVersion = 32
        ),
        InnerTubeClientProfile(
            clientName = "IOS",
            clientVersion = "20.10.4",
            clientIdHeader = "5",
            userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            osName = "iPhone",
            osVersion = "18.3.2.22D82",
            deviceMake = "Apple",
            deviceModel = "iPhone16,2"
        ),
        InnerTubeClientProfile(
            clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
            clientVersion = "2.0",
            clientIdHeader = "85",
            userAgent = "Mozilla/5.0 (SMART-TV; Linux; Tizen 6.5) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/94.0.4606.31 TV Safari/537.36",
            osName = "Tizen",
            osVersion = "6.5",
            embedUrl = "https://www.youtube.com"
        ),
        InnerTubeClientProfile(
            clientName = "ANDROID",
            clientVersion = "20.10.38",
            clientIdHeader = "3",
            userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip",
            osName = "Android",
            osVersion = "14",
            androidSdkVersion = 34
        )
    )

    private val pipedFallbackHosts = listOf(
        "https://pipedapi.kavin.rocks",
        "https://pipedapi.adminforge.de"
    )

    /**
     * Resolves a trailer URL (direct `.m3u8`/`.mp4`/`.mpd` or YouTube link/ID) into a native
     * ExoPlayer stream. Uses cache + single-flight deduplication so repeated calls are instant.
     */
    suspend fun resolve(rawUrl: String): ResolvedTvTrailerStream? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null

        // 1. Direct video stream passthrough (0ms)
        classifyDirectStream(trimmed)?.let { return it }

        // 2. YouTube video ID extraction
        val videoId = extractYouTubeId(trimmed) ?: return null
        val cacheKey = "yt:$videoId"
        val now = System.currentTimeMillis()

        streamCache[cacheKey]?.let { entry ->
            if (now < entry.expiresAtMs) {
                val cached = entry.stream
                if (cached == null || !cached.isExpired(now)) {
                    return cached
                }
            } else {
                streamCache.remove(cacheKey, entry)
            }
        }

        // Single-flight deduplication across prefetch & playback start
        val created = CompletableDeferred<ResolvedTvTrailerStream?>()
        val existing = inFlight.putIfAbsent(cacheKey, created)
        if (existing != null) {
            return existing.await()
        }

        return try {
            val resolved = withContext(Dispatchers.IO) {
                resolveYouTubeStreamIo(videoId)
            }
            pruneCacheIfNeeded()
            val entryExpiry = if (resolved != null) {
                resolved.expiresAtMs
            } else {
                System.currentTimeMillis() + NEGATIVE_CACHE_TTL_MS
            }
            streamCache[cacheKey] = CacheEntry(stream = resolved, expiresAtMs = entryExpiry)
            created.complete(resolved)
            resolved
        } catch (ce: CancellationException) {
            created.cancel(ce)
            throw ce
        } catch (_: Throwable) {
            created.complete(null)
            null
        } finally {
            inFlight.remove(cacheKey, created)
        }
    }

    /**
     * Pre-resolves the first usable trailer URL in [candidateUrls] in the background so that
     * when the 7-second D-pad dwell completes, the stream URL is already hot in RAM.
     */
    suspend fun prefetchFirstPlayable(candidateUrls: List<String>) {
        for (url in candidateUrls.take(2)) {
            val resolved = resolve(url)
            if (resolved != null) return
        }
    }

    /**
     * Evicts a failed stream URL from the cache (e.g., if ExoPlayer hits HTTP 403 or decode error)
     * so a subsequent attempt or fallback candidate can resolve fresh URLs.
     */
    fun invalidate(rawUrl: String) {
        val videoId = extractYouTubeId(rawUrl.trim()) ?: return
        streamCache.remove("yt:$videoId")
    }

    /** Returns an already-cached stream synchronously if available and unexpired (0ms lookup). */
    fun peekCached(rawUrl: String): ResolvedTvTrailerStream? {
        val trimmed = rawUrl.trim()
        classifyDirectStream(trimmed)?.let { return it }
        val videoId = extractYouTubeId(trimmed) ?: return null
        val entry = streamCache["yt:$videoId"] ?: return null
        val now = System.currentTimeMillis()
        if (now >= entry.expiresAtMs) return null
        val stream = entry.stream ?: return null
        return if (stream.isExpired(now)) null else stream
    }

    private fun classifyDirectStream(url: String): ResolvedTvTrailerStream? {
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null
        // Exclude YouTube web/watch URLs from direct passthrough
        if (lower.contains("youtube.com") || lower.contains("youtu.be") || lower.contains("youtube-nocookie.com")) {
            return null
        }
        val path = lower.substringBefore('?').substringBefore('#')
        val kind = when {
            path.endsWith(".m3u8") -> ResolvedTvTrailerStream.Kind.HLS
            path.endsWith(".mpd") -> ResolvedTvTrailerStream.Kind.DASH
            path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".mkv") || path.endsWith(".mov") ->
                ResolvedTvTrailerStream.Kind.PROGRESSIVE
            else -> return null
        }
        return ResolvedTvTrailerStream(
            sourceKey = url,
            kind = kind,
            videoUrl = url,
            userAgent = "Mozilla/5.0 (Linux; Android 12; Android TV) AppleWebKit/537.36 Kestrel/1.0"
        )
    }

    private fun resolveYouTubeStreamIo(videoId: String): ResolvedTvTrailerStream? {
        for (profile in innerTubeProfiles) {
            val stream = runCatching { fetchFromInnerTube(videoId, profile) }.getOrNull()
            if (stream != null) return stream
        }
        for (host in pipedFallbackHosts) {
            val stream = runCatching { fetchFromPiped(videoId, host) }.getOrNull()
            if (stream != null) return stream
        }
        return null
    }

    private fun fetchFromInnerTube(
        videoId: String,
        profile: InnerTubeClientProfile
    ): ResolvedTvTrailerStream? {
        val payload = buildJsonObject {
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", profile.clientName)
                    put("clientVersion", profile.clientVersion)
                    put("hl", "en")
                    put("gl", "US")
                    put("osName", profile.osName)
                    put("osVersion", profile.osVersion)
                    profile.deviceMake?.let { put("deviceMake", it) }
                    profile.deviceModel?.let { put("deviceModel", it) }
                    profile.androidSdkVersion?.let { put("androidSdkVersion", it) }
                }
                profile.embedUrl?.let { embed ->
                    putJsonObject("thirdParty") {
                        put("embedUrl", embed)
                    }
                }
            }
        }

        val request = Request.Builder()
            .url(INNERTUBE_PLAYER_URL)
            .header("User-Agent", profile.userAgent)
            .header("Content-Type", "application/json")
            .header("X-YouTube-Client-Name", profile.clientIdHeader)
            .header("X-YouTube-Client-Version", profile.clientVersion)
            .header("Origin", "https://www.youtube.com")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val bodyText = httpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string() ?: return null
        }

        val root = runCatching { json.parseToJsonElement(bodyText).jsonObject }.getOrNull()
            ?: return null

        val playabilityStatus = root["playabilityStatus"] as? JsonObject
        val status = playabilityStatus?.str("status")
        if (status != null && status != "OK") return null

        val streamingData = root["streamingData"] as? JsonObject ?: return null

        // 1. Check muxed progressive MP4s (e.g. itag 22 = 720p H.264+AAC, itag 18 = 360p H.264+AAC)
        val muxedFormats = (streamingData["formats"] as? JsonArray)
            .orEmpty()
            .mapNotNull { parseFormatCandidate(it) }

        val bestMuxedHd = muxedFormats
            .filter { it.height in 480..720 && it.isAvc }
            .maxByOrNull { it.height * 10_000 + it.bitrate }
        if (bestMuxedHd != null) {
            return ResolvedTvTrailerStream(
                sourceKey = "yt:$videoId",
                kind = ResolvedTvTrailerStream.Kind.PROGRESSIVE,
                videoUrl = bestMuxedHd.url,
                userAgent = profile.userAgent,
                expiresAtMs = parseStreamExpiryMs(bestMuxedHd.url)
            )
        }

        // 2. Native HLS manifest (returned by IOS client — adaptive, muxed A/V, instant ExoPlayer start)
        val hlsUrl = streamingData.str("hlsManifestUrl")?.takeIf { it.startsWith("http") }
        if (hlsUrl != null) {
            return ResolvedTvTrailerStream(
                sourceKey = "yt:$videoId",
                kind = ResolvedTvTrailerStream.Kind.HLS,
                videoUrl = hlsUrl,
                userAgent = profile.userAgent,
                expiresAtMs = parseStreamExpiryMs(hlsUrl)
            )
        }

        // 3. Adaptive split H.264 <= 720p video + AAC audio (MergingMediaSource)
        // Preferred for Android TV hardware MediaCodec: crisp 720p with near-zero decode latency.
        val adaptiveFormats = (streamingData["adaptiveFormats"] as? JsonArray)
            .orEmpty()
            .mapNotNull { parseFormatCandidate(it) }

        val bestAudio = selectBestAudio(adaptiveFormats)
        val bestVideo = selectBestTvVideo(adaptiveFormats)
        if (bestVideo != null && bestAudio != null) {
            val expiry = minOf(parseStreamExpiryMs(bestVideo.url), parseStreamExpiryMs(bestAudio.url))
            return ResolvedTvTrailerStream(
                sourceKey = "yt:$videoId",
                kind = ResolvedTvTrailerStream.Kind.MERGED_VIDEO_AUDIO,
                videoUrl = bestVideo.url,
                audioUrl = bestAudio.url,
                userAgent = profile.userAgent,
                expiresAtMs = expiry
            )
        }

        // 4. Fallback muxed SD (itag 18 = 360p MP4 — single connection, ultra-reliable)
        val bestMuxedFallback = muxedFormats
            .filter { it.height in 240..720 }
            .maxByOrNull { it.height * 10_000 + it.bitrate }
        if (bestMuxedFallback != null) {
            return ResolvedTvTrailerStream(
                sourceKey = "yt:$videoId",
                kind = ResolvedTvTrailerStream.Kind.PROGRESSIVE,
                videoUrl = bestMuxedFallback.url,
                userAgent = profile.userAgent,
                expiresAtMs = parseStreamExpiryMs(bestMuxedFallback.url)
            )
        }

        return null
    }

    private fun fetchFromPiped(videoId: String, host: String): ResolvedTvTrailerStream? {
        val ua = "Mozilla/5.0 (Linux; Android 12; Android TV) AppleWebKit/537.36 Kestrel/1.0"
        val request = Request.Builder()
            .url("${host.trimEnd('/')}/streams/$videoId")
            .header("User-Agent", ua)
            .header("Accept", "application/json")
            .get()
            .build()

        val bodyText = httpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string() ?: return null
        }

        val root = runCatching { json.parseToJsonElement(bodyText).jsonObject }.getOrNull()
            ?: return null

        val hls = root.str("hls")?.takeIf { it.startsWith("http") }
        if (hls != null) {
            return ResolvedTvTrailerStream(
                sourceKey = "yt:$videoId",
                kind = ResolvedTvTrailerStream.Kind.HLS,
                videoUrl = hls,
                userAgent = ua,
                expiresAtMs = parseStreamExpiryMs(hls)
            )
        }

        val videoStreams = (root["videoStreams"] as? JsonArray).orEmpty().mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val url = obj.str("url")?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
            val height = obj.int("height") ?: 0
            val videoOnly = obj.bool("videoOnly") ?: true
            val mime = obj.str("mimeType").orEmpty().lowercase()
            val codec = obj.str("codec").orEmpty().lowercase()
            val bitrate = obj.int("bitrate") ?: 0
            PipedVideoCandidate(url, height, videoOnly, mime, codec, bitrate)
        }

        val muxed = videoStreams
            .filter { !it.videoOnly && it.height in 360..720 }
            .maxByOrNull { it.height * 10_000 + it.bitrate }
        if (muxed != null) {
            return ResolvedTvTrailerStream(
                sourceKey = "yt:$videoId",
                kind = ResolvedTvTrailerStream.Kind.PROGRESSIVE,
                videoUrl = muxed.url,
                userAgent = ua,
                expiresAtMs = parseStreamExpiryMs(muxed.url)
            )
        }

        val audioStreams = (root["audioStreams"] as? JsonArray).orEmpty().mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val url = obj.str("url")?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
            val mime = obj.str("mimeType").orEmpty().lowercase()
            val bitrate = obj.int("bitrate") ?: 0
            PipedAudioCandidate(url, mime, bitrate)
        }

        val bestVid = videoStreams
            .filter { it.height in 360..720 }
            .sortedWith(
                compareByDescending<PipedVideoCandidate> { it.codec.contains("avc") || it.mime.contains("mp4") }
                    .thenByDescending { it.height }
                    .thenByDescending { it.bitrate }
            )
            .firstOrNull()
        val bestAud = audioStreams
            .sortedWith(
                compareByDescending<PipedAudioCandidate> { it.mime.contains("mp4") || it.mime.contains("m4a") }
                    .thenByDescending { it.bitrate.coerceAtMost(160_000) }
            )
            .firstOrNull()

        if (bestVid != null && bestAud != null) {
            return ResolvedTvTrailerStream(
                sourceKey = "yt:$videoId",
                kind = ResolvedTvTrailerStream.Kind.MERGED_VIDEO_AUDIO,
                videoUrl = bestVid.url,
                audioUrl = bestAud.url,
                userAgent = ua,
                expiresAtMs = minOf(parseStreamExpiryMs(bestVid.url), parseStreamExpiryMs(bestAud.url))
            )
        }
        return null
    }

    private data class FormatCandidate(
        val url: String,
        val mimeType: String,
        val height: Int,
        val fps: Int,
        val bitrate: Int
    ) {
        val isVideo: Boolean get() = mimeType.startsWith("video/")
        val isAudio: Boolean get() = mimeType.startsWith("audio/")
        val isAvc: Boolean get() = mimeType.contains("avc1") || mimeType.contains("h264")
        val isVp9: Boolean get() = mimeType.contains("vp9") || mimeType.contains("vp09")
        val isAv1: Boolean get() = mimeType.contains("av01")
        val isAac: Boolean get() = mimeType.contains("mp4a") || mimeType.contains("audio/mp4")
    }

    private data class PipedVideoCandidate(
        val url: String,
        val height: Int,
        val videoOnly: Boolean,
        val mime: String,
        val codec: String,
        val bitrate: Int
    )

    private data class PipedAudioCandidate(
        val url: String,
        val mime: String,
        val bitrate: Int
    )

    private fun parseFormatCandidate(el: JsonElement): FormatCandidate? {
        val obj = el as? JsonObject ?: return null
        val url = obj.str("url")?.takeIf { it.startsWith("http") } ?: return null
        val mime = obj.str("mimeType").orEmpty().lowercase()
        if (mime.isEmpty()) return null
        return FormatCandidate(
            url = url,
            mimeType = mime,
            height = obj.int("height") ?: 0,
            fps = obj.int("fps") ?: 30,
            bitrate = obj.int("bitrate") ?: 0
        )
    }

    private fun selectBestTvVideo(formats: List<FormatCandidate>): FormatCandidate? {
        val videos = formats.filter { it.isVideo && it.height in 360..720 }
        if (videos.isEmpty()) {
            // If only lower/higher streams exist, avoid 4K/AV1 on TV preview
            return formats
                .filter { it.isVideo && it.height in 240..1080 && !it.isAv1 }
                .minByOrNull { kotlin.math.abs(it.height - 720) }
        }
        // Strictly prioritize H.264 (universal hardware MediaCodec on TV) -> VP9 -> avoid AV1
        return videos.sortedWith(
            compareByDescending<FormatCandidate> {
                when {
                    it.isAvc -> 3
                    it.isVp9 -> 2
                    !it.isAv1 -> 1
                    else -> 0
                }
            }
                .thenByDescending { it.height } // 720p > 480p > 360p
                .thenByDescending { if (it.fps <= 30) 1 else 0 } // 30fps starts faster & uses less TV GPU
                .thenBy { it.bitrate } // leaner bitrate = faster first frame
        ).firstOrNull()
    }

    private fun selectBestAudio(formats: List<FormatCandidate>): FormatCandidate? {
        val audios = formats.filter { it.isAudio }
        if (audios.isEmpty()) return null
        return audios.sortedWith(
            compareByDescending<FormatCandidate> { if (it.isAac) 2 else 1 }
                .thenByDescending { it.bitrate.coerceAtMost(140_000) }
        ).firstOrNull()
    }

    private fun parseStreamExpiryMs(url: String): Long {
        val fallback = System.currentTimeMillis() + ResolvedTvTrailerStream.DEFAULT_TTL_MS
        val match = EXPIRE_PARAM_REGEX.find(url) ?: return fallback
        val sec = match.groupValues[1].toLongOrNull() ?: return fallback
        // Subtract 2 minutes buffer so we never serve an almost-expired signed URL
        val computed = (sec * 1000L) - 120_000L
        return computed.coerceIn(
            System.currentTimeMillis() + 60_000L,
            System.currentTimeMillis() + 4 * 60 * 60 * 1000L
        )
    }

    private fun pruneCacheIfNeeded() {
        if (streamCache.size <= MAX_CACHE_ENTRIES) return
        val now = System.currentTimeMillis()
        streamCache.entries.removeIf { now >= it.value.expiresAtMs }
        if (streamCache.size > MAX_CACHE_ENTRIES) {
            val dropCount = streamCache.size - (MAX_CACHE_ENTRIES / 2)
            streamCache.keys.take(dropCount).forEach { streamCache.remove(it) }
        }
    }

    internal fun extractYouTubeId(raw: String): String? {
        if (raw.isBlank()) return null
        if (RAW_ID_REGEX.matches(raw)) return raw
        val match = YT_URL_ID_REGEX.find(raw) ?: return null
        return match.groupValues[1].takeIf { it.length == 11 }
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()

    private val RAW_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
    private val YT_URL_ID_REGEX = Regex(
        "(?:v=|youtu\\.be/|/embed/|/shorts/|/live/)([A-Za-z0-9_-]{11})"
    )
    private val EXPIRE_PARAM_REGEX = Regex("[?&]expire=(\\d+)")
}
