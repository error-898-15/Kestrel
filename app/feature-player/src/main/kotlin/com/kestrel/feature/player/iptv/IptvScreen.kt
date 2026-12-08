// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player.iptv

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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.TheaterComedy
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.WithoutPlatformOverscroll
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.IptvChannel
import com.kestrel.domain.model.IptvPlaylistSource
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun IptvScreen(
    viewModel: IptvViewModel,
    onOpenChannel: (String) -> Unit,
    onOpenManage: () -> Unit
) {
    val colors = KestrelTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showPlaylistsDialog by remember { mutableStateOf(false) }

    if (state.selectedGroupOriginalName != null) {
        BackHandler { viewModel.closeGroup() }
        IptvGroupChannelsGridScreen(
            title = state.selectedGroupDisplayName,
            channels = state.selectedGroupChannels,
            searchQuery = state.groupSearchQuery,
            onBack = viewModel::closeGroup,
            onSearchQueryChange = viewModel::setGroupSearchQuery,
            onOpenChannel = onOpenChannel
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0B0D))
            .statusBarsPadding()
    ) {
        // Header Row: "Live TV" + Refresh indicator + 3-dot Menu
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Live TV",
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                letterSpacing = (-0.5).sp
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.isLoading) {
                    CircularProgressIndicator(
                        color = colors.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(18.dp)
                    )
                }
                Box {
                    IconButton(onClick = { showOverflowMenu = true }) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "Live TV options",
                            tint = Color.White
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        containerColor = Color(0xFF1E2025)
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Manage groups and channels",
                                    color = Color.White,
                                    fontSize = 15.sp
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                onOpenManage()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Playlists & M3U links",
                                    color = Color.White,
                                    fontSize = 15.sp
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                showPlaylistsDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Update now",
                                    color = Color.White,
                                    fontSize = 15.sp
                                )
                            },
                            onClick = {
                                showOverflowMenu = false
                                viewModel.refreshNow()
                            }
                        )
                    }
                }
            }
        }

        // 6 Circular Quick Action Buttons: Search | Guide | Calendar | On Demand | Sports | Settings
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuickActionButton(
                icon = Icons.Outlined.Search,
                label = "Search",
                active = state.activeAction == IptvQuickAction.SEARCH,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.setQuickAction(IptvQuickAction.SEARCH) }
            )
            QuickActionButton(
                icon = Icons.Outlined.Menu,
                label = "Guide",
                active = state.activeAction == IptvQuickAction.GUIDE,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.setQuickAction(IptvQuickAction.GUIDE) }
            )
            QuickActionButton(
                icon = Icons.Outlined.DateRange,
                label = "Calendar",
                active = state.activeAction == IptvQuickAction.CALENDAR,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.setQuickAction(IptvQuickAction.CALENDAR) }
            )
            QuickActionButton(
                icon = Icons.Outlined.Movie,
                label = "On Demand",
                active = state.activeAction == IptvQuickAction.ON_DEMAND,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.setQuickAction(IptvQuickAction.ON_DEMAND) }
            )
            QuickActionButton(
                icon = Icons.Outlined.SportsSoccer,
                label = "Sports",
                active = state.activeAction == IptvQuickAction.SPORTS,
                modifier = Modifier.weight(1f),
                onClick = { viewModel.setQuickAction(IptvQuickAction.SPORTS) }
            )
            QuickActionButton(
                icon = Icons.Outlined.Settings,
                label = "Settings",
                active = showPlaylistsDialog,
                modifier = Modifier.weight(1f),
                onClick = { showPlaylistsDialog = true }
            )
        }

        // Search input when Search action is active
        if (state.activeAction == IptvQuickAction.SEARCH || state.activeAction == IptvQuickAction.GUIDE) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = { viewModel.setSearchQuery(it) },
                singleLine = true,
                placeholder = {
                    Text(
                        text = if (state.activeAction == IptvQuickAction.GUIDE) "Filter TV Guide channels..." else "Search channel name, number or group...",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 14.sp
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.65f)
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            if (state.searchQuery.isNotEmpty()) viewModel.setSearchQuery("")
                            else viewModel.clearQuickAction()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear",
                            tint = Color.White.copy(alpha = 0.7f)
                        )
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.White.copy(alpha = 0.45f),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        if (state.errorMessage != null && state.totalChannelsCount == 0) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF1A1517))
                    .border(1.dp, Color(0x66FF5252), RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = state.errorMessage ?: "Unable to load IPTV channels",
                        color = Color.White,
                        fontSize = 14.sp
                    )
                    TextButton(onClick = { viewModel.refreshNow() }) {
                        Text("Retry", color = colors.accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        WithoutPlatformOverscroll {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                flingBehavior = rememberKestrelFling(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (state.activeAction) {
                    IptvQuickAction.SEARCH,
                    IptvQuickAction.ON_DEMAND,
                    IptvQuickAction.SPORTS -> {
                        item(key = "filter_header") {
                            val title = when (state.activeAction) {
                                IptvQuickAction.SEARCH -> "Search results (${state.filteredChannels.size})"
                                IptvQuickAction.ON_DEMAND -> "On Demand (${state.filteredChannels.size})"
                                IptvQuickAction.SPORTS -> "Sports Channels (${state.filteredChannels.size})"
                                else -> ""
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = title,
                                    color = Color.White.copy(alpha = 0.8f),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Show All Groups",
                                    color = colors.accent,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable { viewModel.clearQuickAction() }
                                )
                            }
                        }
                        if (state.filteredChannels.isEmpty() && !state.isLoading) {
                            item(key = "filter_empty") {
                                IptvEmptyMessageCard("No matching channels found.")
                            }
                        } else {
                            items(
                                items = state.filteredChannels,
                                key = { ch -> "flt_${ch.id}" },
                                contentType = { "channel_row" }
                            ) { ch ->
                                IptvChannelCard(
                                    channel = ch,
                                    groupDisplayName = ch.groupTitle,
                                    onClick = { onOpenChannel(ch.id) }
                                )
                            }
                        }
                    }

                    IptvQuickAction.GUIDE,
                    IptvQuickAction.CALENDAR -> {
                        item(key = "guide_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (state.activeAction == IptvQuickAction.GUIDE) "TV Guide • Now & Next"
                                    else "Today's Live Schedule",
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Back to Groups",
                                    color = colors.accent,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable { viewModel.clearQuickAction() }
                                )
                            }
                        }
                        items(
                            items = state.guideRows,
                            key = { row -> "guide_${row.channel.id}" },
                            contentType = { "guide_row" }
                        ) { row ->
                            IptvGuideCard(
                                row = row,
                                onClick = { onOpenChannel(row.channel.id) }
                            )
                        }
                    }

                    IptvQuickAction.NONE -> {
                        if (state.totalChannelsCount == 0 && state.isLoading) {
                            item(key = "loading_placeholder") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 48.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        CircularProgressIndicator(color = colors.accent)
                                        Text(
                                            text = "Loading live IPTV channels...",
                                            color = Color.White.copy(alpha = 0.72f),
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            }
                        } else {
                            // 1. "Recently watched" genre card -> opens dedicated channel grid page
                            if (state.recentlyWatched.isNotEmpty()) {
                                item(key = RECENT_GROUP_KEY, contentType = "recent_header") {
                                    RecentlyWatchedCard(
                                        channels = state.recentlyWatched,
                                        expanded = false,
                                        onToggleExpand = { viewModel.openGroup(RECENT_GROUP_KEY) }
                                    )
                                }
                            }

                            // 2. Genre cards with preview logos + > chevron -> opens dedicated channel grid page
                            items(
                                items = state.groups,
                                key = { grp -> "grp_${grp.originalName}" },
                                contentType = { "group_header" }
                            ) { group ->
                                IptvGroupCard(
                                    group = group,
                                    expanded = false,
                                    onToggleExpand = { viewModel.openGroup(group.originalName) },
                                    onToggleFavorite = { viewModel.toggleGroupFavorite(group.originalName) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPlaylistsDialog) {
        IptvPlaylistsDialog(
            playlists = state.playlists,
            isLoading = state.isLoading,
            onDismiss = { showPlaylistsDialog = false },
            onAddPlaylist = { name, url -> viewModel.addPlaylist(name, url) },
            onRemovePlaylist = { id -> viewModel.removePlaylist(id) },
            onTogglePlaylist = { id, enabled -> viewModel.togglePlaylistEnabled(id, enabled) },
            onRefreshNow = { viewModel.refreshNow() },
            onOpenManage = {
                showPlaylistsDialog = false
                onOpenManage()
            }
        )
    }
}

@Composable
private fun QuickActionButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (active) Color.White else Color(0xFF17191D)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) Color.Black else Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) Color.White else Color.White.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RecentlyWatchedCard(
    channels: List<IptvChannel>,
    expanded: Boolean,
    onToggleExpand: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF15161A))
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(18.dp))
            .clickable(onClick = onToggleExpand)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF212328)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.History,
                contentDescription = "Recently watched",
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = "Recently watched",
                fontSize = 16.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                channels.take(3).forEach { ch ->
                    MiniChannelLogoBadge(logoUrl = ch.logoUrl)
                }
                Text(
                    text = if (channels.size == 1) "1 channel" else "${channels.size} channels",
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
        }

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Color(0xFF21232B)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "Open genre channels",
                tint = Color.White.copy(alpha = 0.88f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun IptvGroupCard(
    group: IptvGroupUi,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF15161A))
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(18.dp))
            .clickable(onClick = onToggleExpand)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF212328)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = groupCategoryIcon(group.originalName),
                contentDescription = group.displayName,
                tint = Color.White,
                modifier = Modifier.size(23.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = group.displayName,
                fontSize = 16.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                group.previewLogos.forEach { logo ->
                    MiniChannelLogoBadge(logoUrl = logo)
                }
                Spacer(modifier = Modifier.width(2.dp))
                val extraCount = (group.channelCount - group.previewLogos.size).coerceAtLeast(0)
                Text(
                    text = if (extraCount > 0 && group.previewLogos.isNotEmpty()) "+$extraCount more" else "${group.channelCount} channels",
                    fontSize = 12.5.sp,
                    color = Color.White.copy(alpha = 0.66f),
                    fontWeight = FontWeight.Medium
                )
            }
        }

        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = if (group.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription = "Favorite group",
                tint = if (group.isFavorite) Color(0xFFFFC107) else Color.White.copy(alpha = 0.72f),
                modifier = Modifier.size(22.dp)
            )
        }

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Color(0xFF21232B)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "Open genre channels",
                tint = Color.White.copy(alpha = 0.88f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun IptvChannelCard(
    channel: IptvChannel,
    groupDisplayName: String,
    onClick: () -> Unit
) {
    val logoReq = rememberKestrelImageRequest(
        url = channel.logoUrl,
        headers = emptyMap(),
        width = 148,
        height = 96
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF141519))
            .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .width(74.dp)
                .height(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF0A0B0E)),
            contentAlignment = Alignment.Center
        ) {
            if (logoReq != null) {
                AsyncImage(
                    model = logoReq,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                )
            } else {
                Text(
                    text = channel.name.trim().take(3).uppercase(),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = "${channel.number}  ${channel.name}",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = groupDisplayName,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.56f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun IptvGuideCard(
    row: IptvGuideRow,
    onClick: () -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val nowTime = remember(row.nowProgram.startTimeMs) {
        "${timeFmt.format(Date(row.nowProgram.startTimeMs))} - ${timeFmt.format(Date(row.nowProgram.endTimeMs))}"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF15161A))
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MiniChannelLogoBadge(logoUrl = row.channel.logoUrl, widthDp = 62, heightDp = 42)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = "${row.channel.number} ${row.channel.name}",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "LIVE $nowTime • ${row.nowProgram.title}",
                color = Color(0xFF2EE59D),
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Next: ${row.nextProgram.title}",
                color = Color.White.copy(alpha = 0.56f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Outlined.PlayArrow,
            contentDescription = "Watch",
            tint = Color.White.copy(alpha = 0.82f)
        )
    }
}

@Composable
private fun MiniChannelLogoBadge(
    logoUrl: String?,
    widthDp: Int = 28,
    heightDp: Int = 18
) {
    val req = rememberKestrelImageRequest(url = logoUrl, headers = emptyMap(), width = 96, height = 64)
    Box(
        modifier = Modifier
            .width(widthDp.dp)
            .height(heightDp.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFF0A0B0E)),
        contentAlignment = Alignment.Center
    ) {
        if (req != null) {
            AsyncImage(
                model = req,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(1.5.dp)
            )
        }
    }
}

@Composable
private fun IptvEmptyMessageCard(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF15161A))
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = message, color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp)
    }
}

@Composable
fun IptvPlaylistsDialog(
    playlists: List<IptvPlaylistSource>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onAddPlaylist: (String, String) -> Unit,
    onRemovePlaylist: (String) -> Unit,
    onTogglePlaylist: (String, Boolean) -> Unit,
    onRefreshNow: () -> Unit,
    onOpenManage: () -> Unit
) {
    val colors = KestrelTheme.colors
    var nameInput by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF17191E),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("IPTV Playlists", color = Color.White, fontWeight = FontWeight.Bold)
                IconButton(onClick = onRefreshNow, enabled = !isLoading) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Update playlists",
                        tint = colors.accent
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                playlists.forEach { src ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF21242B))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = src.name,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${src.channelCount} ch • ${src.url}",
                                color = Color.White.copy(alpha = 0.56f),
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = src.enabled,
                            onCheckedChange = { checked -> onTogglePlaylist(src.id, checked) }
                        )
                        if (!src.isDefault) {
                            IconButton(
                                onClick = { onRemovePlaylist(src.id) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Remove playlist",
                                    tint = Color(0xFFFF6B6B)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Add custom M3U / M3U8 link",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    placeholder = { Text("Playlist name (optional)", color = Color.White.copy(alpha = 0.45f)) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    singleLine = true,
                    placeholder = { Text("https://.../playlist.m3u", color = Color.White.copy(alpha = 0.45f)) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.accent.copy(alpha = 0.16f))
                        .border(1.dp, colors.accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .clickable {
                            val clean = urlInput.trim()
                            if (clean.isNotEmpty()) {
                                onAddPlaylist(nameInput, clean)
                                nameInput = ""
                                urlInput = ""
                            }
                        }
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Add Playlist URL",
                        color = colors.accent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onOpenManage) {
                Text("Manage Groups", color = colors.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = Color.White.copy(alpha = 0.8f))
            }
        }
    )
}

internal fun groupCategoryIcon(groupName: String): ImageVector {
    val g = groupName.lowercase()
    return when {
        "movie" in g || "cinema" in g || "film" in g -> Icons.Outlined.Movie
        "music" in g || "radio" in g -> Icons.Outlined.MusicNote
        "shop" in g -> Icons.Outlined.ShoppingBag
        "sport" in g -> Icons.Outlined.SportsSoccer
        "news" in g -> Icons.Outlined.Newspaper
        "anim" in g || "kid" in g || "cartoon" in g -> Icons.Outlined.ChildCare
        "relig" in g || "public" in g -> Icons.Outlined.Public
        "general" in g || "entertain" in g || "comedy" in g -> Icons.Outlined.TheaterComedy
        "classic" in g || "series" in g -> Icons.Outlined.Tv
        else -> Icons.Outlined.LiveTv
    }
}


@Composable
private fun IptvGroupChannelsGridScreen(
    title: String,
    channels: List<IptvChannel>,
    searchQuery: String,
    onBack: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenChannel: (String) -> Unit
) {
    val colors = KestrelTheme.colors
    var searchOpen by remember { mutableStateOf(searchQuery.isNotBlank()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0B0D))
            .statusBarsPadding()
    ) {
        // Dedicated Genre Header: <- Genre Name + Search icon (NO top quality filter pills)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back to Live TV",
                    tint = Color.White
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${channels.size} channels",
                    color = Color.White.copy(alpha = 0.58f),
                    fontSize = 12.sp
                )
            }
            IconButton(
                onClick = {
                    if (searchOpen && searchQuery.isNotBlank()) {
                        onSearchQueryChange("")
                    }
                    searchOpen = !searchOpen
                }
            ) {
                Icon(
                    imageVector = if (searchOpen) Icons.Outlined.Close else Icons.Outlined.Search,
                    contentDescription = "Search channels in $title",
                    tint = Color.White
                )
            }
        }

        if (searchOpen) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                placeholder = {
                    Text(
                        text = "Search in $title...",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 14.sp
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.65f)
                    )
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
            )
        }

        if (channels.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No channels found in $title.",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 14.sp
                )
            }
        } else {
            WithoutPlatformOverscroll {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 108.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    gridItems(
                        items = channels,
                        key = { ch -> "grid_ch_${ch.id}" }
                    ) { channel ->
                        IptvLogoGridTile(
                            channel = channel,
                            onClick = { onOpenChannel(channel.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IptvLogoGridTile(
    channel: IptvChannel,
    onClick: () -> Unit
) {
    val logoReq = rememberKestrelImageRequest(
        url = channel.logoUrl,
        headers = emptyMap(),
        width = 220,
        height = 140
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF14151A))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (logoReq != null) {
                AsyncImage(
                    model = logoReq,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                )
            } else {
                Text(
                    text = channel.name.take(3).uppercase(),
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        Text(
            text = channel.name,
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
