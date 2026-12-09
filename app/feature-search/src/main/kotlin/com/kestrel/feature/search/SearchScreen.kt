// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.search

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.EmptyStateView
import com.kestrel.core.designsystem.KestrelBackdrop
import com.kestrel.core.designsystem.KestrelBackground
import com.kestrel.core.designsystem.KestrelCard
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.MediaPosterCard
import com.kestrel.core.designsystem.SectionHeader
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.kestrelSettingsGlass
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.domain.model.AppDeviceMode
import com.kestrel.domain.model.GenreCategory
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.SearchContentCategory
import com.kestrel.domain.model.TvSearchStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    singleProviderMode: Boolean = false,
    initialProviderId: String? = null,
    initialQuery: String? = null,
    appDeviceMode: AppDeviceMode = AppDeviceMode.AUTO,
    tvPosterScale: Float = 1.0f,
    tvSearchStyle: TvSearchStyle = TvSearchStyle.MODERN,
    onOpenExtensions: () -> Unit,
    onOpenMedia: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()
    val keyboardController = LocalSoftwareKeyboardController.current
    var showProviderFilterSheet by remember { mutableStateOf(false) }

    LaunchedEffect(singleProviderMode, initialProviderId) {
        viewModel.configureScope(singleProviderMode, initialProviderId)
    }

    // Opened with a ready query (e.g. an AI Curator pick): fill the box and run the search once.
    LaunchedEffect(initialQuery) {
        val q = initialQuery?.trim().orEmpty()
        if (q.isNotEmpty() && q != state.query.trim()) {
            viewModel.onQueryChanged(q)
            viewModel.submitSearch()
        }
    }

    if (rememberIsTvLayout(appDeviceMode)) {
        TvSearchScreen(
            state = state,
            tvPosterScale = tvPosterScale,
            tvSearchStyle = tvSearchStyle,
            onQueryChanged = viewModel::onQueryChanged,
            onLiveQueryChanged = viewModel::onTvLiveQueryChanged,
            onSubmitSearch = viewModel::submitSearch,
            onSubmitLiveSearch = { viewModel.submitLiveSearch(immediate = true) },
            onSelectNetwork = viewModel::selectNetwork,
            onResetFilters = viewModel::resetTvFilters,
            onSelectSingleProvider = viewModel::selectSingleProvider,
            onOpenExtensions = onOpenExtensions,
            onOpenMedia = onOpenMedia,
            modifier = modifier
        )
        return
    }

    BackHandler(enabled = state.activeGenre != null) {
        viewModel.closeGenre()
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotEmpty()) {
                viewModel.submitPhoneSearch(overrideQuery = spoken)
            }
        }
    }

    val launchVoiceSearch: () -> Unit = {
        runCatching {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak title or genre...")
            }
            voiceLauncher.launch(intent)
        }
    }

    val filteredCount = state.selectedProviderFilterIds.size
    val activeFilterNames = remember(state.providers, state.selectedProviderFilterIds) {
        state.providers
            .filter { it.providerId in state.selectedProviderFilterIds }
            .joinToString(", ") { it.name }
    }

    KestrelBackground(modifier = modifier, style = KestrelBackdrop.Dark) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Top Rounded Dark-Glass Search Bar + Mic + Provider Filter Button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .clip(CircleShape)
                        .kestrelSettingsGlass(
                            tokens = liquid,
                            cornerRadius = 25.dp,
                            elevated = state.query.isNotEmpty()
                        )
                        .padding(start = 4.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextField(
                        value = state.query,
                        onValueChange = viewModel::onPhoneQueryChanged,
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 15.sp, color = colors.textPrimary),
                        placeholder = {
                            Text(
                                text = if (filteredCount > 0) {
                                    "Search ${activeFilterNames.ifBlank { "filtered" }}..."
                                } else {
                                    "Search movies, series, anime..."
                                },
                                color = colors.textSecondary,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (state.query.isNotEmpty()) {
                                    IconButton(
                                        onClick = { viewModel.onPhoneQueryChanged("") },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Clear",
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = launchVoiceSearch,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Mic,
                                        contentDescription = "Voice search",
                                        tint = colors.textPrimary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                keyboardController?.hide()
                                viewModel.submitPhoneSearch()
                            }
                        ),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = colors.accent
                        )
                    )
                }

                // Provider Filter Orb with Badge
                Box(contentAlignment = Alignment.TopEnd) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .kestrelSettingsGlass(
                                tokens = liquid,
                                cornerRadius = 25.dp,
                                elevated = filteredCount > 0,
                                accentTint = if (filteredCount > 0) colors.accent else null
                            )
                            .clickable { showProviderFilterSheet = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = "Provider filter",
                            tint = if (filteredCount > 0) colors.accent else colors.textPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    if (filteredCount > 0) {
                        Box(
                            modifier = Modifier
                                .offset(x = (-2).dp, y = 2.dp)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(colors.accent),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = filteredCount.toString(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onAccent
                            )
                        }
                    }
                }
            }

            // Provider Scope Pill (if filtered)
            if (filteredCount > 0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.accentDim)
                            .border(1.dp, colors.accent.copy(alpha = 0.5f), CircleShape)
                            .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Scoped: $activeFilterNames",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear scope",
                            tint = colors.accent,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { viewModel.clearProviderFilterSelection() }
                        )
                    }
                }
            }

            // Smooth Category Selector Tabs: Movies | TV Series | Anime | Asian Dramas
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SearchContentCategory.entries.forEach { category ->
                    val selected = state.selectedCategory == category
                    val bg by animateColorAsState(
                        targetValue = if (selected) colors.accent else Color.Transparent,
                        animationSpec = tween(180),
                        label = "searchCatPill"
                    )
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(CircleShape)
                            .then(
                                if (selected) {
                                    Modifier.background(bg)
                                } else {
                                    Modifier.kestrelSettingsGlass(tokens = liquid, cornerRadius = 18.dp)
                                }
                            )
                            .clickable { viewModel.selectCategory(category) }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = category.displayName,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) colors.onAccent else colors.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }

            // Main Body Content
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    // 1. Genre Browse View
                    state.activeGenre != null -> {
                        val activeGenre = state.activeGenre!!
                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 18.dp, elevated = true)
                                        .clickable { viewModel.closeGenre() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                        contentDescription = "Back to genres",
                                        tint = colors.textPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(
                                    text = "${activeGenre.name.replaceFirstChar { it.uppercase() }} • ${state.selectedCategory.displayName}",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary
                                )
                            }

                            when {
                                state.isLoadingGenre -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(bottom = navClearance),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(color = colors.accent)
                                    }
                                }
                                !state.genreError.isNullOrBlank() && state.genreItems.isEmpty() -> {
                                    EmptyStateView(
                                        icon = Icons.Outlined.ErrorOutline,
                                        title = "Couldn't load ${activeGenre.name}",
                                        description = state.genreError!!,
                                        actionLabel = "Retry",
                                        onAction = { viewModel.openGenre(activeGenre) },
                                        modifier = Modifier.padding(bottom = navClearance)
                                    )
                                }
                                state.genreItems.isEmpty() -> {
                                    EmptyStateView(
                                        icon = Icons.Outlined.Search,
                                        title = "No titles found",
                                        description = "No titles matched ${activeGenre.name} in ${state.selectedCategory.displayName}.",
                                        modifier = Modifier.padding(bottom = navClearance)
                                    )
                                }
                                else -> {
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(3),
                                        flingBehavior = rememberKestrelFling(),
                                        contentPadding = PaddingValues(
                                            start = 16.dp,
                                            end = 16.dp,
                                            top = 8.dp,
                                            bottom = navClearance + 20.dp
                                        ),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        gridItemsIndexed(
                                            state.genreItems,
                                            key = { idx, item -> "g_${item.id}_$idx" }
                                        ) { _, item ->
                                            MediaPosterCard(
                                                title = item.title,
                                                posterUrl = item.posterUrl,
                                                sourceTag = "",
                                                rating = item.rating,
                                                subtitle = item.year?.toString() ?: item.qualityLabel,
                                                posterHeaders = item.posterHeaders,
                                                onClick = { onOpenMedia(item) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Typing Live Suggestions (before explicit Submit)
                    state.query.isNotBlank() && !state.hasSearched -> {
                        val matchingRecents = remember(state.recentSearches, state.query) {
                            val q = state.query.trim().lowercase(Locale.US)
                            state.recentSearches.filter { it.lowercase(Locale.US).contains(q) }
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 6.dp,
                                bottom = navClearance + 24.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item(key = "run_explicit_search") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .kestrelSettingsGlass(
                                            tokens = liquid,
                                            cornerRadius = 16.dp,
                                            elevated = true,
                                            accentTint = colors.accent
                                        )
                                        .clickable {
                                            keyboardController?.hide()
                                            viewModel.submitPhoneSearch()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Text(
                                        text = "Search \"${state.query.trim()}\" in installed providers",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            items(matchingRecents, key = { "sr_$it" }) { recent ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 14.dp)
                                        .clickable {
                                            keyboardController?.hide()
                                            viewModel.submitPhoneSearch(recent)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = recent,
                                        fontSize = 14.sp,
                                        color = colors.textPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "Recent",
                                        fontSize = 11.sp,
                                        color = colors.textSecondary
                                    )
                                }
                            }

                            if (state.isLoadingSuggestions && state.phoneSuggestions.isEmpty()) {
                                item(key = "sug_loading") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 20.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = colors.accent,
                                            modifier = Modifier.size(24.dp),
                                            strokeWidth = 2.dp
                                        )
                                    }
                                }
                            }

                            itemsIndexed(
                                state.phoneSuggestions,
                                key = { idx, item -> "ps_${item.id}_$idx" }
                            ) { _, item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 16.dp)
                                        .clickable {
                                            keyboardController?.hide()
                                            viewModel.submitPhoneSearch(item.title)
                                        }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(44.dp)
                                            .height(62.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(colors.surfaceHigh)
                                    ) {
                                        val req = rememberKestrelImageRequest(item.posterUrl, item.posterHeaders, 88, 124)
                                        if (req != null) {
                                            AsyncImage(
                                                model = req,
                                                contentDescription = item.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = item.title,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val sub = listOfNotNull(
                                            item.year?.toString(),
                                            item.type.name.lowercase(Locale.US).replaceFirstChar { it.uppercase() }
                                        ).joinToString(" • ")
                                        if (sub.isNotBlank()) {
                                            Text(
                                                text = sub,
                                                fontSize = 12.sp,
                                                color = colors.textSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. Discovery Home (Recent Searches, For You, 2-Col Genre Cards)
                    state.query.isBlank() -> {
                        val genreRows = remember(state.genreCategories) {
                            state.genreCategories.chunked(2)
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = navClearance + 24.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if (state.recentSearches.isNotEmpty()) {
                                item(key = "recent_section") {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Recent searches",
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.textPrimary
                                            )
                                            Text(
                                                text = "Clear",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = colors.textSecondary,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable { viewModel.clearRecentSearches() }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            state.recentSearches.forEach { recent ->
                                                DiscoveryOutlineChip(
                                                    label = recent,
                                                    onClick = { viewModel.submitPhoneSearch(recent) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            item(key = "for_you_section") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "For you",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        state.forYouTags.forEach { tag ->
                                            DiscoveryOutlineChip(
                                                label = tag,
                                                onClick = { viewModel.submitPhoneSearch(tag) }
                                            )
                                        }
                                    }
                                }
                            }

                            items(genreRows.size, key = { idx -> "genre_row_$idx" }) { rowIndex ->
                                val pair = genreRows[rowIndex]
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    pair.forEach { genre ->
                                        GenreDiscoveryCard(
                                            genre = genre,
                                            artworkUrl = state.genreArtwork[genre.id] ?: genre.artworkUrl,
                                            onClick = { viewModel.openGenre(genre) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (pair.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    // 4. Provider Search Execution States
                    state.activeProviderCount == 0 -> {
                        EmptyStateView(
                            icon = Icons.Outlined.Search,
                            title = "No providers enabled",
                            description = "Install and enable at least one plugin to search across your added repositories.",
                            actionLabel = "Open Installs",
                            onAction = onOpenExtensions,
                            modifier = Modifier.padding(bottom = navClearance)
                        )
                    }

                    state.isSearching -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = navClearance),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = colors.accent)
                        }
                    }

                    state.groups.all { it.items.isEmpty() && it.errorMessage == null } -> {
                        EmptyStateView(
                            icon = Icons.Outlined.Search,
                            title = "No results found",
                            description = "No matches returned for \"${state.query}\" with the current provider scope.",
                            modifier = Modifier.padding(bottom = navClearance)
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 12.dp, bottom = navClearance + 20.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            itemsIndexed(state.groups, key = { idx, group -> "${group.providerId}_$idx" }) { _, group ->
                                if (group.items.isNotEmpty() || group.errorMessage != null) {
                                    Column(
                                        modifier = Modifier.animateItem(
                                            fadeInSpec = tween(260),
                                            placementSpec = spring(dampingRatio = 0.82f, stiffness = 360f)
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        SectionHeader(
                                            title = group.providerName,
                                            badge = if (group.errorMessage != null) "ERROR" else "${group.items.size}",
                                            modifier = Modifier.padding(horizontal = 16.dp)
                                        )
                                        if (group.errorMessage != null) {
                                            KestrelCard(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.ErrorOutline,
                                                        contentDescription = null,
                                                        tint = colors.statusError,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Text(
                                                        text = group.errorMessage!!,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = colors.textSecondary
                                                    )
                                                }
                                            }
                                        } else {
                                            LazyRow(
                                                contentPadding = PaddingValues(horizontal = 16.dp),
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                itemsIndexed(
                                                    items = group.items,
                                                    key = { idx, item -> "${item.id}_$idx" },
                                                    contentType = { _, _ -> "poster_card" }
                                                ) { _, item ->
                                                    MediaPosterCard(
                                                        title = item.title,
                                                        posterUrl = item.posterUrl,
                                                        sourceTag = "",
                                                        rating = item.rating,
                                                        subtitle = item.year?.toString() ?: item.qualityLabel,
                                                        posterHeaders = item.posterHeaders,
                                                        onClick = { onOpenMedia(item) },
                                                        modifier = Modifier.animateItem(
                                                            fadeInSpec = tween(240),
                                                            placementSpec = spring(dampingRatio = 0.8f, stiffness = 380f)
                                                        )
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

    if (showProviderFilterSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showProviderFilterSheet = false },
            sheetState = sheetState,
            containerColor = Color(0xFF141418),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Filter Search Providers",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Select 1 provider for strict isolation or multiple to compare",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                    if (state.selectedProviderFilterIds.isNotEmpty()) {
                        Text(
                            text = "All",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.accent,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { viewModel.clearProviderFilterSelection() }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                if (state.providers.isEmpty()) {
                    Text(
                        text = "No providers installed or enabled yet.",
                        color = colors.textSecondary,
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(state.providers, key = { "pf_${it.providerId}" }) { prov ->
                            val selected = prov.providerId in state.selectedProviderFilterIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) colors.accentDim else colors.surface)
                                    .border(
                                        1.dp,
                                        if (selected) colors.accent else colors.borderSubtle,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable { viewModel.toggleProviderFilterSelection(prov.providerId) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Checkbox(
                                    checked = selected,
                                    onCheckedChange = { viewModel.toggleProviderFilterSelection(prov.providerId) },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = colors.accent,
                                        checkmarkColor = colors.onAccent
                                    )
                                )
                                Text(
                                    text = prov.name,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (prov.language.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.08f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = prov.language.uppercase(Locale.US),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = { showProviderFilterSheet = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent
                    )
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Apply Scope", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun DiscoveryOutlineChip(
    label: String,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun GenreDiscoveryCard(
    genre: GenreCategory,
    artworkUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = Color(genre.tintHex)
    Box(
        modifier = modifier
            .height(106.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        tint.copy(alpha = 0.85f),
                        tint.copy(alpha = 0.45f)
                    )
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = genre.name,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 14.dp, top = 12.dp)
        )

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 8.dp, y = 10.dp)
                .width(74.dp)
                .aspectRatio(0.78f)
                .rotate(9f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.35f))
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
        ) {
            val req = rememberKestrelImageRequest(artworkUrl, emptyMap(), 148, 190)
            if (req != null) {
                AsyncImage(
                    model = req,
                    contentDescription = genre.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
