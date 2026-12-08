// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import android.annotation.SuppressLint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.TvModalFocusScope
import com.kestrel.core.designsystem.WithoutPlatformOverscroll
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.ProviderSettingField
import com.kestrel.domain.model.ProviderSettingType
import com.kestrel.domain.model.ProviderSettingsUiTarget
import java.util.Locale

enum class UnifiedRepoTab {
    REPOSITORIES,
    INSTALLED
}

@Immutable
data class UnifiedRepoCardItem(
    val id: String,
    val name: String,
    val url: String,
    val countLabel: String,
    val versionLabel: String = "v1.0.0",
    val iconUrl: String? = null,
    val isRefreshing: Boolean = false,
    val isInstallingAll: Boolean = false,
    val canInstallAll: Boolean = true,
    val canDelete: Boolean = true
)

@Immutable
data class UnifiedCatalogCardItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val description: String,
    val typeLabel: String,
    val versionLabel: String,
    val installedOnLabel: String,
    val sizeLabel: String,
    val repoName: String,
    val packageName: String,
    val iconUrl: String? = null,
    val badges: List<String> = emptyList(),
    val categoryTags: List<String> = emptyList(),
    val isInstalled: Boolean = false,
    val isEnabled: Boolean = true,
    val hasUpdate: Boolean = false,
    val isBusy: Boolean = false,
    val isConfigurable: Boolean = true,
    val canDisable: Boolean = true,
    val canDelete: Boolean = true
)

private val UnifiedViolet = Color(0xFF6D4AFF)
private val UnifiedVioletDeep = Color(0xFF5333E8)
private val UnifiedGreenBg = Color(0xFF133A28)
private val UnifiedGreenText = Color(0xFF4ADE80)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnifiedRepoPluginsScaffold(
    pageTitle: String,
    exploreSubtitle: String,
    manageSubtitle: String,
    repositoriesTabLabel: String = "Repositories",
    itemsTabLabel: String = "Plugins",
    installedSectionTitle: String = "Installed",
    rightSectionTitle: String = "Plugins",
    headerIcon: ImageVector = Icons.Outlined.Extension,
    isTvLayout: Boolean,
    initialTab: UnifiedRepoTab = UnifiedRepoTab.REPOSITORIES,
    repositories: List<UnifiedRepoCardItem>,
    catalogItems: List<UnifiedCatalogCardItem>,
    categories: List<String>,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    selectedRepoId: String?,
    onSelectRepoFilter: (String?) -> Unit,
    bannerMessage: String? = null,
    bannerIsError: Boolean = false,
    onDismissBanner: () -> Unit = {},
    addRepoTitle: String = "Add Repository",
    addRepoPlaceholder: String = "https://.../repo.json",
    addRepoInput: String,
    isAddingRepo: Boolean = false,
    onAddRepoInputChange: (String) -> Unit,
    onSubmitAddRepo: () -> Unit,
    onRefreshAll: () -> Unit,
    onUpdateAll: () -> Unit,
    updateAllLabel: String = "Update All",
    onUninstallAll: () -> Unit,
    uninstallAllLabel: String = "Uninstall All",
    onRefreshRepo: (String) -> Unit,
    onInstallAllInRepo: (String) -> Unit,
    onDeleteRepo: (String) -> Unit,
    onInstallOrUpdateItem: (UnifiedCatalogCardItem) -> Unit,
    onUninstallItem: (UnifiedCatalogCardItem) -> Unit,
    onToggleEnabledItem: (UnifiedCatalogCardItem, Boolean) -> Unit,
    onOpenSettingsItem: (UnifiedCatalogCardItem) -> Unit,
    onCheckUpdatesOrTestItem: (UnifiedCatalogCardItem) -> Unit = onInstallOrUpdateItem,
    checkUpdateLabel: String = "Check Updates",
    extraDetailContent: (@Composable (UnifiedCatalogCardItem) -> Unit)? = null,
    onBack: () -> Unit
) {
    val colors = KestrelTheme.colors
    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var showAddRepoModal by remember { mutableStateOf(false) }
    var showSearchField by remember { mutableStateOf(false) }
    var showFilterStrip by remember { mutableStateOf(true) }

    val installedItems = remember(catalogItems) { catalogItems.filter { it.isInstalled } }
    val updatesCount = remember(installedItems) { installedItems.count { it.hasUpdate } }
    var selectedInstalledId by remember(installedItems.map { it.id }) {
        mutableStateOf(installedItems.firstOrNull()?.id)
    }
    val selectedInstalledItem = remember(installedItems, selectedInstalledId) {
        installedItems.firstOrNull { it.id == selectedInstalledId } ?: installedItems.firstOrNull()
    }

    val filteredCatalog = remember(catalogItems, searchQuery, selectedCategory, selectedRepoId, repositories) {
        val q = searchQuery.trim().lowercase(Locale.US)
        val selectedRepoName = selectedRepoId?.let { rid -> repositories.firstOrNull { it.id == rid }?.name }
        catalogItems.filter { item ->
            val matchesRepo = selectedRepoName == null || item.repoName.equals(selectedRepoName, ignoreCase = true)
            val matchesCat = selectedCategory.equals("All", ignoreCase = true) ||
                item.categoryTags.any { it.equals(selectedCategory, ignoreCase = true) } ||
                item.badges.any { it.equals(selectedCategory, ignoreCase = true) } ||
                item.typeLabel.equals(selectedCategory, ignoreCase = true)
            val matchesQuery = q.isEmpty() ||
                item.title.lowercase(Locale.US).contains(q) ||
                item.subtitle.lowercase(Locale.US).contains(q) ||
                item.description.lowercase(Locale.US).contains(q) ||
                item.repoName.lowercase(Locale.US).contains(q) ||
                item.badges.any { it.lowercase(Locale.US).contains(q) }
            matchesRepo && matchesCat && matchesQuery
        }
    }

    val filteredInstalled = remember(installedItems, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) installedItems
        else installedItems.filter {
            it.title.lowercase(Locale.US).contains(q) ||
                it.subtitle.lowercase(Locale.US).contains(q) ||
                it.repoName.lowercase(Locale.US).contains(q)
        }
    }

    val navBottomPadding = if (isTvLayout) 22.dp else kestrelNavClearance() + 18.dp
    val outerBg = if (colors.isLightTheme) Color(0xFFF3F4F9) else Color(0xFF0D0F14)
    val cardBg = if (colors.isLightTheme) Color.White else Color(0xFF151821)
    val cardAltBg = if (colors.isLightTheme) Color(0xFFF7F8FC) else Color(0xFF1B1F2B)
    val borderCol = if (colors.isLightTheme) Color(0xFFE4E6F0) else Color.White.copy(alpha = 0.08f)
    val textMain = if (colors.isLightTheme) Color(0xFF11131A) else Color.White
    val textSub = if (colors.isLightTheme) Color(0xFF5D6375) else Color(0xFFA6ACBE)

    BackHandler {
        if (showAddRepoModal) {
            showAddRepoModal = false
        } else {
            onBack()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(outerBg)
            .then(if (isTvLayout) Modifier else Modifier.statusBarsPadding())
    ) {
        val isWideTwoPane = isTvLayout || maxWidth >= 600.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = if (isTvLayout) 28.dp else 14.dp,
                    end = if (isTvLayout) 28.dp else 14.dp,
                    top = if (isTvLayout) 18.dp else 10.dp,
                    bottom = navBottomPadding
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Unified Header Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    UnifiedFocusActionChip(
                        isTvLayout = isTvLayout,
                        shape = CircleShape,
                        backgroundColor = cardBg,
                        borderColor = borderCol,
                        onClick = onBack,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back",
                                tint = textMain,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.linearGradient(listOf(UnifiedViolet, UnifiedVioletDeep))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = headerIcon,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pageTitle,
                            color = textMain,
                            fontSize = if (isTvLayout) 21.sp else 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (activeTab == UnifiedRepoTab.REPOSITORIES) exploreSubtitle else manageSubtitle,
                            color = textSub,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Segmented Repositories | Plugins/Installed Toggle
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(cardBg)
                        .border(1.dp, borderCol, CircleShape)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    UnifiedSegmentedTabButton(
                        label = repositoriesTabLabel,
                        selected = activeTab == UnifiedRepoTab.REPOSITORIES,
                        isTvLayout = isTvLayout,
                        textMain = textMain,
                        onClick = { activeTab = UnifiedRepoTab.REPOSITORIES }
                    )
                    UnifiedSegmentedTabButton(
                        label = itemsTabLabel,
                        selected = activeTab == UnifiedRepoTab.INSTALLED,
                        isTvLayout = isTvLayout,
                        textMain = textMain,
                        onClick = { activeTab = UnifiedRepoTab.INSTALLED }
                    )
                }

                if (isWideTwoPane) {
                    Spacer(modifier = Modifier.width(12.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UnifiedFocusActionChip(
                            isTvLayout = isTvLayout,
                            shape = CircleShape,
                            backgroundColor = cardBg,
                            borderColor = borderCol,
                            onClick = { showSearchField = !showSearchField },
                            modifier = Modifier.height(38.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Outlined.Search, contentDescription = "Search", tint = textMain, modifier = Modifier.size(16.dp))
                                Text(
                                    text = if (searchQuery.isNotBlank()) searchQuery else "Search...",
                                    color = if (searchQuery.isNotBlank()) textMain else textSub,
                                    fontSize = 12.5.sp,
                                    maxLines = 1
                                )
                            }
                        }

                        UnifiedFocusActionChip(
                            isTvLayout = isTvLayout,
                            shape = RoundedCornerShape(11.dp),
                            backgroundColor = cardBg,
                            borderColor = borderCol,
                            onClick = { showFilterStrip = !showFilterStrip },
                            modifier = Modifier.height(38.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Outlined.Tune, contentDescription = "Filter", tint = textMain, modifier = Modifier.size(16.dp))
                                Text("Filter", color = textMain, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }

            if (!bannerMessage.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (bannerIsError) colors.statusErrorDim else colors.accentDim)
                        .border(1.dp, if (bannerIsError) colors.statusError else colors.accentBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = bannerMessage,
                        color = textMain,
                        fontSize = 12.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissBanner, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Dismiss", tint = textSub, modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (showSearchField && isWideTwoPane) {
                UnifiedSearchInputBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    cardBg = cardBg,
                    borderCol = borderCol,
                    textMain = textMain,
                    textSub = textSub,
                    placeholder = "Search $pageTitle..."
                )
            }

            // Main 2-Pane Split Layout (TV & Tablet/Landscape) or Adaptive Compact Layout (Portrait Phone)
            if (isWideTwoPane) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // LEFT PANE
                    Column(
                        modifier = Modifier
                            .weight(0.37f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(18.dp))
                            .background(cardBg)
                            .border(1.dp, borderCol, RoundedCornerShape(18.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (activeTab == UnifiedRepoTab.REPOSITORIES) {
                            RepositoriesLeftPaneContent(
                                repositories = repositories,
                                installedCount = installedItems.size,
                                selectedRepoId = selectedRepoId,
                                onSelectRepoFilter = onSelectRepoFilter,
                                isTvLayout = isTvLayout,
                                cardAltBg = cardAltBg,
                                borderCol = borderCol,
                                textMain = textMain,
                                textSub = textSub,
                                updateAllLabel = updateAllLabel,
                                uninstallAllLabel = uninstallAllLabel,
                                addRepoTitle = addRepoTitle,
                                onRefreshAll = onRefreshAll,
                                onUpdateAll = onUpdateAll,
                                onUninstallAll = onUninstallAll,
                                onRefreshRepo = onRefreshRepo,
                                onInstallAllInRepo = onInstallAllInRepo,
                                onDeleteRepo = onDeleteRepo,
                                onOpenAddRepo = { showAddRepoModal = true }
                            )
                        } else {
                            InstalledLeftPaneContent(
                                installedSectionTitle = installedSectionTitle,
                                items = filteredInstalled,
                                selectedId = selectedInstalledItem?.id,
                                updatesCount = updatesCount,
                                isTvLayout = isTvLayout,
                                cardAltBg = cardAltBg,
                                borderCol = borderCol,
                                textMain = textMain,
                                textSub = textSub,
                                onSelectItem = { selectedInstalledId = it.id }
                            )
                        }
                    }

                    // RIGHT PANE
                    Column(
                        modifier = Modifier
                            .weight(0.63f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(18.dp))
                            .background(cardBg)
                            .border(1.dp, borderCol, RoundedCornerShape(18.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (activeTab == UnifiedRepoTab.REPOSITORIES) {
                            ExploreRightPaneContent(
                                rightSectionTitle = rightSectionTitle,
                                items = filteredCatalog,
                                categories = categories,
                                selectedCategory = selectedCategory,
                                showFilterStrip = showFilterStrip,
                                searchQuery = searchQuery,
                                onSearchQueryChange = onSearchQueryChange,
                                onSelectCategory = onSelectCategory,
                                isTvLayout = isTvLayout,
                                cardAltBg = cardAltBg,
                                borderCol = borderCol,
                                textMain = textMain,
                                textSub = textSub,
                                onInstallOrUpdateItem = onInstallOrUpdateItem,
                                onOpenSettingsItem = onOpenSettingsItem,
                                onSelectForDetail = { item ->
                                    selectedInstalledId = item.id
                                    activeTab = UnifiedRepoTab.INSTALLED
                                }
                            )
                        } else {
                            InstalledDetailRightPaneContent(
                                item = selectedInstalledItem,
                                isTvLayout = isTvLayout,
                                cardAltBg = cardAltBg,
                                borderCol = borderCol,
                                textMain = textMain,
                                textSub = textSub,
                                checkUpdateLabel = checkUpdateLabel,
                                onOpenSettingsItem = onOpenSettingsItem,
                                onToggleEnabledItem = onToggleEnabledItem,
                                onCheckUpdatesOrTestItem = onCheckUpdatesOrTestItem,
                                onUninstallItem = onUninstallItem,
                                extraDetailContent = extraDetailContent
                            )
                        }
                    }
                }
            } else {
                // Compact Portrait Mobile Layout using exact same cards & controls
                WithoutPlatformOverscroll {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        flingBehavior = rememberKestrelFling(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(key = "mob_search") {
                            UnifiedSearchInputBar(
                                query = searchQuery,
                                onQueryChange = onSearchQueryChange,
                                cardBg = cardBg,
                                borderCol = borderCol,
                                textMain = textMain,
                                textSub = textSub,
                                placeholder = "Search $pageTitle..."
                            )
                        }

                        if (activeTab == UnifiedRepoTab.REPOSITORIES) {
                            item(key = "mob_repo_summary") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(cardBg)
                                        .border(1.dp, borderCol, RoundedCornerShape(18.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    RepositoriesMetricsAndActions(
                                        repoCount = repositories.size,
                                        installedCount = installedItems.size,
                                        updateAllLabel = updateAllLabel,
                                        uninstallAllLabel = uninstallAllLabel,
                                        isTvLayout = false,
                                        cardAltBg = cardAltBg,
                                        borderCol = borderCol,
                                        textMain = textMain,
                                        textSub = textSub,
                                        onRefreshAll = onRefreshAll,
                                        onUpdateAll = onUpdateAll,
                                        onUninstallAll = onUninstallAll
                                    )
                                    repositories.forEach { repo ->
                                        UnifiedRepoRowCard(
                                            repo = repo,
                                            selected = selectedRepoId == repo.id,
                                            isTvLayout = false,
                                            cardAltBg = cardAltBg,
                                            borderCol = borderCol,
                                            textMain = textMain,
                                            textSub = textSub,
                                            onSelect = { onSelectRepoFilter(if (selectedRepoId == repo.id) null else repo.id) },
                                            onRefresh = { onRefreshRepo(repo.id) },
                                            onInstallAll = { onInstallAllInRepo(repo.id) },
                                            onDelete = { onDeleteRepo(repo.id) }
                                        )
                                    }
                                    UnifiedAddRepoDashedButton(
                                        label = "+ $addRepoTitle",
                                        isTvLayout = false,
                                        borderCol = borderCol,
                                        textMain = textMain,
                                        onClick = { showAddRepoModal = true }
                                    )
                                }
                            }

                            item(key = "mob_chips") {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(categories, key = { "mob_cat_$it" }) { cat ->
                                        UnifiedCategoryChip(
                                            label = cat,
                                            selected = selectedCategory.equals(cat, ignoreCase = true),
                                            isTvLayout = false,
                                            cardBg = cardBg,
                                            borderCol = borderCol,
                                            textMain = textMain,
                                            onClick = { onSelectCategory(cat) }
                                        )
                                    }
                                }
                            }

                            items(filteredCatalog, key = { "mob_item_${it.id}" }) { item ->
                                UnifiedExploreItemRow(
                                    item = item,
                                    isTvLayout = false,
                                    cardBg = cardBg,
                                    cardAltBg = cardAltBg,
                                    borderCol = borderCol,
                                    textMain = textMain,
                                    textSub = textSub,
                                    onInstallOrUpdate = { onInstallOrUpdateItem(item) },
                                    onOpenSettings = { onOpenSettingsItem(item) },
                                    onCardClick = {
                                        if (item.isInstalled) {
                                            selectedInstalledId = item.id
                                            activeTab = UnifiedRepoTab.INSTALLED
                                        } else {
                                            onInstallOrUpdateItem(item)
                                        }
                                    }
                                )
                            }
                        } else {
                            if (filteredInstalled.isEmpty()) {
                                item(key = "mob_empty_inst") {
                                    UnifiedEmptyStateBox(
                                        text = "Nothing installed here yet. Switch to $repositoriesTabLabel to install.",
                                        cardBg = cardBg,
                                        borderCol = borderCol,
                                        textSub = textSub
                                    )
                                }
                            } else {
                                item(key = "mob_inst_picker") {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(filteredInstalled, key = { "mob_sel_${it.id}" }) { item ->
                                            val isSel = item.id == selectedInstalledItem?.id
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(if (isSel) UnifiedViolet.copy(alpha = 0.14f) else cardBg)
                                                    .border(
                                                        1.5.dp,
                                                        if (isSel) UnifiedViolet else borderCol,
                                                        RoundedCornerShape(14.dp)
                                                    )
                                                    .clickable { selectedInstalledId = item.id }
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                UnifiedIconBadge(title = item.title, iconUrl = item.iconUrl, size = 28.dp)
                                                Text(item.title, color = textMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                                selectedInstalledItem?.let { current ->
                                    item(key = "mob_detail_${current.id}") {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(18.dp))
                                                .background(cardBg)
                                                .border(1.dp, borderCol, RoundedCornerShape(18.dp))
                                                .padding(14.dp)
                                        ) {
                                            InstalledDetailRightPaneContent(
                                                item = current,
                                                isTvLayout = false,
                                                cardAltBg = cardAltBg,
                                                borderCol = borderCol,
                                                textMain = textMain,
                                                textSub = textSub,
                                                checkUpdateLabel = checkUpdateLabel,
                                                onOpenSettingsItem = onOpenSettingsItem,
                                                onToggleEnabledItem = onToggleEnabledItem,
                                                onCheckUpdatesOrTestItem = onCheckUpdatesOrTestItem,
                                                onUninstallItem = onUninstallItem,
                                                extraDetailContent = extraDetailContent
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showAddRepoModal) {
            UnifiedAddRepoDialog(
                title = addRepoTitle,
                placeholder = addRepoPlaceholder,
                input = addRepoInput,
                isAdding = isAddingRepo,
                isTvLayout = isTvLayout,
                onInputChange = onAddRepoInputChange,
                onSubmit = {
                    onSubmitAddRepo()
                    showAddRepoModal = false
                },
                onDismiss = { showAddRepoModal = false }
            )
        }
    }
}

@Composable
private fun RepositoriesMetricsAndActions(
    repoCount: Int,
    installedCount: Int,
    updateAllLabel: String,
    uninstallAllLabel: String,
    isTvLayout: Boolean,
    cardAltBg: Color,
    borderCol: Color,
    textMain: Color,
    textSub: Color,
    onRefreshAll: () -> Unit,
    onUpdateAll: () -> Unit,
    onUninstallAll: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(cardAltBg)
                        .border(1.dp, borderCol, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, tint = textMain, modifier = Modifier.size(18.dp))
                }
                Column {
                    Text("$repoCount", color = textMain, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Repositories", color = textSub, fontSize = 11.sp)
                }
            }

            Box(modifier = Modifier.width(1.dp).height(28.dp).background(borderCol))

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(cardAltBg)
                        .border(1.dp, borderCol, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Extension, contentDescription = null, tint = UnifiedViolet, modifier = Modifier.size(18.dp))
                }
                Column {
                    Text("$installedCount", color = textMain, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Installed", color = textSub, fontSize = 11.sp)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            UnifiedSmallActionButton(
                icon = Icons.Outlined.Refresh,
                label = "Refresh",
                isTvLayout = isTvLayout,
                cardAltBg = cardAltBg,
                borderCol = borderCol,
                textMain = textMain,
                onClick = onRefreshAll,
                modifier = Modifier.weight(1f)
            )
            UnifiedSmallActionButton(
                icon = Icons.Outlined.SystemUpdate,
                label = updateAllLabel,
                isTvLayout = isTvLayout,
                cardAltBg = cardAltBg,
                borderCol = borderCol,
                textMain = textMain,
                onClick = onUpdateAll,
                modifier = Modifier.weight(1f)
            )
            UnifiedSmallActionButton(
                icon = Icons.Outlined.DeleteOutline,
                label = uninstallAllLabel,
                isTvLayout = isTvLayout,
                cardAltBg = cardAltBg,
                borderCol = borderCol,
                textMain = textMain,
                onClick = onUninstallAll,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ColumnScope.RepositoriesLeftPaneContent(
    repositories: List<UnifiedRepoCardItem>,
    installedCount: Int,
    selectedRepoId: String?,
    onSelectRepoFilter: (String?) -> Unit,
    isTvLayout: Boolean,
    cardAltBg: Color,
    borderCol: Color,
    textMain: Color,
    textSub: Color,
    updateAllLabel: String,
    uninstallAllLabel: String,
    addRepoTitle: String,
    onRefreshAll: () -> Unit,
    onUpdateAll: () -> Unit,
    onUninstallAll: () -> Unit,
    onRefreshRepo: (String) -> Unit,
    onInstallAllInRepo: (String) -> Unit,
    onDeleteRepo: (String) -> Unit,
    onOpenAddRepo: () -> Unit
) {
    RepositoriesMetricsAndActions(
        repoCount = repositories.size,
        installedCount = installedCount,
        updateAllLabel = updateAllLabel,
        uninstallAllLabel = uninstallAllLabel,
        isTvLayout = isTvLayout,
        cardAltBg = cardAltBg,
        borderCol = borderCol,
        textMain = textMain,
        textSub = textSub,
        onRefreshAll = onRefreshAll,
        onUpdateAll = onUpdateAll,
        onUninstallAll = onUninstallAll
    )

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Outlined.Folder, contentDescription = null, tint = textMain, modifier = Modifier.size(16.dp))
        Text("Repositories", color = textMain, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
        if (selectedRepoId != null) {
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "Clear Filter",
                color = UnifiedViolet,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { onSelectRepoFilter(null) }
            )
        }
    }

    LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(repositories, key = { "repo_left_${it.id}" }) { repo ->
            UnifiedRepoRowCard(
                repo = repo,
                selected = selectedRepoId == repo.id,
                isTvLayout = isTvLayout,
                cardAltBg = cardAltBg,
                borderCol = borderCol,
                textMain = textMain,
                textSub = textSub,
                onSelect = { onSelectRepoFilter(if (selectedRepoId == repo.id) null else repo.id) },
                onRefresh = { onRefreshRepo(repo.id) },
                onInstallAll = { onInstallAllInRepo(repo.id) },
                onDelete = { onDeleteRepo(repo.id) }
            )
        }
    }

    UnifiedAddRepoDashedButton(
        label = "+ $addRepoTitle",
        isTvLayout = isTvLayout,
        borderCol = borderCol,
        textMain = textMain,
        onClick = onOpenAddRepo
    )
}

@Composable
private fun ColumnScope.InstalledLeftPaneContent(
    installedSectionTitle: String,
    items: List<UnifiedCatalogCardItem>,
    selectedId: String?,
    updatesCount: Int,
    isTvLayout: Boolean,
    cardAltBg: Color,
    borderCol: Color,
    textMain: Color,
    textSub: Color,
    onSelectItem: (UnifiedCatalogCardItem) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Outlined.Extension, contentDescription = null, tint = UnifiedViolet, modifier = Modifier.size(18.dp))
        Text(installedSectionTitle, color = textMain, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(UnifiedViolet)
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text("${items.size}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }

    if (items.isEmpty()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                text = "No installed items yet",
                color = textSub,
                fontSize = 13.sp
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(items, key = { "inst_left_${it.id}" }) { item ->
                val selected = item.id == selectedId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusable(
                            shape = RoundedCornerShape(14.dp),
                            focusedScale = if (isTvLayout) 1.02f else 1f,
                            focusedBorderColor = UnifiedViolet,
                            unfocusedBorderColor = if (selected) UnifiedViolet else borderCol,
                            focusedBackground = if (selected) UnifiedViolet.copy(alpha = 0.14f) else cardAltBg,
                            unfocusedBackground = if (selected) UnifiedViolet.copy(alpha = 0.10f) else cardAltBg,
                            onClick = { onSelectItem(item) }
                        )
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    UnifiedIconBadge(title = item.title, iconUrl = item.iconUrl, size = 40.dp)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = item.title,
                            color = textMain,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.subtitle.ifBlank { item.repoName },
                            color = textSub,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.versionLabel,
                            color = textSub,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = if (item.isEnabled) UnifiedViolet else textSub.copy(alpha = 0.45f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    HorizontalDivider(color = borderCol)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${items.size} Installed",
            color = UnifiedViolet,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "$updatesCount Updates Available",
            color = textSub,
            fontSize = 12.sp
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.ExploreRightPaneContent(
    rightSectionTitle: String,
    items: List<UnifiedCatalogCardItem>,
    categories: List<String>,
    selectedCategory: String,
    showFilterStrip: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSelectCategory: (String) -> Unit,
    isTvLayout: Boolean,
    cardAltBg: Color,
    borderCol: Color,
    textMain: Color,
    textSub: Color,
    onInstallOrUpdateItem: (UnifiedCatalogCardItem) -> Unit,
    onOpenSettingsItem: (UnifiedCatalogCardItem) -> Unit,
    onSelectForDetail: (UnifiedCatalogCardItem) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Extension, contentDescription = null, tint = textMain, modifier = Modifier.size(18.dp))
            Text(rightSectionTitle, color = textMain, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(cardAltBg)
                    .border(1.dp, borderCol, CircleShape)
                    .padding(horizontal = 9.dp, vertical = 2.dp)
            ) {
                Text("${items.size}", color = textMain, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    UnifiedSearchInputBar(
        query = searchQuery,
        onQueryChange = onSearchQueryChange,
        cardBg = cardAltBg,
        borderCol = borderCol,
        textMain = textMain,
        textSub = textSub,
        placeholder = "Search ${rightSectionTitle.lowercase(Locale.US)}..."
    )

    if (showFilterStrip && categories.isNotEmpty()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(categories, key = { "right_cat_$it" }) { cat ->
                UnifiedCategoryChip(
                    label = cat,
                    selected = selectedCategory.equals(cat, ignoreCase = true),
                    isTvLayout = isTvLayout,
                    cardBg = cardAltBg,
                    borderCol = borderCol,
                    textMain = textMain,
                    onClick = { onSelectCategory(cat) }
                )
            }
        }
    }

    if (items.isEmpty()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                text = "No matching items found. Try another filter or add a repository.",
                color = textSub,
                fontSize = 13.sp
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(items, key = { "right_item_${it.id}" }) { item ->
                UnifiedExploreItemRow(
                    item = item,
                    isTvLayout = isTvLayout,
                    cardBg = cardAltBg,
                    cardAltBg = cardAltBg,
                    borderCol = borderCol,
                    textMain = textMain,
                    textSub = textSub,
                    onInstallOrUpdate = { onInstallOrUpdateItem(item) },
                    onOpenSettings = { onOpenSettingsItem(item) },
                    onCardClick = {
                        if (item.isInstalled) onSelectForDetail(item) else onInstallOrUpdateItem(item)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstalledDetailRightPaneContent(
    item: UnifiedCatalogCardItem?,
    isTvLayout: Boolean,
    cardAltBg: Color,
    borderCol: Color,
    textMain: Color,
    textSub: Color,
    checkUpdateLabel: String,
    onOpenSettingsItem: (UnifiedCatalogCardItem) -> Unit,
    onToggleEnabledItem: (UnifiedCatalogCardItem, Boolean) -> Unit,
    onCheckUpdatesOrTestItem: (UnifiedCatalogCardItem) -> Unit,
    onUninstallItem: (UnifiedCatalogCardItem) -> Unit,
    extraDetailContent: (@Composable (UnifiedCatalogCardItem) -> Unit)?
) {
    if (item == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "Select an installed item on the left or install one from Repositories.",
                color = textSub,
                fontSize = 14.sp
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Detail Hero Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            UnifiedIconBadge(title = item.title, iconUrl = item.iconUrl, size = 68.dp, corner = 16.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = item.title,
                    color = textMain,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.subtitle,
                    color = textSub,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.badges.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        item.badges.take(5).forEach { badge ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(cardAltBg)
                                    .border(1.dp, borderCol, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(badge, color = textSub, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(UnifiedGreenBg)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = UnifiedGreenText, modifier = Modifier.size(14.dp))
                    Text(
                        text = if (item.isEnabled) "Installed" else "Disabled",
                        color = UnifiedGreenText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Action Bar: Provider Settings | Disable/Enable | Check Updates/Test | Uninstall
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (item.isConfigurable) {
                Row(
                    modifier = Modifier
                        .tvFocusable(
                            shape = RoundedCornerShape(12.dp),
                            focusedScale = if (isTvLayout) 1.04f else 1f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.Transparent,
                            focusedBackground = UnifiedViolet,
                            unfocusedBackground = UnifiedViolet,
                            onClick = { onOpenSettingsItem(item) }
                        )
                        .background(Brush.horizontalGradient(listOf(UnifiedViolet, UnifiedVioletDeep)), RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(Icons.Outlined.Settings, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text("Provider Settings", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (item.canDisable) {
                UnifiedDetailSecondaryAction(
                    icon = if (item.isEnabled) Icons.Outlined.PauseCircleOutline else Icons.Outlined.PlayCircleOutline,
                    label = if (item.isEnabled) "Disable" else "Enable",
                    isTvLayout = isTvLayout,
                    cardAltBg = cardAltBg,
                    borderCol = borderCol,
                    textMain = textMain,
                    onClick = { onToggleEnabledItem(item, !item.isEnabled) }
                )
            }

            UnifiedDetailSecondaryAction(
                icon = Icons.Outlined.Refresh,
                label = if (item.hasUpdate) "Update Now" else checkUpdateLabel,
                isTvLayout = isTvLayout,
                cardAltBg = cardAltBg,
                borderCol = borderCol,
                textMain = textMain,
                onClick = { onCheckUpdatesOrTestItem(item) }
            )

            if (item.canDelete) {
                UnifiedDetailSecondaryAction(
                    icon = Icons.Outlined.DeleteOutline,
                    label = "Uninstall",
                    isTvLayout = isTvLayout,
                    cardAltBg = cardAltBg,
                    borderCol = borderCol,
                    textMain = textMain,
                    onClick = { onUninstallItem(item) }
                )
            }
        }

        // Description Box
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(cardAltBg)
                .border(1.dp, borderCol, RoundedCornerShape(14.dp))
                .padding(14.dp)
        ) {
            Text(
                text = item.description.ifBlank { "${item.title} from ${item.repoName}. Configured and ready inside Kestrel." },
                color = textMain.copy(alpha = 0.9f),
                fontSize = 13.sp,
                lineHeight = 19.sp
            )
        }

        // 4-Box Metadata Grid (Type, Version, Installed On, Size)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            UnifiedMetaStatBox("Type", item.typeLabel, cardAltBg, borderCol, textMain, textSub, Modifier.weight(1f))
            UnifiedMetaStatBox("Version", item.versionLabel, cardAltBg, borderCol, textMain, textSub, Modifier.weight(1f))
            UnifiedMetaStatBox("Installed On", item.installedOnLabel, cardAltBg, borderCol, textMain, textSub, Modifier.weight(1f))
            UnifiedMetaStatBox("Size", item.sizeLabel, cardAltBg, borderCol, textMain, textSub, Modifier.weight(1f))
        }

        // Category Tags Section
        if (item.categoryTags.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tag", color = textMain, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item.categoryTags.forEach { tag ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(cardAltBg)
                                .border(1.dp, borderCol, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(tag, color = textMain, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }

        // Extra custom detail content (e.g., Universal Scraper CSS rules/test preview)
        extraDetailContent?.invoke(item)

        // Footer Bar (Repository & Package)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(cardAltBg)
                .border(1.dp, borderCol, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Repository: ${item.repoName}",
                color = textSub,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Package: ${item.packageName}",
                color = textMain,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun UnifiedMetaStatBox(
    label: String,
    value: String,
    cardAltBg: Color,
    borderCol: Color,
    textMain: Color,
    textSub: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(cardAltBg)
            .border(1.dp, borderCol, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(label, color = textSub, fontSize = 10.5.sp)
        Text(value, color = textMain, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnifiedExploreItemRow(
    item: UnifiedCatalogCardItem,
    isTvLayout: Boolean,
    cardBg: Color,
    cardAltBg: Color,
    borderCol: Color,
    textMain: Color,
    textSub: Color,
    onInstallOrUpdate: () -> Unit,
    onOpenSettings: () -> Unit,
    onCardClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .border(1.dp, borderCol, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .tvFocusable(
                    shape = RoundedCornerShape(10.dp),
                    focusedScale = if (isTvLayout) 1.02f else 1f,
                    focusedBorderColor = UnifiedViolet,
                    unfocusedBorderColor = Color.Transparent,
                    onClick = onCardClick
                )
                .padding(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            UnifiedIconBadge(title = item.title, iconUrl = item.iconUrl, size = 46.dp, corner = 12.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = item.title,
                    color = textMain,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.subtitle.ifBlank { item.description },
                    color = textSub,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.badges.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        item.badges.take(4).forEach { badge ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(cardAltBg)
                                    .border(1.dp, borderCol, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(badge, color = textSub, fontSize = 10.5.sp)
                            }
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (item.isInstalled && item.isConfigurable) {
                UnifiedFocusActionChip(
                    isTvLayout = isTvLayout,
                    shape = RoundedCornerShape(10.dp),
                    backgroundColor = cardAltBg,
                    borderColor = borderCol,
                    onClick = onOpenSettings,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Provider Settings",
                            tint = textMain,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            val actionLabel = when {
                item.isBusy -> "..."
                item.hasUpdate -> "Update"
                item.isInstalled -> "Installed"
                else -> "Install"
            }
            UnifiedFocusActionChip(
                isTvLayout = isTvLayout,
                shape = RoundedCornerShape(10.dp),
                backgroundColor = if (item.isInstalled && !item.hasUpdate) UnifiedGreenBg else cardAltBg,
                borderColor = if (item.isInstalled && !item.hasUpdate) UnifiedGreenText.copy(alpha = 0.4f) else borderCol,
                onClick = { if (!item.isBusy) onInstallOrUpdate() },
                modifier = Modifier.height(36.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (item.isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = UnifiedViolet)
                    } else {
                        Icon(
                            imageVector = if (item.isInstalled && !item.hasUpdate) Icons.Outlined.Check else Icons.Outlined.Download,
                            contentDescription = actionLabel,
                            tint = if (item.isInstalled && !item.hasUpdate) UnifiedGreenText else textMain,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = actionLabel,
                        color = if (item.isInstalled && !item.hasUpdate) UnifiedGreenText else textMain,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun UnifiedRepoRowCard(
    repo: UnifiedRepoCardItem,
    selected: Boolean,
    isTvLayout: Boolean,
    cardAltBg: Color,
    borderCol: Color,
    textMain: Color,
    textSub: Color,
    onSelect: () -> Unit,
    onRefresh: () -> Unit,
    onInstallAll: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(14.dp),
                focusedScale = if (isTvLayout) 1.02f else 1f,
                focusedBorderColor = UnifiedViolet,
                unfocusedBorderColor = if (selected) UnifiedViolet else borderCol,
                focusedBackground = if (selected) UnifiedViolet.copy(alpha = 0.14f) else cardAltBg,
                unfocusedBackground = if (selected) UnifiedViolet.copy(alpha = 0.08f) else cardAltBg,
                onClick = onSelect
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        UnifiedIconBadge(title = repo.name, iconUrl = repo.iconUrl, size = 38.dp, corner = 10.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = repo.name,
                color = textMain,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = repo.url,
                color = textSub,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(cardAltBg)
                        .border(1.dp, borderCol, CircleShape)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(repo.countLabel, color = textSub, fontSize = 10.sp)
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(cardAltBg)
                        .border(1.dp, borderCol, CircleShape)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(repo.versionLabel, color = textSub, fontSize = 10.sp)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (repo.canInstallAll) {
                IconButton(onClick = onInstallAll, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.Download, contentDescription = "Install all", tint = textSub, modifier = Modifier.size(16.dp))
                }
            }
            IconButton(onClick = onRefresh, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh repo", tint = textSub, modifier = Modifier.size(16.dp))
            }
            if (repo.canDelete) {
                IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove repo", tint = textSub, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun UnifiedSegmentedTabButton(
    label: String,
    selected: Boolean,
    isTvLayout: Boolean,
    textMain: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .tvFocusable(
                shape = CircleShape,
                focusedScale = if (isTvLayout) 1.04f else 1f,
                focusedBorderColor = UnifiedViolet,
                unfocusedBorderColor = Color.Transparent,
                focusedBackground = if (selected) UnifiedViolet else Color.Transparent,
                unfocusedBackground = if (selected) UnifiedViolet else Color.Transparent,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else textMain.copy(alpha = 0.85f),
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun UnifiedSmallActionButton(
    icon: ImageVector,
    label: String,
    isTvLayout: Boolean,
    cardAltBg: Color,
    borderCol: Color,
    textMain: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .tvFocusable(
                shape = RoundedCornerShape(10.dp),
                focusedScale = if (isTvLayout) 1.03f else 1f,
                focusedBorderColor = UnifiedViolet,
                unfocusedBorderColor = borderCol,
                focusedBackground = UnifiedViolet.copy(alpha = 0.16f),
                unfocusedBackground = cardAltBg,
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = textMain, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(5.dp))
        Text(label, color = textMain, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun UnifiedAddRepoDashedButton(
    label: String,
    isTvLayout: Boolean,
    borderCol: Color,
    textMain: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(12.dp),
                focusedScale = if (isTvLayout) 1.02f else 1f,
                focusedBorderColor = UnifiedViolet,
                unfocusedBorderColor = borderCol,
                onClick = onClick
            )
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = textMain, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun UnifiedCategoryChip(
    label: String,
    selected: Boolean,
    isTvLayout: Boolean,
    cardBg: Color,
    borderCol: Color,
    textMain: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .tvFocusable(
                shape = CircleShape,
                focusedScale = if (isTvLayout) 1.05f else 1f,
                focusedBorderColor = UnifiedViolet,
                unfocusedBorderColor = if (selected) UnifiedViolet else borderCol,
                focusedBackground = if (selected) UnifiedViolet else cardBg,
                unfocusedBackground = if (selected) UnifiedViolet else cardBg,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else textMain,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun UnifiedDetailSecondaryAction(
    icon: ImageVector,
    label: String,
    isTvLayout: Boolean,
    cardAltBg: Color,
    borderCol: Color,
    textMain: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .tvFocusable(
                shape = RoundedCornerShape(12.dp),
                focusedScale = if (isTvLayout) 1.04f else 1f,
                focusedBorderColor = UnifiedViolet,
                unfocusedBorderColor = borderCol,
                focusedBackground = UnifiedViolet.copy(alpha = 0.16f),
                unfocusedBackground = cardAltBg,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = textMain, modifier = Modifier.size(16.dp))
        Text(label, color = textMain, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun UnifiedFocusActionChip(
    isTvLayout: Boolean,
    shape: androidx.compose.ui.graphics.Shape,
    backgroundColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier.tvFocusable(
            shape = shape,
            focusedScale = if (isTvLayout) 1.05f else 1f,
            focusedBorderColor = UnifiedViolet,
            unfocusedBorderColor = borderColor,
            focusedBackground = backgroundColor,
            unfocusedBackground = backgroundColor,
            onClick = onClick
        ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun UnifiedSearchInputBar(
    query: String,
    onQueryChange: (String) -> Unit,
    cardBg: Color,
    borderCol: Color,
    textMain: Color,
    textSub: Color,
    placeholder: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(cardBg)
            .border(1.dp, borderCol, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = textSub, modifier = Modifier.size(17.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(placeholder, color = textSub, fontSize = 13.sp)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = textMain, fontSize = 13.sp),
                cursorBrush = SolidColor(UnifiedViolet),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "Clear",
                tint = textSub,
                modifier = Modifier
                    .size(18.dp)
                    .clickable { onQueryChange("") }
            )
        }
    }
}

@Composable
private fun UnifiedIconBadge(
    title: String,
    iconUrl: String?,
    size: Dp,
    corner: Dp = 10.dp
) {
    val req = rememberKestrelImageRequest(iconUrl)
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(Color(0xFF0E1017)),
        contentAlignment = Alignment.Center
    ) {
        if (req != null) {
            AsyncImage(
                model = req,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = title.trim().take(1).uppercase(Locale.US).ifBlank { "K" },
                color = UnifiedViolet,
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun UnifiedEmptyStateBox(
    text: String,
    cardBg: Color,
    borderCol: Color,
    textSub: Color
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .border(1.dp, borderCol, RoundedCornerShape(16.dp))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = textSub, fontSize = 13.sp)
    }
}

@Composable
private fun UnifiedAddRepoDialog(
    title: String,
    placeholder: String,
    input: String,
    isAdding: Boolean,
    isTvLayout: Boolean,
    onInputChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    TvModalFocusScope(
        initialFocus = focusRequester,
        onDismissRequest = onDismiss,
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(if (isTvLayout) 0.56f else 0.92f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF171A24))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = input,
                onValueChange = onInputChange,
                singleLine = true,
                placeholder = { Text(placeholder, color = Color.White.copy(alpha = 0.45f)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (input.isNotBlank()) onSubmit() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = UnifiedViolet,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            focusedBorderColor = UnifiedViolet,
                            onClick = onDismiss
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.78f), fontWeight = FontWeight.SemiBold)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            focusedBorderColor = Color.White,
                            focusedBackground = UnifiedViolet,
                            unfocusedBackground = UnifiedViolet,
                            onClick = { if (input.isNotBlank() && !isAdding) onSubmit() }
                        )
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = if (isAdding) "Adding..." else "Add",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * TV & D-Pad safe Provider Settings Modal covering all provider families
 * (CloudStream fallback/TV, Hikari, Vega, Zangetsu, SkyStream, Nuvio, Stremio).
 */
@Composable
fun TvProviderSettingsModal(
    target: ProviderSettingsUiTarget,
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSaveNuvio: (pluginId: String, values: Map<String, String>, customHeaders: Map<String, String>) -> Unit,
    onSaveStremio: (pluginId: String, manifestUrl: String, configValues: Map<String, String>, customHeaders: Map<String, String>) -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val title = when (target) {
        is ProviderSettingsUiTarget.NuvioConfig -> "${target.displayName} Settings"
        is ProviderSettingsUiTarget.StremioConfig -> "${target.displayName} Settings"
        is ProviderSettingsUiTarget.NativeCloudStreamOpened -> return
    }
    val initialFields = when (target) {
        is ProviderSettingsUiTarget.NuvioConfig -> target.fields
        is ProviderSettingsUiTarget.StremioConfig -> target.fields
        is ProviderSettingsUiTarget.NativeCloudStreamOpened -> emptyList()
    }
    val initialHeaders = when (target) {
        is ProviderSettingsUiTarget.NuvioConfig -> target.customHeaders
        is ProviderSettingsUiTarget.StremioConfig -> target.customHeaders
        is ProviderSettingsUiTarget.NativeCloudStreamOpened -> emptyMap()
    }
    var manifestUrl by remember(target) {
        mutableStateOf((target as? ProviderSettingsUiTarget.StremioConfig)?.manifestUrl.orEmpty())
    }

    val fieldValues = remember(target) {
        mutableStateMapOf<String, String>().apply {
            initialFields.forEach { field ->
                if (field.type != ProviderSettingType.HEADER) {
                    put(field.key, field.currentValue)
                }
            }
        }
    }
    val headerRows = remember(target) {
        mutableStateListOf<Pair<String, String>>().apply {
            initialHeaders.forEach { (k, v) -> add(k to v) }
        }
    }

    TvModalFocusScope(
        initialFocus = focusRequester,
        onDismissRequest = onDismiss,
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .heightIn(max = 520.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF151822))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .tvFocusable(
                            shape = CircleShape,
                            focusedBorderColor = UnifiedViolet,
                            onClick = onDismiss
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (target is ProviderSettingsUiTarget.StremioConfig) {
                    Text("Manifest URL", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = manifestUrl,
                        onValueChange = { manifestUrl = it },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = UnifiedViolet,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                initialFields.forEach { field ->
                    TvProviderSettingFieldRow(field = field, values = fieldValues)
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Custom HTTP Headers", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    Box(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedBorderColor = UnifiedViolet,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                onClick = { headerRows.add("" to "") }
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("+ Add Header", color = UnifiedViolet, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                headerRows.forEachIndexed { idx, (k, v) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = k,
                            onValueChange = { headerRows[idx] = it to v },
                            singleLine = true,
                            placeholder = { Text("Header", color = Color.White.copy(alpha = 0.4f)) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = UnifiedViolet,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            modifier = Modifier.weight(0.42f)
                        )
                        OutlinedTextField(
                            value = v,
                            onValueChange = { headerRows[idx] = k to it },
                            singleLine = true,
                            placeholder = { Text("Value", color = Color.White.copy(alpha = 0.4f)) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = UnifiedViolet,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            modifier = Modifier.weight(0.48f)
                        )
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedBorderColor = Color(0xFFFF6B6B),
                                    onClick = { headerRows.removeAt(idx) }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFFF6B6B), modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(errorMessage, color = Color(0xFFFF6B6B), fontSize = 12.5.sp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            focusedBorderColor = UnifiedViolet,
                            onClick = onDismiss
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.78f), fontWeight = FontWeight.SemiBold)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .focusRequester(focusRequester)
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            focusedBorderColor = Color.White,
                            focusedBackground = UnifiedViolet,
                            unfocusedBackground = UnifiedViolet,
                            onClick = {
                                if (isSaving) return@tvFocusable
                                val headerMap = headerRows
                                    .mapNotNull { (hk, hv) ->
                                        val cleanK = hk.trim()
                                        val cleanV = hv.trim()
                                        if (cleanK.isNotEmpty() && cleanV.isNotEmpty()) cleanK to cleanV else null
                                    }
                                    .toMap()
                                when (target) {
                                    is ProviderSettingsUiTarget.NuvioConfig -> {
                                        onSaveNuvio(target.pluginId, fieldValues.toMap(), headerMap)
                                    }
                                    is ProviderSettingsUiTarget.StremioConfig -> {
                                        onSaveStremio(target.pluginId, manifestUrl.trim(), fieldValues.toMap(), headerMap)
                                    }
                                    is ProviderSettingsUiTarget.NativeCloudStreamOpened -> Unit
                                }
                            }
                        )
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text(if (isSaving) "Saving..." else "Save Settings", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun TvProviderSettingFieldRow(
    field: ProviderSettingField,
    values: MutableMap<String, String>
) {
    when (field.type) {
        ProviderSettingType.HEADER -> {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(field.label, color = UnifiedViolet, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                if (field.description.isNotBlank()) {
                    Text(field.description, color = Color.White.copy(alpha = 0.62f), fontSize = 11.5.sp)
                }
            }
        }

        ProviderSettingType.TOGGLE -> {
            val checked = (values[field.key] ?: field.defaultValue).equals("true", ignoreCase = true)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusable(
                        shape = RoundedCornerShape(12.dp),
                        focusedBorderColor = UnifiedViolet,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.1f),
                        focusedBackground = Color(0xFF1F2433),
                        unfocusedBackground = Color(0xFF1A1E2B),
                        onClick = { values[field.key] = if (checked) "false" else "true" }
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(field.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    if (field.description.isNotBlank()) {
                        Text(field.description, color = Color.White.copy(alpha = 0.6f), fontSize = 11.5.sp)
                    }
                }
                Switch(
                    checked = checked,
                    onCheckedChange = { values[field.key] = if (it) "true" else "false" },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = UnifiedViolet)
                )
            }
        }

        ProviderSettingType.SELECT -> {
            var expanded by remember(field.key) { mutableStateOf(false) }
            val currentVal = values[field.key] ?: field.defaultValue
            val currentLabel = field.options.firstOrNull { it.value == currentVal }?.label ?: currentVal.ifBlank { "Select..." }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(field.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusable(
                            shape = RoundedCornerShape(12.dp),
                            focusedBorderColor = UnifiedViolet,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                            focusedBackground = Color(0xFF1F2433),
                            unfocusedBackground = Color(0xFF1A1E2B),
                            onClick = { expanded = !expanded }
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(currentLabel, color = Color.White, fontSize = 13.sp)
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f)
                    )
                }
                if (expanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF11141C))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                            .padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        field.options.forEach { opt ->
                            val isSel = opt.value == currentVal
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusable(
                                        shape = RoundedCornerShape(8.dp),
                                        focusedBorderColor = UnifiedViolet,
                                        unfocusedBorderColor = if (isSel) UnifiedViolet else Color.Transparent,
                                        focusedBackground = UnifiedViolet.copy(alpha = 0.22f),
                                        unfocusedBackground = if (isSel) UnifiedViolet.copy(alpha = 0.14f) else Color.Transparent,
                                        onClick = {
                                            values[field.key] = opt.value
                                            expanded = false
                                        }
                                    )
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(opt.label, color = Color.White, fontSize = 12.5.sp)
                                if (isSel) {
                                    Icon(Icons.Outlined.Check, contentDescription = null, tint = UnifiedViolet, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        ProviderSettingType.PASSWORD,
        ProviderSettingType.NUMBER,
        ProviderSettingType.TEXT -> {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(field.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = values[field.key] ?: "",
                    onValueChange = { values[field.key] = it },
                    singleLine = true,
                    visualTransformation = if (field.type == ProviderSettingType.PASSWORD) PasswordVisualTransformation() else VisualTransformation.None,
                    placeholder = { Text(field.defaultValue, color = Color.White.copy(alpha = 0.4f)) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = UnifiedViolet,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
