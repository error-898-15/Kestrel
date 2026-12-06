// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelCrystalGlass
import com.kestrel.core.designsystem.parseAccentHex
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.icons.CustomVectorIconCanvas
import com.kestrel.core.icons.DefaultIconLibrary
import com.kestrel.core.icons.IconGeometryEngine
import com.kestrel.domain.model.CustomIconPackExport
import com.kestrel.domain.model.CustomPlayerIcon
import com.kestrel.domain.model.CustomVectorStroke
import com.kestrel.domain.model.IconRenderStyle
import com.kestrel.domain.model.IconStrokeCapStyle
import com.kestrel.domain.model.PlayerCustomizationSettings
import com.kestrel.domain.model.PlayerIconSlot
import com.kestrel.domain.model.VectorPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.hypot

private enum class DrawTool { PEN, ERASER }

private val StudioColorSwatches = listOf(
    "#FFFFFF", "#E53935", "#22C55E", "#38BDF8", "#F59E0B", "#F43F5E", "#A3E635", "#94A3B8"
)

private val QuickStyleFilters = listOf(
    IconRenderStyle.OUTLINE,
    IconRenderStyle.FILLED,
    IconRenderStyle.ROUNDED,
    IconRenderStyle.BOLD,
    IconRenderStyle.MINIMAL,
    IconRenderStyle.BROKEN_LINE
)

@Composable
fun IconCreatorStudioPage(
    initialSlot: PlayerIconSlot,
    currentCustomization: PlayerCustomizationSettings,
    onBack: () -> Unit,
    onSaveIconToSlot: (PlayerIconSlot, CustomPlayerIcon) -> Unit,
    onResetSlotIcon: (PlayerIconSlot) -> Unit,
    onResetAllIcons: () -> Unit
) {
    val colors = KestrelTheme.colors
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var targetSlot by remember { mutableStateOf(initialSlot) }
    var activeTool by remember { mutableStateOf(DrawTool.PEN) }
    var autoStraightenAndConnect by remember { mutableStateOf(true) }
    var strokeWidthDp by remember { mutableFloatStateOf(2.8f) }
    var capStyle by remember { mutableStateOf(IconStrokeCapStyle.ROUND) }
    var iconColorHex by remember { mutableStateOf("#FFFFFF") }
    var selectedSizeDp by remember { mutableIntStateOf(48) }
    var activeStyleFilter by remember { mutableStateOf(IconRenderStyle.OUTLINE) }

    // Zero-lag drawing buffers + Undo/Redo stacks
    val committedStrokes = remember { mutableStateListOf<CustomVectorStroke>() }
    val redoStack = remember { mutableStateListOf<CustomVectorStroke>() }
    val activeDragPoints = remember { mutableStateListOf<VectorPoint>() }
    var strokeRevision by remember { mutableIntStateOf(0) }

    // 12 offline AI Auto-Fix variations generated on Dispatchers.Default
    var generatedVariations by remember { mutableStateOf<List<CustomPlayerIcon>>(emptyList()) }
    var selectedIcon by remember {
        mutableStateOf(
            currentCustomization.customIcons[initialSlot]
                ?: DefaultIconLibrary.allIcons.first()
        )
    }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    // Default library filter state
    var selectedCategory by remember { mutableStateOf("All") }
    var librarySearchQuery by remember { mutableStateOf("") }
    val filteredLibrary = remember(selectedCategory, librarySearchQuery, activeStyleFilter) {
        DefaultIconLibrary.search(librarySearchQuery, selectedCategory, activeStyleFilter)
    }

    val resolvedIconTint = remember(iconColorHex, colors.textPrimary) {
        parseAccentHex(iconColorHex, Color.White)
    }

    fun runAutoFix() {
        val snapshot = committedStrokes.toList()
        if (snapshot.isEmpty()) return
        scope.launch {
            val variants = withContext(Dispatchers.Default) {
                IconGeometryEngine.generateVariations(
                    rawStrokes = snapshot,
                    baseName = targetSlot.displayName,
                    category = targetSlot.category,
                    baseStrokeWidthDp = strokeWidthDp,
                    colorHex = iconColorHex,
                    autoStraightenAndConnect = autoStraightenAndConnect
                )
            }
            generatedVariations = variants
            if (variants.isNotEmpty()) {
                selectedIcon = variants.first()
                statusNotice = if (autoStraightenAndConnect) {
                    "Lines straightened & gaps connected — ${variants.size} clean designs ready"
                } else {
                    "Auto-Fix generated ${variants.size} clean designs offline"
                }
            }
        }
    }

    // Auto-refine seamlessly after each stroke lift or toggle change
    LaunchedEffect(strokeRevision, autoStraightenAndConnect) {
        if (committedStrokes.isNotEmpty()) {
            runAutoFix()
        }
    }

    val previewCustomizedIcon = remember(selectedIcon, strokeWidthDp, capStyle, iconColorHex, selectedSizeDp) {
        selectedIcon.copy(
            strokeWidthDp = strokeWidthDp,
            capStyle = capStyle,
            colorHex = iconColorHex,
            sizeDp = selectedSizeDp
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            flingBehavior = rememberKestrelFling()
        ) {
            // Top Header with Undo / Redo / Close
            item(key = "studio_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Icon Creator Studio",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Draw freely — crooked lines straighten & gaps connect automatically",
                            fontSize = 11.5.sp,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        enabled = committedStrokes.isNotEmpty(),
                        onClick = {
                            if (committedStrokes.isNotEmpty()) {
                                redoStack.add(committedStrokes.removeAt(committedStrokes.lastIndex))
                                strokeRevision++
                            }
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Undo,
                            contentDescription = "Undo",
                            tint = if (committedStrokes.isNotEmpty()) colors.textPrimary else colors.textMuted
                        )
                    }
                    IconButton(
                        enabled = redoStack.isNotEmpty(),
                        onClick = {
                            if (redoStack.isNotEmpty()) {
                                committedStrokes.add(redoStack.removeAt(redoStack.lastIndex))
                                strokeRevision++
                            }
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Redo,
                            contentDescription = "Redo",
                            tint = if (redoStack.isNotEmpty()) colors.textPrimary else colors.textMuted
                        )
                    }
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close", tint = colors.textPrimary)
                    }
                }
            }

            // Target Icon Banner
            item(key = "target_banner") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .kestrelCrystalGlass(cornerRadius = 18.dp, elevated = true)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.accent.copy(alpha = 0.16f))
                            .border(1.dp, colors.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        CustomVectorIconCanvas(
                            icon = previewCustomizedIcon,
                            tint = resolvedIconTint,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Target Icon", fontSize = 11.sp, color = colors.textSecondary)
                        Text(targetSlot.displayName, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceHigh.copy(alpha = 0.8f))
                            .border(1.dp, colors.borderStrong, RoundedCornerShape(12.dp))
                            .clickable { onResetSlotIcon(targetSlot) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, tint = colors.accent, modifier = Modifier.size(14.dp))
                        Text(
                            text = "Reset Slot",
                            fontSize = 11.5.sp,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // 1. Draw Freely + Side-by-Side Live Auto Refined Preview
            item(key = "draw_and_preview") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .kestrelCrystalGlass(cornerRadius = 20.dp)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Fixed header row: Column gets weight(1f) so Clear button never wraps vertically
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "1. Draw Your Icon",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Use your finger — server, play, volume, sun, anything",
                                fontSize = 11.5.sp,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceHigh)
                                .clickable {
                                    committedStrokes.clear()
                                    redoStack.clear()
                                    activeDragPoints.clear()
                                    generatedVariations = emptyList()
                                    statusNotice = null
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Clear",
                                tint = colors.statusError,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Clear",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Side-by-side: Raw Sketch Canvas | Auto Refined Preview
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Raw Finger Sketch Canvas
                        Box(
                            modifier = Modifier
                                .weight(1.2f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.canvas)
                                .border(1.dp, colors.borderStrong, RoundedCornerShape(16.dp))
                                .pointerInput(activeTool, strokeWidthDp) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            val nx = (offset.x / size.width).coerceIn(0.02f, 0.98f)
                                            val ny = (offset.y / size.height).coerceIn(0.02f, 0.98f)
                                            if (activeTool == DrawTool.ERASER) {
                                                eraseNearestStroke(committedStrokes, nx, ny)
                                                strokeRevision++
                                            } else {
                                                activeDragPoints.clear()
                                                activeDragPoints.add(VectorPoint(nx, ny))
                                            }
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val nx = (change.position.x / size.width).coerceIn(0.02f, 0.98f)
                                            val ny = (change.position.y / size.height).coerceIn(0.02f, 0.98f)
                                            if (activeTool == DrawTool.ERASER) {
                                                if (eraseNearestStroke(committedStrokes, nx, ny)) {
                                                    strokeRevision++
                                                }
                                            } else {
                                                val last = activeDragPoints.lastOrNull()
                                                if (last == null || hypot(nx - last.x, ny - last.y) >= 0.008f) {
                                                    activeDragPoints.add(VectorPoint(nx, ny))
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            if (activeTool == DrawTool.PEN && activeDragPoints.size >= 2) {
                                                committedStrokes.add(
                                                    CustomVectorStroke(
                                                        points = activeDragPoints.toList(),
                                                        closed = false,
                                                        filled = false,
                                                        strokeWidthScale = 1.0f
                                                    )
                                                )
                                                redoStack.clear()
                                                activeDragPoints.clear()
                                                strokeRevision++
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            } else {
                                                activeDragPoints.clear()
                                            }
                                        },
                                        onDragCancel = { activeDragPoints.clear() }
                                    )
                                }
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val gridStep = size.width / 10f
                                for (i in 1..9) {
                                    val pos = gridStep * i
                                    drawLine(Color.White.copy(alpha = 0.06f), Offset(pos, 0f), Offset(pos, size.height), 1f)
                                    drawLine(Color.White.copy(alpha = 0.06f), Offset(0f, pos), Offset(size.width, pos), 1f)
                                }
                                val drawPx = (strokeWidthDp * 1.35f).dp.toPx()
                                val strokeStyle = Stroke(width = drawPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                committedStrokes.forEach { s ->
                                    drawVectorPolyline(s.points, size.width, size.height, resolvedIconTint, strokeStyle)
                                }
                                if (activeDragPoints.size >= 2) {
                                    drawVectorPolyline(activeDragPoints, size.width, size.height, resolvedIconTint, strokeStyle)
                                }
                            }
                            if (committedStrokes.isEmpty() && activeDragPoints.isEmpty()) {
                                Text(
                                    text = "Draw here",
                                    fontSize = 12.sp,
                                    color = colors.textMuted,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                        }

                        // Live Auto-Refined Preview with Alignment Guides
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.canvas)
                                .border(1.2.dp, colors.accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                drawCircle(Color.White.copy(alpha = 0.07f), size.minDimension * 0.38f, Offset(cx, cy), style = Stroke(1f))
                                drawLine(Color.White.copy(alpha = 0.07f), Offset(cx, 0f), Offset(cx, size.height), 1f)
                                drawLine(Color.White.copy(alpha = 0.07f), Offset(0f, cy), Offset(size.width, cy), 1f)
                            }
                            CustomVectorIconCanvas(
                                icon = previewCustomizedIcon,
                                tint = resolvedIconTint,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(18.dp)
                            )
                            Text(
                                text = "Auto Refined",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.accent,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 6.dp)
                            )
                        }
                    }

                    // Drawing Tools Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StudioToolChip(
                            label = "Pen",
                            icon = Icons.Outlined.Edit,
                            selected = activeTool == DrawTool.PEN,
                            onClick = { activeTool = DrawTool.PEN },
                            modifier = Modifier.weight(1f)
                        )
                        StudioToolChip(
                            label = "Eraser",
                            icon = Icons.Outlined.CleaningServices,
                            selected = activeTool == DrawTool.ERASER,
                            onClick = { activeTool = DrawTool.ERASER },
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            modifier = Modifier
                                .weight(1.2f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.accent)
                                .clickable {
                                    runAutoFix()
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                .padding(vertical = 10.dp, horizontal = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Auto Fix",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onAccent,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Auto-Straighten & Auto-Connect Switch Row (ON by default)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(13.dp))
                            .background(colors.surface.copy(alpha = 0.72f))
                            .border(
                                width = 1.dp,
                                color = if (autoStraightenAndConnect) colors.accent.copy(alpha = 0.45f) else colors.borderSubtle,
                                shape = RoundedCornerShape(13.dp)
                            )
                            .clickable { autoStraightenAndConnect = !autoStraightenAndConnect }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Straighten,
                            contentDescription = null,
                            tint = if (autoStraightenAndConnect) colors.accent else colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-Straighten & Connect Lines",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Straightens crooked lines, trims overshoots & welds gaps",
                                fontSize = 10.5.sp,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = autoStraightenAndConnect,
                            onCheckedChange = { autoStraightenAndConnect = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colors.onAccent,
                                checkedTrackColor = colors.accent,
                                uncheckedThumbColor = colors.textSecondary,
                                uncheckedTrackColor = colors.surfaceHigh
                            )
                        )
                    }

                    if (statusNotice != null) {
                        Text(
                            text = statusNotice!!,
                            fontSize = 11.5.sp,
                            color = colors.accent,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // 2. AI Auto-Fix Refined Results (12 Variations Grid)
            if (generatedVariations.isNotEmpty()) {
                item(key = "variations_12") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .kestrelCrystalGlass(cornerRadius = 20.dp)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "2. Auto-Refined Designs (${generatedVariations.size} Variations)",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Tap any refined design to select and fine-tune it",
                            fontSize = 11.5.sp,
                            color = colors.textSecondary
                        )
                        generatedVariations.chunked(4).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEach { variant ->
                                    val isChosen = selectedIcon.id == variant.id
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (isChosen) colors.accent.copy(alpha = 0.16f) else colors.surface.copy(alpha = 0.72f))
                                            .border(
                                                if (isChosen) 1.5.dp else 1.dp,
                                                if (isChosen) colors.accent else colors.borderSubtle,
                                                RoundedCornerShape(14.dp)
                                            )
                                            .clickable { selectedIcon = variant }
                                            .padding(vertical = 10.dp, horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        CustomVectorIconCanvas(
                                            icon = variant,
                                            tint = if (isChosen) colors.accent else resolvedIconTint,
                                            modifier = Modifier.size(30.dp)
                                        )
                                        Text(
                                            text = variant.style.displayName,
                                            fontSize = 9.5.sp,
                                            color = if (isChosen) colors.accent else colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Fine-Tune Selected Icon (Styles, Color, Stroke Width, End Cap, Sizes)
            item(key = "customize_selected") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .kestrelCrystalGlass(cornerRadius = 20.dp)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("3. Select Style & Customize", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)

                    // Style Preset Pills
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickStyleFilters.forEach { preset ->
                            val selected = activeStyleFilter == preset
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) colors.accent else colors.surfaceHigh)
                                    .clickable {
                                        activeStyleFilter = preset
                                        selectedIcon = IconGeometryEngine.applyStylePreset(selectedIcon, preset)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = preset.displayName,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) colors.onAccent else colors.textPrimary
                                )
                            }
                        }
                    }

                    // Color Swatches
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StudioColorSwatches.forEach { hex ->
                            val swatch = parseAccentHex(hex, Color.White)
                            val active = iconColorHex.equals(hex, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(if (active) 2.5.dp else 1.dp, if (active) colors.accent else colors.borderStrong, CircleShape)
                                    .clickable { iconColorHex = hex },
                                contentAlignment = Alignment.Center
                            ) {
                                if (active) {
                                    Icon(
                                        Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = if (swatch == Color.White) Color.Black else Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Stroke Width Slider with - / + buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Stroke", fontSize = 12.5.sp, color = colors.textSecondary)
                        IconButton(
                            onClick = { strokeWidthDp = (strokeWidthDp - 0.3f).coerceAtLeast(1.0f) },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Outlined.Remove, contentDescription = "Thinner", tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                        }
                        Slider(
                            value = strokeWidthDp,
                            onValueChange = { strokeWidthDp = it },
                            valueRange = 1.0f..6.0f,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = colors.accent,
                                activeTrackColor = colors.accent,
                                inactiveTrackColor = colors.surfaceHigh
                            )
                        )
                        IconButton(
                            onClick = { strokeWidthDp = (strokeWidthDp + 0.3f).coerceAtMost(6.0f) },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Thicker", tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                        }
                        Text("${String.format("%.1f", strokeWidthDp)}dp", fontSize = 12.sp, color = colors.accent, fontWeight = FontWeight.SemiBold)
                    }

                    // End Cap Style
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconStrokeCapStyle.entries.forEach { cap ->
                            val selected = capStyle == cap
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.accent.copy(alpha = 0.16f) else colors.surface)
                                    .border(1.dp, if (selected) colors.accent else colors.borderSubtle, RoundedCornerShape(10.dp))
                                    .clickable { capStyle = cap }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(cap.displayName, fontSize = 12.sp, color = if (selected) colors.accent else colors.textPrimary)
                            }
                        }
                    }

                    // Size Preview Cards (Small 24, Medium 48, Large 96, XL 128)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Small" to 24, "Medium" to 48, "Large" to 96, "XL" to 128).forEach { (label, px) ->
                            val selected = selectedSizeDp == px
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) colors.accent.copy(alpha = 0.15f) else colors.surface)
                                    .border(1.dp, if (selected) colors.accent else colors.borderSubtle, RoundedCornerShape(12.dp))
                                    .clickable { selectedSizeDp = px }
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                CustomVectorIconCanvas(
                                    icon = previewCustomizedIcon,
                                    tint = if (selected) colors.accent else resolvedIconTint,
                                    modifier = Modifier.size(
                                        when (px) {
                                            24 -> 16.dp
                                            48 -> 22.dp
                                            96 -> 28.dp
                                            else -> 32.dp
                                        }
                                    )
                                )
                                Text(label, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                                Text("${px}px", fontSize = 9.5.sp, color = colors.textSecondary)
                            }
                        }
                    }
                }
            }

            // 4. Default Icon Library with Categories & Search
            item(key = "default_library") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .kestrelCrystalGlass(cornerRadius = 20.dp)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("4. Or Choose From Default Icon Library", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    OutlinedTextField(
                        value = librarySearchQuery,
                        onValueChange = { librarySearchQuery = it },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.textSecondary) },
                        placeholder = { Text("Search server, volume, play, cloud...", fontSize = 13.sp, color = colors.textMuted) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DefaultIconLibrary.categories.forEach { cat ->
                            val selected = selectedCategory == cat
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.accent else colors.surfaceHigh)
                                    .clickable { selectedCategory = cat }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = cat,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (selected) colors.onAccent else colors.textPrimary
                                )
                            }
                        }
                    }

                    filteredLibrary.take(25).chunked(5).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { libIcon ->
                                val isPicked = selectedIcon.id == libIcon.id
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isPicked) colors.accent.copy(alpha = 0.16f) else colors.surface)
                                        .border(
                                            if (isPicked) 1.5.dp else 1.dp,
                                            if (isPicked) colors.accent else colors.borderSubtle,
                                            RoundedCornerShape(12.dp)
                                        )
                                        .clickable { selectedIcon = libIcon },
                                    contentAlignment = Alignment.Center
                                ) {
                                    CustomVectorIconCanvas(
                                        icon = libIcon,
                                        tint = if (isPicked) colors.accent else resolvedIconTint,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            repeat(5 - row.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // 5. Use This Icon For (Apply Anywhere)
            item(key = "apply_slots") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .kestrelCrystalGlass(cornerRadius = 20.dp)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("5. Use This Icon For", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlayerIconSlot.entries.forEach { slot ->
                            val selected = targetSlot == slot
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) colors.accent.copy(alpha = 0.18f) else colors.surface)
                                    .border(1.dp, if (selected) colors.accent else colors.borderSubtle, RoundedCornerShape(12.dp))
                                    .clickable { targetSlot = slot }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = defaultMaterialIconFor(slot),
                                    contentDescription = null,
                                    tint = if (selected) colors.accent else colors.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = slot.displayName,
                                    fontSize = 12.sp,
                                    color = if (selected) colors.accent else colors.textPrimary,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }

                    // Export Icon Pack JSON + Reset All
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceHigh)
                                .clickable {
                                    val exportJson = Json.encodeToString(
                                        CustomIconPackExport(
                                            icons = currentCustomization.customIcons + (targetSlot to previewCustomizedIcon),
                                            positions = currentCustomization.customIconPositions
                                        )
                                    )
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Kestrel Icon Pack", exportJson))
                                    statusNotice = "Icon pack JSON copied to clipboard"
                                }
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export Icon Pack", fontSize = 12.sp, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.statusErrorDim)
                                .clickable {
                                    onResetAllIcons()
                                    statusNotice = "All player icons reset to default"
                                }
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, tint = colors.statusError, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reset All Icons", fontSize = 12.sp, color = colors.statusError, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Sticky Save & Apply CTA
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
                    onSaveIconToSlot(targetSlot, previewCustomizedIcon)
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
                Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Save & Apply to ${targetSlot.displayName}",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun StudioToolChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.accent.copy(alpha = 0.16f) else colors.surface)
            .border(1.dp, if (selected) colors.accent else colors.borderSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = if (selected) colors.accent else colors.textPrimary, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) colors.accent else colors.textPrimary,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawVectorPolyline(
    points: List<VectorPoint>,
    width: Float,
    height: Float,
    color: Color,
    stroke: Stroke
) {
    if (points.size < 2) return
    val path = Path().apply {
        moveTo(points.first().x * width, points.first().y * height)
        for (i in 1 until points.size) {
            lineTo(points[i].x * width, points[i].y * height)
        }
    }
    drawPath(path = path, color = color, style = stroke)
}

private fun eraseNearestStroke(
    strokes: MutableList<CustomVectorStroke>,
    nx: Float,
    ny: Float
): Boolean {
    val hitIndex = strokes.indexOfLast { stroke ->
        stroke.points.any { p -> hypot(p.x - nx, p.y - ny) < 0.065f }
    }
    return if (hitIndex >= 0) {
        strokes.removeAt(hitIndex)
        true
    } else {
        false
    }
}
