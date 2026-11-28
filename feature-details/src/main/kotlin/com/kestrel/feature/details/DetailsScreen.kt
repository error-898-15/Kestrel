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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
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
import com.kestrel.core.designsystem.KestrelPrimaryButton
import com.kestrel.core.designsystem.KestrelBackdrop
import com.kestrel.core.designsystem.KestrelBackground
import com.kestrel.core.designsystem.KestrelCard
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.LocalGlassState
import com.kestrel.core.designsystem.MediaPosterCard
import com.kestrel.core.designsystem.SourceBadge
import com.kestrel.core.designsystem.glassPanel
import com.kestrel.core.designsystem.glassSource
import com.kestrel.core.designsystem.rememberGlassState
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.ActorCredit
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.ProviderServerProgress
import com.kestrel.domain.model.SeasonInfo
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.TrailerInfo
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

    var showMorePlot by remember { mutableStateOf(false) }
    var usePosterEpisodeCards by remember { mutableStateOf(true) }
    var showMoreSheet by remember { mutableStateOf(false) }

    LaunchedEffect(state.autoPlayEvent) {
        if (state.autoPlayEvent > 0) {
            onPlayStarted()
        }
    }

    KestrelBackground(
        modifier = modifier.fillMaxSize(),
        style = KestrelBackdrop.Dark
    ) {
        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    CircularProgressIndicator(
                        color = colors.accentAmber,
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
                val isWatched = (state.libraryEntry?.lastPositionMs ?: 0L) >= (details.durationMinutes?.let { it * 60_000L } ?: Long.MAX_VALUE)
                val seasons = details.seasons.ifEmpty {
                    details.episodes.map { it.season ?: 1 }.distinct().sorted().map { SeasonInfo(season = it, name = "Season $it") }
                }
                val visibleEpisodes = details.episodes.filter { (it.season ?: 1) == state.selectedSeason }
                val primaryEpisode = details.episodes.firstOrNull { it.id == state.libraryEntry?.lastEpisodeId }
                    ?: details.episodes.firstOrNull()

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .glassSource(glassState)
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 80.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        item(key = "hero") {
                            CinematicHeroSection(
                                details = details,
                                heroHeight = (LocalConfiguration.current.screenHeightDp * 0.58f).dp,
                                primaryEpisode = primaryEpisode,
                                hasResume = (state.libraryEntry?.lastPositionMs ?: 0L) > 0L,
                                isResolving = state.isResolvingLinks,
                                isFavorite = isFavorite,
                                isWatched = isWatched,
                                onPlay = { viewModel.resolveForPlay(primaryEpisode) },
                                onToggleWatched = viewModel::markWatched,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onMore = { showMoreSheet = true }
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
                                            TrailerCard(
                                                trailer = trailer,
                                                headers = details.posterHeaders
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (details.episodes.isNotEmpty()) {
                            item(key = "episodes_header") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Episodes",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.textPrimary
                                        )
                                        GlassChip(
                                            text = if (usePosterEpisodeCards) "Posters" else "List",
                                            selected = true,
                                            onClick = { usePosterEpisodeCards = !usePosterEpisodeCards }
                                        )
                                    }

                                    if (seasons.size > 1) {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            itemsIndexed(seasons, key = { idx, s -> "season_${s.season}_$idx" }) { _, seasonInfo ->
                                                GlassChip(
                                                    text = seasonInfo.name ?: "Season ${seasonInfo.season}",
                                                    selected = seasonInfo.season == state.selectedSeason,
                                                    onClick = { viewModel.selectSeason(seasonInfo.season) }
                                                )
                                            }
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
                                                onClick = { viewModel.resolveForPlay(ep) }
                                            )
                                        }
                                    }
                                }
                            } else {
                                itemsIndexed(visibleEpisodes, key = { idx, ep -> "ep_row_${ep.id}_$idx" }) { _, ep ->
                                    CompactEpisodeRow(
                                        episode = ep,
                                        onClick = { viewModel.resolveForPlay(ep) },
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
                                                sourceTag = rec.providerName,
                                                subtitle = rec.year?.toString(),
                                                posterHeaders = rec.posterHeaders,
                                                onClick = { onOpenMedia(rec) }
                                            )
                                        }
                                    }
                                }
                            }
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
                                        .background(Color(0xE0090B10))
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
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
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
                containerColor = Color(0xEB10141F)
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
                    }
                )
            }
        }

        if (state.isAskWhereToPlayOpen && state.details != null) {
            val d = state.details!!
            ModalBottomSheet(
                onDismissRequest = viewModel::dismissAskWhereToPlay,
                containerColor = Color(0xEB10141F)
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
                containerColor = Color(0xEB10141F)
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
                }
            }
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
    onToggleWatched: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMore: () -> Unit
) {
    val colors = KestrelTheme.colors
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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x66000000),
                            0.45f to Color(0x33090B10),
                            0.78f to Color(0xCC090B10),
                            1f to Color(0xFF090B10)
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (logoReq != null) {
                    AsyncImage(
                        model = logoReq,
                        contentDescription = details.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(84.dp)
                    )
                } else {
                    Text(
                        text = details.title,
                        style = TextStyle(
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp
                        ),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (primaryEpisode != null && details.type != MediaType.MOVIE) {
                        Text(
                            text = "S${primaryEpisode.season ?: 1} E${primaryEpisode.episodeNumber ?: 1}: ${primaryEpisode.name}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    KestrelPrimaryButton(
                        text = if (isResolving) "Searching…" else if (hasResume) "Resume" else "Play",
                        onClick = onPlay,
                        enabled = !isResolving,
                        modifier = Modifier.weight(1f)
                    )

                    GlassCircleButton(
                        icon = if (isFavorite) Icons.Outlined.Check else Icons.Outlined.Add,
                        contentDescription = "Favorite",
                        onClick = onToggleFavorite,
                        tint = if (isFavorite) colors.accentAmber else Color.White,
                        diameter = 48.dp
                    )

                    GlassCircleButton(
                        icon = Icons.Outlined.MoreVert,
                        contentDescription = "More Options",
                        onClick = onMore,
                        diameter = 48.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun MetadataStrip(details: MediaDetails) {
    val colors = KestrelTheme.colors
    val contentRating = details.contentRating
    val rating = details.rating
    val duration = details.durationMinutes
    val items = buildList {
        add(details.providerName)
        add(details.type.heroLabel())
        addAll(details.tags.take(2))
        details.year?.let { add(it.toString()) }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!contentRating.isNullOrBlank()) {
            CertificationBadge(label = contentRating)
        }
        if (rating != null && rating > 0.0) {
            ImdbRatingBadge(rating = rating)
        }
        if (duration != null && duration > 0) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surfaceHigh)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${details.durationMinutes}m",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary
                )
            }
        }
        Text(
            text = items.joinToString("  •  "),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CastAvatarCard(actor: ActorCredit, headers: Map<String, String>) {
    val colors = KestrelTheme.colors
    val req = rememberKestrelImageRequest(actor.imageUrl, headers, 160, 160)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.width(72.dp)
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(colors.surfaceHigh)
                .border(1.5.dp, colors.borderStrong, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (req != null) {
                AsyncImage(
                    model = req,
                    contentDescription = actor.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = actor.name.take(1).uppercase(),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary
                )
            }
        }
        Text(
            text = actor.name,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary,
            maxLines = 1,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TrailerCard(trailer: TrailerInfo, headers: Map<String, String>) {
    val colors = KestrelTheme.colors
    val uriHandler = LocalUriHandler.current
    val req = rememberKestrelImageRequest(trailer.thumbnailUrl, headers, 320, 180)

    Column(
        modifier = Modifier
            .width(220.dp)
            .clickable {
                runCatching { uriHandler.openUri(trailer.url) }
            },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceHigh),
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
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    tint = Color.White
                )
            }
        }
        Text(
            text = trailer.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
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
    val req = rememberKestrelImageRequest(seasonInfo.posterUrl, headers, 120, 180)

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.accentAmber.copy(alpha = 0.2f) else colors.surfaceHigh)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) colors.accentAmber else colors.borderSubtle,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = seasonInfo.name ?: "Season ${seasonInfo.season}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) colors.accentAmber else colors.textPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun LandscapeEpisodeCard(
    episode: Episode,
    fallbackPoster: String?,
    headers: Map<String, String>,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val req = rememberKestrelImageRequest(episode.posterUrl ?: fallbackPoster, headers, 320, 180)

    Column(
        modifier = Modifier
            .width(230.dp)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceHigh),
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
                    .align(Alignment.BottomStart)
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "E${episode.episodeNumber ?: 1}",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = episode.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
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
    }
}

@Composable
private fun CompactEpisodeRow(
    episode: Episode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    KestrelCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceHigh),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${episode.episodeNumber ?: 1}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.accentAmber
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = episode.name,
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.Outlined.PlayArrow,
                contentDescription = "Play",
                tint = colors.accentAmber
            )
        }
    }
}

@Composable
private fun ShowDetailsTable(details: MediaDetails, modifier: Modifier = Modifier) {
    val colors = KestrelTheme.colors
    KestrelCard(modifier = modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Information",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
            HorizontalDivider(color = colors.borderSubtle)
            if (!details.showStatus.isNullOrBlank()) {
                InfoRow(label = "Status", value = details.showStatus!!)
            }
            if (details.year != null) {
                InfoRow(label = "Release Year", value = details.year.toString())
            }
            if (!details.director.isNullOrBlank()) {
                InfoRow(label = "Director / Creator", value = details.director!!)
            }
            if (details.tags.isNotEmpty()) {
                InfoRow(label = "Genres", value = details.tags.joinToString(", "))
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        Text(text = value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = colors.textPrimary)
    }
}

private fun MediaType.heroLabel(): String = when (this) {
    MediaType.MOVIE -> "Movie"
    MediaType.TV_SERIES -> "Series"
    MediaType.ANIME -> "Anime"
    MediaType.LIVE -> "Live"
    MediaType.OVA -> "OVA"
    MediaType.CARTOON -> "Cartoon"
    MediaType.DOCUMENTARY -> "Documentary"
    MediaType.OTHER -> "Other"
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
    onSelect: (StreamSource) -> Unit
) {
    val colors = KestrelTheme.colors
    val visibleStreams = if (selectedProviderId == null) {
        streams
    } else {
        streams.filter { it.providerId == selectedProviderId }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (episode != null) {
                    Text(
                        text = "S${episode.season ?: 1} E${episode.episodeNumber ?: 1}: ${episode.name}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            GlassCircleButton(
                icon = Icons.Outlined.Refresh,
                contentDescription = "Refresh streams",
                onClick = onRefresh,
                diameter = 40.dp
            )
        }

        if (isResolving) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = colors.accentAmber
                )
                Text(
                    text = if (totalCount > 0) "Searching servers… $completedCount/$totalCount" else "Searching servers…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }
        }

        if (providers.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    ServerFilterChip(
                        label = "All (${streams.size})",
                        selected = selectedProviderId == null,
                        onClick = { onSelectFilter(null) }
                    )
                }
                items(providers, key = { it.providerId }) { p ->
                    val count = p.streams.size
                    ServerFilterChip(
                        label = if (p.isFetching) "${p.providerName} …" else "${p.providerName} ($count)",
                        selected = selectedProviderId == p.providerId,
                        onClick = { onSelectFilter(p.providerId) }
                    )
                }
            }
        }

        if (visibleStreams.isEmpty()) {
            if (!isResolving) {
                Text(
                    text = linkError ?: "No streams found yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (linkError != null) Color(0xFFFF6B6B) else colors.textSecondary
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(visibleStreams) { _, stream ->
                    KestrelCard(
                        onClick = { onSelect(stream) },
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = stream.extractorName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${stream.providerName}  •  ${stream.qualityLabel}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = "Play",
                                tint = colors.accentAmber
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = KestrelTheme.colors
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) colors.accentAmberDim else colors.surfaceHigh)
            .border(1.dp, if (selected) colors.accentAmber else colors.borderSubtle, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.accentAmber else colors.textSecondary,
            maxLines = 1
        )
    }
}
