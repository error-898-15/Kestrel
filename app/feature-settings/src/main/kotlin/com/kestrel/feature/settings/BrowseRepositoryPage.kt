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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.WithoutPlatformOverscroll
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.kestrelSettingsGlass
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.DiscoveredGitHubRepo
import com.kestrel.domain.model.DiscoveredProviderPreview
import com.kestrel.domain.model.RepoDiscoveryOrigin
import com.kestrel.domain.model.RepoEcosystemCategory
import com.kestrel.domain.repository.PluginTestResult
import java.util.Locale

@Composable
fun BrowseRepositoryPage(
    isTv: Boolean,
    onBack: () -> Unit,
    viewModel: KestrelNextViewModel = hiltViewModel()
) = RepoThemeScopeHost { headerTextColor, headerSubtextColor ->
    val ui by viewModel.browseUi.collectAsState()
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()

    LaunchedEffect(Unit) {
        if (ui.repos.isEmpty()) {
            viewModel.loadDiscoveredRepos(RepoEcosystemCategory.ALL)
        }
    }

    val inspectingRepo = ui.inspectingRepo
    if (inspectingRepo != null) {
        RepoProvidersInspectView(
            repo = inspectingRepo,
            providers = ui.inspectedProviders,
            isLoading = ui.isInspecting,
            installingIds = ui.installingProviderIds,
            testingIds = ui.testingProviderIds,
            testResults = ui.providerTestResults,
            notice = ui.notice,
            error = ui.error,
            headerTextColor = headerTextColor,
            headerSubtextColor = headerSubtextColor,
            onDismissBanner = viewModel::clearBrowseBanner,
            onBack = viewModel::closeRepoPreview,
            onAddFullRepo = { viewModel.addRepoDirectly(inspectingRepo) },
            onDownload = { prov -> viewModel.downloadProviderFromBrowser(inspectingRepo, prov) },
            onTest = { prov -> viewModel.testProviderFromBrowser(inspectingRepo, prov) }
        )
        return@RepoThemeScopeHost
    }

    val q = ui.searchQuery.trim().lowercase(Locale.US)
    val searchedRepos = remember(ui.repos, q) {
        if (q.isEmpty()) ui.repos
        else ui.repos.filter { r ->
            r.displayName.lowercase(Locale.US).contains(q) ||
                r.fullName.lowercase(Locale.US).contains(q) ||
                r.owner.lowercase(Locale.US).contains(q) ||
                r.description.lowercase(Locale.US).contains(q) ||
                r.ecosystem.label.lowercase(Locale.US).contains(q)
        }
    }

    val addedCount = remember(searchedRepos) { searchedRepos.count { it.isAdded } }
    val notAddedCount = remember(searchedRepos) { searchedRepos.count { !it.isAdded } }

    val filteredRepos = remember(searchedRepos, ui.filterMode) {
        when (ui.filterMode) {
            RepoFilterMode.ALL -> searchedRepos
            RepoFilterMode.NOT_ADDED -> searchedRepos.filterNot { it.isAdded }
            RepoFilterMode.ADDED -> searchedRepos.filter { it.isAdded }
        }
    }

    WithoutPlatformOverscroll {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            flingBehavior = rememberKestrelFling(),
            contentPadding = PaddingValues(
                start = if (isTv) 32.dp else 16.dp,
                end = if (isTv) 32.dp else 16.dp,
                bottom = navClearance + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "browse_header") {
                KestrelSubPageHeader(
                    title = "Browse Repository",
                    subtitle = "GitHub repos, Stremio addon sites & all community ecosystems",
                    headerTextColor = headerTextColor,
                    headerSubtextColor = headerSubtextColor,
                    onBack = onBack,
                    trailingActions = {
                        KestrelOrbIconButton(
                            icon = Icons.Outlined.Refresh,
                            contentDescription = "Refresh Repositories",
                            onClick = { viewModel.loadDiscoveredRepos(ui.selectedEcosystem, ui.searchQuery, forceRefresh = true) }
                        )
                    }
                )
            }

            item(key = "browse_stats") {
                KestrelStatsSplitCard(
                    leftIcon = Icons.Outlined.FolderOpen,
                    leftValue = searchedRepos.size.toString(),
                    leftLabel = "Discovered Repos",
                    leftTint = colors.accent,
                    rightIcon = Icons.Outlined.Extension,
                    rightValue = addedCount.toString(),
                    rightLabel = "Added in Kestrel",
                    rightTint = Color(0xFF4ADE80)
                )
            }

            item(key = "browse_search") {
                KestrelGlassSearchInput(
                    value = ui.searchQuery,
                    onValueChange = { viewModel.setRepoSearchQuery(it) },
                    placeholder = "Search GitHub repos & Stremio addons (torrentio, animetoast, legado)...",
                    onSearchAction = { viewModel.loadDiscoveredRepos(ui.selectedEcosystem, ui.searchQuery, forceRefresh = true) }
                )
            }

            // Segmented All / Not Added / Added row (matching Yumeiro + Kestrel Installs glass pills)
            item(key = "browse_filter_tabs") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KestrelGlassChip(
                        label = "All (${searchedRepos.size})",
                        selected = ui.filterMode == RepoFilterMode.ALL,
                        onClick = { viewModel.setRepoFilterMode(RepoFilterMode.ALL) },
                        modifier = Modifier.weight(1f)
                    )
                    KestrelGlassChip(
                        label = "Not Added ($notAddedCount)",
                        selected = ui.filterMode == RepoFilterMode.NOT_ADDED,
                        onClick = { viewModel.setRepoFilterMode(RepoFilterMode.NOT_ADDED) },
                        modifier = Modifier.weight(1f)
                    )
                    KestrelGlassChip(
                        label = "Added ($addedCount)",
                        selected = ui.filterMode == RepoFilterMode.ADDED,
                        onClick = { viewModel.setRepoFilterMode(RepoFilterMode.ADDED) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Ecosystem chips (guaranteed high-contrast visible text on every Kestrel theme!)
            item(key = "browse_ecosystems") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(RepoEcosystemCategory.entries, key = { it.name }) { cat ->
                        KestrelGlassChip(
                            label = cat.label,
                            selected = ui.selectedEcosystem == cat,
                            onClick = { viewModel.loadDiscoveredRepos(cat, ui.searchQuery) }
                        )
                    }
                }
            }

            if (!ui.notice.isNullOrBlank()) {
                item(key = "browse_notice") {
                    KestrelBannerAlert(ui.notice!!, isError = false, onDismiss = viewModel::clearBrowseBanner)
                }
            }
            if (!ui.error.isNullOrBlank()) {
                item(key = "browse_error") {
                    KestrelBannerAlert(ui.error!!, isError = true, onDismiss = viewModel::clearBrowseBanner)
                }
            }

            if (ui.isLoading && filteredRepos.isEmpty()) {
                item(key = "browse_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 44.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp)
                            Text("Discovering repositories from community lists & GitHub...", fontSize = 13.sp, color = colors.textSecondary)
                        }
                    }
                }
            } else if (filteredRepos.isEmpty()) {
                item(key = "browse_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("No repositories matched \"${ui.searchQuery}\"", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                        Text("Tap Search GitHub below to query live GitHub repositories for this keyword.", fontSize = 12.5.sp, color = colors.textSecondary)
                        KestrelGlassPillButton(
                            label = "Search Live on GitHub",
                            icon = Icons.Outlined.Refresh,
                            filled = true,
                            onClick = { viewModel.loadDiscoveredRepos(ui.selectedEcosystem, ui.searchQuery, forceRefresh = true) }
                        )
                    }
                }
            } else {
                items(filteredRepos, key = { "repo_${it.id}" }) { repo ->
                    DiscoveredRepoGlassCard(
                        repo = repo,
                        isAdding = repo.id in ui.addingRepoIds,
                        onOpen = { viewModel.openRepoPreview(repo) },
                        onAdd = { viewModel.addRepoDirectly(repo) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoveredRepoGlassCard(
    repo: DiscoveredGitHubRepo,
    isAdding: Boolean,
    onOpen: () -> Unit,
    onAdd: () -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val originColor = when (repo.origin) {
        RepoDiscoveryOrigin.CURATED -> Color(0xFF4ADE80)
        RepoDiscoveryOrigin.COMMUNITY -> Color(0xFF38BDF8)
        RepoDiscoveryOrigin.DISCOVERED -> Color(0xFFF59E0B)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, elevated = true)
            .clickable(onClick = onOpen)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            EcosystemRepoLogoBadge(
                name = repo.displayName,
                ecosystem = repo.ecosystem,
                iconUrl = repo.iconUrl
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = repo.displayName,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(originColor.copy(alpha = 0.16f))
                            .border(1.dp, originColor.copy(alpha = 0.4f), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(repo.origin.label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = originColor)
                    }
                }
                Text(
                    text = buildString {
                        append(repo.ecosystem.badge)
                        append(" • ")
                        append(repo.fullName.substringBefore('#'))
                        repo.estimatedProviderCount?.let { append(" • $it plugins") }
                    },
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (repo.stars > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(Icons.Outlined.Star, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(14.dp))
                    Text("${repo.stars}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textSecondary)
                }
            }
        }

        if (repo.description.isNotBlank()) {
            Text(
                text = repo.description,
                fontSize = 12.5.sp,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            KestrelGlassPillButton(
                label = "Open & Download",
                icon = Icons.Outlined.FolderOpen,
                filled = true,
                onClick = onOpen,
                modifier = Modifier.weight(1f)
            )
            if (repo.isAdded) {
                KestrelGlassPillButton(
                    label = "Added",
                    icon = Icons.Outlined.Check,
                    accentTint = Color(0xFF4ADE80),
                    onClick = onOpen
                )
            } else {
                KestrelGlassPillButton(
                    label = if (isAdding) "Adding" else "Add Repo",
                    icon = Icons.Outlined.Add,
                    busy = isAdding,
                    onClick = onAdd
                )
            }
        }
    }
}

@Composable
private fun RepoProvidersInspectView(
    repo: DiscoveredGitHubRepo,
    providers: List<DiscoveredProviderPreview>,
    isLoading: Boolean,
    installingIds: Set<String>,
    testingIds: Set<String> = emptySet(),
    testResults: Map<String, PluginTestResult> = emptyMap(),
    notice: String?,
    error: String?,
    headerTextColor: Color,
    headerSubtextColor: Color,
    onDismissBanner: () -> Unit,
    onBack: () -> Unit,
    onAddFullRepo: () -> Unit,
    onDownload: (DiscoveredProviderPreview) -> Unit,
    onTest: (DiscoveredProviderPreview) -> Unit = {}
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()

    WithoutPlatformOverscroll {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            flingBehavior = rememberKestrelFling(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                bottom = navClearance + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "inspect_header") {
                KestrelSubPageHeader(
                    title = repo.displayName,
                    subtitle = "${repo.ecosystem.label} • ${providers.size} provider(s) ready to install",
                    headerTextColor = headerTextColor,
                    headerSubtextColor = headerSubtextColor,
                    onBack = onBack,
                    trailingActions = {
                        KestrelGlassPillButton(
                            label = if (repo.isAdded) "Added" else "+ Add Repo",
                            accentTint = if (repo.isAdded) Color(0xFF4ADE80) else colors.accent,
                            onClick = onAddFullRepo
                        )
                    }
                )
            }

            if (!notice.isNullOrBlank()) {
                item(key = "inspect_notice") { KestrelBannerAlert(notice, isError = false, onDismiss = onDismissBanner) }
            }
            if (!error.isNullOrBlank()) {
                item(key = "inspect_error") { KestrelBannerAlert(error, isError = true, onDismiss = onDismissBanner) }
            }

            if (isLoading) {
                item(key = "inspect_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp)
                            Text("Loading providers from repository...", fontSize = 13.sp, color = colors.textSecondary)
                        }
                    }
                }
            } else if (providers.isEmpty()) {
                item(key = "inspect_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp)
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("No providers parsed yet", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                        Text(
                            "Source URL: ${repo.manifestUrl}",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            } else {
                items(providers, key = { "prov_${it.id}" }) { prov ->
                    val busy = prov.id in installingIds
                    val testing = prov.id in testingIds
                    val testRes = testResults[prov.id]
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 18.dp, elevated = true)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.surfaceHigh)
                                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                val req = rememberKestrelImageRequest(prov.iconUrl, emptyMap(), 88, 88)
                                if (req != null) {
                                    AsyncImage(
                                        model = req,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = prov.name.take(1).uppercase(Locale.US),
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.accent
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = prov.name,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${prov.language} • ${prov.version} • ${prov.types.take(3).joinToString(", ")}",
                                    fontSize = 11.5.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!prov.isMangaOrNovel && prov.downloadUrl.isNotBlank()) {
                                KestrelGlassPillButton(
                                    label = if (testing) "..." else "Test",
                                    icon = Icons.Outlined.PlayArrow,
                                    busy = testing,
                                    accentTint = when {
                                        testRes?.passed == true -> Color(0xFF38BDF8)
                                        testRes?.passed == false -> Color(0xFFEF4444)
                                        else -> colors.textPrimary
                                    },
                                    onClick = { onTest(prov) }
                                )
                            }
                            if (prov.isInstalled) {
                                KestrelGlassPillButton(
                                    label = "Installed",
                                    icon = Icons.Outlined.Check,
                                    accentTint = Color(0xFF4ADE80),
                                    onClick = {}
                                )
                            } else {
                                KestrelGlassPillButton(
                                    label = if (busy) "..." else "Install",
                                    icon = Icons.Outlined.Download,
                                    busy = busy,
                                    filled = true,
                                    onClick = { onDownload(prov) }
                                )
                            }
                        }
                        if (testRes != null) {
                            Text(
                                text = testRes.summary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (testRes.passed) Color(0xFF4ADE80) else Color(0xFFF87171),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
