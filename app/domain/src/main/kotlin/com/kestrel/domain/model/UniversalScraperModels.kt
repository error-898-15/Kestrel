// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class UniversalScraperCategory(
    val name: String,
    val url: String
)

@Serializable
data class UniversalScraperSelectors(
    val cardSelector: String = "ul.post-lst li, article.post.dfx, .items .item, article.item, .TPost, .MovieList .TPostMv, .ml-item, article.latestPost, .post-cards article, .post-cards .post, .listupd .bs, .listupd article, .bsx, .uta, .film_list-wrap .flw-item, .flw-item, ul.items li, article.post, .movie-card, .grid > div, .grid > article",
    val titleSelector: String = "h2.entry-title, h2.title, h3.entry-title, .data h3, .Title, .tt, .eggtitle, .film-name a, .film-name, .mli-info h2, .post-title, h3, h2, h4, a[title]",
    val linkSelector: String = "a.lnk-blk[href], a[href]",
    val posterSelector: String = "img, figure img, .poster img, .post-thumbnail img, [data-bg], [style*='background-image']",
    val yearSelector: String = ".year, .Year, .date, .post-date, .epx, .fdi-item, time, span",
    val qualitySelector: String = ".quality, .Qlty, .typez, .mli-quality, .tick-item, .badge, .status, .tag",
    val episodeSelector: String = "ul#episode_by_temp li, .post-lst li, .episodios li, .eplister li, .episodes-list li, .ss-list a, .season-episodes li, .episodes-list a, a[href*='episode'], a[href*='/watch/']",
    val plotSelector: String = ".description p, .synopsis p, .synopsis, .wp-content p, .entry-content p, [itemprop='description'], .overview, .film-description"
)

@Serializable
data class UniversalScraperSite(
    val id: String,
    val name: String,
    val baseUrl: String,
    val searchUrlTemplate: String,
    val iconUrl: String? = null,
    val engineType: String = "Universal Heuristic",
    val language: String = "multi",
    val mediaTypeHint: MediaType = MediaType.MOVIE,
    val enabled: Boolean = true,
    val adBlockEnabled: Boolean = true,
    val stripRedirects: Boolean = true,
    val useWpJsonFallback: Boolean = true,
    val customHeaders: Map<String, String> = emptyMap(),
    val selectors: UniversalScraperSelectors = UniversalScraperSelectors(),
    val categories: List<UniversalScraperCategory> = emptyList(),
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
    val subtitle: String,
    val iconUrl: String? = null
)

object UniversalScraperPresets {
    val referenceSites: List<UniversalScraperPreset> = listOf(
        UniversalScraperPreset(
            name = "AnimeSalt",
            url = "https://animesalt.cx/",
            mediaTypeHint = MediaType.ANIME,
            subtitle = "Anime & cartoon catalog with multi-season episode lists",
            iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=animesalt.cx"
        ),
        UniversalScraperPreset(
            name = "BollyFlix",
            url = "https://bollyflix.deal/",
            mediaTypeHint = MediaType.MOVIE,
            subtitle = "Movies & web series hub with multi-quality mirrors",
            iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=bollyflix.deal"
        ),
        UniversalScraperPreset(
            name = "AnimeDekho",
            url = "https://animedekho.tv/",
            mediaTypeHint = MediaType.ANIME,
            subtitle = "Hindi/subbed anime episodes and player embeds",
            iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=animedekho.tv"
        ),
        UniversalScraperPreset(
            name = "4KHDHub",
            url = "https://4khdhub.one/",
            mediaTypeHint = MediaType.MOVIE,
            subtitle = "4K & 1080p movie and series mirror hub",
            iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=4khdhub.one"
        ),
        UniversalScraperPreset(
            name = "YouTube",
            url = "https://www.youtube.com/",
            mediaTypeHint = MediaType.OTHER,
            subtitle = "Trending videos, music, gaming, trailers & instant search",
            iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=youtube.com"
        )
    )
}
