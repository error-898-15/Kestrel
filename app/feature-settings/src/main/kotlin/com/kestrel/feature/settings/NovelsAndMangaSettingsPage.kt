// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.kestrelSettingsGlass
import com.kestrel.domain.model.MangaExtensionInstallState
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaPluginKind
import com.kestrel.domain.model.MangaRepoConfig
import java.util.Locale

enum class SourceCatalogScope {
    ALL,
    MANGA_ONLY,
    NOVELS_ONLY
}

private enum class NovelsMangaFilterChip(val label: String) {
    ALL("All"),
    MANGA("Manga"),
    NOVELS("Novels"),
    ANIYOMI("Aniyomi"),
    SUWATTE("Suwatte"),
    PAPERBACK("Paperback"),
    AIDOKU("Aidoku"),
    SEANIME("Seanime"),
    LNREADER("LNReader"),
    IREADER("IReader"),
    TSUNDOKU("Tsundoku"),
    KOTATSU("Kotatsu")
}

private fun MangaExtensionMetadata.matchesScope(scope: SourceCatalogScope): Boolean = when (scope) {
    SourceCatalogScope.ALL -> true
    SourceCatalogScope.MANGA_ONLY -> !isNovelExtension
    SourceCatalogScope.NOVELS_ONLY -> isNovelExtension
}

private fun MangaRepoConfig.matchesScope(
    scope: SourceCatalogScope,
    extensionsInRepo: List<MangaExtensionMetadata>
): Boolean = when (scope) {
    SourceCatalogScope.ALL -> true
    SourceCatalogScope.MANGA_ONLY -> {
        if (extensionsInRepo.isNotEmpty()) {
            extensionsInRepo.any { !it.isNovelExtension }
        } else {
            val u = (url + " " + resolvedUrl + " " + name).lowercase(Locale.US)
            !u.contains("lnreader") && !u.contains("novel_index") && !u.contains("shuyuan") && !u.contains("ireader") && !u.contains("novelsourcery") && !u.contains("tsundoku")
        }
    }
    SourceCatalogScope.NOVELS_ONLY -> {
        if (extensionsInRepo.isNotEmpty()) {
            extensionsInRepo.any { it.isNovelExtension }
        } else {
            val u = (url + " " + resolvedUrl + " " + name).lowercase(Locale.US)
            u.contains("lnreader") || u.contains("ireader") || u.contains("tsundoku") || u.contains("novelsourcery") || u.contains("novel") || u.contains("legado") || u.contains("shuyuan") || u.contains("booksource") || u.contains("suwatte") || u.contains("paperback")
        }
    }
}

/**
 * Settings -> Novels & Manga ("Installs" screen) supporting LNReader v3, Kotatsu Parsers,
 * and Aniyomi / Keiyoushi repositories. Uses [RepoThemeScopeHost] so Purple Theme displays
 * crisp white rounded cards over the dark/purple backdrop.
 */
@Composable
internal fun NovelsAndMangaInstallsPage(
    state: MangaSourceUiState,
    scope: SourceCatalogScope = SourceCatalogScope.ALL,
    onBack: () -> Unit,
    onOpenPluginDownload: (repoId: String?) -> Unit,
    onRepoInputChanged: (String) -> Unit,
    onAddRepo: () -> Unit,
    onRefreshAll: () -> Unit,
    onUpdateAll: () -> Unit,
    onUninstallAll: () -> Unit,
    onRefreshRepo: (String) -> Unit,
    onInstallAllInRepo: (String) -> Unit,
    onDeleteRepo: (String) -> Unit,
    onRestoreDefaults: () -> Unit,
    onInstallExtension: (MangaExtensionMetadata) -> Unit,
    onUninstallExtension: (String) -> Unit,
    onDismissBanner: () -> Unit
) = RepoThemeScopeHost { headerTextColor, headerSubtextColor ->
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()

    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showHeaderMenu by remember { mutableStateOf(false) }
    var showAddRepoDialog by remember { mutableStateOf(false) }

    val q = remember(searchQuery) { searchQuery.trim().lowercase(Locale.US) }
    val scopedExtensions = remember(state.extensions, scope) {
        state.extensions.filter { it.matchesScope(scope) }
    }
    val extensionsByRepoAll = remember(state.extensions) {
        state.extensions.groupBy { it.repoId }
    }
    val scopedRepos = remember(state.repos, extensionsByRepoAll, scope) {
        state.repos.filter { repo -> repo.matchesScope(scope, extensionsByRepoAll[repo.id].orEmpty()) }
    }
    val installedPlugins = remember(scopedExtensions) {
        scopedExtensions.filter { it.installState == MangaExtensionInstallState.INSTALLED }
    }
    val filteredRepos = remember(scopedRepos, q) {
        if (q.isEmpty()) scopedRepos
        else scopedRepos.filter {
            it.name.lowercase(Locale.US).contains(q) || it.url.lowercase(Locale.US).contains(q)
        }
    }
    val filteredInstalled = remember(installedPlugins, q) {
        if (q.isEmpty()) installedPlugins
        else installedPlugins.filter {
            it.name.lowercase(Locale.US).contains(q) || it.lang.lowercase(Locale.US).contains(q)
        }
    }
    val countByRepo = remember(scopedExtensions) {
        scopedExtensions.groupingBy { it.repoId }.eachCount()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = navClearance + 28.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Header: Circular Back Orb + "Novels & Manga" + Search Orb + Overflow Menu Orb
        item(key = "nm_header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NovelsRoundOrbButton(
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack
                    )
                    Text(
                        text = when (scope) {
                            SourceCatalogScope.MANGA_ONLY -> "Manga Sources"
                            SourceCatalogScope.NOVELS_ONLY -> "Novel Sources"
                            SourceCatalogScope.ALL -> "Novels & Manga"
                        },
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = headerTextColor,
                        modifier = Modifier.weight(1f)
                    )
                    NovelsRoundOrbButton(
                        icon = if (showSearchBar) Icons.Outlined.Close else Icons.Outlined.Search,
                        contentDescription = "Search repos",
                        onClick = { showSearchBar = !showSearchBar }
                    )
                    Box {
                        NovelsRoundOrbButton(
                            icon = Icons.Outlined.MoreVert,
                            contentDescription = "More options",
                            onClick = { showHeaderMenu = true }
                        )
                        DropdownMenu(
                            expanded = showHeaderMenu,
                            onDismissRequest = { showHeaderMenu = false },
                            containerColor = colors.surfaceLow
                        ) {
                            DropdownMenuItem(
                                text = { Text("Explore & Download Plugins", color = colors.textPrimary) },
                                onClick = {
                                    showHeaderMenu = false
                                    onOpenPluginDownload(null)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Restore Default Repos (LNReader & Kotatsu)", color = colors.textPrimary) },
                                onClick = {
                                    showHeaderMenu = false
                                    onRestoreDefaults()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Add Custom Repository", color = colors.textPrimary) },
                                onClick = {
                                    showHeaderMenu = false
                                    showAddRepoDialog = true
                                }
                            )
                        }
                    }
                }
                Text(
                    text = when (scope) {
                        SourceCatalogScope.MANGA_ONLY -> "Manage Aniyomi, Suwatte, Paperback, Aidoku, Seanime, Kotatsu & AnymeX manga plugins"
                        SourceCatalogScope.NOVELS_ONLY -> "Manage LNReader, IReader, Tsundoku, Suwatte, Paperback, Legado & AnymeX novel plugins"
                        SourceCatalogScope.ALL -> "Manage Suwatte, Paperback, Aidoku, Seanime, LNReader, IReader, Aniyomi & Kotatsu plugins"
                    },
                    fontSize = 13.sp,
                    color = headerSubtextColor,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }

        // Status Banner
        state.bannerMessage?.let { msg ->
            item(key = "nm_banner") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .kestrelSettingsGlass(
                            tokens = liquid,
                            cornerRadius = 16.dp,
                            accentTint = if (state.bannerIsError) colors.statusError else colors.accent
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = msg,
                        color = if (state.bannerIsError) colors.statusError else colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Dismiss",
                        tint = colors.textSecondary,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable(onClick = onDismissBanner)
                    )
                }
            }
        }

        if (showSearchBar) {
            item(key = "nm_search") {
                NovelsSearchPill(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Search repos or installed plugins..."
                )
            }
        }

        // Summary Split Card — "N Repositories | M Installed Plugins"
        item(key = "nm_summary_card") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .kestrelSettingsGlass(tokens = liquid, cornerRadius = 22.dp, elevated = true)
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = colors.textPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                    Column {
                        Text(
                            text = "${scopedRepos.size}",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Repositories",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(38.dp)
                        .background(colors.borderSubtle)
                )
                Spacer(Modifier.width(16.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenPluginDownload(null) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Extension,
                        contentDescription = null,
                        tint = colors.textPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                    Column {
                        Text(
                            text = "${installedPlugins.size}",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Installed Plugins",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }

        // Action Pills Row: Refresh | Update All | Uninstall All
        item(key = "nm_action_pills") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NovelsActionPill(
                    icon = Icons.Outlined.Refresh,
                    label = "Refresh",
                    onClick = onRefreshAll,
                    modifier = Modifier.weight(1f)
                )
                NovelsActionPill(
                    icon = Icons.Outlined.Download,
                    label = "Update All",
                    onClick = onUpdateAll,
                    modifier = Modifier.weight(1.1f)
                )
                NovelsActionPill(
                    icon = Icons.Outlined.DeleteOutline,
                    label = "Uninstall All",
                    onClick = onUninstallAll,
                    modifier = Modifier.weight(1.2f)
                )
            }
        }

        // Repositories Section Header
        item(key = "nm_repos_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(19.dp)
                )
                Text(
                    text = "Repositories",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = headerTextColor,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${filteredRepos.size}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = headerSubtextColor
                )
            }
        }

        // Repository Cards (LNReader v3, Kotatsu Parsers, Aniyomi / Keiyoushi)
        items(filteredRepos, key = { "nm_repo_${it.id}" }) { repo ->
            val pluginCount = countByRepo[repo.id] ?: 0
            val isRefreshing = repo.id in state.refreshingRepoIds
            NovelsRepoRowCard(
                repo = repo,
                pluginCount = pluginCount,
                isRefreshing = isRefreshing,
                onClick = { onOpenPluginDownload(repo.id) },
                onRefresh = { onRefreshRepo(repo.id) },
                onInstallAll = { onInstallAllInRepo(repo.id) },
                onDelete = { onDeleteRepo(repo.id) }
            )
        }

        // Installed Plugins Section Header + "See All ->" button
        item(key = "nm_installed_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Extension,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(19.dp)
                )
                Text(
                    text = "Installed Plugins",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = headerTextColor,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 50.dp, elevated = true)
                        .clickable { onOpenPluginDownload(null) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "See All",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = colors.textPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        if (filteredInstalled.isEmpty()) {
            item(key = "nm_installed_empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp)
                        .clickable { onOpenPluginDownload(null) }
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "No Novel or Manga plugins installed yet",
                        color = colors.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Tap any repository above or 'See All' to install Suwatte, Paperback, Aidoku, Aniyomi, LNReader, or IReader plugins.",
                        color = colors.textSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            items(filteredInstalled.take(12), key = { "nm_inst_${it.id}" }) { ext ->
                InstalledNovelMangaRowCard(
                    extension = ext,
                    busy = ext.id in state.busyIds,
                    onReinstall = { onInstallExtension(ext) },
                    onUninstall = { onUninstallExtension(ext.id) }
                )
            }
        }

        // Bottom Full-Width "+ Add Repository" Pill Button
        item(key = "nm_add_repo_btn") {
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(CircleShape)
                    .kestrelSettingsGlass(tokens = liquid, cornerRadius = 26.dp, elevated = true)
                    .clickable { showAddRepoDialog = true },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Add Repository",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
            }
        }
    }

    if (showAddRepoDialog) {
        AlertDialog(
            onDismissRequest = { showAddRepoDialog = false },
            containerColor = colors.surfaceLow,
            title = {
                Text(
                    text = "Add Novels or Manga Repository",
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Paste a Suwatte (sources.json), Paperback (versioning.json), Aidoku (index.min.json), Aniyomi/Mihon, LNReader, IReader, or Kotatsu URL.",
                        color = colors.textSecondary,
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = state.repoInput,
                        onValueChange = onRepoInputChanged,
                        singleLine = true,
                        placeholder = { Text("https://raw.githubusercontent.com/...", fontSize = 13.sp) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddRepo()
                        showAddRepoDialog = false
                    },
                    enabled = state.repoInput.isNotBlank() && !state.isAddingRepo,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent
                    )
                ) {
                    Text("Add Repo")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddRepoDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

/**
 * Settings -> Novels & Manga -> Plugin Download screen ("Explore & Install Plugins")
 * matching the right panel of the reference design with category pills (All / Novels / Kotatsu / Manga)
 * and one-tap Install cards.
 */
@Composable
internal fun NovelsAndMangaDownloadPage(
    state: MangaSourceUiState,
    initialRepoId: String?,
    scope: SourceCatalogScope = SourceCatalogScope.ALL,
    onBack: () -> Unit,
    onSearchChanged: (String) -> Unit,
    onInstall: (MangaExtensionMetadata) -> Unit,
    onUninstall: (String) -> Unit,
    onTest: (String) -> Unit,
    onInstallAll: (String) -> Unit,
    onDismissBanner: () -> Unit
) = RepoThemeScopeHost { headerTextColor, _ ->
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()

    var selectedFilter by remember(scope) {
        mutableStateOf(
            when (scope) {
                SourceCatalogScope.MANGA_ONLY -> NovelsMangaFilterChip.MANGA
                SourceCatalogScope.NOVELS_ONLY -> NovelsMangaFilterChip.NOVELS
                SourceCatalogScope.ALL -> NovelsMangaFilterChip.ALL
            }
        )
    }
    var activeRepoId by remember(initialRepoId) { mutableStateOf(initialRepoId?.takeIf { it.isNotBlank() }) }
    val listState = rememberLazyListState()
    var visibleLimit by remember(state.searchQuery, selectedFilter, activeRepoId) { mutableIntStateOf(40) }

    val repoNameById = remember(state.repos) { state.repos.associate { it.id to it.name } }
    val activeRepo = remember(state.repos, activeRepoId) {
        activeRepoId?.let { id -> state.repos.firstOrNull { it.id == id } }
    }

    val filteredPlugins = remember(state.extensions, state.searchQuery, selectedFilter, activeRepoId, scope) {
        val q = state.searchQuery.trim().lowercase(Locale.US)
        state.extensions.filter { ext ->
            val scopeOk = ext.matchesScope(scope)
            val repoOk = activeRepoId == null || ext.repoId == activeRepoId
            val catOk = when (selectedFilter) {
                NovelsMangaFilterChip.ALL -> true
                NovelsMangaFilterChip.MANGA -> !ext.isNovelExtension
                NovelsMangaFilterChip.NOVELS -> ext.isNovelExtension
                NovelsMangaFilterChip.ANIYOMI -> ext.pluginKind == MangaPluginKind.ANIYOMI
                NovelsMangaFilterChip.SUWATTE -> ext.pluginKind == MangaPluginKind.SUWATTE || ext.pluginKind == MangaPluginKind.SUWATTE_NOVEL
                NovelsMangaFilterChip.PAPERBACK -> ext.pluginKind == MangaPluginKind.PAPERBACK || ext.pluginKind == MangaPluginKind.PAPERBACK_NOVEL
                NovelsMangaFilterChip.AIDOKU -> ext.pluginKind == MangaPluginKind.AIDOKU
                NovelsMangaFilterChip.SEANIME -> ext.pluginKind == MangaPluginKind.SEANIME_MANGA
                NovelsMangaFilterChip.LNREADER -> ext.pluginKind == MangaPluginKind.LNREADER
                NovelsMangaFilterChip.IREADER -> ext.pluginKind == MangaPluginKind.IREADER
                NovelsMangaFilterChip.TSUNDOKU -> ext.pluginKind == MangaPluginKind.TSUNDOKU
                NovelsMangaFilterChip.KOTATSU -> ext.pluginKind == MangaPluginKind.KOTATSU
            }
            val qOk = q.isEmpty() ||
                ext.name.lowercase(Locale.US).contains(q) ||
                ext.lang.lowercase(Locale.US).contains(q) ||
                ext.packageName.lowercase(Locale.US).contains(q) ||
                ext.sources.any { it.baseUrl.lowercase(Locale.US).contains(q) }
            scopeOk && repoOk && catOk && qOk
        }
    }

    val visiblePlugins = remember(filteredPlugins, visibleLimit) {
        if (filteredPlugins.size <= visibleLimit) filteredPlugins else filteredPlugins.take(visibleLimit)
    }
    val groupedVisiblePlugins = remember(visiblePlugins, repoNameById) {
        visiblePlugins.groupBy { ext ->
            val appName = ext.pluginKind.appGroupName
            val repoName = repoNameById[ext.repoId].orEmpty().ifBlank { ext.pluginKind.badge }
            appName to repoName
        }.entries.sortedWith(
            compareBy<Map.Entry<Pair<String, String>, List<MangaExtensionMetadata>>>(
                { it.key.first.lowercase(Locale.US) },
                { it.key.second.lowercase(Locale.US) }
            )
        )
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= (visibleLimit - 8)
        }
    }
    LaunchedEffect(shouldLoadMore, filteredPlugins.size) {
        if (shouldLoadMore && visibleLimit < filteredPlugins.size) {
            visibleLimit = (visibleLimit + 40).coerceAtMost(filteredPlugins.size)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = navClearance + 28.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header: Circular Back Orb + "Plugin Download" + Clear Repo / Search Orb
        item(key = "nmd_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NovelsRoundOrbButton(
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack
                )
                Text(
                    text = activeRepo?.name ?: "Plugin Download",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = headerTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (activeRepo != null) {
                    NovelsRoundOrbButton(
                        icon = Icons.Outlined.Download,
                        contentDescription = "Install all in repo",
                        onClick = { onInstallAll(activeRepo.id) }
                    )
                }
            }
        }

        // Explore & Install Plugins Hero Banner
        item(key = "nmd_hero_banner") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFF0B0E24),
                                Color(0xFF1F1646),
                                Color(0xFF432175)
                            )
                        )
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                    .padding(20.dp)
            ) {
                Column(
                    modifier = Modifier.align(Alignment.CenterStart),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Explore & Install\nPlugins",
                        color = Color.White,
                        fontSize = 22.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Suwatte, Paperback, Aidoku, Aniyomi, LNReader & IReader sources",
                        color = Color(0xFFD1CCE6),
                        fontSize = 12.5.sp
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.MenuBook,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.16f),
                    modifier = Modifier
                        .size(88.dp)
                        .align(Alignment.CenterEnd)
                )
            }
        }

        state.bannerMessage?.let { msg ->
            item(key = "nmd_banner") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .kestrelSettingsGlass(
                            tokens = liquid,
                            cornerRadius = 16.dp,
                            accentTint = if (state.bannerIsError) colors.statusError else colors.accent
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = msg,
                        color = if (state.bannerIsError) colors.statusError else colors.textPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Dismiss",
                        tint = colors.textSecondary,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable(onClick = onDismissBanner)
                    )
                }
            }
        }

        // Search Bar + Filter Orb
        item(key = "nmd_search_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NovelsSearchPill(
                    value = state.searchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = "Search plugins...",
                    modifier = Modifier.weight(1f)
                )
                if (activeRepoId != null) {
                    NovelsRoundOrbButton(
                        icon = Icons.Outlined.Tune,
                        contentDescription = "Show all repos",
                        onClick = { activeRepoId = null }
                    )
                }
            }
        }

        // Category Filter Chips: All / Novels / Kotatsu / Manga
        item(key = "nmd_category_chips") {
            val visibleChips = remember(scope) {
                when (scope) {
                    SourceCatalogScope.ALL -> NovelsMangaFilterChip.entries
                    SourceCatalogScope.MANGA_ONLY -> listOf(
                        NovelsMangaFilterChip.MANGA,
                        NovelsMangaFilterChip.ANIYOMI,
                        NovelsMangaFilterChip.SUWATTE,
                        NovelsMangaFilterChip.PAPERBACK,
                        NovelsMangaFilterChip.AIDOKU,
                        NovelsMangaFilterChip.SEANIME,
                        NovelsMangaFilterChip.KOTATSU
                    )
                    SourceCatalogScope.NOVELS_ONLY -> listOf(
                        NovelsMangaFilterChip.NOVELS,
                        NovelsMangaFilterChip.LNREADER,
                        NovelsMangaFilterChip.IREADER,
                        NovelsMangaFilterChip.TSUNDOKU,
                        NovelsMangaFilterChip.SUWATTE,
                        NovelsMangaFilterChip.PAPERBACK
                    )
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visibleChips, key = { it.name }) { chip ->
                    val active = selectedFilter == chip
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .kestrelSettingsGlass(
                                tokens = liquid,
                                cornerRadius = 20.dp,
                                elevated = active,
                                accentTint = if (active) colors.accent else null
                            )
                            .clickable { selectedFilter = chip }
                            .padding(horizontal = 18.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = chip.label,
                            color = if (active) colors.accent else colors.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Plugin Download Cards grouped by App Name + Repo Name
        groupedVisiblePlugins.forEach { (groupKey, groupExts) ->
            val (appName, repoName) = groupKey
            item(key = "nmd_group_${appName}_${repoName}") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = appName,
                            color = colors.textPrimary,
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (repoName.isNotBlank() && !repoName.equals(appName, ignoreCase = true)) {
                            Text(
                                text = repoName,
                                color = colors.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = groupExts.size.toString(),
                            color = colors.accent,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            items(groupExts, key = { "nmd_ext_${it.id}" }) { ext ->
                NovelsPluginDownloadCard(
                    extension = ext,
                    repoName = repoNameById[ext.repoId].orEmpty(),
                    busy = ext.id in state.busyIds,
                    onInstall = { onInstall(ext) },
                    onUninstall = { onUninstall(ext.id) }
                )
            }
        }
    }
}

@Composable
private fun NovelsRoundOrbButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 21.dp, elevated = true, fast = true)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = colors.textPrimary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun NovelsActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    Row(
        modifier = modifier
            .height(42.dp)
            .clip(CircleShape)
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 21.dp, elevated = true, fast = true)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.textPrimary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            color = colors.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun NovelsSearchPill(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 24.dp, elevated = true, fast = true)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(19.dp)
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = colors.textPrimary, fontSize = 14.sp),
            cursorBrush = SolidColor(colors.accent),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(text = placeholder, color = colors.textMuted, fontSize = 14.sp)
                }
                inner()
            }
        )
        if (value.isNotEmpty()) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "Clear",
                tint = colors.textSecondary,
                modifier = Modifier
                    .size(18.dp)
                    .clickable { onValueChange("") }
            )
        }
    }
}

@Composable
private fun NovelsRepoRowCard(
    repo: MangaRepoConfig,
    pluginCount: Int,
    isRefreshing: Boolean,
    onClick: () -> Unit,
    onRefresh: () -> Unit,
    onInstallAll: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    var menuExpanded by remember { mutableStateOf(false) }

    val (badgeBg, badgeLabel, kindLabel) = when {
        repo.url.contains("ireader", ignoreCase = true) || repo.name.contains("IReader", ignoreCase = true) ->
            Triple(Color(0xFF2563EB), "IR", "IReader Novels")
        repo.url.contains("novelsourcery", ignoreCase = true) ||
            repo.url.contains("tsundoku", ignoreCase = true) ||
            repo.name.contains("Tsundoku", ignoreCase = true) ||
            repo.name.contains("NovelSourcery", ignoreCase = true) ->
            Triple(Color(0xFF7C3AED), "TSU", "Tsundoku Novels")
        repo.url.contains("lnreader", ignoreCase = true) || repo.name.contains("LNReader", ignoreCase = true) ->
            Triple(Color(0xFF6D28D9), "LN", "LNReader Novels")
        repo.url.contains("legado", ignoreCase = true) || repo.url.contains("yuedu", ignoreCase = true) ||
            repo.name.contains("Legado", ignoreCase = true) || repo.name.contains("Yuedu", ignoreCase = true) ->
            Triple(Color(0xFF059669), "LG", "Legado")
        repo.url.contains("anymex", ignoreCase = true) || repo.name.contains("AnymeX", ignoreCase = true) ->
            Triple(Color(0xFFE11D48), "AX", "AnymeX")
        repo.url.contains("suwatte", ignoreCase = true) || repo.url.contains("mantton.com", ignoreCase = true) || repo.name.contains("Suwatte", ignoreCase = true) ->
            Triple(Color(0xFF10B981), "SW", "Suwatte Runner")
        repo.url.contains("paperback", ignoreCase = true) || repo.url.contains("inkdex", ignoreCase = true) || repo.url.contains("kodama", ignoreCase = true) || repo.name.contains("Paperback", ignoreCase = true) ->
            Triple(Color(0xFFEC4899), "PB", "Paperback Source")
        repo.url.contains("aidoku", ignoreCase = true) || repo.name.contains("Aidoku", ignoreCase = true) ->
            Triple(Color(0xFFEF4444), "AD", "Aidoku Manga")
        repo.url.contains("seanime", ignoreCase = true) || repo.name.contains("Seanime", ignoreCase = true) ->
            Triple(Color(0xFF06B6D4), "SN", "Seanime Manga")
        repo.url.contains("echo", ignoreCase = true) || repo.name.contains("Echo", ignoreCase = true) ->
            Triple(Color(0xFF8B5CF6), "EC", "Echo Reader")
        repo.url.contains("kotatsu", ignoreCase = true) || repo.name.contains("Kotatsu", ignoreCase = true) ->
            Triple(Color(0xFF0284C7), "KT", "Kotatsu Manga")
        else ->
            Triple(Color(0xFFD97706), "AN", "Aniyomi Manga")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, elevated = true, fast = true)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(badgeBg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = badgeLabel,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Black
            )
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = repo.name,
                color = colors.textPrimary,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = repo.url,
                color = colors.textSecondary,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$pluginCount plugins • $kindLabel",
                color = colors.textMuted,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Box {
            if (isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = colors.accent
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "Repo options",
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable { menuExpanded = true }
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = colors.surfaceLow
            ) {
                DropdownMenuItem(
                    text = { Text("Browse Plugins", color = colors.textPrimary) },
                    onClick = { menuExpanded = false; onClick() }
                )
                DropdownMenuItem(
                    text = { Text("Refresh Repository", color = colors.textPrimary) },
                    onClick = { menuExpanded = false; onRefresh() }
                )
                DropdownMenuItem(
                    text = { Text("Install All", color = colors.textPrimary) },
                    onClick = { menuExpanded = false; onInstallAll() }
                )
                DropdownMenuItem(
                    text = { Text("Remove Repository", color = colors.statusError) },
                    onClick = { menuExpanded = false; onDelete() }
                )
            }
        }
    }
}

@Composable
private fun InstalledNovelMangaRowCard(
    extension: MangaExtensionMetadata,
    busy: Boolean,
    onReinstall: () -> Unit,
    onUninstall: () -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 18.dp, fast = true)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PluginMonogramIcon(extension = extension, sizeDp = 42)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = extension.name,
                color = colors.textPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${extension.pluginKind.badge} • ${extension.lang.uppercase(Locale.US)}",
                color = colors.textSecondary,
                fontSize = 11.5.sp,
                maxLines = 1
            )
        }
        Text(
            text = "v${extension.versionName.ifBlank { "1.0" }}",
            color = colors.textSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(CircleShape)
                .background(colors.surface)
                .border(1.dp, colors.borderSubtle, CircleShape)
                .padding(horizontal = 9.dp, vertical = 4.dp)
        )
        Box {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = colors.accent
                )
            } else {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "Plugin actions",
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { menuExpanded = true }
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = colors.surfaceLow
            ) {
                DropdownMenuItem(
                    text = { Text("Update / Reinstall", color = colors.textPrimary) },
                    onClick = { menuExpanded = false; onReinstall() }
                )
                DropdownMenuItem(
                    text = { Text("Uninstall", color = colors.statusError) },
                    onClick = { menuExpanded = false; onUninstall() }
                )
            }
        }
    }
}

@Composable
private fun NovelsPluginDownloadCard(
    extension: MangaExtensionMetadata,
    repoName: String,
    busy: Boolean,
    onInstall: () -> Unit,
    onUninstall: () -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val installed = extension.installState == MangaExtensionInstallState.INSTALLED

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, elevated = true, fast = true)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PluginMonogramIcon(extension = extension, sizeDp = 48)

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = extension.name,
                color = colors.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = extension.sources.firstOrNull { it.baseUrl.isNotBlank() }?.baseUrl?.removePrefix("https://")?.removePrefix("http://")
                    ?: repoName.ifBlank { extension.pluginKind.badge },
                color = colors.textSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${extension.lang.uppercase(Locale.US)} • v${extension.versionName.ifBlank { "1.0" }} • ${extension.pluginKind.badge}",
                color = colors.textMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Column(
            modifier = Modifier
                .width(68.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (installed) colors.accentDim else colors.surface)
                .border(
                    1.dp,
                    if (installed) colors.accentBorder else colors.borderSubtle,
                    RoundedCornerShape(14.dp)
                )
                .clickable(enabled = !busy) {
                    if (installed) onUninstall() else onInstall()
                }
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            when {
                busy -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colors.accent
                    )
                }
                installed -> {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = "Installed",
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Installed",
                        color = colors.accent,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                else -> {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = "Install",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Install",
                        color = colors.textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun PluginMonogramIcon(
    extension: MangaExtensionMetadata,
    sizeDp: Int
) {
    val bgColor = when (extension.pluginKind) {
        MangaPluginKind.LNREADER -> Color(0xFF6D28D9)
        MangaPluginKind.KOTATSU -> Color(0xFF0284C7)
        MangaPluginKind.ANIYOMI -> Color(0xFFD97706)
        MangaPluginKind.SUWATTE -> Color(0xFF10B981)
        MangaPluginKind.SUWATTE_NOVEL -> Color(0xFF059669)
        MangaPluginKind.PAPERBACK -> Color(0xFFEC4899)
        MangaPluginKind.PAPERBACK_NOVEL -> Color(0xFFDB2777)
        MangaPluginKind.AIDOKU -> Color(0xFFEF4444)
        MangaPluginKind.SEANIME_MANGA -> Color(0xFF06B6D4)
        MangaPluginKind.ECHO_MANGA -> Color(0xFF8B5CF6)
        MangaPluginKind.ECHO_NOVEL -> Color(0xFF7C3AED)
        MangaPluginKind.ANYMEX_MANGA -> Color(0xFFE11D48)
        MangaPluginKind.ANYMEX_NOVEL -> Color(0xFFDB2777)
        MangaPluginKind.LEGADO -> Color(0xFF059669)
        MangaPluginKind.LEGADO_MANGA -> Color(0xFF0EA5E9)
        MangaPluginKind.IREADER -> Color(0xFF2563EB)
        MangaPluginKind.TSUNDOKU -> Color(0xFF7C3AED)
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        if (!extension.iconUrl.isNullOrBlank()) {
            AsyncImage(
                model = extension.iconUrl,
                contentDescription = extension.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = if (extension.isNovelExtension) Icons.Outlined.MenuBook else Icons.Outlined.AutoStories,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size((sizeDp * 0.48f).dp)
            )
        }
    }
}
