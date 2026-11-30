// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.search

import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kestrel.core.designsystem.EmptyStateView
import com.kestrel.core.designsystem.GlassChip
import com.kestrel.core.designsystem.GlassCircleButton
import com.kestrel.core.designsystem.GlassScreenHeader
import com.kestrel.core.designsystem.GlassSearchField
import com.kestrel.core.designsystem.KestrelBackdrop
import com.kestrel.core.designsystem.KestrelBackground
import com.kestrel.core.designsystem.KestrelCard
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.LocalGlassState
import com.kestrel.core.designsystem.MediaPosterCard
import com.kestrel.core.designsystem.SectionHeader
import com.kestrel.core.designsystem.glassSource
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberGlassState
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.domain.model.AppDeviceMode
import com.kestrel.domain.model.TvSearchStyle
import com.kestrel.domain.model.MediaSummary

@Composable
fun SearchScreen(
    singleProviderMode: Boolean = false,
    initialProviderId: String? = null,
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
    val navClearance = kestrelNavClearance()
    val searchGlass = rememberGlassState()

    LaunchedEffect(singleProviderMode, initialProviderId) {
        viewModel.configureScope(singleProviderMode, initialProviderId)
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

    val activeSingleName = state.selectedProviderName ?: "selected provider"

    androidx.compose.runtime.CompositionLocalProvider(LocalGlassState provides searchGlass) {
        KestrelBackground(modifier = modifier, style = KestrelBackdrop.Dark) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                GlassScreenHeader(
                    title = if (state.singleProviderMode) "Provider Search" else "Search",
                    subtitle = when {
                        state.activeProviderCount == 0 -> "Unified search across enabled adapters"
                        state.singleProviderMode -> "Searching only in $activeSingleName"
                        else -> "Searching ${state.activeProviderCount} active provider(s)"
                    },
                    trailing = {
                        if (state.query.isNotBlank()) {
                            GlassCircleButton(
                                icon = Icons.Outlined.Search,
                                contentDescription = "Run search",
                                onClick = viewModel::submitSearch,
                                tint = colors.accent
                            )
                        }
                    }
                )

                GlassSearchField(
                    value = state.query,
                    onValueChange = viewModel::onQueryChanged,
                    placeholder = if (state.singleProviderMode) {
                        "Search only in $activeSingleName..."
                    } else {
                        "Search movies, series, anime..."
                    },
                    onSearch = viewModel::submitSearch,
                    onClear = { viewModel.onQueryChanged("") },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                )

                if (state.singleProviderMode && state.providers.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.providers, key = { it.providerId }) { prov ->
                            GlassChip(
                                text = prov.name,
                                selected = prov.providerId == state.selectedProviderId,
                                onClick = { viewModel.selectSingleProvider(prov.providerId) }
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .glassSource(searchGlass)
                ) {
                    when {
                        state.activeProviderCount == 0 -> {
                            EmptyStateView(
                                icon = Icons.Outlined.Search,
                                title = "No providers enabled",
                                description = "Install and enable at least one plugin to search across your added repositories.",
                                actionLabel = "Open Extensions",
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

                        !state.hasSearched -> {
                            EmptyStateView(
                                icon = Icons.Outlined.Search,
                                title = if (state.singleProviderMode) "Search $activeSingleName" else "Search across sources",
                                description = if (state.singleProviderMode) {
                                    "Results are strictly scoped to $activeSingleName."
                                } else {
                                    "Type a title above and press search. Results will appear grouped by each enabled provider."
                                },
                                modifier = Modifier.padding(bottom = navClearance)
                            )
                        }

                        state.groups.all { it.items.isEmpty() && it.errorMessage == null } -> {
                            EmptyStateView(
                                icon = Icons.Outlined.Search,
                                title = "No results found",
                                description = if (state.singleProviderMode) {
                                    "$activeSingleName returned no matches for \"${state.query}\"."
                                } else {
                                    "None of the enabled providers matched \"${state.query}\"."
                                },
                                modifier = Modifier.padding(bottom = navClearance)
                            )
                        }

                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(top = 14.dp, bottom = navClearance),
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
                                                modifier = Modifier.padding(horizontal = 20.dp)
                                            )
                                            if (group.errorMessage != null) {
                                                KestrelCard(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 20.dp)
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
                                                    contentPadding = PaddingValues(horizontal = 20.dp),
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
    }
}
