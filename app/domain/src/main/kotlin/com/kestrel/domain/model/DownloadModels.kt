// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

@Serializable
data class DownloadTask(
    val id: String,
    val mediaId: String,
    val providerId: String,
    val providerName: String,
    val title: String,
    val mediaType: MediaType = MediaType.MOVIE,
    val episodeId: String? = null,
    val episodeLabel: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val posterUrl: String? = null,
    val streamUrl: String,
    val serverName: String,
    val qualityLabel: String = "Auto",
    val languageLabel: String = "Original",
    val format: StreamFormat = StreamFormat.OTHER,
    val headers: Map<String, String> = emptyMap(),
    val referer: String? = null,
    val localFilePath: String = "",
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val activeThreads: Int = 1,
    val totalSegments: Int = 0,
    val completedSegments: Int = 0,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val errorMessage: String? = null,
    val createdAtEpochMs: Long = 0L,
    val completedAtEpochMs: Long = 0L
) {
    val progressFraction: Float
        get() = when {
            status == DownloadStatus.COMPLETED -> 1f
            totalBytes > 0L -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            totalSegments > 0 -> (completedSegments.toFloat() / totalSegments.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

/**
 * Extracts normalized quality & audio/language metadata from StreamSource labels and URLs
 * so the High-Speed Download sheet can offer clean Quality, Language, and Server pickers.
 */
object StreamMetadataParser {

    fun parseQuality(source: StreamSource): String {
        val raw = "${source.qualityLabel} ${source.extractorName} ${source.url}".lowercase(Locale.US)
        return when {
            raw.contains("2160") || Regex("\\b4k\\b|\\buhd\\b").containsMatchIn(raw) -> "4K"
            raw.contains("1440") || raw.contains("2k") -> "1440p"
            raw.contains("1080") || raw.contains("fhd") -> "1080p"
            raw.contains("720") || Regex("\\bhd\\b").containsMatchIn(raw) -> "720p"
            raw.contains("480") || Regex("\\bsd\\b").containsMatchIn(raw) -> "480p"
            raw.contains("360") -> "360p"
            source.qualityLabel.isNotBlank() -> source.qualityLabel.trim()
            else -> "Auto"
        }
    }

    fun parseLanguage(source: StreamSource): String {
        val raw = "${source.extractorName} ${source.qualityLabel} ${source.providerName} ${source.url}".lowercase(Locale.US)
        return when {
            raw.contains("dual audio") || raw.contains("dual-audio") || raw.contains("multi audio") || raw.contains("multi-audio") -> "Dual Audio"
            Regex("\\bhindi\\b|\\bhin\\b").containsMatchIn(raw) -> "Hindi"
            Regex("\\bbengali\\b|\\bbangla\\b|\\bben\\b").containsMatchIn(raw) -> "Bengali"
            Regex("\\btamil\\b|\\btam\\b").containsMatchIn(raw) -> "Tamil"
            Regex("\\btelugu\\b|\\btel\\b").containsMatchIn(raw) -> "Telugu"
            Regex("\\benglish\\b|\\beng\\b").containsMatchIn(raw) -> "English"
            Regex("\\bjapanese\\b|\\bjpn\\b|\\braw\\b").containsMatchIn(raw) -> "Japanese"
            Regex("\\bkorean\\b|\\bkor\\b").containsMatchIn(raw) -> "Korean"
            Regex("\\bspanish\\b|\\besp\\b|\\blatino\\b").containsMatchIn(raw) -> "Spanish"
            Regex("\\bfrench\\b|\\bvf\\b|\\bvostfr\\b").containsMatchIn(raw) -> "French"
            Regex("\\bdub\\b|\\bdubbed\\b").containsMatchIn(raw) -> "DUB"
            Regex("\\bsub\\b|\\bsubbed\\b|\\besub\\b").containsMatchIn(raw) -> "SUB"
            else -> "Original"
        }
    }

    fun qualityRank(label: String): Int = when (label.uppercase(Locale.US)) {
        "4K", "2160P" -> 2160
        "1440P", "2K" -> 1440
        "1080P" -> 1080
        "720P" -> 720
        "480P" -> 480
        "360P" -> 360
        else -> 100
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 MB/s"
        val mbPerSec = bytesPerSec / (1024.0 * 1024.0)
        val kbPerSec = bytesPerSec / 1024.0
        return when {
            mbPerSec >= 1.0 -> String.format(Locale.US, "%.1f MB/s", mbPerSec)
            kbPerSec >= 1.0 -> String.format(Locale.US, "%.0f KB/s", kbPerSec)
            else -> "$bytesPerSec B/s"
        }
    }
}
