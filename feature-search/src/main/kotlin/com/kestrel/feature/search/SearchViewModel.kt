// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MetaAddons
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.ProviderSearchResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

data class SearchProviderChoice(
    val providerId: String,
    val name: String
)

/** Stable key for enriched metadata cached for focused TV search results. */
fun searchHeroKey(item: MediaSummary): String = "${item.providerId}:${item.id}"

data class SearchUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val activeProviderCount: Int = 0,
    val providers: List<SearchProviderChoice> = emptyList(),
    val singleProviderMode: Boolean = false,
    val selectedProviderId: String? = null,
    val groups: List<ProviderSearchResult> = emptyList(),
    val hasSearched: Boolean = false,
    val selectedNetwork: StreamingServiceFilter = StreamingServiceFilter.ALL,
    val discoveryItems: List<MediaSummary> = emptyList(),
    val suggestionItems: List<MediaSummary> = emptyList(),
    val isLoadingDiscovery: Boolean = false,
    /** Enriched metadata (title logo, backdrop, plot, genres, runtime, IMDb rating, cert) for TV Search preview. */
    val focusedDetails: Map<String, MediaDetails> = emptyMap()
) {
    val selectedProviderName: String?
        get() = providers.firstOrNull { it.providerId == selectedProviderId }?.name
}

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var liveDebounceJob: Job? = null
    private var discoveryJob: Job? = null
    private val focusedDetailsRequested = HashSet<String>()

    init {
        loadDiscovery(StreamingServiceFilter.ALL)
        viewModelScope.launch {
            catalogRepository.syncEnabledPlugins()
            catalogRepository.activeProviders.collectLatest { providers ->
                val choices = providers.map { SearchProviderChoice(it.providerId, it.name) }
                _uiState.update { current ->
                    val resolvedSelected = when {
                        current.singleProviderMode -> {
                            current.selectedProviderId?.takeIf { id -> choices.any { it.providerId == id } }
                                ?: choices.firstOrNull()?.providerId
                        }
                        else -> null
                    }
                    current.copy(
                        activeProviderCount = choices.size,
                        providers = choices,
                        selectedProviderId = resolvedSelected
                    )
                }
            }
        }
    }

    fun configureScope(singleProviderMode: Boolean, initialProviderId: String?) {
        _uiState.update { current ->
            val targetId = if (singleProviderMode) {
                initialProviderId?.takeIf { id -> current.providers.isEmpty() || current.providers.any { it.providerId == id } }
                    ?: current.selectedProviderId
                    ?: current.providers.firstOrNull()?.providerId
            } else {
                null
            }
            current.copy(
                singleProviderMode = singleProviderMode,
                selectedProviderId = targetId,
                groups = if (current.singleProviderMode != singleProviderMode || current.selectedProviderId != targetId) {
                    emptyList()
                } else {
                    current.groups
                },
                hasSearched = if (current.singleProviderMode != singleProviderMode || current.selectedProviderId != targetId) {
                    false
                } else {
                    current.hasSearched
                }
            )
        }
        if (_uiState.value.query.isNotBlank()) {
            submitSearch()
        }
    }

    fun selectSingleProvider(providerId: String) {
        _uiState.update {
            it.copy(
                singleProviderMode = true,
                selectedProviderId = providerId,
                groups = emptyList()
            )
        }
        if (_uiState.value.query.isNotBlank()) {
            submitSearch()
        }
    }

    /**
     * TV Search provider selector: pass `null` to search across all installed providers, or a
     * specific [providerId] to scope searches to that provider.
     */
    fun selectProviderFilter(providerId: String?) {
        _uiState.update {
            it.copy(
                singleProviderMode = providerId != null,
                selectedProviderId = providerId,
                groups = emptyList()
            )
        }
        if (_uiState.value.query.isNotBlank()) {
            submitLiveSearch(immediate = true)
        }
    }

    /**
     * Enriches a focused TV Search poster once with Title Logo, Backdrop, Synopsis, Rating, Genres,
     * Runtime & Content Rating via Stremio meta addons + TMDB, with origin provider fallback.
     */
    fun requestFocusedDetails(item: MediaSummary) {
        val key = searchHeroKey(item)
        if (_uiState.value.focusedDetails.containsKey(key)) return
        if (!focusedDetailsRequested.add(key)) return
        viewModelScope.launch {
            var gotAnything = false
            var latest = MediaDetails(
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
            try {
                withTimeoutOrNull(7_000L) {
                    catalogRepository.enrichDetailsProgressive(latest)
                        .catch { }
                        .collect { enriched ->
                            latest = mergeSearchDetails(primary = enriched, fallback = latest)
                            gotAnything = true
                            putFocusedDetails(key, latest)
                        }
                }
                val needsFallback = (latest.plot.isNullOrBlank() ||
                    latest.logoUrl.isNullOrBlank() ||
                    latest.backdropUrl.isNullOrBlank()) &&
                    item.providerId != MetaAddons.PROVIDER_ID &&
                    item.url.isNotBlank()
                if (needsFallback) {
                    val loaded = withTimeoutOrNull(4_000L) {
                        catalogRepository.loadDetails(item.providerId, item.url).getOrNull()
                    }
                    if (loaded != null) {
                        latest = mergeSearchDetails(primary = latest, fallback = loaded)
                        gotAnything = true
                        putFocusedDetails(key, latest)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Retry on next focus
            } finally {
                if (!gotAnything) {
                    focusedDetailsRequested.remove(key)
                }
            }
        }
    }

    private fun putFocusedDetails(key: String, details: MediaDetails) {
        _uiState.update { current ->
            val map = if (current.focusedDetails.size >= 40) {
                current.focusedDetails.entries.drop(10).associate { it.toPair() }
            } else {
                current.focusedDetails
            }
            current.copy(focusedDetails = map + (key to details))
        }
    }

    private fun mergeSearchDetails(primary: MediaDetails, fallback: MediaDetails): MediaDetails =
        primary.copy(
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
            tags = primary.tags.ifEmpty { fallback.tags }
        )

    fun selectNetwork(network: StreamingServiceFilter) {
        _uiState.update { it.copy(selectedNetwork = network) }
        val q = _uiState.value.query.trim()
        if (q.isBlank()) {
            loadDiscovery(network)
        } else {
            submitLiveSearch(immediate = true)
        }
    }

    fun resetTvFilters() {
        liveDebounceJob?.cancel()
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                query = "",
                selectedNetwork = StreamingServiceFilter.ALL,
                groups = emptyList(),
                suggestionItems = emptyList(),
                hasSearched = false,
                isSearching = false
            )
        }
        loadDiscovery(StreamingServiceFilter.ALL)
    }

    private fun loadDiscovery(network: StreamingServiceFilter) {
        discoveryJob?.cancel()
        discoveryJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingDiscovery = true) }
            val items = catalogRepository.fetchSearchDiscovery(network)
            _uiState.update { current ->
                if (current.selectedNetwork == network) {
                    current.copy(discoveryItems = items, isLoadingDiscovery = false)
                } else {
                    current.copy(isLoadingDiscovery = false)
                }
            }
        }
    }

    fun onQueryChanged(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    fun onTvLiveQueryChanged(query: String) {
        _uiState.update { it.copy(query = query) }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            liveDebounceJob?.cancel()
            searchJob?.cancel()
            _uiState.update {
                it.copy(
                    isSearching = false,
                    hasSearched = false,
                    groups = emptyList(),
                    suggestionItems = emptyList()
                )
            }
            if (_uiState.value.discoveryItems.isEmpty()) {
                loadDiscovery(_uiState.value.selectedNetwork)
            }
            return
        }
        submitLiveSearch(immediate = false)
    }

    fun submitLiveSearch(immediate: Boolean = true) {
        val current = _uiState.value
        val q = current.query.trim()
        if (q.isBlank()) return
        val network = current.selectedNetwork
        val filterId = if (current.singleProviderMode) current.selectedProviderId else null

        liveDebounceJob?.cancel()
        liveDebounceJob = viewModelScope.launch {
            if (!immediate) delay(300L)
            searchJob?.cancel()
            searchJob = launch {
                _uiState.update { it.copy(isSearching = true, hasSearched = true) }
                coroutineScope {
                    val suggestionsDeferred = async {
                        catalogRepository.searchSuggestions(q, network)
                    }
                    val providersDeferred = async {
                        catalogRepository.searchAll(q, page = 1, providerFilterId = filterId)
                    }
                    val suggestions = suggestionsDeferred.await()
                    _uiState.update { state ->
                        if (state.query.trim() == q) {
                            state.copy(suggestionItems = suggestions)
                        } else {
                            state
                        }
                    }
                    val providerResults = providersDeferred.await()
                    _uiState.update { state ->
                        if (state.query.trim() == q) {
                            state.copy(isSearching = false, groups = providerResults)
                        } else {
                            state.copy(isSearching = false)
                        }
                    }
                }
            }
        }
    }

    fun submitSearch() {
        val current = _uiState.value
        val q = current.query.trim()
        if (q.isBlank()) return

        val filterId = if (current.singleProviderMode) current.selectedProviderId else null
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, hasSearched = true) }
            val results = catalogRepository.searchAll(
                query = q,
                page = 1,
                providerFilterId = filterId
            )
            _uiState.update {
                it.copy(
                    isSearching = false,
                    groups = results
                )
            }
        }
    }
}
