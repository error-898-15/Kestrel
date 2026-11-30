// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.search

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.LocalTvOpenSidebar
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.model.TvSearchStyle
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
    modifier: Modifier = Modifier
) {
    if (tvSearchStyle == TvSearchStyle.CLASSIC) {
        TvClassicSearchScreen(
            state = state,
            tvPosterScale = tvPosterScale,
            onQueryChanged = onQueryChanged,
            onSubmitSearch = onSubmitSearch,
            onSelectSingleProvider = onSelectSingleProvider,
            onOpenExtensions = onOpenExtensions,
            onOpenMedia = onOpenMedia,
            modifier = modifier
        )
    } else {
        TvModernSearchScreen(
            state = state,
            onLiveQueryChanged = onLiveQueryChanged,
            onSubmitLiveSearch = onSubmitLiveSearch,
            onSelectNetwork = onSelectNetwork,
            onResetFilters = onResetFilters,
            onOpenMedia = onOpenMedia,
            modifier = modifier
        )
    }
}

@Composable
private fun TvModernSearchScreen(
    state: SearchUiState,
    onLiveQueryChanged: (String) -> Unit,
    onSubmitLiveSearch: () -> Unit,
    onSelectNetwork: (StreamingServiceFilter) -> Unit,
    onResetFilters: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val openSidebar = LocalTvOpenSidebar.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val inputFocusRequester = remember { FocusRequester() }
    var searchFocused by remember { mutableStateOf(false) }
    var numericMode by remember { mutableStateOf(false) }
    var typeFilter by remember { mutableStateOf(TvSearchTypeFilter.ALL) }
    var focusedMedia by remember { mutableStateOf<MediaSummary?>(null) }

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
        runCatching {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Search shows, movies & anime")
            }
            voiceLauncher.launch(intent)
        }
    }

    val combinedPool = remember(
        state.query,
        state.discoveryItems,
        state.suggestionItems,
        state.groups,
        state.selectedNetwork,
        state.singleProviderMode
    ) {
        if (state.query.isBlank()) {
            state.discoveryItems
        } else {
            val providerItems = if (state.selectedNetwork == StreamingServiceFilter.ALL || state.singleProviderMode) {
                state.groups.flatMap { it.items }
            } else if (state.selectedNetwork == StreamingServiceFilter.ANIME) {
                state.groups.flatMap { it.items }.filter { it.type == MediaType.ANIME }
            } else {
                emptyList()
            }
            val merged = ArrayList<MediaSummary>(state.suggestionItems.size + providerItems.size)
            val seen = HashSet<String>()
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

    val ambientItem = focusedMedia?.takeIf { f -> visibleItems.any { it.id == f.id } }
        ?: visibleItems.firstOrNull()
    val ambientImageUrl = ambientItem?.backdropUrl?.takeIf { it.isNotBlank() } ?: ambientItem?.posterUrl

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF090B0E))
    ) {
        // Dynamic ambient backdrop matching the focused / top result
        Crossfade(
            targetState = ambientImageUrl,
            animationSpec = tween(420),
            label = "tvSearchBackdrop"
        ) { bgUrl ->
            if (!bgUrl.isNullOrBlank()) {
                val bgReq = rememberKestrelImageRequest(
                    bgUrl,
                    ambientItem?.posterHeaders.orEmpty(),
                    1280,
                    720
                )
                if (bgReq != null) {
                    AsyncImage(
                        model = bgReq,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Cinema dark glass gradient scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xC8090B0E),
                            0.45f to Color(0xDC080A0D),
                            1.0f to Color(0xF206070A)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top-left floating "< Search" pill (opens overlay sidebar)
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
                            unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                            focusedBackground = Color.White,
                            unfocusedBackground = Color.White.copy(alpha = 0.10f),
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

                if (state.singleProviderMode && state.selectedProviderName != null) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.22f))
                            .border(1.dp, colors.accent.copy(alpha = 0.5f), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "Provider: ${state.selectedProviderName}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }

            // Full-width Modern Search Bar with Voice Search
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .tvFocusable(
                        shape = RoundedCornerShape(16.dp),
                        focusedScale = 1.006f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = if (searchFocused) Color.White else Color.White.copy(alpha = 0.14f),
                        focusedBackground = Color.White.copy(alpha = 0.13f),
                        unfocusedBackground = Color.White.copy(alpha = 0.08f),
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
                    tint = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.size(20.dp)
                )
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (state.query.isEmpty()) {
                        Text(
                            text = if (state.singleProviderMode) {
                                "Search ${state.selectedProviderName ?: "provider"}..."
                            } else {
                                "Shows, Movies, Anime, and More"
                            },
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    BasicTextField(
                        value = state.query,
                        onValueChange = onLiveQueryChanged,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = Color.White,
                            fontSize = 17.sp,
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
                            .size(30.dp)
                            .onFocusChanged { clearFocused = it.isFocused || it.hasFocus }
                            .tvFocusable(
                                shape = CircleShape,
                                focusedBorderColor = Color.White,
                                focusedBackground = Color.White,
                                unfocusedBackground = Color.White.copy(alpha = 0.12f),
                                onClick = { onLiveQueryChanged("") }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear",
                            tint = if (clearFocused) Color.Black else Color.White,
                            modifier = Modifier.size(16.dp)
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
                            unfocusedBackground = Color.White.copy(alpha = 0.10f),
                            onClick = launchVoiceSearch
                        )
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val vTint = if (voiceFocused) Color.Black else Color.White.copy(alpha = 0.90f)
                    Icon(
                        imageVector = Icons.Outlined.Mic,
                        contentDescription = "Voice Search",
                        tint = vTint,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Voice Search",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = vTint
                    )
                }
            }

            // Two-column main area: Left D-Pad Keyboard + Right Filters & 3-Column Results Grid
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // LEFT: On-Screen D-Pad Keyboard Card
                Column(
                    modifier = Modifier
                        .width(302.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(22.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        keyRows.forEach { rowKeys ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                rowKeys.forEach { keyChar ->
                                    var keyFocused by remember { mutableStateOf(false) }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .onFocusChanged { keyFocused = it.isFocused || it.hasFocus }
                                            .tvFocusable(
                                                shape = RoundedCornerShape(10.dp),
                                                focusedScale = 1.07f,
                                                focusedBorderColor = Color.White,
                                                unfocusedBorderColor = Color.White.copy(alpha = 0.06f),
                                                focusedBackground = Color.White,
                                                unfocusedBackground = Color.White.copy(alpha = 0.09f),
                                                onClick = { onLiveQueryChanged(state.query + keyChar) }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = keyChar,
                                            fontSize = 15.sp,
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
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        var spaceFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .weight(1.45f)
                                .height(40.dp)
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
                                .height(40.dp)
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
                                .height(40.dp)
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
                                .height(40.dp)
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

                // RIGHT: Streaming Network Filters + Type Filters + 3-Column Results Grid
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Row 1: Streaming Networks + Reset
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
                                        unfocusedBorderColor = if (selected) Color.White.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.12f),
                                        focusedBackground = Color.White,
                                        unfocusedBackground = if (selected) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
                                        onClick = { onSelectNetwork(chip.filter) }
                                    )
                                    .padding(horizontal = 13.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                if (chip.badgeText != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(chip.badgeColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = chip.badgeText,
                                            fontSize = if (chip.badgeText.length > 2) 6.5.sp else 8.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (chip.filter == StreamingServiceFilter.APPLE_TV) Color.Black else Color.White
                                        )
                                    }
                                }
                                Text(
                                    text = chip.label,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected || chipFocused) FontWeight.Bold else FontWeight.Medium,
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
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.10f),
                                        focusedBackground = Color.White,
                                        unfocusedBackground = Color.White.copy(alpha = 0.06f),
                                        onClick = {
                                            typeFilter = TvSearchTypeFilter.ALL
                                            onResetFilters()
                                        }
                                    )
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                val rTint = if (resetFocused) Color.Black else Color.White.copy(alpha = 0.85f)
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Reset",
                                    tint = rTint,
                                    modifier = Modifier.size(14.dp)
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

                    // Row 2: Content Type Filters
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
                                        unfocusedBackground = if (selected) Color.White.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.08f),
                                        onClick = { typeFilter = filter }
                                    )
                                    .padding(horizontal = 15.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = filter.label,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected || fFocused) Color.Black else Color.White
                                )
                            }
                        }
                    }

                    // Result Count & Loading Indicator
                    val headerLabel = buildString {
                        if (state.query.isNotBlank()) {
                            append("\"${state.query.trim()}\"")
                            if (state.selectedNetwork != StreamingServiceFilter.ALL) {
                                val netLabel = TvSearchNetworks.firstOrNull { it.filter == state.selectedNetwork }?.label
                                if (netLabel != null) append(" • $netLabel")
                            }
                        } else {
                            val netLabel = TvSearchNetworks.firstOrNull { it.filter == state.selectedNetwork }?.label
                            append(if (state.selectedNetwork == StreamingServiceFilter.ALL) "Trending" else netLabel ?: "Discover")
                        }
                        if (typeFilter != TvSearchTypeFilter.ALL) {
                            append(" • ${typeFilter.label}")
                        }
                        append(" (${visibleItems.size})")
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = headerLabel,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = 0.90f)
                        )
                        if (state.isSearching || (state.query.isBlank() && state.isLoadingDiscovery)) {
                            CircularProgressIndicator(
                                color = colors.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    // Results / Suggestions Grid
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
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentPadding = PaddingValues(bottom = 24.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                gridItemsIndexed(
                                    visibleItems,
                                    key = { idx, item -> "${item.providerId}:${item.id}:$idx" }
                                ) { _, item ->
                                    TvModernSearchResultCard(
                                        item = item,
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

@Composable
private fun TvModernSearchResultCard(
    item: MediaSummary,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val posterReq = rememberKestrelImageRequest(item.posterUrl, item.posterHeaders, 200, 300)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(82.dp)
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
            .tvFocusable(
                shape = RoundedCornerShape(14.dp),
                focusedScale = 1.03f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                focusedBackground = Color.White,
                unfocusedBackground = Color.White.copy(alpha = 0.08f),
                onFocused = onFocused,
                onClick = onClick
            )
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .width(46.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White.copy(alpha = 0.10f))
        ) {
            if (posterReq != null) {
                AsyncImage(
                    model = posterReq,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = item.title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isFocused) Color.Black else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val typeLabel = when (item.type) {
                MediaType.MOVIE -> "Movie"
                MediaType.TV_SERIES -> "TV Show"
                MediaType.ANIME -> "Anime"
                MediaType.OVA -> "OVA"
                MediaType.LIVE -> "Live"
                MediaType.CARTOON -> "Cartoon"
                MediaType.DOCUMENTARY -> "Doc"
                MediaType.OTHER -> "Other"
            }
            val metaDetail = listOfNotNull(
                typeLabel,
                item.genres.firstOrNull(),
                item.year?.toString()
            ).joinToString(" • ")

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                item.rating?.takeIf { it > 0.0 }?.let { score ->
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        tint = Color(0xFFF5C518),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f", score),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isFocused) Color(0xFF1F2937) else Color.White.copy(alpha = 0.88f)
                    )
                    Text(
                        text = "•",
                        fontSize = 11.sp,
                        color = if (isFocused) Color(0xFF4B5563) else Color.White.copy(alpha = 0.55f)
                    )
                }
                Text(
                    text = metaDetail,
                    fontSize = 11.sp,
                    color = if (isFocused) Color(0xFF4B5563) else Color.White.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TvClassicSearchScreen(
    state: SearchUiState,
    tvPosterScale: Float = 1.0f,
    onQueryChanged: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onSelectSingleProvider: (String) -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val keyboardController = LocalSoftwareKeyboardController.current
    val inputFocusRequester = remember { FocusRequester() }
    var searchFocused by remember { mutableStateOf(false) }
    var typeFilter by remember { mutableStateOf(TvSearchTypeFilter.ALL) }
    val recentSearches = remember {
        mutableStateListOf("Inception", "Assassination Classroom", "Dune", "Spirited Away")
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

    Column(
        modifier = modifier
            .fillMaxSize()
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
                            Icons.Outlined.Close,
                            contentDescription = "Clear",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .height(54.dp)
                    .tvFocusable(
                        shape = RoundedCornerShape(16.dp),
                        focusedScale = 1.04f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = colors.accent.copy(alpha = 0.65f),
                        focusedBackground = colors.accent,
                        unfocusedBackground = colors.accent.copy(alpha = 0.85f),
                        onClick = { submitAndSave() }
                    )
                    .padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = "Search",
                    tint = colors.onAccent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Search",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onAccent
                )
            }
        }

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
                            unfocusedBackground = if (selected) Color.White else colors.surfaceLow,
                            onClick = { typeFilter = filter }
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = filter.label,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) Color.Black else colors.textPrimary
                    )
                }
            }
            if (state.singleProviderMode && state.providers.isNotEmpty()) {
                items(state.providers, key = { it.providerId }) { p ->
                    val selected = p.providerId == state.selectedProviderId
                    Box(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.05f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                focusedBackground = colors.surfaceHigh,
                                unfocusedBackground = if (selected) colors.accentDim else colors.surfaceLow,
                                onClick = { onSelectSingleProvider(p.providerId) }
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = p.name,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                    }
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
                            text = "No providers enabled",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Install and enable at least one plugin to search across repositories.",
                            fontSize = 13.sp,
                            color = colors.textSecondary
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
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onAccent
                            )
                        }
                    }
                }
            }

            state.isSearching -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = colors.accent)
                        Text(
                            text = "Searching ${state.activeProviderCount} provider(s)...",
                            fontSize = 14.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            }

            !state.hasSearched || state.query.isBlank() -> {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Recent searches",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        if (recentSearches.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .tvFocusable(
                                        shape = CircleShape,
                                        focusedBorderColor = Color.White,
                                        focusedBackground = colors.surfaceHigh,
                                        unfocusedBackground = colors.surfaceLow,
                                        onClick = { recentSearches.clear() }
                                    )
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text("Clear History", fontSize = 12.sp, color = colors.textSecondary)
                            }
                        }
                    }

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(recentSearches, key = { it }) { term ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusable(
                                        shape = RoundedCornerShape(14.dp),
                                        focusedScale = 1.01f,
                                        focusedBorderColor = Color.White,
                                        unfocusedBorderColor = colors.borderSubtle,
                                        focusedBackground = colors.surfaceHigh,
                                        unfocusedBackground = colors.surfaceLow,
                                        onClick = {
                                            onQueryChanged(term)
                                            onSubmitSearch()
                                        }
                                    )
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = term,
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
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(posterHeight)
                                                        .tvFocusable(
                                                            shape = RoundedCornerShape(14.dp),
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
                                                }
                                                Text(
                                                    text = item.title,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = colors.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = listOfNotNull(
                                                        item.type.name.lowercase().replaceFirstChar { it.uppercase() },
                                                        item.year?.toString()
                                                    ).joinToString(" • "),
                                                    fontSize = 11.sp,
                                                    color = colors.textSecondary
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
}
