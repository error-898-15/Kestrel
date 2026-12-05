// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.kestrel.core.designsystem.EmptyStateView
import com.kestrel.core.designsystem.KestrelFadeImage
import com.kestrel.core.designsystem.KestrelImageLoading
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.POSTER_REQUEST_HEIGHT
import com.kestrel.core.designsystem.POSTER_REQUEST_WIDTH
import com.kestrel.core.designsystem.PosterSkeletonRows
import com.kestrel.core.designsystem.WithoutPlatformOverscroll
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberDynamicBackdropColor
import com.kestrel.core.designsystem.rememberKestrelFadeRequest
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.absoluteValue

private val SpotlightPosterShape = RoundedCornerShape(22.dp)
private val CatalogPosterShape = RoundedCornerShape(16.dp)
private val BadgePillShape = RoundedCornerShape(8.dp)

/**
 * 160Hz-optimized Spotlight Simple Home Screen modeled after the reference video:
 * - Clean minimal top bar (Kestrel brand + Search / Notifications / Sources orbs)
 * - Side-scrollable filter pills (`All`, `Movies`, `Series`) directly underneath
 * - Zero anime / streaming-service icon clutter on top of Home
 * - Centered Spotlight poster carousel with smoothly scaled peeking side posters
 * - Crisp `SPOTLIGHT` eyebrow, title, subtitle, `View details` pill button & pagination dots
 * - Zero-jank 160Hz catalog poster rows underneath with background-computed state & no overscroll lag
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
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val navClearance = kestrelNavClearance()
    val listState = rememberLazyListState()
    val scrollGate = remember { ScrollActivityGate() }
    val settledRows = rememberSettledValue(state.rows, scrollGate, listState)

    // PERF: Never compute derived rows synchronously on main thread during composition.
    val derived by produceState(
        initialValue = SpotlightDerivedData(),
        settledRows,
        feedFilter,
        state.selectedProviderId
    ) {
        value = withContext(Dispatchers.Default) {
            val base = when (feedFilter) {
                HomeFeedFilter.MOVIES -> settledRows.mapNotNull { r ->
                    val items = r.items.filter { it.type == MediaType.MOVIE }
                    if (items.isEmpty()) null else r.copy(items = items)
                }
                HomeFeedFilter.SERIES -> settledRows.mapNotNull { r ->
                    val items = r.items.filter { it.type == MediaType.TV_SERIES || it.type == MediaType.ANIME }
                    if (items.isEmpty()) null else r.copy(items = items)
                }
                else -> settledRows
            }
            val heroes = base.asSequence()
                .flatMap { it.items.asSequence() }
                .filter { !it.posterUrl.isNullOrBlank() }
                .distinctBy { "${it.providerId}:${it.id}" }
                .take(7)
                .toList()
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

    // Dynamic ambient color locked while scrolling so vertical flings NEVER pay a 700ms repaint
    val ambientTintState = rememberDynamicBackdropColor(
        imageUrl = activeHero?.posterUrl,
        headers = activeHero?.posterHeaders.orEmpty(),
        enabled = customizeSettings.dynamicBackground && !colors.isLightTheme
    )

    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val centerPosterWidth = (screenWidthDp * 0.56f).coerceIn(196f, 250f).dp
    val sidePadding = ((screenWidthDp.dp - centerPosterWidth) / 2f).coerceAtLeast(36.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .drawBehind {
                val base = colors.canvas
                val wash = if (colors.isLightTheme) {
                    colors.accent.copy(alpha = 0.08f)
                } else {
                    ambientTintState.value.copy(alpha = 0.72f)
                }
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to wash,
                        0.48f to wash.copy(alpha = if (colors.isLightTheme) 0.02f else 0.34f),
                        0.78f to base,
                        1.0f to base
                    )
                )
            }
    ) {
        WithoutPlatformOverscroll {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollGate.connection),
                contentPadding = PaddingValues(bottom = navClearance + 28.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // 1. Simple Top Header + Side-Scrollable Filter Pills (NO anime/service icons on top)
                item(key = "spotlight_top_header", contentType = "spotlight_header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // Brand Mark + App Name
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(colors.accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "K",
                                        color = colors.onAccent,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 15.sp
                                    )
                                }
                                Text(
                                    text = "Kestrel",
                                    color = colors.textPrimary,
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.3).sp
                                )
                            }

                            // Minimal circular header action buttons
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SpotlightHeaderOrb(
                                    icon = Icons.Outlined.Search,
                                    contentDescription = "Search",
                                    onClick = onOpenSearch
                                )
                                SpotlightHeaderOrb(
                                    icon = Icons.Outlined.Notifications,
                                    contentDescription = "Notifications",
                                    onClick = onOpenNotifications
                                )
                                SpotlightHeaderOrb(
                                    icon = Icons.Outlined.VideoLibrary,
                                    contentDescription = "Providers",
                                    onClick = onOpenProviders
                                )
                            }
                        }

                        // Side-scrollable minimal filter pills (All | Movies | Series)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SpotlightFilterChip(
                                label = "All",
                                selected = feedFilter == HomeFeedFilter.ALL,
                                onClick = { onSelectFeedFilter(HomeFeedFilter.ALL) }
                            )
                            SpotlightFilterChip(
                                label = "Movies",
                                selected = feedFilter == HomeFeedFilter.MOVIES,
                                onClick = { onSelectFeedFilter(HomeFeedFilter.MOVIES) }
                            )
                            SpotlightFilterChip(
                                label = "Series",
                                selected = feedFilter == HomeFeedFilter.SERIES,
                                onClick = { onSelectFeedFilter(HomeFeedFilter.SERIES) }
                            )
                        }
                    }
                }

                // 2. Centered Spotlight Carousel with Peeking Left/Right Posters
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
                                pageSpacing = 14.dp,
                                beyondViewportPageCount = 1,
                                modifier = Modifier.fillMaxWidth()
                            ) { page ->
                                val item = heroes[page]
                                val posterReq = rememberKestrelFadeRequest(
                                    url = item.posterUrl,
                                    headers = item.posterHeaders,
                                    width = 420,
                                    height = 630
                                )
                                Box(
                                    modifier = Modifier
                                        .width(centerPosterWidth)
                                        .aspectRatio(2f / 3f)
                                        .graphicsLayer {
                                            val pageOffset = ((pagerState.currentPage - page) +
                                                pagerState.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                                            val scale = lerp(1f, 0.85f, pageOffset)
                                            scaleX = scale
                                            scaleY = scale
                                            alpha = lerp(1f, 0.52f, pageOffset)
                                            translationY = lerp(0f, 14.dp.toPx(), pageOffset)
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

                            Spacer(modifier = Modifier.height(18.dp))

                            val featured = activeHero ?: heroes.first()
                            val mediaKindLabel = when (featured.type) {
                                MediaType.MOVIE -> "Movie"
                                MediaType.TV_SERIES -> "Series"
                                MediaType.ANIME -> "Anime"
                                MediaType.OVA -> "OVA"
                                MediaType.LIVE -> "Live"
                                else -> "Title"
                            }
                            val eyebrowText = if (featured.type == MediaType.TV_SERIES) "NEW EPISODE" else "SPOTLIGHT"

                            Text(
                                text = eyebrowText,
                                color = colors.accent.copy(alpha = 0.92f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.6.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = featured.title,
                                color = colors.textPrimary,
                                fontSize = 23.sp,
                                lineHeight = 27.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = listOfNotNull(
                                    mediaKindLabel,
                                    featured.providerName.takeIf { it.isNotBlank() }
                                ).joinToString(" · "),
                                color = colors.textSecondary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            // Crisp rounded "View details" CTA button
                            Row(
                                modifier = Modifier
                                    .height(46.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent)
                                    .clickable { onOpenMedia(featured) }
                                    .padding(horizontal = 24.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "View details",
                                    color = colors.onAccent,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // Minimal Pagination Dots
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

                // 3. Smooth 160Hz Catalog Poster Rows Underneath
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
                                description = "Try refreshing your active providers or switching filters.",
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
private fun SpotlightFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val bg = when {
        selected && colors.isLightTheme -> colors.textPrimary
        selected -> Color.White
        colors.isLightTheme -> colors.surfaceLow
        else -> Color.White.copy(alpha = 0.12f)
    }
    val textColor = when {
        selected && colors.isLightTheme -> Color.White
        selected -> Color(0xFF101116)
        else -> colors.textPrimary.copy(alpha = 0.88f)
    }
    val border = if (!selected && colors.isLightTheme) colors.borderSubtle else Color.Transparent

    Box(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun SpotlightCatalogRow(
    row: CatalogRow,
    onOpenMedia: (MediaSummary) -> Unit
) {
    val colors = KestrelTheme.colors
    val context = LocalContext.current
    val itemKeys = remember(row.items) { buildUniqueSpotlightKeys(row.items) { it.id } }

    // Background prefetch of next 4 posters off-screen for zero pop-in at 160Hz
    LaunchedEffect(row.items) {
        row.items.drop(3).take(4).forEach { item ->
            KestrelImageLoading.prefetchImage(
                context = context,
                url = item.posterUrl,
                headers = item.posterHeaders,
                width = POSTER_REQUEST_WIDTH,
                height = POSTER_REQUEST_HEIGHT
            )
        }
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
            if (row.providerName.isNotBlank()) {
                Text(
                    text = row.providerName,
                    color = colors.textMuted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(
                items = row.items,
                key = { idx, _ -> itemKeys.getOrElse(idx) { "item_$idx" } },
                contentType = { _, _ -> "spotlight_poster" }
            ) { _, item ->
                SpotlightPosterCard(
                    item = item,
                    onClick = { onOpenMedia(item) }
                )
            }
        }
    }
}

@Composable
private fun SpotlightPosterCard(
    item: MediaSummary,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val request = rememberKestrelFadeRequest(
        url = item.posterUrl,
        headers = item.posterHeaders,
        width = POSTER_REQUEST_WIDTH,
        height = POSTER_REQUEST_HEIGHT
    )
    val badgeLabel = remember(item.type) {
        when (item.type) {
            MediaType.MOVIE -> "Movie"
            MediaType.TV_SERIES -> "Series"
            MediaType.ANIME -> "Anime"
            else -> ""
        }
    }

    Column(
        modifier = Modifier
            .width(124.dp)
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
            if (badgeLabel.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .clip(BadgePillShape)
                        .background(Color.Black.copy(alpha = 0.68f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = badgeLabel,
                        color = Color(0xFFF6D379),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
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
