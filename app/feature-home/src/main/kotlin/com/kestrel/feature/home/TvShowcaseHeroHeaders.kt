// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.rememberKestrelTvImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.TvHomeHeaderStyle
import java.util.Locale

private val ShowcaseVioletStart = Color(0xFF5B35D5)
private val ShowcaseVioletEnd = Color(0xFF7E52FF)
private val ShowcaseGlassSurface = Color(0xA6131623)
private val ShowcaseGlassPillBg = Color(0x881A1D2C)
private val ShowcaseRimLavender = Color(0xFFD8B4FE)

/**
 * Six TV Home Header designs matching the Kizaku visual identity and reference layouts:
 * 1. [TvHomeHeaderStyle.SPLIT_POSTER_CAROUSEL] — Split left info & violet Watch Now CTA + right portrait carousel
 * 2. [TvHomeHeaderStyle.WIDESCREEN_CAROUSEL] — Three-card center-focused 16:9 widescreen hero carousel
 * 3. [TvHomeHeaderStyle.GLASS_SHOWCASE_CARD] — Unified frosted glass hero container with inset right portrait poster
 * 4. [TvHomeHeaderStyle.FIVE_CARD_CENTER_STRIP] — Left glass info card + 5-card symmetrical center-hero poster strip
 * 5. [TvHomeHeaderStyle.TILTED_FAN_SHOWCASE] — Left info panel + angled 3D perspective poster fan
 * 6. [TvHomeHeaderStyle.STACKED_DECK_HERO] — Left glass info card + layered 3D stacked poster deck
 */
@Composable
internal fun TvShowcaseHeroHeader(
    style: TvHomeHeaderStyle,
    media: MediaSummary,
    enrichedDetails: MediaDetails?,
    spotlightItems: List<MediaSummary>,
    activeSpotlightIndex: Int,
    headerScale: Float,
    rootBg: Color,
    remainingMs: Long? = null,
    activeProvider: ProviderOption? = null,
    providerCount: Int = 0,
    providerLoading: Boolean = false,
    showTopProvider: Boolean = false,
    onOpenSidebar: (() -> Unit)? = null,
    onOpenSearch: () -> Unit = {},
    onOpenProviderPicker: () -> Unit = {},
    providerButtonFocusRequester: FocusRequester? = null,
    playFocusRequester: FocusRequester? = null,
    firstRowFocusRequester: FocusRequester? = null,
    onRequestMetadata: () -> Unit = {},
    onStepSpotlight: (Int) -> Unit = {},
    onSelectSpotlight: (Int) -> Unit = {},
    onPlayClick: () -> Unit,
    onInfoClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiScale = headerScale.coerceIn(0.80f, 1.24f)
    val mediaKey = heroKey(media)
    val latestRequestMetadata by rememberUpdatedState(onRequestMetadata)

    LaunchedEffect(mediaKey) {
        latestRequestMetadata()
    }

    val effectiveSpotlight = remember(spotlightItems, media) {
        spotlightItems.ifEmpty { listOf(media) }
    }
    val safeIndex = activeSpotlightIndex.coerceIn(0, effectiveSpotlight.lastIndex)
    val headers = enrichedDetails?.posterHeaders?.takeIf { it.isNotEmpty() } ?: media.posterHeaders
    val backdropUrl = enrichedDetails?.backdropUrl?.takeIf { it.isNotBlank() }
        ?: media.backdropUrl?.takeIf { it.isNotBlank() }
        ?: enrichedDetails?.posterUrl?.takeIf { it.isNotBlank() }
        ?: media.posterUrl

    val heroDownModifier = if (firstRowFocusRequester != null) {
        Modifier.focusProperties { down = firstRowFocusRequester }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(rootBg)
    ) {
        // Ambient full-bleed blurred-atmosphere backdrop fading smoothly into rootBg
        if (backdropUrl != null) {
            Crossfade(
                targetState = backdropUrl,
                animationSpec = tween(durationMillis = 260),
                label = "tvShowcaseBackdrop",
                modifier = Modifier.matchParentSize()
            ) { targetUrl ->
                val req = rememberKestrelTvImageRequest(
                    url = targetUrl,
                    headers = headers,
                    width = 960,
                    height = 540,
                    fastScroll = false
                )
                if (req != null) {
                    AsyncImage(
                        model = req,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = 0.36f }
                    )
                }
            }
        }

        // Layered atmospheric scrims keeping text sharp and blending bottom into content rails
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color(0x5542247A),
                            Color(0xBB07080E),
                            rootBg
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x8805060B),
                            0.55f to Color.Transparent,
                            0.88f to rootBg.copy(alpha = 0.88f),
                            1.0f to rootBg
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy((12f * uiScale).dp)
        ) {
            // Top Bar: Brand Title ("Kizaku") left + Circular Search & Provider Pill right
            TvShowcaseTopBar(
                activeProvider = activeProvider,
                providerCount = providerCount,
                providerLoading = providerLoading,
                showTopProvider = showTopProvider,
                onOpenSidebar = onOpenSidebar,
                onOpenSearch = onOpenSearch,
                onOpenProviderPicker = onOpenProviderPicker,
                providerButtonFocusRequester = providerButtonFocusRequester
            )

            when (style) {
                TvHomeHeaderStyle.SPLIT_POSTER_CAROUSEL -> {
                    SplitPosterCarouselHeader(
                        media = media,
                        enrichedDetails = enrichedDetails,
                        spotlight = effectiveSpotlight,
                        activeIndex = safeIndex,
                        uiScale = uiScale,
                        remainingMs = remainingMs,
                        heroDownModifier = heroDownModifier,
                        onOpenSidebar = onOpenSidebar,
                        playFocusRequester = playFocusRequester,
                        onStepSpotlight = onStepSpotlight,
                        onSelectSpotlight = onSelectSpotlight,
                        onPlayClick = onPlayClick,
                        onInfoClick = onInfoClick
                    )
                }
                TvHomeHeaderStyle.WIDESCREEN_CAROUSEL -> {
                    WidescreenCenterCarouselHeader(
                        spotlight = effectiveSpotlight,
                        activeIndex = safeIndex,
                        uiScale = uiScale,
                        heroDownModifier = heroDownModifier,
                        onOpenSidebar = onOpenSidebar,
                        playFocusRequester = playFocusRequester,
                        onStepSpotlight = onStepSpotlight,
                        onSelectSpotlight = onSelectSpotlight,
                        onPlayClick = onPlayClick
                    )
                }
                TvHomeHeaderStyle.GLASS_SHOWCASE_CARD -> {
                    GlassShowcaseCardHeader(
                        media = media,
                        enrichedDetails = enrichedDetails,
                        spotlightCount = effectiveSpotlight.size,
                        activeIndex = safeIndex,
                        uiScale = uiScale,
                        remainingMs = remainingMs,
                        heroDownModifier = heroDownModifier,
                        onOpenSidebar = onOpenSidebar,
                        playFocusRequester = playFocusRequester,
                        onStepSpotlight = onStepSpotlight,
                        onSelectSpotlight = onSelectSpotlight,
                        onPlayClick = onPlayClick,
                        onInfoClick = onInfoClick
                    )
                }
                TvHomeHeaderStyle.FIVE_CARD_CENTER_STRIP -> {
                    FiveCardCenterStripHeader(
                        media = media,
                        enrichedDetails = enrichedDetails,
                        spotlight = effectiveSpotlight,
                        activeIndex = safeIndex,
                        uiScale = uiScale,
                        remainingMs = remainingMs,
                        heroDownModifier = heroDownModifier,
                        onOpenSidebar = onOpenSidebar,
                        playFocusRequester = playFocusRequester,
                        onStepSpotlight = onStepSpotlight,
                        onSelectSpotlight = onSelectSpotlight,
                        onPlayClick = onPlayClick,
                        onInfoClick = onInfoClick
                    )
                }
                TvHomeHeaderStyle.TILTED_FAN_SHOWCASE -> {
                    TiltedFanShowcaseHeader(
                        media = media,
                        enrichedDetails = enrichedDetails,
                        spotlight = effectiveSpotlight,
                        activeIndex = safeIndex,
                        uiScale = uiScale,
                        remainingMs = remainingMs,
                        heroDownModifier = heroDownModifier,
                        onOpenSidebar = onOpenSidebar,
                        playFocusRequester = playFocusRequester,
                        onStepSpotlight = onStepSpotlight,
                        onSelectSpotlight = onSelectSpotlight,
                        onPlayClick = onPlayClick,
                        onInfoClick = onInfoClick
                    )
                }
                TvHomeHeaderStyle.STACKED_DECK_HERO -> {
                    StackedDeckHeroHeader(
                        media = media,
                        enrichedDetails = enrichedDetails,
                        spotlight = effectiveSpotlight,
                        activeIndex = safeIndex,
                        uiScale = uiScale,
                        remainingMs = remainingMs,
                        heroDownModifier = heroDownModifier,
                        onOpenSidebar = onOpenSidebar,
                        playFocusRequester = playFocusRequester,
                        onStepSpotlight = onStepSpotlight,
                        onSelectSpotlight = onSelectSpotlight,
                        onPlayClick = onPlayClick,
                        onInfoClick = onInfoClick
                    )
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun TvShowcaseTopBar(
    activeProvider: ProviderOption?,
    providerCount: Int,
    providerLoading: Boolean,
    showTopProvider: Boolean,
    onOpenSidebar: (() -> Unit)?,
    onOpenSearch: () -> Unit,
    onOpenProviderPicker: () -> Unit,
    providerButtonFocusRequester: FocusRequester?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 28.dp, end = 28.dp, top = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        var brandFocused by remember { mutableStateOf(false) }
        Text(
            text = "Kizaku",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = if (brandFocused) Color.Black else Color.White,
            modifier = Modifier
                .then(
                    if (onOpenSidebar != null) {
                        Modifier
                            .onFocusChanged { brandFocused = it.isFocused || it.hasFocus }
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.04f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = Color.Transparent,
                                focusedBackground = Color.White,
                                unfocusedBackground = Color.Transparent,
                                onClick = onOpenSidebar
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    } else {
                        Modifier
                    }
                )
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            var searchFocused by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .onFocusChanged { searchFocused = it.isFocused || it.hasFocus }
                    .tvFocusable(
                        shape = CircleShape,
                        focusedScale = 1.07f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.20f),
                        focusedBackground = Color.White,
                        unfocusedBackground = Color.Black.copy(alpha = 0.50f),
                        onClick = onOpenSearch
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = "Search",
                    tint = if (searchFocused) Color.Black else Color.White,
                    modifier = Modifier.size(18.dp)
                )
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

// ---------------------------------------------------------------------------------------------
// Design 1: Split Poster Carousel (Reference PNG 1)
// ---------------------------------------------------------------------------------------------
@Composable
private fun SplitPosterCarouselHeader(
    media: MediaSummary,
    enrichedDetails: MediaDetails?,
    spotlight: List<MediaSummary>,
    activeIndex: Int,
    uiScale: Float,
    remainingMs: Long?,
    heroDownModifier: Modifier,
    onOpenSidebar: (() -> Unit)?,
    playFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onSelectSpotlight: (Int) -> Unit,
    onPlayClick: () -> Unit,
    onInfoClick: () -> Unit
) {
    val posterHeight = (254f * uiScale).dp
    val posterWidth = (176f * uiScale).dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 34.dp, end = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left Info Column (~46%)
        ShowcaseMetadataBlock(
            media = media,
            enrichedDetails = enrichedDetails,
            uiScale = uiScale,
            titleFontSize = (38f * uiScale).sp,
            maxSynopsisLines = 2,
            remainingMs = remainingMs,
            useVioletPrimaryCta = true,
            heroDownModifier = heroDownModifier,
            onOpenSidebar = onOpenSidebar,
            playFocusRequester = playFocusRequester,
            onPlayClick = onPlayClick,
            onInfoClick = onInfoClick,
            modifier = Modifier.weight(0.46f)
        )

        // Right Peeking Portrait Poster Carousel (~54%)
        Column(
            modifier = Modifier.weight(0.54f),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val visibleCount = minOf(3, spotlight.size)
                for (offset in 0 until visibleCount) {
                    val idx = (activeIndex + offset) % spotlight.size
                    val item = spotlight[idx]
                    val isActive = offset == 0
                    val cardW = if (isActive) posterWidth else posterWidth * 0.92f
                    val cardH = if (isActive) posterHeight else posterHeight * 0.92f

                    ShowcasePosterCard(
                        item = item,
                        isActive = isActive,
                        cornerRadius = 18.dp,
                        alpha = if (isActive) 1f else 0.72f,
                        onStepSpotlight = onStepSpotlight,
                        onClick = {
                            if (isActive) onPlayClick() else onSelectSpotlight(idx)
                        },
                        modifier = Modifier
                            .width(cardW)
                            .height(cardH)
                    )
                }
            }

            if (spotlight.size > 1) {
                Box(
                    modifier = Modifier.width(posterWidth),
                    contentAlignment = Alignment.Center
                ) {
                    ShowcaseCarouselDots(
                        count = spotlight.size,
                        activeIndex = activeIndex,
                        heroDownModifier = heroDownModifier,
                        onStepSpotlight = onStepSpotlight,
                        onSelectSpotlight = onSelectSpotlight
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Design 2: Widescreen Center-Focused 3-Card Carousel (Reference PNG 2)
// ---------------------------------------------------------------------------------------------
@Composable
private fun WidescreenCenterCarouselHeader(
    spotlight: List<MediaSummary>,
    activeIndex: Int,
    uiScale: Float,
    heroDownModifier: Modifier,
    onOpenSidebar: (() -> Unit)?,
    playFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onSelectSpotlight: (Int) -> Unit,
    onPlayClick: () -> Unit
) {
    val centerHeight = (292f * uiScale).dp
    val sideHeight = (262f * uiScale).dp

    val prevIdx = ((activeIndex - 1) + spotlight.size) % spotlight.size
    val nextIdx = (activeIndex + 1) % spotlight.size

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(centerHeight),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left peeking widescreen card
            if (spotlight.size > 1) {
                val leftItem = spotlight[prevIdx]
                ShowcaseLandscapeCard(
                    item = leftItem,
                    isActive = false,
                    cornerRadius = 18.dp,
                    alpha = 0.60f,
                    onClick = { onSelectSpotlight(prevIdx) },
                    modifier = Modifier
                        .weight(0.21f)
                        .height(sideHeight)
                )
            } else {
                Spacer(modifier = Modifier.weight(0.21f))
            }

            // Center glowing widescreen hero card
            val centerItem = spotlight[activeIndex]
            ShowcaseLandscapeCard(
                item = centerItem,
                isActive = true,
                cornerRadius = 22.dp,
                alpha = 1f,
                focusRequester = playFocusRequester,
                extraModifier = heroDownModifier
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
                        } else false
                    },
                onClick = onPlayClick,
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxHeight()
                    .zIndex(2f)
            )

            // Right peeking widescreen card
            if (spotlight.size > 1) {
                val rightItem = spotlight[nextIdx]
                ShowcaseLandscapeCard(
                    item = rightItem,
                    isActive = false,
                    cornerRadius = 18.dp,
                    alpha = 0.60f,
                    onClick = { onSelectSpotlight(nextIdx) },
                    modifier = Modifier
                        .weight(0.21f)
                        .height(sideHeight)
                )
            } else {
                Spacer(modifier = Modifier.weight(0.21f))
            }
        }

        if (spotlight.size > 1) {
            ShowcaseCarouselDots(
                count = spotlight.size,
                activeIndex = activeIndex,
                heroDownModifier = heroDownModifier,
                onStepSpotlight = onStepSpotlight,
                onSelectSpotlight = onSelectSpotlight
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Design 3: Unified Frosted Glass Showcase Card (Reference PNG 3)
// ---------------------------------------------------------------------------------------------
@Composable
private fun GlassShowcaseCardHeader(
    media: MediaSummary,
    enrichedDetails: MediaDetails?,
    spotlightCount: Int,
    activeIndex: Int,
    uiScale: Float,
    remainingMs: Long?,
    heroDownModifier: Modifier,
    onOpenSidebar: (() -> Unit)?,
    playFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onSelectSpotlight: (Int) -> Unit,
    onPlayClick: () -> Unit,
    onInfoClick: () -> Unit
) {
    val containerHeight = (288f * uiScale).dp
    val containerShape = RoundedCornerShape(26.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(containerHeight)
                .clip(containerShape)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xB8141826),
                            Color(0x96141826),
                            Color(0x66141826)
                        )
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.18f), containerShape)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShowcaseMetadataBlock(
                    media = media,
                    enrichedDetails = enrichedDetails,
                    uiScale = uiScale,
                    titleFontSize = (36f * uiScale).sp,
                    maxSynopsisLines = 2,
                    remainingMs = remainingMs,
                    useVioletPrimaryCta = false,
                    heroDownModifier = heroDownModifier,
                    onOpenSidebar = onOpenSidebar,
                    playFocusRequester = playFocusRequester,
                    onPlayClick = onPlayClick,
                    onInfoClick = onInfoClick,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 28.dp, end = 24.dp, top = 20.dp, bottom = 20.dp)
                )

                // Inset right vertical portrait poster snapping cleanly into card right edge
                ShowcasePosterCard(
                    item = media,
                    isActive = true,
                    cornerRadius = 24.dp,
                    alpha = 1f,
                    onStepSpotlight = onStepSpotlight,
                    onClick = onPlayClick,
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(0.75f)
                )
            }
        }

        if (spotlightCount > 1) {
            ShowcaseCarouselDots(
                count = spotlightCount,
                activeIndex = activeIndex,
                heroDownModifier = heroDownModifier,
                onStepSpotlight = onStepSpotlight,
                onSelectSpotlight = onSelectSpotlight
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Design 4: Left Glass Info Card + 5-Card Symmetrical Center Poster Strip (Reference PNG 4)
// ---------------------------------------------------------------------------------------------
@Composable
private fun FiveCardCenterStripHeader(
    media: MediaSummary,
    enrichedDetails: MediaDetails?,
    spotlight: List<MediaSummary>,
    activeIndex: Int,
    uiScale: Float,
    remainingMs: Long?,
    heroDownModifier: Modifier,
    onOpenSidebar: (() -> Unit)?,
    playFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onSelectSpotlight: (Int) -> Unit,
    onPlayClick: () -> Unit,
    onInfoClick: () -> Unit
) {
    val rowHeight = (292f * uiScale).dp
    val sidePosterHeight = (242f * uiScale).dp
    val glassShape = RoundedCornerShape(22.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Left Glass Info Panel (~31%)
        Box(
            modifier = Modifier
                .weight(0.32f)
                .height(rowHeight)
                .clip(glassShape)
                .background(ShowcaseGlassSurface)
                .border(1.dp, Color.White.copy(alpha = 0.16f), glassShape)
                .padding(horizontal = 18.dp, vertical = 18.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            ShowcaseMetadataBlock(
                media = media,
                enrichedDetails = enrichedDetails,
                uiScale = (uiScale * 0.88f).coerceAtLeast(0.76f),
                titleFontSize = (28f * uiScale).sp,
                maxSynopsisLines = 3,
                remainingMs = remainingMs,
                useVioletPrimaryCta = false,
                heroDownModifier = heroDownModifier,
                onOpenSidebar = onOpenSidebar,
                playFocusRequester = playFocusRequester,
                onPlayClick = onPlayClick,
                onInfoClick = onInfoClick
            )
        }

        // Right 5-Card Symmetrical Center-Hero Poster Strip (~68%)
        Column(
            modifier = Modifier.weight(0.68f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(rowHeight),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val offsets = listOf(-2, -1, 0, 1, 2)
                offsets.forEach { offset ->
                    val idx = ((activeIndex + offset) % spotlight.size + spotlight.size) % spotlight.size
                    val item = spotlight[idx]
                    val isCenter = offset == 0
                    val weightValue = if (isCenter) 1.38f else 0.90f

                    ShowcasePosterCard(
                        item = item,
                        isActive = isCenter,
                        cornerRadius = if (isCenter) 18.dp else 14.dp,
                        alpha = if (isCenter) 1f else 0.62f,
                        onStepSpotlight = onStepSpotlight,
                        onClick = {
                            if (isCenter) onPlayClick() else onSelectSpotlight(idx)
                        },
                        modifier = Modifier
                            .weight(weightValue)
                            .height(if (isCenter) rowHeight else sidePosterHeight)
                            .zIndex(if (isCenter) 2f else 0f)
                    )
                }
            }

            if (spotlight.size > 1) {
                ShowcaseCarouselDots(
                    count = spotlight.size,
                    activeIndex = activeIndex,
                    heroDownModifier = heroDownModifier,
                    onStepSpotlight = onStepSpotlight,
                    onSelectSpotlight = onSelectSpotlight
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Design 5: Tilted Poster Fan Showcase
// ---------------------------------------------------------------------------------------------
@Composable
private fun TiltedFanShowcaseHeader(
    media: MediaSummary,
    enrichedDetails: MediaDetails?,
    spotlight: List<MediaSummary>,
    activeIndex: Int,
    uiScale: Float,
    remainingMs: Long?,
    heroDownModifier: Modifier,
    onOpenSidebar: (() -> Unit)?,
    playFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onSelectSpotlight: (Int) -> Unit,
    onPlayClick: () -> Unit,
    onInfoClick: () -> Unit
) {
    val posterH = (264f * uiScale).dp
    val posterW = (178f * uiScale).dp
    val density = LocalDensity.current.density
    val prevIdx = ((activeIndex - 1) + spotlight.size) % spotlight.size
    val nextIdx = (activeIndex + 1) % spotlight.size

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ShowcaseMetadataBlock(
            media = media,
            enrichedDetails = enrichedDetails,
            uiScale = uiScale,
            titleFontSize = (36f * uiScale).sp,
            maxSynopsisLines = 2,
            remainingMs = remainingMs,
            useVioletPrimaryCta = true,
            heroDownModifier = heroDownModifier,
            onOpenSidebar = onOpenSidebar,
            playFocusRequester = playFocusRequester,
            onPlayClick = onPlayClick,
            onInfoClick = onInfoClick,
            modifier = Modifier.weight(0.44f)
        )

        Column(
            modifier = Modifier.weight(0.56f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(posterH + 14.dp),
                contentAlignment = Alignment.Center
            ) {
                if (spotlight.size > 1) {
                    ShowcasePosterCard(
                        item = spotlight[prevIdx],
                        isActive = false,
                        cornerRadius = 16.dp,
                        alpha = 0.68f,
                        onStepSpotlight = onStepSpotlight,
                        onClick = { onSelectSpotlight(prevIdx) },
                        modifier = Modifier
                            .offset(x = (-122f * uiScale).dp, y = 8.dp)
                            .width(posterW * 0.86f)
                            .height(posterH * 0.86f)
                            .graphicsLayer {
                                cameraDistance = 14f * density
                                rotationZ = -7.5f
                                rotationY = 12f
                            }
                    )
                    ShowcasePosterCard(
                        item = spotlight[nextIdx],
                        isActive = false,
                        cornerRadius = 16.dp,
                        alpha = 0.68f,
                        onStepSpotlight = onStepSpotlight,
                        onClick = { onSelectSpotlight(nextIdx) },
                        modifier = Modifier
                            .offset(x = (122f * uiScale).dp, y = 8.dp)
                            .width(posterW * 0.86f)
                            .height(posterH * 0.86f)
                            .graphicsLayer {
                                cameraDistance = 14f * density
                                rotationZ = 7.5f
                                rotationY = -12f
                            }
                    )
                }

                ShowcasePosterCard(
                    item = spotlight[activeIndex],
                    isActive = true,
                    cornerRadius = 20.dp,
                    alpha = 1f,
                    onStepSpotlight = onStepSpotlight,
                    onClick = onPlayClick,
                    modifier = Modifier
                        .width(posterW)
                        .height(posterH)
                        .zIndex(2f)
                )
            }

            if (spotlight.size > 1) {
                ShowcaseCarouselDots(
                    count = spotlight.size,
                    activeIndex = activeIndex,
                    heroDownModifier = heroDownModifier,
                    onStepSpotlight = onStepSpotlight,
                    onSelectSpotlight = onSelectSpotlight
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Design 6: Stacked Poster Deck Hero
// ---------------------------------------------------------------------------------------------
@Composable
private fun StackedDeckHeroHeader(
    media: MediaSummary,
    enrichedDetails: MediaDetails?,
    spotlight: List<MediaSummary>,
    activeIndex: Int,
    uiScale: Float,
    remainingMs: Long?,
    heroDownModifier: Modifier,
    onOpenSidebar: (() -> Unit)?,
    playFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onSelectSpotlight: (Int) -> Unit,
    onPlayClick: () -> Unit,
    onInfoClick: () -> Unit
) {
    val posterH = (268f * uiScale).dp
    val posterW = (182f * uiScale).dp
    val glassShape = RoundedCornerShape(24.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 30.dp),
        horizontalArrangement = Arrangement.spacedBy(26.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(0.48f)
                .clip(glassShape)
                .background(ShowcaseGlassSurface)
                .border(1.dp, Color.White.copy(alpha = 0.16f), glassShape)
                .padding(horizontal = 22.dp, vertical = 20.dp)
        ) {
            ShowcaseMetadataBlock(
                media = media,
                enrichedDetails = enrichedDetails,
                uiScale = uiScale,
                titleFontSize = (34f * uiScale).sp,
                maxSynopsisLines = 3,
                remainingMs = remainingMs,
                useVioletPrimaryCta = false,
                heroDownModifier = heroDownModifier,
                onOpenSidebar = onOpenSidebar,
                playFocusRequester = playFocusRequester,
                onPlayClick = onPlayClick,
                onInfoClick = onInfoClick
            )
        }

        Column(
            modifier = Modifier.weight(0.52f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(posterW + 84.dp)
                    .height(posterH),
                contentAlignment = Alignment.CenterStart
            ) {
                for (depth in 2 downTo 1) {
                    if (spotlight.size > depth) {
                        val idx = (activeIndex + depth) % spotlight.size
                        val scale = if (depth == 1) 0.91f else 0.82f
                        val alpha = if (depth == 1) 0.72f else 0.44f
                        val offsetDp = (depth * 32f * uiScale).dp
                        ShowcasePosterCard(
                            item = spotlight[idx],
                            isActive = false,
                            cornerRadius = 18.dp,
                            alpha = alpha,
                            onStepSpotlight = onStepSpotlight,
                            onClick = { onSelectSpotlight(idx) },
                            modifier = Modifier
                                .offset(x = offsetDp)
                                .width(posterW)
                                .height(posterH)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                }
                                .zIndex((2 - depth).toFloat())
                        )
                    }
                }

                ShowcasePosterCard(
                    item = spotlight[activeIndex],
                    isActive = true,
                    cornerRadius = 20.dp,
                    alpha = 1f,
                    onStepSpotlight = onStepSpotlight,
                    onClick = onPlayClick,
                    modifier = Modifier
                        .width(posterW)
                        .height(posterH)
                        .zIndex(3f)
                )
            }

            if (spotlight.size > 1) {
                ShowcaseCarouselDots(
                    count = spotlight.size,
                    activeIndex = activeIndex,
                    heroDownModifier = heroDownModifier,
                    onStepSpotlight = onStepSpotlight,
                    onSelectSpotlight = onSelectSpotlight
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Shared Metadata Block, Cards & Carousel Dots
// ---------------------------------------------------------------------------------------------
@Composable
private fun ShowcaseMetadataBlock(
    media: MediaSummary,
    enrichedDetails: MediaDetails?,
    uiScale: Float,
    titleFontSize: androidx.compose.ui.unit.TextUnit,
    maxSynopsisLines: Int,
    remainingMs: Long?,
    useVioletPrimaryCta: Boolean,
    heroDownModifier: Modifier,
    onOpenSidebar: (() -> Unit)?,
    playFocusRequester: FocusRequester?,
    onPlayClick: () -> Unit,
    onInfoClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val textMetaScale = uiScale.coerceIn(0.84f, 1.12f)
    val textShadow = remember {
        Shadow(
            color = Color.Black.copy(alpha = 0.75f),
            offset = Offset(0f, 2f),
            blurRadius = 10f
        )
    }

    Crossfade(
        targetState = media to enrichedDetails,
        animationSpec = tween(durationMillis = 160),
        label = "tvShowcaseMetaFade",
        modifier = modifier
    ) { (heroItem, heroDet) ->
        val itemHeaders = heroDet?.posterHeaders?.takeIf { it.isNotEmpty() } ?: heroItem.posterHeaders
        val displayTitle = heroDet?.title?.takeIf { it.isNotBlank() } ?: heroItem.title
        val logoUrl = heroDet?.logoUrl?.takeIf { it.isNotBlank() }
        var logoFailed by remember(logoUrl) { mutableStateOf(false) }
        val rawLogoReq = rememberKestrelImageRequest(logoUrl, itemHeaders, 520, 180)
        val logoReq = if (!logoFailed) rawLogoReq else null

        val eyebrowText = when {
            remainingMs != null && remainingMs > 60_000L -> "Continue Watching"
            heroItem.type == MediaType.ANIME -> "Trending Now"
            heroItem.type == MediaType.TV_SERIES || heroItem.type == MediaType.OVA -> "Featured Series"
            else -> "Trending Now"
        }

        val displayRating = heroDet?.rating?.takeIf { it > 0.0 } ?: heroItem.rating?.takeIf { it > 0.0 }
        val genres = (heroDet?.tags?.takeIf { it.isNotEmpty() } ?: heroItem.genres)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(2)
        val yearText = (heroDet?.year ?: heroItem.year)?.toString()
        val plotText = heroDet?.plot?.trim()?.takeIf { it.isNotEmpty() }
            ?: heroItem.providerName.takeIf { it.isNotBlank() }?.let { "Available on $it" }

        Column(verticalArrangement = Arrangement.spacedBy((9f * textMetaScale).dp)) {
            // Eyebrow Pill: 🔥 Trending Now
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (useVioletPrimaryCta) Color(0x663B256E) else ShowcaseGlassPillBg
                    )
                    .border(
                        width = 1.dp,
                        color = if (useVioletPrimaryCta) Color(0x889B7BFF) else Color.White.copy(alpha = 0.22f),
                        shape = CircleShape
                    )
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.LocalFireDepartment,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = eyebrowText,
                    fontSize = (11.5f * textMetaScale).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1
                )
            }

            // Title / ClearLogo
            if (logoReq != null) {
                AsyncImage(
                    model = logoReq,
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    onError = { logoFailed = true },
                    modifier = Modifier
                        .widthIn(max = 320.dp * uiScale)
                        .heightIn(min = 38.dp * uiScale, max = 66.dp * uiScale)
                )
            } else {
                Text(
                    text = displayTitle,
                    fontSize = titleFontSize,
                    lineHeight = titleFontSize * 1.08f,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(shadow = textShadow)
                )
            }

            // Pipe-Separated Metadata Line: ★ 8.8 | Action | Adventure | 2024
            if (displayRating != null || genres.isNotEmpty() || yearText != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (displayRating != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size((13f * textMetaScale).dp)
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f", displayRating),
                                fontSize = (13f * textMetaScale).sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                    val segments = buildList {
                        addAll(genres)
                        if (yearText != null) add(yearText)
                    }
                    segments.forEachIndexed { idx, part ->
                        if (displayRating != null || idx > 0) {
                            Text(
                                text = "|",
                                fontSize = (13f * textMetaScale).sp,
                                color = Color.White.copy(alpha = 0.42f)
                            )
                        }
                        Text(
                            text = part,
                            fontSize = (13f * textMetaScale).sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.88f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Synopsis
            if (!plotText.isNullOrBlank()) {
                Text(
                    text = plotText,
                    fontSize = (13f * textMetaScale).sp,
                    lineHeight = (18.5f * textMetaScale).sp,
                    color = Color.White.copy(alpha = 0.84f),
                    maxLines = maxSynopsisLines,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            // CTA Row: [ ▶ Watch Now ]  ( ⓘ )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val playLabel = if (remainingMs != null && remainingMs > 60_000L) "Resume" else "Watch Now"
                var playFocused by remember { mutableStateOf(false) }

                Row(
                    modifier = Modifier
                        .then(heroDownModifier)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyUp && ev.key == Key.DirectionLeft && onOpenSidebar != null) {
                                onOpenSidebar()
                                true
                            } else {
                                false
                            }
                        }
                        .onFocusChanged { playFocused = it.isFocused || it.hasFocus }
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.06f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = if (useVioletPrimaryCta) Color.White.copy(alpha = 0.46f) else Color.White.copy(alpha = 0.28f),
                            focusedBorderWidth = 2.dp,
                            unfocusedBorderWidth = 1.dp,
                            focusedBackground = if (useVioletPrimaryCta) ShowcaseVioletEnd else Color.White,
                            unfocusedBackground = if (useVioletPrimaryCta) ShowcaseVioletStart else ShowcaseGlassPillBg,
                            focusRequester = playFocusRequester,
                            onClick = onPlayClick
                        )
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    val ctaTint = if (!useVioletPrimaryCta && playFocused) Color(0xFF111218) else Color.White
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = ctaTint,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = playLabel,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = ctaTint,
                        maxLines = 1
                    )
                }

                var infoFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .then(heroDownModifier)
                        .onFocusChanged { infoFocused = it.isFocused || it.hasFocus }
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.08f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
                            focusedBackground = Color.White,
                            unfocusedBackground = ShowcaseGlassPillBg,
                            onClick = onInfoClick
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "Info",
                        tint = if (infoFocused) Color(0xFF111218) else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ShowcasePosterCard(
    item: MediaSummary,
    isActive: Boolean,
    cornerRadius: Dp,
    alpha: Float,
    onStepSpotlight: (Int) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(cornerRadius)
    val animatedAlpha by animateFloatAsState(
        targetValue = alpha,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "posterCardAlpha"
    )
    val req = rememberKestrelTvImageRequest(
        url = item.posterUrl ?: item.backdropUrl,
        headers = item.posterHeaders,
        width = TvHomeScreenManager.TV_POSTER_W * 2,
        height = TvHomeScreenManager.TV_POSTER_H * 2,
        fastScroll = false
    )

    Box(
        modifier = modifier
            .graphicsLayer { this.alpha = animatedAlpha }
            .drawBehind {
                if (isActive) {
                    val cornerPx = cornerRadius.toPx()
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ShowcaseRimLavender.copy(alpha = 0.34f),
                                Color.Transparent
                            )
                        ),
                        cornerRadius = CornerRadius(cornerPx, cornerPx)
                    )
                }
            }
            .tvFocusable(
                shape = shape,
                focusedScale = if (isActive) 1.03f else 1.05f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = if (isActive) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.16f),
                focusedBorderWidth = 2.5.dp,
                unfocusedBorderWidth = if (isActive) 2.dp else 1.dp,
                onClick = onClick
            )
            .onPreviewKeyEvent { ev ->
                if (isActive && ev.type == KeyEventType.KeyUp) {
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
            .background(Color(0xFF12141E), shape)
    ) {
        if (req != null) {
            AsyncImage(
                model = req,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
            )
        }
    }
}

@Composable
private fun ShowcaseLandscapeCard(
    item: MediaSummary,
    isActive: Boolean,
    cornerRadius: Dp,
    alpha: Float,
    focusRequester: FocusRequester? = null,
    extraModifier: Modifier = Modifier,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(cornerRadius)
    val animatedAlpha by animateFloatAsState(
        targetValue = alpha,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "landscapeCardAlpha"
    )
    val req = rememberKestrelTvImageRequest(
        url = item.backdropUrl ?: item.posterUrl,
        headers = item.posterHeaders,
        width = TvHomeScreenManager.TV_HERO_BACKDROP_W,
        height = TvHomeScreenManager.TV_HERO_BACKDROP_H,
        fastScroll = false
    )

    Box(
        modifier = modifier
            .graphicsLayer { this.alpha = animatedAlpha }
            .then(extraModifier)
            .tvFocusable(
                shape = shape,
                focusedScale = if (isActive) 1.02f else 1.04f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = if (isActive) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.14f),
                focusedBorderWidth = 2.5.dp,
                unfocusedBorderWidth = if (isActive) 2.dp else 1.dp,
                focusRequester = focusRequester,
                onClick = onClick
            )
            .background(Color(0xFF12141E), shape)
    ) {
        if (req != null) {
            AsyncImage(
                model = req,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
            )
        }
    }
}

@Composable
private fun ShowcaseCarouselDots(
    count: Int,
    activeIndex: Int,
    heroDownModifier: Modifier,
    onStepSpotlight: (Int) -> Unit,
    onSelectSpotlight: (Int) -> Unit
) {
    val visibleCount = count.coerceAtMost(7)
    var dotsFocused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .then(heroDownModifier)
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
                focusedScale = 1.08f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = Color.Transparent,
                focusedBackground = Color.Black.copy(alpha = 0.65f),
                unfocusedBackground = Color.Transparent,
                onClick = { onStepSpotlight(1) }
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val safeActive = activeIndex % visibleCount
        for (i in 0 until visibleCount) {
            val isActive = i == safeActive
            val dotWidth by animateDpAsState(
                targetValue = if (isActive) 20.dp else 5.dp,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                label = "showcaseDotWidth_$i"
            )
            Box(
                modifier = Modifier
                    .width(dotWidth)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isActive -> Color.White
                            dotsFocused -> Color.White.copy(alpha = 0.56f)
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
