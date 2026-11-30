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
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.AppDeviceMode
import com.kestrel.domain.model.AppThemePreset
import com.kestrel.domain.model.PlaybackStartMode
import com.kestrel.domain.model.PlayerOrientationMode
import com.kestrel.domain.model.TvCardStyle
import com.kestrel.domain.model.TvPlayerUiStyle
import com.kestrel.domain.model.TvSearchStyle
import com.kestrel.domain.model.TvSettingsStyle
import com.kestrel.domain.model.TvUiLayout
import com.kestrel.domain.model.UserProfile
import java.util.Locale

enum class TvSettingsCategory(
    val title: String,
    val subtitle: String,
    val icon: ImageVector
) {
    PROFILE("Profile", "Manage active Kestrel profile", Icons.Outlined.PersonOutline),
    APP_LAYOUT("App Layout", "Phone/TV mode & 3 TV layout styles", Icons.Outlined.DashboardCustomize),
    APPEARANCE("Appearance", "Color theme, OLED & settings style", Icons.Outlined.Palette),
    CUSTOMIZE("Customize", "Hero size, search bar style, player HUD & episode list", Icons.Outlined.Tune),
    ADDONS("Addons", "Stremio addons & catalogs", Icons.Outlined.Extension),
    PLUGINS("Plugins", "Nuvio & CloudStream repositories", Icons.Outlined.Extension),
    MANGA("Manga Source", "Aniyomi & Keiyoushi manga repos", Icons.Outlined.AutoStories),
    SERVERS("Servers", "Multi-server search & timeouts", Icons.Outlined.Dns),
    PLAYER("Player", "Playback speed & orientation", Icons.Outlined.PlayCircle),
    ABOUT("About", "Kestrel TV & disclaimer", Icons.Outlined.Info)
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
    var selectedCategory by remember { mutableStateOf(TvSettingsCategory.APP_LAYOUT) }
    val pureBlack = state.appCustomize.tvPureBlackSurfaces && state.appAppearance.amoledBlack
    val containerBg = if (pureBlack) Color.Black else colors.surfaceLow
    val rowBg = if (pureBlack) Color(0xFF0A0A0D) else colors.surface
    val settingsStyle = state.appCustomize.tvSettingsStyle

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(if (state.appAppearance.amoledBlack) Color.Black else colors.canvas)
            .padding(horizontal = 28.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (settingsStyle == TvSettingsStyle.TOP_BAR) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                items(TvSettingsCategory.entries) { cat ->
                    val selected = cat == selectedCategory
                    Row(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.05f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                focusedBackground = if (selected) Color.White else colors.surfaceHigh,
                                unfocusedBackground = if (selected) colors.surfaceHigh else containerBg,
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
                // Left Category Rail (Image 1 & Image 7 style)
                Column(
                    modifier = Modifier
                        .width(250.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(22.dp))
                        .background(containerBg)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(22.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(TvSettingsCategory.entries) { cat ->
                            val selected = cat == selectedCategory
                            val itemShape = if (settingsStyle == TvSettingsStyle.MINIMAL) {
                                RoundedCornerShape(10.dp)
                            } else {
                                CircleShape
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusable(
                                        shape = itemShape,
                                        focusedScale = 1.02f,
                                        focusedBorderColor = Color.White,
                                        unfocusedBorderColor = if (selected) colors.borderStrong else Color.Transparent,
                                        focusedBackground = colors.surfaceHigh,
                                        unfocusedBackground = if (selected) colors.surface else Color.Transparent,
                                        onFocused = { selectedCategory = cat },
                                        onClick = { selectedCategory = cat }
                                    )
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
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

                    Text(
                        text = "KESTREL TV",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        color = colors.textMuted,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Right Detail Pane
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (settingsStyle == TvSettingsStyle.MINIMAL) Color.Transparent else containerBg.copy(alpha = 0.7f))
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

                Spacer(modifier = Modifier.height(16.dp))

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    when (selectedCategory) {
                        TvSettingsCategory.PROFILE -> {
                            item(key = "tv_profile_card") {
                                TvSettingActionRow(
                                    title = activeProfile?.name ?: "Guest",
                                    subtitle = "Local Kestrel profile • Switch or manage profiles",
                                    trailingText = "Switch >",
                                    rowBg = rowBg,
                                    onClick = onSwitchProfile
                                )
                            }
                            item(key = "tv_profile_startup") {
                                TvSettingToggleRow(
                                    title = "Show \"Who's watching?\" on Startup",
                                    subtitle = "Open the Kestrel profile picker when launching TV mode",
                                    checked = state.appCustomize.tvProfilePickerOnLaunch,
                                    rowBg = rowBg,
                                    onToggle = viewModel::setTvProfilePickerOnLaunch
                                )
                            }
                        }

                        TvSettingsCategory.APP_LAYOUT -> {
                            item(key = "tv_ui_mode_row") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(rowBg)
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "UI Mode",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Force Phone, TV, or Auto device detection",
                                        fontSize = 12.sp,
                                        color = colors.textSecondary
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        AppDeviceMode.entries.forEach { mode ->
                                            val selected = state.appCustomize.appDeviceMode == mode
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .tvFocusable(
                                                        shape = RoundedCornerShape(12.dp),
                                                        focusedScale = 1.03f,
                                                        focusedBorderColor = Color.White,
                                                        unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                                        focusedBackground = if (selected) colors.accentDim else colors.surfaceHigh,
                                                        unfocusedBackground = if (selected) colors.accentDim else colors.surfaceLow,
                                                        onClick = { viewModel.setAppDeviceMode(mode) }
                                                    )
                                                    .padding(vertical = 12.dp, horizontal = 14.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = mode.displayName,
                                                    fontWeight = FontWeight.Bold,
                                                    color = colors.textPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            item(key = "tv_3_layouts") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(rowBg)
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Home Layout (3 TV UIs)",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        TvUiLayout.entries.forEach { layout ->
                                            val selected = state.appCustomize.tvUiLayout == layout
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .tvFocusable(
                                                        shape = RoundedCornerShape(14.dp),
                                                        focusedScale = 1.03f,
                                                        focusedBorderColor = Color.White,
                                                        unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                                        focusedBackground = if (selected) colors.accentDim else colors.surfaceHigh,
                                                        unfocusedBackground = if (selected) colors.accentDim else colors.surfaceLow,
                                                        onClick = { viewModel.setTvUiLayout(layout) }
                                                    )
                                                    .padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = layout.displayName,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 14.sp,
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
                                                    text = layout.subtitle,
                                                    fontSize = 11.sp,
                                                    color = colors.textSecondary,
                                                    lineHeight = 15.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            item(key = "tv_card_layout") {
                                val nextCard = if (state.appCustomize.tvCardStyle == TvCardStyle.LANDSCAPE) {
                                    TvCardStyle.POSTER
                                } else {
                                    TvCardStyle.LANDSCAPE
                                }
                                TvSettingActionRow(
                                    title = "Card Layout",
                                    subtitle = "Landscape or poster cards across TV rows",
                                    trailingText = "${state.appCustomize.tvCardStyle.displayName} >",
                                    rowBg = rowBg,
                                    onClick = { viewModel.setTvCardStyle(nextCard) }
                                )
                            }

                            item(key = "tv_netflix_home") {
                                TvSettingToggleRow(
                                    title = "Netflix-Style Home",
                                    subtitle = "TV: large featured billboard, focused card expands with its description",
                                    checked = state.appCustomize.tvNetflixStyleHome,
                                    rowBg = rowBg,
                                    onToggle = viewModel::setTvNetflixStyleHome
                                )
                            }

                            item(key = "tv_watchlist_home") {
                                TvSettingToggleRow(
                                    title = "Show Watchlist on Home",
                                    subtitle = "Place your watchlist and continue watching at top of Home",
                                    checked = state.appCustomize.tvShowWatchlistOnHome,
                                    rowBg = rowBg,
                                    onToggle = viewModel::setTvShowWatchlistOnHome
                                )
                            }

                            item(key = "tv_fullscreen_hero") {
                                TvSettingToggleRow(
                                    title = "Fullscreen Hero Backdrop",
                                    subtitle = "Expand the hero backdrop to fill the upper screen",
                                    checked = state.appCustomize.tvFullscreenHero,
                                    rowBg = rowBg,
                                    onToggle = viewModel::setTvFullscreenHero
                                )
                            }
                        }

                        TvSettingsCategory.APPEARANCE -> {
                            item(key = "tv_color_theme") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(rowBg)
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "Color Theme",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        items(AppThemePreset.entries) { preset ->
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
                                                        unfocusedBackground = colors.surfaceLow,
                                                        onClick = { viewModel.setThemePreset(preset) }
                                                    )
                                                    .padding(vertical = 10.dp, horizontal = 8.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(28.dp)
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
                                    title = "AMOLED / OLED Black Background",
                                    subtitle = "Use pure black app backgrounds for OLED TV screens",
                                    checked = state.appAppearance.amoledBlack,
                                    rowBg = rowBg,
                                    onToggle = viewModel::setAmoledBlack
                                )
                            }

                            item(key = "tv_pure_black_surfaces") {
                                TvSettingToggleRow(
                                    title = "Pure Black Surfaces",
                                    subtitle = "Also make cards, panels, and containers pure black",
                                    checked = state.appCustomize.tvPureBlackSurfaces,
                                    rowBg = rowBg,
                                    onToggle = viewModel::setTvPureBlackSurfaces
                                )
                            }

                            item(key = "tv_settings_style") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(rowBg)
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Settings Style",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary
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
                                        fontSize = 16.sp,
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
                                        text = "TV Player UI",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Choose between the default Kestrel TV player HUD or the second Cinema Minimal Dock UI",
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
                                val currentScale = state.appCustomize.tvPosterScale.coerceIn(0.75f, 1.45f)
                                val scalePct = (currentScale * 100f).toInt()
                                val scalePresets = listOf(
                                    "Small" to 0.85f,
                                    "Default" to 1.0f,
                                    "Large" to 1.20f,
                                    "XL" to 1.35f
                                )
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
                                                text = "TV Poster Size",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.textPrimary
                                            )
                                            Text(
                                                text = "Increase or decrease poster card size across TV screens",
                                                fontSize = 12.sp,
                                                color = colors.textSecondary
                                            )
                                        }
                                        Text(
                                            text = "$scalePct%",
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
                                                    onClick = { viewModel.setTvPosterScale(currentScale - 0.05f) }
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
                                            val frac = ((currentScale - 0.75f) / (1.45f - 0.75f)).coerceIn(0f, 1f)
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
                                                    onClick = { viewModel.setTvPosterScale(currentScale + 0.05f) }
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
                                        scalePresets.forEach { (label, value) ->
                                            val selected = kotlin.math.abs(currentScale - value) < 0.04f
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
                                                        onClick = { viewModel.setTvPosterScale(value) }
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
                            item(key = "tv_cust_episode_thumb_size") {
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
                            item(key = "tv_cust_services") {
                                TvSettingToggleRow(
                                    title = "Streaming Service Hub Bar",
                                    subtitle = "Show Netflix, Prime Video, Apple TV+, Disney+, Max & Anime hubs",
                                    checked = state.appCustomize.showStreamingServices,
                                    rowBg = rowBg,
                                    onToggle = viewModel::setShowStreamingServices
                                )
                            }
                            item(key = "tv_cust_dyn_bg") {
                                TvSettingToggleRow(
                                    title = "Dynamic Background",
                                    subtitle = "Blend ambient background colors from the focused title's artwork",
                                    checked = state.appCustomize.dynamicBackground,
                                    rowBg = rowBg,
                                    onToggle = viewModel::setDynamicBackground
                                )
                            }
                            item(key = "tv_cust_episodes") {
                                TvSettingToggleRow(
                                    title = "Vertical Episode List",
                                    subtitle = "Display episode rows cleanly in Details",
                                    checked = state.appCustomize.verticalEpisodeList,
                                    rowBg = rowBg,
                                    onToggle = viewModel::setVerticalEpisodeList
                                )
                            }
                        }

                        TvSettingsCategory.ADDONS -> {
                            item(key = "tv_addons_summary") {
                                TvSettingActionRow(
                                    title = "Manage Stremio Addons",
                                    subtitle = "${state.stremioAddons.size} installed • ${state.stremioAddons.count { it.isEnabled }} active",
                                    trailingText = "Open >",
                                    rowBg = rowBg,
                                    onClick = { onOpenPhoneSubPage(SettingsDestination.ADDONS) }
                                )
                            }
                        }

                        TvSettingsCategory.PLUGINS -> {
                            item(key = "tv_plugins_summary") {
                                TvSettingActionRow(
                                    title = "Manage Plugins & Repositories",
                                    subtitle = "${state.pluginRepos.size} repositories • ${state.enabledNonStremioCount} active providers",
                                    trailingText = "Open >",
                                    rowBg = rowBg,
                                    onClick = { onOpenPhoneSubPage(SettingsDestination.PLUGINS) }
                                )
                            }
                        }

                        TvSettingsCategory.MANGA -> {
                            item(key = "tv_manga_summary") {
                                TvSettingActionRow(
                                    title = "Manage Manga Repositories",
                                    subtitle = "$mangaRepoCount repositories • $mangaInstalledCount installed sources",
                                    trailingText = "Open >",
                                    rowBg = rowBg,
                                    onClick = { onOpenPhoneSubPage(SettingsDestination.MANGA_SOURCE) }
                                )
                            }
                        }

                        TvSettingsCategory.SERVERS -> {
                            item(key = "tv_srv_all") {
                                TvSettingToggleRow(
                                    title = "Search All Installed Providers",
                                    subtitle = "Query every active addon and plugin for streams",
                                    checked = state.settings.searchAllInstalled,
                                    rowBg = rowBg,
                                    onToggle = viewModel::setSearchAllInstalled
                                )
                            }
                            item(key = "tv_srv_start_mode") {
                                val nextMode = when (state.settings.playbackStartMode) {
                                    PlaybackStartMode.FIRST_FOUND -> PlaybackStartMode.WAIT_FOR_MORE
                                    PlaybackStartMode.WAIT_FOR_MORE -> PlaybackStartMode.FIRST_FOUND
                                }
                                TvSettingActionRow(
                                    title = "Stream Start Behavior",
                                    subtitle = "How playback begins after stream resolution",
                                    trailingText = "${state.settings.playbackStartMode.name.replace('_', ' ')} >",
                                    rowBg = rowBg,
                                    onClick = { viewModel.setPlaybackStartMode(nextMode) }
                                )
                            }
                            item(key = "tv_srv_always_list") {
                                TvSettingToggleRow(
                                    title = "Always Show Server List",
                                    subtitle = "Open the right-side stream picker drawer before playing",
                                    checked = state.settings.alwaysShowServerList,
                                    rowBg = rowBg,
                                    onToggle = viewModel::setAlwaysShowServerList
                                )
                            }
                            item(key = "tv_srv_open_full") {
                                TvSettingActionRow(
                                    title = "Advanced Server & Timeout Config",
                                    subtitle = "Global timeout ${state.settings.globalSearchTimeoutSec}s • Configure per-family plugins",
                                    trailingText = "Open >",
                                    rowBg = rowBg,
                                    onClick = { onOpenPhoneSubPage(SettingsDestination.SERVERS) }
                                )
                            }
                        }

                        TvSettingsCategory.PLAYER -> {
                            item(key = "tv_player_speed") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(rowBg)
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Default Playback Speed",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%.2fx", state.defaultPlaybackSpeed),
                                            fontSize = 14.sp,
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
                                                        unfocusedBackground = if (selected) colors.accentDim else colors.surfaceLow,
                                                        onClick = { viewModel.setDefaultPlaybackSpeed(spd) }
                                                    )
                                                    .padding(vertical = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "${spd}x",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = colors.textPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            item(key = "tv_player_orient") {
                                val nextOrient = if (state.playerOrientationMode == PlayerOrientationMode.LANDSCAPE) {
                                    PlayerOrientationMode.AUTO
                                } else {
                                    PlayerOrientationMode.LANDSCAPE
                                }
                                TvSettingActionRow(
                                    title = "Player Orientation",
                                    subtitle = "Landscape lock or adaptive auto orientation",
                                    trailingText = "${state.playerOrientationMode.name} >",
                                    rowBg = rowBg,
                                    onClick = { viewModel.setPlayerOrientationMode(nextOrient) }
                                )
                            }
                        }

                        TvSettingsCategory.ABOUT -> {
                            item(key = "tv_about_info") {
                                TvSettingActionRow(
                                    title = "Kestrel Media Client",
                                    subtitle = "Unified Android Phone & Android TV experience • Review startup disclaimer",
                                    trailingText = "Reset >",
                                    rowBg = rowBg,
                                    onClick = onResetDisclaimer
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvSettingActionRow(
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
                shape = RoundedCornerShape(16.dp),
                focusedScale = 1.015f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = colors.borderSubtle,
                focusedBackground = colors.surfaceHigh,
                unfocusedBackground = rowBg,
                onClick = onClick
            )
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
            text = trailingText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textSecondary
        )
    }
}

@Composable
private fun TvSettingToggleRow(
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
                shape = RoundedCornerShape(16.dp),
                focusedScale = 1.015f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = colors.borderSubtle,
                focusedBackground = colors.surfaceHigh,
                unfocusedBackground = rowBg,
                onClick = { onToggle(!checked) }
            )
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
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

/**
 * Reusable "-  ====o====  +" size card (80% .. 200%, 5% steps) with quick presets.
 * Used for the TV Episode Thumbnail Size and Episode Text Size options.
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
