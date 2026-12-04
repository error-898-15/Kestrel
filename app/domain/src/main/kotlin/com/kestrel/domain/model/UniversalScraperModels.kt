// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class UniversalScraperSelectors(
    val cardSelector: String = "article.latestPost, .post-cards article, .items .item, .TPost, .listupd .bs, .bsx, article.post, .grid > div",
    val titleSelector: String = "h2.title, h2.entry-title, h3.entry-title, .data h3, .tt, h3, h2, a[title]",
    val linkSelector: String = "a[href]",
    val posterSelector: String = "img",
    val yearSelector: String = ".year, .Year, .date, time, span",
    val qualitySelector: String = ".quality, .Qlty, .typez, .badge",
    val episodeSelector: String = ".episodios li a, .eplister li a, .episodes-list a, a[href*=\"episode\"], a[href*=\"/watch/\"]",
    val plotSelector: String = ".wp-content p, .entry-content p, .synopsis, [itemprop=\"description\"]"
)

@Serializable
data class UniversalScraperSite(
    val id: String,
    val name: String,
    val baseUrl: String,
    val searchUrlTemplate: String,
    val engineType: String = "Universal Heuristic",
    val language: String = "multi",
    val mediaTypeHint: MediaType = MediaType.MOVIE,
    val enabled: Boolean = true,
    val adBlockEnabled: Boolean = true,
    val stripRedirects: Boolean = true,
    val useWpJsonFallback: Boolean = true,
    val customHeaders: Map<String, String> = emptyMap(),
    val selectors: UniversalScraperSelectors = UniversalScraperSelectors(),
    val createdAtEpochMs: Long = 0L,
    val lastTestedEpochMs: Long? = null,
    val lastItemCount: Int = 0
)

@Serializable
data class UniversalScraperInspectResult(
    val site: UniversalScraperSite,
    val previewItems: List<MediaSummary> = emptyList(),
    val blockedAdsCount: Int = 0,
    val detectedFeatures: List<String> = emptyList()
)

@Serializable
data class UniversalScraperTestResult(
    val ok: Boolean,
    val catalogCount: Int = 0,
    val searchCount: Int = 0,
    val detailsOk: Boolean = false,
    val streamsCount: Int = 0,
    val blockedAdsCount: Int = 0,
    val sampleTitle: String? = null,
    val sampleStreamUrl: String? = null,
    val durationMs: Long = 0L,
    val notes: List<String> = emptyList()
)

data class UniversalScraperPreset(
    val name: String,
    val url: String,
    val mediaTypeHint: MediaType,
    val subtitle: String
)

object UniversalScraperPresets {
    val referenceSites: List<UniversalScraperPreset> = listOf(
        UniversalScraperPreset(
            name = "AnimeSalt",
            url = "https://animesalt.cx/",
            mediaTypeHint = MediaType.ANIME,
            subtitle = "Anime & cartoon catalog with multi-episode lists"
        ),
        UniversalScraperPreset(
            name = "BollyFlix",
            url = "https://bollyflix.deal/",
            mediaTypeHint = MediaType.MOVIE,
            subtitle = "Movies & web series hub with multi-quality mirrors"
        ),
        UniversalScraperPreset(
            name = "AnimeDekho",
            url = "https://animedekho.tv/",
            mediaTypeHint = MediaType.ANIME,
            subtitle = "Hindi/subbed anime episodes and player embeds"
        ),
        UniversalScraperPreset(
            name = "4KHDHub",
            url = "https://4khdhub.one/",
            mediaTypeHint = MediaType.MOVIE,
            subtitle = "4K & 1080p movie and series mirror hub"
        )
    )
}
