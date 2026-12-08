// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.kestrel.domain.model.PluginMetadata
import java.util.Locale

@Composable
internal fun TvAddonsScreen(
    state: SettingsUiState,
    onBack: () -> Unit,
    onInputChanged: (String) -> Unit,
    onInstallAddon: () -> Unit,
    onRefreshAddon: (String) -> Unit,
    onOpenSettings: (PluginMetadata) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onDeleteAddon: (String) -> Unit,
    onDismissBanner: () -> Unit
) {
    val addons = state.stremioAddons
    val addonRepos = state.stremioRepos
    var selectedRepoId by remember { mutableStateOf<String?>(null) }
    var selectedFilterChip by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    val filterChips = remember { listOf("All", "Active", "Disabled", "Movie", "Series", "Catalogs") }
    val addonById = remember(addons) { addons.associateBy { it.id } }

    val repoCards = remember(addonRepos, addons, selectedRepoId, state.actions.refreshingRepoIds) {
        if (addonRepos.isNotEmpty()) {
            addonRepos.map { repo ->
                val count = addons.count { it.repoId == repo.id }.coerceAtLeast(1)
                TvShellRepoCardModel(
                    id = repo.id,
                    name = repo.name.ifBlank { "Stremio Add-on" },
                    subtitleUrl = repo.url,
                    iconUrl = repo.iconUrl,
                    itemCountLabel = "$count add-on",
                    versionLabel = "v${repo.manifestVersion}.0.0",
                    isRefreshing = repo.id in state.actions.refreshingRepoIds,
                    isSelected = repo.id == selectedRepoId,
                    canDelete = true
                )
            }
        } else {
            addons.map { addon ->
                TvShellRepoCardModel(
                    id = addon.repoId,
                    name = addon.displayName.ifBlank { addon.internalName },
                    subtitleUrl = addon.repositoryUrl ?: addon.downloadUrl,
                    iconUrl = addon.iconUrl,
                    itemCountLabel = "1 add-on",
                    versionLabel = "v${addon.version}.0.0",
                    isRefreshing = addon.repoId in state.actions.refreshingRepoIds,
                    isSelected = addon.repoId == selectedRepoId,
                    canDelete = true
                )
            }
        }
    }

    val queryLower = searchQuery.trim().lowercase(Locale.US)
    val filteredAddons = remember(addons, selectedRepoId, selectedFilterChip, queryLower) {
        addons.filter { addon ->
            val matchesRepo = selectedRepoId == null || addon.repoId == selectedRepoId
            val matchesChip = when (selectedFilterChip) {
                "All" -> true
                "Active" -> addon.isEnabled
                "Disabled" -> !addon.isEnabled
                "Movie" -> addon.tvTypes.any { it.contains("movie", ignoreCase = true) }
                "Series" -> addon.tvTypes.any { it.contains("series", ignoreCase = true) || it.contains("tv", ignoreCase = true) }
                "Catalogs" -> addon.tvTypes.isNotEmpty()
                else -> true
            }
            val matchesQuery = queryLower.isEmpty() ||
                addon.displayName.lowercase(Locale.US).contains(queryLower) ||
                addon.internalName.lowercase(Locale.US).contains(queryLower) ||
                addon.description.lowercase(Locale.US).contains(queryLower)
            matchesRepo && matchesChip && matchesQuery
        }
    }

    fun PluginMetadata.toShellItem(): TvShellItemModel {
        val repoName = state.repoNameById[repoId] ?: "Stremio Manifest"
        val langTag = language.uppercase(Locale.US).ifBlank { "EN" }
        val tags = buildList {
            add("Stremio")
            add("v$version.0.0")
            add(langTag)
            tvTypes.take(2).forEach { add(it) }
        }.distinct()
        return TvShellItemModel(
            id = id,
            repoId = repoId,
            title = displayName.ifBlank { internalName },
            subtitle = description.ifBlank { repositoryUrl ?: downloadUrl },
            description = description.ifBlank {
                "$displayName Stremio add-on providing catalogs, metadata, and stream providers inside Kestrel TV."
            },
            iconUrl = iconUrl,
            tags = tags,
            detailTags = (tags + tvTypes).distinct(),
            typeLabel = "Stremio Add-on",
            versionLabel = "v$version.0.0",
            installedOnLabel = if (isEnabled) "Active" else "Disabled",
            sizeLabel = langTag,
            repositoryName = repoName,
            packageId = internalName.ifBlank { id },
            isInstalled = true,
            isEnabled = isEnabled,
            hasUpdate = false,
            isBusy = repoId in state.actions.refreshingRepoIds || id in state.actions.busyPluginIds,
            isLoadingSettings = id in state.actions.loadingSettingsPluginIds,
            supportsSettings = true,
            supportsToggleEnabled = true,
            supportsUninstall = true,
            openButtonLabel = "Settings"
        )
    }

    val exploreItems = remember(filteredAddons, state.actions.refreshingRepoIds, state.actions.loadingSettingsPluginIds) {
        filteredAddons.map { it.toShellItem() }
    }
    val installedItems = remember(addons, queryLower, state.actions.refreshingRepoIds, state.actions.loadingSettingsPluginIds) {
        addons.filter { addon ->
            queryLower.isEmpty() ||
                addon.displayName.lowercase(Locale.US).contains(queryLower) ||
                addon.internalName.lowercase(Locale.US).contains(queryLower)
        }.map { it.toShellItem() }
    }

    TvRepositoryPluginsShell(
        title = "Add-ons",
        exploreSubtitle = "Explore & install Stremio add-on manifests",
        installedSubtitle = "Manage your installed Stremio add-ons & settings",
        headerIcon = Icons.Outlined.Widgets,
        reposTabLabel = "Manifests",
        installedTabLabel = "Add-ons",
        itemsHeadingLabel = "Add-ons",
        installedHeadingLabel = "Installed Add-ons",
        addRepoButtonLabel = "Add Stremio Add-on",
        searchPlaceholder = "Search add-ons...",
        repos = repoCards,
        exploreItems = exploreItems,
        installedItems = installedItems,
        filterChips = filterChips,
        selectedFilterChip = selectedFilterChip,
        searchQuery = searchQuery,
        isRefreshingAll = addons.any { it.repoId in state.actions.refreshingRepoIds },
        bannerMessage = state.actions.bannerMessage,
        bannerIsError = state.actions.bannerIsError,
        initialTab = TvRepoShellTab.REPOSITORIES,
        onBack = onBack,
        onDismissBanner = onDismissBanner,
        onSearchChanged = { searchQuery = it },
        onSelectFilterChip = { selectedFilterChip = it },
        onSelectRepo = { selectedRepoId = it },
        onRefreshAll = {
            addons.map { it.repoId }.distinct().forEach(onRefreshAddon)
        },
        onUpdateAll = {
            addons.map { it.repoId }.distinct().forEach(onRefreshAddon)
        },
        onUninstallAll = {
            addons.map { it.repoId }.distinct().forEach(onDeleteAddon)
        },
        onOpenAddRepoDialog = { showAddDialog = true },
        onRefreshRepo = onRefreshAddon,
        onInstallAllInRepo = onRefreshAddon,
        onDeleteRepo = onDeleteAddon,
        onInstallOrUpdateItem = { item ->
            onRefreshAddon(item.repoId)
        },
        onOpenItemSettings = { item ->
            addonById[item.id]?.let(onOpenSettings)
        },
        onToggleItemEnabled = { item ->
            onToggleEnabled(item.id, !item.isEnabled)
        },
        onCheckItemUpdate = { item ->
            onRefreshAddon(item.repoId)
        },
        onUninstallItem = { item ->
            onDeleteAddon(item.repoId)
        }
    )

    if (showAddDialog) {
        TvShellAddUrlDialog(
            title = "Add Stremio Add-on",
            subtitle = "Paste a Stremio manifest.json URL (e.g. Torrentio, MediaFusion, Cinemeta, Comet).",
            placeholder = "https://.../manifest.json",
            value = state.actions.addonInput,
            confirmLabel = "Install Add-on",
            isBusy = state.actions.isAddingAddon,
            onValueChange = onInputChanged,
            onConfirm = {
                onInstallAddon()
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false }
        )
    }
}
