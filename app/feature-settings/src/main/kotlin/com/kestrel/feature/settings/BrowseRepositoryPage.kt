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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.DiscoveredGitHubRepo
import com.kestrel.domain.model.DiscoveredProviderPreview
import com.kestrel.domain.model.RepoEcosystemCategory

/**
 * Settings -> Browse Repository folder for BOTH Phone and Android TV.
 * Automatically discovers repositories from GitHub across CS3, Nuvio, Stremio, AnymeX,
 * Legado, Vega, Zangetsu, SkyStream, Hikari & Aniyomi, displays Added vs. Not Added status,
 * opens repositories inline, and downloads/installs providers directly.
 */
@Composable
fun BrowseRepositoryPage(
    isTv: Boolean = false,
    onBack: () -> Unit,
    viewModel: KestrelNextViewModel = hiltViewModel()
) {
    val state by viewModel.browseState.collectAsState()
    val colors = KestrelTheme.colors

    val filteredRepos = state.repos.filter { repo ->
        when (state.statusFilter) {
            RepoStatusFilter.ALL -> true
            RepoStatusFilter.ADDED -> repo.isAdded
            RepoStatusFilter.NOT_ADDED -> !repo.isAdded
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = if (isTv) 32.dp else 16.dp, vertical = if (isTv) 22.dp else 12.dp)
    ) {
        // Header bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        if (state.activeRepo != null) viewModel.closeInspectedRepo() else onBack()
                    },
                    modifier = if (isTv) Modifier.tvFocusable() else Modifier
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                }
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = state.activeRepo?.displayName ?: "Browse Repository",
                        color = colors.textPrimary,
                        fontSize = if (isTv) 24.sp else 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (state.activeRepo != null) {
                            "Open repo · Install providers directly"
                        } else {
                            "Auto-discovered GitHub repos (CS3, Nuvio, Stremio, AnymeX, Legado & more)"
                        },
                        color = colors.textSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            if (state.activeRepo == null) {
                OutlinedButton(
                    onClick = { viewModel.loadDiscoveredRepos(forceRefresh = true) },
                    modifier = if (isTv) Modifier.tvFocusable() else Modifier
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scan GitHub")
                }
            }
        }

        state.notice?.let { msg ->
            Spacer(Modifier.height(8.dp))
            Text(msg, color = Color(0xFF4ADE80), fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
        state.error?.let { err ->
            Spacer(Modifier.height(8.dp))
            Text(err, color = Color(0xFFF87171), fontSize = 13.sp)
        }

        Spacer(Modifier.height(12.dp))

        val activeRepo = state.activeRepo
        if (activeRepo != null) {
            // Provider Inspection & Download View
            RepoProviderInspectorContent(
                repo = activeRepo,
                providers = state.inspectedProviders,
                isLoading = state.isInspectingProviders,
                busyIds = state.busyIds,
                isTv = isTv,
                onInstall = { viewModel.installProvider(activeRepo, it) }
            )
            return
        }

        // Search input
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = { viewModel.setRepoSearchQuery(it) },
            placeholder = { Text("Search GitHub repos (e.g. cloudstream, anymex, legado, nuvio)...") },
            singleLine = true,
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                Text(
                    text = "Go",
                    color = colors.accent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable { viewModel.loadDiscoveredRepos(forceRefresh = true) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(10.dp))

        // Ecosystem filter tabs
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            items(RepoEcosystemCategory.entries) { eco ->
                val selected = state.selectedEcosystem == eco
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) colors.accent else colors.surface)
                        .border(1.dp, if (selected) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                        .then(if (isTv) Modifier.tvFocusable() else Modifier)
                        .clickable { viewModel.setEcosystemFilter(eco) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = eco.label,
                        color = if (selected) Color.White else colors.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Added / Not Added segmented filter
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RepoStatusFilter.entries.forEach { filter ->
                val selected = state.statusFilter == filter
                val count = when (filter) {
                    RepoStatusFilter.ALL -> state.repos.size
                    RepoStatusFilter.ADDED -> state.repos.count { it.isAdded }
                    RepoStatusFilter.NOT_ADDED -> state.repos.count { !it.isAdded }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) colors.surfaceHigh else colors.surfaceLow)
                        .border(1.dp, if (selected) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                        .then(if (isTv) Modifier.tvFocusable() else Modifier)
                        .clickable { viewModel.setStatusFilter(filter) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "${filter.label} ($count)",
                        color = colors.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (state.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent)
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 32.dp)
            ) {
                items(filteredRepos, key = { it.id }) { repo ->
                    DiscoveredRepoCard(
                        repo = repo,
                        isBusy = repo.id in state.busyIds,
                        isTv = isTv,
                        onAdd = { viewModel.addDiscoveredRepo(repo) },
                        onOpen = { viewModel.openRepoInBrowser(repo) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoveredRepoCard(
    repo: DiscoveredGitHubRepo,
    isBusy: Boolean,
    isTv: Boolean,
    onAdd: () -> Unit,
    onOpen: () -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceLow)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = repo.displayName,
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${repo.ecosystem.badge} · ${repo.fullName} · ★ ${repo.stars}",
                    color = colors.textSecondary,
                    fontSize = 12.sp
                )
            }
            Text(
                text = if (repo.isAdded) "Added" else "Not Added",
                color = if (repo.isAdded) Color(0xFF4ADE80) else colors.textSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (repo.description.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = repo.description,
                color = colors.textSecondary,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onOpen,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                modifier = if (isTv) Modifier.tvFocusable() else Modifier
            ) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open & Download")
            }
            if (!repo.isAdded) {
                OutlinedButton(
                    onClick = onAdd,
                    enabled = !isBusy,
                    modifier = if (isTv) Modifier.tvFocusable() else Modifier
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isBusy) "Adding..." else "Add Repo")
                }
            }
        }
    }
}

@Composable
private fun RepoProviderInspectorContent(
    repo: DiscoveredGitHubRepo,
    providers: List<DiscoveredProviderPreview>,
    isLoading: Boolean,
    busyIds: Set<String>,
    isTv: Boolean,
    onInstall: (DiscoveredProviderPreview) -> Unit
) {
    val colors = KestrelTheme.colors
    if (isLoading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = colors.accent)
                Spacer(Modifier.height(10.dp))
                Text("Fetching manifest for ${repo.fullName}...", color = colors.textSecondary, fontSize = 13.sp)
            }
        }
        return
    }
    if (providers.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No compatible providers found in ${repo.manifestUrl}", color = colors.textSecondary)
        }
        return
    }
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        items(providers, key = { it.id }) { provider ->
            val busy = provider.id in busyIds
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceLow)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = provider.name,
                        color = colors.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${provider.language.uppercase()} · ${provider.version} · ${provider.types.joinToString(", ")}",
                        color = colors.textSecondary,
                        fontSize = 12.sp
                    )
                }
                if (provider.isInstalled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = Color(0xFF4ADE80), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Installed", color = Color(0xFF4ADE80), fontSize = 13.sp)
                    }
                } else {
                    Button(
                        onClick = { onInstall(provider) },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                        modifier = if (isTv) Modifier.tvFocusable() else Modifier
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (busy) "Installing..." else "Download")
                    }
                }
            }
        }
    }
}
