// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.ExtensionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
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
    /** Trailer url (YouTube) of hero banner titles, by [heroKey]; absent = not looked up yet or none. */
    val heroTrailers: Map<String, String> = emptyMap()
)

/** Stable key of a hero banner title. */
fun heroKey(item: MediaSummary): String = "${item.providerId}:${item.id}"


@OptIn(FlowPreview::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
    private val extensionRepository: ExtensionRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var fetchJob: Job? = null
    private var allCachedRows: List<CatalogRow> = emptyList()
    private var allCachedErrors: Map<String, String> = emptyMap()
    private var lastLoadedProviderIds: Set<String> = emptySet()
    private val serviceJobs = HashMap<StreamingServiceFilter, Job>()
    private val heroTrailerRequested = HashSet<String>()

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

    fun loadServiceRows(service: StreamingServiceFilter) {
        if (service == StreamingServiceFilter.ALL) return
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
