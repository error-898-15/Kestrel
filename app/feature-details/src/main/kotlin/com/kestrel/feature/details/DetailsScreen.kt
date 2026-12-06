// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.details

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.CertificationBadge
import com.kestrel.core.designsystem.EmptyStateView
import com.kestrel.core.designsystem.GlassChip
import com.kestrel.core.designsystem.GlassCircleButton
import com.kestrel.core.designsystem.ImdbRatingBadge
import com.kestrel.core.designsystem.KestrelBackdrop
import com.kestrel.core.designsystem.KestrelBackground
import com.kestrel.core.designsystem.KestrelCard
import com.kestrel.core.designsystem.KestrelPrimaryButton
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.LocalGlassState
import com.kestrel.core.designsystem.MediaPosterCard
import com.kestrel.core.designsystem.SourceBadge
import com.kestrel.core.designsystem.glassPanel
import com.kestrel.core.designsystem.glassSource
import com.kestrel.core.designsystem.iosLiquidGlass
import com.kestrel.core.designsystem.rememberGlassState
import com.kestrel.core.designsystem.TrailerVideoLayer
import com.kestrel.core.designsystem.rememberDynamicBackdropColor
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.ActorCredit
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.ProviderServerProgress
import com.kestrel.domain.model.SeasonInfo
import com.kestrel.domain.model.StreamMetadataParser
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.TrailerInfo
import com.kestrel.domain.model.DetailPageStyle
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailsScreen(
    onBack: () -> Unit,
    onPlayStarted: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: DetailsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = KestrelTheme.colors
    val glassState = rememberGlassState()
    val listState = rememberLazyListState()
    val showStickyTopBar by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 360
        }
    }

    val isModernHub = state.appCustomize.detailPageStyle == DetailPageStyle.MODERN_HUB
    // Dynamic background: the whole screen takes its colour from the content's hero image.
    val dynamicEnabled = state.appCustomize.dynamicBackground
    val dynamicBgState = rememberDynamicBackdropColor(
        imageUrl = state.details?.let { it.backdropUrl ?: it.posterUrl },
        headers = state.details?.posterHeaders.orEmpty(),
        enabled = dynamicEnabled
    )
    var showMorePlot by remember { mutableStateOf(false) }
    var usePosterEpisodeCards by remember { mutableStateOf(true) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var backdropMuted by remember { mutableStateOf(true) }
    // The hero trailer plays once; after it ended (or failed) the poster simply stays.
    var trailerDone by remember { mutableStateOf(false) }

    LaunchedEffect(state.autoPlayEvent) {
        if (state.autoPlayEvent > 0) {
            onPlayStarted()
        }
    }

    LaunchedEffect(state.downloadNotice) {
        if (!state.downloadNotice.isNullOrBlank()) {
            delay(4_000L)
            viewModel.clearDownloadNotice()
        }
    }

    if (rememberIsTvLayout(state.appCustomize.appDeviceMode)) {
        TvDetailsScreen(
            state = state,
            onBack = onBack,
            onPlayStarted = onPlayStarted,
            onOpenMedia = onOpenMedia,
            viewModel = viewModel,
            modifier = modifier
        )
        return
    }

    KestrelBackground(
        modifier = modifier
            .fillMaxSize()
            .then(if (isModernHub) Modifier.background(Color.Black) else Modifier),
        style = KestrelBackdrop.Dark,
        baseColorProvider = { dynamicBgState.value }
    ) {
        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    CircularProgressIndicator(
                        color = if (isModernHub) Color.White else colors.accentAmber,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    GlassCircleButton(
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                        diameter = 42.dp,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }

            state.errorMessage != null || state.details == null -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    EmptyStateView(
                        icon = Icons.Outlined.ErrorOutline,
                        title = "Could not load details",
                        description = state.errorMessage ?: "Provider returned no metadata.",
                        actionLabel = "Retry",
                        onAction = viewModel::load,
                        modifier = Modifier.statusBarsPadding()
                    )
                    GlassCircleButton(
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                        diameter = 42.dp,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }

            else -> {
                val details = state.details!!
                val isFavorite = state.libraryEntry?.isFavorite == true
                val isWatched = (state.libraryEntry?.lastPositionMs ?: 0L) > 0L
                val seasons = remember(details.episodes, details.seasons) {
                    buildSeasonList(details)
                }
                val visibleEpisodes = remember(details.episodes, state.selectedSeason) {
                    val s = state.selectedSeason
                    if (s == null) details.episodes
                    else details.episodes.filter { it.season == s }
                }
                val primaryEpisode = remember(details.episodes, state.libraryEntry) {
                    val lastId = state.libraryEntry?.lastEpisodeId
                    details.episodes.firstOrNull { it.id == lastId } ?: details.episodes.firstOrNull()
                }

                val screenH = LocalConfiguration.current.screenHeightDp.toFloat()
                val heroHeight = if (isModernHub) {
                    state.appCustomize.heroHeightDp.coerceIn(360, 720).toFloat()
                        .coerceAtMost((screenH * 0.85f).coerceAtLeast(580f)).dp
                } else {
                    (screenH * 0.50f).coerceIn(380f, 560f).dp
                }

                if (isModernHub) {
                    // ==================== MODERN HUB DETAILS SCREEN ====================
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .drawBehind { drawRect(dynamicBgState.value) }
                            .glassSource(glassState),
                        contentPadding = PaddingValues(bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        // 1. Tall Poster/Backdrop Hero + Title/Logo + Centered Metadata + Badges
                        item(key = "modern_hero") {
                            ModernHubHeroSection(
                                details = details,
                                seasonsCount = seasons.size,
                                heroHeight = heroHeight,
                                backdropColor = { dynamicBgState.value },
                                dynamicEnabled = dynamicEnabled,
                                trailerMuted = backdropMuted,
                                trailerActive = !showStickyTopBar,
                                trailerFinished = trailerDone,
                                onTrailerFinished = { trailerDone = true }
                            )
                        }

                        // 2. Primary Action Row (White Play Capsule + Watchlist + + High-Speed Download ↓)
                        item(key = "modern_actions") {
                            ModernHubActionRow(
                                primaryEpisode = primaryEpisode,
                                hasResume = isWatched,
                                isResolving = state.isResolvingLinks,
                                isFavorite = isFavorite,
                                onPlay = { viewModel.resolveForPlay(primaryEpisode) },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onDownload = { viewModel.openDownloadPicker(primaryEpisode) },
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )
                        }

                        // 3. Expandable Synopsis
                        if (!details.plot.isNullOrBlank()) {
                            item(key = "modern_plot") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp)
                                        .clickable { showMorePlot = !showMorePlot },
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = details.plot!!,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = Color.White.copy(alpha = 0.86f),
                                        maxLines = if (showMorePlot) Int.MAX_VALUE else 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = if (showMorePlot) "Show less" else "Show more",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color.White.copy(alpha = 0.58f)
                                        )
                                        Icon(
                                            imageVector = if (showMorePlot) {
                                                Icons.Outlined.KeyboardArrowUp
                                            } else {
                                                Icons.Outlined.KeyboardArrowDown
                                            },
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.58f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (!state.linkError.isNullOrBlank()) {
                            item(key = "modern_link_error") {
                                KestrelCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = colors.statusError)
                                        Text(text = state.linkError!!, color = colors.statusError)
                                    }
                                }
                            }
                        }

                        // 4. Season Selector Pills
                        if (seasons.isNotEmpty()) {
                            item(key = "modern_seasons") {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 20.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    itemsIndexed(seasons, key = { idx, s -> "mseason_${s.season}_$idx" }) { _, seasonInfo ->
                                        val selected = seasonInfo.season == state.selectedSeason
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(if (selected) colors.accent else colors.surface)
                                                .border(
                                                    1.dp,
                                                    if (selected) colors.accent else Color.White.copy(alpha = 0.12f),
                                                    CircleShape
                                                )
                                                .clickable { viewModel.selectSeason(seasonInfo.season) }
                                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = seasonInfo.name?.takeIf { it.isNotBlank() }
                                                    ?: "Season ${seasonInfo.season}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected) colors.onAccent else Color.White.copy(alpha = 0.8f),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 5. Episodes List (Vertical Full-Width Rows matching reference Video 2)
                        if (visibleEpisodes.isNotEmpty()) {
                            if (state.appCustomize.verticalEpisodeList) {
                                itemsIndexed(visibleEpisodes, key = { idx, ep -> "mep_row_${ep.id}_$idx" }) { _, ep ->
                                    ModernHubEpisodeRow(
                                        episode = ep,
                                        fallbackPoster = details.backdropUrl ?: details.posterUrl,
                                        headers = details.posterHeaders,
                                        onClick = { viewModel.resolveForPlay(ep) },
                                        onDownload = { viewModel.openDownloadPicker(ep) },
                                        modifier = Modifier.padding(horizontal = 20.dp)
                                    )
                                }
                            } else {
                                item(key = "mep_cards_row") {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        itemsIndexed(visibleEpisodes, key = { idx, ep -> "mep_card_${ep.id}_$idx" }) { _, ep ->
                                            LandscapeEpisodeCard(
                                                episode = ep,
                                                fallbackPoster = details.backdropUrl ?: details.posterUrl,
                                                headers = details.posterHeaders,
                                                onClick = { viewModel.resolveForPlay(ep) },
                                                onDownload = { viewModel.openDownloadPicker(ep) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 6. Trailers & Extras
                        if (details.trailers.isNotEmpty()) {
                            item(key = "modern_trailers") {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = "Trailers & Extras",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 20.dp)
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        itemsIndexed(
                                            items = details.trailers,
                                            key = { idx, t -> "${t.url}_$idx" }
                                        ) { _, trailer ->
                                            TrailerCard(trailer = trailer, headers = details.posterHeaders)
                                        }
                                    }
                                }
                            }
                        }

                        // 7. Cast & Crew
                        if (details.actors.isNotEmpty()) {
                            item(key = "modern_cast") {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = "Cast & Crew",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 20.dp)
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        itemsIndexed(
                                            items = details.actors,
                                            key = { idx, actor -> "${actor.name}_$idx" }
                                        ) { _, actor ->
                                            CastAvatarCard(actor = actor, headers = details.posterHeaders)
                                        }
                                    }
                                }
                            }
                        }

                        // 8. More Like This
                        if (details.recommendations.isNotEmpty()) {
                            item(key = "modern_recommendations") {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = "More Like This",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 20.dp)
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        itemsIndexed(
                                            items = details.recommendations,
                                            key = { idx, rec -> "${rec.id}_$idx" }
                                        ) { _, rec ->
                                            MediaPosterCard(
                                                title = rec.title,
                                                posterUrl = rec.posterUrl,
                                                sourceTag = "",
                                                rating = rec.rating,
                                                subtitle = rec.year?.toString(),
                                                posterHeaders = rec.posterHeaders,
                                                onClick = { onOpenMedia(rec) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.navigationBarsPadding())
                        }
                    }

                    // Sticky Compact Header & Floating Top Controls (Modern Hub)
                    CompositionLocalProvider(LocalGlassState provides glassState) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                        ) {
                            AnimatedVisibility(
                                visible = showStickyTopBar,
                                enter = fadeIn(),
                                exit = fadeOut()
                            ) {
                                val liquid = KestrelTheme.liquidGlass
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (liquid.enabled) Modifier
                                            else Modifier.drawBehind { drawRect(dynamicBgState.value.copy(alpha = 0.92f)) }
                                        )
                                        .statusBarsPadding()
                                        .then(
                                            if (liquid.enabled) {
                                                Modifier
                                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                                    .clip(CircleShape)
                                                    .iosLiquidGlass(tokens = liquid, cornerRadius = 50.dp, elevated = true)
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            } else {
                                                Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                            }
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    GlassCircleButton(
                                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                                        contentDescription = "Back",
                                        onClick = onBack,
                                        diameter = 40.dp
                                    )
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = details.title.uppercase(Locale.US),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(Color.White)
                                                .clickable { viewModel.resolveForPlay(primaryEpisode) }
                                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = "Play",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.Black
                                            )
                                        }
                                    }
                                    GlassCircleButton(
                                        icon = if (isFavorite) Icons.Outlined.Check else Icons.Outlined.Add,
                                        contentDescription = "Watchlist",
                                        onClick = viewModel::toggleFavorite,
                                        tint = if (isFavorite) Color(0xFF34D399) else Color.White,
                                        diameter = 40.dp
                                    )
                                }
                            }

                            if (!showStickyTopBar) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .statusBarsPadding()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    GlassCircleButton(
                                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                                        contentDescription = "Back",
                                        onClick = onBack,
                                        diameter = 42.dp
                                    )
                                    GlassCircleButton(
                                        icon = if (backdropMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                                        contentDescription = "Toggle audio preview",
                                        onClick = { backdropMuted = !backdropMuted },
                                        diameter = 42.dp
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // ==================== CLASSIC KESTREL DETAILS SCREEN ====================
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .glassSource(glassState),
                        contentPadding = PaddingValues(bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        item(key = "hero") {
                            CinematicHeroSection(
                                details = details,
                                heroHeight = heroHeight,
                                primaryEpisode = primaryEpisode,
                                hasResume = isWatched,
                                isResolving = state.isResolvingLinks,
                                isFavorite = isFavorite,
                                isWatched = isWatched,
                                onPlay = { viewModel.resolveForPlay(primaryEpisode) },
                                onDownload = { viewModel.openDownloadPicker(primaryEpisode) },
                                onToggleWatched = viewModel::markWatched,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onMore = { showMoreSheet = true },
                                backdropColor = { dynamicBgState.value },
                                trailerActive = !showStickyTopBar,
                                trailerFinished = trailerDone,
                                onTrailerFinished = { trailerDone = true }
                            )
                        }

                        item(key = "meta_plot") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                MetadataStrip(details = details)

                                if (!details.director.isNullOrBlank()) {
                                    Text(
                                        text = buildAnnotatedString {
                                            withStyle(SpanStyle(color = colors.textSecondary, fontWeight = FontWeight.Medium)) {
                                                append("Director:  ")
                                            }
                                            withStyle(SpanStyle(color = colors.textPrimary, fontWeight = FontWeight.Medium)) {
                                                append(details.director)
                                            }
                                        },
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                }

                                if (!details.plot.isNullOrBlank()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showMorePlot = !showMorePlot },
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = details.plot!!,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = Color.White.copy(alpha = 0.86f),
                                            maxLines = if (showMorePlot) Int.MAX_VALUE else 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = if (showMorePlot) "Show Less" else "Show More",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = colors.textSecondary
                                            )
                                            Icon(
                                                imageVector = if (showMorePlot) {
                                                    Icons.Outlined.KeyboardArrowUp
                                                } else {
                                                    Icons.Outlined.KeyboardArrowDown
                                                },
                                                contentDescription = null,
                                                tint = colors.textSecondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (!state.linkError.isNullOrBlank()) {
                            item(key = "link_error") {
                                KestrelCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = colors.statusError)
                                        Text(text = state.linkError!!, color = colors.statusError)
                                    }
                                }
                            }
                        }

                        if (details.actors.isNotEmpty()) {
                            item(key = "cast") {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = "Cast",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 20.dp)
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        itemsIndexed(
                                            items = details.actors,
                                            key = { idx, actor -> "${actor.name}_$idx" }
                                        ) { _, actor ->
                                            CastAvatarCard(actor = actor, headers = details.posterHeaders)
                                        }
                                    }
                                }
                            }
                        }

                        if (details.trailers.isNotEmpty()) {
                            item(key = "trailers") {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = "Trailers",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 20.dp)
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        itemsIndexed(
                                            items = details.trailers,
                                            key = { idx, t -> "${t.url}_$idx" }
                                        ) { _, trailer ->
                                            TrailerCard(trailer = trailer, headers = details.posterHeaders)
                                        }
                                    }
                                }
                            }
                        }

                        if (seasons.isNotEmpty()) {
                            item(key = "seasons") {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Seasons",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.textPrimary
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.08f))
                                                .clickable { usePosterEpisodeCards = !usePosterEpisodeCards }
                                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                text = if (usePosterEpisodeCards) "Cards" else "List",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = colors.textPrimary
                                            )
                                        }
                                    }
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        itemsIndexed(seasons, key = { idx, s -> "season_${s.season}_$idx" }) { _, seasonInfo ->
                                            SeasonPosterCard(
                                                seasonInfo = seasonInfo,
                                                selected = seasonInfo.season == state.selectedSeason,
                                                headers = details.posterHeaders,
                                                onClick = { viewModel.selectSeason(seasonInfo.season) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (visibleEpisodes.isNotEmpty()) {
                            if (usePosterEpisodeCards) {
                                item(key = "episodes_row") {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        itemsIndexed(visibleEpisodes, key = { idx, ep -> "ep_card_${ep.id}_$idx" }) { _, ep ->
                                            LandscapeEpisodeCard(
                                                episode = ep,
                                                fallbackPoster = details.backdropUrl ?: details.posterUrl,
                                                headers = details.posterHeaders,
                                                onClick = { viewModel.resolveForPlay(ep) },
                                                onDownload = { viewModel.openDownloadPicker(ep) }
                                            )
                                        }
                                    }
                                }
                            } else {
                                itemsIndexed(visibleEpisodes, key = { idx, ep -> "ep_row_${ep.id}_$idx" }) { _, ep ->
                                    CompactEpisodeRow(
                                        episode = ep,
                                        onClick = { viewModel.resolveForPlay(ep) },
                                        onDownload = { viewModel.openDownloadPicker(ep) },
                                        modifier = Modifier.padding(horizontal = 20.dp)
                                    )
                                }
                            }
                        }

                        item(key = "show_details") {
                            ShowDetailsTable(
                                details = details,
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )
                        }

                        if (details.recommendations.isNotEmpty()) {
                            item(key = "recommendations") {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = "More Like This",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 20.dp)
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 20.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        itemsIndexed(
                                            items = details.recommendations,
                                            key = { idx, rec -> "${rec.id}_$idx" },
                                            contentType = { _, _ -> "poster_card" }
                                        ) { _, rec ->
                                            MediaPosterCard(
                                                title = rec.title,
                                                posterUrl = rec.posterUrl,
                                                sourceTag = "",
                                                rating = rec.rating,
                                                subtitle = rec.year?.toString(),
                                                posterHeaders = rec.posterHeaders,
                                                onClick = { onOpenMedia(rec) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.navigationBarsPadding())
                        }
                    }

                    CompositionLocalProvider(LocalGlassState provides glassState) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                        ) {
                            AnimatedVisibility(
                                visible = showStickyTopBar,
                                enter = fadeIn(),
                                exit = fadeOut()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .drawBehind { drawRect(dynamicBgState.value.copy(alpha = 0.88f)) }
                                        .statusBarsPadding()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    GlassCircleButton(
                                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                                        contentDescription = "Back",
                                        onClick = onBack,
                                        diameter = 40.dp
                                    )
                                    Text(
                                        text = details.title.uppercase(Locale.US),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 2.sp,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(horizontal = 12.dp),
                                        textAlign = TextAlign.Center
                                    )
                                    GlassCircleButton(
                                        icon = if (isFavorite) Icons.Outlined.Check else Icons.Outlined.Add,
                                        contentDescription = "Bookmark",
                                        onClick = viewModel::toggleFavorite,
                                        tint = if (isFavorite) colors.accentAmber else colors.textPrimary,
                                        diameter = 40.dp
                                    )
                                }
                            }

                            if (!showStickyTopBar) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .statusBarsPadding()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    GlassCircleButton(
                                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                                        contentDescription = "Back",
                                        onClick = onBack,
                                        diameter = 42.dp
                                    )
                                    SourceBadge(label = details.providerName)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.isSourceSheetOpen) {
            ModalBottomSheet(
                onDismissRequest = viewModel::dismissSourcePicker,
                containerColor = colors.surfaceLow.copy(alpha = 0.94f)
            ) {
                SourcePickerSheet(
                    title = state.details?.title ?: "Select Stream Source",
                    episode = state.resolvingEpisode,
                    streams = state.resolvedLinks?.streams.orEmpty(),
                    providers = state.serverSearchProgress,
                    selectedProviderId = state.selectedServerFilterProviderId,
                    isResolving = state.isResolvingLinks,
                    completedCount = state.completedServerCount,
                    totalCount = state.totalServerCount,
                    linkError = state.linkError,
                    onSelectFilter = viewModel::selectServerFilter,
                    onRefresh = viewModel::refreshStreams,
                    onSelect = { source ->
                        viewModel.startPlayback(source)
                        onPlayStarted()
                    },
                    onDownloadSource = { source ->
                        viewModel.startHighSpeedDownload(
                            source = source,
                            overrideEpisode = state.resolvingEpisode
                        )
                    }
                )
            }
        }

        if (state.isDownloadSheetOpen && state.details != null) {
            ModalBottomSheet(
                onDismissRequest = viewModel::dismissDownloadPicker,
                containerColor = colors.surfaceLow.copy(alpha = 0.96f)
            ) {
                HighSpeedDownloadSheet(
                    title = state.details!!.title,
                    episode = state.downloadTargetEpisode,
                    streams = state.downloadStreams,
                    providers = state.downloadServerProgress,
                    isResolving = state.isResolvingDownloads,
                    completedCount = state.downloadCompletedCount,
                    totalCount = state.downloadTotalCount,
                    errorMessage = state.downloadError,
                    onRefresh = viewModel::refreshDownloadSources,
                    onStartDownload = { source, quality, language ->
                        viewModel.startHighSpeedDownload(
                            source = source,
                            qualityLabel = quality,
                            languageLabel = language,
                            overrideEpisode = state.downloadTargetEpisode
                        )
                    }
                )
            }
        }

        if (state.isAskWhereToPlayOpen && state.details != null) {
            val d = state.details!!
            ModalBottomSheet(
                onDismissRequest = viewModel::dismissAskWhereToPlay,
                containerColor = colors.surfaceLow.copy(alpha = 0.94f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Where to search servers",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Choose whether to search all enabled extensions or only ${d.providerName}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                    KestrelCard(
                        onClick = { viewModel.confirmAskWhereToPlay(onlyOriginProvider = false) },
                        modifier = Modifier.fillMaxWidth(),
                        highlighted = true,
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "All Enabled Servers",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Search across Nuvio, Stremio & CloudStream per your Servers settings",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        }
                    }
                    KestrelCard(
                        onClick = { viewModel.confirmAskWhereToPlay(onlyOriginProvider = true) },
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Only ${d.providerName}",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Resolve streams strictly from the origin extension",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            }
        }

        if (showMoreSheet && state.details != null) {
            val d = state.details!!
            ModalBottomSheet(
                onDismissRequest = { showMoreSheet = false },
                containerColor = colors.surfaceLow.copy(alpha = 0.94f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = d.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary
                    )
                    KestrelCard(
                        onClick = {
                            showMoreSheet = false
                            viewModel.load()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, tint = colors.accentAmber)
                            Text("Refresh metadata", color = colors.textPrimary)
                        }
                    }
                    KestrelCard(
                        onClick = {
                            showMoreSheet = false
                            val ep = d.episodes.firstOrNull { it.id == state.libraryEntry?.lastEpisodeId }
                                ?: d.episodes.firstOrNull()
                            viewModel.resolveForPlay(
                                episode = ep,
                                forceShowSheet = true
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = colors.accentAmber)
                            Text("Select stream source", color = colors.textPrimary)
                        }
                    }
                    KestrelCard(
                        onClick = {
                            showMoreSheet = false
                            val ep = d.episodes.firstOrNull { it.id == state.libraryEntry?.lastEpisodeId }
                                ?: d.episodes.firstOrNull()
                            viewModel.openDownloadPicker(ep)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, tint = colors.accent)
                            Text("High-Speed Download (Quality / Language / Server)", color = colors.textPrimary)
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !state.downloadNotice.isNullOrBlank(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.accent)
                    .clickable { viewModel.clearDownloadNotice() }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = null,
                    tint = colors.onAccent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = state.downloadNotice.orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onAccent,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Trailer links for the hero preview. The first non-empty list is kept for this title, so trailers
 * that arrive later from slower addons never restart a preview that is already playing.
 */
@Composable
private fun rememberHeroTrailerUrls(details: MediaDetails): List<String> {
    var locked by remember(details.id) { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(details.id, details.trailers) {
        if (locked.isEmpty() && details.trailers.isNotEmpty()) {
            locked = details.trailers.take(3).map { it.url }
        }
    }
    return locked
}

@Composable
private fun ModernHubHeroSection(
    details: MediaDetails,
    seasonsCount: Int,
    heroHeight: Dp,
    backdropColor: () -> Color,
    dynamicEnabled: Boolean,
    trailerMuted: Boolean = true,
    trailerActive: Boolean = true,
    trailerFinished: Boolean = false,
    onTrailerFinished: () -> Unit = {}
) {
    val colors = KestrelTheme.colors
    val trailerUrls = rememberHeroTrailerUrls(details)
    val backdropReq = rememberKestrelImageRequest(
        details.backdropUrl ?: details.posterUrl,
        details.posterHeaders,
        1080,
        1440
    )
    val logoReq = rememberKestrelImageRequest(
        details.logoUrl,
        details.posterHeaders,
        800,
        240
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
    ) {
        if (backdropReq != null) {
            AsyncImage(
                model = backdropReq,
                contentDescription = details.title,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize()
            )
        }
        // Trailer preview: fades in over the poster once it plays, fades out when it ended.
        TrailerVideoLayer(
            trailerUrls = trailerUrls,
            active = trailerActive,
            muted = trailerMuted,
            modifier = Modifier.fillMaxSize(),
            finished = trailerFinished,
            keepAliveWhenInactive = true,
            onFinished = onTrailerFinished
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val bg = backdropColor()
                    drawRect(
                        Brush.verticalGradient(
                            0f to bg.copy(alpha = 0.55f),
                            0.32f to Color.Transparent,
                            0.66f to bg.copy(alpha = 0.60f),
                            0.92f to bg.copy(alpha = 0.94f),
                            1f to (if (dynamicEnabled) bg else Color.Black)
                        )
                    )
                }
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (logoReq != null) {
                AsyncImage(
                    model = logoReq,
                    contentDescription = details.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(74.dp)
                )
            } else {
                Text(
                    text = details.title,
                    style = TextStyle(
                        fontSize = 32.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.4).sp
                    ),
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Centered Metadata Line: 2026 • Action & Adventure • Drama • 1 Season • ★ 9.3
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val metaParts = buildList {
                    details.year?.let { add(it.toString()) }
                    details.tags.take(2).forEach { add(it) }
                    if (seasonsCount > 0) {
                        add("$seasonsCount ${if (seasonsCount == 1) "Season" else "Seasons"}")
                    }
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                details.rating?.takeIf { it > 0.0 }?.let { score ->
                    Text("•", color = Color.White.copy(alpha = 0.45f))
                    Icon(
                        imageVector = Icons.Outlined.Star,
                        contentDescription = null,
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f", score),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            // Technical Quality Badges Row (4K, Dolby VISION, Dolby ATMOS, SDH)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val techBadges = buildList {
                    add("4K")
                    add("Dolby VISION")
                    add("Dolby ATMOS")
                    add("SDH")
                }
                val liquid = KestrelTheme.liquidGlass
                techBadges.forEach { label ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(if (liquid.enabled) 8.dp else 5.dp))
                            .then(
                                if (liquid.enabled) {
                                    Modifier.iosLiquidGlass(tokens = liquid, cornerRadius = 8.dp)
                                } else {
                                    Modifier
                                        .background(Color.Black.copy(alpha = 0.35f))
                                        .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(5.dp))
                                }
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = label,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.95f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModernHubActionRow(
    primaryEpisode: Episode?,
    hasResume: Boolean,
    isResolving: Boolean,
    isFavorite: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val playLabel = when {
            isResolving -> "Finding streams..."
            primaryEpisode != null && primaryEpisode.season != null && primaryEpisode.episodeNumber != null -> {
                val verb = if (hasResume) "Resume" else "Play"
                "$verb S${primaryEpisode.season} E${primaryEpisode.episodeNumber}"
            }
            hasResume -> "Resume"
            else -> "Play"
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(50.dp)
                .clip(CircleShape)
                .then(
                    if (liquid.enabled) {
                        Modifier.iosLiquidGlass(tokens = liquid, cornerRadius = 25.dp, elevated = true)
                    } else {
                        Modifier.background(Color.White.copy(alpha = if (isResolving) 0.7f else 0.96f))
                    }
                )
                .clickable(enabled = !isResolving, onClick = onPlay),
            contentAlignment = Alignment.Center
        ) {
            val playFg = if (liquid.enabled) Color.White else Color.Black
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isResolving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = playFg
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        tint = playFg,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Text(
                    text = playLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = playFg,
                    maxLines = 1
                )
            }
        }
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .then(
                    if (liquid.enabled) {
                        Modifier.iosLiquidGlass(tokens = liquid, cornerRadius = 25.dp, elevated = true)
                    } else {
                        Modifier
                            .background(colors.surface)
                            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                    }
                )
                .clickable(onClick = onToggleFavorite),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isFavorite) Icons.Outlined.Check else Icons.Outlined.Add,
                contentDescription = if (isFavorite) "Remove from Watchlist" else "Add to Watchlist",
                tint = if (isFavorite) Color(0xFF34D399) else Color.White
            )
        }
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .then(
                    if (liquid.enabled) {
                        Modifier.iosLiquidGlass(tokens = liquid, cornerRadius = 25.dp, elevated = true)
                    } else {
                        Modifier
                            .background(colors.surface)
                            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                    }
                )
                .clickable(onClick = onDownload),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Download,
                contentDescription = "High-Speed Download",
                tint = Color.White
            )
        }
    }
}

@Composable
private fun ModernHubEpisodeRow(
    episode: Episode,
    fallbackPoster: String?,
    headers: Map<String, String>,
    onClick: () -> Unit,
    onDownload: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val req = rememberKestrelImageRequest(episode.posterUrl ?: fallbackPoster, headers, 420, 236)
    val epPrefix = if (episode.episodeNumber != null) "${episode.episodeNumber}. " else ""

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .width(138.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceLow)
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (req != null) {
                AsyncImage(
                    model = req,
                    contentDescription = episode.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.60f))
                    .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = "Play",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "$epPrefix${episode.name}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!episode.description.isNullOrBlank()) {
                Text(
                    text = episode.description!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.62f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.10f))
                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                .clickable(onClick = onDownload),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Download,
                contentDescription = "Download Episode",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun CinematicHeroSection(
    details: MediaDetails,
    heroHeight: Dp,
    primaryEpisode: Episode?,
    hasResume: Boolean,
    isResolving: Boolean,
    isFavorite: Boolean,
    isWatched: Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onToggleWatched: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMore: () -> Unit,
    backdropColor: () -> Color,
    trailerActive: Boolean = true,
    trailerFinished: Boolean = false,
    onTrailerFinished: () -> Unit = {}
) {
    val colors = KestrelTheme.colors
    val trailerUrls = rememberHeroTrailerUrls(details)
    val backdropReq = rememberKestrelImageRequest(
        details.backdropUrl ?: details.posterUrl,
        details.posterHeaders,
        1080,
        1440
    )
    val logoReq = rememberKestrelImageRequest(
        details.logoUrl,
        details.posterHeaders,
        800,
        240
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
        ) {
            if (backdropReq != null) {
                AsyncImage(
                    model = backdropReq,
                    contentDescription = details.title,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                )
            }
            // Trailer preview (silent here: the classic layout has no audio toggle).
            TrailerVideoLayer(
                trailerUrls = trailerUrls,
                active = trailerActive,
                muted = true,
                modifier = Modifier.fillMaxSize(),
                finished = trailerFinished,
                keepAliveWhenInactive = true,
                onFinished = onTrailerFinished
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val bg = backdropColor()
                        drawRect(
                            Brush.verticalGradient(
                                0f to bg.copy(alpha = 0.40f),
                                0.35f to Color.Transparent,
                                0.68f to bg.copy(alpha = 0.67f),
                                0.92f to bg.copy(alpha = 0.92f),
                                1f to bg
                            )
                        )
                    }
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (logoReq != null) {
                    AsyncImage(
                        model = logoReq,
                        contentDescription = details.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .height(74.dp)
                    )
                } else {
                    Text(
                        text = details.title.uppercase(Locale.US),
                        style = TextStyle(
                            fontSize = 30.sp,
                            lineHeight = 34.sp,
                            fontWeight = FontWeight.Light,
                            letterSpacing = 4.sp
                        ),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (details.tags.isNotEmpty()) {
                    Text(
                        text = details.tags.take(3).joinToString("  •  "),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val playLabel = when {
                isResolving -> "Finding streams..."
                primaryEpisode != null && primaryEpisode.season != null && primaryEpisode.episodeNumber != null -> {
                    val verb = if (hasResume) "Resume" else "Play"
                    "$verb S${primaryEpisode.season} E${primaryEpisode.episodeNumber}"
                }
                hasResume -> "Resume"
                else -> "Play"
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (isResolving) 0.7f else 0.96f))
                    .clickable(enabled = !isResolving, onClick = onPlay),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isResolving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = colors.canvas
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            tint = colors.canvas,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Text(
                        text = playLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.canvas,
                        maxLines = 1
                    )
                }
            }

            if (details.episodes.isNotEmpty() || isWatched) {
                GlassCircleButton(
                    icon = Icons.Outlined.CheckCircleOutline,
                    contentDescription = "Mark Watched",
                    onClick = onToggleWatched,
                    tint = if (isWatched) colors.accentAmber else Color.White,
                    diameter = 50.dp
                )
            }

            GlassCircleButton(
                icon = Icons.Outlined.Download,
                contentDescription = "High-Speed Download",
                onClick = onDownload,
                tint = Color.White,
                diameter = 50.dp
            )

            GlassCircleButton(
                icon = if (isFavorite) Icons.Outlined.Check else Icons.Outlined.Add,
                contentDescription = if (isFavorite) "Remove from Library" else "Add to Library",
                onClick = onToggleFavorite,
                tint = if (isFavorite) colors.accentAmber else Color.White,
                diameter = 50.dp
            )

            GlassCircleButton(
                icon = Icons.Outlined.MoreVert,
                contentDescription = "More Actions",
                onClick = onMore,
                tint = Color.White,
                diameter = 50.dp
            )
        }
    }
}

@Composable
private fun MetadataStrip(details: MediaDetails) {
    val colors = KestrelTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        details.year?.let { year ->
            Text(
                text = year.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
        }
        details.durationMinutes?.takeIf { it > 0 }?.let { mins ->
            Text(
                text = formatRuntime(mins),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
        }
        details.contentRating?.let { cert ->
            CertificationBadge(label = cert)
        }
        details.rating?.let { score ->
            ImdbRatingBadge(rating = score)
        }
    }
}

@Composable
private fun CastAvatarCard(
    actor: ActorCredit,
    headers: Map<String, String>
) {
    val colors = KestrelTheme.colors
    val imageReq = rememberKestrelImageRequest(actor.imageUrl, headers, 200, 200)
    Column(
        modifier = Modifier.width(84.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .glassPanel(
                    cornerRadius = 38.dp,
                    tint = Color.White.copy(alpha = 0.08f),
                    rimAlpha = 0.35f
                ),
            contentAlignment = Alignment.Center
        ) {
            if (imageReq != null) {
                AsyncImage(
                    model = imageReq,
                    contentDescription = actor.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            } else {
                Text(
                    text = actor.name.take(2).uppercase(Locale.US),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.textSecondary
                )
            }
        }
        Text(
            text = actor.name,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (!actor.role.isNullOrBlank()) {
            Text(
                text = actor.role!!,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun TrailerCard(
    trailer: TrailerInfo,
    headers: Map<String, String>
) {
    val colors = KestrelTheme.colors
    val uriHandler = LocalUriHandler.current
    val req = rememberKestrelImageRequest(trailer.thumbnailUrl, headers, 480, 270)
    Column(
        modifier = Modifier
            .width(206.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable {
                runCatching { uriHandler.openUri(trailer.url) }
            },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .glassPanel(
                    cornerRadius = 14.dp,
                    tint = Color.White.copy(alpha = 0.06f),
                    rimAlpha = 0.35f
                ),
            contentAlignment = Alignment.Center
        ) {
            if (req != null) {
                AsyncImage(
                    model = req,
                    contentDescription = trailer.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.canvas.copy(alpha = 0.33f))
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .glassPanel(cornerRadius = 20.dp, tint = Color.Black.copy(alpha = 0.45f), rimAlpha = 0.65f),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = Color.White)
            }
        }
        Text(
            text = trailer.title,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SeasonPosterCard(
    seasonInfo: SeasonInfo,
    selected: Boolean,
    headers: Map<String, String>,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val req = rememberKestrelImageRequest(seasonInfo.posterUrl, headers, 320, 480)
    Column(
        modifier = Modifier
            .width(114.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (req != null) {
                AsyncImage(
                    model = req,
                    contentDescription = seasonInfo.name ?: "Season ${seasonInfo.season}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = "S${seasonInfo.season}",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textSecondary
                )
            }
        }
        Text(
            text = seasonInfo.name?.takeIf { it.isNotBlank() } ?: "Season ${seasonInfo.season}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LandscapeEpisodeCard(
    episode: Episode,
    fallbackPoster: String?,
    headers: Map<String, String>,
    onClick: () -> Unit,
    onDownload: () -> Unit = {}
) {
    val colors = KestrelTheme.colors
    val req = rememberKestrelImageRequest(episode.posterUrl ?: fallbackPoster, headers, 580, 326)
    val epTag = if (episode.season != null && episode.episodeNumber != null) {
        "S${episode.season} E${episode.episodeNumber}"
    } else {
        "E${episode.episodeNumber ?: 1}"
    }

    Box(
        modifier = Modifier
            .width(292.dp)
            .clip(RoundedCornerShape(18.dp))
            .glassPanel(
                cornerRadius = 18.dp,
                tint = Color.White.copy(alpha = 0.06f),
                rimAlpha = 0.38f
            )
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(158.dp)
                    .background(colors.surface)
            ) {
                if (req != null) {
                    AsyncImage(
                        model = req,
                        contentDescription = episode.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.55f to Color.Transparent,
                                1f to colors.canvas.copy(alpha = 0.80f)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.canvas.copy(alpha = 0.72f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = epTag,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.canvas.copy(alpha = 0.72f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                        .clickable(onClick = onDownload),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = "Download Episode",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = episode.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!episode.description.isNullOrBlank()) {
                    Text(
                        text = episode.description!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        episode.runtimeMinutes?.takeIf { it > 0 }?.let { mins ->
                            Text(
                                text = formatRuntime(mins),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary
                            )
                        }
                        episode.rating?.let { score ->
                            ImdbRatingBadge(rating = score)
                        }
                    }
                    episode.airDateEpochMs?.let { ms ->
                        Text(
                            text = formatAirDate(ms),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactEpisodeRow(
    episode: Episode,
    onClick: () -> Unit,
    onDownload: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    KestrelCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = "Play Episode",
                    tint = colors.accentAmber
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                val prefix = if (episode.season != null && episode.episodeNumber != null) {
                    "S${episode.season}E${episode.episodeNumber} • "
                } else ""
                Text(
                    text = "$prefix${episode.name}",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!episode.description.isNullOrBlank()) {
                    Text(
                        text = episode.description!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            episode.runtimeMinutes?.let { mins ->
                Text(
                    text = formatRuntime(mins),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                    .clickable(onClick = onDownload),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = "Download Episode",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
private fun ShowDetailsTable(
    details: MediaDetails,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val rows = buildList {
        details.showStatus?.takeIf { it.isNotBlank() }?.let { add("Status" to it) }
        details.year?.let { add("Release Info" to it.toString()) }
        details.contentRating?.let { add("Certification" to it) }
        details.durationMinutes?.takeIf { it > 0 }?.let { add("Runtime" to formatRuntime(it)) }
        add("Source" to details.providerName)
        if (details.tags.isNotEmpty()) {
            add("Genres" to details.tags.take(4).joinToString(", "))
        }
    }
    if (rows.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Show Details",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary
        )
        KestrelCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
        ) {
            rows.forEachIndexed { idx, (label, value) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textSecondary
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = colors.textPrimary,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 16.dp)
                    )
                }
                if (idx < rows.lastIndex) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.09f))
                }
            }
        }
    }
}

@Composable
private fun SourcePickerSheet(
    title: String,
    episode: Episode?,
    streams: List<StreamSource>,
    providers: List<ProviderServerProgress>,
    selectedProviderId: String?,
    isResolving: Boolean,
    completedCount: Int,
    totalCount: Int,
    linkError: String?,
    onSelectFilter: (String?) -> Unit,
    onRefresh: () -> Unit,
    onSelect: (StreamSource) -> Unit,
    onDownloadSource: (StreamSource) -> Unit = {}
) {
    val colors = KestrelTheme.colors
    val visibleStreams = remember(streams, selectedProviderId) {
        if (selectedProviderId == null) streams
        else streams.filter { it.providerId == selectedProviderId }
    }
    val filterProviders = remember(providers) {
        providers.filter { it.isFetching || it.streams.isNotEmpty() }
    }
    val subtitleText = buildString {
        if (episode != null) {
            if (episode.season != null && episode.episodeNumber != null) {
                append("S${episode.season}E${episode.episodeNumber} • ")
            }
            append(episode.name)
            append(" • ")
        }
        append("${streams.size} server(s)")
        if (totalCount > 0) {
            append(" • $completedCount/$totalCount checked")
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "sheet_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                GlassCircleButton(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = "Refresh servers",
                    onClick = onRefresh,
                    diameter = 38.dp
                )
            }
        }

        if (filterProviders.isNotEmpty()) {
            item(key = "provider_filters") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item(key = "filter_all") {
                        GlassChip(
                            text = "All (${streams.size})",
                            selected = selectedProviderId == null,
                            onClick = { onSelectFilter(null) }
                        )
                    }
                    items(filterProviders, key = { it.providerId }) { prov ->
                        val suffix = if (prov.isFetching) "…" else "${prov.streams.size}"
                        GlassChip(
                            text = "${prov.providerName} ($suffix)",
                            selected = selectedProviderId == prov.providerId,
                            onClick = { onSelectFilter(prov.providerId) }
                        )
                    }
                }
            }
        }

        if (isResolving) {
            item(key = "resolving_banner") {
                KestrelCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = colors.accentAmber
                        )
                        Text(
                            text = if (totalCount > 0) {
                                "Checking more extensions ($completedCount/$totalCount)..."
                            } else {
                                "Searching servers..."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }

        if (visibleStreams.isEmpty() && !isResolving) {
            item(key = "empty_streams") {
                KestrelCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = colors.statusError
                            )
                            Text(
                                text = linkError ?: "No playable streams found",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.statusError
                            )
                        }
                        KestrelPrimaryButton(
                            text = "Retry Server Search",
                            onClick = onRefresh
                        )
                    }
                }
            }
        }

        itemsIndexed(visibleStreams, key = { idx, source -> "stream_${source.id}_$idx" }) { _, source ->
            KestrelCard(
                onClick = { onSelect(source) },
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = source.extractorName,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = source.providerName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SourceBadge(
                            label = source.qualityLabel,
                            accent = colors.accentAmber,
                            container = colors.accentAmberDim
                        )
                        SourceBadge(label = source.format.name)
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(colors.accent.copy(alpha = 0.18f))
                                .border(1.dp, colors.accent.copy(alpha = 0.45f), CircleShape)
                                .clickable { onDownloadSource(source) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = "Download from this server",
                                tint = colors.accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        val fetchingProviders = providers.filter { it.isFetching }
        if (fetchingProviders.isNotEmpty() && visibleStreams.isNotEmpty()) {
            item(key = "fetching_footer") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    fetchingProviders.take(4).forEach { prov ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = prov.providerName,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Fetching...",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.accentTeal
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HighSpeedDownloadSheet(
    title: String,
    episode: Episode?,
    streams: List<StreamSource>,
    providers: List<ProviderServerProgress>,
    isResolving: Boolean,
    completedCount: Int,
    totalCount: Int,
    errorMessage: String?,
    onRefresh: () -> Unit,
    onStartDownload: (source: StreamSource, quality: String, language: String) -> Unit
) {
    val colors = KestrelTheme.colors
    var selectedQuality by remember { mutableStateOf<String?>(null) }
    var selectedLanguage by remember { mutableStateOf<String?>(null) }
    var selectedProviderId by remember { mutableStateOf<String?>(null) }

    val parsedStreams = remember(streams) {
        streams.map { src ->
            Triple(
                src,
                StreamMetadataParser.parseQuality(src),
                StreamMetadataParser.parseLanguage(src)
            )
        }
    }
    val availableQualities = remember(parsedStreams) {
        parsedStreams.map { it.second }.distinct().sortedByDescending { StreamMetadataParser.qualityRank(it) }
    }
    val availableLanguages = remember(parsedStreams) {
        parsedStreams.map { it.third }.distinct()
    }
    val activeProviders = remember(providers) {
        providers.filter { it.isFetching || it.streams.isNotEmpty() }
    }
    val filteredStreams = remember(parsedStreams, selectedQuality, selectedLanguage, selectedProviderId) {
        parsedStreams.filter { (src, q, lang) ->
            (selectedQuality == null || q.equals(selectedQuality, ignoreCase = true)) &&
                (selectedLanguage == null || lang.equals(selectedLanguage, ignoreCase = true)) &&
                (selectedProviderId == null || src.providerId == selectedProviderId)
        }
    }

    val episodeSubtitle = buildString {
        if (episode != null) {
            if (episode.season != null && episode.episodeNumber != null) {
                append("S${episode.season}E${episode.episodeNumber} • ")
            }
            append(episode.name)
            append(" • ")
        }
        append("Multi-Thread Turbo (30–50+ MB/s)")
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "dl_sheet_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Download • $title",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = episodeSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                GlassCircleButton(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = "Refresh download servers",
                    onClick = onRefresh,
                    diameter = 38.dp
                )
            }
        }

        // Quality Selector Row
        if (availableQualities.isNotEmpty()) {
            item(key = "dl_quality_row") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "1. Select Quality",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.textSecondary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item(key = "q_all") {
                            GlassChip(
                                text = "All Quality",
                                selected = selectedQuality == null,
                                onClick = { selectedQuality = null }
                            )
                        }
                        items(availableQualities, key = { "q_$it" }) { quality ->
                            GlassChip(
                                text = quality,
                                selected = selectedQuality == quality,
                                onClick = { selectedQuality = if (selectedQuality == quality) null else quality }
                            )
                        }
                    }
                }
            }
        }

        // Language / Audio Selector Row
        if (availableLanguages.isNotEmpty()) {
            item(key = "dl_language_row") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "2. Select Language / Audio",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.textSecondary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item(key = "l_all") {
                            GlassChip(
                                text = "All Languages",
                                selected = selectedLanguage == null,
                                onClick = { selectedLanguage = null }
                            )
                        }
                        items(availableLanguages, key = { "l_$it" }) { lang ->
                            GlassChip(
                                text = lang,
                                selected = selectedLanguage == lang,
                                onClick = { selectedLanguage = if (selectedLanguage == lang) null else lang }
                            )
                        }
                    }
                }
            }
        }

        // Server / Provider Filter Row
        if (activeProviders.isNotEmpty()) {
            item(key = "dl_provider_row") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "3. Choose Download Server",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.textSecondary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item(key = "p_all") {
                            GlassChip(
                                text = "All Servers (${streams.size})",
                                selected = selectedProviderId == null,
                                onClick = { selectedProviderId = null }
                            )
                        }
                        items(activeProviders, key = { "p_${it.providerId}" }) { prov ->
                            val suffix = if (prov.isFetching) "…" else "${prov.streams.size}"
                            GlassChip(
                                text = "${prov.providerName} ($suffix)",
                                selected = selectedProviderId == prov.providerId,
                                onClick = {
                                    selectedProviderId = if (selectedProviderId == prov.providerId) null else prov.providerId
                                }
                            )
                        }
                    }
                }
            }
        }

        if (isResolving) {
            item(key = "dl_resolving") {
                KestrelCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = colors.accent
                        )
                        Text(
                            text = if (totalCount > 0) {
                                "Finding high-speed servers ($completedCount/$totalCount checked)..."
                            } else {
                                "Finding high-speed download servers..."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }

        if (filteredStreams.isEmpty() && !isResolving) {
            item(key = "dl_empty") {
                KestrelCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = if (streams.isNotEmpty()) {
                                "No server matched the selected Quality/Language filter. Tap 'All' above to view all ${streams.size} servers."
                            } else {
                                errorMessage ?: "No downloadable servers found right now."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (streams.isNotEmpty()) colors.textSecondary else colors.statusError
                        )
                        if (streams.isEmpty()) {
                            KestrelPrimaryButton(
                                text = "Retry Server Search",
                                onClick = onRefresh
                            )
                        }
                    }
                }
            }
        }

        itemsIndexed(
            items = filteredStreams,
            key = { idx, triple -> "dl_srv_${triple.first.id}_$idx" }
        ) { _, (source, quality, language) ->
            KestrelCard(
                onClick = { onStartDownload(source, quality, language) },
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = source.extractorName.ifBlank { source.providerName },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SourceBadge(
                                label = quality,
                                accent = colors.accentAmber,
                                container = colors.accentAmberDim
                            )
                            SourceBadge(
                                label = language,
                                accent = colors.accent,
                                container = colors.accent.copy(alpha = 0.16f)
                            )
                            SourceBadge(label = source.format.name)
                        }
                        Text(
                            text = "Provider: ${source.providerName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.accent)
                            .clickable { onStartDownload(source, quality, language) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            tint = colors.onAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Download",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.onAccent
                        )
                    }
                }
            }
        }
    }
}

private fun buildSeasonList(details: MediaDetails): List<SeasonInfo> {
    val fromEpisodes = details.episodes
        .mapNotNull { it.season }
        .distinct()
        .sorted()
    if (fromEpisodes.isEmpty()) return emptyList()
    val infoByNum = details.seasons.associateBy { it.season }
    return fromEpisodes.map { seasonNum ->
        val existing = infoByNum[seasonNum]
        SeasonInfo(
            season = seasonNum,
            name = existing?.name ?: "Season $seasonNum",
            posterUrl = existing?.posterUrl
                ?: details.episodes.firstOrNull { it.season == seasonNum }?.posterUrl
                ?: details.posterUrl
        )
    }
}

private fun formatRuntime(mins: Int): String {
    val h = mins / 60
    val m = mins % 60
    return when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m}m"
    }
}

private fun formatAirDate(epochMs: Long): String = runCatching {
    val fmt = SimpleDateFormat("d MMMM yyyy", Locale.US)
    fmt.format(Date(epochMs))
}.getOrDefault("")
