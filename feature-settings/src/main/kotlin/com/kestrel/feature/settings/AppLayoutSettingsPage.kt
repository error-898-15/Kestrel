// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.SettingsSuggest
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.AppAppearanceSettings
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.AppDeviceMode
import com.kestrel.domain.model.TvCardStyle
import com.kestrel.domain.model.TvSettingsStyle
import com.kestrel.domain.model.TvUiLayout

/**
 * "App Layout" settings page accessible from both Phone Settings and TV Settings.
 * Lets users switch between Auto / Phone / TV layout modes and customize the 3 TV UI layouts.
 */
@Composable
fun AppLayoutSettingsPage(
    customize: AppCustomizeSettings,
    appearance: AppAppearanceSettings,
    isTvCurrentlyActive: Boolean,
    onBack: () -> Unit,
    onSelectDeviceMode: (AppDeviceMode) -> Unit,
    onSelectTvUiLayout: (TvUiLayout) -> Unit,
    onSelectTvCardStyle: (TvCardStyle) -> Unit,
    onSelectTvSettingsStyle: (TvSettingsStyle) -> Unit,
    onToggleNetflixStyleHome: (Boolean) -> Unit,
    onToggleShowWatchlistOnHome: (Boolean) -> Unit,
    onToggleFullscreenHero: (Boolean) -> Unit,
    onToggleProfilePickerOnLaunch: (Boolean) -> Unit,
    onToggleAmoledBlack: (Boolean) -> Unit,
    onTogglePureBlackSurfaces: (Boolean) -> Unit
) {
    val colors = KestrelTheme.colors
    val navClearance = kestrelNavClearance()
    val cardSurface = colors.surfaceLow
    val inputSurface = colors.surface
    val dividerLine = colors.borderSubtle
    val accentColor = colors.accent
    val accentBg = colors.accentDim
    val inkPrimary = colors.textPrimary
    val inkSecondary = colors.textSecondary

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = navClearance + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "app_layout_header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.tvFocusable(
                        shape = CircleShape,
                        focusedScale = 1.08f,
                        onClick = onBack
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = inkPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "App Layout",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = inkPrimary
                    )
                    Text(
                        text = if (isTvCurrentlyActive) "Active: TV Remote Layout" else "Active: Phone Touch Layout",
                        style = MaterialTheme.typography.bodySmall,
                        color = inkSecondary
                    )
                }
            }
        }

        // Section 1: Device Mode (Auto / Phone / TV)
        item(key = "device_mode_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(cardSurface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "UI Mode",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = inkPrimary
                    )
                    Text(
                        text = "Choose Auto, Phone, or TV layout across Kestrel",
                        style = MaterialTheme.typography.bodySmall,
                        color = inkSecondary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AppDeviceMode.entries.forEach { mode ->
                        val selected = customize.appDeviceMode == mode
                        val icon = when (mode) {
                            AppDeviceMode.AUTO -> Icons.Outlined.SettingsSuggest
                            AppDeviceMode.PHONE -> Icons.Outlined.PhoneAndroid
                            AppDeviceMode.TV -> Icons.Outlined.Tv
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .tvFocusable(
                                    shape = RoundedCornerShape(16.dp),
                                    focusedScale = 1.03f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = if (selected) accentColor else dividerLine,
                                    focusedBackground = if (selected) accentBg else colors.surfaceHigh,
                                    unfocusedBackground = if (selected) accentBg else inputSurface,
                                    onClick = { onSelectDeviceMode(mode) }
                                )
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = mode.displayName,
                                tint = if (selected) accentColor else inkPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = mode.displayName,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = inkPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = when (mode) {
                                    AppDeviceMode.AUTO -> "Detect device"
                                    AppDeviceMode.PHONE -> "Touch UI"
                                    AppDeviceMode.TV -> "Remote UI"
                                },
                                fontSize = 11.sp,
                                color = inkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Section 2: 3 TV Layout Presets with Wireframe Previews
        item(key = "tv_layouts_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(cardSurface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "TV Home Layout (3 Styles)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = inkPrimary
                    )
                    Text(
                        text = "Select how Kestrel looks and navigates on TV",
                        style = MaterialTheme.typography.bodySmall,
                        color = inkSecondary
                    )
                }

                TvUiLayout.entries.forEach { layout ->
                    val selected = customize.tvUiLayout == layout
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusable(
                                shape = RoundedCornerShape(16.dp),
                                focusedScale = 1.02f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = if (selected) accentColor else dividerLine,
                                focusedBackground = if (selected) accentBg else colors.surfaceHigh,
                                unfocusedBackground = if (selected) accentBg else inputSurface,
                                onClick = { onSelectTvUiLayout(layout) }
                            )
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TvLayoutWireframeThumbnail(
                            layout = layout,
                            accentColor = accentColor,
                            selected = selected
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = layout.displayName,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = inkPrimary
                            )
                            Text(
                                text = layout.subtitle,
                                fontSize = 12.sp,
                                color = inkSecondary,
                                lineHeight = 16.sp
                            )
                        }
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(accentColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = "Selected",
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Section 3: TV Interface & Card Options
        item(key = "tv_interface_options") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(cardSurface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "TV Interface Options",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = inkPrimary
                )

                // Card Layout: Landscape vs Poster
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Card Layout",
                        color = inkPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TvCardStyle.entries.forEach { cardStyle ->
                            val selected = customize.tvCardStyle == cardStyle
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .tvFocusable(
                                        shape = RoundedCornerShape(12.dp),
                                        focusedScale = 1.02f,
                                        focusedBorderColor = Color.White,
                                        unfocusedBorderColor = if (selected) accentColor else dividerLine,
                                        focusedBackground = if (selected) accentBg else colors.surfaceHigh,
                                        unfocusedBackground = if (selected) accentBg else inputSurface,
                                        onClick = { onSelectTvCardStyle(cardStyle) }
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = cardStyle.displayName,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) inkPrimary else inkSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = dividerLine)

                // TV Settings Style: Default / Minimal / Top Bar
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "TV Settings Style",
                        color = inkPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TvSettingsStyle.entries.forEach { style ->
                            val selected = customize.tvSettingsStyle == style
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .tvFocusable(
                                        shape = RoundedCornerShape(12.dp),
                                        focusedScale = 1.02f,
                                        focusedBorderColor = Color.White,
                                        unfocusedBorderColor = if (selected) accentColor else dividerLine,
                                        focusedBackground = if (selected) accentBg else colors.surfaceHigh,
                                        unfocusedBackground = if (selected) accentBg else inputSurface,
                                        onClick = { onSelectTvSettingsStyle(style) }
                                    )
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = style.displayName,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = inkPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = style.subtitle,
                                    fontSize = 11.sp,
                                    color = inkSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = dividerLine)

                LayoutToggleRow(
                    title = "Netflix-Style Home",
                    subtitle = "TV: large featured billboard, focused card expands with description",
                    checked = customize.tvNetflixStyleHome,
                    onCheckedChange = onToggleNetflixStyleHome
                )

                HorizontalDivider(color = dividerLine)

                LayoutToggleRow(
                    title = "Show Watchlist on Home",
                    subtitle = "Place your watchlist and continue watching at the top of Home",
                    checked = customize.tvShowWatchlistOnHome,
                    onCheckedChange = onToggleShowWatchlistOnHome
                )

                HorizontalDivider(color = dividerLine)

                LayoutToggleRow(
                    title = "Fullscreen Hero Backdrop",
                    subtitle = "Expand the hero backdrop across the top of TV Home & Details",
                    checked = customize.tvFullscreenHero,
                    onCheckedChange = onToggleFullscreenHero
                )

                HorizontalDivider(color = dividerLine)

                LayoutToggleRow(
                    title = "Who's Watching Profile Picker",
                    subtitle = "Show Kestrel profile selector screen on TV startup",
                    checked = customize.tvProfilePickerOnLaunch,
                    onCheckedChange = onToggleProfilePickerOnLaunch
                )

                HorizontalDivider(color = dividerLine)

                LayoutToggleRow(
                    title = "OLED Black Background",
                    subtitle = "Use pure black app backgrounds for OLED TVs and phones",
                    checked = appearance.amoledBlack,
                    onCheckedChange = onToggleAmoledBlack
                )

                HorizontalDivider(color = dividerLine)

                LayoutToggleRow(
                    title = "Pure Black Surfaces",
                    subtitle = "Also make TV cards, panels, and settings containers pure black",
                    checked = customize.tvPureBlackSurfaces,
                    onCheckedChange = onTogglePureBlackSurfaces
                )
            }
        }
    }
}

@Composable
private fun TvLayoutWireframeThumbnail(
    layout: TvUiLayout,
    accentColor: Color,
    selected: Boolean
) {
    val bg = Color(0xFF0C0E14)
    val block = if (selected) accentColor.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.22f)
    val softBlock = Color.White.copy(alpha = 0.12f)
    Box(
        modifier = Modifier
            .width(86.dp)
            .height(54.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(
                1.dp,
                if (selected) accentColor else Color.White.copy(alpha = 0.16f),
                RoundedCornerShape(10.dp)
            )
            .padding(6.dp)
    ) {
        when (layout) {
            TvUiLayout.MODERN_SIDEBAR -> {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .width(12.dp)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(4.dp))
                            .background(softBlock),
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        repeat(4) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(if (it == 0) block else Color.White.copy(alpha = 0.35f))
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(20.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(block)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            repeat(3) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(16.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(softBlock)
                                )
                            }
                        }
                    }
                }
            }

            TvUiLayout.CLASSIC_TOP_BAR -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(block)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(18.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(softBlock)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(
                            modifier = Modifier
                                .weight(1.7f)
                                .height(12.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(block)
                        )
                        repeat(2) {
                            Box(
                                modifier = Modifier
                                    .weight(0.9f)
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(softBlock)
                            )
                        }
                    }
                }
            }

            TvUiLayout.GRID_DISCOVERY -> {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(10.dp)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(4.dp))
                            .background(softBlock)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        repeat(2) { rowIdx ->
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                repeat(4) { colIdx ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(19.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(if (rowIdx == 0 && colIdx == 0) block else softBlock)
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
private fun LayoutToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusable(
                shape = RoundedCornerShape(14.dp),
                focusedScale = 1.015f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = Color.Transparent,
                focusedBackground = colors.surfaceHigh,
                unfocusedBackground = Color.Transparent,
                onClick = { onCheckedChange(!checked) }
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = colors.textPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            )
            Text(
                text = subtitle,
                color = colors.textSecondary,
                fontSize = 12.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent
            )
        )
    }
}
