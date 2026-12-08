// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kestrel.core.designsystem.EmptyStateView
import com.kestrel.core.designsystem.KestrelFadeImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.POSTER_REQUEST_HEIGHT
import com.kestrel.core.designsystem.POSTER_REQUEST_WIDTH
import com.kestrel.core.designsystem.PosterSkeletonRows
import com.kestrel.core.designsystem.WithoutPlatformOverscroll
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.posterReveal
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.rememberDynamicBackdropColor
import com.kestrel.core.designsystem.rememberKestrelFadeRequest
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.absoluteValue

private val SpotlightPosterShape = RoundedCornerShape(24.dp)
private val CatalogPosterShape = RoundedCornerShape(16.dp)
private val BadgePillShape = RoundedCornerShape(8.dp)

/**
 * High-refresh-rate Spotlight Home Screen:
 * - Ultra-clean minimal top header with ONLY Search and Provider selector buttons
 * - Large centered hero poster carousel with peeking left/right neighbor posters and fast snap physics
 * - Zero text/button clutter below the hero poster (tap poster directly to open details)
 * - Smooth zero-jank catalog rows with cached ambient wash & no scroll-time prefetch storms
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SpotlightHomeScreen(
    state: HomeUiState,
    feedFilter: HomeFeedFilter,
    customizeSettings: AppCustomizeSettings,
    onSelectFeedFilter: (HomeFeedFilter) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenProviders: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    onRefresh: () -> Unit,
    continueWatching: List<LibraryEntry> = emptyList(),
    activeProfileName: String = "Guest",
    onResumeMedia: ((MediaSummary) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val navClearance = kestrelNavClearance()
    val listState = rememberLazyListState()
    val scrollGate = remember { ScrollActivityGate() }
    val settledRows = rememberSettledValue(state.rows, scrollGate, listState)

    var derived by remember { mutableStateOf(SpotlightDerivedData()) }
    LaunchedEffect(settledRows, feedFilter) {
        derived = withContext(Dispatchers.Default) {
            val base = when (feedFilter) {
                HomeFeedFilter.ALL -> settledRows
                HomeFeedFilter.MOVIES -> settledRows.mapNotNull { row ->
                    val filtered = row.items.filter { it.type == MediaType.MOVIE }
                    if (filtered.isEmpty()) null else row.copy(items = filtered)
                }
                HomeFeedFilter.SERIES -> settledRows.mapNotNull { row ->
                    val filtered = row.items.filter {
                        it.type == MediaType.TV_SERIES ||
                            it.type == MediaType.ANIME ||
                            it.type == MediaType.OVA
                    }
                    if (filtered.isEmpty()) null else row.copy(items = filtered)
                }
                HomeFeedFilter.ANIME -> settledRows.mapNotNull { row ->
                    val filtered = row.items.filter {
                        it.type == MediaType.ANIME || it.type == MediaType.OVA
                    }
                    if (filtered.isEmpty()) null else row.copy(items = filtered)
                }
            }
            val heroes = buildList {
                val seen = HashSet<String>()
                fun addIfFresh(item: MediaSummary) {
                    if (size >= 8) return
                    val norm = item.title.lowercase(Locale.US).trim()
                    if (norm.isNotBlank() && !item.posterUrl.isNullOrBlank() && seen.add(norm)) {
                        add(item)
                    }
                }
                base.forEach { row -> row.items.take(4).forEach(::addIfFresh) }
            }
            val keys = buildUniqueSpotlightKeys(base) { "${it.providerId}:${it.title}" }
            SpotlightDerivedData(rows = base, rowKeys = keys, heroes = heroes)
        }
    }

    val heroes = derived.heroes
    val rows = derived.rows
    val rowKeys = derived.rowKeys
    val pagerState = rememberPagerState(pageCount = { heroes.size })
    val activeHero by remember(pagerState, heroes) {
        derivedStateOf { heroes.getOrNull(pagerState.currentPage) }
    }

    val ambientTintState = rememberDynamicBackdropColor(
        imageUrl = activeHero?.posterUrl,
        headers = activeHero?.posterHeaders.orEmpty(),
        enabled = customizeSettings.dynamicBackground && !colors.isLightTheme
    )

    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    // Larger centered hero poster while cleanly revealing a small peek of both left & right posters
    val centerPosterWidth = (screenWidthDp * 0.72f).coerceIn(255f, 325f).dp
    val sidePadding = ((screenWidthDp.dp - centerPosterWidth) / 2f).coerceAtLeast(22.dp)

    val fastHeroFling = PagerDefaults.flingBehavior(
        state = pagerState,
        pagerSnapDistance = PagerSnapDistance.atMost(2),
        snapPositionalThreshold = 0.22f,
        snapAnimationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        )
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        // Dedicated sibling backdrop layer with cached gradient brush so LazyColumn never invalidates
        val backdropWash = if (colors.isLightTheme) {
            colors.accent.copy(alpha = 0.08f)
        } else {
            ambientTintState.value.copy(alpha = 0.68f)
        }
        val canvasBase = colors.canvas
        val lightTheme = colors.isLightTheme
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val brush = Brush.verticalGradient(
                        0.0f to backdropWash,
                        0.45f to backdropWash.copy(alpha = if (lightTheme) 0.02f else 0.30f),
                        0.76f to canvasBase,
                        1.0f to canvasBase
                    )
                    onDrawBehind { drawRect(brush = brush) }
                }
        )

        WithoutPlatformOverscroll {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollGate.connection),
                contentPadding = PaddingValues(bottom = navClearance + 26.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                flingBehavior = rememberKestrelFling()
            ) {
                // 1. Clean Top Header: Kizaku brand name + Search + Provider Select dropdown bar ONLY
                item(key = "spotlight_top_header", contentType = "spotlight_header") {
                    val activeProviderName = state.providers.firstOrNull {
                        it.providerId == state.selectedProviderId
                    }?.name?.takeIf { it.isNotBlank() } ?: "Providers"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(start = 18.dp, end = 18.dp, top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = customizeSettings.studio.customBrandTitle.ifBlank { "Kizaku" },
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (colors.isLightTheme) colors.textPrimary else Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SpotlightHeaderOrb(
                                icon = Icons.Outlined.Search,
                                contentDescription = "Search",
                                onClick = onOpenSearch
                            )
                            Row(
                                modifier = Modifier
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (colors.isLightTheme) colors.surfaceHigh.copy(alpha = 0.92f)
                                        else Color.White.copy(alpha = 0.12f)
                                    )
                                    .border(
                                        0.9.dp,
                                        if (colors.isLightTheme) colors.borderSubtle else Color.White.copy(alpha = 0.22f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable(onClick = onOpenProviders)
                                    .padding(horizontal = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.VideoLibrary,
                                    contentDescription = "Select Provider",
                                    tint = if (colors.isLightTheme) colors.textPrimary else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = activeProviderName,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (colors.isLightTheme) colors.textPrimary else Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 120.dp)
                                )
                                Icon(
                                    imageVector = Icons.Outlined.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = if (colors.isLightTheme) colors.textSecondary else Color.White.copy(alpha = 0.80f),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                // 2. Large Centered Hero Poster Carousel with Side Peeking Neighbors (No text/button clutter)
                if (heroes.isNotEmpty()) {
                    item(key = "spotlight_carousel", contentType = "spotlight_carousel") {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            HorizontalPager(
                                state = pagerState,
                                pageSize = PageSize.Fixed(centerPosterWidth),
                                contentPadding = PaddingValues(horizontal = sidePadding),
                                pageSpacing = 12.dp,
                                beyondViewportPageCount = 1,
                                flingBehavior = fastHeroFling,
                                modifier = Modifier.fillMaxWidth()
                            ) { page ->
                                val item = heroes[page]
                                val posterReq = rememberKestrelFadeRequest(
                                    url = item.posterUrl,
                                    headers = item.posterHeaders,
                                    width = 540,
                                    height = 810
                                )
                                Box(
                                    modifier = Modifier
                                        .width(centerPosterWidth)
                                        .aspectRatio(2f / 3f)
                                        .graphicsLayer {
                                            val pageOffset = ((pagerState.currentPage - page) +
                                                pagerState.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                                            val scale = lerp(1f, 0.88f, pageOffset)
                                            scaleX = scale
                                            scaleY = scale
                                            alpha = lerp(1f, 0.58f, pageOffset)
                                            translationY = lerp(0f, 10.dp.toPx(), pageOffset)
                                        }
                                        .clip(SpotlightPosterShape)
                                        .background(colors.surfaceLow)
                                        .border(
                                            width = 1.dp,
                                            color = if (colors.isLightTheme) colors.borderSubtle
                                            else Color.White.copy(alpha = 0.14f),
                                            shape = SpotlightPosterShape
                                        )
                                        .clickable { onOpenMedia(item) }
                                ) {
                                    KestrelFadeImage(
                                        model = posterReq,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // Compact Pagination Dots
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                repeat(heroes.size) { index ->
                                    val selected = index == pagerState.currentPage
                                    Box(
                                        modifier = Modifier
                                            .height(6.dp)
                                            .width(if (selected) 20.dp else 6.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (selected) colors.accent
                                                else colors.textMuted.copy(alpha = 0.45f)
                                            )
                                    )
                                }
                            }
                        }
                    }
                }

                // 2b. Big "Continue watching" row (tap -> choose server -> resumes where it stopped)
                if (continueWatching.isNotEmpty()) {
                    item(key = "spotlight_continue_watching", contentType = "spotlight_continue_watching") {
                        HomeContinueWatchingRow(
                            title = "Continue watching for $activeProfileName",
                            entries = continueWatching,
                            onResume = onResumeMedia ?: onOpenMedia
                        )
                    }
                }

                // 3. Smooth Zero-Jank Catalog Poster Rows Underneath
                if (state.providers.isEmpty() && !state.isLoading) {
                    item(key = "spotlight_no_providers") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                        ) {
                            EmptyStateView(
                                icon = Icons.Outlined.Tune,
                                title = "No active providers",
                                description = "Install providers from Settings to populate your Spotlight catalog.",
                                actionLabel = "Open Repositories",
                                onAction = onOpenExtensions
                            )
                        }
                    }
                } else if (state.isLoading && rows.isEmpty()) {
                    item(key = "spotlight_skeleton") {
                        PosterSkeletonRows(rowCount = 3)
                    }
                } else if (rows.isEmpty()) {
                    item(key = "spotlight_empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                        ) {
                            EmptyStateView(
                                icon = Icons.Outlined.Explore,
                                title = "No titles available",
                                description = "Try refreshing your active providers.",
                                actionLabel = "Refresh",
                                onAction = onRefresh
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = rows,
                        key = { idx, _ -> rowKeys.getOrElse(idx) { "srow_$idx" } },
                        contentType = { _, _ -> "spotlight_catalog_row" }
                    ) { _, row ->
                        SpotlightCatalogRow(
                            row = row,
                            onOpenMedia = onOpenMedia
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotlightHeaderOrb(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val bg = if (colors.isLightTheme) colors.surfaceLow else Color.White.copy(alpha = 0.10f)
    val border = if (colors.isLightTheme) colors.borderSubtle else Color.White.copy(alpha = 0.14f)
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = colors.textPrimary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SpotlightCatalogRow(
    row: CatalogRow,
    onOpenMedia: (MediaSummary) -> Unit
) {
    val colors = KestrelTheme.colors
    val itemKeys = remember(row.items) { buildUniqueSpotlightKeys(row.items) { it.id } }
    var showAll by remember { mutableStateOf(false) }
    val rowState = rememberLazyListState()

    if (showAll) {
        SpotlightShowAllDialog(
            row = row,
            onDismiss = { showAll = false },
            onOpenMedia = onOpenMedia
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = row.title,
                color = colors.textPrimary,
                fontSize = 17.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "Show all",
                color = colors.accent,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showAll = true }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        LazyRow(
            state = rowState,
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            flingBehavior = rememberKestrelFling()
        ) {
            itemsIndexed(
                items = row.items,
                key = { idx, _ -> itemKeys.getOrElse(idx) { "item_$idx" } },
                contentType = { _, _ -> "spotlight_poster" }
            ) { idx, item ->
                SpotlightPosterCard(
                    item = item,
                    onClick = { onOpenMedia(item) },
                    revealIndex = idx,
                    rowState = rowState
                )
            }
        }
    }
}

@Composable
private fun SpotlightPosterCard(
    item: MediaSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(146.dp),
    revealIndex: Int = 0,
    rowState: LazyListState? = null
) {
    val colors = KestrelTheme.colors
    val request = rememberKestrelFadeRequest(
        url = item.posterUrl,
        headers = item.posterHeaders,
        width = POSTER_REQUEST_WIDTH,
        height = POSTER_REQUEST_HEIGHT
    )
    val ratingText = remember(item.rating) {
        item.rating?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }
    }

    Column(
        modifier = modifier
            .posterReveal(index = revealIndex, listState = rowState)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(CatalogPosterShape)
                .background(colors.surfaceLow)
                .border(
                    width = 0.8.dp,
                    color = colors.borderSubtle,
                    shape = CatalogPosterShape
                )
        ) {
            KestrelFadeImage(
                model = request,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (ratingText != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .clip(BadgePillShape)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = Color(0xFFF5C518),
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = ratingText,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
        Text(
            text = item.title,
            color = colors.textPrimary,
            fontSize = 12.5.sp,
            lineHeight = 15.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Full-screen grid with every title of one catalog row ("Show all"). */
@Composable
private fun SpotlightShowAllDialog(
    row: CatalogRow,
    onDismiss: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit
) {
    val colors = KestrelTheme.colors
    val keys = remember(row.items) { buildUniqueSpotlightKeys(row.items) { it.id } }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = row.title,
                    color = colors.textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 146.dp),
                modifier = Modifier.fillMaxSize(),
                flingBehavior = rememberKestrelFling(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(
                    count = row.items.size,
                    key = { idx -> keys.getOrElse(idx) { "all_$idx" } }
                ) { idx ->
                    val item = row.items[idx]
                    SpotlightPosterCard(
                        item = item,
                        onClick = {
                            onDismiss()
                            onOpenMedia(item)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        revealIndex = idx
                    )
                }
            }
        }
    }
}

@androidx.compose.runtime.Immutable
private data class SpotlightDerivedData(
    val rows: List<CatalogRow> = emptyList(),
    val rowKeys: List<String> = emptyList(),
    val heroes: List<MediaSummary> = emptyList()
)

private fun <T> buildUniqueSpotlightKeys(items: List<T>, base: (T) -> String): List<String> {
    val seen = HashMap<String, Int>(items.size * 2)
    return items.map { item ->
        val b = base(item)
        val n = seen[b] ?: 0
        seen[b] = n + 1
        if (n == 0) b else "$b#$n"
    }
}
