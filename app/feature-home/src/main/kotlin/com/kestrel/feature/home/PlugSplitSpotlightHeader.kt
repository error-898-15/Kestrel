// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import kotlinx.coroutines.delay
import java.util.Locale

private val SpotlightCardBg = Color(0xFF0D0E18)
private val SpotlightTrendingPurple = Color(0xFF4F46E5)
private val SpotlightGoldStar = Color(0xFFFACC15)

/**
 * Kestrel Plug — "Solo Spotlight Header" (Phone Only).
 * Rounded framed split hero card with violet Trending badge, bold title, gold star rating,
 * frosted genre pills, 3-line synopsis, crisp solid white Watch Now CTA, circular + button,
 * right-aligned artwork blend, and bottom-right pager dots.
 */
@Composable
internal fun PlugSplitSpotlightHeader(
    heroItems: List<MediaSummary>,
    heroDetails: Map<String, MediaDetails>,
    watchlistKeys: Set<String>,
    includeStatusBarPadding: Boolean = true,
    onWatchNow: (MediaSummary) -> Unit,
    onToggleWatchlist: (MediaSummary, MediaDetails?) -> Unit,
    onRequestHeroDetails: (MediaSummary) -> Unit,
    onGenreClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (heroItems.isEmpty()) return

    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { heroItems.size.coerceAtMost(6) }
    )

    LaunchedEffect(heroItems.size) {
        val count = heroItems.size.coerceAtMost(6)
        if (count > 1) {
            while (true) {
                delay(6200)
                pagerState.animateScrollToPage(
                    page = (pagerState.currentPage + 1) % count,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 260f)
                )
            }
        }
    }

    val activeItem = heroItems.getOrNull(pagerState.currentPage)
    LaunchedEffect(activeItem?.id, activeItem?.providerId) {
        if (activeItem != null) {
            onRequestHeroDetails(activeItem)
        }
    }

    val visibleCount = heroItems.size.coerceAtMost(6)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (includeStatusBarPadding) Modifier.statusBarsPadding() else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .height(274.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(SpotlightCardBg)
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = heroItems[page]
            val details = heroDetails[heroKey(item)]
            val inMyList = "${item.providerId}:${item.id}" in watchlistKeys
            val artworkUrl = details?.backdropUrl ?: item.backdropUrl ?: details?.posterUrl ?: item.posterUrl
            val imageRequest = rememberKestrelImageRequest(artworkUrl, item.posterHeaders, 1080, 720)

            val ratingTen = (details?.rating ?: item.rating)
                ?.takeIf { it > 0.0 }
                ?.let { if (it > 10.0) it / 10.0 else it }
            val typeTag = when (item.type) {
                MediaType.MOVIE -> "Movie"
                MediaType.ANIME, MediaType.OVA -> "TV"
                else -> "TV"
            }
            val yearText = (details?.year ?: item.year)?.toString()
            val genres = (details?.genres?.takeIf { it.isNotEmpty() } ?: item.genres)
                .take(3)
                .ifEmpty {
                    listOf(
                        when (item.type) {
                            MediaType.ANIME, MediaType.OVA -> "Anime"
                            MediaType.MOVIE -> "Featured"
                            else -> "Series"
                        },
                        item.providerName.ifBlank { "Trending" }
                    )
                }
            val synopsis = details?.plot?.takeIf { it.isNotBlank() }
                ?: "Stream ${item.title} in high definition from ${item.providerName.ifBlank { "your installed scrapers" }}."

            Box(modifier = Modifier.fillMaxSize()) {
                // Right-side full-bleed hero artwork
                if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.CenterEnd,
                        modifier = Modifier
                            .fillMaxWidth(0.72f)
                            .fillMaxHeight()
                            .align(Alignment.CenterEnd)
                    )
                }

                // Smooth split obsidian gradient blending left text side into right artwork
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0.0f to SpotlightCardBg,
                                0.36f to SpotlightCardBg.copy(alpha = 0.96f),
                                0.56f to SpotlightCardBg.copy(alpha = 0.72f),
                                0.78f to SpotlightCardBg.copy(alpha = 0.24f),
                                1.0f to Color.Transparent
                            )
                        )
                )

                // Subtle violet edge atmosphere on the right artwork side
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.76f to Color.Transparent,
                                1.0f to SpotlightCardBg.copy(alpha = 0.65f)
                            )
                        )
                )

                // Left Spotlight Info Column
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.68f)
                        .fillMaxHeight()
                        .padding(start = 18.dp, top = 16.dp, bottom = 16.dp, end = 6.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        // Violet Flame "Trending" Badge
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(SpotlightTrendingPurple.copy(alpha = 0.84f))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LocalFireDepartment,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Trending",
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        // Bold Hero Title
                        Text(
                            text = item.title,
                            color = Color.White,
                            fontSize = 23.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        // Gold Star Rating | TV • Year
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = SpotlightGoldStar,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = buildAnnotatedString {
                                    if (ratingTen != null) {
                                        withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) {
                                            append(String.format(Locale.US, "%.1f", ratingTen))
                                        }
                                        withStyle(SpanStyle(color = Color.White.copy(alpha = 0.62f))) {
                                            append("/10  |  ")
                                        }
                                    }
                                    withStyle(SpanStyle(color = Color.White.copy(alpha = 0.72f))) {
                                        append(
                                            listOfNotNull(typeTag, yearText).joinToString(" • ")
                                        )
                                    }
                                },
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Translucent Genre Chips Row
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            genres.forEach { genre ->
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.13f))
                                        .border(0.8.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                                        .then(
                                            if (onGenreClick != null) {
                                                Modifier.clickable { onGenreClick(genre) }
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = genre,
                                        color = Color.White.copy(alpha = 0.90f),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        // 2-3 Line Synopsis
                        Text(
                            text = synopsis,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Bottom Action Row: Solid White "Watch Now" Pill + Circular "+" Watchlist Orb
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .clickable { onWatchNow(item) }
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Color(0xFF0A0B12),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Watch Now",
                                color = Color(0xFF0A0B12),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.12f))
                                .border(1.dp, Color.White.copy(alpha = 0.30f), CircleShape)
                                .clickable { onToggleWatchlist(item, details) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (inMyList) Icons.Outlined.Check else Icons.Outlined.Add,
                                contentDescription = if (inMyList) "In Watchlist" else "Add to Watchlist",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Bottom-Right Pager Dots Indicator (Exact Image 3)
        if (visibleCount > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                repeat(visibleCount) { idx ->
                    val active = pagerState.currentPage == idx
                    val dotW by animateDpAsState(
                        targetValue = if (active) 20.dp else 6.dp,
                        animationSpec = spring(dampingRatio = 0.76f, stiffness = 420f),
                        label = "spotlightDot"
                    )
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(dotW)
                            .clip(CircleShape)
                            .background(if (active) Color.White else Color.White.copy(alpha = 0.42f))
                    )
                }
            }
        }
    }
}
