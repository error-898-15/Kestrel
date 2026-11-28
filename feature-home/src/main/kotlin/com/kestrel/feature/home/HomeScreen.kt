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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.MediaPosterCard
import com.kestrel.core.designsystem.SectionHeader
import com.kestrel.core.designsystem.StreamingServiceGlyph
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.model.UiLayoutMode
import kotlinx.coroutines.delay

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

    val filteredRows = remember(state.rows, feedFilter, selectedService) {
        state.rows.mapNotNull { row ->
            val items = row.items.filter { item ->
                val matchesTab = when (feedFilter) {
                    HomeFeedFilter.ALL -> true
                    HomeFeedFilter.MOVIES -> item.type == MediaType.MOVIE
                    HomeFeedFilter.SERIES -> item.type == MediaType.TV_SERIES
                    HomeFeedFilter.ANIME -> item.type == MediaType.ANIME || item.type == MediaType.OVA
                }
                val matchesSvc = if (selectedService == StreamingServiceFilter.ANIME) {
                    item.type == MediaType.ANIME
                } else true
                matchesTab && matchesSvc
            }
            if (items.isEmpty()) null else row.copy(items = items)
        }
    }

    val heroItems = remember(filteredRows) {
        filteredRows.flatMap { it.items }
            .filter { !it.posterUrl.isNullOrBlank() }
            .distinctBy { "${it.providerId}:${it.id}" }
            .take(8)
    }

    val isModern = customizeSettings.uiLayoutMode == UiLayoutMode.MODERN_HUB
    val heroHeight = if (customizeSettings.tallHeroHeader) {
        (LocalConfiguration.current.screenHeightDp * 0.62f).dp
    } else {
        (LocalConfiguration.current.screenHeightDp * 0.50f).dp
    }

    KestrelBackground(
        modifier = modifier
            .fillMaxSize()
            .then(if (isModern) Modifier.background(Color.Black) else Modifier),
        style = KestrelBackdrop.Dark
    ) {
        if (state.providers.isEmpty() && !state.isLoading) {
            EmptyStateView(
                icon = Icons.Outlined.Refresh,
                title = "No active sources",
                description = "Install and enable a CloudStream .cs3, Nuvio, or Stremio repository in Settings.",
                actionLabel = "Manage Plugins",
                onAction = onOpenExtensions,
                modifier = Modifier.statusBarsPadding()
            )
            return@KestrelBackground
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 136.dp),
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
                                                0f to Color(0xAA000000),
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
                                        text = item.title.uppercase(),
                                        fontSize = 30.sp,
                                        lineHeight = 34.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color.White,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Text(
                                        text = listOfNotNull(item.type.name, item.year?.toString()).joinToString(" • "),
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
            }

            // Streaming Service Icons Row (Feature #1)
            if (isModern && feedFilter == HomeFeedFilter.ALL && customizeSettings.showStreamingServices) {
                item(key = "streaming_services_bar") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(StreamingServiceFilter.entries) { svc ->
                            val active = selectedService == svc
                            Row(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(CircleShape)
                                    .background(if (active) Color(0xFF282932) else Color(0xFF17171B))
                                    .border(
                                        1.dp,
                                        if (active) Color.White.copy(alpha = 0.32f) else Color.White.copy(alpha = 0.08f),
                                        CircleShape
                                    )
                                    .clickable { selectedService = svc }
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StreamingServiceGlyph(service = svc, tint = Color.White)
                                Text(
                                    text = svc.label,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            if (state.isLoading && filteredRows.isEmpty()) {
                item(key = "loading") {
                    Box(modifier = Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accentAmber)
                    }
                }
            } else {
                itemsIndexed(filteredRows, key = { idx, row -> "${row.id}_$idx" }) { idx, row ->
                    val useLandscapeCards = isModern && idx % 2 == 0
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(title = row.title, modifier = Modifier.padding(horizontal = 16.dp))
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
                            onClick = { viewModel.selectProvider(null) }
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
    val filtered = remember(providers, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) providers else providers.filter { it.name.lowercase().contains(q) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xE60A0C15)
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
                        Text("Choose a dedicated provider or search across all installed plugins", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable { onSelectProvider(null) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text("All Plugins (Global)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Filter providers...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            Icon(Icons.Outlined.Close, null, modifier = Modifier.clickable { query = "" })
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.providerId }) { provider ->
                        val active = provider.providerId == selectedProviderId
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
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF4F46E5)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(provider.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = provider.name,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
