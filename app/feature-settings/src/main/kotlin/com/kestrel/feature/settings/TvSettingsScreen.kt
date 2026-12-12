// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.KestrelImageLoading
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.WithoutPlatformOverscroll
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.AppThemePreset
import com.kestrel.domain.model.TvAppFont
import com.kestrel.domain.model.TvAppLanguage
import com.kestrel.domain.model.TvAutoFrameRateMode
import com.kestrel.domain.model.TvContinueWatchingSort
import com.kestrel.domain.model.TvDecoderPriority
import com.kestrel.domain.model.TvDolbyVisionMode
import com.kestrel.domain.model.TvEpisodeClickAction
import com.kestrel.domain.model.TvExperienceMode
import com.kestrel.domain.model.TvHomeHeaderStyle
import com.kestrel.domain.model.TvPlayerUiStyle
import com.kestrel.domain.model.TvSearchStyle
import com.kestrel.domain.model.TvSettingsStyle
import com.kestrel.domain.model.TvStreamBadgePosition
import com.kestrel.domain.model.UserProfile
import java.util.Locale

enum class TvSettingsCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector
) {
    PROFILE("Profiles", "Manage active Kizaku profile and startup picker", Icons.Outlined.PersonOutline),
    APPEARANCE("Appearance", "Choose your color theme, OLED mode, font and language", Icons.Outlined.Palette),
    LAYOUT("Layout", "Adjust home layout, content visibility, details and poster behavior", Icons.Outlined.DashboardCustomize),
    CONTENT("Repository & Plugins", "Add-ons, plugins, manga & novel, universal scraper and servers", Icons.Outlined.Extension),
    PLAYBACK("Playback", "Configure video playback, audio, subtitles and buffers", Icons.Outlined.PlayCircle),
    CUSTOMIZE("Customize", "Search bar style, player HUD and TV scaling", Icons.Outlined.Tune),
    ABOUT("About", "Kizaku TV info & disclaimer", Icons.Outlined.Info),
    ADVANCED("Advanced", "Performance, navigation, cache and diagnostics", Icons.Outlined.Settings)
}

private enum class TvSettingsModal {
    NONE,
    APP_FONT,
    APP_LANGUAGE,
    CONTINUE_WATCHING_SORT,
    EPISODE_CLICK_ACTION,
    STREAM_BADGE_POSITION,
    AUDIO_PRIMARY_LANG,
    AUDIO_SECONDARY_LANG,
    DECODER_PRIORITY,
    AUTO_FRAME_RATE,
    DOLBY_VISION_MODE,
    SUB_PRIMARY_LANG,
    SUB_SECONDARY_LANG,
    CONFIRM_EXPERIENCE_MODE,
    CONFIRM_CLEAR_CW_CACHE
}

@Composable
fun TvSettingsScreen(
    state: SettingsUiState,
    mangaRepoCount: Int,
    mangaInstalledCount: Int,
    activeProfile: UserProfile?,
    onSwitchProfile: () -> Unit,
    onOpenPhoneSubPage: (SettingsDestination) -> Unit,
    onResetDisclaimer: () -> Unit,
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val context = LocalContext.current

    var selectedCategory by remember { mutableStateOf(TvSettingsCategory.APPEARANCE) }
    var activeModal by remember { mutableStateOf(TvSettingsModal.NONE) }
    var expandedLayoutSection by remember { mutableStateOf<String?>("home_layout") }
    var expandedPlaybackSection by remember { mutableStateOf<String?>("general") }
    var autoSkipExpanded by remember { mutableStateOf(false) }
    var imageCacheBytes by remember { mutableLongStateOf(0L) }

    LaunchedEffect(selectedCategory) {
        if (selectedCategory == TvSettingsCategory.ADVANCED) {
            imageCacheBytes = KestrelImageLoading.diskCacheSizeBytes(context)
        }
    }

    val pureBlack = state.appCustomize.tvPureBlackSurfaces && state.appAppearance.amoledBlack
    val containerBg = if (pureBlack) Color.Black else colors.surfaceLow
    val rowBg = if (pureBlack) Color(0xFF0A0A0D) else colors.surface
    val settingsStyle = state.appCustomize.tvSettingsStyle
    val isMinimal = settingsStyle == TvSettingsStyle.MINIMAL
    val isAdvancedMode = state.appCustomize.tvExperienceMode == TvExperienceMode.ADVANCED

    val visibleCategories = remember(isAdvancedMode) {
        TvSettingsCategory.entries
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (state.appAppearance.amoledBlack) Color.Black else colors.canvas)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Optional Top Bar navigation style
            if (settingsStyle == TvSettingsStyle.TOP_BAR) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(visibleCategories) { cat ->
                        val selected = cat == selectedCategory
                        Row(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.05f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                    focusedBackground = if (selected) colors.accent else colors.surfaceHigh,
                                    unfocusedBackground = if (selected) colors.accentDim else containerBg,
                                    onFocused = { selectedCategory = cat },
                                    onClick = { selectedCategory = cat }
                                )
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = cat.icon,
                                contentDescription = null,
                                tint = if (selected) colors.accent else colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = cat.title,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                if (settingsStyle != TvSettingsStyle.TOP_BAR) {
                    // Left Category Rail (Default or Minimal style)
                    Column(
                        modifier = Modifier
                            .width(248.dp)
                            .fillMaxHeight()
                            .then(
                                if (isMinimal) {
                                    Modifier.padding(vertical = 4.dp)
                                } else {
                                    Modifier
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(containerBg)
                                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(22.dp))
                                        .padding(14.dp)
                                }
                            ),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Settings",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )

                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            flingBehavior = rememberKestrelFling()
                        ) {
                            items(visibleCategories, key = { it.name }) { cat ->
                                val selected = cat == selectedCategory
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvFocusable(
                                            shape = RoundedCornerShape(14.dp),
                                            focusedScale = 1.03f,
                                            focusedBorderColor = Color.White,
                                            unfocusedBorderColor = if (selected) colors.accent.copy(alpha = 0.65f) else Color.Transparent,
                                            focusedBackground = colors.surfaceHigh,
                                            unfocusedBackground = if (selected) colors.accentDim else Color.Transparent,
                                            onFocused = { selectedCategory = cat },
                                            onClick = { selectedCategory = cat }
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = cat.icon,
                                        contentDescription = null,
                                        tint = if (selected) colors.accent else colors.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = cat.title,
                                        fontSize = 14.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) colors.textPrimary else colors.textSecondary,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = colors.textMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "KIZAKU TV",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp,
                                color = colors.textMuted
                            )
                            Text(
                                text = state.appCustomize.tvExperienceMode.displayName.uppercase(Locale.US),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.accent
                            )
                        }
                    }
                }

                // Right Detail Pane
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (isMinimal) Color.Transparent else containerBg.copy(alpha = 0.72f))
                        .padding(horizontal = 24.dp, vertical = 18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = selectedCategory.title,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = selectedCategory.subtitle,
                                fontSize = 13.sp,
                                color = colors.textSecondary
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!state.bannerMessage.isNullOrBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (state.actions.bannerIsError) colors.statusErrorDim else colors.accentDim)
                                        .border(
                                            1.dp,
                                            if (state.actions.bannerIsError) colors.statusError else colors.accentBorder,
                                            CircleShape
                                        )
                                        .padding(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = state.bannerMessage.orEmpty(),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(rowBg)
                                    .border(1.dp, colors.borderSubtle, CircleShape)
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = if (state.appAppearance.amoledBlack) "• OLED on" else "• OLED off",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (state.appAppearance.amoledBlack) colors.statusSuccess else colors.textSecondary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    WithoutPlatformOverscroll {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 28.dp),
                            flingBehavior = rememberKestrelFling()
                        ) {
                        when (selectedCategory) {
                            TvSettingsCategory.PROFILE -> {
                                item(key = "tv_profile_card") {
                                    TvSettingActionRow(
                                        title = activeProfile?.name ?: "Guest",
                                        subtitle = "Local Kizaku profile • Switch, create, or edit profiles",
                                        trailingText = "Switch >",
                                        rowBg = rowBg,
                                        onClick = onSwitchProfile
                                    )
                                }
                                item(key = "tv_profile_startup") {
                                    TvSettingToggleRow(
                                        title = "Show \"Who's watching?\" on Startup",
                                        subtitle = "Open the Kizaku profile picker when launching TV mode",
                                        checked = state.appCustomize.tvProfilePickerOnLaunch,
                                        rowBg = rowBg,
                                        onToggle = { enabled ->
                                            viewModel.setTvProfilePickerOnLaunch(enabled)
                                            viewModel.setTvRememberLastProfile(!enabled)
                                        }
                                    )
                                }
                                item(key = "tv_profile_remember") {
                                    TvSettingToggleRow(
                                        title = "Remember Last Profile",
                                        subtitle = "Automatically load the last selected profile at startup",
                                        checked = state.appCustomize.tvRememberLastProfile,
                                        rowBg = rowBg,
                                        onToggle = viewModel::setTvRememberLastProfile
                                    )
                                }
                            }

                            TvSettingsCategory.APPEARANCE -> {
                                item(key = "tv_theme_presets") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(if (isMinimal) Color.Transparent else rowBg)
                                            .border(
                                                1.dp,
                                                if (isMinimal) Color.Transparent else colors.borderSubtle,
                                                RoundedCornerShape(16.dp)
                                            )
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Color Theme",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = "Pick the accent color used across the app",
                                            fontSize = 12.sp,
                                            color = colors.textSecondary
                                        )
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            items(AppThemePreset.entries, key = { it.name }) { preset ->
                                                val selected = state.appAppearance.themePreset == preset
                                                Column(
                                                    modifier = Modifier
                                                        .width(86.dp)
                                                        .tvFocusable(
                                                            shape = RoundedCornerShape(14.dp),
                                                            focusedScale = 1.05f,
                                                            focusedBorderColor = Color.White,
                                                            unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                                            focusedBackground = colors.surfaceHigh,
                                                            unfocusedBackground = if (selected) colors.accentDim else colors.surfaceLow,
                                                            onClick = { viewModel.setThemePreset(preset) }
                                                        )
                                                        .padding(vertical = 10.dp, horizontal = 8.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(30.dp)
                                                            .clip(CircleShape)
                                                            .background(Color(preset.swatchHex)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        if (selected) {
                                                            Icon(
                                                                imageVector = Icons.Outlined.Check,
                                                                contentDescription = null,
                                                                tint = if (preset == AppThemePreset.WHITE) Color.Black else Color.White,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = preset.displayName,
                                                        fontSize = 12.sp,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                        color = colors.textPrimary,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                item(key = "tv_amoled") {
                                    TvSettingToggleRow(
                                        title = "AMOLED Mode",
                                        subtitle = "Use pure black for app backgrounds on OLED TV screens",
                                        checked = state.appAppearance.amoledBlack,
                                        rowBg = rowBg,
                                        onToggle = viewModel::setAmoledBlack
                                    )
                                }

                                if (state.appAppearance.amoledBlack) {
                                    item(key = "tv_pure_black_surfaces") {
                                        TvSettingToggleRow(
                                            title = "Pure Black Surfaces",
                                            subtitle = "Also make cards, panels, and containers pure black",
                                            checked = state.appCustomize.tvPureBlackSurfaces,
                                            rowBg = rowBg,
                                            onToggle = viewModel::setTvPureBlackSurfaces
                                        )
                                    }
                                }

                                item(key = "tv_settings_style") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(if (isMinimal) Color.Transparent else rowBg)
                                            .border(
                                                1.dp,
                                                if (isMinimal) Color.Transparent else colors.borderSubtle,
                                                RoundedCornerShape(16.dp)
                                            )
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Settings Style",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = "Choose how the settings screens are presented",
                                            fontSize = 12.sp,
                                            color = colors.textSecondary
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            TvSettingsStyle.entries.forEach { style ->
                                                val selected = state.appCustomize.tvSettingsStyle == style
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
                                                            onClick = { viewModel.setTvSettingsStyle(style) }
                                                        )
                                                        .padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = style.displayName,
                                                            fontSize = 14.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = colors.textPrimary
                                                        )
                                                        if (selected) {
                                                            Icon(
                                                                imageVector = Icons.Outlined.Check,
                                                                contentDescription = null,
                                                                tint = colors.accent,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = style.subtitle,
                                                        fontSize = 11.sp,
                                                        color = colors.textSecondary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                item(key = "tv_font_lang_header") {
                                    Text(
                                        text = "Font and Language",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textSecondary,
                                        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                                    )
                                }

                                item(key = "tv_app_font") {
                                    TvSettingActionRow(
                                        title = "App Font",
                                        subtitle = "Choose your preferred typeface across TV screens",
                                        trailingText = "${state.appAppearance.tvAppFont.displayName} >",
                                        rowBg = rowBg,
                                        onClick = { activeModal = TvSettingsModal.APP_FONT }
                                    )
                                }

                                item(key = "tv_app_language") {
                                    TvSettingActionRow(
                                        title = "App Language",
                                        subtitle = "Choose display locale for the app",
                                        trailingText = "${state.appAppearance.tvAppLanguage.displayName} >",
                                        rowBg = rowBg,
                                        onClick = { activeModal = TvSettingsModal.APP_LANGUAGE }
                                    )
                                }
                            }

                            TvSettingsCategory.LAYOUT -> {
                                tvLayoutSettingsItems(
                                    state = state,
                                    rowBg = rowBg,
                                    isMinimal = isMinimal,
                                    expandedSection = expandedLayoutSection,
                                    onToggleSection = { id ->
                                        expandedLayoutSection = if (expandedLayoutSection == id) null else id
                                    },
                                    onOpenContinueWatchingSort = { activeModal = TvSettingsModal.CONTINUE_WATCHING_SORT },
                                    onOpenEpisodeClickAction = { activeModal = TvSettingsModal.EPISODE_CLICK_ACTION },
                                    onOpenStreamBadgePos = { activeModal = TvSettingsModal.STREAM_BADGE_POSITION },
                                    viewModel = viewModel
                                )
                            }

                            TvSettingsCategory.CONTENT -> {
                                item(key = "tv_addons_summary") {
                                    TvSettingActionRow(
                                        title = "Add-ons",
                                        subtitle = "Manage Stremio addons, catalogs and collections • ${state.stremioAddons.size} installed (${state.stremioAddons.count { it.isEnabled }} active)",
                                        trailingText = "Open >",
                                        rowBg = rowBg,
                                        onClick = { onOpenPhoneSubPage(SettingsDestination.ADDONS) }
                                    )
                                }
                                item(key = "tv_plugins_summary") {
                                    TvSettingActionRow(
                                        title = "Plugins",
                                        subtitle = "Manage repositories and stream providers • ${state.pluginRepos.size} repos • ${state.enabledNonStremioCount} active",
                                        trailingText = "Open >",
                                        rowBg = rowBg,
                                        onClick = { onOpenPhoneSubPage(SettingsDestination.PLUGINS) }
                                    )
                                }
                                item(key = "tv_manga_summary") {
                                    TvSettingActionRow(
                                        title = "Manga & Novel",
                                        subtitle = "Manage Aniyomi & Keiyoushi repositories • $mangaRepoCount repos • $mangaInstalledCount installed",
                                        trailingText = "Open >",
                                        rowBg = rowBg,
                                        onClick = { onOpenPhoneSubPage(SettingsDestination.MANGA_NOVEL_HUB) }
                                    )
                                }
                                item(key = "tv_universal_scraper_summary") {
                                    TvSettingActionRow(
                                        title = "Universal Scraper",
                                        subtitle = "Scrape any website via link inside Kizaku without ads or redirects",
                                        trailingText = "Open >",
                                        rowBg = rowBg,
                                        onClick = { onOpenPhoneSubPage(SettingsDestination.UNIVERSAL_SCRAPER) }
                                    )
                                }
                                item(key = "tv_servers_summary") {
                                    TvSettingActionRow(
                                        title = "Multi-Server Search & Timeouts",
                                        subtitle = "Global timeout ${state.settings.globalSearchTimeoutSec}s • Configure per-family providers",
                                        trailingText = "Open >",
                                        rowBg = rowBg,
                                        onClick = { onOpenPhoneSubPage(SettingsDestination.SERVERS) }
                                    )
                                }
                                KestrelNextSettingsFolder.entries.forEach { folder ->
                                    item(key = "tv_kestrel_next_${folder.name.lowercase()}") {
                                        TvSettingActionRow(
                                            title = folder.title,
                                            subtitle = folder.subtitle,
                                            trailingText = "Open >",
                                            rowBg = rowBg,
                                            onClick = { onOpenPhoneSubPage(folder.destination) }
                                        )
                                    }
                                }
                            }

                            TvSettingsCategory.PLAYBACK -> {
                                tvPlaybackSettingsItems(
                                    state = state,
                                    rowBg = rowBg,
                                    isMinimal = isMinimal,
                                    expandedSection = expandedPlaybackSection,
                                    autoSkipExpanded = autoSkipExpanded,
                                    onToggleSection = { id ->
                                        expandedPlaybackSection = if (expandedPlaybackSection == id) null else id
                                    },
                                    onToggleAutoSkip = { autoSkipExpanded = !autoSkipExpanded },
                                    onOpenAudioPrimaryLang = { activeModal = TvSettingsModal.AUDIO_PRIMARY_LANG },
                                    onOpenAudioSecondaryLang = { activeModal = TvSettingsModal.AUDIO_SECONDARY_LANG },
                                    onOpenDecoderPriority = { activeModal = TvSettingsModal.DECODER_PRIORITY },
                                    onOpenAutoFrameRate = { activeModal = TvSettingsModal.AUTO_FRAME_RATE },
                                    onOpenDolbyVision = { activeModal = TvSettingsModal.DOLBY_VISION_MODE },
                                    onOpenSubPrimaryLang = { activeModal = TvSettingsModal.SUB_PRIMARY_LANG },
                                    onOpenSubSecondaryLang = { activeModal = TvSettingsModal.SUB_SECONDARY_LANG },
                                    onOpenServersSubPage = { onOpenPhoneSubPage(SettingsDestination.SERVERS) },
                                    viewModel = viewModel
                                )
                            }

                            TvSettingsCategory.CUSTOMIZE -> {
                                item(key = "tv_cust_search_style") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(rowBg)
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "TV Search Bar Style",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = "Choose Modern (on-screen D-Pad keyboard & live network suggestions) or Classic search",
                                            fontSize = 12.sp,
                                            color = colors.textSecondary
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            TvSearchStyle.entries.forEach { style ->
                                                val selected = state.appCustomize.tvSearchStyle == style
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
                                                            onClick = { viewModel.setTvSearchStyle(style) }
                                                        )
                                                        .padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Text(
                                                        text = style.displayName,
                                                        fontWeight = FontWeight.Bold,
                                                        color = colors.textPrimary
                                                    )
                                                    Text(
                                                        text = style.subtitle,
                                                        fontSize = 11.sp,
                                                        color = colors.textSecondary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                item(key = "tv_cust_player_ui") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(rowBg)
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "TV Player UI Style",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = "Choose between the default Classic Pill Bar HUD or Cinema Minimal Dock UI",
                                            fontSize = 12.sp,
                                            color = colors.textSecondary
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            TvPlayerUiStyle.entries.forEach { style ->
                                                val selected = state.appCustomize.tvPlayerUiStyle == style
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
                                                        fontWeight = FontWeight.Bold,
                                                        color = colors.textPrimary
                                                    )
                                                    Text(
                                                        text = style.subtitle,
                                                        fontSize = 11.sp,
                                                        color = colors.textSecondary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                item(key = "tv_cust_classic_player_btn_size") {
                                    TvScaleSettingCard(
                                        title = "Classic Player Button Size",
                                        subtitle = "Resize only the main HUD buttons of the Classic Pill Bar player",
                                        value = state.appCustomize.tvClassicPlayerButtonScale,
                                        rowBg = rowBg,
                                        minScale = 0.75f,
                                        maxScale = 1.60f,
                                        presets = listOf(
                                            "80%" to 0.80f,
                                            "100%" to 1.0f,
                                            "120%" to 1.20f,
                                            "140%" to 1.40f,
                                            "160%" to 1.60f
                                        ),
                                        onChange = viewModel::setTvClassicPlayerButtonScale
                                    )
                                }

                                item(key = "tv_cust_cinema_player_ui_size") {
                                    TvScaleSettingCard(
                                        title = "Cinema Dock UI & Button Size",
                                        subtitle = "Resize dock buttons and all inner overlay menus of the Cinema Dock player",
                                        value = state.appCustomize.tvCinemaPlayerUiScale,
                                        rowBg = rowBg,
                                        minScale = 0.75f,
                                        maxScale = 1.60f,
                                        presets = listOf(
                                            "80%" to 0.80f,
                                            "100%" to 1.0f,
                                            "120%" to 1.20f,
                                            "140%" to 1.40f,
                                            "160%" to 1.60f
                                        ),
                                        onChange = viewModel::setTvCinemaPlayerUiScale
                                    )
                                }

                                item(key = "tv_cust_home_header_style") {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(rowBg)
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(
                                                text = "TV Home Header Style",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = colors.textPrimary
                                            )
                                            Text(
                                                text = "Choose from the classic, dynamic, or six showcase TV hero headers (TV only — Phone UI is never affected).",
                                                fontSize = 12.sp,
                                                color = colors.textSecondary
                                            )
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            TvHomeHeaderStyle.entries.chunked(2).forEach { rowStyles ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    rowStyles.forEach { style ->
                                                        val selected = state.appCustomize.tvHomeHeaderStyle == style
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
                                                                    onClick = { viewModel.setTvHomeHeaderStyle(style) }
                                                                )
                                                                .padding(14.dp),
                                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                Text(
                                                                    text = style.displayName,
                                                                    fontSize = 13.5.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = colors.textPrimary,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                    modifier = Modifier.weight(1f)
                                                                )
                                                                if (selected) {
                                                                    Icon(
                                                                        imageVector = Icons.Outlined.Check,
                                                                        contentDescription = "Selected",
                                                                        tint = colors.accent,
                                                                        modifier = Modifier.size(16.dp)
                                                                    )
                                                                }
                                                            }
                                                            Text(
                                                                text = style.subtitle,
                                                                fontSize = 11.sp,
                                                                lineHeight = 15.sp,
                                                                color = colors.textSecondary,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                    if (rowStyles.size == 1) {
                                                        Spacer(modifier = Modifier.weight(1f))
                                                    }
                                                }
                                            }
                                        }
                                        if (state.appCustomize.tvHomeHeaderStyle == TvHomeHeaderStyle.CINEMATIC_HERO) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(colors.surfaceLow)
                                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = "Auto-Trailer Dwell Delay",
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = colors.textPrimary
                                                    )
                                                    Text(
                                                        text = "Wait before playing background trailer while focused on a poster (default: 7s)",
                                                        fontSize = 11.sp,
                                                        color = colors.textSecondary
                                                    )
                                                }
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(32.dp)
                                                            .tvFocusable(
                                                                shape = CircleShape,
                                                                focusedScale = 1.08f,
                                                                focusedBorderColor = Color.White,
                                                                unfocusedBorderColor = colors.borderSubtle,
                                                                focusedBackground = colors.surfaceHigh,
                                                                unfocusedBackground = rowBg,
                                                                onClick = {
                                                                    viewModel.setTvTrailerDelaySec(
                                                                        (state.appCustomize.tvTrailerDelaySec - 1).coerceAtLeast(2)
                                                                    )
                                                                }
                                                            ),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = "−",
                                                            fontSize = 16.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = colors.textPrimary
                                                        )
                                                    }
                                                    Text(
                                                        text = "${state.appCustomize.tvTrailerDelaySec}s",
                                                        fontSize = 13.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = colors.accent,
                                                        modifier = Modifier.width(34.dp)
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .size(32.dp)
                                                            .tvFocusable(
                                                                shape = CircleShape,
                                                                focusedScale = 1.08f,
                                                                focusedBorderColor = Color.White,
                                                                unfocusedBorderColor = colors.borderSubtle,
                                                                focusedBackground = colors.surfaceHigh,
                                                                unfocusedBackground = rowBg,
                                                                onClick = {
                                                                    viewModel.setTvTrailerDelaySec(
                                                                        (state.appCustomize.tvTrailerDelaySec + 1).coerceAtMost(15)
                                                                    )
                                                                }
                                                            ),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = "+",
                                                            fontSize = 16.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = colors.textPrimary
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                item(key = "tv_cust_header_size") {
                                    TvScaleSettingCard(
                                        title = "TV Header Size",
                                        subtitle = "Resize the hero header on TV Home & Streaming Service pages",
                                        value = state.appCustomize.tvHeaderScale,
                                        rowBg = rowBg,
                                        minScale = 0.70f,
                                        maxScale = 1.50f,
                                        presets = listOf(
                                            "75%" to 0.75f,
                                            "100%" to 1.0f,
                                            "115%" to 1.15f,
                                            "130%" to 1.30f,
                                            "150%" to 1.50f
                                        ),
                                        onChange = viewModel::setTvHeaderScale
                                    )
                                }

                                item(key = "tv_cust_poster_size") {
                                    TvScaleSettingCard(
                                        title = "TV Poster Size",
                                        subtitle = "Increase or decrease poster card size across TV screens",
                                        value = state.appCustomize.tvPosterScale,
                                        rowBg = rowBg,
                                        minScale = 0.75f,
                                        maxScale = 1.45f,
                                        presets = listOf(
                                            "Small" to 0.85f,
                                            "Default" to 1.0f,
                                            "Large" to 1.20f,
                                            "XL" to 1.35f
                                        ),
                                        onChange = viewModel::setTvPosterScale
                                    )
                                }

                                item(key = "tv_cust_episode_size") {
                                    TvScaleSettingCard(
                                        title = "Episode Thumbnail Size",
                                        subtitle = "How big episode thumbnails are drawn on TV",
                                        value = state.appCustomize.tvEpisodeScale,
                                        rowBg = rowBg,
                                        onChange = viewModel::setTvEpisodeScale
                                    )
                                }

                                item(key = "tv_cust_episode_text_size") {
                                    TvScaleSettingCard(
                                        title = "Episode Text Size",
                                        subtitle = "How big episode text is drawn on TV",
                                        value = state.appCustomize.tvEpisodeTextScale,
                                        rowBg = rowBg,
                                        onChange = viewModel::setTvEpisodeTextScale
                                    )
                                }
                            }

                            TvSettingsCategory.ABOUT -> {
                                item(key = "tv_about_info") {
                                    TvSettingActionRow(
                                        title = "Kizaku Media Client",
                                        subtitle = "Unified Android Phone & Android TV experience • Review startup disclaimer",
                                        trailingText = "Reset >",
                                        rowBg = rowBg,
                                        onClick = onResetDisclaimer
                                    )
                                }
                            }

                            TvSettingsCategory.ADVANCED -> {
                                item(key = "adv_exp_header") {
                                    Text(
                                        text = "Experience mode",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textSecondary,
                                        modifier = Modifier.padding(start = 4.dp)
                                    )
                                }

                                item(key = "adv_experience_mode") {
                                    val nextLabel = if (isAdvancedMode) "Switch to Essential" else "Switch to Advanced"
                                    val nextSub = if (isAdvancedMode) {
                                        "Hide advanced setup surfaces without changing your saved values"
                                    } else {
                                        "Reveal all layout, audio/video, buffer, and diagnostic controls"
                                    }
                                    TvSettingActionRow(
                                        title = nextLabel,
                                        subtitle = nextSub,
                                        trailingText = "${state.appCustomize.tvExperienceMode.displayName} >",
                                        rowBg = rowBg,
                                        onClick = {
                                            if (isAdvancedMode) {
                                                activeModal = TvSettingsModal.CONFIRM_EXPERIENCE_MODE
                                            } else {
                                                viewModel.setTvExperienceMode(TvExperienceMode.ADVANCED)
                                            }
                                        }
                                    )
                                }

                                item(key = "adv_perf_header") {
                                    Text(
                                        text = "Performance & navigation",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textSecondary,
                                        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                                    )
                                }

                                item(key = "adv_fast_nav") {
                                    TvSettingToggleRow(
                                        title = "Fast Horizontal Navigation",
                                        subtitle = "Increase D-pad responsiveness in rows with faster focus transitions",
                                        checked = state.appCustomize.tvFastHorizontalNav,
                                        rowBg = rowBg,
                                        onToggle = viewModel::setTvFastHorizontalNav
                                    )
                                }

                                item(key = "adv_smooth_scroll") {
                                    TvSettingToggleRow(
                                        title = "Smooth Focus Scrolling",
                                        subtitle = "Use Kizaku's smooth focus scroll animation and positioning",
                                        checked = state.appCustomize.tvSmoothFocusScrolling,
                                        rowBg = rowBg,
                                        onToggle = viewModel::setTvSmoothFocusScrolling
                                    )
                                }

                                item(key = "adv_rgb565") {
                                    TvSettingToggleRow(
                                        title = "RGB565 Image Decoding",
                                        subtitle = "Use lower-memory 16-bit color for opaque TV posters and backdrops",
                                        checked = state.appCustomize.tvRgb565ImageDecoding,
                                        rowBg = rowBg,
                                        onToggle = viewModel::setTvRgb565ImageDecoding
                                    )
                                }

                                item(key = "adv_remember_profile") {
                                    TvSettingToggleRow(
                                        title = "Remember Last Profile",
                                        subtitle = "Automatically load the last selected profile at startup",
                                        checked = state.appCustomize.tvRememberLastProfile,
                                        rowBg = rowBg,
                                        onToggle = viewModel::setTvRememberLastProfile
                                    )
                                }

                                item(key = "adv_full_exit") {
                                    TvSettingToggleRow(
                                        title = "Full Exit on Back",
                                        subtitle = "Fully terminate the app cleanly when pressing Back twice on Home",
                                        checked = state.appCustomize.tvFullExitOnBack,
                                        rowBg = rowBg,
                                        onToggle = viewModel::setTvFullExitOnBack
                                    )
                                }

                                item(key = "adv_diag_header") {
                                    Text(
                                        text = "Diagnostics",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textSecondary,
                                        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                                    )
                                }

                                item(key = "adv_playback_stats") {
                                    TvSettingToggleRow(
                                        title = "Playback Stats Overlay",
                                        subtitle = "Show live FPS, resolution, codec, buffer and RAM readings during TV playback",
                                        checked = state.appCustomize.tvPlaybackStatsOverlay,
                                        rowBg = rowBg,
                                        onToggle = viewModel::setTvPlaybackStatsOverlay
                                    )
                                }

                                item(key = "adv_speed_test") {
                                    val speedAction = state.actions
                                    val speedSubtitle = when {
                                        speedAction.isRunningSpeedTest -> "Measuring latency and download speed..."
                                        speedAction.lastSpeedTestError != null -> "Error: ${speedAction.lastSpeedTestError}"
                                        speedAction.lastSpeedTestResult != null -> {
                                            val r = speedAction.lastSpeedTestResult
                                            String.format(
                                                Locale.US,
                                                "Download: %.1f Mbps • Latency: %d ms (%s)",
                                                r.downloadMbps,
                                                r.latencyMs,
                                                r.serverLabel
                                            )
                                        }
                                        else -> "Measure download speed and network latency"
                                    }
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
                                                onClick = viewModel::runNetworkSpeedTest
                                            )
                                            .padding(horizontal = 18.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Speed,
                                            contentDescription = null,
                                            tint = colors.accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "Run Speed Test",
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.textPrimary
                                            )
                                            Text(
                                                text = speedSubtitle,
                                                fontSize = 12.sp,
                                                color = if (speedAction.lastSpeedTestResult != null) colors.statusSuccess else colors.textSecondary
                                            )
                                        }
                                        if (speedAction.isRunningSpeedTest) {
                                            CircularProgressIndicator(
                                                color = colors.accent,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        } else {
                                            Text(
                                                text = "Start >",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = colors.textSecondary
                                            )
                                        }
                                    }
                                }

                                item(key = "adv_cache_header") {
                                    Text(
                                        text = "Cache",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textSecondary,
                                        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                                    )
                                }

                                item(key = "adv_clear_cw") {
                                    TvSettingActionRow(
                                        title = "Clear Continue Watching Cache",
                                        subtitle = "Remove saved watch progress and Continue Watching entries",
                                        trailingText = "Clear >",
                                        rowBg = rowBg,
                                        onClick = { activeModal = TvSettingsModal.CONFIRM_CLEAR_CW_CACHE }
                                    )
                                }

                                item(key = "adv_clear_img") {
                                    val cacheMb = imageCacheBytes / (1024.0 * 1024.0)
                                    TvSettingActionRow(
                                        title = "Clear Image Cache",
                                        subtitle = String.format(Locale.US, "Free cached TV posters & backdrops (%.1f MB used)", cacheMb),
                                        trailingText = "Clear >",
                                        rowBg = rowBg,
                                        onClick = {
                                            val freed = KestrelImageLoading.clearAllCaches(context)
                                            imageCacheBytes = KestrelImageLoading.diskCacheSizeBytes(context)
                                            val freedMb = freed / (1024.0 * 1024.0)
                                            viewModel.notifyBanner(
                                                String.format(Locale.US, "Cleared %.1f MB of image cache", freedMb)
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                    }
                }
            }
        }

        // ==================== MODAL PICKERS & CONFIRMATION DIALOGS ====================

        when (activeModal) {
            TvSettingsModal.NONE -> Unit

            TvSettingsModal.APP_FONT -> TvChoicePickerDialog(
                title = "App Font",
                subtitle = "Choose the typeface used across Kizaku TV",
                options = TvAppFont.entries.map { TvPickerOption(it, it.displayName, it.subtitle) },
                selectedValue = state.appAppearance.tvAppFont,
                onSelect = viewModel::setTvAppFont,
                onDismiss = { activeModal = TvSettingsModal.NONE }
            )

            TvSettingsModal.APP_LANGUAGE -> TvChoicePickerDialog(
                title = "App Language",
                subtitle = "Choose your preferred display language",
                options = TvAppLanguage.entries.map { TvPickerOption(it, it.displayName, it.languageTag.ifBlank { "Device default" }) },
                selectedValue = state.appAppearance.tvAppLanguage,
                onSelect = viewModel::setTvAppLanguage,
                onDismiss = { activeModal = TvSettingsModal.NONE }
            )

            TvSettingsModal.CONTINUE_WATCHING_SORT -> TvChoicePickerDialog(
                title = "Sort Order",
                subtitle = "Choose how Continue Watching items are ordered",
                options = TvContinueWatchingSort.entries.map { TvPickerOption(it, it.displayName, it.subtitle) },
                selectedValue = state.appCustomize.tvContinueWatchingSort,
                onSelect = viewModel::setTvContinueWatchingSort,
                onDismiss = { activeModal = TvSettingsModal.NONE }
            )

            TvSettingsModal.EPISODE_CLICK_ACTION -> TvChoicePickerDialog(
                title = "Episode Click Behavior",
                subtitle = "Choose what happens when clicking an episode on TV",
                options = TvEpisodeClickAction.entries.map { TvPickerOption(it, it.displayName, it.subtitle) },
                selectedValue = state.appCustomize.tvEpisodeClickAction,
                onSelect = viewModel::setTvEpisodeClickAction,
                onDismiss = { activeModal = TvSettingsModal.NONE }
            )

            TvSettingsModal.STREAM_BADGE_POSITION -> TvChoicePickerDialog(
                title = "Badge Position",
                subtitle = "Choose where quality and format badges are shown",
                options = TvStreamBadgePosition.entries.map { TvPickerOption(it, it.displayName) },
                selectedValue = state.appCustomize.tvStreamBadgePosition,
                onSelect = viewModel::setTvStreamBadgePosition,
                onDismiss = { activeModal = TvSettingsModal.NONE }
            )

            TvSettingsModal.AUDIO_PRIMARY_LANG -> TvChoicePickerDialog(
                title = "Preferred Audio Language",
                options = TvAudioLanguageOptions,
                selectedValue = state.appCustomize.tvPreferredAudioLang,
                onSelect = viewModel::setTvPreferredAudioLang,
                onDismiss = { activeModal = TvSettingsModal.NONE }
            )

            TvSettingsModal.AUDIO_SECONDARY_LANG -> TvChoicePickerDialog(
                title = "Secondary Audio Language",
                options = TvAudioLanguageOptions,
                selectedValue = state.appCustomize.tvSecondaryAudioLang,
                onSelect = viewModel::setTvSecondaryAudioLang,
                onDismiss = { activeModal = TvSettingsModal.NONE }
            )

            TvSettingsModal.DECODER_PRIORITY -> TvChoicePickerDialog(
                title = "Decoder Priority",
                options = TvDecoderPriority.entries.map { TvPickerOption(it, it.displayName, it.subtitle) },
                selectedValue = state.appCustomize.tvDecoderPriority,
                onSelect = viewModel::setTvDecoderPriority,
                onDismiss = { activeModal = TvSettingsModal.NONE }
            )

            TvSettingsModal.AUTO_FRAME_RATE -> TvChoicePickerDialog(
                title = "Auto Frame Rate",
                options = TvAutoFrameRateMode.entries.map { TvPickerOption(it, it.displayName, it.subtitle) },
                selectedValue = state.appCustomize.tvAutoFrameRateMode,
                onSelect = viewModel::setTvAutoFrameRateMode,
                onDismiss = { activeModal = TvSettingsModal.NONE }
            )

            TvSettingsModal.DOLBY_VISION_MODE -> TvChoicePickerDialog(
                title = "Dolby Vision / HDR Handling",
                options = TvDolbyVisionMode.entries.map { TvPickerOption(it, it.displayName, it.subtitle) },
                selectedValue = state.appCustomize.tvDolbyVisionMode,
                onSelect = viewModel::setTvDolbyVisionMode,
                onDismiss = { activeModal = TvSettingsModal.NONE }
            )

            TvSettingsModal.SUB_PRIMARY_LANG -> TvChoicePickerDialog(
                title = "Preferred Subtitle Language",
                options = TvSubtitleLanguageOptions,
                selectedValue = state.appCustomize.tvPreferredSubtitleLang,
                onSelect = viewModel::setTvPreferredSubtitleLang,
                onDismiss = { activeModal = TvSettingsModal.NONE }
            )

            TvSettingsModal.SUB_SECONDARY_LANG -> TvChoicePickerDialog(
                title = "Secondary Subtitle Language",
                options = TvSubtitleLanguageOptions,
                selectedValue = state.appCustomize.tvSecondarySubtitleLang,
                onSelect = viewModel::setTvSecondarySubtitleLang,
                onDismiss = { activeModal = TvSettingsModal.NONE }
            )

            TvSettingsModal.CONFIRM_EXPERIENCE_MODE -> TvConfirmDialog(
                title = "Switch to Essential?",
                message = "Advanced setup surfaces will be hidden, but your saved settings stay unchanged. You can switch back anytime.",
                confirmLabel = "Switch",
                onConfirm = { viewModel.setTvExperienceMode(TvExperienceMode.ESSENTIAL) },
                onDismiss = { activeModal = TvSettingsModal.NONE }
            )

            TvSettingsModal.CONFIRM_CLEAR_CW_CACHE -> TvConfirmDialog(
                title = "Clear Continue Watching?",
                message = "This will clear saved playback positions and Continue Watching entries from your local library.",
                confirmLabel = "Clear",
                onConfirm = viewModel::clearContinueWatchingCache,
                onDismiss = { activeModal = TvSettingsModal.NONE }
            )
        }
    }
}

/**
 * Reusable "-  ====o====  +" size card with quick presets (preserved from existing Kizaku TV Customize).
 */
@Composable
private fun TvScaleSettingCard(
    title: String,
    subtitle: String,
    value: Float,
    rowBg: Color,
    minScale: Float = 0.8f,
    maxScale: Float = 2.0f,
    presets: List<Pair<String, Float>> = listOf(
        "100%" to 1.0f,
        "130%" to 1.3f,
        "150%" to 1.5f,
        "175%" to 1.75f,
        "200%" to 2.0f
    ),
    onChange: (Float) -> Unit
) {
    val colors = KestrelTheme.colors
    val current = value.coerceIn(minScale, maxScale)
    val pct = Math.round(current * 100f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(rowBg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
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
                text = "$pct%",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = colors.accent
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .tvFocusable(
                        shape = CircleShape,
                        focusedScale = 1.08f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = colors.borderSubtle,
                        focusedBackground = colors.surfaceHigh,
                        unfocusedBackground = colors.surfaceLow,
                        onClick = { onChange(current - 0.05f) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text("−", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceLow)
            ) {
                val frac = ((current - minScale) / (maxScale - minScale)).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(frac)
                        .clip(CircleShape)
                        .background(colors.accent)
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .tvFocusable(
                        shape = CircleShape,
                        focusedScale = 1.08f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = colors.borderSubtle,
                        focusedBackground = colors.surfaceHigh,
                        unfocusedBackground = colors.surfaceLow,
                        onClick = { onChange(current + 0.05f) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text("+", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            presets.forEach { (label, preset) ->
                val selected = kotlin.math.abs(current - preset) < 0.025f
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            focusedScale = 1.04f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                            focusedBackground = if (selected) colors.accentDim else colors.surfaceHigh,
                            unfocusedBackground = if (selected) colors.accentDim else colors.surfaceLow,
                            onClick = { onChange(preset) }
                        )
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) colors.accent else colors.textPrimary
                    )
                }
            }
        }
    }
}
