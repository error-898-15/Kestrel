// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.domain.model.AppAppearanceSettings
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.AppDeviceMode
import com.kestrel.domain.model.AppThemePreset
import com.kestrel.domain.model.PlaybackStartMode
import com.kestrel.domain.model.PlayerOrientationMode
import com.kestrel.domain.model.PluginInstallState
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.ProviderSettingsUiTarget
import com.kestrel.domain.model.RepoConfig
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ServerSearchSettings
import com.kestrel.domain.model.TvCardStyle
import com.kestrel.domain.model.TvPlayerUiStyle
import com.kestrel.domain.model.TvSearchStyle
import com.kestrel.domain.model.TvSettingsStyle
import com.kestrel.domain.model.TvUiLayout
import com.kestrel.domain.model.UiLayoutMode
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.ExtensionRepository
import com.kestrel.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

data class InstalledServerExtension(
    val id: String,
    val name: String,
    val repoType: RepoType,
    val language: String = ""
)

enum class PluginFilterMode {
    ALL,
    INSTALLED,
    UPDATES
}

data class SettingsActionState(
    val settingsSearchQuery: String = "",
    val addonInput: String = "",
    val isAddingAddon: Boolean = false,
    val pluginRepoInput: String = "",
    val isAddingPluginRepo: Boolean = false,
    val pluginSearchQuery: String = "",
    val selectedPluginRepoId: String? = null,
    val pluginFilterMode: PluginFilterMode = PluginFilterMode.ALL,
    val refreshingRepoIds: Set<String> = emptySet(),
    val installingRepoIds: Set<String> = emptySet(),
    val busyPluginIds: Set<String> = emptySet(),
    val loadingSettingsPluginIds: Set<String> = emptySet(),
    val activeSettingsTarget: ProviderSettingsUiTarget? = null,
    val isSavingSettings: Boolean = false,
    val settingsError: String? = null,
    val bannerMessage: String? = null,
    val bannerIsError: Boolean = false
)

data class SettingsUiState(
    val settings: ServerSearchSettings = ServerSearchSettings(),
    val appCustomize: AppCustomizeSettings = AppCustomizeSettings(),
    val appAppearance: AppAppearanceSettings = AppAppearanceSettings(),
    val defaultPlaybackSpeed: Float = 1.0f,
    val playerOrientationMode: PlayerOrientationMode = PlayerOrientationMode.LANDSCAPE,
    val nuvioExtensions: List<InstalledServerExtension> = emptyList(),
    val stremioExtensions: List<InstalledServerExtension> = emptyList(),
    val cloudStreamExtensions: List<InstalledServerExtension> = emptyList(),
    val vegaExtensions: List<InstalledServerExtension> = emptyList(),
    val zangetsuExtensions: List<InstalledServerExtension> = emptyList(),
    val skyStreamExtensions: List<InstalledServerExtension> = emptyList(),
    val hikariExtensions: List<InstalledServerExtension> = emptyList(),
    val totalActiveExtensions: Int = 0,
    val stremioRepos: List<RepoConfig> = emptyList(),
    val stremioAddons: List<PluginMetadata> = emptyList(),
    val pluginRepos: List<RepoConfig> = emptyList(),
    val allNonStremioPlugins: List<PluginMetadata> = emptyList(),
    val filteredNonStremioPlugins: List<PluginMetadata> = emptyList(),
    val repoNameById: Map<String, String> = emptyMap(),
    val pluginCountByRepo: Map<String, Int> = emptyMap(),
    val enabledNonStremioCount: Int = 0,
    val configurablePluginIds: Set<String> = emptySet(),
    val actions: SettingsActionState = SettingsActionState()
) {
    val bannerMessage: String? get() = actions.bannerMessage
}

private data class IndexedRepoData(
    val stremioRepos: List<RepoConfig>,
    val stremioAddons: List<PluginMetadata>,
    val pluginRepos: List<RepoConfig>,
    val repoNameById: Map<String, String>,
    val allNonStremioPlugins: List<PluginMetadata>,
    val pluginCountByRepo: Map<String, Int>,
    val enabledNonStremioCount: Int,
    val searchBlobByPluginId: Map<String, String>,
    val byPluginIdTemplate: Map<String, InstalledServerExtension>,
    val configurableIds: Set<String>
)

@OptIn(FlowPreview::class)
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val extensionRepository: ExtensionRepository,
    private val catalogRepository: CatalogRepository
) : ViewModel() {

    private val actionState = MutableStateFlow(SettingsActionState())
    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            extensionRepository.ensureDefaultRepositoriesSeeded()
            extensionRepository.reconcileMissingFiles()
            catalogRepository.syncEnabledPlugins(force = false)
        }
        viewModelScope.launch {
            val displayPrefsFlow = combine(
                settingsRepository.appCustomizeSettings,
                settingsRepository.appAppearanceSettings
            ) { appCustomize, appAppearance ->
                Pair(appCustomize, appAppearance)
            }

            val playbackPrefsFlow = combine(
                settingsRepository.defaultPlaybackSpeed,
                settingsRepository.playerOrientationMode,
                displayPrefsFlow
            ) { speed, orientation, displayPrefs ->
                Triple(speed, orientation, displayPrefs)
            }
            val serverSliceFlow = combine(
                settingsRepository.serverSearchSettings,
                playbackPrefsFlow,
                catalogRepository.activeProviders
            ) { serverSettings, playbackPrefs, activeProviders ->
                Triple(serverSettings, playbackPrefs, activeProviders)
            }

            val repoSliceFlow = combine(
                extensionRepository.repositories,
                extensionRepository.plugins,
                extensionRepository.configurablePluginIds
            ) { repos, allPlugins, configurableIds ->
                val byPluginIdTemplate = LinkedHashMap<String, InstalledServerExtension>()
                allPlugins.forEach { plugin ->
                    if (plugin.localFilePath != null && plugin.isEnabled) {
                        byPluginIdTemplate[plugin.id] = InstalledServerExtension(
                            id = plugin.id,
                            name = plugin.displayName.ifBlank { plugin.internalName },
                            repoType = plugin.repoType,
                            language = plugin.language
                        )
                    }
                }
                val stremioRepos = repos.filter { it.type == RepoType.STREMIO }
                val stremioAddons = allPlugins
                    .filter { it.repoType == RepoType.STREMIO }
                    .sortedBy { it.displayName.lowercase(Locale.US) }

                val pluginRepos = repos.filter { it.type != RepoType.STREMIO }
                val repoNameById = repos.associate { it.id to it.name }
                val allNonStremioPlugins = allPlugins
                    .filter { it.repoType != RepoType.STREMIO }
                    .sortedWith(
                        compareBy<PluginMetadata>(
                            { it.installState == PluginInstallState.NOT_INSTALLED },
                            { it.displayName.lowercase(Locale.US) }
                        )
                    )
                val pluginCountByRepo = allNonStremioPlugins.groupingBy { it.repoId }.eachCount()
                val enabledNonStremioCount = allNonStremioPlugins.count {
                    (it.installState == PluginInstallState.INSTALLED ||
                        it.installState == PluginInstallState.UPDATE_AVAILABLE) && it.isEnabled
                }
                val searchBlobByPluginId = allNonStremioPlugins.associate { plugin ->
                    plugin.id to buildString {
                        append(plugin.displayName)
                        append('\n')
                        append(plugin.internalName)
                        append('\n')
                        append(plugin.description)
                        append('\n')
                        append(repoNameById[plugin.repoId].orEmpty())
                        if (plugin.authors.isNotEmpty()) {
                            append('\n')
                            append(plugin.authors.joinToString("\n"))
                        }
                        if (plugin.tvTypes.isNotEmpty()) {
                            append('\n')
                            append(plugin.tvTypes.joinToString("\n"))
                        }
                    }.lowercase(Locale.US)
                }

                IndexedRepoData(
                    stremioRepos = stremioRepos,
                    stremioAddons = stremioAddons,
                    pluginRepos = pluginRepos,
                    repoNameById = repoNameById,
                    allNonStremioPlugins = allNonStremioPlugins,
                    pluginCountByRepo = pluginCountByRepo,
                    enabledNonStremioCount = enabledNonStremioCount,
                    searchBlobByPluginId = searchBlobByPluginId,
                    byPluginIdTemplate = byPluginIdTemplate,
                    configurableIds = configurableIds
                )
            }

            val debouncedQueryFlow = actionState
                .map { it.pluginSearchQuery.trim().lowercase(Locale.US) }
                .distinctUntilChanged()
                .debounce(120L)

            combine(
                serverSliceFlow,
                repoSliceFlow,
                actionState,
                debouncedQueryFlow
            ) { (serverSettings, playbackPrefs, activeProviders), repoData, actions, query ->
                val (playbackSpeed, playerOrientationMode, displayPrefs) = playbackPrefs
                val (appCustomize, appAppearance) = displayPrefs
                val byPluginId = LinkedHashMap<String, InstalledServerExtension>()

                activeProviders.forEach { provider ->
                    byPluginId[provider.pluginId] = InstalledServerExtension(
                        id = provider.pluginId,
                        name = provider.name,
                        repoType = provider.repoType,
                        language = provider.language
                    )
                }
                repoData.byPluginIdTemplate.forEach { (id, ext) ->
                    if (id !in byPluginId) {
                        byPluginId[id] = ext
                    }
                }

                val sortedActive = byPluginId.values.sortedBy { it.name.lowercase(Locale.US) }

                val filteredPlugins = if (
                    query.isEmpty() &&
                    actions.selectedPluginRepoId == null &&
                    actions.pluginFilterMode == PluginFilterMode.ALL
                ) {
                    repoData.allNonStremioPlugins
                } else {
                    repoData.allNonStremioPlugins.filter { plugin ->
                        val matchesRepo = actions.selectedPluginRepoId == null ||
                            plugin.repoId == actions.selectedPluginRepoId
                        val matchesMode = when (actions.pluginFilterMode) {
                            PluginFilterMode.ALL -> true
                            PluginFilterMode.INSTALLED -> plugin.installState == PluginInstallState.INSTALLED ||
                                plugin.installState == PluginInstallState.UPDATE_AVAILABLE
                            PluginFilterMode.UPDATES -> plugin.installState == PluginInstallState.UPDATE_AVAILABLE
                        }
                        val matchesQuery = query.isEmpty() ||
                            repoData.searchBlobByPluginId[plugin.id].orEmpty().contains(query)
                        matchesRepo && matchesMode && matchesQuery
                    }
                }

                SettingsUiState(
                    settings = serverSettings,
                    appCustomize = appCustomize,
                    appAppearance = appAppearance,
                    defaultPlaybackSpeed = playbackSpeed,
                    playerOrientationMode = playerOrientationMode,
                    nuvioExtensions = sortedActive.filter { it.repoType == RepoType.NUVIO },
                    stremioExtensions = sortedActive.filter { it.repoType == RepoType.STREMIO },
                    cloudStreamExtensions = sortedActive.filter { it.repoType == RepoType.CLOUDSTREAM },
                    vegaExtensions = sortedActive.filter { it.repoType == RepoType.VEGA },
                    zangetsuExtensions = sortedActive.filter { it.repoType == RepoType.ZANGETSU },
                    skyStreamExtensions = sortedActive.filter { it.repoType == RepoType.SKYSTREAM },
                    hikariExtensions = sortedActive.filter { it.repoType == RepoType.HIKARI },
                    totalActiveExtensions = sortedActive.size,
                    stremioRepos = repoData.stremioRepos,
                    stremioAddons = repoData.stremioAddons,
                    pluginRepos = repoData.pluginRepos,
                    allNonStremioPlugins = repoData.allNonStremioPlugins,
                    filteredNonStremioPlugins = filteredPlugins,
                    repoNameById = repoData.repoNameById,
                    pluginCountByRepo = repoData.pluginCountByRepo,
                    enabledNonStremioCount = repoData.enabledNonStremioCount,
                    configurablePluginIds = repoData.configurableIds,
                    actions = actions
                )
            }
                .flowOn(Dispatchers.Default)
                .collect { state ->
                    _uiState.value = state
                }
        }
    }

    // ==================== APP CUSTOMIZE ====================

    fun setUiLayoutMode(mode: UiLayoutMode) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(uiLayoutMode = mode) }
        }
    }

    fun setTallHeroHeader(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tallHeroHeader = enabled) }
        }
    }

    fun setHeroHeightDp(heightDp: Int) {
        val clamped = heightDp.coerceIn(360, 720)
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(heroHeightDp = clamped) }
        }
    }

    fun setTvPosterScale(scale: Float) {
        val clamped = ((scale * 20f).toInt() / 20f).coerceIn(0.75f, 1.45f)
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvPosterScale = clamped) }
        }
    }

    fun setTvEpisodeScale(scale: Float) {
        val clamped = (Math.round(scale * 20f) / 20f).coerceIn(0.8f, 2.0f)
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvEpisodeScale = clamped) }
        }
    }

    fun setTvEpisodeTextScale(scale: Float) {
        val clamped = (Math.round(scale * 20f) / 20f).coerceIn(0.8f, 2.0f)
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvEpisodeTextScale = clamped) }
        }
    }

    fun setShowStreamingServices(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(showStreamingServices = enabled) }
        }
    }

    fun setVerticalEpisodeList(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(verticalEpisodeList = enabled) }
        }
    }

    fun setShowProviderButton(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(showProviderButton = enabled) }
        }
    }

    fun setDynamicBackground(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(dynamicBackground = enabled) }
        }
    }

    // ==================== APP LAYOUT & TV UI ====================

    fun setAppDeviceMode(mode: AppDeviceMode) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(appDeviceMode = mode) }
        }
    }

    fun setTvUiLayout(layout: TvUiLayout) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvUiLayout = layout) }
        }
    }

    fun setTvCardStyle(style: TvCardStyle) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvCardStyle = style) }
        }
    }

    fun setTvNetflixStyleHome(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvNetflixStyleHome = enabled) }
        }
    }

    fun setTvShowWatchlistOnHome(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvShowWatchlistOnHome = enabled) }
        }
    }

    fun setTvFullscreenHero(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvFullscreenHero = enabled) }
        }
    }

    fun setTvSettingsStyle(style: TvSettingsStyle) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvSettingsStyle = style) }
        }
    }

    fun setTvProfilePickerOnLaunch(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvProfilePickerOnLaunch = enabled) }
        }
    }

    fun setTvPureBlackSurfaces(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvPureBlackSurfaces = enabled) }
        }
    }

    fun setTvPlayerUiStyle(style: TvPlayerUiStyle) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvPlayerUiStyle = style) }
        }
    }

    fun setTvSearchStyle(style: TvSearchStyle) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvSearchStyle = style) }
        }
    }

    fun setTvHeaderScale(scale: Float) {
        val clamped = (Math.round(scale * 20f) / 20f).coerceIn(0.70f, 1.50f)
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvHeaderScale = clamped) }
        }
    }

    fun setTvClassicPlayerButtonScale(scale: Float) {
        val clamped = (Math.round(scale * 20f) / 20f).coerceIn(0.75f, 1.60f)
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvClassicPlayerButtonScale = clamped) }
        }
    }

    fun setTvCinemaPlayerUiScale(scale: Float) {
        val clamped = (Math.round(scale * 20f) / 20f).coerceIn(0.75f, 1.60f)
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvCinemaPlayerUiScale = clamped) }
        }
    }

    // ==================== APP APPEARANCE ====================

    fun setThemePreset(preset: AppThemePreset) {
        viewModelScope.launch {
            settingsRepository.updateAppAppearanceSettings { it.copy(themePreset = preset) }
        }
    }

    fun setCustomAccentColor(hex: String) {
        val clean = if (hex.trim().startsWith("#")) hex.trim().uppercase(Locale.US) else "#${hex.trim().uppercase(Locale.US)}"
        viewModelScope.launch {
            settingsRepository.updateAppAppearanceSettings {
                it.copy(
                    themePreset = AppThemePreset.CUSTOM,
                    customAccentHex = clean
                )
            }
        }
    }

    fun setAmoledBlack(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updateAppAppearanceSettings { it.copy(amoledBlack = enabled) }
        }
    }

    // ==================== ADDONS / PLUGINS / REPOS ====================

    fun onSettingsSearchChanged(value: String) {
        actionState.update { it.copy(settingsSearchQuery = value) }
    }

    fun onAddonInputChanged(value: String) {
        actionState.update { it.copy(addonInput = value) }
    }

    fun onPluginRepoInputChanged(value: String) {
        actionState.update { it.copy(pluginRepoInput = value) }
    }

    fun onPluginSearchChanged(value: String) {
        actionState.update { it.copy(pluginSearchQuery = value) }
    }

    fun selectPluginRepoFilter(repoId: String?) {
        actionState.update { it.copy(selectedPluginRepoId = repoId) }
    }

    fun setPluginFilterMode(mode: PluginFilterMode) {
        actionState.update { it.copy(pluginFilterMode = mode) }
    }

    fun installAddonUrl() {
        val raw = actionState.value.addonInput.trim()
        if (raw.isBlank()) return
        viewModelScope.launch {
            actionState.update { it.copy(isAddingAddon = true, bannerMessage = null) }
            extensionRepository.addRepository(raw)
                .onSuccess { repo ->
                    extensionRepository.installAllInRepo(repo.id)
                    actionState.update {
                        it.copy(
                            isAddingAddon = false,
                            addonInput = "",
                            bannerMessage = "Installed Stremio addon: ${repo.name}",
                            bannerIsError = false
                        )
                    }
                }
                .onFailure { err ->
                    actionState.update {
                        it.copy(
                            isAddingAddon = false,
                            bannerMessage = err.message ?: "Could not install addon",
                            bannerIsError = true
                        )
                    }
                }
        }
    }

    fun addPluginRepository() {
        val raw = actionState.value.pluginRepoInput.trim()
        if (raw.isBlank()) return
        viewModelScope.launch {
            actionState.update { it.copy(isAddingPluginRepo = true, bannerMessage = null) }
            extensionRepository.addRepository(raw)
                .onSuccess { repo ->
                    actionState.update {
                        it.copy(
                            isAddingPluginRepo = false,
                            pluginRepoInput = "",
                            bannerMessage = "Added repository ${repo.name}",
                            bannerIsError = false
                        )
                    }
                }
                .onFailure { err ->
                    actionState.update {
                        it.copy(
                            isAddingPluginRepo = false,
                            bannerMessage = err.message ?: "Failed to add repository",
                            bannerIsError = true
                        )
                    }
                }
        }
    }

    fun refreshRepository(repoId: String) {
        viewModelScope.launch {
            actionState.update { it.copy(refreshingRepoIds = it.refreshingRepoIds + repoId, bannerMessage = null) }
            extensionRepository.refreshRepository(repoId)
                .onSuccess {
                    actionState.update {
                        it.copy(
                            refreshingRepoIds = it.refreshingRepoIds - repoId,
                            bannerMessage = "Repository synced",
                            bannerIsError = false
                        )
                    }
                }
                .onFailure { err ->
                    actionState.update {
                        it.copy(
                            refreshingRepoIds = it.refreshingRepoIds - repoId,
                            bannerMessage = err.message ?: "Sync failed",
                            bannerIsError = true
                        )
                    }
                }
        }
    }

    fun removeRepository(repoId: String) {
        viewModelScope.launch {
            extensionRepository.removeRepository(repoId)
            actionState.update { state ->
                val nextSelected = if (state.selectedPluginRepoId == repoId) null else state.selectedPluginRepoId
                state.copy(
                    selectedPluginRepoId = nextSelected,
                    bannerMessage = "Removed repository and uninstalled its plugins",
                    bannerIsError = false
                )
            }
        }
    }

    fun installOrUpdatePlugin(plugin: PluginMetadata) {
        viewModelScope.launch {
            actionState.update { it.copy(busyPluginIds = it.busyPluginIds + plugin.id, bannerMessage = null) }
            val result = if (plugin.installState == PluginInstallState.UPDATE_AVAILABLE) {
                extensionRepository.updatePlugin(plugin.id)
            } else {
                extensionRepository.installPlugin(plugin.id)
            }
            result
                .onSuccess { installed ->
                    actionState.update {
                        if (!installed.lastError.isNullOrBlank()) {
                            it.copy(
                                busyPluginIds = it.busyPluginIds - plugin.id,
                                bannerMessage = "${plugin.displayName}: ${installed.lastError}",
                                bannerIsError = true
                            )
                        } else {
                            it.copy(
                                busyPluginIds = it.busyPluginIds - plugin.id,
                                bannerMessage = "${plugin.displayName} ready",
                                bannerIsError = false
                            )
                        }
                    }
                }
                .onFailure { err ->
                    actionState.update {
                        it.copy(
                            busyPluginIds = it.busyPluginIds - plugin.id,
                            bannerMessage = err.message ?: "Install failed",
                            bannerIsError = true
                        )
                    }
                }
        }
    }

    fun installAllInRepo(repoId: String) {
        viewModelScope.launch {
            actionState.update { it.copy(installingRepoIds = it.installingRepoIds + repoId, bannerMessage = null) }
            extensionRepository.installAllInRepo(repoId)
                .onSuccess { count ->
                    actionState.update {
                        it.copy(
                            installingRepoIds = it.installingRepoIds - repoId,
                            bannerMessage = "Installed $count provider(s)",
                            bannerIsError = false
                        )
                    }
                }
                .onFailure { err ->
                    actionState.update {
                        it.copy(
                            installingRepoIds = it.installingRepoIds - repoId,
                            bannerMessage = err.message ?: "Batch install failed",
                            bannerIsError = true
                        )
                    }
                }
        }
    }

    fun uninstallPlugin(pluginId: String) {
        viewModelScope.launch {
            actionState.update { it.copy(busyPluginIds = it.busyPluginIds + pluginId) }
            extensionRepository.uninstallPlugin(pluginId)
            actionState.update { it.copy(busyPluginIds = it.busyPluginIds - pluginId) }
        }
    }

    fun togglePluginEnabled(pluginId: String, enabled: Boolean) {
        viewModelScope.launch {
            actionState.update { it.copy(busyPluginIds = it.busyPluginIds + pluginId) }
            extensionRepository.setPluginEnabled(pluginId, enabled)
                .onFailure { err ->
                    actionState.update {
                        it.copy(
                            bannerMessage = err.message ?: "Toggle failed",
                            bannerIsError = true
                        )
                    }
                }
            actionState.update { it.copy(busyPluginIds = it.busyPluginIds - pluginId) }
        }
    }

    fun openPluginSettings(plugin: PluginMetadata) {
        val pluginId = plugin.id
        viewModelScope.launch {
            actionState.update {
                it.copy(
                    loadingSettingsPluginIds = it.loadingSettingsPluginIds + pluginId,
                    settingsError = null
                )
            }
            extensionRepository.openOrLoadSettings(pluginId)
                .onSuccess { target ->
                    actionState.update {
                        when (target) {
                            is ProviderSettingsUiTarget.NativeCloudStreamOpened -> it.copy(
                                loadingSettingsPluginIds = it.loadingSettingsPluginIds - pluginId
                            )
                            is ProviderSettingsUiTarget.NuvioConfig,
                            is ProviderSettingsUiTarget.StremioConfig -> it.copy(
                                loadingSettingsPluginIds = it.loadingSettingsPluginIds - pluginId,
                                activeSettingsTarget = target,
                                settingsError = null
                            )
                        }
                    }
                }
                .onFailure { err ->
                    actionState.update {
                        it.copy(
                            loadingSettingsPluginIds = it.loadingSettingsPluginIds - pluginId,
                            bannerMessage = err.message ?: "Settings not supported for this plugin",
                            bannerIsError = true
                        )
                    }
                }
        }
    }

    fun dismissSettingsDialog() {
        actionState.update {
            it.copy(
                activeSettingsTarget = null,
                isSavingSettings = false,
                settingsError = null
            )
        }
    }

    fun saveNuvioSettings(
        pluginId: String,
        values: Map<String, String>,
        customHeaders: Map<String, String>
    ) {
        viewModelScope.launch {
            actionState.update { it.copy(isSavingSettings = true, settingsError = null) }
            extensionRepository.saveNuvioSettings(pluginId, values, customHeaders)
                .onSuccess {
                    actionState.update {
                        it.copy(
                            isSavingSettings = false,
                            activeSettingsTarget = null,
                            bannerMessage = "Saved provider settings",
                            bannerIsError = false
                        )
                    }
                }
                .onFailure { err ->
                    actionState.update {
                        it.copy(
                            isSavingSettings = false,
                            settingsError = err.message ?: "Save failed"
                        )
                    }
                }
        }
    }

    fun saveStremioSettings(
        pluginId: String,
        manifestUrl: String,
        configValues: Map<String, String>,
        customHeaders: Map<String, String>
    ) {
        viewModelScope.launch {
            actionState.update { it.copy(isSavingSettings = true, settingsError = null) }
            extensionRepository.saveStremioSettings(pluginId, manifestUrl, configValues, customHeaders)
                .onSuccess {
                    actionState.update {
                        it.copy(
                            isSavingSettings = false,
                            activeSettingsTarget = null,
                            bannerMessage = "Updated Stremio addon settings",
                            bannerIsError = false
                        )
                    }
                }
                .onFailure { err ->
                    actionState.update {
                        it.copy(
                            isSavingSettings = false,
                            settingsError = err.message ?: "Save failed"
                        )
                    }
                }
        }
    }

    // ==================== MULTI-SERVER & PLAYER ====================

    fun setSearchAllInstalled(enabled: Boolean) {
        updateSettings { it.copy(searchAllInstalled = enabled) }
    }

    fun setSearchEvery(repoType: RepoType, enabled: Boolean) {
        updateSettings { s ->
            when (repoType) {
                RepoType.NUVIO -> s.copy(searchEveryNuvio = enabled)
                RepoType.STREMIO -> s.copy(searchEveryStremio = enabled)
                RepoType.CLOUDSTREAM -> s.copy(searchEveryCloudStream = enabled)
                RepoType.VEGA -> s.copy(searchEveryVega = enabled)
                RepoType.ZANGETSU -> s.copy(searchEveryZangetsu = enabled)
                RepoType.SKYSTREAM -> s.copy(searchEverySkyStream = enabled)
                RepoType.HIKARI -> s.copy(searchEveryHikari = enabled)
            }
        }
    }

    fun toggleExtensionSelected(repoType: RepoType, extensionId: String) {
        updateSettings { s ->
            fun Set<String>.toggle(): Set<String> = if (extensionId in this) this - extensionId else this + extensionId
            when (repoType) {
                RepoType.NUVIO -> s.copy(selectedNuvioIds = s.selectedNuvioIds.toggle())
                RepoType.STREMIO -> s.copy(selectedStremioIds = s.selectedStremioIds.toggle())
                RepoType.CLOUDSTREAM -> s.copy(selectedCloudStreamIds = s.selectedCloudStreamIds.toggle())
                RepoType.VEGA -> s.copy(selectedVegaIds = s.selectedVegaIds.toggle())
                RepoType.ZANGETSU -> s.copy(selectedZangetsuIds = s.selectedZangetsuIds.toggle())
                RepoType.SKYSTREAM -> s.copy(selectedSkyStreamIds = s.selectedSkyStreamIds.toggle())
                RepoType.HIKARI -> s.copy(selectedHikariIds = s.selectedHikariIds.toggle())
            }
        }
    }

    fun selectAllForFamily(repoType: RepoType) {
        val state = _uiState.value
        val allIds = when (repoType) {
            RepoType.NUVIO -> state.nuvioExtensions.map { it.id }.toSet()
            RepoType.STREMIO -> state.stremioExtensions.map { it.id }.toSet()
            RepoType.CLOUDSTREAM -> state.cloudStreamExtensions.map { it.id }.toSet()
            RepoType.VEGA -> state.vegaExtensions.map { it.id }.toSet()
            RepoType.ZANGETSU -> state.zangetsuExtensions.map { it.id }.toSet()
            RepoType.SKYSTREAM -> state.skyStreamExtensions.map { it.id }.toSet()
            RepoType.HIKARI -> state.hikariExtensions.map { it.id }.toSet()
        }
        updateSettings { s ->
            when (repoType) {
                RepoType.NUVIO -> s.copy(selectedNuvioIds = allIds)
                RepoType.STREMIO -> s.copy(selectedStremioIds = allIds)
                RepoType.CLOUDSTREAM -> s.copy(selectedCloudStreamIds = allIds)
                RepoType.VEGA -> s.copy(selectedVegaIds = allIds)
                RepoType.ZANGETSU -> s.copy(selectedZangetsuIds = allIds)
                RepoType.SKYSTREAM -> s.copy(selectedSkyStreamIds = allIds)
                RepoType.HIKARI -> s.copy(selectedHikariIds = allIds)
            }
        }
    }

    fun clearAllForFamily(repoType: RepoType) {
        updateSettings { s ->
            when (repoType) {
                RepoType.NUVIO -> s.copy(selectedNuvioIds = emptySet())
                RepoType.STREMIO -> s.copy(selectedStremioIds = emptySet())
                RepoType.CLOUDSTREAM -> s.copy(selectedCloudStreamIds = emptySet())
                RepoType.VEGA -> s.copy(selectedVegaIds = emptySet())
                RepoType.ZANGETSU -> s.copy(selectedZangetsuIds = emptySet())
                RepoType.SKYSTREAM -> s.copy(selectedSkyStreamIds = emptySet())
                RepoType.HIKARI -> s.copy(selectedHikariIds = emptySet())
            }
        }
    }

    fun setSameSearchTimeForAll(sameTime: Boolean) {
        updateSettings { it.copy(sameSearchTimeForAll = sameTime) }
    }

    fun setGlobalSearchTimeoutSec(seconds: Int) {
        val clamped = seconds.coerceIn(5, 60)
        updateSettings { it.copy(globalSearchTimeoutSec = clamped) }
    }

    fun setExtensionTimeoutSec(extensionId: String, seconds: Int) {
        val clamped = seconds.coerceIn(5, 60)
        updateSettings { s ->
            val next = s.perExtensionTimeoutsSec.toMutableMap()
            next[extensionId] = clamped
            s.copy(perExtensionTimeoutsSec = next)
        }
    }

    fun setPlaybackStartMode(mode: PlaybackStartMode) {
        updateSettings { it.copy(playbackStartMode = mode) }
    }

    fun setAlwaysShowServerList(alwaysShow: Boolean) {
        updateSettings { it.copy(alwaysShowServerList = alwaysShow) }
    }

    fun setAskWhereToPlay(ask: Boolean) {
        updateSettings { it.copy(askWhereToPlay = ask) }
    }

    fun setDefaultPlaybackSpeed(speed: Float) {
        viewModelScope.launch {
            settingsRepository.setDefaultPlaybackSpeed(speed)
        }
    }

    fun setPlayerOrientationMode(mode: PlayerOrientationMode) {
        viewModelScope.launch {
            settingsRepository.setPlayerOrientationMode(mode)
        }
    }

    fun resetDisclaimer() {
        viewModelScope.launch {
            settingsRepository.resetDisclaimer()
            actionState.update {
                it.copy(
                    bannerMessage = "First-launch disclaimer will show again on next restart.",
                    bannerIsError = false
                )
            }
        }
    }

    fun dismissBanner() {
        actionState.update { it.copy(bannerMessage = null, bannerIsError = false) }
    }

    private fun updateSettings(transform: (ServerSearchSettings) -> ServerSearchSettings) {
        viewModelScope.launch {
            settingsRepository.updateServerSearchSettings(transform)
        }
    }
}
