// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.rememberDynamicBackdropColor
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.model.TvCardStyle
import com.kestrel.domain.model.TvUiLayout
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * One streaming service of the TV "Network & Streaming" row.
 *
 * [logoRes] is the service logo artwork (a 16:9 picture with the service's own colours); it is the
 * card of the row and the big banner that appears while the card is focused.
 * [filter] is the catalog the service opens. Crunchyroll uses the anime catalog
 * ([StreamingServiceFilter.ANIME]); the old separate "Anime" service is gone from the TV layout.
 */
private data class TvServiceBrand(
    val filter: StreamingServiceFilter,
    val title: String,
    val hint: String,
    val logoRes: Int,
    val bgStart: Color,
    val bgEnd: Color
)

private val TvServiceBrands = listOf(
    TvServiceBrand(
        StreamingServiceFilter.NETFLIX, "Netflix", "movies & series",
        R.drawable.tv_service_netflix, Color(0xFF140404), Color(0xFFB91C1C)
    ),
    TvServiceBrand(
        StreamingServiceFilter.PRIME_VIDEO, "Prime Video", "movies & series",
        R.drawable.tv_service_prime_video, Color(0xFF2B6FD6), Color(0xFF4995F5)
    ),
    TvServiceBrand(
        StreamingServiceFilter.APPLE_TV, "Apple TV+", "movies & series",
        R.drawable.tv_service_apple_tv, Color(0xFF000000), Color(0xFF2D3342)
    ),
    TvServiceBrand(
        StreamingServiceFilter.DISNEY_PLUS, "Disney+", "movies & series",
        R.drawable.tv_service_disney_plus, Color(0xFF061340), Color(0xFF113267)
    ),
    TvServiceBrand(
        StreamingServiceFilter.MAX, "HBO Max", "movies & series",
        R.drawable.tv_service_hbo_max, Color(0xFF41127A), Color(0xFF4E167B)
    ),
    TvServiceBrand(
        StreamingServiceFilter.ANIME, "Crunchyroll", "anime",
        R.drawable.tv_service_crunchyroll, Color(0xFFB84C00), Color(0xFFFF6D00)
    )
)

/** Name shown on the TV layout: Crunchyroll for the anime catalog, the service name otherwise. */
private fun StreamingServiceFilter.tvTitle(): String =
    TvServiceBrands.firstOrNull { it.filter == this }?.title ?: label

/** True for the services that are served by the endless TMDB feed (everything but All / Crunchyroll). */
private fun StreamingServiceFilter.usesFeed(): Boolean =
    this != StreamingServiceFilter.ALL && this != StreamingServiceFilter.ANIME

@Composable
fun TvHomeScreen(
    state: HomeUiState,
    customizeSettings: AppCustomizeSettings,
    continueWatching: List<LibraryEntry>,
    watchlist: List<LibraryEntry>,
    onOpenExtensions: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    onSelectService: (StreamingServiceFilter) -> Unit,
    onSelectProvider: (String?) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onLoadMoreService: (StreamingServiceFilter) -> Unit = {},
    homeViewModel: HomeViewModel = hiltViewModel()
) {
    val colors = KestrelTheme.colors
    // ALL = the home page; any other value = the separate page of that streaming service.
    var selectedService by remember { mutableStateOf(StreamingServiceFilter.ALL) }
    var lastOpenedService by remember { mutableStateOf<StreamingServiceFilter?>(null) }
    var activeFilter by remember { mutableStateOf(HomeFeedFilter.ALL) }

    // Kept here (not inside the layouts) so the home page keeps its scroll position and the
    // service card that was opened gets the focus back when the service page is closed.
    val homeListState = rememberLazyListState()
    val brandFocusRequesters = remember {
        TvServiceBrands.associate { brand -> brand.filter to FocusRequester() }
    }

    val serviceLoading = selectedService in state.loadingServices

    val openService: (StreamingServiceFilter) -> Unit = { svc ->
        lastOpenedService = svc
        selectedService = svc
        onSelectService(svc)
    }

    val filteredRows = remember(state.rows, activeFilter) {
        val base = state.rows
        when (activeFilter) {
            HomeFeedFilter.ALL -> base
            HomeFeedFilter.MOVIES -> base.mapNotNull { r ->
                val items = r.items.filter { it.type == MediaType.MOVIE }
                if (items.isEmpty()) null else r.copy(items = items)
            }
            HomeFeedFilter.SERIES -> base.mapNotNull { r ->
                val items = r.items.filter { it.type == MediaType.TV_SERIES || it.type == MediaType.OVA }
                if (items.isEmpty()) null else r.copy(items = items)
            }
            HomeFeedFilter.ANIME -> base.mapNotNull { r ->
                val items = r.items.filter { it.type == MediaType.ANIME }
                if (items.isEmpty()) null else r.copy(items = items)
            }
        }
    }

    val defaultContinueEntry = remember(continueWatching, customizeSettings.tvShowWatchlistOnHome) {
        if (customizeSettings.tvShowWatchlistOnHome) continueWatching.firstOrNull() else null
    }
    val defaultHeroItem = remember(filteredRows, defaultContinueEntry) {
        defaultContinueEntry?.toMediaSummary() ?: filteredRows.firstOrNull()?.items?.firstOrNull()
    }
    var focusedMedia by remember(defaultHeroItem?.id) { mutableStateOf(defaultHeroItem) }
    var focusedRemainingMs by remember(defaultContinueEntry?.mediaId) {
        mutableStateOf(defaultContinueEntry?.remainingPlaybackMs())
    }
    var focusedServiceBrand by remember { mutableStateOf<TvServiceBrand?>(null) }

    val activeHeroMedia = focusedMedia ?: defaultHeroItem
    val activeHeroDetails = activeHeroMedia?.let { state.heroDetails[heroKey(it)] }

    LaunchedEffect(activeHeroMedia?.providerId, activeHeroMedia?.id, selectedService, focusedServiceBrand) {
        if (selectedService == StreamingServiceFilter.ALL && focusedServiceBrand == null && activeHeroMedia != null) {
            if (!state.heroDetails.containsKey(heroKey(activeHeroMedia))) {
                delay(110L)
            }
            homeViewModel.requestHeroDetails(activeHeroMedia)
        }
    }

    val heroBackdrop = activeHeroDetails?.backdropUrl ?: activeHeroMedia?.posterUrl
    val dynamicAccent by rememberDynamicBackdropColor(
        imageUrl = heroBackdrop,
        headers = activeHeroDetails?.posterHeaders ?: activeHeroMedia?.posterHeaders.orEmpty(),
        enabled = customizeSettings.dynamicBackground
    )

    val pureBlack = customizeSettings.tvPureBlackSurfaces
    val rootBg = if (pureBlack) Color.Black else colors.canvas

    // Back on a service page returns to the home page.
    BackHandler(enabled = selectedService != StreamingServiceFilter.ALL) {
        selectedService = StreamingServiceFilter.ALL
    }

    // Home page is back: put the focus on the service card that was opened.
    LaunchedEffect(selectedService) {
        val target = lastOpenedService
        if (selectedService == StreamingServiceFilter.ALL && target != null) {
            delay(150L)
            try {
                brandFocusRequesters[target]?.requestFocus()
            } catch (e: Exception) {
                // The card is not on screen (other layout / scrolled away): nothing to focus.
            }
            lastOpenedService = null
        }
    }

    if (state.providers.isEmpty() && !state.isLoading) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(rootBg),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Extension,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = "No Streaming Providers Installed",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                Text(
                    text = "Open Settings → Addons or Plugins to install catalogs and scrapers.",
                    fontSize = 14.sp,
                    color = colors.textSecondary
                )
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.06f,
                            focusedBorderColor = Color.White,
                            focusedBackground = colors.accent,
                            unfocusedBackground = colors.accent,
                            onClick = onOpenExtensions
                        )
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "Open Settings",
                        color = colors.onAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        return
    }

    if (selectedService != StreamingServiceFilter.ALL) {
        TvServicePage(
            service = selectedService,
            state = state,
            cardStyle = customizeSettings.tvCardStyle,
            posterScale = customizeSettings.tvPosterScale,
            tvHeaderScale = customizeSettings.tvHeaderScale,
            dynamicBackground = customizeSettings.dynamicBackground,
            rootBg = rootBg,
            onRequestHeroDetails = homeViewModel::requestHeroDetails,
            onLoadMore = { onLoadMoreService(selectedService) },
            onRetry = { onSelectService(selectedService) },
            onOpenMedia = onOpenMedia,
            modifier = modifier
        )
        return
    }

    when (customizeSettings.tvUiLayout) {
        TvUiLayout.GRID_DISCOVERY -> {
            TvHomeGridDiscoveryLayout(
                state = state,
                posterScale = customizeSettings.tvPosterScale,
                rows = filteredRows,
                activeFilter = activeFilter,
                selectedService = selectedService,
                serviceLoading = serviceLoading,
                dynamicAccent = dynamicAccent,
                rootBg = rootBg,
                onLoadMore = { if (selectedService.usesFeed()) onLoadMoreService(selectedService) },
                onSelectFilter = { activeFilter = it },
                onSelectService = { svc -> openService(svc) },
                onSelectProvider = onSelectProvider,
                onOpenMedia = onOpenMedia,
                onRefresh = onRefresh,
                modifier = modifier
            )
        }

        TvUiLayout.CLASSIC_TOP_BAR -> {
            TvHomeClassicBillboardLayout(
                state = state,
                customizeSettings = customizeSettings,
                rows = filteredRows,
                continueWatching = continueWatching,
                watchlist = watchlist,
                focusedMedia = activeHeroMedia,
                focusedDetails = activeHeroDetails,
                focusedRemainingMs = focusedRemainingMs,
                dynamicAccent = dynamicAccent,
                rootBg = rootBg,
                onFocusMedia = { item, remMs ->
                    focusedMedia = item
                    focusedRemainingMs = remMs
                },
                onOpenMedia = onOpenMedia,
                modifier = modifier
            )
        }

        TvUiLayout.MODERN_SIDEBAR -> {
            TvHomeModernSidebarLayout(
                state = state,
                customizeSettings = customizeSettings,
                rows = filteredRows,
                continueWatching = continueWatching,
                watchlist = watchlist,
                focusedMedia = activeHeroMedia,
                focusedDetails = activeHeroDetails,
                focusedRemainingMs = focusedRemainingMs,
                focusedServiceBrand = focusedServiceBrand,
                selectedService = selectedService,
                serviceLoading = serviceLoading,
                dynamicAccent = dynamicAccent,
                rootBg = rootBg,
                listState = homeListState,
                brandFocusRequesters = brandFocusRequesters,
                onLoadMoreService = { if (selectedService.usesFeed()) onLoadMoreService(selectedService) },
                onRetryService = { onSelectService(selectedService) },
                onFocusMedia = { item, remMs ->
                    focusedServiceBrand = null
                    focusedMedia = item
                    focusedRemainingMs = remMs
                },
                onFocusServiceBrand = { brand -> focusedServiceBrand = brand },
                onClickServiceBrand = { brand -> openService(brand.filter) },
                onOpenMedia = onOpenMedia,
                modifier = modifier
            )
        }
    }
}

/**
 * TV Layout 1: Modern Sidebar (Nuvio / Split Ambient Hero + Streaming Service Hub Cards + Catalogs)
 */
@Composable
private fun TvHomeModernSidebarLayout(
    state: HomeUiState,
    customizeSettings: AppCustomizeSettings,
    rows: List<CatalogRow>,
    continueWatching: List<LibraryEntry>,
    watchlist: List<LibraryEntry>,
    focusedMedia: MediaSummary?,
    focusedDetails: MediaDetails?,
    focusedRemainingMs: Long?,
    focusedServiceBrand: TvServiceBrand?,
    selectedService: StreamingServiceFilter,
    serviceLoading: Boolean,
    dynamicAccent: Color,
    rootBg: Color,
    listState: LazyListState,
    brandFocusRequesters: Map<StreamingServiceFilter, FocusRequester>,
    onLoadMoreService: () -> Unit,
    onRetryService: () -> Unit,
    onFocusMedia: (MediaSummary, Long?) -> Unit,
    onFocusServiceBrand: (TvServiceBrand) -> Unit,
    onClickServiceBrand: (TvServiceBrand) -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val headerScale = customizeSettings.tvHeaderScale.coerceIn(0.70f, 1.50f)
    val baseHeroHeight = if (customizeSettings.tvFullscreenHero) 252.dp else 218.dp
    val heroHeight = baseHeroHeight * headerScale

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(rootBg)
    ) {
        // Upper Ambient Split Hero
        if (focusedServiceBrand != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight)
            ) {
                Image(
                    painter = painterResource(focusedServiceBrand.logoRes),
                    contentDescription = focusedServiceBrand.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxWidth(0.74f)
                        .fillMaxHeight()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0.0f to rootBg,
                                    0.26f to rootBg.copy(alpha = 0.94f),
                                    0.40f to focusedServiceBrand.bgEnd.copy(alpha = 0.18f),
                                    0.52f to Color.Transparent,
                                    1.0f to Color.Transparent
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Transparent,
                                    0.76f to Color.Transparent,
                                    1.0f to rootBg
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxWidth(0.36f)
                        .padding(horizontal = 28.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = focusedServiceBrand.title,
                        fontSize = (30f * headerScale.coerceIn(0.82f, 1.25f)).sp,
                        lineHeight = (34f * headerScale.coerceIn(0.82f, 1.25f)).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Press OK to browse ${focusedServiceBrand.title} ${focusedServiceBrand.hint}",
                        fontSize = (13f * headerScale.coerceIn(0.85f, 1.15f)).sp,
                        color = Color.White.copy(alpha = 0.80f)
                    )
                }
            }
        } else if (focusedMedia != null) {
            TvHeroHeader(
                media = focusedMedia,
                enrichedDetails = focusedDetails,
                dynamicAccent = dynamicAccent,
                rootBg = rootBg,
                headerHeight = heroHeight,
                headerScale = headerScale,
                remainingMs = focusedRemainingMs
            )
        } else {
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Scrollable TV Carousels
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            if (selectedService == StreamingServiceFilter.ALL &&
                customizeSettings.tvShowWatchlistOnHome && continueWatching.isNotEmpty()
            ) {
                item(key = "tv_continue_watching") {
                    TvLibraryContinueRow(
                        title = "Continue Watching",
                        posterScale = customizeSettings.tvPosterScale,
                        entries = continueWatching,
                        onFocusEntry = { entry ->
                            onFocusMedia(entry.toMediaSummary(), entry.remainingPlaybackMs())
                        },
                        onClickEntry = { entry ->
                            onOpenMedia(entry.toMediaSummary())
                        }
                    )
                }
            }

            if (customizeSettings.showStreamingServices) {
                item(key = "tv_network_hubs") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (selectedService == StreamingServiceFilter.ALL) "Network & Streaming" else "Network • ${selectedService.tvTitle()}",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 28.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 28.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(TvServiceBrands, key = { it.filter.name }) { brand ->
                                val isActive = selectedService == brand.filter
                                Box(
                                    modifier = Modifier
                                        .width(176.dp)
                                        .height(99.dp)
                                        .tvFocusable(
                                            shape = RoundedCornerShape(14.dp),
                                            focusedScale = 1.06f,
                                            focusedBorderColor = Color.White,
                                            unfocusedBorderColor = if (isActive) colors.accent else Color.White.copy(alpha = 0.14f),
                                            focusRequester = brandFocusRequesters[brand.filter],
                                            onFocused = { onFocusServiceBrand(brand) },
                                            onClick = { onClickServiceBrand(brand) }
                                        )
                                        .background(
                                            Brush.linearGradient(listOf(brand.bgStart, brand.bgEnd))
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        painter = painterResource(brand.logoRes),
                                        contentDescription = brand.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (selectedService != StreamingServiceFilter.ALL && rows.isEmpty()) {
                item(key = "tv_service_status") {
                    TvServiceStatus(
                        title = selectedService.tvTitle(),
                        loading = serviceLoading,
                        onRetry = onRetryService
                    )
                }
            }

            if (selectedService == StreamingServiceFilter.ALL &&
                customizeSettings.tvShowWatchlistOnHome && watchlist.isNotEmpty()
            ) {
                item(key = "tv_watchlist_row") {
                    TvLibraryContinueRow(
                        title = "Watchlist",
                        posterScale = customizeSettings.tvPosterScale,
                        entries = watchlist,
                        onFocusEntry = { entry ->
                            onFocusMedia(entry.toMediaSummary(), entry.remainingPlaybackMs())
                        },
                        onClickEntry = { entry ->
                            onOpenMedia(entry.toMediaSummary())
                        }
                    )
                }
            }

            items(rows, key = { "${it.providerId}_${it.id}" }) { row ->
                TvCatalogCarouselRow(
                    row = row,
                    cardStyle = customizeSettings.tvCardStyle,
                    posterScale = customizeSettings.tvPosterScale,
                    expandOnFocus = false,
                    onFocusItem = { item -> onFocusMedia(item, null) },
                    onOpenMedia = onOpenMedia,
                    onNearEnd = onLoadMoreService
                )
            }
        }
    }
}

/**
 * TV Layout 2: Classic Top Bar (Netflix-Style Billboard + Expand-on-Focus Cards with inline description)
 */
@Composable
private fun TvHomeClassicBillboardLayout(
    state: HomeUiState,
    customizeSettings: AppCustomizeSettings,
    rows: List<CatalogRow>,
    continueWatching: List<LibraryEntry>,
    watchlist: List<LibraryEntry>,
    focusedMedia: MediaSummary?,
    focusedDetails: MediaDetails?,
    focusedRemainingMs: Long?,
    dynamicAccent: Color,
    rootBg: Color,
    onFocusMedia: (MediaSummary, Long?) -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    var activeRowFocusedItem by remember { mutableStateOf<MediaSummary?>(null) }
    val headerScale = customizeSettings.tvHeaderScale.coerceIn(0.70f, 1.50f)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(rootBg),
        contentPadding = PaddingValues(top = 8.dp, bottom = 42.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        if (customizeSettings.tvNetflixStyleHome && focusedMedia != null) {
            item(key = "tv_classic_billboard") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                ) {
                    TvHeroHeader(
                        media = focusedMedia,
                        enrichedDetails = focusedDetails,
                        dynamicAccent = dynamicAccent,
                        rootBg = colors.surfaceLow,
                        headerHeight = 265.dp * headerScale,
                        headerScale = headerScale,
                        remainingMs = focusedRemainingMs
                    )
                }
            }
        }

        if (customizeSettings.tvShowWatchlistOnHome && continueWatching.isNotEmpty()) {
            item(key = "tv_classic_cw") {
                TvLibraryContinueRow(
                    title = "Continue Watching",
                    posterScale = customizeSettings.tvPosterScale,
                    entries = continueWatching,
                    onFocusEntry = { entry ->
                        onFocusMedia(entry.toMediaSummary(), entry.remainingPlaybackMs())
                    },
                    onClickEntry = { entry ->
                        onOpenMedia(entry.toMediaSummary())
                    }
                )
            }
        }

        items(rows, key = { "classic_${it.providerId}_${it.id}" }) { row ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TvCatalogCarouselRow(
                    row = row,
                    cardStyle = customizeSettings.tvCardStyle,
                    posterScale = customizeSettings.tvPosterScale,
                    expandOnFocus = customizeSettings.tvNetflixStyleHome,
                    onFocusItem = { item ->
                        activeRowFocusedItem = item
                        onFocusMedia(item, null)
                    },
                    onOpenMedia = onOpenMedia
                )
                val match = activeRowFocusedItem?.takeIf { focused -> row.items.any { it.id == focused.id } }
                if (customizeSettings.tvNetflixStyleHome && match != null) {
                    Row(
                        modifier = Modifier.padding(horizontal = 28.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = match.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = listOfNotNull(
                                match.type.name.lowercase().replaceFirstChar { it.uppercase() },
                                match.year?.toString(),
                                match.qualityLabel,
                                match.rating?.let { "IMDb ${String.format(Locale.US, "%.1f", it)}" }
                            ).joinToString("  •  "),
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }
    }
}

/**
 * TV Layout 3: Grid Discovery (High-density multi-column catalog grid with quick filter pills)
 */
@Composable
private fun TvHomeGridDiscoveryLayout(
    state: HomeUiState,
    posterScale: Float,
    rows: List<CatalogRow>,
    activeFilter: HomeFeedFilter,
    selectedService: StreamingServiceFilter,
    serviceLoading: Boolean,
    dynamicAccent: Color,
    rootBg: Color,
    onLoadMore: () -> Unit,
    onSelectFilter: (HomeFeedFilter) -> Unit,
    onSelectService: (StreamingServiceFilter) -> Unit,
    onSelectProvider: (String?) -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val flatItems = remember(rows) { rows.flatMap { it.items }.distinctBy { "${it.providerId}:${it.id}" } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(rootBg)
            .padding(horizontal = 28.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Discover Catalog",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
            Row(
                modifier = Modifier
                    .tvFocusable(
                        shape = CircleShape,
                        focusedScale = 1.06f,
                        focusedBorderColor = Color.White,
                        focusedBackground = colors.surfaceHigh,
                        unfocusedBackground = colors.surfaceLow,
                        onClick = onRefresh
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Refresh",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Text(text = "Refresh", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            }
        }

        // Filter Chips Bar
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(HomeFeedFilter.entries) { filter ->
                val selected = activeFilter == filter
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.05f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                            focusedBackground = if (selected) Color.White else colors.surfaceHigh,
                            unfocusedBackground = if (selected) colors.accent else colors.surfaceLow,
                            onClick = { onSelectFilter(filter) }
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = filter.name.lowercase().replaceFirstChar { it.uppercase() },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) Color.Black else colors.textPrimary
                    )
                }
            }
            items(TvServiceBrands, key = { it.filter.name }) { brand ->
                val selected = selectedService == brand.filter
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.05f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = if (selected) colors.accentDim else colors.surfaceLow,
                            onClick = { onSelectService(brand.filter) }
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = brand.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                }
            }
        }

        if ((state.isLoading || serviceLoading) && flatItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent)
            }
        } else if (flatItems.isEmpty() && selectedService != StreamingServiceFilter.ALL) {
            TvServiceStatus(title = selectedService.tvTitle(), loading = false, onRetry = null)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 165.dp * posterScale.coerceIn(0.75f, 1.45f)),
                contentPadding = PaddingValues(bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.weight(1f)
            ) {
                gridItemsIndexed(flatItems, key = { _, entry -> "${entry.providerId}:${entry.id}" }) { idx, item ->
                    if (idx >= flatItems.size - 8) {
                        LaunchedEffect(flatItems.size) { onLoadMore() }
                    }
                    TvMediaCard(
                        item = item,
                        isLandscape = false,
                        expandOnFocus = false,
                        posterScale = posterScale,
                        onFocused = {},
                        onClick = { onOpenMedia(item) }
                    )
                }
            }
        }
    }
}

/**
 * The separate page of one streaming service (opened from the Network / Streaming cards of the TV
 * home). It uses the very same data as the phone:
 * - Netflix, Prime Video, Apple TV+, Disney+, HBO Max: the endless feed of the service (movies and
 *   series mixed, no genre / category rows). More titles are appended while the end of the grid
 *   scrolls into view ([onLoadMore] -> HomeViewModel.loadMoreServiceFeed).
 * - Crunchyroll: the anime catalog rows (the installed providers' anime rows fill in when the
 *   anime catalog is not available), exactly like the phone's Anime chip.
 * Back returns to the home page (see the BackHandler in [TvHomeScreen]).
 */
@Composable
private fun TvServicePage(
    service: StreamingServiceFilter,
    state: HomeUiState,
    cardStyle: TvCardStyle,
    posterScale: Float,
    tvHeaderScale: Float,
    dynamicBackground: Boolean,
    rootBg: Color,
    onRequestHeroDetails: (MediaSummary) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val brand = TvServiceBrands.firstOrNull { it.filter == service }
    val isFeed = service.usesFeed()
    val loading = service in state.loadingServices
    val feed = state.serviceFeeds[service]
    val feedItems = feed?.items.orEmpty()

    val animeRows = remember(state.serviceRows, state.rows, service) {
        if (isFeed) {
            emptyList<CatalogRow>()
        } else {
            state.serviceRows[service].orEmpty().ifEmpty {
                state.rows.mapNotNull { r ->
                    val items = r.items.filter { it.type == MediaType.ANIME || it.type == MediaType.OVA }
                    if (items.isEmpty()) null else r.copy(items = items)
                }
            }
        }
    }
    val hasContent = if (isFeed) feedItems.isNotEmpty() else animeRows.isNotEmpty()

    var focusedItem by remember { mutableStateOf<MediaSummary?>(null) }
    val effectiveFocused = focusedItem
        ?: if (isFeed) feedItems.firstOrNull() else animeRows.firstOrNull()?.items?.firstOrNull()
    val effectiveDetails = effectiveFocused?.let { state.heroDetails[heroKey(it)] }

    LaunchedEffect(effectiveFocused?.providerId, effectiveFocused?.id) {
        val target = effectiveFocused ?: return@LaunchedEffect
        if (!state.heroDetails.containsKey(heroKey(target))) {
            delay(110L)
        }
        onRequestHeroDetails(target)
    }

    val serviceBackdrop = effectiveDetails?.backdropUrl ?: effectiveFocused?.posterUrl
    val serviceDynamicAccent by rememberDynamicBackdropColor(
        imageUrl = serviceBackdrop,
        headers = effectiveDetails?.posterHeaders ?: effectiveFocused?.posterHeaders.orEmpty(),
        enabled = dynamicBackground
    )

    val firstItemFocus = remember { FocusRequester() }

    // Put the focus on the first title as soon as there is one.
    LaunchedEffect(hasContent) {
        if (hasContent) {
            delay(150L)
            try {
                firstItemFocus.requestFocus()
            } catch (e: Exception) {
                // Not attached yet: the first D-pad press picks the focus instead.
            }
        }
    }

    // Endless scrolling of the feed grid, like the phone: ask for the next page while the last
    // rows are close to the visible area.
    val gridState = rememberLazyGridState()
    val nearEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 24
        }
    }
    LaunchedEffect(nearEnd, feedItems.size, feed?.loadingMore) {
        if (isFeed && nearEnd) onLoadMore()
    }

    val headerScale = tvHeaderScale.coerceIn(0.70f, 1.50f)
    val heroHeight = 252.dp * headerScale

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(rootBg)
    ) {
        if (effectiveFocused != null) {
            TvHeroHeader(
                media = effectiveFocused,
                enrichedDetails = effectiveDetails,
                dynamicAccent = serviceDynamicAccent,
                rootBg = rootBg,
                headerHeight = heroHeight,
                headerScale = headerScale
            )
        } else {
            // Fallback service brand header while titles are loading
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight)
            ) {
                if (brand != null) {
                    Image(
                        painter = painterResource(brand.logoRes),
                        contentDescription = brand.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxWidth(0.74f)
                            .fillMaxHeight()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0.0f to rootBg,
                                    0.30f to rootBg.copy(alpha = 0.94f),
                                    0.46f to (brand?.bgEnd ?: colors.accent).copy(alpha = 0.18f),
                                    0.60f to Color.Transparent,
                                    1.0f to Color.Transparent
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Transparent,
                                    0.72f to Color.Transparent,
                                    1.0f to rootBg
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxWidth(0.52f)
                        .padding(horizontal = 28.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = service.tvTitle(),
                        fontSize = (32f * headerScale.coerceIn(0.82f, 1.25f)).sp,
                        lineHeight = (36f * headerScale.coerceIn(0.82f, 1.25f)).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Browse ${service.tvTitle()} ${brand?.hint ?: "titles"}",
                        fontSize = (13f * headerScale.coerceIn(0.85f, 1.15f)).sp,
                        color = Color.White.copy(alpha = 0.80f)
                    )
                }
            }
        }

        when {
            isFeed && feedItems.isNotEmpty() -> {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 165.dp * posterScale.coerceIn(0.75f, 1.45f)),
                    contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 10.dp, bottom = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    gridItemsIndexed(
                        feedItems,
                        key = { idx, entry -> "${entry.providerId}:${entry.id}:$idx" }
                    ) { idx, item ->
                        TvMediaCard(
                            item = item,
                            isLandscape = false,
                            expandOnFocus = false,
                            posterScale = posterScale,
                            focusRequester = if (idx == 0) firstItemFocus else null,
                            onFocused = { focusedItem = item },
                            onClick = { onOpenMedia(item) }
                        )
                    }
                    if (feed?.hasMore == true) {
                        item(key = "tv_service_feed_more", span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = colors.accent,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }
            }

            !isFeed && animeRows.isNotEmpty() -> {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    itemsIndexed(
                        animeRows,
                        key = { idx, row -> "${row.providerId}_${row.id}_$idx" }
                    ) { rowIdx, row ->
                        TvCatalogCarouselRow(
                            row = row,
                            cardStyle = cardStyle,
                            posterScale = posterScale,
                            expandOnFocus = false,
                            onFocusItem = { focusedItem = it },
                            onOpenMedia = onOpenMedia,
                            firstItemFocus = if (rowIdx == 0) firstItemFocus else null
                        )
                    }
                }
            }

            else -> {
                TvServiceStatus(
                    title = service.tvTitle(),
                    loading = loading,
                    onRetry = onRetry
                )
            }
        }
    }
}

/**
 * Shown on a service page while its titles load, or when none could be loaded (with a Retry button
 * when [onRetry] is given).
 */
@Composable
private fun TvServiceStatus(
    title: String,
    loading: Boolean,
    onRetry: (() -> Unit)?
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (loading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    color = colors.accent,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(26.dp)
                )
                Text(
                    text = "Loading $title…",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
            }
        } else {
            Text(
                text = "No titles found for $title",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
            Text(
                text = "Check your connection and try again.",
                fontSize = 13.sp,
                color = colors.textSecondary
            )
            if (onRetry != null) {
                Row(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.06f,
                            focusedBorderColor = Color.White,
                            focusedBackground = colors.accent,
                            unfocusedBackground = colors.surfaceLow,
                            onClick = onRetry
                        )
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = colors.textPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Retry",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun TvCatalogCarouselRow(
    row: CatalogRow,
    cardStyle: TvCardStyle,
    expandOnFocus: Boolean,
    posterScale: Float = 1.0f,
    onFocusItem: (MediaSummary) -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    onNearEnd: () -> Unit = {},
    firstItemFocus: FocusRequester? = null
) {
    val colors = KestrelTheme.colors
    val isLandscape = cardStyle == TvCardStyle.LANDSCAPE
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = row.title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
            Text(
                text = "• ${row.providerName}",
                fontSize = 12.sp,
                color = colors.textSecondary
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(row.items, key = { idx, item -> "${row.id}_${item.id}_$idx" }) { idx, item ->
                // Close to the end of the row: ask for the next page of the service feed.
                if (idx >= row.items.size - 6) {
                    LaunchedEffect(row.items.size) { onNearEnd() }
                }
                TvMediaCard(
                    item = item,
                    isLandscape = isLandscape,
                    expandOnFocus = expandOnFocus,
                    posterScale = posterScale,
                    focusRequester = if (idx == 0) firstItemFocus else null,
                    onFocused = { onFocusItem(item) },
                    onClick = { onOpenMedia(item) }
                )
            }
        }
    }
}

@Composable
private fun TvMediaCard(
    item: MediaSummary,
    isLandscape: Boolean,
    expandOnFocus: Boolean,
    posterScale: Float = 1.0f,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val scale = posterScale.coerceIn(0.75f, 1.45f)
    var focused by remember { mutableStateOf(false) }
    val targetWidth = when {
        expandOnFocus && focused -> 276.dp * scale
        expandOnFocus -> 142.dp * scale
        isLandscape -> 236.dp * scale
        else -> 148.dp * scale
    }
    val cardWidth by animateDpAsState(
        targetValue = targetWidth,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f),
        label = "tvCardExpand"
    )
    val cardHeight = if (isLandscape || (expandOnFocus && focused)) 156.dp * scale else 212.dp * scale
    val req = rememberKestrelImageRequest(item.posterUrl, item.posterHeaders, 480, 320)

    Column(
        modifier = Modifier.width(cardWidth),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(cardHeight)
                .tvFocusable(
                    shape = RoundedCornerShape(14.dp),
                    focusedScale = 1.04f,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                    focusedBackground = colors.surfaceHigh,
                    unfocusedBackground = colors.surfaceLow,
                    focusRequester = focusRequester,
                    onFocused = {
                        focused = true
                        onFocused()
                    },
                    onClick = onClick
                )
        ) {
            if (req != null) {
                AsyncImage(
                    model = req,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.55f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.82f)
                            )
                        )
                    )
            )
            if (isLandscape || (expandOnFocus && focused)) {
                Text(
                    text = item.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                )
            }
            item.rating?.let { rating ->
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Star,
                        contentDescription = null,
                        tint = Color(0xFFFBBF24),
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f", rating),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
        if (!isLandscape && !(expandOnFocus && focused)) {
            Text(
                text = item.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(
                    item.year?.toString(),
                    item.type.name.lowercase().replaceFirstChar { it.uppercase() }
                ).joinToString(" • "),
                fontSize = 11.sp,
                color = colors.textSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TvLibraryContinueRow(
    title: String,
    entries: List<LibraryEntry>,
    posterScale: Float = 1.0f,
    onFocusEntry: (LibraryEntry) -> Unit = {},
    onClickEntry: (LibraryEntry) -> Unit
) {
    val scale = posterScale.coerceIn(0.75f, 1.45f)
    val colors = KestrelTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary,
            modifier = Modifier.padding(horizontal = 28.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(entries, key = { "${title}_${it.mediaId}" }) { entry ->
                val req = rememberKestrelImageRequest(entry.posterUrl, emptyMap(), 420, 240)
                val progress = if (entry.durationMs > 0L) {
                    (entry.lastPositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                Box(
                    modifier = Modifier
                        .width(236.dp * scale)
                        .height(136.dp * scale)
                        .tvFocusable(
                            shape = RoundedCornerShape(14.dp),
                            focusedScale = 1.05f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.12f),
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = colors.surfaceLow,
                            onFocused = { onFocusEntry(entry) },
                            onClick = { onClickEntry(entry) }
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
                                    colorStops = arrayOf(
                                        0.35f to Color.Transparent,
                                        1.0f to Color.Black.copy(alpha = 0.88f)
                                    )
                                )
                            )
                    )
                    entry.remainingPlaybackMs()?.let { remMs ->
                        val totalMins = (remMs / 60_000L).toInt().coerceAtLeast(1)
                        val hrs = totalMins / 60
                        val mins = totalMins % 60
                        val badgeLabel = if (hrs > 0) "${hrs}h ${mins}m left" else "${mins}m left"
                        Text(
                            text = badgeLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = 0.68f))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = entry.title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!entry.lastEpisodeLabel.isNullOrBlank()) {
                            Text(
                                text = entry.lastEpisodeLabel!!,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1
                            )
                        }
                        if (progress > 0f) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(CircleShape),
                                color = colors.accent,
                                trackColor = Color.White.copy(alpha = 0.25f)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun LibraryEntry.toMediaSummary(): MediaSummary = MediaSummary(
    id = mediaId,
    providerId = providerId,
    providerName = providerName,
    title = title,
    url = url,
    type = type,
    posterUrl = posterUrl
)

private fun LibraryEntry.remainingPlaybackMs(): Long? =
    if (durationMs > 0L && lastPositionMs < durationMs) {
        (durationMs - lastPositionMs).takeIf { it > 60_000L }
    } else {
        null
    }

private fun formatTvRemainingTime(remainingMs: Long): String {
    val totalMinutes = (remainingMs / 60_000L).toInt().coerceAtLeast(1)
    val hours = totalMinutes / 60
    val mins = totalMinutes % 60
    return if (hours > 0) "${hours}H ${mins}M LEFT" else "${mins}M LEFT"
}

/**
 * Cinematic TV Hero Header matching the reference layout:
 * - Right-aligned widescreen backdrop (falling back to poster) with smooth horizontal + vertical fade
 * - Left-aligned Title Logo image (or crisp bold White title text when no logo exists)
 * - Metadata row 1: Type • Genres • Runtime • Year
 * - Metadata row 2: Remaining time (Continue Watching) • [CERT | STATUS] badge • [IMDb] rating
 * - Plot / overview synopsis (2-4 lines depending on header scale)
 */
@Composable
private fun TvHeroHeader(
    media: MediaSummary,
    enrichedDetails: MediaDetails?,
    dynamicAccent: Color,
    rootBg: Color,
    headerHeight: Dp,
    headerScale: Float,
    remainingMs: Long? = null,
    modifier: Modifier = Modifier
) {
    val uiScale = headerScale.coerceIn(0.80f, 1.32f)
    val headers = enrichedDetails?.posterHeaders?.takeIf { it.isNotEmpty() } ?: media.posterHeaders
    val backdropUrl = enrichedDetails?.backdropUrl?.takeIf { it.isNotBlank() } ?: media.posterUrl
    val backdropReq = rememberKestrelImageRequest(backdropUrl, headers, 1280, 720)

    val logoUrl = enrichedDetails?.logoUrl?.takeIf { it.isNotBlank() }
    var logoFailed by remember(logoUrl) { mutableStateOf(false) }
    val rawLogoReq = rememberKestrelImageRequest(logoUrl, headers, 720, 260)
    val logoReq = if (!logoFailed) rawLogoReq else null

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(headerHeight)
    ) {
        if (backdropReq != null) {
            AsyncImage(
                model = backdropReq,
                contentDescription = media.title,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxWidth(0.74f)
                    .fillMaxHeight()
            )
        }

        // Smooth horizontal gradient blending artwork into the left info pane
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to rootBg,
                            0.24f to rootBg.copy(alpha = 0.96f),
                            0.42f to rootBg.copy(alpha = 0.72f),
                            0.62f to dynamicAccent.copy(alpha = 0.14f),
                            0.84f to Color.Transparent,
                            1.0f to Color.Transparent
                        )
                    )
                )
        )

        // Vertical top & bottom edge scrims for seamless integration with rows below
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to rootBg.copy(alpha = 0.25f),
                            0.18f to Color.Transparent,
                            0.62f to Color.Transparent,
                            0.86f to rootBg.copy(alpha = 0.74f),
                            1.0f to rootBg
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(0.55f)
                .padding(start = 28.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy((8f * uiScale.coerceAtMost(1.15f)).dp)
        ) {
            // 1. Title Logo or crisp White display name
            if (logoReq != null) {
                AsyncImage(
                    model = logoReq,
                    contentDescription = media.title,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    onError = { logoFailed = true },
                    modifier = Modifier
                        .widthIn(max = 330.dp * uiScale)
                        .heightIn(min = 40.dp * uiScale, max = 86.dp * uiScale)
                )
            } else {
                Text(
                    text = media.title.uppercase(Locale.US),
                    fontSize = (32f * uiScale).sp,
                    lineHeight = (36f * uiScale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 2. Metadata Line 1: Type • Genres • Runtime • Year
            val typeLabel = when (media.type) {
                MediaType.MOVIE -> "Movie"
                MediaType.TV_SERIES -> "Series"
                MediaType.ANIME -> "Anime"
                MediaType.OVA -> "OVA"
                MediaType.LIVE -> "Live"
                MediaType.CARTOON -> "Cartoon"
                MediaType.DOCUMENTARY -> "Documentary"
                MediaType.OTHER -> "Other"
            }
            val genresText = enrichedDetails?.tags
                ?.take(2)
                ?.takeIf { it.isNotEmpty() }
                ?.joinToString(", ")
            val runtimeText = enrichedDetails?.durationMinutes
                ?.takeIf { it > 0 }
                ?.let { mins -> if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m" }
            val yearValue = enrichedDetails?.year ?: media.year
            val isOngoing = enrichedDetails?.showStatus?.let { s ->
                s.contains("ongoing", ignoreCase = true) || s.contains("returning", ignoreCase = true)
            } == true
            val yearText = yearValue?.let { y ->
                if (media.type != MediaType.MOVIE && isOngoing) "$y–" else "$y"
            }
            val metaLine = listOfNotNull(typeLabel, genresText, runtimeText, yearText).joinToString("  •  ")

            Text(
                text = metaLine,
                fontSize = (13f * uiScale.coerceAtMost(1.16f)).sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.86f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // 3. Metadata Line 2: Remaining time • [CERT | STATUS] • [IMDb] Rating • Quality
            TvHeroMetaBlock(
                media = media,
                enrichedDetails = enrichedDetails,
                remainingMs = remainingMs,
                uiScale = uiScale
            )

            // 4. Plot / Overview synopsis
            val plotText = enrichedDetails?.plot?.trim()?.takeIf { it.isNotEmpty() }
            if (plotText != null) {
                Text(
                    text = plotText,
                    fontSize = (12.5f * uiScale.coerceAtMost(1.14f)).sp,
                    lineHeight = (17.5f * uiScale.coerceAtMost(1.14f)).sp,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = when {
                        headerScale < 0.85f -> 2
                        headerScale > 1.25f -> 4
                        else -> 3
                    },
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Hero header badges row: Remaining time + [TV-MA | ONGOING] + IMDb rating + quality badge.
 */
@Composable
private fun TvHeroMetaBlock(
    media: MediaSummary,
    enrichedDetails: MediaDetails? = null,
    remainingMs: Long? = null,
    uiScale: Float = 1.0f
) {
    val badgeTextScale = uiScale.coerceAtMost(1.15f)
    val certText = enrichedDetails?.contentRating?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.US)
    val statusText = enrichedDetails?.showStatus?.trim()?.takeIf { it.isNotEmpty() }?.let { s ->
        if (s.equals("Returning Series", ignoreCase = true)) "ONGOING" else s.uppercase(Locale.US)
    }
    val combinedCertStatus = listOfNotNull(certText, statusText).joinToString(" | ")
    val displayRating = enrichedDetails?.rating ?: media.rating

    val hasAnyItem = (remainingMs != null && remainingMs > 60_000L) ||
        combinedCertStatus.isNotEmpty() ||
        (displayRating != null && displayRating > 0.0) ||
        !media.qualityLabel.isNullOrBlank()

    if (!hasAnyItem) return

    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (remainingMs != null && remainingMs > 60_000L) {
            Text(
                text = formatTvRemainingTime(remainingMs),
                fontSize = (11f * badgeTextScale).sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 1
            )
            if (combinedCertStatus.isNotEmpty() || (displayRating != null && displayRating > 0.0)) {
                Text(
                    text = "•",
                    fontSize = (11f * badgeTextScale).sp,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
        }

        if (combinedCertStatus.isNotEmpty()) {
            Text(
                text = combinedCertStatus,
                fontSize = (10f * badgeTextScale).sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.94f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .border(1.dp, Color.White.copy(alpha = 0.52f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }

        if (displayRating != null && displayRating > 0.0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0xFFF5C518))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "IMDb",
                        fontSize = (10f * badgeTextScale).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.Black
                    )
                }
                Text(
                    text = String.format(Locale.US, "%.1f", displayRating),
                    fontSize = (12f * badgeTextScale).sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }

        media.qualityLabel?.takeIf { it.isNotBlank() }?.let { TvHeroOutlinedBadge(it) }
    }
}

@Composable
private fun TvHeroOutlinedBadge(text: String) {
    Text(
        text = text.uppercase(Locale.US),
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        color = Color.White.copy(alpha = 0.9f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}
