// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.ui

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
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.CrystalGlassAmbientBackdrop
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.AppDeviceMode
import com.kestrel.domain.model.DownloadStatus
import com.kestrel.domain.model.DownloadTask
import com.kestrel.domain.model.StreamMetadataParser
import com.kestrel.feature.music.model.MusicCardItem
import com.kestrel.feature.music.model.MusicCollectionDetail
import com.kestrel.feature.music.model.MusicItemType
import com.kestrel.feature.music.model.MusicMoodChip
import com.kestrel.feature.music.model.MusicSearchFilter
import com.kestrel.feature.music.model.MusicShelf
import com.kestrel.feature.music.model.MusicTrack
import com.kestrel.feature.music.viewmodel.MusicBrowseUiState
import com.kestrel.feature.music.viewmodel.MusicViewModel
import kotlinx.coroutines.delay

@Composable
fun MusicScreen(
    appDeviceMode: AppDeviceMode = AppDeviceMode.AUTO,
    modifier: Modifier = Modifier,
    viewModel: MusicViewModel = hiltViewModel()
) {
    val browseState by viewModel.browseState.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()

    LaunchedEffect(browseState.toastMessage) {
        if (browseState.toastMessage != null) {
            delay(2_600L)
            viewModel.dismissToast()
        }
    }

    if (rememberIsTvLayout(appDeviceMode)) {
        TvMusicScreen(
            browseState = browseState,
            playerState = playerState,
            onSelectChip = viewModel::selectChip,
            onToggleOfflineMode = viewModel::toggleOfflineMode,
            onSetSearchActive = viewModel::setSearchActive,
            onSearchQueryChange = viewModel::onSearchQueryChanged,
            onSelectSearchFilter = viewModel::selectSearchFilter,
            onSubmitSearch = viewModel::submitSearch,
            onCardClick = viewModel::onCardClick,
            onPlayTrack = { track, queue, title ->
                viewModel.playTrack(track, queue, title, openPlayer = true)
            },
            onPlayTrackVideo = { track, queue, title ->
                viewModel.playTrack(track, queue, title, openPlayer = true)
                viewModel.playbackController.setVideoMode(true)
            },
            onPlayOffline = viewModel::playOfflineDownload,
            onDownloadTrack = viewModel::downloadTrack,
            onDownloadCollection = viewModel::downloadAllInCollection,
            onDeleteDownload = viewModel::deleteDownload,
            onCloseDetail = viewModel::closeCollection,
            onOpenPlayer = { viewModel.playbackController.openPlayerOverlay() },
            onRefresh = { viewModel.ensureHomeLoaded(force = true) },
            onLoadMoreHome = viewModel::loadMoreHomeShelves,
            modifier = modifier
        )
        return
    }

    val colors = KestrelTheme.colors
    val navClearance = kestrelNavClearance()
    val bottomPadding = navClearance + if (playerState.currentTrack != null) 82.dp else 16.dp

    if (browseState.activeDetail != null) {
        BackHandler { viewModel.closeCollection() }
    } else if (browseState.searchActive) {
        BackHandler { viewModel.setSearchActive(false) }
    }

    CrystalGlassAmbientBackdrop(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            val activeDetail = browseState.activeDetail
            if (activeDetail != null) {
                PhoneCollectionDetailView(
                    detail = activeDetail,
                    isLoading = browseState.isLoadingDetail,
                    downloadedIds = browseState.downloadedTracks.map { it.videoId }.toSet(),
                    downloadingIds = browseState.downloads
                        .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
                        .map { it.mediaId }
                        .toSet(),
                    bottomPadding = bottomPadding,
                    onBack = viewModel::closeCollection,
                    onPlayAll = {
                        activeDetail.tracks.firstOrNull()?.let { first ->
                            viewModel.playTrack(first, activeDetail.tracks, activeDetail.title, openPlayer = true)
                        }
                    },
                    onDownloadAll = { viewModel.downloadAllInCollection(activeDetail) },
                    onPlayTrack = { track ->
                        viewModel.playTrack(track, activeDetail.tracks, activeDetail.title, openPlayer = true)
                    },
                    onDownloadTrack = viewModel::downloadTrack,
                    onDeleteDownload = viewModel::deleteDownloadByVideoId,
                    onOpenSubCard = { card -> viewModel.onCardClick(card, emptyList()) }
                )
            } else {
                val homeListState = rememberLazyListState()
                LaunchedEffect(
                    homeListState,
                    browseState.shelves.size,
                    browseState.hasMoreHome,
                    browseState.isLoadingMoreHome,
                    browseState.searchActive,
                    browseState.offlineOnlyMode,
                    browseState.selectedChipId
                ) {
                    if (browseState.searchActive || browseState.offlineOnlyMode) return@LaunchedEffect
                    snapshotFlow {
                        val info = homeListState.layoutInfo
                        val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                        lastVisible to info.totalItemsCount
                    }.collect { (lastVisible, total) ->
                        if (total > 0 && lastVisible >= total - 3 && browseState.hasMoreHome && !browseState.isLoadingMoreHome) {
                            viewModel.loadMoreHomeShelves()
                        }
                    }
                }
                LazyColumn(
                    state = homeListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding(),
                    flingBehavior = rememberKestrelFling(),
                    contentPadding = PaddingValues(bottom = bottomPadding),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    item(key = "music_header") {
                        PhoneMusicHeader(
                            browseState = browseState,
                            onSearchClick = { viewModel.setSearchActive(!browseState.searchActive) },
                            onDownloadsClick = {
                                viewModel.selectChip(
                                    MusicMoodChip(id = "downloaded", title = "Downloaded", isLocalFilter = true)
                                )
                            },
                            onOfflineToggle = viewModel::toggleOfflineMode
                        )
                    }

                    if (browseState.searchActive) {
                        item(key = "music_search_box") {
                            PhoneMusicSearchSection(
                                query = browseState.searchQuery,
                                filter = browseState.searchFilter,
                                isSearching = browseState.isSearching,
                                results = browseState.searchResults,
                                downloadedIds = browseState.downloadedTracks.map { it.videoId }.toSet(),
                                downloadingIds = browseState.downloads
                                    .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
                                    .map { it.mediaId }
                                    .toSet(),
                                onQueryChange = viewModel::onSearchQueryChanged,
                                onSelectFilter = viewModel::selectSearchFilter,
                                onSubmit = viewModel::submitSearch,
                                onCardClick = viewModel::onCardClick,
                                onPlayVideoCard = { card, list ->
                                    val track = card.toTrackOrNull()
                                    if (track != null) {
                                        val queue = list.mapNotNull { it.toTrackOrNull() }.ifEmpty { listOf(track) }
                                        viewModel.playTrack(track, queue, "Music Video", openPlayer = true)
                                        viewModel.playbackController.setVideoMode(true)
                                    } else {
                                        viewModel.onCardClick(card, list)
                                    }
                                },
                                onDownloadTrack = viewModel::downloadTrack
                            )
                        }
                    } else {
                        item(key = "music_chips") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(browseState.chips, key = { it.id }) { chip ->
                                    val selected = browseState.selectedChipId == chip.id
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(
                                                if (selected) colors.accent
                                                else colors.surfaceHigh.copy(alpha = 0.72f)
                                            )
                                            .border(
                                                1.dp,
                                                if (selected) colors.accent else colors.borderSubtle,
                                                CircleShape
                                            )
                                            .clickable { viewModel.selectChip(chip) }
                                            .padding(horizontal = 16.dp, vertical = 9.dp)
                                    ) {
                                        Text(
                                            text = chip.title,
                                            color = if (selected) colors.onAccent else colors.textPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        if (browseState.offlineOnlyMode) {
                            item(key = "offline_section_header") {
                                PhoneDownloadsSection(
                                    downloads = browseState.downloads,
                                    onPlayOffline = viewModel::playOfflineDownload,
                                    onPause = viewModel::pauseDownload,
                                    onResume = viewModel::resumeDownload,
                                    onRetry = viewModel::retryDownload,
                                    onDelete = viewModel::deleteDownload
                                )
                            }
                        } else {
                            if (browseState.activeDownloadCount > 0 || browseState.downloadedTracks.isNotEmpty()) {
                                item(key = "inline_downloads_preview") {
                                    PhoneOfflineShelf(
                                        downloads = browseState.downloads.take(12),
                                        onSeeAll = {
                                            viewModel.selectChip(
                                                MusicMoodChip("downloaded", "Downloaded", isLocalFilter = true)
                                            )
                                        },
                                        onPlayOffline = viewModel::playOfflineDownload
                                    )
                                }
                            }

                            if (browseState.isLoading && browseState.shelves.isEmpty()) {
                                item(key = "music_loading") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 48.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(color = colors.accent)
                                    }
                                }
                            } else if (browseState.errorMessage != null && browseState.shelves.isEmpty()) {
                                item(key = "music_error") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp)
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(colors.surface)
                                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                                            .padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.WifiOff,
                                            contentDescription = null,
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Text(
                                            text = browseState.errorMessage.orEmpty(),
                                            color = colors.textPrimary,
                                            fontSize = 14.sp
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(colors.accent)
                                                    .clickable { viewModel.ensureHomeLoaded(force = true) }
                                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                            ) {
                                                Text("Retry", color = colors.onAccent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            }
                                            if (browseState.downloadedTracks.isNotEmpty()) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(colors.surfaceHigh)
                                                        .clickable { viewModel.toggleOfflineMode() }
                                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                                ) {
                                                    Text("Offline Library", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                val downloadedIds = browseState.downloadedTracks.map { it.videoId }.toSet()
                                val downloadingIds = browseState.downloads
                                    .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
                                    .map { it.mediaId }
                                    .toSet()

                                items(browseState.shelves, key = { it.id }) { shelf ->
                                    if (shelf.isTwoColumnCompactList) {
                                        PhoneSongMixColumnsShelf(
                                            shelf = shelf,
                                            downloadedIds = downloadedIds,
                                            downloadingIds = downloadingIds,
                                            onCardClick = { card -> viewModel.onCardClick(card, shelf.items) },
                                            onDownloadTrack = viewModel::downloadTrack
                                        )
                                    } else {
                                        PhoneCarouselShelf(
                                            shelf = shelf,
                                            onCardClick = { card -> viewModel.onCardClick(card, shelf.items) },
                                            onMoreClick = {
                                                shelf.browseId?.let { bId ->
                                                    viewModel.openCollection(bId, shelf.params, shelf.title)
                                                }
                                            }
                                        )
                                    }
                                }
                                if (browseState.isLoadingMoreHome || (browseState.hasMoreHome && browseState.shelves.isNotEmpty())) {
                                    item(key = "music_home_infinite_loader") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 18.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (browseState.isLoadingMoreHome) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(20.dp),
                                                    strokeWidth = 2.dp,
                                                    color = colors.accent
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(
                                                    text = "Loading more songs & mixes...",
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
                        .align(Alignment.BottomCenter)
                        .padding(bottom = bottomPadding + 8.dp, start = 20.dp, end = 20.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceHigh)
                        .border(1.dp, colors.accent.copy(alpha = 0.55f), CircleShape)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = msg,
                        color = colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneMusicHeader(
    browseState: MusicBrowseUiState,
    onSearchClick: () -> Unit,
    onDownloadsClick: () -> Unit,
    onOfflineToggle: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "LISTEN",
                color = colors.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.4.sp
            )
            Text(
                text = "Music",
                color = colors.textPrimary,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HeaderGlassActionButton(
                icon = if (browseState.searchActive) Icons.Outlined.Close else Icons.Outlined.Search,
                contentDescription = "Search Music",
                active = browseState.searchActive,
                onClick = onSearchClick
            )
            Box {
                HeaderGlassActionButton(
                    icon = Icons.Outlined.DownloadForOffline,
                    contentDescription = "Music Downloads",
                    active = browseState.offlineOnlyMode,
                    onClick = onDownloadsClick
                )
                val badgeCount = browseState.activeDownloadCount.takeIf { it > 0 }
                    ?: browseState.downloadedTracks.size.takeIf { it > 0 }
                if (badgeCount != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .background(colors.accent)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = badgeCount.toString(),
                            color = colors.onAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            HeaderGlassActionButton(
                icon = Icons.Outlined.WifiOff,
                contentDescription = "Offline Mode",
                active = browseState.offlineOnlyMode,
                onClick = onOfflineToggle
            )
        }
    }
}

@Composable
private fun HeaderGlassActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) colors.accentDim else colors.surface.copy(alpha = 0.8f))
            .border(
                1.dp,
                if (active) colors.accent else colors.borderSubtle,
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) colors.accent else colors.textPrimary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun PhoneCarouselShelf(
    shelf: MusicShelf,
    onCardClick: (MusicCardItem) -> Unit,
    onMoreClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (!shelf.strapline.isNullOrBlank()) {
                    Text(
                        text = shelf.strapline.uppercase(),
                        color = colors.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = shelf.title,
                    color = colors.textPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!shelf.browseId.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.surfaceHigh.copy(alpha = 0.8f))
                        .border(1.dp, colors.borderSubtle, CircleShape)
                        .clickable(onClick = onMoreClick)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "More",
                        color = colors.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shelf.items, key = { "${shelf.id}_${it.id}" }) { card ->
                Column(
                    modifier = Modifier
                        .width(146.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onCardClick(card) },
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(146.dp)
                            .clip(if (card.type == MusicItemType.ARTIST) CircleShape else RoundedCornerShape(14.dp))
                            .background(colors.surface)
                    ) {
                        AsyncImage(
                            model = rememberKestrelImageRequest(card.thumbnailUrl),
                            contentDescription = card.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (card.type == MusicItemType.VIDEO || card.type == MusicItemType.SONG) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(colors.canvas.copy(alpha = 0.72f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PlayArrow,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = card.title,
                        color = colors.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (card.subtitle.isNotBlank()) {
                        Text(
                            text = card.subtitle,
                            color = colors.textSecondary,
                            fontSize = 12.sp,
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
private fun PhoneSongMixColumnsShelf(
    shelf: MusicShelf,
    downloadedIds: Set<String>,
    downloadingIds: Set<String>,
    onCardClick: (MusicCardItem) -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit
) {
    val colors = KestrelTheme.colors
    val columns = shelf.items.chunked(4)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            if (!shelf.strapline.isNullOrBlank()) {
                Text(
                    text = shelf.strapline.uppercase(),
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp
                )
            }
            Text(
                text = shelf.title,
                color = colors.textPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(columns, key = { idx, _ -> "${shelf.id}_col_$idx" }) { _, columnItems ->
                Column(
                    modifier = Modifier.width(292.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    columnItems.forEach { card ->
                        val vid = card.videoId
                        val isDownloaded = vid != null && vid in downloadedIds
                        val isDownloading = vid != null && vid in downloadingIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onCardClick(card) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AsyncImage(
                                model = rememberKestrelImageRequest(card.thumbnailUrl),
                                contentDescription = card.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surface)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = card.title,
                                    color = colors.textPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (card.subtitle.isNotBlank()) {
                                    Text(
                                        text = card.subtitle,
                                        color = colors.textSecondary,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (vid != null) {
                                when {
                                    isDownloaded -> Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = "Downloaded",
                                        tint = colors.statusSuccess,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    isDownloading -> CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.accent
                                    )
                                    else -> IconButton(
                                        onClick = { card.toTrackOrNull()?.let(onDownloadTrack) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Download,
                                            contentDescription = "Download",
                                            tint = colors.textSecondary,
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
}

@Composable
private fun PhoneOfflineShelf(
    downloads: List<DownloadTask>,
    onSeeAll: () -> Unit,
    onPlayOffline: (DownloadTask) -> Unit
) {
    val colors = KestrelTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Downloaded Music",
                color = colors.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Manage",
                color = colors.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onSeeAll)
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(downloads, key = { "dl_shelf_${it.id}" }) { task ->
                val isCompleted = task.status == DownloadStatus.COMPLETED
                Column(
                    modifier = Modifier
                        .width(128.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = isCompleted) { onPlayOffline(task) },
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(128.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surface)
                    ) {
                        if (!task.posterUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = rememberKestrelImageRequest(task.posterUrl),
                                contentDescription = task.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = colors.accent, modifier = Modifier.size(34.dp))
                            }
                        }
                        if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED) {
                            LinearProgressIndicator(
                                progress = { task.progressFraction },
                                color = colors.accent,
                                trackColor = Color.Black.copy(alpha = 0.4f),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(4.dp)
                            )
                        }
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

@Composable
private fun PhoneDownloadsSection(
    downloads: List<DownloadTask>,
    onPlayOffline: (DownloadTask) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Offline Music (${downloads.size})",
            color = colors.textPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold
        )
        if (downloads.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No downloaded tracks yet. Tap the download icon on any song or inside the player to save it for offline listening.",
                    color = colors.textSecondary,
                    fontSize = 13.sp
                )
            }
        } else {
            downloads.forEach { task ->
                val isCompleted = task.status == DownloadStatus.COMPLETED
                val isDownloading = task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                        .clickable(enabled = isCompleted) { onPlayOffline(task) }
                        .padding(12.dp),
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
                            .background(colors.surfaceHigh)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = task.title,
                            color = colors.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val statusText = when (task.status) {
                            DownloadStatus.COMPLETED -> "${task.episodeLabel ?: "Audio"} • ${StreamMetadataParser.formatBytes(task.totalBytes.coerceAtLeast(task.downloadedBytes))}"
                            DownloadStatus.DOWNLOADING -> "Downloading ${(task.progressFraction * 100).toInt()}% • ${StreamMetadataParser.formatSpeed(task.speedBytesPerSec)}"
                            DownloadStatus.QUEUED -> "Queued…"
                            DownloadStatus.PAUSED -> "Paused (${(task.progressFraction * 100).toInt()}%)"
                            DownloadStatus.FAILED -> task.errorMessage ?: "Download failed"
                            DownloadStatus.CANCELLED -> "Cancelled"
                        }
                        Text(
                            text = statusText,
                            color = if (task.status == DownloadStatus.FAILED) colors.statusError else colors.textSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isDownloading || task.status == DownloadStatus.PAUSED) {
                            LinearProgressIndicator(
                                progress = { task.progressFraction },
                                color = colors.accent,
                                trackColor = colors.surfaceHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(CircleShape)
                            )
                        }
                    }
                    Row {
                        when (task.status) {
                            DownloadStatus.COMPLETED -> IconButton(onClick = { onPlayOffline(task) }) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = "Play", tint = colors.accent)
                            }
                            DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> IconButton(onClick = { onPause(task.id) }) {
                                Icon(Icons.Outlined.Pause, contentDescription = "Pause", tint = colors.textPrimary)
                            }
                            DownloadStatus.PAUSED -> IconButton(onClick = { onResume(task.id) }) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = "Resume", tint = colors.accent)
                            }
                            DownloadStatus.FAILED -> IconButton(onClick = { onRetry(task.id) }) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Retry", tint = colors.accent)
                            }
                            else -> Unit
                        }
                        IconButton(onClick = { onDelete(task.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = colors.textSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneMusicSearchSection(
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
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.accent)
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = "Songs, videos, artists, albums, playlists...",
                        color = colors.textMuted,
                        fontSize = 14.sp
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = colors.textPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Clear",
                    tint = colors.textSecondary,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { onQueryChange("") }
                )
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(MusicSearchFilter.entries, key = { it.name }) { f ->
                val selected = filter == f
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) colors.accent else colors.surfaceHigh)
                        .border(
                            1.dp,
                            if (selected) colors.accent else colors.borderSubtle,
                            CircleShape
                        )
                        .clickable { onSelectFilter(f) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = f.label,
                        color = if (selected) colors.onAccent else colors.textPrimary,
                        fontSize = 12.sp,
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 24.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(30.dp))
                Text(
                    text = "No results found for \"$query\"",
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Try switching filters above or refining your song or artist name.",
                    color = colors.textSecondary,
                    fontSize = 12.sp
                )
            }
        } else {
            val topShelf = results.firstOrNull { it.items.isNotEmpty() }
            val topCard = topShelf?.items?.firstOrNull()
            if (filter == MusicSearchFilter.ALL && topCard != null) {
                val topVid = topCard.videoId
                val isTopDownloaded = topVid != null && topVid in downloadedIds
                val isTopDownloading = topVid != null && topVid in downloadingIds
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                        .clickable { onCardClick(topCard, topShelf.items) }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "TOP RESULT",
                        color = colors.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        AsyncImage(
                            model = rememberKestrelImageRequest(topCard.thumbnailUrl),
                            contentDescription = topCard.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(72.dp)
                                .clip(if (topCard.type == MusicItemType.ARTIST) CircleShape else RoundedCornerShape(12.dp))
                                .background(colors.surfaceHigh)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = topCard.title,
                                color = colors.textPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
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
                    if (topVid != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.accent)
                                    .clickable { onCardClick(topCard, topShelf.items) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(16.dp))
                                Text("Play Audio", color = colors.onAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceHigh)
                                    .border(1.dp, colors.borderSubtle, CircleShape)
                                    .clickable { onPlayVideoCard(topCard, topShelf.items) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Outlined.OndemandVideo, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                                Text("Watch Video", color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfaceHigh)
                                    .clickable {
                                        if (!isTopDownloaded && !isTopDownloading) {
                                            topCard.toTrackOrNull()?.let(onDownloadTrack)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    isTopDownloaded -> Icon(Icons.Outlined.CheckCircle, contentDescription = "Downloaded", tint = colors.statusSuccess, modifier = Modifier.size(18.dp))
                                    isTopDownloading -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.accent)
                                    else -> Icon(Icons.Outlined.Download, contentDescription = "Download Hi-Res", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            results.forEach { shelf ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = shelf.title,
                        color = colors.textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${shelf.items.size}",
                        color = colors.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                shelf.items.forEach { item ->
                    val vid = item.videoId
                    val isDownloaded = vid != null && vid in downloadedIds
                    val isDownloading = vid != null && vid in downloadingIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCardClick(item, shelf.items) }
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AsyncImage(
                            model = rememberKestrelImageRequest(item.thumbnailUrl),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(54.dp)
                                .clip(if (item.type == MusicItemType.ARTIST) CircleShape else RoundedCornerShape(10.dp))
                                .background(colors.surface)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                        if (vid != null) {
                            IconButton(
                                onClick = { onPlayVideoCard(item, shelf.items) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.OndemandVideo,
                                    contentDescription = "Watch Video",
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            when {
                                isDownloaded -> Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = "Downloaded",
                                    tint = colors.statusSuccess,
                                    modifier = Modifier.size(20.dp)
                                )
                                isDownloading -> CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.accent
                                )
                                else -> IconButton(
                                    onClick = { item.toTrackOrNull()?.let(onDownloadTrack) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Download,
                                        contentDescription = "Download Hi-Res",
                                        tint = colors.textSecondary,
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
private fun PhoneCollectionDetailView(
    detail: MusicCollectionDetail,
    isLoading: Boolean,
    downloadedIds: Set<String>,
    downloadingIds: Set<String>,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onDownloadAll: () -> Unit,
    onPlayTrack: (MusicTrack) -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onOpenSubCard: (MusicCardItem) -> Unit
) {
    val colors = KestrelTheme.colors
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        flingBehavior = rememberKestrelFling(),
        contentPadding = PaddingValues(bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "detail_top") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.textPrimary
                        )
                    }
                    Text(
                        text = detail.itemType.name.lowercase().replaceFirstChar { it.uppercase() },
                        color = colors.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(48.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = rememberKestrelImageRequest(detail.thumbnailUrl),
                        contentDescription = detail.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(118.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.surface)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = detail.title,
                            color = colors.textPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (detail.subtitle.isNotBlank()) {
                            Text(
                                text = detail.subtitle,
                                color = colors.textSecondary,
                                fontSize = 13.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (detail.tracks.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.accent)
                                .clickable(onClick = onPlayAll)
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                            Text("Play All", color = colors.onAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.surfaceHigh)
                                .border(1.dp, colors.borderSubtle, CircleShape)
                                .clickable(onClick = onDownloadAll)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                            Text("Download All", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        if (isLoading) {
            item(key = "detail_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = colors.accent)
                }
            }
        }

        itemsIndexed(detail.tracks, key = { idx, t -> "dt_${idx}_${t.videoId}" }) { idx, track ->
            val downloaded = track.videoId in downloadedIds
            val downloading = track.videoId in downloadingIds
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPlayTrack(track) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "${idx + 1}",
                    color = colors.textMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.width(22.dp)
                )
                AsyncImage(
                    model = rememberKestrelImageRequest(track.thumbnailUrl),
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface)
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
                when {
                    downloaded -> IconButton(onClick = { onDeleteDownload(track.videoId) }) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = "Downloaded", tint = colors.statusSuccess)
                    }
                    downloading -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colors.accent
                    )
                    else -> IconButton(onClick = { onDownloadTrack(track) }) {
                        Icon(Icons.Outlined.Download, contentDescription = "Download", tint = colors.textSecondary)
                    }
                }
            }
        }

        items(detail.shelves, key = { "sub_${it.id}" }) { shelf ->
            PhoneCarouselShelf(
                shelf = shelf,
                onCardClick = onOpenSubCard,
                onMoreClick = {}
            )
        }
    }
}
