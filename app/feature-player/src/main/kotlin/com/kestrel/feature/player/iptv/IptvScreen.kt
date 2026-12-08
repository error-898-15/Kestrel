// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player.iptv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Newspaper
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
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.IptvChannel
import com.kestrel.domain.model.IptvPlaylistSource
import kotlinx.coroutines.flow.distinctUntilChanged
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val IPTV_LIST_PAGE_SIZE = 40
private const val IPTV_GRID_PAGE_SIZE = 45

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

    // Dedicated Genre Channels Grid Page (opens when any Genre card is tapped — NO quality bar at top)
    if (state.selectedGenreKey != null) {
        BackHandler { viewModel.closeGenre() }
        PhoneIptvGenrePage(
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

    val navClearance = kestrelNavClearance()
    val listState = rememberLazyListState()

    // Progressive infinite pagination limits so large playlists scroll smoothly without lag
    var groupsVisibleCount by remember(state.groups.size) { mutableIntStateOf(IPTV_LIST_PAGE_SIZE) }
    var filteredVisibleCount by remember(state.activeAction, state.searchQuery, state.filteredChannels.size) {
        mutableIntStateOf(IPTV_LIST_PAGE_SIZE)
    }
    var guideVisibleCount by remember(state.activeAction, state.searchQuery, state.guideRows.size) {
        mutableIntStateOf(IPTV_LIST_PAGE_SIZE)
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
                                groupsVisibleCount = (groupsVisibleCount + IPTV_LIST_PAGE_SIZE).coerceAtMost(state.groups.size)
                            }
                        }
                        IptvQuickAction.SEARCH,
                        IptvQuickAction.ON_DEMAND,
                        IptvQuickAction.SPORTS -> {
                            if (filteredVisibleCount < state.filteredChannels.size) {
                                filteredVisibleCount = (filteredVisibleCount + IPTV_LIST_PAGE_SIZE).coerceAtMost(state.filteredChannels.size)
                            }
                        }
                        IptvQuickAction.GUIDE,
                        IptvQuickAction.CALENDAR -> {
                            if (guideVisibleCount < state.guideRows.size) {
                                guideVisibleCount = (guideVisibleCount + IPTV_LIST_PAGE_SIZE).coerceAtMost(state.guideRows.size)
                            }
                        }
                    }
                }
            }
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
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color.White)) { append("Live ") }
                    withStyle(SpanStyle(color = colors.accent)) { append("TV") }
                },
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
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
                            text = { Text("Manage groups and channels", color = Color.White, fontSize = 15.sp) },
                            onClick = {
                                showOverflowMenu = false
                                onOpenManage()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Playlists & M3U links", color = Color.White, fontSize = 15.sp) },
                            onClick = {
                                showOverflowMenu = false
                                showPlaylistsDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Update now", color = Color.White, fontSize = 15.sp) },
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

        // Search input when Search or Guide action is active
        if (state.activeAction == IptvQuickAction.SEARCH || state.activeAction == IptvQuickAction.GUIDE) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = { viewModel.setSearchQuery(it) },
                singleLine = true,
                placeholder = {
                    Text(
                        text = if (state.activeAction == IptvQuickAction.GUIDE) "Filter TV guide..." else "Search channels or categories...",
                        color = Color.White.copy(alpha = 0.45f)
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.7f)
                    )
                },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear",
                                tint = Color.White.copy(alpha = 0.75f)
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color(0xFF17191E),
                    unfocusedContainerColor = Color(0xFF15161B),
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.12f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }

        // Error banner if refresh failed and cache is empty
        state.errorMessage?.let { err ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF2B1818))
                    .border(1.dp, Color(0x55FF6B6B), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = err,
                    color = Color(0xFFFFB4B4),
                    fontSize = 12.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { viewModel.refreshNow() }) {
                    Text("Retry", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        WithoutPlatformOverscroll {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                flingBehavior = rememberKestrelFling(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = navClearance + 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (state.activeAction) {
                    IptvQuickAction.SEARCH,
                    IptvQuickAction.ON_DEMAND,
                    IptvQuickAction.SPORTS -> {
                        item(key = "filter_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val title = when (state.activeAction) {
                                    IptvQuickAction.SEARCH -> "Search Results (${state.filteredChannels.size})"
                                    IptvQuickAction.ON_DEMAND -> "On Demand (${state.filteredChannels.size})"
                                    IptvQuickAction.SPORTS -> "Live Sports (${state.filteredChannels.size})"
                                    else -> ""
                                }
                                Text(
                                    text = title,
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Back to Genres",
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
                            val pageItems = state.filteredChannels.take(filteredVisibleCount)
                            items(
                                items = pageItems,
                                key = { ch -> "flt_${ch.id}" },
                                contentType = { "channel_row" }
                            ) { ch ->
                                IptvChannelCard(
                                    channel = ch,
                                    groupDisplayName = ch.groupTitle,
                                    onClick = { onOpenChannel(ch.id) }
                                )
                            }
                            if (pageItems.size < state.filteredChannels.size) {
                                item(key = "flt_more_indicator") {
                                    IptvPagingFooter(loaded = pageItems.size, total = state.filteredChannels.size)
                                }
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
                                    text = "Back to Genres",
                                    color = colors.accent,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable { viewModel.clearQuickAction() }
                                )
                            }
                        }
                        val guidePage = state.guideRows.take(guideVisibleCount)
                        items(
                            items = guidePage,
                            key = { row -> "guide_${row.channel.id}" },
                            contentType = { "guide_row" }
                        ) { row ->
                            IptvGuideCard(
                                row = row,
                                onClick = { onOpenChannel(row.channel.id) }
                            )
                        }
                        if (guidePage.size < state.guideRows.size) {
                            item(key = "guide_more_indicator") {
                                IptvPagingFooter(loaded = guidePage.size, total = state.guideRows.size)
                            }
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
                            // 1. Recently Watched Card — opens dedicated grid page
                            if (state.recentlyWatched.isNotEmpty()) {
                                item(key = RECENT_GROUP_KEY, contentType = "recent_header") {
                                    RecentlyWatchedCard(
                                        channels = state.recentlyWatched,
                                        onClick = { viewModel.openGenre(RECENT_GROUP_KEY) }
                                    )
                                }
                            }

                            // 2. Genre / Category Cards — tapping any genre opens its new full-screen 3-column grid page
                            val visibleGroupsPage = state.groups.take(groupsVisibleCount)
                            items(
                                items = visibleGroupsPage,
                                key = { grp -> "grp_${grp.originalName}" },
                                contentType = { "group_header" }
                            ) { group ->
                                IptvGroupCard(
                                    group = group,
                                    onClick = { viewModel.openGenre(group.originalName) },
                                    onToggleFavorite = { viewModel.toggleGroupFavorite(group.originalName) }
                                )
                            }

                            if (visibleGroupsPage.size < state.groups.size) {
                                item(key = "groups_more_indicator") {
                                    IptvPagingFooter(loaded = visibleGroupsPage.size, total = state.groups.size)
                                }
                            }

                            if (state.groups.isEmpty() && !state.isLoading) {
                                item(key = "no_groups") {
                                    IptvEmptyMessageCard("No IPTV channels loaded yet. Tap Settings to add an M3U link or update.")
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
 * Dedicated Genre Channels Page (Phone):
 * Top bar: Back arrow + Genre Name + Search toggle (NO quality filter chips at top).
 * Body: 3-column logo grid with progressive infinite scroll so large genres stay smooth.
 */
@Composable
private fun PhoneIptvGenrePage(
    title: String,
    channels: List<IptvChannel>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onOpenChannel: (String) -> Unit
) {
    val colors = KestrelTheme.colors
    val navClearance = kestrelNavClearance()
    var showSearchBar by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    var visibleCount by remember(title, searchQuery, channels.size) {
        mutableIntStateOf(IPTV_GRID_PAGE_SIZE)
    }

    LaunchedEffect(gridState, channels.size) {
        snapshotFlow {
            val info = gridState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 9
        }
            .distinctUntilChanged()
            .collect { nearBottom ->
                if (nearBottom && visibleCount < channels.size) {
                    visibleCount = (visibleCount + IPTV_GRID_PAGE_SIZE).coerceAtMost(channels.size)
                }
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0B0D))
            .statusBarsPadding()
    ) {
        // Clean Top Bar: ← <Genre Name> + Search icon (NO quality filter bar!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${channels.size} channels",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 12.sp
                    )
                }
            }

            IconButton(
                onClick = {
                    if (showSearchBar) {
                        onSearchQueryChange("")
                        showSearchBar = false
                    } else {
                        showSearchBar = true
                    }
                }
            ) {
                Icon(
                    imageVector = if (showSearchBar) Icons.Outlined.Close else Icons.Outlined.Search,
                    contentDescription = "Search Genre",
                    tint = Color.White
                )
            }
        }

        if (showSearchBar) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                placeholder = { Text("Search in $title...", color = Color.White.copy(alpha = 0.45f)) },
                leadingIcon = {
                    Icon(Icons.Outlined.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.65f))
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear", tint = Color.White.copy(alpha = 0.7f))
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color(0xFF17191E),
                    unfocusedContainerColor = Color(0xFF14161A),
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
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
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                IptvEmptyMessageCard("No channels found in $title.")
            }
        } else {
            val pagedChannels = channels.take(visibleCount)
            WithoutPlatformOverscroll {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = navClearance + 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(
                        items = pagedChannels,
                        key = { ch -> "genre_grid_${ch.id}" },
                        contentType = { "channel_grid_tile" }
                    ) { channel ->
                        IptvChannelGridTile(
                            channel = channel,
                            onClick = { onOpenChannel(channel.id) }
                        )
                    }

                    if (pagedChannels.size < channels.size) {
                        item(
                            key = "genre_grid_paging",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            IptvPagingFooter(loaded = pagedChannels.size, total = channels.size)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IptvChannelGridTile(
    channel: IptvChannel,
    onClick: () -> Unit
) {
    val logoReq = rememberKestrelImageRequest(
        url = channel.logoUrl,
        headers = emptyMap(),
        width = 200,
        height = 140
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.38f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF14161B))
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
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        Text(
            text = channel.name,
            color = Color.White.copy(alpha = 0.90f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 14.sp,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}

@Composable
private fun IptvPagingFooter(loaded: Int, total: Int) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            strokeWidth = 2.dp,
            color = colors.accent
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Loading more ($loaded / $total)…",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 12.sp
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
    val colors = KestrelTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(if (active) colors.accent.copy(alpha = 0.22f) else Color(0xFF17181C))
                .border(
                    width = 1.dp,
                    color = if (active) colors.accent else Color.White.copy(alpha = 0.09f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) colors.accent else Color.White.copy(alpha = 0.88f),
                modifier = Modifier.size(21.dp)
            )
        }
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (active) colors.accent else Color.White.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RecentlyWatchedCard(
    channels: List<IptvChannel>,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val preview = channels.take(4)
    val remaining = (channels.size - preview.size).coerceAtLeast(0)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF15161B))
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.History,
                contentDescription = "Recently watched",
                tint = colors.accent,
                modifier = Modifier.size(25.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Recently watched",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                preview.forEach { ch ->
                    MiniChannelLogoBadge(logoUrl = ch.logoUrl, fallbackText = ch.name)
                }
                if (remaining > 0) {
                    Text(
                        text = "+$remaining more",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.56f),
                        maxLines = 1
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Color(0xFF23252C)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "Open Recently watched",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun IptvGroupCard(
    group: IptvGroupUi,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val colors = KestrelTheme.colors
    val remaining = (group.channelCount - group.previewLogos.size).coerceAtLeast(0)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF15161B))
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF20222A))
                .border(1.dp, colors.accent.copy(alpha = 0.25f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = groupCategoryIcon(group.displayName),
                contentDescription = group.displayName,
                tint = colors.accent,
                modifier = Modifier.size(25.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = group.displayName,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                group.previewLogos.take(4).forEach { logo ->
                    MiniChannelLogoBadge(logoUrl = logo, fallbackText = group.displayName)
                }
                Text(
                    text = if (remaining > 0) "+$remaining more" else "${group.channelCount} ch",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.56f),
                    maxLines = 1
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
                tint = if (group.isFavorite) Color(0xFFFFC107) else Color.White.copy(alpha = 0.65f),
                modifier = Modifier.size(22.dp)
            )
        }

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Color(0xFF23252C)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "Open ${group.displayName}",
                tint = colors.accent,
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
    val logoRequest = rememberKestrelImageRequest(
        url = channel.logoUrl,
        headers = emptyMap(),
        width = 160,
        height = 160
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF14161A))
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0A0B0E))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (logoRequest != null) {
                AsyncImage(
                    model = logoRequest,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp)
                )
            } else {
                Text(
                    text = channel.name.take(3).uppercase(),
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = channel.name,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF23252C))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = groupDisplayName,
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(0xFF23252C)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = "Play channel",
                tint = Color.White.copy(alpha = 0.78f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun IptvGuideCard(
    row: IptvGuideRow,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val nowRange = "${timeFmt.format(Date(row.nowProgram.startTimeMs))}–${timeFmt.format(Date(row.nowProgram.endTimeMs))}"
    val nextRange = "${timeFmt.format(Date(row.nextProgram.startTimeMs))}–${timeFmt.format(Date(row.nextProgram.endTimeMs))}"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF14161A))
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MiniChannelLogoBadge(logoUrl = row.channel.logoUrl, fallbackText = row.channel.name)
            Text(
                text = row.channel.name,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.2f))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text("LIVE", color = colors.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(
            text = "Now ($nowRange): ${row.nowProgram.title}",
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "Next ($nextRange): ${row.nextProgram.title}",
            color = Color.White.copy(alpha = 0.56f),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MiniChannelLogoBadge(
    logoUrl: String?,
    fallbackText: String
) {
    val req = rememberKestrelImageRequest(url = logoUrl, headers = emptyMap(), width = 72, height = 44)
    Box(
        modifier = Modifier
            .height(22.dp)
            .width(34.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0xFF0A0B0E))
            .border(0.5.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(5.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (req != null) {
            AsyncImage(
                model = req,
                contentDescription = fallbackText,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(2.dp)
            )
        } else {
            Text(
                text = fallbackText.take(2).uppercase(),
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun IptvEmptyMessageCard(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF15161B))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 14.sp
        )
    }
}

@Composable
fun IptvPlaylistsDialog(
    playlists: List<IptvPlaylistSource>,
    isLoading: Boolean,
    onDismiss: () -> Unit,
    onAddPlaylist: (name: String, url: String) -> Unit,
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
