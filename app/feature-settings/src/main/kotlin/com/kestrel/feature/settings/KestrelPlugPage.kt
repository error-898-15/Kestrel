// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DashboardCustomize
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dock
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RoundedCorner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.KestrelLiquidGlassTokens
import com.kestrel.core.designsystem.KestrelPlugAmbientBackground
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.iosLiquidGlass
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.liquidGlassTokensFor
import com.kestrel.domain.model.KestrelPlugCatalog
import com.kestrel.domain.model.KestrelPlugCategory
import com.kestrel.domain.model.KestrelPlugPack
import com.kestrel.domain.model.KestrelPlugState
import com.kestrel.domain.model.LiquidGlassColorPack
import java.util.Locale
import kotlin.math.roundToInt

private enum class PlugSortMode(val label: String) {
    INSTALLED("Installed"),
    AZ("A - Z"),
    TYPE("Type")
}

@Composable
internal fun KestrelPlugPage(
    plugState: KestrelPlugState,
    downloadingPackIds: Set<String>,
    onBack: () -> Unit,
    onOpenStreamSources: () -> Unit,
    onRefreshCatalog: () -> Unit,
    onDownloadPack: (String) -> Unit,
    onApplyPack: (String) -> Unit,
    onDisableGlass: () -> Unit,
    onUninstallPack: (String) -> Unit,
    onFrostIntensityChange: (Float) -> Unit,
    onResetAllPacks: () -> Unit
) {
    val navClearance = kestrelNavClearance()
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(PlugSortMode.INSTALLED) }
    var selectedCategory by remember { mutableStateOf<KestrelPlugCategory?>(null) }
    var refreshSpinCount by remember { mutableIntStateOf(0) }

    val refreshRotation by animateFloatAsState(
        targetValue = refreshSpinCount * 360f,
        animationSpec = tween(durationMillis = 520, easing = LinearEasing),
        label = "plugRefreshRotation"
    )

    // Always render the Kestrel Plug store itself in signature iOS Liquid Glass
    // using the active pack (or crisp White Liquid Glass preview if none applied yet).
    val previewGlass = remember(plugState) {
        if (plugState.enabled && plugState.activeColorPack != null) {
            liquidGlassTokensFor(plugState, isTv = false)
        } else {
            liquidGlassTokensFor(
                plugState.copy(
                    enabled = true,
                    activeGlassPackId = LiquidGlassColorPack.WHITE.packId
                ),
                isTv = false
            )
        }
    }

    val filteredPacks = remember(searchQuery, sortMode, selectedCategory, plugState) {
        val q = searchQuery.trim().lowercase(Locale.US)
        val base = KestrelPlugCatalog.allPacks.filter { pack ->
            val matchesCategory = selectedCategory == null || pack.category == selectedCategory
            val matchesQuery = q.isEmpty() ||
                pack.title.lowercase(Locale.US).contains(q) ||
                pack.description.lowercase(Locale.US).contains(q) ||
                pack.category.label.lowercase(Locale.US).contains(q)
            matchesCategory && matchesQuery
        }
        when (sortMode) {
            PlugSortMode.INSTALLED -> base.sortedWith(
                compareByDescending<KestrelPlugPack> { it.id in plugState.downloadedPackIds }
                    .thenBy { it.category.ordinal }
            )
            PlugSortMode.AZ -> base.sortedBy { it.title.lowercase(Locale.US) }
            PlugSortMode.TYPE -> base.sortedWith(
                compareBy<KestrelPlugPack> { it.category.ordinal }.thenBy { it.title }
            )
        }
    }

    val packRows = remember(filteredPacks) { filteredPacks.chunked(2) }

    KestrelPlugAmbientBackground(
        glowColor = previewGlass.ambientGlowColor
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 10.dp,
                bottom = navClearance + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Header: Circular Glass Back Button + Centered "Kestrel Plug" Title
            item(key = "plug_header") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .size(44.dp)
                            .clip(CircleShape)
                            .iosLiquidGlass(tokens = previewGlass, cornerRadius = 22.dp, elevated = true)
                            .clickable(onClick = onBack),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Text(
                        text = "Kestrel Plug",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }

            // Full-width "Refresh catalog" Glass Pill
            item(key = "plug_refresh") {
                PlugWideGlassButton(
                    tokens = previewGlass,
                    onClick = {
                        refreshSpinCount++
                        onRefreshCatalog()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .size(19.dp)
                            .graphicsLayer { rotationZ = refreshRotation }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Refresh catalog",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                }
            }

            // Full-width Frosted Search Pill
            item(key = "plug_search") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(CircleShape)
                        .iosLiquidGlass(tokens = previewGlass, cornerRadius = 25.dp)
                ) {
                    TextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxSize(),
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 15.sp, color = Color.White),
                        placeholder = {
                            Text(
                                text = "Search glass colors & packs",
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = 15.sp
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Clear",
                                        tint = Color.White.copy(alpha = 0.75f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = Color.White
                        )
                    )
                }
            }

            // Full-width "Install Stream source" Glass Pill
            item(key = "plug_stream_source") {
                PlugWideGlassButton(
                    tokens = previewGlass,
                    onClick = onOpenStreamSources
                ) {
                    Text(
                        text = "Install Stream source",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                }
            }

            // Active Liquid Glass Control Card (shown when a glass pack is applied)
            if (plugState.enabled && plugState.activeColorPack != null) {
                val activePack = plugState.activeColorPack!!
                item(key = "plug_active_bar") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .iosLiquidGlass(tokens = previewGlass, cornerRadius = 22.dp, elevated = true)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Active everywhere on Phone",
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.72f)
                                )
                                Text(
                                    text = activePack.displayName,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                    .clickable(onClick = onDisableGlass)
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "Disable",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Glass Frost Intensity",
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                            Text(
                                text = "${(plugState.frostIntensity * 100f).roundToInt()}%",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                        Slider(
                            value = plugState.frostIntensity,
                            onValueChange = onFrostIntensityChange,
                            valueRange = 0.45f..1.10f,
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color.White.copy(alpha = 0.85f),
                                inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                            )
                        )
                    }
                }
            }

            // Sort Filter Row 1: Installed | A - Z | Type
            item(key = "plug_sort_row") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PlugSortMode.entries.forEach { mode ->
                        PlugFilterPill(
                            label = mode.label,
                            selected = sortMode == mode,
                            tokens = previewGlass,
                            onClick = { sortMode = mode }
                        )
                    }
                }
            }

            // Category Filter Row 2: All | Liquid Glass | Look & rounding | Dock preset
            item(key = "plug_category_row") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PlugFilterPill(
                        label = "All",
                        selected = selectedCategory == null,
                        tokens = previewGlass,
                        onClick = { selectedCategory = null }
                    )
                    KestrelPlugCategory.entries.forEach { category ->
                        PlugFilterPill(
                            label = category.label,
                            selected = selectedCategory == category,
                            tokens = previewGlass,
                            onClick = { selectedCategory = category }
                        )
                    }
                }
            }

            // 2-Column Grid of Downloadable Liquid Glass Pack Cards
            items(
                count = packRows.size,
                key = { idx -> "plug_row_${packRows[idx].joinToString("_") { it.id }}" }
            ) { rowIdx ->
                val pair = packRows[rowIdx]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { pack ->
                        val isDownloaded = pack.id in plugState.downloadedPackIds
                        val isDownloading = pack.id in downloadingPackIds
                        val isActive = when (pack.category) {
                            KestrelPlugCategory.UI_PACK ->
                                plugState.activeUiPackId == pack.id
                            KestrelPlugCategory.LIQUID_GLASS ->
                                plugState.enabled && plugState.activeGlassPackId == pack.id
                            KestrelPlugCategory.LOOK_AND_ROUNDING ->
                                plugState.activeRoundingPackId == pack.id
                            KestrelPlugCategory.DOCK_PRESET ->
                                plugState.activeDockPresetId == pack.id
                        }
                        KestrelPlugPackCard(
                            pack = pack,
                            isDownloaded = isDownloaded,
                            isDownloading = isDownloading,
                            isActive = isActive,
                            tokens = previewGlass,
                            onDownload = { onDownloadPack(pack.id) },
                            onApply = { onApplyPack(pack.id) },
                            onUninstall = { onUninstallPack(pack.id) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            // Full-width "Reset all packs" Bottom Glass Button
            item(key = "plug_reset_all") {
                Spacer(modifier = Modifier.height(6.dp))
                PlugWideGlassButton(
                    tokens = previewGlass,
                    onClick = onResetAllPacks
                ) {
                    Text(
                        text = "Reset all packs",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun PlugWideGlassButton(
    tokens: KestrelLiquidGlassTokens,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .iosLiquidGlass(tokens = tokens, cornerRadius = 24.dp, elevated = true)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        content()
    }
}

@Composable
private fun PlugFilterPill(
    label: String,
    selected: Boolean,
    tokens: KestrelLiquidGlassTokens,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(38.dp)
            .clip(CircleShape)
            .iosLiquidGlass(
                tokens = tokens,
                cornerRadius = 19.dp,
                elevated = selected,
                accentOverride = if (selected) Color.White.copy(alpha = 0.90f) else null
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.78f),
            maxLines = 1
        )
    }
}

@Composable
private fun KestrelPlugPackCard(
    pack: KestrelPlugPack,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    isActive: Boolean,
    tokens: KestrelLiquidGlassTokens,
    onDownload: () -> Unit,
    onApply: () -> Unit,
    onUninstall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val swatch = Color(pack.swatchHex)
    val iconBg = Color(pack.iconContainerHex)
    val icon: ImageVector = when (pack.category) {
        KestrelPlugCategory.UI_PACK -> Icons.Outlined.DashboardCustomize
        KestrelPlugCategory.LIQUID_GLASS ->
            if (pack.colorPack == LiquidGlassColorPack.WHITE) Icons.Outlined.WaterDrop
            else Icons.Outlined.Palette
        KestrelPlugCategory.LOOK_AND_ROUNDING -> Icons.Outlined.RoundedCorner
        KestrelPlugCategory.DOCK_PRESET -> Icons.Outlined.Dock
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .iosLiquidGlass(
                tokens = tokens,
                cornerRadius = 24.dp,
                elevated = isActive,
                accentOverride = if (isActive) swatch else null
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Glowing Squircle Pack Icon (matches Shipplug card art)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                iconBg,
                                swatch.copy(alpha = 0.34f)
                            )
                        )
                    )
                    .border(
                        1.dp,
                        swatch.copy(alpha = 0.55f),
                        RoundedCornerShape(14.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (pack.colorPack == LiquidGlassColorPack.BLACK) Color(0xFFE4E4E7) else swatch,
                    modifier = Modifier.size(25.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pack.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 2,
                    lineHeight = 17.sp,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${pack.category.label} · ${pack.version}",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Text(
            text = pack.description,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = Color.White.copy(alpha = 0.80f),
            minLines = 2,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(CircleShape)
                    .iosLiquidGlass(
                        tokens = tokens,
                        cornerRadius = 19.dp,
                        elevated = isActive || isDownloaded,
                        accentOverride = if (isActive) swatch else null
                    )
                    .clickable(enabled = !isDownloading) {
                        if (!isDownloaded) onDownload() else onApply()
                    },
                contentAlignment = Alignment.Center
            ) {
                when {
                    isDownloading -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    }
                    isActive -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Applied",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                    isDownloaded -> {
                        Text(
                            text = "Apply",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                    else -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Install",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            if (isDownloaded && !isDownloading) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .iosLiquidGlass(tokens = tokens, cornerRadius = 19.dp)
                        .clickable(onClick = onUninstall),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Remove pack",
                        tint = Color.White.copy(alpha = 0.82f),
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}
