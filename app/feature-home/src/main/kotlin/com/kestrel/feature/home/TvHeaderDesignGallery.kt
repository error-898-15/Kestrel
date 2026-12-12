// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.rememberKestrelTvImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.TvHomeHeaderStyle
import java.util.Locale

private val KizakuDeepBackdrop = Color(0xFF090612)
private val KizakuPlumGlow = Color(0xFF8B5CF6)
private val KizakuLavenderRim = Color(0xFFD8C4FF)
private val KizakuGlassFill = Color(0x99161126)
private val KizakuGlassBorder = Color(0x40FFFFFF)
private val KizakuCtaStart = Color(0xCC5B3FA8)
private val KizakuCtaEnd = Color(0xCC2A1A52)

/**
 * Unified TV Home Header Gallery rendering all six ambient-glass TV header designs:
 * 1. [TvHomeHeaderStyle.SPLIT_POSTER_CAROUSEL]   — Left editorial details + glowing vertical poster strip
 * 2. [TvHomeHeaderStyle.CENTERED_CINEMA_FRAME]   — Floating centered widescreen cinema banner
 * 3. [TvHomeHeaderStyle.GLASS_SPLIT_SHOWCASE]    — Frosted glass showcase card + overlapping glowing poster
 * 4. [TvHomeHeaderStyle.FIVE_CARD_SPOTLIGHT_DECK]— Compact glass info panel + 5-card spotlight poster deck
 * 5. [TvHomeHeaderStyle.WIDE_PEEK_CAROUSEL]      — 3-panel widescreen center-stage peek carousel
 * 6. [TvHomeHeaderStyle.AMBIENT_GLASS_STAGE]     — Widescreen cinema stage + floating frosted-glass bottom dock
 *
 * All six designs share full Android TV D-pad focus choreography (Left/Right spotlight stepping,
 * Down into the first content row, Up to the provider selector) and display strictly authentic
 * metadata from [media] and [enrichedDetails].
 */
@Composable
internal fun TvHeaderDesignGallery(
    style: TvHomeHeaderStyle,
    media: MediaSummary,
    spotlightItems: List<MediaSummary>,
    enrichedDetails: MediaDetails?,
    headerHeight: Dp,
    headerScale: Float,
    rootBg: Color,
    activeProvider: ProviderOption?,
    providerCount: Int,
    providerLoading: Boolean,
    showTopProvider: Boolean,
    onOpenSidebar: (() -> Unit)?,
    onOpenProviderPicker: () -> Unit,
    providerButtonFocusRequester: FocusRequester?,
    playFocusRequester: FocusRequester?,
    firstRowFocusRequester: FocusRequester?,
    inWatchlist: Boolean,
    activeSpotlightIndex: Int,
    onRequestMetadata: (MediaSummary) -> Unit,
    onStepSpotlight: (Int) -> Unit,
    onSelectSpotlight: (Int) -> Unit,
    onPlayClick: (MediaSummary) -> Unit,
    onToggleWatchlist: (MediaSummary) -> Unit,
    onInfoClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeSpotlight = remember(spotlightItems, media) {
        if (spotlightItems.isNotEmpty()) spotlightItems else listOf(media)
    }
    val safeIndex = activeSpotlightIndex.coerceIn(0, (safeSpotlight.size - 1).coerceAtLeast(0))
    val activeItem = safeSpotlight.getOrNull(safeIndex) ?: media
    val backdropUrl = enrichedDetails?.backdropUrl
        ?: activeItem.backdropUrl
        ?: enrichedDetails?.posterUrl
        ?: activeItem.posterUrl

    LaunchedEffect(activeItem.id, activeItem.providerId) {
        onRequestMetadata(activeItem)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(headerHeight)
            .background(rootBg)
    ) {
        // Ambient blurred backdrop shared across all six header designs
        AmbientHeroBackdrop(
            imageUrl = backdropUrl,
            headers = activeItem.posterHeaders,
            rootBg = rootBg,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 12.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar: optional Home breadcrumb on left, optional Provider Selector on right
            if (onOpenSidebar != null || showTopProvider) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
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

            // Active Header Design Body
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                when (style) {
                    TvHomeHeaderStyle.SPLIT_POSTER_CAROUSEL -> SplitPosterCarouselHeader(
                        activeItem = activeItem,
                        spotlightItems = safeSpotlight,
                        activeIndex = safeIndex,
                        enrichedDetails = enrichedDetails,
                        headerScale = headerScale,
                        playFocusRequester = playFocusRequester,
                        firstRowFocusRequester = firstRowFocusRequester,
                        onStepSpotlight = onStepSpotlight,
                        onSelectSpotlight = onSelectSpotlight,
                        onPlayClick = { onPlayClick(activeItem) },
                        onInfoClick = { onInfoClick(activeItem) }
                    )

                    TvHomeHeaderStyle.CENTERED_CINEMA_FRAME -> CenteredCinemaFrameHeader(
                        activeItem = activeItem,
                        enrichedDetails = enrichedDetails,
                        headerScale = headerScale,
                        playFocusRequester = playFocusRequester,
                        firstRowFocusRequester = firstRowFocusRequester,
                        onStepSpotlight = onStepSpotlight,
                        onPlayClick = { onPlayClick(activeItem) }
                    )

                    TvHomeHeaderStyle.GLASS_SPLIT_SHOWCASE -> GlassSplitShowcaseHeader(
                        activeItem = activeItem,
                        enrichedDetails = enrichedDetails,
                        headerScale = headerScale,
                        playFocusRequester = playFocusRequester,
                        firstRowFocusRequester = firstRowFocusRequester,
                        onStepSpotlight = onStepSpotlight,
                        onPlayClick = { onPlayClick(activeItem) },
                        onInfoClick = { onInfoClick(activeItem) }
                    )

                    TvHomeHeaderStyle.FIVE_CARD_SPOTLIGHT_DECK -> FiveCardSpotlightDeckHeader(
                        activeItem = activeItem,
                        spotlightItems = safeSpotlight,
                        activeIndex = safeIndex,
                        enrichedDetails = enrichedDetails,
                        headerScale = headerScale,
                        playFocusRequester = playFocusRequester,
                        firstRowFocusRequester = firstRowFocusRequester,
                        onStepSpotlight = onStepSpotlight,
                        onSelectSpotlight = onSelectSpotlight,
                        onPlayClick = { onPlayClick(activeItem) },
                        onInfoClick = { onInfoClick(activeItem) }
                    )

                    TvHomeHeaderStyle.WIDE_PEEK_CAROUSEL -> WidePeekCarouselHeader(
                        activeItem = activeItem,
                        spotlightItems = safeSpotlight,
                        activeIndex = safeIndex,
                        enrichedDetails = enrichedDetails,
                        playFocusRequester = playFocusRequester,
                        firstRowFocusRequester = firstRowFocusRequester,
                        onStepSpotlight = onStepSpotlight,
                        onPlayClick = { onPlayClick(activeItem) }
                    )

                    TvHomeHeaderStyle.AMBIENT_GLASS_STAGE -> AmbientGlassStageHeader(
                        activeItem = activeItem,
                        spotlightItems = safeSpotlight,
                        activeIndex = safeIndex,
                        enrichedDetails = enrichedDetails,
                        headerScale = headerScale,
                        inWatchlist = inWatchlist,
                        playFocusRequester = playFocusRequester,
                        firstRowFocusRequester = firstRowFocusRequester,
                        onStepSpotlight = onStepSpotlight,
                        onSelectSpotlight = onSelectSpotlight,
                        onPlayClick = { onPlayClick(activeItem) },
                        onToggleWatchlist = { onToggleWatchlist(activeItem) },
                        onInfoClick = { onInfoClick(activeItem) }
                    )

                    else -> Unit
                }
            }

            // Centered Pagination Capsule & Dots Indicator
            if (safeSpotlight.size > 1) {
                TvSpotlightPaginationDots(
                    count = safeSpotlight.size.coerceAtMost(8),
                    activeIndex = safeIndex % safeSpotlight.size.coerceAtMost(8),
                    onSelect = onSelectSpotlight,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 6.dp)
                )
            }
        }
    }
}

// =============================================================================
// DESIGN 1: Split Poster Carousel (Reference Image 1)
// =============================================================================

@Composable
private fun SplitPosterCarouselHeader(
    activeItem: MediaSummary,
    spotlightItems: List<MediaSummary>,
    activeIndex: Int,
    enrichedDetails: MediaDetails?,
    headerScale: Float,
    playFocusRequester: FocusRequester?,
    firstRowFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onSelectSpotlight: (Int) -> Unit,
    onPlayClick: () -> Unit,
    onInfoClick: () -> Unit
) {
    val visiblePosters = remember(spotlightItems, activeIndex) {
        val count = spotlightItems.size.coerceAtLeast(1)
        List(minOf(3, count)) { offset ->
            val idx = (activeIndex + offset) % count
            idx to spotlightItems[idx]
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 32.dp, end = 0.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Left Editorial Info Stack
        HeroEditorialInfoColumn(
            media = activeItem,
            enrichedDetails = enrichedDetails,
            titleFontSize = (36f * headerScale.coerceIn(0.85f, 1.15f)),
            plotMaxLines = 2,
            playFocusRequester = playFocusRequester,
            firstRowFocusRequester = firstRowFocusRequester,
            onStepSpotlight = onStepSpotlight,
            onPlayClick = onPlayClick,
            onInfoClick = onInfoClick,
            modifier = Modifier
                .weight(0.45f)
                .padding(end = 8.dp)
        )

        // Right Glowing Vertical Poster Strip (Active leftmost card glows brightly)
        Row(
            modifier = Modifier
                .weight(0.55f)
                .fillMaxHeight()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            visiblePosters.forEachIndexed { posIdx, (realIdx, item) ->
                val isPrimary = posIdx == 0
                val cardWeight = when (posIdx) {
                    0 -> 0.42f
                    1 -> 0.34f
                    else -> 0.24f
                }
                val heightFraction = if (isPrimary) 0.96f else 0.86f
                GlowingPosterCard(
                    media = item,
                    isActive = isPrimary,
                    dimAlpha = if (isPrimary) 0f else 0.34f,
                    cornerRadius = 18.dp,
                    firstRowFocusRequester = firstRowFocusRequester,
                    onStepSpotlight = onStepSpotlight,
                    onClick = {
                        if (isPrimary) onPlayClick() else onSelectSpotlight(realIdx)
                    },
                    modifier = Modifier
                        .weight(cardWeight)
                        .fillMaxHeight(heightFraction)
                )
            }
        }
    }
}

// =============================================================================
// DESIGN 2: Centered Cinema Frame (Reference Image 2)
// =============================================================================

@Composable
private fun CenteredCinemaFrameHeader(
    activeItem: MediaSummary,
    enrichedDetails: MediaDetails?,
    headerScale: Float,
    playFocusRequester: FocusRequester?,
    firstRowFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onPlayClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val artworkUrl = enrichedDetails?.backdropUrl
        ?: activeItem.backdropUrl
        ?: enrichedDetails?.posterUrl
        ?: activeItem.posterUrl
    val shape = RoundedCornerShape(24.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .fillMaxHeight(0.95f)
                .onFocusChanged { focused = it.isFocused || it.hasFocus }
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown) {
                        when (ev.key) {
                            Key.DirectionLeft -> { onStepSpotlight(-1); true }
                            Key.DirectionRight -> { onStepSpotlight(1); true }
                            else -> false
                        }
                    } else false
                }
                .then(
                    if (firstRowFocusRequester != null) {
                        Modifier.focusProperties { down = firstRowFocusRequester }
                    } else Modifier
                )
                .glowingRimHalo(active = focused, cornerRadius = 24.dp)
                .tvFocusable(
                    shape = shape,
                    focusedScale = 1.025f,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = KizakuLavenderRim.copy(alpha = 0.42f),
                    focusedBackground = KizakuDeepBackdrop,
                    unfocusedBackground = KizakuDeepBackdrop,
                    focusRequester = playFocusRequester,
                    onClick = onPlayClick
                )
        ) {
            Crossfade(
                targetState = artworkUrl,
                animationSpec = tween(420),
                label = "centered_cinema_art"
            ) { url ->
                val req = rememberKestrelTvImageRequest(url, activeItem.posterHeaders, 1280, 720)
                AsyncImage(
                    model = req,
                    contentDescription = activeItem.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Ultra-clean frame when unfocused; reveals subtle bottom title bar on D-pad focus
            val overlayAlpha by animateFloatAsState(
                targetValue = if (focused) 1f else 0f,
                animationSpec = tween(220),
                label = "cinema_focus_overlay"
            )
            if (overlayAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(overlayAlpha)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.58f to Color.Transparent,
                                1f to Color(0xD6080611)
                            )
                        )
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    contentAlignment = Alignment.BottomStart
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = activeItem.title,
                                fontSize = (24f * headerScale.coerceIn(0.85f, 1.1f)).sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            HeroAuthenticMetaRow(
                                media = activeItem,
                                enrichedDetails = enrichedDetails
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Watch Now",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black
                            )
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// DESIGN 3: Glass Split Showcase (Reference Image 3)
// =============================================================================

@Composable
private fun GlassSplitShowcaseHeader(
    activeItem: MediaSummary,
    enrichedDetails: MediaDetails?,
    headerScale: Float,
    playFocusRequester: FocusRequester?,
    firstRowFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onPlayClick: () -> Unit,
    onInfoClick: () -> Unit
) {
    val containerShape = RoundedCornerShape(24.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        // Frosted-glass horizontal showcase container spanning left ~72%
        Box(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f)
                .align(Alignment.CenterStart)
                .clip(containerShape)
                .background(
                    Brush.horizontalGradient(
                        0f to Color(0xBD151024),
                        0.68f to Color(0x88151024),
                        1f to Color(0x45151024)
                    )
                )
                .border(1.dp, KizakuGlassBorder, containerShape)
                .padding(start = 28.dp, end = 280.dp, top = 20.dp, bottom = 20.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            HeroEditorialInfoColumn(
                media = activeItem,
                enrichedDetails = enrichedDetails,
                titleFontSize = (34f * headerScale.coerceIn(0.85f, 1.12f)),
                plotMaxLines = 2,
                playFocusRequester = playFocusRequester,
                firstRowFocusRequester = firstRowFocusRequester,
                onStepSpotlight = onStepSpotlight,
                onPlayClick = onPlayClick,
                onInfoClick = onInfoClick
            )
        }

        // Overlapping taller glowing portrait/near-square poster card anchored on the right
        GlowingPosterCard(
            media = activeItem,
            isActive = true,
            dimAlpha = 0f,
            cornerRadius = 22.dp,
            firstRowFocusRequester = firstRowFocusRequester,
            onStepSpotlight = onStepSpotlight,
            onClick = onPlayClick,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 18.dp)
                .fillMaxHeight(0.98f)
                .aspectRatio(0.82f)
        )
    }
}

// =============================================================================
// DESIGN 4: 5-Card Spotlight Deck (Reference Image 4)
// =============================================================================

@Composable
private fun FiveCardSpotlightDeckHeader(
    activeItem: MediaSummary,
    spotlightItems: List<MediaSummary>,
    activeIndex: Int,
    enrichedDetails: MediaDetails?,
    headerScale: Float,
    playFocusRequester: FocusRequester?,
    firstRowFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onSelectSpotlight: (Int) -> Unit,
    onPlayClick: () -> Unit,
    onInfoClick: () -> Unit
) {
    val count = spotlightItems.size.coerceAtLeast(1)
    val offsets = listOf(-2, -1, 0, 1, 2)
    val infoCardShape = RoundedCornerShape(22.dp)

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Left compact frosted-glass info card (~30% width)
        Box(
            modifier = Modifier
                .weight(0.31f)
                .fillMaxHeight(0.90f)
                .clip(infoCardShape)
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xC2171228),
                        1f to Color(0xAD0E0B1A)
                    )
                )
                .border(1.dp, KizakuGlassBorder, infoCardShape)
                .padding(horizontal = 18.dp, vertical = 16.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            HeroEditorialInfoColumn(
                media = activeItem,
                enrichedDetails = enrichedDetails,
                titleFontSize = (24f * headerScale.coerceIn(0.85f, 1.1f)),
                plotMaxLines = 2,
                compactButtons = true,
                playFocusRequester = playFocusRequester,
                firstRowFocusRequester = firstRowFocusRequester,
                onStepSpotlight = onStepSpotlight,
                onPlayClick = onPlayClick,
                onInfoClick = onInfoClick
            )
        }

        // Right 5-card vertical poster spotlight deck (center card larger with vivid glow)
        Row(
            modifier = Modifier
                .weight(0.69f)
                .fillMaxHeight(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            offsets.forEach { rel ->
                val idx = ((activeIndex + rel) % count + count) % count
                val item = spotlightItems[idx]
                val isCenter = rel == 0
                val cardWeight = if (isCenter) 0.28f else 0.18f
                val hFraction = if (isCenter) 0.98f else 0.85f
                val dim = when (kotlin.math.abs(rel)) {
                    0 -> 0f
                    1 -> 0.34f
                    else -> 0.46f
                }
                GlowingPosterCard(
                    media = item,
                    isActive = isCenter,
                    dimAlpha = dim,
                    cornerRadius = if (isCenter) 18.dp else 14.dp,
                    firstRowFocusRequester = firstRowFocusRequester,
                    onStepSpotlight = onStepSpotlight,
                    onClick = {
                        if (isCenter) onPlayClick() else onSelectSpotlight(idx)
                    },
                    modifier = Modifier
                        .weight(cardWeight)
                        .fillMaxHeight(hFraction)
                )
            }
        }
    }
}

// =============================================================================
// DESIGN 5: Wide Peek Carousel (Reference Image 5)
// =============================================================================

@Composable
private fun WidePeekCarouselHeader(
    activeItem: MediaSummary,
    spotlightItems: List<MediaSummary>,
    activeIndex: Int,
    enrichedDetails: MediaDetails?,
    playFocusRequester: FocusRequester?,
    firstRowFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onPlayClick: () -> Unit
) {
    val count = spotlightItems.size.coerceAtLeast(1)
    val prevItem = spotlightItems[((activeIndex - 1) % count + count) % count]
    val nextItem = spotlightItems[(activeIndex + 1) % count]
    var centerFocused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Left Peeking Banner
        WidePeekSidePanel(
            media = prevItem,
            roundStart = 0.dp,
            roundEnd = 20.dp,
            onClick = { onStepSpotlight(-1) },
            modifier = Modifier
                .weight(0.21f)
                .fillMaxHeight(0.88f)
        )

        // Center Glowing Hero Widescreen Panel
        val centerShape = RoundedCornerShape(22.dp)
        val centerArt = enrichedDetails?.backdropUrl
            ?: activeItem.backdropUrl
            ?: enrichedDetails?.posterUrl
            ?: activeItem.posterUrl

        Box(
            modifier = Modifier
                .weight(0.58f)
                .fillMaxHeight(0.96f)
                .onFocusChanged { centerFocused = it.isFocused || it.hasFocus }
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown) {
                        when (ev.key) {
                            Key.DirectionLeft -> { onStepSpotlight(-1); true }
                            Key.DirectionRight -> { onStepSpotlight(1); true }
                            else -> false
                        }
                    } else false
                }
                .then(
                    if (firstRowFocusRequester != null) {
                        Modifier.focusProperties { down = firstRowFocusRequester }
                    } else Modifier
                )
                .glowingRimHalo(active = true, cornerRadius = 22.dp)
                .tvFocusable(
                    shape = centerShape,
                    focusedScale = 1.02f,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.85f),
                    focusedBackground = KizakuDeepBackdrop,
                    unfocusedBackground = KizakuDeepBackdrop,
                    focusRequester = playFocusRequester,
                    onClick = onPlayClick
                )
        ) {
            Crossfade(
                targetState = centerArt,
                animationSpec = tween(380),
                label = "wide_peek_center_art"
            ) { url ->
                val req = rememberKestrelTvImageRequest(url, activeItem.posterHeaders, 1280, 720)
                AsyncImage(
                    model = req,
                    contentDescription = activeItem.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Show subtle title/meta bar when focused on TV so users always know the active title
            val focusAlpha by animateFloatAsState(
                targetValue = if (centerFocused) 1f else 0f,
                animationSpec = tween(200),
                label = "wide_peek_overlay"
            )
            if (focusAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(focusAlpha)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.62f to Color.Transparent,
                                1f to Color(0xD8090612)
                            )
                        )
                        .padding(horizontal = 22.dp, vertical = 16.dp),
                    contentAlignment = Alignment.BottomStart
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = activeItem.title,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        HeroAuthenticMetaRow(
                            media = activeItem,
                            enrichedDetails = enrichedDetails
                        )
                    }
                }
            }
        }

        // Right Peeking Banner
        WidePeekSidePanel(
            media = nextItem,
            roundStart = 20.dp,
            roundEnd = 0.dp,
            onClick = { onStepSpotlight(1) },
            modifier = Modifier
                .weight(0.21f)
                .fillMaxHeight(0.88f)
        )
    }
}

@Composable
private fun WidePeekSidePanel(
    media: MediaSummary,
    roundStart: Dp,
    roundEnd: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(
        topStart = roundStart,
        bottomStart = roundStart,
        topEnd = roundEnd,
        bottomEnd = roundEnd
    )
    val art = media.backdropUrl ?: media.posterUrl
    val req = rememberKestrelTvImageRequest(art, media.posterHeaders, 640, 420)

    Box(
        modifier = modifier
            .tvFocusable(
                shape = shape,
                focusedScale = 1.02f,
                focusedBorderColor = KizakuLavenderRim,
                unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                focusedBackground = KizakuDeepBackdrop,
                unfocusedBackground = KizakuDeepBackdrop,
                onClick = onClick
            )
    ) {
        AsyncImage(
            model = req,
            contentDescription = media.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x660B0718))
        )
    }
}

// =============================================================================
// DESIGN 6: Ambient Glass Stage (6th Matching Ambient-Glass TV Header Design)
// =============================================================================

@Composable
private fun AmbientGlassStageHeader(
    activeItem: MediaSummary,
    spotlightItems: List<MediaSummary>,
    activeIndex: Int,
    enrichedDetails: MediaDetails?,
    headerScale: Float,
    inWatchlist: Boolean,
    playFocusRequester: FocusRequester?,
    firstRowFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onSelectSpotlight: (Int) -> Unit,
    onPlayClick: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onInfoClick: () -> Unit
) {
    val stageShape = RoundedCornerShape(24.dp)
    val dockShape = RoundedCornerShape(18.dp)
    val artUrl = enrichedDetails?.backdropUrl
        ?: activeItem.backdropUrl
        ?: enrichedDetails?.posterUrl
        ?: activeItem.posterUrl

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 26.dp, vertical = 6.dp)
            .clip(stageShape)
            .border(1.dp, KizakuLavenderRim.copy(alpha = 0.35f), stageShape)
    ) {
        Crossfade(
            targetState = artUrl,
            animationSpec = tween(420),
            label = "ambient_stage_art"
        ) { url ->
            val req = rememberKestrelTvImageRequest(url, activeItem.posterHeaders, 1280, 720)
            AsyncImage(
                model = req,
                contentDescription = activeItem.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Cinema vignette for crisp dock legibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0x18090612),
                        0.45f to Color(0x45090612),
                        1f to Color(0xE6090612)
                    )
                )
        )

        // Floating frosted-glass bottom command dock
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp)
                .clip(dockShape)
                .background(Color(0xC2140F24))
                .border(1.dp, KizakuGlassBorder, dockShape)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 16.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HeroEyebrowPill(label = activeItem.providerName.ifBlank { "Featured" })
                    HeroAuthenticMetaRow(media = activeItem, enrichedDetails = enrichedDetails)
                }
                Text(
                    text = activeItem.title,
                    fontSize = (26f * headerScale.coerceIn(0.85f, 1.12f)).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val plot = enrichedDetails?.plot?.trim().orEmpty()
                if (plot.isNotBlank()) {
                    Text(
                        text = plot,
                        fontSize = 12.5.sp,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HeroGlassWatchButton(
                    compact = false,
                    focusRequester = playFocusRequester,
                    firstRowFocusRequester = firstRowFocusRequester,
                    onStepSpotlight = onStepSpotlight,
                    onClick = onPlayClick
                )
                HeroCircularIconButton(
                    icon = if (inWatchlist) Icons.Outlined.Check else Icons.Outlined.Add,
                    contentDescription = if (inWatchlist) "In Watchlist" else "Add to Watchlist",
                    firstRowFocusRequester = firstRowFocusRequester,
                    onClick = onToggleWatchlist
                )
                HeroCircularIconButton(
                    icon = Icons.Outlined.Info,
                    contentDescription = "More Info",
                    firstRowFocusRequester = firstRowFocusRequester,
                    onClick = onInfoClick
                )
                if (spotlightItems.size > 1) {
                    val nextIdx = (activeIndex + 1) % spotlightItems.size
                    val nextItem = spotlightItems[nextIdx]
                    val thumbReq = rememberKestrelTvImageRequest(
                        nextItem.posterUrl ?: nextItem.backdropUrl,
                        nextItem.posterHeaders,
                        160,
                        220
                    )
                    Box(
                        modifier = Modifier
                            .size(width = 46.dp, height = 64.dp)
                            .tvFocusable(
                                shape = RoundedCornerShape(10.dp),
                                focusedScale = 1.08f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = KizakuGlassBorder,
                                focusedBackground = KizakuDeepBackdrop,
                                unfocusedBackground = KizakuDeepBackdrop,
                                onClick = { onSelectSpotlight(nextIdx) }
                            )
                    ) {
                        AsyncImage(
                            model = thumbReq,
                            contentDescription = nextItem.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

// =============================================================================
// Shared Ambient-Glass Primitives
// =============================================================================

@Composable
private fun AmbientHeroBackdrop(
    imageUrl: String?,
    headers: Map<String, String>,
    rootBg: Color,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.background(KizakuDeepBackdrop)) {
        Crossfade(
            targetState = imageUrl,
            animationSpec = tween(500),
            label = "ambient_hero_bg"
        ) { url ->
            if (!url.isNullOrBlank()) {
                val req = rememberKestrelTvImageRequest(url, headers, 640, 360)
                AsyncImage(
                    model = req,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.38f)
                        .blur(26.dp)
                )
            }
        }
        // Subtle purple-plum ambient wash + smooth blend into Kizaku's rootBg below
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        0f to KizakuPlumGlow.copy(alpha = 0.22f),
                        0.68f to KizakuDeepBackdrop.copy(alpha = 0.72f),
                        1f to KizakuDeepBackdrop.copy(alpha = 0.94f)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.72f to Color.Transparent,
                        1f to rootBg
                    )
                )
        )
    }
}

@Composable
private fun HeroEditorialInfoColumn(
    media: MediaSummary,
    enrichedDetails: MediaDetails?,
    titleFontSize: Float,
    plotMaxLines: Int,
    compactButtons: Boolean = false,
    playFocusRequester: FocusRequester?,
    firstRowFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onPlayClick: () -> Unit,
    onInfoClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val plot = enrichedDetails?.plot?.trim().orEmpty()

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (compactButtons) 8.dp else 10.dp)
    ) {
        HeroEyebrowPill(label = "Trending Now")

        Text(
            text = media.title,
            style = TextStyle(
                fontSize = titleFontSize.sp,
                lineHeight = (titleFontSize * 1.08f).sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.65f),
                    blurRadius = 10f
                )
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        HeroAuthenticMetaRow(
            media = media,
            enrichedDetails = enrichedDetails
        )

        if (plot.isNotBlank()) {
            Text(
                text = plot,
                fontSize = if (compactButtons) 12.sp else 13.5.sp,
                lineHeight = if (compactButtons) 17.sp else 19.sp,
                color = Color.White.copy(alpha = 0.80f),
                maxLines = plotMaxLines,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HeroGlassWatchButton(
                compact = compactButtons,
                focusRequester = playFocusRequester,
                firstRowFocusRequester = firstRowFocusRequester,
                onStepSpotlight = onStepSpotlight,
                onClick = onPlayClick
            )
            HeroCircularIconButton(
                icon = Icons.Outlined.Info,
                contentDescription = "Details",
                size = if (compactButtons) 40.dp else 44.dp,
                firstRowFocusRequester = firstRowFocusRequester,
                onClick = onInfoClick
            )
        }
    }
}

@Composable
private fun HeroEyebrowPill(label: String) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color(0x881A142D))
            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
            .padding(horizontal = 11.dp, vertical = 4.dp),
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
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.94f),
            maxLines = 1
        )
    }
}

/**
 * Renders strictly authentic metadata present on [media] or [enrichedDetails]:
 * `★ rating | Genre 1 | Genre 2 | Year` (omits any field that is missing).
 */
@Composable
private fun HeroAuthenticMetaRow(
    media: MediaSummary,
    enrichedDetails: MediaDetails?
) {
    val rating = (enrichedDetails?.rating ?: media.rating)?.takeIf { it > 0.0 }
    val genres = (enrichedDetails?.tags?.takeIf { it.isNotEmpty() } ?: media.genres).take(2)
    val year = (enrichedDetails?.year ?: media.year)?.takeIf { it > 1900 }

    if (rating == null && genres.isEmpty() && year == null) return

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (rating != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = String.format(Locale.US, "%.1f", rating),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
        genres.forEachIndexed { idx, genre ->
            if (rating != null || idx > 0) {
                Text(text = "|", fontSize = 12.sp, color = Color.White.copy(alpha = 0.35f))
            }
            Text(
                text = genre,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.84f),
                maxLines = 1
            )
        }
        if (year != null) {
            if (rating != null || genres.isNotEmpty()) {
                Text(text = "|", fontSize = 12.sp, color = Color.White.copy(alpha = 0.35f))
            }
            Text(
                text = year.toString(),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.84f)
            )
        }
    }
}

@Composable
private fun HeroGlassWatchButton(
    compact: Boolean,
    focusRequester: FocusRequester?,
    firstRowFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val colors = KestrelTheme.colors

    Row(
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) {
                    when (ev.key) {
                        Key.DirectionLeft -> { onStepSpotlight(-1); true }
                        else -> false
                    }
                } else false
            }
            .then(
                if (firstRowFocusRequester != null) {
                    Modifier.focusProperties { down = firstRowFocusRequester }
                } else Modifier
            )
            .glowingRimHalo(active = focused, cornerRadius = 28.dp)
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.05f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = KizakuLavenderRim.copy(alpha = 0.55f),
                focusedBackground = colors.accent,
                unfocusedBackground = KizakuCtaStart,
                focusRequester = focusRequester,
                onClick = onClick
            )
            .background(
                if (focused) Brush.horizontalGradient(listOf(colors.accent, KizakuPlumGlow))
                else Brush.horizontalGradient(listOf(KizakuCtaStart, KizakuCtaEnd))
            )
            .padding(
                horizontal = if (compact) 18.dp else 26.dp,
                vertical = if (compact) 10.dp else 12.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(if (compact) 18.dp else 20.dp)
        )
        Text(
            text = "Watch Now",
            fontSize = if (compact) 13.sp else 14.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1
        )
    }
}

@Composable
private fun HeroCircularIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    size: Dp = 44.dp,
    firstRowFocusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(size)
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .then(
                if (firstRowFocusRequester != null) {
                    Modifier.focusProperties { down = firstRowFocusRequester }
                } else Modifier
            )
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.08f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = KizakuGlassBorder,
                focusedBackground = Color.White,
                unfocusedBackground = KizakuGlassFill,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (focused) Color.Black else Color.White,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun GlowingPosterCard(
    media: MediaSummary,
    isActive: Boolean,
    dimAlpha: Float,
    cornerRadius: Dp,
    firstRowFocusRequester: FocusRequester?,
    onStepSpotlight: (Int) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(cornerRadius)
    val art = media.posterUrl ?: media.backdropUrl
    val req = rememberKestrelTvImageRequest(art, media.posterHeaders, 480, 720)

    Box(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && isActive) {
                    when (ev.key) {
                        Key.DirectionLeft -> { onStepSpotlight(-1); true }
                        Key.DirectionRight -> { onStepSpotlight(1); true }
                        else -> false
                    }
                } else false
            }
            .then(
                if (firstRowFocusRequester != null) {
                    Modifier.focusProperties { down = firstRowFocusRequester }
                } else Modifier
            )
            .glowingRimHalo(active = isActive || focused, cornerRadius = cornerRadius)
            .tvFocusable(
                shape = shape,
                focusedScale = 1.04f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = if (isActive) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.18f),
                focusedBackground = KizakuDeepBackdrop,
                unfocusedBackground = KizakuDeepBackdrop,
                onClick = onClick
            )
    ) {
        AsyncImage(
            model = req,
            contentDescription = media.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (dimAlpha > 0f && !focused) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0A0618).copy(alpha = dimAlpha))
            )
        }
    }
}

@Composable
private fun TvSpotlightPaginationDots(
    count: Int,
    activeIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { idx ->
            val selected = idx == activeIndex
            val width by animateDpAsState(
                targetValue = if (selected) 22.dp else 6.dp,
                animationSpec = tween(220),
                label = "dot_width_$idx"
            )
            Box(
                modifier = Modifier
                    .size(width = width, height = 6.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) Color.White else Color.White.copy(alpha = 0.36f)
                    )
            )
        }
    }
}

private fun Modifier.glowingRimHalo(active: Boolean, cornerRadius: Dp): Modifier =
    if (!active) this else this.drawBehind {
        val radiusPx = cornerRadius.toPx()
        // Outer lavender-violet soft glow rings
        drawRoundRect(
            color = KizakuPlumGlow.copy(alpha = 0.28f),
            cornerRadius = CornerRadius(radiusPx + 6f, radiusPx + 6f),
            style = Stroke(width = 12f)
        )
        drawRoundRect(
            color = KizakuLavenderRim.copy(alpha = 0.45f),
            cornerRadius = CornerRadius(radiusPx + 2f, radiusPx + 2f),
            style = Stroke(width = 5f)
        )
    }
