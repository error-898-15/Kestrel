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
import com.kestrel.domain.model.IntegrationService
import com.kestrel.domain.model.KestrelDeviceAuthSession
import com.kestrel.domain.model.QuickConnectChallenge
import com.kestrel.domain.model.RepoEcosystemCategory
import com.kestrel.domain.repository.AiCuratorRepository
import com.kestrel.domain.repository.GitHubRepoBrowserRepository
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

enum class RepoStatusFilter(val label: String) {
    ALL("All"),
    NOT_ADDED("Not Added"),
    ADDED("Added")
}

data class BrowseRepoUiState(
    val isLoading: Boolean = false,
    val selectedEcosystem: RepoEcosystemCategory = RepoEcosystemCategory.ALL,
    val statusFilter: RepoStatusFilter = RepoStatusFilter.ALL,
    val searchQuery: String = "",
    val repos: List<DiscoveredGitHubRepo> = emptyList(),
    val activeRepo: DiscoveredGitHubRepo? = null,
    val isInspectingProviders: Boolean = false,
    val inspectedProviders: List<DiscoveredProviderPreview> = emptyList(),
    val busyIds: Set<String> = emptySet(),
    val notice: String? = null,
    val error: String? = null
)

data class HomeServersUiState(
    val isScanningLan: Boolean = false,
    val discoveredLan: List<DiscoveredLanServer> = emptyList(),
    val isConnecting: Boolean = false,
    val activeQuickConnect: QuickConnectChallenge? = null,
    val notice: String? = null,
    val error: String? = null
)

data class IntegrationsUiState(
    val activeDeviceAuth: KestrelDeviceAuthSession? = null,
    val isBusy: Boolean = false,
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
    private val repoBrowserRepository: GitHubRepoBrowserRepository,
    private val homeServerRepository: HomeServerRepository,
    private val integrationRepository: IntegrationRepository,
    private val aiCuratorRepository: AiCuratorRepository
) : ViewModel() {

    val homeServers: StateFlow<List<HomeServerConfig>> = homeServerRepository.servers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val integrationAccounts: StateFlow<List<IntegrationAccount>> = integrationRepository.accounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val aiPreferences: StateFlow<AiCuratorPreferences> = aiCuratorRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AiCuratorPreferences())

    val aiChatMessages: StateFlow<List<AiChatMessage>> = aiCuratorRepository.chatMessages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val aiLatestRecommendations: StateFlow<List<AiRecommendedPick>> = aiCuratorRepository.latestRecommendations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _browseState = MutableStateFlow(BrowseRepoUiState())
    val browseState: StateFlow<BrowseRepoUiState> = _browseState.asStateFlow()

    private val _homeServerUi = MutableStateFlow(HomeServersUiState())
    val homeServerUi: StateFlow<HomeServersUiState> = _homeServerUi.asStateFlow()

    private val _integrationsUi = MutableStateFlow(IntegrationsUiState())
    val integrationsUi: StateFlow<IntegrationsUiState> = _integrationsUi.asStateFlow()

    private val _aiUi = MutableStateFlow(AiCuratorUiState())
    val aiUi: StateFlow<AiCuratorUiState> = _aiUi.asStateFlow()

    init {
        viewModelScope.launch { homeServerRepository.registerEnabledServersInRuntime() }
        loadDiscoveredRepos(forceRefresh = false)
    }

    // ── Browse Repository (GitHub Auto-Discovery) ─────────────────────────────

    fun setEcosystemFilter(ecosystem: RepoEcosystemCategory) {
        _browseState.update { it.copy(selectedEcosystem = ecosystem) }
        loadDiscoveredRepos(forceRefresh = false)
    }

    fun setStatusFilter(filter: RepoStatusFilter) {
        _browseState.update { it.copy(statusFilter = filter) }
    }

    fun setRepoSearchQuery(query: String) {
        _browseState.update { it.copy(searchQuery = query) }
    }

    fun loadDiscoveredRepos(forceRefresh: Boolean = true) {
        val current = _browseState.value
        viewModelScope.launch {
            _browseState.update { it.copy(isLoading = true, error = null) }
            repoBrowserRepository.discoverRepositories(
                ecosystem = current.selectedEcosystem,
                query = current.searchQuery,
                forceRefresh = forceRefresh
            ).onSuccess { list ->
                _browseState.update { it.copy(isLoading = false, repos = list) }
            }.onFailure { err ->
                _browseState.update { it.copy(isLoading = false, error = err.message ?: "GitHub discovery failed") }
            }
        }
    }

    fun addDiscoveredRepo(repo: DiscoveredGitHubRepo) {
        viewModelScope.launch {
            _browseState.update { it.copy(busyIds = it.busyIds + repo.id, error = null, notice = null) }
            repoBrowserRepository.addDiscoveredRepo(repo)
                .onSuccess {
                    _browseState.update {
                        it.copy(
                            busyIds = it.busyIds - repo.id,
                            notice = "Added ${repo.displayName} to Kestrel"
                        )
                    }
                    loadDiscoveredRepos(forceRefresh = false)
                }
                .onFailure { err ->
                    _browseState.update {
                        it.copy(busyIds = it.busyIds - repo.id, error = err.message ?: "Failed to add repository")
                    }
                }
        }
    }

    fun openRepoInBrowser(repo: DiscoveredGitHubRepo) {
        viewModelScope.launch {
            _browseState.update {
                it.copy(
                    activeRepo = repo,
                    isInspectingProviders = true,
                    inspectedProviders = emptyList(),
                    error = null
                )
            }
            repoBrowserRepository.inspectRepoProviders(repo)
                .onSuccess { providers ->
                    _browseState.update {
                        it.copy(isInspectingProviders = false, inspectedProviders = providers)
                    }
                }
                .onFailure { err ->
                    _browseState.update {
                        it.copy(isInspectingProviders = false, error = err.message ?: "Unable to read repo manifest")
                    }
                }
        }
    }

    fun closeInspectedRepo() {
        _browseState.update { it.copy(activeRepo = null, inspectedProviders = emptyList()) }
    }

    fun installProvider(repo: DiscoveredGitHubRepo, provider: DiscoveredProviderPreview) {
        viewModelScope.launch {
            _browseState.update { it.copy(busyIds = it.busyIds + provider.id, error = null) }
            repoBrowserRepository.installProviderFromBrowser(repo, provider)
                .onSuccess {
                    _browseState.update { state ->
                        state.copy(
                            busyIds = state.busyIds - provider.id,
                            notice = "Installed & enabled ${provider.name}",
                            inspectedProviders = state.inspectedProviders.map {
                                if (it.id == provider.id) it.copy(isInstalled = true) else it
                            }
                        )
                    }
                    loadDiscoveredRepos(forceRefresh = false)
                }
                .onFailure { err ->
                    _browseState.update {
                        it.copy(busyIds = it.busyIds - provider.id, error = err.message ?: "Install failed")
                    }
                }
        }
    }

    // ── Home Servers ──────────────────────────────────────────────────────────

    fun scanLanServers() {
        viewModelScope.launch {
            _homeServerUi.update { it.copy(isScanningLan = true, error = null) }
            val found = homeServerRepository.discoverLanServers()
            _homeServerUi.update {
                it.copy(
                    isScanningLan = false,
                    discoveredLan = found,
                    notice = if (found.isEmpty()) "No Jellyfin/Emby servers responded on LAN broadcast" else "Found ${found.size} local server(s)"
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

    // ── Integrations & Kestrel Auth ───────────────────────────────────────────

    fun saveIntegrationCredentials(service: IntegrationService, apiKey: String, accessToken: String, username: String) {
        viewModelScope.launch {
            _integrationsUi.update { it.copy(isBusy = true, error = null, notice = null) }
            integrationRepository.saveApiKeyOrToken(service, apiKey, accessToken, username)
                .onSuccess {
                    _integrationsUi.update { it.copy(isBusy = false, notice = "${service.displayName} connected via Kestrel Auth") }
                }
                .onFailure { err ->
                    _integrationsUi.update { it.copy(isBusy = false, error = err.message) }
                }
        }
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
                        it.copy(isBusy = false, activeDeviceAuth = null, notice = "${acc.service.displayName} authorized")
                    }
                }
                .onFailure { err ->
                    _integrationsUi.update { it.copy(isBusy = false, error = err.message) }
                }
        }
    }

    fun disconnectIntegration(service: IntegrationService) = viewModelScope.launch {
        integrationRepository.disconnect(service)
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

    // ── Multi-AI Curator ──────────────────────────────────────────────────────

    fun selectAiProvider(provider: AiProviderType) = viewModelScope.launch {
        aiCuratorRepository.updatePreferences { it.copy(activeProvider = provider) }
    }

    fun saveAiProviderConfig(config: AiProviderConfig) = viewModelScope.launch {
        aiCuratorRepository.updatePreferences { prefs ->
            val updatedList = prefs.providers.map { if (it.provider == config.provider) config else it }
            prefs.copy(activeProvider = config.provider, providers = updatedList)
        }
        _aiUi.update { it.copy(notice = "Saved ${config.provider.displayName} settings") }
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
}
