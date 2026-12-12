// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kestrel.core.designsystem.EmptyStateView
import com.kestrel.core.designsystem.GlassChip
import com.kestrel.core.designsystem.GlassCircleButton
import com.kestrel.core.designsystem.KestrelBackground
import com.kestrel.core.designsystem.KestrelCard
import com.kestrel.core.designsystem.KestrelFadeImage
import com.kestrel.core.designsystem.KestrelImageLoading
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.MediaPosterCard
import com.kestrel.core.designsystem.POSTER_REQUEST_HEIGHT
import com.kestrel.core.designsystem.POSTER_REQUEST_WIDTH
import com.kestrel.core.designsystem.PosterSkeletonRows
import com.kestrel.core.designsystem.ProviderLogoBadge
import com.kestrel.core.designsystem.SectionHeader
import com.kestrel.core.designsystem.StreamingServicesGlassBar
import com.kestrel.core.designsystem.TrailerVideoLayer
import com.kestrel.core.designsystem.WithoutPlatformOverscroll
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberDynamicBackdropColor
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.core.designsystem.rememberKestrelFadeRequest
import com.kestrel.core.designsystem.posterReveal
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.model.UiLayoutMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.absoluteValue

enum class HomeFeedFilter { ALL, MOVIES, SERIES, ANIME }

private fun heroPageOffset(state: PagerState, page: Int): Float =
    ((state.currentPage - page) + state.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)

private fun <T> uniqueKeys(items: List<T>, base: (T) -> String): List<String> {
    val seen = HashMap<String, Int>(items.size * 2)
    return items.map { item ->
        val b = base(item)
        val n = seen[b] ?: 0
        seen[b] = n + 1
        if (n == 0) b else "$b#$n"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    feedFilter: HomeFeedFilter = HomeFeedFilter.ALL,
    customizeSettings: AppCustomizeSettings = AppCustomizeSettings(),
    continueWatching: List<LibraryEntry> = emptyList(),
    watchlist: List<LibraryEntry> = emptyList(),
    activeProfileName: String = "Guest",
    useAmbientCinemaUi: Boolean = false,
    onSelectFeedFilter: (HomeFeedFilter) -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenProviders: () -> Unit = {},
    onOpenExtensions: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit = {},
    onResumeMedia: ((MediaSummary) -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    if (rememberIsTvLayout(customizeSettings.appDeviceMode)) {
        TvHomeScreen(
            state = state,
            customizeSettings = customizeSettings,
            continueWatching = continueWatching,
            watchlist = watchlist,
            onOpenExtensions = onOpenExtensions,
            onOpenSearch = onOpenSearch,
            onOpenMedia = onOpenMedia,
            onSelectService = { svc ->
                if (svc != StreamingServiceFilter.ALL) {
                    viewModel.loadServiceRows(svc)
                }
            },
            onSelectProvider = viewModel::chooseProvider,
            onRefresh = viewModel::refreshCatalogs,
            modifier = modifier,
            onLoadMoreService = viewModel::loadMoreServiceFeed,
            homeViewModel = viewModel
        )
        return
    }

    if (useAmbientCinemaUi) {
        AmbientCinemaHomeScreen(
            state = state,
            activeProfileName = activeProfileName,
            continueWatching = continueWatching,
            watchlist = watchlist,
            onOpenExtensions = onOpenExtensions,
            onOpenMedia = onOpenMedia,
            onToggleWatchlist = viewModel::toggleWatchlist,
            onRequestHeroDetails = viewModel::requestHeroDetails,
            onResumeMedia = onResumeMedia,
            modifier = modifier
        )
        return
    }

    // New 160Hz Spotlight Simple Home Screen (when App UI Studio is not active)
    if (customizeSettings.uiLayoutMode == UiLayoutMode.SPOTLIGHT_SIMPLE && !customizeSettings.studio.enabled) {
        SpotlightHomeScreen(
            state = state,
            feedFilter = feedFilter,
            customizeSettings = customizeSettings,
            onSelectFeedFilter = onSelectFeedFilter,
            onOpenSearch = onOpenSearch,
            onOpenNotifications = onOpenNotifications,
            onOpenProviders = onOpenProviders,
            onOpenExtensions = onOpenExtensions,
            onOpenMedia = onOpenMedia,
            onRefresh = viewModel::refreshCatalogs,
            continueWatching = continueWatching,
            activeProfileName = activeProfileName,
            onResumeMedia = onResumeMedia,
            modifier = modifier
        )
        return
    }

    val colors = KestrelTheme.colors
    val plugState = KestrelTheme.plugState
    val navClearance = kestrelNavClearance()
    val listState = rememberLazyListState()
    val scrollGate = remember { ScrollActivityGate() }
    val homeRows = rememberSettledValue(state.rows, scrollGate, listState)
    val homeServiceFeeds = rememberSettledValue(state.serviceFeeds, scrollGate, listState)

    val heroNearTop by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < HERO_TRAILER_MAX_SCROLL_PX
        }
    }

    val homeWatchlistKeys = remember(watchlist) {
        watchlist.map { "${it.providerId}:${it.mediaId}" }.toSet()
    }
    var selectedService by remember { mutableStateOf(StreamingServiceFilter.ALL) }
    val onOpenProvider = remember(viewModel) { { providerId: String -> viewModel.chooseProvider(providerId) } }
    val providersById = remember(state.providers) {
        state.providers.associateBy { it.providerId }
    }
    val serviceAddonRows = remember(state.serviceRows, selectedService) {
        if (selectedService != StreamingServiceFilter.ALL) {
            state.serviceRows[selectedService].orEmpty()
        } else {
            emptyList()
        }
    }
    val useServiceRows = serviceAddonRows.isNotEmpty() && selectedService != StreamingServiceFilter.ANIME
    val serviceLoading = selectedService in state.loadingServices
    val isFeedService = selectedService != StreamingServiceFilter.ALL &&
        selectedService != StreamingServiceFilter.ANIME
    val serviceFeed = if (isFeedService) homeServiceFeeds[selectedService] else null
    val feedItems = serviceFeed?.items.orEmpty()

    val feedGapDp = 12
    val feedPosterDp = KestrelTheme.spacing.posterWidth.value.toInt()
    val feedScreenDp = LocalConfiguration.current.screenWidthDp
    val feedColumns = maxOf(3, (feedScreenDp - 32 + feedGapDp) / (feedPosterDp + feedGapDp))
    val feedCardWidth = ((feedScreenDp - 32 - feedGapDp * (feedColumns - 1)) / feedColumns).dp

    // PERF CRITICAL FIX: Never invoke computeHomeDerivedState synchronously in initialValue!
    // Previously this ran on the Main Thread on EVERY recomposition, causing severe scroll stutter.
    val derivedState by produceState(
        initialValue = HomeDerivedState(),
        homeRows,
        feedFilter,
        selectedService,
        state.selectedProviderId,
        providersById,
        serviceAddonRows,
        useServiceRows,
        feedItems,
        isFeedService
    ) {
        value = withContext(Dispatchers.Default) {
            computeHomeDerivedState(
                homeRows = homeRows,
                feedFilter = feedFilter,
                selectedService = selectedService,
                selectedProviderId = state.selectedProviderId,
                providersById = providersById,
                serviceAddonRows = serviceAddonRows,
                useServiceRows = useServiceRows,
                feedItems = feedItems,
                isFeedService = isFeedService
            )
        }
    }

    val filteredRows = derivedState.filteredRows
    val heroItems = derivedState.heroItems
    val rowKeys = derivedState.rowKeys
    val feedRows = remember(feedItems, feedColumns) { feedItems.chunked(feedColumns) }

    val isModern = customizeSettings.uiLayoutMode == UiLayoutMode.MODERN_HUB
    val screenH = LocalConfiguration.current.screenHeightDp.toFloat()
    val targetHeroHeight = if (isModern) {
        customizeSettings.heroHeightDp.coerceIn(360, 720).toFloat()
            .coerceAtMost((screenH * 0.85f).coerceAtLeast(580f)).dp
    } else if (customizeSettings.tallHeroHeader) {
        (screenH * 0.62f).dp
    } else {
        (screenH * 0.50f).dp
    }
    val heroHeight by animateDpAsState(
        targetValue = targetHeroHeight,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 320f),
        label = "heroHeightAnim"
    )

    val pagerState = rememberPagerState(pageCount = { heroItems.size })
    val currentHero by remember(pagerState, heroItems) {
        derivedStateOf { heroItems.getOrNull(pagerState.currentPage) }
    }

    // PERF FIX: Do NOT pass `heroNearTop` into `enabled`, otherwise scrolling past the hero
    // triggers a 700ms full-screen color Animatable right during your fling!
    val dynamicBgState = rememberDynamicBackdropColor(
        imageUrl = currentHero?.posterUrl,
        headers = currentHero?.posterHeaders.orEmpty(),
        enabled = customizeSettings.dynamicBackground && !colors.isLightTheme
    )

    var heroMuted by remember { mutableStateOf(true) }
    var heroFinished by remember { mutableStateOf(setOf<String>()) }
    var heroPlayingIndex by remember { mutableStateOf(-1) }

    // Defer trailer lookup so cold start & rapid scrolling never allocate a WebView prematurely
    LaunchedEffect(pagerState.currentPage, heroItems, heroNearTop) {
        if (!heroNearTop) return@LaunchedEffect
        delay(1_800L)
        if (!listState.isScrollInProgress && heroNearTop) {
            heroItems.getOrNull(pagerState.currentPage)?.let { viewModel.requestHeroTrailer(it) }
        }
    }

    KestrelBackground(
        modifier = modifier
            .fillMaxSize()
            .then(if (isModern) Modifier.background(colors.canvas) else Modifier),
        baseColorProvider = { dynamicBgState.value }
    ) {
        WithoutPlatformOverscroll {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollGate.connection),
                contentPadding = PaddingValues(bottom = navClearance + 24.dp),
                verticalArrangement = Arrangement.spacedBy(
                    if (customizeSettings.studio.enabled) customizeSettings.studio.sectionSpacingDp.coerceIn(10, 38).dp else 22.dp
                ),
                flingBehavior = rememberKestrelFling()
            ) {
                if (heroItems.isNotEmpty()) {
                    item(key = "hero_banner", contentType = "hero") {
                        if (customizeSettings.studio.enabled) {
                            StudioCustomHomeHeader(
                                heroItems = heroItems,
                                studio = customizeSettings.studio,
                                feedFilter = feedFilter,
                                watchlistKeys = homeWatchlistKeys,
                                dynamicBgColor = dynamicBgState.value,
                                selectedProviderName = state.selectedProviderId?.let { providersById[it]?.name },
                                onSelectFeedFilter = onSelectFeedFilter,
                                onOpenSearch = onOpenSearch,
                                onOpenNotifications = onOpenNotifications,
                                onOpenProviders = onOpenProviders,
                                onOpenMedia = onOpenMedia,
                                onToggleWatchlist = { item -> viewModel.toggleWatchlist(item, null) }
                            )
                        } else if (plugState.isSoloSpotlightHeaderActive) {
                            PlugSplitSpotlightHeader(
                                heroItems = heroItems,
                                heroDetails = state.heroDetails,
                                watchlistKeys = homeWatchlistKeys,
                                onWatchNow = onOpenMedia,
                                onToggleWatchlist = { item, details -> viewModel.toggleWatchlist(item, details) },
                                onRequestHeroDetails = { item -> viewModel.requestHeroDetails(item) }
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(heroHeight)
                            ) {
                                HorizontalPager(
                                    state = pagerState,
                                    beyondViewportPageCount = 1,
                                    modifier = Modifier.fillMaxSize()
                                ) { page ->
                                    val item = heroItems[page]
                                    val trailerKey = heroKey(item)
                                    val trailerUrl = state.heroTrailers[trailerKey]
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clickable { onOpenMedia(item) }
                                    ) {
                                        KestrelFadeImage(
                                            model = rememberKestrelFadeRequest(
                                                url = item.backdropUrl ?: item.posterUrl,
                                                headers = item.posterHeaders,
                                                width = HERO_REQUEST_WIDTH,
                                                height = HERO_REQUEST_HEIGHT
                                            ),
                                            contentDescription = null,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    val offset = heroPageOffset(pagerState, page)
                                                    val s = 1f + offset * 0.04f
                                                    scaleX = s
                                                    scaleY = s
                                                }
                                        )
                                        TrailerVideoLayer(
                                            trailerUrls = listOfNotNull(trailerUrl),
                                            active = pagerState.currentPage == page && heroNearTop && !listState.isScrollInProgress,
                                            muted = heroMuted,
                                            modifier = Modifier.fillMaxSize(),
                                            finished = trailerKey in heroFinished,
                                            startDelayMs = 4_200L,
                                            maxPlayMs = HERO_TRAILER_MAX_MS,
                                            onPlayingChanged = { playing ->
                                                if (playing) heroPlayingIndex = page
                                                else if (heroPlayingIndex == page) heroPlayingIndex = -1
                                            },
                                            onFinished = { heroFinished = heroFinished + trailerKey }
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .drawBehind {
                                                    val bg = if (colors.isLightTheme) colors.canvas else dynamicBgState.value
                                                    drawRect(
                                                        Brush.verticalGradient(
                                                            0f to bg.copy(alpha = 0.55f),
                                                            0.30f to Color.Transparent,
                                                            0.58f to bg.copy(alpha = 0.42f),
                                                            0.88f to bg.copy(alpha = 0.92f),
                                                            1f to bg
                                                        )
                                                    )
                                                }
                                        )
                                        Column(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .padding(horizontal = 24.dp)
                                                .padding(bottom = 36.dp)
                                                .graphicsLayer {
                                                    val offset = heroPageOffset(pagerState, page)
                                                    alpha = (1f - offset * 0.7f).coerceIn(0f, 1f)
                                                    translationY = offset * 28f
                                                },
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            if (isModern) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(Color.Black.copy(alpha = 0.62f))
                                                        .border(1.dp, colors.accent.copy(alpha = 0.45f), CircleShape)
                                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                                ) {
                                                    Text(
                                                        text = when (feedFilter) {
                                                            HomeFeedFilter.SERIES -> "FEATURED SERIES"
                                                            HomeFeedFilter.ANIME -> "TRENDING"
                                                            else -> "NOW STREAMING"
                                                        },
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        letterSpacing = 1.2.sp,
                                                        color = Color.White
                                                    )
                                                }
                                            }
                                            Text(
                                                text = item.title.uppercase(Locale.US),
                                                fontSize = 28.sp,
                                                lineHeight = 32.sp,
                                                fontWeight = FontWeight.Black,
                                                color = Color.White,
                                                textAlign = TextAlign.Center,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = listOfNotNull(
                                                    item.rating?.takeIf { it > 0.0 }?.let { "★ %.1f".format(Locale.US, it) },
                                                    item.year?.toString(),
                                                    item.providerName.takeIf { it.isNotBlank() }
                                                ).joinToString(" • "),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Color.White.copy(alpha = 0.82f)
                                            )
                                            if (isModern) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .height(44.dp)
                                                            .clip(CircleShape)
                                                            .background(colors.accent)
                                                            .clickable { onOpenMedia(item) }
                                                            .padding(horizontal = 24.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Icon(Icons.Outlined.PlayArrow, null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                                                        Text("Play", color = colors.onAccent, fontWeight = FontWeight.Bold)
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .size(44.dp)
                                                            .clip(CircleShape)
                                                            .background(Color.White.copy(alpha = 0.16f))
                                                            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                                            .clickable { viewModel.toggleWatchlist(item) },
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(Icons.Outlined.Add, "Watchlist", tint = Color.White)
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .size(44.dp)
                                                            .clip(CircleShape)
                                                            .background(Color.White.copy(alpha = 0.16f))
                                                            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                                            .clickable { onOpenMedia(item) },
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(Icons.Outlined.Info, "Details", tint = Color.White)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (heroPlayingIndex == pagerState.currentPage) {
                                    GlassCircleButton(
                                        icon = if (heroMuted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                                        contentDescription = if (heroMuted) "Unmute trailer" else "Mute trailer",
                                        onClick = { heroMuted = !heroMuted },
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(end = 18.dp, bottom = 18.dp)
                                    )
                                }
                                HeroPagerDots(
                                    count = heroItems.size,
                                    current = pagerState.currentPage,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 12.dp)
                                )
                            }
                        }
                    }
                }

                if (isModern && customizeSettings.showStreamingServices) {
                    item(key = "streaming_services", contentType = "services_bar") {
                        StreamingServicesGlassBar(
                            services = StreamingServiceFilter.values().toList(),
                            selectedService = selectedService,
                            onSelectService = { svc ->
                                selectedService = svc
                                if (svc != StreamingServiceFilter.ALL) {
                                    viewModel.loadServiceRows(svc)
                                }
                            },
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }

                if (continueWatching.isNotEmpty() && selectedService == StreamingServiceFilter.ALL) {
                    item(key = "continue_watching", contentType = "continue_watching") {
                        HomeContinueWatchingRow(
                            title = "Continue watching for $activeProfileName",
                            entries = continueWatching,
                            onResume = onResumeMedia ?: onOpenMedia,
                            horizontalPadding = 16.dp
                        )
                    }
                }

                if (state.providerErrors.isNotEmpty() && filteredRows.isEmpty()) {
                    item(key = "errors") {
                        KestrelCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.Warning, null, tint = colors.statusWarning)
                                Text(
                                    text = state.providerErrors.first(),
                                    color = colors.textSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (isFeedService) {
                    if (feedRows.isEmpty()) {
                        if (serviceLoading) {
                            item(key = "feed_loading") { PosterSkeletonRows(rowCount = 3) }
                        } else {
                            item(key = "feed_empty") {
                                Box(modifier = Modifier.fillMaxWidth().height(260.dp)) {
                                    EmptyStateView(
                                        icon = Icons.Outlined.Explore,
                                        title = "No titles found for ${selectedService.label}",
                                        description = "Check your connection and try again.",
                                        actionLabel = "Retry",
                                        onAction = { viewModel.loadServiceRows(selectedService) }
                                    )
                                }
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = feedRows,
                            key = { idx, _ -> "feed_${selectedService.name}_$idx" },
                            contentType = { _, _ -> "feed_grid_row" }
                        ) { idx, rowItems ->
                            if (idx >= feedRows.size - 3) {
                                LaunchedEffect(selectedService, serviceFeed?.nextPage) {
                                    viewModel.loadMoreServiceFeed(selectedService)
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(feedGapDp.dp)
                            ) {
                                rowItems.forEach { item ->
                                    MediaPosterCard(
                                        title = item.title,
                                        posterUrl = item.posterUrl,
                                        sourceTag = "",
                                        rating = item.rating,
                                        subtitle = item.year?.toString(),
                                        posterHeaders = item.posterHeaders,
                                        onClick = { onOpenMedia(item) },
                                        modifier = Modifier.width(feedCardWidth)
                                    )
                                }
                            }
                        }
                        if (serviceFeed?.hasMore == true) {
                            item(key = "feed_more") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().height(56.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(
                                        color = colors.accent,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }
                    }
                } else if ((state.isLoading || serviceLoading) && filteredRows.isEmpty()) {
                    item(key = "loading") {
                        PosterSkeletonRows(rowCount = 3)
                    }
                } else if (filteredRows.isEmpty()) {
                    item(key = "empty_rows") {
                        Box(modifier = Modifier.fillMaxWidth().height(280.dp)) {
                            EmptyStateView(
                                icon = Icons.Outlined.Explore,
                                title = if (selectedService != StreamingServiceFilter.ALL) {
                                    "No rows matching ${selectedService.label}"
                                } else {
                                    "No catalog rows returned"
                                },
                                description = if (selectedService != StreamingServiceFilter.ALL) {
                                    "Tap Show All to see all content."
                                } else {
                                    "This provider returned no catalog rows right now. Try refreshing or picking another source."
                                },
                                actionLabel = if (selectedService != StreamingServiceFilter.ALL) "Show All" else "Refresh",
                                onAction = {
                                    if (selectedService != StreamingServiceFilter.ALL) {
                                        selectedService = StreamingServiceFilter.ALL
                                    } else {
                                        viewModel.refreshCatalogs()
                                    }
                                }
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = filteredRows,
                        key = { idx, _ -> rowKeys.getOrElse(idx) { "row_$idx" } },
                        contentType = { idx, _ -> if (isModern && idx % 2 == 0) "landscape_row" else "poster_row" }
                    ) { idx, row ->
                        CatalogRowSection(
                            row = row,
                            useLandscapeCards = !customizeSettings.studio.enabled && isModern && idx % 2 == 0,
                            studio = customizeSettings.studio,
                            onOpenMedia = onOpenMedia,
                            onOpenProvider = onOpenProvider
                        )
                    }
                }
            }
        }

        // Clean Top Bar (Kizaku brand + Search + Provider Select dropdown) — never overlap Studio header
        val studioHeaderRendered = customizeSettings.studio.enabled && heroItems.isNotEmpty()
        if (!isModern && !studioHeaderRendered) {
            val activeProviderLabel = state.selectedProviderId?.let { providersById[it]?.name }
                ?.takeIf { it.isNotBlank() } ?: "Providers"
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = customizeSettings.studio.customBrandTitle.ifBlank { "Kizaku" },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (colors.isLightTheme && heroItems.isEmpty()) colors.textPrimary else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color.Black.copy(alpha = 0.42f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(11.dp))
                            .clickable(onClick = onOpenSearch),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Search",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color.Black.copy(alpha = 0.48f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(11.dp))
                            .clickable(onClick = onOpenProviders)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VideoLibrary,
                            contentDescription = "Select Provider",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = activeProviderLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 120.dp)
                        )
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.80f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

private const val HERO_TRAILER_MAX_SCROLL_PX = 420
private const val HERO_REQUEST_WIDTH = 720
private const val HERO_REQUEST_HEIGHT = 960
private const val LANDSCAPE_REQUEST_WIDTH = 440
private const val LANDSCAPE_REQUEST_HEIGHT = 248
private const val ROW_PREFETCH_FROM = 3
private const val ROW_PREFETCH_COUNT = 4
private val LandscapeCardShape = RoundedCornerShape(14.dp)
private val LandscapeRatingShape = RoundedCornerShape(8.dp)

@Composable
private fun CatalogRowSection(
    row: CatalogRow,
    useLandscapeCards: Boolean,
    studio: com.kestrel.domain.model.AppUiStudioSettings = com.kestrel.domain.model.AppUiStudioSettings(),
    onOpenMedia: (MediaSummary) -> Unit,
    onOpenProvider: (String) -> Unit
) {
    val itemKeys = remember(row.items) { uniqueKeys(row.items) { it.id } }
    val openThisProvider = remember(row.providerId, onOpenProvider) {
        { onOpenProvider(row.providerId) }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val providerLabel = row.providerName.takeIf { it.isNotBlank() }?.let { "Show all" }
        SectionHeader(
            title = row.title,
            trailing = if (providerLabel != null) {
                {
                    Text(
                        text = providerLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = KestrelTheme.colors.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = openThisProvider)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            } else {
                null
            }
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(
                if (studio.enabled) studio.rowItemSpacingDp.coerceIn(6, 24).dp else 12.dp
            ),
            flingBehavior = rememberKestrelFling()
        ) {
            itemsIndexed(
                items = row.items,
                key = { idx, _ -> itemKeys.getOrElse(idx) { "citem_$idx" } },
                contentType = { _, _ -> if (studio.enabled) "studio_poster" else if (useLandscapeCards) "landscape" else "poster" }
            ) { itemIdx, item ->
                if (studio.enabled) {
                    StudioCatalogPosterCard(
                        item = item,
                        index = itemIdx,
                        studio = studio,
                        onClick = { onOpenMedia(item) }
                    )
                } else if (useLandscapeCards) {
                    LandscapeCatalogCard(item = item, onClick = { onOpenMedia(item) })
                } else {
                    MediaPosterCard(
                        title = item.title,
                        posterUrl = item.posterUrl,
                        sourceTag = "",
                        rating = item.rating,
                        subtitle = item.year?.toString(),
                        posterHeaders = item.posterHeaders,
                        onClick = { onOpenMedia(item) },
                        modifier = Modifier.posterReveal()
                    )
                }
            }
        }
    }
}

@Composable
private fun LandscapeCatalogCard(
    item: MediaSummary,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val req = rememberKestrelFadeRequest(
        url = item.backdropUrl ?: item.posterUrl,
        headers = item.posterHeaders,
        width = LANDSCAPE_REQUEST_WIDTH,
        height = LANDSCAPE_REQUEST_HEIGHT
    )
    Column(
        modifier = Modifier
            .width(214.dp)
            .posterReveal()
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(LandscapeCardShape)
                .background(colors.surfaceLow)
                .border(0.8.dp, colors.borderSubtle, LandscapeCardShape)
        ) {
            KestrelFadeImage(
                model = req,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            item.rating?.takeIf { it > 0.0 }?.let { score ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .clip(LandscapeRatingShape)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "★ %.1f".format(Locale.US, score),
                        color = Color(0xFFFBBF24),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Text(
            text = item.title,
            color = colors.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ProviderSelectorSheet(
    providers: List<ProviderOption>,
    selectedProviderId: String?,
    onSelectProvider: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KestrelTheme.colors
    var query by remember { mutableStateOf("") }
    var selectedFamily by remember { mutableStateOf<RepoType?>(null) }

    val availableFamilies = remember(providers) {
        providers.map { it.repoType }.distinct().sortedBy { it.ordinal }
    }
    val filtered = remember(providers, query, selectedFamily) {
        val q = query.trim().lowercase(Locale.US)
        providers.filter { p ->
            (selectedFamily == null || p.repoType == selectedFamily) &&
                (q.isEmpty() || p.name.lowercase(Locale.US).contains(q))
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .heightIn(max = 620.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(colors.surfaceLow)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(26.dp))
                .padding(18.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Select Provider",
                            color = colors.textPrimary,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${providers.size} active catalog providers",
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selectedProviderId == null) colors.accent else colors.surface)
                            .clickable { onSelectProvider(null) }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "All Providers",
                            color = if (selectedProviderId == null) colors.onAccent else colors.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search providers...", color = colors.textMuted) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, tint = colors.textSecondary) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Outlined.Close, "Clear", tint = colors.textSecondary)
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.borderSubtle,
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                if (availableFamilies.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item(key = "fam_all") {
                            val active = selectedFamily == null
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (active) colors.accent else colors.surface)
                                    .border(1.dp, colors.borderSubtle, CircleShape)
                                    .clickable { selectedFamily = null }
                                    .padding(horizontal = 16.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "All",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) colors.onAccent else colors.textPrimary
                                )
                            }
                        }
                        items(availableFamilies, key = { it.name }) { fam ->
                            val active = selectedFamily == fam
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (active) colors.accent else colors.surface)
                                    .border(1.dp, colors.borderSubtle, CircleShape)
                                    .clickable { selectedFamily = fam }
                                    .padding(horizontal = 16.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = fam.name.lowercase(Locale.US).replaceFirstChar { it.uppercaseChar() },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) colors.onAccent else colors.textPrimary
                                )
                            }
                        }
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.providerId }) { provider ->
                        val active = provider.providerId == selectedProviderId
                        val accent = when (provider.repoType) {
                            RepoType.CLOUDSTREAM -> Color(0xFF3B82F6)
                            RepoType.NUVIO -> Color(0xFF8B5CF6)
                            RepoType.STREMIO -> Color(0xFF7C3AED)
                            RepoType.SKYSTREAM -> Color(0xFF0EA5E9)
                            RepoType.HIKARI -> Color(0xFFEC4899)
                            RepoType.VEGA -> Color(0xFFF59E0B)
                            RepoType.ZANGETSU -> Color(0xFF10B981)
                            RepoType.ANYMEX -> Color(0xFFEF4444)
                            RepoType.ECHO -> Color(0xFF8B5CF6)
                            RepoType.SEANIME -> Color(0xFF06B6D4)
                            RepoType.LEGADO -> Color(0xFFD97706)
                            RepoType.HOME_SERVER -> Color(0xFF14B8A6)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (active) colors.accentDim else colors.surface)
                                .border(
                                    1.dp,
                                    if (active) colors.accent else colors.borderSubtle,
                                    RoundedCornerShape(16.dp)
                                )
                                .clickable { onSelectProvider(provider.providerId) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ProviderLogoBadge(
                                name = provider.name,
                                iconUrl = provider.iconUrl,
                                accentColor = accent,
                                size = 38.dp,
                                cornerRadius = 11.dp
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = provider.name,
                                        color = colors.textPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (provider.isAnimeSource) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(colors.accentDim)
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = "ANIME",
                                                color = colors.accent,
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = buildString {
                                        append(provider.repoType.name.lowercase(Locale.US).replaceFirstChar { it.uppercaseChar() })
                                        provider.authors.firstOrNull()?.takeIf { it.isNotBlank() }?.let {
                                            append(" • ")
                                            append(it)
                                        }
                                    },
                                    color = colors.textSecondary,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.surfaceHigh)
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text("Close", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private const val HERO_TRAILER_MAX_MS = 30_000L

@Immutable
private data class HomeDerivedState(
    val filteredRows: List<CatalogRow> = emptyList(),
    val rowKeys: List<String> = emptyList(),
    val heroItems: List<MediaSummary> = emptyList()
)

private fun computeHomeDerivedState(
    homeRows: List<CatalogRow>,
    feedFilter: HomeFeedFilter,
    selectedService: StreamingServiceFilter,
    selectedProviderId: String?,
    providersById: Map<String, ProviderOption>,
    serviceAddonRows: List<CatalogRow>,
    useServiceRows: Boolean,
    feedItems: List<MediaSummary>,
    isFeedService: Boolean
): HomeDerivedState {
    val baseRows = when {
        useServiceRows -> serviceAddonRows
        selectedService == StreamingServiceFilter.ANIME -> {
            val animeRows = homeRows.filter { row ->
                val p = providersById[row.providerId]
                p?.isAnimeSource == true ||
                    row.title.contains("anime", ignoreCase = true) ||
                    row.items.any { it.type == MediaType.ANIME || it.type == MediaType.OVA }
            }
            serviceAddonRows + animeRows
        }
        else -> homeRows
    }

    val filteredRows = when (feedFilter) {
        HomeFeedFilter.MOVIES -> baseRows.mapNotNull { row ->
            val items = row.items.filter { it.type == MediaType.MOVIE }
            if (items.isEmpty()) null else row.copy(items = items)
        }
        HomeFeedFilter.SERIES -> baseRows.mapNotNull { row ->
            val items = row.items.filter { it.type == MediaType.TV_SERIES || it.type == MediaType.ANIME }
            if (items.isEmpty()) null else row.copy(items = items)
        }
        HomeFeedFilter.ANIME -> baseRows.mapNotNull { row ->
            val items = row.items.filter { it.type == MediaType.ANIME || it.type == MediaType.OVA }
            if (items.isEmpty()) null else row.copy(items = items)
        }
        HomeFeedFilter.ALL -> baseRows
    }

    val heroSource = if (isFeedService && feedItems.isNotEmpty()) {
        feedItems
    } else {
        filteredRows.asSequence().flatMap { it.items.asSequence() }.toList()
    }

    val heroItems = heroSource.asSequence()
        .filter { !it.posterUrl.isNullOrBlank() || !it.backdropUrl.isNullOrBlank() }
        .distinctBy { "${it.providerId}:${it.id}" }
        .take(6)
        .toList()

    val rowKeys = uniqueKeys(filteredRows) { "${it.providerId}:${it.title}" }
    return HomeDerivedState(filteredRows = filteredRows, rowKeys = rowKeys, heroItems = heroItems)
}

@Composable
private fun HeroPagerDots(
    count: Int,
    current: Int,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    if (count <= 1) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { idx ->
            val selected = idx == current
            Box(
                modifier = Modifier
                    .height(5.dp)
                    .width(if (selected) 18.dp else 5.dp)
                    .clip(CircleShape)
                    .background(if (selected) colors.accent else Color.White.copy(alpha = 0.35f))
            )
        }
    }
}
