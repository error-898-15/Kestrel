// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.manga

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.EmptyStateView
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaSummary
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val DetailsBg: Color @Composable get() = KestrelTheme.colors.canvas
private val DetailsCard: Color @Composable get() = KestrelTheme.colors.surfaceLow
private val DetailsCardElevated: Color @Composable get() = KestrelTheme.colors.surface
private val DetailsAccent: Color @Composable get() = KestrelTheme.colors.accent
private val DetailsOnAccent: Color @Composable get() = KestrelTheme.colors.onAccent
private val DetailsTextPrimary: Color @Composable get() = KestrelTheme.colors.textPrimary
private val DetailsTextMuted: Color @Composable get() = KestrelTheme.colors.textSecondary
private val DetailsBorder: Color @Composable get() = KestrelTheme.colors.borderSubtle
internal val EditorialBlueAccent: Color = Color(0xFF0A84FF)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MangaDetailsScreen(
    onBack: () -> Unit,
    onReadChapter: (extensionId: String, sourceId: String, mangaUrl: String, chapterUrl: String) -> Unit,
    onOpenManga: (MangaSummary) -> Unit = {},
    viewModel: MangaDetailsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var selectedSection by rememberSaveable { mutableIntStateOf(0) } // 0 = Chapters, 1 = Overview, 2 = Related
    var showDownloadedOnly by rememberSaveable { mutableStateOf(false) }
    var showUnreadOnly by rememberSaveable { mutableStateOf(false) }
    var sortDescending by rememberSaveable { mutableStateOf(true) }
    var synopsisExpanded by rememberSaveable { mutableStateOf(false) }
    var showWrongTitleSheet by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showContinueDropdown by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DetailsBg)
    ) {
        val details = state.details
        when {
            state.isLoading -> {
                CircularProgressIndicator(
                    color = DetailsAccent,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            details == null -> {
                EmptyStateView(
                    icon = Icons.Outlined.ErrorOutline,
                    title = "Failed to load manga",
                    description = state.error ?: "Unable to fetch details from this source.",
                    actionLabel = "Retry",
                    onAction = viewModel::load
                )
            }
            else -> {
                val sortedChapters = remember(details.chapters, sortDescending) {
                    if (sortDescending) details.chapters else details.chapters.reversed()
                }
                val filteredChapters = remember(
                    sortedChapters,
                    showDownloadedOnly,
                    showUnreadOnly,
                    state.downloadedChapterIds
                ) {
                    sortedChapters.filter { ch ->
                        val okDl = !showDownloadedOnly || ch.id in state.downloadedChapterIds
                        val okUnread = !showUnreadOnly || !ch.isRead
                        okDl && okUnread
                    }
                }
                val readCount = remember(details.chapters) { details.chapters.count { it.isRead } }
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
                        ?: details.chapters.lastOrNull { !it.isRead }
                        ?: details.chapters.lastOrNull()
                }
                val firstChapter = remember(details.chapters) { details.chapters.lastOrNull() }
                val latestChapter = remember(details.chapters) { details.chapters.firstOrNull() }

                val estimatedMinutesLeft = remember(totalChapters, readCount) {
                    val remaining = (totalChapters - readCount).coerceAtLeast(0)
                    remaining * 4
                }

                // Ambient blurred cover backdrop across the top hero
                EditorialDetailBackdrop(
                    coverUrl = details.summary.coverUrl,
                    headers = details.summary.coverHeaders
                )

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 148.dp)
                ) {
                    // 1. Top Floating Action Bar (< | [Share | Download | More])
                    item(key = "top_bar") {
                        EditorialDetailTopBar(
                            onBack = onBack,
                            onShare = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, details.summary.title)
                                    putExtra(Intent.EXTRA_TEXT, "${details.summary.title}\n${details.summary.url}")
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share manga"))
                            },
                            secondaryIcon = Icons.Outlined.Download,
                            secondaryContentDescription = "Download all chapters",
                            onSecondaryClick = viewModel::downloadAllChapters,
                            overflowExpanded = showOverflowMenu,
                            onOverflowExpandedChange = { showOverflowMenu = it },
                            overflowContent = {
                                DropdownMenuItem(
                                    text = { Text("Wrong title / Switch source") },
                                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showWrongTitleSheet = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Refresh details") },
                                    leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.load()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Download all chapters") },
                                    leadingIcon = { Icon(Icons.Outlined.Download, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.downloadAllChapters()
                                    }
                                )
                            }
                        )
                    }

                    // 2. Hero Identity Section (Cover + Title + Source/Tracking Pills + Quick Actions)
                    item(key = "hero_identity") {
                        EditorialDetailHero(
                            title = details.summary.title,
                            coverUrl = details.summary.coverUrl,
                            coverHeaders = details.summary.coverHeaders,
                            formatBadge = "MANGA",
                            rating = details.summary.rating,
                            sourceName = details.summary.sourceName,
                            trackingLabel = if (state.progress?.lastChapterId != null) {
                                "Reading • $overallPercent%"
                            } else {
                                "Tracking & info"
                            },
                            isFavorite = details.isFavorite,
                            statusPillLabel = when {
                                details.isFavorite && state.progress?.lastChapterId != null -> "Reading"
                                details.isFavorite -> "In Library"
                                else -> "Add"
                            },
                            onSourceClick = { showWrongTitleSheet = true },
                            onTrackingClick = {
                                scope.launch { listState.animateScrollToItem(3) }
                            },
                            onJumpToChapters = {
                                selectedSection = 0
                                scope.launch { listState.animateScrollToItem(5) }
                            },
                            onToggleFavorite = viewModel::toggleFavorite
                        )
                    }

                    // 3. Primary Full-Width "Continue reading" CTA + Dropdown Circle
                    if (resumeChapter != null) {
                        item(key = "primary_cta") {
                            EditorialContinueCtaRow(
                                isResuming = state.progress?.lastChapterId != null,
                                chapterLabel = resumeChapter.name,
                                onPrimaryClick = {
                                    onReadChapter(
                                        viewModel.extensionId,
                                        viewModel.sourceId,
                                        viewModel.mangaUrl,
                                        resumeChapter.url
                                    )
                                },
                                dropdownExpanded = showContinueDropdown,
                                onDropdownExpandedChange = { showContinueDropdown = it },
                                dropdownContent = {
                                    if (firstChapter != null) {
                                        DropdownMenuItem(
                                            text = { Text("Start from first (${firstChapter.name})") },
                                            onClick = {
                                                showContinueDropdown = false
                                                onReadChapter(
                                                    viewModel.extensionId,
                                                    viewModel.sourceId,
                                                    viewModel.mangaUrl,
                                                    firstChapter.url
                                                )
                                            }
                                        )
                                    }
                                    if (latestChapter != null) {
                                        DropdownMenuItem(
                                            text = { Text("Latest (${latestChapter.name})") },
                                            onClick = {
                                                showContinueDropdown = false
                                                onReadChapter(
                                                    viewModel.extensionId,
                                                    viewModel.sourceId,
                                                    viewModel.mangaUrl,
                                                    latestChapter.url
                                                )
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(if (sortDescending) "Sort oldest first" else "Sort newest first") },
                                        onClick = {
                                            showContinueDropdown = false
                                            sortDescending = !sortDescending
                                        }
                                    )
                                }
                            )
                        }
                    }

                    // 4. Frosted Metadata & Progress Card (2-column info + progress bar & %)
                    item(key = "metadata_card") {
                        val authorText = details.summary.author?.takeIf { it.isNotBlank() }
                            ?: details.artist?.takeIf { it.isNotBlank() }
                            ?: "Unknown author"
                        val statusText = details.summary.status?.takeIf { it.isNotBlank() } ?: "Ongoing"
                        val bottomLeftLabel = if (state.downloadedChapterIds.isNotEmpty()) {
                            "${state.downloadedChapterIds.size} downloaded"
                        } else if (estimatedMinutesLeft > 0) {
                            "About $estimatedMinutesLeft min left"
                        } else {
                            details.summary.sourceName
                        }
                        EditorialMetadataProgressCard(
                            author = authorText,
                            status = statusText,
                            formatLabel = "Manga",
                            chapterRatio = "$readCount/$totalChapters",
                            secondaryMetaIcon = if (state.downloadedChapterIds.isNotEmpty()) {
                                Icons.Outlined.Storage
                            } else {
                                Icons.Outlined.Schedule
                            },
                            secondaryMetaLabel = bottomLeftLabel,
                            progressFraction = overallProgressFraction,
                            progressPercent = overallPercent,
                            onChaptersRatioClick = {
                                selectedSection = 0
                                scope.launch { listState.animateScrollToItem(5) }
                            }
                        )
                    }

                    // 5. Expandable Description Card + Genre Chips
                    item(key = "description_card") {
                        EditorialDescriptionCard(
                            description = details.description ?: details.summary.description,
                            genres = details.genres,
                            expanded = synopsisExpanded,
                            onToggleExpand = { synopsisExpanded = !synopsisExpanded }
                        )
                    }

                    // 6. Chapters Section or Related Section
                    if (selectedSection == 2) {
                        item(key = "related_section") {
                            if (state.recommendations.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(DetailsCard)
                                        .border(1.dp, DetailsBorder, RoundedCornerShape(22.dp))
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "No related manga suggestions available from this source.",
                                        color = DetailsTextMuted,
                                        fontSize = 13.sp
                                    )
                                }
                            } else {
                                RecommendationsStrip(
                                    sourceName = details.summary.sourceName,
                                    recommendations = state.recommendations,
                                    onOpenManga = onOpenManga
                                )
                            }
                        }
                    } else {
                        item(key = "chapters_card_header") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(top = 12.dp)
                                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                                    .background(DetailsCard)
                                    .border(
                                        width = 1.dp,
                                        color = DetailsBorder,
                                        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                                    )
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Chapters",
                                            color = DetailsTextPrimary,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(DetailsCardElevated)
                                                .padding(horizontal = 9.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "${filteredChapters.size}",
                                                color = DetailsTextMuted,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        IconButton(
                                            onClick = viewModel::downloadAllChapters,
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.CloudDownload,
                                                contentDescription = "Download all chapters",
                                                tint = DetailsTextMuted,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { sortDescending = !sortDescending },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.SwapVert,
                                                contentDescription = "Sort chapters",
                                                tint = EditorialBlueAccent,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }

                                // Compact Filter Row: All | Unread | Downloaded
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    DetailsFilterPill(
                                        label = "All",
                                        selected = !showUnreadOnly && !showDownloadedOnly,
                                        onClick = {
                                            showUnreadOnly = false
                                            showDownloadedOnly = false
                                        }
                                    )
                                    DetailsFilterPill(
                                        label = "Unread",
                                        selected = showUnreadOnly,
                                        onClick = { showUnreadOnly = !showUnreadOnly }
                                    )
                                    DetailsFilterPill(
                                        label = "Downloaded",
                                        selected = showDownloadedOnly,
                                        onClick = { showDownloadedOnly = !showDownloadedOnly }
                                    )
                                }
                            }
                        }

                        if (filteredChapters.isEmpty()) {
                            item(key = "empty_chapters") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp))
                                        .background(DetailsCard)
                                        .border(
                                            width = 1.dp,
                                            color = DetailsBorder,
                                            shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
                                        )
                                        .padding(28.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (showDownloadedOnly) {
                                            "No downloaded chapters yet"
                                        } else {
                                            "No chapters match this filter"
                                        },
                                        color = DetailsTextMuted,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        } else {
                            items(
                                count = filteredChapters.size,
                                key = { idx -> filteredChapters[idx].id }
                            ) { idx ->
                                val chapter = filteredChapters[idx]
                                val isLast = idx == filteredChapters.lastIndex
                                val isCurrent = chapter.id == state.progress?.lastChapterId
                                val chapterPercent = if (isCurrent && state.progress != null && state.progress!!.totalPages > 0) {
                                    (((state.progress!!.lastPageRead + 1).toFloat() / state.progress!!.totalPages.toFloat()) * 100f)
                                        .roundToInt()
                                        .coerceIn(1, 100)
                                } else {
                                    null
                                }
                                EditorialMangaChapterRow(
                                    chapter = chapter,
                                    isCurrent = isCurrent,
                                    chapterPercent = chapterPercent,
                                    isDownloaded = chapter.id in state.downloadedChapterIds,
                                    isDownloading = chapter.id in state.downloadingChapterIds,
                                    isLast = isLast,
                                    onClick = {
                                        onReadChapter(
                                            viewModel.extensionId,
                                            viewModel.sourceId,
                                            viewModel.mangaUrl,
                                            chapter.url
                                        )
                                    },
                                    onDownloadClick = { viewModel.downloadChapter(chapter) },
                                    onDeleteDownloadClick = { viewModel.deleteDownloadedChapter(chapter.id) }
                                )
                            }
                        }

                        if (state.recommendations.isNotEmpty() && selectedSection == 1) {
                            item(key = "inline_recs") {
                                Spacer(Modifier.height(14.dp))
                                RecommendationsStrip(
                                    sourceName = details.summary.sourceName,
                                    recommendations = state.recommendations,
                                    onOpenManga = onOpenManga
                                )
                            }
                        }
                    }
                }

                // Bottom Floating Dock: [Chapters | Info | Related] Capsule + Continue Pill
                EditorialFloatingBottomDock(
                    selectedTab = selectedSection,
                    onSelectTab = { tab ->
                        selectedSection = tab
                        scope.launch {
                            when (tab) {
                                0 -> listState.animateScrollToItem(5)
                                1 -> listState.animateScrollToItem(0)
                                2 -> listState.animateScrollToItem(5)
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
                                viewModel.mangaUrl,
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

    if (showWrongTitleSheet && state.details != null) {
        WrongTitleSearchSheet(
            initialQuery = state.details!!.summary.title,
            results = state.wrongTitleResults,
            isSearching = state.isSearchingWrongTitle,
            onSearch = viewModel::searchAlternateTitle,
            onSelectManga = { replacement ->
                showWrongTitleSheet = false
                onOpenManga(replacement)
            },
            onDismiss = { showWrongTitleSheet = false }
        )
    }
}

// ============================================================================
// SHARED EDITORIAL DETAIL COMPONENTS (Used by both MangaDetails & NovelDetails)
// ============================================================================

@Composable
internal fun EditorialDetailBackdrop(
    coverUrl: String?,
    headers: Map<String, String> = emptyMap()
) {
    val colors = KestrelTheme.colors
    val bg = colors.canvas
    val isLight = colors.isLightTheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(470.dp)
            .clip(RoundedCornerShape(0.dp))
    ) {
        MangaDetailsImage(
            url = coverUrl,
            headers = headers,
            contentDescription = null,
            width = 180,
            height = 260,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.26f
                    scaleY = 1.26f
                }
                .blur(32.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                .alpha(if (isLight) 0.88f else 0.80f)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = if (isLight) 0.08f else 0.22f),
                        0.22f to bg.copy(alpha = if (isLight) 0.12f else 0.18f),
                        0.52f to bg.copy(alpha = if (isLight) 0.40f else 0.44f),
                        0.82f to bg.copy(alpha = 0.86f),
                        1.0f to bg
                    )
                )
        )
    }
}

@Composable
internal fun EditorialDetailTopBar(
    onBack: () -> Unit,
    onShare: () -> Unit,
    secondaryIcon: ImageVector,
    secondaryContentDescription: String,
    onSecondaryClick: () -> Unit,
    overflowExpanded: Boolean,
    onOverflowExpandedChange: (Boolean) -> Unit,
    overflowContent: @Composable () -> Unit
) {
    val isLight = KestrelTheme.colors.isLightTheme
    val pillBg = if (isLight) Color.White.copy(alpha = 0.74f) else Color.Black.copy(alpha = 0.36f)
    val pillBorder = Color.White.copy(alpha = if (isLight) 0.62f else 0.24f)
    val iconTint = if (isLight) KestrelTheme.colors.textPrimary else Color.White

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(pillBg)
                .border(1.dp, pillBorder, CircleShape)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                contentDescription = "Back",
                tint = iconTint,
                modifier = Modifier.size(24.dp)
            )
        }

        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(pillBg)
                .border(1.dp, pillBorder, CircleShape)
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = "Share",
                    tint = iconTint,
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(onClick = onSecondaryClick, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = secondaryIcon,
                    contentDescription = secondaryContentDescription,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp)
                )
            }
            Box {
                IconButton(
                    onClick = { onOverflowExpandedChange(true) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = "More options",
                        tint = iconTint,
                        modifier = Modifier.size(19.dp)
                    )
                }
                DropdownMenu(
                    expanded = overflowExpanded,
                    onDismissRequest = { onOverflowExpandedChange(false) }
                ) {
                    overflowContent()
                }
            }
        }
    }
}

@Composable
internal fun EditorialDetailHero(
    title: String,
    coverUrl: String?,
    coverHeaders: Map<String, String>,
    formatBadge: String,
    rating: Double?,
    sourceName: String,
    trackingLabel: String,
    isFavorite: Boolean,
    statusPillLabel: String,
    onSourceClick: () -> Unit,
    onTrackingClick: () -> Unit,
    onJumpToChapters: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val colors = KestrelTheme.colors
    val isLight = colors.isLightTheme
    val pillBg = if (isLight) Color.White.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.14f)
    val pillBorder = Color.White.copy(alpha = if (isLight) 0.56f else 0.24f)
    val heroTextPrimary = if (isLight) colors.textPrimary else Color.White
    val heroTextSecondary = if (isLight) colors.textSecondary else Color.White.copy(alpha = 0.85f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(15.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Cover Poster with crisp rounded frame + soft shadow + rating & MANGA/NOVEL pill
        Box(
            modifier = Modifier
                .width(116.dp)
                .height(170.dp)
                .shadow(14.dp, RoundedCornerShape(16.dp), clip = false)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceLow)
                .border(1.dp, Color.White.copy(alpha = 0.34f), RoundedCornerShape(16.dp))
        ) {
            MangaDetailsImage(
                url = coverUrl,
                headers = coverHeaders,
                contentDescription = title,
                width = 360,
                height = 516,
                modifier = Modifier.fillMaxSize()
            )
            if (rating != null && rating > 0.0) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.68f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Star,
                        contentDescription = null,
                        tint = Color(0xFFFBBF24),
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f", rating),
                        color = Color.White,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFFF3DFA2))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = formatBadge,
                    color = Color(0xFF1A1408),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.4.sp
                )
            }
        }

        // Title + Source & Tracking Pills + Quick Action Buttons
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                color = heroTextPrimary,
                fontSize = 22.sp,
                lineHeight = 27.sp,
                fontWeight = FontWeight.Bold,
                style = if (isLight) {
                    TextStyle.Default
                } else {
                    TextStyle(
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.55f),
                            offset = Offset(0f, 2f),
                            blurRadius = 6f
                        )
                    )
                },
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            // Source pill
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(pillBg)
                    .border(1.dp, pillBorder, CircleShape)
                    .clickable(onClick = onSourceClick)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Public,
                    contentDescription = null,
                    tint = heroTextSecondary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = sourceName,
                    color = heroTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = heroTextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }

            // Tracking & info pill
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(pillBg)
                    .border(1.dp, pillBorder, CircleShape)
                    .clickable(onClick = onTrackingClick)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.LibraryBooks,
                    contentDescription = null,
                    tint = heroTextSecondary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = trackingLabel,
                    color = heroTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = heroTextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }

            // Circular Quick Actions: Chapters Jump | Favorite Heart | Status Pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(pillBg)
                        .border(1.dp, pillBorder, CircleShape)
                        .clickable(onClick = onJumpToChapters),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.FormatListBulleted,
                        contentDescription = "Chapters",
                        tint = heroTextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (isFavorite) EditorialBlueAccent else pillBg)
                        .border(
                            width = 1.dp,
                            color = if (isFavorite) EditorialBlueAccent else pillBorder,
                            shape = CircleShape
                        )
                        .clickable(onClick = onToggleFavorite),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = if (isFavorite) "Remove from library" else "Add to library",
                        tint = if (isFavorite) Color.White else heroTextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(pillBg)
                        .border(1.dp, pillBorder, CircleShape)
                        .clickable(onClick = onToggleFavorite)
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = null,
                        tint = if (isFavorite) EditorialBlueAccent else heroTextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = statusPillLabel,
                        color = heroTextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
internal fun EditorialContinueCtaRow(
    isResuming: Boolean,
    chapterLabel: String,
    onPrimaryClick: () -> Unit,
    dropdownExpanded: Boolean,
    onDropdownExpandedChange: (Boolean) -> Unit,
    dropdownContent: @Composable () -> Unit
) {
    val colors = KestrelTheme.colors
    val ctaBg = EditorialBlueAccent
    val ctaFg = Color.White

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(50.dp)
                .clip(CircleShape)
                .background(ctaBg)
                .clickable(onClick = onPrimaryClick)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = if (isResuming) "Continue reading" else "Start reading",
                color = ctaFg,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = chapterLabel,
                color = ctaFg.copy(alpha = 0.82f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(
                        if (colors.isLightTheme) Color.White.copy(alpha = 0.76f)
                        else Color.White.copy(alpha = 0.14f)
                    )
                    .border(
                        1.dp,
                        Color.White.copy(alpha = if (colors.isLightTheme) 0.58f else 0.24f),
                        CircleShape
                    )
                    .clickable { onDropdownExpandedChange(true) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = "Chapter options",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            DropdownMenu(
                expanded = dropdownExpanded,
                onDismissRequest = { onDropdownExpandedChange(false) }
            ) {
                dropdownContent()
            }
        }
    }
}

@Composable
internal fun EditorialMetadataProgressCard(
    author: String,
    status: String,
    formatLabel: String,
    chapterRatio: String,
    secondaryMetaIcon: ImageVector,
    secondaryMetaLabel: String,
    progressFraction: Float,
    progressPercent: Int,
    onChaptersRatioClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val progressColor = EditorialBlueAccent

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surfaceLow.copy(alpha = 0.86f))
            .border(1.dp, colors.borderSubtle.copy(alpha = 0.78f), RoundedCornerShape(22.dp))
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Row 1: Author | Status
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EditorialMetaCell(
                icon = Icons.Outlined.PersonOutline,
                text = author,
                primary = true,
                modifier = Modifier.weight(1f)
            )
            EditorialMetaCell(
                icon = Icons.Outlined.PlayArrow,
                text = status,
                primary = false,
                modifier = Modifier.weight(1f)
            )
        }

        // Row 2: Format | Chapters ratio ›
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EditorialMetaCell(
                icon = Icons.Outlined.MenuBook,
                text = formatLabel,
                primary = true,
                modifier = Modifier.weight(1f)
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onChaptersRatioClick)
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.FormatListBulleted,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = chapterRatio,
                    color = colors.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.textMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Row 3: Time left / Downloaded / Source detail
        EditorialMetaCell(
            icon = secondaryMetaIcon,
            text = secondaryMetaLabel,
            primary = false,
            modifier = Modifier.fillMaxWidth()
        )

        // Bottom Reading Progress Bar + %
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LinearProgressIndicator(
                progress = { progressFraction.coerceIn(0f, 1f) },
                color = progressColor,
                trackColor = colors.surfaceHigh,
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .weight(1f)
                    .height(5.dp)
                    .clip(CircleShape)
            )
            Text(
                text = "$progressPercent%",
                color = colors.textSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun EditorialMetaCell(
    icon: ImageVector,
    text: String,
    primary: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(17.dp)
        )
        Text(
            text = text,
            color = if (primary) colors.textPrimary else colors.textSecondary,
            fontSize = 14.sp,
            fontWeight = if (primary) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditorialDescriptionCard(
    description: String?,
    genres: List<String>,
    expanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val colors = KestrelTheme.colors
    val cleanDesc = description?.trim().orEmpty()
    if (cleanDesc.isEmpty() && genres.isEmpty()) return

    val expandAccent = EditorialBlueAccent

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surfaceLow.copy(alpha = 0.88f))
            .border(1.dp, colors.borderSubtle.copy(alpha = 0.78f), RoundedCornerShape(22.dp))
            .clickable { if (cleanDesc.length > 140) onToggleExpand() }
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Description",
            color = colors.textPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
        if (cleanDesc.isNotEmpty()) {
            Text(
                text = cleanDesc,
                color = colors.textSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis
            )
            if (cleanDesc.length > 140) {
                Text(
                    text = if (expanded) "Show less" else "Expand",
                    color = expandAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(onClick = onToggleExpand)
                )
            }
        }
        if (genres.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                genres.distinct().take(12).forEach { genre ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = genre,
                            color = colors.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun EditorialFloatingBottomDock(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    continueLabel: String,
    canContinue: Boolean,
    onContinueClick: () -> Unit,
    onContinueMenuClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val dockBg = colors.surfaceLow.copy(alpha = if (colors.isLightTheme) 0.94f else 0.92f)
    val dockBorder = Color.White.copy(alpha = if (colors.isLightTheme) 0.65f else 0.16f)
    val ctaBg = EditorialBlueAccent
    val ctaFg = Color.White

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.35f to colors.canvas.copy(alpha = 0.78f),
                    1.0f to colors.canvas
                )
            )
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 12.dp)
    ) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left Switcher Capsule: [Chapters | Info | Related]
        Row(
            modifier = Modifier
                .height(52.dp)
                .clip(CircleShape)
                .background(dockBg)
                .border(1.dp, dockBorder, CircleShape)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            DockIconTab(
                icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
                contentDescription = "Chapters",
                selected = selectedTab == 0,
                onClick = { onSelectTab(0) }
            )
            DockIconTab(
                icon = Icons.Outlined.Info,
                contentDescription = "Details",
                selected = selectedTab == 1,
                onClick = { onSelectTab(1) }
            )
            DockIconTab(
                icon = Icons.Outlined.GridView,
                contentDescription = "Related",
                selected = selectedTab == 2,
                onClick = { onSelectTab(2) }
            )
        }

        // Right Primary Continue Capsule
        Row(
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .clip(CircleShape)
                .background(if (canContinue) ctaBg else colors.surfaceHigh)
                .clickable(enabled = canContinue, onClick = onContinueClick)
                .padding(start = 18.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoStories,
                    contentDescription = null,
                    tint = if (canContinue) ctaFg else colors.textMuted,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = continueLabel,
                    color = if (canContinue) ctaFg else colors.textMuted,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
            IconButton(
                onClick = onContinueMenuClick,
                enabled = canContinue,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = "Quick jump",
                    tint = if (canContinue) ctaFg else colors.textMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
    }
}

@Composable
private fun DockIconTab(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val activeTint = EditorialBlueAccent
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (selected) activeTint.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (selected) activeTint else colors.textSecondary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun EditorialMangaChapterRow(
    chapter: MangaChapter,
    isCurrent: Boolean,
    chapterPercent: Int?,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onDeleteDownloadClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val accentBlue = if (colors.isLightTheme) Color(0xFF007AFF) else colors.accent
    val dateLabel = remember(chapter.dateUploadEpochMs) {
        if (chapter.dateUploadEpochMs > 0L) {
            SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(chapter.dateUploadEpochMs))
        } else {
            null
        }
    }
    val shape = if (isLast) {
        RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
    } else {
        RoundedCornerShape(0.dp)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(colors.surfaceLow)
            .border(width = 0.5.dp, color = colors.borderSubtle.copy(alpha = 0.55f), shape = shape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = chapter.name,
                    color = when {
                        isCurrent -> accentBlue
                        chapter.isRead -> colors.textMuted
                        else -> colors.textPrimary
                    },
                    fontSize = 15.sp,
                    fontWeight = if (chapter.isRead && !isCurrent) FontWeight.Normal else FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = listOfNotNull(
                    dateLabel,
                    chapter.scanlator?.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        color = colors.textMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when {
                    isDownloading -> {
                        CircularProgressIndicator(
                            color = accentBlue,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    isDownloaded -> {
                        IconButton(
                            onClick = onDeleteDownloadClick,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = "Downloaded",
                                tint = colors.statusSuccess,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    else -> {
                        IconButton(
                            onClick = onDownloadClick,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudDownload,
                                contentDescription = "Download chapter",
                                tint = colors.textMuted,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                when {
                    chapterPercent != null -> {
                        Text(
                            text = "$chapterPercent%",
                            color = accentBlue,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    chapter.isRead -> {
                        Text(
                            text = "Read",
                            color = colors.textMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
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

@Composable
private fun DetailsFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val activeBg = EditorialBlueAccent
    val activeFg = Color.White
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) activeBg else colors.surface)
            .border(
                width = 1.dp,
                color = if (selected) activeBg else colors.borderSubtle,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (selected) activeFg else colors.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun RecommendationsStrip(
    sourceName: String,
    recommendations: List<MangaSummary>,
    onOpenManga: (MangaSummary) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "More from $sourceName",
            color = DetailsTextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(recommendations, key = { it.id }) { item ->
                Column(
                    modifier = Modifier
                        .width(114.dp)
                        .clickable { onOpenManga(item) },
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(114.dp)
                            .height(162.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(DetailsCard)
                            .border(1.dp, DetailsBorder, RoundedCornerShape(14.dp))
                    ) {
                        MangaDetailsImage(
                            url = item.coverUrl,
                            headers = item.coverHeaders,
                            contentDescription = item.title,
                            width = 320,
                            height = 460,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Text(
                        text = item.title,
                        color = DetailsTextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WrongTitleSearchSheet(
    initialQuery: String,
    results: List<MangaSummary>,
    isSearching: Boolean,
    onSearch: (String) -> Unit,
    onSelectManga: (MangaSummary) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DetailsCard,
        contentColor = DetailsTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Search across installed sources",
                color = DetailsTextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Enter manga title...", color = DetailsTextMuted) },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = DetailsCardElevated,
                        unfocusedContainerColor = DetailsCardElevated,
                        focusedTextColor = DetailsTextPrimary,
                        unfocusedTextColor = DetailsTextPrimary,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(DetailsAccent)
                        .clickable { onSearch(query) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Search",
                        tint = DetailsOnAccent
                    )
                }
            }
            if (isSearching) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = DetailsAccent)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(results.distinctBy { it.id }, key = { it.id }) { match ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(DetailsCardElevated)
                                .clickable { onSelectManga(match) }
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(44.dp)
                                    .height(62.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DetailsBg)
                            ) {
                                MangaDetailsImage(
                                    url = match.coverUrl,
                                    headers = match.coverHeaders,
                                    contentDescription = match.title,
                                    width = 140,
                                    height = 200,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = match.title,
                                    color = DetailsTextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = match.sourceName,
                                    color = DetailsAccent,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun MangaDetailsImage(
    url: String?,
    headers: Map<String, String>,
    contentDescription: String?,
    width: Int,
    height: Int,
    modifier: Modifier = Modifier
) {
    val request = rememberKestrelImageRequest(url, headers, width, height)
    if (request != null) {
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    }
}
