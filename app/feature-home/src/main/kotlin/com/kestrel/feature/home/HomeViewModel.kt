// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.ExtensionRepository
import com.kestrel.domain.repository.LibraryRepository
import androidx.compose.runtime.Immutable
import com.kestrel.core.designsystem.KestrelPerfGuards
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject

@Immutable
data class ProviderOption(
    val providerId: String,
    val pluginId: String = "",
    val name: String,
    val iconUrl: String? = null,
    val repoType: RepoType = RepoType.CLOUDSTREAM,
    val language: String = "en",
    val authors: List<String> = emptyList(),
    val supportedTypes: Set<MediaType> = emptySet(),
    val isAnimeSource: Boolean = false
)

@Immutable
data class HomeUiState(
    val isLoading: Boolean = true,
    val providers: List<ProviderOption> = emptyList(),
    val selectedProviderId: String? = null,
    val rows: List<CatalogRow> = emptyList(),
    val providerErrors: List<String> = emptyList(),
    /** Catalog rows of each streaming service, served by the Stremio catalog addons. */
    val serviceRows: Map<StreamingServiceFilter, List<CatalogRow>> = emptyMap(),
    val loadingServices: Set<StreamingServiceFilter> = emptySet(),
    /** Endless, genre-less feed of each streaming service (Netflix, Prime Video, ...). */
    val serviceFeeds: Map<StreamingServiceFilter, ServiceFeed> = emptyMap(),
    /** Trailer url (YouTube) of hero banner titles (Phone UI), by [heroKey]; absent = not looked up yet or none. */
    val heroTrailers: Map<String, String> = emptyMap(),
    /** Ordered candidate trailer URLs for TV dynamic hero playback, by [heroKey]. */
    val tvHeroTrailers: Map<String, List<String>> = emptyMap(),
    /** Key of the TV hero title currently fetching trailers after 7s dwell, or null when idle. */
    val tvHeroTrailerLoadingKey: String? = null,
    /** Enriched metadata (logo, backdrop, plot, genres, runtime, rating, status, trailers) for TV hero headers. */
    val heroDetails: Map<String, MediaDetails> = emptyMap()
)

/** The titles of one streaming service loaded so far; more pages are appended while scrolling. */
@Immutable
data class ServiceFeed(
    val items: List<MediaSummary> = emptyList(),
    val nextPage: Int = 1,
    val hasMore: Boolean = true,
    val loadingMore: Boolean = false
)

/** Stable key of a hero banner title. */
fun heroKey(item: MediaSummary): String = "${item.providerId}:${item.id}"

@OptIn(FlowPreview::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
    private val extensionRepository: ExtensionRepository,
    private val libraryRepository: LibraryRepository,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    // Remembers the provider the user used last, so the app reopens on it.
    private val homePrefs by lazy(LazyThreadSafetyMode.NONE) {
        appContext.getSharedPreferences(HOME_PREFS_NAME, Context.MODE_PRIVATE)
    }
    private var userPickedProvider = false
    private var providerRestored = false

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var fetchJob: Job? = null
    private var allCachedRows: List<CatalogRow> = emptyList()
    private var allCachedErrors: Map<String, String> = emptyMap()
    private var lastLoadedProviderIds: Set<String> = emptySet()
    private val serviceJobs = HashMap<StreamingServiceFilter, Job>()
    private val heroTrailerRequested = HashSet<String>()
    private val tvHeroTrailerChecked = HashSet<String>()
    private var activeTvTrailerJob: Job? = null
    private var activeTvTrailerKey: String? = null
    private val heroDetailsJobs = HashMap<String, Job>()
    private val heroDetailsCompleted = HashSet<String>()
    private var activeTvHeroJob: Job? = null
    private var activeTvHeroKey: String? = null

    private data class HomePluginMeta(
        val id: String,
        val iconUrl: String?,
        val language: String,
        val authors: List<String>,
        val tvTypes: List<String>
    )

    private var snapshotFallbackRows: List<CatalogRow> = emptyList()
    private val snapshotJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            loadCatalogSnapshotFromDisk()
        }
        if (KestrelPerfGuards.shouldRunHomeInitialSync()) {
            viewModelScope.launch(Dispatchers.IO) {
                catalogRepository.syncEnabledPlugins(force = false)
            }
        }
        viewModelScope.launch {
            val installedPluginMetaFlow = extensionRepository.plugins
                .map { plugins ->
                    plugins.asSequence()
                        .filter { it.isEnabled && it.localFilePath != null }
                        .associate { plugin ->
                            plugin.id to HomePluginMeta(
                                id = plugin.id,
                                iconUrl = plugin.iconUrl,
                                language = plugin.language,
                                authors = plugin.authors,
                                tvTypes = plugin.tvTypes
                            )
                        }
                }
                .distinctUntilChanged()

            combine(
                catalogRepository.activeProviders,
                installedPluginMetaFlow
            ) { list, pluginById ->
                list.filter { it.hasCatalog }.map { provider ->
                    val meta = pluginById[provider.pluginId]
                    val animeFlag = MediaType.ANIME in provider.supportedTypes ||
                        MediaType.OVA in provider.supportedTypes ||
                        provider.name.contains("anime", ignoreCase = true) ||
                        (meta?.tvTypes?.any { it.contains("anime", ignoreCase = true) } == true)
                    val isUniversalScraper = provider.providerId.startsWith("uscraper_")
                    ProviderOption(
                        providerId = provider.providerId,
                        pluginId = provider.pluginId,
                        name = provider.name,
                        iconUrl = meta?.iconUrl ?: provider.iconUrl,
                        repoType = provider.repoType,
                        language = provider.language.ifBlank { meta?.language ?: "en" },
                        authors = if (isUniversalScraper) listOf("Web Scraper") else meta?.authors.orEmpty(),
                        supportedTypes = provider.supportedTypes,
                        isAnimeSource = animeFlag
                    )
                }
            }
                .distinctUntilChanged()
                .debounce(30L)
                .flowOn(Dispatchers.Default)
                .catch { _ ->
                    _uiState.update { it.copy(isLoading = false) }
                }
                .collectLatest { options ->
                    val optionIds = options.map { it.providerId }.toSet()

                    // Restore the last used provider (e.g. AnimePahe) before the first catalog load.
                    if (!userPickedProvider && !providerRestored && optionIds.isNotEmpty()) {
                        val saved = withContext(Dispatchers.IO) {
                            homePrefs.getString(KEY_LAST_PROVIDER, null)
                        }
                        when {
                            saved.isNullOrBlank() -> providerRestored = true
                            saved in optionIds -> {
                                providerRestored = true
                                if (!userPickedProvider) {
                                    _uiState.update { it.copy(selectedProviderId = saved) }
                                }
                            }
                        }
                    }

                    val currentSelected = _uiState.value.selectedProviderId
                        ?.takeIf { it in optionIds }

                    _uiState.update {
                        it.copy(
                            providers = options,
                            selectedProviderId = currentSelected
                        )
                    }

                    if (optionIds.isEmpty()) {
                        allCachedRows = emptyList()
                        allCachedErrors = emptyMap()
                        lastLoadedProviderIds = emptySet()
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                rows = emptyList(),
                                providerErrors = emptyList()
                            )
                        }
                    } else if (optionIds != lastLoadedProviderIds) {
                        lastLoadedProviderIds = optionIds
                        refreshCatalogs()
                    }
                }
        }
        viewModelScope.launch {
            catalogRepository.homeReloadRequests
                .debounce(200L)
                .catch { }
                .collect {
                    allCachedRows = emptyList()
                    allCachedErrors = emptyMap()
                    if (lastLoadedProviderIds.isNotEmpty()) {
                        refreshCatalogs()
                    }
                }
        }
    }

    /**
     * Toggles a provider chip (used by Classic Kestrel bar).
     */
    fun selectProvider(providerId: String?) {
        val nextSelected = if (_uiState.value.selectedProviderId == providerId) null else providerId
        chooseProvider(nextSelected)
    }

    /**
     * Explicitly selects a dedicated provider (or null for All Providers) and fetches its
     * catalog rows if not yet loaded or if an earlier global pass failed.
     */
    fun chooseProvider(providerId: String?) {
        userPickedProvider = true
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                homePrefs.edit().putString(KEY_LAST_PROVIDER, providerId ?: "").apply()
            }
        }
        if (providerId != null) {
            allCachedErrors = allCachedErrors - providerId
        }
        _uiState.update { state ->
            state.copy(
                selectedProviderId = providerId,
                rows = filterRows(allCachedRows, providerId),
                providerErrors = filterErrors(allCachedErrors, providerId)
            )
        }
        if (providerId != null && allCachedRows.none { it.providerId == providerId }) {
            refreshCatalogs()
        } else if (providerId == null && allCachedRows.isEmpty()) {
            refreshCatalogs()
        }
    }

    /** Looks up the trailer of a hero banner title once (Phone UI); result lands in [HomeUiState.heroTrailers]. */
    fun requestHeroTrailer(item: MediaSummary) {
        val key = heroKey(item)
        if (!heroTrailerRequested.add(key)) return
        viewModelScope.launch {
            val trailer = catalogRepository.heroTrailer(item)
            if (trailer != null) {
                _uiState.update { it.copy(heroTrailers = it.heroTrailers + (key to trailer.url)) }
            }
        }
    }

    /**
     * Single-flight TV trailer lookup triggered ONLY after the user keeps D-pad focus on a poster
     * for the full dwell delay (7s default). Cancels any stale request for previously focused items,
     * avoids redundant lookups for cached items, and waits patiently for slow trailer addons.
     */
    fun requestTvHeroTrailer(item: MediaSummary) {
        if (item.type == MediaType.LIVE) return
        val key = heroKey(item)
        if (_uiState.value.tvHeroTrailers[key]?.isNotEmpty() == true) return
        if (tvHeroTrailerChecked.contains(key)) return
        if (activeTvTrailerKey == key && activeTvTrailerJob?.isActive == true) return

        activeTvTrailerJob?.cancel()
        activeTvTrailerKey = key
        activeTvTrailerJob = viewModelScope.launch {
            _uiState.update { it.copy(tvHeroTrailerLoadingKey = key) }
            try {
                val trailers = catalogRepository.heroTrailers(item)
                    .map { it.url.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                tvHeroTrailerChecked.add(key)
                if (trailers.isNotEmpty()) {
                    _uiState.update { current ->
                        val nextTvMap = if (current.tvHeroTrailers.size >= 100 && !current.tvHeroTrailers.containsKey(key)) {
                            val evicted = current.tvHeroTrailers.keys.take(25)
                            tvHeroTrailerChecked.removeAll(evicted.toSet())
                            current.tvHeroTrailers.entries.drop(25).associate { it.toPair() }
                        } else {
                            current.tvHeroTrailers
                        }
                        current.copy(
                            tvHeroTrailers = nextTvMap + (key to trailers),
                            heroTrailers = current.heroTrailers + (key to trailers.first())
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Transient error: do not mark checked so user can retry on next focus dwell
            } finally {
                if (activeTvTrailerKey == key) {
                    activeTvTrailerKey = null
                    _uiState.update { current ->
                        if (current.tvHeroTrailerLoadingKey == key) {
                            current.copy(tvHeroTrailerLoadingKey = null)
                        } else {
                            current
                        }
                    }
                }
            }
        }
    }

    /** Cancels any pending TV hero trailer lookup (called when focus moves or header style switches). */
    fun cancelTvHeroTrailerRequest() {
        activeTvTrailerJob?.cancel()
        activeTvTrailerJob = null
        activeTvTrailerKey = null
        if (_uiState.value.tvHeroTrailerLoadingKey != null) {
            _uiState.update { it.copy(tvHeroTrailerLoadingKey = null) }
        }
    }

    /** Toggles a title in the user's Library watchlist directly from the TV Home hero. */
    fun toggleWatchlist(item: MediaSummary, details: MediaDetails? = null) {
        viewModelScope.launch {
            val target = details ?: MediaDetails(
                id = item.id,
                providerId = item.providerId,
                providerName = item.providerName,
                title = item.title,
                url = item.url,
                type = item.type,
                posterUrl = item.posterUrl,
                backdropUrl = item.backdropUrl,
                posterHeaders = item.posterHeaders,
                year = item.year,
                rating = item.rating,
                tags = item.genres
            )
            libraryRepository.toggleFavorite(target)
        }
    }

    /** Pre-fetches enriched hero metadata for the first couple of spotlight titles so transitions are instant. */
    fun prefetchHeroDetails(items: List<MediaSummary>) {
        items.take(2).forEach { requestHeroDetails(it) }
    }

    /**
     * Quietly pre-fetches full metadata (provider + metadata addons in parallel) for upcoming
     * TV spotlight items without cancelling the currently focused TV hero job.
     */
    fun prefetchTvHeroDetails(items: List<MediaSummary>) {
        items.take(3).forEach { item ->
            val key = heroKey(item)
            if (!heroDetailsCompleted.contains(key) &&
                activeTvHeroKey != key &&
                heroDetailsJobs[key]?.isActive != true
            ) {
                requestHeroDetails(item)
            }
        }
    }

    /**
     * TV-optimized single-flight hero details resolver invoked by [TvHomeScreenManager].
     *
     * Runs BOTH provider `loadDetails(providerId, url)` AND metadata add-on enrichment
     * (`enrichDetailsProgressive`: TMDB, Kitsu, Cinemeta, Ratings, Stremio meta addons)
     * **CONCURRENTLY IN PARALLEL** from T=0ms:
     * - Whichever finishes first immediately updates the header (~0.8–2.0s for full metadata).
     * - Every arriving piece merges non-empty fields from both provider data and metadata addons
     *   (clearlogo, backdrop, synopsis, genres, year, runtime, status, content rating, IMDb score,
     *   seasons, and trailers).
     * - Cancels any stale previous TV hero job so rapid D-pad navigation stays silky-smooth.
     */
    fun requestHeroDetailsForTv(item: MediaSummary) {
        val key = heroKey(item)
        if (heroDetailsCompleted.contains(key) && _uiState.value.heroDetails.containsKey(key)) return
        if (activeTvHeroKey == key && activeTvHeroJob?.isActive == true) return

        activeTvHeroJob?.cancel()
        activeTvHeroKey = key
        activeTvHeroJob = viewModelScope.launch {
            try {
                loadAndEnrichHeroParallel(item = item, key = key, providerTimeoutMs = 5_000L, addonTimeoutMs = 7_500L)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Ignore transient errors so the title can retry on next focus
            } finally {
                if (activeTvHeroKey == key) {
                    activeTvHeroKey = null
                }
            }
        }
    }

    fun requestHeroDetails(item: MediaSummary) {
        val key = heroKey(item)
        if (heroDetailsCompleted.contains(key) && _uiState.value.heroDetails.containsKey(key)) return
        if (heroDetailsJobs[key]?.isActive == true) return

        heroDetailsJobs[key] = viewModelScope.launch {
            try {
                loadAndEnrichHeroParallel(item = item, key = key, providerTimeoutMs = 6_000L, addonTimeoutMs = 8_500L)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Ignore transient errors so the title can retry on next focus
            } finally {
                heroDetailsJobs.remove(key)
            }
        }
    }

    /**
     * Core parallel metadata pipeline shared by focused TV hero loads and background spotlight prefetch.
     * Starts provider scraping AND Stremio/TMDB/Kitsu metadata addons simultaneously so the header
     * displays full metadata (logo, synopsis, genres, year, rating, status, runtime) in ~1–2 seconds.
     */
    private suspend fun loadAndEnrichHeroParallel(
        item: MediaSummary,
        key: String,
        providerTimeoutMs: Long,
        addonTimeoutMs: Long
    ) {
        val summaryBase = MediaDetails(
            id = item.id,
            providerId = item.providerId,
            providerName = item.providerName,
            title = item.title,
            url = item.url,
            type = item.type,
            posterUrl = item.posterUrl,
            backdropUrl = item.backdropUrl,
            posterHeaders = item.posterHeaders,
            year = item.year,
            rating = item.rating,
            tags = item.genres
        )

        val mergeLock = Any()
        var providerDetails: MediaDetails? = null
        var addonDetails: MediaDetails? = null
        var lastEmitted: MediaDetails? = _uiState.value.heroDetails[key]
        var gotRealData = false

        fun publishMerged() {
            val combined = synchronized(mergeLock) {
                val baseWithProvider = if (providerDetails != null) {
                    mergeHeroDetails(primary = providerDetails!!, fallback = summaryBase)
                } else {
                    summaryBase
                }
                val result = if (addonDetails != null) {
                    mergeHeroDetails(primary = addonDetails!!, fallback = baseWithProvider)
                } else {
                    baseWithProvider
                }
                if (result == lastEmitted) {
                    null
                } else {
                    lastEmitted = result
                    gotRealData = true
                    result
                }
            }
            if (combined != null) {
                putHeroDetails(key, combined)
                if (combined.trailers.isNotEmpty()) {
                    val urls = combined.trailers.map { it.url.trim() }.filter { it.isNotEmpty() }.distinct()
                    if (urls.isNotEmpty()) {
                        _uiState.update { current ->
                            if (current.tvHeroTrailers[key]?.isNotEmpty() == true) {
                                current
                            } else {
                                current.copy(
                                    tvHeroTrailers = current.tvHeroTrailers + (key to urls),
                                    heroTrailers = current.heroTrailers + (key to urls.first())
                                )
                            }
                        }
                    }
                }
            }
        }

        coroutineScope {
            // Branch A: Load authentic provider details immediately in parallel
            val providerJob = if (item.url.isNotBlank()) {
                launch {
                    val loaded = withTimeoutOrNull(providerTimeoutMs) {
                        catalogRepository.loadDetails(item.providerId, item.url).getOrNull()
                    }
                    if (loaded != null) {
                        synchronized(mergeLock) { providerDetails = loaded }
                        publishMerged()
                    }
                }
            } else {
                null
            }

            // Branch B: Start TMDB / Kitsu / Cinemeta / Stremio metadata addons immediately at T=0ms
            val addonJob = launch {
                withTimeoutOrNull(addonTimeoutMs) {
                    catalogRepository.enrichDetailsProgressive(summaryBase)
                        .catch { }
                        .collect { enriched ->
                            synchronized(mergeLock) {
                                addonDetails = if (addonDetails != null) {
                                    mergeHeroDetails(primary = enriched, fallback = addonDetails!!)
                                } else {
                                    enriched
                                }
                            }
                            publishMerged()
                        }
                }
            }

            providerJob?.join()
            addonJob.join()

            // Follow-up pass ONLY if provider returned a richer canonical title/year/playDataUrl
            // and the initial addon pass still missed logo or plot.
            val currentMerged = synchronized(mergeLock) { lastEmitted }
            val prov = synchronized(mergeLock) { providerDetails }
            val needsFollowUp = prov != null &&
                (currentMerged?.logoUrl.isNullOrBlank() || currentMerged?.plot.isNullOrBlank()) &&
                (prov.title.trim() != summaryBase.title.trim() ||
                    !prov.playDataUrl.isNullOrBlank() ||
                    (prov.year != null && prov.year != summaryBase.year))
            if (needsFollowUp && prov != null) {
                val followUpBase = mergeHeroDetails(primary = prov, fallback = summaryBase)
                withTimeoutOrNull(4_500L) {
                    catalogRepository.enrichDetailsProgressive(followUpBase)
                        .catch { }
                        .collect { enriched ->
                            synchronized(mergeLock) {
                                addonDetails = if (addonDetails != null) {
                                    mergeHeroDetails(primary = enriched, fallback = addonDetails!!)
                                } else {
                                    enriched
                                }
                            }
                            publishMerged()
                        }
                }
            }
        }

        if (gotRealData) {
            heroDetailsCompleted.add(key)
        }
    }

    private fun putHeroDetails(key: String, details: MediaDetails) {
        _uiState.update { current ->
            val map = if (current.heroDetails.size >= 80 && !current.heroDetails.containsKey(key)) {
                val evicted = current.heroDetails.keys.take(20)
                heroDetailsCompleted.removeAll(evicted.toSet())
                current.heroDetails.entries.drop(20).associate { it.toPair() }
            } else {
                current.heroDetails
            }
            current.copy(heroDetails = map + (key to details))
        }
    }

    private fun mergeHeroDetails(primary: MediaDetails, fallback: MediaDetails): MediaDetails {
        val mergedTrailers = buildList {
            primary.trailers.forEach { if (it.url.isNotBlank()) add(it) }
            fallback.trailers.forEach { if (it.url.isNotBlank()) add(it) }
        }.distinctBy { it.url }.take(6)
        return primary.copy(
            title = primary.title.ifBlank { fallback.title },
            plot = primary.plot?.takeIf { it.isNotBlank() } ?: fallback.plot?.takeIf { it.isNotBlank() },
            posterUrl = primary.posterUrl?.takeIf { it.isNotBlank() } ?: fallback.posterUrl,
            backdropUrl = primary.backdropUrl?.takeIf { it.isNotBlank() } ?: fallback.backdropUrl,
            logoUrl = primary.logoUrl?.takeIf { it.isNotBlank() } ?: fallback.logoUrl,
            posterHeaders = primary.posterHeaders.ifEmpty { fallback.posterHeaders },
            year = primary.year ?: fallback.year,
            durationMinutes = primary.durationMinutes?.takeIf { it > 0 } ?: fallback.durationMinutes,
            rating = primary.rating?.takeIf { it > 0.0 } ?: fallback.rating,
            contentRating = primary.contentRating?.takeIf { it.isNotBlank() } ?: fallback.contentRating,
            showStatus = primary.showStatus?.takeIf { it.isNotBlank() } ?: fallback.showStatus,
            director = primary.director?.takeIf { it.isNotBlank() } ?: fallback.director,
            tags = primary.tags.ifEmpty { fallback.tags },
            trailers = mergedTrailers,
            seasons = primary.seasons.ifEmpty { fallback.seasons },
            episodes = primary.episodes.ifEmpty { fallback.episodes },
            playDataUrl = primary.playDataUrl?.takeIf { it.isNotBlank() } ?: fallback.playDataUrl
        )
    }

    fun loadServiceRows(service: StreamingServiceFilter) {
        if (service == StreamingServiceFilter.ALL) return
        // Every streaming service shows an endless feed without genre rows; only the Anime chip
        // keeps its catalog rows.
        if (service != StreamingServiceFilter.ANIME) {
            loadServiceFeed(service)
            return
        }
        if (_uiState.value.serviceRows[service].orEmpty().isNotEmpty()) return
        if (serviceJobs[service]?.isActive == true) return
        serviceJobs[service] = viewModelScope.launch {
            _uiState.update { it.copy(loadingServices = it.loadingServices + service) }
            val rows = catalogRepository.fetchServiceRows(service)
            _uiState.update {
                it.copy(
                    serviceRows = if (rows.isNotEmpty()) it.serviceRows + (service to rows) else it.serviceRows,
                    loadingServices = it.loadingServices - service
                )
            }
        }
    }

    /** Loads the first page of a service feed (does nothing while it is loaded or loading). */
    private fun loadServiceFeed(service: StreamingServiceFilter) {
        if (_uiState.value.serviceFeeds[service]?.items.orEmpty().isNotEmpty()) return
        if (serviceJobs[service]?.isActive == true) return
        serviceJobs[service] = viewModelScope.launch {
            _uiState.update { it.copy(loadingServices = it.loadingServices + service) }
            val page = catalogRepository.fetchServicePage(service, 1)
            _uiState.update {
                it.copy(
                    serviceFeeds = if (page.items.isNotEmpty()) {
                        it.serviceFeeds + (service to ServiceFeed(
                            items = page.items.distinctBy { item -> item.id },
                            nextPage = 2,
                            hasMore = page.hasMore
                        ))
                    } else {
                        it.serviceFeeds
                    },
                    loadingServices = it.loadingServices - service
                )
            }
        }
    }

    /** Appends the next page of a service feed; called while the end of the list scrolls into view. */
    fun loadMoreServiceFeed(service: StreamingServiceFilter) {
        val feed = _uiState.value.serviceFeeds[service] ?: return
        if (!feed.hasMore || feed.loadingMore) return
        if (serviceJobs[service]?.isActive == true) return
        serviceJobs[service] = viewModelScope.launch {
            setFeedLoadingMore(service, true)
            val page = catalogRepository.fetchServicePage(service, feed.nextPage)
            if (page.failed) {
                // Wait before the next attempt so a dead connection does not turn into a request loop.
                delay(4_000L)
                setFeedLoadingMore(service, false)
                return@launch
            }
            _uiState.update { state ->
                val current = state.serviceFeeds[service] ?: return@update state
                val known = current.items.mapTo(HashSet()) { it.id }
                val fresh = page.items.filter { known.add(it.id) }
                state.copy(
                    serviceFeeds = state.serviceFeeds + (service to current.copy(
                        items = current.items + fresh,
                        nextPage = current.nextPage + 1,
                        hasMore = page.hasMore,
                        loadingMore = false
                    ))
                )
            }
        }
    }

    private fun setFeedLoadingMore(service: StreamingServiceFilter, loading: Boolean) {
        _uiState.update { state ->
            val current = state.serviceFeeds[service] ?: return@update state
            state.copy(serviceFeeds = state.serviceFeeds + (service to current.copy(loadingMore = loading)))
        }
    }

    fun refreshCatalogs() {
        fetchJob?.cancel()
        val selectedAtStart = _uiState.value.selectedProviderId
        fetchJob = viewModelScope.launch {
            lastPublishAt = 0L
            publishJob?.cancel()
            if (selectedAtStart == null) {
                allCachedRows = emptyList()
                allCachedErrors = emptyMap()
            } else {
                allCachedRows = allCachedRows.filterNot { it.providerId == selectedAtStart }
                allCachedErrors = allCachedErrors - selectedAtStart
            }

            _uiState.update {
                val initialRows = filterRows(allCachedRows, selectedAtStart).ifEmpty {
                    filterRows(snapshotFallbackRows, selectedAtStart)
                }
                it.copy(
                    isLoading = initialRows.isEmpty(),
                    rows = initialRows,
                    providerErrors = filterErrors(allCachedErrors, selectedAtStart)
                )
            }

            catalogRepository.fetchHomeCatalogsStream(
                providerFilterId = selectedAtStart,
                page = 1
            )
                .catch { err ->
                    val msg = err.message ?: "Catalog refresh failed"
                    allCachedErrors = allCachedErrors + ("_stream" to msg)
                }
                .collect { result ->
                    if (result.rows.isNotEmpty()) {
                        allCachedRows = allCachedRows.filterNot { it.providerId == result.providerId } + result.rows
                    }
                    allCachedErrors = if (result.errorMessage != null) {
                        allCachedErrors + (result.providerId to "${result.providerName}: ${result.errorMessage}")
                    } else {
                        allCachedErrors - result.providerId
                    }
                    // Publish the first arriving batch immediately, then batch at 160ms
                    // so startup shows rows fast without per-provider full-screen churn.
                    val now = System.currentTimeMillis()
                    if (lastPublishAt == 0L || now - lastPublishAt >= PUBLISH_INTERVAL_MS) {
                        publishJob?.cancel()
                        publishRows()
                    } else if (publishJob?.isActive != true) {
                        publishJob = launch {
                            delay(PUBLISH_INTERVAL_MS)
                            publishRows()
                        }
                    }
                }
            publishJob?.cancel()

            val finalFilter = _uiState.value.selectedProviderId
            val finalRows = filterRows(allCachedRows, finalFilter).ifEmpty {
                filterRows(snapshotFallbackRows, finalFilter)
            }
            if (allCachedRows.isNotEmpty()) {
                snapshotFallbackRows = allCachedRows
                launch(Dispatchers.IO) {
                    saveCatalogSnapshotToDisk(allCachedRows)
                }
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    rows = finalRows,
                    providerErrors = filterErrors(allCachedErrors, finalFilter)
                )
            }
        }
    }

    private var publishJob: Job? = null
    private var lastPublishAt = 0L

    private fun publishRows() {
        lastPublishAt = System.currentTimeMillis()
        val currentFilter = _uiState.value.selectedProviderId
        val rows = filterRows(allCachedRows, currentFilter)
        val errors = filterErrors(allCachedErrors, currentFilter)
        _uiState.update { it.copy(isLoading = false, rows = rows, providerErrors = errors) }
    }

    private fun loadCatalogSnapshotFromDisk() {
        runCatching {
            val file = File(appContext.filesDir, HOME_CATALOG_CACHE_FILE)
            if (!file.exists() || file.length() <= 2L) return
            val decoded = snapshotJson.decodeFromString(
                ListSerializer(CatalogRow.serializer()),
                file.readText()
            )
            if (decoded.isNotEmpty() && allCachedRows.isEmpty()) {
                snapshotFallbackRows = decoded
                val currentFilter = _uiState.value.selectedProviderId
                val visible = filterRows(decoded, currentFilter)
                if (visible.isNotEmpty()) {
                    _uiState.update { state ->
                        if (state.rows.isEmpty()) {
                            state.copy(isLoading = false, rows = visible)
                        } else {
                            state
                        }
                    }
                }
            }
        }
    }

    private fun saveCatalogSnapshotToDisk(rows: List<CatalogRow>) {
        runCatching {
            val trimmed = rows.take(MAX_SNAPSHOT_ROWS).map { row ->
                row.copy(items = row.items.take(MAX_SNAPSHOT_ITEMS_PER_ROW))
            }
            val file = File(appContext.filesDir, HOME_CATALOG_CACHE_FILE)
            val temp = File(appContext.filesDir, "$HOME_CATALOG_CACHE_FILE.tmp")
            temp.writeText(snapshotJson.encodeToString(ListSerializer(CatalogRow.serializer()), trimmed))
            temp.renameTo(file)
        }
    }

    private companion object {
        const val PUBLISH_INTERVAL_MS = 160L
        const val HOME_PREFS_NAME = "kestrel_home_state"
        const val KEY_LAST_PROVIDER = "last_selected_provider_id"
        const val HOME_CATALOG_CACHE_FILE = "home_catalog_cache_v1.json"
        const val MAX_SNAPSHOT_ROWS = 16
        const val MAX_SNAPSHOT_ITEMS_PER_ROW = 20
    }

    private fun filterRows(rows: List<CatalogRow>, providerId: String?): List<CatalogRow> =
        if (providerId == null) rows else rows.filter { it.providerId == providerId }

    private fun filterErrors(errors: Map<String, String>, providerId: String?): List<String> =
        if (providerId == null) errors.values.toList() else listOfNotNull(errors[providerId])
}
