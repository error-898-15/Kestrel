// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.kestrel.core.designsystem.KestrelFadeImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.POSTER_REQUEST_HEIGHT
import com.kestrel.core.designsystem.POSTER_REQUEST_WIDTH
import com.kestrel.core.designsystem.rememberKestrelFadeRequest
import com.kestrel.domain.model.AppUiStudioSettings
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.StudioAlignment
import com.kestrel.domain.model.StudioBadgePosition
import com.kestrel.domain.model.StudioContentPlacement
import com.kestrel.domain.model.StudioCtaStyle
import com.kestrel.domain.model.StudioHeaderStyle
import com.kestrel.domain.model.StudioTopBarStyle
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.absoluteValue

/**
 * Live Home Header driven 100% by the user's App UI Editor Studio configuration.
 * Supports 6 header architectures (3D Spotlight, Angled Fan, Cinematic Banner,
 * Stacked Deck, Split Showcase, Minimal Compact), live custom height, corner radius,
 * poster scale/tilt, top bar styling, category chips, CTA button style, and glow.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StudioCustomHomeHeader(
    heroItems: List<MediaSummary>,
    studio: AppUiStudioSettings,
    feedFilter: HomeFeedFilter,
    watchlistKeys: Set<String>,
    dynamicBgColor: Color,
    selectedProviderName: String? = null,
    onSelectFeedFilter: (HomeFeedFilter) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenProviders: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    onToggleWatchlist: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    if (heroItems.isEmpty()) return
    val colors = KestrelTheme.colors
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { heroItems.size })

    // Optional auto-slide
    LaunchedEffect(studio.autoScrollHero, heroItems.size) {
        if (!studio.autoScrollHero || heroItems.size <= 1) return@LaunchedEffect
        while (true) {
            delay(6_500L)
            if (!pagerState.isScrollInProgress) {
                val next = (pagerState.currentPage + 1) % heroItems.size
                pagerState.animateScrollToPage(next)
            }
        }
    }

    val currentItem = heroItems[pagerState.currentPage.coerceIn(0, heroItems.lastIndex)]
    val isInWatchlist = "${currentItem.providerId}:${currentItem.id}" in watchlistKeys
    val headerHeight = studio.headerHeightDp.coerceIn(180, 780).dp
    val posterCorner = studio.headerCornerRadiusDp.coerceIn(0, 44).dp
    val cropLeft = studio.headerCropLeftDp.coerceIn(0, 120).dp
    val cropRight = studio.headerCropRightDp.coerceIn(0, 120).dp
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val effectiveHeaderWidthDp = (screenWidthDp - studio.headerCropLeftDp.coerceIn(0, 120) - studio.headerCropRightDp.coerceIn(0, 120))
        .coerceAtLeast(180)
    val horizontalAlign = when (studio.headerContentAlignment) {
        StudioAlignment.START -> Alignment.Start
        StudioAlignment.CENTER -> Alignment.CenterHorizontally
        StudioAlignment.END -> Alignment.End
    }
    val textAlign = when (studio.headerContentAlignment) {
        StudioAlignment.START -> TextAlign.Start
        StudioAlignment.CENTER -> TextAlign.Center
        StudioAlignment.END -> TextAlign.End
    }
    val hasHorizontalCrop = cropLeft > 0.dp || cropRight > 0.dp
    val headerFrameShape = if (hasHorizontalCrop) RoundedCornerShape(posterCorner.coerceAtLeast(12.dp)) else RoundedCornerShape(0.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = cropLeft, end = cropRight)
            .height(headerHeight)
            .then(if (hasHorizontalCrop) Modifier.clip(headerFrameShape) else Modifier)
    ) {
        // Blurred / Ambient Hero Backdrop
        KestrelFadeImage(
            model = rememberKestrelFadeRequest(
                url = currentItem.backdropUrl ?: currentItem.posterUrl,
                headers = currentItem.posterHeaders,
                width = 720,
                height = 960
            ),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Moody Gradient & Glow Overlay
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to dynamicBgColor.copy(alpha = (studio.headerBackdropDimAlpha * 0.95f).coerceIn(0.15f, 0.92f)),
                        0.32f to colors.accent.copy(alpha = (0.18f * studio.headerGlowIntensity).coerceIn(0f, 0.25f)),
                        0.68f to colors.canvas.copy(alpha = (studio.headerGradientStrength * 0.72f).coerceIn(0.2f, 0.9f)),
                        1f to colors.canvas
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. Clean Top Bar: Kestrel Brand + Search + Provider Select Dropdown ONLY (no All/Movies/Series chips)
            if (studio.showTopBar && studio.topBarStyle != StudioTopBarStyle.HIDDEN) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .then(
                            when (studio.topBarStyle) {
                                StudioTopBarStyle.FLOATING_GLASS -> Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                StudioTopBarStyle.COMPACT_PILL -> Modifier
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                                else -> Modifier.padding(vertical = 4.dp)
                            }
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .offset(x = studio.brandOffsetX.dp, y = studio.brandOffsetY.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (studio.showBrandTitle) {
                            Text(
                                text = studio.customBrandTitle.ifBlank { "Kestrel" },
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (studio.showSearchButton) {
                            StudioHeaderIconButton(Icons.Outlined.Search, "Search", onOpenSearch)
                        }
                        if (studio.showProviderButton) {
                            Row(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(11.dp))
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
                                    text = selectedProviderName?.takeIf { it.isNotBlank() } ?: "Providers",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 112.dp)
                                )
                                Icon(
                                    imageVector = Icons.Outlined.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. Hero Stage (All 6 Studio Header Architectures + Freehand Size & Position)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                val posterHeightFrac = studio.headerPosterHeightFraction.coerceIn(0.25f, 1.0f)
                val posterOffX = studio.headerPosterOffsetX.dp
                val posterOffY = studio.headerPosterOffsetY.dp

                when (studio.headerStyle) {
                    StudioHeaderStyle.SPOTLIGHT_3D,
                    StudioHeaderStyle.TILTED_FAN,
                    StudioHeaderStyle.STACKED_DECK -> {
                        val pageWidth = (effectiveHeaderWidthDp * studio.headerPosterWidthFraction.coerceIn(0.24f, 1.0f)).dp
                        val horizontalPad = ((effectiveHeaderWidthDp.dp - pageWidth) / 2f).coerceAtLeast(8.dp)
                        HorizontalPager(
                            state = pagerState,
                            pageSize = PageSize.Fixed(pageWidth),
                            contentPadding = PaddingValues(horizontal = horizontalPad),
                            pageSpacing = if (studio.headerStyle == StudioHeaderStyle.STACKED_DECK) (-28).dp else 10.dp,
                            beyondViewportPageCount = 2,
                            modifier = Modifier
                                .fillMaxSize()
                                .offset(x = posterOffX, y = posterOffY)
                        ) { page ->
                            val item = heroItems[page]
                            val signedOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                            val absOffset = signedOffset.absoluteValue.coerceIn(0f, 1f)
                            val scale = lerp(1f, studio.headerSidePosterScale.coerceIn(0.60f, 0.96f), absOffset)
                            val baseTilt = studio.headerPosterTiltDeg
                            val tiltAngle = when {
                                studio.headerStyle == StudioHeaderStyle.TILTED_FAN -> {
                                    if (absOffset < 0.15f) baseTilt
                                    else if (studio.headerAlternatingTilt) -signedOffset * (10f + baseTilt.absoluteValue * 0.6f)
                                    else baseTilt - signedOffset * 8f
                                }
                                studio.headerAlternatingTilt -> {
                                    if (page % 2 == 0) baseTilt else -baseTilt
                                }
                                else -> baseTilt
                            }.coerceIn(-26f, 26f)
                            val shape = RoundedCornerShape(posterCorner)

                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight(posterHeightFrac)
                                        .padding(vertical = 6.dp)
                                        .zIndex(1f - absOffset)
                                        .graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                            rotationZ = tiltAngle
                                            alpha = lerp(1f, 0.62f, absOffset)
                                            translationY = absOffset * (16f * studio.headerParallaxDepth)
                                        }
                                        .shadow(if (absOffset < 0.2f) 18.dp else 6.dp, shape)
                                        .clip(shape)
                                        .border(
                                            width = if (studio.headerGlowIntensity > 0.25f && absOffset < 0.25f) 1.5.dp else 0.8.dp,
                                            color = if (studio.headerGlowIntensity > 0.25f && absOffset < 0.25f) {
                                                colors.accent.copy(alpha = studio.headerGlowIntensity.coerceIn(0.25f, 0.9f))
                                            } else {
                                                Color.White.copy(alpha = 0.18f)
                                            },
                                            shape = shape
                                        )
                                        .clickable { onOpenMedia(item) }
                                ) {
                                    KestrelFadeImage(
                                        model = rememberKestrelFadeRequest(
                                            url = item.posterUrl ?: item.backdropUrl,
                                            headers = item.posterHeaders,
                                            width = POSTER_REQUEST_WIDTH,
                                            height = POSTER_REQUEST_HEIGHT
                                        ),
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }

                    StudioHeaderStyle.CINEMATIC_BANNER,
                    StudioHeaderStyle.MINIMAL_COMPACT -> {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            modifier = Modifier
                                .fillMaxWidth(studio.headerPosterWidthFraction.coerceIn(0.45f, 1.0f))
                                .fillMaxHeight(posterHeightFrac)
                                .offset(x = posterOffX, y = posterOffY)
                                .padding(horizontal = if (posterCorner > 0.dp) 10.dp else 0.dp, vertical = 4.dp)
                        ) { page ->
                            val item = heroItems[page]
                            val shape = RoundedCornerShape(posterCorner)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(shape)
                                    .border(
                                        width = if (studio.headerGlowIntensity > 0.2f) 1.2.dp else 0.dp,
                                        color = colors.accent.copy(alpha = studio.headerGlowIntensity * 0.7f),
                                        shape = shape
                                    )
                                    .clickable { onOpenMedia(item) }
                            ) {
                                KestrelFadeImage(
                                    model = rememberKestrelFadeRequest(
                                        url = item.backdropUrl ?: item.posterUrl,
                                        headers = item.posterHeaders,
                                        width = 720,
                                        height = 960
                                    ),
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    StudioHeaderStyle.SPLIT_SHOWCASE -> {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val shape = RoundedCornerShape(posterCorner)
                            Box(
                                modifier = Modifier
                                    .offset(x = posterOffX, y = posterOffY)
                                    .fillMaxHeight(posterHeightFrac)
                                    .aspectRatio(0.67f)
                                    .graphicsLayer { rotationZ = studio.headerPosterTiltDeg.coerceIn(-18f, 18f) }
                                    .clip(shape)
                                    .border(1.2.dp, colors.accent.copy(alpha = studio.headerGlowIntensity.coerceIn(0.2f, 0.85f)), shape)
                                    .clickable { onOpenMedia(currentItem) }
                            ) {
                                KestrelFadeImage(
                                    model = rememberKestrelFadeRequest(
                                        url = currentItem.posterUrl ?: currentItem.backdropUrl,
                                        headers = currentItem.posterHeaders,
                                        width = POSTER_REQUEST_WIDTH,
                                        height = POSTER_REQUEST_HEIGHT
                                    ),
                                    contentDescription = currentItem.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .offset(x = studio.titleBlockOffsetX.dp, y = studio.titleBlockOffsetY.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (studio.showSpotlightBadge) {
                                    Text(
                                        text = studio.spotlightBadgeLabel.ifBlank { "SPOTLIGHT" },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.2.sp,
                                        color = colors.accent
                                    )
                                }
                                if (studio.showHeroTitle) {
                                    Text(
                                        text = if (studio.heroTitleUppercase) currentItem.title.uppercase(Locale.US) else currentItem.title,
                                        fontSize = (20f * studio.heroTitleScale).coerceIn(14f, 30f).sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (studio.showHeroMetadata) {
                                    Text(
                                        text = buildStudioMetaLine(currentItem),
                                        fontSize = 12.sp,
                                        color = Color.White.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (studio.showHeroOverview) {
                                    val synopsisText = currentItem.genres.take(4).joinToString(" • ").ifBlank {
                                        currentItem.providerName.takeIf { it.isNotBlank() }?.let { "Featured on $it" }.orEmpty()
                                    }
                                    if (synopsisText.isNotBlank()) {
                                        Text(
                                            text = synopsisText,
                                            fontSize = 11.5.sp,
                                            color = Color.White.copy(alpha = 0.72f),
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .fillMaxWidth(studio.synopsisWidthFraction.coerceIn(0.35f, 1.0f))
                                                .offset(x = studio.synopsisOffsetX.dp, y = studio.synopsisOffsetY.dp)
                                        )
                                    }
                                }
                                StudioCtaRow(
                                    studio = studio,
                                    isInWatchlist = isInWatchlist,
                                    onPrimaryClick = { onOpenMedia(currentItem) },
                                    onToggleWatchlist = { onToggleWatchlist(currentItem) }
                                )
                            }
                        }
                    }
                }
            }

            // 3. Header Title, Independent Synopsis, Play/CTA & Pagination Dots (Unrestricted Freehand Positioning)
            if (studio.headerStyle != StudioHeaderStyle.SPLIT_SHOWCASE) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalAlignment = horizontalAlign,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .offset(x = studio.titleBlockOffsetX.dp, y = studio.titleBlockOffsetY.dp)
                            .then(
                                if (studio.headerContentPlacement == StudioContentPlacement.FLOATING_GLASS_CARD) {
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color.Black.copy(alpha = 0.42f))
                                        .border(0.8.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp))
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                } else {
                                    Modifier
                                }
                            ),
                        horizontalAlignment = horizontalAlign,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (studio.showSpotlightBadge) {
                            Text(
                                text = studio.spotlightBadgeLabel.ifBlank { "SPOTLIGHT" },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.4.sp,
                                color = colors.accent
                            )
                        }
                        if (studio.showHeroTitle) {
                            Text(
                                text = if (studio.heroTitleUppercase) currentItem.title.uppercase(Locale.US) else currentItem.title,
                                fontSize = (22f * studio.heroTitleScale).coerceIn(14f, 34f).sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                textAlign = textAlign,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (studio.showHeroMetadata) {
                            Text(
                                text = buildStudioMetaLine(currentItem),
                                fontSize = 12.5.sp,
                                color = Color.White.copy(alpha = 0.78f),
                                textAlign = textAlign,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (studio.showHeroOverview) {
                        val synopsisLine = currentItem.genres.take(4).joinToString(" \u2022 ")
                            .ifBlank { buildStudioMetaLine(currentItem) }
                        if (synopsisLine.isNotBlank()) {
                            Text(
                                text = synopsisLine,
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.74f),
                                textAlign = textAlign,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth(studio.synopsisWidthFraction.coerceIn(0.35f, 1.0f))
                                    .offset(x = studio.synopsisOffsetX.dp, y = studio.synopsisOffsetY.dp)
                            )
                        }
                    }

                    if (studio.showPrimaryCtaButton || studio.showWatchlistButton) {
                        Spacer(modifier = Modifier.height(2.dp))
                        StudioCtaRow(
                            studio = studio,
                            isInWatchlist = isInWatchlist,
                            onPrimaryClick = { onOpenMedia(currentItem) },
                            onToggleWatchlist = { onToggleWatchlist(currentItem) }
                        )
                    }

                    if (studio.showPaginationDots && heroItems.size > 1) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            val dotCount = heroItems.size.coerceAtMost(7)
                            val activeDot = pagerState.currentPage % dotCount
                            repeat(dotCount) { idx ->
                                val isCur = idx == activeDot
                                Box(
                                    modifier = Modifier
                                        .width(if (isCur) 18.dp else 5.dp)
                                        .height(5.dp)
                                        .clip(CircleShape)
                                        .background(if (isCur) colors.accent else Color.White.copy(alpha = 0.30f))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioCtaRow(
    studio: AppUiStudioSettings,
    isInWatchlist: Boolean,
    onPrimaryClick: () -> Unit,
    onToggleWatchlist: () -> Unit
) {
    val colors = KestrelTheme.colors
    val btnScale = studio.ctaScale.coerceIn(0.65f, 1.55f)
    Row(
        modifier = Modifier
            .offset(x = studio.ctaOffsetX.dp, y = studio.ctaOffsetY.dp)
            .graphicsLayer {
                scaleX = btnScale
                scaleY = btnScale
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (studio.showPrimaryCtaButton) {
            val shape = when (studio.ctaButtonStyle) {
                StudioCtaStyle.SHARP_CINEMA -> RoundedCornerShape(8.dp)
                else -> CircleShape
            }
            val isSolid = studio.ctaButtonStyle == StudioCtaStyle.SOLID_PILL ||
                studio.ctaButtonStyle == StudioCtaStyle.SHARP_CINEMA
            Row(
                modifier = Modifier
                    .clip(shape)
                    .then(
                        when (studio.ctaButtonStyle) {
                            StudioCtaStyle.SOLID_PILL, StudioCtaStyle.SHARP_CINEMA -> Modifier.background(colors.accent)
                            StudioCtaStyle.CRYSTAL_GLASS -> Modifier
                                .background(Color.White.copy(alpha = 0.16f))
                                .border(1.dp, Color.White.copy(alpha = 0.32f), shape)
                            StudioCtaStyle.OUTLINED_PILL -> Modifier
                                .background(Color.Black.copy(alpha = 0.35f))
                                .border(1.4.dp, colors.accent, shape)
                        }
                    )
                    .clickable(onClick = onPrimaryClick)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = if (isSolid) colors.onAccent else Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = studio.primaryCtaLabel.ifBlank { "View details" },
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isSolid) colors.onAccent else Color.White
                )
            }
        }
        if (studio.showWatchlistButton) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                    .clickable(onClick = onToggleWatchlist),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isInWatchlist) Icons.Filled.Check else Icons.Outlined.Add,
                    contentDescription = "Watchlist",
                    tint = if (isInWatchlist) colors.accent else Color.White,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
private fun StudioHeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .border(0.8.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(11.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

private fun buildStudioMetaLine(item: MediaSummary): String = buildList {
    add(
        when (item.type) {
            MediaType.MOVIE -> "Movie"
            MediaType.TV_SERIES -> "Series"
            MediaType.ANIME -> "Anime"
            else -> "Title"
        }
    )
    item.year?.let { add(it.toString()) }
    item.rating?.takeIf { it > 0.0 }?.let { add("★ ${String.format(Locale.US, "%.1f", it)}") }
    if (item.providerName.isNotBlank()) add(item.providerName)
}.joinToString(" • ")

/**
 * Modded Home Catalog Poster Card honoring the user's App UI Editor Studio settings
 * (corner radius, aspect ratio, poster tilt, alternating tilt, glow rim, scale & badges).
 */
@Composable
fun StudioCatalogPosterCard(
    item: MediaSummary,
    index: Int,
    studio: AppUiStudioSettings,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val cornerShape = RoundedCornerShape(studio.cardCornerRadiusDp.coerceIn(0, 32).dp)
    val baseWidthDp = (122f * studio.cardScaleFactor.coerceIn(0.78f, 1.28f)).dp
    val tilt = if (studio.cardAlternatingTilt) {
        if (index % 2 == 0) studio.cardTiltDeg else -studio.cardTiltDeg
    } else {
        studio.cardTiltDeg
    }
    val req = rememberKestrelFadeRequest(
        url = if (studio.posterAspectMode.ratio > 1.2f) (item.backdropUrl ?: item.posterUrl) else (item.posterUrl ?: item.backdropUrl),
        headers = item.posterHeaders,
        width = POSTER_REQUEST_WIDTH,
        height = POSTER_REQUEST_HEIGHT
    )

    Column(
        modifier = modifier
            .width(baseWidthDp)
            .graphicsLayer { rotationZ = tilt.coerceIn(-16f, 16f) }
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(studio.posterAspectMode.ratio)
                .clip(cornerShape)
                .background(colors.surfaceLow)
                .then(
                    if (studio.cardGlowBorder) {
                        Modifier.border(
                            width = studio.cardBorderWidthDp.coerceIn(0.5f, 3.0f).dp,
                            color = colors.accent.copy(alpha = 0.85f),
                            shape = cornerShape
                        )
                    } else {
                        Modifier.border(0.8.dp, colors.borderSubtle, cornerShape)
                    }
                )
        ) {
            KestrelFadeImage(
                model = req,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            val rating = item.rating?.takeIf { it > 0.0 }
            if (studio.showCardRatingBadge && rating != null && studio.badgePosition != StudioBadgePosition.HIDDEN) {
                val align = when (studio.badgePosition) {
                    StudioBadgePosition.TOP_LEFT -> Alignment.TopStart
                    StudioBadgePosition.TOP_RIGHT -> Alignment.TopEnd
                    StudioBadgePosition.BOTTOM_LEFT -> Alignment.BottomStart
                    StudioBadgePosition.HIDDEN -> Alignment.TopStart
                }
                Row(
                    modifier = Modifier
                        .align(align)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color.Black.copy(alpha = 0.68f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(Icons.Filled.Star, contentDescription = null, tint = colors.accent, modifier = Modifier.size(10.dp))
                    Text(
                        text = String.format(Locale.US, "%.1f", rating),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
        if (studio.showCardTitleBelow) {
            Text(
                text = item.title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (studio.showCardYearBadge && item.year != null) {
                Text(
                    text = item.year.toString(),
                    fontSize = 11.sp,
                    color = colors.textSecondary,
                    maxLines = 1
                )
            }
        }
    }
}
