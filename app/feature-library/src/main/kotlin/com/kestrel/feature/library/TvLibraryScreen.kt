// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Icon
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.DownloadStatus
import com.kestrel.domain.model.DownloadTask
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.StreamMetadataParser

@Composable
fun TvLibraryScreen(
    state: LibraryUiState,
    onSelectTab: (LibraryTab) -> Unit,
    onClearHistory: () -> Unit,
    onOpenEntry: (LibraryEntry) -> Unit,
    onPlayOfflineDownload: (DownloadTask) -> Unit = {},
    posterScale: Float = 1.0f,
    modifier: Modifier = Modifier
) {
    val scale = posterScale.coerceIn(0.75f, 1.45f)
    val colors = KestrelTheme.colors
    var typeFilter by remember { mutableStateOf<MediaType?>(null) }

    val baseItems = when (state.selectedTab) {
        LibraryTab.DOWNLOADS -> emptyList()
        LibraryTab.FAVORITES -> state.favorites
        LibraryTab.HISTORY -> state.history
    }
    val items = remember(baseItems, typeFilter) {
        val f = typeFilter
        if (f == null) baseItems else baseItems.filter { it.type == f }
    }
    val filteredDownloads = remember(state.downloads, typeFilter) {
        val f = typeFilter
        if (f == null) state.downloads else state.downloads.filter { it.mediaType == f }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = 32.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Library",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LibraryTab.entries.forEach { tab ->
                        val selected = tab == state.selectedTab
                        Box(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.05f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = if (selected) Color.White else colors.borderSubtle,
                                    focusedBackground = if (selected) Color.White else colors.surfaceHigh,
                                    unfocusedBackground = if (selected) Color.White else colors.surfaceLow,
                                    onClick = { onSelectTab(tab) }
                                )
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = tab.label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) Color.Black else colors.textPrimary
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.selectedTab == LibraryTab.HISTORY && state.history.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedBorderColor = Color.White,
                                focusedBackground = colors.statusErrorDim,
                                unfocusedBackground = colors.surfaceLow,
                                onClick = onClearHistory
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = null, tint = colors.statusError, modifier = Modifier.size(16.dp))
                        Text("Clear History", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.statusError)
                    }
                }
                Text(
                    text = "KESTREL",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    color = colors.textMuted
                )
            }
        }

        // Type Filter Chips
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "lib_type_all") {
                val selected = typeFilter == null
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = RoundedCornerShape(12.dp),
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = if (selected) colors.accentDim else colors.surfaceLow,
                            onClick = { typeFilter = null }
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text("Type: All", fontSize = 13.sp, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
            items(listOf(MediaType.MOVIE to "Movies", MediaType.TV_SERIES to "Series", MediaType.ANIME to "Anime")) { (t, label) ->
                val selected = typeFilter == t
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = RoundedCornerShape(12.dp),
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = if (selected) colors.accentDim else colors.surfaceLow,
                            onClick = { typeFilter = if (selected) null else t }
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(label, fontSize = 13.sp, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (state.selectedTab == LibraryTab.DOWNLOADS) {
            if (filteredDownloads.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            tint = colors.textMuted,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "No downloads yet",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Download movies or episodes from any details screen for offline playback.",
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 180.dp * scale),
                    contentPadding = PaddingValues(bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filteredDownloads, key = { it.id }) { task ->
                        val req = rememberKestrelImageRequest(task.posterUrl, emptyMap(), 360, 220)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(130.dp * scale)
                                    .tvFocusable(
                                        shape = RoundedCornerShape(14.dp),
                                        focusedScale = 1.05f,
                                        focusedBorderColor = Color.White,
                                        unfocusedBorderColor = colors.borderSubtle,
                                        focusedBackground = colors.surfaceHigh,
                                        unfocusedBackground = colors.surfaceLow,
                                        onClick = {
                                            if (task.status == DownloadStatus.COMPLETED) {
                                                onPlayOfflineDownload(task)
                                            }
                                        }
                                    )
                            ) {
                                if (req != null) {
                                    AsyncImage(
                                        model = req,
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
                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.80f))
                                            )
                                        )
                                )
                                LinearProgressIndicator(
                                    progress = { task.progressFraction },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                        .height(3.dp)
                                        .clip(CircleShape),
                                    color = if (task.status == DownloadStatus.COMPLETED) colors.statusSuccess else colors.accent,
                                    trackColor = Color.White.copy(alpha = 0.25f)
                                )
                            }
                            Text(
                                text = task.title,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${task.qualityLabel} • ${task.languageLabel} • ${
                                    if (task.status == DownloadStatus.COMPLETED) "Offline Ready"
                                    else StreamMetadataParser.formatSpeed(task.speedBytesPerSec)
                                }",
                                fontSize = 11.sp,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        } else if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Bookmarks,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "No items in ${state.selectedTab.label}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Bookmark movies, shows, or anime to quickly access them on TV.",
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 180.dp * scale),
                contentPadding = PaddingValues(bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(items, key = { "${it.mediaId}_${it.updatedAtEpochMs}" }) { entry ->
                    val req = rememberKestrelImageRequest(entry.posterUrl, emptyMap(), 360, 220)
                    val progress = if (entry.durationMs > 0L) {
                        (entry.lastPositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp * scale)
                                .tvFocusable(
                                    shape = RoundedCornerShape(14.dp),
                                    focusedScale = 1.05f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = colors.borderSubtle,
                                    focusedBackground = colors.surfaceHigh,
                                    unfocusedBackground = colors.surfaceLow,
                                    onClick = { onOpenEntry(entry) }
                                )
                        ) {
                            if (req != null) {
                                AsyncImage(
                                    model = req,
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
                                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.80f))
                                        )
                                    )
                            )
                            if (progress > 0f) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                        .height(3.dp)
                                        .clip(CircleShape),
                                    color = colors.accent,
                                    trackColor = Color.White.copy(alpha = 0.25f)
                                )
                            }
                        }
                        Text(
                            text = entry.title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = entry.lastEpisodeLabel ?: entry.providerName,
                            fontSize = 11.sp,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
