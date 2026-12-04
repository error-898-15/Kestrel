// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class UniversalScraperSelectors(
    val cardSelector: String = "article.post, ul.post-lst li, .items .item, .listupd .bs, .ml-item, .film_list-wrap .flw-item, .post-cards article, .movie-card, .grid > article, [class*='card']",
    val titleSelector: String = "h2.entry-title, h2.title, h3.title, .entry-title, .Title, .tt, .film-name, .title, h2, h3, h4, a[title]",
    val linkSelector: String = "a.lnk-blk[href], a[href]",
    val posterSelector: String = "img, picture source, figure img, .poster img, .post-thumbnail img, [data-bg], [style*='background']",
    val yearSelector: String = ".year, .Year, .date, .post-date, .fdi-item, time, span",
    val qualitySelector: String = ".quality, .Qlty, .mli-quality, .tick-quality, .badge, .typez, .tag",
    val plotSelector: String = ".entry-content p, .description, .synopsis, .wp-content p, .film-description, .desc, meta[name='description']",
    val episodeSelector: String = "ul#episode_by_temp li, #seasons .se-c ul.episodios li, .episodios li, .eplister ul li, .episodes-list li, .ss-list a, .ep-item, .episode-item, a[href*='episode']"
)

@Serializable
data class UniversalScraperCategory(
    val name: String,
    val url: String
)

@Serializable
data class UniversalScraperSite(
    val id: String,
    val name: String,
    val baseUrl: String,
    val searchUrlTemplate: String = "",
    val paginationTemplate: String = "",
    val iconUrl: String? = null,
    val engineType: String = "Universal Heuristic",
    val language: String = "en",
    val mediaTypeHint: MediaType = MediaType.MOVIE,
    val enabled: Boolean = true,
    val adBlockEnabled: Boolean = true,
    val stripRedirects: Boolean = true,
    val useWpJsonFallback: Boolean = true,
    val customHeaders: Map<String, String> = emptyMap(),
    val selectors: UniversalScraperSelectors = UniversalScraperSelectors(),
    val categories: List<UniversalScraperCategory> = emptyList(),
    val createdAtEpochMs: Long = 0L,
    val lastTestedEpochMs: Long = 0L,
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
    val description: String,
    val iconUrl: String = ""
)

object UniversalScraperPresets {
    val referenceSites = listOf(
        UniversalScraperPreset(
            name = "YouTube",
            url = "https://www.youtube.com/",
            description = "Trending, Music, Gaming, Movies, News & 10+ genres with direct playback",
            iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=youtube.com"
        ),
        UniversalScraperPreset(
            name = "AnimeSalt",
            url = "https://animesalt.cx/",
            description = "Anime & cartoon catalog with multi-season episodes & ad stripping",
            iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=animesalt.cx"
        ),
        UniversalScraperPreset(
            name = "BollyFlix",
            url = "https://bollyflix.deal/",
            description = "Movies & web series with multi-genre rows & redirect unwrapping",
            iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=bollyflix.deal"
        ),
        UniversalScraperPreset(
            name = "AnimeDekho",
            url = "https://animedekho.tv/",
            description = "Hindi/subbed anime episodes with auto-detected mirrors",
            iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=animedekho.tv"
        ),
        UniversalScraperPreset(
            name = "4KHDHub",
            url = "https://4khdhub.one/",
            description = "4K & 1080p movie hub with clean direct stream extraction",
            iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=4khdhub.one"
        ),
        UniversalScraperPreset(
            name = "MKVKing",
            url = "https://e.mkvking.fans/",
            description = "Multi-page movies & series with numbered pagination & genres",
            iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=mkvking.fans"
        )
    )
}
