// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.domain.model.GenreCategory
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.SearchContentCategory
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.ProviderSearchResult
import com.kestrel.domain.repository.SettingsRepository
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
    val name: String,
    val language: String = ""
)

val DefaultSearchGenreCategories = listOf(
    GenreCategory("action", "action", tmdbMovieGenreId = 28, tmdbTvGenreId = 10759, tintHex = 0xFF6B6257),
    GenreCategory("comedy", "comedy", tmdbMovieGenreId = 35, tmdbTvGenreId = 35, tintHex = 0xFF6F5E66),
    GenreCategory("sci-fi", "sci-fi", tmdbMovieGenreId = 878, tmdbTvGenreId = 10765, tintHex = 0xFF535B66),
    GenreCategory("horror", "horror", tmdbMovieGenreId = 27, tmdbTvGenreId = 9648, tintHex = 0xFF5B3B45),
    GenreCategory("thriller", "thriller", tmdbMovieGenreId = 53, tmdbTvGenreId = 80, tintHex = 0xFF3E4440),
    GenreCategory("drama", "drama", tmdbMovieGenreId = 18, tmdbTvGenreId = 18, tintHex = 0xFF6E5746),
    GenreCategory("romance", "romance", tmdbMovieGenreId = 10749, tmdbTvGenreId = 10749, tintHex = 0xFF7D4B26),
    GenreCategory("crime", "crime", tmdbMovieGenreId = 80, tmdbTvGenreId = 80, tintHex = 0xFF5B4A3C)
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
    val isLoadingDiscovery: Boolean = false,
    // Redesigned Phone Search state
    val selectedCategory: SearchContentCategory = SearchContentCategory.MOVIES,
    val selectedProviderFilterIds: Set<String> = emptySet(),
    val recentSearches: List<String> = emptyList(),
    val forYouTags: List<String> = listOf(
        "Drama",
        "Comedy",
        "Sci-Fi & Fantasy",
        "best action movies",
        "best thrillers",
        "best crime shows"
    ),
    val genreCategories: List<GenreCategory> = DefaultSearchGenreCategories,
    val genreArtwork: Map<String, String> = emptyMap(),
    val activeGenre: GenreCategory? = null,
    val genreItems: List<MediaSummary> = emptyList(),
    val isLoadingGenre: Boolean = false,
    val genreError: String? = null,
    val phoneSuggestions: List<MediaSummary> = emptyList(),
    val isLoadingSuggestions: Boolean = false
) {
    val selectedProviderName: String?
        get() = providers.firstOrNull { it.providerId == selectedProviderId }?.name
}

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var liveDebounceJob: Job? = null
    private var discoveryJob: Job? = null
    private var phoneSuggestJob: Job? = null
    private var genreJob: Job? = null
    private var artworkJob: Job? = null

    init {
        loadDiscovery(StreamingServiceFilter.ALL)
        loadGenreArtwork(SearchContentCategory.MOVIES)
        viewModelScope.launch {
            settingsRepository.recentSearches.collectLatest { recents ->
                _uiState.update { state ->
                    state.copy(
                        recentSearches = recents,
                        forYouTags = buildForYouTags(state.selectedCategory, recents)
                    )
                }
            }
        }
        viewModelScope.launch {
            catalogRepository.syncEnabledPlugins()
            catalogRepository.activeProviders.collectLatest { providers ->
                val choices = providers.map {
                    SearchProviderChoice(it.providerId, it.name, it.language)
                }
                _uiState.update { current ->
                    val resolvedSelected = when {
                        current.singleProviderMode -> {
                            current.selectedProviderId?.takeIf { id -> choices.any { it.providerId == id } }
                                ?: choices.firstOrNull()?.providerId
                        }
                        else -> null
                    }
                    val validFilterIds = current.selectedProviderFilterIds.filter { id ->
                        choices.any { it.providerId == id }
                    }.toSet()
                    current.copy(
                        activeProviderCount = choices.size,
                        providers = choices,
                        selectedProviderId = resolvedSelected,
                        selectedProviderFilterIds = validFilterIds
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
            val nextFilterIds = if (singleProviderMode && targetId != null) {
                setOf(targetId)
            } else {
                current.selectedProviderFilterIds
            }
            current.copy(
                singleProviderMode = singleProviderMode,
                selectedProviderId = targetId,
                selectedProviderFilterIds = nextFilterIds,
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
                selectedProviderFilterIds = setOf(providerId),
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
                selectedProviderFilterIds = if (providerId != null) setOf(providerId) else emptySet(),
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

        val filterIds = resolvePhoneProviderFilterIds(current)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, hasSearched = true) }
            val results = catalogRepository.searchAll(
                query = q,
                page = 1,
                providerFilterId = if (filterIds?.size == 1) filterIds.first() else null,
                providerFilterIds = filterIds
            )
            _uiState.update {
                it.copy(
                    isSearching = false,
                    groups = results
                )
            }
        }
    }

    // ==================== PHONE REDESIGNED SEARCH ====================

    fun selectCategory(category: SearchContentCategory) {
        if (_uiState.value.selectedCategory == category) return
        _uiState.update { state ->
            state.copy(
                selectedCategory = category,
                activeGenre = null,
                genreItems = emptyList(),
                genreError = null,
                forYouTags = buildForYouTags(category, state.recentSearches)
            )
        }
        loadGenreArtwork(category)
        val q = _uiState.value.query.trim()
        if (q.isNotEmpty() && !_uiState.value.hasSearched) {
            fetchPhoneSuggestions(q, category, immediate = true)
        }
    }

    fun onPhoneQueryChanged(query: String) {
        _uiState.update {
            it.copy(
                query = query,
                activeGenre = null,
                hasSearched = false,
                groups = if (query.isBlank()) emptyList() else it.groups
            )
        }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            phoneSuggestJob?.cancel()
            searchJob?.cancel()
            _uiState.update {
                it.copy(
                    phoneSuggestions = emptyList(),
                    isLoadingSuggestions = false,
                    isSearching = false,
                    hasSearched = false,
                    groups = emptyList()
                )
            }
            return
        }
        fetchPhoneSuggestions(trimmed, _uiState.value.selectedCategory, immediate = false)
    }

    fun submitPhoneSearch(overrideQuery: String? = null) {
        val q = (overrideQuery ?: _uiState.value.query).trim()
        if (q.isBlank()) return
        phoneSuggestJob?.cancel()
        genreJob?.cancel()
        _uiState.update {
            it.copy(
                query = q,
                activeGenre = null,
                isLoadingSuggestions = false,
                isSearching = true,
                hasSearched = true,
                groups = emptyList()
            )
        }
        viewModelScope.launch {
            runCatching { settingsRepository.addRecentSearch(q) }
        }
        val filterIds = resolvePhoneProviderFilterIds(_uiState.value)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val results = catalogRepository.searchAll(
                query = q,
                page = 1,
                providerFilterId = if (filterIds?.size == 1) filterIds.first() else null,
                providerFilterIds = filterIds
            )
            _uiState.update { state ->
                if (state.query.trim() == q) {
                    state.copy(isSearching = false, groups = results)
                } else {
                    state.copy(isSearching = false)
                }
            }
        }
    }

    fun toggleProviderFilterSelection(providerId: String) {
        _uiState.update { state ->
            val next = if (providerId in state.selectedProviderFilterIds) {
                state.selectedProviderFilterIds - providerId
            } else {
                state.selectedProviderFilterIds + providerId
            }
            state.copy(
                singleProviderMode = next.size == 1,
                selectedProviderId = if (next.size == 1) next.first() else null,
                selectedProviderFilterIds = next
            )
        }
        if (_uiState.value.hasSearched && _uiState.value.query.isNotBlank()) {
            submitPhoneSearch()
        }
    }

    fun clearProviderFilterSelection() {
        _uiState.update {
            it.copy(
                singleProviderMode = false,
                selectedProviderId = null,
                selectedProviderFilterIds = emptySet()
            )
        }
        if (_uiState.value.hasSearched && _uiState.value.query.isNotBlank()) {
            submitPhoneSearch()
        }
    }

    fun openGenre(genre: GenreCategory) {
        val category = _uiState.value.selectedCategory
        val genreId = if (category == SearchContentCategory.MOVIES) {
            genre.tmdbMovieGenreId
        } else {
            genre.tmdbTvGenreId
        }
        genreJob?.cancel()
        _uiState.update {
            it.copy(
                activeGenre = genre,
                genreItems = emptyList(),
                isLoadingGenre = true,
                genreError = null
            )
        }
        genreJob = viewModelScope.launch {
            val page = catalogRepository.discoverByGenre(genreId, category, page = 1)
            _uiState.update { state ->
                if (state.activeGenre?.id == genre.id) {
                    state.copy(
                        genreItems = page.items,
                        isLoadingGenre = false,
                        genreError = if (page.failed && page.items.isEmpty()) {
                            "Couldn't load this genre. Check your connection and try again."
                        } else {
                            null
                        }
                    )
                } else {
                    state.copy(isLoadingGenre = false)
                }
            }
        }
    }

    fun closeGenre() {
        genreJob?.cancel()
        _uiState.update {
            it.copy(
                activeGenre = null,
                genreItems = emptyList(),
                isLoadingGenre = false,
                genreError = null
            )
        }
    }

    fun removeRecentSearch(query: String) {
        viewModelScope.launch {
            settingsRepository.removeRecentSearch(query)
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            settingsRepository.clearRecentSearches()
        }
    }

    private fun loadGenreArtwork(category: SearchContentCategory) {
        artworkJob?.cancel()
        artworkJob = viewModelScope.launch {
            val art = runCatching { catalogRepository.fetchGenreArtwork(category) }.getOrDefault(emptyMap())
            if (art.isNotEmpty()) {
                _uiState.update { state ->
                    if (state.selectedCategory == category) {
                        state.copy(genreArtwork = art)
                    } else {
                        state
                    }
                }
            }
        }
    }

    private fun fetchPhoneSuggestions(
        query: String,
        category: SearchContentCategory,
        immediate: Boolean
    ) {
        phoneSuggestJob?.cancel()
        phoneSuggestJob = viewModelScope.launch {
            if (!immediate) delay(280L)
            _uiState.update { it.copy(isLoadingSuggestions = true) }
            val items = runCatching {
                catalogRepository.searchSuggestionsByCategory(query, category)
            }.getOrDefault(emptyList())
            _uiState.update { state ->
                if (state.query.trim() == query && state.selectedCategory == category) {
                    state.copy(phoneSuggestions = items, isLoadingSuggestions = false)
                } else {
                    state.copy(isLoadingSuggestions = false)
                }
            }
        }
    }

    private fun resolvePhoneProviderFilterIds(state: SearchUiState): Set<String>? = when {
        state.selectedProviderFilterIds.isNotEmpty() -> state.selectedProviderFilterIds
        state.singleProviderMode && state.selectedProviderId != null -> setOf(state.selectedProviderId)
        else -> null
    }

    private fun buildForYouTags(
        category: SearchContentCategory,
        recents: List<String>
    ): List<String> {
        val base = when (category) {
            SearchContentCategory.MOVIES -> listOf(
                "Drama",
                "Comedy",
                "Sci-Fi & Fantasy",
                "best action movies",
                "best thrillers",
                "best crime movies"
            )
            SearchContentCategory.TV_SERIES -> listOf(
                "Drama",
                "Crime",
                "Sci-Fi & Fantasy",
                "best mystery series",
                "best thrillers",
                "best comedy shows"
            )
            SearchContentCategory.ANIME -> listOf(
                "Shonen",
                "Action",
                "Fantasy",
                "top anime 2025",
                "isekai series",
                "sci-fi anime"
            )
            SearchContentCategory.ASIAN_DRAMA -> listOf(
                "K-Drama",
                "Romance",
                "Crime",
                "best korean thrillers",
                "historical drama",
                "top c-drama"
            )
        }
        val recentAffinities = recents.take(2)
        return (base + recentAffinities).distinct().take(6)
    }
}
