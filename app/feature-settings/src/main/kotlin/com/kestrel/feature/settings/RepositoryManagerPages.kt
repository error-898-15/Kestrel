// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.LocalKestrelColors
import com.kestrel.core.designsystem.WithoutPlatformOverscroll
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.kestrelSettingsGlass
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.PluginInstallState
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.repository.PluginTestResult
import com.kestrel.domain.model.RepoConfig
import com.kestrel.domain.model.RepoType
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reference 1 (Left Screen): "Installs" — Manage your installed repos & plugins.
 */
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
) = RepoThemeScopeHost { headerTextColor, headerSubtextColor ->
    RepoInstallsPageContent(
        state = state,
        headerTextColor = headerTextColor,
        headerSubtextColor = headerSubtextColor,
        onBack = onBack,
        onOpenPluginDownload = onOpenPluginDownload,
        onOpenRepoDetail = onOpenRepoDetail,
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
private fun RepoInstallsPageContent(
    state: SettingsUiState,
    headerTextColor: Color,
    headerSubtextColor: Color,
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
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()
    var showAddRepoDialog by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showHeaderMenu by remember { mutableStateOf(false) }

    val q = remember(searchQuery) { searchQuery.trim().lowercase(Locale.US) }
    val derivedInstalls by produceState(
        initialValue = InstallsDerivedState(),
        state.allNonStremioPlugins,
        state.pluginRepos,
        q
    ) {
        value = withContext(Dispatchers.Default) {
            val installed = state.allNonStremioPlugins.filter {
                it.installState == PluginInstallState.INSTALLED ||
                    it.installState == PluginInstallState.UPDATE_AVAILABLE
            }
            val repos = if (q.isEmpty()) {
                state.pluginRepos
            } else {
                state.pluginRepos.filter {
                    it.name.lowercase(Locale.US).contains(q) || it.url.lowercase(Locale.US).contains(q)
                }
            }
            val filteredInst = if (q.isEmpty()) {
                installed
            } else {
                installed.filter {
                    it.displayName.lowercase(Locale.US).contains(q) ||
                        it.description.lowercase(Locale.US).contains(q)
                }
            }
            InstallsDerivedState(
                installedPlugins = installed,
                filteredRepos = repos,
                filteredInstalled = filteredInst
            )
        }
    }
    val installedPlugins = derivedInstalls.installedPlugins
    val filteredRepos = derivedInstalls.filteredRepos
    val filteredInstalled = derivedInstalls.filteredInstalled

    WithoutPlatformOverscroll {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = navClearance + 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            flingBehavior = rememberKestrelFling()
        ) {
        item(key = "installs_header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassRoundOrbButton(
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack
                    )
                    Text(
                        text = "Installs",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = headerTextColor,
                        modifier = Modifier.weight(1f)
                    )
                    GlassRoundOrbButton(
                        icon = Icons.Outlined.Search,
                        contentDescription = "Search installs",
                        onClick = { showSearchBar = !showSearchBar }
                    )
                    Box {
                        GlassRoundOrbButton(
                            icon = Icons.Outlined.MoreVert,
                            contentDescription = "Repository actions",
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
                                    onOpenPluginDownload()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Add Repository", color = colors.textPrimary) },
                                onClick = {
                                    showHeaderMenu = false
                                    showAddRepoDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Refresh All Repos", color = colors.textPrimary) },
                                onClick = {
                                    showHeaderMenu = false
                                    onRefreshAll()
                                }
                            )
                        }
                    }
                }
                Text(
                    text = "Manage your installed repos & plugins",
                    fontSize = 13.5.sp,
                    color = headerSubtextColor,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }

        if (showSearchBar) {
            item(key = "installs_search") {
                RepoGlassSearchBar(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Filter repositories or installed plugins...",
                    onClear = { searchQuery = "" }
                )
            }
        }

        if (!state.actions.bannerMessage.isNullOrBlank()) {
            item(key = "installs_banner") {
                RepoStatusBanner(
                    message = state.actions.bannerMessage,
                    isError = state.actions.bannerIsError,
                    onDismiss = onDismissBanner
                )
            }
        }

        // Combined Stats Card: Repositories | Installed Plugins
        item(key = "installs_stats") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .kestrelSettingsGlass(tokens = liquid, cornerRadius = 22.dp, elevated = true)
                    .padding(vertical = 18.dp, horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.accentDim),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderOpen,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = state.pluginRepos.size.toString(),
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
                        .height(44.dp)
                        .background(colors.borderSubtle)
                )
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF4ADE80).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Extension,
                            contentDescription = null,
                            tint = Color(0xFF4ADE80),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = installedPlugins.size.toString(),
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

        // 3 Pill Buttons: Refresh | Update All | Uninstall All
        item(key = "installs_actions_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionGlassPill(
                    label = "Refresh",
                    icon = Icons.Outlined.Refresh,
                    busy = state.actions.isRefreshingAllRepos,
                    onClick = onRefreshAll,
                    modifier = Modifier.weight(1f)
                )
                ActionGlassPill(
                    label = "Update All",
                    icon = Icons.Outlined.SystemUpdate,
                    busy = state.actions.isUpdatingAllPlugins,
                    onClick = onUpdateAll,
                    modifier = Modifier.weight(1f)
                )
                ActionGlassPill(
                    label = "Uninstall All",
                    icon = Icons.Outlined.DeleteOutline,
                    busy = state.actions.isUninstallingAllPlugins,
                    accentTint = Color(0xFFEF4444),
                    onClick = onUninstallAll,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Repositories Header
        item(key = "repos_section_header") {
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

        items(filteredRepos, key = { "repo_${it.id}" }, contentType = { "repo_row" }) { repo ->
            val pluginCount = state.pluginCountByRepo[repo.id] ?: 0
            val repoBusy = repo.id in state.actions.refreshingRepoIds || repo.id in state.actions.installingRepoIds
            var repoMenuOpen by remember { mutableStateOf(false) }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, fast = true)
                    .clickable { onOpenRepoDetail(repo.id) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RepoLogoBadge(repoName = repo.name, repoType = repo.type, iconUrl = repo.iconUrl)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = repo.name,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = repo.url,
                        fontSize = 11.5.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$pluginCount plugins • ${repo.type.ecosystemAppName}",
                        fontSize = 11.5.sp,
                        color = colors.accent
                    )
                }
                Box {
                    GlassRoundOrbButton(
                        icon = Icons.Outlined.MoreVert,
                        contentDescription = "Repository options",
                        busy = repoBusy,
                        sizeDp = 36.dp,
                        onClick = { repoMenuOpen = true }
                    )
                    DropdownMenu(
                        expanded = repoMenuOpen,
                        onDismissRequest = { repoMenuOpen = false },
                        containerColor = colors.surfaceLow
                    ) {
                        DropdownMenuItem(
                            text = { Text("Open Repository", color = colors.textPrimary) },
                            onClick = {
                                repoMenuOpen = false
                                onOpenRepoDetail(repo.id)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Refresh Manifest", color = colors.textPrimary) },
                            onClick = {
                                repoMenuOpen = false
                                onRefreshRepo(repo.id)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Install All ($pluginCount)", color = colors.textPrimary) },
                            onClick = {
                                repoMenuOpen = false
                                onInstallAllInRepo(repo.id)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Remove Repository", color = Color(0xFFEF4444)) },
                            onClick = {
                                repoMenuOpen = false
                                onDeleteRepo(repo.id)
                            }
                        )
                    }
                }
            }
        }

        // Installed Plugins Header + See All ->
        item(key = "installed_plugins_header") {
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
                    tint = Color(0xFF4ADE80),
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
                        .clickable(onClick = onOpenPluginDownload)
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
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colors.textPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        if (filteredInstalled.isEmpty()) {
            item(key = "installed_empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp)
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "No plugins installed yet",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Tap See All above to browse and install plugins from your repositories.",
                        fontSize = 12.5.sp,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(filteredInstalled.take(8), key = { "inst_${it.id}" }, contentType = { "installed_plugin_row" }) { plugin ->
                val busy = plugin.id in state.actions.busyPluginIds
                val canConfigure = plugin.id in state.configurablePluginIds
                var menuOpen by remember { mutableStateOf(false) }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, fast = true)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PluginIconBadge(iconUrl = plugin.iconUrl, fallbackTitle = plugin.displayName)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = plugin.displayName,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = plugin.description.ifBlank {
                                "${state.repoNameById[plugin.repoId].orEmpty()} provider"
                            },
                            fontSize = 12.sp,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (plugin.installState == PluginInstallState.UPDATE_AVAILABLE) {
                                    colors.accentDim
                                } else {
                                    colors.surfaceHigh
                                }
                            )
                            .border(
                                1.dp,
                                if (plugin.installState == PluginInstallState.UPDATE_AVAILABLE) {
                                    colors.accent
                                } else {
                                    colors.borderSubtle
                                },
                                CircleShape
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "v${plugin.version}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (plugin.installState == PluginInstallState.UPDATE_AVAILABLE) colors.accent else colors.textSecondary
                        )
                    }
                    Box {
                        GlassRoundOrbButton(
                            icon = Icons.Outlined.MoreVert,
                            contentDescription = "Plugin options",
                            busy = busy,
                            sizeDp = 34.dp,
                            onClick = { menuOpen = true }
                        )
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            containerColor = colors.surfaceLow
                        ) {
                            if (plugin.installState == PluginInstallState.UPDATE_AVAILABLE) {
                                DropdownMenuItem(
                                    text = { Text("Update Plugin", color = colors.accent) },
                                    onClick = {
                                        menuOpen = false
                                        onInstallOrUpdatePlugin(plugin)
                                    }
                                )
                            }
                            if (canConfigure) {
                                DropdownMenuItem(
                                    text = { Text("Provider Settings", color = colors.textPrimary) },
                                    onClick = {
                                        menuOpen = false
                                        onOpenPluginSettings(plugin)
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (plugin.isEnabled) "Disable" else "Enable",
                                        color = colors.textPrimary
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    onTogglePluginEnabled(plugin.id, !plugin.isEnabled)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Uninstall", color = Color(0xFFEF4444)) },
                                onClick = {
                                    menuOpen = false
                                    onUninstallPlugin(plugin.id)
                                }
                            )
                        }
                    }
                }
            }
        }

        // Built Into Kestrel (Unified Main-App-Architecture Engines)
        if (state.builtInEngines.isNotEmpty()) {
            item(key = "built_in_engines_section") {
                var expanded by remember { mutableStateOf(false) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, fast = true)
                        .clickable { expanded = !expanded }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Built into the app • ${state.builtInEngines.size}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "CloudStream, Aniyomi/Mihon, Echo, Seanime, Suwatte, Paperback, Aidoku, LNReader, IReader & QuickJS",
                                fontSize = 11.5.sp,
                                color = colors.textSecondary,
                                maxLines = if (expanded) 3 else 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = if (expanded) "Hide" else "View",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.accent
                        )
                    }
                    if (expanded) {
                        state.builtInEngines.forEach { engine ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.surface.copy(alpha = 0.6f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = engine.name,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "${engine.version} · ${engine.description}",
                                    fontSize = 11.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // + Add Repository CTA Pill
        item(key = "add_repo_cta") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(CircleShape)
                    .kestrelSettingsGlass(tokens = liquid, cornerRadius = 27.dp, elevated = true)
                    .clickable { showAddRepoDialog = true },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Add Repository",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
            }
        }
    }
    }

    if (showAddRepoDialog) {
        AlertDialog(
            onDismissRequest = { showAddRepoDialog = false },
            containerColor = colors.surfaceLow,
            title = {
                Text(
                    text = "Add Repository",
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Paste a CloudStream, Echo, Seanime, Nuvio, Vega, Zangetsu, SkyStream, or Hikari repository URL or shortcode.",
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                    OutlinedTextField(
                        value = state.actions.pluginRepoInput,
                        onValueChange = onRepoInputChanged,
                        singleLine = true,
                        placeholder = { Text("https://... / repo.json", color = colors.textSecondary) },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedContainerColor = colors.surface,
                            unfocusedContainerColor = colors.surface
                        ),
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
                    enabled = state.actions.pluginRepoInput.isNotBlank() && !state.actions.isAddingPluginRepo,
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
 * Dedicated Repository Detail Screen opened when clicking any repository card.
 */
@Composable
internal fun RepoDetailPage(
    state: SettingsUiState,
    repo: RepoConfig,
    onBack: () -> Unit,
    onRefreshRepo: () -> Unit,
    onInstallAll: () -> Unit,
    onInstallOrUpdatePlugin: (PluginMetadata) -> Unit,
    onUninstallPlugin: (String) -> Unit,
    onOpenPluginSettings: (PluginMetadata) -> Unit,
    onDismissBanner: () -> Unit,
    onTestPlugin: (PluginMetadata) -> Unit = {}
) = RepoThemeScopeHost { headerTextColor, headerSubtextColor ->
    RepoDetailPageContent(
        state = state,
        repo = repo,
        headerTextColor = headerTextColor,
        headerSubtextColor = headerSubtextColor,
        onBack = onBack,
        onRefreshRepo = onRefreshRepo,
        onInstallAll = onInstallAll,
        onInstallOrUpdatePlugin = onInstallOrUpdatePlugin,
        onUninstallPlugin = onUninstallPlugin,
        onOpenPluginSettings = onOpenPluginSettings,
        onDismissBanner = onDismissBanner,
        onTestPlugin = onTestPlugin
    )
}

@Composable
private fun RepoDetailPageContent(
    state: SettingsUiState,
    repo: RepoConfig,
    headerTextColor: Color,
    headerSubtextColor: Color,
    onBack: () -> Unit,
    onRefreshRepo: () -> Unit,
    onInstallAll: () -> Unit,
    onInstallOrUpdatePlugin: (PluginMetadata) -> Unit,
    onUninstallPlugin: (String) -> Unit,
    onOpenPluginSettings: (PluginMetadata) -> Unit,
    onDismissBanner: () -> Unit,
    onTestPlugin: (PluginMetadata) -> Unit = {}
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()
    var searchQuery by remember { mutableStateOf("") }
    val q = remember(searchQuery) { searchQuery.trim().lowercase(Locale.US) }
    val listState = rememberLazyListState()
    var visibleLimit by remember(repo.id, q) { mutableIntStateOf(36) }

    val detailState by produceState(
        initialValue = RepoDetailDerivedState(),
        state.allNonStremioPlugins,
        repo.id,
        repo.name,
        q
    ) {
        value = withContext(Dispatchers.Default) {
            val filtered = state.allNonStremioPlugins.filter { plugin ->
                plugin.repoId == repo.id && (
                    q.isEmpty() ||
                        plugin.displayName.lowercase(Locale.US).contains(q) ||
                        plugin.description.lowercase(Locale.US).contains(q) ||
                        plugin.language.lowercase(Locale.US).contains(q)
                    )
            }
            RepoDetailDerivedState(
                rows = filtered.map { buildPluginRowUiModel(it, repo.name) },
                hasNotInstalled = filtered.any { it.installState == PluginInstallState.NOT_INSTALLED }
            )
        }
    }
    val visibleRows = remember(detailState.rows, visibleLimit) {
        if (detailState.rows.size <= visibleLimit) detailState.rows else detailState.rows.take(visibleLimit)
    }
    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= (visibleLimit - 10)
        }
    }
    LaunchedEffect(shouldLoadMore, detailState.rows.size) {
        if (shouldLoadMore && visibleLimit < detailState.rows.size) {
            visibleLimit += 40
        }
    }

    val refreshing = repo.id in state.actions.refreshingRepoIds
    val installingAll = repo.id in state.actions.installingRepoIds

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = navClearance + 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        flingBehavior = rememberKestrelFling()
    ) {
        item(key = "repo_detail_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassRoundOrbButton(
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = repo.name,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = headerTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${detailState.rows.size} plugin(s) • ${repo.type.name.lowercase(Locale.US)}",
                        fontSize = 12.5.sp,
                        color = colors.textSecondary
                    )
                }
                GlassRoundOrbButton(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = "Refresh repo",
                    busy = refreshing,
                    onClick = onRefreshRepo
                )
            }
        }

        if (!state.actions.bannerMessage.isNullOrBlank()) {
            item(key = "repo_detail_banner") {
                RepoStatusBanner(
                    message = state.actions.bannerMessage,
                    isError = state.actions.bannerIsError,
                    onDismiss = onDismissBanner
                )
            }
        }

        item(key = "repo_detail_summary_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, fast = true)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = repo.url,
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Button(
                    onClick = onInstallAll,
                    enabled = !installingAll && detailState.hasNotInstalled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent
                    )
                ) {
                    if (installingAll) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.onAccent)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = if (installingAll) "Installing plugins..." else "Install All Plugins",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        item(key = "repo_detail_search") {
            RepoGlassSearchBar(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Search inside ${repo.name}...",
                onClear = { searchQuery = "" }
            )
        }

        if (detailState.rows.isEmpty()) {
            item(key = "repo_detail_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, fast = true)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (q.isEmpty()) "No plugins published in this repository yet." else "No plugins match \"$searchQuery\".",
                        color = colors.textSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(
                items = visibleRows,
                key = { "rdp_${it.plugin.id}" },
                contentType = { "plugin_download_row" }
            ) { row ->
                PluginDownloadRowCard(
                    row = row,
                    busy = row.plugin.id in state.actions.busyPluginIds,
                    testing = row.plugin.id in state.actions.testingPluginIds,
                    testResult = state.actions.pluginTestResults[row.plugin.id],
                    canConfigure = row.plugin.id in state.configurablePluginIds,
                    onInstallOrUpdate = onInstallOrUpdatePlugin,
                    onUninstall = onUninstallPlugin,
                    onOpenSettings = onOpenPluginSettings,
                    onTest = onTestPlugin
                )
            }
        }
    }
}

/**
 * Reference 1 (Right Screen): "Plugin Download" — Explore & Install Plugins.
 */
@Composable
internal fun PluginDownloadPage(
    state: SettingsUiState,
    onBack: () -> Unit,
    onSearchChanged: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectLanguage: (String?) -> Unit,
    onSelectRepoFilter: (String?) -> Unit,
    onInstallOrUpdatePlugin: (PluginMetadata) -> Unit,
    onUninstallPlugin: (String) -> Unit,
    onOpenPluginSettings: (PluginMetadata) -> Unit,
    onDismissBanner: () -> Unit,
    onTestPlugin: (PluginMetadata) -> Unit = {}
) = RepoThemeScopeHost { headerTextColor, _ ->
    PluginDownloadPageContent(
        state = state,
        headerTextColor = headerTextColor,
        onBack = onBack,
        onSearchChanged = onSearchChanged,
        onSelectCategory = onSelectCategory,
        onSelectLanguage = onSelectLanguage,
        onSelectRepoFilter = onSelectRepoFilter,
        onInstallOrUpdatePlugin = onInstallOrUpdatePlugin,
        onUninstallPlugin = onUninstallPlugin,
        onOpenPluginSettings = onOpenPluginSettings,
        onDismissBanner = onDismissBanner,
        onTestPlugin = onTestPlugin
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PluginDownloadPageContent(
    state: SettingsUiState,
    headerTextColor: Color,
    onBack: () -> Unit,
    onSearchChanged: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectLanguage: (String?) -> Unit,
    onSelectRepoFilter: (String?) -> Unit,
    onInstallOrUpdatePlugin: (PluginMetadata) -> Unit,
    onUninstallPlugin: (String) -> Unit,
    onOpenPluginSettings: (PluginMetadata) -> Unit,
    onDismissBanner: () -> Unit,
    onTestPlugin: (PluginMetadata) -> Unit = {}
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()
    var showFilterSheet by remember { mutableStateOf(false) }

    val categories = remember { listOf("All", "Anime", "Movie", "Series", "Music") }
    val selectedCategory = state.actions.pluginDownloadCategory
    val selectedLanguage = state.actions.pluginDownloadLanguage

    val availableLanguages = state.availablePluginLanguages
    val rows = state.pluginDownloadRows
    val listState = rememberLazyListState()
    var visibleLimit by remember(
        state.actions.pluginSearchQuery,
        selectedCategory,
        selectedLanguage,
        state.actions.selectedPluginRepoId
    ) {
        mutableIntStateOf(24)
    }
    val visibleRows = remember(rows, visibleLimit) {
        if (rows.size <= visibleLimit) rows else rows.take(visibleLimit)
    }
    val groupedVisibleRows = remember(visibleRows) {
        visibleRows.groupBy { row ->
            row.plugin.repoType.ecosystemAppName to row.repoName.ifBlank { row.plugin.repoType.ecosystemAppName }
        }.entries.sortedWith(
            compareBy<Map.Entry<Pair<String, String>, List<PluginRowUiModel>>>(
                { it.key.first.lowercase(Locale.US) },
                { it.key.second.lowercase(Locale.US) }
            )
        )
    }
    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= (visibleLimit - 8)
        }
    }
    LaunchedEffect(shouldLoadMore, rows.size) {
        if (shouldLoadMore && visibleLimit < rows.size) {
            visibleLimit += 24
        }
    }
    LaunchedEffect(selectedCategory, selectedLanguage, state.actions.selectedPluginRepoId) {
        if (listState.firstVisibleItemIndex > 2) {
            listState.scrollToItem(0)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = navClearance + 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        flingBehavior = rememberKestrelFling()
    ) {
        // Header: Circular Back Orb + "Plugin Download" + Circular Search Orb
        item(key = "pd_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassRoundOrbButton(
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack
                )
                Text(
                    text = "Plugin Download",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = headerTextColor,
                    modifier = Modifier.weight(1f)
                )
                GlassRoundOrbButton(
                    icon = Icons.Outlined.FilterList,
                    contentDescription = "Filter plugins",
                    onClick = { showFilterSheet = true }
                )
            }
        }

        // Anime Promo Banner Card (Explore & Install Plugins)
        item(key = "pd_promo_banner") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(166.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF3B1D6E),
                                    Color(0xFF1E3A8A),
                                    Color(0xFF0EA5E9)
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xE608090F),
                                    Color(0x990A0B12),
                                    Color(0x22000000)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Explore & Install\nPlugins",
                        fontSize = 22.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Text(
                        text = "Enhance your experience\nwith amazing plugins",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = Color.White.copy(alpha = 0.84f)
                    )
                }
            }
        }

        if (!state.actions.bannerMessage.isNullOrBlank()) {
            item(key = "pd_banner") {
                RepoStatusBanner(
                    message = state.actions.bannerMessage,
                    isError = state.actions.bannerIsError,
                    onDismiss = onDismissBanner
                )
            }
        }

        // Search plugins... + Filter Slider button
        item(key = "pd_search_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RepoGlassSearchBar(
                    value = state.actions.pluginSearchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = "Search plugins...",
                    onClear = { onSearchChanged("") },
                    modifier = Modifier.weight(1f)
                )
                GlassRoundOrbButton(
                    icon = Icons.Outlined.Tune,
                    contentDescription = "Repository & Language Filter",
                    sizeDp = 50.dp,
                    onClick = { showFilterSheet = true }
                )
            }
        }

        // Horizontal Category Filter Pills: All | Anime | Movie | Series
        item(key = "pd_categories") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { category ->
                    val selected = selectedCategory == category
                    Box(
                        modifier = Modifier
                            .height(38.dp)
                            .clip(CircleShape)
                            .then(
                                if (selected) {
                                    Modifier.background(colors.accent)
                                } else {
                                    Modifier.kestrelSettingsGlass(tokens = liquid, cornerRadius = 19.dp, fast = true)
                                }
                            )
                            .clickable { onSelectCategory(category) }
                            .padding(horizontal = 20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = category,
                            fontSize = 13.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) colors.onAccent else colors.textPrimary
                        )
                    }
                }
            }
        }

        if (rows.isEmpty()) {
            item(key = "pd_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, fast = true)
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No matching plugins found. Try clearing your filters or adding a repository.",
                        color = colors.textSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            groupedVisibleRows.forEach { (groupKey, groupRows) ->
                val (appName, repoLabel) = groupKey
                item(
                    key = "pd_group_${appName}_${repoLabel}",
                    contentType = "plugin_group_header"
                ) {
                    PluginEcosystemGroupHeader(
                        appName = appName,
                        repoName = repoLabel,
                        count = groupRows.size
                    )
                }
                items(
                    items = groupRows,
                    key = { "pd_item_${it.plugin.id}" },
                    contentType = { "plugin_download_row" }
                ) { row ->
                    PluginDownloadRowCard(
                        row = row,
                        busy = row.plugin.id in state.actions.busyPluginIds,
                        testing = row.plugin.id in state.actions.testingPluginIds,
                        testResult = state.actions.pluginTestResults[row.plugin.id],
                        canConfigure = row.plugin.id in state.configurablePluginIds,
                        onInstallOrUpdate = onInstallOrUpdatePlugin,
                        onUninstall = onUninstallPlugin,
                        onOpenSettings = onOpenPluginSettings,
                        onTest = onTestPlugin
                    )
                }
            }
        }
    }

    if (showFilterSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = sheetState,
            containerColor = Color(0xFF141418),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Filter Plugins",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )

                Text(
                    text = "Repository",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textSecondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterSheetChip(
                        label = "All Repos",
                        selected = state.actions.selectedPluginRepoId == null,
                        onClick = { onSelectRepoFilter(null) }
                    )
                    state.pluginRepos.forEach { repo ->
                        FilterSheetChip(
                            label = repo.name,
                            selected = state.actions.selectedPluginRepoId == repo.id,
                            onClick = { onSelectRepoFilter(repo.id) }
                        )
                    }
                }

                if (availableLanguages.isNotEmpty()) {
                    Text(
                        text = "Language",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterSheetChip(
                            label = "Any",
                            selected = selectedLanguage == null,
                            onClick = { onSelectLanguage(null) }
                        )
                        availableLanguages.forEach { lang ->
                            FilterSheetChip(
                                label = lang,
                                selected = selectedLanguage.equals(lang, ignoreCase = true),
                                onClick = { onSelectLanguage(lang) }
                            )
                        }
                    }
                }

                Button(
                    onClick = { showFilterSheet = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent
                    )
                ) {
                    Text("Apply Filters", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Immutable
private data class InstallsDerivedState(
    val installedPlugins: List<PluginMetadata> = emptyList(),
    val filteredRepos: List<RepoConfig> = emptyList(),
    val filteredInstalled: List<PluginMetadata> = emptyList()
)

@Immutable
private data class RepoDetailDerivedState(
    val rows: List<PluginRowUiModel> = emptyList(),
    val hasNotInstalled: Boolean = false
)

private fun buildPluginRowUiModel(
    plugin: PluginMetadata,
    repoName: String
): PluginRowUiModel {
    val isInstalled = plugin.installState == PluginInstallState.INSTALLED
    val hasUpdate = plugin.installState == PluginInstallState.UPDATE_AVAILABLE
    val hasError = !plugin.lastError.isNullOrBlank()
    val metaText = if (hasError) {
        plugin.lastError.orEmpty()
    } else {
        buildList {
            if (plugin.tvTypes.isNotEmpty()) add(plugin.tvTypes.take(2).joinToString(" • "))
            add("v${plugin.version}")
            if (plugin.language.isNotBlank()) add(plugin.language.uppercase(Locale.US))
            if (repoName.isNotBlank()) add(repoName)
        }.joinToString(" • ")
    }
    val subtitle = plugin.description.ifBlank { "${plugin.repoType.ecosystemAppName} provider" }
    return PluginRowUiModel(
        plugin = plugin,
        repoName = repoName,
        subtitle = subtitle,
        metaText = metaText,
        isInstalled = isInstalled,
        hasUpdate = hasUpdate,
        hasError = hasError
    )
}

@Composable
private fun PluginDownloadRowCard(
    row: PluginRowUiModel,
    busy: Boolean,
    testing: Boolean = false,
    testResult: PluginTestResult? = null,
    canConfigure: Boolean,
    onInstallOrUpdate: (PluginMetadata) -> Unit,
    onUninstall: (String) -> Unit,
    onOpenSettings: (PluginMetadata) -> Unit,
    onTest: (PluginMetadata) -> Unit = {}
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val plugin = row.plugin
    val isInstalled = row.isInstalled
    val hasUpdate = row.hasUpdate
    val hasError = row.hasError

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, fast = true)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PluginIconBadge(iconUrl = plugin.iconUrl, fallbackTitle = plugin.displayName)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = plugin.displayName,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = row.subtitle,
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = row.metaText,
                    fontSize = 11.sp,
                    color = if (hasError) Color(0xFFEF4444) else colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isInstalled && canConfigure) {
                GlassRoundOrbButton(
                    icon = Icons.Outlined.Settings,
                    contentDescription = "Plugin Settings",
                    sizeDp = 36.dp,
                    onClick = { onOpenSettings(plugin) }
                )
            }
            // CloudStream-style Test button (works for both installed & uninstalled providers!)
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        when {
                            testResult?.passed == true -> Color(0x2238BDF8)
                            testResult?.passed == false -> Color(0x28EF4444)
                            else -> colors.surfaceHigh.copy(alpha = 0.72f)
                        }
                    )
                    .border(
                        1.dp,
                        when {
                            testResult?.passed == true -> Color(0xFF38BDF8).copy(alpha = 0.65f)
                            testResult?.passed == false -> Color(0xFFEF4444).copy(alpha = 0.65f)
                            else -> colors.borderSubtle
                        },
                        CircleShape
                    )
                    .clickable(enabled = !testing && !busy) { onTest(plugin) }
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                if (testing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.accent
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = "Test provider",
                            tint = when {
                                testResult?.passed == true -> Color(0xFF38BDF8)
                                testResult?.passed == false -> Color(0xFFEF4444)
                                else -> colors.textPrimary
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Test",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                testResult?.passed == true -> Color(0xFF38BDF8)
                                testResult?.passed == false -> Color(0xFFEF4444)
                                else -> colors.textPrimary
                            }
                        )
                    }
                }
            }
            // Install / Installed / Update action button
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        when {
                            hasError -> Color(0x33EF4444)
                            hasUpdate -> colors.accentDim
                            isInstalled -> Color(0x224ADE80)
                            else -> colors.surfaceHigh.copy(alpha = 0.72f)
                        }
                    )
                    .border(
                        1.dp,
                        when {
                            hasError -> Color(0xFFEF4444)
                            hasUpdate -> colors.accent
                            isInstalled -> Color(0xFF4ADE80).copy(alpha = 0.55f)
                            else -> colors.borderSubtle
                        },
                        CircleShape
                    )
                    .clickable(enabled = !busy) {
                        if (isInstalled) onUninstall(plugin.id) else onInstallOrUpdate(plugin)
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.accent
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                hasError -> Icons.Outlined.Refresh
                                isInstalled -> Icons.Outlined.Check
                                else -> Icons.Outlined.Download
                            },
                            contentDescription = null,
                            tint = when {
                                hasError -> Color(0xFFEF4444)
                                hasUpdate -> colors.accent
                                isInstalled -> Color(0xFF4ADE80)
                                else -> colors.textPrimary
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = when {
                                hasError -> "Retry"
                                hasUpdate -> "Update"
                                isInstalled -> "Installed"
                                else -> "Install"
                            },
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                hasError -> Color(0xFFEF4444)
                                hasUpdate -> colors.accent
                                isInstalled -> Color(0xFF4ADE80)
                                else -> colors.textPrimary
                            }
                        )
                    }
                }
            }
        }

        if (testResult != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (testResult.passed) Color(0x184ADE80) else Color(0x1AEF4444)
                    )
                    .border(
                        1.dp,
                        if (testResult.passed) Color(0xFF4ADE80).copy(alpha = 0.38f)
                        else Color(0xFFEF4444).copy(alpha = 0.42f),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Text(
                    text = testResult.summary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (testResult.passed) Color(0xFF4ADE80) else Color(0xFFF87171),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun GlassRoundOrbButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    busy: Boolean = false,
    sizeDp: androidx.compose.ui.unit.Dp = 42.dp
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(CircleShape)
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = sizeDp / 2f, elevated = true, fast = true)
            .clickable(enabled = !busy, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(17.dp),
                strokeWidth = 2.dp,
                color = colors.accent
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = colors.textPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ActionGlassPill(
    label: String,
    icon: ImageVector,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentTint: Color? = null
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    Row(
        modifier = modifier
            .height(42.dp)
            .clip(CircleShape)
            .kestrelSettingsGlass(
                tokens = liquid,
                cornerRadius = 21.dp,
                elevated = true,
                accentTint = accentTint,
                fast = true
            )
            .clickable(enabled = !busy, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = accentTint ?: colors.accent
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentTint ?: colors.textPrimary,
                modifier = Modifier.size(15.dp)
            )
        }
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = accentTint ?: colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PluginEcosystemGroupHeader(
    appName: String,
    repoName: String,
    count: Int
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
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
                fontSize = 15.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (repoName.isNotBlank() && !repoName.equals(appName, ignoreCase = true)) {
                Text(
                    text = repoName,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .kestrelSettingsGlass(tokens = liquid, cornerRadius = 50.dp, fast = true)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = count.toString(),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = colors.accent
            )
        }
    }
}

@Composable
private fun RepoLogoBadge(
    repoName: String,
    repoType: RepoType,
    iconUrl: String?
) {
    val tint = when (repoType) {
        RepoType.SKYSTREAM -> Color(0xFF0EA5E9)
        RepoType.HIKARI -> Color(0xFF6366F1)
        RepoType.ZANGETSU -> Color(0xFFEAB308)
        RepoType.VEGA -> Color(0xFFEF4444)
        RepoType.NUVIO -> Color(0xFFA855F7)
        RepoType.CLOUDSTREAM -> Color(0xFF3B82F6)
        RepoType.STREMIO -> Color(0xFF8B5CF6)
        RepoType.ANYMEX -> Color(0xFFF43F5E)
        RepoType.ECHO -> Color(0xFF8B5CF6)
        RepoType.SEANIME -> Color(0xFF06B6D4)
        RepoType.LEGADO -> Color(0xFFD97706)
        RepoType.HOME_SERVER -> Color(0xFF14B8A6)
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = 0.16f))
            .border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        val req = rememberKestrelImageRequest(iconUrl, emptyMap(), 96, 96)
        if (req != null) {
            AsyncImage(
                model = req,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = repoName.trim().take(1).uppercase(Locale.US).ifEmpty { "R" },
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = tint
            )
        }
    }
}

@Composable
private fun PluginIconBadge(
    iconUrl: String?,
    fallbackTitle: String
) {
    val colors = KestrelTheme.colors
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceHigh)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        val req = rememberKestrelImageRequest(iconUrl, emptyMap(), 96, 96)
        if (req != null) {
            AsyncImage(
                model = req,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = fallbackTitle.trim().take(1).uppercase(Locale.US).ifEmpty { "P" },
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = colors.accent
            )
        }
    }
}

@Composable
private fun RepoGlassSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(CircleShape)
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 25.dp, elevated = value.isNotEmpty(), fast = true)
    ) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxSize(),
            singleLine = true,
            textStyle = TextStyle(fontSize = 14.5.sp, color = colors.textPrimary),
            placeholder = {
                Text(
                    text = placeholder,
                    color = colors.textSecondary,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(19.dp)
                )
            },
            trailingIcon = {
                if (value.isNotEmpty()) {
                    IconButton(onClick = onClear) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {}),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = colors.accent
            )
        )
    }
}

@Composable
private fun FilterSheetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) colors.accentDim else colors.surface)
            .border(
                1.dp,
                if (selected) colors.accent else colors.borderSubtle,
                CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) colors.accent else colors.textPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun RepoStatusBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val accent = if (isError) Color(0xFFEF4444) else Color(0xFF4ADE80)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = message,
            fontSize = 13.sp,
            color = KestrelTheme.colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = "Dismiss",
            tint = KestrelTheme.colors.textSecondary,
            modifier = Modifier.size(16.dp)
        )
    }
}
