// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RoundedCorner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VideoLibrary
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
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.outlined.DesignServices
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
    var isCanvasGestureActive by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            userScrollEnabled = !isCanvasGestureActive,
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
                    onUpdateStudio = { transform ->
                        draft = transform(draft).copy(enabled = true)
                    },
                    onCanvasGestureActiveChanged = { active ->
                        isCanvasGestureActive = active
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
                            title = "Header Size, Corners & Poster Tilt",
                            subtitle = "Fine-tune or drag directly on the live header above"
                        ) {
                            StudioSliderControl(
                                label = "Header Height (Up / Down)",
                                valueLabel = "${draft.headerHeightDp}dp",
                                value = draft.headerHeightDp.toFloat(),
                                range = 180f..780f,
                                onChange = { draft = draft.copy(enabled = true, headerHeightDp = it.roundToInt()) }
                            )
                            StudioSliderControl(
                                label = "Left Side Crop / Margin",
                                valueLabel = "${draft.headerCropLeftDp}dp",
                                value = draft.headerCropLeftDp.toFloat(),
                                range = 0f..110f,
                                onChange = { draft = draft.copy(enabled = true, headerCropLeftDp = it.roundToInt()) }
                            )
                            StudioSliderControl(
                                label = "Right Side Crop / Margin",
                                valueLabel = "${draft.headerCropRightDp}dp",
                                value = draft.headerCropRightDp.toFloat(),
                                range = 0f..110f,
                                onChange = { draft = draft.copy(enabled = true, headerCropRightDp = it.roundToInt()) }
                            )
                            StudioSliderControl(
                                label = "Poster Corner Radius",
                                valueLabel = "${draft.headerCornerRadiusDp}dp",
                                value = draft.headerCornerRadiusDp.toFloat(),
                                range = 0f..44f,
                                onChange = { draft = draft.copy(enabled = true, headerCornerRadiusDp = it.roundToInt()) }
                            )
                            StudioSliderControl(
                                label = "Hero Poster Width",
                                valueLabel = "${(draft.headerPosterWidthFraction * 100).roundToInt()}%",
                                value = draft.headerPosterWidthFraction,
                                range = 0.24f..1.0f,
                                onChange = { draft = draft.copy(enabled = true, headerPosterWidthFraction = it) }
                            )
                            StudioSliderControl(
                                label = "Hero Poster Height",
                                valueLabel = "${(draft.headerPosterHeightFraction * 100).roundToInt()}%",
                                value = draft.headerPosterHeightFraction,
                                range = 0.25f..1.0f,
                                onChange = { draft = draft.copy(enabled = true, headerPosterHeightFraction = it) }
                            )
                            StudioSliderControl(
                                label = "Play / Action Button Size",
                                valueLabel = "${(draft.ctaScale * 100).roundToInt()}%",
                                value = draft.ctaScale,
                                range = 0.65f..1.55f,
                                onChange = { draft = draft.copy(enabled = true, ctaScale = it) }
                            )
                            StudioSliderControl(
                                label = "Synopsis Width",
                                valueLabel = "${(draft.synopsisWidthFraction * 100).roundToInt()}%",
                                value = draft.synopsisWidthFraction,
                                range = 0.35f..1.0f,
                                onChange = { draft = draft.copy(enabled = true, synopsisWidthFraction = it) }
                            )
                            StudioSliderControl(
                                label = "Hero Poster Tilt",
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
                            StudioToggleRow("Show Top Bar", "Brand title, Search & Provider selection bar", draft.showTopBar) {
                                draft = draft.copy(enabled = true, showTopBar = it)
                            }
                            StudioToggleRow("Show Brand Title", "Editable app title on the left of top bar", draft.showBrandTitle) {
                                draft = draft.copy(enabled = true, showBrandTitle = it)
                            }
                            StudioToggleRow("Show Search Button", "Quick search icon in header bar", draft.showSearchButton) {
                                draft = draft.copy(enabled = true, showSearchButton = it)
                            }
                            StudioToggleRow("Show Provider Selection Bar", "Quick provider picker bar beside Search", draft.showProviderButton) {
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
                            title = "Poster Sculptor & Angled Tilt Mode",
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
                                label = "Poster Tilt Angle",
                                valueLabel = "${String.format(Locale.US, "%.1f", draft.cardTiltDeg)}°",
                                value = draft.cardTiltDeg,
                                range = -16f..16f,
                                onChange = { draft = draft.copy(enabled = true, cardTiltDeg = it) }
                            )
                            StudioToggleRow(
                                title = "Alternating Poster Tilt",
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
private enum class StudioEditableTextTarget(
    val displayName: String,
    val placeholder: String,
    val supportsTextEdit: Boolean = true
) {
    BRAND("Brand Title", "Enter brand name...", true),
    POSTER("Hero Poster", "", false),
    EYEBROW("Spotlight & Title", "Enter spotlight label...", true),
    SYNOPSIS("Synopsis", "", false),
    CTA("Play / Action Button", "Enter button label...", true)
}

private fun Modifier.studioDirectDrag(
    key: Any = Unit,
    onGestureActive: (Boolean) -> Unit,
    onTap: (() -> Unit)? = null,
    onDragStart: (() -> Unit)? = null,
    onDrag: (dx: Float, dy: Float) -> Unit
): Modifier = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        onGestureActive(true)
        onDragStart?.invoke()
        var movedDistance = 0f
        var pointerId = down.id
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == pointerId }
                    ?: event.changes.firstOrNull()
                    ?: break
                pointerId = change.id
                if (!change.pressed) {
                    change.consume()
                    break
                }
                val delta = change.positionChange()
                if (delta != Offset.Zero) {
                    movedDistance += delta.getDistance()
                    change.consume()
                    onDrag(delta.x, delta.y)
                }
            }
            if (movedDistance < 14f && onTap != null) {
                onTap()
            }
        } finally {
            onGestureActive(false)
        }
    }
}

@Composable
private fun LiveInteractiveHomeHeaderPreview(
    studio: AppUiStudioSettings,
    onUpdateStudio: ((AppUiStudioSettings) -> AppUiStudioSettings) -> Unit,
    onCanvasGestureActiveChanged: (Boolean) -> Unit
) {
    val colors = KestrelTheme.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current.density.coerceAtLeast(1f)
    val keyboardController = LocalSoftwareKeyboardController.current

    val currentStudio by rememberUpdatedState(studio)
    val currentUpdate by rememberUpdatedState(onUpdateStudio)
    val currentGestureLock by rememberUpdatedState(onCanvasGestureActiveChanged)

    var selectedTarget by remember { mutableStateOf<StudioEditableTextTarget?>(null) }
    var isResizingHeight by remember { mutableStateOf(false) }
    var isCroppingHorizontal by remember { mutableStateOf(false) }
    var isResizingCorner by remember { mutableStateOf(false) }
    var isResizingPoster by remember { mutableStateOf(false) }
    val inlineFocusRequester = remember { FocusRequester() }

    LaunchedEffect(selectedTarget) {
        if (selectedTarget?.supportsTextEdit == true) {
            runCatching {
                inlineFocusRequester.requestFocus()
            }
        } else {
            keyboardController?.hide()
        }
    }

    val previewHeaderHeightDp = ((studio.headerHeightDp - 180f) / 600f * 290f + 190f)
        .coerceIn(190f, 480f).dp
    val posterCorner = studio.headerCornerRadiusDp.coerceIn(0, 44).dp
    val previewCropLeftDp = (studio.headerCropLeftDp.coerceIn(0, 110) * 0.65f).dp
    val previewCropRightDp = (studio.headerCropRightDp.coerceIn(0, 110) * 0.65f).dp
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

    var dragHeightAccum by remember { mutableFloatStateOf(0f) }
    var dragCropLeftAccum by remember { mutableFloatStateOf(0f) }
    var dragCropRightAccum by remember { mutableFloatStateOf(0f) }
    var dragCornerAccum by remember { mutableFloatStateOf(0f) }
    var dragPosterXAccum by remember { mutableFloatStateOf(0f) }
    var dragPosterYAccum by remember { mutableFloatStateOf(0f) }
    var dragBrandXAccum by remember { mutableFloatStateOf(0f) }
    var dragBrandYAccum by remember { mutableFloatStateOf(0f) }
    var dragTitleXAccum by remember { mutableFloatStateOf(0f) }
    var dragTitleYAccum by remember { mutableFloatStateOf(0f) }
    var dragSynopsisXAccum by remember { mutableFloatStateOf(0f) }
    var dragSynopsisYAccum by remember { mutableFloatStateOf(0f) }
    var dragCtaXAccum by remember { mutableFloatStateOf(0f) }
    var dragCtaYAccum by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .kestrelCrystalGlass(cornerRadius = 22.dp, elevated = true)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.DesignServices, contentDescription = null, tint = colors.accent, modifier = Modifier.size(15.dp))
                Text(
                    text = "FREEHAND HEADER CANVAS",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                    color = colors.accent
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "H ${studio.headerHeightDp} • L${studio.headerCropLeftDp}/R${studio.headerCropRightDp}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textSecondary,
                    maxLines = 1
                )
                Text(
                    text = "Reset Pos",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.accent.copy(alpha = 0.14f))
                        .clickable {
                            onUpdateStudio { cur ->
                                cur.copy(
                                    brandOffsetX = 0,
                                    brandOffsetY = 0,
                                    titleBlockOffsetX = 0,
                                    titleBlockOffsetY = 0,
                                    synopsisOffsetX = 0,
                                    synopsisOffsetY = 0,
                                    ctaOffsetX = 0,
                                    ctaOffsetY = 0,
                                    headerPosterOffsetX = 0,
                                    headerPosterOffsetY = 0,
                                    headerCropLeftDp = 0,
                                    headerCropRightDp = 0,
                                    ctaScale = 1.0f
                                )
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }

        Text(
            text = "Drag any item freely with zero walls • Drag left/right edges to crop sides • Drag bottom bar up/down to resize",
            fontSize = 10.sp,
            color = colors.textSecondary,
            lineHeight = 13.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0A0D12))
                .border(
                    width = if (isResizingHeight || isCroppingHorizontal || isResizingCorner || isResizingPoster) 1.5.dp else 1.dp,
                    color = if (isResizingHeight || isCroppingHorizontal || isResizingCorner || isResizingPoster) colors.accent else colors.borderStrong.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(18.dp)
                )
        ) {
            // --- LIVE FAKE HEADER WITH LEFT & RIGHT SIDE-TO-SIDE CROP HANDLES ---
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(previewHeaderHeightDp)
                    .background(Color(0xFF06080C))
            ) {
                // Croppable Header Inner Frame (shrinks/expands from left & right edges!)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = previewCropLeftDp, end = previewCropRightDp)
                        .clip(
                            if (studio.headerCropLeftDp > 0 || studio.headerCropRightDp > 0) {
                                RoundedCornerShape(posterCorner.coerceAtLeast(10.dp))
                            } else {
                                RoundedCornerShape(0.dp)
                            }
                        )
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    colors.accent.copy(alpha = (0.28f * studio.headerGlowIntensity).coerceIn(0.06f, 0.38f)),
                                    Color(0xFF101822).copy(alpha = studio.headerBackdropDimAlpha),
                                    Color(0xFF0A0D12).copy(alpha = studio.headerGradientStrength)
                                )
                            )
                        )
                        .border(
                            width = if (isCroppingHorizontal) 1.4.dp else 0.dp,
                            color = if (isCroppingHorizontal) colors.accent else Color.Transparent,
                            shape = RoundedCornerShape(if (studio.headerCropLeftDp > 0 || studio.headerCropRightDp > 0) posterCorner.coerceAtLeast(10.dp) else 0.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // 1. Clean Live Top Bar: Editable Brand Title + Search + Provider Selector Bar ONLY
                        if (studio.showTopBar && studio.topBarStyle != StudioTopBarStyle.HIDDEN) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .zIndex(5f)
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
                                if (studio.showBrandTitle) {
                                    val brandSelected = selectedTarget == StudioEditableTextTarget.BRAND
                                    Row(
                                        modifier = Modifier
                                            .offset(x = studio.brandOffsetX.dp, y = studio.brandOffsetY.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (brandSelected) colors.accent.copy(alpha = 0.20f) else Color.Transparent)
                                            .border(
                                                width = if (brandSelected) 1.dp else 0.5.dp,
                                                color = if (brandSelected) colors.accent else Color.White.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .studioDirectDrag(
                                                key = "brand_drag",
                                                onGestureActive = { active -> currentGestureLock(active) },
                                                onDragStart = {
                                                    dragBrandXAccum = 0f
                                                    dragBrandYAccum = 0f
                                                },
                                                onTap = {
                                                    selectedTarget = StudioEditableTextTarget.BRAND
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                },
                                                onDrag = { dx, dy ->
                                                    dragBrandXAccum += dx / density
                                                    dragBrandYAccum += dy / density
                                                    val stepX = dragBrandXAccum.roundToInt()
                                                    val stepY = dragBrandYAccum.roundToInt()
                                                    if (stepX != 0 || stepY != 0) {
                                                        dragBrandXAccum -= stepX
                                                        dragBrandYAccum -= stepY
                                                        currentUpdate { cur ->
                                                            cur.copy(
                                                                brandOffsetX = (cur.brandOffsetX + stepX).coerceIn(-260, 260),
                                                                brandOffsetY = (cur.brandOffsetY + stepY).coerceIn(-160, 360)
                                                            )
                                                        }
                                                    }
                                                }
                                            )
                                            .padding(horizontal = 6.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = studio.customBrandTitle.ifBlank { "Kestrel" },
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White,
                                            maxLines = 1
                                        )
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = "Tap to edit title",
                                            tint = colors.accent.copy(alpha = 0.85f),
                                            modifier = Modifier.size(10.dp)
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.width(4.dp))
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (studio.showSearchButton) {
                                        PreviewTopBarIcon(Icons.Outlined.Search)
                                    }
                                    if (studio.showProviderButton) {
                                        Row(
                                            modifier = Modifier
                                                .height(24.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .background(Color.White.copy(alpha = 0.12f))
                                                .border(0.6.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(7.dp))
                                                .padding(horizontal = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.VideoLibrary,
                                                contentDescription = "Providers",
                                                tint = Color.White,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = "Providers",
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White,
                                                maxLines = 1
                                            )
                                            Icon(
                                                imageVector = Icons.Outlined.KeyboardArrowDown,
                                                contentDescription = null,
                                                tint = Color.White.copy(alpha = 0.75f),
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 2. Live Poster Stage (Freehand 2D Move + Corner Resize + Corner Radius)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val posterSelected = selectedTarget == StudioEditableTextTarget.POSTER
                            val posterHeightFrac = studio.headerPosterHeightFraction.coerceIn(0.25f, 1.0f)
                            val posterWidthFrac = studio.headerPosterWidthFraction.coerceIn(0.24f, 1.0f)
                            val centerTilt = when {
                                studio.headerStyle == StudioHeaderStyle.TILTED_FAN && studio.headerPosterTiltDeg == 0f -> -2.5f
                                else -> studio.headerPosterTiltDeg
                            }
                            val leftTilt = if (studio.headerStyle == StudioHeaderStyle.TILTED_FAN) {
                                -(kotlin.math.abs(centerTilt).coerceAtLeast(8f) + 5f)
                            } else if (studio.headerAlternatingTilt) {
                                -centerTilt - 6f
                            } else {
                                centerTilt
                            }
                            val rightTilt = if (studio.headerStyle == StudioHeaderStyle.TILTED_FAN) {
                                (kotlin.math.abs(centerTilt).coerceAtLeast(8f) + 5f)
                            } else if (studio.headerAlternatingTilt) {
                                -centerTilt + 6f
                            } else {
                                centerTilt
                            }

                            when (studio.headerStyle) {
                                StudioHeaderStyle.SPOTLIGHT_3D, StudioHeaderStyle.TILTED_FAN, StudioHeaderStyle.STACKED_DECK -> {
                                    val sideScale = studio.headerSidePosterScale.coerceIn(0.65f, 0.96f)
                                    val spreadFactor = if (studio.headerStyle == StudioHeaderStyle.STACKED_DECK) 0.16f else 0.34f
                                    FakeMoviePosterTile(
                                        title = "DUNE",
                                        topColor = Color(0xFF3E3528),
                                        bottomColor = Color(0xFF1A1610),
                                        cornerDp = studio.headerCornerRadiusDp,
                                        accentGlow = false,
                                        modifier = Modifier
                                            .offset(x = studio.headerPosterOffsetX.dp, y = studio.headerPosterOffsetY.dp)
                                            .fillMaxHeight(posterHeightFrac * sideScale)
                                            .fillMaxWidth((posterWidthFrac * 0.72f).coerceIn(0.20f, 0.85f))
                                            .graphicsLayer {
                                                translationX = -size.width * spreadFactor
                                                rotationZ = leftTilt.coerceIn(-24f, 24f)
                                                alpha = if (studio.headerStyle == StudioHeaderStyle.STACKED_DECK) 0.62f else 0.78f
                                            }
                                    )
                                    FakeMoviePosterTile(
                                        title = "LANDERS",
                                        topColor = Color(0xFF1F3647),
                                        bottomColor = Color(0xFF0E1B26),
                                        cornerDp = studio.headerCornerRadiusDp,
                                        accentGlow = false,
                                        modifier = Modifier
                                            .offset(x = studio.headerPosterOffsetX.dp, y = studio.headerPosterOffsetY.dp)
                                            .fillMaxHeight(posterHeightFrac * sideScale)
                                            .fillMaxWidth((posterWidthFrac * 0.72f).coerceIn(0.20f, 0.85f))
                                            .graphicsLayer {
                                                translationX = size.width * spreadFactor
                                                rotationZ = rightTilt.coerceIn(-24f, 24f)
                                                alpha = if (studio.headerStyle == StudioHeaderStyle.STACKED_DECK) 0.62f else 0.78f
                                            }
                                    )
                                    Box(
                                        modifier = Modifier
                                            .zIndex(2f)
                                            .offset(x = studio.headerPosterOffsetX.dp, y = studio.headerPosterOffsetY.dp)
                                            .fillMaxHeight(posterHeightFrac)
                                            .fillMaxWidth(posterWidthFrac)
                                            .graphicsLayer {
                                                rotationZ = centerTilt.coerceIn(-24f, 24f)
                                            }
                                            .studioDirectDrag(
                                                key = "poster_free_move",
                                                onGestureActive = { active -> currentGestureLock(active) },
                                                onDragStart = {
                                                    dragPosterXAccum = 0f
                                                    dragPosterYAccum = 0f
                                                },
                                                onTap = {
                                                    selectedTarget = StudioEditableTextTarget.POSTER
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                },
                                                onDrag = { dx, dy ->
                                                    dragPosterXAccum += dx / density
                                                    dragPosterYAccum += dy / density
                                                    val stepX = dragPosterXAccum.roundToInt()
                                                    val stepY = dragPosterYAccum.roundToInt()
                                                    if (stepX != 0 || stepY != 0) {
                                                        dragPosterXAccum -= stepX
                                                        dragPosterYAccum -= stepY
                                                        currentUpdate { cur ->
                                                            cur.copy(
                                                                headerPosterOffsetX = (cur.headerPosterOffsetX + stepX).coerceIn(-260, 260),
                                                                headerPosterOffsetY = (cur.headerPosterOffsetY + stepY).coerceIn(-260, 260)
                                                            )
                                                        }
                                                    }
                                                }
                                            )
                                    ) {
                                        FakeMoviePosterTile(
                                            title = "DOOMSDAY",
                                            topColor = Color(0xFF15382B),
                                            bottomColor = Color(0xFF0A1618),
                                            cornerDp = studio.headerCornerRadiusDp,
                                            accentGlow = studio.headerGlowIntensity > 0.25f || posterSelected,
                                            glowAlpha = if (posterSelected) 0.9f else studio.headerGlowIntensity,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        // Top-Right Handle: Corner Radius Drag
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(34.dp)
                                                .studioDirectDrag(
                                                    key = "corner_handle_3d",
                                                    onGestureActive = { active ->
                                                        isResizingCorner = active
                                                        currentGestureLock(active)
                                                    },
                                                    onDragStart = {
                                                        dragCornerAccum = 0f
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    },
                                                    onDrag = { dx, dy ->
                                                        dragCornerAccum += ((-dx + dy) / density) * 0.55f
                                                        if (kotlin.math.abs(dragCornerAccum) >= 1f) {
                                                            val step = dragCornerAccum.roundToInt()
                                                            dragCornerAccum -= step
                                                            currentUpdate { cur ->
                                                                cur.copy(
                                                                    headerCornerRadiusDp = (cur.headerCornerRadiusDp + step).coerceIn(0, 44)
                                                                )
                                                            }
                                                        }
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(colors.accent)
                                                    .border(1.4.dp, Color.White, CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.RoundedCorner,
                                                    contentDescription = "Drag corner radius",
                                                    tint = colors.onAccent,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                        // Bottom-Right Handle: Freehand 2D Poster Width + Height Resize!
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .size(34.dp)
                                                .studioDirectDrag(
                                                    key = "poster_size_handle_3d",
                                                    onGestureActive = { active ->
                                                        isResizingPoster = active
                                                        currentGestureLock(active)
                                                    },
                                                    onDragStart = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    },
                                                    onDrag = { dx, dy ->
                                                        val dw = (dx / density) * 0.0045f
                                                        val dh = (dy / density) * 0.0055f
                                                        currentUpdate { cur ->
                                                            cur.copy(
                                                                headerPosterWidthFraction = (cur.headerPosterWidthFraction + dw).coerceIn(0.24f, 1.0f),
                                                                headerPosterHeightFraction = (cur.headerPosterHeightFraction + dh).coerceIn(0.25f, 1.0f)
                                                            )
                                                        }
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFF0EA5E9))
                                                    .border(1.4.dp, Color.White, CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.OpenWith,
                                                    contentDescription = "Resize poster width & height",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                StudioHeaderStyle.CINEMATIC_BANNER, StudioHeaderStyle.MINIMAL_COMPACT -> {
                                    Box(
                                        modifier = Modifier
                                            .offset(x = studio.headerPosterOffsetX.dp, y = studio.headerPosterOffsetY.dp)
                                            .fillMaxWidth(posterWidthFrac.coerceIn(0.45f, 1.0f))
                                            .fillMaxHeight(posterHeightFrac)
                                            .clip(RoundedCornerShape(posterCorner))
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(Color(0xFF1D3B32), Color(0xFF0E1B24), Color(0xFF0B0E14))
                                                )
                                            )
                                            .border(
                                                if (posterSelected) 1.5.dp else 1.dp,
                                                colors.accent.copy(alpha = if (posterSelected) 0.95f else studio.headerGlowIntensity.coerceIn(0.15f, 0.8f)),
                                                RoundedCornerShape(posterCorner)
                                            )
                                            .studioDirectDrag(
                                                key = "banner_free_move",
                                                onGestureActive = { active -> currentGestureLock(active) },
                                                onDragStart = {
                                                    dragPosterXAccum = 0f
                                                    dragPosterYAccum = 0f
                                                },
                                                onTap = { selectedTarget = StudioEditableTextTarget.POSTER },
                                                onDrag = { dx, dy ->
                                                    dragPosterXAccum += dx / density
                                                    dragPosterYAccum += dy / density
                                                    val stepX = dragPosterXAccum.roundToInt()
                                                    val stepY = dragPosterYAccum.roundToInt()
                                                    if (stepX != 0 || stepY != 0) {
                                                        dragPosterXAccum -= stepX
                                                        dragPosterYAccum -= stepY
                                                        currentUpdate { cur ->
                                                            cur.copy(
                                                                headerPosterOffsetX = (cur.headerPosterOffsetX + stepX).coerceIn(-260, 260),
                                                                headerPosterOffsetY = (cur.headerPosterOffsetY + stepY).coerceIn(-260, 260)
                                                            )
                                                        }
                                                    }
                                                }
                                            )
                                            .padding(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .size(34.dp)
                                                .studioDirectDrag(
                                                    key = "corner_handle_banner",
                                                    onGestureActive = { active ->
                                                        isResizingCorner = active
                                                        currentGestureLock(active)
                                                    },
                                                    onDragStart = {
                                                        dragCornerAccum = 0f
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    },
                                                    onDrag = { dx, dy ->
                                                        dragCornerAccum += ((-dx + dy) / density) * 0.55f
                                                        if (kotlin.math.abs(dragCornerAccum) >= 1f) {
                                                            val step = dragCornerAccum.roundToInt()
                                                            dragCornerAccum -= step
                                                            currentUpdate { cur ->
                                                                cur.copy(
                                                                    headerCornerRadiusDp = (cur.headerCornerRadiusDp + step).coerceIn(0, 44)
                                                                )
                                                            }
                                                        }
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(colors.accent)
                                                    .border(1.4.dp, Color.White, CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.RoundedCorner,
                                                    contentDescription = "Drag corner radius",
                                                    tint = colors.onAccent,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .size(34.dp)
                                                .studioDirectDrag(
                                                    key = "poster_size_handle_banner",
                                                    onGestureActive = { active ->
                                                        isResizingPoster = active
                                                        currentGestureLock(active)
                                                    },
                                                    onDrag = { dx, dy ->
                                                        val dw = (dx / density) * 0.0045f
                                                        val dh = (dy / density) * 0.0055f
                                                        currentUpdate { cur ->
                                                            cur.copy(
                                                                headerPosterWidthFraction = (cur.headerPosterWidthFraction + dw).coerceIn(0.45f, 1.0f),
                                                                headerPosterHeightFraction = (cur.headerPosterHeightFraction + dh).coerceIn(0.25f, 1.0f)
                                                            )
                                                        }
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFF0EA5E9))
                                                    .border(1.4.dp, Color.White, CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.OpenWith,
                                                    contentDescription = "Resize banner",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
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
                                                .offset(x = studio.headerPosterOffsetX.dp, y = studio.headerPosterOffsetY.dp)
                                                .fillMaxHeight(posterHeightFrac)
                                                .fillMaxWidth(0.38f)
                                                .graphicsLayer { rotationZ = centerTilt.coerceIn(-16f, 16f) }
                                        )
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .offset(x = studio.titleBlockOffsetX.dp, y = studio.titleBlockOffsetY.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (studio.showSpotlightBadge) {
                                                Text(
                                                    text = studio.spotlightBadgeLabel.ifBlank { "SPOTLIGHT" },
                                                    fontSize = 8.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    letterSpacing = 1.sp,
                                                    color = colors.accent,
                                                    modifier = Modifier.clickable {
                                                        selectedTarget = StudioEditableTextTarget.EYEBROW
                                                    }
                                                )
                                            }
                                            if (studio.showHeroTitle) {
                                                Text(
                                                    text = if (studio.heroTitleUppercase) "AVENGERS: DOOMSDAY" else "Avengers: Doomsday",
                                                    fontSize = (13f * studio.heroTitleScale).sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = Color.White,
                                                    maxLines = 2
                                                )
                                            }
                                            if (studio.showHeroMetadata) {
                                                Text("Movie • 2026 • ★ 8.9", fontSize = 9.5.sp, color = Color.White.copy(alpha = 0.72f))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 3. Unrestricted Movable Title Block + Independent Synopsis + Play/CTA Block
                        if (studio.headerStyle != StudioHeaderStyle.SPLIT_SHOWCASE) {
                            val titleSelected = selectedTarget == StudioEditableTextTarget.EYEBROW
                            val synopsisSelected = selectedTarget == StudioEditableTextTarget.SYNOPSIS
                            val ctaSelected = selectedTarget == StudioEditableTextTarget.CTA

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .zIndex(4f),
                                horizontalAlignment = alignHorizontal,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                // Title & Spotlight Block (Zero Wall Clamps!)
                                Column(
                                    modifier = Modifier
                                        .offset(x = studio.titleBlockOffsetX.dp, y = studio.titleBlockOffsetY.dp)
                                        .then(
                                            if (studio.headerContentPlacement == StudioContentPlacement.FLOATING_GLASS_CARD) {
                                                Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(Color.Black.copy(alpha = 0.45f))
                                                    .border(
                                                        width = if (titleSelected) 1.2.dp else 0.8.dp,
                                                        color = if (titleSelected) colors.accent else Color.White.copy(alpha = 0.16f),
                                                        shape = RoundedCornerShape(14.dp)
                                                    )
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            } else {
                                                Modifier
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (titleSelected) colors.accent.copy(alpha = 0.16f) else Color.Transparent)
                                                    .border(
                                                        width = if (titleSelected) 1.2.dp else 0.5.dp,
                                                        color = if (titleSelected) colors.accent else Color.White.copy(alpha = 0.10f),
                                                        shape = RoundedCornerShape(10.dp)
                                                    )
                                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                                            }
                                        )
                                        .studioDirectDrag(
                                            key = "title_block_drag",
                                            onGestureActive = { active -> currentGestureLock(active) },
                                            onDragStart = {
                                                dragTitleXAccum = 0f
                                                dragTitleYAccum = 0f
                                            },
                                            onTap = {
                                                selectedTarget = StudioEditableTextTarget.EYEBROW
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            },
                                            onDrag = { dx, dy ->
                                                dragTitleXAccum += dx / density
                                                dragTitleYAccum += dy / density
                                                val stepX = dragTitleXAccum.roundToInt()
                                                val stepY = dragTitleYAccum.roundToInt()
                                                if (stepX != 0 || stepY != 0) {
                                                    dragTitleXAccum -= stepX
                                                    dragTitleYAccum -= stepY
                                                    currentUpdate { cur ->
                                                        cur.copy(
                                                            titleBlockOffsetX = (cur.titleBlockOffsetX + stepX).coerceIn(-300, 300),
                                                            titleBlockOffsetY = (cur.titleBlockOffsetY + stepY).coerceIn(-420, 420)
                                                        )
                                                    }
                                                }
                                            }
                                        ),
                                    horizontalAlignment = alignHorizontal,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (studio.showSpotlightBadge) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = studio.spotlightBadgeLabel.ifBlank { "SPOTLIGHT" },
                                                fontSize = 8.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 1.2.sp,
                                                color = colors.accent
                                            )
                                            Icon(
                                                imageVector = Icons.Outlined.OpenWith,
                                                contentDescription = "Drag or tap text",
                                                tint = colors.accent.copy(alpha = 0.7f),
                                                modifier = Modifier.size(9.dp)
                                            )
                                        }
                                    }
                                    if (studio.showHeroTitle) {
                                        val rawTitle = "Avengers: Doomsday"
                                        Text(
                                            text = if (studio.heroTitleUppercase) rawTitle.uppercase(Locale.US) else rawTitle,
                                            fontSize = (14f * studio.heroTitleScale).coerceIn(11f, 22f).sp,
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
                                }

                                // Independent Freehand Synopsis Block (Drag anywhere in header!)
                                if (studio.showHeroOverview) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(studio.synopsisWidthFraction.coerceIn(0.35f, 1.0f))
                                            .offset(x = studio.synopsisOffsetX.dp, y = studio.synopsisOffsetY.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (synopsisSelected) colors.accent.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.22f))
                                            .border(
                                                width = if (synopsisSelected) 1.2.dp else 0.5.dp,
                                                color = if (synopsisSelected) colors.accent else Color.White.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .studioDirectDrag(
                                                key = "synopsis_drag",
                                                onGestureActive = { active -> currentGestureLock(active) },
                                                onDragStart = {
                                                    dragSynopsisXAccum = 0f
                                                    dragSynopsisYAccum = 0f
                                                },
                                                onTap = {
                                                    selectedTarget = StudioEditableTextTarget.SYNOPSIS
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                },
                                                onDrag = { dx, dy ->
                                                    dragSynopsisXAccum += dx / density
                                                    dragSynopsisYAccum += dy / density
                                                    val stepX = dragSynopsisXAccum.roundToInt()
                                                    val stepY = dragSynopsisYAccum.roundToInt()
                                                    if (stepX != 0 || stepY != 0) {
                                                        dragSynopsisXAccum -= stepX
                                                        dragSynopsisYAccum -= stepY
                                                        currentUpdate { cur ->
                                                            cur.copy(
                                                                synopsisOffsetX = (cur.synopsisOffsetX + stepX).coerceIn(-300, 300),
                                                                synopsisOffsetY = (cur.synopsisOffsetY + stepY).coerceIn(-420, 420)
                                                            )
                                                        }
                                                    }
                                                }
                                            )
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "Earth's mightiest heroes collide across shattered realms.",
                                            fontSize = 9.sp,
                                            color = Color.White.copy(alpha = 0.78f),
                                            textAlign = textAlign,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }

                                // Unrestricted Play / CTA Button (Freehand Drag + Scale!)
                                if (studio.showPrimaryCtaButton || studio.showWatchlistButton) {
                                    val previewCtaScale = studio.ctaScale.coerceIn(0.65f, 1.55f)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .offset(x = studio.ctaOffsetX.dp, y = studio.ctaOffsetY.dp)
                                            .graphicsLayer {
                                                scaleX = previewCtaScale
                                                scaleY = previewCtaScale
                                            }
                                            .padding(top = 1.dp)
                                            .studioDirectDrag(
                                                key = "cta_drag",
                                                onGestureActive = { active -> currentGestureLock(active) },
                                                onDragStart = {
                                                    dragCtaXAccum = 0f
                                                    dragCtaYAccum = 0f
                                                },
                                                onTap = {
                                                    selectedTarget = StudioEditableTextTarget.CTA
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                },
                                                onDrag = { dx, dy ->
                                                    dragCtaXAccum += dx / density
                                                    dragCtaYAccum += dy / density
                                                    val stepX = dragCtaXAccum.roundToInt()
                                                    val stepY = dragCtaYAccum.roundToInt()
                                                    if (stepX != 0 || stepY != 0) {
                                                        dragCtaXAccum -= stepX
                                                        dragCtaYAccum -= stepY
                                                        currentUpdate { cur ->
                                                            cur.copy(
                                                                ctaOffsetX = (cur.ctaOffsetX + stepX).coerceIn(-300, 300),
                                                                ctaOffsetY = (cur.ctaOffsetY + stepY).coerceIn(-420, 420)
                                                            )
                                                        }
                                                    }
                                                }
                                            )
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
                                                    .then(
                                                        if (ctaSelected) Modifier.border(1.5.dp, Color.White, ctaShape)
                                                        else Modifier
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

                // LEFT EDGE CROP / RESIZE HANDLE (Drag Right = Crop Left Edge, Drag Left = Expand)
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = (previewCropLeftDp - 4.dp).coerceAtLeast(0.dp))
                        .width(24.dp)
                        .height(74.dp)
                        .zIndex(10f)
                        .studioDirectDrag(
                            key = "header_left_crop_handle",
                            onGestureActive = { active ->
                                isCroppingHorizontal = active
                                currentGestureLock(active)
                            },
                            onDragStart = {
                                dragCropLeftAccum = 0f
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            onDrag = { dx, _ ->
                                dragCropLeftAccum += (dx / density) * 1.4f
                                if (kotlin.math.abs(dragCropLeftAccum) >= 1f) {
                                    val delta = dragCropLeftAccum.roundToInt()
                                    dragCropLeftAccum -= delta
                                    currentUpdate { cur ->
                                        cur.copy(headerCropLeftDp = (cur.headerCropLeftDp + delta).coerceIn(0, 110))
                                    }
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(6.dp)
                            .height(44.dp)
                            .clip(CircleShape)
                            .background(colors.accent)
                            .border(1.dp, Color.White.copy(alpha = 0.9f), CircleShape)
                    )
                }

                // RIGHT EDGE CROP / RESIZE HANDLE (Drag Left = Crop Right Edge, Drag Right = Expand)
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = (previewCropRightDp - 4.dp).coerceAtLeast(0.dp))
                        .width(24.dp)
                        .height(74.dp)
                        .zIndex(10f)
                        .studioDirectDrag(
                            key = "header_right_crop_handle",
                            onGestureActive = { active ->
                                isCroppingHorizontal = active
                                currentGestureLock(active)
                            },
                            onDragStart = {
                                dragCropRightAccum = 0f
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            onDrag = { dx, _ ->
                                dragCropRightAccum += (-dx / density) * 1.4f
                                if (kotlin.math.abs(dragCropRightAccum) >= 1f) {
                                    val delta = dragCropRightAccum.roundToInt()
                                    dragCropRightAccum -= delta
                                    currentUpdate { cur ->
                                        cur.copy(headerCropRightDp = (cur.headerCropRightDp + delta).coerceIn(0, 110))
                                    }
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(6.dp)
                            .height(44.dp)
                            .clip(CircleShape)
                            .background(colors.accent)
                            .border(1.dp, Color.White.copy(alpha = 0.9f), CircleShape)
                    )
                }
            }

            // --- LARGE 44DP FINGER-DRAG HEIGHT RESIZE BAR (Pull Down = Expand, Pull Up = Shrink: 180dp..780dp) ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(
                        if (isResizingHeight) colors.accent.copy(alpha = 0.32f)
                        else colors.accent.copy(alpha = 0.16f)
                    )
                    .border(
                        width = if (isResizingHeight) 1.2.dp else 0.8.dp,
                        color = colors.accent.copy(alpha = if (isResizingHeight) 0.90f else 0.45f)
                    )
                    .studioDirectDrag(
                        key = "header_height_resize_bar",
                        onGestureActive = { active ->
                            isResizingHeight = active
                            currentGestureLock(active)
                        },
                        onDragStart = {
                            dragHeightAccum = 0f
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        onDrag = { _, dy ->
                            dragHeightAccum += (dy / density) * 1.85f
                            if (kotlin.math.abs(dragHeightAccum) >= 1f) {
                                val deltaDp = dragHeightAccum.roundToInt()
                                dragHeightAccum -= deltaDp
                                currentUpdate { cur ->
                                    cur.copy(headerHeightDp = (cur.headerHeightDp + deltaDp).coerceIn(180, 780))
                                }
                            }
                        }
                    )
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.DragHandle, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isResizingHeight) {
                        "Resizing Header: ${studio.headerHeightDp}dp"
                    } else {
                        "Drag Up / Down to Resize Header (${studio.headerHeightDp}dp)"
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // --- CONTEXTUAL INLINE EDITOR BAR (Text + Size/Width + Reset Position) ---
            val activeTarget = selectedTarget
            if (activeTarget != null) {
                val currentOffsetLabel = when (activeTarget) {
                    StudioEditableTextTarget.BRAND -> "X ${studio.brandOffsetX}, Y ${studio.brandOffsetY}"
                    StudioEditableTextTarget.POSTER -> "X ${studio.headerPosterOffsetX}, Y ${studio.headerPosterOffsetY} • ${(studio.headerPosterWidthFraction * 100).roundToInt()}×${(studio.headerPosterHeightFraction * 100).roundToInt()}%"
                    StudioEditableTextTarget.EYEBROW -> "X ${studio.titleBlockOffsetX}, Y ${studio.titleBlockOffsetY}"
                    StudioEditableTextTarget.SYNOPSIS -> "X ${studio.synopsisOffsetX}, Y ${studio.synopsisOffsetY} • W ${(studio.synopsisWidthFraction * 100).roundToInt()}%"
                    StudioEditableTextTarget.CTA -> "X ${studio.ctaOffsetX}, Y ${studio.ctaOffsetY} • ${(studio.ctaScale * 100).roundToInt()}%"
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceLow)
                        .border(0.8.dp, colors.accent.copy(alpha = 0.50f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${activeTarget.displayName} ($currentOffsetLabel)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Reset",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textSecondary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.surfaceHigh)
                                    .clickable {
                                        onUpdateStudio { cur ->
                                            when (activeTarget) {
                                                StudioEditableTextTarget.BRAND -> cur.copy(brandOffsetX = 0, brandOffsetY = 0)
                                                StudioEditableTextTarget.POSTER -> cur.copy(
                                                    headerPosterOffsetX = 0,
                                                    headerPosterOffsetY = 0,
                                                    headerPosterWidthFraction = 0.56f,
                                                    headerPosterHeightFraction = 0.88f
                                                )
                                                StudioEditableTextTarget.EYEBROW -> cur.copy(titleBlockOffsetX = 0, titleBlockOffsetY = 0)
                                                StudioEditableTextTarget.SYNOPSIS -> cur.copy(synopsisOffsetX = 0, synopsisOffsetY = 0, synopsisWidthFraction = 0.90f)
                                                StudioEditableTextTarget.CTA -> cur.copy(ctaOffsetX = 0, ctaOffsetY = 0, ctaScale = 1.0f)
                                            }
                                        }
                                    }
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                            Text(
                                text = "Done",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onAccent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.accent)
                                    .clickable {
                                        keyboardController?.hide()
                                        selectedTarget = null
                                    }
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    if (activeTarget.supportsTextEdit) {
                        val currentTextValue = when (activeTarget) {
                            StudioEditableTextTarget.BRAND -> studio.customBrandTitle
                            StudioEditableTextTarget.EYEBROW -> studio.spotlightBadgeLabel
                            StudioEditableTextTarget.CTA -> studio.primaryCtaLabel
                            else -> ""
                        }
                        OutlinedTextField(
                            value = currentTextValue,
                            onValueChange = { typed ->
                                onUpdateStudio { cur ->
                                    when (activeTarget) {
                                        StudioEditableTextTarget.BRAND -> cur.copy(customBrandTitle = typed)
                                        StudioEditableTextTarget.EYEBROW -> cur.copy(spotlightBadgeLabel = typed)
                                        StudioEditableTextTarget.CTA -> cur.copy(primaryCtaLabel = typed)
                                        else -> cur
                                    }
                                }
                            },
                            singleLine = true,
                            placeholder = { Text(activeTarget.placeholder, color = colors.textMuted, fontSize = 12.sp) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(inlineFocusRequester),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.accent,
                                unfocusedBorderColor = colors.borderSubtle,
                                focusedTextColor = colors.textPrimary,
                                unfocusedTextColor = colors.textPrimary,
                                cursorColor = colors.accent
                            )
                        )
                    }

                    when (activeTarget) {
                        StudioEditableTextTarget.CTA -> {
                            StudioSliderControl(
                                label = "Button Size",
                                valueLabel = "${(studio.ctaScale * 100).roundToInt()}%",
                                value = studio.ctaScale,
                                range = 0.65f..1.55f,
                                onChange = { scale -> onUpdateStudio { it.copy(ctaScale = scale) } }
                            )
                        }
                        StudioEditableTextTarget.SYNOPSIS -> {
                            StudioSliderControl(
                                label = "Synopsis Box Width",
                                valueLabel = "${(studio.synopsisWidthFraction * 100).roundToInt()}%",
                                value = studio.synopsisWidthFraction,
                                range = 0.35f..1.0f,
                                onChange = { w -> onUpdateStudio { it.copy(synopsisWidthFraction = w) } }
                            )
                        }
                        StudioEditableTextTarget.POSTER -> {
                            StudioSliderControl(
                                label = "Poster Width",
                                valueLabel = "${(studio.headerPosterWidthFraction * 100).roundToInt()}%",
                                value = studio.headerPosterWidthFraction,
                                range = 0.24f..1.0f,
                                onChange = { w -> onUpdateStudio { it.copy(headerPosterWidthFraction = w) } }
                            )
                            StudioSliderControl(
                                label = "Poster Height",
                                valueLabel = "${(studio.headerPosterHeightFraction * 100).roundToInt()}%",
                                value = studio.headerPosterHeightFraction,
                                range = 0.25f..1.0f,
                                onChange = { h -> onUpdateStudio { it.copy(headerPosterHeightFraction = h) } }
                            )
                        }
                        else -> Unit
                    }
                }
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
                        val cardTilt = if (studio.cardAlternatingTilt) {
                            val mag = kotlin.math.abs(studio.cardTiltDeg).coerceAtLeast(3.5f)
                            if (idx % 2 == 0) -mag else mag
                        } else {
                            studio.cardTiltDeg
                        }
                        val cardCorner = studio.cardCornerRadiusDp.coerceIn(0, 32).dp
                        val cardHeight = when (studio.posterAspectMode) {
                            StudioPosterAspect.PORTRAIT_2_3 -> 104.dp
                            StudioPosterAspect.TALL_9_16 -> 118.dp
                            StudioPosterAspect.SQUARE_1_1 -> 84.dp
                            StudioPosterAspect.WIDE_16_9 -> 66.dp
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer { rotationZ = cardTilt.coerceIn(-16f, 16f) },
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(cardHeight)
                                    .clip(RoundedCornerShape(cardCorner))
                                    .background(
                                        Brush.verticalGradient(listOf(bgTint, Color(0xFF0E1117)))
                                    )
                                    .border(
                                        width = if (studio.cardGlowBorder) studio.cardBorderWidthDp.dp else 0.7.dp,
                                        color = if (studio.cardGlowBorder) colors.accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(cardCorner)
                                    )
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
                                            .padding(5.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.65f))
                                            .padding(horizontal = 5.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Icon(Icons.Filled.Star, contentDescription = null, tint = colors.accent, modifier = Modifier.size(8.dp))
                                        Text(rating, fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    }
                                }
                            }
                            if (studio.showCardTitleBelow) {
                                Text(
                                    text = if (studio.showCardYearBadge) "$name • 2026" else name,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White.copy(alpha = 0.86f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Mini Liquid Glass Bottom Dock Preview
                val dockCorner = studio.dockCornerRadiusDp.coerceIn(12, 36).dp
                val miniDockHeight = ((studio.dockHeightDp - 48f) / 30f * 16f + 30f).coerceIn(28f, 46f).dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth(if (studio.dockCompactMode) 0.78f else 0.94f)
                        .height(miniDockHeight)
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(dockCorner))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(dockCorner))
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dockIcons = listOf(
                        Icons.Outlined.Home,
                        Icons.Outlined.LiveTv,
                        Icons.Outlined.MenuBook,
                        Icons.Outlined.VideoLibrary,
                        Icons.Outlined.Settings
                    )
                    dockIcons.forEachIndexed { idx, icon ->
                        Box(
                            modifier = Modifier
                                .size(if (idx == 0) 26.dp else 22.dp)
                                .clip(CircleShape)
                                .background(if (idx == 0) colors.accent.copy(alpha = 0.26f) else Color.Transparent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (idx == 0) colors.accent else Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewTopBarIcon(
    icon: ImageVector
) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .border(0.6.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(7.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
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
