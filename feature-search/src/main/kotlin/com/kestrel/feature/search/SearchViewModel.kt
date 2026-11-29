// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.ProviderSearchResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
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
    val hasSearched: Boolean = false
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

    init {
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

    fun onQueryChanged(query: String) {
        _uiState.update { it.copy(query = query) }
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
