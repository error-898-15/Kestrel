// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.AuthenticServerMetadataParser
import com.kestrel.core.designsystem.KestrelCinematicLoader
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.TvModalFocusScope
import com.kestrel.core.designsystem.tvBlockFocus
import com.kestrel.core.designsystem.rememberDynamicBackdropColor
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvFocusable
import kotlinx.coroutines.delay
import com.kestrel.domain.model.ActorCredit
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.SeasonInfo
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.TvEpisodeClickAction
import com.kestrel.domain.model.TvStreamBadgePosition
import com.kestrel.domain.model.TrailerInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class TvLowerTab(val label: String) {
    CAST("Creator and Cast"),
    MORE("More like this"),
    TRAILER("Trailer")
}

private val FocusGold = Color(0xFFFACC15)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvDetailsScreen(
    state: DetailsUiState,
    onBack: () -> Unit,
    onPlayStarted: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    viewModel: DetailsViewModel,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val uriHandler = LocalUriHandler.current
    val details = state.details
    val heroUrl = details?.backdropUrl ?: details?.posterUrl
    val dynamicColor by rememberDynamicBackdropColor(
        imageUrl = heroUrl,
        headers = details?.posterHeaders.orEmpty(),
        enabled = state.appCustomize.dynamicBackground
    )

    val safePosterScale = state.appCustomize.tvPosterScale.coerceIn(0.75f, 1.45f)
    val recWidth = (150f * safePosterScale).dp
    val recHeight = (220f * safePosterScale).dp
    // New TV customize options: episode thumbnail size + episode text size (default 130%)
    val episodeThumbScale = state.appCustomize.tvEpisodeScale.coerceIn(0.8f, 2.0f)
    val episodeTextScale = state.appCustomize.tvEpisodeTextScale.coerceIn(0.8f, 2.0f)

    val customize = state.appCustomize
    var antiSpoiler by remember(customize.tvBlurUnwatchedEpisodes) {
        mutableStateOf(customize.tvBlurUnwatchedEpisodes)
    }
    var sortDescending by remember { mutableStateOf(false) }
    var compactEpisodeList by remember(customize.verticalEpisodeList) {
        mutableStateOf(customize.verticalEpisodeList)
    }
    var showFullPlotDialog by remember { mutableStateOf(false) }
    var episodeMenuTarget by remember { mutableStateOf<Episode?>(null) }
    var autoTrailerDismissed by remember(details?.id) { mutableStateOf(false) }
    var activeLowerTab by remember(details?.id) { mutableStateOf(TvLowerTab.CAST) }
    // True while ANY overlay (synopsis / where-to-play / server drawer / episode menu) is on screen.
    val overlayOpen = showFullPlotDialog || episodeMenuTarget != null || state.isSourceSheetOpen || state.isAskWhereToPlayOpen

    val handleEpisodeClick: (Episode) -> Unit = { ep ->
        when (customize.tvEpisodeClickAction) {
            TvEpisodeClickAction.DIRECT_PLAY -> viewModel.resolveForPlay(ep)
            TvEpisodeClickAction.SERVER_LIST -> viewModel.resolveForPlay(ep, forceShowSheet = true)
            TvEpisodeClickAction.MENU -> episodeMenuTarget = ep
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyUp && ev.key == Key.Back) {
                    when {
                        episodeMenuTarget != null -> {
                            episodeMenuTarget = null
                            true
                        }
                        showFullPlotDialog -> {
                            showFullPlotDialog = false
                            true
                        }
                        state.isSourceSheetOpen -> {
                            viewModel.dismissSourcePicker()
                            true
                        }
                        state.isAskWhereToPlayOpen -> {
                            viewModel.dismissAskWhereToPlay()
                            true
                        }
                        else -> {
                            onBack()
                            true
                        }
                    }
                } else {
                    false
                }
            }
    ) {
        if (state.isLoading && details == null) {
            KestrelCinematicLoader(
                statusText = "Loading media details…",
                compact = false,
                modifier = Modifier.align(Alignment.Center)
            )
            return
        }

        if (details == null) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = state.errorMessage ?: "Unable to load media details",
                    color = colors.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedBackground = Color.White,
                            unfocusedBackground = colors.surface,
                            onClick = onBack
                        )
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text(text = "Go Back", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
            return
        }

        // Full-bleed Ambient Backdrop spanning behind the entire screen (Images 1, 4, 6, 10)
        val backdropReq = rememberKestrelImageRequest(heroUrl, details.posterHeaders, 1600, 900)
        if (backdropReq != null) {
            AsyncImage(
                model = backdropReq,
                contentDescription = details.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        // Horizontal cinematic readability scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.88f),
                            0.38f to Color.Black.copy(alpha = 0.56f),
                            0.72f to dynamicColor.copy(alpha = 0.16f),
                            1.0f to Color.Transparent
                        )
                    )
                )
        )
        // Vertical gradient fading smoothly into deep cinema black below the hero
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.25f),
                            0.36f to Color.Transparent,
                            0.72f to Color.Black.copy(alpha = 0.72f),
                            1.0f to Color.Black.copy(alpha = 0.96f)
                        )
                    )
                )
        )

        val seasons = remember(details.episodes, details.seasons) {
            if (details.seasons.isNotEmpty()) {
                details.seasons
            } else {
                details.episodes
                    .mapNotNull { it.season }
                    .distinct()
                    .sorted()
                    .map { SeasonInfo(season = it, name = "Season $it") }
            }
        }

        val seasonEpisodes = remember(details.episodes, state.selectedSeason, sortDescending) {
            val filtered = if (state.selectedSeason != null) {
                details.episodes.filter { it.season == state.selectedSeason }
            } else {
                details.episodes
            }
            if (sortDescending) filtered.reversed() else filtered
        }

        val primaryEpisode = remember(details.episodes, state.libraryEntry, state.selectedSeason) {
            val resumeEp = state.libraryEntry?.lastEpisodeId?.let { id ->
                details.episodes.firstOrNull { it.id == id }
            }
            resumeEp ?: seasonEpisodes.firstOrNull() ?: details.episodes.firstOrNull()
        }

        val isFav = state.libraryEntry?.isFavorite == true
        val isWatched = (state.libraryEntry?.lastPositionMs ?: 0L) > 0L

        LazyColumn(
            // Screen behind an overlay must not keep D-Pad focus (server list was unselectable).
            modifier = Modifier.fillMaxSize().tvBlockFocus(overlayOpen),
            contentPadding = PaddingValues(bottom = 52.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp)
        ) {
            // 1. TALL FULL-BLEED CINEMA HERO HEADER (Matches Image 1 & Image 10)
            item(key = "tv_hero_header") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 500.dp)
                        .padding(horizontal = 42.dp, vertical = 26.dp)
                ) {
                    // Top-Left Circular Back Button
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .size(44.dp)
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.08f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.24f),
                                focusedBackground = Color.White.copy(alpha = 0.28f),
                                unfocusedBackground = Color.Black.copy(alpha = 0.42f),
                                onClick = onBack
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Bottom-Left Metadata + Title/Logo + Ratings + Plot + Action Row
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(0.68f)
                            .padding(top = 86.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Provider Eyebrow (e.g. AnimePahe)
                        Text(
                            text = details.providerName,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF38BDF8)
                        )

                        // Show Logo or Big Display Title
                        val logoReq = rememberKestrelImageRequest(details.logoUrl, details.posterHeaders, 640, 260)
                        if (logoReq != null) {
                            AsyncImage(
                                model = logoReq,
                                contentDescription = details.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .widthIn(max = 380.dp)
                                    .heightIn(max = 115.dp)
                            )
                        } else {
                            Text(
                                text = details.title,
                                fontSize = 40.sp,
                                lineHeight = 44.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Metadata Line with Bordered Badges (2026 • TV Series • [TV-14] • 25m • Genres)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val typeLabel = when (details.type) {
                                MediaType.MOVIE -> "Movie"
                                MediaType.TV_SERIES -> "TV Series"
                                MediaType.ANIME -> "Anime"
                                else -> details.type.name.lowercase().replaceFirstChar { it.uppercase() }
                            }
                            details.year?.let {
                                TvMetaText("$it")
                                TvMetaDot()
                            }
                            TvMetaText(typeLabel)
                            details.contentRating?.takeIf { it.isNotBlank() }?.let { cert ->
                                TvOutlinedBadge(text = cert, borderColor = FocusGold, textColor = FocusGold)
                            }
                            details.showStatus?.takeIf { it.isNotBlank() }?.let { status ->
                                TvOutlinedBadge(text = status.uppercase(Locale.US))
                            }
                            details.durationMinutes?.let { mins ->
                                TvMetaDot()
                                val fmt = if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
                                TvMetaText(fmt)
                            }
                            if (details.tags.isNotEmpty()) {
                                TvMetaDot()
                                TvMetaText(details.tags.take(3).joinToString(", "))
                            }
                        }

                        // IMDb & TMDB Rating Badges Row (controlled by TV Layout -> Show Overall Ratings)
                        if (customize.tvShowOverallRatings) details.rating?.let { rating ->
                            val tmdbPercent = (rating * 10.0).toInt().coerceIn(0, 100)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFFF5C518))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "IMDb",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.Black
                                        )
                                    }
                                    Text(
                                        text = String.format(Locale.US, "%.1f", rating),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF01B4E4))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "TMDB",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.Black
                                        )
                                    }
                                    Text(
                                        text = "$tmdbPercent%",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        details.director?.takeIf { it.isNotBlank() }?.let { director ->
                            Text(
                                text = "Director: $director",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.88f)
                            )
                        }

                        // Synopsis + "More" button
                        details.plot?.takeIf { it.isNotBlank() }?.let { plot ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = plot,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = Color.White.copy(alpha = 0.86f),
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Box(
                                    modifier = Modifier
                                        .tvFocusable(
                                            shape = CircleShape,
                                            focusedScale = 1.05f,
                                            focusedBorderColor = Color.White,
                                            unfocusedBorderColor = Color.Transparent,
                                            focusedBackground = Color.White.copy(alpha = 0.22f),
                                            unfocusedBackground = Color.White.copy(alpha = 0.08f),
                                            onClick = { showFullPlotDialog = true }
                                        )
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "More",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White.copy(alpha = 0.85f)
                                    )
                                }
                            }
                        }

                        // Primary Action Row (Play Pill + Heart + Watched + Trailer)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            val playText = when {
                                primaryEpisode != null -> {
                                    val epNum = primaryEpisode.episodeNumber ?: 1
                                    if (primaryEpisode.season != null && seasons.size > 1) {
                                        "Play S${primaryEpisode.season} E$epNum"
                                    } else {
                                        "Play E$epNum"
                                    }
                                }
                                else -> "Play"
                            }
                            Row(
                                modifier = Modifier
                                    .tvFocusable(
                                        shape = CircleShape,
                                        focusedScale = 1.06f,
                                        focusedBorderColor = FocusGold,
                                        unfocusedBorderColor = Color.White,
                                        focusedBackground = Color.White,
                                        unfocusedBackground = Color.White,
                                        onClick = { viewModel.resolveForPlay(primaryEpisode) }
                                    )
                                    .padding(horizontal = 26.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PlayArrow,
                                    contentDescription = "Play",
                                    tint = Color.Black,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = playText,
                                    color = Color.Black,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                            }

                            // Favorite Heart Button
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .tvFocusable(
                                        shape = CircleShape,
                                        focusedScale = 1.08f,
                                        focusedBorderColor = Color.White,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                                        focusedBackground = if (isFav) colors.accent else Color.White.copy(alpha = 0.24f),
                                        unfocusedBackground = if (isFav) colors.accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.14f),
                                        onClick = viewModel::toggleFavorite
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = "Favorite",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            // Mark Watched Button
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .tvFocusable(
                                        shape = CircleShape,
                                        focusedScale = 1.08f,
                                        focusedBorderColor = Color.White,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                                        focusedBackground = if (isWatched) Color(0xFF16A34A) else Color.White.copy(alpha = 0.24f),
                                        unfocusedBackground = if (isWatched) Color(0xFF16A34A).copy(alpha = 0.75f) else Color.White.copy(alpha = 0.14f),
                                        onClick = viewModel::markWatched
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isWatched) Icons.Outlined.Check else Icons.Outlined.CheckCircleOutline,
                                    contentDescription = "Mark Watched",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            // Quick Trailer Button if available (controlled by TV Layout -> Show Trailer Button)
                            if (customize.tvShowTrailerButton) details.trailers.firstOrNull()?.let { trailer ->
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .tvFocusable(
                                            shape = CircleShape,
                                            focusedScale = 1.08f,
                                            focusedBorderColor = Color.White,
                                            unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                                            focusedBackground = Color.White.copy(alpha = 0.24f),
                                            unfocusedBackground = Color.White.copy(alpha = 0.14f),
                                            onClick = { runCatching { uriHandler.openUri(trailer.url) } }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Movie,
                                        contentDescription = "Watch Trailer",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. BIG EPISODES SECTION (Matches Image 6)
            if (details.episodes.isNotEmpty()) {
                item(key = "tv_episodes_header") {
                    Column(
                        modifier = Modifier.padding(horizontal = 42.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Episodes",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = "•  ${seasonEpisodes.size} Episodes",
                                    fontSize = 14.sp,
                                    color = Color.White.copy(alpha = 0.72f)
                                )
                            }

                            // Right Episode Toolbar: Mark Season Watched | Anti-spoiler | Sort | View Toggle
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TvEpisodeToolbarButton(
                                    label = "Mark Season Watched",
                                    active = isWatched,
                                    onClick = viewModel::markWatched
                                )
                                TvEpisodeToolbarButton(
                                    label = if (antiSpoiler) "Anti-spoiler: ON" else "Anti-spoiler",
                                    active = antiSpoiler,
                                    leadingIcon = Icons.Outlined.VisibilityOff,
                                    onClick = { antiSpoiler = !antiSpoiler }
                                )
                                TvEpisodeToolbarButton(
                                    label = "Sort",
                                    active = sortDescending,
                                    trailingIcon = if (sortDescending) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                                    onClick = { sortDescending = !sortDescending }
                                )
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .tvFocusable(
                                            shape = RoundedCornerShape(10.dp),
                                            focusedScale = 1.05f,
                                            focusedBorderColor = Color.White,
                                            unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                                            focusedBackground = Color.White.copy(alpha = 0.24f),
                                            unfocusedBackground = Color.Black.copy(alpha = 0.45f),
                                            onClick = { compactEpisodeList = !compactEpisodeList }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (compactEpisodeList) Icons.Outlined.GridView else Icons.AutoMirrored.Outlined.FormatListBulleted,
                                        contentDescription = "Toggle Episode Layout",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        if (seasons.size > 1) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(seasons, key = { it.season }) { seasonInfo ->
                                    val selected = state.selectedSeason == seasonInfo.season
                                    Box(
                                        modifier = Modifier
                                            .tvFocusable(
                                                shape = CircleShape,
                                                focusedScale = 1.05f,
                                                focusedBorderColor = Color.White,
                                                unfocusedBorderColor = if (selected) FocusGold else Color.White.copy(alpha = 0.18f),
                                                focusedBackground = if (selected) Color.White else Color.White.copy(alpha = 0.20f),
                                                unfocusedBackground = if (selected) Color.White else Color.Black.copy(alpha = 0.45f),
                                                onClick = { viewModel.selectSeason(seasonInfo.season) }
                                            )
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = seasonInfo.name ?: "Season ${seasonInfo.season}",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) Color.Black else Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!compactEpisodeList) {
                    item(key = "tv_episodes_big_bar") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 42.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            itemsIndexed(seasonEpisodes, key = { idx, ep -> "${ep.id}_$idx" }) { idx, ep ->
                                TvBigEpisodeCard(
                                    episode = ep,
                                    fallbackIndex = idx + 1,
                                    fallbackPoster = details.backdropUrl ?: details.posterUrl,
                                    headers = details.posterHeaders,
                                    antiSpoiler = antiSpoiler,
                                    showEpisodeRatings = customize.tvShowEpisodeRatings,
                                    showFullReleaseDate = customize.tvShowFullReleaseDate,
                                    thumbScale = episodeThumbScale,
                                    textScale = episodeTextScale,
                                    onClick = { handleEpisodeClick(ep) }
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(seasonEpisodes, key = { idx, ep -> "compact_${ep.id}_$idx" }) { idx, ep ->
                        TvCompactEpisodeRow(
                            episode = ep,
                            fallbackIndex = idx + 1,
                            fallbackPoster = details.backdropUrl ?: details.posterUrl,
                            headers = details.posterHeaders,
                            antiSpoiler = antiSpoiler,
                            showEpisodeRatings = customize.tvShowEpisodeRatings,
                            thumbScale = episodeThumbScale,
                            textScale = episodeTextScale,
                            onClick = { handleEpisodeClick(ep) },
                            modifier = Modifier.padding(horizontal = 42.dp)
                        )
                    }
                }
            }

            // 3. CREATOR AND CAST | MORE LIKE THIS | TRAILER (Matches Image 4)
            item(key = "tv_lower_tabs") {
                Row(
                    modifier = Modifier.padding(horizontal = 42.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvLowerTab.entries.forEachIndexed { idx, tab ->
                        val selected = activeLowerTab == tab
                        Box(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = RoundedCornerShape(10.dp),
                                    focusedScale = 1.05f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedBackground = Color.White.copy(alpha = 0.22f),
                                    unfocusedBackground = if (selected) Color.White.copy(alpha = 0.12f) else Color.Transparent,
                                    onClick = { activeLowerTab = tab }
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = tab.label,
                                fontSize = 16.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.White else Color.White.copy(alpha = 0.62f)
                            )
                        }
                        if (idx != TvLowerTab.entries.lastIndex) {
                            Text(
                                text = "|",
                                fontSize = 16.sp,
                                color = Color.White.copy(alpha = 0.30f)
                            )
                        }
                    }
                }
            }

            when (activeLowerTab) {
                TvLowerTab.CAST -> {
                    item(key = "tv_cast_content") {
                        val credits = remember(details.director, details.actors) {
                            buildList {
                                val dir = details.director?.trim()
                                if (!dir.isNullOrBlank() && details.actors.none { it.name.equals(dir, ignoreCase = true) }) {
                                    add(ActorCredit(name = dir, role = "Director", imageUrl = null))
                                }
                                addAll(details.actors)
                            }
                        }
                        if (credits.isEmpty()) {
                            Text(
                                text = "No cast information available.",
                                color = Color.White.copy(alpha = 0.62f),
                                fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 42.dp)
                            )
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 42.dp),
                                horizontalArrangement = Arrangement.spacedBy(20.dp)
                            ) {
                                itemsIndexed(credits, key = { idx, a -> "${a.name}_$idx" }) { _, actor ->
                                    val avatarReq = rememberKestrelImageRequest(actor.imageUrl, details.posterHeaders, 240, 240)
                                    Column(
                                        modifier = Modifier
                                            .width(114.dp)
                                            .tvFocusable(
                                                shape = RoundedCornerShape(14.dp),
                                                focusedScale = 1.05f,
                                                focusedBorderColor = Color.White,
                                                unfocusedBorderColor = Color.Transparent,
                                                onClick = {}
                                            )
                                            .padding(6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(92.dp)
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.14f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (avatarReq != null) {
                                                AsyncImage(
                                                    model = avatarReq,
                                                    contentDescription = actor.name,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Text(
                                                    text = actor.name.take(1).uppercase(),
                                                    fontSize = 26.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                        Text(
                                            text = actor.name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        actor.role?.let { role ->
                                            Text(
                                                text = role,
                                                fontSize = 11.sp,
                                                color = Color.White.copy(alpha = 0.68f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                TvLowerTab.MORE -> {
                    item(key = "tv_more_content") {
                        if (details.recommendations.isEmpty()) {
                            Text(
                                text = "No similar titles available.",
                                color = Color.White.copy(alpha = 0.62f),
                                fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 42.dp)
                            )
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 42.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                itemsIndexed(details.recommendations, key = { idx, m -> "${m.id}_$idx" }) { _, rec ->
                                    val req = rememberKestrelImageRequest(rec.posterUrl, rec.posterHeaders, 320, 460)
                                    Column(
                                        modifier = Modifier.width(recWidth),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(recHeight)
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(14.dp),
                                                    focusedScale = 1.05f,
                                                    focusedBorderColor = Color.White,
                                                    unfocusedBorderColor = Color.White.copy(alpha = 0.12f),
                                                    onClick = { onOpenMedia(rec) }
                                                )
                                        ) {
                                            if (req != null) {
                                                AsyncImage(
                                                    model = req,
                                                    contentDescription = rec.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }
                                        Text(
                                            text = rec.title,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        rec.year?.let { y ->
                                            Text(
                                                text = y.toString(),
                                                fontSize = 11.sp,
                                                color = Color.White.copy(alpha = 0.65f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                TvLowerTab.TRAILER -> {
                    item(key = "tv_trailer_content") {
                        if (details.trailers.isEmpty()) {
                            Text(
                                text = "No trailers available.",
                                color = Color.White.copy(alpha = 0.62f),
                                fontSize = 14.sp,
                                modifier = Modifier.padding(horizontal = 42.dp)
                            )
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 42.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                itemsIndexed(details.trailers, key = { idx, t -> "${t.url}_$idx" }) { _, trailer ->
                                    TvTrailerCard(
                                        trailer = trailer,
                                        fallbackThumb = details.backdropUrl ?: details.posterUrl,
                                        headers = details.posterHeaders,
                                        onClick = { runCatching { uriHandler.openUri(trailer.url) } }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. SHOW DETAILS FOOTER STRIP (Matches Image 6 bottom)
            item(key = "tv_show_details") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 42.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Show Details",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(36.dp)
                    ) {
                        TvDetailStat("Status", details.showStatus ?: "Released")
                        details.year?.let { TvDetailStat("Year", it.toString()) }
                        details.durationMinutes?.let { TvDetailStat("Runtime", "${it}m") }
                        details.rating?.let { TvDetailStat("Rating", String.format(Locale.US, "%.1f / 10", it)) }
                        details.director?.takeIf { it.isNotBlank() }?.let { TvDetailStat("Director", it) }
                        if (details.tags.isNotEmpty()) {
                            TvDetailStat("Genres", details.tags.take(3).joinToString(", "))
                        }
                    }
                }
            }
        }

        // Full Synopsis Modal Dialog
        if (showFullPlotDialog && !details.plot.isNullOrBlank()) {
            val closePlotFocus = remember { FocusRequester() }
            var closeFocused by remember { mutableStateOf(false) }
            TvModalFocusScope(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f)),
                initialFocus = closePlotFocus,
                contentAlignment = Alignment.Center,
                onDismissRequest = { showFullPlotDialog = false }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.56f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF14161D))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                        .padding(28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = details.title,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Column(
                        modifier = Modifier
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = details.plot!!,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.End)
                            .onFocusChanged { closeFocused = it.isFocused || it.hasFocus }
                            .tvFocusable(
                                shape = CircleShape,
                                focusedBorderColor = FocusGold,
                                focusedBackground = Color.White,
                                unfocusedBackground = Color.White.copy(alpha = 0.16f),
                                focusRequester = closePlotFocus,
                                onClick = { showFullPlotDialog = false }
                            )
                            .padding(horizontal = 22.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "Close",
                            color = if (closeFocused) Color.Black else Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        // TV "Ask Where To Play" Dialog (when AskWhereToPlay is enabled in Settings)
        if (state.isAskWhereToPlayOpen) {
            val allServersFocus = remember { FocusRequester() }
            var originFocused by remember { mutableStateOf(false) }
            TvModalFocusScope(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f)),
                initialFocus = allServersFocus,
                contentAlignment = Alignment.Center,
                onDismissRequest = viewModel::dismissAskWhereToPlay
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.46f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF14161D))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                        .padding(26.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Where to search streams?",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Choose whether to query all enabled providers or only ${details.providerName}.",
                        fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .tvFocusable(
                                    shape = RoundedCornerShape(14.dp),
                                    focusedScale = 1.04f,
                                    focusedBorderColor = FocusGold,
                                    focusedBackground = Color.White,
                                    unfocusedBackground = colors.accent,
                                    focusRequester = allServersFocus,
                                    onClick = { viewModel.confirmAskWhereToPlay(onlyOriginProvider = false) }
                                )
                                .padding(vertical = 13.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("All Servers", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .onFocusChanged { originFocused = it.isFocused || it.hasFocus }
                                .tvFocusable(
                                    shape = RoundedCornerShape(14.dp),
                                    focusedScale = 1.04f,
                                    focusedBorderColor = FocusGold,
                                    focusedBackground = Color.White,
                                    unfocusedBackground = Color.White.copy(alpha = 0.14f),
                                    onClick = { viewModel.confirmAskWhereToPlay(onlyOriginProvider = true) }
                                )
                                .padding(vertical = 13.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Origin Only",
                                color = if (originFocused) Color.Black else Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.End)
                            .tvFocusable(
                                shape = CircleShape,
                                focusedBorderColor = Color.White,
                                focusedBackground = Color.White.copy(alpha = 0.22f),
                                unfocusedBackground = Color.Transparent,
                                onClick = viewModel::dismissAskWhereToPlay
                            )
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text("Cancel", color = Color.White.copy(alpha = 0.78f), fontSize = 13.sp)
                    }
                }
            }
        }

        // Auto-Play Trailer countdown chip (controlled by TV Layout -> Detail Page -> Auto-Play Trailers)
        val autoTrailer = details?.trailers?.firstOrNull()
        if (customize.tvAutoPlayTrailers && autoTrailer != null && !autoTrailerDismissed && !overlayOpen) {
            var remainingSec by remember(details.id, customize.tvTrailerDelaySec) {
                mutableStateOf(customize.tvTrailerDelaySec.coerceIn(3, 20))
            }
            LaunchedEffect(details.id, customize.tvTrailerDelaySec, autoTrailerDismissed) {
                while (remainingSec > 0 && !autoTrailerDismissed) {
                    delay(1000L)
                    remainingSec -= 1
                }
                if (!autoTrailerDismissed && remainingSec <= 0) {
                    autoTrailerDismissed = true
                    runCatching { uriHandler.openUri(autoTrailer.url) }
                }
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 24.dp, end = 32.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xE611141E))
                    .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Playing trailer in ${remainingSec}s",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = RoundedCornerShape(8.dp),
                            focusedBorderColor = Color.White,
                            focusedBackground = Color.White.copy(alpha = 0.24f),
                            unfocusedBackground = Color.White.copy(alpha = 0.10f),
                            onClick = { autoTrailerDismissed = true }
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("Cancel", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }

        // Episode Action Menu Modal (when TV Layout -> Detail Page -> Episode Click Action == MENU)
        episodeMenuTarget?.let { targetEp ->
            val playNowFocus = remember { FocusRequester() }
            TvModalFocusScope(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center,
                initialFocus = playNowFocus,
                onDismissRequest = { episodeMenuTarget = null }
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 380.dp, max = 460.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xF511141D))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(20.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "S${targetEp.season ?: 1} • E${targetEp.episodeNumber ?: 1} — ${targetEp.name}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    listOf(
                        Triple("Play Directly", "Auto-pick fastest available stream", true) to {
                            episodeMenuTarget = null
                            viewModel.resolveForPlay(targetEp, forceShowSheet = false)
                        },
                        Triple("Choose Server / Stream", "Open full stream source drawer", false) to {
                            episodeMenuTarget = null
                            viewModel.resolveForPlay(targetEp, forceShowSheet = true)
                        },
                        Triple(
                            if (antiSpoiler) "Disable Anti-Spoiler" else "Enable Anti-Spoiler",
                            "Toggle episode thumbnail & synopsis hiding",
                            false
                        ) to {
                            antiSpoiler = !antiSpoiler
                            episodeMenuTarget = null
                        },
                        Triple("Close", "Return to episode list", false) to {
                            episodeMenuTarget = null
                        }
                    ).forEach { (meta, action) ->
                        var rowFocused by remember { mutableStateOf(false) }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { rowFocused = it.isFocused }
                                .tvFocusable(
                                    shape = RoundedCornerShape(12.dp),
                                    focusedScale = 1.02f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.12f),
                                    focusedBackground = Color.White,
                                    unfocusedBackground = Color.White.copy(alpha = 0.06f),
                                    focusRequester = if (meta.third) playNowFocus else null,
                                    onClick = action
                                )
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = meta.first,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (rowFocused) Color.Black else Color.White
                            )
                            Text(
                                text = meta.second,
                                fontSize = 11.sp,
                                color = if (rowFocused) Color.Black.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.65f)
                            )
                        }
                    }
                }
            }
        }

        // Right-Side Glass Stream Source Drawer (Calls onPlayStarted after startPlayback!)
        if (state.isSourceSheetOpen) {
            TvStreamSourceDrawer(
                state = state,
                onSelectFilter = viewModel::selectServerFilter,
                onToggleCrossProvider = viewModel::setSearchAcrossProviders,
                onSelectStream = { stream ->
                    viewModel.startPlayback(stream)
                    onPlayStarted()
                },
                onRefresh = viewModel::refreshStreams,
                onDismiss = viewModel::dismissSourcePicker
            )
        }
    }
}

@Composable
private fun TvMetaText(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = Color.White.copy(alpha = 0.88f)
    )
}

@Composable
private fun TvMetaDot() {
    Text(
        text = "•",
        fontSize = 13.sp,
        color = Color.White.copy(alpha = 0.55f)
    )
}

@Composable
private fun TvOutlinedBadge(
    text: String,
    borderColor: Color = Color.White.copy(alpha = 0.45f),
    textColor: Color = Color.White
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Color.Black.copy(alpha = 0.42f))
            .border(1.dp, borderColor, RoundedCornerShape(5.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
    }
}

@Composable
private fun TvEpisodeToolbarButton(
    label: String,
    active: Boolean,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    trailingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .tvFocusable(
                shape = RoundedCornerShape(10.dp),
                focusedScale = 1.04f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = if (active) FocusGold else Color.White.copy(alpha = 0.20f),
                focusedBackground = Color.White,
                unfocusedBackground = if (active) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.48f),
                onClick = onClick
            )
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (focused) Color.Black else Color.White,
                modifier = Modifier.size(15.dp)
            )
        }
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (focused) Color.Black else Color.White
        )
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = if (focused) Color.Black else Color.White,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun TvBigEpisodeCard(
    episode: Episode,
    fallbackIndex: Int,
    fallbackPoster: String?,
    headers: Map<String, String>,
    antiSpoiler: Boolean,
    showEpisodeRatings: Boolean = true,
    showFullReleaseDate: Boolean = false,
    thumbScale: Float = 1.3f,
    textScale: Float = 1.3f,
    onClick: () -> Unit
) {
    val req = rememberKestrelImageRequest(episode.posterUrl ?: fallbackPoster, headers, (680 * thumbScale).toInt().coerceAtMost(1400), (390 * thumbScale).toInt().coerceAtMost(800))
    val seasonNum = episode.season ?: 1
    val epNum = episode.episodeNumber ?: fallbackIndex
    val formattedDate = remember(episode.airDateEpochMs, showFullReleaseDate) {
        episode.airDateEpochMs?.let { ms ->
            val pattern = if (showFullReleaseDate) "MMM dd, yyyy" else "yyyy-MM-dd"
            runCatching { SimpleDateFormat(pattern, Locale.US).format(Date(ms)) }.getOrNull()
        }
    }

    Box(
        modifier = Modifier
            .width((348f * thumbScale).dp)
            .height((196f * thumbScale).dp)
            .tvFocusable(
                shape = RoundedCornerShape(16.dp),
                focusedScale = 1.04f,
                focusedBorderColor = FocusGold,
                unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                focusedBorderWidth = 2.5.dp,
                onClick = onClick
            )
    ) {
        if (req != null && !antiSpoiler) {
            AsyncImage(
                model = req,
                contentDescription = episode.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF1A1D26))
            )
        }

        // Cinema Gradient Scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.18f),
                            0.38f to Color.Black.copy(alpha = 0.45f),
                            1.0f to Color.Black.copy(alpha = 0.92f)
                        )
                    )
                )
        )

        // Top-Left Rating Badge (controlled by TV Layout -> Detail Page -> Show Episode Ratings)
        if (showEpisodeRatings) episode.rating?.let { r ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xCC1E293B))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "TMDB ${String.format(Locale.US, "%.1f", r)}",
                    fontSize = (11f * textScale).sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF38BDF8)
                )
            }
        }

        // Bottom Info Stack
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "S$seasonNum • EPISODE $epNum",
                fontSize = (11f * textScale).sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = Color.White.copy(alpha = 0.80f)
            )
            Text(
                text = episode.name,
                fontSize = (16f * textScale).sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val desc = if (antiSpoiler) {
                "Description hidden (Anti-spoiler enabled)"
            } else {
                episode.description.orEmpty()
            }
            if (desc.isNotBlank()) {
                Text(
                    text = desc,
                    fontSize = (12f * textScale).sp,
                    lineHeight = (16f * textScale).sp,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = episode.runtimeMinutes?.let { "${it}m" } ?: "",
                    fontSize = (11f * textScale).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.75f)
                )
                if (!formattedDate.isNullOrBlank()) {
                    Text(
                        text = formattedDate,
                        fontSize = (11f * textScale).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                }
            }
        }
    }
}

@Composable
private fun TvCompactEpisodeRow(
    episode: Episode,
    fallbackIndex: Int,
    fallbackPoster: String?,
    headers: Map<String, String>,
    antiSpoiler: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showEpisodeRatings: Boolean = true,
    thumbScale: Float = 1.3f,
    textScale: Float = 1.3f
) {
    val req = rememberKestrelImageRequest(episode.posterUrl ?: fallbackPoster, headers, (320 * thumbScale).toInt().coerceAtMost(900), (180 * thumbScale).toInt().coerceAtMost(520))
    Row(
        modifier = modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(14.dp),
                focusedScale = 1.02f,
                focusedBorderColor = FocusGold,
                unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                focusedBackground = Color.White.copy(alpha = 0.18f),
                unfocusedBackground = Color.Black.copy(alpha = 0.50f),
                onClick = onClick
            )
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width((150f * thumbScale).dp)
                .height((86f * thumbScale).dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF1A1D26))
        ) {
            if (req != null && !antiSpoiler) {
                AsyncImage(
                    model = req,
                    contentDescription = episode.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val ratingSuffix = if (showEpisodeRatings && episode.rating != null && episode.rating!! > 0.0) {
                "  ★ ${String.format(Locale.US, "%.1f", episode.rating)}"
            } else {
                ""
            }
            Text(
                text = "S${episode.season ?: 1} • E${episode.episodeNumber ?: fallbackIndex} — ${episode.name}$ratingSuffix",
                fontSize = (15f * textScale).sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!antiSpoiler && !episode.description.isNullOrBlank()) {
                Text(
                    text = episode.description!!,
                    fontSize = (12f * textScale).sp,
                    color = Color.White.copy(alpha = 0.75f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        episode.runtimeMinutes?.let {
            Text(
                text = "${it}m",
                fontSize = (12f * textScale).sp,
                color = Color.White.copy(alpha = 0.75f)
            )
        }
    }
}

@Composable
private fun TvTrailerCard(
    trailer: TrailerInfo,
    fallbackThumb: String?,
    headers: Map<String, String>,
    onClick: () -> Unit
) {
    val req = rememberKestrelImageRequest(trailer.thumbnailUrl ?: fallbackThumb, headers, 600, 340)
    Column(
        modifier = Modifier.width(296.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(166.dp)
                .tvFocusable(
                    shape = RoundedCornerShape(14.dp),
                    focusedScale = 1.04f,
                    focusedBorderColor = FocusGold,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                    onClick = onClick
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
                    .background(Color.Black.copy(alpha = 0.35f))
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = "Play Trailer",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        Text(
            text = trailer.title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TvDetailStat(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.56f)
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TvStreamSourceDrawer(
    state: DetailsUiState,
    onSelectFilter: (String?) -> Unit,
    onToggleCrossProvider: (Boolean) -> Unit,
    onSelectStream: (StreamSource) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val allStreams = state.resolvedLinks?.streams.orEmpty()
    val resolutionOptions = remember { listOf("Any", "2160p", "1080p", "720p", "540p", "480p") }
    var selectedResolution by remember { mutableStateOf("Any") }
    var selectedStreamKey by remember { mutableStateOf<String?>(null) }

    val enrichedStreams = remember(allStreams, state.resolvingEpisode) {
        allStreams.mapIndexed { idx, stream ->
            Triple("${stream.providerId}_${stream.id}_$idx", stream, AuthenticServerMetadataParser.parse(stream, state.resolvingEpisode))
        }
    }

    val filteredStreams = remember(enrichedStreams, state.selectedServerFilterProviderId, selectedResolution) {
        var list = enrichedStreams
        val pid = state.selectedServerFilterProviderId
        if (pid != null) {
            list = list.filter { it.second.providerId == pid }
        }
        if (selectedResolution != "Any") {
            list = list.filter { (_, _, meta) ->
                meta.normalizedResolutionKey.equals(selectedResolution, ignoreCase = true) ||
                    (meta.resolutionBadge?.contains(selectedResolution.removeSuffix("p"), ignoreCase = true) == true)
            }
        }
        list
    }

    val providerTabs = remember(allStreams) {
        allStreams.distinctBy { it.providerId }.map { it.providerId to it.providerName }
    }
    val closeFocus = remember { FocusRequester() }
    val firstStreamFocus = remember { FocusRequester() }
    var didAutoFocusFirstStream by remember { mutableStateOf(false) }

    LaunchedEffect(filteredStreams.isNotEmpty()) {
        if (filteredStreams.isNotEmpty() && !didAutoFocusFirstStream) {
            didAutoFocusFirstStream = true
            delay(100)
            runCatching { firstStreamFocus.requestFocus() }
        }
    }

    val headerTitle = remember(state.resolvingEpisode, state.details) {
        val ep = state.resolvingEpisode
        when {
            ep?.episodeNumber != null -> "Episode ${ep.episodeNumber}"
            ep?.name?.isNotBlank() == true -> ep.name
            else -> state.details?.title ?: "Select Video Server"
        }
    }
    val headerSubtitle = remember(state.resolvingEpisode, state.details) {
        val ep = state.resolvingEpisode
        when {
            ep?.name?.isNotBlank() == true && ep.episodeNumber != null -> ep.name
            ep != null -> state.details?.title ?: "Available video servers"
            else -> "Select server or release"
        }
    }

    val selectedEntry = remember(filteredStreams, selectedStreamKey) {
        filteredStreams.firstOrNull { it.first == selectedStreamKey }
    }

    TvModalFocusScope(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f)),
        contentAlignment = Alignment.CenterEnd,
        initialFocus = if (filteredStreams.isNotEmpty()) firstStreamFocus else closeFocus,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.56f)
                .background(Color(0xF5111214))
                .border(1.dp, Color(0xFF282A33))
                .padding(horizontal = 24.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Header + Utility Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = headerTitle,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFF3F4F6),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = headerSubtitle,
                        fontSize = 13.sp,
                        color = Color(0xFF9CA3AF),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .tvFocusable(
                                shape = RoundedCornerShape(10.dp),
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (state.searchAcrossProviders) Color(0xFF5B5CE2) else Color(0xFF282A33),
                                focusedBackground = Color(0xFF252734),
                                unfocusedBackground = if (state.searchAcrossProviders) Color(0x385B5CE2) else Color(0xFF18191D),
                                onClick = { onToggleCrossProvider(!state.searchAcrossProviders) }
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (state.searchAcrossProviders) "All Providers On" else "Origin Only",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .tvFocusable(
                                shape = RoundedCornerShape(10.dp),
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = Color(0xFF282A33),
                                focusedBackground = Color(0xFF252734),
                                unfocusedBackground = Color(0xFF18191D),
                                onClick = onRefresh
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh servers",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // PROVIDER Filter Row
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "tv_filter_all") {
                    val selected = state.selectedServerFilterProviderId == null
                    Box(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.04f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (selected) Color(0xFF5B5CE2) else Color(0xFF282A33),
                                focusedBackground = Color.White,
                                unfocusedBackground = if (selected) Color(0xFF5B5CE2) else Color(0xFF18191D),
                                onClick = { onSelectFilter(null) }
                            )
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "All (${allStreams.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) Color.White else Color(0xFFD1D5DB)
                        )
                    }
                }
                items(providerTabs, key = { it.first }) { (pid, pname) ->
                    val selected = state.selectedServerFilterProviderId == pid
                    val count = allStreams.count { it.providerId == pid }
                    Box(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.04f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (selected) Color(0xFF5B5CE2) else Color(0xFF282A33),
                                focusedBackground = Color.White,
                                unfocusedBackground = if (selected) Color(0xFF5B5CE2) else Color(0xFF18191D),
                                onClick = { onSelectFilter(pid) }
                            )
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "$pname ($count)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) Color.White else Color(0xFFD1D5DB)
                        )
                    }
                }
            }

            // RESOLUTION Filter Row
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(resolutionOptions, key = { "res_$it" }) { res ->
                    val selected = selectedResolution == res
                    Box(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.04f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (selected) Color(0xFF5B5CE2) else Color(0xFF282A33),
                                focusedBackground = Color.White,
                                unfocusedBackground = if (selected) Color(0xFF5B5CE2) else Color(0xFF1A1C23),
                                onClick = { selectedResolution = res }
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = res,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) Color.White else Color(0xFF9CA3AF)
                        )
                    }
                }
            }

            if (state.isResolvingLinks && filteredStreams.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    KestrelCinematicLoader(
                        statusText = if (state.totalServerCount > 0) {
                            "Checking providers (${state.completedServerCount}/${state.totalServerCount})..."
                        } else {
                            "Searching video servers..."
                        },
                        subtitle = headerSubtitle,
                        compact = false
                    )
                }
            } else if (!state.isResolvingLinks && filteredStreams.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (allStreams.isNotEmpty()) {
                            "No servers match the selected filter."
                        } else {
                            state.linkError ?: "No streams found for this title."
                        },
                        color = Color(0xFF9CA3AF),
                        fontSize = 14.sp
                    )
                }
            } else {
                if (state.isResolvingLinks) {
                    KestrelCinematicLoader(
                        statusText = if (state.totalServerCount > 0) {
                            "Checking remaining providers (${state.completedServerCount}/${state.totalServerCount})..."
                        } else {
                            "Resolving more streams..."
                        },
                        compact = true
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    itemsIndexed(filteredStreams, key = { _, entry -> entry.first }) { idx, (key, stream, meta) ->
                        val isCardSelected = selectedStreamKey == key
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusable(
                                    shape = RoundedCornerShape(16.dp),
                                    focusedScale = 1.02f,
                                    focusedBorderColor = FocusGold,
                                    unfocusedBorderColor = if (isCardSelected) Color(0xFF5B5CE2) else Color(0xFF282A33),
                                    focusedBackground = Color(0xFF1F222C),
                                    unfocusedBackground = if (isCardSelected) Color(0xFF191B24) else Color(0xFF15161A),
                                    focusRequester = if (idx == 0) firstStreamFocus else null,
                                    onClick = {
                                        if (isCardSelected) {
                                            onSelectStream(stream)
                                        } else {
                                            selectedStreamKey = key
                                        }
                                    }
                                )
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = meta.primaryLabel,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFFF3F4F6),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = if (isCardSelected) Color(0xFF5B5CE2) else Color(0xFF4B5563),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (!meta.releaseGroupOrServer.isNullOrBlank()) {
                                        Text(
                                            text = meta.releaseGroupOrServer!!,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = Color(0xFFD1D5DB),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (!meta.resolutionBadge.isNullOrBlank()) {
                                        Text(
                                            text = meta.resolutionBadge!!,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF60A5FA)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = meta.releaseTitle,
                                fontSize = 12.sp,
                                color = Color(0xFF9CA3AF),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (!meta.seedersLabel.isNullOrBlank()) {
                                    Text(
                                        text = meta.seedersLabel!!,
                                        fontSize = 11.sp,
                                        color = Color(0xFF34D399)
                                    )
                                }
                                if (!meta.sizeLabel.isNullOrBlank()) {
                                    Text(
                                        text = meta.sizeLabel!!,
                                        fontSize = 11.sp,
                                        color = Color(0xFF9CA3AF)
                                    )
                                }
                                if (meta.providerName.isNotBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Storage,
                                            contentDescription = null,
                                            tint = Color(0xFF6B7280),
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = meta.providerName,
                                            fontSize = 11.sp,
                                            color = Color(0xFF9CA3AF)
                                        )
                                    }
                                }
                                meta.codecAndContainerTags.forEach { tag ->
                                    Text(
                                        text = tag,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color(0xFFD1D5DB)
                                    )
                                }
                                if (!meta.languageOrAudioLabel.isNullOrBlank()) {
                                    Text(
                                        text = meta.languageOrAudioLabel!!,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color(0xFF93C5FD)
                                    )
                                }
                                if (!meta.subtitleLabel.isNullOrBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ChatBubbleOutline,
                                            contentDescription = null,
                                            tint = Color(0xFF60A5FA),
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Text(
                                            text = meta.subtitleLabel!!,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = Color(0xFF60A5FA)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Footer Bar (Close | Auto select now / Start selected)
            HorizontalDivider(color = Color(0xFF282A33))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .tvFocusable(
                            shape = RoundedCornerShape(12.dp),
                            focusedBorderColor = FocusGold,
                            unfocusedBorderColor = Color(0xFF282A33),
                            focusedBackground = Color(0xFF252730),
                            unfocusedBackground = Color(0xFF1D1F24),
                            focusRequester = closeFocus,
                            onClick = onDismiss
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Close",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFF3F4F6)
                    )
                }

                val targetSource = selectedEntry?.second ?: filteredStreams.firstOrNull()?.second
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .tvFocusable(
                            shape = RoundedCornerShape(12.dp),
                            focusedBorderColor = FocusGold,
                            unfocusedBorderColor = Color.Transparent,
                            focusedBackground = Color.White,
                            unfocusedBackground = if (targetSource != null) Color.White else Color(0xFF2B2D35),
                            onClick = {
                                if (targetSource != null) {
                                    onSelectStream(targetSource)
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (selectedEntry != null) "Start selected" else "Auto select now",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (targetSource != null) Color(0xFF0E1015) else Color(0xFF6B7280)
                    )
                }
            }
        }
    }
}
