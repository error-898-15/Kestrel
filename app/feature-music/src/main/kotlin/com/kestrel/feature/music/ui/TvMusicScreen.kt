// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.CrystalGlassAmbientBackdrop
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.DownloadStatus
import com.kestrel.domain.model.DownloadTask
import com.kestrel.domain.model.StreamMetadataParser
import com.kestrel.feature.music.model.MusicCardItem
import com.kestrel.feature.music.model.MusicCollectionDetail
import com.kestrel.feature.music.model.MusicItemType
import com.kestrel.feature.music.model.MusicMoodChip
import com.kestrel.feature.music.model.MusicPlayerUiState
import com.kestrel.feature.music.model.MusicSearchFilter
import com.kestrel.feature.music.model.MusicShelf
import com.kestrel.feature.music.model.MusicTrack
import com.kestrel.feature.music.viewmodel.MusicBrowseUiState

@Composable
fun TvMusicScreen(
    browseState: MusicBrowseUiState,
    playerState: MusicPlayerUiState,
    onSelectChip: (MusicMoodChip) -> Unit,
    onToggleOfflineMode: () -> Unit,
    onSetSearchActive: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectSearchFilter: (MusicSearchFilter) -> Unit,
    onSubmitSearch: () -> Unit,
    onCardClick: (MusicCardItem, List<MusicCardItem>) -> Unit,
    onPlayTrack: (MusicTrack, List<MusicTrack>, String) -> Unit,
    onPlayTrackVideo: (MusicTrack, List<MusicTrack>, String) -> Unit = onPlayTrack,
    onPlayOffline: (DownloadTask) -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit,
    onDownloadCollection: (MusicCollectionDetail) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onCloseDetail: () -> Unit,
    onOpenPlayer: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMoreHome: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors

    if (browseState.activeDetail != null) {
        BackHandler { onCloseDetail() }
    } else if (browseState.searchActive) {
        BackHandler { onSetSearchActive(false) }
    }

    val downloadedVideoIds = remember(browseState.downloadedTracks) {
        browseState.downloadedTracks.map { it.videoId }.toSet()
    }
    val downloadingVideoIds = remember(browseState.downloads) {
        browseState.downloads
            .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
            .map { it.mediaId }
            .toSet()
    }

    var focusedHeroCard by remember { mutableStateOf<MusicCardItem?>(null) }
    val defaultHeroCard = remember(browseState.shelves) {
        browseState.shelves.firstOrNull { !it.isTwoColumnCompactList }?.items?.firstOrNull()
            ?: browseState.shelves.firstOrNull()?.items?.firstOrNull()
    }
    val heroCard = focusedHeroCard ?: defaultHeroCard

    CrystalGlassAmbientBackdrop(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Ambient backdrop bleed matched to user's active theme canvas (no Spotify green/fixed color)
            if (browseState.activeDetail == null && !browseState.searchActive && heroCard != null && heroCard.thumbnailUrl.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                ) {
                    AsyncImage(
                        model = rememberKestrelImageRequest(heroCard.thumbnailUrl),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = 0.42f,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        colors.canvas,
                                        colors.canvas.copy(alpha = 0.86f),
                                        colors.canvas.copy(alpha = 0.35f)
                                    )
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        colors.canvas.copy(alpha = 0.25f),
                                        colors.canvas.copy(alpha = 0.65f),
                                        colors.canvas
                                    )
                                )
                            )
                    )
                }
            }

            val activeDetail = browseState.activeDetail
            if (activeDetail != null) {
                TvMusicCollectionDetailView(
                    detail = activeDetail,
                    isLoading = browseState.isLoadingDetail,
                    downloadedIds = downloadedVideoIds,
                    downloadingIds = downloadingVideoIds,
                    onBack = onCloseDetail,
                    onPlayAll = {
                        activeDetail.tracks.firstOrNull()?.let { first ->
                            onPlayTrack(first, activeDetail.tracks, activeDetail.title)
                        }
                    },
                    onDownloadAll = { onDownloadCollection(activeDetail) },
                    onPlayTrack = { track ->
                        onPlayTrack(track, activeDetail.tracks, activeDetail.title)
                    },
                    onDownloadTrack = onDownloadTrack,
                    onDeleteDownloadByVideoId = { videoId ->
                        browseState.downloads.firstOrNull { it.mediaId == videoId }?.let { task ->
                            onDeleteDownload(task.id)
                        }
                    },
                    onOpenSubCard = { card -> onCardClick(card, emptyList()) }
                )
            } else {
                val tvHomeListState = rememberLazyListState()
                LaunchedEffect(
                    tvHomeListState,
                    browseState.shelves.size,
                    browseState.hasMoreHome,
                    browseState.isLoadingMoreHome,
                    browseState.searchActive,
                    browseState.offlineOnlyMode,
                    browseState.selectedChipId
                ) {
                    if (browseState.searchActive || browseState.offlineOnlyMode) return@LaunchedEffect
                    snapshotFlow {
                        val info = tvHomeListState.layoutInfo
                        val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                        lastVisible to info.totalItemsCount
                    }.collect { (lastVisible, total) ->
                        if (total > 0 && lastVisible >= total - 2 && browseState.hasMoreHome && !browseState.isLoadingMoreHome) {
                            onLoadMoreHome()
                        }
                    }
                }
                LazyColumn(
                    state = tvHomeListState,
                    modifier = Modifier.fillMaxSize(),
                    flingBehavior = rememberKestrelFling(),
                    contentPadding = PaddingValues(top = 18.dp, bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // Compact TV action strip (NO Spotify top nav bar; lives cleanly under Kestrel's own navigation)
                    item(key = "tv_music_top_strip") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 36.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Top-left Now Playing pill when active, otherwise Music branding title
                            val currentTrack = playerState.currentTrack
                            if (currentTrack != null) {
                                Row(
                                    modifier = Modifier
                                        .tvFocusable(
                                            shape = RoundedCornerShape(14.dp),
                                            focusedScale = 1.04f,
                                            focusedBorderColor = colors.accent,
                                            unfocusedBorderColor = colors.borderSubtle,
                                            focusedBackground = colors.surfaceHigh,
                                            unfocusedBackground = colors.surface.copy(alpha = 0.88f),
                                            onClick = onOpenPlayer
                                        )
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AsyncImage(
                                        model = rememberKestrelImageRequest(currentTrack.thumbnailUrl),
                                        contentDescription = currentTrack.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(colors.surfaceLow)
                                    )
                                    Column(modifier = Modifier.width(196.dp)) {
                                        Text(
                                            text = currentTrack.title,
                                            color = colors.textPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = currentTrack.artist,
                                            color = colors.textSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Outlined.GraphicEq,
                                        contentDescription = "Now Playing",
                                        tint = colors.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(colors.accentDim),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.MusicNote,
                                            contentDescription = null,
                                            tint = colors.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Text(
                                        text = "Kestrel Music",
                                        color = colors.textPrimary,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // Right quick action buttons (Search, Offline Downloads, Refresh)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TvActionPillButton(
                                    icon = if (browseState.searchActive) Icons.Outlined.Close else Icons.Outlined.Search,
                                    label = if (browseState.searchActive) "Close Search" else "Search",
                                    selected = browseState.searchActive,
                                    onClick = { onSetSearchActive(!browseState.searchActive) }
                                )
                                val dlCount = browseState.downloadedTracks.size
                                TvActionPillButton(
                                    icon = Icons.Outlined.DownloadForOffline,
                                    label = if (dlCount > 0) "Downloads ($dlCount)" else "Downloads",
                                    selected = browseState.offlineOnlyMode,
                                    onClick = onToggleOfflineMode
                                )
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .tvFocusable(
                                            shape = CircleShape,
                                            focusedScale = 1.06f,
                                            focusedBorderColor = colors.accent,
                                            unfocusedBorderColor = colors.borderSubtle,
                                            focusedBackground = colors.surfaceHigh,
                                            unfocusedBackground = colors.surface.copy(alpha = 0.84f),
                                            onClick = onRefresh
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = "Refresh Music",
                                        tint = colors.textPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (browseState.searchActive) {
                        item(key = "tv_music_search") {
                            TvMusicSearchSection(
                                query = browseState.searchQuery,
                                filter = browseState.searchFilter,
                                isSearching = browseState.isSearching,
                                results = browseState.searchResults,
                                downloadedIds = downloadedVideoIds,
                                downloadingIds = downloadingVideoIds,
                                onQueryChange = onSearchQueryChange,
                                onSelectFilter = onSelectSearchFilter,
                                onSubmit = onSubmitSearch,
                                onCardClick = onCardClick,
                                onPlayVideoCard = { card, list ->
                                    val track = card.toTrackOrNull()
                                    if (track != null) {
                                        val queue = list.mapNotNull { it.toTrackOrNull() }.ifEmpty { listOf(track) }
                                        onPlayTrackVideo(track, queue, "Music Video")
                                    } else {
                                        onCardClick(card, list)
                                    }
                                },
                                onDownloadTrack = onDownloadTrack
                            )
                        }
                    } else {
                        // Mood & Catalog Filter Chips
                        item(key = "tv_music_chips") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 36.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(browseState.chips, key = { "tv_chip_${it.id}" }) { chip ->
                                    val selected = browseState.selectedChipId == chip.id
                                    Box(
                                        modifier = Modifier
                                            .tvFocusable(
                                                shape = CircleShape,
                                                focusedScale = 1.05f,
                                                focusedBorderColor = colors.accent,
                                                unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                                focusedBackground = if (selected) colors.accent else colors.surfaceHigh,
                                                unfocusedBackground = if (selected) colors.accent else colors.surface.copy(alpha = 0.85f),
                                                onClick = { onSelectChip(chip) }
                                            )
                                            .padding(horizontal = 18.dp, vertical = 9.dp)
                                    ) {
                                        Text(
                                            text = chip.title,
                                            color = if (selected) colors.onAccent else colors.textPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }

                        if (browseState.offlineOnlyMode) {
                            item(key = "tv_offline_downloads") {
                                TvMusicDownloadsSection(
                                    downloads = browseState.downloads,
                                    onPlayOffline = onPlayOffline,
                                    onDeleteDownload = onDeleteDownload
                                )
                            }
                        } else {
                            // TV Hero Showcase Card (mirrors attached TV mix showcase layout using KestrelTheme.colors)
                            if (heroCard != null) {
                                item(key = "tv_music_hero") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 36.dp, vertical = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = heroCard.title,
                                            color = colors.textPrimary,
                                            fontSize = 36.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (heroCard.subtitle.isNotBlank()) {
                                            Text(
                                                text = heroCard.subtitle,
                                                color = colors.textSecondary,
                                                fontSize = 15.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.width(560.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Row(
                                                modifier = Modifier
                                                    .tvFocusable(
                                                        shape = CircleShape,
                                                        focusedScale = 1.05f,
                                                        focusedBorderColor = Color.White,
                                                        unfocusedBorderColor = colors.accent,
                                                        focusedBackground = colors.accent,
                                                        unfocusedBackground = colors.accent,
                                                        onClick = {
                                                            val siblingItems = browseState.shelves
                                                                .firstOrNull { shelf -> shelf.items.any { it.id == heroCard.id } }
                                                                ?.items
                                                                .orEmpty()
                                                            onCardClick(heroCard, siblingItems)
                                                        }
                                                    )
                                                    .padding(horizontal = 20.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.PlayArrow,
                                                    contentDescription = null,
                                                    tint = colors.onAccent,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = if (heroCard.videoId != null) "Play Now" else "Open Mix",
                                                    color = colors.onAccent,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            heroCard.toTrackOrNull()?.let { heroTrack ->
                                                val isDl = heroTrack.videoId in downloadedVideoIds
                                                Row(
                                                    modifier = Modifier
                                                        .tvFocusable(
                                                            shape = CircleShape,
                                                            focusedScale = 1.05f,
                                                            focusedBorderColor = colors.accent,
                                                            unfocusedBorderColor = colors.borderSubtle,
                                                            focusedBackground = colors.surfaceHigh,
                                                            unfocusedBackground = colors.surface.copy(alpha = 0.85f),
                                                            onClick = {
                                                                if (!isDl) onDownloadTrack(heroTrack)
                                                            }
                                                        )
                                                        .padding(horizontal = 18.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (isDl) Icons.Outlined.CheckCircle else Icons.Outlined.Download,
                                                        contentDescription = null,
                                                        tint = if (isDl) colors.statusSuccess else colors.textPrimary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Text(
                                                        text = if (isDl) "Downloaded" else "Download",
                                                        color = colors.textPrimary,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Downloaded Music Shelf right inside TV Home
                            val completedDownloads = browseState.downloads.filter { it.status == DownloadStatus.COMPLETED }
                            if (completedDownloads.isNotEmpty()) {
                                item(key = "tv_inline_downloads") {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text(
                                            text = "Downloaded Music",
                                            color = colors.textPrimary,
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 36.dp)
                                        )
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 36.dp),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            items(completedDownloads, key = { "tv_dl_${it.id}" }) { task ->
                                                Column(
                                                    modifier = Modifier
                                                        .width(154.dp)
                                                        .tvFocusable(
                                                            shape = RoundedCornerShape(14.dp),
                                                            focusedScale = 1.05f,
                                                            focusedBorderColor = colors.accent,
                                                            unfocusedBorderColor = Color.Transparent,
                                                            focusedBackground = colors.surfaceHigh,
                                                            unfocusedBackground = Color.Transparent,
                                                            onClick = { onPlayOffline(task) }
                                                        )
                                                        .padding(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(142.dp)
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .background(colors.surface)
                                                    ) {
                                                        AsyncImage(
                                                            model = rememberKestrelImageRequest(task.posterUrl),
                                                            contentDescription = task.title,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    }
                                                    Text(
                                                        text = task.title,
                                                        color = colors.textPrimary,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = task.episodeLabel ?: "Offline",
                                                        color = colors.textSecondary,
                                                        fontSize = 11.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (browseState.isLoading && browseState.shelves.isEmpty()) {
                                item(key = "tv_music_loading") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 64.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(color = colors.accent)
                                    }
                                }
                            } else if (browseState.errorMessage != null && browseState.shelves.isEmpty()) {
                                item(key = "tv_music_error") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 36.dp, vertical = 24.dp)
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(colors.surface)
                                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                                            .padding(24.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(Icons.Outlined.WifiOff, contentDescription = null, tint = colors.textSecondary)
                                            Text(
                                                text = browseState.errorMessage.orEmpty(),
                                                color = colors.textPrimary,
                                                fontSize = 15.sp
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .tvFocusable(
                                                        shape = CircleShape,
                                                        focusedBorderColor = Color.White,
                                                        focusedBackground = colors.accent,
                                                        unfocusedBackground = colors.accent,
                                                        onClick = onRefresh
                                                    )
                                                    .padding(horizontal = 18.dp, vertical = 9.dp)
                                            ) {
                                                Text("Retry", color = colors.onAccent, fontWeight = FontWeight.Bold)
                                            }
                                            if (browseState.downloadedTracks.isNotEmpty()) {
                                                Box(
                                                    modifier = Modifier
                                                        .tvFocusable(
                                                            shape = CircleShape,
                                                            focusedBorderColor = colors.accent,
                                                            focusedBackground = colors.surfaceHigh,
                                                            unfocusedBackground = colors.surfaceLow,
                                                            onClick = onToggleOfflineMode
                                                        )
                                                        .padding(horizontal = 18.dp, vertical = 9.dp)
                                                ) {
                                                    Text("Offline Library", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                items(browseState.shelves, key = { "tv_shelf_${it.id}" }) { shelf ->
                                    TvMusicCarouselShelf(
                                        shelf = shelf,
                                        downloadedIds = downloadedVideoIds,
                                        onFocusedCard = { card -> focusedHeroCard = card },
                                        onCardClick = { card -> onCardClick(card, shelf.items) }
                                    )
                                }
                                if (browseState.isLoadingMoreHome || (browseState.hasMoreHome && browseState.shelves.isNotEmpty())) {
                                    item(key = "tv_music_infinite_loader") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 18.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (browseState.isLoadingMoreHome) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(22.dp),
                                                    strokeWidth = 2.dp,
                                                    color = colors.accent
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Text(
                                                    text = "Loading more shelves...",
                                                    color = colors.textSecondary,
                                                    fontSize = 13.sp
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

            browseState.toastMessage?.let { msg ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(32.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceHigh)
                        .border(1.dp, colors.accent.copy(alpha = 0.6f), CircleShape)
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = msg,
                        color = colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun TvActionPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.05f,
                focusedBorderColor = colors.accent,
                unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                focusedBackground = if (selected) colors.accent else colors.surfaceHigh,
                unfocusedBackground = if (selected) colors.accent else colors.surface.copy(alpha = 0.84f),
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) colors.onAccent else colors.textPrimary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            color = if (selected) colors.onAccent else colors.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun TvMusicCarouselShelf(
    shelf: MusicShelf,
    downloadedIds: Set<String>,
    onFocusedCard: (MusicCardItem) -> Unit,
    onCardClick: (MusicCardItem) -> Unit
) {
    val colors = KestrelTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = shelf.title,
            color = colors.textPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 36.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(shelf.items, key = { "tv_${shelf.id}_${it.id}" }) { card ->
                val isDownloaded = card.videoId != null && card.videoId in downloadedIds
                Column(
                    modifier = Modifier
                        .width(158.dp)
                        .tvFocusable(
                            shape = RoundedCornerShape(14.dp),
                            focusedScale = 1.055f,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = Color.Transparent,
                            onFocused = { onFocusedCard(card) },
                            onClick = { onCardClick(card) }
                        )
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(146.dp)
                            .clip(if (card.type == MusicItemType.ARTIST) CircleShape else RoundedCornerShape(12.dp))
                            .background(colors.surface)
                    ) {
                        AsyncImage(
                            model = rememberKestrelImageRequest(card.thumbnailUrl),
                            contentDescription = card.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (isDownloaded) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .clip(CircleShape)
                                    .background(colors.canvas.copy(alpha = 0.8f))
                                    .padding(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = "Downloaded",
                                    tint = colors.statusSuccess,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = card.title,
                        color = colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (card.subtitle.isNotBlank()) {
                        Text(
                            text = card.subtitle,
                            color = colors.textSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvMusicDownloadsSection(
    downloads: List<DownloadTask>,
    onPlayOffline: (DownloadTask) -> Unit,
    onDeleteDownload: (String) -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Downloaded Music (${downloads.size})",
            color = colors.textPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        if (downloads.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                    .padding(24.dp)
            ) {
                Text(
                    text = "No offline tracks downloaded yet. Open any song or album and press Download.",
                    color = colors.textSecondary,
                    fontSize = 14.sp
                )
            }
        } else {
            downloads.forEach { task ->
                val isCompleted = task.status == DownloadStatus.COMPLETED
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .tvFocusable(
                                shape = RoundedCornerShape(12.dp),
                                focusedScale = 1.02f,
                                focusedBorderColor = colors.accent,
                                unfocusedBorderColor = Color.Transparent,
                                focusedBackground = colors.surfaceHigh,
                                unfocusedBackground = Color.Transparent,
                                onClick = { if (isCompleted) onPlayOffline(task) }
                            )
                            .padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AsyncImage(
                            model = rememberKestrelImageRequest(task.posterUrl),
                            contentDescription = task.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceLow)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = task.title,
                                color = colors.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subtitle = when (task.status) {
                                DownloadStatus.COMPLETED -> "${task.episodeLabel ?: "Audio"} • ${StreamMetadataParser.formatBytes(task.totalBytes.coerceAtLeast(task.downloadedBytes))}"
                                DownloadStatus.DOWNLOADING -> "Downloading ${(task.progressFraction * 100).toInt()}%"
                                DownloadStatus.QUEUED -> "Queued…"
                                DownloadStatus.PAUSED -> "Paused"
                                DownloadStatus.FAILED -> task.errorMessage ?: "Download failed"
                                DownloadStatus.CANCELLED -> "Cancelled"
                            }
                            Text(
                                text = subtitle,
                                color = if (task.status == DownloadStatus.FAILED) colors.statusError else colors.textSecondary,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                            if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED) {
                                Spacer(modifier = Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { task.progressFraction },
                                    color = colors.accent,
                                    trackColor = colors.surfaceHigh,
                                    modifier = Modifier.fillMaxWidth().height(3.dp)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.08f,
                                focusedBorderColor = colors.statusError,
                                unfocusedBorderColor = colors.borderSubtle,
                                focusedBackground = colors.surfaceHigh,
                                unfocusedBackground = colors.surfaceLow,
                                onClick = { onDeleteDownload(task.id) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete Download",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvMusicSearchSection(
    query: String,
    filter: MusicSearchFilter,
    isSearching: Boolean,
    results: List<MusicShelf>,
    downloadedIds: Set<String>,
    downloadingIds: Set<String>,
    onQueryChange: (String) -> Unit,
    onSelectFilter: (MusicSearchFilter) -> Unit,
    onSubmit: () -> Unit,
    onCardClick: (MusicCardItem, List<MusicCardItem>) -> Unit,
    onPlayVideoCard: (MusicCardItem, List<MusicCardItem>) -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.borderStrong, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.accent)
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search songs, videos, albums, artists, playlists...",
                        color = colors.textMuted,
                        fontSize = 15.sp
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = colors.textPrimary, fontSize = 15.sp),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .tvFocusable(
                            shape = CircleShape,
                            focusedBorderColor = colors.accent,
                            onClick = { onQueryChange("") }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Clear", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(MusicSearchFilter.entries, key = { "tv_f_${it.name}" }) { f ->
                val selected = filter == f
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.05f,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                            focusedBackground = if (selected) colors.accent else colors.surfaceHigh,
                            unfocusedBackground = if (selected) colors.accent else colors.surface,
                            onClick = { onSelectFilter(f) }
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = f.label,
                        color = if (selected) colors.onAccent else colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (isSearching) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 36.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = colors.accent)
            }
        } else if (query.isNotBlank() && results.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                    .padding(24.dp)
            ) {
                Text(
                    text = "No results found for \"$query\". Try another filter or keyword.",
                    color = colors.textSecondary,
                    fontSize = 14.sp
                )
            }
        } else {
            val topShelf = results.firstOrNull { it.items.isNotEmpty() }
            val topCard = topShelf?.items?.firstOrNull()
            if (filter == MusicSearchFilter.ALL && topCard != null) {
                val topVid = topCard.videoId
                val isTopDl = topVid != null && topVid in downloadedIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        AsyncImage(
                            model = rememberKestrelImageRequest(topCard.thumbnailUrl),
                            contentDescription = topCard.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(76.dp)
                                .clip(if (topCard.type == MusicItemType.ARTIST) CircleShape else RoundedCornerShape(12.dp))
                                .background(colors.surfaceLow)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "TOP RESULT",
                                color = colors.accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = topCard.title,
                                color = colors.textPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = topCard.subtitle.ifBlank { topCard.type.name.lowercase().replaceFirstChar { it.uppercase() } },
                                color = colors.textSecondary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.05f,
                                    focusedBorderColor = Color.White,
                                    focusedBackground = colors.accent,
                                    unfocusedBackground = colors.accent,
                                    onClick = { onCardClick(topCard, topShelf.items) }
                                )
                                .padding(horizontal = 18.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                            Text(if (topVid != null) "Play Audio" else "Open", color = colors.onAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        if (topVid != null) {
                            Row(
                                modifier = Modifier
                                    .tvFocusable(
                                        shape = CircleShape,
                                        focusedScale = 1.05f,
                                        focusedBorderColor = colors.accent,
                                        unfocusedBorderColor = colors.borderSubtle,
                                        focusedBackground = colors.surfaceHigh,
                                        unfocusedBackground = colors.surfaceLow,
                                        onClick = { onPlayVideoCard(topCard, topShelf.items) }
                                    )
                                    .padding(horizontal = 16.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Outlined.OndemandVideo, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(17.dp))
                                Text("Watch Video", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Row(
                                modifier = Modifier
                                    .tvFocusable(
                                        shape = CircleShape,
                                        focusedScale = 1.05f,
                                        focusedBorderColor = colors.accent,
                                        unfocusedBorderColor = colors.borderSubtle,
                                        focusedBackground = colors.surfaceHigh,
                                        unfocusedBackground = colors.surfaceLow,
                                        onClick = { if (!isTopDl) topCard.toTrackOrNull()?.let(onDownloadTrack) }
                                    )
                                    .padding(horizontal = 16.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isTopDl) Icons.Outlined.CheckCircle else Icons.Outlined.Download,
                                    contentDescription = null,
                                    tint = if (isTopDl) colors.statusSuccess else colors.textPrimary,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(if (isTopDl) "Downloaded" else "Hi-Res", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            results.forEach { shelf ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = shelf.title,
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${shelf.items.size} results",
                        color = colors.textSecondary,
                        fontSize = 12.sp
                    )
                }
                shelf.items.forEach { item ->
                    val vid = item.videoId
                    val isDownloaded = vid != null && vid in downloadedIds
                    val isDownloading = vid != null && vid in downloadingIds
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .tvFocusable(
                                    shape = RoundedCornerShape(14.dp),
                                    focusedScale = 1.02f,
                                    focusedBorderColor = colors.accent,
                                    unfocusedBorderColor = colors.borderSubtle,
                                    focusedBackground = colors.surfaceHigh,
                                    unfocusedBackground = colors.surface,
                                    onClick = { onCardClick(item, shelf.items) }
                                )
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AsyncImage(
                                model = rememberKestrelImageRequest(item.thumbnailUrl),
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(if (item.type == MusicItemType.ARTIST) CircleShape else RoundedCornerShape(10.dp))
                                    .background(colors.surfaceLow)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    color = colors.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.subtitle.ifBlank { item.type.name.lowercase().replaceFirstChar { it.uppercase() } },
                                    color = colors.textSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (vid != null) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .tvFocusable(
                                        shape = CircleShape,
                                        focusedScale = 1.08f,
                                        focusedBorderColor = colors.accent,
                                        unfocusedBorderColor = colors.borderSubtle,
                                        focusedBackground = colors.surfaceHigh,
                                        unfocusedBackground = colors.surface,
                                        onClick = { onPlayVideoCard(item, shelf.items) }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.OndemandVideo,
                                    contentDescription = "Watch Video",
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .tvFocusable(
                                        shape = CircleShape,
                                        focusedScale = 1.08f,
                                        focusedBorderColor = colors.accent,
                                        unfocusedBorderColor = colors.borderSubtle,
                                        focusedBackground = colors.surfaceHigh,
                                        unfocusedBackground = colors.surface,
                                        onClick = {
                                            if (!isDownloaded && !isDownloading) {
                                                item.toTrackOrNull()?.let(onDownloadTrack)
                                            }
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isDownloading) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.accent)
                                } else {
                                    Icon(
                                        imageVector = if (isDownloaded) Icons.Outlined.CheckCircle else Icons.Outlined.Download,
                                        contentDescription = if (isDownloaded) "Downloaded" else "Download Hi-Res",
                                        tint = if (isDownloaded) colors.statusSuccess else colors.textPrimary,
                                        modifier = Modifier.size(18.dp)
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

@Composable
private fun TvMusicCollectionDetailView(
    detail: MusicCollectionDetail,
    isLoading: Boolean,
    downloadedIds: Set<String>,
    downloadingIds: Set<String>,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onDownloadAll: () -> Unit,
    onPlayTrack: (MusicTrack) -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit,
    onDeleteDownloadByVideoId: (String) -> Unit,
    onOpenSubCard: (MusicCardItem) -> Unit
) {
    val colors = KestrelTheme.colors
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        flingBehavior = rememberKestrelFling(),
        contentPadding = PaddingValues(horizontal = 36.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "tv_detail_header") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.05f,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = colors.surface,
                            onClick = onBack
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("Back", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = rememberKestrelImageRequest(detail.thumbnailUrl),
                        contentDescription = detail.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(150.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.surface)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = detail.itemType.name.lowercase().replaceFirstChar { it.uppercase() },
                            color = colors.accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = detail.title,
                            color = colors.textPrimary,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (detail.subtitle.isNotBlank()) {
                            Text(
                                text = detail.subtitle,
                                color = colors.textSecondary,
                                fontSize = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (detail.tracks.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    modifier = Modifier
                                        .tvFocusable(
                                            shape = CircleShape,
                                            focusedScale = 1.05f,
                                            focusedBorderColor = Color.White,
                                            focusedBackground = colors.accent,
                                            unfocusedBackground = colors.accent,
                                            onClick = onPlayAll
                                        )
                                        .padding(horizontal = 20.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                                    Text("Play All", color = colors.onAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                                Row(
                                    modifier = Modifier
                                        .tvFocusable(
                                            shape = CircleShape,
                                            focusedScale = 1.05f,
                                            focusedBorderColor = colors.accent,
                                            unfocusedBorderColor = colors.borderSubtle,
                                            focusedBackground = colors.surfaceHigh,
                                            unfocusedBackground = colors.surface,
                                            onClick = onDownloadAll
                                        )
                                        .padding(horizontal = 18.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Outlined.Download, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                                    Text("Download All", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isLoading) {
            item(key = "tv_detail_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = colors.accent)
                }
            }
        }

        itemsIndexed(detail.tracks, key = { idx, t -> "tv_dt_${idx}_${t.videoId}" }) { idx, track ->
            val downloaded = track.videoId in downloadedIds
            val downloading = track.videoId in downloadingIds
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusable(
                            shape = RoundedCornerShape(14.dp),
                            focusedScale = 1.015f,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = colors.surface,
                            onClick = { onPlayTrack(track) }
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "${idx + 1}",
                        color = colors.textMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.width(28.dp)
                    )
                    AsyncImage(
                        model = rememberKestrelImageRequest(track.thumbnailUrl),
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(colors.surfaceLow)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            color = colors.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.displaySubtitle,
                            color = colors.textSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.08f,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = colors.surface,
                            onClick = {
                                if (downloaded) onDeleteDownloadByVideoId(track.videoId)
                                else if (!downloading) onDownloadTrack(track)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        downloaded -> Icon(Icons.Outlined.CheckCircle, contentDescription = "Downloaded", tint = colors.statusSuccess, modifier = Modifier.size(18.dp))
                        downloading -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.accent)
                        else -> Icon(Icons.Outlined.Download, contentDescription = "Download", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        items(detail.shelves, key = { "tv_sub_${it.id}" }) { shelf ->
            TvMusicCarouselShelf(
                shelf = shelf,
                downloadedIds = downloadedIds,
                onFocusedCard = {},
                onCardClick = onOpenSubCard
            )
        }
    }
}
