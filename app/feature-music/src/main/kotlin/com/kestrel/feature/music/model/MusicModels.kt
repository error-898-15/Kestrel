// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.model

import androidx.compose.runtime.Immutable

enum class MusicItemType {
    SONG,
    VIDEO,
    ALBUM,
    PLAYLIST,
    ARTIST
}

@Immutable
data class MusicTrack(
    val videoId: String,
    val title: String,
    val artist: String,
    val artistId: String? = null,
    val albumTitle: String? = null,
    val albumId: String? = null,
    val thumbnailUrl: String = "",
    val durationSeconds: Int = 0,
    val isVideoSong: Boolean = false,
    val viewsText: String? = null,
    val isDownloaded: Boolean = false,
    val localFilePath: String? = null,
    val localSizeBytes: Long = 0L
) {
    val displaySubtitle: String
        get() = buildString {
            append(artist.ifBlank { "Unknown Artist" })
            if (!albumTitle.isNullOrBlank()) {
                append(" • ")
                append(albumTitle)
            }
        }
}

@Immutable
data class MusicCardItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String,
    val type: MusicItemType,
    val videoId: String? = null,
    val browseId: String? = null,
    val playlistId: String? = null,
    val artistId: String? = null,
    val params: String? = null,
    val durationSeconds: Int = 0,
    val viewsText: String? = null,
    val isDownloaded: Boolean = false
) {
    fun toTrackOrNull(): MusicTrack? {
        val vid = videoId ?: return null
        val parts = subtitle.split("•").map { it.trim() }.filter { it.isNotBlank() }
        val artistPart = parts.firstOrNull {
            !it.equals("Song", true) &&
                !it.equals("Video", true) &&
                !it.contains("views", true) &&
                !it.contains("plays", true) &&
                !it.contains(":")
        } ?: parts.firstOrNull() ?: subtitle
        val albumPart = parts.getOrNull(parts.indexOf(artistPart) + 1)?.takeIf {
            !it.contains(":") && !it.contains("views", true) && !it.contains("plays", true)
        }
        return MusicTrack(
            videoId = vid,
            title = title,
            artist = artistPart.ifBlank { "Unknown Artist" },
            artistId = artistId,
            albumTitle = albumPart,
            albumId = browseId?.takeIf { type == MusicItemType.ALBUM },
            thumbnailUrl = thumbnailUrl,
            durationSeconds = durationSeconds,
            isVideoSong = type == MusicItemType.VIDEO,
            viewsText = viewsText
        )
    }
}

@Immutable
data class MusicShelf(
    val id: String,
    val title: String,
    val strapline: String? = null,
    val browseId: String? = null,
    val params: String? = null,
    val items: List<MusicCardItem> = emptyList(),
    val isTwoColumnCompactList: Boolean = false
)

@Immutable
data class MusicMoodChip(
    val id: String,
    val title: String,
    val browseId: String? = null,
    val params: String? = null,
    val isLocalFilter: Boolean = false
)

@Immutable
data class MusicCollectionDetail(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val description: String = "",
    val thumbnailUrl: String = "",
    val itemType: MusicItemType = MusicItemType.PLAYLIST,
    val playlistId: String? = null,
    val tracks: List<MusicTrack> = emptyList(),
    val shelves: List<MusicShelf> = emptyList()
)

enum class MusicSearchFilter(val label: String, val innerTubeParams: String?) {
    ALL("Top", null),
    SONGS("Songs", "EgWKAQIIAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D"),
    VIDEOS("Videos", "EgWKAQIQAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D"),
    ALBUMS("Albums", "EgWKAQIYAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D"),
    PLAYLISTS("Playlists", "EgWKAQIoAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D"),
    ARTISTS("Artists", "EgWKAQIgAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D")
}

@Immutable
data class AudioQualityOption(
    val itag: Int = 0,
    val label: String,
    val subtitle: String,
    val codec: String,
    val bitrateKbps: Int,
    val sampleRateHz: Int = 48_000,
    val channelCount: Int = 2,
    val mimeType: String,
    val url: String,
    val contentLengthBytes: Long = 0L,
    val isHiRes: Boolean = false,
    val isHls: Boolean = false
) {
    /** Short codec name for UI, e.g. "OPUS" or "AAC". */
    val codecLabel: String
        get() = codec.trim().uppercase().ifBlank { "AUDIO" }

    /** Tier badge for toasts / chips, e.g. "Hi-Res" or "160 kbps". */
    val qualityBadge: String
        get() = when {
            isHiRes -> "Hi-Res"
            bitrateKbps > 0 -> "$bitrateKbps kbps"
            else -> "Hi-Res"
        }
}

@Immutable
data class ResolvedMusicStreams(
    val videoId: String,
    val audioUrl: String? = null,
    val audioMimeType: String? = null,
    val audioBitrateKbps: Int = 0,
    val audioSampleRateHz: Int = 48_000,
    val audioCodec: String = "OPUS",
    val audioChannels: Int = 2,
    val audioItag: Int = 0,
    val audioContentLengthBytes: Long = 0L,
    val audioQualityOptions: List<AudioQualityOption> = emptyList(),
    val videoUrl: String? = null,
    val videoAdaptiveUrl: String? = null,
    val audioHlsUrl: String? = null,
    val hlsVideoUrl: String? = null,
    val videoQualityLabel: String? = null,
    val resolvedVideoId: String? = null,
    val requestHeaders: Map<String, String> = emptyMap(),
    val clientTag: String = "",
    val expiresAtMs: Long = 0L,
    val durationSeconds: Int = 0,
    val title: String? = null,
    val author: String? = null,
    val thumbnailUrl: String? = null
)

@Immutable
data class SyncLyricLine(
    val timestampMs: Long,
    val text: String
)

@Immutable
data class LyricsState(
    val videoId: String? = null,
    val isLoading: Boolean = false,
    val syncedLines: List<SyncLyricLine> = emptyList(),
    val plainLyrics: String? = null,
    val error: String? = null
) {
    val hasAnyLyrics: Boolean get() = syncedLines.isNotEmpty() || !plainLyrics.isNullOrBlank()
}

enum class MusicRepeatMode {
    OFF,
    ALL,
    ONE
}

enum class EqPreset(val label: String, val bandOffsetsDb: List<Float>) {
    FLAT("Flat", listOf(0f, 0f, 0f, 0f, 0f)),
    BASS_BOOST("Bass Boost", listOf(6f, 4f, 0f, 1f, 2f)),
    POP("Pop", listOf(-1f, 2f, 4f, 3f, -1f)),
    ROCK("Rock", listOf(4f, 2f, -1f, 3f, 5f)),
    JAZZ("Jazz", listOf(3f, 1f, -1f, 2f, 4f)),
    VOCAL("Vocal Clarity", listOf(-2f, 0f, 4f, 5f, 2f)),
    ELECTRONIC("Electronic", listOf(5f, 3f, 0f, 2f, 5f)),
    CUSTOM("Custom", listOf(0f, 0f, 0f, 0f, 0f))
}

@Immutable
data class EqBandState(
    val index: Int,
    val centerFreqHz: Int,
    val levelDb: Float,
    val minDb: Float = -12f,
    val maxDb: Float = 12f
) {
    val freqLabel: String
        get() = if (centerFreqHz >= 1000) {
            "${centerFreqHz / 1000}kHz"
        } else {
            "${centerFreqHz}Hz"
        }
}

@Immutable
data class MusicPlayerUiState(
    val currentTrack: MusicTrack? = null,
    val queue: List<MusicTrack> = emptyList(),
    val queueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isResolvingStream: Boolean = false,
    val isResolvingVideo: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: MusicRepeatMode = MusicRepeatMode.OFF,
    val isVideoMode: Boolean = false,
    val hasVideoStream: Boolean = false,
    val videoQualityLabel: String? = null,
    val audioCodecLabel: String = "Hi-Res OPUS",
    val audioBitrateKbps: Int = 0,
    val audioSampleRateHz: Int = 48_000,
    val audioChannels: Int = 2,
    val audioContentLengthBytes: Long = 0L,
    val audioQualityOptions: List<AudioQualityOption> = emptyList(),
    val isCurrentLiked: Boolean = false,
    val volumeLevel: Float = 0.85f,
    val eqPreset: EqPreset = EqPreset.FLAT,
    val eqBands: List<EqBandState> = listOf(
        EqBandState(0, 60, 0f),
        EqBandState(1, 230, 0f),
        EqBandState(2, 910, 0f),
        EqBandState(3, 3600, 0f),
        EqBandState(4, 14000, 0f)
    ),
    val bassBoostStrength: Float = 0f,
    val loudnessGainDb: Float = 0f,
    val sleepTimerRemainingMs: Long? = null,
    val darkCinemaMode: Boolean = false,
    val relatedVideos: List<MusicCardItem> = emptyList(),
    val artistSummary: String = "",
    val sourceLabel: String = "Playing from Queue",
    val playlistTitle: String = "",
    val statusNotice: String? = null,
    val errorMessage: String? = null
)

/**
 * Upgrades low-resolution YouTube / YouTube Music thumbnail URLs (e.g. `=w120-h120-l90-rj`,
 * `hqdefault.jpg`, `mqdefault.jpg`) to crisp high-resolution artwork suitable for full-screen
 * Android TV and high-DPI phone music players.
 */
fun upgradeMusicArtworkUrl(rawUrl: String, targetSizePx: Int = 1200): String {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return ""
    // Google / YouTube Music square artwork CDN (lh3.googleusercontent.com / yt3.ggpht.com)
    if (trimmed.contains("googleusercontent.com", ignoreCase = true) ||
        trimmed.contains("ggpht.com", ignoreCase = true)
    ) {
        val base = trimmed.substringBefore("=")
        if (base.startsWith("http")) {
            return "$base=w$targetSizePx-h$targetSizePx-l90-rj"
        }
    }
    // YouTube video thumbnail CDN (i.ytimg.com / img.youtube.com)
    if (trimmed.contains("ytimg.com", ignoreCase = true) ||
        trimmed.contains("img.youtube.com", ignoreCase = true)
    ) {
        return trimmed
            .replace("/default.jpg", "/sddefault.jpg")
            .replace("/mqdefault.jpg", "/sddefault.jpg")
            .replace("/hqdefault.jpg", "/sddefault.jpg")
            .replace("/hq720.jpg", "/maxresdefault.jpg")
    }
    return trimmed
}
