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
    onDismissBanner: () -> Unit
) {
    var selectedCategory by remember { mutableStateOf("All") }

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
        pageTitle = "Plugins",
        exploreSubtitle = "Explore & install repositories and plugins",
        manageSubtitle = "Manage your installed plugins & provider settings",
        repositoriesTabLabel = "Repositories",
        itemsTabLabel = "Plugins",
        installedSectionTitle = "Installed Plugins",
        rightSectionTitle = "Plugins",
        headerIcon = Icons.Outlined.Extension,
        isTvLayout = true,
        initialTab = if (state.actions.pluginFilterMode == PluginFilterMode.INSTALLED) UnifiedRepoTab.INSTALLED else UnifiedRepoTab.REPOSITORIES,
        repositories = repos,
        catalogItems = catalogItems,
        categories = categories,
        selectedCategory = selectedCategory,
        onSelectCategory = { selectedCategory = it },
        searchQuery = state.actions.pluginSearchQuery,
        onSearchQueryChange = onSearchChanged,
        selectedRepoId = state.actions.selectedPluginRepoId,
        onSelectRepoFilter = onSelectRepoFilter,
        bannerMessage = state.actions.bannerMessage,
        bannerIsError = state.actions.bannerIsError,
        onDismissBanner = onDismissBanner,
        addRepoTitle = "Add Repository",
        addRepoPlaceholder = "https://.../repo.json",
        addRepoInput = state.actions.pluginRepoInput,
        isAddingRepo = state.actions.isAddingPluginRepo,
        onAddRepoInputChange = onRepoInputChanged,
        onSubmitAddRepo = onAddRepo,
        onRefreshAll = { state.pluginRepos.forEach { onRefreshRepo(it.id) } },
        onUpdateAll = {
            plugins.filter { it.installState == PluginInstallState.UPDATE_AVAILABLE }.forEach(onInstallOrUpdatePlugin)
        },
        updateAllLabel = "Update All",
        onUninstallAll = {
            plugins.filter { it.installState == PluginInstallState.INSTALLED || it.installState == PluginInstallState.UPDATE_AVAILABLE }
                .forEach { onUninstallPlugin(it.id) }
        },
        uninstallAllLabel = "Uninstall All",
        onRefreshRepo = onRefreshRepo,
        onInstallAllInRepo = onInstallAllRepo,
        onDeleteRepo = onDeleteRepo,
        onInstallOrUpdateItem = { item -> pluginById[item.id]?.let(onInstallOrUpdatePlugin) },
        onUninstallItem = { item -> onUninstallPlugin(item.id) },
        onToggleEnabledItem = { item, enabled -> onToggleEnabled(item.id, enabled) },
        onOpenSettingsItem = { item -> pluginById[item.id]?.let(onOpenSettings) },
        onCheckUpdatesOrTestItem = { item -> pluginById[item.id]?.let(onInstallOrUpdatePlugin) },
        checkUpdateLabel = "Check Updates",
        onBack = onBack
    )
}
