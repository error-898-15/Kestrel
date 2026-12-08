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
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var selectedRepoId by remember { mutableStateOf<String?>(null) }

    val addons = state.stremioAddons
    val addonById = remember(addons) { addons.associateBy { it.id } }

    val repos = remember(addons, state.actions.refreshingRepoIds) {
        addons.map { addon ->
            UnifiedRepoCardItem(
                id = addon.repoId,
                name = addon.displayName,
                url = addon.packageUrl,
                countLabel = "${addon.tvTypes.size.coerceAtLeast(1)} catalogs",
                versionLabel = if (addon.versionName.isNotBlank()) "v${addon.versionName}" else "v1.0.0",
                iconUrl = addon.iconUrl,
                isRefreshing = addon.repoId in state.actions.refreshingRepoIds,
                canInstallAll = false,
                canDelete = true
            )
        }
    }

    val catalogItems = remember(addons, state.actions.busyPluginIds, state.actions.loadingSettingsPluginIds) {
        addons.map { addon ->
            val types = addon.tvTypes.ifEmpty { listOf("Movies", "Series") }
            UnifiedCatalogCardItem(
                id = addon.id,
                title = addon.displayName,
                subtitle = addon.description.ifBlank { "Stremio add-on • ${types.joinToString(", ")}" },
                description = addon.description.ifBlank { "Stremio manifest add-on streaming ${types.joinToString(", ")}." },
                typeLabel = types.firstOrNull()?.replaceFirstChar { it.uppercase(Locale.US) } ?: "Addon",
                versionLabel = if (addon.versionName.isNotBlank()) "v${addon.versionName}" else "v1.0.0",
                installedOnLabel = "Stremio",
                sizeLabel = if (addon.fileSizeBytes > 0) "${(addon.fileSizeBytes / 1024).coerceAtLeast(1)} KB" else "Manifest",
                repoName = addon.displayName,
                packageName = addon.id,
                iconUrl = addon.iconUrl,
                badges = (listOf("Stremio") + types.take(3)).distinct(),
                categoryTags = types.map { it.replaceFirstChar { c -> c.uppercase(Locale.US) } },
                isInstalled = true,
                isEnabled = addon.isEnabled,
                hasUpdate = addon.installState == PluginInstallState.UPDATE_AVAILABLE,
                isBusy = addon.id in state.actions.busyPluginIds || addon.id in state.actions.loadingSettingsPluginIds,
                isConfigurable = true,
                canDisable = true,
                canDelete = true
            )
        }
    }

    val categories = remember(catalogItems) {
        listOf("All") + catalogItems.flatMap { it.categoryTags }.distinct().take(8)
    }

    UnifiedRepoPluginsScaffold(
        pageTitle = "Add-ons",
        exploreSubtitle = "Explore & install Stremio manifest add-ons",
        manageSubtitle = "Manage your installed Stremio add-ons & settings",
        repositoriesTabLabel = "Repositories",
        itemsTabLabel = "Installed",
        installedSectionTitle = "Installed Add-ons",
        rightSectionTitle = "Add-ons",
        headerIcon = Icons.Outlined.Extension,
        isTvLayout = true,
        initialTab = UnifiedRepoTab.INSTALLED,
        repositories = repos,
        catalogItems = catalogItems,
        categories = categories,
        selectedCategory = selectedCategory,
        onSelectCategory = { selectedCategory = it },
        searchQuery = searchQuery,
        onSearchQueryChange = { searchQuery = it },
        selectedRepoId = selectedRepoId,
        onSelectRepoFilter = { selectedRepoId = it },
        bannerMessage = state.actions.bannerMessage,
        bannerIsError = state.actions.bannerIsError,
        onDismissBanner = onDismissBanner,
        addRepoTitle = "Install Stremio Add-on",
        addRepoPlaceholder = "https://.../manifest.json",
        addRepoInput = state.actions.addonInput,
        isAddingRepo = state.actions.isAddingAddon,
        onAddRepoInputChange = onInputChanged,
        onSubmitAddRepo = onInstallAddon,
        onRefreshAll = { addons.firstOrNull()?.repoId?.let(onRefreshAddon) },
        onUpdateAll = { addons.forEach { onRefreshAddon(it.repoId) } },
        updateAllLabel = "Sync All",
        onUninstallAll = { addons.forEach { onDeleteAddon(it.repoId) } },
        uninstallAllLabel = "Remove All",
        onRefreshRepo = onRefreshAddon,
        onInstallAllInRepo = onRefreshAddon,
        onDeleteRepo = onDeleteAddon,
        onInstallOrUpdateItem = { item -> addonById[item.id]?.repoId?.let(onRefreshAddon) },
        onUninstallItem = { item -> addonById[item.id]?.repoId?.let(onDeleteAddon) },
        onToggleEnabledItem = { item, enabled -> onToggleEnabled(item.id, enabled) },
        onOpenSettingsItem = { item -> addonById[item.id]?.let(onOpenSettings) },
        onCheckUpdatesOrTestItem = { item -> addonById[item.id]?.repoId?.let(onRefreshAddon) },
        checkUpdateLabel = "Sync Manifest",
        onBack = onBack
    )
}
