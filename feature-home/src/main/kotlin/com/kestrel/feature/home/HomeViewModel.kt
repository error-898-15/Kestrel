// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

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
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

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
    /** Trailer url (YouTube) of hero banner titles, by [heroKey]; absent = not looked up yet or none. */
    val heroTrailers: Map<String, String> = emptyMap(),
    /** Enriched metadata (logo, backdrop, plot, genres, runtime, rating, status) for TV hero headers. */
    val heroDetails: Map<String, MediaDetails> = emptyMap()
)

/** The titles of one streaming service loaded so far; more pages are appended while scrolling. */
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
    private val libraryRepository: LibraryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var fetchJob: Job? = null
    private var allCachedRows: List<CatalogRow> = emptyList()
    private var allCachedErrors: Map<String, String> = emptyMap()
    private var lastLoadedProviderIds: Set<String> = emptySet()
    private val serviceJobs = HashMap<StreamingServiceFilter, Job>()
    private val heroTrailerRequested = HashSet<String>()
    private val heroDetailsRequested = HashSet<String>()

    init {
        viewModelScope.launch {
            catalogRepository.syncEnabledPlugins(force = false)
        }
        viewModelScope.launch {
            combine(
                catalogRepository.activeProviders,
                extensionRepository.plugins
            ) { list, plugins ->
                val pluginById = plugins.associateBy { it.id }
                list.filter { it.hasCatalog }.map { provider ->
                    val meta = pluginById[provider.pluginId]
                    val animeFlag = MediaType.ANIME in provider.supportedTypes ||
                        MediaType.OVA in provider.supportedTypes ||
                        provider.name.contains("anime", ignoreCase = true) ||
                        (meta?.tvTypes?.any { it.contains("anime", ignoreCase = true) } == true)
                    ProviderOption(
                        providerId = provider.providerId,
                        pluginId = provider.pluginId,
                        name = provider.name,
                        iconUrl = meta?.iconUrl,
                        repoType = provider.repoType,
                        language = provider.language.ifBlank { meta?.language ?: "en" },
                        authors = meta?.authors.orEmpty(),
                        supportedTypes = provider.supportedTypes,
                        isAnimeSource = animeFlag
                    )
                }
            }
                .distinctUntilChanged()
                .debounce(220L)
                .catch { _ ->
                    _uiState.update { it.copy(isLoading = false) }
                }
                .collectLatest { options ->
                    val optionIds = options.map { it.providerId }.toSet()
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

    /**
     * Loads the catalog rows of a streaming service (Netflix, Prime Video, ...) from the Stremio
     * catalog addons. Playback of those titles still goes through the installed providers.
     */
    /** Looks up the trailer of a hero banner title once; the result lands in [HomeUiState.heroTrailers]. */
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

    /** Enriches a focused TV hero title once with logo, backdrop, plot, genres, runtime, rating & status. */
    fun requestHeroDetails(item: MediaSummary) {
        val key = heroKey(item)
        if (_uiState.value.heroDetails.containsKey(key)) return
        if (!heroDetailsRequested.add(key)) return
        viewModelScope.launch {
            var gotAnything = false
            try {
                val skeleton = MediaDetails(
                    id = item.id,
                    providerId = item.providerId,
                    providerName = item.providerName,
                    title = item.title,
                    url = item.url,
                    type = item.type,
                    posterUrl = item.posterUrl,
                    posterHeaders = item.posterHeaders,
                    year = item.year,
                    rating = item.rating
                )
                withTimeoutOrNull(6_000L) {
                    catalogRepository.enrichDetailsProgressive(skeleton)
                        .catch { }
                        .collect { enriched ->
                            gotAnything = true
                            _uiState.update { current ->
                                val map = if (current.heroDetails.size >= 60) {
                                    current.heroDetails.entries.drop(15).associate { it.toPair() }
                                } else {
                                    current.heroDetails
                                }
                                current.copy(heroDetails = map + (key to enriched))
                            }
                        }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Ignore transient errors so the title can retry on next focus
            } finally {
                if (!gotAnything) {
                    heroDetailsRequested.remove(key)
                }
            }
        }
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
            if (selectedAtStart == null) {
                allCachedRows = emptyList()
                allCachedErrors = emptyMap()
            } else {
                allCachedRows = allCachedRows.filterNot { it.providerId == selectedAtStart }
                allCachedErrors = allCachedErrors - selectedAtStart
            }

            _uiState.update {
                it.copy(
                    isLoading = true,
                    rows = filterRows(allCachedRows, selectedAtStart),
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
                    val currentFilter = _uiState.value.selectedProviderId
                    _uiState.update {
                        it.copy(
                            rows = filterRows(allCachedRows, currentFilter),
                            providerErrors = filterErrors(allCachedErrors, currentFilter)
                        )
                    }
                }

            val finalFilter = _uiState.value.selectedProviderId
            _uiState.update {
                it.copy(
                    isLoading = false,
                    rows = filterRows(allCachedRows, finalFilter),
                    providerErrors = filterErrors(allCachedErrors, finalFilter)
                )
            }
        }
    }

    private fun filterRows(rows: List<CatalogRow>, providerId: String?): List<CatalogRow> =
        if (providerId == null) rows else rows.filter { it.providerId == providerId }

    private fun filterErrors(errors: Map<String, String>, providerId: String?): List<String> =
        if (providerId == null) errors.values.toList() else listOfNotNull(errors[providerId])
}
