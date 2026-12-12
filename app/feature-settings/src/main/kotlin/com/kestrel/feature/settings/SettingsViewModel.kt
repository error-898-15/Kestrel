// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.domain.model.AppAppearanceSettings
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.AppDeviceMode
import com.kestrel.domain.model.AppReleaseInfo
import com.kestrel.domain.model.AppThemeMode
import com.kestrel.domain.model.AppThemePreset
import com.kestrel.domain.model.AppUpdateDownloadState
import com.kestrel.domain.model.KestrelPlugCatalog
import com.kestrel.domain.model.KestrelPlugCategory
import com.kestrel.domain.model.KestrelPlugState
import com.kestrel.domain.model.MangaExtensionInstallState
import com.kestrel.domain.model.NavBarStyleMode
import com.kestrel.domain.model.NotificationHistoryItem
import com.kestrel.domain.model.NotificationPreferences
import com.kestrel.domain.model.PlaybackStartMode
import com.kestrel.domain.model.PlayerOrientationMode
import com.kestrel.domain.model.PluginInstallState
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.ProviderSettingsUiTarget
import com.kestrel.domain.model.RepoConfig
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ServerSearchSettings
import com.kestrel.domain.model.TvCardStyle
import com.kestrel.domain.model.TvHomeHeaderStyle
import com.kestrel.domain.model.TvPlayerUiStyle
import com.kestrel.domain.model.TvSearchStyle
import com.kestrel.domain.model.TvSettingsStyle
import com.kestrel.core.network.TvSpeedTestResult
import com.kestrel.core.network.TvSpeedTestRunner
import com.kestrel.domain.model.TvAppFont
import com.kestrel.domain.model.TvAppLanguage
import com.kestrel.domain.model.TvAutoFrameRateMode
import com.kestrel.domain.model.TvContinueWatchingSort
import com.kestrel.domain.model.TvContinueWatchingStyle
import com.kestrel.domain.model.TvDecoderPriority
import com.kestrel.domain.model.TvDolbyVisionMode
import com.kestrel.domain.model.TvEpisodeClickAction
import com.kestrel.domain.model.TvExperienceMode
import com.kestrel.domain.model.TvPosterCornerRadius
import com.kestrel.domain.model.TvPosterWidthPreset
import com.kestrel.domain.model.TvStreamBadgePosition
import com.kestrel.domain.model.TvUiLayout
import com.kestrel.domain.model.DetailPageStyle
import com.kestrel.domain.model.UiLayoutMode
import com.kestrel.domain.repository.AppUpdateRepository
import com.kestrel.domain.repository.BuiltInRuntimeEngineInfo
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.PluginTestResult
import com.kestrel.domain.repository.ExtensionRepository
import com.kestrel.domain.repository.LibraryRepository
import com.kestrel.domain.repository.MangaRepository
import com.kestrel.core.watchparty.WatchPartySyncManager
import com.kestrel.domain.model.CustomPlayerIcon
import com.kestrel.domain.model.AppUiStudioSettings
import com.kestrel.domain.model.DefaultPlaybackQuality
import com.kestrel.domain.model.PlayerCustomizationSettings
import com.kestrel.domain.model.PreferredAudioLanguage
import com.kestrel.domain.model.PlayerIconSlot
import com.kestrel.domain.model.UserProfile
import com.kestrel.domain.model.WatchPartyUiState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import com.kestrel.domain.repository.SettingsRepository
import com.kestrel.domain.repository.SmartNotificationRepository
import com.kestrel.domain.repository.SmartSyncReport
import androidx.compose.runtime.Immutable
import com.kestrel.core.designsystem.KestrelPerfGuards
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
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

@Immutable
data class InstalledServerExtension(
    val id: String,
    val name: String,
    val repoType: RepoType,
    val language: String = ""
)

@Immutable
data class PluginRowUiModel(
    val plugin: PluginMetadata,
    val repoName: String,
    val subtitle: String,
    val metaText: String,
    val isInstalled: Boolean,
    val hasUpdate: Boolean,
    val hasError: Boolean
)

enum class PluginFilterMode {
    ALL,
    INSTALLED,
    UPDATES
}

@Immutable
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
    val testingPluginIds: Set<String> = emptySet(),
    val pluginTestResults: Map<String, PluginTestResult> = emptyMap(),
    val loadingSettingsPluginIds: Set<String> = emptySet(),
    val activeSettingsTarget: ProviderSettingsUiTarget? = null,
    val isSavingSettings: Boolean = false,
    val settingsError: String? = null,
    val bannerMessage: String? = null,
    val bannerIsError: Boolean = false,
    val downloadingPlugIds: Set<String> = emptySet(),
    val isRunningSpeedTest: Boolean = false,
    val lastSpeedTestResult: TvSpeedTestResult? = null,
    val lastSpeedTestError: String? = null,
    val selectedRepoDetailId: String? = null,
    val repoManagerSearchQuery: String = "",
    val pluginDownloadCategory: String = "All",
    val pluginDownloadLanguage: String? = null,
    val isRefreshingAllRepos: Boolean = false,
    val isUpdatingAllPlugins: Boolean = false,
    val isUninstallingAllPlugins: Boolean = false,
    val isRunningSmartSync: Boolean = false,
    val lastSmartSyncReport: SmartSyncReport? = null
)

@Immutable
data class SettingsHubSummaryState(
    val settingsSearchQuery: String = "",
    val bannerMessage: String? = null,
    val bannerIsError: Boolean = false,
    val plugSummary: String = "Interface modes, iOS Liquid Glass & visual packs",
    val studioSummary: String = "Live resizable header, editable text, angled posters & dock",
    val appearanceSummary: String = "",
    val layoutSummary: String = "",
    val customizeSummary: String = "",
    val repoManagerSummary: String = "",
    val pluginDownloadSummary: String = "",
    val addonsSummary: String = "Install and manage Stremio addons",
    val serversSummary: String = "Origin only",
    val playerSummary: String = "",
    val notificationsSummary: String = "Smart background checks paused",
    val currentVersionName: String = "0.2.1",
    val totalActiveExtensions: Int = 0
)

@Immutable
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
    val pluginDownloadRows: List<PluginRowUiModel> = emptyList(),
    val availablePluginLanguages: List<String> = emptyList(),
    val installedPluginsCount: Int = 0,
    val repoNameById: Map<String, String> = emptyMap(),
    val pluginCountByRepo: Map<String, Int> = emptyMap(),
    val enabledNonStremioCount: Int = 0,
    val configurablePluginIds: Set<String> = emptySet(),
    val builtInEngines: List<BuiltInRuntimeEngineInfo> = emptyList(),
    val kestrelPlug: KestrelPlugState = KestrelPlugState(),
    val currentVersionName: String = "0.2.1",
    val appUpdateState: AppUpdateDownloadState = AppUpdateDownloadState.Idle,
    val notificationPrefs: NotificationPreferences = NotificationPreferences(),
    val notificationHistory: List<NotificationHistoryItem> = emptyList(),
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
    val allNonStremioRows: List<PluginRowUiModel>,
    val availableLanguages: List<String>,
    val installedPluginsCount: Int,
    val lowerTypesByPluginId: Map<String, List<String>>,
    val pluginCountByRepo: Map<String, Int>,
    val enabledNonStremioCount: Int,
    val searchBlobByPluginId: Map<String, String>,
    val byPluginIdTemplate: Map<String, InstalledServerExtension>,
    val configurableIds: Set<String>
)

private data class ActiveExtensionsBreakdown(
    val nuvio: List<InstalledServerExtension>,
    val stremio: List<InstalledServerExtension>,
    val cloudStream: List<InstalledServerExtension>,
    val vega: List<InstalledServerExtension>,
    val zangetsu: List<InstalledServerExtension>,
    val skyStream: List<InstalledServerExtension>,
    val hikari: List<InstalledServerExtension>,
    val total: Int
)

@OptIn(FlowPreview::class)
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val extensionRepository: ExtensionRepository,
    private val catalogRepository: CatalogRepository,
    private val libraryRepository: LibraryRepository,
    private val tvSpeedTestRunner: TvSpeedTestRunner,
    private val appUpdateRepository: AppUpdateRepository,
    private val smartNotificationRepository: SmartNotificationRepository,
    private val watchPartySyncManager: WatchPartySyncManager,
    private val mangaRepository: MangaRepository
) : ViewModel() {

    val playerCustomization: StateFlow<PlayerCustomizationSettings> =
        settingsRepository.playerCustomizationSettings
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), PlayerCustomizationSettings())

    val watchPartyRelayUrl: StateFlow<String> =
        settingsRepository.watchPartyRelayUrl
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), "")

    val mangaSummaryCounts: StateFlow<Pair<Int, Int>> = combine(
        mangaRepository.repositories,
        mangaRepository.extensions
    ) { repos, exts ->
        repos.size to exts.count { it.installState == MangaExtensionInstallState.INSTALLED }
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0 to 0)

    val watchPartyState: StateFlow<WatchPartyUiState> = watchPartySyncManager.state

    private val actionState = MutableStateFlow(SettingsActionState())
    private val _uiState = MutableStateFlow(
        SettingsUiState(currentVersionName = appUpdateRepository.currentVersionName)
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val cachedBuiltInEngines by lazy { extensionRepository.getBuiltInRuntimeEngines() }

    val hubSummary: StateFlow<SettingsHubSummaryState> = combine(
        _uiState,
        playerCustomization
    ) { s, playerCustom ->
        val plugSummary = if (s.kestrelPlug.enabled && s.kestrelPlug.activeColorPack != null) {
            "${s.kestrelPlug.activeColorPack!!.displayName} • ${s.kestrelPlug.downloadedPackIds.size} packs active"
        } else if (s.kestrelPlug.downloadedPackIds.isNotEmpty()) {
            "${s.kestrelPlug.downloadedPackIds.size} glass packs installed • Tap to configure"
        } else {
            "Interface modes, iOS Liquid Glass & visual packs"
        }
        val studioState = s.appCustomize.studio
        val studioSummary = if (studioState.enabled) {
            "Active • ${studioState.headerStyle.displayName} • ${studioState.headerHeightDp}dp header"
        } else {
            "Live resizable header, editable text, angled posters & dock"
        }
        val appearanceSummary = "${s.appAppearance.themePreset.displayName} • ${if (s.appAppearance.amoledBlack) "AMOLED Black" else "Dark Slate"}"
        val navGlowLabel = if (s.appCustomize.navBarGlassGlow) "Glow on" else "Glow off"
        val layoutSummary = "${s.appAppearance.themeMode.displayName} • Nav: ${s.appCustomize.navBarStyle.displayName} ($navGlowLabel)"
        val modeLabel = when (s.appCustomize.uiLayoutMode) {
            UiLayoutMode.SPOTLIGHT_SIMPLE -> "Spotlight Simple"
            UiLayoutMode.MODERN_HUB -> "Modern Hub"
            UiLayoutMode.CLASSIC_KESTREL -> "Classic Kizaku"
        }
        val customizeSummary = "$modeLabel • Header ${s.appCustomize.heroHeightDp}dp"
        val addonCount = s.stremioAddons.size
        val addonActive = s.stremioAddons.count { it.isEnabled }
        val addonsSummary = if (addonCount == 0) {
            "Install and manage Stremio addons"
        } else {
            "$addonCount installed • $addonActive active"
        }
        val srv = s.settings
        val serversSummary = if (srv.searchAllInstalled) {
            "Searching all ${s.totalActiveExtensions} active extensions"
        } else {
            val fams = buildList {
                if (srv.searchEveryNuvio || srv.selectedNuvioIds.isNotEmpty()) add("Nuvio")
                if (srv.searchEveryStremio || srv.selectedStremioIds.isNotEmpty()) add("Stremio")
                if (srv.searchEveryCloudStream || srv.selectedCloudStreamIds.isNotEmpty()) add("CloudStream")
            }.ifEmpty { listOf("Origin only") }
            "Multi-server search: ${fams.joinToString(", ")}"
        }
        val orientLabel = if (s.playerOrientationMode == PlayerOrientationMode.LANDSCAPE) "Landscape" else "Adaptive (Auto)"
        val speedLabel = if (s.defaultPlaybackSpeed == 1.0f) "1x" else "${s.defaultPlaybackSpeed}x"
        val boostBadge = if (playerCustom.volumeBoosterEnabled) "200% Boost" else "100% Vol"
        val qualityBadge = playerCustom.defaultPlaybackQuality.displayName
        val notificationsSummary = if (s.notificationPrefs.enabled) {
            "Daily checks enabled • ${s.notificationHistory.size} alert(s)"
        } else {
            "Smart background checks paused"
        }
        SettingsHubSummaryState(
            settingsSearchQuery = s.actions.settingsSearchQuery,
            bannerMessage = s.actions.bannerMessage,
            bannerIsError = s.actions.bannerIsError,
            plugSummary = plugSummary,
            studioSummary = studioSummary,
            appearanceSummary = appearanceSummary,
            layoutSummary = layoutSummary,
            customizeSummary = customizeSummary,
            repoManagerSummary = "${s.pluginRepos.size} repositories • ${s.installedPluginsCount} installed plugins",
            pluginDownloadSummary = "Explore & install from ${s.allNonStremioPlugins.size} repository providers",
            addonsSummary = addonsSummary,
            serversSummary = serversSummary,
            playerSummary = "$orientLabel • $qualityBadge • $boostBadge • $speedLabel",
            notificationsSummary = notificationsSummary,
            currentVersionName = s.currentVersionName,
            totalActiveExtensions = s.totalActiveExtensions
        )
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), SettingsHubSummaryState())

    // Incremental search-blob cache keyed by pluginId -> (signature, lowercasedSearchBlob)
    // so downloading/installing 1 provider never rebuilds 1,000+ search strings.
    private val searchBlobCache = HashMap<String, Pair<String, String>>()

    init {
        if (KestrelPerfGuards.shouldRunSettingsInitialSync()) {
            viewModelScope.launch(Dispatchers.IO) {
                delay(1_400L)
                runCatching { extensionRepository.ensureDefaultRepositoriesSeeded() }
                runCatching { extensionRepository.reconcileMissingFiles() }
                runCatching { catalogRepository.syncEnabledPlugins(force = false) }
            }
        }
        viewModelScope.launch {
            val displayPrefsFlow = combine(
                settingsRepository.appCustomizeSettings,
                settingsRepository.appAppearanceSettings,
                settingsRepository.kestrelPlugState
            ) { appCustomize, appAppearance, kestrelPlug ->
                Triple(appCustomize, appAppearance, kestrelPlug)
            }

            val playbackPrefsFlow = combine(
                settingsRepository.defaultPlaybackSpeed,
                settingsRepository.playerOrientationMode,
                displayPrefsFlow
            ) { speed, orientation, displayPrefs ->
                Triple(speed, orientation, displayPrefs)
            }

            val prefsSliceFlow = combine(
                settingsRepository.serverSearchSettings,
                playbackPrefsFlow
            ) { serverSettings, playbackPrefs ->
                serverSettings to playbackPrefs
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
                var installedPluginsCount = 0
                var enabledNonStremioCount = 0
                val languageSet = LinkedHashSet<String>()
                val allNonStremioRows = ArrayList<PluginRowUiModel>(allNonStremioPlugins.size)
                val lowerTypesByPluginId = HashMap<String, List<String>>(allNonStremioPlugins.size)
                val searchBlobByPluginId = HashMap<String, String>(allNonStremioPlugins.size)

                for (plugin in allNonStremioPlugins) {
                    val isInstalled = plugin.installState == PluginInstallState.INSTALLED
                    val hasUpdate = plugin.installState == PluginInstallState.UPDATE_AVAILABLE
                    if (isInstalled || hasUpdate) {
                        installedPluginsCount++
                        if (plugin.isEnabled) enabledNonStremioCount++
                    }
                    val langUpper = plugin.language.trim().uppercase(Locale.US)
                    if (langUpper.isNotEmpty()) {
                        languageSet.add(langUpper)
                    }
                    val repoName = repoNameById[plugin.repoId].orEmpty()
                    val hasError = !plugin.lastError.isNullOrBlank()
                    val subtitle = plugin.description.ifBlank {
                        "${plugin.repoType.ecosystemAppName} provider"
                    }
                    val metaText = if (hasError) {
                        plugin.lastError.orEmpty()
                    } else {
                        buildString {
                            if (plugin.tvTypes.isNotEmpty()) {
                                append(plugin.tvTypes.take(2).joinToString(" • "))
                                append(" • ")
                            }
                            append('v').append(plugin.version)
                            if (langUpper.isNotEmpty()) {
                                append(" • ").append(langUpper)
                            }
                            if (repoName.isNotEmpty()) {
                                append(" • ").append(repoName)
                            }
                        }
                    }
                    allNonStremioRows.add(
                        PluginRowUiModel(
                            plugin = plugin,
                            repoName = repoName,
                            subtitle = subtitle,
                            metaText = metaText,
                            isInstalled = isInstalled,
                            hasUpdate = hasUpdate,
                            hasError = hasError
                        )
                    )
                    lowerTypesByPluginId[plugin.id] = plugin.tvTypes.map { it.lowercase(Locale.US) }

                    val sig = "${plugin.version}|${plugin.displayName}|$repoName"
                    val cached = searchBlobCache[plugin.id]
                    val blob = if (cached != null && cached.first == sig) {
                        cached.second
                    } else {
                        buildString {
                            append(plugin.displayName)
                            append('\n')
                            append(plugin.internalName)
                            append('\n')
                            append(plugin.description)
                            append('\n')
                            append(repoName)
                            if (plugin.authors.isNotEmpty()) {
                                append('\n')
                                append(plugin.authors.joinToString("\n"))
                            }
                            append('\n')
                            append(plugin.repoType.ecosystemAppName)
                            if (plugin.tvTypes.isNotEmpty()) {
                                append('\n')
                                append(plugin.tvTypes.joinToString("\n"))
                            }
                        }.lowercase(Locale.US).also { built ->
                            searchBlobCache[plugin.id] = sig to built
                        }
                    }
                    searchBlobByPluginId[plugin.id] = blob
                }
                if (searchBlobCache.size > allNonStremioPlugins.size + 128) {
                    searchBlobCache.keys.retainAll(searchBlobByPluginId.keys)
                }

                IndexedRepoData(
                    stremioRepos = stremioRepos,
                    stremioAddons = stremioAddons,
                    pluginRepos = pluginRepos,
                    repoNameById = repoNameById,
                    allNonStremioPlugins = allNonStremioPlugins,
                    allNonStremioRows = allNonStremioRows,
                    availableLanguages = languageSet.sorted(),
                    installedPluginsCount = installedPluginsCount,
                    lowerTypesByPluginId = lowerTypesByPluginId,
                    pluginCountByRepo = pluginCountByRepo,
                    enabledNonStremioCount = enabledNonStremioCount,
                    searchBlobByPluginId = searchBlobByPluginId,
                    byPluginIdTemplate = byPluginIdTemplate,
                    configurableIds = configurableIds
                )
            }.flowOn(Dispatchers.Default)

            val debouncedQueryFlow = actionState
                .map { it.pluginSearchQuery.trim().lowercase(Locale.US) }
                .distinctUntilChanged()
                .debounce(120L)

            val filterSelectionFlow = actionState
                .map {
                    Triple(
                        it.selectedPluginRepoId to it.pluginFilterMode,
                        it.pluginDownloadCategory,
                        it.pluginDownloadLanguage
                    )
                }
                .distinctUntilChanged()

            // Isolated from busyPluginIds / banners / URL inputs so tapping Install never re-filters 1,000+ plugins.
            val filteredPluginsFlow = combine(
                repoSliceFlow,
                debouncedQueryFlow,
                filterSelectionFlow
            ) { repoData, query, (repoAndMode, downloadCategory, downloadLanguage) ->
                val (selectedRepoId, filterMode) = repoAndMode
                val baseFilteredRows = if (
                    query.isEmpty() &&
                    selectedRepoId == null &&
                    filterMode == PluginFilterMode.ALL
                ) {
                    repoData.allNonStremioRows
                } else {
                    repoData.allNonStremioRows.filter { row ->
                        val plugin = row.plugin
                        val matchesRepo = selectedRepoId == null || plugin.repoId == selectedRepoId
                        val matchesMode = when (filterMode) {
                            PluginFilterMode.ALL -> true
                            PluginFilterMode.INSTALLED -> row.isInstalled || row.hasUpdate
                            PluginFilterMode.UPDATES -> row.hasUpdate
                        }
                        val matchesQuery = query.isEmpty() ||
                            repoData.searchBlobByPluginId[plugin.id].orEmpty().contains(query)
                        matchesRepo && matchesMode && matchesQuery
                    }
                }
                val filteredPlugins = if (baseFilteredRows.size == repoData.allNonStremioRows.size) {
                    repoData.allNonStremioPlugins
                } else {
                    baseFilteredRows.map { it.plugin }
                }
                val downloadRows = if (downloadCategory == "All" && downloadLanguage == null) {
                    baseFilteredRows
                } else {
                    baseFilteredRows.filter { row ->
                        val plugin = row.plugin
                        val typesLower = repoData.lowerTypesByPluginId[plugin.id].orEmpty()
                        val matchesCategory = when (downloadCategory) {
                            "Anime" -> typesLower.any { "anime" in it }
                            "Movie" -> typesLower.any { "movie" in it || "film" in it }
                            "Series" -> typesLower.any { "tv" in it || "series" in it || "drama" in it }
                            "Music" -> plugin.isEchoMusicPlugin || typesLower.any {
                                "music" in it || "audio" in it || "lyrics" in it || "radio" in it
                            }
                            else -> true
                        }
                        val matchesLanguage = downloadLanguage == null ||
                            plugin.language.equals(downloadLanguage, ignoreCase = true)
                        matchesCategory && matchesLanguage
                    }
                }
                Triple(repoData, filteredPlugins, downloadRows)
            }.flowOn(Dispatchers.Default)

            // Isolated from actionState so typing or installing never re-sorts or re-buckets 7 extension families.
            val activeExtensionsFlow = combine(
                catalogRepository.activeProviders,
                repoSliceFlow.map { it.byPluginIdTemplate }.distinctUntilChanged()
            ) { activeProviders, byPluginIdTemplate ->
                val byPluginId = LinkedHashMap<String, InstalledServerExtension>()
                activeProviders.forEach { provider ->
                    byPluginId[provider.pluginId] = InstalledServerExtension(
                        id = provider.pluginId,
                        name = provider.name,
                        repoType = provider.repoType,
                        language = provider.language
                    )
                }
                byPluginIdTemplate.forEach { (id, ext) ->
                    if (id !in byPluginId) {
                        byPluginId[id] = ext
                    }
                }
                val sortedActive = byPluginId.values.sortedBy { it.name.lowercase(Locale.US) }
                val nuvio = ArrayList<InstalledServerExtension>()
                val stremio = ArrayList<InstalledServerExtension>()
                val cloudStream = ArrayList<InstalledServerExtension>()
                val vega = ArrayList<InstalledServerExtension>()
                val zangetsu = ArrayList<InstalledServerExtension>()
                val skyStream = ArrayList<InstalledServerExtension>()
                val hikari = ArrayList<InstalledServerExtension>()
                for (ext in sortedActive) {
                    when (ext.repoType) {
                        RepoType.NUVIO -> nuvio.add(ext)
                        RepoType.STREMIO -> stremio.add(ext)
                        RepoType.CLOUDSTREAM -> cloudStream.add(ext)
                        RepoType.VEGA -> vega.add(ext)
                        RepoType.ZANGETSU -> zangetsu.add(ext)
                        RepoType.SKYSTREAM -> skyStream.add(ext)
                        RepoType.HIKARI -> hikari.add(ext)
                        // No per-family server picker exists for these types yet.
                        RepoType.ANYMEX,
                        RepoType.ECHO,
                        RepoType.SEANIME,
                        RepoType.LEGADO,
                        RepoType.HOME_SERVER -> Unit
                    }
                }
                ActiveExtensionsBreakdown(
                    nuvio = nuvio,
                    stremio = stremio,
                    cloudStream = cloudStream,
                    vega = vega,
                    zangetsu = zangetsu,
                    skyStream = skyStream,
                    hikari = hikari,
                    total = sortedActive.size
                )
            }.flowOn(Dispatchers.Default)

            val updatesAndNotifsFlow = combine(
                appUpdateRepository.state,
                settingsRepository.notificationPreferences,
                settingsRepository.notificationHistory
            ) { updateState, notifPrefs, notifHistory ->
                Triple(updateState, notifPrefs, notifHistory)
            }

            combine(
                prefsSliceFlow,
                filteredPluginsFlow,
                activeExtensionsFlow,
                actionState,
                updatesAndNotifsFlow
            ) { (serverSettings, playbackPrefs), (repoData, filteredPlugins, downloadRows), activeBreakdown, actions, updatesNotifs ->
                val (playbackSpeed, playerOrientationMode, displayPrefs) = playbackPrefs
                val (appCustomize, appAppearance, kestrelPlug) = displayPrefs
                val (updateState, notifPrefs, notifHistory) = updatesNotifs

                SettingsUiState(
                    settings = serverSettings,
                    appCustomize = appCustomize,
                    appAppearance = appAppearance,
                    kestrelPlug = kestrelPlug,
                    defaultPlaybackSpeed = playbackSpeed,
                    playerOrientationMode = playerOrientationMode,
                    nuvioExtensions = activeBreakdown.nuvio,
                    stremioExtensions = activeBreakdown.stremio,
                    cloudStreamExtensions = activeBreakdown.cloudStream,
                    vegaExtensions = activeBreakdown.vega,
                    zangetsuExtensions = activeBreakdown.zangetsu,
                    skyStreamExtensions = activeBreakdown.skyStream,
                    hikariExtensions = activeBreakdown.hikari,
                    totalActiveExtensions = activeBreakdown.total,
                    stremioRepos = repoData.stremioRepos,
                    stremioAddons = repoData.stremioAddons,
                    pluginRepos = repoData.pluginRepos,
                    allNonStremioPlugins = repoData.allNonStremioPlugins,
                    filteredNonStremioPlugins = filteredPlugins,
                    pluginDownloadRows = downloadRows,
                    availablePluginLanguages = repoData.availableLanguages,
                    installedPluginsCount = repoData.installedPluginsCount,
                    repoNameById = repoData.repoNameById,
                    pluginCountByRepo = repoData.pluginCountByRepo,
                    enabledNonStremioCount = repoData.enabledNonStremioCount,
                    configurablePluginIds = repoData.configurableIds,
                    builtInEngines = cachedBuiltInEngines,
                    currentVersionName = appUpdateRepository.currentVersionName,
                    appUpdateState = updateState,
                    notificationPrefs = notifPrefs,
                    notificationHistory = notifHistory,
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

    fun setDetailPageStyle(style: DetailPageStyle) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(detailPageStyle = style) }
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

    fun setTvHomeHeaderStyle(style: TvHomeHeaderStyle) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { it.copy(tvHomeHeaderStyle = style) }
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

    fun setAppThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            settingsRepository.updateAppAppearanceSettings { current ->
                current.copy(
                    themeMode = mode,
                    amoledBlack = mode == AppThemeMode.BLACK || mode == AppThemeMode.SYSTEM,
                    themePreset = when (mode) {
                        AppThemeMode.PURPLE -> AppThemePreset.VIOLET
                        else -> current.themePreset
                    }
                )
            }
        }
    }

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

    fun testPlugin(plugin: PluginMetadata) {
        if (plugin.id in actionState.value.testingPluginIds) return
        viewModelScope.launch {
            actionState.update {
                it.copy(
                    testingPluginIds = it.testingPluginIds + plugin.id,
                    bannerMessage = "Testing ${plugin.displayName} (Home → Details → Servers)...",
                    bannerIsError = false
                )
            }
            val result = catalogRepository.testPlugin(plugin)
            actionState.update {
                it.copy(
                    testingPluginIds = it.testingPluginIds - plugin.id,
                    pluginTestResults = it.pluginTestResults + (plugin.id to result),
                    bannerMessage = "${plugin.displayName}: ${result.summary}",
                    bannerIsError = !result.passed
                )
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
                RepoType.ANYMEX,
                RepoType.ECHO,
                RepoType.SEANIME,
                RepoType.LEGADO,
                RepoType.HOME_SERVER -> s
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
                RepoType.ANYMEX,
                RepoType.ECHO,
                RepoType.SEANIME,
                RepoType.LEGADO,
                RepoType.HOME_SERVER -> s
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
            RepoType.ANYMEX,
            RepoType.ECHO,
            RepoType.SEANIME,
            RepoType.LEGADO,
            RepoType.HOME_SERVER -> emptySet()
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
                RepoType.ANYMEX,
                RepoType.ECHO,
                RepoType.SEANIME,
                RepoType.LEGADO,
                RepoType.HOME_SERVER -> s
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
                RepoType.ANYMEX,
                RepoType.ECHO,
                RepoType.SEANIME,
                RepoType.LEGADO,
                RepoType.HOME_SERVER -> s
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

    // ==================== EXTENDED TV APPEARANCE, LAYOUT, PLAYBACK & ADVANCED ====================

    fun setTvAppFont(font: TvAppFont) {
        viewModelScope.launch {
            settingsRepository.updateAppAppearanceSettings { it.copy(tvAppFont = font) }
        }
    }

    fun setTvAppLanguage(language: TvAppLanguage) {
        viewModelScope.launch {
            settingsRepository.updateAppAppearanceSettings { it.copy(tvAppLanguage = language) }
        }
    }

    fun setTvExperienceMode(mode: TvExperienceMode) {
        updateCustomize { it.copy(tvExperienceMode = mode) }
    }

    // Home Content
    fun setTvCollapseSidebar(enabled: Boolean) = updateCustomize { it.copy(tvCollapseSidebar = enabled) }
    fun setTvModernSidebar(enabled: Boolean) = updateCustomize { it.copy(tvModernSidebar = enabled) }
    fun setTvShowDiscoverSection(enabled: Boolean) = updateCustomize { it.copy(tvShowDiscoverSection = enabled) }
    fun setTvShowCatalogType(enabled: Boolean) = updateCustomize { it.copy(tvShowCatalogType = enabled) }
    fun setTvHideUnreleasedContent(enabled: Boolean) = updateCustomize { it.copy(tvHideUnreleasedContent = enabled) }
    fun setTvShowOverallRatings(enabled: Boolean) = updateCustomize { it.copy(tvShowOverallRatings = enabled) }

    // Detail Page
    fun setTvEpisodeClickAction(action: TvEpisodeClickAction) = updateCustomize { it.copy(tvEpisodeClickAction = action) }
    fun setTvBlurUnwatchedEpisodes(enabled: Boolean) = updateCustomize { it.copy(tvBlurUnwatchedEpisodes = enabled) }
    fun setTvShowEpisodeRatings(enabled: Boolean) = updateCustomize { it.copy(tvShowEpisodeRatings = enabled) }
    fun setTvAutoPlayTrailers(enabled: Boolean) = updateCustomize { it.copy(tvAutoPlayTrailers = enabled) }
    fun setTvTrailerDelaySec(seconds: Int) = updateCustomize { it.copy(tvTrailerDelaySec = seconds.coerceIn(2, 15)) }
    fun setTvShowTrailerButton(enabled: Boolean) = updateCustomize { it.copy(tvShowTrailerButton = enabled) }
    fun setTvShowFullReleaseDate(enabled: Boolean) = updateCustomize { it.copy(tvShowFullReleaseDate = enabled) }

    // Streams Display
    fun setTvStreamSizeBadges(enabled: Boolean) = updateCustomize { it.copy(tvStreamSizeBadges = enabled) }
    fun setTvStreamBadgePosition(position: TvStreamBadgePosition) = updateCustomize { it.copy(tvStreamBadgePosition = position) }
    fun setTvShowAddonLogos(enabled: Boolean) = updateCustomize { it.copy(tvShowAddonLogos = enabled) }

    // Continue Watching
    fun setTvContinueWatchingStyle(style: TvContinueWatchingStyle) = updateCustomize { it.copy(tvContinueWatchingStyle = style) }
    fun setTvUseEpisodeThumbnailsInCw(enabled: Boolean) = updateCustomize { it.copy(tvUseEpisodeThumbnailsInCw = enabled) }
    fun setTvBlurUnwatchedInCw(enabled: Boolean) = updateCustomize { it.copy(tvBlurUnwatchedInCw = enabled) }
    fun setTvContinueWatchingSort(sort: TvContinueWatchingSort) = updateCustomize { it.copy(tvContinueWatchingSort = sort) }

    // Focused Poster
    fun setTvExpandFocusedPosterToBackdrop(enabled: Boolean) = updateCustomize { it.copy(tvExpandFocusedPosterToBackdrop = enabled) }
    fun setTvBackdropExpandDelaySec(seconds: Int) = updateCustomize { it.copy(tvBackdropExpandDelaySec = seconds.coerceIn(1, 10)) }
    fun setTvAutoplayTrailerOnFocus(enabled: Boolean) = updateCustomize { it.copy(tvAutoplayTrailerOnFocus = enabled) }

    // Poster Card Style
    fun setTvPosterWidthPreset(preset: TvPosterWidthPreset) = updateCustomize {
        it.copy(
            tvPosterWidthPreset = preset,
            tvPosterScale = preset.scaleFactor.coerceIn(0.75f, 1.45f)
        )
    }

    fun setTvPosterCornerRadius(radius: TvPosterCornerRadius) = updateCustomize { it.copy(tvPosterCornerRadius = radius) }
    fun setTvCardDepthEffect(enabled: Boolean) = updateCustomize { it.copy(tvCardDepthEffect = enabled) }

    fun resetTvPosterCardStyle() = updateCustomize {
        it.copy(
            tvPosterWidthPreset = TvPosterWidthPreset.BALANCED,
            tvPosterCornerRadius = TvPosterCornerRadius.ROUNDED,
            tvCardDepthEffect = false,
            tvPosterScale = 1.0f
        )
    }

    // Playback -> General & Automatic Skipping
    fun setTvLoadingOverlay(enabled: Boolean) = updateCustomize { it.copy(tvLoadingOverlay = enabled) }
    fun setTvPauseOverlay(enabled: Boolean) = updateCustomize { it.copy(tvPauseOverlay = enabled) }
    fun setTvOsdClock(enabled: Boolean) = updateCustomize { it.copy(tvOsdClock = enabled) }
    fun setTvSkipIntroButton(enabled: Boolean) = updateCustomize { it.copy(tvSkipIntroButton = enabled) }
    fun setTvAutoSkipIntro(enabled: Boolean) = updateCustomize { it.copy(tvAutoSkipIntro = enabled) }
    fun setTvAutoSkipRecap(enabled: Boolean) = updateCustomize { it.copy(tvAutoSkipRecap = enabled) }
    fun setTvAutoSkipOutro(enabled: Boolean) = updateCustomize { it.copy(tvAutoSkipOutro = enabled) }
    fun setTvAutoSkipCredits(enabled: Boolean) = updateCustomize { it.copy(tvAutoSkipCredits = enabled) }

    // Playback -> Player & Stream Selection
    fun setTvReuseLastLink(enabled: Boolean) = updateCustomize { it.copy(tvReuseLastLink = enabled) }
    fun setTvAutoPlayNextEpisode(enabled: Boolean) = updateCustomize { it.copy(tvAutoPlayNextEpisode = enabled) }
    fun setTvNextEpisodeThresholdPercent(percent: Int) = updateCustomize {
        it.copy(tvNextEpisodeThresholdPercent = percent.coerceIn(80, 99))
    }
    fun setTvShowLoadingStatus(enabled: Boolean) = updateCustomize { it.copy(tvShowLoadingStatus = enabled) }

    // Playback -> Audio & Video
    fun setTvPreferredAudioLang(code: String) = updateCustomize { it.copy(tvPreferredAudioLang = code) }
    fun setTvSecondaryAudioLang(code: String) = updateCustomize { it.copy(tvSecondaryAudioLang = code) }
    fun setTvSkipSilence(enabled: Boolean) = updateCustomize { it.copy(tvSkipSilence = enabled) }
    fun setTvDecoderPriority(priority: TvDecoderPriority) = updateCustomize { it.copy(tvDecoderPriority = priority) }
    fun setTvTunnelledPlayback(enabled: Boolean) = updateCustomize { it.copy(tvTunnelledPlayback = enabled) }
    fun setTvAutoFrameRateMode(mode: TvAutoFrameRateMode) = updateCustomize { it.copy(tvAutoFrameRateMode = mode) }
    fun setTvDolbyVisionMode(mode: TvDolbyVisionMode) = updateCustomize { it.copy(tvDolbyVisionMode = mode) }

    // Playback -> Subtitles
    fun setTvPreferredSubtitleLang(code: String) = updateCustomize { it.copy(tvPreferredSubtitleLang = code) }
    fun setTvSecondarySubtitleLang(code: String) = updateCustomize { it.copy(tvSecondarySubtitleLang = code) }
    fun setTvUseForcedSubtitles(enabled: Boolean) = updateCustomize { it.copy(tvUseForcedSubtitles = enabled) }
    fun setTvSubtitleSizePercent(percent: Int) = updateCustomize { it.copy(tvSubtitleSizePercent = percent.coerceIn(50, 200)) }
    fun setTvSubtitleVerticalOffsetPercent(percent: Int) = updateCustomize { it.copy(tvSubtitleVerticalOffsetPercent = percent.coerceIn(0, 25)) }
    fun setTvSubtitleBold(enabled: Boolean) = updateCustomize { it.copy(tvSubtitleBold = enabled) }
    fun setTvSubtitleTextColorHex(hex: Long) = updateCustomize { it.copy(tvSubtitleTextColorHex = hex) }
    fun setTvSubtitleBgColorHex(hex: Long) = updateCustomize { it.copy(tvSubtitleBgColorHex = hex) }
    fun setTvSubtitleOutline(enabled: Boolean) = updateCustomize { it.copy(tvSubtitleOutline = enabled) }
    fun setTvSubtitleOutlineColorHex(hex: Long) = updateCustomize { it.copy(tvSubtitleOutlineColorHex = hex) }

    // Playback -> Buffer & Network
    fun setTvCustomPlaybackBuffers(enabled: Boolean) = updateCustomize { it.copy(tvCustomPlaybackBuffers = enabled) }
    fun setTvMinBufferMs(ms: Int) = updateCustomize { s ->
        val minClamped = ms.coerceIn(5_000, 60_000)
        val maxAdjusted = s.tvMaxBufferMs.coerceAtLeast(minClamped + 5_000)
        s.copy(tvMinBufferMs = minClamped, tvMaxBufferMs = maxAdjusted)
    }
    fun setTvMaxBufferMs(ms: Int) = updateCustomize { s ->
        val maxClamped = ms.coerceIn(15_000, 120_000)
        val minAdjusted = s.tvMinBufferMs.coerceAtMost(maxClamped - 5_000).coerceAtLeast(5_000)
        s.copy(tvMinBufferMs = minAdjusted, tvMaxBufferMs = maxClamped)
    }
    fun setTvBufferForPlaybackMs(ms: Int) = updateCustomize { it.copy(tvBufferForPlaybackMs = ms.coerceIn(500, 10_000)) }
    fun setTvLowMemoryBufferMode(enabled: Boolean) = updateCustomize { it.copy(tvLowMemoryBufferMode = enabled) }

    // Advanced -> Performance, Navigation, Diagnostics & Cache
    fun setTvFastHorizontalNav(enabled: Boolean) = updateCustomize { it.copy(tvFastHorizontalNav = enabled) }
    fun setTvSmoothFocusScrolling(enabled: Boolean) = updateCustomize { it.copy(tvSmoothFocusScrolling = enabled) }
    fun setTvRgb565ImageDecoding(enabled: Boolean) = updateCustomize { it.copy(tvRgb565ImageDecoding = enabled) }
    fun setTvRememberLastProfile(enabled: Boolean) = updateCustomize {
        it.copy(
            tvRememberLastProfile = enabled,
            tvProfilePickerOnLaunch = !enabled
        )
    }
    fun setTvFullExitOnBack(enabled: Boolean) = updateCustomize { it.copy(tvFullExitOnBack = enabled) }
    fun setTvPlaybackStatsOverlay(enabled: Boolean) = updateCustomize { it.copy(tvPlaybackStatsOverlay = enabled) }

    fun clearContinueWatchingCache() {
        viewModelScope.launch {
            runCatching { libraryRepository.clearHistory() }
                .onSuccess {
                    actionState.update {
                        it.copy(
                            bannerMessage = "Cleared Continue Watching & watch history cache",
                            bannerIsError = false
                        )
                    }
                }
                .onFailure { err ->
                    actionState.update {
                        it.copy(
                            bannerMessage = err.message ?: "Failed to clear Continue Watching cache",
                            bannerIsError = true
                        )
                    }
                }
        }
    }

    fun runNetworkSpeedTest() {
        if (actionState.value.isRunningSpeedTest) return
        viewModelScope.launch {
            actionState.update {
                it.copy(
                    isRunningSpeedTest = true,
                    lastSpeedTestError = null
                )
            }
            tvSpeedTestRunner.runSpeedTest()
                .onSuccess { result ->
                    actionState.update {
                        it.copy(
                            isRunningSpeedTest = false,
                            lastSpeedTestResult = result,
                            lastSpeedTestError = null
                        )
                    }
                }
                .onFailure { err ->
                    actionState.update {
                        it.copy(
                            isRunningSpeedTest = false,
                            lastSpeedTestError = err.message ?: "Speed test failed"
                        )
                    }
                }
        }
    }

    fun notifyBanner(message: String, isError: Boolean = false) {
        actionState.update { it.copy(bannerMessage = message, bannerIsError = isError) }
    }

    private fun updateCustomize(transform: (AppCustomizeSettings) -> AppCustomizeSettings) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings(transform)
        }
    }

    private fun updateSettings(transform: (ServerSearchSettings) -> ServerSearchSettings) {
        viewModelScope.launch {
            settingsRepository.updateServerSearchSettings(transform)
        }
    }

    // ==================== KIZAKU PLUG (PHONE LIQUID GLASS PACKS) ====================

    fun downloadPlugPack(packId: String) {
        val pack = KestrelPlugCatalog.findById(packId) ?: return
        if (packId in actionState.value.downloadingPlugIds) return
        viewModelScope.launch {
            actionState.update { it.copy(downloadingPlugIds = it.downloadingPlugIds + packId) }
            delay(450L)
            settingsRepository.updateKestrelPlugState { current ->
                current.withPackApplied(pack)
            }
            actionState.update {
                it.copy(
                    downloadingPlugIds = it.downloadingPlugIds - packId,
                    bannerMessage = "Installed & applied ${pack.title}",
                    bannerIsError = false
                )
            }
        }
    }

    fun applyPlugPack(packId: String) {
        val pack = KestrelPlugCatalog.findById(packId) ?: return
        viewModelScope.launch {
            settingsRepository.updateKestrelPlugState { current ->
                current.withPackApplied(pack)
            }
            notifyBanner("Applied ${pack.title}")
        }
    }

    fun disableLiquidGlass() {
        viewModelScope.launch {
            settingsRepository.updateKestrelPlugState { it.copy(enabled = false) }
            notifyBanner("Liquid Glass paused — packs remain installed")
        }
    }

    fun uninstallPlugPack(packId: String) {
        val pack = KestrelPlugCatalog.findById(packId)
        viewModelScope.launch {
            settingsRepository.updateKestrelPlugState { current ->
                current.withPackUninstalled(packId)
            }
            if (pack != null) {
                val msg = if (pack.category == KestrelPlugCategory.UI_PACK) {
                    "Deleted ${pack.title} — restored previous Kizaku UI"
                } else {
                    "Removed ${pack.title}"
                }
                notifyBanner(msg)
            }
        }
    }

    fun setLiquidGlassFrostIntensity(intensity: Float) {
        val clamped = intensity.coerceIn(0.45f, 1.10f)
        viewModelScope.launch {
            settingsRepository.updateKestrelPlugState { it.copy(frostIntensity = clamped) }
        }
    }

    fun refreshPlugCatalog() {
        notifyBanner("App Mode catalog up to date (${KestrelPlugCatalog.allPacks.size} packs)")
    }

    fun resetAllPlugPacks() {
        viewModelScope.launch {
            settingsRepository.updateKestrelPlugState { KestrelPlugState() }
            notifyBanner("Reset all App Mode packs to default")
        }
    }

    // ==================== NAVIGATION BAR CUSTOMIZATION ====================

    fun setNavBarStyle(style: NavBarStyleMode) = updateCustomize {
        it.copy(navBarStyle = style)
    }

    fun setNavBarGlassGlow(enabled: Boolean) = updateCustomize {
        it.copy(navBarGlassGlow = enabled)
    }

    fun setLiquidGlassUiEnabled(enabled: Boolean) = updateCustomize {
        it.copy(liquidGlassUiEnabled = enabled)
    }

    fun setLiquidGlassBlurPercent(percent: Int) = updateCustomize {
        it.copy(liquidGlassBlurPercent = percent.coerceIn(0, 100))
    }

    // ==================== REPOSITORY & PROVIDER MANAGER ====================

    fun selectRepoDetail(repoId: String?) {
        actionState.update { it.copy(selectedRepoDetailId = repoId) }
    }

    fun onRepoManagerSearchChanged(query: String) {
        actionState.update { it.copy(repoManagerSearchQuery = query) }
    }

    fun setPluginDownloadCategory(category: String) {
        actionState.update { it.copy(pluginDownloadCategory = category) }
    }

    fun setPluginDownloadLanguage(language: String?) {
        actionState.update { it.copy(pluginDownloadLanguage = language) }
    }

    fun refreshAllPluginRepositories() {
        if (actionState.value.isRefreshingAllRepos) return
        val repos = _uiState.value.pluginRepos
        if (repos.isEmpty()) {
            notifyBanner("No plugin repositories added yet")
            return
        }
        viewModelScope.launch {
            actionState.update { it.copy(isRefreshingAllRepos = true, bannerMessage = null) }
            var successCount = 0
            var failCount = 0
            for (repo in repos) {
                extensionRepository.refreshRepository(repo.id)
                    .onSuccess { successCount++ }
                    .onFailure { failCount++ }
            }
            actionState.update {
                it.copy(
                    isRefreshingAllRepos = false,
                    bannerMessage = if (failCount == 0) {
                        "Refreshed $successCount repository manifest(s)"
                    } else {
                        "Refreshed $successCount repo(s); $failCount failed"
                    },
                    bannerIsError = failCount > 0 && successCount == 0
                )
            }
        }
    }

    fun updateAllInstalledPlugins() {
        if (actionState.value.isUpdatingAllPlugins) return
        val updatable = _uiState.value.allNonStremioPlugins.filter {
            it.installState == PluginInstallState.UPDATE_AVAILABLE
        }
        if (updatable.isEmpty()) {
            notifyBanner("All installed plugins are already up to date")
            return
        }
        viewModelScope.launch {
            actionState.update { it.copy(isUpdatingAllPlugins = true, bannerMessage = null) }
            var updated = 0
            var failed = 0
            for (plugin in updatable) {
                extensionRepository.updatePlugin(plugin.id)
                    .onSuccess { updated++ }
                    .onFailure { failed++ }
            }
            actionState.update {
                it.copy(
                    isUpdatingAllPlugins = false,
                    bannerMessage = if (failed == 0) {
                        "Updated $updated plugin(s)"
                    } else {
                        "Updated $updated plugin(s); $failed failed"
                    },
                    bannerIsError = failed > 0 && updated == 0
                )
            }
        }
    }

    fun uninstallAllInstalledPlugins() {
        if (actionState.value.isUninstallingAllPlugins) return
        val installed = _uiState.value.allNonStremioPlugins.filter {
            it.installState == PluginInstallState.INSTALLED ||
                it.installState == PluginInstallState.UPDATE_AVAILABLE
        }
        if (installed.isEmpty()) {
            notifyBanner("No installed plugins to uninstall")
            return
        }
        viewModelScope.launch {
            actionState.update { it.copy(isUninstallingAllPlugins = true, bannerMessage = null) }
            for (plugin in installed) {
                runCatching { extensionRepository.uninstallPlugin(plugin.id) }
            }
            actionState.update {
                it.copy(
                    isUninstallingAllPlugins = false,
                    bannerMessage = "Uninstalled ${installed.size} plugin(s)",
                    bannerIsError = false
                )
            }
        }
    }

    // ==================== IN-APP APPLICATION UPDATER ====================

    fun checkForAppUpdate(manual: Boolean = true) {
        viewModelScope.launch {
            val result = appUpdateRepository.checkForUpdates(manual = manual)
            if (manual) {
                result.onSuccess { release ->
                    if (release == null) {
                        notifyBanner("You're on the latest version (v${appUpdateRepository.currentVersionName})")
                    }
                }.onFailure { err ->
                    notifyBanner(err.message ?: "Unable to check GitHub releases", isError = true)
                }
            }
        }
    }

    fun downloadAppUpdate(release: AppReleaseInfo) {
        viewModelScope.launch {
            appUpdateRepository.downloadAndVerifyUpdate(release)
        }
    }

    fun dismissAppUpdate(versionName: String) {
        viewModelScope.launch {
            appUpdateRepository.dismissUpdateForVersion(versionName)
        }
    }

    fun resetAppUpdateStatus() {
        appUpdateRepository.resetStatus()
    }

    fun canRequestPackageInstalls(): Boolean = appUpdateRepository.canRequestPackageInstalls()

    fun createInstallPermissionIntent() = appUpdateRepository.createInstallPermissionIntent()

    fun createApkInstallIntent(apkPath: String) = appUpdateRepository.createInstallIntent(apkPath)

    // ==================== SMART NOTIFICATIONS ====================

    fun updateNotificationPreferences(transform: (NotificationPreferences) -> NotificationPreferences) {
        viewModelScope.launch {
            settingsRepository.updateNotificationPreferences(transform)
        }
    }

    fun runSmartSyncNow() {
        if (actionState.value.isRunningSmartSync) return
        viewModelScope.launch {
            actionState.update { it.copy(isRunningSmartSync = true, bannerMessage = null) }
            val report = smartNotificationRepository.runSmartCheck(manual = true)
            val summary = buildList {
                if (report.newRepoExtensionsCount > 0) add("${report.newRepoExtensionsCount} new extensions")
                if (report.updatedPluginsCount > 0) add("${report.updatedPluginsCount} plugin updates")
                if (report.newAppReleaseVersion != null) add("app v${report.newAppReleaseVersion}")
                if (report.newContentCount > 0) add("${report.newContentCount} new releases")
            }.joinToString(", ")
            actionState.update {
                it.copy(
                    isRunningSmartSync = false,
                    lastSmartSyncReport = report,
                    bannerMessage = when {
                        summary.isNotEmpty() -> "Smart check found: $summary"
                        report.errors.isNotEmpty() -> report.errors.first()
                        else -> "Everything is up to date"
                    },
                    bannerIsError = summary.isEmpty() && report.errors.isNotEmpty()
                )
            }
        }
    }

    fun clearNotificationHistory() {
        viewModelScope.launch {
            settingsRepository.clearNotificationHistory()
            notifyBanner("Notification history cleared")
        }
    }

    // ==================== PLAYER UI CUSTOMIZATION & WATCH PARTY ====================

    fun savePlayerCustomization(updated: PlayerCustomizationSettings) {
        viewModelScope.launch {
            settingsRepository.updatePlayerCustomizationSettings { updated }
            actionState.update {
                it.copy(bannerMessage = "Player UI customization applied", bannerIsError = false)
            }
        }
    }

    fun resetPlayerCustomizationToDefault() {
        viewModelScope.launch {
            settingsRepository.updatePlayerCustomizationSettings { PlayerCustomizationSettings() }
            actionState.update {
                it.copy(bannerMessage = "Player UI reset to default", bannerIsError = false)
            }
        }
    }

    fun saveCustomIconToSlot(slot: PlayerIconSlot, icon: CustomPlayerIcon) {
        viewModelScope.launch {
            settingsRepository.updatePlayerCustomizationSettings { cur ->
                cur.copy(customIcons = cur.customIcons + (slot to icon))
            }
            actionState.update {
                it.copy(bannerMessage = "Custom icon applied to ${slot.displayName}", bannerIsError = false)
            }
        }
    }

    fun resetCustomIconSlot(slot: PlayerIconSlot) {
        viewModelScope.launch {
            settingsRepository.updatePlayerCustomizationSettings { cur ->
                cur.copy(customIcons = cur.customIcons - slot)
            }
        }
    }

    fun resetAllCustomIcons() {
        viewModelScope.launch {
            settingsRepository.updatePlayerCustomizationSettings { cur ->
                cur.copy(customIcons = emptyMap())
            }
        }
    }

    fun createWatchPartyFromSettings(
        profile: UserProfile?,
        roomName: String = "",
        isPublic: Boolean = false
    ) {
        val active = profile ?: UserProfile(id = "guest", name = "Guest")
        watchPartySyncManager.configureRelayUrl(watchPartyRelayUrl.value)
        watchPartySyncManager.createParty(
            profile = active,
            roomName = roomName,
            isPublic = isPublic
        )
    }

    fun joinWatchPartyFromSettings(code: String, profile: UserProfile?) {
        val active = profile ?: UserProfile(id = "guest", name = "Guest")
        watchPartySyncManager.configureRelayUrl(watchPartyRelayUrl.value)
        val normalized = code.trim().uppercase()
        val matchedPublic = watchPartySyncManager.state.value.publicRooms.firstOrNull {
            it.roomCode.equals(normalized, ignoreCase = true)
        }
        watchPartySyncManager.joinParty(
            rawCode = normalized,
            profile = active,
            knownRoomName = matchedPublic?.roomName.orEmpty(),
            knownIsPublic = matchedPublic != null
        )
    }

    fun refreshPublicWatchParties() {
        watchPartySyncManager.configureRelayUrl(watchPartyRelayUrl.value)
        watchPartySyncManager.refreshPublicRooms()
    }

    fun sendWatchPartyChatFromSettings(text: String) {
        watchPartySyncManager.sendChatMessage(text)
    }

    fun leaveWatchPartyFromSettings() {
        watchPartySyncManager.leaveParty()
    }

    fun saveWatchPartyRelayUrl(url: String) {
        viewModelScope.launch {
            settingsRepository.setWatchPartyRelayUrl(url)
            watchPartySyncManager.configureRelayUrl(url)
            watchPartySyncManager.refreshPublicRooms()
        }
    }

    // ==================== 200% VOLUME BOOST, AUTO QUALITY/AUDIO & APP UI STUDIO ====================

    fun setVolumeBoosterEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updatePlayerCustomizationSettings { cur ->
                cur.copy(volumeBoosterEnabled = enabled)
            }
            notifyBanner(
                if (enabled) "Volume booster enabled (up to 200%)"
                else "Volume booster disabled (100% max)"
            )
        }
    }

    fun setSubtitlesOnByDefault(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.updatePlayerCustomizationSettings { cur ->
                cur.copy(subtitlesOnByDefault = enabled)
            }
            notifyBanner(
                if (enabled) "Subtitles will turn on automatically"
                else "Auto-subtitles turned off"
            )
        }
    }

    fun setDefaultPlaybackQuality(quality: DefaultPlaybackQuality) {
        viewModelScope.launch {
            settingsRepository.updatePlayerCustomizationSettings { cur ->
                cur.copy(defaultPlaybackQuality = quality)
            }
            notifyBanner("Default quality set to ${quality.displayName}")
        }
    }

    fun setDefaultAudioLanguage(language: PreferredAudioLanguage) {
        viewModelScope.launch {
            settingsRepository.updatePlayerCustomizationSettings { cur ->
                cur.copy(defaultAudioLanguage = language)
            }
            notifyBanner("Default audio set to ${language.displayName}")
        }
    }

    fun setFallbackAudioLanguage(language: PreferredAudioLanguage) {
        viewModelScope.launch {
            settingsRepository.updatePlayerCustomizationSettings { cur ->
                cur.copy(fallbackAudioLanguage = language)
            }
            notifyBanner("Fallback audio set to ${language.displayName}")
        }
    }

    fun saveAppUiStudioSettings(studio: AppUiStudioSettings) {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { current ->
                current.copy(studio = studio)
            }
            notifyBanner("App UI Editor Studio changes applied")
        }
    }

    fun resetAppUiStudioSettings() {
        viewModelScope.launch {
            settingsRepository.updateAppCustomizeSettings { current ->
                current.copy(studio = AppUiStudioSettings(enabled = false))
            }
            notifyBanner("App UI Studio reset to default Kizaku layout")
        }
    }
}
