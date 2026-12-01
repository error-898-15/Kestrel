// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.TvModalFocusScope
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.AppDeviceMode
import com.kestrel.domain.model.PlaybackStartMode
import com.kestrel.domain.model.PlayerOrientationMode
import com.kestrel.domain.model.TvAutoFrameRateMode
import com.kestrel.domain.model.TvCardStyle
import com.kestrel.domain.model.TvContinueWatchingSort
import com.kestrel.domain.model.TvContinueWatchingStyle
import com.kestrel.domain.model.TvDecoderPriority
import com.kestrel.domain.model.TvDolbyVisionMode
import com.kestrel.domain.model.TvEpisodeClickAction
import com.kestrel.domain.model.TvExperienceMode
import com.kestrel.domain.model.TvPlayerUiStyle
import com.kestrel.domain.model.TvPosterCornerRadius
import com.kestrel.domain.model.TvPosterWidthPreset
import com.kestrel.domain.model.TvStreamBadgePosition
import com.kestrel.domain.model.TvUiLayout
import java.util.Locale

internal data class TvPickerOption<T>(
    val value: T,
    val title: String,
    val subtitle: String? = null
)

internal val TvAudioLanguageOptions: List<TvPickerOption<String>> = listOf(
    TvPickerOption("system", "System Default", "Follow Android TV language"),
    TvPickerOption("en", "English", "en"),
    TvPickerOption("bn", "Bengali (বাংলা)", "bn"),
    TvPickerOption("hi", "Hindi (हिन्दी)", "hi"),
    TvPickerOption("ja", "Japanese (日本語)", "ja"),
    TvPickerOption("ko", "Korean (한국어)", "ko"),
    TvPickerOption("es", "Spanish (Español)", "es"),
    TvPickerOption("fr", "French (Français)", "fr"),
    TvPickerOption("de", "German (Deutsch)", "de"),
    TvPickerOption("ar", "Arabic (العربية)", "ar"),
    TvPickerOption("und", "Original Track", "Keep source default track")
)

internal val TvSubtitleLanguageOptions: List<TvPickerOption<String>> = listOf(
    TvPickerOption("off", "Off", "Do not auto-enable subtitles"),
    TvPickerOption("en", "English", "en"),
    TvPickerOption("bn", "Bengali (বাংলা)", "bn"),
    TvPickerOption("hi", "Hindi (हिन्दी)", "hi"),
    TvPickerOption("es", "Spanish (Español)", "es"),
    TvPickerOption("fr", "French (Français)", "fr"),
    TvPickerOption("de", "German (Deutsch)", "de"),
    TvPickerOption("ja", "Japanese (日本語)", "ja"),
    TvPickerOption("ko", "Korean (한국어)", "ko"),
    TvPickerOption("ar", "Arabic (العربية)", "ar")
)

internal val TvSubtitleTextColors: List<Pair<String, Long>> = listOf(
    "White" to 0xFFFFFFFF,
    "Yellow" to 0xFFFACC15,
    "Cyan" to 0xFF38BDF8,
    "Green" to 0xFF4ADE80,
    "Silver" to 0xFFD1D5DB
)

internal val TvSubtitleBgColors: List<Pair<String, Long>> = listOf(
    "None" to 0x00000000,
    "Soft Black" to 0x80000000,
    "Solid Black" to 0xE6000000,
    "Midnight" to 0xCC0F172A
)

internal val TvSubtitleOutlineColors: List<Pair<String, Long>> = listOf(
    "Black" to 0xFF000000,
    "Charcoal" to 0xFF27272A,
    "White" to 0xFFFFFFFF
)

internal fun languageLabelForCode(code: String, options: List<TvPickerOption<String>>): String =
    options.firstOrNull { it.value.equals(code, ignoreCase = true) }?.title
        ?: code.uppercase(Locale.US)

/**
 * Expandable Layout Settings section mirroring the video's collapsible accordion design,
 * while preserving 100% of Kestrel's existing App Layout controls.
 */
internal fun LazyListScope.tvLayoutSettingsItems(
    state: SettingsUiState,
    rowBg: Color,
    isMinimal: Boolean,
    expandedSection: String?,
    onToggleSection: (String) -> Unit,
    onOpenContinueWatchingSort: () -> Unit,
    onOpenEpisodeClickAction: () -> Unit,
    onOpenStreamBadgePos: () -> Unit,
    viewModel: SettingsViewModel
) {
    val customize = state.appCustomize
    val isAdvanced = customize.tvExperienceMode == TvExperienceMode.ADVANCED

    // 1. Home Layout
    item(key = "layout_sec_home") {
        TvExpandableSectionCard(
            title = "Home Layout",
            subtitle = "Choose structure, device mode and hero canvas",
            expanded = expandedSection == "home_layout",
            rowBg = rowBg,
            isMinimal = isMinimal,
            onToggle = { onToggleSection("home_layout") }
        ) {
            val colors = KestrelTheme.colors

            // Visual 3-Layout Wireframe Picker (Modern View / Grid View / Classic View)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val orderedLayouts = listOf(
                    TvUiLayout.MODERN_SIDEBAR,
                    TvUiLayout.GRID_DISCOVERY,
                    TvUiLayout.CLASSIC_TOP_BAR
                )
                orderedLayouts.forEach { layout ->
                    val selected = customize.tvUiLayout == layout
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .tvFocusable(
                                shape = RoundedCornerShape(14.dp),
                                focusedScale = 1.03f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                focusedBackground = if (selected) colors.accentDim else colors.surfaceHigh,
                                unfocusedBackground = if (selected) colors.accentDim.copy(alpha = 0.7f) else colors.surfaceLow,
                                onClick = { viewModel.setTvUiLayout(layout) }
                            )
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TvHomeLayoutPreviewBox(layout = layout, selected = selected)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(colors.accent)
                                )
                            }
                            Text(
                                text = layout.displayName,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // UI Mode (Auto / Phone / TV) — existing Kestrel control preserved
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Device UI Mode",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppDeviceMode.entries.forEach { mode ->
                        val selected = customize.appDeviceMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .tvFocusable(
                                    shape = RoundedCornerShape(10.dp),
                                    focusedScale = 1.03f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                    focusedBackground = if (selected) colors.accentDim else colors.surfaceHigh,
                                    unfocusedBackground = if (selected) colors.accentDim else colors.surfaceLow,
                                    onClick = { viewModel.setAppDeviceMode(mode) }
                                )
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.displayName,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) colors.accent else colors.textPrimary
                            )
                        }
                    }
                }
            }

            TvSettingToggleRow(
                title = "Landscape Posters",
                subtitle = "Switch between portrait (2:3) and landscape (16:9) cards for Modern view",
                checked = customize.tvCardStyle == TvCardStyle.LANDSCAPE,
                rowBg = colors.surfaceLow,
                onToggle = { landscape ->
                    viewModel.setTvCardStyle(if (landscape) TvCardStyle.LANDSCAPE else TvCardStyle.POSTER)
                }
            )
            TvSettingToggleRow(
                title = "Fullscreen Hero Backdrop",
                subtitle = "Expand the hero backdrop to fill the entire screen",
                checked = customize.tvFullscreenHero,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvFullscreenHero
            )
            TvSettingToggleRow(
                title = "Netflix-Style Home Rows",
                subtitle = "Feature hero spotlight with rich catalog carousels",
                checked = customize.tvNetflixStyleHome,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvNetflixStyleHome
            )
        }
    }

    // 2. Home Content
    item(key = "layout_sec_home_content") {
        TvExpandableSectionCard(
            title = "Home Content",
            subtitle = "Control what appears on home, sidebar, and discovery rows",
            expanded = expandedSection == "home_content",
            rowBg = rowBg,
            isMinimal = isMinimal,
            onToggle = { onToggleSection("home_content") }
        ) {
            val colors = KestrelTheme.colors
            TvSettingToggleRow(
                title = "Collapse Sidebar",
                subtitle = "Hide sidebar by default and slide out when focused from left edge",
                checked = customize.tvCollapseSidebar,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvCollapseSidebar
            )
            TvSettingToggleRow(
                title = "Modern Sidebar",
                subtitle = "Enable floating rounded sidebar navigation styling",
                checked = customize.tvModernSidebar,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvModernSidebar
            )
            TvSettingToggleRow(
                title = "Show / Hide Discover Rows",
                subtitle = "Display catalog discovery carousels on the Home screen",
                checked = customize.tvShowDiscoverSection,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvShowDiscoverSection
            )
            TvSettingToggleRow(
                title = "Show Catalog Type",
                subtitle = "Show type labels next to catalog rows (Movies / Series)",
                checked = customize.tvShowCatalogType,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvShowCatalogType
            )
            TvSettingToggleRow(
                title = "Hide Unreleased Content",
                subtitle = "Hide movies and shows whose release year is in the future",
                checked = customize.tvHideUnreleasedContent,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvHideUnreleasedContent
            )
            TvSettingToggleRow(
                title = "Overall Ratings",
                subtitle = "Display IMDb / TMDB star rating badges on cards and hero",
                checked = customize.tvShowOverallRatings,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvShowOverallRatings
            )
            TvSettingToggleRow(
                title = "Streaming Service Hub Bar",
                subtitle = "Show Netflix, Prime Video, Apple TV+, Disney+, Max & Anime hubs",
                checked = customize.showStreamingServices,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setShowStreamingServices
            )
            TvSettingToggleRow(
                title = "Dynamic Background",
                subtitle = "Blend ambient background colors from the focused title's artwork",
                checked = customize.dynamicBackground,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setDynamicBackground
            )
        }
    }

    // 3. Detail Page
    item(key = "layout_sec_detail") {
        TvExpandableSectionCard(
            title = "Detail Page",
            subtitle = "Settings for the detail and episode screens",
            expanded = expandedSection == "detail_page",
            rowBg = rowBg,
            isMinimal = isMinimal,
            onToggle = { onToggleSection("detail_page") }
        ) {
            val colors = KestrelTheme.colors
            TvSettingActionRow(
                title = "Episode Click Behavior",
                subtitle = "Choose what happens when selecting an episode",
                trailingText = "${customize.tvEpisodeClickAction.displayName} >",
                rowBg = colors.surfaceLow,
                onClick = onOpenEpisodeClickAction
            )
            TvSettingToggleRow(
                title = "Blur Unwatched Episodes",
                subtitle = "Hide episode thumbnails and descriptions until toggled off to avoid spoilers",
                checked = customize.tvBlurUnwatchedEpisodes,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvBlurUnwatchedEpisodes
            )
            TvSettingToggleRow(
                title = "Episode Ratings",
                subtitle = "Show TMDB / episode rating tags on episode cards",
                checked = customize.tvShowEpisodeRatings,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvShowEpisodeRatings
            )
            TvSettingToggleRow(
                title = "Auto-play Trailers",
                subtitle = "Automatically preview trailers on detail screens when available",
                checked = customize.tvAutoPlayTrailers,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvAutoPlayTrailers
            )
            if (customize.tvAutoPlayTrailers || isAdvanced) {
                TvStepperSettingRow(
                    title = "Trailer Delay",
                    subtitle = "Seconds to wait before starting trailer preview",
                    valueLabel = "${customize.tvTrailerDelaySec}s",
                    fraction = (customize.tvTrailerDelaySec - 2) / 13f,
                    rowBg = colors.surfaceLow,
                    onDecrement = { viewModel.setTvTrailerDelaySec(customize.tvTrailerDelaySec - 1) },
                    onIncrement = { viewModel.setTvTrailerDelaySec(customize.tvTrailerDelaySec + 1) }
                )
            }
            TvSettingToggleRow(
                title = "Show Trailer Button",
                subtitle = "Show quick trailer button on detail page when trailer is available",
                checked = customize.tvShowTrailerButton,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvShowTrailerButton
            )
            TvSettingToggleRow(
                title = "Show Full Release Date",
                subtitle = "Display full episode air date & release metadata instead of year only",
                checked = customize.tvShowFullReleaseDate,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvShowFullReleaseDate
            )
            TvSettingToggleRow(
                title = "Vertical Episode List",
                subtitle = "Use compact vertical episode rows by default in Details",
                checked = customize.verticalEpisodeList,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setVerticalEpisodeList
            )
        }
    }

    // 4. Streams (Advanced / All)
    if (isAdvanced) {
        item(key = "layout_sec_streams") {
            TvExpandableSectionCard(
                title = "Streams",
                subtitle = "Display settings for stream results and player source panels",
                expanded = expandedSection == "streams",
                rowBg = rowBg,
                isMinimal = isMinimal,
                onToggle = { onToggleSection("streams") }
            ) {
                val colors = KestrelTheme.colors
                TvSettingToggleRow(
                    title = "Quality & Format Badges",
                    subtitle = "Show resolution and format badges in stream results and player panels",
                    checked = customize.tvStreamSizeBadges,
                    rowBg = colors.surfaceLow,
                    onToggle = viewModel::setTvStreamSizeBadges
                )
                TvSettingActionRow(
                    title = "Badge Position",
                    subtitle = "Where stream quality badges appear on source cards",
                    trailingText = "${customize.tvStreamBadgePosition.displayName} >",
                    rowBg = colors.surfaceLow,
                    onClick = onOpenStreamBadgePos
                )
                TvSettingToggleRow(
                    title = "Provider / Addon Badge",
                    subtitle = "Show provider and addon names next to stream sources",
                    checked = customize.tvShowAddonLogos,
                    rowBg = colors.surfaceLow,
                    onToggle = viewModel::setTvShowAddonLogos
                )
            }
        }
    }

    // 5. Continue Watching
    item(key = "layout_sec_cw") {
        TvExpandableSectionCard(
            title = "Continue Watching",
            subtitle = "Settings for the Continue Watching section on TV Home",
            expanded = expandedSection == "continue_watching",
            rowBg = rowBg,
            isMinimal = isMinimal,
            onToggle = { onToggleSection("continue_watching") }
        ) {
            val colors = KestrelTheme.colors
            TvSettingToggleRow(
                title = "Show Continue Watching",
                subtitle = "Display Continue Watching & Watchlist progress row on Home",
                checked = customize.tvShowWatchlistOnHome,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvShowWatchlistOnHome
            )

            // 3 Card Style Previews: Card / Wide / Poster
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TvContinueWatchingStyle.entries.forEach { style ->
                    val selected = customize.tvContinueWatchingStyle == style
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .tvFocusable(
                                shape = RoundedCornerShape(14.dp),
                                focusedScale = 1.03f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                focusedBackground = if (selected) colors.accentDim else colors.surfaceHigh,
                                unfocusedBackground = if (selected) colors.accentDim.copy(alpha = 0.7f) else colors.surfaceLow,
                                onClick = { viewModel.setTvContinueWatchingStyle(style) }
                            )
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TvContinueWatchingStylePreviewBox(style = style, selected = selected)
                        Text(
                            text = style.displayName,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = colors.textPrimary
                        )
                    }
                }
            }

            TvSettingToggleRow(
                title = "Use Episode Thumbnails in Continue Watching",
                subtitle = "Prefer episode artwork when available, falling back to backdrop",
                checked = customize.tvUseEpisodeThumbnailsInCw,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvUseEpisodeThumbnailsInCw
            )
            TvSettingToggleRow(
                title = "Blur Unwatched in Continue Watching",
                subtitle = "Apply spoiler shield to unwatched episode thumbnails",
                checked = customize.tvBlurUnwatchedInCw,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvBlurUnwatchedInCw
            )
            TvSettingActionRow(
                title = "Sort Order",
                subtitle = "How Continue Watching items are arranged",
                trailingText = "${customize.tvContinueWatchingSort.displayName} >",
                rowBg = colors.surfaceLow,
                onClick = onOpenContinueWatchingSort
            )
        }
    }

    // 6. Focused Poster (Advanced)
    if (isAdvanced) {
        item(key = "layout_sec_focused_poster") {
            TvExpandableSectionCard(
                title = "Focused Poster",
                subtitle = "Advanced behavior for focused poster cards",
                expanded = expandedSection == "focused_poster",
                rowBg = rowBg,
                isMinimal = isMinimal,
                onToggle = { onToggleSection("focused_poster") }
            ) {
                val colors = KestrelTheme.colors
                TvSettingToggleRow(
                    title = "Expand Focused Poster to Backdrop",
                    subtitle = "Smoothly widen focused cards to landscape backdrop after idle delay",
                    checked = customize.tvExpandFocusedPosterToBackdrop,
                    rowBg = colors.surfaceLow,
                    onToggle = viewModel::setTvExpandFocusedPosterToBackdrop
                )
                TvStepperSettingRow(
                    title = "Backdrop Expand Delay",
                    subtitle = "How long to wait before expanding focused cards",
                    valueLabel = "${customize.tvBackdropExpandDelaySec}s",
                    fraction = (customize.tvBackdropExpandDelaySec - 1) / 9f,
                    rowBg = colors.surfaceLow,
                    onDecrement = { viewModel.setTvBackdropExpandDelaySec(customize.tvBackdropExpandDelaySec - 1) },
                    onIncrement = { viewModel.setTvBackdropExpandDelaySec(customize.tvBackdropExpandDelaySec + 1) }
                )
                TvSettingToggleRow(
                    title = "Autoplay Trailer on Focus",
                    subtitle = "Request preview metadata & trailer cue for focused content",
                    checked = customize.tvAutoplayTrailerOnFocus,
                    rowBg = colors.surfaceLow,
                    onToggle = viewModel::setTvAutoplayTrailerOnFocus
                )
            }
        }
    }

    // 7. Poster Card Style
    item(key = "layout_sec_poster_style") {
        TvExpandableSectionCard(
            title = "Poster Card Style",
            subtitle = "Card width preset, corner radius, and depth effect",
            expanded = expandedSection == "poster_style",
            rowBg = rowBg,
            isMinimal = isMinimal,
            onToggle = { onToggleSection("poster_style") }
        ) {
            val colors = KestrelTheme.colors

            Text(
                text = "Width (${customize.tvPosterWidthPreset.displayName})",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TvPosterWidthPreset.entries.forEach { preset ->
                    val selected = customize.tvPosterWidthPreset == preset
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.05f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                focusedBackground = if (selected) colors.accent else colors.surfaceHigh,
                                unfocusedBackground = if (selected) colors.accent else colors.surfaceLow,
                                onClick = { viewModel.setTvPosterWidthPreset(preset) }
                            )
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = preset.displayName,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) colors.onAccent else colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Corner Radius (${customize.tvPosterCornerRadius.displayName} • ${customize.tvPosterCornerRadius.radiusDp}dp)",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TvPosterCornerRadius.entries.forEach { radius ->
                    val selected = customize.tvPosterCornerRadius == radius
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.05f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                focusedBackground = if (selected) colors.accent else colors.surfaceHigh,
                                unfocusedBackground = if (selected) colors.accent else colors.surfaceLow,
                                onClick = { viewModel.setTvPosterCornerRadius(radius) }
                            )
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = radius.displayName,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) colors.onAccent else colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            TvSettingToggleRow(
                title = "Enable Card Depth Effect",
                subtitle = "Adds a crisp top specular highlight and subtle elevation to poster cards",
                checked = customize.tvCardDepthEffect,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvCardDepthEffect
            )

            Box(
                modifier = Modifier
                    .tvFocusable(
                        shape = RoundedCornerShape(12.dp),
                        focusedScale = 1.04f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = colors.borderSubtle,
                        focusedBackground = colors.surfaceHigh,
                        unfocusedBackground = colors.surfaceLow,
                        onClick = viewModel::resetTvPosterCardStyle
                    )
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "Reset to Default",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
            }
        }
    }
}

/**
 * Expandable Playback Settings sections mirroring the video's 5 Playback accordions:
 * General (+ nested Automatic Skipping), Player & Stream Selection, Audio & Video,
 * Subtitles (with live preview & color swatches), and Buffer & Network.
 */
internal fun LazyListScope.tvPlaybackSettingsItems(
    state: SettingsUiState,
    rowBg: Color,
    isMinimal: Boolean,
    expandedSection: String?,
    autoSkipExpanded: Boolean,
    onToggleSection: (String) -> Unit,
    onToggleAutoSkip: () -> Unit,
    onOpenAudioPrimaryLang: () -> Unit,
    onOpenAudioSecondaryLang: () -> Unit,
    onOpenDecoderPriority: () -> Unit,
    onOpenAutoFrameRate: () -> Unit,
    onOpenDolbyVision: () -> Unit,
    onOpenSubPrimaryLang: () -> Unit,
    onOpenSubSecondaryLang: () -> Unit,
    onOpenServersSubPage: () -> Unit,
    viewModel: SettingsViewModel
) {
    val customize = state.appCustomize
    val isAdvanced = customize.tvExperienceMode == TvExperienceMode.ADVANCED

    // 1. General
    item(key = "play_sec_general") {
        TvExpandableSectionCard(
            title = "General",
            subtitle = "Core playback behavior, overlays, OSD clock, and speed",
            expanded = expandedSection == "general",
            rowBg = rowBg,
            isMinimal = isMinimal,
            onToggle = { onToggleSection("general") }
        ) {
            val colors = KestrelTheme.colors
            TvSettingToggleRow(
                title = "Loading Overlay",
                subtitle = "Show cinema loading overlay until the first video frame renders",
                checked = customize.tvLoadingOverlay,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvLoadingOverlay
            )
            TvSettingToggleRow(
                title = "Pause Overlay",
                subtitle = "Show title & episode details overlay when video is paused",
                checked = customize.tvPauseOverlay,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvPauseOverlay
            )
            TvSettingToggleRow(
                title = "OSD Clock",
                subtitle = "Show current time and estimated end time while HUD controls are visible",
                checked = customize.tvOsdClock,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvOsdClock
            )
            TvSettingToggleRow(
                title = "Skip Intro Button",
                subtitle = "Show quick Skip Intro pill during episode openings",
                checked = customize.tvSkipIntroButton,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvSkipIntroButton
            )

            // Nested Automatic Skipping sub-section
            TvExpandableSectionCard(
                title = "Automatic Skipping",
                subtitle = "Choose which episode segments skip automatically",
                expanded = autoSkipExpanded,
                rowBg = colors.surfaceLow,
                isMinimal = false,
                onToggle = onToggleAutoSkip
            ) {
                TvSettingToggleRow(
                    title = "Intro / Opening",
                    subtitle = "Skip intro and anime opening sequences automatically",
                    checked = customize.tvAutoSkipIntro,
                    rowBg = rowBg,
                    onToggle = viewModel::setTvAutoSkipIntro
                )
                TvSettingToggleRow(
                    title = "Recap",
                    subtitle = "Skip previously-on recap segments automatically",
                    checked = customize.tvAutoSkipRecap,
                    rowBg = rowBg,
                    onToggle = viewModel::setTvAutoSkipRecap
                )
                TvSettingToggleRow(
                    title = "Outro / Ending",
                    subtitle = "Skip ending themes and outro segments automatically",
                    checked = customize.tvAutoSkipOutro,
                    rowBg = rowBg,
                    onToggle = viewModel::setTvAutoSkipOutro
                )
                TvSettingToggleRow(
                    title = "End Credits",
                    subtitle = "Advance quickly when end credits begin",
                    checked = customize.tvAutoSkipCredits,
                    rowBg = rowBg,
                    onToggle = viewModel::setTvAutoSkipCredits
                )
            }

            // Existing Kestrel Default Playback Speed
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceLow)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Default Playback Speed",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                    Text(
                        text = String.format(Locale.US, "%.2fx", state.defaultPlaybackSpeed),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.accent
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                        val selected = kotlin.math.abs(state.defaultPlaybackSpeed - spd) < 0.05f
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .tvFocusable(
                                    shape = RoundedCornerShape(10.dp),
                                    focusedScale = 1.04f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                    focusedBackground = if (selected) colors.accentDim else colors.surfaceHigh,
                                    unfocusedBackground = if (selected) colors.accentDim else rowBg,
                                    onClick = { viewModel.setDefaultPlaybackSpeed(spd) }
                                )
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${spd}x",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                        }
                    }
                }
            }

            // Existing Kestrel Player Orientation
            val nextOrient = if (state.playerOrientationMode == PlayerOrientationMode.LANDSCAPE) {
                PlayerOrientationMode.AUTO
            } else {
                PlayerOrientationMode.LANDSCAPE
            }
            TvSettingActionRow(
                title = "Player Orientation",
                subtitle = "Landscape lock or adaptive auto orientation",
                trailingText = "${state.playerOrientationMode.name} >",
                rowBg = colors.surfaceLow,
                onClick = { viewModel.setPlayerOrientationMode(nextOrient) }
            )
        }
    }

    // 2. Player & Stream Selection
    item(key = "play_sec_streams") {
        TvExpandableSectionCard(
            title = "Player & Stream Selection",
            subtitle = "Player HUD preference, auto-play next episode, and stream timeouts",
            expanded = expandedSection == "player_stream",
            rowBg = rowBg,
            isMinimal = isMinimal,
            onToggle = { onToggleSection("player_stream") }
        ) {
            val colors = KestrelTheme.colors
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TvPlayerUiStyle.entries.forEach { style ->
                    val selected = customize.tvPlayerUiStyle == style
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .tvFocusable(
                                shape = RoundedCornerShape(12.dp),
                                focusedScale = 1.03f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                focusedBackground = if (selected) colors.accentDim else colors.surfaceHigh,
                                unfocusedBackground = if (selected) colors.accentDim else colors.surfaceLow,
                                onClick = { viewModel.setTvPlayerUiStyle(style) }
                            )
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = style.displayName,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = style.subtitle,
                            fontSize = 11.sp,
                            color = colors.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            TvSettingToggleRow(
                title = "Search All Installed Providers",
                subtitle = "Query every active addon and plugin for streams",
                checked = state.settings.searchAllInstalled,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setSearchAllInstalled
            )
            val nextStartMode = when (state.settings.playbackStartMode) {
                PlaybackStartMode.FIRST_FOUND -> PlaybackStartMode.WAIT_FOR_MORE
                PlaybackStartMode.WAIT_FOR_MORE -> PlaybackStartMode.FIRST_FOUND
            }
            TvSettingActionRow(
                title = "Auto Stream Selection",
                subtitle = "Start immediately on first stream or wait for best sources",
                trailingText = "${state.settings.playbackStartMode.name.replace('_', ' ')} >",
                rowBg = colors.surfaceLow,
                onClick = { viewModel.setPlaybackStartMode(nextStartMode) }
            )
            TvSettingToggleRow(
                title = "Always Show Server List",
                subtitle = "Open the stream picker drawer before starting playback",
                checked = state.settings.alwaysShowServerList,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setAlwaysShowServerList
            )
            TvStepperSettingRow(
                title = "Stream Selection Timeout",
                subtitle = "Maximum wait time while querying servers",
                valueLabel = "${state.settings.globalSearchTimeoutSec}s",
                fraction = (state.settings.globalSearchTimeoutSec - 5) / 55f,
                rowBg = colors.surfaceLow,
                onDecrement = { viewModel.setGlobalSearchTimeoutSec(state.settings.globalSearchTimeoutSec - 1) },
                onIncrement = { viewModel.setGlobalSearchTimeoutSec(state.settings.globalSearchTimeoutSec + 1) }
            )
            TvSettingToggleRow(
                title = "Reuse Last Working Link",
                subtitle = "Prefer the last working provider when starting the next episode",
                checked = customize.tvReuseLastLink,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvReuseLastLink
            )
            TvSettingToggleRow(
                title = "Auto-play Next Episode",
                subtitle = "Automatically queue and start the next episode near the end",
                checked = customize.tvAutoPlayNextEpisode,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvAutoPlayNextEpisode
            )
            if (customize.tvAutoPlayNextEpisode) {
                TvStepperSettingRow(
                    title = "Next Episode Threshold",
                    subtitle = "Trigger Up Next prompt when playback reaches this percentage",
                    valueLabel = "${customize.tvNextEpisodeThresholdPercent}%",
                    fraction = (customize.tvNextEpisodeThresholdPercent - 80) / 19f,
                    rowBg = colors.surfaceLow,
                    onDecrement = { viewModel.setTvNextEpisodeThresholdPercent(customize.tvNextEpisodeThresholdPercent - 1) },
                    onIncrement = { viewModel.setTvNextEpisodeThresholdPercent(customize.tvNextEpisodeThresholdPercent + 1) }
                )
            }
            TvSettingToggleRow(
                title = "Show Loading Status",
                subtitle = "Display step-by-step status while player is initializing",
                checked = customize.tvShowLoadingStatus,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvShowLoadingStatus
            )
            TvSettingActionRow(
                title = "Advanced Multi-Server & Per-Family Config",
                subtitle = "Configure individual Nuvio, Stremio, CloudStream & plugin timeouts",
                trailingText = "Open >",
                rowBg = colors.surfaceLow,
                onClick = onOpenServersSubPage
            )
        }
    }

    // 3. Audio & Video
    item(key = "play_sec_av") {
        TvExpandableSectionCard(
            title = "Audio & Video",
            subtitle = "Preferred audio tracks, decoder priority, tunneling, and frame rate",
            expanded = expandedSection == "audio_video",
            rowBg = rowBg,
            isMinimal = isMinimal,
            onToggle = { onToggleSection("audio_video") }
        ) {
            val colors = KestrelTheme.colors
            TvSettingActionRow(
                title = "Preferred Audio Language",
                subtitle = "Primary audio track language automatically selected when available",
                trailingText = "${languageLabelForCode(customize.tvPreferredAudioLang, TvAudioLanguageOptions)} >",
                rowBg = colors.surfaceLow,
                onClick = onOpenAudioPrimaryLang
            )
            TvSettingActionRow(
                title = "Secondary Preferred Audio",
                subtitle = "Fallback audio track language if primary is unavailable",
                trailingText = "${languageLabelForCode(customize.tvSecondaryAudioLang, TvAudioLanguageOptions)} >",
                rowBg = colors.surfaceLow,
                onClick = onOpenAudioSecondaryLang
            )
            TvSettingToggleRow(
                title = "Skip Silence",
                subtitle = "Automatically skip silent audio passages during playback",
                checked = customize.tvSkipSilence,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvSkipSilence
            )
            if (isAdvanced) {
                TvSettingActionRow(
                    title = "Decoder Priority",
                    subtitle = "Hardware vs software MediaCodec decoder preference",
                    trailingText = "${customize.tvDecoderPriority.displayName} >",
                    rowBg = colors.surfaceLow,
                    onClick = onOpenDecoderPriority
                )
                TvSettingToggleRow(
                    title = "Tunnelled Playback",
                    subtitle = "Enable hardware audio/video tunneling; may improve smoothness on some TVs",
                    checked = customize.tvTunnelledPlayback,
                    rowBg = colors.surfaceLow,
                    onToggle = viewModel::setTvTunnelledPlayback
                )
                TvSettingActionRow(
                    title = "Auto Frame Rate",
                    subtitle = "Match TV display refresh rate to content frame rate",
                    trailingText = "${customize.tvAutoFrameRateMode.displayName} >",
                    rowBg = colors.surfaceLow,
                    onClick = onOpenAutoFrameRate
                )
                TvSettingActionRow(
                    title = "Dolby Vision / HDR Handling",
                    subtitle = "Control HDR and Dolby Vision track selection behavior",
                    trailingText = "${customize.tvDolbyVisionMode.displayName} >",
                    rowBg = colors.surfaceLow,
                    onClick = onOpenDolbyVision
                )
            }
        }
    }

    // 4. Subtitles
    item(key = "play_sec_subtitles") {
        TvExpandableSectionCard(
            title = "Subtitles",
            subtitle = "Language, text size, vertical offset, outline, and colors",
            expanded = expandedSection == "subtitles",
            rowBg = rowBg,
            isMinimal = isMinimal,
            onToggle = { onToggleSection("subtitles") }
        ) {
            val colors = KestrelTheme.colors

            // Live Subtitle Preview Box
            TvSubtitleLivePreviewCard(
                sizePercent = customize.tvSubtitleSizePercent,
                bold = customize.tvSubtitleBold,
                textColor = Color(customize.tvSubtitleTextColorHex),
                bgColor = Color(customize.tvSubtitleBgColorHex),
                outline = customize.tvSubtitleOutline,
                outlineColor = Color(customize.tvSubtitleOutlineColorHex)
            )

            TvSettingActionRow(
                title = "Preferred Subtitle Language",
                subtitle = "Default caption language selected automatically",
                trailingText = "${languageLabelForCode(customize.tvPreferredSubtitleLang, TvSubtitleLanguageOptions)} >",
                rowBg = colors.surfaceLow,
                onClick = onOpenSubPrimaryLang
            )
            TvSettingActionRow(
                title = "Secondary Subtitle Language",
                subtitle = "Fallback subtitle language if primary is missing",
                trailingText = "${languageLabelForCode(customize.tvSecondarySubtitleLang, TvSubtitleLanguageOptions)} >",
                rowBg = colors.surfaceLow,
                onClick = onOpenSubSecondaryLang
            )
            TvSettingToggleRow(
                title = "Use Forced Subtitles",
                subtitle = "Auto-select forced subtitles for foreign-language dialogue",
                checked = customize.tvUseForcedSubtitles,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvUseForcedSubtitles
            )
            TvStepperSettingRow(
                title = "Subtitle Size",
                subtitle = "Adjust subtitle text scale",
                valueLabel = "${customize.tvSubtitleSizePercent}%",
                fraction = (customize.tvSubtitleSizePercent - 50) / 150f,
                rowBg = colors.surfaceLow,
                onDecrement = { viewModel.setTvSubtitleSizePercent(customize.tvSubtitleSizePercent - 10) },
                onIncrement = { viewModel.setTvSubtitleSizePercent(customize.tvSubtitleSizePercent + 10) }
            )
            TvStepperSettingRow(
                title = "Vertical Offset",
                subtitle = "Raise subtitles higher from the bottom screen edge",
                valueLabel = "${customize.tvSubtitleVerticalOffsetPercent}%",
                fraction = customize.tvSubtitleVerticalOffsetPercent / 25f,
                rowBg = colors.surfaceLow,
                onDecrement = { viewModel.setTvSubtitleVerticalOffsetPercent(customize.tvSubtitleVerticalOffsetPercent - 1) },
                onIncrement = { viewModel.setTvSubtitleVerticalOffsetPercent(customize.tvSubtitleVerticalOffsetPercent + 1) }
            )
            TvSettingToggleRow(
                title = "Bold Subtitles",
                subtitle = "Use bold font weight for captions",
                checked = customize.tvSubtitleBold,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvSubtitleBold
            )
            TvColorSwatchRow(
                title = "Text Color",
                swatches = TvSubtitleTextColors,
                selectedHex = customize.tvSubtitleTextColorHex,
                rowBg = colors.surfaceLow,
                onSelect = viewModel::setTvSubtitleTextColorHex
            )
            TvColorSwatchRow(
                title = "Background Color",
                swatches = TvSubtitleBgColors,
                selectedHex = customize.tvSubtitleBgColorHex,
                rowBg = colors.surfaceLow,
                onSelect = viewModel::setTvSubtitleBgColorHex
            )
            TvSettingToggleRow(
                title = "Outline",
                subtitle = "Add crisp edge outline around subtitle text for better visibility",
                checked = customize.tvSubtitleOutline,
                rowBg = colors.surfaceLow,
                onToggle = viewModel::setTvSubtitleOutline
            )
            if (customize.tvSubtitleOutline) {
                TvColorSwatchRow(
                    title = "Outline Color",
                    swatches = TvSubtitleOutlineColors,
                    selectedHex = customize.tvSubtitleOutlineColorHex,
                    rowBg = colors.surfaceLow,
                    onSelect = viewModel::setTvSubtitleOutlineColorHex
                )
            }
        }
    }

    // 5. Buffer & Network (Advanced)
    if (isAdvanced) {
        item(key = "play_sec_buffer") {
            TvExpandableSectionCard(
                title = "Buffer & Network",
                subtitle = "How much content ExoPlayer keeps in memory and how streams buffer",
                expanded = expandedSection == "buffer_network",
                rowBg = rowBg,
                isMinimal = isMinimal,
                onToggle = { onToggleSection("buffer_network") }
            ) {
                val colors = KestrelTheme.colors
                TvSettingToggleRow(
                    title = "Low-Memory Buffer Mode",
                    subtitle = "Cap ExoPlayer memory buffer target for 1.5-2 GB Android TV sticks",
                    checked = customize.tvLowMemoryBufferMode,
                    rowBg = colors.surfaceLow,
                    onToggle = viewModel::setTvLowMemoryBufferMode
                )
                TvSettingToggleRow(
                    title = "Custom Playback Buffers",
                    subtitle = "Override ExoPlayer's default buffer durations with the values below",
                    checked = customize.tvCustomPlaybackBuffers,
                    rowBg = colors.surfaceLow,
                    onToggle = viewModel::setTvCustomPlaybackBuffers
                )
                if (customize.tvCustomPlaybackBuffers) {
                    TvStepperSettingRow(
                        title = "Minimum Buffer",
                        subtitle = "Minimum buffered media kept ahead of playback",
                        valueLabel = "${customize.tvMinBufferMs / 1000}s",
                        fraction = (customize.tvMinBufferMs - 5_000) / 55_000f,
                        rowBg = colors.surfaceLow,
                        onDecrement = { viewModel.setTvMinBufferMs(customize.tvMinBufferMs - 2_000) },
                        onIncrement = { viewModel.setTvMinBufferMs(customize.tvMinBufferMs + 2_000) }
                    )
                    TvStepperSettingRow(
                        title = "Maximum Buffer",
                        subtitle = "Upper limit of pre-fetched media in RAM",
                        valueLabel = "${customize.tvMaxBufferMs / 1000}s",
                        fraction = (customize.tvMaxBufferMs - 15_000) / 105_000f,
                        rowBg = colors.surfaceLow,
                        onDecrement = { viewModel.setTvMaxBufferMs(customize.tvMaxBufferMs - 5_000) },
                        onIncrement = { viewModel.setTvMaxBufferMs(customize.tvMaxBufferMs + 5_000) }
                    )
                    TvStepperSettingRow(
                        title = "Initial Playback Buffer",
                        subtitle = "Buffer required before playback begins",
                        valueLabel = "${customize.tvBufferForPlaybackMs} ms",
                        fraction = (customize.tvBufferForPlaybackMs - 500) / 9_500f,
                        rowBg = colors.surfaceLow,
                        onDecrement = { viewModel.setTvBufferForPlaybackMs(customize.tvBufferForPlaybackMs - 500) },
                        onIncrement = { viewModel.setTvBufferForPlaybackMs(customize.tvBufferForPlaybackMs + 500) }
                    )
                }
            }
        }
    }
}

// ==================== REUSABLE TV SETTINGS BUILDING BLOCKS ====================

@Composable
internal fun TvExpandableSectionCard(
    title: String,
    subtitle: String,
    expanded: Boolean,
    rowBg: Color,
    isMinimal: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isMinimal) Color.Transparent else rowBg)
            .border(
                width = 1.dp,
                color = if (expanded) colors.accent.copy(alpha = 0.45f) else colors.borderSubtle,
                shape = RoundedCornerShape(16.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusable(
                    shape = RoundedCornerShape(16.dp),
                    focusedScale = 1.01f,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.Transparent,
                    focusedBackground = colors.surfaceHigh,
                    unfocusedBackground = Color.Transparent,
                    onClick = onToggle
                )
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
            }
            Text(
                text = if (expanded) "Open" else "Closed",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (expanded) colors.accent else colors.textSecondary
            )
            Icon(
                imageVector = if (expanded) Icons.Outlined.KeyboardArrowDown else Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = if (expanded) colors.accent else colors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.6f))
                content()
            }
        }
    }
}

@Composable
internal fun TvSettingActionRow(
    title: String,
    subtitle: String,
    trailingText: String,
    rowBg: Color,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(14.dp),
                focusedScale = 1.015f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = colors.borderSubtle,
                focusedBackground = colors.surfaceHigh,
                unfocusedBackground = rowBg,
                onClick = onClick
            )
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = colors.textSecondary
            )
        }
        Text(
            text = trailingText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textSecondary
        )
    }
}

@Composable
internal fun TvSettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    rowBg: Color,
    onToggle: (Boolean) -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(14.dp),
                focusedScale = 1.015f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = colors.borderSubtle,
                focusedBackground = colors.surfaceHigh,
                unfocusedBackground = rowBg,
                onClick = { onToggle(!checked) }
            )
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = colors.textSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent
            )
        )
    }
}

@Composable
internal fun TvStepperSettingRow(
    title: String,
    subtitle: String,
    valueLabel: String,
    fraction: Float,
    rowBg: Color,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(rowBg)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
            }
            Text(
                text = valueLabel,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = colors.accent
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .tvFocusable(
                        shape = CircleShape,
                        focusedScale = 1.08f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = colors.borderSubtle,
                        focusedBackground = colors.surfaceHigh,
                        unfocusedBackground = colors.surface,
                        onClick = onDecrement
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text("−", color = colors.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(colors.surface)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fraction.coerceIn(0f, 1f))
                        .clip(CircleShape)
                        .background(colors.accent)
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .tvFocusable(
                        shape = CircleShape,
                        focusedScale = 1.08f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = colors.borderSubtle,
                        focusedBackground = colors.surfaceHigh,
                        unfocusedBackground = colors.surface,
                        onClick = onIncrement
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text("+", color = colors.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun TvColorSwatchRow(
    title: String,
    swatches: List<Pair<String, Long>>,
    selectedHex: Long,
    rowBg: Color,
    onSelect: (Long) -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(rowBg)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            swatches.forEach { (label, hex) ->
                val selected = hex == selectedHex
                val swatchColor = Color(hex)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            focusedScale = 1.04f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                            focusedBackground = if (selected) colors.accentDim else colors.surfaceHigh,
                            unfocusedBackground = if (selected) colors.accentDim else colors.surface,
                            onClick = { onSelect(hex) }
                        )
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (hex == 0x00000000L) Color(0xFF1F2430) else swatchColor)
                            .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun TvSubtitleLivePreviewCard(
    sizePercent: Int,
    bold: Boolean,
    textColor: Color,
    bgColor: Color,
    outline: Boolean,
    outlineColor: Color
) {
    val scaledSp = (14f * (sizePercent / 100f)).coerceIn(10f, 26f).sp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(78.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0A0D14))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(bgColor)
                .padding(horizontal = 12.dp, vertical = 5.dp)
        ) {
            Text(
                text = "Kestrel TV subtitle preview • 1080p",
                style = TextStyle(
                    fontSize = scaledSp,
                    fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
                    color = textColor,
                    shadow = if (outline) {
                        Shadow(
                            color = outlineColor,
                            offset = Offset(1.5f, 1.5f),
                            blurRadius = 3f
                        )
                    } else {
                        null
                    }
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun TvHomeLayoutPreviewBox(
    layout: TvUiLayout,
    selected: Boolean
) {
    val colors = KestrelTheme.colors
    val blockColor = if (selected) colors.accent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.28f)
    val dimBlock = Color.White.copy(alpha = 0.14f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0B0D12))
            .border(
                width = 1.dp,
                color = if (selected) colors.accent else Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(10.dp)
            )
            .padding(7.dp)
    ) {
        when (layout) {
            TvUiLayout.MODERN_SIDEBAR -> {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(blockColor)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(4) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(18.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(dimBlock)
                            )
                        }
                    }
                }
            }
            TvUiLayout.GRID_DISCOVERY -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(2) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            repeat(4) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(22.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (it == 0) blockColor else dimBlock)
                                )
                            }
                        }
                    }
                }
            }
            TvUiLayout.CLASSIC_TOP_BAR -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(blockColor)
                            .align(Alignment.CenterHorizontally)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(5) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (it == 0) blockColor else dimBlock)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TvContinueWatchingStylePreviewBox(
    style: TvContinueWatchingStyle,
    selected: Boolean
) {
    val colors = KestrelTheme.colors
    val fill = if (selected) colors.accent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.25f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0B0D12)),
        contentAlignment = Alignment.Center
    ) {
        when (style) {
            TvContinueWatchingStyle.CARD -> {
                Box(
                    modifier = Modifier
                        .width(62.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(fill)
                )
            }
            TvContinueWatchingStyle.WIDE -> {
                Box(
                    modifier = Modifier
                        .width(82.dp)
                        .height(30.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(fill)
                )
            }
            TvContinueWatchingStyle.POSTER -> {
                Box(
                    modifier = Modifier
                        .width(26.dp)
                        .height(38.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(fill)
                )
            }
        }
    }
}

@Composable
internal fun <T> TvChoicePickerDialog(
    title: String,
    subtitle: String? = null,
    options: List<TvPickerOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KestrelTheme.colors
    val firstFocus = remember { FocusRequester() }
    TvModalFocusScope(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .zIndex(20f),
        initialFocus = firstFocus,
        contentAlignment = Alignment.Center,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .width(460.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF14171F))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                itemsIndexed(options) { idx, option ->
                    val selected = option.value == selectedValue
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusable(
                                shape = RoundedCornerShape(14.dp),
                                focusedScale = 1.02f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                focusedBackground = if (selected) colors.accent else colors.surfaceHigh,
                                unfocusedBackground = if (selected) colors.accentDim else colors.surfaceLow,
                                focusRequester = if (selected || (idx == 0 && options.none { it.value == selectedValue })) firstFocus else null,
                                onClick = {
                                    onSelect(option.value)
                                    onDismiss()
                                }
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = option.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            if (!option.subtitle.isNullOrBlank()) {
                                Text(
                                    text = option.subtitle,
                                    fontSize = 11.5.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TvConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KestrelTheme.colors
    val confirmFocus = remember { FocusRequester() }
    TvModalFocusScope(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .zIndex(25f),
        initialFocus = confirmFocus,
        contentAlignment = Alignment.Center,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF14171F))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = title,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
            Text(
                text = message,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = colors.textSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusable(
                            shape = RoundedCornerShape(12.dp),
                            focusedScale = 1.03f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = colors.surfaceLow,
                            onClick = onDismiss
                        )
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusable(
                            shape = RoundedCornerShape(12.dp),
                            focusedScale = 1.03f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = colors.accent,
                            focusedBackground = Color.White,
                            unfocusedBackground = colors.accent,
                            focusRequester = confirmFocus,
                            onClick = {
                                onConfirm()
                                onDismiss()
                            }
                        )
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = confirmLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onAccent
                    )
                }
            }
        }
    }
}
