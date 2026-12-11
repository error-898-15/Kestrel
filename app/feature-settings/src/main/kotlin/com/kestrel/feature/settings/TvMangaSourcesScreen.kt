// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.kestrel.domain.model.MangaExtensionInstallState
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaPluginKind
import java.util.Locale

@Composable
internal fun TvMangaSourcesScreen(
    state: MangaSourceUiState,
    scope: SourceCatalogScope = SourceCatalogScope.ALL,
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
    val scopedExtensions = remember(state.extensions, scope) {
        when (scope) {
            SourceCatalogScope.ALL -> state.extensions
            SourceCatalogScope.MANGA_ONLY -> state.extensions.filter { !it.isNovelExtension }
            SourceCatalogScope.NOVELS_ONLY -> state.extensions.filter { it.isNovelExtension }
        }
    }
    val scopedByRepo = remember(state.extensions) { state.extensions.groupBy { it.repoId } }
    val repos = remember(state.repos, scopedByRepo, scope) {
        when (scope) {
            SourceCatalogScope.ALL -> state.repos
            SourceCatalogScope.MANGA_ONLY -> state.repos.filter { r ->
                val exts = scopedByRepo[r.id].orEmpty()
                if (exts.isNotEmpty()) exts.any { !it.isNovelExtension }
                else !r.url.contains("lnreader", true) && !r.url.contains("novel_index", true) && !r.url.contains("ireader", true) && !r.url.contains("novelsourcery", true) && !r.url.contains("tsundoku", true)
            }
            SourceCatalogScope.NOVELS_ONLY -> state.repos.filter { r ->
                val exts = scopedByRepo[r.id].orEmpty()
                if (exts.isNotEmpty()) exts.any { it.isNovelExtension }
                else r.url.contains("lnreader", true) || r.url.contains("ireader", true) || r.url.contains("tsundoku", true) || r.url.contains("novelsourcery", true) || r.url.contains("novel", true) || r.url.contains("legado", true) || r.url.contains("suwatte", true) || r.url.contains("paperback", true)
            }
        }
    }
    var selectedRepoFilterId by remember(repos.map { it.id }) {
        mutableStateOf(state.selectedRepoId?.takeIf { id -> repos.any { it.id == id } })
    }
    var selectedChip by remember { mutableStateOf("All") }
    var showAddRepoDialog by remember { mutableStateOf(false) }

    val filterChips = remember(scope) {
        when (scope) {
            SourceCatalogScope.MANGA_ONLY -> listOf("All", "Manga", "Aniyomi", "Suwatte", "Paperback", "Aidoku", "Seanime", "Kotatsu", "AnymeX", "Legado", "Installed")
            SourceCatalogScope.NOVELS_ONLY -> listOf("All", "Novel", "LNReader", "IReader", "Tsundoku", "Suwatte", "Paperback", "AnymeX", "Legado", "Installed")
            SourceCatalogScope.ALL -> listOf("All", "Manga", "Novel", "Aniyomi", "Suwatte", "Paperback", "Aidoku", "Seanime", "LNReader", "IReader", "Tsundoku", "Kotatsu", "AnymeX", "Legado", "Installed")
        }
    }
    val repoNameById = remember(repos) { repos.associate { it.id to it.name } }
    val extById = remember(state.extensions) { state.extensions.associateBy { it.id } }

    val repoCards = remember(
        repos,
        state.extensions,
        selectedRepoFilterId,
        state.refreshingRepoIds,
        state.installingAllRepoIds
    ) {
        repos.map { repo ->
            val count = state.extensions.count { it.repoId == repo.id }
            TvShellRepoCardModel(
                id = repo.id,
                name = repo.name.ifBlank { "Manga Repository" },
                subtitleUrl = repo.url,
                iconUrl = null,
                itemCountLabel = "$count sources",
                versionLabel = repo.badgeLabel.ifBlank { "Repo" },
                isRefreshing = repo.id in state.refreshingRepoIds,
                isBusy = repo.id in state.installingAllRepoIds,
                isSelected = repo.id == selectedRepoFilterId,
                canDelete = true
            )
        }
    }

    val queryLower = state.searchQuery.trim().lowercase(Locale.US)
    val filteredExplore = remember(scopedExtensions, selectedRepoFilterId, selectedChip, queryLower) {
        scopedExtensions.filter { ext ->
            val matchesRepo = selectedRepoFilterId == null || ext.repoId == selectedRepoFilterId
            val matchesChip = when (selectedChip) {
                "All" -> true
                "Manga" -> !ext.isNovelExtension
                "Novel" -> ext.isNovelExtension
                "Aniyomi" -> ext.pluginKind == MangaPluginKind.ANIYOMI
                "Suwatte" -> ext.pluginKind == MangaPluginKind.SUWATTE || ext.pluginKind == MangaPluginKind.SUWATTE_NOVEL
                "Paperback" -> ext.pluginKind == MangaPluginKind.PAPERBACK || ext.pluginKind == MangaPluginKind.PAPERBACK_NOVEL
                "Aidoku" -> ext.pluginKind == MangaPluginKind.AIDOKU
                "Seanime" -> ext.pluginKind == MangaPluginKind.SEANIME_MANGA
                "Kotatsu" -> ext.pluginKind == MangaPluginKind.KOTATSU
                "IReader" -> ext.pluginKind == MangaPluginKind.IREADER
                "Tsundoku" -> ext.pluginKind == MangaPluginKind.TSUNDOKU
                "LNReader" -> ext.pluginKind == MangaPluginKind.LNREADER
                "AnymeX" -> ext.pluginKind == MangaPluginKind.ANYMEX_MANGA || ext.pluginKind == MangaPluginKind.ANYMEX_NOVEL
                "Legado" -> ext.pluginKind == MangaPluginKind.LEGADO || ext.pluginKind == MangaPluginKind.LEGADO_MANGA
                "Installed" -> ext.installState == MangaExtensionInstallState.INSTALLED
                else -> true
            }
            val matchesQuery = queryLower.isEmpty() ||
                ext.name.lowercase(Locale.US).contains(queryLower) ||
                ext.packageName.lowercase(Locale.US).contains(queryLower) ||
                ext.lang.lowercase(Locale.US).contains(queryLower) ||
                ext.pluginKind.badge.lowercase(Locale.US).contains(queryLower)
            matchesRepo && matchesChip && matchesQuery
        }
    }

    val installedExtensions = remember(scopedExtensions, queryLower) {
        scopedExtensions.filter { ext ->
            val installed = ext.installState == MangaExtensionInstallState.INSTALLED
            val matchesQuery = queryLower.isEmpty() ||
                ext.name.lowercase(Locale.US).contains(queryLower) ||
                ext.packageName.lowercase(Locale.US).contains(queryLower)
            installed && matchesQuery
        }.sortedBy { it.name.lowercase(Locale.US) }
    }

    fun MangaExtensionMetadata.toShellItem(): TvShellItemModel {
        val installed = installState == MangaExtensionInstallState.INSTALLED
        val isBusy = installState == MangaExtensionInstallState.INSTALLING ||
            id in state.busyIds ||
            id in state.testingIds
        val testResult = state.testResults[id]
        val repoName = repoNameById[repoId] ?: pluginKind.badge
        val kindLabel = if (isNovelExtension) "Novel" else "Manga"
        val langTag = lang.uppercase(Locale.US).ifBlank { "ALL" }
        val statusText = when {
            testResult != null && testResult.isReachable -> "Reachable (${testResult.latencyMs}ms)"
            testResult != null && !testResult.isReachable -> "Check Failed"
            installed -> "Installed"
            else -> "Available"
        }
        val compactTags = buildList {
            add(kindLabel)
            add("v$versionName")
            add(langTag)
            add(pluginKind.badge)
            if (isNsfw) add("18+")
        }
        return TvShellItemModel(
            id = id,
            repoId = repoId,
            title = name,
            subtitle = "${pluginKind.badge} $kindLabel source • ${sources.size.coerceAtLeast(1)} catalog(s)",
            description = buildString {
                append("$name provides $kindLabel chapters and catalogs via ${pluginKind.badge} ($packageName).")
                if (testResult != null) {
                    append("\nLast test: ")
                    append(
                        if (testResult.isReachable) "Reachable (HTTP ${testResult.statusCode}, ${testResult.latencyMs}ms)"
                        else (testResult.error ?: "Unreachable (HTTP ${testResult.statusCode})")
                    )
                }
            },
            iconUrl = iconUrl,
            tags = compactTags,
            detailTags = compactTags,
            typeLabel = "$kindLabel (${pluginKind.badge})",
            versionLabel = "v$versionName",
            installedOnLabel = statusText,
            sizeLabel = langTag,
            repositoryName = repoName,
            packageId = packageName,
            isInstalled = installed,
            isEnabled = installed,
            hasUpdate = false,
            isBusy = isBusy,
            isLoadingSettings = id in state.testingIds,
            supportsSettings = true,
            supportsToggleEnabled = false,
            supportsUninstall = true,
            openButtonLabel = "Test Source"
        )
    }

    val exploreItems = remember(filteredExplore, state.busyIds, state.testingIds, state.testResults) {
        filteredExplore.map { it.toShellItem() }
    }
    val installedItems = remember(installedExtensions, state.busyIds, state.testingIds, state.testResults) {
        installedExtensions.map { it.toShellItem() }
    }

    TvRepositoryPluginsShell(
        title = "Manga & Novel",
        exploreSubtitle = "Explore & install Manga and Light Novel repositories",
        installedSubtitle = "Manage your installed Manga & Novel sources",
        headerIcon = Icons.Outlined.MenuBook,
        reposTabLabel = "Repositories",
        installedTabLabel = "Sources",
        itemsHeadingLabel = "Extensions",
        installedHeadingLabel = "Installed Sources",
        addRepoButtonLabel = "Add Repository",
        searchPlaceholder = "Search manga & novel sources...",
        repos = repoCards,
        exploreItems = exploreItems,
        installedItems = installedItems,
        filterChips = filterChips,
        selectedFilterChip = selectedChip,
        searchQuery = state.searchQuery,
        isRefreshingAll = state.refreshingRepoIds.isNotEmpty(),
        bannerMessage = state.bannerMessage,
        bannerIsError = state.bannerIsError,
        initialTab = TvRepoShellTab.REPOSITORIES,
        onBack = onBack,
        onDismissBanner = onDismissBanner,
        onSearchChanged = onSearchChanged,
        onSelectFilterChip = { selectedChip = it },
        onSelectRepo = { selectedRepoFilterId = it },
        onRefreshAll = {
            if (repos.isEmpty()) onRestoreDefaults() else repos.forEach { onRefreshRepo(it.id) }
        },
        onUpdateAll = {
            val targetId = selectedRepoFilterId ?: repos.firstOrNull()?.id
            if (targetId != null) onTestAll(targetId)
        },
        onUninstallAll = {
            installedExtensions.forEach { onUninstall(it.id) }
        },
        onOpenAddRepoDialog = { showAddRepoDialog = true },
        onRefreshRepo = onRefreshRepo,
        onInstallAllInRepo = onInstallAll,
        onDeleteRepo = onDeleteRepo,
        onInstallOrUpdateItem = { item ->
            extById[item.id]?.let(onInstall)
        },
        onOpenItemSettings = { item ->
            onTest(item.id)
        },
        onToggleItemEnabled = {},
        onCheckItemUpdate = { item ->
            onTest(item.id)
        },
        onUninstallItem = { item ->
            onUninstall(item.id)
        }
    )

    if (showAddRepoDialog) {
        TvShellAddUrlDialog(
            title = "Add Manga / Novel Repository",
            subtitle = "Enter a Suwatte, Paperback, Aidoku, Seanime, IReader, Tsundoku, Aniyomi, Kotatsu, or LNReader repository URL.",
            placeholder = "https://raw.githubusercontent.com/.../index.min.json",
            value = state.repoInput,
            confirmLabel = "Add Repository",
            isBusy = state.isAddingRepo,
            onValueChange = onRepoInputChanged,
            onConfirm = {
                onAddRepo()
                showAddRepoDialog = false
            },
            onDismiss = { showAddRepoDialog = false }
        )
    }
}
