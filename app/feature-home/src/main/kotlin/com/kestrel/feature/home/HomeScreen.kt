// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import com.kestrel.core.designsystem.KestrelBackdrop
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
import com.kestrel.core.designsystem.rememberDynamicBackdropColor
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.core.designsystem.rememberStagedCount
import com.kestrel.core.designsystem.rememberKestrelFadeRequest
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

/** 0 = this page is the current one, 1 = a full page away. Call it inside graphicsLayer {} / draw lambdas. */
private fun heroPageOffset(state: PagerState, page: Int): Float =
    ((state.currentPage - page) + state.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)

/** Stable, unique LazyList keys without the list index (duplicates get a #n suffix). */
private fun <T> uniqueKeys(items: List<T>, base: (T) -> String): List<String> {
    val seen = HashMap<String, Int>(items.size * 2)
    return items.map { item ->
        val b = base(item)
        val n = seen[b] ?: 0
        seen[b] = n + 1
        if (n == 0) b else "$b#$n"
    }
}

@Composable
fun HomeScreen(
    feedFilter: HomeFeedFilter = HomeFeedFilter.ALL,
    customizeSettings: AppCustomizeSettings = AppCustomizeSettings(),
    continueWatching: List<LibraryEntry> = emptyList(),
    watchlist: List<LibraryEntry> = emptyList(),
    activeProfileName: String = "Guest",
    useAmbientCinemaUi: Boolean = false,
    onOpenExtensions: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit = {},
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

    // When "Ambient Cinema UI" is installed in Kestrel Plug, render the exact new Phone UI.
    // Deleting it in Kestrel Plug immediately falls back to the existing Kestrel Phone UI below!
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
            modifier = modifier
        )
        return
    }

    val colors = KestrelTheme.colors
    val plugState = KestrelTheme.plugState

    // PERF: providers answer one by one, so new rows / feed pages keep arriving while the user is
    // already scrolling. Changing the lazy list in the middle of a fling made the screen stutter and
    // stick. New data is now held back while the page or a row is moving and applied the moment the
    // scrolling stops (see ScrollSettle.kt).
    val listState = rememberLazyListState()
    val scrollGate = remember { ScrollActivityGate() }
    val homeRows = rememberSettledValue(state.rows, scrollGate, listState)
    val homeServiceFeeds = rememberSettledValue(state.serviceFeeds, scrollGate, listState)
    // The trailer WebView only runs while the hero banner is (mostly) on screen.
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

    // A streaming service chip (Netflix, Prime Video, ...) shows that service's catalog from the addons.
    val serviceAddonRows = remember(state.serviceRows, selectedService) {
        if (selectedService != StreamingServiceFilter.ALL) {
            state.serviceRows[selectedService].orEmpty()
        } else {
            emptyList()
        }
    }
    // The Anime chip keeps the installed anime providers' rows and adds the Kitsu rows on top.
    val useServiceRows = serviceAddonRows.isNotEmpty() && selectedService != StreamingServiceFilter.ANIME
    val serviceLoading = selectedService in state.loadingServices

    // A streaming service chip (Netflix, Prime Video, ...) shows an endless feed of that service,
    // without genre / category rows. Only the Anime chip keeps its catalog rows.
    val isFeedService = selectedService != StreamingServiceFilter.ALL &&
        selectedService != StreamingServiceFilter.ANIME
    val serviceFeed = if (isFeedService) homeServiceFeeds[selectedService] else null
    val feedItems = serviceFeed?.items.orEmpty()

    // Poster grid of the feed: the same poster cards, as many columns as fit (at least three).
    val feedGapDp = 12
    val feedPosterDp = KestrelTheme.spacing.posterWidth.value.toInt()
    val feedScreenDp = LocalConfiguration.current.screenWidthDp
    val feedColumns = maxOf(3, (feedScreenDp - 32 + feedGapDp) / (feedPosterDp + feedGapDp))
    val feedCardWidth = ((feedScreenDp - 32 - feedGapDp * (feedColumns - 1)) / feedColumns).dp

    val derivedState by produceState(
        initialValue = computeHomeDerivedState(
            homeRows = homeRows,
            feedFilter = feedFilter,
            selectedService = selectedService,
            selectedProviderId = state.selectedProviderId,
            providersById = providersById,
            serviceAddonRows = serviceAddonRows,
            useServiceRows = useServiceRows,
            feedItems = feedItems,
            isFeedService = isFeedService
        ),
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
    val stagedRowCount = rememberStagedCount(
        total = filteredRows.size,
        resetKey = Triple(feedFilter, selectedService, state.selectedProviderId),
        initialCount = 4,
        step = 3
    )
    val visibleRows = remember(filteredRows, stagedRowCount) {
        if (stagedRowCount >= filteredRows.size) filteredRows else filteredRows.take(stagedRowCount)
    }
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

    // Hoisted so the screen background can follow whichever hero poster is currently shown.
    val pagerState = rememberPagerState(pageCount = { heroItems.size })
    val currentHero by remember(pagerState, heroItems) {
        derivedStateOf { heroItems.getOrNull(pagerState.currentPage) }
    }
    val dynamicBgState = rememberDynamicBackdropColor(
        imageUrl = currentHero?.posterUrl,
        headers = currentHero?.posterHeaders.orEmpty(),
        enabled = customizeSettings.dynamicBackground && heroNearTop
    )

    // Trailer preview behind the hero banner: muted by default, plays for the visible page only.
    var heroMuted by remember { mutableStateOf(true) }
    var heroFinished by remember { mutableStateOf(setOf<String>()) }
    var heroPlayingIndex by remember { mutableStateOf(-1) }
    // Look up the trailer of the visible hero title only while hero is near top (not while scrolling rows).
    LaunchedEffect(pagerState.currentPage, heroItems, heroNearTop) {
        if (!heroNearTop) return@LaunchedEffect
        delay(350L)
        heroItems.getOrNull(pagerState.currentPage)?.let { viewModel.requestHeroTrailer(it) }
        if (heroItems.size > 1) {
            heroItems.getOrNull((pagerState.currentPage + 1) % heroItems.size)
                ?.let { viewModel.requestHeroTrailer(it) }
        }
    }

    KestrelBackground(
        modifier = modifier
            .fillMaxSize()
            .then(if (isModern) Modifier.background(colors.canvas) else Modifier),
        style = KestrelBackdrop.Dark,
        baseColorProvider = { dynamicBgState.value }
    ) {
        if (state.providers.isEmpty()) {
            if (state.isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent)
                }
            } else {
                EmptyStateView(
                    icon = Icons.Outlined.Explore,
                    title = "No active sources",
                    description = "Install and enable a CloudStream .cs3, Nuvio, or Stremio repository in Settings.",
                    actionLabel = "Manage Plugins",
                    onAction = onOpenExtensions,
                    modifier = Modifier.statusBarsPadding()
                )
            }
            return@KestrelBackground
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollGate.connection),
            contentPadding = PaddingValues(bottom = 148.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            if (heroItems.isNotEmpty() && plugState.isSoloSpotlightHeaderActive) {
                item(key = "plug_spotlight_header") {
                    PlugSplitSpotlightHeader(
                        heroItems = heroItems,
                        heroDetails = state.heroDetails,
                        watchlistKeys = homeWatchlistKeys,
                        includeStatusBarPadding = true,
                        onWatchNow = onOpenMedia,
                        onToggleWatchlist = viewModel::toggleWatchlist,
                        onRequestHeroDetails = viewModel::requestHeroDetails
                    )
                }
            } else if (heroItems.isNotEmpty()) {
                item(key = "hero") {
                    // PERF: Only auto-advance while the hero is visible on screen and user isn't scrolling.
                    val trailerHoldsHero = heroPlayingIndex >= 0 && heroPlayingIndex == pagerState.currentPage
                    LaunchedEffect(heroItems.size, trailerHoldsHero, heroNearTop) {
                        if (heroItems.size > 1 && !trailerHoldsHero && heroNearTop) {
                            while (true) {
                                delay(5800)
                                if (!listState.isScrollInProgress && heroNearTop) {
                                    pagerState.animateScrollToPage(
                                        page = (pagerState.currentPage + 1) % heroItems.size,
                                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 260f)
                                    )
                                }
                            }
                        }
                    }

                    // clipToBounds: the zoomed hero image (imageScale) must not bleed below the hero area
                    Box(modifier = Modifier.fillMaxWidth().height(heroHeight).clipToBounds()) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize()
                        ) { page ->
                            val item = heroItems[page]
                            // PERF: the swipe offset is read inside graphicsLayer {} only. Reading it here
                            // recomposed the whole hero page (texts, buttons, trailer) on every frame.
                            val req = rememberKestrelFadeRequest(item.posterUrl, item.posterHeaders, 1080, 1440)
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (req != null) {
                                    KestrelFadeImage(
                                        model = req,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        alignment = Alignment.TopCenter,
                                        shimmer = false,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                val imageScale = 1f + (1f - heroPageOffset(pagerState, page)) * 0.04f
                                                scaleX = imageScale
                                                scaleY = imageScale
                                            }
                                    )
                                }
                                val trailerKey = heroKey(item)
                                TrailerVideoLayer(
                                    trailerUrls = listOfNotNull(state.heroTrailers[trailerKey]),
                                    active = pagerState.currentPage == page && heroNearTop && !listState.isScrollInProgress,
                                    muted = heroMuted,
                                    modifier = Modifier.fillMaxSize(),
                                    finished = trailerKey in heroFinished,
                                    startDelayMs = 2_400L,
                                    maxPlayMs = HERO_TRAILER_MAX_MS,
                                    onPlayingChanged = { playing ->
                                        if (playing) {
                                            heroPlayingIndex = page
                                        } else if (heroPlayingIndex == page) {
                                            heroPlayingIndex = -1
                                        }
                                    },
                                    onFinished = { heroFinished = heroFinished + trailerKey }
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .drawBehind {
                                            // Fade into the (dynamic) screen background colour.
                                            val bg = dynamicBgState.value
                                            drawRect(
                                                Brush.verticalGradient(
                                                    0f to bg.copy(alpha = 0.60f),
                                                    0.30f to Color.Transparent,
                                                    0.55f to bg.copy(alpha = 0.40f),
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
                                                .background(colors.canvas.copy(alpha = 0.62f))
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
                                                    .clickable { onOpenMedia(item) },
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

                        if (heroPlayingIndex >= 0 && heroPlayingIndex == pagerState.currentPage) {
                            GlassCircleButton(
                                icon = if (heroMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                                contentDescription = if (heroMuted) "Unmute trailer" else "Mute trailer",
                                onClick = { heroMuted = !heroMuted },
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 14.dp, bottom = 6.dp),
                                diameter = 36.dp
                            )
                        }

                        HeroPagerDots(
                            count = heroItems.size,
                            pagerState = pagerState,
                            accent = colors.accent,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 10.dp)
                        )
                    }
                }
            } else {
                item(key = "top_spacer") {
                    Spacer(
                        modifier = Modifier
                            .statusBarsPadding()
                            .height(64.dp)
                    )
                }
            }

            if (isModern && feedFilter == HomeFeedFilter.ALL && customizeSettings.showStreamingServices) {
                item(key = "streaming_services_bar") {
                    StreamingServicesGlassBar(
                        services = StreamingServiceFilter.entries,
                        selectedService = selectedService,
                        onSelectService = { svc ->
                            selectedService = svc
                            viewModel.loadServiceRows(svc)
                        }
                    )
                }
            }

            if (state.providerErrors.isNotEmpty()) {
                item(key = "provider_errors") {
                    KestrelCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = colors.statusWarning,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = state.providerErrors.joinToString("\n"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            }

            if (isFeedService) {
                if (feedItems.isEmpty()) {
                    if (serviceLoading) {
                        item(key = "loading") {
                            PosterSkeletonRows(rowCount = 3)
                        }
                    } else {
                        item(key = "empty_rows") {
                            Box(modifier = Modifier.fillMaxWidth().height(280.dp)) {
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
                        // Close to the end of the list: load the next page.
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
                // PERF: keys do not contain the list index any more. Rows arrive one provider at a time,
                // so index-based keys changed for every row below an insertion and re-created them all.
                itemsIndexed(
                    items = visibleRows,
                    key = { idx, _ -> rowKeys.getOrElse(idx) { "row_$idx" } },
                    contentType = { idx, _ -> if (isModern && idx % 2 == 0) "landscape_row" else "poster_row" }
                ) { idx, row ->
                    // PERF: a separate composable with stable parameters. When unrelated Home state
                    // changes (trailers, hero details, ...) every visible row is skipped instead of
                    // being re-run together with its LazyRow and all of its cards.
                    CatalogRowSection(
                        row = row,
                        useLandscapeCards = isModern && idx % 2 == 0,
                        onOpenMedia = onOpenMedia,
                        onOpenProvider = onOpenProvider
                    )
                }
            }
        }

        if (!isModern) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 20.dp, end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        GlassChip(
                            text = "All",
                            selected = state.selectedProviderId == null,
                            onClick = { viewModel.chooseProvider(null) }
                        )
                    }
                    items(state.providers, key = { it.providerId }) { p ->
                        GlassChip(
                            text = p.name,
                            selected = state.selectedProviderId == p.providerId,
                            onClick = { viewModel.selectProvider(p.providerId) }
                        )
                    }
                }
                GlassCircleButton(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = "Refresh Catalogs",
                    onClick = viewModel::refreshCatalogs,
                    tint = colors.accent,
                    modifier = Modifier.padding(end = 20.dp)
                )
            }
        }
    }
}

/** The hero trailer (a WebView) is torn down once the page is scrolled this far (px) past the top. */
private const val HERO_TRAILER_MAX_SCROLL_PX = 420

private const val LANDSCAPE_REQUEST_WIDTH = 480
private const val LANDSCAPE_REQUEST_HEIGHT = 270

/** How many cards of a row are loaded in the background before they scroll into view. */
private const val ROW_PREFETCH_FROM = 3
private const val ROW_PREFETCH_COUNT = 5

private val LandscapeCardShape = RoundedCornerShape(14.dp)
private val LandscapeRatingShape = RoundedCornerShape(8.dp)

/**
 * One catalog row (title + horizontally scrolling cards).
 *
 * Parameters are all stable / equal-comparable, so Compose skips this whole row whenever the Home
 * state changes for a reason that does not touch this row.
 */
@Composable
private fun CatalogRowSection(
    row: CatalogRow,
    useLandscapeCards: Boolean,
    onOpenMedia: (MediaSummary) -> Unit,
    onOpenProvider: (String) -> Unit
) {
    val itemKeys = remember(row.items) { uniqueKeys(row.items) { it.id } }
    val context = LocalContext.current
    val openThisProvider = remember(row.providerId, onOpenProvider) {
        { onOpenProvider(row.providerId) }
    }

    // PERF: Wait 280ms before prefetching off-screen cards so fast vertical flings cancel
    // automatically instead of flooding Coil's decoder while scrolling.
    LaunchedEffect(row.items, useLandscapeCards) {
        delay(280L)
        val width = if (useLandscapeCards) LANDSCAPE_REQUEST_WIDTH else POSTER_REQUEST_WIDTH
        val height = if (useLandscapeCards) LANDSCAPE_REQUEST_HEIGHT else POSTER_REQUEST_HEIGHT
        val from = if (useLandscapeCards) 2 else ROW_PREFETCH_FROM
        row.items.drop(from).take(ROW_PREFETCH_COUNT).forEach { item ->
            KestrelImageLoading.prefetchImage(context, item.posterUrl, item.posterHeaders, width, height)
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SectionHeader(
            title = row.title,
            modifier = Modifier.padding(horizontal = 16.dp),
            trailing = {
                GlassCircleButton(
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Only ${row.providerName}",
                    onClick = openThisProvider,
                    diameter = 34.dp
                )
            }
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(
                items = row.items,
                key = { i, _ -> itemKeys.getOrElse(i) { "item_$i" } },
                contentType = { _, _ -> if (useLandscapeCards) "landscape_card" else "poster_card" }
            ) { _, item ->
                val openItem = remember(item, onOpenMedia) { { onOpenMedia(item) } }
                if (useLandscapeCards) {
                    LandscapeCatalogCard(
                        item = item,
                        onClick = openItem
                    )
                } else {
                    MediaPosterCard(
                        title = item.title,
                        posterUrl = item.posterUrl,
                        sourceTag = "",
                        rating = item.rating,
                        subtitle = item.year?.toString(),
                        posterHeaders = item.posterHeaders,
                        onClick = openItem
                    )
                }
            }
        }
    }
}

@Composable
private fun LandscapeCatalogCard(
    item: MediaSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val req = rememberKestrelFadeRequest(item.posterUrl, item.posterHeaders, LANDSCAPE_REQUEST_WIDTH, LANDSCAPE_REQUEST_HEIGHT)
    val ratingText = remember(item.rating) {
        item.rating?.takeIf { it > 0 }?.let { String.format(Locale.US, "%.1f", it) }
    }

    Column(
        modifier = modifier
            .width(232.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(LandscapeCardShape)
                .background(colors.surface)
                .border(1.dp, Color.White.copy(alpha = 0.12f), LandscapeCardShape)
        ) {
            KestrelFadeImage(
                model = req,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize()
            )
            if (ratingText != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(LandscapeRatingShape)
                        .background(Color.Black.copy(alpha = 0.78f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), LandscapeRatingShape)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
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
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            item.title,
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        item.year?.let {
            Text(it.toString(), color = colors.textSecondary, fontSize = 11.sp)
        }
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
        providers.map { it.repoType }.distinct()
    }

    val filtered = remember(providers, query, selectedFamily) {
        providers.filter { p ->
            val matchesFam = selectedFamily == null || p.repoType == selectedFamily
            val matchesQuery = query.isBlank() ||
                p.name.contains(query, ignoreCase = true) ||
                p.repoType.name.contains(query, ignoreCase = true)
            matchesFam && matchesQuery
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 48.dp)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(24.dp)),
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceLow.copy(alpha = 0.97f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Select Provider", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Choose a dedicated source or view all plugins",
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selectedProviderId == null) colors.accent else colors.surface)
                            .clickable { onSelectProvider(null) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "All Plugins",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selectedProviderId == null) colors.onAccent else colors.textPrimary
                        )
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Filter providers...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = "Clear",
                                modifier = Modifier.clickable { query = "" }
                            )
                        }
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.borderSubtle,
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (availableFamilies.isNotEmpty()) {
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

/** A hero trailer preview stops after this long, then the carousel moves on. */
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
    val sourceRows = if (useServiceRows) serviceAddonRows else homeRows
    val providerFilteredRows = if (
        feedFilter == HomeFeedFilter.ALL && (selectedService == StreamingServiceFilter.ALL || useServiceRows)
    ) {
        sourceRows
    } else {
        val matched = sourceRows.mapNotNull { row ->
            val prov = providersById[row.providerId]
            val rowIsAnime = prov?.isAnimeSource == true ||
                row.title.contains("anime", ignoreCase = true) ||
                row.providerName.contains("anime", ignoreCase = true)

            val items = row.items.filter { item ->
                val matchesTab = when (feedFilter) {
                    HomeFeedFilter.ALL -> true
                    HomeFeedFilter.MOVIES -> item.type == MediaType.MOVIE ||
                        row.title.contains("movie", ignoreCase = true) ||
                        row.title.contains("film", ignoreCase = true)
                    HomeFeedFilter.SERIES -> item.type == MediaType.TV_SERIES ||
                        row.title.contains("series", ignoreCase = true) ||
                        row.title.contains("show", ignoreCase = true)
                    HomeFeedFilter.ANIME -> item.type == MediaType.ANIME ||
                        item.type == MediaType.OVA ||
                        rowIsAnime
                }
                val matchesSvc = if (useServiceRows) true else when (selectedService) {
                    StreamingServiceFilter.ALL -> true
                    StreamingServiceFilter.ANIME -> item.type == MediaType.ANIME ||
                        item.type == MediaType.OVA ||
                        rowIsAnime
                    else -> row.title.contains(selectedService.label, ignoreCase = true) ||
                        row.providerName.contains(selectedService.label, ignoreCase = true)
                }
                matchesTab && matchesSvc
            }
            if (items.isEmpty()) null else row.copy(items = items)
        }
        if (matched.isEmpty() && selectedProviderId != null && homeRows.isNotEmpty() &&
            selectedService == StreamingServiceFilter.ALL
        ) {
            homeRows
        } else {
            matched
        }
    }

    val filteredRows = if (selectedService == StreamingServiceFilter.ANIME && serviceAddonRows.isNotEmpty()) {
        serviceAddonRows + providerFilteredRows
    } else {
        providerFilteredRows
    }

    val rowKeys = uniqueKeys(filteredRows) { "${it.providerId}:${it.id}" }

    val candidateSource = if (isFeedService) feedItems else filteredRows.asSequence().flatMap { it.items.asSequence() }.toList()
    val heroItems = candidateSource
        .asSequence()
        .filter { !it.posterUrl.isNullOrBlank() }
        .distinctBy { "${it.providerId}:${it.id}" }
        .take(8)
        .map { item ->
            val url = item.posterUrl
            if (url != null && url.startsWith("https://image.tmdb.org/t/p/w500/")) {
                item.copy(posterUrl = url.replace("/t/p/w500/", "/t/p/w780/"))
            } else {
                item
            }
        }
        .toList()

    return HomeDerivedState(
        filteredRows = filteredRows,
        rowKeys = rowKeys,
        heroItems = heroItems
    )
}

@Composable
private fun HeroPagerDots(
    count: Int,
    pagerState: PagerState,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val currentPage = pagerState.currentPage
        repeat(count) { index ->
            val active = currentPage == index
            Box(
                modifier = Modifier
                    .height(6.dp)
                    .width(if (active) 22.dp else 6.dp)
                    .clip(CircleShape)
                    .background(if (active) accent else Color.White.copy(alpha = 0.35f))
            )
        }
    }
}
