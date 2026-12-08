// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.LiquidGlassUiConfig
import com.kestrel.core.designsystem.LocalGlassBackdrop
import com.kestrel.core.designsystem.LocalLiquidGlassUi
import com.kestrel.core.designsystem.glassBackdropSource
import com.kestrel.core.designsystem.liquidGlassSurface
import com.kestrel.core.designsystem.rememberGlassBackdrop
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.UiLayoutMode
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun AppCustomizePage(
    settings: AppCustomizeSettings,
    onBack: () -> Unit,
    onSelectLayoutMode: (UiLayoutMode) -> Unit,
    onToggleTallHero: (Boolean) -> Unit,
    onToggleStreamingServices: (Boolean) -> Unit,
    onToggleVerticalEpisodes: (Boolean) -> Unit,
    onToggleProviderButton: (Boolean) -> Unit,
    onToggleDynamicBackground: (Boolean) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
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

    val presets = listOf(
        "Compact" to 420,
        "Standard" to 500,
        "Large (Default)" to 580,
        "Cinema" to 660
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "customize_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = inkPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Text(
                    text = "App Customize",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = inkPrimary
                )
            }
        }

        item(key = "customize_liquid_glass") {
            val glassOn = settings.liquidGlassUiEnabled
            var blurDraft by remember(settings.liquidGlassBlurPercent) {
                mutableFloatStateOf(settings.liquidGlassBlurPercent.coerceIn(0, 100).toFloat())
            }
            val currentBlurPct = blurDraft.roundToInt().coerceIn(0, 100)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .customizeGlassCard(cardSurface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Liquid Glass UI",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = inkPrimary
                        )
                        Text(
                            text = "Transforms Settings and the floating navigation bar into real frosted Liquid Glass with a 160Hz sliding black glass lens that shrinks on scroll down and expands on scroll up.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = inkSecondary
                        )
                    }
                    Switch(
                        checked = glassOn,
                        onCheckedChange = { viewModel.setLiquidGlassUiEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.accent
                        )
                    )
                }

                if (glassOn) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Background Blur Intensity",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = inkPrimary
                        )
                        Text(
                            text = "$currentBlurPct%",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                    }

                    // Explicit Decrease (-) and Increase (+) Blur Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val canDecrease = currentBlurPct > 0
                        val canIncrease = currentBlurPct < 100
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Color.White.copy(alpha = if (canDecrease) 0.14f else 0.06f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = Color.White.copy(alpha = if (canDecrease) 0.34f else 0.12f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable(enabled = canDecrease) {
                                    val next = (currentBlurPct - 10).coerceAtLeast(0)
                                    blurDraft = next.toFloat()
                                    viewModel.setLiquidGlassBlurPercent(next)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Remove,
                                contentDescription = "Decrease Blur",
                                tint = if (canDecrease) inkPrimary else inkSecondary.copy(alpha = 0.45f),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Decrease",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (canDecrease) inkPrimary else inkSecondary.copy(alpha = 0.45f)
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Color.White.copy(alpha = if (canIncrease) 0.14f else 0.06f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = Color.White.copy(alpha = if (canIncrease) 0.34f else 0.12f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable(enabled = canIncrease) {
                                    val next = (currentBlurPct + 10).coerceAtMost(100)
                                    blurDraft = next.toFloat()
                                    viewModel.setLiquidGlassBlurPercent(next)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "Increase Blur",
                                tint = if (canIncrease) inkPrimary else inkSecondary.copy(alpha = 0.45f),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Increase",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = if (canIncrease) inkPrimary else inkSecondary.copy(alpha = 0.45f)
                            )
                        }
                    }

                    Slider(
                        value = blurDraft,
                        onValueChange = { raw ->
                            blurDraft = raw
                            val rounded = raw.roundToInt().coerceIn(0, 100)
                            if (rounded != settings.liquidGlassBlurPercent) {
                                viewModel.setLiquidGlassBlurPercent(rounded)
                            }
                        },
                        onValueChangeFinished = {
                            viewModel.setLiquidGlassBlurPercent(blurDraft.roundToInt().coerceIn(0, 100))
                        },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = accentColor,
                            activeTrackColor = accentColor,
                            inactiveTrackColor = inputSurface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Clear glass (0%)",
                            style = MaterialTheme.typography.bodySmall,
                            color = inkSecondary
                        )
                        Text(
                            text = "Heavy frost blur (100%)",
                            style = MaterialTheme.typography.bodySmall,
                            color = inkSecondary
                        )
                    }
                    LiquidGlassBlurPreview(blurPercent = currentBlurPct)
                }
            }
        }

        item(key = "customize_ui_mode") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .customizeGlassCard(cardSurface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Interface Style",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = inkPrimary
                )
                Text(
                    text = "Choose how Home and Details screens look. Repo install, addons, and library remain unchanged.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = inkSecondary
                )

                val isSpotlight = settings.uiLayoutMode == UiLayoutMode.SPOTLIGHT_SIMPLE
                val isModern = settings.uiLayoutMode == UiLayoutMode.MODERN_HUB
                val isClassic = settings.uiLayoutMode == UiLayoutMode.CLASSIC_KESTREL

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSpotlight) accentBg else inputSurface)
                        .border(
                            width = if (isSpotlight) 1.5.dp else 1.dp,
                            color = if (isSpotlight) accentColor else dividerLine,
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable { onSelectLayoutMode(UiLayoutMode.SPOTLIGHT_SIMPLE) }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Spotlight Simple (160Hz)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = inkPrimary
                    )
                    Text(
                        text = "Clean header with side-scrollable All / Movies / Series bar, centered spotlight poster carousel, and zero clutter icons.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isSpotlight) accentColor else inkSecondary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isModern) accentBg else inputSurface)
                            .border(
                                width = if (isModern) 1.5.dp else 1.dp,
                                color = if (isModern) accentColor else dividerLine,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable { onSelectLayoutMode(UiLayoutMode.MODERN_HUB) }
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Modern Hub",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = inkPrimary
                        )
                        Text(
                            text = "Tall hero & glass UI",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isModern) accentColor else inkSecondary
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isClassic) accentBg else inputSurface)
                            .border(
                                width = if (isClassic) 1.5.dp else 1.dp,
                                color = if (isClassic) accentColor else dividerLine,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable { onSelectLayoutMode(UiLayoutMode.CLASSIC_KESTREL) }
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Classic Kizaku",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = inkPrimary
                        )
                        Text(
                            text = "Original Home & Details",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isClassic) accentColor else inkSecondary
                        )
                    }
                }
            }
        }

        item(key = "customize_header_size") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .customizeGlassCard(cardSurface)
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
                            text = "Poster Header Size",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = inkPrimary
                        )
                        Text(
                            text = "Increase or decrease hero backdrop height on Home & Details",
                            style = MaterialTheme.typography.bodySmall,
                            color = inkSecondary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(accentBg)
                            .border(1.dp, colors.accentBorder, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "${settings.heroHeightDp} dp",
                            color = accentColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(inputSurface)
                            .border(1.dp, dividerLine, CircleShape)
                            .clickable { viewModel.setHeroHeightDp(settings.heroHeightDp - 20) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("−", color = inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }

                    Slider(
                        value = settings.heroHeightDp.coerceIn(360, 720).toFloat(),
                        onValueChange = { viewModel.setHeroHeightDp((it / 10f).roundToInt() * 10) },
                        valueRange = 360f..720f,
                        steps = 17,
                        colors = SliderDefaults.colors(
                            thumbColor = accentColor,
                            activeTrackColor = accentColor,
                            inactiveTrackColor = inputSurface
                        ),
                        modifier = Modifier.weight(1f)
                    )

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(inputSurface)
                            .border(1.dp, dividerLine, CircleShape)
                            .clickable { viewModel.setHeroHeightDp(settings.heroHeightDp + 20) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("+", color = inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { (label, dpValue) ->
                        val selected = abs(settings.heroHeightDp - dpValue) <= 10
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) accentBg else inputSurface)
                                .border(
                                    1.dp,
                                    if (selected) accentColor else dividerLine,
                                    CircleShape
                                )
                                .clickable { viewModel.setHeroHeightDp(dpValue) }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (selected) inkPrimary else inkSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        item(key = "customize_tv_poster_size") {
            val currentTvScale = settings.tvPosterScale.coerceIn(0.75f, 1.45f)
            val tvScalePct = (currentTvScale * 100f).roundToInt()
            val tvPosterPresets = listOf(
                "Small (85%)" to 0.85f,
                "Default (100%)" to 1.0f,
                "Large (120%)" to 1.20f,
                "XL (135%)" to 1.35f
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .customizeGlassCard(cardSurface)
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
                            text = "TV Poster Card Size",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = inkPrimary
                        )
                        Text(
                            text = "Increase or decrease poster sizes on TV Home, Search, Library & Details",
                            style = MaterialTheme.typography.bodySmall,
                            color = inkSecondary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(accentBg)
                            .border(1.dp, colors.accentBorder, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "$tvScalePct%",
                            color = accentColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(inputSurface)
                            .border(1.dp, dividerLine, CircleShape)
                            .clickable { viewModel.setTvPosterScale(currentTvScale - 0.05f) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("−", color = inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = currentTvScale,
                        onValueChange = { viewModel.setTvPosterScale((it * 20f).roundToInt() / 20f) },
                        valueRange = 0.75f..1.45f,
                        steps = 13,
                        colors = SliderDefaults.colors(
                            thumbColor = accentColor,
                            activeTrackColor = accentColor,
                            inactiveTrackColor = inputSurface
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(inputSurface)
                            .border(1.dp, dividerLine, CircleShape)
                            .clickable { viewModel.setTvPosterScale(currentTvScale + 0.05f) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("+", color = inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tvPosterPresets.forEach { (label, scaleValue) ->
                        val selected = abs(currentTvScale - scaleValue) < 0.04f
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) accentBg else inputSurface)
                                .border(
                                    1.dp,
                                    if (selected) accentColor else dividerLine,
                                    CircleShape
                                )
                                .clickable { viewModel.setTvPosterScale(scaleValue) }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (selected) inkPrimary else inkSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
        item(key = "customize_toggles") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .customizeGlassCard(cardSurface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CustomizeToggleRow(
                    title = "Tall Poster Hero Header",
                    subtitle = "Large cinema backdrop height on Home & Details",
                    checked = settings.tallHeroHeader,
                    onCheckedChange = onToggleTallHero
                )
                HorizontalDivider(color = dividerLine)
                CustomizeToggleRow(
                    title = "Streaming Service Icons Bar",
                    subtitle = "Show Apple TV+, Netflix, Prime Video, Disney+, Max & Anime",
                    checked = settings.showStreamingServices,
                    onCheckedChange = onToggleStreamingServices
                )
                HorizontalDivider(color = dividerLine)
                CustomizeToggleRow(
                    title = "Vertical Episode List",
                    subtitle = "Show full-width episode rows in Details",
                    checked = settings.verticalEpisodeList,
                    onCheckedChange = onToggleVerticalEpisodes
                )
                HorizontalDivider(color = dividerLine)
                CustomizeToggleRow(
                    title = "Bottom Provider Selector Button",
                    subtitle = "Quick provider switcher above bottom navigation",
                    checked = settings.showProviderButton,
                    onCheckedChange = onToggleProviderButton
                )
                HorizontalDivider(color = dividerLine)
                CustomizeToggleRow(
                    title = "Dynamic Background",
                    subtitle = "Screen background follows the colors of the hero poster on Home & Details",
                    checked = settings.dynamicBackground,
                    onCheckedChange = onToggleDynamicBackground
                )
            }
        }
    }
}

@Composable
private fun CustomizeToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(text = subtitle, color = colors.textSecondary, fontSize = 12.sp)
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

@Composable
private fun Modifier.customizeGlassCard(fallbackSurface: Color): Modifier {
    val glassCfg = LocalLiquidGlassUi.current
    val glassBackdrop = LocalGlassBackdrop.current
    return if (glassCfg.enabled && glassBackdrop != null) {
        this
            .clip(RoundedCornerShape(22.dp))
            .liquidGlassSurface(
                cornerRadius = 22.dp,
                elevated = true,
                backdrop = glassBackdrop,
                config = glassCfg
            )
    } else {
        this
            .clip(RoundedCornerShape(22.dp))
            .background(fallbackSurface)
    }
}

/** Live preview of the glass blur intensity + Black Glass lens (updates live on Increase/Decrease/Slide). */
@Composable
private fun LiquidGlassBlurPreview(blurPercent: Int) {
    val backdrop = rememberGlassBackdrop(preBlurred = false)
    val glassConfig = remember(blurPercent) {
        LiquidGlassUiConfig(enabled = true, blurPercent = blurPercent)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(112.dp)
            .clip(RoundedCornerShape(20.dp))
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .glassBackdropSource(backdrop)
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF965A16), Color(0xFF1E5D4E), Color(0xFF43318B))
                    )
                )
                .drawBehind {
                    val r = 15.dp.toPx()
                    drawCircle(Color(0xFFFFD37A).copy(alpha = 0.92f), r, Offset(size.width * 0.16f, size.height * 0.30f))
                    drawCircle(Color(0xFF111318), r * 0.9f, Offset(size.width * 0.36f, size.height * 0.74f))
                    drawCircle(Color(0xFF7CF0D0).copy(alpha = 0.90f), r, Offset(size.width * 0.62f, size.height * 0.28f))
                    drawCircle(Color(0xFFF5A3FF).copy(alpha = 0.85f), r * 0.95f, Offset(size.width * 0.84f, size.height * 0.68f))
                }
        )
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(0.86f)
                .height(56.dp)
                .liquidGlassSurface(
                    cornerRadius = 28.dp,
                    elevated = true,
                    backdrop = backdrop,
                    config = glassConfig,
                    bar = true
                )
                .drawBehind {
                    // Mini glossy Black Liquid Glass orb preview on the left side
                    val orbD = size.height * 1.12f
                    val orbLeft = 6.dp.toPx()
                    val orbTop = (size.height - orbD) / 2f
                    val corner = CornerRadius(orbD / 2f, orbD / 2f)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF343944).copy(alpha = 0.86f),
                                Color(0xFF07080B).copy(alpha = 0.90f),
                                Color(0xFF1B1F29).copy(alpha = 0.84f)
                            ),
                            startY = orbTop,
                            endY = orbTop + orbD
                        ),
                        topLeft = Offset(orbLeft, orbTop),
                        size = Size(orbD, orbD),
                        cornerRadius = corner
                    )
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.92f),
                                Color.White.copy(alpha = 0.12f),
                                Color.White.copy(alpha = 0.65f)
                            ),
                            start = Offset(orbLeft, orbTop),
                            end = Offset(orbLeft + orbD, orbTop + orbD)
                        ),
                        topLeft = Offset(orbLeft, orbTop),
                        size = Size(orbD, orbD),
                        cornerRadius = corner,
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Liquid Glass • $blurPercent% Blur",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 34.dp)
            )
        }
    }
}
