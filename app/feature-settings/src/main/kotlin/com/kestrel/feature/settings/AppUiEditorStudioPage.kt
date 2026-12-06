// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RoundedCorner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelCrystalGlass
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.domain.model.AppUiStudioSettings
import com.kestrel.domain.model.StudioAlignment
import com.kestrel.domain.model.StudioBadgePosition
import com.kestrel.domain.model.StudioContentPlacement
import com.kestrel.domain.model.StudioCtaStyle
import com.kestrel.domain.model.StudioGaragePreset
import com.kestrel.domain.model.StudioHeaderStyle
import com.kestrel.domain.model.StudioPosterAspect
import com.kestrel.domain.model.StudioTopBarStyle
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.math.roundToInt

private enum class StudioSectionTab(val label: String) {
    HEADER("Header"),
    CONTENT("Content"),
    POSTERS("Posters"),
    APP_DOCK("App & Dock")
}

@Composable
fun AppUiEditorStudioPage(
    initialStudio: AppUiStudioSettings,
    onBack: () -> Unit,
    onApplyStudio: (AppUiStudioSettings) -> Unit,
    onResetStudio: () -> Unit
) {
    val colors = KestrelTheme.colors
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current

    var draft by remember(initialStudio) {
        mutableStateOf(
            if (initialStudio.enabled) initialStudio else initialStudio.copy(enabled = true)
        )
    }
    var activeTab by remember { mutableStateOf(StudioSectionTab.HEADER) }
    var activePreset by remember { mutableStateOf<StudioGaragePreset?>(null) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 108.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            flingBehavior = rememberKestrelFling()
        ) {
            // Top Studio Header
            item(key = "studio_app_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .kestrelCrystalGlass(cornerRadius = 20.dp, elevated = true)
                            .clickable(onClick = onBack),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "App UI Editor Studio",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Rebuild & mod your header, posters, corners & dock live",
                            fontSize = 12.sp,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceHigh.copy(alpha = 0.78f))
                            .border(1.dp, colors.borderStrong, RoundedCornerShape(14.dp))
                            .clickable {
                                draft = AppUiStudioSettings(enabled = false)
                                activePreset = StudioGaragePreset.KESTREL_DEFAULT
                                onResetStudio()
                                statusNotice = "Restored Kestrel default UI"
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Reset",
                            tint = colors.accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Reset",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // LIVE INTERACTIVE FAKE HOME HEADER CANVAS (Finger-Resizable Height & Corner Radius!)
            item(key = "live_fake_header") {
                LiveInteractiveHomeHeaderPreview(
                    studio = draft,
                    onResizeHeightDp = { nextH ->
                        draft = draft.copy(enabled = true, headerHeightDp = nextH.coerceIn(260, 620))
                    },
                    onResizeCornerDp = { nextCorner ->
                        draft = draft.copy(enabled = true, headerCornerRadiusDp = nextCorner.coerceIn(0, 36))
                    },
                    onToggleStudioEnabled = { enabled ->
                        draft = draft.copy(enabled = enabled)
                    }
                )
            }

            // 6 Instant Garage Blueprints (One-Tap Full App Builds)
            item(key = "garage_presets") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "One-Tap Studio Builds",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = if (draft.enabled) "Custom UI Active" else "Default UI",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (draft.enabled) colors.accent else colors.textSecondary
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StudioGaragePreset.entries.forEach { preset ->
                            val selected = activePreset == preset
                            Column(
                                modifier = Modifier
                                    .width(136.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .kestrelCrystalGlass(
                                        cornerRadius = 16.dp,
                                        elevated = selected,
                                        tintOverride = if (selected) colors.accent else null
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 0.dp,
                                        color = if (selected) colors.accent else Color.Transparent,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clickable {
                                        activePreset = preset
                                        draft = AppUiStudioSettings.fromPreset(preset)
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = preset.displayName,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) colors.accent else colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = preset.tagline,
                                    fontSize = 10.5.sp,
                                    color = colors.textSecondary,
                                    maxLines = 2,
                                    lineHeight = 13.sp,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // 4 Studio Category Tabs
            item(key = "studio_tabs") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .kestrelCrystalGlass(cornerRadius = 16.dp)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StudioSectionTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) colors.accent else Color.Transparent)
                                .clickable { activeTab = tab }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) colors.onAccent else colors.textSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // Tab Content Cards
            when (activeTab) {
                StudioSectionTab.HEADER -> {
                    item(key = "tab_header_style") {
                        StudioGlassCard(
                            title = "Header Architecture",
                            subtitle = "Pick how the Home header & posters are arranged"
                        ) {
                            StudioHeaderStyle.entries.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    pair.forEach { style ->
                                        val selected = draft.headerStyle == style
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(if (selected) colors.accent.copy(alpha = 0.16f) else colors.surface.copy(alpha = 0.68f))
                                                .border(
                                                    if (selected) 1.5.dp else 1.dp,
                                                    if (selected) colors.accent else colors.borderSubtle,
                                                    RoundedCornerShape(14.dp)
                                                )
                                                .clickable {
                                                    draft = draft.copy(
                                                        enabled = true,
                                                        headerStyle = style,
                                                        headerPosterTiltDeg = if (style == StudioHeaderStyle.TILTED_FAN && draft.headerPosterTiltDeg == 0f) 10f else draft.headerPosterTiltDeg,
                                                        headerAlternatingTilt = if (style == StudioHeaderStyle.TILTED_FAN) true else draft.headerAlternatingTilt
                                                    )
                                                }
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(
                                                text = style.displayName,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected) colors.accent else colors.textPrimary,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = style.subtitle,
                                                fontSize = 10.5.sp,
                                                color = colors.textSecondary,
                                                maxLines = 2,
                                                lineHeight = 13.sp
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                        }
                    }

                    item(key = "tab_header_geometry") {
                        StudioGlassCard(
                            title = "Header Size, Corners & Ulta-Palto Tilt",
                            subtitle = "Fine-tune or drag directly on the live header above"
                        ) {
                            StudioSliderControl(
                                label = "Header Height",
                                valueLabel = "${draft.headerHeightDp}dp",
                                value = draft.headerHeightDp.toFloat(),
                                range = 260f..620f,
                                onChange = { draft = draft.copy(enabled = true, headerHeightDp = it.roundToInt()) }
                            )
                            StudioSliderControl(
                                label = "Poster Corner Radius",
                                valueLabel = "${draft.headerCornerRadiusDp}dp",
                                value = draft.headerCornerRadiusDp.toFloat(),
                                range = 0f..36f,
                                onChange = { draft = draft.copy(enabled = true, headerCornerRadiusDp = it.roundToInt()) }
                            )
                            StudioSliderControl(
                                label = "Hero Poster Width",
                                valueLabel = "${(draft.headerPosterWidthFraction * 100).roundToInt()}%",
                                value = draft.headerPosterWidthFraction,
                                range = 0.40f..0.88f,
                                onChange = { draft = draft.copy(enabled = true, headerPosterWidthFraction = it) }
                            )
                            StudioSliderControl(
                                label = "Hero Poster Tilt (Ulta-Palto)",
                                valueLabel = "${draft.headerPosterTiltDeg.roundToInt()}°",
                                value = draft.headerPosterTiltDeg,
                                range = -24f..24f,
                                onChange = { draft = draft.copy(enabled = true, headerPosterTiltDeg = it) }
                            )
                            StudioToggleRow(
                                title = "Opposite Tilt on Side Posters",
                                subtitle = "Left & right neighbor posters lean in opposite angles",
                                checked = draft.headerAlternatingTilt,
                                onCheckedChange = { draft = draft.copy(enabled = true, headerAlternatingTilt = it) }
                            )
                            StudioSliderControl(
                                label = "Side Poster Scale",
                                valueLabel = "${(draft.headerSidePosterScale * 100).roundToInt()}%",
                                value = draft.headerSidePosterScale,
                                range = 0.60f..0.96f,
                                onChange = { draft = draft.copy(enabled = true, headerSidePosterScale = it) }
                            )
                        }
                    }

                    item(key = "tab_header_lighting") {
                        StudioGlassCard(
                            title = "Placement, Backdrop Fade & Glow",
                            subtitle = "Control where header info sits and how moody the backdrop looks"
                        ) {
                            Text("Content Placement", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            Spacer(modifier = Modifier.height(6.dp))
                            StudioChoiceChips(
                                options = StudioContentPlacement.entries,
                                selected = draft.headerContentPlacement,
                                labelOf = { it.displayName },
                                onSelect = { draft = draft.copy(enabled = true, headerContentPlacement = it) }
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Content Alignment", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            Spacer(modifier = Modifier.height(6.dp))
                            StudioChoiceChips(
                                options = StudioAlignment.entries,
                                selected = draft.headerContentAlignment,
                                labelOf = { it.displayName },
                                onSelect = { draft = draft.copy(enabled = true, headerContentAlignment = it) }
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            StudioSliderControl(
                                label = "Backdrop Dim Intensity",
                                valueLabel = "${(draft.headerBackdropDimAlpha * 100).roundToInt()}%",
                                value = draft.headerBackdropDimAlpha,
                                range = 0.10f..0.90f,
                                onChange = { draft = draft.copy(enabled = true, headerBackdropDimAlpha = it) }
                            )
                            StudioSliderControl(
                                label = "Bottom Gradient Blend",
                                valueLabel = "${(draft.headerGradientStrength * 100).roundToInt()}%",
                                value = draft.headerGradientStrength,
                                range = 0.20f..1.0f,
                                onChange = { draft = draft.copy(enabled = true, headerGradientStrength = it) }
                            )
                            StudioSliderControl(
                                label = "Accent Glow Aura",
                                valueLabel = "${(draft.headerGlowIntensity * 100).roundToInt()}%",
                                value = draft.headerGlowIntensity,
                                range = 0f..1f,
                                onChange = { draft = draft.copy(enabled = true, headerGlowIntensity = it) }
                            )
                            StudioSliderControl(
                                label = "3D Parallax Depth",
                                valueLabel = "${(draft.headerParallaxDepth * 100).roundToInt()}%",
                                value = draft.headerParallaxDepth,
                                range = 0f..1f,
                                onChange = { draft = draft.copy(enabled = true, headerParallaxDepth = it) }
                            )
                        }
                    }
                }

                StudioSectionTab.CONTENT -> {
                    item(key = "tab_content_branding") {
                        StudioGlassCard(
                            title = "Brand Title, CTA Button & Top Bar",
                            subtitle = "Customize header text, top bar style, and action button look"
                        ) {
                            OutlinedTextField(
                                value = draft.customBrandTitle,
                                onValueChange = { draft = draft.copy(enabled = true, customBrandTitle = it.take(24)) },
                                singleLine = true,
                                label = { Text("Custom App Header Title", fontSize = 11.5.sp) },
                                placeholder = { Text("Kestrel", color = colors.textMuted) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.accent,
                                    unfocusedBorderColor = colors.borderSubtle,
                                    focusedTextColor = colors.textPrimary,
                                    unfocusedTextColor = colors.textPrimary
                                )
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = draft.spotlightBadgeLabel,
                                    onValueChange = { draft = draft.copy(enabled = true, spotlightBadgeLabel = it.take(18)) },
                                    singleLine = true,
                                    label = { Text("Tag Label", fontSize = 11.sp) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = colors.accent,
                                        unfocusedBorderColor = colors.borderSubtle,
                                        focusedTextColor = colors.textPrimary,
                                        unfocusedTextColor = colors.textPrimary
                                    )
                                )
                                OutlinedTextField(
                                    value = draft.primaryCtaLabel,
                                    onValueChange = { draft = draft.copy(enabled = true, primaryCtaLabel = it.take(20)) },
                                    singleLine = true,
                                    label = { Text("Button Label", fontSize = 11.sp) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = colors.accent,
                                        unfocusedBorderColor = colors.borderSubtle,
                                        focusedTextColor = colors.textPrimary,
                                        unfocusedTextColor = colors.textPrimary
                                    )
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Top Bar Style", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            Spacer(modifier = Modifier.height(6.dp))
                            StudioChoiceChips(
                                options = StudioTopBarStyle.entries,
                                selected = draft.topBarStyle,
                                labelOf = { it.displayName },
                                onSelect = { draft = draft.copy(enabled = true, topBarStyle = it) }
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text("Primary Button Style", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            Spacer(modifier = Modifier.height(6.dp))
                            StudioChoiceChips(
                                options = StudioCtaStyle.entries,
                                selected = draft.ctaButtonStyle,
                                labelOf = { it.displayName },
                                onSelect = { draft = draft.copy(enabled = true, ctaButtonStyle = it) }
                            )
                        }
                    }

                    item(key = "tab_content_toggles") {
                        StudioGlassCard(
                            title = "Header Elements Visibility",
                            subtitle = "Choose exactly what appears in your Home Header"
                        ) {
                            StudioToggleRow("Show Top Bar", "Logo, Search, Bell & Provider controls", draft.showTopBar) {
                                draft = draft.copy(enabled = true, showTopBar = it)
                            }
                            StudioToggleRow("Show Brand Title", "App name beside logo in top bar", draft.showBrandTitle) {
                                draft = draft.copy(enabled = true, showBrandTitle = it)
                            }
                            StudioToggleRow("Show Category Chips", "All / Movies / Series quick filter row", draft.showCategoryChips) {
                                draft = draft.copy(enabled = true, showCategoryChips = it)
                            }
                            StudioToggleRow("Show Search Button", "Quick search icon in header bar", draft.showSearchButton) {
                                draft = draft.copy(enabled = true, showSearchButton = it)
                            }
                            StudioToggleRow("Show Notifications Bell", "Alerts & update indicator in header bar", draft.showNotificationButton) {
                                draft = draft.copy(enabled = true, showNotificationButton = it)
                            }
                            StudioToggleRow("Show Provider Shortcut", "Switch streaming plugins from header bar", draft.showProviderButton) {
                                draft = draft.copy(enabled = true, showProviderButton = it)
                            }
                            StudioToggleRow("Show Spotlight Tag", "Featured label above title", draft.showSpotlightBadge) {
                                draft = draft.copy(enabled = true, showSpotlightBadge = it)
                            }
                            StudioToggleRow("Show Hero Title", "Large movie/series title in header", draft.showHeroTitle) {
                                draft = draft.copy(enabled = true, showHeroTitle = it)
                            }
                            StudioToggleRow("Show Metadata Line", "Type, provider, year & star rating", draft.showHeroMetadata) {
                                draft = draft.copy(enabled = true, showHeroMetadata = it)
                            }
                            StudioToggleRow("Show Synopsis Preview", "2-line plot summary inside header", draft.showHeroOverview) {
                                draft = draft.copy(enabled = true, showHeroOverview = it)
                            }
                            StudioToggleRow("Show Primary Action Button", "View details / Play CTA button", draft.showPrimaryCtaButton) {
                                draft = draft.copy(enabled = true, showPrimaryCtaButton = it)
                            }
                            StudioToggleRow("Show Watchlist + Button", "Quick save icon next to main CTA", draft.showWatchlistButton) {
                                draft = draft.copy(enabled = true, showWatchlistButton = it)
                            }
                            StudioToggleRow("Show Carousel Dots", "Page indicator below header", draft.showPaginationDots) {
                                draft = draft.copy(enabled = true, showPaginationDots = it)
                            }
                            StudioToggleRow("Auto-Slide Spotlight", "Automatically cycle featured posters", draft.autoScrollHero) {
                                draft = draft.copy(enabled = true, autoScrollHero = it)
                            }
                        }
                    }
                }

                StudioSectionTab.POSTERS -> {
                    item(key = "tab_posters_mod") {
                        StudioGlassCard(
                            title = "Poster Sculptor & Ulta-Palto Chaos Mode",
                            subtitle = "Reshape, tilt, scale, and frame every poster across Home"
                        ) {
                            Text("Poster Shape / Aspect Ratio", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            Spacer(modifier = Modifier.height(6.dp))
                            StudioChoiceChips(
                                options = StudioPosterAspect.entries,
                                selected = draft.posterAspectMode,
                                labelOf = { it.displayName },
                                onSelect = { draft = draft.copy(enabled = true, posterAspectMode = it) }
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            StudioSliderControl(
                                label = "Card Corner Radius",
                                valueLabel = "${draft.cardCornerRadiusDp}dp",
                                value = draft.cardCornerRadiusDp.toFloat(),
                                range = 0f..32f,
                                onChange = { draft = draft.copy(enabled = true, cardCornerRadiusDp = it.roundToInt()) }
                            )
                            StudioSliderControl(
                                label = "Poster Card Size Scale",
                                valueLabel = "${(draft.cardScaleFactor * 100).roundToInt()}%",
                                value = draft.cardScaleFactor,
                                range = 0.78f..1.28f,
                                onChange = { draft = draft.copy(enabled = true, cardScaleFactor = it) }
                            )
                            StudioSliderControl(
                                label = "Poster Tilt Angle (Ulta-Palto)",
                                valueLabel = "${String.format(Locale.US, "%.1f", draft.cardTiltDeg)}°",
                                value = draft.cardTiltDeg,
                                range = -16f..16f,
                                onChange = { draft = draft.copy(enabled = true, cardTiltDeg = it) }
                            )
                            StudioToggleRow(
                                title = "Alternating Ulta-Palto Tilt",
                                subtitle = "Even & odd posters tilt in opposite playful directions",
                                checked = draft.cardAlternatingTilt,
                                onCheckedChange = { draft = draft.copy(enabled = true, cardAlternatingTilt = it) }
                            )
                            StudioToggleRow(
                                title = "Accent Glow Rim on Posters",
                                subtitle = "Adds a crisp theme-accent frame around catalog cards",
                                checked = draft.cardGlowBorder,
                                onCheckedChange = { draft = draft.copy(enabled = true, cardGlowBorder = it) }
                            )
                            if (draft.cardGlowBorder) {
                                StudioSliderControl(
                                    label = "Border Thickness",
                                    valueLabel = "${String.format(Locale.US, "%.1f", draft.cardBorderWidthDp)}dp",
                                    value = draft.cardBorderWidthDp,
                                    range = 0.5f..3.0f,
                                    onChange = { draft = draft.copy(enabled = true, cardBorderWidthDp = it) }
                                )
                            }
                        }
                    }

                    item(key = "tab_posters_badges") {
                        StudioGlassCard(
                            title = "Poster Badges & Labels",
                            subtitle = "Control where rating/year pills sit on every card"
                        ) {
                            Text("Badge Position", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            Spacer(modifier = Modifier.height(6.dp))
                            StudioChoiceChips(
                                options = StudioBadgePosition.entries,
                                selected = draft.badgePosition,
                                labelOf = { it.displayName },
                                onSelect = { draft = draft.copy(enabled = true, badgePosition = it) }
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            StudioToggleRow("Show Star Rating Badge", "Display IMDb/TMDB rating pill", draft.showCardRatingBadge) {
                                draft = draft.copy(enabled = true, showCardRatingBadge = it)
                            }
                            StudioToggleRow("Show Release Year", "Show year tag beneath or on poster", draft.showCardYearBadge) {
                                draft = draft.copy(enabled = true, showCardYearBadge = it)
                            }
                            StudioToggleRow("Show Title Below Poster", "Turn off for ultra-clean poster-only walls", draft.showCardTitleBelow) {
                                draft = draft.copy(enabled = true, showCardTitleBelow = it)
                            }
                        }
                    }
                }

                StudioSectionTab.APP_DOCK -> {
                    item(key = "tab_app_spacing_typo") {
                        StudioGlassCard(
                            title = "Layout Density & Typography",
                            subtitle = "Tune breathing room between rows and hero title scale"
                        ) {
                            StudioSliderControl(
                                label = "Section Vertical Spacing",
                                valueLabel = "${draft.sectionSpacingDp}dp",
                                value = draft.sectionSpacingDp.toFloat(),
                                range = 10f..38f,
                                onChange = { draft = draft.copy(enabled = true, sectionSpacingDp = it.roundToInt()) }
                            )
                            StudioSliderControl(
                                label = "Gap Between Posters",
                                valueLabel = "${draft.rowItemSpacingDp}dp",
                                value = draft.rowItemSpacingDp.toFloat(),
                                range = 6f..24f,
                                onChange = { draft = draft.copy(enabled = true, rowItemSpacingDp = it.roundToInt()) }
                            )
                            StudioSliderControl(
                                label = "Hero Title Scale",
                                valueLabel = "${(draft.heroTitleScale * 100).roundToInt()}%",
                                value = draft.heroTitleScale,
                                range = 0.78f..1.40f,
                                onChange = { draft = draft.copy(enabled = true, heroTitleScale = it) }
                            )
                            StudioToggleRow(
                                title = "UPPERCASE Hero Title",
                                subtitle = "Cinema-style all-caps featured title",
                                checked = draft.heroTitleUppercase,
                                onCheckedChange = { draft = draft.copy(enabled = true, heroTitleUppercase = it) }
                            )
                        }
                    }

                    item(key = "tab_app_dock") {
                        StudioGlassCard(
                            title = "Navigation Dock Sculptor & Export",
                            subtitle = "Resize the floating crystal dock or copy your build JSON"
                        ) {
                            StudioSliderControl(
                                label = "Dock Height",
                                valueLabel = "${draft.dockHeightDp}dp",
                                value = draft.dockHeightDp.toFloat(),
                                range = 52f..76f,
                                onChange = { draft = draft.copy(enabled = true, dockHeightDp = it.roundToInt()) }
                            )
                            StudioSliderControl(
                                label = "Dock Corner Roundness",
                                valueLabel = "${draft.dockCornerRadiusDp}dp",
                                value = draft.dockCornerRadiusDp.toFloat(),
                                range = 12f..40f,
                                onChange = { draft = draft.copy(enabled = true, dockCornerRadiusDp = it.roundToInt()) }
                            )
                            StudioToggleRow(
                                title = "Compact Dock Width",
                                subtitle = "Tighter pill footprint for one-handed reach",
                                checked = draft.dockCompactMode,
                                onCheckedChange = { draft = draft.copy(enabled = true, dockCompactMode = it) }
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.surfaceHigh)
                                    .clickable {
                                        val json = Json.encodeToString(draft)
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Kestrel UI Studio Build", json))
                                        statusNotice = "Studio UI Blueprint JSON copied to clipboard"
                                    }
                                    .padding(vertical = 11.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export UI Studio Blueprint JSON", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                            }
                        }
                    }
                }
            }

            if (statusNotice != null) {
                item(key = "studio_status_notice") {
                    Text(
                        text = statusNotice!!,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accent,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }

        // Sticky Apply Button using Kestrel's default active theme accent
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, colors.canvas.copy(alpha = 0.94f), colors.canvas)
                    )
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Button(
                onClick = {
                    onApplyStudio(draft)
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent
                )
            ) {
                Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (draft.enabled) "Apply Studio UI to Entire App" else "Apply Default Kestrel UI",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Interactive Live Fake Home Header Preview with direct finger-drag Height Resize bar
 * and direct finger-drag Corner Radius handle right on the hero poster!
 */
@Composable
private fun LiveInteractiveHomeHeaderPreview(
    studio: AppUiStudioSettings,
    onResizeHeightDp: (Int) -> Unit,
    onResizeCornerDp: (Int) -> Unit,
    onToggleStudioEnabled: (Boolean) -> Unit
) {
    val colors = KestrelTheme.colors
    val haptics = LocalHapticFeedback.current
    val currentStudio by rememberUpdatedState(studio)
    var dragAccumY by remember { mutableStateOf(0f) }
    var dragCornerAccum by remember { mutableStateOf(0f) }
    var activeChipIndex by remember { mutableIntStateOf(0) }

    val previewHeaderHeightDp = (studio.headerHeightDp * 0.62f).coerceIn(170f, 385f).dp
    val posterCorner = studio.headerCornerRadiusDp.dp
    val cardCorner = studio.cardCornerRadiusDp.dp
    val alignHorizontal = when (studio.headerContentAlignment) {
        StudioAlignment.START -> Alignment.Start
        StudioAlignment.CENTER -> Alignment.CenterHorizontally
        StudioAlignment.END -> Alignment.End
    }
    val textAlign = when (studio.headerContentAlignment) {
        StudioAlignment.START -> TextAlign.Start
        StudioAlignment.CENTER -> TextAlign.Center
        StudioAlignment.END -> TextAlign.End
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .kestrelCrystalGlass(cornerRadius = 22.dp, elevated = true)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Preview Header Caption + Enable Switch
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = colors.accent, modifier = Modifier.size(15.dp))
                Text(
                    text = "LIVE APP PREVIEW",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp,
                    color = colors.accent
                )
            }
            Text(
                text = "H ${studio.headerHeightDp}dp • R ${studio.headerCornerRadiusDp}dp",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textSecondary
            )
        }

        // Fake Mobile Screen Stage
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0A0D12))
                .border(1.dp, colors.borderStrong.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
        ) {
            // --- LIVE FAKE HEADER ---
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(previewHeaderHeightDp)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                colors.accent.copy(alpha = (0.34f * studio.headerGlowIntensity).coerceIn(0.08f, 0.45f)),
                                Color(0xFF101822).copy(alpha = studio.headerBackdropDimAlpha),
                                Color(0xFF0A0D12).copy(alpha = studio.headerGradientStrength)
                            )
                        )
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // 1. Live Top Bar
                    if (studio.showTopBar && studio.topBarStyle != StudioTopBarStyle.HIDDEN) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    when (studio.topBarStyle) {
                                        StudioTopBarStyle.FLOATING_GLASS -> Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.White.copy(alpha = 0.08f))
                                            .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                                            .padding(horizontal = 8.dp, vertical = 5.dp)
                                        StudioTopBarStyle.COMPACT_PILL -> Modifier
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.45f))
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                        else -> Modifier
                                    }
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(colors.accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(13.dp))
                                }
                                if (studio.showBrandTitle) {
                                    Text(
                                        text = studio.customBrandTitle.ifBlank { "Kestrel" },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (studio.showSearchButton) PreviewTopBarIcon(Icons.Outlined.Search)
                                if (studio.showNotificationButton) PreviewTopBarIcon(Icons.Outlined.Notifications, showDot = true, dotColor = colors.accent)
                                if (studio.showProviderButton) PreviewTopBarIcon(Icons.Outlined.Videocam)
                            }
                        }
                    }

                    // 2. Category Chips (All / Movies / Series)
                    if (studio.showCategoryChips) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("All", "Movies", "Series").forEachIndexed { idx, label ->
                                val active = idx == activeChipIndex
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) Color.White else Color.White.copy(alpha = 0.12f))
                                        .clickable { activeChipIndex = idx }
                                        .padding(horizontal = 9.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (active) Color.Black else Color.White
                                    )
                                }
                            }
                        }
                    }

                    // 3. Live Poster Stage (All 6 Header Styles + Interactive Corner Drag Handle!)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val centerTilt = studio.headerPosterTiltDeg
                        val leftTilt = if (studio.headerAlternatingTilt) -centerTilt - 6f else centerTilt * 0.4f
                        val rightTilt = if (studio.headerAlternatingTilt) centerTilt + 6f else -centerTilt * 0.4f
                        val sideScale = studio.headerSidePosterScale

                        when (studio.headerStyle) {
                            StudioHeaderStyle.SPOTLIGHT_3D, StudioHeaderStyle.TILTED_FAN, StudioHeaderStyle.STACKED_DECK -> {
                                val xSpread = if (studio.headerStyle == StudioHeaderStyle.STACKED_DECK) 34.dp else 72.dp
                                // Left Peeking Poster
                                FakeMoviePosterTile(
                                    title = "DUNE III",
                                    topColor = Color(0xFF4B3D2A),
                                    bottomColor = Color(0xFF1F1912),
                                    cornerDp = studio.headerCornerRadiusDp,
                                    accentGlow = false,
                                    modifier = Modifier
                                        .offset(x = -xSpread, y = 4.dp)
                                        .fillMaxHeight(0.84f * sideScale)
                                        .aspectRatio(0.68f)
                                        .graphicsLayer {
                                            rotationZ = if (studio.headerStyle == StudioHeaderStyle.TILTED_FAN) leftTilt.coerceIn(-24f, 24f) else leftTilt * 0.35f
                                            alpha = 0.72f
                                        }
                                )
                                // Right Peeking Poster
                                FakeMoviePosterTile(
                                    title = "FRIEREN",
                                    topColor = Color(0xFF284359),
                                    bottomColor = Color(0xFF111C28),
                                    cornerDp = studio.headerCornerRadiusDp,
                                    accentGlow = false,
                                    modifier = Modifier
                                        .offset(x = xSpread, y = 4.dp)
                                        .fillMaxHeight(0.84f * sideScale)
                                        .aspectRatio(0.68f)
                                        .graphicsLayer {
                                            rotationZ = if (studio.headerStyle == StudioHeaderStyle.TILTED_FAN) rightTilt.coerceIn(-24f, 24f) else rightTilt * 0.35f
                                            alpha = 0.72f
                                        }
                                )
                                // Center Hero Spotlight Poster + LIVE CORNER RADIUS DRAG HANDLE
                                Box(
                                    modifier = Modifier
                                        .zIndex(2f)
                                        .fillMaxHeight(0.94f)
                                        .fillMaxWidth(studio.headerPosterWidthFraction.coerceIn(0.36f, 0.78f))
                                        .graphicsLayer {
                                            rotationZ = centerTilt.coerceIn(-24f, 24f)
                                        }
                                ) {
                                    FakeMoviePosterTile(
                                        title = "DOOMSDAY",
                                        topColor = Color(0xFF15382B),
                                        bottomColor = Color(0xFF0A1618),
                                        cornerDp = studio.headerCornerRadiusDp,
                                        accentGlow = studio.headerGlowIntensity > 0.25f,
                                        glowAlpha = studio.headerGlowIntensity,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    // Direct Corner-Radius Finger Drag Handle!
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(colors.accent)
                                            .border(1.5.dp, Color.White, CircleShape)
                                            .pointerInput(Unit) {
                                                detectDragGestures(
                                                    onDragStart = { dragCornerAccum = 0f },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        dragCornerAccum += (-dragAmount.x + dragAmount.y) * 0.22f
                                                        if (kotlin.math.abs(dragCornerAccum) >= 1f) {
                                                            val step = dragCornerAccum.roundToInt()
                                                            dragCornerAccum -= step
                                                            onResizeCornerDp(currentStudio.headerCornerRadiusDp + step)
                                                        }
                                                    }
                                                )
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.RoundedCorner,
                                            contentDescription = "Drag corner radius",
                                            tint = colors.onAccent,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }

                            StudioHeaderStyle.CINEMATIC_BANNER, StudioHeaderStyle.MINIMAL_COMPACT -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(posterCorner))
                                        .background(
                                            Brush.linearGradient(
                                                listOf(Color(0xFF1D3B32), Color(0xFF0E1B24), Color(0xFF0B0E14))
                                            )
                                        )
                                        .border(
                                            1.dp,
                                            colors.accent.copy(alpha = studio.headerGlowIntensity.coerceIn(0.15f, 0.8f)),
                                            RoundedCornerShape(posterCorner)
                                        )
                                        .padding(10.dp),
                                    contentAlignment = Alignment.TopEnd
                                ) {
                                    // Corner drag handle
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(colors.accent)
                                            .border(1.5.dp, Color.White, CircleShape)
                                            .pointerInput(Unit) {
                                                detectDragGestures(
                                                    onDragStart = { dragCornerAccum = 0f },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        dragCornerAccum += (-dragAmount.x + dragAmount.y) * 0.22f
                                                        if (kotlin.math.abs(dragCornerAccum) >= 1f) {
                                                            val step = dragCornerAccum.roundToInt()
                                                            dragCornerAccum -= step
                                                            onResizeCornerDp(currentStudio.headerCornerRadiusDp + step)
                                                        }
                                                    }
                                                )
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Outlined.RoundedCorner, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(12.dp))
                                    }
                                }
                            }

                            StudioHeaderStyle.SPLIT_SHOWCASE -> {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FakeMoviePosterTile(
                                        title = "DOOMSDAY",
                                        topColor = Color(0xFF15382B),
                                        bottomColor = Color(0xFF0A1618),
                                        cornerDp = studio.headerCornerRadiusDp,
                                        accentGlow = true,
                                        glowAlpha = studio.headerGlowIntensity,
                                        modifier = Modifier
                                            .fillMaxHeight(0.92f)
                                            .aspectRatio(0.68f)
                                            .graphicsLayer { rotationZ = centerTilt.coerceIn(-18f, 18f) }
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (studio.showSpotlightBadge) {
                                            Text(studio.spotlightBadgeLabel, fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = colors.accent)
                                        }
                                        Text("Avengers: Doomsday", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 2)
                                        Text("Movie • 2026 • ★ 8.9", fontSize = 9.5.sp, color = Color.White.copy(alpha = 0.72f))
                                    }
                                }
                            }
                        }
                    }

                    // 4. Live Header Info Block (Title, Metadata, CTA, Dots)
                    if (studio.headerStyle != StudioHeaderStyle.SPLIT_SHOWCASE) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (studio.headerContentPlacement == StudioContentPlacement.FLOATING_GLASS_CARD) {
                                        Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.White.copy(alpha = 0.10f))
                                            .border(0.8.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    } else {
                                        Modifier
                                    }
                                ),
                            horizontalAlignment = alignHorizontal,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            if (studio.showSpotlightBadge) {
                                Text(
                                    text = studio.spotlightBadgeLabel.ifBlank { "SPOTLIGHT" },
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp,
                                    color = colors.accent
                                )
                            }
                            if (studio.showHeroTitle) {
                                val rawTitle = "Avengers: Doomsday"
                                Text(
                                    text = if (studio.heroTitleUppercase) rawTitle.uppercase(Locale.US) else rawTitle,
                                    fontSize = (14f * studio.heroTitleScale).coerceIn(11f, 20f).sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    textAlign = textAlign,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (studio.showHeroMetadata) {
                                Text(
                                    text = "Movie • 2026 • ★ 8.9",
                                    fontSize = 9.5.sp,
                                    color = Color.White.copy(alpha = 0.72f),
                                    textAlign = textAlign
                                )
                            }
                            if (studio.showHeroOverview) {
                                Text(
                                    text = "Earth's mightiest heroes collide across shattered realms.",
                                    fontSize = 9.sp,
                                    color = Color.White.copy(alpha = 0.62f),
                                    textAlign = textAlign,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (studio.showPrimaryCtaButton || studio.showWatchlistButton) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(top = 2.dp)
                                ) {
                                    if (studio.showPrimaryCtaButton) {
                                        val ctaShape = when (studio.ctaButtonStyle) {
                                            StudioCtaStyle.SHARP_CINEMA -> RoundedCornerShape(6.dp)
                                            else -> CircleShape
                                        }
                                        Row(
                                            modifier = Modifier
                                                .clip(ctaShape)
                                                .then(
                                                    when (studio.ctaButtonStyle) {
                                                        StudioCtaStyle.SOLID_PILL, StudioCtaStyle.SHARP_CINEMA -> Modifier.background(colors.accent)
                                                        StudioCtaStyle.CRYSTAL_GLASS -> Modifier
                                                            .background(Color.White.copy(alpha = 0.18f))
                                                            .border(1.dp, Color.White.copy(alpha = 0.32f), ctaShape)
                                                        StudioCtaStyle.OUTLINED_PILL -> Modifier
                                                            .border(1.2.dp, colors.accent, ctaShape)
                                                    }
                                                )
                                                .padding(horizontal = 12.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Info,
                                                contentDescription = null,
                                                tint = if (studio.ctaButtonStyle == StudioCtaStyle.SOLID_PILL || studio.ctaButtonStyle == StudioCtaStyle.SHARP_CINEMA) colors.onAccent else Color.White,
                                                modifier = Modifier.size(11.dp)
                                            )
                                            Text(
                                                text = studio.primaryCtaLabel.ifBlank { "View details" },
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (studio.ctaButtonStyle == StudioCtaStyle.SOLID_PILL || studio.ctaButtonStyle == StudioCtaStyle.SHARP_CINEMA) colors.onAccent else Color.White
                                            )
                                        }
                                    }
                                    if (studio.showWatchlistButton) {
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.14f))
                                                .border(0.8.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Outlined.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                                        }
                                    }
                                }
                            }
                            if (studio.showPaginationDots) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(top = 2.dp)
                                ) {
                                    Box(modifier = Modifier.width(14.dp).height(3.5.dp).clip(CircleShape).background(colors.accent))
                                    repeat(4) {
                                        Box(modifier = Modifier.size(3.5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.30f)))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // --- INTERACTIVE FINGER-DRAG RESIZE BAR (Pull Down = Taller, Pull Up = Shorter!) ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.accent.copy(alpha = 0.18f))
                    .border(0.8.dp, colors.accent.copy(alpha = 0.45f))
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {
                                dragAccumY = 0f
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragAccumY += dragAmount.y * 0.9f
                                if (kotlin.math.abs(dragAccumY) >= 2f) {
                                    val deltaDp = dragAccumY.roundToInt()
                                    dragAccumY -= deltaDp
                                    onResizeHeightDp(currentStudio.headerHeightDp + deltaDp)
                                }
                            }
                        )
                    }
                    .padding(vertical = 5.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.DragHandle, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "Drag Up / Down to Resize Header (${studio.headerHeightDp}dp)  •  Drag Corner Handle (${studio.headerCornerRadiusDp}dp)",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // --- LIVE MINI POSTER ROW & DOCK PREVIEW ---
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy((studio.rowItemSpacingDp * 0.65f).coerceIn(4f, 14f).dp)
                ) {
                    val sampleCards = listOf(
                        Triple("Spider-Man", "8.6", Color(0xFF4F1818)),
                        Triple("Critical Role", "8.9", Color(0xFF3E2C1F)),
                        Triple("The Odyssey", "8.4", Color(0xFF1A3548))
                    )
                    sampleCards.forEachIndexed { idx, (name, rating, bgTint) ->
                        val cardRot = if (studio.cardAlternatingTilt) {
                            if (idx % 2 == 0) studio.cardTiltDeg else -studio.cardTiltDeg
                        } else {
                            studio.cardTiltDeg
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer { rotationZ = cardRot },
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(studio.posterAspectMode.ratio.coerceIn(0.6f, 1.6f))
                                    .clip(RoundedCornerShape(cardCorner))
                                    .background(Brush.verticalGradient(listOf(bgTint, Color(0xFF11141B))))
                                    .then(
                                        if (studio.cardGlowBorder) {
                                            Modifier.border(studio.cardBorderWidthDp.dp, colors.accent.copy(alpha = 0.8f), RoundedCornerShape(cardCorner))
                                        } else {
                                            Modifier.border(0.7.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(cardCorner))
                                        }
                                    )
                                    .padding(5.dp)
                            ) {
                                if (studio.showCardRatingBadge && studio.badgePosition != StudioBadgePosition.HIDDEN) {
                                    val badgeAlign = when (studio.badgePosition) {
                                        StudioBadgePosition.TOP_LEFT -> Alignment.TopStart
                                        StudioBadgePosition.TOP_RIGHT -> Alignment.TopEnd
                                        StudioBadgePosition.BOTTOM_LEFT -> Alignment.BottomStart
                                        StudioBadgePosition.HIDDEN -> Alignment.TopStart
                                    }
                                    Row(
                                        modifier = Modifier
                                            .align(badgeAlign)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.Black.copy(alpha = 0.62f))
                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Icon(Icons.Filled.Star, contentDescription = null, tint = colors.accent, modifier = Modifier.size(8.dp))
                                        Text(rating, fontSize = 8.sp, color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            if (studio.showCardTitleBelow) {
                                Text(
                                    text = if (studio.showCardYearBadge) "$name • 2026" else name,
                                    fontSize = 8.5.sp,
                                    color = Color.White.copy(alpha = 0.82f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Mini Live Navigation Dock Preview
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth(if (studio.dockCompactMode) 0.72f else 0.92f)
                            .height((studio.dockHeightDp * 0.56f).coerceIn(30f, 44f).dp)
                            .clip(RoundedCornerShape((studio.dockCornerRadiusDp * 0.7f).dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(0.8.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape((studio.dockCornerRadiusDp * 0.7f).dp))
                            .padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Home, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                        Icon(Icons.Outlined.Movie, contentDescription = null, tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(15.dp))
                        Icon(Icons.Outlined.Tv, contentDescription = null, tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(15.dp))
                        Icon(Icons.Outlined.VideoLibrary, contentDescription = null, tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(15.dp))
                        Icon(Icons.Outlined.Settings, contentDescription = null, tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewTopBarIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    showDot: Boolean = false,
    dotColor: Color = Color.Yellow
) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .border(0.6.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(7.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
        if (showDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(2.dp)
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
    }
}

@Composable
private fun FakeMoviePosterTile(
    title: String,
    topColor: Color,
    bottomColor: Color,
    cornerDp: Int,
    accentGlow: Boolean,
    glowAlpha: Float = 0.5f,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val shape = RoundedCornerShape(cornerDp.coerceIn(0, 36).dp)
    Box(
        modifier = modifier
            .shadow(if (accentGlow) 12.dp else 4.dp, shape)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
            .border(
                width = if (accentGlow) 1.4.dp else 0.8.dp,
                color = if (accentGlow) colors.accent.copy(alpha = glowAlpha.coerceIn(0.25f, 0.9f)) else Color.White.copy(alpha = 0.18f),
                shape = shape
            )
            .padding(8.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Text(
            text = title,
            fontSize = 10.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp,
            color = Color.White.copy(alpha = 0.88f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StudioGlassCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .kestrelCrystalGlass(cornerRadius = 20.dp)
            .padding(15.dp)
    ) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
        Text(subtitle, fontSize = 11.5.sp, color = colors.textSecondary)
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun StudioSliderControl(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    val colors = KestrelTheme.colors
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = colors.textPrimary)
            Text(valueLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.accent)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.surfaceHigh
            )
        )
    }
}

@Composable
private fun StudioToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
            Text(subtitle, fontSize = 11.sp, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.surfaceHigh
            )
        )
    }
}

@Composable
private fun <T> StudioChoiceChips(
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (isSelected) colors.accent else colors.surfaceHigh)
                    .border(
                        1.dp,
                        if (isSelected) colors.accent else colors.borderSubtle,
                        RoundedCornerShape(11.dp)
                    )
                    .clickable { onSelect(option) }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    text = labelOf(option),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSelected) colors.onAccent else colors.textPrimary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}
