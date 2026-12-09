// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.stremio

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class StremioCatalogExtra(
    val name: String = "",
    val isRequired: Boolean = false,
    val options: List<String> = emptyList(),
    val optionsLimit: Int? = null
)

@Serializable
data class StremioCatalogDescriptor(
    val type: String = "movie",
    val id: String = "top",
    val name: String = "",
    val genres: List<String> = emptyList(),
    val extra: List<StremioCatalogExtra> = emptyList(),
    val extraSupported: List<String> = emptyList(),
    val extraRequired: List<String> = emptyList()
) {
    fun declaredGenres(): List<String> {
        val fromExtra = extra
            .firstOrNull { it.name.equals("genre", ignoreCase = true) }
            ?.options
            .orEmpty()
        return (genres + fromExtra)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
    }

    fun isSearchOnly(): Boolean {
        return extraRequired.any { it.equals("search", ignoreCase = true) } ||
            extra.any { it.name.equals("search", ignoreCase = true) && it.isRequired }
    }

    fun requiresGenre(): Boolean {
        return extraRequired.any { it.equals("genre", ignoreCase = true) } ||
            extra.any { it.name.equals("genre", ignoreCase = true) && it.isRequired }
    }

    fun supportsSearch(): Boolean {
        if (extra.isEmpty() && extraSupported.isEmpty()) return true
        return extraSupported.any { it.equals("search", ignoreCase = true) } ||
            extra.any { it.name.equals("search", ignoreCase = true) }
    }

    fun supportsSkip(): Boolean {
        return extraSupported.any { it.equals("skip", ignoreCase = true) } ||
            extra.any { it.name.equals("skip", ignoreCase = true) }
    }
}

@Serializable
data class StremioManifestBehaviorHints(
    val configurable: Boolean = false,
    val configurationRequired: Boolean = false,
    val configurationURL: String? = null,
    val adult: Boolean = false
)

@Serializable
data class StremioConfigField(
    val key: String = "",
    val type: String = "text",
    val title: String = "",
    val default: JsonElement? = null,
    val required: Boolean = false,
    val options: List<JsonElement> = emptyList()
)

@Serializable
data class StremioAddonManifest(
    val id: String = "",
    val name: String = "",
    val version: String = "1.0.0",
    val description: String = "",
    val logo: String? = null,
    val types: List<String> = emptyList(),
    val idPrefixes: List<String> = emptyList(),
    val catalogs: List<StremioCatalogDescriptor> = emptyList(),
    val resources: List<JsonElement> = emptyList(),
    val behaviorHints: StremioManifestBehaviorHints? = null,
    val config: List<StremioConfigField> = emptyList()
)

@Serializable
data class StremioMetaPreview(
    val id: String = "",
    val type: String = "movie",
    val name: String = "",
    val poster: String? = null,
    val background: String? = null,
    val description: String? = null,
    val releaseInfo: String? = null,
    val imdbRating: String? = null,
    val genres: List<String> = emptyList()
)

@Serializable
data class StremioCatalogResponse(
    val metas: List<StremioMetaPreview> = emptyList()
)

@Serializable
data class StremioVideoEntry(
    val id: String = "",
    val title: String? = null,
    val name: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val thumbnail: String? = null,
    val overview: String? = null
)

@Serializable
data class StremioTrailerDto(
    val source: String = "",
    val type: String = "Trailer"
)

@Serializable
data class StremioMetaDetail(
    val id: String = "",
    val type: String = "movie",
    val name: String = "",
    val poster: String? = null,
    val background: String? = null,
    val logo: String? = null,
    val description: String? = null,
    val releaseInfo: String? = null,
    val runtime: String? = null,
    val imdbRating: String? = null,
    val director: JsonElement? = null,
    val genres: List<String> = emptyList(),
    val cast: List<String> = emptyList(),
    val trailers: List<StremioTrailerDto> = emptyList(),
    val trailerStreams: List<StremioStreamDto> = emptyList(),
    val videos: List<StremioVideoEntry> = emptyList()
)

@Serializable
data class StremioMetaResponse(
    val meta: StremioMetaDetail? = null
)

@Serializable
data class StremioSubtitleDto(
    val id: String? = null,
    val url: String = "",
    val lang: String = "und",
    val label: String? = null
)

@Serializable
data class StremioSubtitlesResponse(
    val subtitles: List<StremioSubtitleDto> = emptyList()
)

@Serializable
data class StremioProxyHeaders(
    val request: Map<String, String> = emptyMap()
)

@Serializable
data class StremioBehaviorHints(
    val proxyHeaders: StremioProxyHeaders? = null
)

@Serializable
data class StremioStreamDto(
    val name: String? = null,
    val title: String? = null,
    val description: String? = null,
    val url: String? = null,
    val ytId: String? = null,
    val externalUrl: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val subtitles: List<StremioSubtitleDto> = emptyList(),
    val behaviorHints: StremioBehaviorHints? = null
)

@Serializable
data class StremioStreamsResponse(
    val streams: List<StremioStreamDto> = emptyList()
)

/**
 * Normalized skip interval returned by a Stremio skip/intro/recap addon.
 */
data class StremioSkipSegment(
    val type: String,
    val startMs: Long,
    val endMs: Long,
    val label: String? = null
)
