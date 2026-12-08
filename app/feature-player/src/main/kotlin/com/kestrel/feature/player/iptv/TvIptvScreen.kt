// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player.iptv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.History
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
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
import kotlinx.coroutines.flow.distinctUntilChanged

private const val TV_IPTV_LIST_PAGE_SIZE = 40
private const val TV_IPTV_GRID_PAGE_SIZE = 50

@Composable
fun TvIptvScreen(
    viewModel: IptvViewModel,
    onOpenChannel: (String) -> Unit,
    onOpenManage: () -> Unit
) {
    val colors = KestrelTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showPlaylistsDialog by remember { mutableStateOf(false) }

    // Dedicated TV Genre Channels Page (opens when any Genre card is clicked — NO quality bar at top)
    if (state.selectedGenreKey != null) {
        BackHandler { viewModel.closeGenre() }
        TvIptvGenrePage(
            title = state.selectedGenreTitle,
            channels = state.selectedGenreChannels,
            searchQuery = state.genreSearchQuery,
            onSearchQueryChange = viewModel::setGenreSearchQuery,
            onBack = viewModel::closeGenre,
            onOpenChannel = onOpenChannel
        )
        return
    }

    if (state.activeAction != IptvQuickAction.NONE) {
        BackHandler { viewModel.clearQuickAction() }
    }

    val listState = rememberLazyListState()
    var groupsVisibleCount by remember(state.groups.size) { mutableIntStateOf(TV_IPTV_LIST_PAGE_SIZE) }
    var filteredVisibleCount by remember(state.activeAction, state.searchQuery, state.filteredChannels.size) {
        mutableIntStateOf(TV_IPTV_LIST_PAGE_SIZE)
    }
    var guideVisibleCount by remember(state.activeAction, state.searchQuery, state.guideRows.size) {
        mutableIntStateOf(TV_IPTV_LIST_PAGE_SIZE)
    }

    LaunchedEffect(listState, state.activeAction, state.groups.size, state.filteredChannels.size, state.guideRows.size) {
        snapshotFlow {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 6
        }
            .distinctUntilChanged()
            .collect { nearBottom ->
                if (nearBottom) {
                    when (state.activeAction) {
                        IptvQuickAction.NONE -> {
                            if (groupsVisibleCount < state.groups.size) {
                                groupsVisibleCount = (groupsVisibleCount + TV_IPTV_LIST_PAGE_SIZE).coerceAtMost(state.groups.size)
                            }
                        }
                        IptvQuickAction.SEARCH,
                        IptvQuickAction.ON_DEMAND,
                        IptvQuickAction.SPORTS -> {
                            if (filteredVisibleCount < state.filteredChannels.size) {
                                filteredVisibleCount = (filteredVisibleCount + TV_IPTV_LIST_PAGE_SIZE).coerceAtMost(state.filteredChannels.size)
                            }
                        }
                        IptvQuickAction.GUIDE,
                        IptvQuickAction.CALENDAR -> {
                            if (guideVisibleCount < state.guideRows.size) {
                                guideVisibleCount = (guideVisibleCount + TV_IPTV_LIST_PAGE_SIZE).coerceAtMost(state.guideRows.size)
                            }
                        }
                    }
                }
            }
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
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = Color.White)) { append("Live ") }
                        withStyle(SpanStyle(color = colors.accent)) { append("TV") }
                    },
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold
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
                state = listState,
                modifier = Modifier.fillMaxSize(),
                flingBehavior = rememberKestrelFling(),
                contentPadding = PaddingValues(bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (state.activeAction) {
                    IptvQuickAction.SEARCH,
                    IptvQuickAction.ON_DEMAND,
                    IptvQuickAction.SPORTS -> {
                        val pageItems = state.filteredChannels.take(filteredVisibleCount)
                        items(
                            items = pageItems,
                            key = { ch -> "tv_flt_${ch.id}" }
                        ) { ch ->
                            TvIptvChannelRowCard(
                                channel = ch,
                                subtitle = ch.groupTitle,
                                onClick = { onOpenChannel(ch.id) }
                            )
                        }
                        if (pageItems.size < state.filteredChannels.size) {
                            item(key = "tv_flt_paging") {
                                TvIptvPagingFooter(loaded = pageItems.size, total = state.filteredChannels.size)
                            }
                        }
                    }

                    IptvQuickAction.GUIDE,
                    IptvQuickAction.CALENDAR -> {
                        val guidePage = state.guideRows.take(guideVisibleCount)
                        items(
                            items = guidePage,
                            key = { row -> "tv_guide_${row.channel.id}" }
                        ) { row ->
                            TvIptvChannelRowCard(
                                channel = row.channel,
                                subtitle = "Now: ${row.nowProgram.title}  •  Next: ${row.nextProgram.title}",
                                onClick = { onOpenChannel(row.channel.id) }
                            )
                        }
                        if (guidePage.size < state.guideRows.size) {
                            item(key = "tv_guide_paging") {
                                TvIptvPagingFooter(loaded = guidePage.size, total = state.guideRows.size)
                            }
                        }
                    }

                    IptvQuickAction.NONE -> {
                        if (state.totalChannelsCount == 0 && state.isLoading) {
                            item(key = "tv_loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 64.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = colors.accent)
                                }
                            }
                        } else {
                            if (state.recentlyWatched.isNotEmpty()) {
                                item(key = "tv_recent_hdr") {
                                    TvGroupCard(
                                        title = "Recently watched",
                                        countText = "${state.recentlyWatched.size} channels",
                                        icon = Icons.Outlined.History,
                                        isFavorite = false,
                                        showFavoriteToggle = false,
                                        onClick = { viewModel.openGenre(RECENT_GROUP_KEY) },
                                        onToggleFavorite = {}
                                    )
                                }
                            }

                            val visibleGroupsPage = state.groups.take(groupsVisibleCount)
                            items(
                                items = visibleGroupsPage,
                                key = { grp -> "tv_grp_${grp.originalName}" }
                            ) { group ->
                                TvGroupCard(
                                    title = group.displayName,
                                    countText = "${group.channelCount} channels",
                                    icon = groupCategoryIcon(group.displayName),
                                    isFavorite = group.isFavorite,
                                    showFavoriteToggle = true,
                                    onClick = { viewModel.openGenre(group.originalName) },
                                    onToggleFavorite = { viewModel.toggleGroupFavorite(group.originalName) }
                                )
                            }

                            if (visibleGroupsPage.size < state.groups.size) {
                                item(key = "tv_groups_paging") {
                                    TvIptvPagingFooter(loaded = visibleGroupsPage.size, total = state.groups.size)
                                }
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

/**
 * Dedicated TV Genre Channels Page:
 * Top bar: Back pill + Genre Title + channel count + Search toggle (NO quality filter bar).
 * Body: Adaptive multi-column D-pad focusable logo grid with progressive infinite scroll.
 */
@Composable
private fun TvIptvGenrePage(
    title: String,
    channels: List<IptvChannel>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onOpenChannel: (String) -> Unit
) {
    val colors = KestrelTheme.colors
    var showSearchBar by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    var visibleCount by remember(title, searchQuery, channels.size) {
        mutableIntStateOf(TV_IPTV_GRID_PAGE_SIZE)
    }

    LaunchedEffect(gridState, channels.size) {
        snapshotFlow {
            val info = gridState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 10
        }
            .distinctUntilChanged()
            .collect { nearBottom ->
                if (nearBottom && visibleCount < channels.size) {
                    visibleCount = (visibleCount + TV_IPTV_GRID_PAGE_SIZE).coerceAtMost(channels.size)
                }
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(start = 28.dp, end = 28.dp, top = 74.dp, bottom = 18.dp)
    ) {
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
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                            focusedBackground = Color.White,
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
                        tint = colors.accent,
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
                        fontSize = 13.sp
                    )
                }
            }

            TvActionChip(
                icon = if (showSearchBar) Icons.Outlined.Close else Icons.Outlined.Search,
                label = if (showSearchBar) "Close Search" else "Search",
                active = showSearchBar,
                onClick = {
                    if (showSearchBar) {
                        onSearchQueryChange("")
                        showSearchBar = false
                    } else {
                        showSearchBar = true
                    }
                }
            )
        }

        if (showSearchBar) {
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                placeholder = { Text("Search in $title...", color = Color.White.copy(alpha = 0.45f)) },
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

        val pagedChannels = channels.take(visibleCount)
        WithoutPlatformOverscroll {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 180.dp),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(
                    items = pagedChannels,
                    key = { ch -> "tv_genre_tile_${ch.id}" },
                    contentType = { "tv_channel_grid_tile" }
                ) { channel ->
                    TvIptvTileCard(
                        channel = channel,
                        onClick = { onOpenChannel(channel.id) }
                    )
                }

                if (pagedChannels.size < channels.size) {
                    item(
                        key = "tv_genre_grid_paging",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        TvIptvPagingFooter(loaded = pagedChannels.size, total = channels.size)
                    }
                }
            }
        }
    }
}

@Composable
private fun TvIptvPagingFooter(loaded: Int, total: Int) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = colors.accent
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = "Loading more ($loaded / $total)…",
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 13.sp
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
    icon: ImageVector,
    isFavorite: Boolean,
    showFavoriteToggle: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val colors = KestrelTheme.colors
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
                    onClick = onClick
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
                Icon(imageVector = icon, contentDescription = title, tint = colors.accent)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = countText,
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = if (cardFocused) Color.White else colors.accent
            )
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
    val logoReq = rememberKestrelImageRequest(url = channel.logoUrl, headers = emptyMap(), width = 220, height = 140)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(16.dp),
                focusedScale = 1.05f,
                focusedBorderColor = Color.White,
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
                .aspectRatio(1.42f)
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
                        .padding(10.dp)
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
            text = channel.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun TvIptvChannelRowCard(
    channel: IptvChannel,
    subtitle: String,
    onClick: () -> Unit
) {
    val logoReq = rememberKestrelImageRequest(url = channel.logoUrl, headers = emptyMap(), width = 140, height = 96)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(14.dp),
                focusedScale = 1.015f,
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
                .width(64.dp)
                .height(44.dp)
                .clip(RoundedCornerShape(8.dp))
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
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${channel.number}  ${channel.name}",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 12.5.sp,
                color = Color.White.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.7f)
        )
    }
}
