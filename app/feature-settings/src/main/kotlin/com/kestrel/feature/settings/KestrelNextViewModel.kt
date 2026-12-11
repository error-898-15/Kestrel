// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.data.notifications.AiRecommendationWorker
import com.kestrel.domain.model.AiChatMessage
import com.kestrel.domain.model.AiCuratorPreferences
import com.kestrel.domain.model.AiProviderConfig
import com.kestrel.domain.model.AiProviderType
import com.kestrel.domain.model.AiRecommendedPick
import com.kestrel.domain.model.DiscoveredGitHubRepo
import com.kestrel.domain.model.DiscoveredLanServer
import com.kestrel.domain.model.DiscoveredProviderPreview
import com.kestrel.domain.model.HomeServerConfig
import com.kestrel.domain.model.HomeServerType
import com.kestrel.domain.model.IntegrationAccount
import com.kestrel.domain.model.IntegrationCatalogItem
import com.kestrel.domain.model.IntegrationLibraryStatus
import com.kestrel.domain.model.IntegrationService
import com.kestrel.domain.model.KestrelDeviceAuthSession
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.QuickConnectChallenge
import com.kestrel.domain.model.RepoEcosystemCategory
import com.kestrel.domain.model.UserMediaRating
import com.kestrel.domain.repository.AiCuratorRepository
import com.kestrel.domain.model.PluginInstallState
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.GitHubRepoBrowserRepository
import com.kestrel.domain.repository.PluginTestResult
import com.kestrel.domain.repository.HomeServerRepository
import com.kestrel.domain.repository.IntegrationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class RepoFilterMode { ALL, NOT_ADDED, ADDED }

data class BrowseRepoUiState(
    val selectedEcosystem: RepoEcosystemCategory = RepoEcosystemCategory.ALL,
    val filterMode: RepoFilterMode = RepoFilterMode.ALL,
    val searchQuery: String = "",
    val isLoading: Boolean = false,
    val repos: List<DiscoveredGitHubRepo> = emptyList(),
    val inspectingRepo: DiscoveredGitHubRepo? = null,
    val inspectedProviders: List<DiscoveredProviderPreview> = emptyList(),
    val isInspecting: Boolean = false,
    val installingProviderIds: Set<String> = emptySet(),
    val testingProviderIds: Set<String> = emptySet(),
    val providerTestResults: Map<String, PluginTestResult> = emptyMap(),
    val addingRepoIds: Set<String> = emptySet(),
    val notice: String? = null,
    val error: String? = null
)

data class HomeServerUiState(
    val isScanningLan: Boolean = false,
    val discoveredLan: List<DiscoveredLanServer> = emptyList(),
    val isConnecting: Boolean = false,
    val activeQuickConnect: QuickConnectChallenge? = null,
    val browsingServer: HomeServerConfig? = null,
    val serverItems: List<MediaSummary> = emptyList(),
    val isBrowsingServer: Boolean = false,
    val notice: String? = null,
    val error: String? = null
)

data class IntegrationsUiState(
    val isBusy: Boolean = false,
    val activeDeviceAuth: KestrelDeviceAuthSession? = null,
    val pendingOAuthUrl: String? = null,
    val browsingService: IntegrationService? = null,
    val selectedLibraryStatus: IntegrationLibraryStatus = IntegrationLibraryStatus.WATCHING,
    val catalogItems: List<IntegrationCatalogItem> = emptyList(),
    val isLoadingCatalog: Boolean = false,
    val notice: String? = null,
    val error: String? = null
)

data class AiCuratorUiState(
    val isSending: Boolean = false,
    val isGeneratingPicks: Boolean = false,
    val notice: String? = null,
    val error: String? = null
)

@HiltViewModel
class KestrelNextViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val homeServerRepository: HomeServerRepository,
    private val integrationRepository: IntegrationRepository,
    private val aiCuratorRepository: AiCuratorRepository,
    private val repoBrowserRepository: GitHubRepoBrowserRepository,
    private val catalogRepository: CatalogRepository
) : ViewModel() {

    val homeServers: StateFlow<List<HomeServerConfig>> = homeServerRepository.servers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val integrationAccounts: StateFlow<List<IntegrationAccount>> = integrationRepository.accounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val userRatings: StateFlow<List<UserMediaRating>> = integrationRepository.ratings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val aiPreferences: StateFlow<AiCuratorPreferences> = aiCuratorRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AiCuratorPreferences())

    val aiChatMessages: StateFlow<List<AiChatMessage>> = aiCuratorRepository.chatMessages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val aiLatestPicks: StateFlow<List<AiRecommendedPick>> = aiCuratorRepository.latestRecommendations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _browseUi = MutableStateFlow(BrowseRepoUiState())
    val browseUi: StateFlow<BrowseRepoUiState> = _browseUi.asStateFlow()

    private val _homeServerUi = MutableStateFlow(HomeServerUiState())
    val homeServerUi: StateFlow<HomeServerUiState> = _homeServerUi.asStateFlow()

    private val _integrationsUi = MutableStateFlow(IntegrationsUiState())
    val integrationsUi: StateFlow<IntegrationsUiState> = _integrationsUi.asStateFlow()

    private val _aiUi = MutableStateFlow(AiCuratorUiState())
    val aiUi: StateFlow<AiCuratorUiState> = _aiUi.asStateFlow()

    init {
        viewModelScope.launch { homeServerRepository.registerEnabledServersInRuntime() }
    }

    // ── Browse Repository (GitHub + Community Market) ─────────────────────────
    fun loadDiscoveredRepos(
        ecosystem: RepoEcosystemCategory = _browseUi.value.selectedEcosystem,
        query: String = _browseUi.value.searchQuery,
        forceRefresh: Boolean = false
    ) {
        _browseUi.update {
            it.copy(
                selectedEcosystem = ecosystem,
                searchQuery = query,
                isLoading = true,
                error = null
            )
        }
        viewModelScope.launch {
            repoBrowserRepository.discoverRepositories(ecosystem, query, forceRefresh)
                .onSuccess { repos ->
                    _browseUi.update { it.copy(isLoading = false, repos = repos) }
                }
                .onFailure { err ->
                    _browseUi.update { it.copy(isLoading = false, error = err.message ?: "Discovery failed") }
                }
        }
    }

    fun setRepoFilterMode(mode: RepoFilterMode) {
        _browseUi.update { it.copy(filterMode = mode) }
    }

    fun setRepoSearchQuery(query: String) {
        _browseUi.update { it.copy(searchQuery = query) }
    }

    fun addRepoDirectly(repo: DiscoveredGitHubRepo) {
        viewModelScope.launch {
            _browseUi.update { it.copy(addingRepoIds = it.addingRepoIds + repo.id, error = null, notice = null) }
            repoBrowserRepository.addDiscoveredRepo(repo)
                .onSuccess {
                    _browseUi.update { st ->
                        st.copy(
                            addingRepoIds = st.addingRepoIds - repo.id,
                            repos = st.repos.map { if (it.id == repo.id) it.copy(isAdded = true) else it },
                            notice = "Added ${repo.displayName} to Kestrel"
                        )
                    }
                }
                .onFailure { err ->
                    _browseUi.update {
                        it.copy(
                            addingRepoIds = it.addingRepoIds - repo.id,
                            error = err.message ?: "Failed to add repository"
                        )
                    }
                }
        }
    }

    fun openRepoPreview(repo: DiscoveredGitHubRepo) {
        _browseUi.update {
            it.copy(inspectingRepo = repo, inspectedProviders = emptyList(), isInspecting = true, error = null)
        }
        viewModelScope.launch {
            repoBrowserRepository.inspectRepoProviders(repo)
                .onSuccess { providers ->
                    _browseUi.update { it.copy(isInspecting = false, inspectedProviders = providers) }
                }
                .onFailure { err ->
                    _browseUi.update {
                        it.copy(isInspecting = false, error = err.message ?: "Failed to inspect repo manifest")
                    }
                }
        }
    }

    fun closeRepoPreview() {
        _browseUi.update { it.copy(inspectingRepo = null, inspectedProviders = emptyList(), isInspecting = false) }
    }

    fun downloadProviderFromBrowser(repo: DiscoveredGitHubRepo, provider: DiscoveredProviderPreview) {
        viewModelScope.launch {
            _browseUi.update {
                it.copy(installingProviderIds = it.installingProviderIds + provider.id, error = null, notice = null)
            }
            repoBrowserRepository.installProviderFromBrowser(repo, provider)
                .onSuccess {
                    _browseUi.update { st ->
                        st.copy(
                            installingProviderIds = st.installingProviderIds - provider.id,
                            inspectedProviders = st.inspectedProviders.map {
                                if (it.id == provider.id) it.copy(isInstalled = true) else it
                            },
                            repos = st.repos.map { if (it.id == repo.id) it.copy(isAdded = true) else it },
                            notice = "Installed ${provider.name} — ready to use!"
                        )
                    }
                }
                .onFailure { err ->
                    _browseUi.update {
                        it.copy(
                            installingProviderIds = it.installingProviderIds - provider.id,
                            error = err.message ?: "Download failed"
                        )
                    }
                }
        }
    }

    fun testProviderFromBrowser(repo: DiscoveredGitHubRepo, provider: DiscoveredProviderPreview) {
        if (provider.id in _browseUi.value.testingProviderIds) return
        viewModelScope.launch {
            _browseUi.update {
                it.copy(
                    testingProviderIds = it.testingProviderIds + provider.id,
                    notice = "Testing ${provider.name} (Home → Details → Servers)...",
                    error = null
                )
            }
            val mappedRepoType = when (repo.ecosystem) {
                RepoEcosystemCategory.CLOUDSTREAM -> RepoType.CLOUDSTREAM
                RepoEcosystemCategory.ECHO -> RepoType.ECHO
                RepoEcosystemCategory.SEANIME -> RepoType.SEANIME
                RepoEcosystemCategory.NUVIO -> RepoType.NUVIO
                RepoEcosystemCategory.STREMIO -> RepoType.STREMIO
                RepoEcosystemCategory.VEGA -> RepoType.VEGA
                RepoEcosystemCategory.ZANGETSU -> RepoType.ZANGETSU
                RepoEcosystemCategory.SKYSTREAM -> RepoType.SKYSTREAM
                RepoEcosystemCategory.HIKARI -> RepoType.HIKARI
                RepoEcosystemCategory.SORA, RepoEcosystemCategory.ANYMEX -> RepoType.ANYMEX
                RepoEcosystemCategory.LEGADO -> RepoType.LEGADO
                else -> RepoType.NUVIO
            }
            val synthetic = PluginMetadata(
                id = provider.pluginId ?: "browse:${repo.id}:${provider.id}",
                repoId = repo.id,
                repoType = mappedRepoType,
                internalName = provider.id.ifBlank { provider.name },
                displayName = provider.name,
                description = provider.description,
                language = provider.language,
                version = provider.version.toIntOrNull() ?: 1,
                downloadUrl = provider.downloadUrl,
                iconUrl = provider.iconUrl,
                tvTypes = provider.types,
                installState = if (provider.isInstalled) PluginInstallState.INSTALLED else PluginInstallState.NOT_INSTALLED
            )
            val result = catalogRepository.testPlugin(synthetic)
            _browseUi.update { st ->
                st.copy(
                    testingProviderIds = st.testingProviderIds - provider.id,
                    providerTestResults = st.providerTestResults + (provider.id to result),
                    notice = if (result.passed) "${provider.name}: ${result.summary}" else null,
                    error = if (!result.passed) "${provider.name}: ${result.summary}" else null
                )
            }
        }
    }

    fun clearBrowseBanner() {
        _browseUi.update { it.copy(notice = null, error = null) }
    }

    // ── Home Servers ──────────────────────────────────────────────────────────
    fun scanLanHomeServers() {
        viewModelScope.launch {
            _homeServerUi.update { it.copy(isScanningLan = true, error = null, notice = null) }
            val found = homeServerRepository.discoverLanServers()
            _homeServerUi.update {
                it.copy(
                    isScanningLan = false,
                    discoveredLan = found,
                    notice = if (found.isEmpty()) "No Jellyfin/Emby servers responded on LAN. Check the Setup Guide below to add by IP." else "Found ${found.size} local server(s)"
                )
            }
        }
    }

    fun addHomeServer(
        name: String,
        type: HomeServerType,
        baseUrl: String,
        username: String,
        passwordOrToken: String,
        useTokenDirectly: Boolean
    ) {
        viewModelScope.launch {
            _homeServerUi.update { it.copy(isConnecting = true, error = null, notice = null) }
            homeServerRepository.authenticateAndAddServer(
                name = name,
                type = type,
                baseUrl = baseUrl,
                username = username,
                passwordOrToken = passwordOrToken,
                useTokenDirectly = useTokenDirectly
            ).onSuccess { srv ->
                _homeServerUi.update {
                    it.copy(isConnecting = false, notice = "Connected to ${srv.name} (${srv.libraries.size} libraries)")
                }
            }.onFailure { err ->
                _homeServerUi.update { it.copy(isConnecting = false, error = err.message ?: "Connection failed") }
            }
        }
    }

    fun startQuickConnect(type: HomeServerType, baseUrl: String) {
        viewModelScope.launch {
            _homeServerUi.update { it.copy(isConnecting = true, error = null) }
            homeServerRepository.startQuickConnect(type, baseUrl)
                .onSuccess { challenge ->
                    _homeServerUi.update { it.copy(isConnecting = false, activeQuickConnect = challenge) }
                }
                .onFailure { err ->
                    _homeServerUi.update { it.copy(isConnecting = false, error = err.message) }
                }
        }
    }

    fun completeQuickConnect(name: String, type: HomeServerType, baseUrl: String) {
        val challenge = _homeServerUi.value.activeQuickConnect ?: return
        viewModelScope.launch {
            _homeServerUi.update { it.copy(isConnecting = true, error = null) }
            homeServerRepository.pollQuickConnect(name, type, baseUrl, challenge)
                .onSuccess { srv ->
                    _homeServerUi.update {
                        it.copy(isConnecting = false, activeQuickConnect = null, notice = "Paired ${srv.name}")
                    }
                }
                .onFailure { err ->
                    _homeServerUi.update { it.copy(isConnecting = false, error = err.message) }
                }
        }
    }

    fun openHomeServerLibrary(server: HomeServerConfig, libraryId: String? = null) {
        _homeServerUi.update {
            it.copy(browsingServer = server, isBrowsingServer = true, serverItems = emptyList(), error = null)
        }
        viewModelScope.launch {
            homeServerRepository.browseServerItems(server.id, libraryId)
                .onSuccess { items ->
                    _homeServerUi.update { it.copy(isBrowsingServer = false, serverItems = items) }
                }
                .onFailure { err ->
                    _homeServerUi.update { it.copy(isBrowsingServer = false, error = err.message ?: "Failed to load server library") }
                }
        }
    }

    fun closeHomeServerLibrary() {
        _homeServerUi.update { it.copy(browsingServer = null, serverItems = emptyList(), isBrowsingServer = false) }
    }

    fun toggleServer(serverId: String, enabled: Boolean) = viewModelScope.launch {
        homeServerRepository.toggleServerEnabled(serverId, enabled)
    }

    fun toggleServerLibrary(serverId: String, libraryId: String, enabled: Boolean) = viewModelScope.launch {
        homeServerRepository.toggleLibraryEnabled(serverId, libraryId, enabled)
    }

    fun updateServerPlayback(serverId: String, directPlay: Boolean, bitrateMbps: Int) = viewModelScope.launch {
        homeServerRepository.updatePlaybackOptions(serverId, directPlay, bitrateMbps)
    }

    fun removeServer(serverId: String) = viewModelScope.launch {
        homeServerRepository.removeServer(serverId)
    }

    fun clearHomeServerBanner() {
        _homeServerUi.update { it.copy(notice = null, error = null) }
    }

    // ── Integrations & Kestrel Auth ───────────────────────────────────────────
    fun saveIntegrationCredentials(service: IntegrationService, apiKey: String, accessToken: String, username: String) {
        viewModelScope.launch {
            _integrationsUi.update { it.copy(isBusy = true, error = null, notice = null) }
            integrationRepository.saveApiKeyOrToken(service, apiKey, accessToken, username)
                .onSuccess { acc ->
                    _integrationsUi.update {
                        it.copy(isBusy = false, notice = "${service.displayName} connected (${acc.username})")
                    }
                }
                .onFailure { err ->
                    _integrationsUi.update { it.copy(isBusy = false, error = err.message) }
                }
        }
    }

    fun launchBrowserOAuth(service: IntegrationService, clientIdInput: String) {
        viewModelScope.launch {
            _integrationsUi.update { it.copy(isBusy = true, error = null, notice = null) }
            integrationRepository.buildBrowserOAuthUrl(service, clientIdInput)
                .onSuccess { url ->
                    _integrationsUi.update { it.copy(isBusy = false, pendingOAuthUrl = url) }
                }
                .onFailure { err ->
                    _integrationsUi.update { it.copy(isBusy = false, error = err.message) }
                }
        }
    }

    fun consumePendingOAuthUrl() {
        _integrationsUi.update { it.copy(pendingOAuthUrl = null) }
    }

    fun startIntegrationDeviceAuth(service: IntegrationService) {
        viewModelScope.launch {
            _integrationsUi.update { it.copy(isBusy = true, error = null) }
            integrationRepository.startDeviceAuth(service)
                .onSuccess { session ->
                    _integrationsUi.update { it.copy(isBusy = false, activeDeviceAuth = session) }
                }
                .onFailure { err ->
                    _integrationsUi.update { it.copy(isBusy = false, error = err.message) }
                }
        }
    }

    fun confirmIntegrationDeviceAuth() {
        val session = _integrationsUi.value.activeDeviceAuth ?: return
        viewModelScope.launch {
            _integrationsUi.update { it.copy(isBusy = true, error = null) }
            integrationRepository.pollDeviceAuth(session)
                .onSuccess { acc ->
                    _integrationsUi.update {
                        it.copy(isBusy = false, activeDeviceAuth = null, notice = "${acc.service.displayName} authorized!")
                    }
                }
                .onFailure { err ->
                    _integrationsUi.update { it.copy(isBusy = false, error = err.message) }
                }
        }
    }

    fun openIntegrationCatalog(
        service: IntegrationService,
        status: IntegrationLibraryStatus = IntegrationLibraryStatus.WATCHING
    ) {
        _integrationsUi.update {
            it.copy(
                browsingService = service,
                selectedLibraryStatus = status,
                isLoadingCatalog = true,
                catalogItems = emptyList(),
                error = null
            )
        }
        viewModelScope.launch {
            integrationRepository.fetchConnectedCatalog(service, status)
                .onSuccess { items ->
                    _integrationsUi.update { it.copy(isLoadingCatalog = false, catalogItems = items) }
                }
                .onFailure { err ->
                    _integrationsUi.update { it.copy(isLoadingCatalog = false, error = err.message ?: "Failed to load catalog") }
                }
        }
    }

    fun closeIntegrationCatalog() {
        _integrationsUi.update { it.copy(browsingService = null, catalogItems = emptyList(), isLoadingCatalog = false) }
    }

    fun rateCatalogItemAndSync(item: IntegrationCatalogItem, scoreOutOf10: Float) {
        viewModelScope.launch {
            _integrationsUi.update { it.copy(isBusy = true, error = null, notice = null) }
            val details = MediaDetails(
                id = item.id,
                providerId = item.service.name,
                providerName = item.service.displayName,
                title = item.title,
                url = item.id,
                type = item.mediaType,
                year = item.year,
                posterUrl = item.posterUrl,
                backdropUrl = item.backdropUrl,
                plot = item.overview
            )
            integrationRepository.rateAndSyncMedia(details, scoreOutOf10)
                .onSuccess { res ->
                    val summary = res.syncedResults.entries.joinToString(" · ") { "${it.key}: ${it.value}" }
                    _integrationsUi.update {
                        it.copy(isBusy = false, notice = "Rated ${item.title} ($scoreOutOf10/10) — $summary")
                    }
                }
                .onFailure { err ->
                    _integrationsUi.update { it.copy(isBusy = false, error = err.message) }
                }
        }
    }

    fun disconnectIntegration(service: IntegrationService) = viewModelScope.launch {
        integrationRepository.disconnect(service)
        _integrationsUi.update { it.copy(notice = "Disconnected ${service.displayName}") }
    }

    fun updateIntegrationToggles(
        service: IntegrationService,
        autoSyncRatings: Boolean,
        autoSyncWatchHistory: Boolean,
        useForMetadata: Boolean,
        useForTrailers: Boolean
    ) = viewModelScope.launch {
        integrationRepository.updateAccountPreferences(
            service, autoSyncRatings, autoSyncWatchHistory, useForMetadata, useForTrailers
        )
    }

    fun clearIntegrationsBanner() {
        _integrationsUi.update { it.copy(notice = null, error = null) }
    }

    // ── Multi-AI Curator ──────────────────────────────────────────────────────
    fun selectAiProvider(provider: AiProviderType) = viewModelScope.launch {
        aiCuratorRepository.updatePreferences { it.copy(activeProvider = provider) }
    }

    fun saveAiProviderConfig(config: AiProviderConfig) = viewModelScope.launch {
        aiCuratorRepository.updatePreferences { prefs ->
            val updatedList = prefs.providers.map { if (it.provider == config.provider) config else it }
            prefs.copy(activeProvider = config.provider, providers = updatedList)
        }
        _aiUi.update { it.copy(notice = "Connected ${config.provider.displayName} (${config.model})") }
    }

    fun setProactiveNotifications(enabled: Boolean, intervalHours: Int) = viewModelScope.launch {
        aiCuratorRepository.updatePreferences {
            it.copy(proactiveNotificationsEnabled = enabled, checkIntervalHours = intervalHours)
        }
        if (enabled) {
            AiRecommendationWorker.schedule(appContext, intervalHours.toLong())
        }
    }

    fun sendAiChat(prompt: String) {
        if (prompt.isBlank()) return
        viewModelScope.launch {
            _aiUi.update { it.copy(isSending = true, error = null) }
            aiCuratorRepository.sendMessage(prompt.trim())
                .onFailure { err ->
                    _aiUi.update { it.copy(error = err.message ?: "AI request failed") }
                }
            _aiUi.update { it.copy(isSending = false) }
        }
    }

    fun triggerProactivePicksNow() {
        viewModelScope.launch {
            _aiUi.update { it.copy(isGeneratingPicks = true, error = null, notice = null) }
            aiCuratorRepository.generateProactiveRecommendations(triggerNotification = true)
                .onSuccess { picks ->
                    _aiUi.update {
                        it.copy(
                            isGeneratingPicks = false,
                            notice = "AI curated ${picks.size} fresh picks & sent a notification"
                        )
                    }
                }
                .onFailure { err ->
                    _aiUi.update { it.copy(isGeneratingPicks = false, error = err.message) }
                }
        }
    }

    fun clearAiChat() = viewModelScope.launch {
        aiCuratorRepository.clearChat()
    }

    fun clearAiBanner() {
        _aiUi.update { it.copy(notice = null, error = null) }
    }
}
