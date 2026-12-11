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
import kotlin.math.roundToInt
import java.util.Date
import java.text.SimpleDateFormat
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.foundation.lazy.rememberLazyListState
import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.viewinterop.AndroidView
import com.kestrel.core.network.KestrelCookieJar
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
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.MangaProgressInfo
import com.kestrel.domain.model.MangaSummary
import kotlin.math.abs

private val NovelAccent: Color @Composable get() = KestrelTheme.colors.accent
private val NovelAccentBright: Color @Composable get() = KestrelTheme.colors.accent
private val NovelAccentSoft: Color @Composable get() = KestrelTheme.colors.accent
private val NovelOnAccent: Color @Composable get() = KestrelTheme.colors.onAccent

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
    var showProviderSheet by remember { mutableStateOf(false) }
    var webViewSolverUrl by remember { mutableStateOf<String?>(null) }

    val activeWebViewUrl = remember(state.selectedSourceId, state.installedNovelPlugins, state.error) {
        val selectedPlugin = state.selectedSourceId?.let { sel ->
            state.installedNovelPlugins.firstOrNull { ext ->
                ext.id == sel || ext.sources.any { it.id == sel }
            }
        }
        val selectedBase = selectedPlugin?.sources
            ?.firstOrNull { it.baseUrl.startsWith("http", ignoreCase = true) }
            ?.baseUrl
            ?.trim()
        val errorUrl = state.error?.let { msg ->
            Regex("""https?://[^\s)"'>]+""").find(msg)?.value
        }
        val fallbackBase = state.installedNovelPlugins
            .asSequence()
            .flatMap { it.sources.asSequence() }
            .map { it.baseUrl.trim() }
            .firstOrNull { it.startsWith("http", ignoreCase = true) }
        selectedBase ?: errorUrl ?: fallbackBase
    }

    val canvasBg = colors.canvas
    val cardBg = colors.surfaceLow
    val cardBorder = colors.borderSubtle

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
            // Echo-inspired Editorial Header (Light & Dark Mode safe)
            item(key = "novel_top_bar") {
                val activeNovelSourceLabel = remember(state.selectedSourceId, state.installedNovelPlugins) {
                    val sel = state.selectedSourceId
                    if (sel.isNullOrBlank()) {
                        if (state.installedNovelPlugins.isNotEmpty()) {
                            "All Sources (${state.installedNovelPlugins.size})"
                        } else {
                            "No Sources"
                        }
                    } else {
                        state.installedNovelPlugins.firstOrNull { ext ->
                            ext.id == sel || ext.sources.any { it.id == sel }
                        }?.name ?: "Selected Source"
                    }
                }
                val orbBg = if (colors.isLightTheme) colors.surfaceLow else Color.White.copy(alpha = 0.09f)
                val orbBorder = colors.borderSubtle
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Novels",
                                color = colors.textPrimary,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(orbBg)
                                    .border(1.dp, orbBorder, CircleShape)
                                    .clickable { showProviderSheet = true }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (state.installedNovelPlugins.isNotEmpty()) NovelAccentBright
                                            else colors.textMuted
                                        )
                                )
                                Text(
                                    text = activeNovelSourceLabel,
                                    color = colors.textSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Filled.KeyboardArrowDown,
                                    contentDescription = "Switch Novel Provider",
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                    tint = if (showSearchBar) NovelAccentBright else colors.textPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            if (activeWebViewUrl != null) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(orbBg)
                                        .border(1.dp, orbBorder, CircleShape)
                                        .clickable { webViewSolverUrl = activeWebViewUrl },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Public,
                                        contentDescription = "Open Source in WebView",
                                        tint = colors.textPrimary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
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
                                    tint = if (state.selectedSourceId != null) NovelAccentBright else colors.textPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }

                    // Echo-style horizontal Genre filter pills
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(NovelCategoryChip.entries, key = { "novel_genre_${it.name}" }) { genre ->
                            val isSelected = state.selectedCategory == genre
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (isSelected) NovelAccent else orbBg)
                                    .border(
                                        1.dp,
                                        if (isSelected) NovelAccentBright else orbBorder,
                                        CircleShape
                                    )
                                    .clickable { viewModel.selectCategory(genre) }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = genre.label,
                                    color = if (isSelected) Color.White else colors.textPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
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
                            .border(1.dp, NovelAccentBright.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = NovelAccentBright,
                            modifier = Modifier.size(18.dp)
                        )
                        BasicTextField(
                            value = state.query,
                            onValueChange = viewModel::onQueryChanged,
                            singleLine = true,
                            textStyle = TextStyle(color = colors.textPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(NovelAccentBright),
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
                                color = NovelOnAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(NovelAccentSoft)
                                    .clickable { viewModel.submitSearch() }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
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
                                .background(NovelAccent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MenuBook,
                                contentDescription = null,
                                tint = NovelAccentBright,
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
                            text = "LNReader, Legado, IReader, AnymeX Novel, and Tsundoku repositories are available in Settings → Novels & Manga. Install any novel source to start reading.",
                            color = colors.textSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(NovelAccentSoft)
                                .clickable(onClick = onOpenNovelSources)
                                .padding(horizontal = 22.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = "Install Novel Sources",
                                color = NovelOnAccent,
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
                        CircularProgressIndicator(color = NovelAccentBright)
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
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Retry",
                                color = NovelOnAccent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(NovelAccentSoft)
                                    .clickable { viewModel.refresh() }
                                    .padding(horizontal = 18.dp, vertical = 8.dp)
                            )
                            Text(
                                text = "Switch Source",
                                color = colors.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceHigh)
                                    .border(1.dp, cardBorder, CircleShape)
                                    .clickable { showProviderSheet = true }
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        if (activeWebViewUrl != null) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceHigh)
                                    .border(1.dp, NovelAccentBright.copy(alpha = 0.55f), CircleShape)
                                    .clickable { webViewSolverUrl = activeWebViewUrl }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Public,
                                    contentDescription = null,
                                    tint = NovelAccentBright,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Open in WebView",
                                    color = colors.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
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
            } else if (state.query.isNotBlank() && state.searchResults.isEmpty()) {
                item(key = "novel_search_empty") {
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
                            text = "No novels matched \"${state.query}\"",
                            color = colors.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Clear Search",
                                color = NovelOnAccent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(NovelAccentSoft)
                                    .clickable { viewModel.onQueryChanged("") }
                                    .padding(horizontal = 18.dp, vertical = 8.dp)
                            )
                            Text(
                                text = "Switch Source",
                                color = colors.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceHigh)
                                    .border(1.dp, cardBorder, CircleShape)
                                    .clickable { showProviderSheet = true }
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            } else if (state.trendingNovels.isEmpty() && state.newReleases.isEmpty()) {
                item(key = "novel_empty_catalog") {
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
                            text = "No novels loaded from the active source yet.",
                            color = colors.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Retry",
                                color = NovelOnAccent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(NovelAccentSoft)
                                    .clickable { viewModel.refresh() }
                                    .padding(horizontal = 18.dp, vertical = 8.dp)
                            )
                            Text(
                                text = "Switch Source",
                                color = colors.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceHigh)
                                    .border(1.dp, cardBorder, CircleShape)
                                    .clickable { showProviderSheet = true }
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                        if (activeWebViewUrl != null) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceHigh)
                                    .border(1.dp, NovelAccentBright.copy(alpha = 0.55f), CircleShape)
                                    .clickable { webViewSolverUrl = activeWebViewUrl }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Public,
                                    contentDescription = null,
                                    tint = NovelAccentBright,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Open in WebView",
                                    color = colors.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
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
                                    color = NovelAccentBright,
                                    modifier = Modifier.size(26.dp),
                                    strokeWidth = 2.5.dp
                                )
                            } else {
                                Text(
                                    text = "Load More Novels",
                                    color = NovelAccentBright,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(NovelAccent.copy(alpha = 0.14f))
                                        .border(1.dp, NovelAccentBright.copy(alpha = 0.35f), CircleShape)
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
        val targetWebViewUrl = webViewSolverUrl
        if (targetWebViewUrl != null) {
            NovelWebViewSolverDialog(
                initialUrl = targetWebViewUrl,
                onDoneAndReload = {
                    webViewSolverUrl = null
                    viewModel.refresh()
                },
                onDismiss = { webViewSolverUrl = null }
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun NovelWebViewSolverDialog(
    initialUrl: String,
    onDoneAndReload: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KestrelTheme.colors
    var currentUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun syncCookiesAndUa(view: WebView?, loadedUrl: String? = null) {
        val ua = runCatching { view?.settings?.userAgentString }.getOrNull()
        if (!ua.isNullOrBlank()) {
            KestrelCookieJar.defaultWebViewUserAgent = ua
        }
        val target = loadedUrl?.takeIf { it.startsWith("http", ignoreCase = true) } ?: currentUrl
        KestrelCookieJar.syncFromWebView(target, ua)
        if (target != initialUrl) {
            KestrelCookieJar.syncFromWebView(initialUrl, ua)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                syncCookiesAndUa(webViewRef)
                webViewRef?.stopLoading()
                webViewRef?.destroy()
                webViewRef = null
            }
        }
    }

    Dialog(
        onDismissRequest = {
            syncCookiesAndUa(webViewRef)
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceLow)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = {
                        syncCookiesAndUa(webViewRef)
                        onDismiss()
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close WebView",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Verify in WebView",
                        color = colors.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = currentUrl,
                        color = colors.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = { webViewRef?.reload() },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Reload",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = "Done",
                    color = NovelOnAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(NovelAccentSoft)
                        .clickable {
                            syncCookiesAndUa(webViewRef)
                            onDoneAndReload()
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            HorizontalDivider(color = colors.borderSubtle, thickness = 0.8.dp)
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = { ctx ->
                    val cm = runCatching { CookieManager.getInstance() }.getOrNull()
                    runCatching { cm?.setAcceptCookie(true) }
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.loadsImagesAutomatically = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        runCatching { cm?.setAcceptThirdPartyCookies(this, true) }
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                if (!url.isNullOrBlank()) {
                                    currentUrl = url
                                }
                                syncCookiesAndUa(view, url)
                            }
                        }
                        webViewRef = this
                        loadUrl(initialUrl)
                    }
                }
            )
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
    val tileBg = if (selected) NovelAccent.copy(alpha = 0.22f) else cardBg
    val tileBorder = if (selected) NovelAccentBright.copy(alpha = 0.55f) else cardBorder
    val iconTint = if (selected) NovelAccentBright else colors.textSecondary
    val textTint = if (selected) NovelAccentBright else colors.textSecondary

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
            .background(if (selected) NovelAccentSoft else colors.surfaceLow)
            .border(
                1.dp,
                if (selected) NovelAccentBright else colors.borderSubtle,
                CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            color = if (selected) NovelOnAccent else colors.textSecondary,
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
            color = NovelAccentBright,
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
                .background(KestrelTheme.colors.surface)
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
        ) {
            val cardReq = rememberKestrelImageRequest(
                url = novel.coverUrl,
                headers = novel.coverHeaders,
                width = 320,
                height = 460
            )
            if (cardReq != null) {
                AsyncImage(
                    model = cardReq,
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
                                listOf(KestrelTheme.colors.surfaceHigh, KestrelTheme.colors.surfaceLow)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.MenuBook,
                        contentDescription = null,
                        tint = NovelAccentBright.copy(alpha = 0.7f),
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
                tint = NovelAccentBright,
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
            .posterReveal()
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
                .background(KestrelTheme.colors.surface)
        ) {
            val cardReq = rememberKestrelImageRequest(
                url = novel.coverUrl,
                headers = novel.coverHeaders,
                width = 320,
                height = 460
            )
            if (cardReq != null) {
                AsyncImage(
                    model = cardReq,
                    contentDescription = novel.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.MenuBook,
                        contentDescription = null,
                        tint = NovelAccentBright,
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
                        tint = NovelAccentBright,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = String.format("%.1f", displayRating),
                        color = NovelAccentBright,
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
                                colors.surface
                            )
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = novel.description?.takeIf { it.isNotBlank() }
                    ?: novel.author?.takeIf { it.isNotBlank() }?.let { "By $it • Available via ${novel.sourceName}" }
                    ?: "Available to read cleanly in Kizaku Novel Reader via ${novel.sourceName}.",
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
            it.name.lowercase(Locale.US).contains(q) ||
                it.lang.lowercase(Locale.US).contains(q) ||
                it.pluginKind.badge.lowercase(Locale.US).contains(q)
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
                        text = "${plugins.size} installed novel source${if (plugins.size == 1) "" else "s"}",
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
                        cursorBrush = SolidColor(NovelAccentBright),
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
                                if (isSelected) NovelAccent.copy(alpha = 0.18f)
                                else colors.surfaceLow
                            )
                            .border(
                                1.dp,
                                if (isSelected) NovelAccentBright.copy(alpha = 0.55f) else colors.borderSubtle,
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
                                tint = NovelAccentBright,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                items(filteredPlugins, key = { it.id }) { ext ->
                    val isSelected = selectedSourceId == ext.id ||
                        ext.sources.any { it.id == selectedSourceId }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) NovelAccent.copy(alpha = 0.18f)
                                else colors.surfaceLow
                            )
                            .border(
                                1.dp,
                                if (isSelected) NovelAccentBright.copy(alpha = 0.55f) else colors.borderSubtle,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectSource(ext.id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = ext.name,
                                    color = colors.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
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
                            Text(
                                text = ext.pluginKind.badge,
                                color = if (isSelected) NovelAccentBright else colors.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = NovelAccentBright,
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
                    .background(NovelAccent.copy(alpha = 0.16f))
                    .border(1.dp, NovelAccentBright.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onManageSources)
                    .padding(vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Extension,
                    contentDescription = null,
                    tint = NovelAccentBright,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Manage Novel Sources",
                    color = NovelAccentBright,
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var synopsisExpanded by rememberSaveable { mutableStateOf(false) }
    var showUnreadOnly by rememberSaveable { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showContinueDropdown by remember { mutableStateOf(false) }
    var selectedDockTab by rememberSaveable { mutableIntStateOf(0) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = NovelAccent)
                }
            }
            state.details == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = state.error ?: "Failed to load novel details",
                        color = colors.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.surfaceLow)
                                .border(1.dp, colors.borderSubtle, CircleShape)
                                .clickable(onClick = onBack)
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text("Back", color = colors.textPrimary, fontSize = 13.sp)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(NovelAccent)
                                .clickable { viewModel.load() }
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text("Retry", color = NovelOnAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            else -> {
                val details = state.details!!
                val readIds = state.progress?.readChapterIds.orEmpty()
                val sortedChapters = remember(details.chapters, state.sortDescending) {
                    if (state.sortDescending) details.chapters.reversed() else details.chapters
                }
                val filteredChapters = remember(sortedChapters, showUnreadOnly, readIds) {
                    if (!showUnreadOnly) sortedChapters
                    else sortedChapters.filter { ch -> ch.id !in readIds && ch.url !in readIds }
                }
                val readCount = remember(details.chapters, readIds) {
                    details.chapters.count { it.id in readIds || it.url in readIds }
                }
                val totalChapters = details.chapters.size
                val overallProgressFraction = remember(readCount, totalChapters, state.progress) {
                    when {
                        totalChapters > 0 && readCount > 0 ->
                            (readCount.toFloat() / totalChapters.toFloat()).coerceIn(0f, 1f)
                        state.progress != null && state.progress!!.totalPages > 0 ->
                            ((state.progress!!.lastPageRead + 1).toFloat() / state.progress!!.totalPages.toFloat()).coerceIn(0f, 1f)
                        else -> 0f
                    }
                }
                val overallPercent = (overallProgressFraction * 100f).roundToInt()

                val resumeChapter = remember(details.chapters, state.progress) {
                    val lastId = state.progress?.lastChapterId
                    details.chapters.firstOrNull { it.id == lastId }
                        ?: details.chapters.firstOrNull { it.id !in readIds && it.url !in readIds }
                        ?: details.chapters.firstOrNull()
                }
                val firstChapter = remember(details.chapters) { details.chapters.firstOrNull() }
                val latestChapter = remember(details.chapters) { details.chapters.lastOrNull() }
                val estimatedMinutesLeft = remember(totalChapters, readCount) {
                    ((totalChapters - readCount).coerceAtLeast(0)) * 5
                }
                val accentBlue = EditorialBlueAccent

                EditorialDetailBackdrop(
                    coverUrl = details.summary.coverUrl,
                    headers = details.summary.coverHeaders
                )

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 148.dp)
                ) {
                    // 1. Top Floating Action Bar
                    item(key = "novel_top_bar") {
                        EditorialDetailTopBar(
                            onBack = onBack,
                            onShare = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, details.summary.title)
                                    putExtra(Intent.EXTRA_TEXT, "${details.summary.title}\n${details.summary.url}")
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share novel"))
                            },
                            secondaryIcon = Icons.Outlined.Refresh,
                            secondaryContentDescription = "Refresh novel",
                            onSecondaryClick = { viewModel.load() },
                            overflowExpanded = showOverflowMenu,
                            onOverflowExpandedChange = { showOverflowMenu = it },
                            overflowContent = {
                                DropdownMenuItem(
                                    text = { Text("Refresh chapters") },
                                    leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.load()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (state.sortDescending) "Sort oldest first" else "Sort newest first") },
                                    leadingIcon = { Icon(Icons.Outlined.SwapVert, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.toggleChapterSort()
                                    }
                                )
                            }
                        )
                    }

                    // 2. Hero Identity Section (Cover + Title + Source/Tracking Pills + Quick Actions)
                    item(key = "novel_hero") {
                        EditorialDetailHero(
                            title = details.summary.title,
                            coverUrl = details.summary.coverUrl,
                            coverHeaders = details.summary.coverHeaders,
                            formatBadge = "NOVEL",
                            rating = details.summary.rating,
                            sourceName = details.summary.sourceName,
                            trackingLabel = if (state.progress?.lastChapterId != null) {
                                "Reading • $overallPercent%"
                            } else {
                                "Light Novel"
                            },
                            isFavorite = details.isFavorite,
                            statusPillLabel = when {
                                details.isFavorite && state.progress?.lastChapterId != null -> "Reading"
                                details.isFavorite -> "In Library"
                                else -> "Add"
                            },
                            onSourceClick = { viewModel.load() },
                            onTrackingClick = {
                                scope.launch { listState.animateScrollToItem(3) }
                            },
                            onJumpToChapters = {
                                selectedDockTab = 0
                                scope.launch { listState.animateScrollToItem(5) }
                            },
                            onToggleFavorite = { viewModel.toggleFavorite() }
                        )
                    }

                    // 3. Full-Width "Continue reading" CTA + Chapter Jump Dropdown
                    if (resumeChapter != null) {
                        item(key = "novel_cta") {
                            EditorialContinueCtaRow(
                                isResuming = state.progress?.lastChapterId != null,
                                chapterLabel = resumeChapter.name,
                                onPrimaryClick = {
                                    onReadChapter(
                                        viewModel.extensionId,
                                        viewModel.sourceId,
                                        viewModel.novelUrl,
                                        resumeChapter.url
                                    )
                                },
                                dropdownExpanded = showContinueDropdown,
                                onDropdownExpandedChange = { showContinueDropdown = it },
                                dropdownContent = {
                                    if (firstChapter != null) {
                                        DropdownMenuItem(
                                            text = { Text("First chapter (${firstChapter.name})") },
                                            onClick = {
                                                showContinueDropdown = false
                                                onReadChapter(
                                                    viewModel.extensionId,
                                                    viewModel.sourceId,
                                                    viewModel.novelUrl,
                                                    firstChapter.url
                                                )
                                            }
                                        )
                                    }
                                    if (latestChapter != null) {
                                        DropdownMenuItem(
                                            text = { Text("Latest chapter (${latestChapter.name})") },
                                            onClick = {
                                                showContinueDropdown = false
                                                onReadChapter(
                                                    viewModel.extensionId,
                                                    viewModel.sourceId,
                                                    viewModel.novelUrl,
                                                    latestChapter.url
                                                )
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(if (state.sortDescending) "Sort oldest first" else "Sort newest first") },
                                        onClick = {
                                            showContinueDropdown = false
                                            viewModel.toggleChapterSort()
                                        }
                                    )
                                }
                            )
                        }
                    }

                    // 4. Frosted Metadata & Progress Card
                    item(key = "novel_metadata_card") {
                        val authorText = details.summary.author?.takeIf { it.isNotBlank() }
                            ?: details.artist?.takeIf { it.isNotBlank() }
                            ?: "Unknown author"
                        val statusText = details.summary.status?.takeIf { it.isNotBlank() } ?: "Ongoing"
                        val timeText = if (estimatedMinutesLeft > 0) {
                            "About $estimatedMinutesLeft min left"
                        } else {
                            details.summary.sourceName
                        }
                        EditorialMetadataProgressCard(
                            author = authorText,
                            status = statusText,
                            formatLabel = "Novel",
                            chapterRatio = "$readCount/$totalChapters",
                            secondaryMetaIcon = Icons.Outlined.Schedule,
                            secondaryMetaLabel = timeText,
                            progressFraction = overallProgressFraction,
                            progressPercent = overallPercent,
                            onChaptersRatioClick = {
                                selectedDockTab = 0
                                scope.launch { listState.animateScrollToItem(5) }
                            }
                        )
                    }

                    // 5. Expandable Description Card + Genre Chips
                    item(key = "novel_description_card") {
                        EditorialDescriptionCard(
                            description = details.description ?: details.summary.description,
                            genres = details.genres,
                            expanded = synopsisExpanded,
                            onToggleExpand = { synopsisExpanded = !synopsisExpanded }
                        )
                    }

                    // 6. Clean Chapters Card Header
                    item(key = "novel_chapters_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(top = 12.dp)
                                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                                .background(colors.surfaceLow)
                                .border(
                                    width = 1.dp,
                                    color = colors.borderSubtle,
                                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                                )
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Chapters",
                                        color = colors.textPrimary,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(colors.surface)
                                            .padding(horizontal = 9.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "${filteredChapters.size}",
                                            color = colors.textSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { viewModel.toggleChapterSort() },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.SwapVert,
                                        contentDescription = "Sort Chapters",
                                        tint = accentBlue,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (!showUnreadOnly) accentBlue else colors.surface)
                                        .border(
                                            1.dp,
                                            if (!showUnreadOnly) accentBlue else colors.borderSubtle,
                                            CircleShape
                                        )
                                        .clickable { showUnreadOnly = false }
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = "All",
                                        color = if (!showUnreadOnly) Color.White else colors.textSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (showUnreadOnly) accentBlue else colors.surface)
                                        .border(
                                            1.dp,
                                            if (showUnreadOnly) accentBlue else colors.borderSubtle,
                                            CircleShape
                                        )
                                        .clickable { showUnreadOnly = !showUnreadOnly }
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = "Unread",
                                        color = if (showUnreadOnly) Color.White else colors.textSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    if (filteredChapters.isEmpty()) {
                        item(key = "novel_chapters_empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp))
                                    .background(colors.surfaceLow)
                                    .border(
                                        1.dp,
                                        colors.borderSubtle,
                                        RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
                                    )
                                    .padding(28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No chapters available",
                                    color = colors.textSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    } else {
                        items(
                            count = filteredChapters.size,
                            key = { i -> filteredChapters[i].id }
                        ) { i ->
                            val chapter = filteredChapters[i]
                            val isLast = i == filteredChapters.lastIndex
                            val isRead = chapter.id in readIds || chapter.url in readIds
                            val isCurrent = chapter.id == state.progress?.lastChapterId
                            val dateLabel = remember(chapter.dateUploadEpochMs) {
                                if (chapter.dateUploadEpochMs > 0L) {
                                    SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(chapter.dateUploadEpochMs))
                                } else null
                            }
                            val rowShape = if (isLast) {
                                RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
                            } else {
                                RoundedCornerShape(0.dp)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .clip(rowShape)
                                    .background(colors.surfaceLow)
                                    .border(0.5.dp, colors.borderSubtle.copy(alpha = 0.55f), rowShape)
                                    .clickable {
                                        onReadChapter(
                                            viewModel.extensionId,
                                            viewModel.sourceId,
                                            viewModel.novelUrl,
                                            chapter.url
                                        )
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = chapter.name,
                                            color = when {
                                                isCurrent -> accentBlue
                                                isRead -> colors.textMuted
                                                else -> colors.textPrimary
                                            },
                                            fontSize = 15.sp,
                                            fontWeight = if (isRead && !isCurrent) FontWeight.Normal else FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (dateLabel != null) {
                                            Text(
                                                text = dateLabel,
                                                color = colors.textMuted,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    when {
                                        isCurrent -> {
                                            Text(
                                                text = if (overallPercent > 0) "$overallPercent%" else "Reading",
                                                color = accentBlue,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        isRead -> {
                                            Text(
                                                text = "Read",
                                                color = colors.textMuted,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                                if (!isLast) {
                                    HorizontalDivider(
                                        color = colors.borderSubtle.copy(alpha = 0.6f),
                                        thickness = 0.6.dp,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Floating Dock matching Manga Detail screen
                EditorialFloatingBottomDock(
                    selectedTab = selectedDockTab,
                    onSelectTab = { tab ->
                        selectedDockTab = tab
                        scope.launch {
                            when (tab) {
                                0 -> listState.animateScrollToItem(5)
                                1 -> listState.animateScrollToItem(0)
                                else -> listState.animateScrollToItem(4)
                            }
                        }
                    },
                    continueLabel = if (state.progress?.lastChapterId != null) "Continue" else "Read",
                    canContinue = resumeChapter != null,
                    onContinueClick = {
                        resumeChapter?.let { ch ->
                            onReadChapter(
                                viewModel.extensionId,
                                viewModel.sourceId,
                                viewModel.novelUrl,
                                ch.url
                            )
                        }
                    },
                    onContinueMenuClick = { showContinueDropdown = true },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}
