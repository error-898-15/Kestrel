// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.search

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.LocalTvOpenSidebar
import com.kestrel.core.designsystem.TvModalFocusScope
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvBlockFocus
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.model.TvSearchStyle
import kotlinx.coroutines.delay
import java.util.Locale

private enum class TvSearchTypeFilter(val label: String) {
    ALL("All"),
    ANIME("Anime"),
    MOVIES("Movies"),
    SERIES("TV Shows")
}

private data class TvNetworkChip(
    val filter: StreamingServiceFilter,
    val label: String,
    val badgeText: String?,
    val badgeColor: Color
)

private val TvSearchNetworks = listOf(
    TvNetworkChip(StreamingServiceFilter.ALL, "All", null, Color.White),
    TvNetworkChip(StreamingServiceFilter.ANIME, "Crunchyroll", "CR", Color(0xFFF47521)),
    TvNetworkChip(StreamingServiceFilter.NETFLIX, "Netflix", "N", Color(0xFFE50914)),
    TvNetworkChip(StreamingServiceFilter.PRIME_VIDEO, "Prime Video", "P", Color(0xFF00A8E1)),
    TvNetworkChip(StreamingServiceFilter.DISNEY_PLUS, "Disney+", "D+", Color(0xFF1A6DFF)),
    TvNetworkChip(StreamingServiceFilter.APPLE_TV, "Apple TV+", "TV", Color(0xFFE5E7EB)),
    TvNetworkChip(StreamingServiceFilter.MAX, "HBO Max", "MAX", Color(0xFF8B5CF6))
)

private val AlphaKeyRows = listOf(
    listOf("a", "b", "c", "d", "e", "f"),
    listOf("g", "h", "i", "j", "k", "l"),
    listOf("m", "n", "o", "p", "q", "r"),
    listOf("s", "t", "u", "v", "w", "x"),
    listOf("y", "z")
)

private val NumKeyRows = listOf(
    listOf("1", "2", "3", "4", "5", "6"),
    listOf("7", "8", "9", "0", "-", "'"),
    listOf(":", "&", "!", "?", "/", ".")
)

@Composable
fun TvSearchScreen(
    state: SearchUiState,
    tvPosterScale: Float = 1.0f,
    tvSearchStyle: TvSearchStyle = TvSearchStyle.MODERN,
    onQueryChanged: (String) -> Unit,
    onLiveQueryChanged: (String) -> Unit = onQueryChanged,
    onSubmitSearch: () -> Unit,
    onSubmitLiveSearch: () -> Unit = onSubmitSearch,
    onSelectNetwork: (StreamingServiceFilter) -> Unit = {},
    onResetFilters: () -> Unit = {},
    onSelectSingleProvider: (String) -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
    searchViewModel: SearchViewModel = hiltViewModel()
) {
    if (tvSearchStyle == TvSearchStyle.CLASSIC) {
        TvClassicSearchScreen(
            state = state,
            tvPosterScale = tvPosterScale,
            onQueryChanged = onQueryChanged,
            onSubmitSearch = onSubmitSearch,
            onSelectProviderFilter = searchViewModel::selectProviderFilter,
            onSelectSingleProvider = onSelectSingleProvider,
            onOpenExtensions = onOpenExtensions,
            onOpenMedia = onOpenMedia,
            modifier = modifier
        )
    } else {
        TvModernSearchScreen(
            state = state,
            tvPosterScale = tvPosterScale,
            onLiveQueryChanged = onLiveQueryChanged,
            onSubmitLiveSearch = onSubmitLiveSearch,
            onSelectNetwork = onSelectNetwork,
            onSelectProviderFilter = searchViewModel::selectProviderFilter,
            onRequestFocusedDetails = searchViewModel::requestFocusedDetails,
            onResetFilters = onResetFilters,
            onOpenExtensions = onOpenExtensions,
            onOpenMedia = onOpenMedia,
            modifier = modifier
        )
    }
}

@Composable
private fun TvModernSearchScreen(
    state: SearchUiState,
    tvPosterScale: Float,
    onLiveQueryChanged: (String) -> Unit,
    onSubmitLiveSearch: () -> Unit,
    onSelectNetwork: (StreamingServiceFilter) -> Unit,
    onSelectProviderFilter: (String?) -> Unit,
    onRequestFocusedDetails: (MediaSummary) -> Unit,
    onResetFilters: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val openSidebar = LocalTvOpenSidebar.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val inputFocusRequester = remember { FocusRequester() }
    val providerButtonFocusRequester = remember { FocusRequester() }
    var searchFocused by remember { mutableStateOf(false) }
    var numericMode by remember { mutableStateOf(false) }
    var typeFilter by remember { mutableStateOf(TvSearchTypeFilter.ALL) }
    var focusedMedia by remember { mutableStateOf<MediaSummary?>(null) }
    var providerPickerOpen by remember { mutableStateOf(false) }

    BackHandler(enabled = providerPickerOpen) {
        providerPickerOpen = false
    }

    var wasPickerOpen by remember { mutableStateOf(false) }
    LaunchedEffect(providerPickerOpen) {
        if (wasPickerOpen && !providerPickerOpen) {
            delay(80L)
            runCatching { providerButtonFocusRequester.requestFocus() }
        }
        wasPickerOpen = providerPickerOpen
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrEmpty()) {
                onLiveQueryChanged(spoken)
                onSubmitLiveSearch()
            }
        }
    }

    val launchVoiceSearch: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Search movies, shows & anime")
        }
        runCatching { voiceLauncher.launch(intent) }
    }

    // Build combined deduplicated list: discovery when empty, suggestions + provider hits when querying
    val combinedPool = remember(
        state.query,
        state.discoveryItems,
        state.suggestionItems,
        state.groups,
        state.singleProviderMode
    ) {
        if (state.query.isBlank()) {
            state.discoveryItems
        } else if (state.singleProviderMode) {
            state.groups.flatMap { it.items }
        } else {
            val providerItems = state.groups.flatMap { it.items }
            val seen = HashSet<String>(state.suggestionItems.size + providerItems.size)
            val merged = ArrayList<MediaSummary>(state.suggestionItems.size + providerItems.size)
            for (item in state.suggestionItems) {
                val key = "${item.title.lowercase(Locale.US)}|${item.year ?: 0}|${item.type}"
                if (seen.add(key)) merged.add(item)
            }
            for (item in providerItems) {
                val key = "${item.title.lowercase(Locale.US)}|${item.year ?: 0}|${item.type}"
                if (seen.add(key)) merged.add(item)
            }
            merged
        }
    }

    val visibleItems = remember(combinedPool, typeFilter) {
        when (typeFilter) {
            TvSearchTypeFilter.ALL -> combinedPool
            TvSearchTypeFilter.ANIME -> combinedPool.filter { it.type == MediaType.ANIME }
            TvSearchTypeFilter.MOVIES -> combinedPool.filter { it.type == MediaType.MOVIE }
            TvSearchTypeFilter.SERIES -> combinedPool.filter { it.type == MediaType.TV_SERIES || it.type == MediaType.OVA }
        }
    }

    val ambientItem = focusedMedia?.takeIf { f -> visibleItems.any { it.id == f.id && it.providerId == f.providerId } }
        ?: visibleItems.firstOrNull()
    val ambientDetails = ambientItem?.let { state.focusedDetails[searchHeroKey(it)] }

    // Enrich focused search title progressively for Title Logo, Backdrop, IMDb Rating & Synopsis
    LaunchedEffect(ambientItem?.providerId, ambientItem?.id) {
        val target = ambientItem ?: return@LaunchedEffect
        if (!state.focusedDetails.containsKey(searchHeroKey(target))) {
            delay(100L)
        }
        onRequestFocusedDetails(target)
    }

    val ambientImageUrl = ambientDetails?.backdropUrl?.takeIf { it.isNotBlank() }
        ?: ambientItem?.backdropUrl?.takeIf { it.isNotBlank() }
        ?: ambientItem?.posterUrl

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF07090D))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .tvBlockFocus(providerPickerOpen)
        ) {
            // Full-bleed dynamic cinema backdrop matching focused search result
            Crossfade(
                targetState = ambientImageUrl,
                animationSpec = tween(400),
                label = "tvSearchBackdrop"
            ) { bgUrl ->
                if (!bgUrl.isNullOrBlank()) {
                    val bgReq = rememberKestrelImageRequest(
                        bgUrl,
                        ambientDetails?.posterHeaders?.takeIf { it.isNotEmpty() }
                            ?: ambientItem?.posterHeaders.orEmpty(),
                        1280,
                        720
                    )
                    if (bgReq != null) {
                        AsyncImage(
                            model = bgReq,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.TopCenter,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            // Cinema multi-directional dark gradient scrim
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.0f to Color(0xEB07090D),
                                0.38f to Color(0xD807090D),
                                0.72f to Color(0xB807090D),
                                1.0f to Color(0xCF07090D)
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
                                0.0f to Color(0xBA07090D),
                                0.36f to Color(0x8807090D),
                                0.78f to Color(0xDF06070A),
                                1.0f to Color(0xF606070A)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Top Header Bar: Left `< 🔍 Search` pill + Right Interactive Provider Selector Pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    var pillFocused by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .onFocusChanged { pillFocused = it.isFocused || it.hasFocus }
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.05f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                                focusedBackground = Color.White,
                                unfocusedBackground = Color.Black.copy(alpha = 0.44f),
                                onClick = { openSidebar?.invoke() }
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val tint = if (pillFocused) Color.Black else Color.White
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                            contentDescription = "Menu",
                            tint = tint,
                            modifier = Modifier.size(16.dp)
                        )
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Search",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = tint
                        )
                    }

                    if (state.providers.isNotEmpty()) {
                        TvSearchProviderSelectorPill(
                            selectedProviderName = if (state.singleProviderMode) state.selectedProviderName else null,
                            providerCount = state.providers.size,
                            isLoading = state.isSearching,
                            focusRequester = providerButtonFocusRequester,
                            onClick = { providerPickerOpen = true }
                        )
                    }
                }

                // Full-width Frosted Search Bar with Voice Search
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .tvFocusable(
                            shape = RoundedCornerShape(16.dp),
                            focusedScale = 1.005f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = if (searchFocused) Color.White else Color.White.copy(alpha = 0.16f),
                            focusedBackground = Color.White.copy(alpha = 0.14f),
                            unfocusedBackground = Color.Black.copy(alpha = 0.42f),
                            onClick = {
                                runCatching { inputFocusRequester.requestFocus() }
                                keyboardController?.show()
                            }
                        )
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.80f),
                        modifier = Modifier.size(19.dp)
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (state.query.isEmpty()) {
                            Text(
                                text = if (state.singleProviderMode && state.selectedProviderName != null) {
                                    "Search ${state.selectedProviderName}…"
                                } else {
                                    "Search movies, TV shows & anime…"
                                },
                                color = Color.White.copy(alpha = 0.54f),
                                fontSize = 14.5.sp
                            )
                        }
                        BasicTextField(
                            value = state.query,
                            onValueChange = onLiveQueryChanged,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = Color.White,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            cursorBrush = SolidColor(colors.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    keyboardController?.hide()
                                    onSubmitLiveSearch()
                                },
                                onDone = {
                                    keyboardController?.hide()
                                    onSubmitLiveSearch()
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(inputFocusRequester)
                                .onFocusChanged { searchFocused = it.isFocused }
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyUp &&
                                        (ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                                    ) {
                                        keyboardController?.hide()
                                        onSubmitLiveSearch()
                                        true
                                    } else {
                                        false
                                    }
                                }
                        )
                    }

                    if (state.query.isNotEmpty()) {
                        var clearFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .onFocusChanged { clearFocused = it.isFocused || it.hasFocus }
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedBorderColor = Color.White,
                                    focusedBackground = Color.White,
                                    unfocusedBackground = Color.White.copy(alpha = 0.14f),
                                    onClick = { onLiveQueryChanged("") }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear",
                                tint = if (clearFocused) Color.Black else Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    var voiceFocused by remember { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .onFocusChanged { voiceFocused = it.isFocused || it.hasFocus }
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.04f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = Color.Transparent,
                                focusedBackground = Color.White,
                                unfocusedBackground = Color.White.copy(alpha = 0.12f),
                                onClick = launchVoiceSearch
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val vTint = if (voiceFocused) Color.Black else Color.White.copy(alpha = 0.92f)
                        Icon(
                            imageVector = Icons.Outlined.Mic,
                            contentDescription = "Voice Search",
                            tint = vTint,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Voice",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = vTint
                        )
                    }
                }

                // Two-column main area: Left Compact D-Pad Keyboard + Right Live Cinema Preview & Rated Poster Grid
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // LEFT: On-Screen D-Pad Keyboard Card
                    Column(
                        modifier = Modifier
                            .width(292.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black.copy(alpha = 0.42f))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                            .padding(13.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        // abc / 123 mode switcher
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TvKeyboardModeChip(
                                label = "abc",
                                selected = !numericMode,
                                onClick = { numericMode = false }
                            )
                            TvKeyboardModeChip(
                                label = "123",
                                selected = numericMode,
                                onClick = { numericMode = true }
                            )
                        }

                        val keyRows = if (numericMode) NumKeyRows else AlphaKeyRows
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            keyRows.forEach { rowKeys ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    rowKeys.forEach { keyChar ->
                                        var keyFocused by remember { mutableStateOf(false) }
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(38.dp)
                                                .onFocusChanged { keyFocused = it.isFocused || it.hasFocus }
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(10.dp),
                                                    focusedScale = 1.07f,
                                                    focusedBorderColor = Color.White,
                                                    unfocusedBorderColor = Color.White.copy(alpha = 0.07f),
                                                    focusedBackground = Color.White,
                                                    unfocusedBackground = Color.White.copy(alpha = 0.10f),
                                                    onClick = { onLiveQueryChanged(state.query + keyChar) }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = keyChar,
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (keyFocused) Color.Black else Color.White
                                            )
                                        }
                                    }
                                    if (rowKeys.size < 6) {
                                        repeat(6 - rowKeys.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        // Bottom Control Row: SPACE | Backspace | CLEAR | Mic
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            var spaceFocused by remember { mutableStateOf(false) }
                            Box(
                                modifier = Modifier
                                    .weight(1.45f)
                                    .height(38.dp)
                                    .onFocusChanged { spaceFocused = it.isFocused || it.hasFocus }
                                    .tvFocusable(
                                        shape = RoundedCornerShape(10.dp),
                                        focusedScale = 1.04f,
                                        focusedBorderColor = Color.White,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                                        focusedBackground = Color.White,
                                        unfocusedBackground = Color.White.copy(alpha = 0.11f),
                                        onClick = {
                                            if (state.query.isNotEmpty() && !state.query.endsWith(' ')) {
                                                onLiveQueryChanged(state.query + " ")
                                            }
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "SPACE",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (spaceFocused) Color.Black else Color.White
                                )
                            }

                            var bkFocused by remember { mutableStateOf(false) }
                            Box(
                                modifier = Modifier
                                    .weight(0.95f)
                                    .height(38.dp)
                                    .onFocusChanged { bkFocused = it.isFocused || it.hasFocus }
                                    .tvFocusable(
                                        shape = RoundedCornerShape(10.dp),
                                        focusedScale = 1.04f,
                                        focusedBorderColor = Color.White,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                                        focusedBackground = Color.White,
                                        unfocusedBackground = Color.White.copy(alpha = 0.11f),
                                        onClick = {
                                            if (state.query.isNotEmpty()) {
                                                onLiveQueryChanged(state.query.dropLast(1))
                                            }
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Backspace,
                                    contentDescription = "Backspace",
                                    tint = if (bkFocused) Color.Black else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }

                            var clrFocused by remember { mutableStateOf(false) }
                            Box(
                                modifier = Modifier
                                    .weight(1.2f)
                                    .height(38.dp)
                                    .onFocusChanged { clrFocused = it.isFocused || it.hasFocus }
                                    .tvFocusable(
                                        shape = RoundedCornerShape(10.dp),
                                        focusedScale = 1.04f,
                                        focusedBorderColor = Color.White,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                                        focusedBackground = Color.White,
                                        unfocusedBackground = Color.White.copy(alpha = 0.11f),
                                        onClick = { onLiveQueryChanged("") }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "CLEAR",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (clrFocused) Color.Black else Color.White
                                )
                            }

                            var micFocused by remember { mutableStateOf(false) }
                            Box(
                                modifier = Modifier
                                    .weight(0.85f)
                                    .height(38.dp)
                                    .onFocusChanged { micFocused = it.isFocused || it.hasFocus }
                                    .tvFocusable(
                                        shape = RoundedCornerShape(10.dp),
                                        focusedScale = 1.04f,
                                        focusedBorderColor = Color.White,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                                        focusedBackground = Color.White,
                                        unfocusedBackground = Color.White.copy(alpha = 0.11f),
                                        onClick = launchVoiceSearch
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Mic,
                                    contentDescription = "Voice",
                                    tint = if (micFocused) Color.Black else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    // RIGHT: Live Focused Cinema Preview + Network & Type Filters + 2:3 Rated Poster Grid
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Live Focused Title Cinema Preview (Title Logo, Metadata, Rating, Synopsis)
                        if (ambientItem != null) {
                            TvSearchFocusedHeroPreview(
                                item = ambientItem,
                                details = ambientDetails
                            )
                        }

                        // Row 1: Streaming Network Chips + Reset
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            items(TvSearchNetworks, key = { it.filter.name }) { chip ->
                                val selected = state.selectedNetwork == chip.filter
                                var chipFocused by remember { mutableStateOf(false) }
                                Row(
                                    modifier = Modifier
                                        .onFocusChanged { chipFocused = it.isFocused || it.hasFocus }
                                        .tvFocusable(
                                            shape = CircleShape,
                                            focusedScale = 1.05f,
                                            focusedBorderColor = Color.White,
                                            unfocusedBorderColor = if (selected) Color.White.copy(alpha = 0.80f) else Color.White.copy(alpha = 0.12f),
                                            focusedBackground = Color.White,
                                            unfocusedBackground = if (selected) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.36f),
                                            onClick = { onSelectNetwork(chip.filter) }
                                        )
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (chip.badgeText != null) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(chip.badgeColor.copy(alpha = if (chipFocused) 0.95f else 0.85f))
                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = chip.badgeText,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (chip.filter == StreamingServiceFilter.APPLE_TV) Color.Black else Color.White
                                            )
                                        }
                                    }
                                    Text(
                                        text = chip.label,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (chipFocused) Color.Black else Color.White,
                                        maxLines = 1
                                    )
                                }
                            }

                            item(key = "tv_search_reset") {
                                var resetFocused by remember { mutableStateOf(false) }
                                Row(
                                    modifier = Modifier
                                        .onFocusChanged { resetFocused = it.isFocused || it.hasFocus }
                                        .tvFocusable(
                                            shape = CircleShape,
                                            focusedScale = 1.05f,
                                            focusedBorderColor = Color.White,
                                            unfocusedBorderColor = Color.White.copy(alpha = 0.12f),
                                            focusedBackground = Color.White,
                                            unfocusedBackground = Color.Black.copy(alpha = 0.36f),
                                            onClick = {
                                                typeFilter = TvSearchTypeFilter.ALL
                                                onResetFilters()
                                            }
                                        )
                                        .padding(horizontal = 11.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    val rTint = if (resetFocused) Color.Black else Color.White.copy(alpha = 0.88f)
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = "Reset",
                                        tint = rTint,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Reset",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = rTint
                                    )
                                }
                            }
                        }

                        // Row 2: Content Type Filters + Live Count Header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(TvSearchTypeFilter.entries) { filter ->
                                    val selected = typeFilter == filter
                                    var fFocused by remember { mutableStateOf(false) }
                                    Box(
                                        modifier = Modifier
                                            .onFocusChanged { fFocused = it.isFocused || it.hasFocus }
                                            .tvFocusable(
                                                shape = CircleShape,
                                                focusedScale = 1.05f,
                                                focusedBorderColor = Color.White,
                                                unfocusedBorderColor = if (selected) Color.White else Color.White.copy(alpha = 0.12f),
                                                focusedBackground = Color.White,
                                                unfocusedBackground = if (selected) Color.White.copy(alpha = 0.90f) else Color.Black.copy(alpha = 0.36f),
                                                onClick = { typeFilter = filter }
                                            )
                                            .padding(horizontal = 14.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = filter.label,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected || fFocused) Color.Black else Color.White
                                        )
                                    }
                                }
                            }

                            val headerLabel = buildString {
                                if (state.query.isNotBlank()) {
                                    append("\"${state.query.trim()}\"")
                                } else {
                                    val netLabel = TvSearchNetworks.firstOrNull { it.filter == state.selectedNetwork }?.label
                                    append(if (state.selectedNetwork == StreamingServiceFilter.ALL) "Trending" else netLabel ?: "Discover")
                                }
                                append(" (${visibleItems.size})")
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (state.isSearching || (state.query.isBlank() && state.isLoadingDiscovery)) {
                                    CircularProgressIndicator(
                                        color = colors.accent,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Text(
                                    text = headerLabel,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White.copy(alpha = 0.82f),
                                    maxLines = 1
                                )
                            }
                        }

                        // Results / Discovery 2:3 Rated Poster Grid (matching redesigned TV Home posters)
                        when {
                            visibleItems.isEmpty() && (state.isSearching || state.isLoadingDiscovery) -> {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = colors.accent)
                                }
                            }

                            visibleItems.isEmpty() -> {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (state.query.isNotBlank()) {
                                            "No results found for \"${state.query.trim()}\""
                                        } else {
                                            "Type on the keyboard or use Voice Search to discover titles"
                                        },
                                        fontSize = 14.sp,
                                        color = Color.White.copy(alpha = 0.65f)
                                    )
                                }
                            }

                            else -> {
                                val minPosterCell = (128f * tvPosterScale.coerceIn(0.80f, 1.35f)).dp
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = minPosterCell),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    gridItemsIndexed(
                                        visibleItems,
                                        key = { idx, item -> "${item.providerId}:${item.id}:$idx" }
                                    ) { _, item ->
                                        TvModernSearchPosterCard(
                                            item = item,
                                            showProviderBadge = !state.singleProviderMode && state.query.isNotBlank(),
                                            onFocused = { focusedMedia = item },
                                            onClick = { onOpenMedia(item) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (providerPickerOpen) {
            TvSearchProviderPickerModal(
                providers = state.providers,
                selectedProviderId = if (state.singleProviderMode) state.selectedProviderId else null,
                onSelectProvider = { id ->
                    providerPickerOpen = false
                    onSelectProviderFilter(id)
                },
                onOpenExtensions = {
                    providerPickerOpen = false
                    onOpenExtensions()
                },
                onDismiss = { providerPickerOpen = false }
            )
        }
    }
}

/**
 * Compact Cinema Spotlight Preview at the top of TV Search's right column:
 * live-updates Title Logo, Type/Genres/Cert/Quality/IMDb Rating/Runtime/Year & Synopsis as D-Pad moves.
 */
@Composable
private fun TvSearchFocusedHeroPreview(
    item: MediaSummary,
    details: MediaDetails?
) {
    Crossfade(
        targetState = item to details,
        animationSpec = tween(220),
        label = "tvSearchHeroPreview"
    ) { (media, enriched) ->
        val headers = enriched?.posterHeaders?.takeIf { it.isNotEmpty() } ?: media.posterHeaders
        val logoUrl = enriched?.logoUrl?.takeIf { it.isNotBlank() }
        var logoFailed by remember(logoUrl) { mutableStateOf(false) }
        val rawLogoReq = rememberKestrelImageRequest(logoUrl, headers, 520, 180)
        val logoReq = if (!logoFailed) rawLogoReq else null

        val typeLabel = media.searchTypeLabel()
        val genreNames = (enriched?.tags?.takeIf { it.isNotEmpty() } ?: media.genres).take(2)
        val typeAndGenres = (listOf(typeLabel) + genreNames).joinToString(" • ")
        val certText = enriched?.contentRating?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.US)
        val qualityText = media.qualityLabel?.trim()?.takeIf { it.isNotEmpty() }?.uppercase(Locale.US)
        val rating = enriched?.rating?.takeIf { it > 0.0 } ?: media.rating?.takeIf { it > 0.0 }
        val runtimeText = enriched?.durationMinutes?.takeIf { it > 0 }?.let { m ->
            if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
        }
        val yearText = (enriched?.year ?: media.year)?.toString()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black.copy(alpha = 0.42f))
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (logoReq != null) {
                AsyncImage(
                    model = logoReq,
                    contentDescription = media.title,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    onError = { logoFailed = true },
                    modifier = Modifier
                        .widthIn(max = 220.dp)
                        .heightIn(min = 26.dp, max = 44.dp)
                )
            } else {
                Text(
                    text = media.title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (media.type == MediaType.MOVIE) Icons.Outlined.Movie else Icons.Outlined.Tv,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = typeAndGenres,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.90f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                if (certText != null) {
                    Text(
                        text = certText,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.White.copy(alpha = 0.16f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.40f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }

                if (qualityText != null) {
                    Text(
                        text = qualityText,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF93C5FD),
                        modifier = Modifier
                            .border(0.8.dp, Color(0xFF93C5FD).copy(alpha = 0.50f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }

                if (rating != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color(0xFFF5C518))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "IMDb",
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.Black
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f", rating),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }

                val tail = listOfNotNull(runtimeText, yearText).joinToString(" • ")
                if (tail.isNotEmpty()) {
                    Text(
                        text = "• $tail",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1
                    )
                }
            }

            val plot = enriched?.plot?.trim()?.takeIf { it.isNotEmpty() }
            if (plot != null) {
                Text(
                    text = plot,
                    fontSize = 11.5.sp,
                    lineHeight = 15.5.sp,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Top-right interactive Provider Selector pill for TV Search (matches TV Home's top-right provider pill).
 */
@Composable
private fun TvSearchProviderSelectorPill(
    selectedProviderName: String?,
    providerCount: Int,
    isLoading: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    var focused by remember { mutableStateOf(false) }
    val label = selectedProviderName ?: "All Providers"

    Row(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.05f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = if (selectedProviderName != null) {
                    colors.accent.copy(alpha = 0.65f)
                } else {
                    Color.White.copy(alpha = 0.22f)
                },
                focusedBackground = Color.White,
                unfocusedBackground = Color.Black.copy(alpha = 0.50f),
                focusRequester = focusRequester,
                onClick = onClick
            )
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        val tint = if (focused) Color.Black else Color.White.copy(alpha = 0.94f)
        Icon(
            imageVector = if (selectedProviderName != null) Icons.Outlined.Extension else Icons.Outlined.Public,
            contentDescription = null,
            tint = if (focused) Color.Black else if (selectedProviderName != null) colors.accent else Color.White.copy(alpha = 0.90f),
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 175.dp)
        )
        if (isLoading) {
            CircularProgressIndicator(
                color = if (focused) Color.Black else colors.accent,
                strokeWidth = 2.dp,
                modifier = Modifier.size(12.dp)
            )
        } else if (selectedProviderName == null && providerCount > 0) {
            Text(
                text = providerCount.toString(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = if (focused) Color.White else Color.White.copy(alpha = 0.85f),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (focused) Color.Black.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            )
        }
        Icon(
            imageVector = Icons.Outlined.KeyboardArrowDown,
            contentDescription = "Switch Search Provider",
            tint = tint.copy(alpha = 0.85f),
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun TvSearchProviderPickerModal(
    providers: List<SearchProviderChoice>,
    selectedProviderId: String?,
    onSelectProvider: (String?) -> Unit,
    onOpenExtensions: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KestrelTheme.colors
    val initialFocus = remember { FocusRequester() }

    TvModalFocusScope(
        initialFocus = initialFocus,
        contentAlignment = Alignment.CenterEnd,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        Column(
            modifier = Modifier
                .width(368.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
                .background(Color(0xFF0E1015).copy(alpha = 0.97f))
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Search Provider",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Text(
                        text = "Scope search across all or one provider",
                        fontSize = 11.5.sp,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                }

                var closeFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .onFocusChanged { closeFocused = it.isFocused || it.hasFocus }
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.08f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                            focusedBackground = Color.White,
                            unfocusedBackground = Color.White.copy(alpha = 0.08f),
                            onClick = onDismiss
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close",
                        tint = if (closeFocused) Color.Black else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "search_provider_all") {
                    TvSearchProviderRow(
                        name = "All Providers",
                        subtitle = "Search all ${providers.size} active sources & TMDB",
                        selected = selectedProviderId == null,
                        isAll = true,
                        focusRequester = if (selectedProviderId == null) initialFocus else null,
                        onClick = { onSelectProvider(null) }
                    )
                }

                items(providers, key = { it.providerId }) { provider ->
                    val selected = selectedProviderId == provider.providerId
                    TvSearchProviderRow(
                        name = provider.name,
                        subtitle = "Dedicated provider search",
                        selected = selected,
                        isAll = false,
                        focusRequester = if (selected) initialFocus else null,
                        onClick = { onSelectProvider(provider.providerId) }
                    )
                }
            }

            var extFocused by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { extFocused = it.isFocused || it.hasFocus }
                    .tvFocusable(
                        shape = RoundedCornerShape(12.dp),
                        focusedScale = 1.02f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = colors.accent.copy(alpha = 0.45f),
                        focusedBackground = Color.White,
                        unfocusedBackground = colors.accent.copy(alpha = 0.22f),
                        onClick = onOpenExtensions
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                val eTint = if (extFocused) Color.Black else Color.White
                Icon(
                    imageVector = Icons.Outlined.Extension,
                    contentDescription = null,
                    tint = eTint,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Manage Extensions",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = eTint
                )
            }
        }
    }
}

@Composable
private fun TvSearchProviderRow(
    name: String,
    subtitle: String,
    selected: Boolean,
    isAll: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    var focused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .tvFocusable(
                shape = RoundedCornerShape(13.dp),
                focusedScale = 1.02f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = if (selected) colors.accent.copy(alpha = 0.70f) else Color.White.copy(alpha = 0.08f),
                focusedBackground = Color.White,
                unfocusedBackground = if (selected) colors.accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.05f),
                focusRequester = focusRequester,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(if (focused) Color.Black.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isAll) Icons.Outlined.Public else Icons.Outlined.Extension,
                contentDescription = null,
                tint = if (focused) Color.Black else if (selected) colors.accent else Color.White.copy(alpha = 0.88f),
                modifier = Modifier.size(17.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = name,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (focused) Color.Black else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = if (focused) Color.Black.copy(alpha = 0.70f) else Color.White.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (focused) Color.Black else colors.accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = "Selected",
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun TvKeyboardModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.05f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = Color.Transparent,
                focusedBackground = Color.White,
                unfocusedBackground = if (selected) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f),
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (focused) Color.Black else Color.White
        )
    }
}

/**
 * 2:3 Rated Poster Card for TV Modern Search matching the redesigned TV Home posters:
 * top-right golden `★` rating badge, top-left quality/provider tag, and `MOVIE   2026` + bold Title below.
 */
@Composable
private fun TvModernSearchPosterCard(
    item: MediaSummary,
    showProviderBadge: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val posterReq = rememberKestrelImageRequest(item.posterUrl, item.posterHeaders, 320, 480)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .tvFocusable(
                    shape = RoundedCornerShape(12.dp),
                    focusedScale = 1.05f,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.10f),
                    focusedBackground = colors.surfaceHigh,
                    unfocusedBackground = colors.surfaceLow,
                    onFocused = onFocused,
                    onClick = onClick
                )
        ) {
            if (posterReq != null) {
                AsyncImage(
                    model = posterReq,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.58f to Color.Transparent,
                                1.0f to Color.Black.copy(alpha = 0.56f)
                            )
                        )
                    )
            )

            // Top-left quality or provider tag
            val topLeftTag = item.qualityLabel?.takeIf { it.isNotBlank() }?.uppercase(Locale.US)
                ?: if (showProviderBadge && item.providerName.isNotBlank() && item.providerName != "Catalog") {
                    item.providerName.take(10)
                } else {
                    null
                }
            if (topLeftTag != null) {
                Text(
                    text = topLeftTag,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.74f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }

            // Top-right golden star rating tag (`★ 8.2`)
            item.rating?.takeIf { it > 0.0 }?.let { score ->
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = Color(0xFFFBBF24),
                        modifier = Modifier.size(10.dp)
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f", score),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        // Below poster: `MOVIE   2026` row + bold Title
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = item.searchTypeUpperLabel(),
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.5.sp,
                color = Color.White.copy(alpha = 0.62f),
                maxLines = 1
            )
            item.year?.let { y ->
                Text(
                    text = y.toString(),
                    fontSize = 9.5.sp,
                    color = Color.White.copy(alpha = 0.62f),
                    maxLines = 1
                )
            }
        }

        Text(
            text = item.title,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun MediaSummary.searchTypeLabel(): String = when (type) {
    MediaType.MOVIE -> "Movie"
    MediaType.TV_SERIES -> "TV Show"
    MediaType.ANIME -> "Anime"
    MediaType.OVA -> "OVA"
    MediaType.LIVE -> "Live"
    MediaType.CARTOON -> "Cartoon"
    MediaType.DOCUMENTARY -> "Doc"
    MediaType.OTHER -> "Other"
}

private fun MediaSummary.searchTypeUpperLabel(): String = when (type) {
    MediaType.MOVIE -> "MOVIE"
    MediaType.TV_SERIES -> "SERIES"
    MediaType.ANIME -> "ANIME"
    MediaType.OVA -> "OVA"
    MediaType.LIVE -> "LIVE"
    MediaType.CARTOON -> "CARTOON"
    MediaType.DOCUMENTARY -> "DOC"
    MediaType.OTHER -> "OTHER"
}

@Composable
private fun TvClassicSearchScreen(
    state: SearchUiState,
    tvPosterScale: Float = 1.0f,
    onQueryChanged: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onSelectProviderFilter: (String?) -> Unit,
    onSelectSingleProvider: (String) -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val keyboardController = LocalSoftwareKeyboardController.current
    val inputFocusRequester = remember { FocusRequester() }
    val providerButtonFocusRequester = remember { FocusRequester() }
    var searchFocused by remember { mutableStateOf(false) }
    var typeFilter by remember { mutableStateOf(TvSearchTypeFilter.ALL) }
    var providerPickerOpen by remember { mutableStateOf(false) }
    val recentSearches = remember {
        mutableStateListOf("Inception", "Assassination Classroom", "Dune", "Spirited Away")
    }

    BackHandler(enabled = providerPickerOpen) {
        providerPickerOpen = false
    }

    val safeScale = tvPosterScale.coerceIn(0.75f, 1.45f)
    val posterWidth = (146f * safeScale).dp
    val posterHeight = (210f * safeScale).dp

    val submitAndSave: () -> Unit = {
        val trimmed = state.query.trim()
        if (trimmed.length >= 2) {
            recentSearches.remove(trimmed)
            recentSearches.add(0, trimmed)
            if (recentSearches.size > 6) recentSearches.removeAt(recentSearches.lastIndex)
        }
        keyboardController?.hide()
        onSubmitSearch()
    }

    val filteredGroups = remember(state.groups, typeFilter) {
        if (typeFilter == TvSearchTypeFilter.ALL) {
            state.groups.filter { it.items.isNotEmpty() || it.errorMessage != null }
        } else {
            state.groups.mapNotNull { group ->
                val items = group.items.filter { item ->
                    when (typeFilter) {
                        TvSearchTypeFilter.ALL -> true
                        TvSearchTypeFilter.MOVIES -> item.type == MediaType.MOVIE
                        TvSearchTypeFilter.SERIES -> item.type == MediaType.TV_SERIES || item.type == MediaType.OVA
                        TvSearchTypeFilter.ANIME -> item.type == MediaType.ANIME
                    }
                }
                if (items.isEmpty() && group.errorMessage == null) null else group.copy(items = items)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .tvBlockFocus(providerPickerOpen)
                .background(colors.canvas)
                .padding(horizontal = 32.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .tvFocusable(
                            shape = RoundedCornerShape(16.dp),
                            focusedScale = 1.01f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = if (searchFocused) Color.White else colors.borderSubtle,
                            focusedBackground = colors.surface,
                            unfocusedBackground = colors.surface,
                            onClick = {
                                runCatching { inputFocusRequester.requestFocus() }
                                keyboardController?.show()
                            }
                        )
                        .padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (state.query.isEmpty()) {
                            Text(
                                text = if (state.singleProviderMode) {
                                    "Search ${state.selectedProviderName ?: "provider"}..."
                                } else {
                                    "Search movies, series & anime..."
                                },
                                color = colors.textMuted,
                                fontSize = 15.sp
                            )
                        }
                        BasicTextField(
                            value = state.query,
                            onValueChange = onQueryChanged,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = colors.textPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(colors.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { submitAndSave() },
                                onDone = { submitAndSave() }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(inputFocusRequester)
                                .onFocusChanged { searchFocused = it.isFocused }
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyUp &&
                                        (ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                                    ) {
                                        submitAndSave()
                                        true
                                    } else {
                                        false
                                    }
                                }
                        )
                    }
                    if (state.query.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedBorderColor = Color.White,
                                    focusedBackground = colors.surfaceHigh,
                                    unfocusedBackground = colors.surfaceLow,
                                    onClick = { onQueryChanged("") }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Clear",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .height(54.dp)
                        .tvFocusable(
                            shape = RoundedCornerShape(16.dp),
                            focusedScale = 1.05f,
                            focusedBorderColor = Color.White,
                            focusedBackground = colors.accent,
                            unfocusedBackground = colors.accent.copy(alpha = 0.85f),
                            onClick = submitAndSave
                        )
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Search",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onAccent
                    )
                }

                if (state.providers.isNotEmpty()) {
                    TvSearchProviderSelectorPill(
                        selectedProviderName = if (state.singleProviderMode) state.selectedProviderName else null,
                        providerCount = state.providers.size,
                        isLoading = state.isSearching,
                        focusRequester = providerButtonFocusRequester,
                        onClick = { providerPickerOpen = true }
                    )
                }
            }

            // Content Type Filter Bar
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(TvSearchTypeFilter.entries) { filter ->
                    val selected = typeFilter == filter
                    Box(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.05f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                focusedBackground = if (selected) Color.White else colors.surfaceHigh,
                                unfocusedBackground = if (selected) colors.accent else colors.surfaceLow,
                                onClick = { typeFilter = filter }
                            )
                            .padding(horizontal = 16.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = filter.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) Color.Black else colors.textPrimary
                        )
                    }
                }
            }

            when {
                state.activeProviderCount == 0 -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Extension,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "No Search Providers Enabled",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Box(
                                modifier = Modifier
                                    .tvFocusable(
                                        shape = CircleShape,
                                        focusedScale = 1.05f,
                                        focusedBorderColor = Color.White,
                                        focusedBackground = colors.accent,
                                        unfocusedBackground = colors.accent,
                                        onClick = onOpenExtensions
                                    )
                                    .padding(horizontal = 22.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "Open Extensions",
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onAccent
                                )
                            }
                        }
                    }
                }

                state.isSearching -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent)
                    }
                }

                !state.hasSearched -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Recent & Suggested Searches",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textSecondary
                        )
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(0.55f)
                        ) {
                            items(recentSearches, key = { it }) { suggestion ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvFocusable(
                                            shape = RoundedCornerShape(12.dp),
                                            focusedScale = 1.02f,
                                            focusedBorderColor = Color.White,
                                            focusedBackground = colors.surfaceHigh,
                                            unfocusedBackground = colors.surfaceLow,
                                            onClick = {
                                                onQueryChanged(suggestion)
                                                onSubmitSearch()
                                            }
                                        )
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = suggestion,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.textPrimary
                                    )
                                    Icon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = null,
                                        tint = colors.textMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                filteredGroups.isEmpty() || filteredGroups.all { it.items.isEmpty() && it.errorMessage == null } -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No results found for \"${state.query}\"",
                            fontSize = 16.sp,
                            color = colors.textSecondary
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        contentPadding = PaddingValues(bottom = 32.dp)
                    ) {
                        itemsIndexed(filteredGroups, key = { idx, g -> "${g.providerId}_$idx" }) { _, group ->
                            if (group.items.isNotEmpty() || group.errorMessage != null) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = if (group.errorMessage != null) {
                                            "${group.providerName} (Error)"
                                        } else {
                                            "${group.providerName} (${group.items.size})"
                                        },
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary
                                    )
                                    if (group.errorMessage != null) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(colors.surfaceLow)
                                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.ErrorOutline,
                                                contentDescription = null,
                                                tint = colors.statusError,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = group.errorMessage!!,
                                                fontSize = 13.sp,
                                                color = colors.textSecondary
                                            )
                                        }
                                    } else {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                            itemsIndexed(group.items, key = { idx, item -> "${item.id}_$idx" }) { _, item ->
                                                val req = rememberKestrelImageRequest(item.posterUrl, item.posterHeaders, 320, 460)
                                                Column(
                                                    modifier = Modifier.width(posterWidth),
                                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(posterHeight)
                                                            .tvFocusable(
                                                                shape = RoundedCornerShape(12.dp),
                                                                focusedScale = 1.05f,
                                                                focusedBorderColor = Color.White,
                                                                unfocusedBorderColor = Color.White.copy(alpha = 0.10f),
                                                                focusedBackground = colors.surfaceHigh,
                                                                unfocusedBackground = colors.surfaceLow,
                                                                onClick = { onOpenMedia(item) }
                                                            )
                                                    ) {
                                                        if (req != null) {
                                                            AsyncImage(
                                                                model = req,
                                                                contentDescription = item.title,
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier.fillMaxSize()
                                                            )
                                                        }
                                                        item.rating?.takeIf { it > 0.0 }?.let { score ->
                                                            Row(
                                                                modifier = Modifier
                                                                    .align(Alignment.TopEnd)
                                                                    .padding(7.dp)
                                                                    .clip(RoundedCornerShape(6.dp))
                                                                    .background(Color.Black.copy(alpha = 0.78f))
                                                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Filled.Star,
                                                                    contentDescription = null,
                                                                    tint = Color(0xFFFBBF24),
                                                                    modifier = Modifier.size(11.dp)
                                                                )
                                                                Text(
                                                                    text = String.format(Locale.US, "%.1f", score),
                                                                    fontSize = 10.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = Color.White
                                                                )
                                                            }
                                                        }
                                                    }
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(
                                                            text = item.searchTypeUpperLabel(),
                                                            fontSize = 10.sp,
                                                            color = colors.textSecondary
                                                        )
                                                        item.year?.let { y ->
                                                            Text(
                                                                text = y.toString(),
                                                                fontSize = 10.sp,
                                                                color = colors.textSecondary
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = item.title,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = colors.textPrimary,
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
                    }
                }
            }
        }

        if (providerPickerOpen) {
            TvSearchProviderPickerModal(
                providers = state.providers,
                selectedProviderId = if (state.singleProviderMode) state.selectedProviderId else null,
                onSelectProvider = { id ->
                    providerPickerOpen = false
                    if (id == null) {
                        onSelectProviderFilter(null)
                    } else {
                        onSelectSingleProvider(id)
                    }
                },
                onOpenExtensions = {
                    providerPickerOpen = false
                    onOpenExtensions()
                },
                onDismiss = { providerPickerOpen = false }
            )
        }
    }
}
