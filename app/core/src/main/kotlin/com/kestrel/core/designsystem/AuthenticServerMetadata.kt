// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import java.util.Locale

data class AuthenticServerMetadata(
    val primaryLabel: String,
    val releaseGroupOrServer: String?,
    val resolutionBadge: String?,
    val normalizedResolutionKey: String?,
    val releaseTitle: String,
    val providerName: String,
    val sizeLabel: String?,
    val seedersLabel: String?,
    val codecAndContainerTags: List<String>,
    val languageOrAudioLabel: String?,
    val subtitleLabel: String?
)

/**
 * Extracts ONLY authentic metadata actually present on [StreamSource] (from the provider/extractor).
 * Never generates, guesses, or invents fake resolution, size, seeder, language, or codec tags.
 */
object AuthenticServerMetadataParser {

    private val resolutionExactRegex = Regex(
        "\\b(\\d{3,4}x\\d{3,4}|2160p|1440p|1080p|720p|540p|480p|360p|4K|UHD|FHD)\\b",
        RegexOption.IGNORE_CASE
    )
    private val bracketGroupRegex = Regex("^\\[([^\\]]+)]")
    private val sizeRegex = Regex("\\b(\\d+(?:\\.\\d+)?\\s*(?:GiB|MiB|GB|MB|TB))\\b", RegexOption.IGNORE_CASE)
    private val seedersRegex = Regex("\\b(\\d+)\\s*seeders?\\b", RegexOption.IGNORE_CASE)
    private val batchRegex = Regex("\\b(batch|complete|01-\\d+|s\\d+\\s*complete)\\b", RegexOption.IGNORE_CASE)

    fun parse(source: StreamSource, episode: Episode? = null): AuthenticServerMetadata {
        val rawExtractor = source.extractorName.trim()
        val rawQuality = source.qualityLabel.trim()
        val rawProvider = source.providerName.trim()

        // 1. Primary card label: Batch if explicitly batch, Episode N if episode present, else original extractor name
        val primaryLabel = when {
            batchRegex.containsMatchIn(rawExtractor) -> "Batch"
            episode?.episodeNumber != null -> "Episode ${episode.episodeNumber}"
            episode?.name?.isNotBlank() == true -> episode.name
            rawExtractor.isNotBlank() -> rawExtractor.substringBefore(" • ").trim()
            else -> rawProvider.ifBlank { "Stream" }
        }

        // 2. Release group or server name (strictly from real extractorName if distinct from primaryLabel)
        val bracketGroup = bracketGroupRegex.find(rawExtractor)?.groupValues?.getOrNull(1)?.trim()
        val bulletPrefix = rawExtractor.split(" • ").firstOrNull()?.trim()
        val releaseGroupOrServer = when {
            !bracketGroup.isNullOrBlank() && !bracketGroup.equals(primaryLabel, ignoreCase = true) -> bracketGroup
            !bulletPrefix.isNullOrBlank() &&
                !bulletPrefix.equals(primaryLabel, ignoreCase = true) &&
                bulletPrefix.length <= 28 -> bulletPrefix
            rawProvider.isNotBlank() && !rawProvider.equals(primaryLabel, ignoreCase = true) -> rawProvider
            else -> null
        }

        // 3. Resolution badge: ONLY when qualityLabel is non-Auto/non-blank or resolution is explicitly in extractorName
        val explicitQuality = rawQuality.takeIf {
            it.isNotBlank() &&
                !it.equals("Auto", ignoreCase = true) &&
                !it.equals("Unknown", ignoreCase = true)
        }
        val matchedRes = resolutionExactRegex.find(rawExtractor)?.groupValues?.getOrNull(1)?.trim()
        val resolutionBadge = explicitQuality ?: matchedRes
        val normalizedResKey = normalizeResolutionKey(resolutionBadge)

        // 4. Optional real size & seeders ONLY if explicitly present in provider's string
        val sizeLabel = sizeRegex.find(rawExtractor)?.groupValues?.getOrNull(1)?.trim()
        val seedersLabel = seedersRegex.find(rawExtractor)?.groupValues?.getOrNull(1)?.let { "$it seeders" }

        // 5. Authentic codec / audio / container tokens explicitly present in extractorName or StreamFormat
        val tags = buildList {
            val upper = rawExtractor.uppercase(Locale.US)
            when {
                upper.contains("HEVC") || upper.contains("H.265") || upper.contains("H265") || upper.contains("X265") -> add("HEVC")
                upper.contains("AVC") || upper.contains("H.264") || upper.contains("H264") || upper.contains("X264") -> add("AVC")
                upper.contains("AV1") -> add("AV1")
            }
            when {
                upper.contains("DDP") || upper.contains("E-AC3") || upper.contains("EAC3") -> add("DDP")
                upper.contains("AAC") -> add("AAC")
                upper.contains("FLAC") -> add("FLAC")
                upper.contains("OPUS") -> add("OPUS")
                upper.contains("AC3") -> add("AC3")
            }
            if (upper.contains("10BIT") || upper.contains("10-BIT") || upper.contains("HI10P")) add("10bit")
            if (upper.contains("HDR10+")) add("HDR10+")
            else if (upper.contains("HDR10") || upper.contains("HDR")) add("HDR")
            if (upper.contains("DOLBY VISION") || Regex("\\bDV\\b").containsMatchIn(upper)) add("DV")

            if (source.format != StreamFormat.OTHER) {
                val fmt = source.format.name
                if (none { it.equals(fmt, ignoreCase = true) }) add(fmt)
            } else {
                when {
                    upper.contains(".MKV") || Regex("\\bMKV\\b").containsMatchIn(upper) -> add("MKV")
                    upper.contains(".MP4") || Regex("\\bMP4\\b").containsMatchIn(upper) -> add("MP4")
                }
            }
        }.distinct()

        // 6. Authentic audio / language label ONLY when present in extractorName
        val upperText = rawExtractor.uppercase(Locale.US)
        val languageOrAudioLabel = when {
            upperText.contains("DUAL AUDIO") || upperText.contains("DUAL-AUDIO") -> "Original + Dub"
            upperText.contains("MULTI AUDIO") || upperText.contains("MULTI-AUDIO") -> "Multi Audio"
            Regex("\\bDUB(?:BED)?\\b").containsMatchIn(upperText) -> "Dub"
            Regex("\\bSUBFRENCH\\b|\\bVOSTFR\\b").containsMatchIn(upperText) -> "VOSTFR"
            else -> null
        }

        // 7. Authentic subtitle info ONLY when source.subtitles is non-empty or explicit subtitle tag exists
        val subtitleLabel = when {
            upperText.contains("MULTISUB") || upperText.contains("MULTI-SUB") || upperText.contains("MULTI SUB") -> "Multi Subs"
            source.subtitles.size > 1 -> "${source.subtitles.size} Subs"
            source.subtitles.size == 1 -> {
                val lang = source.subtitles.first().language.trim()
                if (lang.isNotEmpty()) "$lang Sub" else "Sub"
            }
            Regex("\\b(?:ESUB|ENG SUB|SUBBED)\\b").containsMatchIn(upperText) -> "Subs"
            else -> null
        }

        return AuthenticServerMetadata(
            primaryLabel = primaryLabel,
            releaseGroupOrServer = releaseGroupOrServer,
            resolutionBadge = resolutionBadge,
            normalizedResolutionKey = normalizedResKey,
            releaseTitle = rawExtractor.ifBlank { rawProvider.ifBlank { source.url } },
            providerName = rawProvider,
            sizeLabel = sizeLabel,
            seedersLabel = seedersLabel,
            codecAndContainerTags = tags,
            languageOrAudioLabel = languageOrAudioLabel,
            subtitleLabel = subtitleLabel
        )
    }

    fun normalizeResolutionKey(raw: String?): String? {
        val clean = raw?.trim()?.lowercase(Locale.US) ?: return null
        return when {
            clean.contains("2160") || clean.contains("4k") || clean.contains("uhd") -> "2160p"
            clean.contains("1440") || clean.contains("2k") -> "1440p"
            clean.contains("1080") || clean == "fhd" -> "1080p"
            clean.contains("720") || clean == "hd" -> "720p"
            clean.contains("540") -> "540p"
            clean.contains("480") || clean == "sd" -> "480p"
            clean.contains("360") -> "360p"
            else -> null
        }
    }
}
