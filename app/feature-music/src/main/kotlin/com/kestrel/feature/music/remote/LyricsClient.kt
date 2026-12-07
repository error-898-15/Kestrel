// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.remote

import com.kestrel.feature.music.model.LyricsState
import com.kestrel.feature.music.model.SyncLyricLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Serializable
private data class LrcLibTrackDto(
    val id: Long = 0L,
    val trackName: String = "",
    val artistName: String = "",
    val albumName: String? = null,
    val duration: Double = 0.0,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null
)

@Singleton
class LyricsClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    suspend fun fetchLyrics(
        videoId: String,
        title: String,
        artist: String,
        durationSeconds: Int
    ): LyricsState = withContext(Dispatchers.IO) {
        val cleanedTitle = cleanTrackMetadata(title)
        val cleanedArtist = cleanArtistName(artist)

        val candidates = queryLrcLib(trackName = cleanedTitle, artistName = cleanedArtist)
            .ifEmpty { queryLrcLib(trackName = cleanedTitle, artistName = null) }
            .ifEmpty { queryLrcLib(query = "$cleanedArtist $cleanedTitle") }
            .ifEmpty { queryLrcLib(query = cleanedTitle) }

        if (candidates.isEmpty()) {
            return@withContext LyricsState(
                videoId = videoId,
                isLoading = false,
                error = "No lyrics found for this track"
            )
        }

        val best = pickBestMatch(candidates, cleanedTitle, cleanedArtist, durationSeconds)
        val synced = parseLrcLines(best?.syncedLyrics.orEmpty())
        val plain = best?.plainLyrics?.takeIf { it.isNotBlank() }

        LyricsState(
            videoId = videoId,
            isLoading = false,
            syncedLines = synced,
            plainLyrics = plain,
            error = if (synced.isEmpty() && plain == null) "Lyrics unavailable" else null
        )
    }

    private fun queryLrcLib(
        trackName: String? = null,
        artistName: String? = null,
        query: String? = null
    ): List<LrcLibTrackDto> = runCatching {
        val urlBuilder = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
        if (!query.isNullOrBlank()) urlBuilder.addQueryParameter("q", query)
        if (!trackName.isNullOrBlank()) urlBuilder.addQueryParameter("track_name", trackName)
        if (!artistName.isNullOrBlank()) urlBuilder.addQueryParameter("artist_name", artistName)

        val req = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", "KestrelMusic/1.0")
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching emptyList()
            val body = resp.body?.string().orEmpty()
            json.decodeFromString<List<LrcLibTrackDto>>(body)
                .filter { !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() }
        }
    }.getOrDefault(emptyList())

    private fun pickBestMatch(
        tracks: List<LrcLibTrackDto>,
        cleanTitle: String,
        cleanArtist: String,
        durationSeconds: Int
    ): LrcLibTrackDto? {
        return tracks.maxByOrNull { t ->
            var score = 0.0
            if (!t.syncedLyrics.isNullOrBlank()) score += 2.0
            if (durationSeconds > 0 && t.duration > 0) {
                val diff = abs(t.duration - durationSeconds)
                when {
                    diff <= 3.0 -> score += 2.0
                    diff <= 8.0 -> score += 1.0
                    diff > 20.0 -> score -= 1.5
                }
            }
            if (t.trackName.contains(cleanTitle, ignoreCase = true) ||
                cleanTitle.contains(t.trackName, ignoreCase = true)
            ) {
                score += 1.5
            }
            if (cleanArtist.isNotBlank() && (
                    t.artistName.contains(cleanArtist, ignoreCase = true) ||
                        cleanArtist.contains(t.artistName, ignoreCase = true)
                    )
            ) {
                score += 1.5
            }
            score
        }
    }

    private fun parseLrcLines(rawLrc: String): List<SyncLyricLine> {
        if (rawLrc.isBlank()) return emptyList()
        val timeRegex = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?]""")
        val out = mutableListOf<SyncLyricLine>()
        rawLrc.lineSequence().forEach { line ->
            val matches = timeRegex.findAll(line).toList()
            if (matches.isEmpty()) return@forEach
            val text = timeRegex.replace(line, "").trim()
            if (text.isEmpty()) return@forEach
            matches.forEach { m ->
                val mins = m.groupValues[1].toLongOrNull() ?: 0L
                val secs = m.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = m.groupValues[3]
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val ts = (mins * 60L + secs) * 1000L + millis
                out.add(SyncLyricLine(timestampMs = ts, text = text))
            }
        }
        return out.sortedBy { it.timestampMs }
    }

    private fun cleanTrackMetadata(raw: String): String {
        return raw
            .replace(Regex("""\((official\s*(music\s*)?video|lyric\s*video|audio|visualizer|hd|4k|Explicit)\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\[(official\s*(music\s*)?video|lyrics?|audio|mv|hd|4k)]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+(feat\.|ft\.)\s+.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
    }

    private fun cleanArtistName(raw: String): String {
        return raw
            .substringBefore(",")
            .substringBefore("&")
            .substringBefore("•")
            .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }
}
