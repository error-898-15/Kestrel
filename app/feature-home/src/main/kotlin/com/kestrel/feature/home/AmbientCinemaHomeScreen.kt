// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.iosLiquidGlass
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberDynamicBackdropColor
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.rememberStagedCount
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

private const val GENRE_FOR_YOU = "For you"
private const val GENRE_ANIME = "Anime"
private val MintPlayGreen = Color(0xFF2EE59D)

/**
 * Exact Ambient Cinema Phone Home UI (installed via Kestrel Plug -> UI).
 * Dynamically tints the full screen from the featured hero poster, displays Kestrel's own
 * launcher icon on the top-left beside live multi-scraper Genre pills, and renders the
 * screenshot-exact Hero, Continue watching, For you, Because you watched, and On now rows.
 */
@Composable
internal fun AmbientCinemaHomeScreen(
    state: HomeUiState,
    activeProfileName: String,
    continueWatching: List<LibraryEntry>,
    watchlist: List<LibraryEntry>,
    onOpenExtensions: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    onToggleWatchlist: (MediaSummary, MediaDetails?) -> Unit,
    onRequestHeroDetails: (MediaSummary) -> Unit,
    onResumeMedia: ((MediaSummary) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()
    val listState = rememberLazyListState()
    val scrollGate = remember { ScrollActivityGate() }
    val settledRows = rememberSettledValue(state.rows, scrollGate, listState)
    val scope = rememberCoroutineScope()
    var selectedGenre by rememberSaveable { mutableStateOf(GENRE_FOR_YOU) }

    val providersById = remember(state.providers) {
        state.providers.associateBy { it.providerId }
    }

    val derived by produceState(
        initialValue = AmbientDerivedData(),
        settledRows,
        state.heroDetails,
        providersById,
        selectedGenre
    ) {
        value = withContext(Dispatchers.Default) {
            computeAmbientDerivedData(
                rows = settledRows,
                heroDetails = state.heroDetails,
                providersById = providersById,
                selectedGenre = selectedGenre
            )
        }
    }
    val availableGenres = derived.availableGenres
    val filteredRows = derived.filteredRows
    val allGenreItems = derived.allGenreItems
    val heroItems = derived.heroItems

    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { heroItems.size.coerceAtLeast(1) }
    )

    // Reset hero pager to page 0 when user clicks a different genre
    LaunchedEffect(selectedGenre, heroItems.firstOrNull()?.id) {
        if (pagerState.currentPage != 0) {
            pagerState.scrollToPage(0)
        }
    }

    val activeHero = heroItems.getOrNull(pagerState.currentPage)
    val activeHeroDetails = activeHero?.let { state.heroDetails[heroKey(it)] }

    LaunchedEffect(activeHero?.id, activeHero?.providerId) {
        if (activeHero != null) {
            onRequestHeroDetails(activeHero)
        }
    }

    // Dynamic ambient screen color extracted from active hero poster/backdrop
    val heroImageForColor = activeHeroDetails?.backdropUrl
        ?: activeHero?.backdropUrl
        ?: activeHeroDetails?.posterUrl
        ?: activeHero?.posterUrl
    val dynamicBgState = rememberDynamicBackdropColor(
        imageUrl = heroImageForColor,
        headers = activeHero?.posterHeaders.orEmpty(),
        enabled = true
    )

    val watchlistKeys = remember(watchlist) {
        watchlist.map { "${it.providerId}:${it.mediaId}" }.toSet()
    }

    val lastWatchedTitle = continueWatching.firstOrNull()?.title
    val forYouItems = derived.forYouItems
    val becauseItems = derived.becauseItems
    val onNowItems = derived.onNowItems
    val extraRows = derived.extraRows
    val extraRowLimit = rememberStagedCount(
        total = extraRows.size,
        resetKey = selectedGenre,
        initialCount = 3,
        step = 3
    )
    val visibleExtraRows = remember(extraRows, extraRowLimit) {
        if (extraRowLimit >= extraRows.size) extraRows else extraRows.take(extraRowLimit)
    }
    val chunkedGenreItems = derived.chunkedGenreItems

    val isGenreFiltered = !selectedGenre.equals(GENRE_FOR_YOU, ignoreCase = true)
    val ambientPlugState = KestrelTheme.plugState

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                // Full-screen smooth ambient backdrop matching the hero poster's dominant color
                drawRect(color = dynamicBgState.value)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.14f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.22f)
                        )
                    )
                )
            }
    ) {
        if (state.isLoading && state.rows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MintPlayGreen)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollGate.connection),
                contentPadding = PaddingValues(
                    top = 0.dp,
                    bottom = navClearance + 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                // Top spacer so hero clears status bar + floating top bar cleanly
                item(key = "ambient_top_spacer") {
                    Spacer(
                        modifier = Modifier
                            .statusBarsPadding()
                            .height(58.dp)
                    )
                }

                // 1. Hero Billboard (Switches to Solo Spotlight Split Header when installed in Kestrel Plug)
                if (heroItems.isNotEmpty() && ambientPlugState.isSoloSpotlightHeaderActive) {
                    item(key = "ambient_plug_spotlight_header") {
                        PlugSplitSpotlightHeader(
                            heroItems = heroItems,
                            heroDetails = state.heroDetails,
                            watchlistKeys = watchlistKeys,
                            includeStatusBarPadding = false,
                            onWatchNow = onOpenMedia,
                            onToggleWatchlist = onToggleWatchlist,
                            onRequestHeroDetails = onRequestHeroDetails,
                            onGenreClick = { clickedGenre -> selectedGenre = clickedGenre }
                        )
                    }
                } else if (heroItems.isNotEmpty()) {
                    item(key = "ambient_hero_pager") {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxWidth()
                        ) { page ->
                            val item = heroItems[page]
                            val details = state.heroDetails[heroKey(item)]
                            val inMyList = "${item.providerId}:${item.id}" in watchlistKeys
                            AmbientHeroBillboard(
                                item = item,
                                details = details,
                                ambientColorProvider = { dynamicBgState.value },
                                inMyList = inMyList,
                                onPlayClick = { onOpenMedia(item) },
                                onToggleMyList = { onToggleWatchlist(item, details) }
                            )
                        }
                    }
                } else if (isGenreFiltered) {
                    item(key = "genre_empty_state") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "No \"$selectedGenre\" titles found across active scrapers",
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Try another genre or enable more scrapers in App Mode.",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MintPlayGreen)
                                    .clickable { selectedGenre = GENRE_FOR_YOU }
                                    .padding(horizontal = 20.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "Back to For you",
                                    color = Color(0xFF061611),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }

                // 2. Continue watching for {profileName} (wide rounded 16:9 cards — exact match!)
                if (!isGenreFiltered && continueWatching.isNotEmpty()) {
                    item(key = "ambient_continue_watching") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Continue watching for $activeProfileName",
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(
                                    items = continueWatching.take(12),
                                    key = { "cw_${it.providerId}_${it.mediaId}" },
                                    contentType = { "ambient_cw_card" }
                                ) { entry ->
                                    AmbientContinueWatchingCard(
                                        entry = entry,
                                        onClick = {
                                            (onResumeMedia ?: onOpenMedia)(
                                                MediaSummary(
                                                    id = entry.mediaId,
                                                    providerId = entry.providerId,
                                                    providerName = entry.providerName,
                                                    title = entry.title,
                                                    url = entry.url,
                                                    type = entry.type,
                                                    posterUrl = entry.posterUrl
                                                )
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Genre Mode: Show matching genre header + all matching content across scrapers
                if (isGenreFiltered && allGenreItems.isNotEmpty()) {
                    item(key = "genre_all_grid_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "$selectedGenre (${allGenreItems.size})",
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Show all",
                                color = MintPlayGreen,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable { selectedGenre = GENRE_FOR_YOU }
                            )
                        }
                    }

                    // 3-column poster grid of every matching title across all scrapers
                    items(
                        count = chunkedGenreItems.size,
                        key = { idx -> "genre_grid_row_${selectedGenre}_$idx" },
                        contentType = { "ambient_genre_grid_row" }
                    ) { rowIdx ->
                        val triad = chunkedGenreItems[rowIdx]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            triad.forEach { media ->
                                AmbientPortraitPosterCard(
                                    item = media,
                                    onClick = { onOpenMedia(media) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(3 - triad.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else if (!isGenreFiltered) {
                    // 4. "For you" tall 2:3 poster row
                    if (forYouItems.isNotEmpty()) {
                        item(key = "ambient_for_you") {
                            AmbientPosterRow(
                                title = "For you",
                                items = forYouItems,
                                onOpenMedia = onOpenMedia
                            )
                        }
                    }

                    // 5. "Because you watched {title}" tall 2:3 poster row
                    if (becauseItems.isNotEmpty()) {
                        item(key = "ambient_because_watched") {
                            AmbientPosterRow(
                                title = if (!lastWatchedTitle.isNullOrBlank()) {
                                    "Because you watched $lastWatchedTitle"
                                } else {
                                    "Recommended for you"
                                },
                                items = becauseItems,
                                onOpenMedia = onOpenMedia
                            )
                        }
                    }

                    // 6. "On now" tall 2:3 poster row
                    if (onNowItems.isNotEmpty()) {
                        item(key = "ambient_on_now") {
                            AmbientPosterRow(
                                title = "On now",
                                items = onNowItems,
                                onOpenMedia = onOpenMedia
                            )
                        }
                    }

                    // 7. Remaining Scraper Catalog Rows (frame-paced reveal)
                    items(
                        items = visibleExtraRows,
                        key = { row -> "ambient_row_${row.providerId}_${row.id}" },
                        contentType = { "ambient_extra_row" }
                    ) { row ->
                        if (row.items.isNotEmpty()) {
                            AmbientPosterRow(
                                title = row.title,
                                items = row.items,
                                onOpenMedia = onOpenMedia
                            )
                        }
                    }
                }
            }
        }

        // Floating Sticky Top Bar: Kestrel App Icon on Left + Scrollable Translucent Genre Pills
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.width(14.dp))
            KestrelAppBrandIcon(
                onClick = {
                    selectedGenre = GENRE_FOR_YOU
                    scope.launch { listState.animateScrollToItem(0) }
                }
            )
            Spacer(modifier = Modifier.width(10.dp))
            LazyRow(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(end = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(items = availableGenres, key = { "genre_pill_$it" }) { genre ->
                    val selected = selectedGenre.equals(genre, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(CircleShape)
                            .then(
                                if (liquid.enabled) {
                                    Modifier.iosLiquidGlass(
                                        tokens = liquid,
                                        cornerRadius = 18.dp,
                                        elevated = selected,
                                        fast = true
                                    )
                                } else {
                                    Modifier
                                        .background(
                                            if (selected) Color.White.copy(alpha = 0.24f)
                                            else Color.Black.copy(alpha = 0.22f)
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (selected) Color.White.copy(alpha = 0.85f)
                                            else Color.White.copy(alpha = 0.36f),
                                            shape = CircleShape
                                        )
                                }
                            )
                            .clickable {
                                selectedGenre = genre
                                scope.launch { listState.animateScrollToItem(0) }
                            }
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = genre,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** Renders Kestrel's own launcher app icon on the top-left of the Ambient Cinema UI bar. */
@Composable
private fun KestrelAppBrandIcon(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appIconBitmap by produceState<Bitmap?>(initialValue = null, context) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val drawable = context.packageManager.getApplicationIcon(context.packageName)
                drawableToBitmap(drawable, 96)
            }.getOrNull()
        }
    }
    Box(
        modifier = modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val iconBitmap = appIconBitmap
        if (iconBitmap != null) {
            Image(
                bitmap = iconBitmap.asImageBitmap(),
                contentDescription = "Kestrel",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "K",
                    color = Color(0xFF0A0C10),
                    fontWeight = FontWeight.Black,
                    fontSize = 19.sp
                )
            }
        }
    }
}

private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return drawable.bitmap
    }
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}

@Composable
private fun AmbientHeroBillboard(
    item: MediaSummary,
    details: MediaDetails?,
    ambientColorProvider: () -> Color,
    inMyList: Boolean,
    onPlayClick: () -> Unit,
    onToggleMyList: () -> Unit
) {
    val liquid = KestrelTheme.liquidGlass
    val heroUrl = details?.backdropUrl ?: item.backdropUrl ?: details?.posterUrl ?: item.posterUrl
    val heroReq = rememberKestrelImageRequest(
        url = heroUrl,
        headers = item.posterHeaders,
        width = 1080,
        height = 1280
    )
    val logoReq = rememberKestrelImageRequest(
        url = details?.logoUrl,
        headers = item.posterHeaders,
        width = 640,
        height = 240
    )

    val ratingTen = details?.rating ?: item.rating
    val starCount = ((ratingTen ?: 7.0) / 2.0).roundToInt().coerceIn(1, 5)
    val percentText = ratingTen?.let { String.format(Locale.US, "%.1f%%", (it * 10.0).coerceIn(0.0, 100.0)) }
    val yearText = (details?.year ?: item.year)?.toString()
    val synopsis = details?.plot?.takeIf { it.isNotBlank() }
        ?: item.genres.takeIf { it.isNotEmpty() }?.joinToString(" • ")
        ?: "Stream now from ${item.providerName}"
    val playLabel = if (item.type == MediaType.MOVIE) "Play Movie" else "Play Show"

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(480.dp)
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
    ) {
        if (heroReq != null) {
            AsyncImage(
                model = heroReq,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Smooth bottom blend into the dynamic ambient canvas color (draw-phase only, zero recompose)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val c = ambientColorProvider()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.08f),
                            0.45f to Color.Transparent,
                            0.72f to c.copy(alpha = 0.72f),
                            1.0f to c
                        )
                    )
                }
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Centered Title Logo or Typography
            if (logoReq != null) {
                AsyncImage(
                    model = logoReq,
                    contentDescription = item.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .height(64.dp)
                )
            } else {
                Text(
                    text = item.title.uppercase(Locale.US),
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 3.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 5-Star Rating + Percentage + Year
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (i in 1..5) {
                    Icon(
                        imageVector = if (i <= starCount) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = null,
                        tint = if (i <= starCount) Color.White else Color.White.copy(alpha = 0.45f),
                        modifier = Modifier.size(15.dp)
                    )
                }
                if (!percentText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = percentText,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (!yearText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = yearText,
                        color = Color.White.copy(alpha = 0.90f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // Centered 2-line Synopsis
            Text(
                text = synopsis,
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            Spacer(modifier = Modifier.height(2.dp))

            // Dual Pill CTAs: Mint Green "Play Show" + Translucent Outlined "+ My List"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(MintPlayGreen)
                        .clickable(onClick = onPlayClick),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = playLabel,
                        color = Color(0xFF061611),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(CircleShape)
                        .then(
                            if (liquid.enabled) {
                                Modifier.iosLiquidGlass(tokens = liquid, cornerRadius = 24.dp, elevated = true)
                            } else {
                                Modifier
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                            }
                        )
                        .clickable(onClick = onToggleMyList),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (inMyList) Icons.Outlined.Check else Icons.Outlined.Add,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (inMyList) "My List" else "My List",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun AmbientContinueWatchingCard(
    entry: LibraryEntry,
    onClick: () -> Unit
) {
    val req = rememberKestrelImageRequest(
        url = entry.posterUrl,
        headers = emptyMap(),
        width = 640,
        height = 360
    )
    val progress = if (entry.durationMs > 0L) {
        (entry.lastPositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0.05f, 1f)
    } else {
        0.35f
    }
    Box(
        modifier = Modifier
            .width(256.dp)
            .height(146.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color.Black.copy(alpha = 0.30f))
            .clickable(onClick = onClick)
    ) {
        if (req != null) {
            AsyncImage(
                model = req,
                contentDescription = entry.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.45f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.72f)
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = entry.title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(MintPlayGreen)
                )
            }
        }
    }
}

@Composable
private fun AmbientPosterRow(
    title: String,
    items: List<MediaSummary>,
    onOpenMedia: (MediaSummary) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(
                items = items,
                key = { "poster_${title}_${it.providerId}_${it.id}" },
                contentType = { "ambient_poster_card" }
            ) { media ->
                AmbientPortraitPosterCard(
                    item = media,
                    onClick = { onOpenMedia(media) },
                    modifier = Modifier.width(146.dp)
                )
            }
        }
    }
}

@Composable
private fun AmbientPortraitPosterCard(
    item: MediaSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val req = rememberKestrelImageRequest(
        url = item.posterUrl ?: item.backdropUrl,
        headers = item.posterHeaders,
        width = 420,
        height = 630
    )
    Box(
        modifier = modifier
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = 0.28f))
            .clickable(onClick = onClick)
    ) {
        if (req != null) {
            AsyncImage(
                model = req,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = item.title,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ==================== MULTI-SCRAPER GENRE MATCHING ENGINE ====================

private fun normalizeGenreLabel(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return ""
    return when (trimmed.lowercase(Locale.US)) {
        "science fiction", "sci fi", "sci-fi", "scifi" -> "Sci-Fi"
        "action & adventure", "action and adventure" -> "Action"
        "anime", "japanese animation" -> "Anime"
        else -> trimmed.replaceFirstChar { it.titlecase(Locale.US) }
    }
}

private fun extractGenreFromRowTitle(rowTitle: String): String? {
    val lower = rowTitle.lowercase(Locale.US)
    val known = listOf(
        "anime" to "Anime",
        "action" to "Action",
        "comedy" to "Comedy",
        "drama" to "Drama",
        "sci-fi" to "Sci-Fi",
        "science fiction" to "Sci-Fi",
        "horror" to "Horror",
        "thriller" to "Thriller",
        "romance" to "Romance",
        "fantasy" to "Fantasy",
        "crime" to "Crime",
        "adventure" to "Adventure",
        "mystery" to "Mystery",
        "documentary" to "Documentary",
        "animation" to "Animation",
        "family" to "Family"
    )
    return known.firstOrNull { (needle, _) -> lower.contains(needle) }?.second
}

private fun rowTitleMatchesGenre(rowTitle: String, genre: String): Boolean {
    val lowerTitle = rowTitle.lowercase(Locale.US)
    val g = genre.lowercase(Locale.US)
    if (g == "sci-fi") {
        return lowerTitle.contains("sci-fi") || lowerTitle.contains("science fiction") || lowerTitle.contains("scifi")
    }
    return lowerTitle.contains(g)
}

private fun itemMatchesGenre(
    item: MediaSummary,
    details: MediaDetails?,
    provider: ProviderOption?,
    genre: String
): Boolean {
    val g = genre.lowercase(Locale.US)
    if (g == "anime") {
        if (item.type == MediaType.ANIME || provider?.isAnimeSource == true) return true
    }
    val allTags = buildList {
        addAll(item.genres)
        details?.tags?.let { addAll(it) }
    }
    return allTags.any { raw ->
        val norm = normalizeGenreLabel(raw).lowercase(Locale.US)
        norm == g || norm.contains(g) || (g == "sci-fi" && norm.contains("science"))
    }
}


@Immutable
private data class AmbientDerivedData(
    val availableGenres: List<String> = listOf(GENRE_ANIME, GENRE_FOR_YOU, "Action", "Comedy"),
    val filteredRows: List<CatalogRow> = emptyList(),
    val allGenreItems: List<MediaSummary> = emptyList(),
    val heroItems: List<MediaSummary> = emptyList(),
    val forYouItems: List<MediaSummary> = emptyList(),
    val becauseItems: List<MediaSummary> = emptyList(),
    val onNowItems: List<MediaSummary> = emptyList(),
    val extraRows: List<CatalogRow> = emptyList(),
    val chunkedGenreItems: List<List<MediaSummary>> = emptyList()
)

private fun computeAmbientDerivedData(
    rows: List<CatalogRow>,
    heroDetails: Map<String, MediaDetails>,
    providersById: Map<String, ProviderOption>,
    selectedGenre: String
): AmbientDerivedData {
    val coreOrder = listOf(GENRE_ANIME, GENRE_FOR_YOU, "Action", "Comedy")
    val discovered = LinkedHashSet<String>()
    rows.forEach { row ->
        row.items.forEach { item ->
            item.genres.forEach { g ->
                val clean = normalizeGenreLabel(g)
                if (clean.isNotBlank()) discovered.add(clean)
            }
            heroDetails[heroKey(item)]?.tags?.forEach { tag ->
                val clean = normalizeGenreLabel(tag)
                if (clean.isNotBlank()) discovered.add(clean)
            }
        }
        extractGenreFromRowTitle(row.title)?.let { discovered.add(it) }
    }
    val extraDefaults = listOf("Drama", "Sci-Fi", "Thriller", "Romance", "Horror", "Fantasy", "Adventure", "Crime")
    val availableGenres = buildList {
        addAll(coreOrder)
        discovered.forEach { g ->
            if (none { it.equals(g, ignoreCase = true) }) add(g)
        }
        extraDefaults.forEach { g ->
            if (none { it.equals(g, ignoreCase = true) }) add(g)
        }
    }.take(14)

    val filteredRows = if (selectedGenre.equals(GENRE_FOR_YOU, ignoreCase = true)) {
        rows
    } else {
        rows.mapNotNull { row ->
            val rowTitleMatches = rowTitleMatchesGenre(row.title, selectedGenre)
            val matchingItems = if (rowTitleMatches) {
                row.items
            } else {
                row.items.filter { item ->
                    itemMatchesGenre(
                        item = item,
                        details = heroDetails[heroKey(item)],
                        provider = providersById[item.providerId],
                        genre = selectedGenre
                    )
                }
            }
            if (matchingItems.isNotEmpty()) row.copy(items = matchingItems) else null
        }
    }

    val seen = HashSet<String>()
    val allGenreItems = buildList {
        filteredRows.forEach { row ->
            row.items.forEach { item ->
                val key = "${item.providerId}:${item.id}:${item.title.lowercase(Locale.US)}"
                if (seen.add(key)) add(item)
            }
        }
    }

    val heroItems = allGenreItems
        .filter { !it.backdropUrl.isNullOrBlank() || !it.posterUrl.isNullOrBlank() }
        .take(8)
        .ifEmpty { allGenreItems.take(6) }

    val primaryHero = heroItems.firstOrNull()
    val forYouItems = allGenreItems
        .filterNot { it.id == primaryHero?.id && it.providerId == primaryHero?.providerId }
        .take(18)
    val becauseItems = filteredRows.drop(1).flatMap { it.items }
        .distinctBy { "${it.providerId}:${it.id}" }
        .take(18)
        .ifEmpty { forYouItems.reversed() }
    val onNowItems = filteredRows.drop(2).flatMap { it.items }
        .distinctBy { "${it.providerId}:${it.id}" }
        .take(18)

    return AmbientDerivedData(
        availableGenres = availableGenres,
        filteredRows = filteredRows,
        allGenreItems = allGenreItems,
        heroItems = heroItems,
        forYouItems = forYouItems,
        becauseItems = becauseItems,
        onNowItems = onNowItems,
        extraRows = filteredRows.drop(3),
        chunkedGenreItems = allGenreItems.chunked(3)
    )
}
