// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.ProviderSearchResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchProviderChoice(
    val providerId: String,
    val name: String
)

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
    val isLoadingDiscovery: Boolean = false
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
