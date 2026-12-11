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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.CrystalGlassAmbientBackdrop
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.core.designsystem.posterReveal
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
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicScreen(
    appDeviceMode: AppDeviceMode = AppDeviceMode.AUTO,
    modifier: Modifier = Modifier,
    viewModel: MusicViewModel = hiltViewModel()
) {
    val browseState by viewModel.browseState.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val context = LocalContext.current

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
            onSelectSearchSuggestion = viewModel::onSelectSearchSuggestion,
            onSubmitSearch = viewModel::submitSearch,
            onCardClick = { card, items -> viewModel.onCardClick(card, items) },
            onPlayTrack = { track, queue, title ->
                viewModel.playTrack(track, queue, title, openPlayer = true)
            },
            onPlayOffline = viewModel::playOfflineDownload,
            onDownloadTrack = { track -> viewModel.downloadTrack(track) },
            onDownloadCollection = viewModel::downloadAllInCollection,
            onDeleteDownload = viewModel::deleteDownload,
            onCloseDetail = viewModel::closeCollection,
            onOpenPlayer = { viewModel.playbackController.openPlayerOverlay() },
            onSelectEchoProvider = viewModel::selectEchoProvider,
            onRefresh = { viewModel.ensureHomeLoaded(force = true) },
            onLoadMoreHome = viewModel::loadMoreHome,
            modifier = modifier
        )
        return
    }

    val colors = KestrelTheme.colors
    val navClearance = kestrelNavClearance()
    val bottomPadding = navClearance + if (playerState.currentTrack != null) 82.dp else 16.dp
    val listState = rememberLazyListState()
    var optionsTargetTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var showProviderSheet by remember { mutableStateOf(false) }

    val downloadedIds = remember(browseState.downloadedTracks) {
        browseState.downloadedTracks.map { it.videoId }.toSet()
    }
    val downloadingIds = remember(browseState.downloads) {
        browseState.downloads
            .filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED }
            .map { it.mediaId }
            .toSet()
    }

    // Infinite scroll detector for Music Home on Phone
    LaunchedEffect(listState, browseState.searchActive, browseState.offlineOnlyMode, browseState.hasMoreHome, browseState.isLoadingMoreHome, browseState.shelves.size) {
        if (browseState.searchActive || browseState.offlineOnlyMode || !browseState.hasMoreHome) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 3
        }
            .distinctUntilChanged()
            .collect { nearBottom ->
                if (nearBottom) {
                    viewModel.loadMoreHome()
                }
            }
    }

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
                    downloadedIds = downloadedIds,
                    downloadingIds = downloadingIds,
                    bottomPadding = bottomPadding,
                    onBack = viewModel::closeCollection,
                    onPlayAll = {
                        activeDetail.tracks.firstOrNull()?.let { first ->
                            viewModel.playTrack(
                                track = first,
                                queue = activeDetail.tracks,
                                playlistTitle = activeDetail.title,
                                sourceLabel = if (activeDetail.itemType == MusicItemType.ALBUM) "Playing from Album" else "Playing from Playlist",
                                openPlayer = true
                            )
                        }
                    },
                    onDownloadAll = { viewModel.downloadAllInCollection(activeDetail) },
                    onPlayTrack = { track ->
                        viewModel.playTrack(
                            track = track,
                            queue = activeDetail.tracks,
                            playlistTitle = activeDetail.title,
                            sourceLabel = if (activeDetail.itemType == MusicItemType.ALBUM) "Playing from Album" else "Playing from Playlist",
                            openPlayer = true
                        )
                    },
                    onDownloadTrack = { viewModel.downloadTrack(it) },
                    onDeleteDownload = viewModel::deleteDownloadByVideoId,
                    onMoreTrack = { optionsTargetTrack = it },
                    onOpenSubCard = { card -> viewModel.onCardClick(card, emptyList(), activeDetail.title) }
                )
            } else {
                LazyColumn(
                    state = listState,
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
                            onProviderPickerClick = {
                                viewModel.refreshEchoProviders()
                                showProviderSheet = true
                            },
                            onSearchClick = { viewModel.setSearchActive(!browseState.searchActive) },
                            onDownloadsClick = {
                                viewModel.selectChip(
                                    MusicMoodChip(id = "downloaded", title = "Downloaded", isLocalFilter = true)
                                )
                            },
                            onOfflineToggle = viewModel::toggleOfflineMode
                        )
                    }
                    item(key = "music_echo_provider_strip") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item(key = "echo_src_ytm") {
                                val isYtmSelected = browseState.selectedEchoProviderId == null
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (isYtmSelected) colors.accent else colors.surfaceHigh.copy(alpha = 0.8f))
                                        .border(
                                            1.dp,
                                            if (isYtmSelected) colors.accent else colors.borderSubtle,
                                            CircleShape
                                        )
                                        .clickable { viewModel.selectEchoProvider(null) }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.MusicNote,
                                        contentDescription = null,
                                        tint = if (isYtmSelected) colors.onAccent else colors.accent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "YouTube Music",
                                        color = if (isYtmSelected) colors.onAccent else colors.textPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isYtmSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                            items(browseState.echoProviders, key = { "echo_src_${it.id}" }) { provider ->
                                val selected = browseState.selectedEchoProviderId == provider.id
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (selected) colors.accent else colors.surfaceHigh.copy(alpha = 0.8f))
                                        .border(
                                            1.dp,
                                            if (selected) colors.accent else colors.borderSubtle,
                                            CircleShape
                                        )
                                        .clickable { viewModel.selectEchoProvider(provider.id) }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (!provider.iconUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = rememberKestrelImageRequest(provider.iconUrl, emptyMap(), 48, 48),
                                            contentDescription = provider.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clip(CircleShape)
                                        )
                                    }
                                    Text(
                                        text = provider.name,
                                        color = if (selected) colors.onAccent else colors.textPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                            item(key = "echo_src_picker_chip") {
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colors.surfaceHigh.copy(alpha = 0.65f))
                                        .border(1.dp, colors.borderSubtle, CircleShape)
                                        .clickable {
                                            viewModel.refreshEchoProviders()
                                            showProviderSheet = true
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Extension,
                                        contentDescription = "Echo Music Providers",
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (browseState.echoProviders.isEmpty()) "Echo Providers" else "Providers (${browseState.echoProviders.size + 1})",
                                        color = colors.textPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    if (browseState.searchActive) {
                        phoneMusicSearchItems(
                            query = browseState.searchQuery,
                            filter = browseState.searchFilter,
                            isSearching = browseState.isSearching,
                            suggestions = browseState.searchSuggestions,
                            isShowingSuggestions = browseState.isShowingSuggestions,
                            results = browseState.searchResults,
                            downloadedIds = downloadedIds,
                            downloadingIds = downloadingIds,
                            onQueryChange = viewModel::onSearchQueryChanged,
                            onSelectSuggestion = viewModel::onSelectSearchSuggestion,
                            onSelectFilter = viewModel::selectSearchFilter,
                            onSubmit = viewModel::submitSearch,
                            onCardClick = { card, items, shelfTitle ->
                                viewModel.onCardClick(card, items, shelfTitle)
                            },
                            onDownloadTrack = { viewModel.downloadTrack(it) },
                            onMoreTrack = { optionsTargetTrack = it }
                        )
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
                            if (browseState.selectedChipId == "home" && browseState.recentTracks.isNotEmpty()) {
                                item(key = "music_recently_played", contentType = "recently_played") {
                                    PhoneRecentlyPlayedSection(
                                        tracks = browseState.recentTracks.take(8),
                                        onPlayAll = {
                                            val list = browseState.recentTracks
                                            list.firstOrNull()?.let { first ->
                                                viewModel.playTrack(
                                                    track = first,
                                                    queue = list,
                                                    playlistTitle = "Recently Played",
                                                    sourceLabel = "Playing from Recently Played",
                                                    openPlayer = true
                                                )
                                            }
                                        },
                                        onPlayTrack = { track ->
                                            viewModel.playTrack(
                                                track = track,
                                                queue = browseState.recentTracks,
                                                playlistTitle = "Recently Played",
                                                sourceLabel = "Playing from Recently Played",
                                                openPlayer = true
                                            )
                                        },
                                        onMoreTrack = { optionsTargetTrack = it }
                                    )
                                }
                            }

                            if (browseState.activeDownloadCount > 0 || browseState.downloadedTracks.isNotEmpty()) {
                                item(key = "inline_downloads_preview", contentType = "offline_shelf") {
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
                                                    .padding(horizontal = 18.dp, vertical = 9.dp)
                                            ) {
                                                Text(
                                                    text = "Retry",
                                                    color = colors.onAccent,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            if (browseState.downloadedTracks.isNotEmpty()) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(colors.surfaceHigh)
                                                        .clickable { viewModel.toggleOfflineMode() }
                                                        .padding(horizontal = 16.dp, vertical = 9.dp)
                                                ) {
                                                    Text(
                                                        text = "Offline Library",
                                                        color = colors.textPrimary,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                items(browseState.shelves, key = { it.id }, contentType = { if (it.isTwoColumnCompactList) "mix_cols" else "carousel" }) { shelf ->
                                    if (shelf.isTwoColumnCompactList) {
                                        PhoneSongMixColumnsShelf(
                                            shelf = shelf,
                                            downloadedIds = downloadedIds,
                                            downloadingIds = downloadingIds,
                                            onCardClick = { card -> viewModel.onCardClick(card, shelf.items, shelf.title) },
                                            onDownloadTrack = { viewModel.downloadTrack(it) },
                                            onMoreTrack = { optionsTargetTrack = it }
                                        )
                                    } else {
                                        PhoneCarouselShelf(
                                            shelf = shelf,
                                            onCardClick = { card -> viewModel.onCardClick(card, shelf.items, shelf.title) },
                                            onMoreClick = {
                                                val bId = shelf.browseId
                                                if (!bId.isNullOrBlank()) {
                                                    viewModel.openCollection(bId, shelf.params, shelf.title)
                                                }
                                            }
                                        )
                                    }
                                }

                                // Infinite Scroll Footer Indicator
                                if (browseState.isLoadingMoreHome) {
                                    item(key = "home_infinite_loading") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 18.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(22.dp),
                                                strokeWidth = 2.5.dp,
                                                color = colors.accent
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = "Loading more music…",
                                                color = colors.textSecondary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium
                                            )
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
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = msg,
                        color = colors.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    // Echo Music Provider Switcher Sheet
    if (showProviderSheet) {
        val providerSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showProviderSheet = false },
            sheetState = providerSheetState,
            containerColor = colors.surfaceLow,
            contentColor = colors.textPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Music Providers",
                            color = colors.textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (browseState.echoProviders.isEmpty()) {
                                "Built-in YouTube Music active • Install Echo music plugins in Settings → Plugins"
                            } else {
                                "${browseState.echoProviders.size} Echo music provider(s) ready"
                            },
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.surfaceHigh)
                            .border(1.dp, colors.borderSubtle, CircleShape)
                            .clickable { viewModel.refreshEchoProviders() }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh Echo providers",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Refresh",
                            color = colors.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Built-in YouTube Music option
                val isYtmActive = browseState.selectedEchoProviderId == null
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isYtmActive) colors.accentDim else colors.surfaceHigh.copy(alpha = 0.65f))
                        .border(
                            width = 1.dp,
                            color = if (isYtmActive) colors.accent else colors.borderSubtle,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable {
                            viewModel.selectEchoProvider(null)
                            showProviderSheet = false
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "YouTube Music",
                            color = colors.textPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Built-in music engine",
                            color = colors.textSecondary,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                    if (isYtmActive) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = "Selected",
                            tint = colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (browseState.echoProviders.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceHigh.copy(alpha = 0.45f))
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "No Echo Music providers enabled",
                            color = colors.textPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Add an Echo repository in Settings → Plugins, install a music extension (Spotify, Deezer, SoundCloud, JioSaavn, etc.), enable it, then tap Refresh above.",
                            color = colors.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                } else {
                    browseState.echoProviders.forEach { provider ->
                        val selected = browseState.selectedEchoProviderId == provider.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) colors.accentDim else colors.surfaceHigh.copy(alpha = 0.65f))
                                .border(
                                    width = 1.dp,
                                    color = if (selected) colors.accent else colors.borderSubtle,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    viewModel.selectEchoProvider(provider.id)
                                    showProviderSheet = false
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (!provider.iconUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = provider.iconUrl,
                                    contentDescription = provider.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(colors.surfaceHigh),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Extension,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = provider.name,
                                    color = colors.textPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val caps = provider.subtitle.takeIf { it.isNotBlank() } ?: buildList {
                                    if (provider.supportsHome) add("Home")
                                    if (provider.supportsSearch) add("Search")
                                    if (provider.supportsLyrics) add("Lyrics")
                                }.joinToString(" • ").ifBlank { "Echo Extension" }
                                Text(
                                    text = caps,
                                    color = colors.textSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = colors.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Track Options Modal Sheet for Songs from Home / Search / Collections
    optionsTargetTrack?.let { selectedTrack ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { optionsTargetTrack = null },
            sheetState = sheetState,
            containerColor = colors.surfaceLow,
            contentColor = colors.textPrimary
        ) {
            MusicTrackOptionsSheetContent(
                track = selectedTrack.copy(isDownloaded = selectedTrack.videoId in downloadedIds),
                audioQualityLabel = "Hi-Res OPUS / AAC",
                isVideoMode = false,
                sleepTimerRemainingMs = playerState.sleepTimerRemainingMs,
                onStartMix = {
                    optionsTargetTrack = null
                    viewModel.startMix(selectedTrack)
                },
                onPlay = {
                    optionsTargetTrack = null
                    viewModel.playTrack(selectedTrack, listOf(selectedTrack), openPlayer = true)
                },
                onPlayNext = {
                    optionsTargetTrack = null
                    viewModel.playNext(selectedTrack)
                },
                onAddToQueue = {
                    optionsTargetTrack = null
                    viewModel.addToQueue(selectedTrack)
                },
                onDownloadHiRes = {
                    optionsTargetTrack = null
                    viewModel.downloadTrack(selectedTrack)
                },
                onCopySong = {
                    optionsTargetTrack = null
                    copyTrackToClipboard(context, selectedTrack)
                    viewModel.showToast("Copied song link")
                },
                onWatchVideo = {
                    optionsTargetTrack = null
                    viewModel.watchTrackVideo(selectedTrack)
                },
                onSleepTimer = {
                    optionsTargetTrack = null
                    viewModel.playbackController.setSleepTimerMinutes(30)
                    viewModel.showToast("Sleep timer set to 30 min")
                },
                onAudioDetails = {
                    optionsTargetTrack = null
                    viewModel.playTrack(selectedTrack, listOf(selectedTrack), openPlayer = true)
                },
                onEqualizer = {
                    optionsTargetTrack = null
                    viewModel.playbackController.openPlayerOverlay()
                }
            )
        }
    }
}

private fun LazyListScope.phoneMusicSearchItems(
    query: String,
    filter: MusicSearchFilter,
    isSearching: Boolean,
    suggestions: List<String>,
    isShowingSuggestions: Boolean,
    results: List<MusicShelf>,
    downloadedIds: Set<String>,
    downloadingIds: Set<String>,
    onQueryChange: (String) -> Unit,
    onSelectSuggestion: (String) -> Unit,
    onSelectFilter: (MusicSearchFilter) -> Unit,
    onSubmit: () -> Unit,
    onCardClick: (MusicCardItem, List<MusicCardItem>, String) -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit,
    onMoreTrack: (MusicTrack) -> Unit
) {
    item(key = "phone_search_input") {
        val colors = KestrelTheme.colors
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceHigh.copy(alpha = 0.85f))
                    .border(1.dp, colors.borderStrong, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search songs, artists, albums, videos…",
                            color = colors.textMuted,
                            fontSize = 14.sp
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium),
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

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(MusicSearchFilter.entries, key = { it.name }) { f ->
                    val selected = filter == f
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) colors.accent else colors.surface)
                            .border(1.dp, if (selected) colors.accent else colors.borderSubtle, CircleShape)
                            .clickable { onSelectFilter(f) }
                            .padding(horizontal = 15.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = f.label,
                            color = if (selected) colors.onAccent else colors.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }

    if (isShowingSuggestions && query.trim().length >= 2) {
        if (suggestions.isNotEmpty()) {
            itemsIndexed(
                items = suggestions,
                key = { idx, s -> "music_sug_${idx}_$s" },
                contentType = { _, _ -> "search_suggestion" }
            ) { _, suggestion ->
                val colors = KestrelTheme.colors
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .posterReveal()
                        .clickable { onSelectSuggestion(suggestion) }
                        .padding(horizontal = 20.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = suggestion,
                        color = colors.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            return
        }
    }

    if (isSearching) {
        item(key = "phone_search_loading") {
            val colors = KestrelTheme.colors
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 44.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = colors.accent)
            }
        }
        return
    }

    if (query.trim().length >= 2 && results.isEmpty()) {
        item(key = "phone_search_empty") {
            val colors = KestrelTheme.colors
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 28.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No results found for \"$query\"",
                    color = colors.textSecondary,
                    fontSize = 14.sp
                )
            }
        }
        return
    }

    results.forEachIndexed { shelfIdx, shelf ->
        val isTopResultShelf = shelf.id == "search_top_result" || shelf.title.equals("Top result", ignoreCase = true)
        val isCarouselCategory = !isTopResultShelf && (
            shelf.title.equals("Albums", ignoreCase = true) ||
                shelf.title.equals("Artists", ignoreCase = true) ||
                shelf.title.equals("Playlists", ignoreCase = true) ||
                shelf.title.equals("Community playlists", ignoreCase = true)
            )

        if (isTopResultShelf && shelf.items.isNotEmpty()) {
            val hero = shelf.items.first()
            item(key = "search_hero_${hero.id}") {
                PhoneSearchTopResultHero(
                    card = hero,
                    isDownloaded = hero.videoId != null && hero.videoId in downloadedIds,
                    isDownloading = hero.videoId != null && hero.videoId in downloadingIds,
                    onClick = { onCardClick(hero, shelf.items, "Top result") },
                    onDownload = { hero.toTrackOrNull()?.let(onDownloadTrack) },
                    onMore = { hero.toTrackOrNull()?.let(onMoreTrack) }
                )
            }
        } else if (isCarouselCategory) {
            item(key = "search_carousel_${shelfIdx}_${shelf.id}") {
                PhoneCarouselShelf(
                    shelf = shelf,
                    onCardClick = { card -> onCardClick(card, shelf.items, shelf.title) },
                    onMoreClick = {}
                )
            }
        } else {
            item(key = "search_header_${shelfIdx}_${shelf.id}") {
                val colors = KestrelTheme.colors
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = shelf.title,
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${shelf.items.size} items",
                        color = colors.textMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            itemsIndexed(
                items = shelf.items,
                key = { idx, item -> "sr_${shelfIdx}_${idx}_${item.id}" }
            ) { _, item ->
                val vid = item.videoId
                val isDownloaded = vid != null && vid in downloadedIds
                val isDownloading = vid != null && vid in downloadingIds
                PhoneSearchResultRow(
                    card = item,
                    isDownloaded = isDownloaded,
                    isDownloading = isDownloading,
                    onClick = { onCardClick(item, shelf.items, shelf.title) },
                    onDownload = { item.toTrackOrNull()?.let(onDownloadTrack) },
                    onMore = { item.toTrackOrNull()?.let(onMoreTrack) }
                )
            }
        }
    }
}

@Composable
private fun PhoneSearchTopResultHero(
    card: MusicCardItem,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onMore: () -> Unit
) {
    val colors = KestrelTheme.colors
    val playable = card.toTrackOrNull() != null
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Top result",
            color = colors.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surfaceHigh.copy(alpha = 0.86f))
                .border(1.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                .clickable(onClick = onClick)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AsyncImage(
                model = rememberKestrelImageRequest(card.thumbnailUrl, width = 240, height = 240),
                contentDescription = card.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(74.dp)
                    .clip(if (card.type == MusicItemType.ARTIST) CircleShape else RoundedCornerShape(14.dp))
                    .background(colors.surface)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.accentDim)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = card.type.name.lowercase().replaceFirstChar { it.uppercase() },
                        color = colors.accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = card.title,
                    color = colors.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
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
            if (playable) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.accent)
                            .clickable(onClick = onClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = "Play",
                            tint = colors.onAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    if (isDownloading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = colors.accent
                        )
                    } else if (isDownloaded) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = "Downloaded",
                            tint = colors.statusSuccess,
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        IconButton(onClick = onDownload, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = "Download Hi-Res",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    IconButton(onClick = onMore, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "More",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneSearchResultRow(
    card: MusicCardItem,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onMore: () -> Unit
) {
    val colors = KestrelTheme.colors
    val playable = card.toTrackOrNull() != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .posterReveal()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface.copy(alpha = 0.92f))
            .border(1.dp, colors.borderSubtle.copy(alpha = 0.72f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(if (card.type == MusicItemType.ARTIST) CircleShape else RoundedCornerShape(9.dp))
                .background(colors.surfaceHigh)
        ) {
            AsyncImage(
                model = rememberKestrelImageRequest(card.thumbnailUrl, width = 160, height = 160),
                contentDescription = card.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (card.type == MusicItemType.VIDEO) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.OndemandVideo,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
        if (playable) {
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
                else -> IconButton(onClick = onDownload, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = "Download Hi-Res",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            IconButton(onClick = onMore, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "Track Options",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
private fun PhoneMusicHeader(
    browseState: MusicBrowseUiState,
    onProviderPickerClick: () -> Unit,
    onSearchClick: () -> Unit,
    onDownloadsClick: () -> Unit,
    onOfflineToggle: () -> Unit
) {
    val colors = KestrelTheme.colors
    val activeProviderName = browseState.echoProviders
        .firstOrNull { it.id == browseState.selectedEchoProviderId }
        ?.name ?: "YouTube Music"
    val orbBg = if (colors.isLightTheme) colors.surfaceLow else Color.White.copy(alpha = 0.09f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = "Music",
                color = colors.textPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(orbBg)
                    .border(
                        1.dp,
                        if (browseState.offlineOnlyMode || browseState.selectedEchoProviderId != null) {
                            colors.accent.copy(alpha = 0.45f)
                        } else {
                            colors.borderSubtle
                        },
                        CircleShape
                    )
                    .clickable(onClick = onProviderPickerClick)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            if (browseState.offlineOnlyMode || browseState.selectedEchoProviderId != null) {
                                colors.accent
                            } else {
                                Color(0xFF4ADE80)
                            }
                        )
                )
                Text(
                    text = if (browseState.offlineOnlyMode) "Offline Library" else activeProviderName,
                    color = if (browseState.offlineOnlyMode || browseState.selectedEchoProviderId != null) {
                        colors.accent
                    } else {
                        colors.textSecondary
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = "Switch Music Provider",
                    tint = colors.textMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                    contentDescription = "Downloaded Music",
                    active = browseState.selectedChipId == "downloaded",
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
            HeaderGlassActionButton(
                icon = Icons.Outlined.LibraryMusic,
                contentDescription = "Select Music Provider",
                active = browseState.selectedEchoProviderId != null,
                onClick = onProviderPickerClick
            )
        }
    }
}

@Composable
private fun HeaderGlassActionButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val idleBg = if (colors.isLightTheme) colors.surfaceLow else Color.White.copy(alpha = 0.09f)
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (active) colors.accentDim else idleBg)
            .border(
                1.dp,
                if (active) colors.accent else colors.borderSubtle,
                CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) colors.accent else colors.textPrimary,
            modifier = Modifier.size(19.dp)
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
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            flingBehavior = rememberKestrelFling()
        ) {
            items(shelf.items, key = { "${shelf.id}_${it.id}" }, contentType = { "music_carousel_card" }) { card ->
                Column(
                    modifier = Modifier
                        .width(146.dp)
                        .posterReveal()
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
                            model = rememberKestrelImageRequest(card.thumbnailUrl, width = 360, height = 360),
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
    onDownloadTrack: (MusicTrack) -> Unit,
    onMoreTrack: (MusicTrack) -> Unit
) {
    val colors = KestrelTheme.colors
    val columns = remember(shelf.items) { shelf.items.chunked(4) }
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
                fontWeight = FontWeight.Bold
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            flingBehavior = rememberKestrelFling()
        ) {
            itemsIndexed(columns, key = { idx, _ -> "${shelf.id}_col_$idx" }, contentType = { _, _ -> "music_mix_col" }) { _, group ->
                Column(
                    modifier = Modifier
                        .width(308.dp)
                        .posterReveal(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    group.forEachIndexed { rowIdx, card ->
                        val vid = card.videoId
                        val isDownloaded = vid != null && vid in downloadedIds
                        val isDownloading = vid != null && vid in downloadingIds
                        val boxShape = when {
                            group.size == 1 -> RoundedCornerShape(16.dp)
                            rowIdx == 0 -> RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 5.dp, bottomEnd = 5.dp)
                            rowIdx == group.lastIndex -> RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
                            else -> RoundedCornerShape(5.dp)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(boxShape)
                                .background(colors.surface.copy(alpha = 0.92f))
                                .border(1.dp, colors.borderSubtle.copy(alpha = 0.65f), boxShape)
                                .clickable { onCardClick(card) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(11.dp)
                        ) {
                            AsyncImage(
                                model = rememberKestrelImageRequest(card.thumbnailUrl, width = 160, height = 160),
                                contentDescription = card.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surfaceHigh)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = card.title,
                                    color = colors.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = card.subtitle.ifBlank { "Song" },
                                    color = colors.textSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (card.toTrackOrNull() != null) {
                                when {
                                    isDownloaded -> Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = "Downloaded",
                                        tint = colors.statusSuccess,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    isDownloading -> CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.accent
                                    )
                                    else -> IconButton(
                                        onClick = { card.toTrackOrNull()?.let(onDownloadTrack) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Download,
                                            contentDescription = "Download Hi-Res",
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { card.toTrackOrNull()?.let(onMoreTrack) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.MoreVert,
                                        contentDescription = "Options",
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
private fun PhoneRecentlyPlayedSection(
    tracks: List<MusicTrack>,
    onPlayAll: () -> Unit,
    onPlayTrack: (MusicTrack) -> Unit,
    onMoreTrack: (MusicTrack) -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "RECENTLY PLAYED",
                color = colors.textSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.surface.copy(alpha = 0.55f))
                    .border(1.dp, colors.borderStrong.copy(alpha = 0.85f), CircleShape)
                    .clickable(onClick = onPlayAll)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "Play all",
                    color = colors.textPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            tracks.forEachIndexed { idx, track ->
                val shape = when {
                    tracks.size == 1 -> RoundedCornerShape(16.dp)
                    idx == 0 -> RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = 5.dp,
                        bottomEnd = 5.dp
                    )
                    idx == tracks.lastIndex -> RoundedCornerShape(
                        topStart = 5.dp,
                        topEnd = 5.dp,
                        bottomStart = 16.dp,
                        bottomEnd = 16.dp
                    )
                    else -> RoundedCornerShape(5.dp)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .posterReveal()
                        .clip(shape)
                        .background(colors.surface.copy(alpha = 0.92f))
                        .border(1.dp, colors.borderSubtle.copy(alpha = 0.65f), shape)
                        .clickable { onPlayTrack(track) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AsyncImage(
                        model = rememberKestrelImageRequest(track.thumbnailUrl, width = 160, height = 160),
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(colors.surfaceHigh)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = track.title,
                            color = colors.textPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist.ifBlank { "Unknown Artist" },
                            color = colors.textSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { onMoreTrack(track) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "Track Options",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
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
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "See all",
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
            items(downloads, key = { "dl_preview_${it.id}" }) { task ->
                val completed = task.status == DownloadStatus.COMPLETED
                Column(
                    modifier = Modifier
                        .width(126.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = completed) { onPlayOffline(task) },
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(126.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surface)
                    ) {
                        AsyncImage(
                            model = rememberKestrelImageRequest(task.posterUrl, width = 300, height = 300),
                            contentDescription = task.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (!completed) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.52f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${(task.progressFraction * 100).toInt()}%",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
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
                    text = "No downloaded tracks yet. Tap the download icon on any song or inside the player to save it in Hi-Res for offline listening.",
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
                        model = rememberKestrelImageRequest(task.posterUrl, width = 160, height = 160),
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
                            DownloadStatus.COMPLETED -> "${task.episodeLabel ?: "Hi-Res Audio"} • ${StreamMetadataParser.formatBytes(task.totalBytes.coerceAtLeast(task.downloadedBytes))}"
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
private fun PhoneCollectionDetailView(
    detail: MusicCollectionDetail,
    isLoading: Boolean,
    downloadedIds: Set<String>,
    downloadingIds: Set<String>,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onDownloadAll: () -> Unit,
    onPlayTrack: (MusicTrack) -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onMoreTrack: (MusicTrack) -> Unit,
    onOpenSubCard: (MusicCardItem) -> Unit
) {
    val colors = KestrelTheme.colors
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "detail_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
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
                        model = rememberKestrelImageRequest(detail.thumbnailUrl, width = 480, height = 480),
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
                    model = rememberKestrelImageRequest(track.thumbnailUrl, width = 160, height = 160),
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
                    downloaded -> IconButton(onClick = { onDeleteDownload(track.videoId) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = "Downloaded", tint = colors.statusSuccess, modifier = Modifier.size(19.dp))
                    }
                    downloading -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colors.accent
                    )
                    else -> IconButton(onClick = { onDownloadTrack(track) }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.Download, contentDescription = "Download Hi-Res", tint = colors.textSecondary, modifier = Modifier.size(19.dp))
                    }
                }
                IconButton(onClick = { onMoreTrack(track) }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "Options", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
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
