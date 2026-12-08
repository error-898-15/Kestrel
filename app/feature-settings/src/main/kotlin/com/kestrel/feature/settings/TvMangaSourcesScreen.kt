// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.kestrel.domain.model.MangaExtensionInstallState
import com.kestrel.domain.model.MangaExtensionMetadata
import java.util.Locale

@Composable
internal fun TvMangaSourcesScreen(
    state: MangaSourceUiState,
    onBack: () -> Unit,
    onRepoInputChanged: (String) -> Unit,
    onAddRepo: () -> Unit,
    onRefreshRepo: (String) -> Unit,
    onDeleteRepo: (String) -> Unit,
    onRestoreDefaults: () -> Unit,
    onSearchChanged: (String) -> Unit,
    onTestAll: (String) -> Unit,
    onInstallAll: (String) -> Unit,
    onTest: (String) -> Unit,
    onInstall: (MangaExtensionMetadata) -> Unit,
    onUninstall: (String) -> Unit,
    onDismissBanner: () -> Unit
) {
    var selectedCategory by remember { mutableStateOf("All") }
    var selectedRepoId by remember { mutableStateOf(state.selectedRepoId) }

    val extById = remember(state.extensions) { state.extensions.associateBy { it.id } }
    val repoNameById = remember(state.repos) { state.repos.associate { it.id to it.name } }
    val countByRepo = remember(state.extensions) { state.extensions.groupingBy { it.repoId }.eachCount() }

    val repos = remember(state.repos, countByRepo, state.refreshingRepoIds, state.installingAllRepoIds) {
        state.repos.map { repo ->
            val cnt = countByRepo[repo.id] ?: 0
            UnifiedRepoCardItem(
                id = repo.id,
                name = repo.name,
                url = repo.url,
                countLabel = "$cnt sources",
                versionLabel = repo.format.name.lowercase(Locale.US).replaceFirstChar { it.uppercase(Locale.US) },
                iconUrl = null,
                isRefreshing = repo.id in state.refreshingRepoIds,
                isInstallingAll = repo.id in state.installingAllRepoIds,
                canInstallAll = true,
                canDelete = true
            )
        }
    }

    val catalogItems = remember(state.extensions, repoNameById, state.busyIds, state.testingIds, state.testResults) {
        state.extensions.map { ext ->
            val isInst = ext.installState == MangaExtensionInstallState.INSTALLED
            val repoName = repoNameById[ext.repoId] ?: "Repository"
            val testNote = state.testResults[ext.id]?.summary
            val langTag = ext.lang.uppercase(Locale.US).ifBlank { "ALL" }
            val kindTag = if (ext.format.name.contains("LN", true) || ext.format.name.contains("NOVEL", true)) "Novels" else "Manga"
            UnifiedCatalogCardItem(
                id = ext.id,
                title = ext.name,
                subtitle = "$repoName • $langTag • ${ext.sources.size.coerceAtLeast(1)} source(s)",
                description = testNote ?: "${ext.name} (${ext.packageName}) for $kindTag reading inside Kestrel.",
                typeLabel = kindTag,
                versionLabel = if (ext.versionName.isNotBlank()) "v${ext.versionName}" else "v1.0.0",
                installedOnLabel = if (isInst) "Installed" else "Available",
                sizeLabel = "${ext.sources.size.coerceAtLeast(1)} src",
                repoName = repoName,
                packageName = ext.packageName,
                iconUrl = ext.iconUrl,
                badges = listOf(langTag, kindTag, ext.format.name).distinct(),
                categoryTags = listOf(kindTag, langTag, "All Sources").distinct(),
                isInstalled = isInst,
                isEnabled = isInst,
                hasUpdate = ext.hasUpdate,
                isBusy = ext.id in state.busyIds || ext.id in state.testingIds || ext.installState == MangaExtensionInstallState.INSTALLING,
                isConfigurable = false,
                canDisable = false,
                canDelete = isInst
            )
        }
    }

    val categories = remember(catalogItems) {
        val base = listOf("All", "Manga", "Novels", "EN", "JP", "MULTI")
        val extras = catalogItems.flatMap { it.categoryTags }.distinct().filterNot { it in base }
        (base + extras).take(10)
    }

    UnifiedRepoPluginsScaffold(
        pageTitle = "Manga & Novel",
        exploreSubtitle = "Explore & install LNReader, Kotatsu & Aniyomi repositories",
        manageSubtitle = "Manage your installed Manga & Novel sources",
        repositoriesTabLabel = "Repositories",
        itemsTabLabel = "Sources",
        installedSectionTitle = "Installed Sources",
        rightSectionTitle = "Manga & Novel",
        headerIcon = Icons.Outlined.AutoStories,
        isTvLayout = true,
        initialTab = UnifiedRepoTab.REPOSITORIES,
        repositories = repos,
        catalogItems = catalogItems,
        categories = categories,
        selectedCategory = selectedCategory,
        onSelectCategory = { selectedCategory = it },
        searchQuery = state.searchQuery,
        onSearchQueryChange = onSearchChanged,
        selectedRepoId = selectedRepoId,
        onSelectRepoFilter = { selectedRepoId = it },
        bannerMessage = state.bannerMessage,
        bannerIsError = state.bannerIsError,
        onDismissBanner = onDismissBanner,
        addRepoTitle = "Add Manga / Novel Repo",
        addRepoPlaceholder = "https://.../index.min.json",
        addRepoInput = state.repoInput,
        isAddingRepo = state.isAddingRepo,
        onAddRepoInputChange = onRepoInputChanged,
        onSubmitAddRepo = onAddRepo,
        onRefreshAll = { state.repos.forEach { onRefreshRepo(it.id) } },
        onUpdateAll = { (selectedRepoId ?: state.repos.firstOrNull()?.id)?.let(onInstallAll) },
        updateAllLabel = "Install All",
        onUninstallAll = onRestoreDefaults,
        uninstallAllLabel = "Defaults",
        onRefreshRepo = onRefreshRepo,
        onInstallAllInRepo = onInstallAll,
        onDeleteRepo = onDeleteRepo,
        onInstallOrUpdateItem = { item -> extById[item.id]?.let(onInstall) },
        onUninstallItem = { item -> onUninstall(item.id) },
        onToggleEnabledItem = { _, _ -> },
        onOpenSettingsItem = { item -> onTest(item.id) },
        onCheckUpdatesOrTestItem = { item -> onTest(item.id) },
        checkUpdateLabel = "Test Source",
        onBack = onBack
    )
}
