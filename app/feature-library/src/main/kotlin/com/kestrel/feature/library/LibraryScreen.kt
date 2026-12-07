// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.library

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.CrystalGlassAmbientBackdrop
import com.kestrel.core.designsystem.CrystalGlassCard
import com.kestrel.core.designsystem.CrystalGlassCircleButton
import com.kestrel.core.designsystem.CrystalGlassTabRow
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.download.HighSpeedDownloadManager
import com.kestrel.core.designsystem.SourceBadge
import com.kestrel.core.designsystem.kestrelCrystalGlass
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.AppDeviceMode
import com.kestrel.domain.model.DownloadStatus
import com.kestrel.domain.model.DownloadTask
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.model.StreamMetadataParser

@Composable
fun LibraryScreen(
    onOpenEntry: (LibraryEntry) -> Unit = {},
    onOpenExtensions: () -> Unit = {},
    onPlayOffline: () -> Unit = {},
    onPlayOfflineMusic: (DownloadTask) -> Unit = {},
    appDeviceMode: AppDeviceMode = AppDeviceMode.AUTO,
    tvPosterScale: Float = 1.0f,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (rememberIsTvLayout(appDeviceMode)) {
        TvLibraryScreen(
            state = state,
            onSelectTab = viewModel::selectTab,
            onClearHistory = viewModel::clearHistory,
            onOpenEntry = onOpenEntry,
            onPlayOfflineDownload = { task ->
                if (task.providerId == HighSpeedDownloadManager.MUSIC_PROVIDER_ID) {
                    onPlayOfflineMusic(task)
                } else if (viewModel.playOfflineDownload(task)) {
                    onPlayOffline()
                }
            },
            posterScale = tvPosterScale,
            modifier = modifier
        )
        return
    }

    val colors = KestrelTheme.colors
    val navClearance = kestrelNavClearance()
    var searchQuery by remember { mutableStateOf("") }

    val filteredDownloads = remember(state.downloads, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) state.downloads
        else state.downloads.filter {
            it.title.lowercase().contains(q) ||
                it.serverName.lowercase().contains(q) ||
                it.qualityLabel.lowercase().contains(q) ||
                it.languageLabel.lowercase().contains(q) ||
                (it.episodeLabel?.lowercase()?.contains(q) == true)
        }
    }

    val tabEntries = when (state.selectedTab) {
        LibraryTab.DOWNLOADS -> emptyList()
        LibraryTab.FAVORITES -> state.favorites
        LibraryTab.HISTORY -> state.history
    }

    val filteredEntries = remember(tabEntries, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) tabEntries
        else tabEntries.filter {
            it.title.lowercase().contains(q) ||
                it.providerName.lowercase().contains(q) ||
                (it.lastEpisodeLabel?.lowercase()?.contains(q) == true)
        }
    }

    // Continue Watching tab removed from Library (already on Home); replaced with Downloads
    val tabs = remember {
        listOf(
            LibraryTab.DOWNLOADS to "Downloads",
            LibraryTab.FAVORITES to "Favorites",
            LibraryTab.HISTORY to "History"
        )
    }

    CrystalGlassAmbientBackdrop(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = navClearance + 26.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            flingBehavior = rememberKestrelFling()
        ) {
            // Liquid Crystal Glass Header
            item(key = "library_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Library",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "${state.downloads.size} downloads • ${state.favorites.size} saved • ${state.history.size} history",
                            fontSize = 12.5.sp,
                            color = colors.textSecondary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.selectedTab == LibraryTab.HISTORY && state.history.isNotEmpty()) {
                            CrystalGlassCircleButton(
                                icon = Icons.Outlined.DeleteSweep,
                                contentDescription = "Clear history",
                                tint = colors.statusError,
                                onClick = viewModel::clearHistory
                            )
                        }
                        CrystalGlassCircleButton(
                            icon = Icons.Outlined.Extension,
                            contentDescription = "Extensions",
                            tint = colors.textPrimary,
                            onClick = onOpenExtensions
                        )
                    }
                }
            }

            // Translucent Crystal Glass Search Capsule
            item(key = "library_search") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .kestrelCrystalGlass(cornerRadius = 18.dp, elevated = false)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = colors.textPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(colors.accent),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = if (state.selectedTab == LibraryTab.DOWNLOADS) {
                                        "Search downloads, quality, language..."
                                    } else {
                                        "Search your library..."
                                    },
                                    color = colors.textMuted,
                                    fontSize = 14.sp
                                )
                            }
                            inner()
                        }
                    )
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear",
                            tint = colors.textSecondary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                }
            }

            // Translucent Liquid Glass Tabs: Downloads | Favorites | History
            item(key = "library_tabs") {
                CrystalGlassTabRow(
                    tabs = tabs.map { it.second },
                    selectedIndex = tabs.indexOfFirst { it.first == state.selectedTab }.coerceAtLeast(0),
                    onSelect = { idx -> viewModel.selectTab(tabs[idx].first) }
                )
            }

            if (state.selectedTab == LibraryTab.DOWNLOADS) {
                if (filteredDownloads.isEmpty()) {
                    item(key = "downloads_empty") {
                        CrystalGlassCard(
                            modifier = Modifier.padding(top = 18.dp),
                            elevated = true
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 34.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(colors.accent.copy(alpha = 0.16f))
                                        .border(1.dp, colors.accent.copy(alpha = 0.45f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Download,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Text(
                                    text = if (searchQuery.isNotBlank()) "No downloads match \"$searchQuery\"" else "No downloads yet",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "Tap the Download button on any movie or episode to select quality, language, and server for high-speed offline viewing.",
                                    fontSize = 13.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                } else {
                    items(
                        items = filteredDownloads,
                        key = { "dl_${it.id}" }
                    ) { task ->
                        CrystalDownloadTaskCard(
                            task = task,
                            onPlayOffline = {
                                if (task.providerId == HighSpeedDownloadManager.MUSIC_PROVIDER_ID) {
                                    onPlayOfflineMusic(task)
                                } else if (viewModel.playOfflineDownload(task)) {
                                    onPlayOffline()
                                }
                            },
                            onPause = { viewModel.pauseDownload(task.id) },
                            onResume = { viewModel.resumeDownload(task.id) },
                            onRetry = { viewModel.retryDownload(task.id) },
                            onDelete = { viewModel.deleteDownload(task.id) }
                        )
                    }
                }
            } else if (filteredEntries.isEmpty()) {
                item(key = "library_empty") {
                    val (emptyIcon, emptyTitle, emptySubtitle) = when (state.selectedTab) {
                        LibraryTab.FAVORITES -> Triple(
                            Icons.Outlined.Bookmarks,
                            "No favorites saved yet",
                            "Bookmark titles from any details page to build your crystal collection."
                        )
                        else -> Triple(
                            Icons.Outlined.History,
                            "Watch history is empty",
                            "Everything you stream inside Kestrel will show up right here."
                        )
                    }
                    CrystalGlassCard(
                        modifier = Modifier.padding(top = 18.dp),
                        elevated = true
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 34.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent.copy(alpha = 0.16f))
                                    .border(1.dp, colors.accent.copy(alpha = 0.45f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = emptyIcon,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Text(
                                text = if (searchQuery.isNotBlank()) "No matches for \"$searchQuery\"" else emptyTitle,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = emptySubtitle,
                                fontSize = 13.sp,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            } else {
                // Translucent Liquid Crystal Glass Media Cards
                items(
                    items = filteredEntries,
                    key = { "${state.selectedTab.name}_${it.providerId}_${it.mediaId}" }
                ) { entry ->
                    CrystalLibraryEntryCard(
                        entry = entry,
                        showProgress = state.selectedTab != LibraryTab.FAVORITES && entry.durationMs > 0L,
                        onOpen = { onOpenEntry(entry) },
                        onRemove = when (state.selectedTab) {
                            LibraryTab.FAVORITES -> { { viewModel.removeFavorite(entry.mediaId) } }
                            else -> { { viewModel.removeFromHistory(entry.mediaId) } }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CrystalDownloadTaskCard(
    task: DownloadTask,
    onPlayOffline: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = KestrelTheme.colors
    val isCompleted = task.status == DownloadStatus.COMPLETED
    val isDownloading = task.status == DownloadStatus.DOWNLOADING
    val isPaused = task.status == DownloadStatus.PAUSED
    val isFailed = task.status == DownloadStatus.FAILED
    val pct = (task.progressFraction * 100f).toInt().coerceIn(0, 100)

    CrystalGlassCard(
        cornerRadius = 22.dp,
        elevated = true,
        modifier = Modifier.clickable(enabled = isCompleted, onClick = onPlayOffline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Poster Thumbnail
                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceHigh)
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                ) {
                    if (!task.posterUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = rememberKestrelImageRequest(task.posterUrl, emptyMap(), 180, 270),
                            contentDescription = task.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
                                )
                            )
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (isCompleted) colors.accent else Color.Black.copy(alpha = 0.6f))
                            .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isCompleted -> Icons.Outlined.PlayArrow
                                isFailed -> Icons.Outlined.ErrorOutline
                                else -> Icons.Outlined.Download
                            },
                            contentDescription = null,
                            tint = if (isCompleted) colors.onAccent else Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                // Metadata + Badges + Live Speed
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = task.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!task.episodeLabel.isNullOrBlank()) {
                        Text(
                            text = task.episodeLabel!!,
                            fontSize = 12.sp,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SourceBadge(
                            label = task.qualityLabel,
                            accent = colors.accentAmber,
                            container = colors.accentAmberDim
                        )
                        SourceBadge(
                            label = task.languageLabel,
                            accent = colors.accent,
                            container = colors.accent.copy(alpha = 0.16f)
                        )
                        SourceBadge(label = task.serverName.take(14))
                    }

                    val statusLine = when (task.status) {
                        DownloadStatus.DOWNLOADING -> {
                            val speed = StreamMetadataParser.formatSpeed(task.speedBytesPerSec)
                            val threads = if (task.activeThreads > 1) " • ${task.activeThreads}x Turbo" else ""
                            val sizeInfo = if (task.totalBytes > 0L) {
                                "${StreamMetadataParser.formatBytes(task.downloadedBytes)} / ${StreamMetadataParser.formatBytes(task.totalBytes)}"
                            } else {
                                StreamMetadataParser.formatBytes(task.downloadedBytes)
                            }
                            "$speed$threads • $sizeInfo ($pct%)"
                        }
                        DownloadStatus.QUEUED -> "Queued • Starting multi-connection download..."
                        DownloadStatus.PAUSED -> "Paused • ${StreamMetadataParser.formatBytes(task.downloadedBytes)}${if (task.totalBytes > 0L) " / ${StreamMetadataParser.formatBytes(task.totalBytes)}" else ""} ($pct%)"
                        DownloadStatus.COMPLETED -> "Offline Ready • ${StreamMetadataParser.formatBytes(task.totalBytes.coerceAtLeast(task.downloadedBytes))}"
                        DownloadStatus.FAILED -> task.errorMessage ?: "Download failed"
                        DownloadStatus.CANCELLED -> "Cancelled"
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (isCompleted) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircleOutline,
                                contentDescription = null,
                                tint = colors.statusSuccess,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = statusLine,
                            fontSize = 11.5.sp,
                            fontWeight = if (isDownloading || isCompleted) FontWeight.SemiBold else FontWeight.Normal,
                            color = when {
                                isCompleted -> colors.statusSuccess
                                isFailed -> colors.statusError
                                isDownloading -> colors.accent
                                else -> colors.textSecondary
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (!isCompleted) {
                LinearProgressIndicator(
                    progress = { task.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape),
                    color = if (isFailed) colors.statusError else colors.accent,
                    trackColor = Color.White.copy(alpha = 0.14f)
                )
            }

            // Action Controls Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when {
                    isCompleted -> {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.accent)
                                .clickable(onClick = onPlayOffline)
                                .padding(vertical = 9.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                tint = colors.onAccent,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Play Offline",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onAccent
                            )
                        }
                    }
                    isDownloading -> {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.10f))
                                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                                .clickable(onClick = onPause)
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Pause, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pause", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                    isPaused -> {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.accent.copy(alpha = 0.22f))
                                .border(1.dp, colors.accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                                .clickable(onClick = onResume)
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Resume", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = colors.accent)
                        }
                    }
                    else -> {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.accent.copy(alpha = 0.20f))
                                .border(1.dp, colors.accent.copy(alpha = 0.50f), RoundedCornerShape(12.dp))
                                .clickable(onClick = onRetry)
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = colors.accent)
                        }
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete Download",
                        tint = colors.statusError,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CrystalLibraryEntryCard(
    entry: LibraryEntry,
    showProgress: Boolean,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = KestrelTheme.colors
    val progress = if (entry.durationMs > 0L) {
        (entry.lastPositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    CrystalGlassCard(
        cornerRadius = 22.dp,
        elevated = true,
        modifier = Modifier.clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Poster Thumbnail with Play Badge
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceHigh)
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
            ) {
                if (!entry.posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = rememberKestrelImageRequest(entry.posterUrl, emptyMap(), 180, 270),
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = "Play",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Metadata & Crystal Progress Bar
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = entry.title,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!entry.lastEpisodeLabel.isNullOrBlank()) {
                    Text(
                        text = entry.lastEpisodeLabel!!,
                        fontSize = 12.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SourceBadge(label = entry.providerName.ifBlank { entry.type.name })
                    if (showProgress) {
                        val remainingMin = ((entry.durationMs - entry.lastPositionMs).coerceAtLeast(0L) / 60_000L)
                        Text(
                            text = if (remainingMin > 0L) "${remainingMin}m left" else "Watched",
                            fontSize = 11.sp,
                            color = colors.textSecondary
                        )
                    }
                }
                if (showProgress) {
                    Spacer(modifier = Modifier.height(2.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                        color = colors.accent,
                        trackColor = Color.White.copy(alpha = 0.16f)
                    )
                }
            }

            // Remove Icon Button
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Remove",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
