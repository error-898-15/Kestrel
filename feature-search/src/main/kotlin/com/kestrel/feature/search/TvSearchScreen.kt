// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Extension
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
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType

private enum class TvSearchTypeFilter(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    SERIES("TV Shows"),
    ANIME("Anime")
}

@Composable
fun TvSearchScreen(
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
        // Large TV Search Bar with focusable input + dedicated Search action button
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

            // Dedicated TV-focusable Search Submit Button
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

        // Content Type & Provider Filter Chips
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

        // Body: Provider check, Loading, Recent Searches, or Multi-Provider Result Rows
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
