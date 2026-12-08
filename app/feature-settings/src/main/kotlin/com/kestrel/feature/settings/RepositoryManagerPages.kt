// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.LocalKestrelColors
import com.kestrel.domain.model.PluginInstallState
import com.kestrel.domain.model.PluginMetadata
import java.util.Locale

@Composable
internal fun RepoThemeScopeHost(
    content: @Composable (headerTextColor: Color, headerSubtextColor: Color) -> Unit
) {
    val outer = KestrelTheme.colors
    val useWhiteCardsOnDark = outer.useWhiteRepoCards && !outer.isLightTheme
    val scopedColors = outer.forRepoCardScope()
    val backdrop = if (useWhiteCardsOnDark) Color(0xFF07050E) else outer.canvas
    val headerPrimary = if (useWhiteCardsOnDark) Color.White else scopedColors.textPrimary
    val headerSecondary = if (useWhiteCardsOnDark) Color(0xFFC2BDD6) else scopedColors.textSecondary
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backdrop)
    ) {
        CompositionLocalProvider(LocalKestrelColors provides scopedColors) {
            content(headerPrimary, headerSecondary)
        }
    }
}

@Composable
internal fun RepoInstallsPage(
    state: SettingsUiState,
    onBack: () -> Unit,
    onOpenPluginDownload: () -> Unit,
    onOpenRepoDetail: (String) -> Unit,
    onRepoInputChanged: (String) -> Unit,
    onAddRepo: () -> Unit,
    onRefreshAll: () -> Unit,
    onUpdateAll: () -> Unit,
    onUninstallAll: () -> Unit,
    onRefreshRepo: (String) -> Unit,
    onInstallAllInRepo: (String) -> Unit,
    onDeleteRepo: (String) -> Unit,
    onInstallOrUpdatePlugin: (PluginMetadata) -> Unit,
    onUninstallPlugin: (String) -> Unit,
    onTogglePluginEnabled: (String, Boolean) -> Unit,
    onOpenPluginSettings: (PluginMetadata) -> Unit,
    onDismissBanner: () -> Unit
) {
    UnifiedPluginManagerPage(
        state = state,
        initialTab = UnifiedRepoTab.INSTALLED,
        initialRepoId = state.actions.selectedPluginRepoId,
        onBack = onBack,
        onRepoInputChanged = onRepoInputChanged,
        onAddRepo = onAddRepo,
        onRefreshAll = onRefreshAll,
        onUpdateAll = onUpdateAll,
        onUninstallAll = onUninstallAll,
        onRefreshRepo = onRefreshRepo,
        onInstallAllInRepo = onInstallAllInRepo,
        onDeleteRepo = onDeleteRepo,
        onInstallOrUpdatePlugin = onInstallOrUpdatePlugin,
        onUninstallPlugin = onUninstallPlugin,
        onTogglePluginEnabled = onTogglePluginEnabled,
        onOpenPluginSettings = onOpenPluginSettings,
        onDismissBanner = onDismissBanner
    )
}

@Composable
internal fun RepoDetailPage(
    state: SettingsUiState,
    repo: com.kestrel.domain.model.RepoConfig,
    onBack: () -> Unit,
    onRefreshRepo: () -> Unit,
    onInstallAll: () -> Unit,
    onInstallOrUpdatePlugin: (PluginMetadata) -> Unit,
    onUninstallPlugin: (String) -> Unit,
    onOpenPluginSettings: (PluginMetadata) -> Unit,
    onDismissBanner: () -> Unit
) {
    UnifiedPluginManagerPage(
        state = state,
        initialTab = UnifiedRepoTab.REPOSITORIES,
        initialRepoId = repo.id,
        onBack = onBack,
        onRepoInputChanged = {},
        onAddRepo = {},
        onRefreshAll = onRefreshRepo,
        onUpdateAll = onInstallAll,
        onUninstallAll = {},
        onRefreshRepo = { onRefreshRepo() },
        onInstallAllInRepo = { onInstallAll() },
        onDeleteRepo = {},
        onInstallOrUpdatePlugin = onInstallOrUpdatePlugin,
        onUninstallPlugin = onUninstallPlugin,
        onTogglePluginEnabled = { _, _ -> },
        onOpenPluginSettings = onOpenPluginSettings,
        onDismissBanner = onDismissBanner
    )
}

@Composable
internal fun PluginDownloadPage(
    state: SettingsUiState,
    onBack: () -> Unit,
    onSearchChanged: (String) -> Unit,
    onSelectCategory: (String?) -> Unit,
    onSelectLanguage: (String?) -> Unit,
    onSelectRepoFilter: (String?) -> Unit,
    onInstallOrUpdatePlugin: (PluginMetadata) -> Unit,
    onUninstallPlugin: (String) -> Unit,
    onOpenPluginSettings: (PluginMetadata) -> Unit,
    onDismissBanner: () -> Unit
) {
    UnifiedPluginManagerPage(
        state = state,
        initialTab = UnifiedRepoTab.REPOSITORIES,
        initialRepoId = state.actions.selectedPluginRepoId,
        onBack = onBack,
        onRepoInputChanged = {},
        onAddRepo = {},
        onRefreshAll = {},
        onUpdateAll = {},
        onUninstallAll = {},
        onRefreshRepo = {},
        onInstallAllInRepo = {},
        onDeleteRepo = {},
        onInstallOrUpdatePlugin = onInstallOrUpdatePlugin,
        onUninstallPlugin = onUninstallPlugin,
        onTogglePluginEnabled = { _, _ -> },
        onOpenPluginSettings = onOpenPluginSettings,
        onDismissBanner = onDismissBanner,
        externalSearchQuery = state.actions.pluginSearchQuery,
        onExternalSearchChange = onSearchChanged,
        externalSelectedRepoId = state.actions.selectedPluginRepoId,
        onExternalSelectRepo = onSelectRepoFilter
    )
}

@Composable
internal fun UnifiedPluginManagerPage(
    state: SettingsUiState,
    initialTab: UnifiedRepoTab,
    initialRepoId: String?,
    onBack: () -> Unit,
    onRepoInputChanged: (String) -> Unit,
    onAddRepo: () -> Unit,
    onRefreshAll: () -> Unit,
    onUpdateAll: () -> Unit,
    onUninstallAll: () -> Unit,
    onRefreshRepo: (String) -> Unit,
    onInstallAllInRepo: (String) -> Unit,
    onDeleteRepo: (String) -> Unit,
    onInstallOrUpdatePlugin: (PluginMetadata) -> Unit,
    onUninstallPlugin: (String) -> Unit,
    onTogglePluginEnabled: (String, Boolean) -> Unit,
    onOpenPluginSettings: (PluginMetadata) -> Unit,
    onDismissBanner: () -> Unit,
    externalSearchQuery: String? = null,
    onExternalSearchChange: ((String) -> Unit)? = null,
    externalSelectedRepoId: String? = null,
    onExternalSelectRepo: ((String?) -> Unit)? = null
) {
    var localSearch by remember { mutableStateOf("") }
    var localRepoFilter by remember(initialRepoId) { mutableStateOf(initialRepoId) }
    var selectedCategory by remember { mutableStateOf("All") }

    val searchQuery = externalSearchQuery ?: localSearch
    val selectedRepoId = externalSelectedRepoId ?: localRepoFilter

    val plugins = state.allNonStremioPlugins
    val pluginById = remember(plugins) { plugins.associateBy { it.id } }

    val repos = remember(state.pluginRepos, state.pluginCountByRepo, state.actions.refreshingRepoIds, state.actions.installingAllRepoIds) {
        state.pluginRepos.map { repo ->
            val count = state.pluginCountByRepo[repo.id] ?: 0
            UnifiedRepoCardItem(
                id = repo.id,
                name = repo.name,
                url = repo.url,
                countLabel = "$count plugins",
                versionLabel = repo.type.name.lowercase(Locale.US).replaceFirstChar { it.uppercase(Locale.US) },
                iconUrl = null,
                isRefreshing = repo.id in state.actions.refreshingRepoIds,
                isInstallingAll = repo.id in state.actions.installingAllRepoIds,
                canInstallAll = true,
                canDelete = true
            )
        }
    }

    val catalogItems = remember(
        plugins,
        state.repoNameById,
        state.actions.busyPluginIds,
        state.actions.loadingSettingsPluginIds
    ) {
        plugins.map { p ->
            val isInst = p.installState == PluginInstallState.INSTALLED || p.installState == PluginInstallState.UPDATE_AVAILABLE
            val repoName = state.repoNameById[p.repoId] ?: p.repoType.name
            val types = p.tvTypes.ifEmpty { listOf("Movie", "Series") }
            val badges = buildList {
                if (p.language.isNotBlank()) add(p.language.uppercase(Locale.US))
                if (p.versionName.isNotBlank()) add("v${p.versionName}")
                add(p.repoType.name.lowercase(Locale.US).replaceFirstChar { it.uppercase(Locale.US) })
                addAll(types.take(2))
            }.distinct()
            val catTags = buildList {
                add("Providers")
                if (p.repoType.name in setOf("CLOUDSTREAM", "HIKARI")) add("Extensions")
                types.forEach { t ->
                    when {
                        t.contains("movie", true) -> add("Movie")
                        t.contains("series", true) || t.contains("tv", true) -> add("Series")
                        t.contains("anime", true) -> add("Anime")
                        else -> add(t.replaceFirstChar { it.uppercase(Locale.US) })
                    }
                }
            }.distinct()
            UnifiedCatalogCardItem(
                id = p.id,
                title = p.displayName,
                subtitle = "$repoName • ${types.joinToString(", ")}",
                description = p.description.ifBlank { "${p.displayName} provider from $repoName supporting ${types.joinToString(", ")}." },
                typeLabel = types.firstOrNull()?.replaceFirstChar { it.uppercase(Locale.US) } ?: "Provider",
                versionLabel = if (p.versionName.isNotBlank()) "v${p.versionName}" else "v1.0.0",
                installedOnLabel = if (isInst) "Installed" else "Available",
                sizeLabel = if (p.fileSizeBytes > 0) "${(p.fileSizeBytes / 1024).coerceAtLeast(1)} KB" else "Compact",
                repoName = repoName,
                packageName = p.id,
                iconUrl = p.iconUrl,
                badges = badges,
                categoryTags = catTags,
                isInstalled = isInst,
                isEnabled = p.isEnabled,
                hasUpdate = p.installState == PluginInstallState.UPDATE_AVAILABLE,
                isBusy = p.id in state.actions.busyPluginIds || p.installState == PluginInstallState.INSTALLING || p.id in state.actions.loadingSettingsPluginIds,
                isConfigurable = isInst,
                canDisable = isInst,
                canDelete = isInst
            )
        }
    }

    val categories = remember(catalogItems) {
        val base = listOf("All", "Providers", "Extensions", "Movie", "Series", "Anime")
        val extras = catalogItems.flatMap { it.categoryTags }.distinct().filterNot { it in base }
        (base + extras).take(10)
    }

    UnifiedRepoPluginsScaffold(
        pageTitle = "Plugin Download",
        exploreSubtitle = "Explore & install repositories and plugins",
        manageSubtitle = "Manage your installed plugins & provider settings",
        repositoriesTabLabel = "Repositories",
        itemsTabLabel = "Plugins",
        installedSectionTitle = "Installed Plugins",
        rightSectionTitle = "Plugins",
        headerIcon = Icons.Outlined.Extension,
        isTvLayout = false,
        initialTab = initialTab,
        repositories = repos,
        catalogItems = catalogItems,
        categories = categories,
        selectedCategory = selectedCategory,
        onSelectCategory = { selectedCategory = it },
        searchQuery = searchQuery,
        onSearchQueryChange = { q -> onExternalSearchChange?.invoke(q) ?: run { localSearch = q } },
        selectedRepoId = selectedRepoId,
        onSelectRepoFilter = { rid -> onExternalSelectRepo?.invoke(rid) ?: run { localRepoFilter = rid } },
        bannerMessage = state.actions.bannerMessage,
        bannerIsError = state.actions.bannerIsError,
        onDismissBanner = onDismissBanner,
        addRepoTitle = "Add Repository",
        addRepoPlaceholder = "https://.../repo.json",
        addRepoInput = state.actions.pluginRepoInput,
        isAddingRepo = state.actions.isAddingPluginRepo,
        onAddRepoInputChange = onRepoInputChanged,
        onSubmitAddRepo = onAddRepo,
        onRefreshAll = onRefreshAll,
        onUpdateAll = onUpdateAll,
        updateAllLabel = "Update All",
        onUninstallAll = onUninstallAll,
        uninstallAllLabel = "Uninstall All",
        onRefreshRepo = onRefreshRepo,
        onInstallAllInRepo = onInstallAllInRepo,
        onDeleteRepo = onDeleteRepo,
        onInstallOrUpdateItem = { item -> pluginById[item.id]?.let(onInstallOrUpdatePlugin) },
        onUninstallItem = { item -> onUninstallPlugin(item.id) },
        onToggleEnabledItem = { item, enabled -> onTogglePluginEnabled(item.id, enabled) },
        onOpenSettingsItem = { item -> pluginById[item.id]?.let(onOpenPluginSettings) },
        onCheckUpdatesOrTestItem = { item -> pluginById[item.id]?.let(onInstallOrUpdatePlugin) },
        checkUpdateLabel = "Check Updates",
        onBack = onBack
    )
}
