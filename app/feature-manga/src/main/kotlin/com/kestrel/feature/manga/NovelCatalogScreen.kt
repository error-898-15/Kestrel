// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.manga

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SentimentVerySatisfied
import androidx.compose.material.icons.filled.SportsMartialArts
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TheaterComedy
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kestrel.domain.model.MangaExtensionMetadata
import java.util.Locale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.posterReveal
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.domain.model.MangaProgressInfo
import com.kestrel.domain.model.MangaSummary
import kotlin.math.abs

private val NovelPurple = Color(0xFF8B5CF6)
private val NovelPurpleBright = Color(0xFFA855F7)
private val NovelPurpleSoft = Color(0xFF7C3AED)

@Composable
fun NovelCatalogScreen(
    onOpenNovelSources: () -> Unit,
    onOpenNovel: (MangaSummary) -> Unit,
    onContinueChapter: (extensionId: String, sourceId: String, novelUrl: String, chapterUrl: String) -> Unit,
    viewModel: NovelCatalogViewModel = hiltViewModel()
) {
    val colors = KestrelTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showSearchBar by remember { mutableStateOf(false) }
    var showGenreMenu by remember { mutableStateOf(false) }
    var showProviderSheet by remember { mutableStateOf(false) }
    var bannerIndex by remember { mutableIntStateOf(0) }

    val canvasBg = if (colors.isLightTheme) colors.canvas else Color(0xFF08070F)
    val cardBg = if (colors.isLightTheme) colors.surfaceLow else Color(0xFF13121E)
    val cardBorder = if (colors.isLightTheme) colors.borderSubtle else Color(0xFF232136)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(canvasBg)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 126.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            flingBehavior = rememberKestrelFling()
        ) {
            // Minimal Top Bar lifted up: Genre dropdown (left) + Search & Provider Select (right)
            item(key = "novel_top_bar") {
                val genreLabel = if (state.selectedCategory == NovelCategoryChip.ALL) {
                    "Genres"
                } else {
                    state.selectedCategory.label
                }
                val orbBg = if (colors.isLightTheme) colors.surfaceLow else Color.White.copy(alpha = 0.10f)
                val orbBorder = if (colors.isLightTheme) colors.borderSubtle else Color.White.copy(alpha = 0.14f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left: Compact Genre Dropdown Button ([ Genres ▾ ])
                    Box {
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (state.selectedCategory != NovelCategoryChip.ALL) {
                                        NovelPurple.copy(alpha = 0.22f)
                                    } else {
                                        orbBg
                                    }
                                )
                                .border(
                                    1.dp,
                                    if (state.selectedCategory != NovelCategoryChip.ALL) {
                                        NovelPurpleBright.copy(alpha = 0.55f)
                                    } else {
                                        orbBorder
                                    },
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { showGenreMenu = true }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = genreLabel,
                                color = colors.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Select Genre",
                                tint = colors.textPrimary.copy(alpha = 0.85f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showGenreMenu,
                            onDismissRequest = { showGenreMenu = false },
                            modifier = Modifier
                                .background(cardBg)
                                .heightIn(max = 360.dp)
                        ) {
                            NovelCategoryChip.entries.forEach { genre ->
                                val isSelected = state.selectedCategory == genre
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = genre.label,
                                            color = if (isSelected) NovelPurpleBright else colors.textPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    trailingIcon = if (isSelected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = NovelPurpleBright,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    } else null,
                                    onClick = {
                                        viewModel.selectCategory(genre)
                                        showGenreMenu = false
                                    }
                                )
                            }
                        }
                    }

                    // Right: ONLY Search + Provider Select buttons (matching Home & Manga)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(orbBg)
                                .border(1.dp, orbBorder, CircleShape)
                                .clickable {
                                    showSearchBar = !showSearchBar
                                    if (!showSearchBar) viewModel.onQueryChanged("")
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (showSearchBar) Icons.Outlined.Close else Icons.Filled.Search,
                                contentDescription = "Search Novels",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(orbBg)
                                .border(1.dp, orbBorder, CircleShape)
                                .clickable { showProviderSheet = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.VideoLibrary,
                                contentDescription = "Select Novel Provider",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            // Optional expandable search bar
            if (showSearchBar) {
                item(key = "novel_search_bar") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(cardBg)
                            .border(1.dp, NovelPurpleBright.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = NovelPurpleBright,
                            modifier = Modifier.size(18.dp)
                        )
                        BasicTextField(
                            value = state.query,
                            onValueChange = viewModel::onQueryChanged,
                            singleLine = true,
                            textStyle = TextStyle(color = colors.textPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(NovelPurpleBright),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { viewModel.submitSearch() }),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (state.query.isBlank()) {
                                    Text(
                                        text = "Search light novels, web novels, authors...",
                                        color = colors.textMuted,
                                        fontSize = 14.sp
                                    )
                                }
                                inner()
                            }
                        )
                        if (state.query.isNotBlank()) {
                            Text(
                                text = "Search",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(NovelPurpleSoft)
                                    .clickable { viewModel.submitSearch() }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // Hero Banner — "Continue Your Last Journey" matching reference screenshot
            item(key = "novel_hero_banner") {
                val activeEntry = state.continueReading.getOrNull(bannerIndex % state.continueReading.size.coerceAtLeast(1))
                val fallbackNovel = state.trendingNovels.firstOrNull()
                NovelJourneyHeroCard(
                    continueEntry = activeEntry,
                    fallbackNovel = fallbackNovel,
                    dotCount = maxOf(3, state.continueReading.size.coerceAtMost(4)),
                    activeDot = bannerIndex % maxOf(3, state.continueReading.size.coerceAtMost(4)),
                    onSelectDot = { bannerIndex = it },
                    onContinueClick = {
                        val continueChapterId = activeEntry?.lastChapterId
                        when {
                            activeEntry != null && !continueChapterId.isNullOrBlank() -> {
                                onContinueChapter(
                                    activeEntry.extensionId,
                                    activeEntry.sourceId,
                                    activeEntry.url,
                                    continueChapterId
                                )
                            }
                            activeEntry != null -> {
                                onOpenNovel(
                                    MangaSummary(
                                        id = activeEntry.mangaId,
                                        extensionId = activeEntry.extensionId,
                                        sourceId = activeEntry.sourceId,
                                        sourceName = activeEntry.sourceName,
                                        title = activeEntry.title,
                                        url = activeEntry.url,
                                        coverUrl = activeEntry.coverUrl
                                    )
                                )
                            }
                            fallbackNovel != null -> onOpenNovel(fallbackNovel)
                            else -> onOpenNovelSources()
                        }
                    },
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
            }

            // Empty state if no LNReader plugin is installed yet
            if (state.installedNovelPlugins.isEmpty()) {
                item(key = "novel_empty_plugins") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(cardBg)
                            .border(1.dp, cardBorder, RoundedCornerShape(22.dp))
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(NovelPurple.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MenuBook,
                                contentDescription = null,
                                tint = NovelPurpleBright,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text(
                            text = "No Novel Sources Installed",
                            color = colors.textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "LNReader v3 plugins are pre-configured in Settings → Novels & Manga. Install any novel source to explore Trending novels & start reading.",
                            color = colors.textSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(NovelPurpleSoft)
                                .clickable(onClick = onOpenNovelSources)
                                .padding(horizontal = 22.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = "Install LNReader Plugins",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            } else if (state.isLoading || state.isSearching) {
                item(key = "novel_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = NovelPurpleBright)
                    }
                }
            } else if (state.error != null && state.trendingNovels.isEmpty() && state.searchResults.isEmpty()) {
                item(key = "novel_error") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(cardBg)
                            .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = state.error ?: "Unable to load novels",
                            color = colors.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Retry",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(NovelPurpleSoft)
                                .clickable { viewModel.refresh() }
                                .padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    }
                }
            } else if (state.query.isNotBlank() && state.searchResults.isNotEmpty()) {
                // Search Results list
                item(key = "novel_search_header") {
                    NovelSectionHeader(
                        title = "Search Results (${state.searchResults.size})",
                        actionLabel = "Clear",
                        onAction = { viewModel.onQueryChanged("") }
                    )
                }
                items(state.searchResults, key = { "search_${it.id}" }) { novel ->
                    NovelReleaseRowCard(
                        novel = novel,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        onClick = { onOpenNovel(novel) },
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                }
            } else {
                // Trending Now — 2:3 Portrait Cover Carousel with Purple Star Ratings
                if (state.trendingNovels.isNotEmpty()) {
                    item(key = "trending_header") {
                        NovelSectionHeader(
                            title = "Trending Now",
                            actionLabel = "View all",
                            onAction = { viewModel.loadMore() }
                        )
                    }
                    item(key = "trending_carousel") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(state.trendingNovels, key = { "trend_${it.id}" }) { novel ->
                                NovelTrendingPosterCard(
                                    novel = novel,
                                    onClick = { onOpenNovel(novel) }
                                )
                            }
                        }
                    }
                }

                // New Releases — Horizontal Cards with Genre Pills, 2-Line Synopsis & Purple Star Rating
                if (state.newReleases.isNotEmpty()) {
                    item(key = "releases_header") {
                        NovelSectionHeader(
                            title = "New Releases",
                            actionLabel = "View all",
                            onAction = { viewModel.loadMore() }
                        )
                    }
                    items(state.newReleases, key = { "rel_${it.id}" }) { novel ->
                        NovelReleaseRowCard(
                            novel = novel,
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            onClick = { onOpenNovel(novel) },
                            modifier = Modifier.padding(horizontal = 18.dp)
                        )
                    }
                }

                if (state.hasNextPage) {
                    item(key = "novel_load_more") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (state.isLoadingMore) {
                                CircularProgressIndicator(
                                    color = NovelPurpleBright,
                                    modifier = Modifier.size(26.dp),
                                    strokeWidth = 2.5.dp
                                )
                            } else {
                                Text(
                                    text = "Load More Novels",
                                    color = NovelPurpleBright,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(NovelPurple.copy(alpha = 0.14f))
                                        .border(1.dp, NovelPurpleBright.copy(alpha = 0.35f), CircleShape)
                                        .clickable { viewModel.loadMore() }
                                        .padding(horizontal = 20.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        if (showProviderSheet) {
            NovelProviderSelectorSheet(
                plugins = state.installedNovelPlugins,
                selectedSourceId = state.selectedSourceId,
                onSelectSource = { sid ->
                    viewModel.selectSource(sid)
                    showProviderSheet = false
                },
                onManageSources = {
                    showProviderSheet = false
                    onOpenNovelSources()
                },
                onDismiss = { showProviderSheet = false }
            )
        }
    }
}

@Composable
private fun NovelJourneyHeroCard(
    continueEntry: MangaProgressInfo?,
    fallbackNovel: MangaSummary?,
    dotCount: Int,
    activeDot: Int,
    onSelectDot: (Int) -> Unit,
    onContinueClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coverUrl = continueEntry?.coverUrl ?: fallbackNovel?.coverUrl
    val heading = if (continueEntry != null) "Continue Your\nLast Journey" else "Discover Your\nNext World"
    val subtitle = when {
        continueEntry != null -> continueEntry.lastChapterName
            ?.takeIf { it.isNotBlank() }
            ?.let { "${continueEntry.title} • $it" }
            ?: "Stories you love,\njust where you left off."
        fallbackNovel != null -> fallbackNovel.title
        else -> "Stories you love,\njust where you left off."
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(192.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF141126),
                            Color(0xFF28184B),
                            Color(0xFF47216D)
                        )
                    )
                )
                .border(1.dp, Color(0xFF3E2B68).copy(alpha = 0.6f), RoundedCornerShape(22.dp))
                .clickable(onClick = onContinueClick)
        ) {
            if (!coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(0.58f)
                        .align(Alignment.CenterEnd)
                )
            }
            // Smooth atmospheric blend from deep midnight left side into right artwork
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to Color(0xFF0E0C1D),
                            0.46f to Color(0xEC120E24),
                            0.74f to Color(0x66271546),
                            1.0f to Color(0x220E0C1D)
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.68f)
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = heading,
                        color = Color(0xFFF6F4FF),
                        fontFamily = FontFamily.Serif,
                        fontSize = 23.sp,
                        lineHeight = 27.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = subtitle,
                        color = Color(0xFFC2BED6),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF6D28D9), Color(0xFF8B5CF6))
                            )
                        )
                        .clickable(onClick = onContinueClick)
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = if (continueEntry != null) "Continue Reading" else "Start Reading",
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Pagination dots matching screenshot
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(dotCount) { idx ->
                val active = idx == activeDot
                Box(
                    modifier = Modifier
                        .height(5.dp)
                        .width(if (active) 18.dp else 5.dp)
                        .clip(CircleShape)
                        .background(if (active) NovelPurpleBright else Color(0xFF3E3B52))
                        .clickable { onSelectDot(idx) }
                )
            }
        }
    }
}

@Composable
private fun NovelCategoryTile(
    category: NovelCategoryChip,
    selected: Boolean,
    cardBg: Color,
    cardBorder: Color,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val icon: ImageVector = when (category) {
        NovelCategoryChip.ALL -> Icons.Filled.GridView
        NovelCategoryChip.FANTASY -> Icons.Filled.AutoAwesome
        NovelCategoryChip.ROMANCE -> Icons.Outlined.FavoriteBorder
        NovelCategoryChip.ACTION -> Icons.Filled.LocalFireDepartment
        NovelCategoryChip.ADVENTURE -> Icons.Filled.Explore
        NovelCategoryChip.MYSTERY -> Icons.Filled.TheaterComedy
        NovelCategoryChip.SCI_FI -> Icons.Filled.Public
        NovelCategoryChip.MARTIAL_ARTS -> Icons.Filled.SportsMartialArts
        NovelCategoryChip.XIANXIA -> Icons.Filled.Spa
        NovelCategoryChip.COMEDY -> Icons.Filled.SentimentVerySatisfied
        NovelCategoryChip.DRAMA -> Icons.Filled.Theaters
        NovelCategoryChip.HORROR -> Icons.Filled.Warning
        NovelCategoryChip.HISTORICAL -> Icons.Filled.HistoryEdu
        NovelCategoryChip.SLICE_OF_LIFE -> Icons.Filled.Coffee
    }
    val tileBg = if (selected) NovelPurple.copy(alpha = 0.22f) else cardBg
    val tileBorder = if (selected) NovelPurpleBright.copy(alpha = 0.55f) else cardBorder
    val iconTint = if (selected) NovelPurpleBright else colors.textSecondary
    val textTint = if (selected) NovelPurpleBright else colors.textSecondary

    Column(
        modifier = Modifier
            .width(74.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(tileBg)
            .border(1.dp, tileBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = category.label,
            tint = iconTint,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = category.label,
            color = textTint,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun SourceFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) NovelPurpleSoft else colors.surfaceLow)
            .border(
                1.dp,
                if (selected) NovelPurpleBright else colors.borderSubtle,
                CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else colors.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun NovelSectionHeader(
    title: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = colors.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = actionLabel,
            color = NovelPurpleBright,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.clickable(onClick = onAction)
        )
    }
}

@Composable
private fun NovelTrendingPosterCard(
    novel: MangaSummary,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val displayRating = novel.rating ?: syntheticRatingFor(novel.title)

    Column(
        modifier = Modifier
            .width(122.dp)
            .posterReveal()
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF1A1828))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
        ) {
            if (!novel.coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = novel.coverUrl,
                    contentDescription = novel.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF281C48), Color(0xFF141122))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.MenuBook,
                        contentDescription = null,
                        tint = NovelPurpleBright.copy(alpha = 0.7f),
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
        }
        Text(
            text = novel.title,
            color = colors.textPrimary,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = null,
                tint = NovelPurpleBright,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = String.format("%.1f", displayRating),
                color = colors.textSecondary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun NovelReleaseRowCard(
    novel: MangaSummary,
    cardBg: Color,
    cardBorder: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val displayRating = novel.rating ?: syntheticRatingFor(novel.title)
    val tags = remember(novel.id, novel.sourceName, novel.status) {
        buildList {
            add(novel.sourceName.take(14))
            novel.status?.takeIf { it.isNotBlank() }?.let { add(it.take(12)) }
            if (size < 2) add("Web Novel")
        }.take(3)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(11.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(70.dp)
                .height(98.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF1D1A2E))
        ) {
            if (!novel.coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = novel.coverUrl,
                    contentDescription = novel.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.MenuBook,
                        contentDescription = null,
                        tint = NovelPurpleBright,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = novel.title,
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = NovelPurpleBright,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = String.format("%.1f", displayRating),
                        color = NovelPurpleBright,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { tag ->
                    Text(
                        text = tag,
                        color = colors.textSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (colors.isLightTheme) colors.surface else Color(0xFF201E30)
                            )
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = novel.description?.takeIf { it.isNotBlank() }
                    ?: novel.author?.takeIf { it.isNotBlank() }?.let { "By $it • Available via ${novel.sourceName}" }
                    ?: "Available to read cleanly in Kestrel Novel Reader via ${novel.sourceName}.",
                color = colors.textSecondary,
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun syntheticRatingFor(title: String): Double {
    val bucket = abs(title.hashCode()) % 6
    return 4.4 + bucket * 0.1
}

/**
 * Novel Details Screen — cover header, synopsis, genre tags, Start/Continue Reading button,
 * and full sortable chapter list from the LNReader plugin.
 */
@Composable
private fun NovelProviderSelectorSheet(
    plugins: List<MangaExtensionMetadata>,
    selectedSourceId: String?,
    onSelectSource: (String?) -> Unit,
    onManageSources: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KestrelTheme.colors
    var filterQuery by remember { mutableStateOf("") }
    val filteredPlugins = remember(plugins, filterQuery) {
        val q = filterQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) plugins
        else plugins.filter {
            it.name.lowercase(Locale.US).contains(q) || it.lang.lowercase(Locale.US).contains(q)
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(colors.surface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(22.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Novel Providers",
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${plugins.size} installed LNReader plugin${if (plugins.size == 1) "" else "s"}",
                        color = colors.textSecondary,
                        fontSize = 12.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceLow)
                        .border(1.dp, colors.borderSubtle, CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (plugins.size > 5) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceLow)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    BasicTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = colors.textPrimary, fontSize = 13.5.sp),
                        cursorBrush = SolidColor(NovelPurpleBright),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (filterQuery.isBlank()) {
                                Text(
                                    text = "Filter novel providers...",
                                    color = colors.textMuted,
                                    fontSize = 13.5.sp
                                )
                            }
                            inner()
                        }
                    )
                    if (filterQuery.isNotBlank()) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear",
                            tint = colors.textMuted,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { filterQuery = "" }
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item(key = "novel_src_all") {
                    val isSelected = selectedSourceId == null
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) NovelPurple.copy(alpha = 0.18f)
                                else colors.surfaceLow
                            )
                            .border(
                                1.dp,
                                if (isSelected) NovelPurpleBright.copy(alpha = 0.55f) else colors.borderSubtle,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectSource(null) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "All Sources",
                            color = colors.textPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = NovelPurpleBright,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                items(filteredPlugins, key = { it.id }) { ext ->
                    val sid = ext.sources.firstOrNull()?.id ?: ext.id
                    val isSelected = selectedSourceId == sid || selectedSourceId == ext.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) NovelPurple.copy(alpha = 0.18f)
                                else colors.surfaceLow
                            )
                            .border(
                                1.dp,
                                if (isSelected) NovelPurpleBright.copy(alpha = 0.55f) else colors.borderSubtle,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectSource(sid) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = ext.name,
                                color = colors.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (ext.lang.isNotBlank()) {
                                Text(
                                    text = ext.lang.uppercase(Locale.US),
                                    color = colors.textMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = NovelPurpleBright,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(NovelPurple.copy(alpha = 0.16f))
                    .border(1.dp, NovelPurpleBright.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onManageSources)
                    .padding(vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Extension,
                    contentDescription = null,
                    tint = NovelPurpleBright,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Manage Novel Sources",
                    color = NovelPurpleBright,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun NovelDetailsScreen(
    onBack: () -> Unit,
    onReadChapter: (extensionId: String, sourceId: String, novelUrl: String, chapterUrl: String) -> Unit,
    viewModel: NovelDetailsViewModel = hiltViewModel()
) {
    val colors = KestrelTheme.colors
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val canvasBg = if (colors.isLightTheme) colors.canvas else Color(0xFF08070F)
    val cardBg = if (colors.isLightTheme) colors.surfaceLow else Color(0xFF13121E)
    val cardBorder = if (colors.isLightTheme) colors.borderSubtle else Color(0xFF232136)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(canvasBg)
    ) {
        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = NovelPurpleBright)
                }
            }
            state.error != null && state.details == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(text = state.error ?: "Failed to load novel", color = colors.textPrimary, fontSize = 15.sp)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Back",
                            color = colors.textPrimary,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(cardBg)
                                .clickable(onClick = onBack)
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                        Text(
                            text = "Retry",
                            color = Color.White,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(NovelPurpleSoft)
                                .clickable { viewModel.load() }
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }
                }
            }
            state.details != null -> {
                val details = state.details!!
                val chapters = remember(details.chapters, state.sortDescending) {
                    if (state.sortDescending) details.chapters.reversed() else details.chapters
                }
                val resumeChapter = remember(details.chapters, state.progress) {
                    val lastId = state.progress?.lastChapterId
                    details.chapters.firstOrNull { it.url == lastId || it.id == lastId }
                        ?: details.chapters.firstOrNull()
                }
                val readIds = state.progress?.readChapterIds.orEmpty()

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding(),
                    contentPadding = PaddingValues(bottom = 48.dp)
                ) {
                    item(key = "novel_detail_top") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = colors.textPrimary
                                )
                            }
                            IconButton(onClick = { viewModel.toggleFavorite() }) {
                                Icon(
                                    imageVector = if (details.isFavorite) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                    contentDescription = "Save Novel",
                                    tint = if (details.isFavorite) NovelPurpleBright else colors.textPrimary
                                )
                            }
                        }
                    }

                    item(key = "novel_detail_hero") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(114.dp)
                                    .height(164.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color(0xFF1D1A2E))
                            ) {
                                if (!details.summary.coverUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = details.summary.coverUrl,
                                        contentDescription = details.summary.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = details.summary.title,
                                    color = colors.textPrimary,
                                    fontFamily = FontFamily.Serif,
                                    fontSize = 21.sp,
                                    lineHeight = 26.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                details.summary.author?.takeIf { it.isNotBlank() }?.let { author ->
                                    Text(
                                        text = "by $author",
                                        color = colors.textSecondary,
                                        fontSize = 13.sp
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = details.summary.sourceName,
                                        color = NovelPurpleBright,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(NovelPurple.copy(alpha = 0.16f))
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                    details.summary.status?.takeIf { it.isNotBlank() }?.let { st ->
                                        Text(
                                            text = st,
                                            color = colors.textSecondary,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }
                                if (resumeChapter != null) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 4.dp)
                                            .clip(CircleShape)
                                            .background(NovelPurpleSoft)
                                            .clickable {
                                                onReadChapter(
                                                    viewModel.extensionId,
                                                    viewModel.sourceId,
                                                    viewModel.novelUrl,
                                                    resumeChapter.url
                                                )
                                            }
                                            .padding(horizontal = 18.dp, vertical = 10.dp)
                                    ) {
                                        Text(
                                            text = if (state.progress?.lastChapterId != null) {
                                                "Continue Reading"
                                            } else {
                                                "Start Reading"
                                            },
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!details.description.isNullOrBlank()) {
                        item(key = "novel_detail_synopsis") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 18.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(cardBg)
                                    .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Synopsis",
                                    color = colors.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = details.description.orEmpty(),
                                    color = colors.textSecondary,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        }
                    }

                    if (details.genres.isNotEmpty()) {
                        item(key = "novel_detail_genres") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(details.genres, key = { it }) { genre ->
                                    Text(
                                        text = genre,
                                        color = colors.textSecondary,
                                        fontSize = 11.5.sp,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(cardBg)
                                            .border(1.dp, cardBorder, CircleShape)
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                        }
                    }

                    item(key = "novel_chapters_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Chapters (${chapters.size})",
                                color = colors.textPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(cardBg)
                                    .border(1.dp, cardBorder, CircleShape)
                                    .clickable { viewModel.toggleChapterSort() }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SwapVert,
                                    contentDescription = "Sort Chapters",
                                    tint = NovelPurpleBright,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (state.sortDescending) "Newest" else "Oldest",
                                    color = colors.textPrimary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    items(chapters, key = { it.id }) { chapter ->
                        val isRead = chapter.id in readIds || chapter.url in readIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(cardBg)
                                .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                                .clickable {
                                    onReadChapter(
                                        viewModel.extensionId,
                                        viewModel.sourceId,
                                        viewModel.novelUrl,
                                        chapter.url
                                    )
                                }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = chapter.name,
                                    color = if (isRead) colors.textMuted else colors.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isRead) {
                                Text(
                                    text = "Read",
                                    color = NovelPurpleBright,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
