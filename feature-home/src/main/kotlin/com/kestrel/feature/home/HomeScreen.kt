// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.EmptyStateView
import com.kestrel.core.designsystem.GlassChip
import com.kestrel.core.designsystem.GlassCircleButton
import com.kestrel.core.designsystem.KestrelBackdrop
import com.kestrel.core.designsystem.KestrelBackground
import com.kestrel.core.designsystem.KestrelCard
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.MediaPosterCard
import com.kestrel.core.designsystem.ProviderLogoBadge
import com.kestrel.core.designsystem.SectionHeader
import com.kestrel.core.designsystem.StreamingServicesGlassBar
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.model.UiLayoutMode
import kotlinx.coroutines.delay
import java.util.Locale

enum class HomeFeedFilter { ALL, MOVIES, SERIES, ANIME }

@Composable
fun HomeScreen(
    feedFilter: HomeFeedFilter = HomeFeedFilter.ALL,
    customizeSettings: AppCustomizeSettings = AppCustomizeSettings(),
    onOpenExtensions: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = KestrelTheme.colors
    var selectedService by remember { mutableStateOf(StreamingServiceFilter.ALL) }

    val providersById = remember(state.providers) {
        state.providers.associateBy { it.providerId }
    }

    val filteredRows = remember(state.rows, feedFilter, selectedService, state.selectedProviderId, providersById) {
        if (feedFilter == HomeFeedFilter.ALL && selectedService == StreamingServiceFilter.ALL) {
            state.rows
        } else {
            val matched = state.rows.mapNotNull { row ->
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
                    val matchesSvc = when (selectedService) {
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
            // Never wipe out a dedicated selected provider's rows if its plugin doesn't tag subtypes
            if (matched.isEmpty() && state.selectedProviderId != null && state.rows.isNotEmpty() &&
                selectedService == StreamingServiceFilter.ALL
            ) {
                state.rows
            } else {
                matched
            }
        }
    }

    val heroItems = remember(filteredRows) {
        filteredRows.flatMap { it.items }
            .filter { !it.posterUrl.isNullOrBlank() }
            .distinctBy { "${it.providerId}:${it.id}" }
            .take(8)
    }

    val isModern = customizeSettings.uiLayoutMode == UiLayoutMode.MODERN_HUB
    val screenH = LocalConfiguration.current.screenHeightDp.toFloat()
    val heroHeight = if (isModern) {
        customizeSettings.heroHeightDp.coerceIn(360, 720).toFloat()
            .coerceAtMost((screenH * 0.85f).coerceAtLeast(580f)).dp
    } else if (customizeSettings.tallHeroHeader) {
        (screenH * 0.62f).dp
    } else {
        (screenH * 0.50f).dp
    }

    KestrelBackground(
        modifier = modifier
            .fillMaxSize()
            .then(if (isModern) Modifier.background(Color.Black) else Modifier),
        style = KestrelBackdrop.Dark
    ) {
        if (state.providers.isEmpty()) {
            if (state.isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accentAmber)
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
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 148.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            if (heroItems.isNotEmpty()) {
                item(key = "hero") {
                    val pagerState = rememberPagerState(pageCount = { heroItems.size })
                    LaunchedEffect(heroItems.size) {
                        if (heroItems.size > 1) {
                            while (true) {
                                delay(5800)
                                pagerState.animateScrollToPage((pagerState.currentPage + 1) % heroItems.size)
                            }
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(heroHeight)) {
                        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                            val item = heroItems[page]
                            val req = rememberKestrelImageRequest(item.posterUrl, item.posterHeaders, 1080, 1440)
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (req != null) {
                                    AsyncImage(
                                        model = req,
                                        contentDescription = item.title,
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
                                                0f to Color(0x99000000),
                                                0.30f to Color.Transparent,
                                                0.55f to Color(0x66000000),
                                                0.88f to Color(0xEE000000),
                                                1f to Color.Black
                                            )
                                        )
                                )
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 24.dp)
                                        .padding(bottom = 36.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (isModern) {
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = 0.55f))
                                                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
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
                                            item.type.name.replace('_', ' '),
                                            item.year?.toString()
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
                                                    .background(Color.White)
                                                    .clickable { onOpenMedia(item) }
                                                    .padding(horizontal = 24.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(Icons.Outlined.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                                                Text("Play", color = Color.Black, fontWeight = FontWeight.Bold)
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

                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 10.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            repeat(heroItems.size) { index ->
                                val active = pagerState.currentPage == index
                                Box(
                                    modifier = Modifier
                                        .height(6.dp)
                                        .width(if (active) 20.dp else 6.dp)
                                        .clip(CircleShape)
                                        .background(if (active) Color.White else Color.White.copy(alpha = 0.35f))
                                )
                            }
                        }
                    }
                }
            } else {
                // Prevents StreamingServicesGlassBar or rows from overlapping the Android status bar
                item(key = "top_spacer") {
                    Spacer(
                        modifier = Modifier
                            .statusBarsPadding()
                            .height(64.dp)
                    )
                }
            }

            // Smooth Liquid-Glass Sliding Streaming Service Icons Bar
            if (isModern && feedFilter == HomeFeedFilter.ALL && customizeSettings.showStreamingServices) {
                item(key = "streaming_services_bar") {
                    StreamingServicesGlassBar(
                        services = StreamingServiceFilter.entries,
                        selectedService = selectedService,
                        onSelectService = { svc -> selectedService = svc }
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

            if (state.isLoading && filteredRows.isEmpty()) {
                item(key = "loading") {
                    Box(modifier = Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White)
                    }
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
                                "Tap Reset Filter or switch back to All."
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
                itemsIndexed(filteredRows, key = { idx, row -> "${row.id}_$idx" }) { idx, row ->
                    val useLandscapeCards = isModern && idx % 2 == 0
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(
                            title = row.title,
                            modifier = Modifier.padding(horizontal = 16.dp),
                            trailing = {
                                GlassCircleButton(
                                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Only ${row.providerName}",
                                    onClick = { viewModel.chooseProvider(row.providerId) },
                                    diameter = 34.dp
                                )
                            }
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            itemsIndexed(row.items, key = { i, item -> "${item.id}_$i" }) { _, item ->
                                if (useLandscapeCards) {
                                    LandscapeCatalogCard(item = item, onClick = { onOpenMedia(item) })
                                } else {
                                    MediaPosterCard(
                                        title = item.title,
                                        posterUrl = item.posterUrl,
                                        sourceTag = item.qualityLabel ?: item.type.name,
                                        subtitle = item.year?.toString(),
                                        posterHeaders = item.posterHeaders,
                                        onClick = { onOpenMedia(item) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Classic Kestrel top provider filter chips when CLASSIC_KESTREL is selected in App Customize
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
                    tint = colors.accentAmber,
                    modifier = Modifier.padding(end = 20.dp)
                )
            }
        }
    }
}

@Composable
private fun LandscapeCatalogCard(
    item: MediaSummary,
    onClick: () -> Unit
) {
    val req = rememberKestrelImageRequest(item.posterUrl, item.posterHeaders, 640, 360)
    Column(
        modifier = Modifier
            .width(232.dp)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF141418))
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
        ) {
            if (req != null) {
                AsyncImage(
                    model = req,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                )
            }
            item.rating?.takeIf { it > 0 }?.let { r ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("%.1f".format(r), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(item.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        item.year?.let {
            Text(it.toString(), color = Color.White.copy(alpha = 0.52f), fontSize = 11.sp)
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
    var query by remember { mutableStateOf("") }
    var selectedFamily by remember { mutableStateOf<RepoType?>(null) }

    val availableFamilies = remember(providers) {
        providers.map { it.repoType }.distinct()
    }

    val filtered = remember(providers, query, selectedFamily) {
        val q = query.trim().lowercase(Locale.US)
        providers.filter { p ->
            val matchesFamily = selectedFamily == null || p.repoType == selectedFamily
            val matchesQuery = q.isEmpty() ||
                p.name.lowercase(Locale.US).contains(q) ||
                p.repoType.name.lowercase(Locale.US).contains(q)
            matchesFamily && matchesQuery
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xEB0A0C15)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Select Provider", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            "Choose a dedicated provider or browse across all installed plugins",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.6f)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selectedProviderId == null) Color(0x448B5CF6)
                                else Color.White.copy(alpha = 0.12f)
                            )
                            .border(
                                1.dp,
                                if (selectedProviderId == null) Color(0xFFA78BFA) else Color.White.copy(alpha = 0.14f),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectProvider(null) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text("All Plugins (Global)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Filter providers...", color = Color.White.copy(alpha = 0.45f)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Color.White.copy(alpha = 0.6f)) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            Icon(
                                Icons.Outlined.Close,
                                null,
                                tint = Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.clickable { query = "" }
                            )
                        }
                    } else null,
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFA78BFA),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                        focusedContainerColor = Color.White.copy(alpha = 0.05f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.04f)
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
                                    .background(if (active) Color(0xFFA78BFA) else Color.White.copy(alpha = 0.06f))
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                    .clickable { selectedFamily = null }
                                    .padding(horizontal = 16.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "All",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) Color.Black else Color.White
                                )
                            }
                        }
                        items(availableFamilies, key = { it.name }) { fam ->
                            val active = selectedFamily == fam
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (active) Color(0xFFA78BFA) else Color.White.copy(alpha = 0.06f))
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                    .clickable { selectedFamily = fam }
                                    .padding(horizontal = 16.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = fam.name.lowercase(Locale.US).replaceFirstChar { it.uppercaseChar() },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) Color.Black else Color.White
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
                                .background(if (active) Color(0x338B5CF6) else Color.White.copy(alpha = 0.05f))
                                .border(
                                    1.dp,
                                    if (active) Color(0xFFA78BFA) else Color.White.copy(alpha = 0.12f),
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
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (provider.language.isNotBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(Color(0x338B5CF6))
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = provider.language.uppercase(Locale.US),
                                                color = Color(0xFFD8B4FE),
                                                fontSize = 9.sp,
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
                                    color = Color.White.copy(alpha = 0.52f),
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
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text("Close", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
