// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import android.net.Uri
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class SkipSegmentType(val defaultLabel: String) {
    RECAP("Skip Recap"),
    INTRO("Skip Intro"),
    OUTRO("Skip Outro"),
    CREDITS("Skip Credits")
}

data class SkipSegment(
    val type: SkipSegmentType,
    val startMs: Long,
    val endMs: Long,
    val label: String = type.defaultLabel,
    val isHeuristic: Boolean = false
)

/**
 * Resolves real Intro / Outro / Recap / Credits timestamps for TV episodes & Anime using:
 * 1. AniSkip v2 API (for Anime via Jikan MAL ID resolution)
 * 2. IntroDB API (for TV Series via IMDb ID or Cinemeta lookup)
 * 3. Smart heuristic fallback windows when community timestamps are unavailable
 */
object SkipSegmentsClient {
    private val malIdCache = ConcurrentHashMap<String, Int>()
    private val imdbIdCache = ConcurrentHashMap<String, String>()
    private val segmentsCache = ConcurrentHashMap<String, List<SkipSegment>>()
    private val imdbRegex = Regex("tt\\d{6,9}")

    suspend fun fetchSegments(
        okHttpClient: OkHttpClient,
        details: MediaDetails,
        episode: Episode?,
        durationHintMs: Long = 0L
    ): List<SkipSegment> = withContext(Dispatchers.IO) {
        if (episode == null) return@withContext emptyList()
        val epNumber = episode.episodeNumber ?: inferEpisodeNumber(episode.name) ?: return@withContext emptyList()
        val season = episode.season ?: 1
        val cacheKey = "${details.id}|${details.title}|s${season}e${epNumber}"
        segmentsCache[cacheKey]?.let { return@withContext it }

        val fastClient = okHttpClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()

        val result = mutableListOf<SkipSegment>()
        val isAnime = details.type == MediaType.ANIME ||
            details.type == MediaType.OVA ||
            details.providerName.contains("anime", ignoreCase = true) ||
            details.tags.any { it.equals("anime", ignoreCase = true) }

        if (isAnime) {
            runCatching {
                val malId = resolveMalId(fastClient, details.title)
                if (malId != null) {
                    result += fetchAniSkip(fastClient, malId, epNumber, durationHintMs)
                }
            }
        }

        if (result.isEmpty()) {
            runCatching {
                val imdbId = extractImdbId(details) ?: resolveImdbIdViaCinemeta(fastClient, details.title)
                if (imdbId != null) {
                    result += fetchIntroDb(fastClient, imdbId, season, epNumber)
                }
            }
        }

        val sorted = result
            .filter { it.endMs > it.startMs + 2_000L }
            .distinctBy { it.type }
            .sortedBy { it.startMs }
        if (sorted.isNotEmpty()) {
            segmentsCache[cacheKey] = sorted
        }
        sorted
    }

    /**
     * Merges API-provided skip segments with safe heuristic fallback windows for episodes so the
     * Skip Intro / Skip Outro controls remain reliably usable even when an episode has no
     * community timestamps yet.
     */
    fun mergeWithFallbacks(
        apiSegments: List<SkipSegment>,
        durationMs: Long,
        isEpisode: Boolean
    ): List<SkipSegment> {
        if (!isEpisode) return apiSegments
        val out = apiSegments.toMutableList()
        val hasIntro = out.any { it.type == SkipSegmentType.INTRO }
        val hasOutroOrCredits = out.any { it.type == SkipSegmentType.OUTRO || it.type == SkipSegmentType.CREDITS }

        if (!hasIntro && durationMs >= 240_000L) {
            // Standard TV / anime opening window (5s .. 2m 45s); skips +85s on trigger
            out.add(
                SkipSegment(
                    type = SkipSegmentType.INTRO,
                    startMs = 5_000L,
                    endMs = 165_000L,
                    label = "Skip Intro",
                    isHeuristic = true
                )
            )
        }
        if (!hasOutroOrCredits && durationMs >= 480_000L) {
            val outroStart = (durationMs - 95_000L).coerceAtLeast(durationMs / 2L)
            val outroEnd = (durationMs - 4_000L).coerceAtLeast(outroStart + 10_000L)
            out.add(
                SkipSegment(
                    type = SkipSegmentType.OUTRO,
                    startMs = outroStart,
                    endMs = outroEnd,
                    label = "Skip Outro",
                    isHeuristic = true
                )
            )
        }
        return out.sortedBy { it.startMs }
    }

    private fun fetchAniSkip(
        client: OkHttpClient,
        malId: Int,
        episodeNumber: Int,
        durationMs: Long
    ): List<SkipSegment> {
        val lenSec = (durationMs / 1000L).coerceAtLeast(0L)
        val url = "https://api.aniskip.com/v2/skip-times/$malId/$episodeNumber" +
            "?types[]=op&types[]=ed&types[]=recap&types[]=mixed-op&types[]=mixed-ed&episodeLength=$lenSec"
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string() ?: return emptyList()
            val root = JSONObject(body)
            if (!root.optBoolean("found", false)) return emptyList()
            val arr = root.optJSONArray("results") ?: return emptyList()
            val out = mutableListOf<SkipSegment>()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val skipType = item.optString("skipType").lowercase()
                val interval = item.optJSONObject("interval") ?: continue
                val startMs = (interval.optDouble("startTime", -1.0) * 1000.0).toLong()
                val endMs = (interval.optDouble("endTime", -1.0) * 1000.0).toLong()
                if (startMs < 0L || endMs <= startMs) continue
                val type = when (skipType) {
                    "op", "mixed-op" -> SkipSegmentType.INTRO
                    "ed", "mixed-ed" -> SkipSegmentType.OUTRO
                    "recap" -> SkipSegmentType.RECAP
                    else -> continue
                }
                out.add(SkipSegment(type = type, startMs = startMs, endMs = endMs))
            }
            return out
        }
    }

    private fun fetchIntroDb(
        client: OkHttpClient,
        imdbId: String,
        season: Int,
        episode: Int
    ): List<SkipSegment> {
        val url = "https://api.introdb.app/segments?imdb_id=${Uri.encode(imdbId)}&season=$season&episode=$episode"
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string() ?: return emptyList()
            val root = JSONObject(body)
            val out = mutableListOf<SkipSegment>()

            fun parseObject(key: String, type: SkipSegmentType) {
                val seg = root.optJSONObject(key) ?: return
                val startMs = seg.optLong("start_ms", -1L).takeIf { it >= 0L }
                    ?: (seg.optDouble("start_sec", -1.0) * 1000.0).toLong()
                val endMs = seg.optLong("end_ms", -1L).takeIf { it > 0L }
                    ?: (seg.optDouble("end_sec", -1.0) * 1000.0).toLong()
                if (startMs >= 0L && endMs > startMs + 2_000L) {
                    out.add(SkipSegment(type = type, startMs = startMs, endMs = endMs))
                }
            }

            parseObject("recap", SkipSegmentType.RECAP)
            parseObject("intro", SkipSegmentType.INTRO)
            parseObject("outro", SkipSegmentType.OUTRO)
            parseObject("credits", SkipSegmentType.CREDITS)
            return out
        }
    }

    private fun resolveMalId(client: OkHttpClient, title: String): Int? {
        val key = title.trim().lowercase()
        if (key.isBlank()) return null
        malIdCache[key]?.let { return it }
        val url = "https://api.jikan.moe/v4/anime?q=${Uri.encode(title.trim())}&limit=3&sfw=false"
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            val data = JSONObject(body).optJSONArray("data") ?: return null
            if (data.length() == 0) return null
            val first = data.optJSONObject(0) ?: return null
            val malId = first.optInt("mal_id", 0)
            if (malId > 0) {
                malIdCache[key] = malId
                return malId
            }
            return null
        }
    }

    private fun extractImdbId(details: MediaDetails): String? {
        imdbRegex.find(details.id)?.value?.let { return it }
        imdbRegex.find(details.url)?.value?.let { return it }
        return null
    }

    private fun resolveImdbIdViaCinemeta(client: OkHttpClient, title: String): String? {
        val key = title.trim().lowercase()
        if (key.isBlank()) return null
        imdbIdCache[key]?.let { return it }
        val url = "https://v3-cinemeta.strem.io/catalog/series/top/search=${Uri.encode(title.trim())}.json"
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string() ?: return null
            val metas = JSONObject(body).optJSONArray("metas") ?: return null
            for (i in 0 until minOf(metas.length(), 4)) {
                val meta = metas.optJSONObject(i) ?: continue
                val id = meta.optString("imdb_id").ifBlank { meta.optString("id") }
                if (imdbRegex.matches(id)) {
                    imdbIdCache[key] = id
                    return id
                }
            }
            return null
        }
    }

    private fun inferEpisodeNumber(name: String): Int? {
        val match = Regex("(?:ep(?:isode)?\\s*#?|e)(\\d{1,4})", RegexOption.IGNORE_CASE).find(name)
            ?: Regex("^(\\d{1,4})\\b").find(name.trim())
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()
    }
}
