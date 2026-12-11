// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.manga

import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.posterReveal
import com.kestrel.core.designsystem.KestrelTheme
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.EmptyStateView
import com.kestrel.core.designsystem.GlassSearchField
import com.kestrel.core.designsystem.LocalGlassState
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberGlassState
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.AppDeviceMode
import com.kestrel.domain.model.MangaBrowseMode
import com.kestrel.domain.model.MangaProgressInfo
import com.kestrel.domain.model.MangaSectionRow
import com.kestrel.domain.model.MangaSourceDescriptor
import com.kestrel.domain.model.MangaSummary
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.Locale

private val PlumBgTop: Color @Composable get() = KestrelTheme.colors.canvas
private val PlumBgBottom: Color @Composable get() = KestrelTheme.colors.canvas
private val PlumSurface: Color @Composable get() = KestrelTheme.colors.surfaceLow
private val PlumSurfaceElevated: Color @Composable get() = KestrelTheme.colors.surface
private val LavenderAccent: Color @Composable get() = KestrelTheme.colors.accent
private val LavenderBright: Color @Composable get() = KestrelTheme.colors.textPrimary
private val TextMutedPlum: Color @Composable get() = KestrelTheme.colors.textSecondary

@Composable
fun MangaScreen(
    onOpenMangaSourceSettings: () -> Unit,
    onOpenManga: (MangaSummary) -> Unit,
    appDeviceMode: AppDeviceMode = AppDeviceMode.AUTO,
    tvPosterScale: Float = 1.0f,
    modifier: Modifier = Modifier,
    viewModel: MangaViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (rememberIsTvLayout(appDeviceMode)) {
        TvMangaScreen(
            state = state,
            onSelectSource = viewModel::selectSource,
            onSelectBrowseMode = viewModel::selectBrowseMode,
            onOpenMangaSourceSettings = onOpenMangaSourceSettings,
            onOpenManga = onOpenManga,
            posterScale = tvPosterScale,
            modifier = modifier
        )
        return
    }
    val navClearance = kestrelNavClearance()
    val mangaGlass = rememberGlassState()
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var showProviderSheet by remember { mutableStateOf(false) }

    val sources = remember(state.installedExtensions) {
        state.installedExtensions
            .flatMap { ext ->
                if (ext.sources.isNotEmpty()) {
                    ext.sources.filter { !it.isVideo }
                } else {
                    listOf(MangaSourceDescriptor(ext.id, ext.name, ext.lang))
                }
            }
            .distinctBy { it.id }
    }
    val duplicateSourceNames = remember(sources) { sources.groupingBy { it.name }.eachCount() }


    val isOverviewMode = state.selectedSourceId == null &&
        state.query.isBlank() &&
        state.seeAllTitle == null

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(PlumBgTop, PlumBgBottom)
                )
            )
    ) {
        CompositionLocalProvider(LocalGlassState provides mangaGlass) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // Echo-inspired Editorial Header (Light & Dark Mode safe)
                val themeColors = KestrelTheme.colors
                val activeSourceLabel = sources.firstOrNull { it.id == state.selectedSourceId }?.name
                    ?: if (sources.isNotEmpty()) "All Sources (${sources.size})" else "No Sources"
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Manga",
                                color = themeColors.textPrimary,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(themeColors.surfaceLow)
                                    .border(1.dp, themeColors.borderSubtle, CircleShape)
                                    .clickable { showProviderSheet = true }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (sources.isNotEmpty()) LavenderAccent else themeColors.textMuted)
                                )
                                Text(
                                    text = activeSourceLabel,
                                    color = themeColors.textSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Outlined.KeyboardArrowDown,
                                    contentDescription = "Switch Manga Provider",
                                    tint = themeColors.textMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlumCircleAction(
                                onClick = {
                                    if (searchExpanded && state.query.isNotBlank()) {
                                        viewModel.onQueryChanged("")
                                        viewModel.loadCatalog()
                                    }
                                    searchExpanded = !searchExpanded
                                }
                            ) {
                                Icon(
                                    imageVector = if (searchExpanded) Icons.Outlined.Close else Icons.Outlined.Search,
                                    contentDescription = "Search manga",
                                    tint = if (searchExpanded) LavenderAccent else themeColors.textPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            PlumCircleAction(onClick = { showProviderSheet = true }) {
                                Icon(
                                    imageVector = Icons.Outlined.VideoLibrary,
                                    contentDescription = "Select Manga Provider",
                                    tint = if (state.selectedSourceId != null) LavenderAccent else themeColors.textPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            PlumCircleAction(onClick = viewModel::loadCatalog) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Refresh manga catalog",
                                    tint = themeColors.textPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }

                    // Sleek Echo-style horizontal source & mode chip strip
                    if (sources.isNotEmpty() && state.seeAllTitle == null) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item(key = "manga_chip_all") {
                                val selected = state.selectedSourceId == null
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (selected) LavenderAccent else themeColors.surfaceLow)
                                        .border(
                                            1.dp,
                                            if (selected) LavenderAccent else themeColors.borderSubtle,
                                            CircleShape
                                        )
                                        .clickable { viewModel.selectSource(null) }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = "All",
                                        color = if (selected) themeColors.onAccent else themeColors.textPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                            items(sources, key = { "manga_chip_${it.id}" }) { src ->
                                val selected = state.selectedSourceId == src.id
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (selected) LavenderAccent else themeColors.surfaceLow)
                                        .border(
                                            1.dp,
                                            if (selected) LavenderAccent else themeColors.borderSubtle,
                                            CircleShape
                                        )
                                        .clickable { viewModel.selectSource(src.id) }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = src.name,
                                        color = if (selected) themeColors.onAccent else themeColors.textPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
                AnimatedVisibility(visible = searchExpanded || state.query.isNotBlank()) {
                    GlassSearchField(
                        value = state.query,
                        onValueChange = viewModel::onQueryChanged,
                        placeholder = "Search manga, manhwa, webtoons...",
                        onSearch = viewModel::loadCatalog,
                        onClear = {
                            viewModel.onQueryChanged("")
                            viewModel.loadCatalog()
                        },
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when {
                        state.isLoading -> {
                            CircularProgressIndicator(
                                color = LavenderAccent,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }

                        state.error != null -> {
                            EmptyStateView(
                                icon = Icons.Outlined.ErrorOutline,
                                title = "Source error",
                                description = state.error.orEmpty(),
                                actionLabel = "Retry",
                                onAction = viewModel::loadCatalog
                            )
                        }

                        state.installedExtensions.isEmpty() -> {
                            EmptyStateView(
                                icon = Icons.Outlined.AutoStories,
                                title = "No manga sources installed",
                                description = "Install an Aniyomi manga extension in Settings -> Manga Source to browse and read chapters.",
                                actionLabel = "Open Manga Source",
                                onAction = onOpenMangaSourceSettings
                            )
                        }

                        isOverviewMode -> {
                            if (state.sectionRows.isEmpty() && state.items.isEmpty() && state.libraryEntries.isEmpty()) {
                                EmptyStateView(
                                    icon = Icons.Outlined.AutoStories,
                                    title = "No results from installed sources",
                                    description = "Try refreshing or check your enabled extensions in Settings -> Manga Source.",
                                    actionLabel = "Retry",
                                    onAction = viewModel::loadCatalog
                                )
                            } else {
                                MangaOverviewFeed(
                                    heroItems = state.items.take(6),
                                    libraryEntries = state.libraryEntries,
                                    sectionRows = state.sectionRows,
                                    bottomPadding = navClearance + 22.dp,
                                    onOpenManga = onOpenManga,
                                    onSeeAll = viewModel::openSeeAll,
                                    onRetry = viewModel::loadCatalog
                                )
                            }
                        }

                        else -> {
                            val activeSourceName = sources.firstOrNull { it.id == state.selectedSourceId }?.name
                            Column(modifier = Modifier.fillMaxSize()) {
                                // Grid Header & Popular/Latest Toggle
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        if (state.seeAllTitle != null) {
                                            PlumCircleAction(
                                                size = 32.dp,
                                                onClick = viewModel::closeSeeAll
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                                    contentDescription = "Back to all sections",
                                                    tint = KestrelTheme.colors.textPrimary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = state.seeAllTitle
                                                ?: activeSourceName
                                                ?: if (state.query.isNotBlank()) "Search Results" else "Catalog",
                                            color = KestrelTheme.colors.textPrimary,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (state.query.isBlank() && state.seeAllTitle == null) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            PlumModePill(
                                                label = "Popular",
                                                selected = state.browseMode == MangaBrowseMode.POPULAR,
                                                onClick = { viewModel.selectBrowseMode(MangaBrowseMode.POPULAR) }
                                            )
                                            PlumModePill(
                                                label = "Latest",
                                                selected = state.browseMode == MangaBrowseMode.LATEST,
                                                onClick = { viewModel.selectBrowseMode(MangaBrowseMode.LATEST) }
                                            )
                                        }
                                    }
                                }

                                if (state.items.isEmpty()) {
                                    EmptyStateView(
                                        icon = Icons.Outlined.AutoStories,
                                        title = "No results from this source",
                                        description = "Try another search query, switch provider, or toggle Popular / Latest.",
                                        actionLabel = "Retry",
                                        onAction = viewModel::loadCatalog
                                    )
                                } else {
                                    MangaPaginatedGrid(
                                        items = state.items,
                                        hasNextPage = state.hasNextPage,
                                        isLoadingMore = state.isLoadingMore,
                                        bottomPadding = navClearance + 22.dp,
                                        onLoadMore = viewModel::loadNextPage,
                                        onOpenManga = onOpenManga
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (showProviderSheet) {
            MangaProviderSelectorSheet(
                sources = sources,
                duplicateSourceNames = duplicateSourceNames,
                selectedSourceId = state.selectedSourceId,
                onSelectSource = { id ->
                    viewModel.selectSource(id)
                    showProviderSheet = false
                },
                onManageSources = {
                    showProviderSheet = false
                    onOpenMangaSourceSettings()
                },
                onDismiss = { showProviderSheet = false }
            )
        }
    }
}

@Composable
private fun MangaOverviewFeed(
    heroItems: List<MangaSummary>,
    libraryEntries: List<MangaProgressInfo>,
    sectionRows: List<MangaSectionRow>,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onOpenManga: (MangaSummary) -> Unit,
    onSeeAll: (MangaSectionRow) -> Unit,
    onRetry: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 2.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        flingBehavior = rememberKestrelFling()
    ) {
        if (heroItems.isNotEmpty()) {
            item(key = "hero_carousel") {
                MangaHeroCarousel(
                    items = heroItems,
                    onOpenManga = onOpenManga
                )
            }
        }

        if (libraryEntries.isNotEmpty()) {
            item(key = "continue_reading") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MangaSectionTitleRow(
                        title = "Continue Reading",
                        subtitle = "${libraryEntries.size} in library",
                        onSeeAll = null
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(libraryEntries, key = { it.mangaId }) { entry ->
                            ContinueReadingCard(
                                entry = entry,
                                onClick = {
                                    onOpenManga(
                                        MangaSummary(
                                            id = entry.mangaId,
                                            extensionId = entry.extensionId,
                                            sourceId = entry.sourceId,
                                            sourceName = entry.sourceName,
                                            title = entry.title,
                                            url = entry.url,
                                            coverUrl = entry.coverUrl
                                        )
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        if (sectionRows.isEmpty() && heroItems.isEmpty()) {
            item(key = "catalog_empty_retry") {
                EmptyStateView(
                    icon = Icons.Outlined.AutoStories,
                    title = "No catalog rows loaded",
                    description = "Tap Retry to reload your installed manga sources.",
                    actionLabel = "Retry",
                    onAction = onRetry
                )
            }
        }

        items(sectionRows, key = { it.id }) { row ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MangaSectionTitleRow(
                    title = row.title,
                    subtitle = if (row.sourceId != null) row.sourceName else null,
                    onSeeAll = { onSeeAll(row) }
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(row.items.distinctBy { it.id }, key = { "${row.id}_${it.id}" }) { manga ->
                        MangaPosterTile(
                            manga = manga,
                            modifier = Modifier.width(114.dp),
                            onClick = { onOpenManga(manga) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaHeroCarousel(
    items: List<MangaSummary>,
    onOpenManga: (MangaSummary) -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { items.size })
    val fastFling = PagerDefaults.flingBehavior(
        state = pagerState,
        pagerSnapDistance = PagerSnapDistance.atMost(2),
        snapPositionalThreshold = 0.22f,
        snapAnimationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        )
    )
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 18.dp),
            pageSpacing = 12.dp,
            flingBehavior = fastFling,
            modifier = Modifier.fillMaxWidth()
        ) { pageIdx ->
            val manga = items[pageIdx]
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(228.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(PlumSurface)
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(22.dp))
                    .clickable { onOpenManga(manga) }
            ) {
                MangaCoverImage(
                    url = manga.coverUrl,
                    headers = manga.coverHeaders,
                    contentDescription = manga.title,
                    width = 720,
                    height = 480,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    KestrelTheme.colors.canvas.copy(alpha = 0.22f),
                                    KestrelTheme.colors.canvas.copy(alpha = 0.56f),
                                    KestrelTheme.colors.canvas.copy(alpha = 0.96f)
                                )
                            )
                        )
                )
                // Top-right rating/source pill + open arrow
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(KestrelTheme.colors.surfaceLow.copy(alpha = 0.78f))
                            .border(1.dp, LavenderAccent.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (manga.rating != null) {
                                Icon(
                                    imageVector = Icons.Outlined.Star,
                                    contentDescription = null,
                                    tint = Color(0xFFF5C518),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = String.format(Locale.US, "%.1f", manga.rating),
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            } else {
                                Text(
                                    text = manga.sourceName,
                                    color = LavenderBright,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(KestrelTheme.colors.surfaceLow.copy(alpha = 0.78f))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NorthEast,
                            contentDescription = "Open",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                // Bottom title & description
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = manga.title,
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = manga.description?.takeIf { it.isNotBlank() }
                        ?: listOfNotNull(manga.author?.takeIf { it.isNotBlank() }, manga.sourceName).joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            color = TextMutedPlum,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (items.size > 1) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(items.size) { index ->
                    val selected = pagerState.currentPage == index
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(if (selected) 20.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (selected) LavenderAccent else KestrelTheme.colors.borderStrong)
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueReadingCard(
    entry: MangaProgressInfo,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(126.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(PlumSurface)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(PlumSurfaceElevated)
        ) {
            MangaCoverImage(
                url = entry.coverUrl,
                headers = emptyMap(),
                contentDescription = entry.title,
                width = 260,
                height = 390,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(KestrelTheme.colors.surfaceLow.copy(alpha = 0.85f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = entry.sourceName,
                    color = LavenderBright,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
        Text(
            text = entry.title,
            color = KestrelTheme.colors.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = entry.lastChapterName ?: "Continue reading",
            color = TextMutedPlum,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val progress = if (entry.totalPages > 0) {
            ((entry.lastPageRead + 1).toFloat() / entry.totalPages.toFloat()).coerceIn(0f, 1f)
        } else {
            0.25f
        }
        LinearProgressIndicator(
            progress = { progress },
            color = LavenderAccent,
            trackColor = KestrelTheme.colors.surfaceHigh,
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(CircleShape)
        )
    }
}

@Composable
private fun MangaPaginatedGrid(
    items: List<MangaSummary>,
    hasNextPage: Boolean,
    isLoadingMore: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onLoadMore: () -> Unit,
    onOpenManga: (MangaSummary) -> Unit
) {
    val gridState = rememberLazyGridState()
    val distinctItems = remember(items) { items.distinctBy { it.id } }

    LaunchedEffect(gridState, distinctItems.size, hasNextPage, isLoadingMore) {
        snapshotFlow {
            val info = gridState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible to info.totalItemsCount
        }
            .distinctUntilChanged()
            .collect { (lastVisible, total) ->
                if (total > 0 && lastVisible >= total - 6 && hasNextPage && !isLoadingMore) {
                    onLoadMore()
                }
            }
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(3),
        flingBehavior = rememberKestrelFling(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 6.dp,
            bottom = bottomPadding
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(distinctItems, key = { it.id }) { manga ->
            MangaPosterTile(
                manga = manga,
                modifier = Modifier.fillMaxWidth(),
                onClick = { onOpenManga(manga) }
            )
        }

        if (isLoadingMore || (!hasNextPage && distinctItems.isNotEmpty())) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "grid_footer") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isLoadingMore) {
                        CircularProgressIndicator(
                            color = LavenderAccent,
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Text(
                            text = "That's everything",
                            color = TextMutedPlum,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaPosterTile(
    manga: MangaSummary,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .posterReveal()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(14.dp))
                .background(PlumSurface)
                .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(14.dp))
        ) {
            MangaCoverImage(
                url = manga.coverUrl,
                headers = manga.coverHeaders,
                contentDescription = manga.title,
                width = 300,
                height = 450,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, KestrelTheme.colors.canvas.copy(alpha = 0.65f)),
                            startY = 160f
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(KestrelTheme.colors.surfaceLow.copy(alpha = 0.86f))
                    .border(1.dp, LavenderAccent.copy(alpha = 0.28f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = manga.sourceName.uppercase(Locale.US),
                    color = LavenderBright,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = manga.title,
            color = KestrelTheme.colors.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 15.sp
        )
        manga.author?.takeIf { it.isNotBlank() }?.let { author ->
            Text(
                text = author,
                color = TextMutedPlum,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MangaSectionTitleRow(
    title: String,
    subtitle: String?,
    onSeeAll: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = KestrelTheme.colors.textPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = TextMutedPlum,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (onSeeAll != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onSeeAll)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "See All",
                    color = LavenderAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = "See all",
                    tint = LavenderAccent,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun PlumCircleAction(
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 38.dp,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(PlumSurfaceElevated)
            .border(1.dp, KestrelTheme.colors.borderSubtle, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun PlumFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) LavenderAccent.copy(alpha = 0.24f) else PlumSurface)
            .border(
                width = 1.dp,
                color = if (selected) LavenderAccent else KestrelTheme.colors.borderSubtle,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text = text,
            color = if (selected) LavenderBright else TextMutedPlum,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun PlumModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) LavenderAccent else PlumSurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (selected) KestrelTheme.colors.onAccent else TextMutedPlum,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun MangaCoverImage(
    url: String?,
    headers: Map<String, String>,
    contentDescription: String,
    width: Int,
    height: Int,
    modifier: Modifier = Modifier
) {
    val request = rememberKestrelImageRequest(url, headers, width, height)
    if (request != null) {
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(PlumSurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.AutoStories,
                contentDescription = null,
                tint = TextMutedPlum.copy(alpha = 0.5f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}


@Composable
private fun MangaProviderSelectorSheet(
    sources: List<MangaSourceDescriptor>,
    duplicateSourceNames: Map<String, Int>,
    selectedSourceId: String?,
    onSelectSource: (String?) -> Unit,
    onManageSources: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KestrelTheme.colors
    var filterQuery by remember { mutableStateOf("") }
    val filteredSources = remember(sources, filterQuery) {
        val q = filterQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) sources
        else sources.filter {
            it.name.lowercase(Locale.US).contains(q) || it.lang.lowercase(Locale.US).contains(q)
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(colors.surface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(22.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Manga Providers",
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${sources.size} installed source${if (sources.size == 1) "" else "s"}",
                        color = colors.textSecondary,
                        fontSize = 12.sp
                    )
                }
                PlumCircleAction(size = 34.dp, onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (sources.size > 5) {
                GlassSearchField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    placeholder = "Filter manga providers...",
                    onSearch = {},
                    onClear = { filterQuery = "" }
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item(key = "manga_src_all") {
                    val isSelected = selectedSourceId == null
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) colors.accent.copy(alpha = 0.16f)
                                else colors.surfaceLow
                            )
                            .border(
                                1.dp,
                                if (isSelected) colors.accent.copy(alpha = 0.55f) else colors.borderSubtle,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectSource(null) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "All Sources",
                            color = colors.textPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                items(filteredSources, key = { it.id }) { src ->
                    val isSelected = selectedSourceId == src.id
                    val label = if ((duplicateSourceNames[src.name] ?: 0) > 1) {
                        "${src.name} (${src.lang.uppercase(Locale.US)})"
                    } else {
                        src.name
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) colors.accent.copy(alpha = 0.16f)
                                else colors.surfaceLow
                            )
                            .border(
                                1.dp,
                                if (isSelected) colors.accent.copy(alpha = 0.55f) else colors.borderSubtle,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectSource(src.id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = label,
                                color = colors.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (src.lang.isNotBlank()) {
                                Text(
                                    text = src.lang.uppercase(Locale.US),
                                    color = colors.textMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.accent.copy(alpha = 0.14f))
                    .border(1.dp, colors.accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onManageSources)
                    .padding(vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Manage Manga Sources",
                    color = colors.accent,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
