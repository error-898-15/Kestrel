// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import android.net.Uri
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaType
import com.kestrel.pluginhost.stremio.StremioAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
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
 * Resolves real Opening / Ending / Recap / Intro / Outro / Credits timestamps for Anime & TV using:
 * 1. Installed Stremio Skip / Anime-Skip / IntroDB addons (when present)
 * 2. AniSkip v2 API (for Anime via Jikan MAL ID resolution — OP, ED, Mixed-OP, Mixed-ED, Recap)
 * 3. IntroDB API (for TV Series via IMDb ID or Cinemeta lookup)
 * 4. Smart heuristic fallback windows when community timestamps are unavailable
 */
object SkipSegmentsClient {

    private val malIdCache = ConcurrentHashMap<String, Int>()
    private val imdbIdCache = ConcurrentHashMap<String, String>()
    private val segmentsCache = ConcurrentHashMap<String, List<SkipSegment>>()
    private val imdbRegex = Regex("tt\\d{6,9}")
    private val malRegex = Regex("""mal:(\d{1,9})""", RegexOption.IGNORE_CASE)
    private val kitsuRegex = Regex("""(kitsu:\d{1,9}(?::\d+)?)""", RegexOption.IGNORE_CASE)

    suspend fun fetchSegments(
        okHttpClient: OkHttpClient,
        details: MediaDetails,
        episode: Episode?,
        durationHintMs: Long = 0L,
        stremioSkipAddons: List<StremioAdapter> = emptyList()
    ): List<SkipSegment> = withContext(Dispatchers.IO) {
        if (episode == null) return@withContext emptyList()
        val epNumber = episode.episodeNumber ?: inferEpisodeNumber(episode.name) ?: return@withContext emptyList()
        val season = episode.season ?: 1
        val addonSig = stremioSkipAddons.joinToString(",") { it.providerId }
        val cacheKey = "${details.id}|${details.title}|s${season}e${epNumber}|$addonSig"
        segmentsCache[cacheKey]?.let { return@withContext it }

        val fastClient = okHttpClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()

        val isAnime = details.type == MediaType.ANIME ||
            details.type == MediaType.OVA ||
            details.providerName.contains("anime", ignoreCase = true) ||
            details.url.contains("kitsu:", ignoreCase = true) ||
            details.url.contains("mal:", ignoreCase = true) ||
            details.url.contains("anilist:", ignoreCase = true) ||
            details.tags.any {
                it.equals("anime", ignoreCase = true) ||
                    it.equals("animation", ignoreCase = true)
            }

        val result = mutableListOf<SkipSegment>()

        val imdbId = runCatching {
            extractImdbId(details, episode) ?: resolveImdbIdViaCinemeta(fastClient, details.title)
        }.getOrNull()

        val malId = if (isAnime) {
            runCatching {
                extractMalId(details, episode) ?: resolveMalId(fastClient, details.title)
            }.getOrNull()
        } else {
            null
        }

        // 1. Query any installed Stremio Skip / Anime-Skip addons first
        if (stremioSkipAddons.isNotEmpty()) {
            val stremioType = if (isAnime) "anime" else "series"
            val candidateIds = buildList {
                if (imdbId != null) add("$imdbId:$season:$epNumber")
                if (malId != null) add("mal:$malId:$epNumber")
                extractKitsuId(details, episode)?.let { raw ->
                    add(if (raw.count { it == ':' } >= 2) raw else "$raw:$epNumber")
                }
            }.distinct()

            if (candidateIds.isNotEmpty()) {
                val fromAddons = supervisorScope {
                    stremioSkipAddons.take(4).map { addon ->
                        async {
                            val effectiveType = if (stremioType == "anime" && !addon.supportsType("anime")) "series" else stremioType
                            val collected = mutableListOf<SkipSegment>()
                            for (cid in candidateIds) {
                                val rawSegs = runCatching {
                                    addon.fetchSkipSegmentsForId(effectiveType, cid, 5_000L)
                                }.getOrDefault(emptyList())
                                if (rawSegs.isNotEmpty()) {
                                    rawSegs.forEach { seg ->
                                        val mappedType = when (seg.type.lowercase(Locale.US)) {
                                            "recap" -> SkipSegmentType.RECAP
                                            "intro" -> SkipSegmentType.INTRO
                                            "outro" -> SkipSegmentType.OUTRO
                                            "credits" -> SkipSegmentType.CREDITS
                                            else -> null
                                        } ?: return@forEach
                                        val label = seg.label ?: defaultLabelFor(mappedType, isAnime)
                                        collected += SkipSegment(
                                            type = mappedType,
                                            startMs = seg.startMs,
                                            endMs = seg.endMs,
                                            label = label,
                                            isHeuristic = false
                                        )
                                    }
                                    break
                                }
                            }
                            collected
                        }
                    }.awaitAll().flatten()
                }
                result += fromAddons
            }
        }

        // 2. Query AniSkip v2 for Anime (OP, Mixed-OP, ED, Mixed-ED, Recap)
        if (isAnime && malId != null) {
            runCatching {
                result += fetchAniSkip(fastClient, malId, epNumber, durationHintMs)
            }
        }

        // 3. Query IntroDB for TV series / fallback when AniSkip has no timestamps
        if (result.isEmpty() && imdbId != null) {
            runCatching {
                result += fetchIntroDb(fastClient, imdbId, season, epNumber, isAnime)
            }
        }

        val sorted = result
            .filter { it.endMs > it.startMs + 2_000L }
            .distinctBy { it.type to (it.startMs / 3_000L) }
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

    private fun defaultLabelFor(type: SkipSegmentType, isAnime: Boolean): String = when (type) {
        SkipSegmentType.RECAP -> "Skip Recap"
        SkipSegmentType.INTRO -> if (isAnime) "Skip Opening" else "Skip Intro"
        SkipSegmentType.OUTRO -> if (isAnime) "Skip Ending" else "Skip Outro"
        SkipSegmentType.CREDITS -> "Skip Credits"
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
                val skipType = item.optString("skipType").lowercase(Locale.US)
                val interval = item.optJSONObject("interval") ?: continue
                val startMs = (interval.optDouble("startTime", -1.0) * 1000.0).toLong()
                val endMs = (interval.optDouble("endTime", -1.0) * 1000.0).toLong()
                if (startMs < 0L || endMs <= startMs) continue
                val (type, label) = when (skipType) {
                    "op", "mixed-op" -> SkipSegmentType.INTRO to "Skip Opening"
                    "ed", "mixed-ed" -> SkipSegmentType.OUTRO to "Skip Ending"
                    "recap" -> SkipSegmentType.RECAP to "Skip Recap"
                    else -> continue
                }
                out.add(SkipSegment(type = type, startMs = startMs, endMs = endMs, label = label))
            }
            return out
        }
    }

    private fun fetchIntroDb(
        client: OkHttpClient,
        imdbId: String,
        season: Int,
        episode: Int,
        isAnime: Boolean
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
                    out.add(
                        SkipSegment(
                            type = type,
                            startMs = startMs,
                            endMs = endMs,
                            label = defaultLabelFor(type, isAnime)
                        )
                    )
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
        val cleanTitle = title
            .replace(Regex("""\(\d{4}\)"""), " ")
            .replace(Regex("""\b(?:dub|sub|uncensored)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val key = cleanTitle.lowercase(Locale.US)
        if (key.isBlank()) return null
        malIdCache[key]?.let { return it }
        val url = "https://api.jikan.moe/v4/anime?q=${Uri.encode(cleanTitle)}&limit=3&sfw=false"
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

    private fun extractImdbId(details: MediaDetails, episode: Episode?): String? {
        imdbRegex.find(details.id)?.value?.let { return it }
        imdbRegex.find(details.url)?.value?.let { return it }
        episode?.dataUrl?.let { imdbRegex.find(it)?.value }?.let { return it }
        return null
    }

    private fun extractMalId(details: MediaDetails, episode: Episode?): Int? {
        malRegex.find(details.url)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        episode?.dataUrl?.let { malRegex.find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }?.let { return it }
        return null
    }

    private fun extractKitsuId(details: MediaDetails, episode: Episode?): String? {
        kitsuRegex.find(details.url)?.groupValues?.getOrNull(1)?.let { return it }
        episode?.dataUrl?.let { kitsuRegex.find(it)?.groupValues?.getOrNull(1) }?.let { return it }
        return null
    }

    private fun resolveImdbIdViaCinemeta(client: OkHttpClient, title: String): String? {
        val key = title.trim().lowercase(Locale.US)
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
