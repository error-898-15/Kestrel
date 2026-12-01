// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.LocalTvOpenSidebar
import com.kestrel.core.designsystem.TrailerVideoLayer
import com.kestrel.core.designsystem.TvModalFocusScope
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.rememberKestrelTvImageRequest
import com.kestrel.core.designsystem.tvBlockFocus
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.model.TvCardStyle
import com.kestrel.domain.model.TvContinueWatchingSort
import com.kestrel.domain.model.TvContinueWatchingStyle
import com.kestrel.domain.model.TvHomeHeaderStyle
import com.kestrel.domain.model.TvUiLayout
import java.util.Calendar
import kotlinx.coroutines.delay
import java.util.Locale

private val LocalTvHomeCustomize = staticCompositionLocalOf { AppCustomizeSettings() }

/**
 * One streaming service of the TV "Network & Streaming" row.
 *
 * [logoRes] is the service logo artwork (a 16:9 picture with the service's own colours); it is the
 * card of the row and the big banner that appears while the card is focused.
 * [filter] is the catalog the service opens. Crunchyroll uses the anime catalog
 * ([StreamingServiceFilter.ANIME]); the old separate "Anime" service is gone from the TV layout.
 */
internal data class TvServiceBrand(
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

private enum class TvHomeCardVariant {
    /** 16:9 landscape card with bottom-right pill on artwork and title + subtitle below. */
    LANDSCAPE_PILL,
    /** 16:9 landscape card with title and star-rating + year + genres line below. */
    LANDSCAPE_META,
    /** 2:3 vertical poster card with large stylized Top 10 rank numeral, star badge & title below. */
    POSTER_RANKED,
    /** 2:3 vertical poster card with top-right star badge, TYPE / Year row, and bold title below. */
    POSTER_RATED
}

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
    var providerPickerOpen by remember { mutableStateOf(false) }

    // Kept here (not inside the layouts) so the home page keeps its scroll position and the
    // service card that was opened gets the focus back when the service page is closed.
    val homeListState = rememberLazyListState()
    val brandFocusRequesters = remember {
        TvServiceBrands.associate { brand -> brand.filter to FocusRequester() }
    }
    val heroPlayFocusRequester = remember { FocusRequester() }
    val providerButtonFocusRequester = remember { FocusRequester() }

    val serviceLoading = selectedService in state.loadingServices
    val activeProvider = remember(state.providers, state.selectedProviderId) {
        state.providers.firstOrNull { it.providerId == state.selectedProviderId }
    }

    val openService: (StreamingServiceFilter) -> Unit = { svc ->
        lastOpenedService = svc
        selectedService = svc
        onSelectService(svc)
    }

    val currentCalendarYear = remember { Calendar.getInstance().get(Calendar.YEAR) }

    val filteredRows = remember(
        state.rows,
        activeFilter,
        customizeSettings.tvHideUnreleasedContent,
        customizeSettings.tvShowDiscoverSection
    ) {
        val base = if (customizeSettings.tvHideUnreleasedContent) {
            state.rows.mapNotNull { r ->
                val released = r.items.filter { item ->
                    item.year == null || item.year!! <= currentCalendarYear
                }
                if (released.isEmpty()) null else r.copy(items = released)
            }
        } else {
            state.rows
        }
        val byFilter = when (activeFilter) {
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
        if (customizeSettings.tvShowDiscoverSection) byFilter else byFilter.take(1)
    }

    val sortedContinueWatching = remember(continueWatching, customizeSettings.tvContinueWatchingSort) {
        when (customizeSettings.tvContinueWatchingSort) {
            TvContinueWatchingSort.DEFAULT -> continueWatching
            TvContinueWatchingSort.STREAMING_STYLE -> continueWatching.sortedWith(
                compareBy<LibraryEntry>(
                    { it.type == MediaType.MOVIE }
                ).thenByDescending { it.updatedAtEpochMs }
            )
            TvContinueWatchingSort.SEPARATE_UPCOMING -> continueWatching.sortedWith(
                compareBy<LibraryEntry>(
                    {
                        val inProgress = it.durationMs > 0L && it.lastPositionMs > 0L &&
                            it.lastPositionMs < (it.durationMs * 0.92).toLong()
                        !inProgress
                    }
                ).thenByDescending { it.updatedAtEpochMs }
            )
        }
    }

    val defaultContinueEntry = remember(sortedContinueWatching, customizeSettings.tvShowWatchlistOnHome) {
        if (customizeSettings.tvShowWatchlistOnHome) sortedContinueWatching.firstOrNull() else null
    }

    // Build spotlight carousel items for hero pager dots & idle auto-rotation (up to 10 suggestions)
    val spotlightItems = remember(filteredRows, defaultContinueEntry) {
        val list = ArrayList<MediaSummary>(10)
        defaultContinueEntry?.toMediaSummary()?.let { list.add(it) }
        filteredRows.firstOrNull()?.items.orEmpty().forEach { item ->
            if (list.size < 10 && list.none { it.id == item.id && it.providerId == item.providerId }) {
                list.add(item)
            }
        }
        if (list.size < 10) {
            filteredRows.drop(1).flatMap { it.items }.forEach { item ->
                if (list.size < 10 && list.none { it.id == item.id && it.providerId == item.providerId }) {
                    list.add(item)
                }
            }
        }
        list
    }
    var isHeroTrailerPlaying by remember { mutableStateOf(false) }
    var heroTrailerMuted by rememberSaveable { mutableStateOf(false) }

    // Dedicated TV Home Screen Manager: isolates focus & hero state so D-Pad browsing
    // never recomposes the entire Home tree or sibling catalog rows, throttles rapid
    // scrolling, cancels stale scrapes, and prefetches upcoming row posters.
    val requestHeroEnrichmentAndTrailer: (MediaSummary) -> Unit = { item ->
        homeViewModel.requestHeroDetailsForTv(item)
        homeViewModel.requestHeroTrailer(item)
    }
    val homeManager = rememberTvHomeScreenManager(
        onRequestHeroDetails = requestHeroEnrichmentAndTrailer
    )
    val isAtTop by remember(homeListState) {
        derivedStateOf { homeListState.firstVisibleItemIndex == 0 }
    }

    val chooseCatalogProvider: (String?) -> Unit = { providerId ->
        providerPickerOpen = false
        homeManager.resetForProviderSwitch()
        onSelectProvider(providerId)
    }

    LaunchedEffect(spotlightItems) {
        homeManager.syncSpotlightSize(spotlightItems.size)
        spotlightItems.firstOrNull()?.let { firstItem ->
            requestHeroEnrichmentAndTrailer(firstItem)
        }
    }

    // Gently rotate spotlight hero when user hasn't focused a card below and no trailer is playing
    LaunchedEffect(
        homeManager.userLockedHero,
        selectedService,
        homeManager.focusedServiceBrand,
        providerPickerOpen,
        spotlightItems.size,
        isAtTop,
        isHeroTrailerPlaying
    ) {
        while (
            !homeManager.userLockedHero &&
            !providerPickerOpen &&
            selectedService == StreamingServiceFilter.ALL &&
            homeManager.focusedServiceBrand == null &&
            spotlightItems.size > 1 &&
            isAtTop &&
            !isHeroTrailerPlaying
        ) {
            delay(9000L)
            homeManager.advanceSpotlight(spotlightItems.size)
            spotlightItems.getOrNull(homeManager.spotlightIndex)?.let { nextSpot ->
                requestHeroEnrichmentAndTrailer(nextSpot)
            }
        }
    }

    val hasInitialHero = spotlightItems.isNotEmpty() ||
        defaultContinueEntry != null ||
        filteredRows.firstOrNull()?.items?.isNotEmpty() == true

    val pureBlack = customizeSettings.tvPureBlackSurfaces
    val rootBg = if (pureBlack) Color.Black else colors.canvas

    // Back closes provider modal first, then streaming service page.
    BackHandler(enabled = providerPickerOpen) {
        providerPickerOpen = false
    }
    BackHandler(enabled = !providerPickerOpen && selectedService != StreamingServiceFilter.ALL) {
        selectedService = StreamingServiceFilter.ALL
    }

    // Focus primary Play CTA on initial launch so the hero button is immediately active.
    var didInitialHeroFocus by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(hasInitialHero, selectedService, customizeSettings.tvUiLayout) {
        if (!didInitialHeroFocus &&
            hasInitialHero &&
            selectedService == StreamingServiceFilter.ALL &&
            lastOpenedService == null &&
            customizeSettings.tvUiLayout == TvUiLayout.MODERN_SIDEBAR
        ) {
            delay(180L)
            runCatching { heroPlayFocusRequester.requestFocus() }
            didInitialHeroFocus = true
        }
    }

    // Home page is back: put the focus on the service card that was opened.
    LaunchedEffect(selectedService) {
        val target = lastOpenedService
        if (selectedService == StreamingServiceFilter.ALL && target != null) {
            delay(150L)
            try {
                brandFocusRequesters[target]?.requestFocus()
            } catch (_: Exception) {
                // The card is not on screen (other layout / scrolled away): nothing to focus.
            }
            lastOpenedService = null
        }
    }

    // Return focus to top-right provider pill after closing modal
    var wasPickerOpen by remember { mutableStateOf(false) }
    LaunchedEffect(providerPickerOpen) {
        if (wasPickerOpen && !providerPickerOpen) {
            delay(80L)
            runCatching { providerButtonFocusRequester.requestFocus() }
        }
        wasPickerOpen = providerPickerOpen
    }

    if (state.providers.isEmpty() && !state.isLoading) {
        val openSidebar = LocalTvOpenSidebar.current
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(rootBg)
        ) {
            if (openSidebar != null) {
                TvTopBreadcrumbPill(
                    label = "Home",
                    icon = Icons.Outlined.Home,
                    onClick = openSidebar,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 28.dp, top = 18.dp)
                )
            }
            Column(
                modifier = Modifier.align(Alignment.Center),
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
        CompositionLocalProvider(LocalTvHomeCustomize provides customizeSettings) {
            TvServicePage(
                service = selectedService,
                state = state,
                cardStyle = customizeSettings.tvCardStyle,
                posterScale = customizeSettings.tvPosterScale,
                tvHeaderScale = customizeSettings.tvHeaderScale,
                rootBg = rootBg,
                onRequestHeroDetails = homeViewModel::requestHeroDetailsForTv,
                onLoadMore = { onLoadMoreService(selectedService) },
                onRetry = { onSelectService(selectedService) },
                onBackToHome = { selectedService = StreamingServiceFilter.ALL },
                onOpenMedia = onOpenMedia,
                modifier = modifier
            )
        }
        return
    }

    CompositionLocalProvider(LocalTvHomeCustomize provides customizeSettings) {
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .tvBlockFocus(providerPickerOpen)
        ) {
            when (customizeSettings.tvUiLayout) {
                TvUiLayout.GRID_DISCOVERY -> {
                    TvHomeGridDiscoveryLayout(
                        state = state,
                        activeProvider = activeProvider,
                        posterScale = customizeSettings.tvPosterScale,
                        rows = filteredRows,
                        activeFilter = activeFilter,
                        selectedService = selectedService,
                        serviceLoading = serviceLoading,
                        rootBg = rootBg,
                        providerButtonFocusRequester = providerButtonFocusRequester,
                        onOpenProviderPicker = { providerPickerOpen = true },
                        onLoadMore = { if (selectedService.usesFeed()) onLoadMoreService(selectedService) },
                        onSelectFilter = { activeFilter = it },
                        onSelectService = { svc -> openService(svc) },
                        onSelectProvider = chooseCatalogProvider,
                        onOpenMedia = onOpenMedia,
                        onRefresh = onRefresh
                    )
                }

                TvUiLayout.CLASSIC_TOP_BAR -> {
                    TvHomeClassicBillboardLayout(
                        state = state,
                        activeProvider = activeProvider,
                        customizeSettings = customizeSettings,
                        rows = filteredRows,
                        continueWatching = sortedContinueWatching,
                        watchlist = watchlist,
                        spotlightItems = spotlightItems,
                        defaultContinueEntry = defaultContinueEntry,
                        homeManager = homeManager,
                        rootBg = rootBg,
                        providerButtonFocusRequester = providerButtonFocusRequester,
                        heroTrailerMuted = heroTrailerMuted,
                        onToggleHeroTrailerMute = { heroTrailerMuted = !heroTrailerMuted },
                        onHeroTrailerPlayingChanged = { isHeroTrailerPlaying = it },
                        onRequestHeroMetadata = requestHeroEnrichmentAndTrailer,
                        onToggleWatchlist = { media, det -> homeViewModel.toggleWatchlist(media, det) },
                        onOpenProviderPicker = { providerPickerOpen = true },
                        onOpenMedia = onOpenMedia
                    )
                }

                TvUiLayout.MODERN_SIDEBAR -> {
                    TvHomeModernSidebarLayout(
                        state = state,
                        activeProvider = activeProvider,
                        customizeSettings = customizeSettings,
                        rows = filteredRows,
                        continueWatching = sortedContinueWatching,
                        watchlist = watchlist,
                        spotlightItems = spotlightItems,
                        defaultContinueEntry = defaultContinueEntry,
                        homeManager = homeManager,
                        selectedService = selectedService,
                        serviceLoading = serviceLoading,
                        rootBg = rootBg,
                        listState = homeListState,
                        brandFocusRequesters = brandFocusRequesters,
                        heroPlayFocusRequester = heroPlayFocusRequester,
                        providerButtonFocusRequester = providerButtonFocusRequester,
                        heroTrailerMuted = heroTrailerMuted,
                        onToggleHeroTrailerMute = { heroTrailerMuted = !heroTrailerMuted },
                        onHeroTrailerPlayingChanged = { isHeroTrailerPlaying = it },
                        onRequestHeroMetadata = requestHeroEnrichmentAndTrailer,
                        onToggleWatchlist = { media, det -> homeViewModel.toggleWatchlist(media, det) },
                        onOpenProviderPicker = { providerPickerOpen = true },
                        onLoadMoreService = { if (selectedService.usesFeed()) onLoadMoreService(selectedService) },
                        onRetryService = { onSelectService(selectedService) },
                        onClickServiceBrand = { brand -> openService(brand.filter) },
                        onOpenMedia = onOpenMedia
                    )
                }
            }
        }

        if (providerPickerOpen) {
            TvProviderPickerModal(
                providers = state.providers,
                selectedProviderId = state.selectedProviderId,
                isLoading = state.isLoading,
                onSelectProvider = chooseCatalogProvider,
                onRefresh = {
                    providerPickerOpen = false
                    onRefresh()
                },
                onOpenExtensions = {
                    providerPickerOpen = false
                    onOpenExtensions()
                },
                onDismiss = { providerPickerOpen = false }
            )
        }
    }
    }
}

/**
 * Top-left floating breadcrumb pill (`< 🏠 Home` / `< Service`) matching the full-screen TV header.
 */
@Composable
private fun TvTopBreadcrumbPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.05f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                focusedBackground = Color.White,
                unfocusedBackground = Color.Black.copy(alpha = 0.44f),
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        val tint = if (focused) Color.Black else Color.White.copy(alpha = 0.94f)
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            maxLines = 1
        )
    }
}

/**
 * Top-right floating Provider Selector pill anchored in the upper-right header area.
 * Displays the active provider (or "All Providers" + count) and opens [TvProviderPickerModal] on OK.
 */
@Composable
private fun TvTopProviderSelectorPill(
    activeProvider: ProviderOption?,
    providerCount: Int,
    isLoading: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    var focused by remember { mutableStateOf(false) }
    val iconReq = rememberKestrelImageRequest(activeProvider?.iconUrl, emptyMap(), 64, 64)
    val label = activeProvider?.name ?: "All Providers"

    Row(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.05f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = if (activeProvider != null) {
                    colors.accent.copy(alpha = 0.65f)
                } else {
                    Color.White.copy(alpha = 0.22f)
                },
                focusedBackground = Color.White,
                unfocusedBackground = Color.Black.copy(alpha = 0.52f),
                focusRequester = focusRequester,
                onClick = onClick
            )
            .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        val tint = if (focused) Color.Black else Color.White.copy(alpha = 0.94f)
        if (iconReq != null) {
            AsyncImage(
                model = iconReq,
                contentDescription = label,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
            )
        } else {
            Icon(
                imageVector = if (activeProvider != null) Icons.Outlined.Extension else Icons.Outlined.Public,
                contentDescription = null,
                tint = if (focused) Color.Black else if (activeProvider != null) colors.accent else Color.White.copy(alpha = 0.90f),
                modifier = Modifier.size(16.dp)
            )
        }

        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 175.dp)
        )

        if (isLoading) {
            CircularProgressIndicator(
                color = if (focused) Color.Black else colors.accent,
                strokeWidth = 2.dp,
                modifier = Modifier.size(12.dp)
            )
        } else if (activeProvider == null && providerCount > 0) {
            Text(
                text = providerCount.toString(),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (focused) Color.White else Color.White.copy(alpha = 0.85f),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (focused) Color.Black.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            )
        }

        Icon(
            imageVector = Icons.Outlined.KeyboardArrowDown,
            contentDescription = "Switch Provider",
            tint = tint.copy(alpha = 0.85f),
            modifier = Modifier.size(16.dp)
        )
    }
}

/**
 * Full-height right-aligned TV Provider Picker overlay wrapped in [TvModalFocusScope] so D-Pad
 * focus stays locked inside the drawer until a provider is selected or Back is pressed.
 */
@Composable
private fun TvProviderPickerModal(
    providers: List<ProviderOption>,
    selectedProviderId: String?,
    isLoading: Boolean,
    onSelectProvider: (String?) -> Unit,
    onRefresh: () -> Unit,
    onOpenExtensions: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KestrelTheme.colors
    val initialFocusRequester = remember { FocusRequester() }

    TvModalFocusScope(
        initialFocus = initialFocusRequester,
        contentAlignment = Alignment.CenterEnd,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        Column(
            modifier = Modifier
                .width(388.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
                .background(Color(0xFF0E1015).copy(alpha = 0.97f))
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(horizontal = 22.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Drawer Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Select Provider",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Text(
                        text = if (isLoading) "Loading catalogs…" else "${providers.size} catalog sources available",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                }

                var closeFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .onFocusChanged { closeFocused = it.isFocused || it.hasFocus }
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.08f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                            focusedBackground = Color.White,
                            unfocusedBackground = Color.White.copy(alpha = 0.08f),
                            onClick = onDismiss
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close",
                        tint = if (closeFocused) Color.Black else Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            // Scrollable Provider Choices
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                item(key = "provider_all") {
                    TvProviderOptionRow(
                        title = "All Providers",
                        subtitle = "Unified home catalog from all ${providers.size} enabled sources",
                        iconUrl = null,
                        fallbackIcon = Icons.Outlined.Public,
                        selected = selectedProviderId == null,
                        focusRequester = if (selectedProviderId == null) initialFocusRequester else null,
                        onClick = { onSelectProvider(null) }
                    )
                }

                items(providers, key = { it.providerId }) { provider ->
                    val isSelected = selectedProviderId == provider.providerId
                    val sourceKind = provider.repoType.name.lowercase(Locale.US)
                        .replaceFirstChar { it.uppercase(Locale.US) }
                    val lang = provider.language.uppercase(Locale.US)
                    val typeSummary = provider.supportedTypes
                        .take(2)
                        .joinToString(", ") { it.tvTypeLabel() }
                    val sub = listOfNotNull(
                        "$lang • $sourceKind",
                        typeSummary.takeIf { it.isNotEmpty() }
                    ).joinToString(" • ")

                    TvProviderOptionRow(
                        title = provider.name,
                        subtitle = sub,
                        iconUrl = provider.iconUrl,
                        fallbackIcon = Icons.Outlined.Extension,
                        selected = isSelected,
                        focusRequester = if (isSelected) initialFocusRequester else null,
                        onClick = { onSelectProvider(provider.providerId) }
                    )
                }
            }

            // Footer Actions: Refresh + Extensions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                var refreshFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { refreshFocused = it.isFocused || it.hasFocus }
                        .tvFocusable(
                            shape = RoundedCornerShape(12.dp),
                            focusedScale = 1.03f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                            focusedBackground = Color.White,
                            unfocusedBackground = Color.White.copy(alpha = 0.08f),
                            onClick = onRefresh
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    val rTint = if (refreshFocused) Color.Black else Color.White
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = rTint,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Refresh",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = rTint
                    )
                }

                var extFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { extFocused = it.isFocused || it.hasFocus }
                        .tvFocusable(
                            shape = RoundedCornerShape(12.dp),
                            focusedScale = 1.03f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = colors.accent.copy(alpha = 0.45f),
                            focusedBackground = Color.White,
                            unfocusedBackground = colors.accent.copy(alpha = 0.22f),
                            onClick = onOpenExtensions
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    val eTint = if (extFocused) Color.Black else Color.White
                    Icon(
                        imageVector = Icons.Outlined.Extension,
                        contentDescription = null,
                        tint = eTint,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Extensions",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = eTint
                    )
                }
            }
        }
    }
}

@Composable
private fun TvProviderOptionRow(
    title: String,
    subtitle: String,
    iconUrl: String?,
    fallbackIcon: ImageVector,
    selected: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    var focused by remember { mutableStateOf(false) }
    val iconReq = rememberKestrelImageRequest(iconUrl, emptyMap(), 96, 96)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .tvFocusable(
                shape = RoundedCornerShape(14.dp),
                focusedScale = 1.02f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = if (selected) colors.accent.copy(alpha = 0.70f) else Color.White.copy(alpha = 0.08f),
                focusedBackground = Color.White,
                unfocusedBackground = if (selected) colors.accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.05f),
                focusRequester = focusRequester,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (focused) Color.Black.copy(alpha = 0.10f)
                    else Color.White.copy(alpha = 0.10f)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (iconReq != null) {
                AsyncImage(
                    model = iconReq,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = fallbackIcon,
                    contentDescription = null,
                    tint = if (focused) Color.Black else if (selected) colors.accent else Color.White.copy(alpha = 0.88f),
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = if (focused) Color.Black else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = if (focused) Color.Black.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (selected) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (focused) Color.Black else colors.accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = "Selected",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/**
 * TV Layout 1: Full-Bleed Cinema Hero inside scrollable LazyColumn +
 * Top-Right Provider Selector + Landscape Latest Release + Top 10 Ranked Posters +
 * Network & Streaming Hubs + Popular Landscape + Vertical Rated Posters.
 */
@Composable
private fun TvHomeModernSidebarLayout(
    state: HomeUiState,
    activeProvider: ProviderOption?,
    customizeSettings: AppCustomizeSettings,
    rows: List<CatalogRow>,
    continueWatching: List<LibraryEntry>,
    watchlist: List<LibraryEntry>,
    spotlightItems: List<MediaSummary>,
    defaultContinueEntry: LibraryEntry?,
    homeManager: TvHomeScreenManager,
    selectedService: StreamingServiceFilter,
    serviceLoading: Boolean,
    rootBg: Color,
    listState: LazyListState,
    brandFocusRequesters: Map<StreamingServiceFilter, FocusRequester>,
    heroPlayFocusRequester: FocusRequester,
    providerButtonFocusRequester: FocusRequester,
    heroTrailerMuted: Boolean,
    onToggleHeroTrailerMute: () -> Unit,
    onHeroTrailerPlayingChanged: (Boolean) -> Unit,
    onRequestHeroMetadata: (MediaSummary) -> Unit,
    onToggleWatchlist: (MediaSummary, MediaDetails?) -> Unit,
    onOpenProviderPicker: () -> Unit,
    onLoadMoreService: () -> Unit,
    onRetryService: () -> Unit,
    onClickServiceBrand: (TvServiceBrand) -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val openSidebar = LocalTvOpenSidebar.current
    val headerScale = customizeSettings.tvHeaderScale.coerceIn(0.70f, 1.50f)
    val baseHeroHeight = if (customizeSettings.tvFullscreenHero) 326.dp else 290.dp
    val heroHeight = baseHeroHeight * headerScale.coerceIn(0.75f, 1.30f)
    val showTopProvider = customizeSettings.showProviderButton && state.providers.isNotEmpty()

    // Scrollable full-screen LazyColumn: top bar + framed rounded hero card sit at item 0
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(rootBg),
        contentPadding = PaddingValues(bottom = 44.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(key = "tv_modern_hero") {
            val focusedServiceBrand = homeManager.focusedServiceBrand
            val activeHeroMedia = homeManager.resolveActiveHeroMedia(
                spotlightItems = spotlightItems,
                defaultContinueEntry = defaultContinueEntry,
                filteredRows = rows
            )
            val focusedDetails = activeHeroMedia?.let { state.heroDetails[heroKey(it)] }
            val directTrailerUrl = activeHeroMedia?.let { state.heroTrailers[heroKey(it)] }
            val focusedRemainingMs = homeManager.resolveEffectiveRemainingMs(
                activeHeroMedia = activeHeroMedia,
                defaultContinueEntry = defaultContinueEntry
            )
            val useCinematicHeader = customizeSettings.tvHomeHeaderStyle == TvHomeHeaderStyle.CINEMATIC_HERO

            if (useCinematicHeader && focusedServiceBrand == null && activeHeroMedia != null) {
                val cinematicHeight = (if (customizeSettings.tvFullscreenHero) 376.dp else 334.dp) *
                    headerScale.coerceIn(0.75f, 1.30f)
                val inWatchlist = watchlist.any {
                    it.mediaId == activeHeroMedia.id && it.providerId == activeHeroMedia.providerId
                }
                TvCinematicSpotlightHero(
                    media = activeHeroMedia,
                    enrichedDetails = focusedDetails,
                    directTrailerUrl = directTrailerUrl,
                    headerHeight = cinematicHeight,
                    headerScale = headerScale,
                    rootBg = rootBg,
                    remainingMs = focusedRemainingMs,
                    activeProvider = activeProvider,
                    providerCount = state.providers.size,
                    providerLoading = state.isLoading,
                    showTopProvider = showTopProvider,
                    onOpenSidebar = openSidebar,
                    onOpenProviderPicker = onOpenProviderPicker,
                    providerButtonFocusRequester = providerButtonFocusRequester,
                    playFocusRequester = heroPlayFocusRequester,
                    inWatchlist = inWatchlist,
                    spotlightCount = spotlightItems.size,
                    activeSpotlightIndex = homeManager.spotlightIndex,
                    trailerDelaySec = customizeSettings.tvTrailerDelaySec,
                    isScrolling = homeManager.isRapidScrolling,
                    trailerMuted = heroTrailerMuted,
                    onToggleTrailerMute = onToggleHeroTrailerMute,
                    onTrailerPlayingChanged = onHeroTrailerPlayingChanged,
                    onRequestMetadata = { onRequestHeroMetadata(activeHeroMedia) },
                    onStepSpotlight = { delta ->
                        homeManager.stepSpotlight(delta, spotlightItems.size)
                        spotlightItems.getOrNull(homeManager.spotlightIndex)?.let { nextItem ->
                            onRequestHeroMetadata(nextItem)
                        }
                    },
                    onSelectSpotlight = { idx ->
                        homeManager.selectSpotlight(idx, spotlightItems.size)
                        spotlightItems.getOrNull(homeManager.spotlightIndex)?.let { nextItem ->
                            onRequestHeroMetadata(nextItem)
                        }
                    },
                    onPlayClick = { onOpenMedia(activeHeroMedia) },
                    onToggleWatchlist = { onToggleWatchlist(activeHeroMedia, focusedDetails) },
                    onInfoClick = { onOpenMedia(activeHeroMedia) }
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (openSidebar != null || showTopProvider) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 24.dp, end = 24.dp, top = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (openSidebar != null) {
                                TvTopBreadcrumbPill(
                                    label = "Home",
                                    icon = Icons.Outlined.Home,
                                    onClick = openSidebar
                                )
                            } else {
                                Spacer(modifier = Modifier.width(1.dp))
                            }
                            if (showTopProvider) {
                                TvTopProviderSelectorPill(
                                    activeProvider = activeProvider,
                                    providerCount = state.providers.size,
                                    isLoading = state.isLoading,
                                    onClick = onOpenProviderPicker,
                                    focusRequester = providerButtonFocusRequester
                                )
                            }
                        }
                    }

                    if (focusedServiceBrand != null) {
                        val cardShape = RoundedCornerShape(22.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .height(heroHeight)
                                .clip(cardShape)
                                .background(Color(0xFF0A0C10))
                                .border(1.5.dp, Color.White.copy(alpha = 0.72f), cardShape)
                        ) {
                            Image(
                                painter = painterResource(focusedServiceBrand.logoRes),
                                contentDescription = focusedServiceBrand.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            colorStops = arrayOf(
                                                0.0f to Color(0xD905070A),
                                                0.36f to Color(0x9E05070A),
                                                0.68f to Color(0x2E05070A),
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
                                                0.0f to Color(0x24000000),
                                                0.50f to Color.Transparent,
                                                1.0f to Color(0xB805070A)
                                            )
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth(0.56f)
                                    .padding(start = 28.dp, end = 16.dp, bottom = 26.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = focusedServiceBrand.title.uppercase(Locale.US),
                                    fontSize = (34f * headerScale.coerceIn(0.82f, 1.22f)).sp,
                                    lineHeight = (38f * headerScale.coerceIn(0.82f, 1.22f)).sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 3.sp,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Press OK to browse ${focusedServiceBrand.title} ${focusedServiceBrand.hint}",
                                    fontSize = (13.5f * headerScale.coerceIn(0.85f, 1.12f)).sp,
                                    color = Color.White.copy(alpha = 0.88f)
                                )
                            }
                        }
                    } else if (activeHeroMedia != null) {
                        TvModernCinemaHero(
                            media = activeHeroMedia,
                            enrichedDetails = focusedDetails,
                            headerHeight = heroHeight,
                            headerScale = headerScale,
                            remainingMs = focusedRemainingMs,
                            activeProvider = activeProvider,
                            playFocusRequester = heroPlayFocusRequester,
                            onPlayClick = { onOpenMedia(activeHeroMedia) },
                            onInfoClick = { onOpenMedia(activeHeroMedia) }
                        )
                    } else if (state.isLoading) {
                        Row(
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                color = colors.accent,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Loading ${activeProvider?.name ?: "catalogs"}…",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            }
        }

        // Row 0 ("Latest Release" style 16:9 landscape row immediately under the hero)
        val firstRow = rows.firstOrNull()
        if (firstRow != null) {
            item(key = "first_${firstRow.providerId}_${firstRow.id}") {
                val firstVariant = if (customizeSettings.tvCardStyle == TvCardStyle.POSTER) {
                    TvHomeCardVariant.POSTER_RATED
                } else {
                    TvHomeCardVariant.LANDSCAPE_PILL
                }
                TvCatalogCarouselRow(
                    row = firstRow,
                    cardStyle = customizeSettings.tvCardStyle,
                    expandOnFocus = false,
                    posterScale = customizeSettings.tvPosterScale,
                    forcedVariant = firstVariant,
                    showProviderBadge = false,
                    homeManager = homeManager,
                    onFocusItem = {},
                    onOpenMedia = onOpenMedia,
                    onNearEnd = onLoadMoreService
                )
            }
        }

        // Continue Watching row (16:9 clean landscape cards with bottom-right pill + progress)
        if (selectedService == StreamingServiceFilter.ALL &&
            customizeSettings.tvShowWatchlistOnHome && continueWatching.isNotEmpty()
        ) {
            item(key = "tv_continue_watching") {
                TvLibraryContinueRow(
                    title = "Continue Watching",
                    posterScale = customizeSettings.tvPosterScale,
                    entries = continueWatching,
                    onFocusEntry = { entry ->
                        homeManager.onMediaFocused(entry.toMediaSummary(), entry.remainingPlaybackMs())
                    },
                    onClickEntry = { entry ->
                        onOpenMedia(entry.toMediaSummary())
                    }
                )
            }
        }

        // Row 1 ("Top 10" ranked poster row if available) & remaining rows + Network Hubs
        val remainingRows = rows.drop(1)
        val top10Row = remainingRows.firstOrNull()
        val afterTop10Rows = remainingRows.drop(1)

        if (top10Row != null) {
            item(key = "second_${top10Row.providerId}_${top10Row.id}") {
                val isRankedTitle = top10Row.title.contains("top", ignoreCase = true) ||
                    top10Row.title.contains("trending", ignoreCase = true) ||
                    top10Row.title.contains("popular", ignoreCase = true)
                val secondVariant = when {
                    isRankedTitle && top10Row.items.size >= 4 -> TvHomeCardVariant.POSTER_RANKED
                    customizeSettings.tvCardStyle == TvCardStyle.POSTER -> TvHomeCardVariant.POSTER_RATED
                    else -> TvHomeCardVariant.POSTER_RANKED
                }
                TvCatalogCarouselRow(
                    row = top10Row,
                    cardStyle = customizeSettings.tvCardStyle,
                    expandOnFocus = false,
                    posterScale = customizeSettings.tvPosterScale,
                    forcedVariant = secondVariant,
                    showProviderBadge = activeProvider == null,
                    homeManager = homeManager,
                    onFocusItem = {},
                    onOpenMedia = onOpenMedia,
                    onNearEnd = onLoadMoreService
                )
            }
        }

        // Network & Streaming Hubs Row
        if (customizeSettings.showStreamingServices) {
            item(key = "tv_network_hubs") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (selectedService == StreamingServiceFilter.ALL) {
                            "Network & Streaming"
                        } else {
                            "Network • ${selectedService.tvTitle()}"
                        },
                        fontSize = 18.sp,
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
                                        onFocused = { homeManager.onServiceBrandFocused(brand) },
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
                        homeManager.onMediaFocused(entry.toMediaSummary(), entry.remainingPlaybackMs())
                    },
                    onClickEntry = { entry ->
                        onOpenMedia(entry.toMediaSummary())
                    }
                )
            }
        }

        // Remaining Catalog Rows: Popular Movies landscape-with-meta rhythm followed by
        // 2:3 vertical posters with golden ★ rating badges & bottom "MOVIE   2026" + bold title
        itemsIndexed(
            items = afterTop10Rows,
            key = { idx, row -> "${row.providerId}_${row.id}_$idx" }
        ) { idxAfter, row ->
            val variant = when {
                row.title.contains("top 10", ignoreCase = true) -> TvHomeCardVariant.POSTER_RANKED
                customizeSettings.tvCardStyle == TvCardStyle.POSTER -> TvHomeCardVariant.POSTER_RATED
                idxAfter == 0 -> TvHomeCardVariant.LANDSCAPE_META
                else -> TvHomeCardVariant.POSTER_RATED
            }
            TvCatalogCarouselRow(
                row = row,
                cardStyle = customizeSettings.tvCardStyle,
                expandOnFocus = false,
                posterScale = customizeSettings.tvPosterScale,
                forcedVariant = variant,
                showProviderBadge = activeProvider == null,
                homeManager = homeManager,
                onFocusItem = {},
                onOpenMedia = onOpenMedia,
                onNearEnd = onLoadMoreService
            )
        }
    }
}

/**
 * New Full-Bleed Cinematic Spotlight TV Hero Header:
 * - Edge-to-edge tall widescreen hero backdrop with smooth Crossfade & subtle left/bottom gradients
 * - Integrated top `< Home` breadcrumb & Provider / Trailer Mute pills
 * - Uppercase eyebrow (`NOW STREAMING` / `FEATURED SERIES` / `FEATURED ANIME`)
 * - Title artwork logo or bold white display title
 * - Single-line metadata row: provider pill • type • genres • year • content rating • rating • runtime/seasons • `4K HDR`
 * - 3-line synopsis populated from provider + TMDB + Stremio addons
 * - Action row: `[ ▶ Play Movie / Play Episode / Resume ]`  `[ + Add / ✓ Added ]`  `( ⓘ )`
 * - Interactive D-pad frosted carousel dot bar (`━━ • • • • •`) to switch featured hero suggestions
 * - Automatic 7-second cursor dwell trailer playback directly inside the hero backdrop
 */
@Composable
private fun TvCinematicSpotlightHero(
    media: MediaSummary,
    enrichedDetails: MediaDetails?,
    directTrailerUrl: String?,
    headerHeight: Dp,
    headerScale: Float,
    rootBg: Color,
    remainingMs: Long? = null,
    activeProvider: ProviderOption? = null,
    providerCount: Int = 0,
    providerLoading: Boolean = false,
    showTopProvider: Boolean = false,
    onOpenSidebar: (() -> Unit)? = null,
    onOpenProviderPicker: () -> Unit = {},
    providerButtonFocusRequester: FocusRequester? = null,
    playFocusRequester: FocusRequester? = null,
    inWatchlist: Boolean = false,
    spotlightCount: Int = 0,
    activeSpotlightIndex: Int = 0,
    trailerDelaySec: Int = 7,
    isScrolling: Boolean = false,
    trailerMuted: Boolean = false,
    onToggleTrailerMute: () -> Unit = {},
    onTrailerPlayingChanged: (Boolean) -> Unit = {},
    onRequestMetadata: () -> Unit = {},
    onStepSpotlight: (Int) -> Unit = {},
    onSelectSpotlight: (Int) -> Unit = {},
    onPlayClick: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onInfoClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val uiScale = headerScale.coerceIn(0.80f, 1.24f)
    val textMetaScale = uiScale.coerceAtMost(1.12f)
    val mediaKey = "${media.providerId}:${media.id}"

    LaunchedEffect(mediaKey) {
        onRequestMetadata()
    }

    var trailerDwellReady by remember(mediaKey) { mutableStateOf(false) }
    var trailerPlaying by remember(mediaKey) { mutableStateOf(false) }
    var trailerFinished by remember(mediaKey) { mutableStateOf(false) }

    LaunchedEffect(mediaKey, isScrolling, trailerDelaySec, trailerFinished) {
        if (isScrolling || trailerFinished) {
            trailerDwellReady = false
            return@LaunchedEffect
        }
        trailerDwellReady = false
        delay(trailerDelaySec.coerceIn(2, 20) * 1000L)
        trailerDwellReady = true
    }

    LaunchedEffect(trailerPlaying, mediaKey) {
        onTrailerPlayingChanged(trailerPlaying)
    }

    val headers = enrichedDetails?.posterHeaders?.takeIf { it.isNotEmpty() } ?: media.posterHeaders
    val backdropUrl = enrichedDetails?.backdropUrl?.takeIf { it.isNotBlank() }
        ?: media.backdropUrl?.takeIf { it.isNotBlank() }
        ?: media.posterUrl
    val resolvedTitle = enrichedDetails?.title?.takeIf { it.isNotBlank() } ?: media.title
    val badgeIconUrl = activeProvider?.takeIf { it.providerId == media.providerId }?.iconUrl

    val candidateTrailerUrls = remember(enrichedDetails?.trailers, directTrailerUrl) {
        buildList {
            enrichedDetails?.trailers?.forEach { t ->
                if (t.url.isNotBlank()) add(t.url)
            }
            directTrailerUrl?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.distinct()
    }

    val textShadow = Shadow(
        color = Color.Black.copy(alpha = 0.78f),
        offset = Offset(0f, 2f),
        blurRadius = 10f
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(headerHeight)
            .background(rootBg)
    ) {
        Crossfade(
            targetState = backdropUrl,
            animationSpec = tween(durationMillis = 240),
            label = "tvCinematicHeroBackdrop",
            modifier = Modifier.fillMaxSize()
        ) { targetUrl ->
            val req = rememberKestrelTvImageRequest(
                url = targetUrl,
                headers = headers,
                width = TvHomeScreenManager.TV_HERO_BACKDROP_W,
                height = TvHomeScreenManager.TV_HERO_BACKDROP_H,
                fastScroll = false
            )
            if (req != null) {
                AsyncImage(
                    model = req,
                    contentDescription = resolvedTitle,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        if (trailerDwellReady && candidateTrailerUrls.isNotEmpty() && !trailerFinished) {
            key(mediaKey) {
                TrailerVideoLayer(
                    trailerUrls = candidateTrailerUrls,
                    active = !isScrolling,
                    muted = trailerMuted,
                    startDelayMs = 0L,
                    onPlayingChanged = { playing -> trailerPlaying = playing },
                    onFinished = {
                        trailerPlaying = false
                        trailerFinished = true
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xEC06080C),
                            0.28f to Color(0xBF06080C),
                            0.52f to Color(0x5806080C),
                            0.78f to Color(0x1606080C),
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
                            0.0f to Color(0x52000000),
                            0.22f to Color.Transparent,
                            0.62f to Color(0x2E06080C),
                            0.84f to Color(0xB806080C),
                            1.0f to rootBg
                        )
                    )
                )
        )

        if (onOpenSidebar != null || showTopProvider || trailerPlaying) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onOpenSidebar != null) {
                    TvTopBreadcrumbPill(
                        label = "Home",
                        icon = Icons.Outlined.Home,
                        onClick = onOpenSidebar
                    )
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AnimatedVisibility(
                        visible = trailerPlaying,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        var muteFocused by remember { mutableStateOf(false) }
                        Row(
                            modifier = Modifier
                                .onFocusChanged { muteFocused = it.isFocused || it.hasFocus }
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.06f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.24f),
                                    focusedBackground = Color.White,
                                    unfocusedBackground = Color.Black.copy(alpha = 0.54f),
                                    onClick = onToggleTrailerMute
                                )
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (trailerMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                                contentDescription = if (trailerMuted) "Unmute trailer" else "Mute trailer",
                                tint = if (muteFocused) Color.Black else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (trailerMuted) "Muted" else "Trailer",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (muteFocused) Color.Black else Color.White
                            )
                        }
                    }

                    if (showTopProvider) {
                        TvTopProviderSelectorPill(
                            activeProvider = activeProvider,
                            providerCount = providerCount,
                            isLoading = providerLoading,
                            onClick = onOpenProviderPicker,
                            focusRequester = providerButtonFocusRequester
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.64f)
                .padding(start = 32.dp, end = 16.dp, bottom = if (spotlightCount > 1) 44.dp else 26.dp),
            verticalArrangement = Arrangement.spacedBy((8f * textMetaScale).dp)
        ) {
            Crossfade(
                targetState = media to enrichedDetails,
                animationSpec = tween(durationMillis = 150),
                label = "tvCinematicHeroContentFade"
            ) { (heroItem, heroDet) ->
                val itemHeaders = heroDet?.posterHeaders?.takeIf { it.isNotEmpty() } ?: heroItem.posterHeaders
                val displayTitle = heroDet?.title?.takeIf { it.isNotBlank() } ?: heroItem.title
                val logoUrl = heroDet?.logoUrl?.takeIf { it.isNotBlank() }
                var logoFailed by remember(logoUrl) { mutableStateOf(false) }
                val rawLogoReq = rememberKestrelImageRequest(
                    logoUrl,
                    itemHeaders,
                    TvHomeScreenManager.TV_HERO_LOGO_W,
                    TvHomeScreenManager.TV_HERO_LOGO_H
                )
                val logoReq = if (!logoFailed) rawLogoReq else null

                val eyebrowText = when (heroItem.type) {
                    MediaType.TV_SERIES, MediaType.OVA -> "FEATURED SERIES"
                    MediaType.ANIME -> "FEATURED ANIME"
                    MediaType.LIVE -> "LIVE NOW"
                    else -> "NOW STREAMING"
                }

                val typeLabel = heroItem.tvTypeLabel()
                val genreNames = (heroDet?.tags?.takeIf { it.isNotEmpty() } ?: heroItem.genres)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .take(2)
                val yearText = (heroDet?.year ?: heroItem.year)?.toString()
                val seasonCount = heroDet?.seasons?.size ?: 0
                val durationOrSeasons = when {
                    remainingMs != null && remainingMs > 60_000L -> formatTvRemainingTime(remainingMs)
                    seasonCount > 1 -> "$seasonCount Seasons"
                    seasonCount == 1 -> "1 Season"
                    else -> heroDet?.durationMinutes
                        ?.takeIf { it > 0 }
                        ?.let { mins -> if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m" }
                }
                val certBadge = heroDet?.contentRating?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.US)
                    ?: heroItem.qualityLabel?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.US)
                val displayRating = heroDet?.rating?.takeIf { it > 0.0 } ?: heroItem.rating?.takeIf { it > 0.0 }

                val metaParts = buildList {
                    add(typeLabel)
                    addAll(genreNames)
                    yearText?.let { add(it) }
                    durationOrSeasons?.let { add(it) }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy((8f * textMetaScale).dp)
                ) {
                    Text(
                        text = eyebrowText,
                        fontSize = (11.5f * textMetaScale).sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.0.sp,
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 1,
                        style = TextStyle(shadow = textShadow)
                    )

                    if (logoReq != null) {
                        AsyncImage(
                            model = logoReq,
                            contentDescription = displayTitle,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.CenterStart,
                            onError = { logoFailed = true },
                            modifier = Modifier
                                .widthIn(max = 330.dp * uiScale)
                                .heightIn(min = 38.dp * uiScale, max = 72.dp * uiScale)
                        )
                    } else {
                        Text(
                            text = displayTitle,
                            fontSize = (34f * uiScale).sp,
                            lineHeight = (38f * uiScale).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(shadow = textShadow)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val iconReq = rememberKestrelImageRequest(badgeIconUrl, emptyMap(), 48, 48)
                        if (iconReq != null) {
                            AsyncImage(
                                model = iconReq,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                            )
                        }
                        Text(
                            text = metaParts.joinToString(" • "),
                            fontSize = (13f * textMetaScale).sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.94f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                            style = TextStyle(shadow = textShadow)
                        )
                        if (certBadge != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.White.copy(alpha = 0.90f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = certBadge,
                                    fontSize = (9.5f * textMetaScale).sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.Black,
                                    maxLines = 1
                                )
                            }
                        }
                        if (LocalTvHomeCustomize.current.tvShowOverallRatings && displayRating != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Star,
                                    contentDescription = null,
                                    tint = Color(0xFFF5C518),
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = String.format(Locale.US, "%.1f", displayRating),
                                    fontSize = (13f * textMetaScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    style = TextStyle(shadow = textShadow)
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "4K",
                                fontSize = (10.5f * textMetaScale).sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                style = TextStyle(shadow = textShadow)
                            )
                            Text(
                                text = "HDR",
                                fontSize = (10.5f * textMetaScale).sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = colors.accent,
                                style = TextStyle(shadow = textShadow)
                            )
                        }
                    }

                    val plotText = heroDet?.plot?.trim()?.takeIf { it.isNotEmpty() }
                    if (plotText != null) {
                        Text(
                            text = plotText,
                            fontSize = (13f * textMetaScale).sp,
                            lineHeight = (18.5f * textMetaScale).sp,
                            fontWeight = FontWeight.Normal,
                            color = Color.White.copy(alpha = 0.88f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.70f),
                                    offset = Offset(0f, 1.5f),
                                    blurRadius = 6f
                                )
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val playLabel = when {
                    remainingMs != null && remainingMs > 60_000L -> "Resume"
                    media.type == MediaType.TV_SERIES || media.type == MediaType.ANIME || media.type == MediaType.OVA ->
                        "Play Episode"
                    media.type == MediaType.MOVIE -> "Play Movie"
                    else -> "Play Now"
                }

                Row(
                    modifier = Modifier
                        .onPreviewKeyEvent { ev ->
                            if (spotlightCount > 1 && ev.type == KeyEventType.KeyUp && ev.key == Key.DirectionLeft) {
                                onStepSpotlight(-1)
                                true
                            } else {
                                false
                            }
                        }
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.07f,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = Color.White,
                            focusedBorderWidth = 2.5.dp,
                            unfocusedBorderWidth = 1.dp,
                            focusedBackground = Color.White,
                            unfocusedBackground = Color.White,
                            focusRequester = playFocusRequester,
                            onClick = onPlayClick
                        )
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color(0xFF141519),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = playLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF141519),
                        maxLines = 1
                    )
                }

                var addFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .onFocusChanged { addFocused = it.isFocused || it.hasFocus }
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.06f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = if (inWatchlist) colors.accent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.24f),
                            focusedBackground = Color.White,
                            unfocusedBackground = Color(0x8A281A20),
                            onClick = onToggleWatchlist
                        )
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    val addTint = if (addFocused) Color(0xFF141519) else Color.White
                    Icon(
                        imageVector = if (inWatchlist) Icons.Outlined.Check else Icons.Outlined.Add,
                        contentDescription = null,
                        tint = if (inWatchlist && !addFocused) colors.accent else addTint,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (inWatchlist) "Added" else "Add",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = addTint,
                        maxLines = 1
                    )
                }

                var infoFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .onFocusChanged { infoFocused = it.isFocused || it.hasFocus }
                        .onPreviewKeyEvent { ev ->
                            if (spotlightCount > 1 && ev.type == KeyEventType.KeyUp && ev.key == Key.DirectionRight) {
                                onStepSpotlight(1)
                                true
                            } else {
                                false
                            }
                        }
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.08f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.24f),
                            focusedBackground = Color.White,
                            unfocusedBackground = Color(0x8A281A20),
                            onClick = onInfoClick
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "Details",
                        tint = if (infoFocused) Color(0xFF141519) else Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        if (spotlightCount > 1) {
            var dotsFocused by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp)
                    .onFocusChanged { dotsFocused = it.isFocused || it.hasFocus }
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyUp) {
                            when (ev.key) {
                                Key.DirectionLeft -> {
                                    onStepSpotlight(-1)
                                    true
                                }
                                Key.DirectionRight -> {
                                    onStepSpotlight(1)
                                    true
                                }
                                else -> false
                            }
                        } else {
                            false
                        }
                    }
                    .tvFocusable(
                        shape = CircleShape,
                        focusedScale = 1.06f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                        focusedBackground = Color.Black.copy(alpha = 0.72f),
                        unfocusedBackground = Color.Black.copy(alpha = 0.44f),
                        onClick = { onStepSpotlight(1) }
                    )
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (i in 0 until spotlightCount) {
                    val isActive = i == activeSpotlightIndex
                    val dotWidth by animateDpAsState(
                        targetValue = if (isActive) 22.dp else 6.dp,
                        animationSpec = spring(),
                        label = "heroDotWidth_$i"
                    )
                    Box(
                        modifier = Modifier
                            .width(dotWidth)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isActive -> Color.White
                                    dotsFocused -> Color.White.copy(alpha = 0.52f)
                                    else -> Color.White.copy(alpha = 0.34f)
                                }
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onSelectSpotlight(i) }
                            )
                    )
                }
            }
        }
    }
}

/**
 * Framed Rounded TV Cinema Hero Card:
 * - Crisp rounded-rectangle container with thin light border sitting neatly below the top controls
 * - Full-bleed smoothly crossfaded backdrop with cinematic left-to-right & bottom scrims
 * - Subtle top-right source/provider watermark inside the card
 * - Bottom-left Title Logo (or clean crisp white title fallback when no logo is available)
 * - Single-line metadata row: Type • Genres • Year • Runtime • Cert/Status • [IMDb] Score
 * - Up to 3-line synopsis (enriched real metadata first, falling back to provider synopsis)
 * - Exact two pill CTAs: `[ ▶ Play ]` (solid white pill) and `[ ⓘ More Info ]` (frosted grey pill)
 *   with crisp theme-accent (red) D-Pad focus rings
 */
@Composable
private fun TvModernCinemaHero(
    media: MediaSummary,
    enrichedDetails: MediaDetails?,
    headerHeight: Dp,
    headerScale: Float,
    remainingMs: Long? = null,
    activeProvider: ProviderOption? = null,
    sourceBadgeText: String? = null,
    playFocusRequester: FocusRequester? = null,
    onPlayClick: () -> Unit,
    onInfoClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val uiScale = headerScale.coerceIn(0.80f, 1.24f)
    val textMetaScale = uiScale.coerceAtMost(1.12f)
    val cardShape = RoundedCornerShape(22.dp)
    val headers = enrichedDetails?.posterHeaders?.takeIf { it.isNotEmpty() } ?: media.posterHeaders
    val backdropUrl = enrichedDetails?.backdropUrl?.takeIf { it.isNotBlank() }
        ?: media.backdropUrl?.takeIf { it.isNotBlank() }
        ?: media.posterUrl
    val resolvedTitle = enrichedDetails?.title?.takeIf { it.isNotBlank() } ?: media.title
    val badgeName = sourceBadgeText?.takeIf { it.isNotBlank() }
        ?: media.providerName.takeIf { it.isNotBlank() }
        ?: activeProvider?.name?.takeIf { it.isNotBlank() }
    val badgeIconUrl = activeProvider?.takeIf { it.providerId == media.providerId }?.iconUrl

    val textShadow = Shadow(
        color = Color.Black.copy(alpha = 0.72f),
        offset = Offset(0f, 2f),
        blurRadius = 8f
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .height(headerHeight)
            .clip(cardShape)
            .background(Color(0xFF0A0C10))
            .border(1.5.dp, Color.White.copy(alpha = 0.72f), cardShape)
    ) {
        // Full-bleed smoothly crossfaded backdrop inside the rounded card
        Crossfade(
            targetState = backdropUrl,
            animationSpec = tween(durationMillis = 150),
            label = "tvModernHeroBackdrop",
            modifier = Modifier.fillMaxSize()
        ) { targetUrl ->
            val req = rememberKestrelTvImageRequest(
                url = targetUrl,
                headers = headers,
                width = TvHomeScreenManager.TV_HERO_BACKDROP_W,
                height = TvHomeScreenManager.TV_HERO_BACKDROP_H,
                fastScroll = false
            )
            if (req != null) {
                AsyncImage(
                    model = req,
                    contentDescription = resolvedTitle,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Left-to-right scrim keeping the right artwork open while ensuring razor-sharp left text
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xD905070A),
                            0.30f to Color(0xAD05070A),
                            0.56f to Color(0x4D05070A),
                            0.80f to Color(0x1405070A),
                            1.0f to Color.Transparent
                        )
                    )
                )
        )

        // Subtle vertical gradient anchoring the bottom metadata & pill buttons
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x24000000),
                            0.46f to Color.Transparent,
                            0.78f to Color(0x5C05070A),
                            1.0f to Color(0xB805070A)
                        )
                    )
                )
        )

        // Subtle top-right source / provider watermark inside the hero frame
        if (badgeName != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 18.dp, end = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                val iconReq = rememberKestrelImageRequest(badgeIconUrl, emptyMap(), 64, 64)
                if (iconReq != null) {
                    AsyncImage(
                        model = iconReq,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(18.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
                Text(
                    text = badgeName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.90f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(shadow = textShadow)
                )
            }
        }

        // Bottom-left Title Logo / White Name + Metadata Line + Synopsis + Action Pills
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.62f)
                .padding(start = 28.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy((9f * textMetaScale).dp)
        ) {
            Crossfade(
                targetState = media to enrichedDetails,
                animationSpec = tween(durationMillis = 120),
                label = "tvHeroContentFade"
            ) { (heroItem, heroDet) ->
                val itemHeaders = heroDet?.posterHeaders?.takeIf { it.isNotEmpty() } ?: heroItem.posterHeaders
                val displayTitle = heroDet?.title?.takeIf { it.isNotBlank() } ?: heroItem.title
                val logoUrl = heroDet?.logoUrl?.takeIf { it.isNotBlank() }
                var logoFailed by remember(logoUrl) { mutableStateOf(false) }
                val rawLogoReq = rememberKestrelImageRequest(
                    logoUrl,
                    itemHeaders,
                    TvHomeScreenManager.TV_HERO_LOGO_W,
                    TvHomeScreenManager.TV_HERO_LOGO_H
                )
                val logoReq = if (!logoFailed) rawLogoReq else null

                val typeLabel = heroItem.tvTypeLabel()
                val genreNames = (heroDet?.tags?.takeIf { it.isNotEmpty() } ?: heroItem.genres)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .take(2)
                val yearText = (heroDet?.year ?: heroItem.year)?.toString()
                val durationOrRemaining = when {
                    remainingMs != null && remainingMs > 60_000L -> formatTvRemainingTime(remainingMs)
                    else -> heroDet?.durationMinutes
                        ?.takeIf { it > 0 }
                        ?.let { mins -> if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m" }
                }
                val certOrStatus = heroDet?.contentRating?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.US)
                    ?: heroDet?.showStatus?.trim()?.takeIf { it.isNotEmpty() }?.let { status ->
                        if (status.equals("Returning Series", ignoreCase = true)) {
                            "CONTINUING"
                        } else {
                            status.uppercase(Locale.US)
                        }
                    }
                    ?: heroItem.qualityLabel?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.US)
                val displayRating = heroDet?.rating?.takeIf { it > 0.0 } ?: heroItem.rating?.takeIf { it > 0.0 }

                val metaParts = buildList {
                    add(typeLabel)
                    addAll(genreNames)
                    yearText?.let { add(it) }
                    durationOrRemaining?.let { add(it) }
                    certOrStatus?.let { add(it) }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy((8f * textMetaScale).dp)
                ) {
                    // 1. Title Logo artwork or crisp white display title fallback
                    if (logoReq != null) {
                        AsyncImage(
                            model = logoReq,
                            contentDescription = displayTitle,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.CenterStart,
                            onError = { logoFailed = true },
                            modifier = Modifier
                                .widthIn(max = 350.dp * uiScale)
                                .heightIn(min = 40.dp * uiScale, max = 76.dp * uiScale)
                        )
                    } else {
                        Text(
                            text = displayTitle.uppercase(Locale.US),
                            fontSize = (36f * uiScale).sp,
                            lineHeight = (40f * uiScale).sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 3.2.sp,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(shadow = textShadow)
                        )
                    }

                    // 2. Single-line Metadata Row: Movie • Drama • 2026 • 2h 6m • PG • [IMDb] 7.5
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = metaParts.joinToString("  •  "),
                            fontSize = (13.5f * textMetaScale).sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.94f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                            style = TextStyle(shadow = textShadow)
                        )

                        if (LocalTvHomeCustomize.current.tvShowOverallRatings && displayRating != null) {
                            Text(
                                text = "•",
                                fontSize = (13.5f * textMetaScale).sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.80f),
                                maxLines = 1
                            )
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
                                        fontSize = (10f * textMetaScale).sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.Black,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    text = String.format(Locale.US, "%.1f", displayRating),
                                    fontSize = (13.5f * textMetaScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    style = TextStyle(shadow = textShadow)
                                )
                            }
                        }
                    }

                    // 3. Concise 3-line Synopsis (enriched real synopsis or provider synopsis fallback)
                    val plotText = heroDet?.plot?.trim()?.takeIf { it.isNotEmpty() }
                    if (plotText != null) {
                        Text(
                            text = plotText,
                            fontSize = (13.5f * textMetaScale).sp,
                            lineHeight = (19f * textMetaScale).sp,
                            fontWeight = FontWeight.Normal,
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.65f),
                                    offset = Offset(0f, 1.5f),
                                    blurRadius = 6f
                                )
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // 4. Exact Action Pills Row: [ ▶ Play ]  [ ⓘ More Info ]
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val playLabel = if (remainingMs != null && remainingMs > 60_000L) "Resume" else "Play"

                // Primary Solid White Play Pill with crimson/theme accent focus ring
                Row(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.07f,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = Color.White,
                            focusedBorderWidth = 3.dp,
                            unfocusedBorderWidth = 1.dp,
                            focusedBackground = Color.White,
                            unfocusedBackground = Color.White,
                            focusRequester = playFocusRequester,
                            onClick = onPlayClick
                        )
                        .padding(horizontal = 26.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color(0xFF141519),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = playLabel,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF141519),
                        maxLines = 1
                    )
                }

                // Secondary Frosted Grey More Info Pill with crimson/theme accent focus ring
                var infoFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .onFocusChanged { infoFocused = it.isFocused || it.hasFocus }
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.06f,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                            focusedBorderWidth = 3.dp,
                            unfocusedBorderWidth = 1.dp,
                            focusedBackground = Color.White,
                            unfocusedBackground = Color.White.copy(alpha = 0.28f),
                            onClick = onInfoClick
                        )
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val infoTint = if (infoFocused) Color(0xFF141519) else Color.White
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = infoTint,
                        modifier = Modifier.size(19.dp)
                    )
                    Text(
                        text = "More Info",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = infoTint,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * TV Layout 2: Classic Top Bar (Netflix-Style Billboard + Provider Selector + Expand-on-Focus Cards)
 */
@Composable
private fun TvHomeClassicBillboardLayout(
    state: HomeUiState,
    activeProvider: ProviderOption?,
    customizeSettings: AppCustomizeSettings,
    rows: List<CatalogRow>,
    continueWatching: List<LibraryEntry>,
    watchlist: List<LibraryEntry>,
    spotlightItems: List<MediaSummary>,
    defaultContinueEntry: LibraryEntry?,
    homeManager: TvHomeScreenManager,
    rootBg: Color,
    providerButtonFocusRequester: FocusRequester,
    heroTrailerMuted: Boolean,
    onToggleHeroTrailerMute: () -> Unit,
    onHeroTrailerPlayingChanged: (Boolean) -> Unit,
    onRequestHeroMetadata: (MediaSummary) -> Unit,
    onToggleWatchlist: (MediaSummary, MediaDetails?) -> Unit,
    onOpenProviderPicker: () -> Unit,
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
        if (customizeSettings.tvNetflixStyleHome) {
            item(key = "tv_classic_billboard") {
                val activeHeroMedia = homeManager.resolveActiveHeroMedia(
                    spotlightItems = spotlightItems,
                    defaultContinueEntry = defaultContinueEntry,
                    filteredRows = rows
                )
                val focusedDetails = activeHeroMedia?.let { state.heroDetails[heroKey(it)] }
                val directTrailerUrl = activeHeroMedia?.let { state.heroTrailers[heroKey(it)] }
                val focusedRemainingMs = homeManager.resolveEffectiveRemainingMs(
                    activeHeroMedia = activeHeroMedia,
                    defaultContinueEntry = defaultContinueEntry
                )
                if (customizeSettings.tvHomeHeaderStyle == TvHomeHeaderStyle.CINEMATIC_HERO && activeHeroMedia != null) {
                    val inWatchlist = watchlist.any {
                        it.mediaId == activeHeroMedia.id && it.providerId == activeHeroMedia.providerId
                    }
                    TvCinematicSpotlightHero(
                        media = activeHeroMedia,
                        enrichedDetails = focusedDetails,
                        directTrailerUrl = directTrailerUrl,
                        headerHeight = 368.dp * headerScale.coerceIn(0.75f, 1.30f),
                        headerScale = headerScale,
                        rootBg = rootBg,
                        remainingMs = focusedRemainingMs,
                        activeProvider = activeProvider,
                        providerCount = state.providers.size,
                        providerLoading = state.isLoading,
                        showTopProvider = customizeSettings.showProviderButton && state.providers.isNotEmpty(),
                        onOpenSidebar = null,
                        onOpenProviderPicker = onOpenProviderPicker,
                        providerButtonFocusRequester = providerButtonFocusRequester,
                        playFocusRequester = null,
                        inWatchlist = inWatchlist,
                        spotlightCount = spotlightItems.size,
                        activeSpotlightIndex = homeManager.spotlightIndex,
                        trailerDelaySec = customizeSettings.tvTrailerDelaySec,
                        isScrolling = homeManager.isRapidScrolling,
                        trailerMuted = heroTrailerMuted,
                        onToggleTrailerMute = onToggleHeroTrailerMute,
                        onTrailerPlayingChanged = onHeroTrailerPlayingChanged,
                        onRequestMetadata = { onRequestHeroMetadata(activeHeroMedia) },
                        onStepSpotlight = { delta ->
                            homeManager.stepSpotlight(delta, spotlightItems.size)
                            spotlightItems.getOrNull(homeManager.spotlightIndex)?.let { nextItem ->
                                onRequestHeroMetadata(nextItem)
                            }
                        },
                        onSelectSpotlight = { idx ->
                            homeManager.selectSpotlight(idx, spotlightItems.size)
                            spotlightItems.getOrNull(homeManager.spotlightIndex)?.let { nextItem ->
                                onRequestHeroMetadata(nextItem)
                            }
                        },
                        onPlayClick = { onOpenMedia(activeHeroMedia) },
                        onToggleWatchlist = { onToggleWatchlist(activeHeroMedia, focusedDetails) },
                        onInfoClick = { onOpenMedia(activeHeroMedia) }
                    )
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (customizeSettings.showProviderButton && state.providers.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TvTopProviderSelectorPill(
                                    activeProvider = activeProvider,
                                    providerCount = state.providers.size,
                                    isLoading = state.isLoading,
                                    onClick = onOpenProviderPicker,
                                    focusRequester = providerButtonFocusRequester
                                )
                            }
                        }
                        if (activeHeroMedia != null) {
                            TvModernCinemaHero(
                                media = activeHeroMedia,
                                enrichedDetails = focusedDetails,
                                headerHeight = 310.dp * headerScale.coerceIn(0.75f, 1.30f),
                                headerScale = headerScale,
                                remainingMs = focusedRemainingMs,
                                activeProvider = activeProvider,
                                onPlayClick = { onOpenMedia(activeHeroMedia) },
                                onInfoClick = { onOpenMedia(activeHeroMedia) }
                            )
                        }
                    }
                }
            }
        } else if (customizeSettings.showProviderButton && state.providers.isNotEmpty()) {
            item(key = "tv_classic_provider_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TvTopProviderSelectorPill(
                        activeProvider = activeProvider,
                        providerCount = state.providers.size,
                        isLoading = state.isLoading,
                        onClick = onOpenProviderPicker,
                        focusRequester = providerButtonFocusRequester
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
                        homeManager.onMediaFocused(entry.toMediaSummary(), entry.remainingPlaybackMs())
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
                    homeManager = homeManager,
                    onFocusItem = { item ->
                        activeRowFocusedItem = item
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
                                match.tvTypeLabel(),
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
 * TV Layout 3: Grid Discovery (High-density multi-column catalog grid with quick filter pills & provider picker)
 */
@Composable
private fun TvHomeGridDiscoveryLayout(
    state: HomeUiState,
    activeProvider: ProviderOption?,
    posterScale: Float,
    rows: List<CatalogRow>,
    activeFilter: HomeFeedFilter,
    selectedService: StreamingServiceFilter,
    serviceLoading: Boolean,
    rootBg: Color,
    providerButtonFocusRequester: FocusRequester,
    onOpenProviderPicker: () -> Unit,
    onLoadMore: () -> Unit,
    onSelectFilter: (HomeFeedFilter) -> Unit,
    onSelectService: (StreamingServiceFilter) -> Unit,
    onSelectProvider: (String?) -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val openSidebar = LocalTvOpenSidebar.current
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (openSidebar != null) {
                    TvTopBreadcrumbPill(
                        label = "Home",
                        icon = Icons.Outlined.Home,
                        onClick = openSidebar
                    )
                }
                Text(
                    text = "Discover Catalog",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.providers.isNotEmpty()) {
                    TvTopProviderSelectorPill(
                        activeProvider = activeProvider,
                        providerCount = state.providers.size,
                        isLoading = state.isLoading,
                        onClick = onOpenProviderPicker,
                        focusRequester = providerButtonFocusRequester
                    )
                }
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
                        forcedVariant = TvHomeCardVariant.POSTER_RATED,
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
 * home). Back returns to the home page.
 */
@Composable
private fun TvServicePage(
    service: StreamingServiceFilter,
    state: HomeUiState,
    cardStyle: TvCardStyle,
    posterScale: Float,
    tvHeaderScale: Float,
    rootBg: Color,
    onRequestHeroDetails: (MediaSummary) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onBackToHome: () -> Unit,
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
            delay(180L)
        }
        onRequestHeroDetails(target)
    }

    val firstItemFocus = remember { FocusRequester() }

    LaunchedEffect(hasContent) {
        if (hasContent) {
            delay(150L)
            try {
                firstItemFocus.requestFocus()
            } catch (_: Exception) {
                // Not attached yet
            }
        }
    }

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
    val heroHeight = 278.dp * headerScale.coerceIn(0.75f, 1.28f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(rootBg),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvTopBreadcrumbPill(
                label = service.tvTitle(),
                icon = Icons.Outlined.Home,
                onClick = onBackToHome
            )
        }

        if (effectiveFocused != null) {
            TvModernCinemaHero(
                media = effectiveFocused,
                enrichedDetails = effectiveDetails,
                headerHeight = heroHeight,
                headerScale = headerScale,
                sourceBadgeText = service.tvTitle(),
                onPlayClick = { onOpenMedia(effectiveFocused) },
                onInfoClick = { onOpenMedia(effectiveFocused) }
            )
        } else {
            val cardShape = RoundedCornerShape(22.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .height(heroHeight)
                    .clip(cardShape)
                    .background(Color(0xFF0A0C10))
                    .border(1.5.dp, Color.White.copy(alpha = 0.72f), cardShape)
            ) {
                if (brand != null) {
                    Image(
                        painter = painterResource(brand.logoRes),
                        contentDescription = brand.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color(0xD905070A),
                                    0.32f to Color(0xAD05070A),
                                    0.58f to Color(0x4505070A),
                                    0.82f to Color.Transparent,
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
                                    0.0f to Color(0x24000000),
                                    0.50f to Color.Transparent,
                                    1.0f to Color(0xB805070A)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(0.56f)
                        .padding(start = 28.dp, end = 16.dp, bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = service.tvTitle().uppercase(Locale.US),
                        fontSize = (32f * headerScale.coerceIn(0.82f, 1.25f)).sp,
                        lineHeight = (36f * headerScale.coerceIn(0.82f, 1.25f)).sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 3.sp,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Browse ${service.tvTitle()} ${brand?.hint ?: "titles"}",
                        fontSize = (13.5f * headerScale.coerceIn(0.85f, 1.15f)).sp,
                        color = Color.White.copy(alpha = 0.86f)
                    )
                }
            }
        }

        when {
            isFeed && feedItems.isNotEmpty() -> {
                val safeScale = posterScale.coerceIn(0.75f, 1.45f)
                val minCell = (if (cardStyle == TvCardStyle.LANDSCAPE) 210.dp else 145.dp) * safeScale
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = minCell),
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    gridItemsIndexed(
                        items = feedItems,
                        key = { idx, item -> "${item.providerId}:${item.id}_$idx" }
                    ) { idx, item ->
                        TvMediaCard(
                            item = item,
                            isLandscape = cardStyle == TvCardStyle.LANDSCAPE,
                            expandOnFocus = false,
                            posterScale = posterScale,
                            forcedVariant = if (cardStyle == TvCardStyle.LANDSCAPE) {
                                TvHomeCardVariant.LANDSCAPE_META
                            } else {
                                TvHomeCardVariant.POSTER_RATED
                            },
                            focusRequester = if (idx == 0) firstItemFocus else null,
                            onFocused = { focusedItem = item },
                            onClick = { onOpenMedia(item) }
                        )
                    }
                    if (feed?.loadingMore == true) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "service_loading_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = colors.accent,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    }
                }
            }

            !isFeed && animeRows.isNotEmpty() -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    itemsIndexed(
                        items = animeRows,
                        key = { idx, row -> "${row.providerId}_${row.id}_$idx" }
                    ) { rowIdx, row ->
                        TvCatalogCarouselRow(
                            row = row,
                            cardStyle = cardStyle,
                            posterScale = posterScale,
                            expandOnFocus = false,
                            forcedVariant = if (cardStyle == TvCardStyle.POSTER) {
                                TvHomeCardVariant.POSTER_RATED
                            } else {
                                TvHomeCardVariant.LANDSCAPE_META
                            },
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
    forcedVariant: TvHomeCardVariant? = null,
    showProviderBadge: Boolean = true,
    homeManager: TvHomeScreenManager? = null,
    onFocusItem: (MediaSummary) -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    onNearEnd: () -> Unit = {},
    firstItemFocus: FocusRequester? = null
) {
    val colors = KestrelTheme.colors
    val isLandscape = cardStyle == TvCardStyle.LANDSCAPE
    val displayItems = remember(row.items, forcedVariant) {
        if (forcedVariant == TvHomeCardVariant.POSTER_RANKED) row.items.take(10) else row.items
    }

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
            val showCatType = LocalTvHomeCustomize.current.tvShowCatalogType
            if (showCatType && showProviderBadge && row.providerName.isNotBlank()) {
                Text(
                    text = "• ${row.providerName}",
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(
                if (forcedVariant == TvHomeCardVariant.POSTER_RANKED) 18.dp else 14.dp
            )
        ) {
            val cardContentType = forcedVariant?.name ?: if (isLandscape) "legacy_land" else "legacy_port"
            val rowIsLandscape = forcedVariant == TvHomeCardVariant.LANDSCAPE_PILL ||
                forcedVariant == TvHomeCardVariant.LANDSCAPE_META ||
                (forcedVariant == null && isLandscape)
            itemsIndexed(
                items = displayItems,
                key = { idx, item -> "${row.id}_${item.id}_$idx" },
                contentType = { _, _ -> cardContentType }
            ) { idx, item ->
                if (idx >= displayItems.size - 6) {
                    LaunchedEffect(displayItems.size) { onNearEnd() }
                }
                TvMediaCard(
                    item = item,
                    isLandscape = isLandscape,
                    expandOnFocus = expandOnFocus,
                    posterScale = posterScale,
                    forcedVariant = forcedVariant,
                    rankNumber = if (forcedVariant == TvHomeCardVariant.POSTER_RANKED) idx + 1 else null,
                    fastScroll = homeManager?.isRapidScrolling == true,
                    focusRequester = if (idx == 0) firstItemFocus else null,
                    onFocused = {
                        homeManager?.onMediaFocused(
                            item = item,
                            remainingMs = null,
                            rowId = row.id,
                            rowItems = displayItems,
                            itemIndex = idx,
                            isLandscape = rowIsLandscape
                        )
                        onFocusItem(item)
                    },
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
    forcedVariant: TvHomeCardVariant? = null,
    rankNumber: Int? = null,
    fastScroll: Boolean = false,
    focusRequester: FocusRequester? = null,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val homeCustomize = LocalTvHomeCustomize.current
    val cornerRadius = homeCustomize.tvPosterCornerRadius.radiusDp.dp
    val showRatings = homeCustomize.tvShowOverallRatings
    val depthEffect = homeCustomize.tvCardDepthEffect
    val scale = posterScale.coerceIn(0.75f, 1.45f)
    var focused by remember { mutableStateOf(false) }

    // Modern Home variants vs Classic/Legacy variants
    if (forcedVariant != null) {
        if (forcedVariant == TvHomeCardVariant.POSTER_RANKED && rankNumber != null) {
            val posterW = 138.dp * scale
            val posterH = 204.dp * scale
            val numGutter = (if (rankNumber >= 10) 50.dp else 36.dp) * scale
            val req = rememberKestrelTvImageRequest(
                url = item.posterUrl,
                headers = item.posterHeaders,
                width = TvHomeScreenManager.TV_POSTER_W,
                height = TvHomeScreenManager.TV_POSTER_H,
                fastScroll = fastScroll
            )

            Column(
                modifier = Modifier.width(posterW + numGutter),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(posterH)
                ) {
                    // Stylized large Top-10 rank numeral behind/beside the left edge of the poster
                    Text(
                        text = rankNumber.toString(),
                        fontSize = (if (rankNumber >= 10) 72f else 84f * scale.coerceAtMost(1.18f)).sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White.copy(alpha = if (focused) 0.96f else 0.72f),
                        style = TextStyle(
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.85f),
                                offset = Offset(3f, 4f),
                                blurRadius = 12f
                            )
                        ),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .offset(x = (-2).dp, y = 10.dp)
                    )

                    // Poster Card shifted right to showcase the rank numeral
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .width(posterW)
                            .height(posterH)
                            .onFocusChanged { focused = it.isFocused || it.hasFocus }
                            .tvFocusable(
                                shape = RoundedCornerShape(cornerRadius),
                                focusedScale = 1.05f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = Color.White.copy(alpha = if (depthEffect) 0.22f else 0.10f),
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
                                            0.58f to Color.Transparent,
                                            1.0f to Color.Black.copy(alpha = 0.56f)
                                        )
                                    )
                                )
                        )
                        item.rating?.takeIf { it > 0.0 }?.let { rating ->
                            TvPosterStarBadge(
                                rating = rating,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(7.dp)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.padding(start = numGutter),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = item.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.genres.take(2).joinToString(" & ").ifEmpty { item.tvTypeLabel() },
                        fontSize = 11.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            return
        }

        val useLandscape = forcedVariant == TvHomeCardVariant.LANDSCAPE_PILL ||
            forcedVariant == TvHomeCardVariant.LANDSCAPE_META
        var expandedToBackdrop by remember(item.id) { mutableStateOf(false) }
        LaunchedEffect(focused, homeCustomize.tvExpandFocusedPosterToBackdrop, homeCustomize.tvBackdropExpandDelaySec) {
            if (!useLandscape && focused && homeCustomize.tvExpandFocusedPosterToBackdrop) {
                delay(homeCustomize.tvBackdropExpandDelaySec.coerceIn(1, 10) * 1000L)
                expandedToBackdrop = true
            } else {
                expandedToBackdrop = false
            }
        }
        val targetCardWidth = when {
            useLandscape -> 244.dp * scale
            expandedToBackdrop -> 276.dp * scale
            else -> 148.dp * scale
        }
        val cardWidth by animateDpAsState(
            targetValue = targetCardWidth,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = 360f),
            label = "tvPosterExpandBackdrop"
        )
        val cardHeight = if (useLandscape) 137.dp * scale else 216.dp * scale
        val imageUrl = if (useLandscape || expandedToBackdrop) {
            item.backdropUrl?.takeIf { it.isNotBlank() } ?: item.posterUrl
        } else {
            item.posterUrl
        }
        val req = rememberKestrelTvImageRequest(
            url = imageUrl,
            headers = item.posterHeaders,
            width = if (useLandscape || expandedToBackdrop) TvHomeScreenManager.TV_LANDSCAPE_W else TvHomeScreenManager.TV_POSTER_W,
            height = if (useLandscape || expandedToBackdrop) TvHomeScreenManager.TV_LANDSCAPE_H else TvHomeScreenManager.TV_POSTER_H,
            fastScroll = fastScroll
        )

        Column(
            modifier = Modifier.width(cardWidth),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cardHeight)
                    .onFocusChanged { focused = it.isFocused || it.hasFocus }
                    .tvFocusable(
                        shape = RoundedCornerShape(cornerRadius),
                        focusedScale = 1.05f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = Color.White.copy(alpha = if (depthEffect) 0.22f else 0.08f),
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

                // Subtle bottom dark edge for clean badge contrast
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.55f to Color.Transparent,
                                    1.0f to Color.Black.copy(alpha = 0.58f)
                                )
                            )
                        )
                )

                if (forcedVariant == TvHomeCardVariant.LANDSCAPE_PILL) {
                    // Bottom-right pill on landscape card (`Movie`, `Series`, `4K`, `HD`)
                    val cornerTag = item.qualityLabel?.takeIf { it.isNotBlank() } ?: item.tvTypeLabel()
                    Text(
                        text = cornerTag,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.74f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                } else if (forcedVariant == TvHomeCardVariant.POSTER_RATED) {
                    // Top-left quality tag on poster (if present)
                    item.qualityLabel?.takeIf { it.isNotBlank() }?.let { quality ->
                        Text(
                            text = quality.uppercase(Locale.US),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(7.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color.Black.copy(alpha = 0.74f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (depthEffect) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.White.copy(alpha = 0.14f),
                                            0.28f to Color.Transparent
                                        )
                                    )
                                )
                        )
                    }
                    // Top-right golden star rating tag (`★ 8.2`)
                    if (showRatings) item.rating?.takeIf { it > 0.0 }?.let { rating ->
                        TvPosterStarBadge(
                            rating = rating,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(7.dp)
                        )
                    }
                }
            }

            // Below artwork metadata + title layout matching the video reference
            when (forcedVariant) {
                TvHomeCardVariant.POSTER_RATED -> {
                    // Row 1: `MOVIE` (left)  +  `2026` (right)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.tvTypeUpperLabel(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        item.year?.let { y ->
                            Text(
                                text = y.toString(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.textSecondary,
                                maxLines = 1
                            )
                        }
                    }
                    // Row 2: Bold Title
                    Text(
                        text = item.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                TvHomeCardVariant.LANDSCAPE_PILL -> {
                    Text(
                        text = item.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = listOfNotNull(
                        item.tvTypeLabel(),
                        item.genres.firstOrNull(),
                        item.year?.toString()
                    ).joinToString(" • ")
                    Text(
                        text = subtitle,
                        fontSize = 11.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                TvHomeCardVariant.LANDSCAPE_META -> {
                    Text(
                        text = item.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (showRatings) item.rating?.takeIf { it > 0.0 }?.let { r ->
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f", r),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                        }
                        val rest = listOfNotNull(
                            item.year?.toString(),
                            item.genres.take(2).joinToString(", ").takeIf { it.isNotEmpty() }
                                ?: item.tvTypeLabel()
                        ).joinToString(" • ")
                        if (rest.isNotEmpty()) {
                            Text(
                                text = if (showRatings && item.rating != null && item.rating!! > 0.0) "• $rest" else rest,
                                fontSize = 11.sp,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                TvHomeCardVariant.POSTER_RANKED -> Unit
            }
        }
        return
    }

    // Classic / Legacy expand-on-focus card behavior (preserved for TvHomeClassicBillboardLayout)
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
    val imgUrl = if (isLandscape) item.backdropUrl?.takeIf { it.isNotBlank() } ?: item.posterUrl else item.posterUrl
    val req = rememberKestrelTvImageRequest(
        url = imgUrl,
        headers = item.posterHeaders,
        width = TvHomeScreenManager.TV_LANDSCAPE_W,
        height = TvHomeScreenManager.TV_LANDSCAPE_H,
        fastScroll = fastScroll
    )

    Column(
        modifier = Modifier.width(cardWidth),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(cardHeight)
                .onFocusChanged { focused = it.isFocused || it.hasFocus }
                .tvFocusable(
                    shape = RoundedCornerShape(cornerRadius),
                    focusedScale = 1.04f,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.White.copy(alpha = if (depthEffect) 0.22f else 0.08f),
                    focusedBackground = colors.surfaceHigh,
                    unfocusedBackground = colors.surfaceLow,
                    focusRequester = focusRequester,
                    onFocused = onFocused,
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
            if (showRatings) item.rating?.takeIf { it > 0.0 }?.let { rating ->
                TvPosterStarBadge(
                    rating = rating,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                )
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
                    item.tvTypeLabel()
                ).joinToString(" • "),
                fontSize = 11.sp,
                color = colors.textSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TvPosterStarBadge(
    rating: Double,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.78f))
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.Star,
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

@Composable
private fun TvLibraryContinueRow(
    title: String,
    entries: List<LibraryEntry>,
    posterScale: Float = 1.0f,
    onFocusEntry: (LibraryEntry) -> Unit,
    onClickEntry: (LibraryEntry) -> Unit
) {
    val colors = KestrelTheme.colors
    val homeCustomize = LocalTvHomeCustomize.current
    val cwStyle = homeCustomize.tvContinueWatchingStyle
    val cwCorner = homeCustomize.tvPosterCornerRadius.radiusDp.dp
    val cwBlur = homeCustomize.tvBlurUnwatchedInCw
    val scale = posterScale.coerceIn(0.75f, 1.45f)
    val cwWidth = when (cwStyle) {
        TvContinueWatchingStyle.CARD -> 244.dp * scale
        TvContinueWatchingStyle.WIDE -> 308.dp * scale
        TvContinueWatchingStyle.POSTER -> 148.dp * scale
    }
    val cwHeight = when (cwStyle) {
        TvContinueWatchingStyle.CARD -> 137.dp * scale
        TvContinueWatchingStyle.WIDE -> 142.dp * scale
        TvContinueWatchingStyle.POSTER -> 218.dp * scale
    }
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
            items(entries, key = { "${title}_${it.mediaId}_${it.providerId}" }) { entry ->
                val req = rememberKestrelTvImageRequest(
                    url = entry.posterUrl,
                    headers = emptyMap(),
                    width = TvHomeScreenManager.TV_LANDSCAPE_W,
                    height = TvHomeScreenManager.TV_LANDSCAPE_H
                )
                val progress = if (entry.durationMs > 0L) {
                    (entry.lastPositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val remLabel = entry.remainingPlaybackMs()?.let { remMs ->
                    val totalMins = (remMs / 60_000L).toInt().coerceAtLeast(1)
                    val hrs = totalMins / 60
                    val mins = totalMins % 60
                    if (hrs > 0) "${hrs}h ${mins}m left" else "${mins}m left"
                }
                val epShortTag = entry.lastEpisodeLabel
                    ?.trim()
                    ?.split("•", "-", ":")
                    ?.firstOrNull()
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() && it.length <= 12 }
                val cornerPill = epShortTag ?: remLabel ?: entry.type.tvTypeLabel()

                Column(
                    modifier = Modifier.width(cwWidth),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(cwHeight)
                            .tvFocusable(
                                shape = RoundedCornerShape(cwCorner),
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
                                alpha = if (cwBlur) 0.18f else 1f,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        if (cwBlur) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xB8090B12)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "SPOILER SHIELD",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.1.sp,
                                    color = Color.White.copy(alpha = 0.72f)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.50f to Color.Transparent,
                                            1.0f to Color.Black.copy(alpha = 0.72f)
                                        )
                                    )
                                )
                        )

                        // Bottom-right episode / time tag pill on poster (matching reference)
                        Text(
                            text = cornerPill,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 8.dp, bottom = if (progress > 0f) 11.dp else 8.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = 0.74f))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )

                        if (progress > 0f) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 5.dp)
                                    .height(3.dp)
                                    .clip(CircleShape),
                                color = colors.accent,
                                trackColor = Color.White.copy(alpha = 0.28f)
                            )
                        }
                    }

                    Text(
                        text = entry.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val belowSub = listOfNotNull(
                        entry.lastEpisodeLabel?.trim()?.takeIf { it.isNotEmpty() },
                        remLabel
                    ).joinToString(" • ").ifEmpty { entry.type.tvTypeLabel() }
                    Text(
                        text = belowSub,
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

private fun MediaSummary.tvTypeLabel(): String = type.tvTypeLabel()

private fun MediaSummary.tvTypeUpperLabel(): String = when (type) {
    MediaType.MOVIE -> "MOVIE"
    MediaType.TV_SERIES -> "SERIES"
    MediaType.ANIME -> "ANIME"
    MediaType.OVA -> "OVA"
    MediaType.LIVE -> "LIVE"
    MediaType.CARTOON -> "CARTOON"
    MediaType.DOCUMENTARY -> "DOC"
    MediaType.OTHER -> "OTHER"
}

private fun MediaType.tvTypeLabel(): String = when (this) {
    MediaType.MOVIE -> "Movie"
    MediaType.TV_SERIES -> "Series"
    MediaType.ANIME -> "Anime"
    MediaType.OVA -> "OVA"
    MediaType.LIVE -> "Live"
    MediaType.CARTOON -> "Cartoon"
    MediaType.DOCUMENTARY -> "Documentary"
    MediaType.OTHER -> "Other"
}

internal fun LibraryEntry.toMediaSummary(): MediaSummary = MediaSummary(
    id = mediaId,
    providerId = providerId,
    providerName = providerName,
    title = title,
    url = url,
    type = type,
    posterUrl = posterUrl
)

internal fun LibraryEntry.remainingPlaybackMs(): Long? =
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
 * Compact TV Hero Header used by [TvHomeClassicBillboardLayout].
 */
