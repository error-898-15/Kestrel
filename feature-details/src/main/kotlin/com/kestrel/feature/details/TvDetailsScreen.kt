// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.details

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.rememberDynamicBackdropColor
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.StreamSource
import java.util.Locale

private enum class TvDetailsTab(val label: String) {
    EPISODES("Episodes"),
    CAST("Creator and Cast"),
    MORE("More like this")
}

@Composable
fun TvDetailsScreen(
    state: DetailsUiState,
    onBack: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    viewModel: DetailsViewModel,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val details = state.details
    val heroUrl = details?.backdropUrl ?: details?.posterUrl
    val dynamicColor by rememberDynamicBackdropColor(
        imageUrl = heroUrl,
        headers = details?.posterHeaders.orEmpty(),
        enabled = state.appCustomize.dynamicBackground
    )

    val availableTabs = remember(details?.episodes?.size, details?.actors?.size, details?.recommendations?.size) {
        buildList {
            if (!details?.episodes.isNullOrEmpty()) add(TvDetailsTab.EPISODES)
            if (!details?.actors.isNullOrEmpty()) add(TvDetailsTab.CAST)
            if (!details?.recommendations.isNullOrEmpty()) add(TvDetailsTab.MORE)
            if (isEmpty()) add(TvDetailsTab.CAST)
        }
    }
    var activeTab by remember(availableTabs) { mutableStateOf(availableTabs.first()) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyUp && ev.key == Key.Back) {
                    when {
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
            CircularProgressIndicator(
                color = colors.accent,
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

        // Full-bleed Ambient Backdrop
        val backdropReq = rememberKestrelImageRequest(heroUrl, details.posterHeaders, 1440, 810)
        if (backdropReq != null) {
            AsyncImage(
                model = backdropReq,
                contentDescription = details.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.94f),
                            0.45f to Color.Black.copy(alpha = 0.72f),
                            1.0f to dynamicColor.copy(alpha = 0.18f)
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.65f to Color.Black.copy(alpha = 0.68f),
                            1.0f to Color.Black.copy(alpha = 0.96f)
                        )
                    )
                )
        )

        // Left Content Column + Lower Horizontal Section
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 36.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item(key = "tv_details_top") {
                Column(
                    modifier = Modifier.fillMaxWidth(0.60f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.08f,
                                    focusedBorderColor = Color.White,
                                    focusedBackground = Color.White.copy(alpha = 0.24f),
                                    unfocusedBackground = Color.White.copy(alpha = 0.12f),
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
                        Text(
                            text = details.providerName,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    val logoReq = rememberKestrelImageRequest(details.logoUrl, details.posterHeaders, 640, 240)
                    if (logoReq != null) {
                        AsyncImage(
                            model = logoReq,
                            contentDescription = details.title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .height(84.dp)
                                .fillMaxWidth(0.65f)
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

                    // Action Buttons Row (Video 3: Play White Pill, Add to Library, Mark Watched)
                    val primaryEpisode = remember(details, state.selectedSeason, state.libraryEntry) {
                        val seasonEps = if (state.selectedSeason != null) {
                            details.episodes.filter { it.season == state.selectedSeason }
                        } else {
                            details.episodes
                        }
                        val resumeEp = state.libraryEntry?.lastEpisodeId?.let { id ->
                            details.episodes.firstOrNull { it.id == id }
                        }
                        resumeEp ?: seasonEps.firstOrNull()
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.06f,
                                    focusedBorderColor = colors.accent,
                                    focusedBackground = Color.White,
                                    unfocusedBackground = Color.White,
                                    onClick = { viewModel.resolveForPlay(primaryEpisode) }
                                )
                                .padding(horizontal = 24.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = "Play",
                                tint = Color.Black,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (primaryEpisode != null) "Play S${primaryEpisode.season ?: 1} E${primaryEpisode.episodeNumber ?: 1}" else "Play",
                                color = Color.Black,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }

                        val isFav = state.libraryEntry?.isFavorite == true
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.08f,
                                    focusedBorderColor = Color.White,
                                    focusedBackground = if (isFav) colors.accent else Color.White.copy(alpha = 0.25f),
                                    unfocusedBackground = if (isFav) colors.accent.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.14f),
                                    onClick = viewModel::toggleFavorite
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isFav) Icons.Outlined.Check else Icons.Outlined.Add,
                                contentDescription = "Library",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.08f,
                                    focusedBorderColor = Color.White,
                                    focusedBackground = Color.White.copy(alpha = 0.25f),
                                    unfocusedBackground = Color.White.copy(alpha = 0.14f),
                                    onClick = viewModel::markWatched
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircleOutline,
                                contentDescription = "Mark Watched",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    details.director?.takeIf { it.isNotBlank() }?.let { director ->
                        Text(
                            text = "Director: $director",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.86f)
                        )
                    }

                    details.plot?.takeIf { it.isNotBlank() }?.let { plot ->
                        Text(
                            text = plot,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = Color.White.copy(alpha = 0.82f),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Metadata line
                    val metaParts = buildList {
                        if (details.tags.isNotEmpty()) add(details.tags.take(3).joinToString(" • "))
                        details.year?.let { add(it.toString()) }
                        details.durationMinutes?.let { add("${it / 60}h ${it % 60}m") }
                        details.contentRating?.let { add(it) }
                        details.showStatus?.let { add(it) }
                        details.rating?.let { add("IMDb ${String.format(Locale.US, "%.1f", it)}") }
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString("  •  "),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }
                }
            }

            // Tab Strip (Episodes | Creator and Cast | More like this)
            item(key = "tv_details_tabs") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    availableTabs.forEach { tab ->
                        val selected = tab == activeTab
                        Box(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.05f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = if (selected) Color.White.copy(alpha = 0.45f) else Color.Transparent,
                                    focusedBackground = Color.White.copy(alpha = 0.20f),
                                    unfocusedBackground = if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent,
                                    onClick = { activeTab = tab }
                                )
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = tab.label,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.White else Color.White.copy(alpha = 0.65f)
                            )
                        }
                    }
                }
            }

            // Tab Content
            when (activeTab) {
                TvDetailsTab.EPISODES -> {
                    if (details.seasons.size > 1) {
                        item(key = "tv_season_pills") {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(details.seasons, key = { it.season }) { seasonInfo ->
                                    val selected = state.selectedSeason == seasonInfo.season
                                    Box(
                                        modifier = Modifier
                                            .tvFocusable(
                                                shape = CircleShape,
                                                focusedScale = 1.05f,
                                                focusedBorderColor = Color.White,
                                                unfocusedBorderColor = if (selected) colors.accent else Color.White.copy(alpha = 0.16f),
                                                focusedBackground = if (selected) colors.accent else Color.White.copy(alpha = 0.18f),
                                                unfocusedBackground = if (selected) colors.accentDim else Color.Black.copy(alpha = 0.45f),
                                                onClick = { viewModel.selectSeason(seasonInfo.season) }
                                            )
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = seasonInfo.name ?: "Season ${seasonInfo.season}",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item(key = "tv_episodes_row") {
                        val seasonEps = if (state.selectedSeason != null) {
                            details.episodes.filter { it.season == state.selectedSeason }
                        } else {
                            details.episodes
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            itemsIndexed(seasonEps, key = { idx, ep -> "${ep.id}_$idx" }) { _, ep ->
                                TvEpisodeCard(
                                    episode = ep,
                                    fallbackPoster = details.backdropUrl ?: details.posterUrl,
                                    onClick = { viewModel.resolveForPlay(ep) }
                                )
                            }
                        }
                    }
                }

                TvDetailsTab.CAST -> {
                    item(key = "tv_cast_row") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            itemsIndexed(details.actors, key = { idx, a -> "${a.name}_$idx" }) { _, actor ->
                                val avatarReq = rememberKestrelImageRequest(actor.imageUrl, details.posterHeaders, 220, 220)
                                Column(
                                    modifier = Modifier
                                        .width(106.dp)
                                        .tvFocusable(
                                            shape = RoundedCornerShape(14.dp),
                                            focusedScale = 1.05f,
                                            focusedBorderColor = Color.White,
                                            unfocusedBorderColor = Color.Transparent,
                                            onClick = {}
                                        )
                                        .padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(72.dp)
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
                                                text = actor.name.take(1),
                                                fontSize = 22.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                    Text(
                                        text = actor.name,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    actor.role?.let { role ->
                                        Text(
                                            text = role,
                                            fontSize = 11.sp,
                                            color = Color.White.copy(alpha = 0.65f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                TvDetailsTab.MORE -> {
                    item(key = "tv_more_row") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            itemsIndexed(details.recommendations, key = { idx, m -> "${m.id}_$idx" }) { _, rec ->
                                val req = rememberKestrelImageRequest(rec.posterUrl, rec.posterHeaders, 300, 440)
                                Column(
                                    modifier = Modifier.width(142.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(206.dp)
                                            .tvFocusable(
                                                shape = RoundedCornerShape(14.dp),
                                                focusedScale = 1.05f,
                                                focusedBorderColor = Color.White,
                                                unfocusedBorderColor = Color.White.copy(alpha = 0.10f),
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
                                }
                            }
                        }
                    }
                }
            }
        }

        // Right-Side Glass Stream Source Drawer (Matching Video 3 00:58-01:15)
        AnimatedVisibility(
            visible = state.isSourceSheetOpen,
            enter = fadeIn() + slideInHorizontally(initialOffsetX = { it / 2 }),
            exit = fadeOut() + slideOutHorizontally(targetOffsetX = { it / 2 }),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            TvStreamSourceDrawer(
                state = state,
                onSelectFilter = viewModel::selectServerFilter,
                onSelectStream = viewModel::startPlayback,
                onRefresh = viewModel::refreshStreams,
                onDismiss = viewModel::dismissSourcePicker
            )
        }
    }
}

@Composable
private fun TvEpisodeCard(
    episode: Episode,
    fallbackPoster: String?,
    onClick: () -> Unit
) {
    val req = rememberKestrelImageRequest(episode.posterUrl ?: fallbackPoster, emptyMap(), 420, 240)
    Column(
        modifier = Modifier.width(240.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(136.dp)
                .tvFocusable(
                    shape = RoundedCornerShape(14.dp),
                    focusedScale = 1.04f,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                    onClick = onClick
                )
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
                    .background(Color.Black.copy(alpha = 0.25f))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "S${episode.season ?: 1} • E${episode.episodeNumber ?: 1}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
        Text(
            text = episode.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TvStreamSourceDrawer(
    state: DetailsUiState,
    onSelectFilter: (String?) -> Unit,
    onSelectStream: (StreamSource) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KestrelTheme.colors
    val allStreams = state.resolvedLinks?.streams.orEmpty()
    val filteredStreams = remember(allStreams, state.selectedServerFilterProviderId) {
        val pid = state.selectedServerFilterProviderId
        if (pid == null) allStreams else allStreams.filter { it.providerId == pid }
    }
    val providerTabs = remember(allStreams) {
        allStreams.distinctBy { it.providerId }.map { it.providerId to it.providerName }
    }

    Box(
        modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth(0.54f)
            .background(Color.Black.copy(alpha = 0.84f))
            .border(1.dp, Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 24.dp, vertical = 26.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = state.resolvingEpisode?.let { "S${it.season ?: 1} E${it.episodeNumber ?: 1} • ${it.name}" }
                            ?: "Select Stream Source",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.isResolvingLinks) {
                        Text(
                            text = "Searching providers (${state.completedServerCount}/${state.totalServerCount})...",
                            fontSize = 12.sp,
                            color = colors.accent
                        )
                    } else {
                        Text(
                            text = "${filteredStreams.size} streams ready",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .tvFocusable(
                                shape = CircleShape,
                                focusedBorderColor = Color.White,
                                focusedBackground = Color.White.copy(alpha = 0.22f),
                                unfocusedBackground = Color.White.copy(alpha = 0.10f),
                                onClick = onRefresh
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Box(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedBorderColor = Color.White,
                                focusedBackground = Color.White.copy(alpha = 0.22f),
                                unfocusedBackground = Color.White.copy(alpha = 0.10f),
                                onClick = onDismiss
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Close", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (state.isResolvingLinks) {
                LinearProgressIndicator(
                    progress = {
                        if (state.totalServerCount > 0) {
                            state.completedServerCount.toFloat() / state.totalServerCount.toFloat()
                        } else 0.35f
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape),
                    color = colors.accent,
                    trackColor = Color.White.copy(alpha = 0.16f)
                )
            }

            // Provider Filter Tabs (Matching Video 3: All | Provider 1 | Provider 2...)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "filter_all") {
                    val selected = state.selectedServerFilterProviderId == null
                    Box(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.04f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (selected) Color.White else Color.White.copy(alpha = 0.16f),
                                focusedBackground = if (selected) Color.White else Color.White.copy(alpha = 0.20f),
                                unfocusedBackground = if (selected) Color.White else Color.White.copy(alpha = 0.08f),
                                onClick = { onSelectFilter(null) }
                            )
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "All (${allStreams.size})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) Color.Black else Color.White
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
                                unfocusedBorderColor = if (selected) Color.White else Color.White.copy(alpha = 0.16f),
                                focusedBackground = if (selected) Color.White else Color.White.copy(alpha = 0.20f),
                                unfocusedBackground = if (selected) Color.White else Color.White.copy(alpha = 0.08f),
                                onClick = { onSelectFilter(pid) }
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "$pname ($count)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) Color.Black else Color.White
                        )
                    }
                }
            }

            if (!state.isResolvingLinks && filteredStreams.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = state.linkError ?: "No streams found for this title.",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    itemsIndexed(filteredStreams, key = { idx, s -> "${s.id}_$idx" }) { _, stream ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusable(
                                    shape = RoundedCornerShape(16.dp),
                                    focusedScale = 1.02f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                                    focusedBackground = Color.White.copy(alpha = 0.20f),
                                    unfocusedBackground = Color.White.copy(alpha = 0.08f),
                                    onClick = { onSelectStream(stream) }
                                )
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = stream.qualityLabel,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = colors.accent
                                    )
                                    Text(
                                        text = "• ${stream.format.name}",
                                        fontSize = 12.sp,
                                        color = Color.White.copy(alpha = 0.78f)
                                    )
                                }
                                Text(
                                    text = stream.extractorName,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stream.providerName,
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.65f)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PlayArrow,
                                    contentDescription = "Play Stream",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
