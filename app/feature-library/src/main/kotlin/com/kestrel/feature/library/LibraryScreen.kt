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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlayCircle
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
import com.kestrel.core.designsystem.SourceBadge
import com.kestrel.core.designsystem.kestrelCrystalGlass
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.AppDeviceMode
import com.kestrel.domain.model.LibraryEntry

@Composable
fun LibraryScreen(
    onOpenEntry: (LibraryEntry) -> Unit = {},
    onOpenExtensions: () -> Unit = {},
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
            posterScale = tvPosterScale,
            modifier = modifier
        )
        return
    }

    val colors = KestrelTheme.colors
    val navClearance = kestrelNavClearance()
    var searchQuery by remember { mutableStateOf("") }

    val tabItems = when (state.selectedTab) {
        LibraryTab.CONTINUE_WATCHING -> state.continueWatching
        LibraryTab.FAVORITES -> state.favorites
        LibraryTab.HISTORY -> state.history
    }

    val filteredItems = remember(tabItems, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) tabItems
        else tabItems.filter {
            it.title.lowercase().contains(q) ||
                it.providerName.lowercase().contains(q) ||
                (it.lastEpisodeLabel?.lowercase()?.contains(q) == true)
        }
    }

    val tabs = remember {
        listOf(
            LibraryTab.CONTINUE_WATCHING to "Continue",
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
                            text = "${state.continueWatching.size} watching • ${state.favorites.size} saved • ${state.history.size} history",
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
                                Text("Search your library...", color = colors.textMuted, fontSize = 14.sp)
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

            // Translucent Liquid Glass Tabs
            item(key = "library_tabs") {
                CrystalGlassTabRow(
                    tabs = tabs.map { it.second },
                    selectedIndex = tabs.indexOfFirst { it.first == state.selectedTab }.coerceAtLeast(0),
                    onSelect = { idx -> viewModel.selectTab(tabs[idx].first) }
                )
            }

            // Empty State in Crystal Glass Card
            if (filteredItems.isEmpty()) {
                item(key = "library_empty") {
                    val (emptyIcon, emptyTitle, emptySubtitle) = when (state.selectedTab) {
                        LibraryTab.CONTINUE_WATCHING -> Triple(
                            Icons.Outlined.PlayCircle,
                            "Nothing in progress",
                            "Start watching a movie or episode and your resume point appears here."
                        )
                        LibraryTab.FAVORITES -> Triple(
                            Icons.Outlined.Bookmarks,
                            "No favorites saved yet",
                            "Bookmark titles from any details page to build your crystal collection."
                        )
                        LibraryTab.HISTORY -> Triple(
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
                    items = filteredItems,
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
