// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.repository

import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MultiServerResolutionUpdate
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.ServerSearchSettings
import com.kestrel.domain.model.ServerSearchTarget
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.ServicePage
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.model.TrailerInfo
import com.kestrel.domain.provider.SourceProvider
import kotlinx.coroutines.flow.Flow

data class ProviderCatalogResult(
    val providerId: String,
    val providerName: String,
    val rows: List<CatalogRow> = emptyList(),
    val errorMessage: String? = null
)

data class ProviderSearchResult(
    val providerId: String,
    val providerName: String,
    val items: List<MediaSummary> = emptyList(),
    val errorMessage: String? = null
)

data class PluginTestStage(
    val label: String,
    val passed: Boolean,
    val detail: String
)

data class PluginTestResult(
    val pluginId: String,
    val passed: Boolean,
    val latencyMs: Long,
    val summary: String,
    val stages: List<PluginTestStage> = emptyList(),
    val error: String? = null
)

interface CatalogRepository {
    val activeProviders: Flow<List<SourceProvider>>
    val homeReloadRequests: Flow<Unit>

    suspend fun syncEnabledPlugins(force: Boolean = false)

    fun fetchHomeCatalogsStream(
        providerFilterId: String? = null,
        page: Int = 1
    ): Flow<ProviderCatalogResult>

    suspend fun fetchHomeCatalogs(
        providerFilterId: String? = null,
        page: Int = 1
    ): List<ProviderCatalogResult>

    suspend fun searchAll(
        query: String,
        page: Int = 1,
        providerFilterId: String? = null,
        providerFilterIds: Set<String>? = null
    ): List<ProviderSearchResult>

    suspend fun loadDetails(providerId: String, url: String): Result<MediaDetails>

    /**
     * Fills plot, artwork, cast, trailers, ratings and episode data of [details] from the metadata
     * addons. Playback identity (ids / urls) is never changed. Returns [details] itself when no
     * addon had anything to add; never throws.
     */
    suspend fun enrichDetails(details: MediaDetails): MediaDetails

    /**
     * Same as [enrichDetails], but emits an improved copy of [details] every time another piece of
     * metadata arrives (first addon answer, ratings, trailers, similar titles, ...), so the page
     * fills in within a second or two. Emits nothing when no addon had anything to add; never throws.
     */
    fun enrichDetailsProgressive(details: MediaDetails): Flow<MediaDetails>

    /** First trailer of a hero banner title (home carousel), or null. Cached; never throws. */
    suspend fun heroTrailer(item: MediaSummary): TrailerInfo?

    /** Ordered trailer candidates for the TV dynamic hero header (fallback-ready). Cached; never throws. */
    suspend fun heroTrailers(item: MediaSummary): List<TrailerInfo>

    /** Catalog rows of one streaming service (Netflix, Prime Video, ...), served by Stremio addons. */
    suspend fun fetchServiceRows(service: StreamingServiceFilter): List<CatalogRow>

    /**
     * One page (1-based) of the endless, genre-less catalog of a streaming service (Netflix,
     * Prime Video, ...): movies and series of the service by popularity, page after page.
     * Never throws; an unreachable source comes back as [ServicePage.failed].
     */
    suspend fun fetchServicePage(service: StreamingServiceFilter, page: Int): ServicePage

    /** Discovery / trending items shown in TV Modern Search before a query is typed. */
    suspend fun fetchSearchDiscovery(service: StreamingServiceFilter): List<MediaSummary>

    /** Live search suggestions from TMDB / Kitsu / meta addons, optionally scoped to [service]. */
    suspend fun searchSuggestions(query: String, service: StreamingServiceFilter): List<MediaSummary>

    /** Live search suggestions scoped to Phone Search category (Movies / TV Series / Anime / Asian Drama). */
    suspend fun searchSuggestionsByCategory(
        query: String,
        category: com.kestrel.domain.model.SearchContentCategory
    ): List<MediaSummary>

    /** TMDB genre discovery results respecting the active SearchContentCategory. */
    suspend fun discoverByGenre(
        genreId: Int,
        category: com.kestrel.domain.model.SearchContentCategory,
        page: Int = 1
    ): ServicePage

    /** Curated genre artwork URLs backed by live TMDB /discover responses for the given category. */
    suspend fun fetchGenreArtwork(
        category: com.kestrel.domain.model.SearchContentCategory
    ): Map<String, String>

    /** Verified newly released movies and TV episodes/shows from TMDB for smart notifications. */
    suspend fun fetchVerifiedNewReleases(): List<MediaSummary>

    suspend fun resolveLinks(providerId: String, dataUrl: String): Result<ResolvedLinks>

    /**
     * Resolves a lazily-resolved stream (e.g. a Seanime torrent release whose magnet link is
     * fetched on demand via `getTorrentMagnetLink`) into a final playable/copyable [StreamSource].
     */
    suspend fun resolvePlayableStream(source: StreamSource): Result<StreamSource> = Result.success(source)

    fun resolveLinksMultiServer(
        target: ServerSearchTarget,
        settings: ServerSearchSettings,
        onlyOriginProvider: Boolean = false
    ): Flow<MultiServerResolutionUpdate>

    /**
     * CloudStream-style live end-to-end provider diagnostic (Home -> Details/Episodes -> Servers/Streams).
     * Works for both already-installed and uninstalled plugins (using a transient sandboxed download).
     */
    suspend fun testPlugin(plugin: PluginMetadata): PluginTestResult
}
