// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.kestrel.domain.model.PluginInstallState
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.StreamMetadataParser
import java.util.Locale

@Composable
internal fun TvPluginsScreen(
    state: SettingsUiState,
    onBack: () -> Unit,
    onRepoInputChanged: (String) -> Unit,
    onAddRepo: () -> Unit,
    onRefreshRepo: (String) -> Unit,
    onInstallAllRepo: (String) -> Unit,
    onDeleteRepo: (String) -> Unit,
    onSearchChanged: (String) -> Unit,
    onSelectRepoFilter: (String?) -> Unit,
    onSelectFilterMode: (PluginFilterMode) -> Unit,
    onInstallOrUpdatePlugin: (PluginMetadata) -> Unit,
    onUninstallPlugin: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onOpenSettings: (PluginMetadata) -> Unit,
    onDismissBanner: () -> Unit,
    onRefreshAll: () -> Unit = { state.pluginRepos.forEach { onRefreshRepo(it.id) } },
    onUpdateAll: () -> Unit = {
        state.allNonStremioPlugins
            .filter { it.installState == PluginInstallState.UPDATE_AVAILABLE }
            .forEach(onInstallOrUpdatePlugin)
    },
    onUninstallAll: () -> Unit = {
        state.allNonStremioPlugins
            .filter {
                it.installState == PluginInstallState.INSTALLED ||
                    it.installState == PluginInstallState.UPDATE_AVAILABLE
            }
            .forEach { onUninstallPlugin(it.id) }
    }
) {
    var selectedCategoryChip by remember { mutableStateOf("All") }
    var showAddRepoDialog by remember { mutableStateOf(false) }

    val categoryChips = remember {
        listOf("All", "Providers", "Extensions", "Movie", "Series", "Anime")
    }

    val repos = state.pluginRepos
    val selectedRepoId = state.actions.selectedPluginRepoId
    val allPlugins = state.allNonStremioPlugins
    val pluginById = remember(allPlugins) { allPlugins.associateBy { it.id } }

    val repoCards = remember(
        repos,
        selectedRepoId,
        state.pluginCountByRepo,
        state.actions.refreshingRepoIds,
        state.actions.installingRepoIds
    ) {
        repos.map { repo ->
            val count = state.pluginCountByRepo[repo.id] ?: allPlugins.count { it.repoId == repo.id }
            TvShellRepoCardModel(
                id = repo.id,
                name = repo.name.ifBlank { repo.type.displayLabel() },
                subtitleUrl = repo.url,
                iconUrl = repo.iconUrl,
                itemCountLabel = "$count plugins",
                versionLabel = "v${repo.manifestVersion}.0.0",
                isRefreshing = repo.id in state.actions.refreshingRepoIds,
                isBusy = repo.id in state.actions.installingRepoIds,
                isSelected = repo.id == selectedRepoId,
                canDelete = true
            )
        }
    }

    val queryLower = state.actions.pluginSearchQuery.trim().lowercase(Locale.US)

    val filteredExplorePlugins = remember(
        allPlugins,
        selectedRepoId,
        selectedCategoryChip,
        queryLower
    ) {
        allPlugins.filter { plugin ->
            val matchesRepo = selectedRepoId == null || plugin.repoId == selectedRepoId
            val matchesQuery = queryLower.isEmpty() ||
                plugin.displayName.lowercase(Locale.US).contains(queryLower) ||
                plugin.internalName.lowercase(Locale.US).contains(queryLower) ||
                plugin.description.lowercase(Locale.US).contains(queryLower) ||
                plugin.repoType.displayLabel().lowercase(Locale.US).contains(queryLower) ||
                plugin.tvTypes.any { it.lowercase(Locale.US).contains(queryLower) }
            val matchesCategory = when (selectedCategoryChip) {
                "All" -> true
                "Providers" -> plugin.repoType in setOf(RepoType.VEGA, RepoType.ZANGETSU, RepoType.NUVIO, RepoType.SKYSTREAM)
                "Extensions" -> plugin.repoType in setOf(RepoType.CLOUDSTREAM, RepoType.HIKARI)
                "Movie" -> plugin.tvTypes.any { it.contains("movie", ignoreCase = true) }
                "Series" -> plugin.tvTypes.any { it.contains("series", ignoreCase = true) || it.contains("tv", ignoreCase = true) }
                "Anime" -> plugin.tvTypes.any { it.contains("anime", ignoreCase = true) }
                else -> true
            }
            matchesRepo && matchesQuery && matchesCategory
        }
    }

    val installedPlugins = remember(allPlugins, queryLower) {
        allPlugins.filter { plugin ->
            val installed = plugin.installState == PluginInstallState.INSTALLED ||
                plugin.installState == PluginInstallState.UPDATE_AVAILABLE
            val matchesQuery = queryLower.isEmpty() ||
                plugin.displayName.lowercase(Locale.US).contains(queryLower) ||
                plugin.internalName.lowercase(Locale.US).contains(queryLower)
            installed && matchesQuery
        }.sortedWith(compareByDescending<PluginMetadata> { it.isEnabled }.thenBy { it.displayName.lowercase(Locale.US) })
    }

    fun PluginMetadata.toShellItem(): TvShellItemModel {
        val installed = installState == PluginInstallState.INSTALLED ||
            installState == PluginInstallState.UPDATE_AVAILABLE
        val hasUpdate = installState == PluginInstallState.UPDATE_AVAILABLE
        val isBusy = installState == PluginInstallState.INSTALLING || id in state.actions.busyPluginIds
        val repoName = state.repoNameById[repoId] ?: repoType.displayLabel()
        val langTag = language.uppercase(Locale.US).ifBlank { "EN" }
        val compactTags = buildList {
            tvTypes.take(2).forEach { add(it) }
            add("v$version.0.0")
            add(langTag)
            add(repoType.displayLabel())
        }.distinct()
        val richTags = buildList {
            add(langTag)
            tvTypes.forEach { add(it) }
            add(repoType.displayLabel())
            authors.take(2).forEach { add("@$it") }
        }.distinct()
        val canOpenSettings = id in state.configurablePluginIds ||
            repoType == RepoType.CLOUDSTREAM ||
            repoType == RepoType.NUVIO ||
            repoType == RepoType.STREMIO

        return TvShellItemModel(
            id = id,
            repoId = repoId,
            title = displayName.ifBlank { internalName },
            subtitle = description.ifBlank { "${repoType.displayLabel()} provider ($internalName)" },
            description = description.ifBlank {
                "$displayName brings movies, TV series, and streaming links from $repoName directly into Kizaku TV."
            },
            iconUrl = iconUrl,
            tags = compactTags,
            detailTags = richTags,
            typeLabel = tvTypes.firstOrNull()?.takeIf { it.isNotBlank() } ?: repoType.displayLabel(),
            versionLabel = "v$version.0.0",
            installedOnLabel = if (isEnabled) "Active" else "Disabled",
            sizeLabel = fileSizeBytes?.takeIf { it > 0L }?.let { StreamMetadataParser.formatBytes(it) } ?: langTag,
            repositoryName = repoName,
            packageId = internalName.ifBlank { id },
            isInstalled = installed,
            isEnabled = isEnabled,
            hasUpdate = hasUpdate,
            isBusy = isBusy,
            isLoadingSettings = id in state.actions.loadingSettingsPluginIds,
            supportsSettings = canOpenSettings,
            supportsToggleEnabled = true,
            supportsUninstall = true,
            openButtonLabel = if (canOpenSettings) "Settings" else "Open"
        )
    }

    val exploreModels = remember(
        filteredExplorePlugins,
        state.actions.busyPluginIds,
        state.actions.loadingSettingsPluginIds,
        state.configurablePluginIds,
        state.repoNameById
    ) {
        filteredExplorePlugins.map { it.toShellItem() }
    }

    val installedModels = remember(
        installedPlugins,
        state.actions.busyPluginIds,
        state.actions.loadingSettingsPluginIds,
        state.configurablePluginIds,
        state.repoNameById
    ) {
        installedPlugins.map { it.toShellItem() }
    }

    TvRepositoryPluginsShell(
        title = "Plugin Download",
        exploreSubtitle = "Explore & install repositories and plugins",
        installedSubtitle = "Manage your installed plugins & provider settings",
        headerIcon = Icons.Outlined.Extension,
        reposTabLabel = "Repositories",
        installedTabLabel = "Plugins",
        itemsHeadingLabel = "Plugins",
        installedHeadingLabel = "Installed Plugins",
        addRepoButtonLabel = "Add Repository",
        searchPlaceholder = "Search plugins...",
        repos = repoCards,
        exploreItems = exploreModels,
        installedItems = installedModels,
        filterChips = categoryChips,
        selectedFilterChip = selectedCategoryChip,
        searchQuery = state.actions.pluginSearchQuery,
        isRefreshingAll = state.actions.isRefreshingAllRepos || state.actions.refreshingRepoIds.isNotEmpty(),
        bannerMessage = state.actions.bannerMessage,
        bannerIsError = state.actions.bannerIsError,
        initialTab = TvRepoShellTab.REPOSITORIES,
        onBack = onBack,
        onDismissBanner = onDismissBanner,
        onSearchChanged = onSearchChanged,
        onSelectFilterChip = { chip ->
            selectedCategoryChip = chip
            onSelectFilterMode(PluginFilterMode.ALL)
        },
        onSelectRepo = onSelectRepoFilter,
        onRefreshAll = onRefreshAll,
        onUpdateAll = onUpdateAll,
        onUninstallAll = onUninstallAll,
        onOpenAddRepoDialog = { showAddRepoDialog = true },
        onRefreshRepo = onRefreshRepo,
        onInstallAllInRepo = onInstallAllRepo,
        onDeleteRepo = onDeleteRepo,
        onInstallOrUpdateItem = { item ->
            pluginById[item.id]?.let(onInstallOrUpdatePlugin)
        },
        onOpenItemSettings = { item ->
            pluginById[item.id]?.let(onOpenSettings)
        },
        onToggleItemEnabled = { item ->
            onToggleEnabled(item.id, !item.isEnabled)
        },
        onCheckItemUpdate = { item ->
            val plugin = pluginById[item.id]
            if (plugin != null) {
                if (plugin.installState == PluginInstallState.UPDATE_AVAILABLE) {
                    onInstallOrUpdatePlugin(plugin)
                } else {
                    onRefreshRepo(plugin.repoId)
                }
            }
        },
        onUninstallItem = { item ->
            onUninstallPlugin(item.id)
        }
    )

    if (showAddRepoDialog) {
        TvShellAddUrlDialog(
            title = "Add Repository",
            subtitle = "Enter a CloudStream, Echo, Seanime, Nuvio, Vega, Zangetsu, SkyStream, or Hikari repository URL or shortcode.",
            placeholder = "https://raw.githubusercontent.com/.../repo.json",
            value = state.actions.pluginRepoInput,
            confirmLabel = "Add Repository",
            isBusy = state.actions.isAddingPluginRepo,
            onValueChange = onRepoInputChanged,
            onConfirm = {
                onAddRepo()
                showAddRepoDialog = false
            },
            onDismiss = { showAddRepoDialog = false }
        )
    }
}

private fun RepoType.displayLabel(): String = when (this) {
    RepoType.CLOUDSTREAM -> "CloudStream"
    RepoType.NUVIO -> "Nuvio"
    RepoType.STREMIO -> "Stremio"
    RepoType.VEGA -> "Vega"
    RepoType.ZANGETSU -> "Zangetsu"
    RepoType.SKYSTREAM -> "SkyStream"
    RepoType.HIKARI -> "Hikari"
    RepoType.ANYMEX -> "AnymeX"
    RepoType.ECHO -> "Echo"
    RepoType.SEANIME -> "Seanime"
    RepoType.LEGADO -> "Legado"
    RepoType.HOME_SERVER -> "Home Server"
}
