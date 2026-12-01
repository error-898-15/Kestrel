// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.TvModalFocusScope
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.PluginInstallState
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoConfig
import com.kestrel.domain.model.RepoType
import java.util.Locale

private val TvPluginGold = Color(0xFFFDE047)
private val TvPluginGoldBorder = Color(0xFFEAB308)
private val TvPluginCardBg = Color(0xFF1A1E25)
private val TvPluginCardFocusBg = Color(0xFF222731)
private val TvPluginPillBg = Color(0xFF2B303A)

@OptIn(ExperimentalLayoutApi::class)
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
    val repos = state.pluginRepos
    val visiblePlugins = state.filteredNonStremioPlugins
    val selectedRepoId = state.actions.selectedPluginRepoId
    val selectedRepo: RepoConfig? = remember(repos, selectedRepoId) {
        repos.firstOrNull { it.id == selectedRepoId }
    }
    val actionTargetRepo = selectedRepo ?: repos.firstOrNull()
    val pendingInstallCount = remember(visiblePlugins) {
        visiblePlugins.count {
            it.installState == PluginInstallState.NOT_INSTALLED ||
                it.installState == PluginInstallState.UPDATE_AVAILABLE ||
                it.installState == PluginInstallState.ERROR
        }
    }
    val isRefreshingTarget = actionTargetRepo?.id?.let { it in state.actions.refreshingRepoIds } == true
    val isInstallingAll = actionTargetRepo?.id?.let { it in state.actions.installingRepoIds } == true
    var showAddRepoDialog by remember { mutableStateOf(false) }

    val searchInputFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var searchFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF111317))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 36.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header Row matching reference screenshot
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.08f,
                                focusedBorderColor = Color.White,
                                focusedBackground = Color.White.copy(alpha = 0.18f),
                                unfocusedBackground = Color.White.copy(alpha = 0.08f),
                                onClick = onBack
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = selectedRepo?.name
                                ?: (repos.firstOrNull()?.name?.takeIf { repos.size == 1 }
                                    ?: "Repositories & Plugins"),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = selectedRepo?.url
                                ?: "${repos.size} repositories • ${state.enabledNonStremioCount} active providers",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "${visiblePlugins.size} plugins",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TvPluginGold
                    )
                    if (actionTargetRepo != null) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.08f,
                                    focusedBorderColor = Color.White,
                                    focusedBackground = Color.White.copy(alpha = 0.16f),
                                    unfocusedBackground = Color.White.copy(alpha = 0.07f),
                                    onClick = {
                                        if (selectedRepo != null) {
                                            onRefreshRepo(selectedRepo.id)
                                        } else {
                                            repos.forEach { onRefreshRepo(it.id) }
                                        }
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isRefreshingTarget) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = TvPluginGold
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Refresh",
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.05f,
                                focusedBorderColor = TvPluginGold,
                                focusedBackground = Color.White.copy(alpha = 0.18f),
                                unfocusedBackground = Color.White.copy(alpha = 0.09f),
                                onClick = { showAddRepoDialog = true }
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Add Repo",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                    if (selectedRepo != null) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.08f,
                                    focusedBorderColor = Color(0xFFFB7185),
                                    focusedBackground = Color(0xFF4C0519),
                                    unfocusedBackground = Color.White.copy(alpha = 0.07f),
                                    onClick = { onDeleteRepo(selectedRepo.id) }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Remove Repo",
                                tint = Color(0xFFFB7185),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Gold status banner matching "Installed Just4AnimeProvider (1 provider)"
            if (!state.actions.bannerMessage.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.actions.bannerMessage,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (state.actions.bannerIsError) Color(0xFFFB7185) else TvPluginGold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .tvFocusable(
                                shape = CircleShape,
                                focusedBorderColor = Color.White,
                                unfocusedBackground = Color.Transparent,
                                focusedBackground = Color.White.copy(alpha = 0.14f),
                                onClick = onDismissBanner
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Dismiss",
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Repo Selector + Filter Mode Row
            if (repos.size > 1 || state.allNonStremioPlugins.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (repos.size > 1) {
                        item(key = "tv_repo_all") {
                            TvPluginFilterPill(
                                label = "All Repos",
                                selected = selectedRepoId == null,
                                onClick = { onSelectRepoFilter(null) }
                            )
                        }
                        items(repos, key = { "tv_repo_${it.id}" }) { repo ->
                            TvPluginFilterPill(
                                label = repo.name,
                                selected = selectedRepoId == repo.id,
                                onClick = {
                                    onSelectRepoFilter(if (selectedRepoId == repo.id) null else repo.id)
                                }
                            )
                        }
                    }
                    item(key = "tv_mode_all") {
                        TvPluginFilterPill(
                            label = "All",
                            selected = state.actions.pluginFilterMode == PluginFilterMode.ALL,
                            onClick = { onSelectFilterMode(PluginFilterMode.ALL) }
                        )
                    }
                    item(key = "tv_mode_installed") {
                        TvPluginFilterPill(
                            label = "Installed",
                            selected = state.actions.pluginFilterMode == PluginFilterMode.INSTALLED,
                            onClick = { onSelectFilterMode(PluginFilterMode.INSTALLED) }
                        )
                    }
                    item(key = "tv_mode_updates") {
                        TvPluginFilterPill(
                            label = "Updates",
                            selected = state.actions.pluginFilterMode == PluginFilterMode.UPDATES,
                            onClick = { onSelectFilterMode(PluginFilterMode.UPDATES) }
                        )
                    }
                }
            }

            // Full-width "Search this repo..." bar matching screenshot
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .tvFocusable(
                        shape = RoundedCornerShape(24.dp),
                        focusedScale = 1.0f,
                        focusedBorderColor = TvPluginGoldBorder,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                        focusedBackground = Color(0xFF1F242D),
                        unfocusedBackground = Color(0xFF171A20),
                        onClick = {
                            searchInputFocusRequester.requestFocus()
                            keyboardController?.show()
                        }
                    )
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = if (searchFocused) TvPluginGold else Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(19.dp)
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (state.actions.pluginSearchQuery.isEmpty()) {
                        Text(
                            text = "Search this repo...",
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.55f)
                        )
                    }
                    BasicTextField(
                        value = state.actions.pluginSearchQuery,
                        onValueChange = onSearchChanged,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(TvPluginGold),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { keyboardController?.hide() },
                            onDone = { keyboardController?.hide() }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchInputFocusRequester)
                            .onFocusChanged { searchFocused = it.isFocused }
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyUp &&
                                    (event.key == Key.Enter || event.key == Key.NumPadEnter)
                                ) {
                                    keyboardController?.hide()
                                    true
                                } else {
                                    false
                                }
                            }
                    )
                }
                if (state.actions.pluginSearchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .tvFocusable(
                                shape = CircleShape,
                                focusedBorderColor = Color.White,
                                focusedBackground = Color.White.copy(alpha = 0.16f),
                                unfocusedBackground = Color.Transparent,
                                onClick = { onSearchChanged("") }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear search",
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            // Full-width outlined "Refresh all" pill (matching "Test all (3)" bar in screenshot)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .tvFocusable(
                        shape = RoundedCornerShape(23.dp),
                        focusedScale = 1.01f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.52f),
                        focusedBackground = Color.White.copy(alpha = 0.12f),
                        unfocusedBackground = Color.Transparent,
                        onClick = {
                            if (selectedRepo != null) {
                                onRefreshRepo(selectedRepo.id)
                            } else {
                                repos.forEach { onRefreshRepo(it.id) }
                            }
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isRefreshingTarget) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = TvPluginGold
                        )
                    }
                    Text(
                        text = if (selectedRepo != null) {
                            "Refresh ${selectedRepo.name} (${visiblePlugins.size})"
                        } else {
                            "Refresh all (${repos.size})"
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            // Full-width bright yellow "Install all (N)" pill matching screenshot
            if (actionTargetRepo != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .tvFocusable(
                            shape = RoundedCornerShape(24.dp),
                            focusedScale = 1.01f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = TvPluginGold,
                            focusedBackground = Color(0xFFFEF08A),
                            unfocusedBackground = TvPluginGold,
                            onClick = {
                                if (!isInstallingAll) {
                                    onInstallAllRepo(actionTargetRepo.id)
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isInstallingAll) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF141414)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                tint = Color(0xFF141414),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = if (isInstallingAll) {
                                "Installing all..."
                            } else {
                                "Install all ($pendingInstallCount)"
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF141414)
                        )
                    }
                }
            }

            // 2-Column Provider Cards Grid matching screenshot
            if (visiblePlugins.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Extension,
                            contentDescription = null,
                            tint = TvPluginGold,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = if (repos.isEmpty()) {
                                "No repositories added yet"
                            } else {
                                "No providers match your filter"
                            },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Select \"+ Add Repo\" above to install CloudStream, Vega, Nuvio, or SkyStream repositories.",
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(
                        items = visiblePlugins,
                        key = { idx, item -> "tv_plugin_${item.id}_$idx" }
                    ) { _, plugin ->
                        val repoName = state.repoNameById[plugin.repoId] ?: tvRepoTypeLabel(plugin.repoType)
                        val isBusy = plugin.id in state.actions.busyPluginIds ||
                            plugin.installState == PluginInstallState.INSTALLING
                        val isConfigurable = plugin.id in state.configurablePluginIds
                        TvPluginGridCard(
                            plugin = plugin,
                            repoName = repoName,
                            isBusy = isBusy,
                            isConfigurable = isConfigurable,
                            onInstallOrUpdate = { onInstallOrUpdatePlugin(plugin) },
                            onUninstall = { onUninstallPlugin(plugin.id) },
                            onToggleEnabled = { enabled -> onToggleEnabled(plugin.id, enabled) },
                            onOpenSettings = { onOpenSettings(plugin) }
                        )
                    }
                }
            }
        }

        if (showAddRepoDialog) {
            TvAddRepoDialog(
                repoInput = state.actions.pluginRepoInput,
                isAdding = state.actions.isAddingPluginRepo,
                onInputChanged = onRepoInputChanged,
                onSubmit = {
                    onAddRepo()
                    showAddRepoDialog = false
                },
                onDismiss = { showAddRepoDialog = false }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TvPluginGridCard(
    plugin: PluginMetadata,
    repoName: String,
    isBusy: Boolean,
    isConfigurable: Boolean,
    onInstallOrUpdate: () -> Unit,
    onUninstall: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenSettings: () -> Unit
) {
    val isInstalled = plugin.installState == PluginInstallState.INSTALLED ||
        plugin.installState == PluginInstallState.UPDATE_AVAILABLE
    val langBadge = remember(plugin.language) { tvLangBadge(plugin.language) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(16.dp),
                focusedScale = 1.02f,
                focusedBorderColor = TvPluginGoldBorder,
                unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                focusedBackground = TvPluginCardFocusBg,
                unfocusedBackground = TvPluginCardBg,
                onClick = {
                    when (plugin.installState) {
                        PluginInstallState.NOT_INSTALLED,
                        PluginInstallState.ERROR,
                        PluginInstallState.UPDATE_AVAILABLE -> if (!isBusy) onInstallOrUpdate()
                        PluginInstallState.INSTALLED -> onToggleEnabled(!plugin.isEnabled)
                        else -> Unit
                    }
                }
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top: Icon + Provider Name + Flag + Version/Repo subtitle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF101318)),
                contentAlignment = Alignment.Center
            ) {
                val iconRequest = rememberKestrelImageRequest(
                    url = plugin.iconUrl,
                    headers = emptyMap(),
                    width = 96,
                    height = 96
                )
                if (iconRequest != null) {
                    AsyncImage(
                        model = iconRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Extension,
                        contentDescription = null,
                        tint = TvPluginGold,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = plugin.displayName.ifBlank { plugin.internalName },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (langBadge.isNotBlank()) {
                        Text(text = langBadge, fontSize = 13.sp)
                    }
                }
                Text(
                    text = "v${plugin.version}  •  $repoName",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isInstalled) {
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = if (plugin.isEnabled) {
                                Color(0xFF4ADE80).copy(alpha = 0.55f)
                            } else {
                                Color.White.copy(alpha = 0.16f)
                            },
                            focusedBackground = if (plugin.isEnabled) Color(0xFF166534) else TvPluginPillBg,
                            unfocusedBackground = if (plugin.isEnabled) Color(0xFF14532D) else TvPluginPillBg,
                            onClick = { if (!isBusy) onToggleEnabled(!plugin.isEnabled) }
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (plugin.isEnabled) "Active" else "Off",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (plugin.isEnabled) Color(0xFF86EFAC) else Color.White.copy(alpha = 0.65f)
                    )
                }
            }
        }

        // Description
        Text(
            text = plugin.description.ifBlank {
                "Watch content from ${plugin.displayName.ifBlank { plugin.internalName }} ($repoName)"
            },
            fontSize = 12.5.sp,
            color = Color.White.copy(alpha = 0.78f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp
        )

        if (!plugin.lastError.isNullOrBlank()) {
            Text(
                text = plugin.lastError.orEmpty(),
                fontSize = 11.sp,
                color = Color(0xFFFB7185),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Bottom row: category pills on left, Install/Update/Uninstall/Settings on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val tags = plugin.tvTypes.ifEmpty { listOf(tvRepoTypeLabel(plugin.repoType)) }.take(3)
                tags.forEach { tag ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(TvPluginPillBg)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = tag,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.84f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isConfigurable && isInstalled) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .tvFocusable(
                                shape = RoundedCornerShape(10.dp),
                                focusedBorderColor = Color.White,
                                focusedBackground = Color.White.copy(alpha = 0.22f),
                                unfocusedBackground = TvPluginPillBg,
                                onClick = onOpenSettings
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Plugin Settings",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                when (plugin.installState) {
                    PluginInstallState.NOT_INSTALLED,
                    PluginInstallState.ERROR -> {
                        Box(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = RoundedCornerShape(10.dp),
                                    focusedScale = 1.05f,
                                    focusedBorderColor = Color.White,
                                    focusedBackground = TvPluginGold,
                                    unfocusedBackground = TvPluginPillBg,
                                    onClick = { if (!isBusy) onInstallOrUpdate() }
                                )
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = if (plugin.installState == PluginInstallState.ERROR) "Retry" else "+ Install",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    PluginInstallState.INSTALLING -> {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(TvPluginPillBg)
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 2.dp,
                                color = TvPluginGold
                            )
                            Text(
                                text = "Installing",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }

                    PluginInstallState.UPDATE_AVAILABLE -> {
                        Box(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = RoundedCornerShape(10.dp),
                                    focusedScale = 1.05f,
                                    focusedBorderColor = Color.White,
                                    focusedBackground = Color(0xFFFEF08A),
                                    unfocusedBackground = TvPluginGold,
                                    onClick = { if (!isBusy) onInstallOrUpdate() }
                                )
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "Update",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF141414)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .tvFocusable(
                                    shape = RoundedCornerShape(10.dp),
                                    focusedBorderColor = Color(0xFFFB7185),
                                    focusedBackground = Color(0xFF4C0519),
                                    unfocusedBackground = TvPluginPillBg,
                                    onClick = onUninstall
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Uninstall",
                                tint = Color(0xFFFB7185),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    PluginInstallState.INSTALLED -> {
                        Box(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = RoundedCornerShape(10.dp),
                                    focusedScale = 1.05f,
                                    focusedBorderColor = Color(0xFFFB7185),
                                    focusedBackground = Color(0xFF4C0519),
                                    unfocusedBackground = TvPluginPillBg,
                                    onClick = onUninstall
                                )
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "Uninstall",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFFB7185)
                            )
                        }
                    }

                    PluginInstallState.UNSUPPORTED_API -> {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(TvPluginPillBg.copy(alpha = 0.5f))
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "API v${plugin.apiVersion}",
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.45f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvPluginFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.04f,
                focusedBorderColor = TvPluginGoldBorder,
                unfocusedBorderColor = if (selected) TvPluginGold else Color.White.copy(alpha = 0.16f),
                focusedBackground = if (selected) TvPluginGold else TvPluginCardFocusBg,
                unfocusedBackground = if (selected) TvPluginGold else TvPluginCardBg,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Color(0xFF141414) else Color.White
        )
    }
}

@Composable
private fun TvAddRepoDialog(
    repoInput: String,
    isAdding: Boolean,
    onInputChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    val inputFocus = remember { FocusRequester() }
    TvModalFocusScope(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f)),
        initialFocus = inputFocus,
        contentAlignment = Alignment.Center,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.56f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF1A1E25))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Add Repository",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = "Enter a CloudStream, Vega, Zangetsu, SkyStream, Hikari, Nuvio URL, or shortcode (e.g. megarepo).",
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.72f)
            )
            OutlinedTextField(
                value = repoInput,
                onValueChange = onInputChanged,
                singleLine = true,
                placeholder = { Text("https://... or shortcode (megarepo)", color = Color.White.copy(alpha = 0.45f)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TvPluginGold,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = TvPluginGold
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(inputFocus)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedBorderColor = Color.White,
                            focusedBackground = Color.White.copy(alpha = 0.16f),
                            unfocusedBackground = TvPluginPillBg,
                            onClick = onDismiss
                        )
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text("Cancel", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedBorderColor = Color.White,
                            focusedBackground = Color(0xFFFEF08A),
                            unfocusedBackground = TvPluginGold,
                            onClick = { if (repoInput.isNotBlank() && !isAdding) onSubmit() }
                        )
                        .padding(horizontal = 22.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = if (isAdding) "Adding..." else "Install Repo",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF141414)
                    )
                }
            }
        }
    }
}

private fun tvRepoTypeLabel(type: RepoType): String = when (type) {
    RepoType.CLOUDSTREAM -> "CloudStream"
    RepoType.NUVIO -> "Nuvio"
    RepoType.STREMIO -> "Stremio"
    RepoType.VEGA -> "Vega"
    RepoType.ZANGETSU -> "Zangetsu"
    RepoType.SKYSTREAM -> "SkyStream"
    RepoType.HIKARI -> "Hikari"
}

private fun tvLangBadge(language: String): String {
    return when (language.trim().lowercase(Locale.US)) {
        "hi", "in", "hindi" -> "🇮🇳"
        "en", "us" -> "🇺🇸"
        "uk", "gb" -> "🇬🇧"
        "ja", "jp" -> "🇯🇵"
        "ko", "kr" -> "🇰🇷"
        "es" -> "🇪🇸"
        "fr" -> "🇫🇷"
        "de" -> "🇩🇪"
        "pt", "br" -> "🇧🇷"
        "id" -> "🇮🇩"
        "ar" -> "🇸🇦"
        "tr" -> "🇹🇷"
        else -> language.trim().uppercase(Locale.US).take(3)
    }
}
