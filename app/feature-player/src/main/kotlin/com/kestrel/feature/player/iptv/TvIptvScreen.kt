// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player.iptv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.ui.focus.onFocusChanged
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
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.IptvChannel

@Composable
fun TvIptvScreen(
    viewModel: IptvViewModel,
    onOpenChannel: (String) -> Unit,
    onOpenManage: () -> Unit
) {
    val colors = KestrelTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showPlaylistsDialog by remember { mutableStateOf(false) }

    if (state.selectedGroupOriginalName != null) {
        BackHandler { viewModel.closeGroup() }
        TvIptvGroupChannelsScreen(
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
            .background(colors.canvas)
            .padding(start = 28.dp, end = 28.dp, top = 74.dp, bottom = 18.dp)
    ) {
        // Header Row + Quick Actions Pill Rail
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.LiveTv,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = "Live TV",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
                Text(
                    text = "${state.totalChannelsCount} channels",
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.62f)
                )
                if (state.isLoading) {
                    CircularProgressIndicator(
                        color = colors.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    TvActionChip(
                        icon = Icons.Outlined.Search,
                        label = "Search",
                        active = state.activeAction == IptvQuickAction.SEARCH,
                        onClick = { viewModel.setQuickAction(IptvQuickAction.SEARCH) }
                    )
                }
                item {
                    TvActionChip(
                        icon = Icons.Outlined.Menu,
                        label = "Guide",
                        active = state.activeAction == IptvQuickAction.GUIDE,
                        onClick = { viewModel.setQuickAction(IptvQuickAction.GUIDE) }
                    )
                }
                item {
                    TvActionChip(
                        icon = Icons.Outlined.DateRange,
                        label = "Calendar",
                        active = state.activeAction == IptvQuickAction.CALENDAR,
                        onClick = { viewModel.setQuickAction(IptvQuickAction.CALENDAR) }
                    )
                }
                item {
                    TvActionChip(
                        icon = Icons.Outlined.Movie,
                        label = "On Demand",
                        active = state.activeAction == IptvQuickAction.ON_DEMAND,
                        onClick = { viewModel.setQuickAction(IptvQuickAction.ON_DEMAND) }
                    )
                }
                item {
                    TvActionChip(
                        icon = Icons.Outlined.SportsSoccer,
                        label = "Sports",
                        active = state.activeAction == IptvQuickAction.SPORTS,
                        onClick = { viewModel.setQuickAction(IptvQuickAction.SPORTS) }
                    )
                }
                item {
                    TvActionChip(
                        icon = Icons.Outlined.Tune,
                        label = "Manage",
                        active = false,
                        onClick = onOpenManage
                    )
                }
                item {
                    TvActionChip(
                        icon = Icons.Outlined.Settings,
                        label = "Playlists",
                        active = showPlaylistsDialog,
                        onClick = { showPlaylistsDialog = true }
                    )
                }
                item {
                    TvActionChip(
                        icon = Icons.Outlined.Refresh,
                        label = "Update",
                        active = false,
                        onClick = { viewModel.refreshNow() }
                    )
                }
            }
        }

        if (state.activeAction == IptvQuickAction.SEARCH || state.activeAction == IptvQuickAction.GUIDE) {
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = { viewModel.setSearchQuery(it) },
                singleLine = true,
                placeholder = { Text("Search TV channels or categories...", color = Color.White.copy(alpha = 0.45f)) },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth(0.55f)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        WithoutPlatformOverscroll {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                flingBehavior = rememberKestrelFling(),
                contentPadding = PaddingValues(bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (state.activeAction) {
                    IptvQuickAction.SEARCH,
                    IptvQuickAction.ON_DEMAND,
                    IptvQuickAction.SPORTS -> {
                        items(
                            items = state.filteredChannels,
                            key = { ch -> "tv_flt_${ch.id}" }
                        ) { ch ->
                            TvIptvChannelRowCard(
                                channel = ch,
                                subtitle = ch.groupTitle,
                                onClick = { onOpenChannel(ch.id) }
                            )
                        }
                    }

                    IptvQuickAction.GUIDE,
                    IptvQuickAction.CALENDAR -> {
                        items(
                            items = state.guideRows,
                            key = { row -> "tv_guide_${row.channel.id}" }
                        ) { row ->
                            TvIptvChannelRowCard(
                                channel = row.channel,
                                subtitle = "LIVE • ${row.nowProgram.title}  |  Next: ${row.nextProgram.title}",
                                onClick = { onOpenChannel(row.channel.id) }
                            )
                        }
                    }

                    IptvQuickAction.NONE -> {
                        if (state.recentlyWatched.isNotEmpty()) {
                            item(key = "tv_recent_header") {
                                TvGroupCard(
                                    title = "Recently watched",
                                    countText = "${state.recentlyWatched.size} channels",
                                    previewLogos = state.recentlyWatched.mapNotNull { it.logoUrl?.takeIf(String::isNotBlank) }.take(4),
                                    icon = Icons.Outlined.History,
                                    expanded = false,
                                    isFavorite = false,
                                    showFavoriteToggle = false,
                                    onToggleExpand = { viewModel.openGroup(RECENT_GROUP_KEY) },
                                    onToggleFavorite = {}
                                )
                            }
                        }

                        items(
                            items = state.groups,
                            key = { "tv_grp_${it.originalName}" }
                        ) { group ->
                            val extra = (group.channelCount - group.previewLogos.size).coerceAtLeast(0)
                            val countText = if (extra > 0 && group.previewLogos.isNotEmpty()) {
                                "+$extra more • ${group.channelCount} channels"
                            } else {
                                "${group.channelCount} channels"
                            }
                            TvGroupCard(
                                title = group.displayName,
                                countText = countText,
                                previewLogos = group.previewLogos,
                                icon = groupCategoryIcon(group.originalName),
                                expanded = false,
                                isFavorite = group.isFavorite,
                                showFavoriteToggle = true,
                                onToggleExpand = { viewModel.openGroup(group.originalName) },
                                onToggleFavorite = { viewModel.toggleGroupFavorite(group.originalName) }
                            )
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
private fun TvActionChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val fg = when {
        focused -> Color.Black
        active -> Color.Black
        else -> Color.White.copy(alpha = 0.88f)
    }
    Row(
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.06f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                focusedBackground = Color.White,
                unfocusedBackground = if (active) Color.White else Color(0xFF17191E),
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = fg, modifier = Modifier.size(16.dp))
        Text(text = label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = fg)
    }
}

@Composable
private fun TvGroupCard(
    title: String,
    countText: String,
    previewLogos: List<String?> = emptyList(),
    icon: ImageVector,
    expanded: Boolean,
    isFavorite: Boolean,
    showFavoriteToggle: Boolean,
    onToggleExpand: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        var cardFocused by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { cardFocused = it.isFocused || it.hasFocus }
                .tvFocusable(
                    shape = RoundedCornerShape(16.dp),
                    focusedScale = 1.02f,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                    focusedBackground = Color(0xFF23262E),
                    unfocusedBackground = Color(0xFF15161B),
                    onClick = onToggleExpand
                )
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF23262E)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = title, tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    previewLogos.take(4).forEach { logo ->
                        val req = rememberKestrelImageRequest(url = logo, headers = emptyMap(), width = 88, height = 56)
                        Box(
                            modifier = Modifier
                                .width(32.dp)
                                .height(20.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF0A0B0E)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (req != null) {
                                AsyncImage(
                                    model = req,
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().padding(2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = countText,
                        fontSize = 12.5.sp,
                        color = Color.White.copy(alpha = 0.66f)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (cardFocused) 0.16f else 0.08f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = "Open genre channels",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (showFavoriteToggle) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .tvFocusable(
                        shape = RoundedCornerShape(16.dp),
                        focusedScale = 1.06f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                        focusedBackground = Color(0xFF23262E),
                        unfocusedBackground = Color(0xFF15161B),
                        onClick = onToggleFavorite
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = "Favorite",
                    tint = if (isFavorite) Color(0xFFFFC107) else Color.White.copy(alpha = 0.72f)
                )
            }
        }
    }
}

@Composable
private fun TvIptvTileCard(
    channel: IptvChannel,
    onClick: () -> Unit
) {
    val logoReq = rememberKestrelImageRequest(url = channel.logoUrl, headers = emptyMap(), width = 220, height = 132)
    Column(
        modifier = Modifier
            .width(196.dp)
            .tvFocusable(
                shape = RoundedCornerShape(16.dp),
                focusedScale = 1.06f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = Color.White.copy(alpha = 0.10f),
                focusedBackground = Color(0xFF23262F),
                unfocusedBackground = Color(0xFF14161A),
                onClick = onClick
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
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
                        .padding(8.dp)
                )
            } else {
                Text(
                    text = channel.name.take(3).uppercase(),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
        }
        Text(
            text = "${channel.number}  ${channel.name}",
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = channel.groupTitle,
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.6f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TvIptvChannelRowCard(
    channel: IptvChannel,
    subtitle: String,
    onClick: () -> Unit
) {
    val logoReq = rememberKestrelImageRequest(url = channel.logoUrl, headers = emptyMap(), width = 140, height = 90)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(16.dp),
                focusedScale = 1.02f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                focusedBackground = Color(0xFF23262F),
                unfocusedBackground = Color(0xFF14161A),
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .width(78.dp)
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
                    text = channel.name.take(3).uppercase(),
                    color = Color.White.copy(alpha = 0.65f),
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${channel.number}  ${channel.name}",
                color = Color.White,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.62f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}


@Composable
private fun TvIptvGroupChannelsScreen(
    title: String,
    channels: List<IptvChannel>,
    searchQuery: String,
    onBack: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenChannel: (String) -> Unit
) {
    val colors = KestrelTheme.colors
    var showSearch by remember { mutableStateOf(searchQuery.isNotBlank()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(start = 28.dp, end = 28.dp, top = 74.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Dedicated TV Genre Header: <- Back + Genre Title + Search button (NO quality filter pills)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.06f,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = Color(0xFF17191E),
                            onClick = onBack
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("Back", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }

                Column {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${channels.size} channels",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 12.5.sp
                    )
                }
            }

            TvActionChip(
                icon = if (showSearch) Icons.Outlined.Close else Icons.Outlined.Search,
                label = if (showSearch) "Hide Search" else "Search",
                active = showSearch,
                onClick = {
                    if (showSearch && searchQuery.isNotBlank()) onSearchQueryChange("")
                    showSearch = !showSearch
                }
            )
        }

        if (showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                placeholder = {
                    Text(
                        text = "Filter channels in $title...",
                        color = Color.White.copy(alpha = 0.45f)
                    )
                },
                leadingIcon = {
                    Icon(Icons.Outlined.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.7f))
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (channels.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No channels found in $title.",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 15.sp
                )
            }
        } else {
            WithoutPlatformOverscroll {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    gridItems(
                        items = channels,
                        key = { ch -> "tv_grid_ch_${ch.id}" }
                    ) { ch ->
                        TvIptvGridLogoTile(
                            channel = ch,
                            onClick = { onOpenChannel(ch.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvIptvGridLogoTile(
    channel: IptvChannel,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val logoReq = rememberKestrelImageRequest(url = channel.logoUrl, headers = emptyMap(), width = 220, height = 132)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(16.dp),
                focusedScale = 1.06f,
                focusedBorderColor = colors.accent,
                unfocusedBorderColor = Color.White.copy(alpha = 0.10f),
                focusedBackground = Color(0xFF23262F),
                unfocusedBackground = Color(0xFF14161A),
                onClick = onClick
            )
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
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
                        .padding(8.dp)
                )
            } else {
                Text(
                    text = channel.name.take(3).uppercase(),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.72f)
                )
            }
        }
        Text(
            text = channel.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
