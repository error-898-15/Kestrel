// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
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
import com.kestrel.core.designsystem.TrailerVideoLayer
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.rememberKestrelTvImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Redesigned Full-Bleed Dynamic TV Home Header (Option 2: "New Dynamic Header").
 *
 * Visual & functional specification:
 * - Full-bleed edge-to-edge widescreen hero artwork weighted cleanly to the right with deep
 *   layered left & bottom scrims that blend seamlessly into the content rows below.
 * - Dynamic D-pad synchronization: focusing any movie, TV series, anime, or continue-watching
 *   card smoothly updates backdrop, title/logo, metadata, synopsis, and action buttons.
 * - Complete metadata stack from Kestrel's existing providers + TMDB + Stremio metadata addons:
 *   eyebrow, clearlogo (or display title fallback), source icon, content type, genres, release
 *   year, content rating badge, IMDb/TMDB star score, authentic quality badge (only when
 *   available), and 2-line synopsis.
 * - Primary solid white Play pill, translucent dark glass "+ Add" / "In List" pill, and circular
 *   Info button with predictable D-pad focus navigation down to Row 0 and left to the sidebar.
 * - Automatic 7-second focus dwell trailer playback directly inside the header backdrop:
 *   - Starts a 7s timer (configurable via Settings -> Customize) on D-pad focus.
 *   - Resets timer and immediately stops any playing trailer / pending lookup when focus moves.
 *   - Waits gracefully for slow trailer add-ons without failing or interrupting the backdrop.
 *   - Keeps all title, metadata, synopsis, and button overlays legible above the playing video.
 * - Interactive frosted bottom pagination indicator pill (`━━ • • • • • • • • •`).
 */
@Composable
internal fun TvDynamicHeroHeader(
    media: MediaSummary,
    enrichedDetails: MediaDetails?,
    tvTrailerUrls: List<String>,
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
    firstRowFocusRequester: FocusRequester? = null,
    inWatchlist: Boolean = false,
    spotlightCount: Int = 0,
    activeSpotlightIndex: Int = 0,
    trailerDelaySec: Int = 7,
    isScrolling: Boolean = false,
    trailerMuted: Boolean = false,
    onToggleTrailerMute: () -> Unit = {},
    onTrailerPlayingChanged: (Boolean) -> Unit = {},
    onRequestMetadata: () -> Unit = {},
    onRequestTrailer: () -> Unit = {},
    onCancelTrailerRequest: () -> Unit = {},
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
    val mediaKey = heroKey(media)

    val latestRequestMetadata by rememberUpdatedState(onRequestMetadata)
    val latestRequestTrailer by rememberUpdatedState(onRequestTrailer)
    val latestCancelTrailer by rememberUpdatedState(onCancelTrailerRequest)
    val latestTrailerPlayingChanged by rememberUpdatedState(onTrailerPlayingChanged)

    // Enrich metadata immediately when the focused title changes (single-flight in HomeViewModel).
    LaunchedEffect(mediaKey) {
        latestRequestMetadata()
    }

    var trailerDwellReady by remember(mediaKey) { mutableStateOf(false) }
    var trailerPlaying by remember(mediaKey) { mutableStateOf(false) }
    var trailerFinished by remember(mediaKey) { mutableStateOf(false) }
    var trailerRequestedForKey by remember(mediaKey) { mutableStateOf(false) }

    val candidateTrailerUrls = remember(enrichedDetails?.trailers, tvTrailerUrls) {
        buildList {
            enrichedDetails?.trailers?.forEach { t ->
                val url = t.url.trim()
                if (url.isNotEmpty()) add(url)
            }
            tvTrailerUrls.forEach { raw ->
                val url = raw.trim()
                if (url.isNotEmpty()) add(url)
            }
        }.distinct()
    }

    // 7-second D-pad dwell timer: resets completely on every focus change or rapid scroll.
    // Once 7 seconds of uninterrupted focus elapse, fetches the trailer (if not already present)
    // and waits patiently until the trailer add-on responds without interrupting the backdrop.
    LaunchedEffect(mediaKey, isScrolling, trailerDelaySec, trailerFinished) {
        if (isScrolling || trailerFinished) {
            trailerDwellReady = false
            return@LaunchedEffect
        }
        trailerDwellReady = false
        delay(trailerDelaySec.coerceIn(2, 20) * 1000L)
        trailerDwellReady = true
    }

    // Trigger trailer add-on lookup ONLY after the 7s dwell finishes and only once per focus dwell.
    LaunchedEffect(mediaKey, trailerDwellReady, candidateTrailerUrls.isEmpty(), trailerFinished) {
        if (trailerDwellReady && candidateTrailerUrls.isEmpty() && !trailerFinished && !trailerRequestedForKey) {
            trailerRequestedForKey = true
            latestRequestTrailer()
        }
    }

    LaunchedEffect(trailerPlaying, mediaKey) {
        latestTrailerPlayingChanged(trailerPlaying)
    }

    // Immediately stop any active trailer state and cancel stale trailer requests on item switch/dispose.
    DisposableEffect(mediaKey) {
        onDispose {
            latestTrailerPlayingChanged(false)
            latestCancelTrailer()
        }
    }

    val headers = enrichedDetails?.posterHeaders?.takeIf { it.isNotEmpty() } ?: media.posterHeaders
    val backdropUrl = enrichedDetails?.backdropUrl?.takeIf { it.isNotBlank() }
        ?: media.backdropUrl?.takeIf { it.isNotBlank() }
        ?: media.posterUrl
    val resolvedTitle = enrichedDetails?.title?.takeIf { it.isNotBlank() } ?: media.title
    val badgeIconUrl = activeProvider?.takeIf { it.providerId == media.providerId }?.iconUrl

    // Smoothly deepen the left scrim slightly while video is playing so text stays razor-sharp.
    val scrimBoost by animateFloatAsState(
        targetValue = if (trailerPlaying) 1f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "tvDynamicHeroVideoScrimBoost"
    )

    val textShadow = remember {
        Shadow(
            color = Color.Black.copy(alpha = 0.82f),
            offset = Offset(0f, 2f),
            blurRadius = 12f
        )
    }

    val heroDownModifier = if (firstRowFocusRequester != null) {
        Modifier.focusProperties { down = firstRowFocusRequester }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(headerHeight)
            .background(rootBg)
    ) {
        // 1. Full-bleed static backdrop with smooth crossfade
        Crossfade(
            targetState = backdropUrl,
            animationSpec = tween(durationMillis = 260),
            label = "tvDynamicHeroBackdrop",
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
                    alignment = Alignment.TopEnd,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // 2. Background trailer video layer (fades smoothly over backdrop only once playing)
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

        // 3. Left-to-right cinematic scrim: protects metadata legibility while leaving right artwork vivid
        val leftBaseAlpha = 0.94f + (0.04f * scrimBoost)
        val midLeftAlpha = 0.78f + (0.08f * scrimBoost)
        val centerAlpha = 0.36f + (0.12f * scrimBoost)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xFF06070B).copy(alpha = leftBaseAlpha),
                            0.30f to Color(0xFF06070B).copy(alpha = midLeftAlpha),
                            0.52f to Color(0xFF06070B).copy(alpha = centerAlpha),
                            0.76f to Color(0xFF06070B).copy(alpha = 0.10f),
                            1.0f to Color.Transparent
                        )
                    )
                )
        )

        // 4. Vertical scrim: soft top vignette + seamless fade into the Latest Release row below
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0x5E000000),
                            0.20f to Color.Transparent,
                            0.58f to Color(0x2806070B),
                            0.82f to Color(0xBD06070B),
                            1.0f to rootBg
                        )
                    )
                )
        )

        // 5. Top bar: `< Home` breadcrumb pill (left) + Trailer audio toggle & Provider selector (right)
        if (onOpenSidebar != null || showTopProvider || trailerPlaying) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp, vertical = 14.dp),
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
                        enter = fadeIn(tween(220)),
                        exit = fadeOut(tween(180))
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
                                    unfocusedBackground = Color.Black.copy(alpha = 0.56f),
                                    onClick = onToggleTrailerMute
                                )
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (trailerMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                                contentDescription = if (trailerMuted) "Unmute trailer" else "Mute trailer",
                                tint = if (muteFocused) Color(0xFF111216) else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (trailerMuted) "Muted" else "Trailer",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (muteFocused) Color(0xFF111216) else Color.White,
                                maxLines = 1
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

        // 6. Left-aligned Hero Content Block (Eyebrow -> Logo/Title -> Metadata -> Synopsis -> Actions)
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.56f)
                .padding(
                    start = 36.dp,
                    end = 16.dp,
                    bottom = if (spotlightCount > 1) 42.dp else 24.dp
                ),
            verticalArrangement = Arrangement.spacedBy((8.5f * textMetaScale).dp)
        ) {
            // Crossfade ONLY the dynamic metadata content so hero action buttons never lose D-pad focus
            Crossfade(
                targetState = media to enrichedDetails,
                animationSpec = tween(durationMillis = 160),
                label = "tvDynamicHeroMetaFade"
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

                val eyebrowText = when {
                    remainingMs != null && remainingMs > 60_000L -> "CONTINUE WATCHING"
                    heroItem.type == MediaType.TV_SERIES || heroItem.type == MediaType.OVA -> "FEATURED SERIES"
                    heroItem.type == MediaType.ANIME -> "FEATURED ANIME"
                    heroItem.type == MediaType.LIVE -> "LIVE NOW"
                    else -> "NOW STREAMING"
                }

                val typeLabel = heroItem.tvTypeLabel()
                val genreNames = (heroDet?.tags?.takeIf { it.isNotEmpty() } ?: heroItem.genres)
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .take(3)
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

                // Content rating badge (e.g. A, PG-13, TV-MA, R) — strictly from real contentRating
                val certBadge = heroDet?.contentRating?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.US)
                val displayRating = heroDet?.rating?.takeIf { it > 0.0 } ?: heroItem.rating?.takeIf { it > 0.0 }

                // Quality info strictly when actually available (never fabricated)
                val parsedQuality = parseHeroQualityBadge(heroItem.qualityLabel)

                val metaParts = buildList {
                    add(typeLabel)
                    addAll(genreNames)
                    yearText?.let { add(it) }
                    durationOrSeasons?.let { add(it) }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy((8f * textMetaScale).dp)
                ) {
                    // Eyebrow label (matches "NOW STREAMING" in reference)
                    Text(
                        text = eyebrowText,
                        fontSize = (11f * textMetaScale).sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.9.sp,
                        color = Color.White.copy(alpha = 0.86f),
                        maxLines = 1,
                        style = TextStyle(shadow = textShadow)
                    )

                    // Clearlogo artwork or crisp bold display title fallback
                    if (logoReq != null) {
                        AsyncImage(
                            model = logoReq,
                            contentDescription = displayTitle,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.CenterStart,
                            onError = { logoFailed = true },
                            modifier = Modifier
                                .widthIn(max = 310.dp * uiScale)
                                .heightIn(min = 38.dp * uiScale, max = 68.dp * uiScale)
                        )
                    } else {
                        Text(
                            text = displayTitle,
                            fontSize = (32f * uiScale).sp,
                            lineHeight = (36f * uiScale).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(shadow = textShadow)
                        )
                    }

                    // Single-line Metadata Bar: [Icon] Movie • Action • Fantasy • 2026  [A]  ★ 8.2  [4K HDR]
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
                                    .background(Color.White.copy(alpha = 0.92f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = certBadge,
                                    fontSize = (9.5f * textMetaScale).sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF111216),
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
                                    modifier = Modifier.size(13.5.dp)
                                )
                                Text(
                                    text = String.format(Locale.US, "%.1f", displayRating),
                                    fontSize = (12.5f * textMetaScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    style = TextStyle(shadow = textShadow)
                                )
                            }
                        }

                        if (parsedQuality != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = parsedQuality.primary,
                                    fontSize = (10.5f * textMetaScale).sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    style = TextStyle(shadow = textShadow)
                                )
                                if (parsedQuality.accentTag != null) {
                                    Text(
                                        text = parsedQuality.accentTag,
                                        fontSize = (10.5f * textMetaScale).sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = colors.accent,
                                        maxLines = 1,
                                        style = TextStyle(shadow = textShadow)
                                    )
                                }
                            }
                        }
                    }

                    // 2-line Synopsis (matching reference proportions & comfortable reading measure)
                    val plotText = heroDet?.plot?.trim()?.takeIf { it.isNotEmpty() }
                    if (plotText != null) {
                        Text(
                            text = plotText,
                            fontSize = (13.5f * textMetaScale).sp,
                            lineHeight = (19.5f * textMetaScale).sp,
                            fontWeight = FontWeight.Normal,
                            color = Color.White.copy(alpha = 0.86f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.72f),
                                    offset = Offset(0f, 1.5f),
                                    blurRadius = 6f
                                )
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Action Buttons Row: [ ▶ Play Movie ]  [ + Add ]  ( ⓘ )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val playLabel = when {
                    remainingMs != null && remainingMs > 60_000L -> "Resume"
                    media.type == MediaType.ANIME -> "Play Anime"
                    media.type == MediaType.TV_SERIES || media.type == MediaType.OVA -> "Play Series"
                    media.type == MediaType.MOVIE -> "Play Movie"
                    else -> "Play Now"
                }

                // Primary bright white CTA pill (matches reference Play Movie button)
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
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.06f,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = Color.White,
                            focusedBorderWidth = 2.5.dp,
                            unfocusedBorderWidth = 1.dp,
                            focusedBackground = Color.White,
                            unfocusedBackground = Color.White,
                            focusRequester = playFocusRequester,
                            onClick = onPlayClick
                        )
                        .padding(horizontal = 26.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color(0xFF111216),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = playLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF111216),
                        maxLines = 1
                    )
                }

                // Secondary frosted dark glass "+ Add" / "In List" pill
                var addFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .then(heroDownModifier)
                        .onFocusChanged { addFocused = it.isFocused || it.hasFocus }
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.06f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = if (inWatchlist) colors.accent.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.24f),
                            focusedBackground = Color.White,
                            unfocusedBackground = Color(0x8A2B181E),
                            onClick = onToggleWatchlist
                        )
                        .padding(horizontal = 22.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    val addTint = if (addFocused) Color(0xFF111216) else Color.White
                    Icon(
                        imageVector = if (inWatchlist) Icons.Outlined.Check else Icons.Outlined.Add,
                        contentDescription = null,
                        tint = if (inWatchlist && !addFocused) colors.accent else addTint,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (inWatchlist) "In List" else "Add",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = addTint,
                        maxLines = 1
                    )
                }

                // Circular frosted dark glass Info button
                var infoFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .then(heroDownModifier)
                        .onFocusChanged { infoFocused = it.isFocused || it.hasFocus }
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.08f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.24f),
                            focusedBackground = Color.White,
                            unfocusedBackground = Color(0x8A2B181E),
                            onClick = onInfoClick
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "Info",
                        tint = if (infoFocused) Color(0xFF111216) else Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // 7. Bottom-centered frosted carousel pagination pill (matches reference indicator bar)
        if (spotlightCount > 1) {
            var dotsFocused by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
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
                        focusedScale = 1.06f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                        focusedBackground = Color.Black.copy(alpha = 0.72f),
                        unfocusedBackground = Color.Black.copy(alpha = 0.44f),
                        onClick = { onStepSpotlight(1) }
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val safeActive = activeSpotlightIndex.coerceIn(0, spotlightCount - 1)
                for (i in 0 until spotlightCount) {
                    val isActive = i == safeActive
                    val dotWidth by animateDpAsState(
                        targetValue = if (isActive) 22.dp else 5.5.dp,
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                        label = "dynamicHeroDotWidth_$i"
                    )
                    Box(
                        modifier = Modifier
                            .width(dotWidth)
                            .height(5.5.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isActive -> Color.White
                                    dotsFocused -> Color.White.copy(alpha = 0.56f)
                                    else -> Color.White.copy(alpha = 0.36f)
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

private data class HeroQualityBadge(
    val primary: String,
    val accentTag: String? = null
)

/**
 * Parses an authentic quality string from the content provider (e.g. "4K HDR", "2160p DV",
 * "1080p", "HD") into a crisp primary + optional accent label. Returns null when unavailable.
 */
private fun parseHeroQualityBadge(rawQuality: String?): HeroQualityBadge? {
    val clean = rawQuality?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val upper = clean.uppercase(Locale.US)
    val has4k = upper.contains("4K") || upper.contains("2160") || upper.contains("UHD")
    val hasHdr = upper.contains("HDR") || upper.contains("DV") || upper.contains("DOLBY VISION")
    return when {
        has4k && upper.contains("DOLBY VISION") -> HeroQualityBadge("4K", "DV")
        has4k && hasHdr -> HeroQualityBadge("4K", "HDR")
        has4k -> HeroQualityBadge("4K")
        upper.contains("1080") || upper == "FHD" -> HeroQualityBadge("1080p", if (hasHdr) "HDR" else null)
        upper.contains("720") || upper == "HD" -> HeroQualityBadge("HD")
        upper.contains("CAM") || upper.contains("TS") -> HeroQualityBadge(upper.take(6))
        else -> HeroQualityBadge(clean.take(10))
    }
}
