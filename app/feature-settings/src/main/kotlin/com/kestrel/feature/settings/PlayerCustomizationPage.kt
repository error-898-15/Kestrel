// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.WbSunny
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelCrystalGlass
import com.kestrel.core.designsystem.parseAccentHex
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.icons.CustomVectorIconCanvas
import com.kestrel.core.icons.DefaultIconLibrary
import com.kestrel.domain.model.ControlsPosition
import com.kestrel.domain.model.PlayerCustomizationSettings
import com.kestrel.domain.model.PlayerIconPackStyle
import com.kestrel.domain.model.PlayerIconSlot
import com.kestrel.domain.model.PlayerPreviewTheme
import com.kestrel.domain.model.ProgressBarStyle
import com.kestrel.domain.model.SideBarSliderStyle
import com.kestrel.domain.model.VectorPoint
import kotlin.math.abs
import kotlin.math.roundToInt

private val PlayerColorSwatches = listOf(
    "" to "Theme",
    "#FFFFFF" to "White",
    "#9CA3AF" to "Silver",
    "#E53935" to "Crimson",
    "#22C55E" to "Emerald",
    "#38BDF8" to "Sky",
    "#F59E0B" to "Amber",
    "#F43F5E" to "Rose"
)

@Composable
fun PlayerCustomizationPage(
    initialSettings: PlayerCustomizationSettings,
    onBack: () -> Unit,
    onApplyChanges: (PlayerCustomizationSettings) -> Unit,
    onResetToDefault: () -> Unit,
    onOpenIconCreator: (PlayerIconSlot, PlayerCustomizationSettings) -> Unit
) {
    val colors = KestrelTheme.colors
    val haptics = LocalHapticFeedback.current
    var draft by remember(initialSettings) { mutableStateOf(initialSettings) }
    var selectedSlot by remember { mutableStateOf(PlayerIconSlot.PLAY) }
    var customIconHexInput by remember(draft.iconColorHex) { mutableStateOf(draft.iconColorHex) }
    var customAccentHexInput by remember(draft.accentColorHex) { mutableStateOf(draft.accentColorHex) }

    val resolvedAccent = remember(draft.accentColorHex, colors.accent) {
        if (draft.accentColorHex.isBlank()) colors.accent else parseAccentHex(draft.accentColorHex, colors.accent)
    }
    val resolvedIconColor = remember(draft.iconColorHex, colors.textPrimary) {
        if (draft.iconColorHex.isBlank()) Color.White else parseAccentHex(draft.iconColorHex, Color.White)
    }
    val resolvedSideBarColor = remember(draft.sideBarColorHex, resolvedAccent) {
        if (draft.sideBarColorHex.isBlank()) resolvedAccent else parseAccentHex(draft.sideBarColorHex, resolvedAccent)
    }

    val replacementIcons = remember(selectedSlot) {
        DefaultIconLibrary.allIcons.filter {
            it.category.equals(selectedSlot.category, ignoreCase = true) ||
                it.category == "Player Controls"
        }.take(12)
    }

    fun updateSlotPosition(slot: PlayerIconSlot, point: VectorPoint) {
        val clamped = VectorPoint(
            x = point.x.coerceIn(0.06f, 0.94f),
            y = point.y.coerceIn(0.08f, 0.92f)
        )
        val updated = draft.customIconPositions.toMutableMap()
        updated[slot] = clamped
        draft = draft.copy(customIconPositions = updated)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            flingBehavior = rememberKestrelFling()
        ) {
            // Header
            item(key = "header") {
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
                            text = "Player UI Customization",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Tap or drag any icon on the preview to move it anywhere",
                            fontSize = 12.sp,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceHigh.copy(alpha = 0.72f))
                            .border(1.dp, colors.borderStrong, RoundedCornerShape(14.dp))
                            .clickable {
                                draft = PlayerCustomizationSettings()
                                onResetToDefault()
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

            // Interactive Live Video Player Preview (Click-anywhere + Drag-anywhere icon placement)
            item(key = "live_preview") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LivePlayerPreviewCard(
                        settings = draft,
                        resolvedIconColor = resolvedIconColor,
                        resolvedAccent = resolvedAccent,
                        resolvedSideBarColor = resolvedSideBarColor,
                        selectedSlot = selectedSlot,
                        onSelectSlot = { slot ->
                            selectedSlot = slot
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        onMoveSlot = { slot, pos ->
                            updateSlotPosition(slot, pos)
                        }
                    )

                    // Interactive Placement Bar directly below the Live Player Preview
                    val activePos = draft.customIconPositions[selectedSlot]
                    val displayPos = activePos ?: defaultPreviewPositionFor(selectedSlot, draft)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .kestrelCrystalGlass(cornerRadius = 16.dp, elevated = false)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.OpenWith,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Moving: ${selectedSlot.displayName}",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Drag any icon or tap anywhere on the preview screen  •  X ${(displayPos.x * 100).roundToInt()}%  Y ${(displayPos.y * 100).roundToInt()}%",
                                    fontSize = 11.sp,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (activePos != null) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.surfaceHigh.copy(alpha = 0.85f))
                                        .border(1.dp, colors.borderStrong, RoundedCornerShape(10.dp))
                                        .clickable {
                                            val updated = draft.customIconPositions.toMutableMap()
                                            updated.remove(selectedSlot)
                                            draft = draft.copy(customIconPositions = updated)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Reset Icon Pos",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            if (draft.customIconPositions.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.statusErrorDim)
                                        .clickable {
                                            draft = draft.copy(customIconPositions = emptyMap())
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Reset All Pos (${draft.customIconPositions.size})",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.statusError,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.accent.copy(alpha = 0.16f))
                                    .border(1.dp, colors.accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                    .clickable { onOpenIconCreator(selectedSlot, draft) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Edit Icon",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.accent,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            // Launch Icon Creator Studio CTA Banner
            item(key = "studio_cta") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .kestrelCrystalGlass(cornerRadius = 20.dp, elevated = true, tintOverride = colors.accent)
                        .clickable { onOpenIconCreator(selectedSlot, draft) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(colors.accent.copy(alpha = 0.20f))
                            .border(1.dp, colors.accent.copy(alpha = 0.50f), RoundedCornerShape(13.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Icon Creator Studio (Draw & Auto Fix)",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Auto-straightens crooked lines & connects gaps into 12 clean designs",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Icon Size Card
            item(key = "icon_size") {
                CustomizerCard(
                    title = "Icon Size",
                    subtitle = "Adjust the size of player icons",
                    trailingBadge = "${(draft.iconScale * 100f).roundToInt()}%"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Small" to 0.80f, "Medium" to 1.00f, "Large" to 1.22f).forEach { (label, scale) ->
                            val selected = abs(draft.iconScale - scale) < 0.08f
                            PresetTile(
                                label = label,
                                selected = selected,
                                accent = colors.accent,
                                modifier = Modifier.weight(1f),
                                onClick = { draft = draft.copy(iconScale = scale) }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PlayArrow,
                                    contentDescription = null,
                                    tint = if (selected) colors.accent else colors.textPrimary,
                                    modifier = Modifier.size((18 * scale).dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Slider(
                        value = draft.iconScale,
                        onValueChange = { draft = draft.copy(iconScale = it) },
                        valueRange = 0.65f..1.40f,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = colors.surfaceHigh
                        )
                    )
                }
            }

            // Icon Pack Style
            item(key = "icon_style") {
                CustomizerCard(
                    title = "Icon Style",
                    subtitle = "Choose a default icon style preset"
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlayerIconPackStyle.entries.forEach { preset ->
                            val selected = draft.iconPackStyle == preset
                            PresetTile(
                                label = preset.displayName,
                                selected = selected,
                                accent = colors.accent,
                                modifier = Modifier.width(86.dp),
                                onClick = { draft = draft.copy(iconPackStyle = preset) }
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(
                                        imageVector = Icons.Outlined.PlayArrow,
                                        contentDescription = null,
                                        tint = if (selected) colors.accent else colors.textPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Icon(
                                        imageVector = Icons.Outlined.SkipNext,
                                        contentDescription = null,
                                        tint = if (selected) colors.accent else colors.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Icon Customization (Per-Slot Replacement + Selection for Free Placement)
            item(key = "icon_slots") {
                CustomizerCard(
                    title = "Icon Customization",
                    subtitle = "Pick any player icon to move on preview, replace, or draw",
                    trailingActionText = "Reset Icons",
                    onTrailingAction = { draft = draft.copy(customIcons = emptyMap()) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlayerIconSlot.entries.forEach { slot ->
                            val selected = selectedSlot == slot
                            val custom = draft.customIcons[slot]
                            val hasCustomPos = draft.customIconPositions.containsKey(slot)
                            Column(
                                modifier = Modifier
                                    .width(76.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (selected) colors.accent.copy(alpha = 0.16f)
                                        else colors.surface.copy(alpha = 0.7f)
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) colors.accent else if (hasCustomPos) colors.accent.copy(alpha = 0.45f) else colors.borderSubtle,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable { selectedSlot = slot }
                                    .padding(vertical = 10.dp, horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (custom != null) {
                                    CustomVectorIconCanvas(
                                        icon = custom,
                                        tint = if (selected) colors.accent else colors.textPrimary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = defaultMaterialIconFor(slot),
                                        contentDescription = slot.displayName,
                                        tint = if (selected) colors.accent else colors.textPrimary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Text(
                                    text = slot.displayName.substringBefore(" "),
                                    fontSize = 10.5.sp,
                                    color = if (selected) colors.accent else colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Quick Replace: ${selectedSlot.displayName}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Draw Custom ->",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.accent,
                            modifier = Modifier.clickable { onOpenIconCreator(selectedSlot, draft) }
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        replacementIcons.forEach { libIcon ->
                            val isActive = draft.customIcons[selectedSlot]?.id == libIcon.id
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isActive) colors.accent.copy(alpha = 0.18f) else colors.surface)
                                    .border(
                                        if (isActive) 1.5.dp else 1.dp,
                                        if (isActive) colors.accent else colors.borderSubtle,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        val updated = draft.customIcons.toMutableMap()
                                        updated[selectedSlot] = libIcon
                                        draft = draft.copy(customIcons = updated)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                CustomVectorIconCanvas(
                                    icon = libIcon,
                                    tint = if (isActive) colors.accent else colors.textPrimary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Icon Color & Accent Color
            item(key = "colors") {
                CustomizerCard(
                    title = "Icon & Accent Colors",
                    subtitle = "Leave empty to follow Kestrel's default theme"
                ) {
                    Text("Icon Color", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                    Spacer(modifier = Modifier.height(8.dp))
                    ColorSwatchRow(
                        selectedHex = draft.iconColorHex,
                        themeFallback = Color.White,
                        onSelect = { hex ->
                            draft = draft.copy(iconColorHex = hex)
                            customIconHexInput = hex
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    HexColorInputRow(
                        label = "Custom Icon Hex",
                        value = customIconHexInput,
                        previewColor = resolvedIconColor,
                        onValueChange = { input ->
                            customIconHexInput = input
                            if (input.isBlank() || input.removePrefix("#").length in listOf(6, 8)) {
                                draft = draft.copy(iconColorHex = input)
                            }
                        }
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    Text("Accent Color", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                    Spacer(modifier = Modifier.height(8.dp))
                    ColorSwatchRow(
                        selectedHex = draft.accentColorHex,
                        themeFallback = colors.accent,
                        onSelect = { hex ->
                            draft = draft.copy(accentColorHex = hex)
                            customAccentHexInput = hex
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    HexColorInputRow(
                        label = "Custom Accent Hex",
                        value = customAccentHexInput,
                        previewColor = resolvedAccent,
                        onValueChange = { input ->
                            customAccentHexInput = input
                            if (input.isBlank() || input.removePrefix("#").length in listOf(6, 8)) {
                                draft = draft.copy(accentColorHex = input)
                            }
                        }
                    )
                }
            }

            // Progress Bar Style & Thickness
            item(key = "progress_bar") {
                CustomizerCard(
                    title = "Progress Bar Style",
                    subtitle = "Select track style and stroke thickness",
                    trailingBadge = "${draft.progressBarThicknessDp.roundToInt()}dp"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProgressBarStyle.entries.forEach { style ->
                            val selected = draft.progressBarStyle == style
                            PresetTile(
                                label = style.displayName,
                                selected = selected,
                                accent = colors.accent,
                                modifier = Modifier.weight(1f),
                                onClick = { draft = draft.copy(progressBarStyle = style) }
                            ) {
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth(0.75f)
                                        .height(14.dp)
                                ) {
                                    val y = size.height / 2f
                                    when (style) {
                                        ProgressBarStyle.SOLID -> {
                                            drawLine(colors.borderStrong, Offset(0f, y), Offset(size.width, y), 4.dp.toPx(), StrokeCap.Round)
                                            drawLine(resolvedAccent, Offset(0f, y), Offset(size.width * 0.65f, y), 4.dp.toPx(), StrokeCap.Round)
                                            drawCircle(resolvedAccent, 5.dp.toPx(), Offset(size.width * 0.65f, y))
                                        }
                                        ProgressBarStyle.DASHED -> {
                                            drawLine(
                                                color = resolvedAccent,
                                                start = Offset(0f, y),
                                                end = Offset(size.width, y),
                                                strokeWidth = 4.dp.toPx(),
                                                cap = StrokeCap.Round,
                                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f)
                                            )
                                        }
                                        ProgressBarStyle.GRADIENT -> {
                                            drawLine(
                                                brush = Brush.horizontalGradient(listOf(resolvedAccent, Color.White)),
                                                start = Offset(0f, y),
                                                end = Offset(size.width * 0.78f, y),
                                                strokeWidth = 4.dp.toPx(),
                                                cap = StrokeCap.Round
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Slider(
                        value = draft.progressBarThicknessDp,
                        onValueChange = { draft = draft.copy(progressBarThicknessDp = it) },
                        valueRange = 2f..12f,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = colors.surfaceHigh
                        )
                    )
                }
            }

            // Side Bars (Brightness & Volume Tapered Cone / Pill / Classic)
            item(key = "side_bars") {
                CustomizerCard(
                    title = "Side Bars (Brightness & Volume)",
                    subtitle = "Choose tapered cone, slim pill, or classic track"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SideBarSliderStyle.entries.forEach { style ->
                            val selected = draft.sideBarSliderStyle == style
                            PresetTile(
                                label = style.displayName,
                                selected = selected,
                                accent = colors.accent,
                                modifier = Modifier.weight(1f),
                                onClick = { draft = draft.copy(sideBarSliderStyle = style) }
                            ) {
                                Canvas(modifier = Modifier.size(20.dp, 26.dp)) {
                                    val cx = size.width / 2f
                                    when (style) {
                                        SideBarSliderStyle.TEARDROP -> {
                                            val path = Path().apply {
                                                moveTo(cx - 5.dp.toPx(), 2.dp.toPx())
                                                lineTo(cx + 5.dp.toPx(), 2.dp.toPx())
                                                lineTo(cx + 1.5.dp.toPx(), size.height - 2.dp.toPx())
                                                lineTo(cx - 1.5.dp.toPx(), size.height - 2.dp.toPx())
                                                close()
                                            }
                                            drawPath(path, colors.textSecondary.copy(alpha = 0.45f))
                                            drawCircle(Color.White, 3.5.dp.toPx(), Offset(cx, size.height * 0.60f))
                                        }
                                        SideBarSliderStyle.PILL -> {
                                            drawRoundRect(
                                                color = resolvedSideBarColor,
                                                topLeft = Offset(cx - 2.5.dp.toPx(), 2.dp.toPx()),
                                                size = Size(5.dp.toPx(), size.height - 4.dp.toPx()),
                                                cornerRadius = CornerRadius(3.dp.toPx())
                                            )
                                        }
                                        SideBarSliderStyle.CLASSIC -> {
                                            drawLine(colors.borderStrong, Offset(cx, 2.dp.toPx()), Offset(cx, size.height - 2.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
                                            drawCircle(resolvedSideBarColor, 3.5.dp.toPx(), Offset(cx, size.height * 0.45f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    ColorSwatchRow(
                        selectedHex = draft.sideBarColorHex,
                        themeFallback = resolvedAccent,
                        onSelect = { draft = draft.copy(sideBarColorHex = it) }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OptionSwitchRow(
                        title = "Swap Brightness / Volume Sides",
                        checked = draft.swapSideBars,
                        onCheckedChange = { draft = draft.copy(swapSideBars = it) }
                    )
                }
            }

            // Controls Position & Preview Theme
            item(key = "position_theme") {
                CustomizerCard(
                    title = "Controls Position & Theme",
                    subtitle = "Choose controls alignment and player backdrop darkness"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ControlsPosition.entries.forEach { pos ->
                            val selected = draft.controlsPosition == pos
                            PresetTile(
                                label = pos.displayName,
                                selected = selected,
                                accent = colors.accent,
                                modifier = Modifier.weight(1f),
                                onClick = { draft = draft.copy(controlsPosition = pos) }
                            ) {
                                Text(
                                    text = pos.displayName.first().toString(),
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) colors.accent else colors.textPrimary
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlayerPreviewTheme.entries.forEach { theme ->
                            val selected = draft.previewTheme == theme
                            PresetTile(
                                label = theme.displayName,
                                selected = selected,
                                accent = colors.accent,
                                modifier = Modifier.weight(1f),
                                onClick = { draft = draft.copy(previewTheme = theme) }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when (theme) {
                                                PlayerPreviewTheme.DARK -> Color(0xFF1F2330)
                                                PlayerPreviewTheme.DARKER -> Color(0xFF101218)
                                                PlayerPreviewTheme.AMOLED -> Color(0xFF000000)
                                            }
                                        )
                                        .border(1.dp, colors.borderStrong, CircleShape)
                                )
                            }
                        }
                    }
                }
            }

            // Other Options Toggles
            item(key = "other_options") {
                CustomizerCard(
                    title = "Other Options",
                    subtitle = "Toggle individual player overlays and HUD widgets"
                ) {
                    OptionSwitchRow("Show Brightness Control", draft.showBrightnessControl) {
                        draft = draft.copy(showBrightnessControl = it)
                    }
                    OptionSwitchRow("Show Volume Control", draft.showVolumeControl) {
                        draft = draft.copy(showVolumeControl = it)
                    }
                    OptionSwitchRow("Show Skip 10s Buttons", draft.showSkipButtons) {
                        draft = draft.copy(showSkipButtons = it)
                    }
                    OptionSwitchRow("Show Next / Previous", draft.showNextPrevious) {
                        draft = draft.copy(showNextPrevious = it)
                    }
                    OptionSwitchRow("Show Time on Seek", draft.showTimeOnSeek) {
                        draft = draft.copy(showTimeOnSeek = it)
                    }
                    OptionSwitchRow("Show Content Advisory Overlay", draft.showContentAdvisory) {
                        draft = draft.copy(showContentAdvisory = it)
                    }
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
                        listOf(Color.Transparent, colors.canvas.copy(alpha = 0.92f), colors.canvas)
                    )
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Button(
                onClick = { onApplyChanges(draft) },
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
                Text("Apply Changes", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Default normalized (0..1) placement for each icon in the Live Player Preview.
 */
internal fun defaultPreviewPositionFor(
    slot: PlayerIconSlot,
    settings: PlayerCustomizationSettings
): VectorPoint = when (slot) {
    PlayerIconSlot.PLAY, PlayerIconSlot.PAUSE -> VectorPoint(0.50f, 0.48f)
    PlayerIconSlot.REWIND_10 -> VectorPoint(0.32f, 0.48f)
    PlayerIconSlot.FORWARD_10 -> VectorPoint(0.68f, 0.48f)
    PlayerIconSlot.WATCH_PARTY -> VectorPoint(0.75f, 0.11f)
    PlayerIconSlot.PIP -> VectorPoint(0.82f, 0.11f)
    PlayerIconSlot.CAST -> VectorPoint(0.87f, 0.11f)
    PlayerIconSlot.MORE -> VectorPoint(0.93f, 0.11f)
    PlayerIconSlot.PREVIOUS -> VectorPoint(0.11f, 0.90f)
    PlayerIconSlot.NEXT -> VectorPoint(0.20f, 0.90f)
    PlayerIconSlot.SUBTITLES -> VectorPoint(0.30f, 0.90f)
    PlayerIconSlot.SERVER -> VectorPoint(0.40f, 0.90f)
    PlayerIconSlot.LOCK -> VectorPoint(0.50f, 0.90f)
    PlayerIconSlot.SETTINGS -> VectorPoint(0.84f, 0.90f)
    PlayerIconSlot.FULLSCREEN -> VectorPoint(0.93f, 0.90f)
    PlayerIconSlot.BRIGHTNESS -> if (settings.swapSideBars) VectorPoint(0.92f, 0.48f) else VectorPoint(0.08f, 0.48f)
    PlayerIconSlot.VOLUME, PlayerIconSlot.MUTE -> if (settings.swapSideBars) VectorPoint(0.08f, 0.48f) else VectorPoint(0.92f, 0.48f)
}

@Composable
internal fun LivePlayerPreviewCard(
    settings: PlayerCustomizationSettings,
    resolvedIconColor: Color,
    resolvedAccent: Color,
    resolvedSideBarColor: Color,
    modifier: Modifier = Modifier,
    selectedSlot: PlayerIconSlot? = null,
    onSelectSlot: (PlayerIconSlot) -> Unit = {},
    onMoveSlot: (PlayerIconSlot, VectorPoint) -> Unit = { _, _ -> }
) {
    val colors = KestrelTheme.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    val currentSettings by rememberUpdatedState(settings)
    val currentSelectedSlot by rememberUpdatedState(selectedSlot)
    val currentOnMoveSlot by rememberUpdatedState(onMoveSlot)

    var draggingSlot by remember { mutableStateOf<PlayerIconSlot?>(null) }
    var snapCenterX by remember { mutableStateOf(false) }
    var snapCenterY by remember { mutableStateOf(false) }

    val backdropBrush = remember(settings.previewTheme) {
        when (settings.previewTheme) {
            PlayerPreviewTheme.DARK -> Brush.verticalGradient(
                listOf(Color(0xFF1D2434), Color(0xFF131926), Color(0xFF0A0D14))
            )
            PlayerPreviewTheme.DARKER -> Brush.verticalGradient(
                listOf(Color(0xFF12151E), Color(0xFF0A0C12), Color(0xFF050608))
            )
            PlayerPreviewTheme.AMOLED -> Brush.verticalGradient(
                listOf(Color(0xFF050507), Color(0xFF000000), Color(0xFF000000))
            )
        }
    }
    val scaledIconDp = (22f * settings.iconScale).coerceIn(15f, 34f).dp
    val playCircleDp = (42f * settings.iconScale).coerceIn(34f, 56f).dp

    fun applyMagneticSnap(nx: Float, ny: Float): VectorPoint {
        val nearX = abs(nx - 0.50f) < 0.025f
        val nearY = abs(ny - 0.50f) < 0.028f
        snapCenterX = nearX
        snapCenterY = nearY
        return VectorPoint(
            x = (if (nearX) 0.50f else nx).coerceIn(0.06f, 0.94f),
            y = (if (nearY) 0.50f else ny).coerceIn(0.08f, 0.92f)
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9.5f)
            .clip(RoundedCornerShape(20.dp))
            .background(backdropBrush)
            .border(1.dp, colors.borderStrong.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
            .pointerInput(Unit) {
                detectTapGestures { tapOffset ->
                    val target = currentSelectedSlot ?: return@detectTapGestures
                    val nx = tapOffset.x / size.width.toFloat().coerceAtLeast(1f)
                    val ny = tapOffset.y / size.height.toFloat().coerceAtLeast(1f)
                    val snapped = applyMagneticSnap(nx, ny)
                    currentOnMoveSlot(target, snapped)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    snapCenterX = false
                    snapCenterY = false
                }
            }
    ) {
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        // Subtle alignment grid + live magnetic center crosshair when dragging
        Canvas(modifier = Modifier.fillMaxSize()) {
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
            if (draggingSlot != null) {
                drawLine(
                    color = if (snapCenterX) resolvedAccent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.12f),
                    start = Offset(size.width * 0.5f, 0f),
                    end = Offset(size.width * 0.5f, size.height),
                    strokeWidth = if (snapCenterX) 2.2f else 1f,
                    pathEffect = dashEffect
                )
                drawLine(
                    color = if (snapCenterY) resolvedAccent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.12f),
                    start = Offset(0f, size.height * 0.5f),
                    end = Offset(size.width, size.height * 0.5f),
                    strokeWidth = if (snapCenterY) 2.2f else 1f,
                    pathEffect = dashEffect
                )
            }
        }

        // Top-left non-interactive title & quality badge
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 12.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("The Last Horizon", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(resolvedAccent.copy(alpha = 0.28f))
                    .border(1.dp, resolvedAccent.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text("1080p", fontSize = 9.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }

        // Optional Content Advisory preview (top-left under title)
        if (settings.showContentAdvisory) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 12.dp, top = 30.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(20.dp)
                        .background(Color.White.copy(alpha = 0.85f))
                )
                Column {
                    Text("Violence · Severe", fontSize = 8.sp, color = Color.White.copy(alpha = 0.85f), lineHeight = 10.sp)
                    Text("Frightening · Moderate", fontSize = 8.sp, color = Color.White.copy(alpha = 0.65f), lineHeight = 10.sp)
                }
            }
        }

        // Seekbar Track (anchored according to ControlsPosition)
        Row(
            modifier = Modifier
                .align(
                    when (settings.controlsPosition) {
                        ControlsPosition.TOP -> Alignment.TopCenter
                        ControlsPosition.CENTER -> Alignment.BottomCenter
                        ControlsPosition.BOTTOM -> Alignment.BottomCenter
                    }
                )
                .fillMaxWidth()
                .padding(
                    horizontal = 12.dp,
                    vertical = if (settings.controlsPosition == ControlsPosition.TOP) 34.dp else 30.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (settings.showTimeOnSeek) {
                Text("42:10", fontSize = 9.5.sp, color = Color.White.copy(alpha = 0.85f))
            }
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(14.dp)
            ) {
                val y = size.height / 2f
                val strokePx = settings.progressBarThicknessDp.dp.toPx().coerceIn(2f, 22f)
                val activeEnd = size.width * 0.56f
                drawLine(
                    color = Color.White.copy(alpha = 0.24f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
                when (settings.progressBarStyle) {
                    ProgressBarStyle.SOLID -> drawLine(
                        color = resolvedAccent,
                        start = Offset(0f, y),
                        end = Offset(activeEnd, y),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round
                    )
                    ProgressBarStyle.DASHED -> drawLine(
                        color = resolvedAccent,
                        start = Offset(0f, y),
                        end = Offset(activeEnd, y),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
                    )
                    ProgressBarStyle.GRADIENT -> drawLine(
                        brush = Brush.horizontalGradient(listOf(resolvedAccent, Color.White)),
                        start = Offset(0f, y),
                        end = Offset(activeEnd, y),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round
                    )
                }
                drawCircle(
                    color = Color.White,
                    radius = (strokePx * 0.9f).coerceAtLeast(4.5.dp.toPx()),
                    center = Offset(activeEnd, y)
                )
            }
            if (settings.showTimeOnSeek) {
                Text("2:10:45", fontSize = 9.5.sp, color = Color.White.copy(alpha = 0.85f))
            }
        }

        // Helper for placing any interactive icon or side-bar freely on the preview canvas
        @Composable
        fun FreePositionedSlot(
            slot: PlayerIconSlot,
            hitWidth: Dp,
            hitHeight: Dp,
            content: @Composable () -> Unit
        ) {
            val pos = settings.customIconPositions[slot] ?: defaultPreviewPositionFor(slot, settings)
            val isSelected = selectedSlot == slot
            val halfW = with(density) { (hitWidth / 2f).toPx() }
            val halfH = with(density) { (hitHeight / 2f).toPx() }
            val offsetX = (pos.x * widthPx - halfW).roundToInt()
            val offsetY = (pos.y * heightPx - halfH).roundToInt()

            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetX, offsetY) }
                    .size(hitWidth, hitHeight)
                    .clip(RoundedCornerShape(12.dp))
                    .then(
                        if (isSelected) {
                            Modifier
                                .background(resolvedAccent.copy(alpha = 0.18f))
                                .border(1.4.dp, resolvedAccent, RoundedCornerShape(12.dp))
                        } else {
                            Modifier
                        }
                    )
                    .pointerInput(slot, widthPx, heightPx) {
                        detectTapGestures {
                            onSelectSlot(slot)
                        }
                    }
                    .pointerInput(slot, widthPx, heightPx) {
                        detectDragGestures(
                            onDragStart = {
                                draggingSlot = slot
                                onSelectSlot(slot)
                            },
                            onDragEnd = {
                                draggingSlot = null
                                snapCenterX = false
                                snapCenterY = false
                            },
                            onDragCancel = {
                                draggingSlot = null
                                snapCenterX = false
                                snapCenterY = false
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val cur = currentSettings.customIconPositions[slot]
                                    ?: defaultPreviewPositionFor(slot, currentSettings)
                                val nextX = cur.x + (dragAmount.x / widthPx)
                                val nextY = cur.y + (dragAmount.y / heightPx)
                                currentOnMoveSlot(slot, applyMagneticSnap(nextX, nextY))
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                content()
            }
        }

        // Brightness & Volume Side Sliders (can also be dragged/tapped anywhere!)
        if (settings.showBrightnessControl) {
            FreePositionedSlot(slot = PlayerIconSlot.BRIGHTNESS, hitWidth = 34.dp, hitHeight = 88.dp) {
                PreviewVerticalSlider(
                    style = settings.sideBarSliderStyle,
                    slot = PlayerIconSlot.BRIGHTNESS,
                    settings = settings,
                    iconTint = resolvedIconColor,
                    barColor = resolvedSideBarColor,
                    level = 0.62f
                )
            }
        }
        if (settings.showVolumeControl) {
            FreePositionedSlot(slot = PlayerIconSlot.VOLUME, hitWidth = 34.dp, hitHeight = 88.dp) {
                PreviewVerticalSlider(
                    style = settings.sideBarSliderStyle,
                    slot = PlayerIconSlot.VOLUME,
                    settings = settings,
                    iconTint = resolvedIconColor,
                    barColor = resolvedSideBarColor,
                    level = 0.80f
                )
            }
        }

        // Top HUD Interactive Icons
        FreePositionedSlot(slot = PlayerIconSlot.WATCH_PARTY, hitWidth = 28.dp, hitHeight = 28.dp) {
            PreviewSlotIcon(settings, PlayerIconSlot.WATCH_PARTY, resolvedIconColor, 16.dp)
        }
        FreePositionedSlot(slot = PlayerIconSlot.PIP, hitWidth = 28.dp, hitHeight = 28.dp) {
            PreviewSlotIcon(settings, PlayerIconSlot.PIP, resolvedIconColor, 15.dp)
        }
        FreePositionedSlot(slot = PlayerIconSlot.CAST, hitWidth = 28.dp, hitHeight = 28.dp) {
            PreviewSlotIcon(settings, PlayerIconSlot.CAST, resolvedIconColor, 16.dp)
        }
        FreePositionedSlot(slot = PlayerIconSlot.MORE, hitWidth = 28.dp, hitHeight = 28.dp) {
            PreviewSlotIcon(settings, PlayerIconSlot.MORE, resolvedIconColor, 16.dp)
        }

        // Center Transport Interactive Icons
        if (settings.showSkipButtons) {
            FreePositionedSlot(slot = PlayerIconSlot.REWIND_10, hitWidth = scaledIconDp + 14.dp, hitHeight = scaledIconDp + 14.dp) {
                PreviewSlotIcon(settings, PlayerIconSlot.REWIND_10, resolvedIconColor, scaledIconDp)
            }
        }
        FreePositionedSlot(slot = PlayerIconSlot.PLAY, hitWidth = playCircleDp + 8.dp, hitHeight = playCircleDp + 8.dp) {
            Box(
                modifier = Modifier
                    .size(playCircleDp)
                    .clip(CircleShape)
                    .background(resolvedAccent),
                contentAlignment = Alignment.Center
            ) {
                PreviewSlotIcon(settings, PlayerIconSlot.PLAY, Color.White, scaledIconDp)
            }
        }
        if (settings.showSkipButtons) {
            FreePositionedSlot(slot = PlayerIconSlot.FORWARD_10, hitWidth = scaledIconDp + 14.dp, hitHeight = scaledIconDp + 14.dp) {
                PreviewSlotIcon(settings, PlayerIconSlot.FORWARD_10, resolvedIconColor, scaledIconDp)
            }
        }

        // Bottom Interactive Action Icons
        if (settings.showNextPrevious) {
            FreePositionedSlot(slot = PlayerIconSlot.PREVIOUS, hitWidth = 28.dp, hitHeight = 28.dp) {
                PreviewSlotIcon(settings, PlayerIconSlot.PREVIOUS, resolvedIconColor, 15.dp)
            }
            FreePositionedSlot(slot = PlayerIconSlot.NEXT, hitWidth = 28.dp, hitHeight = 28.dp) {
                PreviewSlotIcon(settings, PlayerIconSlot.NEXT, resolvedIconColor, 15.dp)
            }
        }
        FreePositionedSlot(slot = PlayerIconSlot.SUBTITLES, hitWidth = 28.dp, hitHeight = 28.dp) {
            PreviewSlotIcon(settings, PlayerIconSlot.SUBTITLES, resolvedIconColor, 15.dp)
        }
        FreePositionedSlot(slot = PlayerIconSlot.SERVER, hitWidth = 28.dp, hitHeight = 28.dp) {
            PreviewSlotIcon(settings, PlayerIconSlot.SERVER, resolvedIconColor, 15.dp)
        }
        FreePositionedSlot(slot = PlayerIconSlot.LOCK, hitWidth = 28.dp, hitHeight = 28.dp) {
            PreviewSlotIcon(settings, PlayerIconSlot.LOCK, resolvedIconColor, 15.dp)
        }
        FreePositionedSlot(slot = PlayerIconSlot.FULLSCREEN, hitWidth = 28.dp, hitHeight = 28.dp) {
            PreviewSlotIcon(settings, PlayerIconSlot.FULLSCREEN, resolvedIconColor, 15.dp)
        }

        // Also render any extra selected slot (e.g. SETTINGS, PAUSE, MUTE) if user selected it from the slot picker
        if (selectedSlot != null && selectedSlot in listOf(PlayerIconSlot.SETTINGS, PlayerIconSlot.PAUSE, PlayerIconSlot.MUTE)) {
            FreePositionedSlot(slot = selectedSlot, hitWidth = 30.dp, hitHeight = 30.dp) {
                PreviewSlotIcon(settings, selectedSlot, resolvedIconColor, 16.dp)
            }
        }
    }
}

@Composable
private fun PreviewVerticalSlider(
    style: SideBarSliderStyle,
    slot: PlayerIconSlot,
    settings: PlayerCustomizationSettings,
    iconTint: Color,
    barColor: Color,
    level: Float,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        PreviewSlotIcon(settings, slot, iconTint, 13.dp)
        Canvas(modifier = Modifier.size(16.dp, 50.dp)) {
            val cx = size.width / 2f
            val clamped = level.coerceIn(0f, 1f)
            val thumbY = size.height * (1f - clamped)
            when (style) {
                SideBarSliderStyle.TEARDROP -> {
                    val path = Path().apply {
                        moveTo(cx - 5.5.dp.toPx(), 4.dp.toPx())
                        lineTo(cx + 5.5.dp.toPx(), 4.dp.toPx())
                        lineTo(cx + 1.5.dp.toPx(), size.height - 2.dp.toPx())
                        lineTo(cx - 1.5.dp.toPx(), size.height - 2.dp.toPx())
                        close()
                    }
                    drawPath(path, Color.White.copy(alpha = 0.26f))
                    drawCircle(Color.White, 4.dp.toPx(), Offset(cx, thumbY.coerceIn(6.dp.toPx(), size.height - 6.dp.toPx())))
                }
                SideBarSliderStyle.PILL -> {
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.22f),
                        topLeft = Offset(cx - 2.5.dp.toPx(), 0f),
                        size = Size(5.dp.toPx(), size.height),
                        cornerRadius = CornerRadius(3.dp.toPx())
                    )
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(cx - 2.5.dp.toPx(), thumbY),
                        size = Size(5.dp.toPx(), size.height - thumbY),
                        cornerRadius = CornerRadius(3.dp.toPx())
                    )
                }
                SideBarSliderStyle.CLASSIC -> {
                    drawLine(Color.White.copy(alpha = 0.28f), Offset(cx, 0f), Offset(cx, size.height), 2.dp.toPx(), StrokeCap.Round)
                    drawLine(barColor, Offset(cx, thumbY), Offset(cx, size.height), 2.5.dp.toPx(), StrokeCap.Round)
                    drawCircle(barColor, 4.dp.toPx(), Offset(cx, thumbY))
                }
            }
        }
        Text("${(level * 100).roundToInt()}%", fontSize = 8.sp, color = Color.White.copy(alpha = 0.78f))
    }
}

@Composable
private fun PreviewSlotIcon(
    settings: PlayerCustomizationSettings,
    slot: PlayerIconSlot,
    tint: Color,
    size: Dp
) {
    val custom = settings.customIcons[slot]
    if (custom != null) {
        CustomVectorIconCanvas(icon = custom, tint = tint, modifier = Modifier.size(size))
    } else {
        Icon(
            imageVector = defaultMaterialIconFor(slot),
            contentDescription = slot.displayName,
            tint = tint,
            modifier = Modifier.size(size)
        )
    }
}

internal fun defaultMaterialIconFor(slot: PlayerIconSlot): ImageVector = when (slot) {
    PlayerIconSlot.PLAY -> Icons.Outlined.PlayArrow
    PlayerIconSlot.PAUSE -> Icons.Outlined.Pause
    PlayerIconSlot.NEXT -> Icons.Outlined.SkipNext
    PlayerIconSlot.PREVIOUS -> Icons.Outlined.SkipPrevious
    PlayerIconSlot.REWIND_10 -> Icons.Outlined.Replay10
    PlayerIconSlot.FORWARD_10 -> Icons.Outlined.Forward10
    PlayerIconSlot.VOLUME -> Icons.Outlined.VolumeUp
    PlayerIconSlot.MUTE -> Icons.Outlined.VolumeOff
    PlayerIconSlot.BRIGHTNESS -> Icons.Outlined.WbSunny
    PlayerIconSlot.SUBTITLES -> Icons.Outlined.Subtitles
    PlayerIconSlot.SETTINGS -> Icons.Outlined.Settings
    PlayerIconSlot.SERVER -> Icons.Outlined.Dns
    PlayerIconSlot.CAST -> Icons.Outlined.Cast
    PlayerIconSlot.PIP -> Icons.Outlined.PictureInPictureAlt
    PlayerIconSlot.FULLSCREEN -> Icons.Outlined.Fullscreen
    PlayerIconSlot.LOCK -> Icons.Outlined.Lock
    PlayerIconSlot.WATCH_PARTY -> Icons.Outlined.Group
    PlayerIconSlot.MORE -> Icons.Outlined.MoreVert
}

@Composable
private fun CustomizerCard(
    title: String,
    subtitle: String,
    trailingBadge: String? = null,
    trailingActionText: String? = null,
    onTrailingAction: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .kestrelCrystalGlass(cornerRadius = 20.dp, elevated = false)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                Text(subtitle, fontSize = 12.sp, color = colors.textSecondary)
            }
            if (trailingBadge != null) {
                Text(trailingBadge, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colors.accent)
            }
            if (trailingActionText != null && onTrailingAction != null) {
                Text(
                    text = trailingActionText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.accent,
                    modifier = Modifier.clickable(onClick = onTrailingAction)
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun PresetTile(
    label: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    preview: @Composable () -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) accent.copy(alpha = 0.14f) else colors.surface.copy(alpha = 0.65f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else colors.borderSubtle,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(modifier = Modifier.height(26.dp), contentAlignment = Alignment.Center) {
            preview()
        }
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) accent else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ColorSwatchRow(
    selectedHex: String,
    themeFallback: Color,
    onSelect: (String) -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlayerColorSwatches.forEach { (hex, _) ->
            val swatchColor = if (hex.isBlank()) themeFallback else parseAccentHex(hex, themeFallback)
            val isSelected = selectedHex.equals(hex, ignoreCase = true)
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(swatchColor)
                    .border(
                        width = if (isSelected) 2.5.dp else 1.dp,
                        color = if (isSelected) colors.textPrimary else colors.borderStrong,
                        shape = CircleShape
                    )
                    .clickable { onSelect(hex) },
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        tint = if (swatchColor == Color.White) Color.Black else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HexColorInputRow(
    label: String,
    value: String,
    previewColor: Color,
    onValueChange: (String) -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(previewColor)
                .border(1.dp, colors.borderStrong, RoundedCornerShape(10.dp))
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            placeholder = { Text("Theme Default (e.g. #E53935)", fontSize = 12.sp, color = colors.textMuted) },
            label = { Text(label, fontSize = 11.sp) },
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
}

@Composable
private fun OptionSwitchRow(
    title: String,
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
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            fontSize = 14.sp,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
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
