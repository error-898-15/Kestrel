// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import coil3.compose.AsyncImage
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val LiquidDockInnerPad = 5.dp
private val LiquidDockExpandedHeight = 56.dp
private val LiquidDockShrunkHeight = 44.dp
private val LiquidDockMaxWidth = 336.dp

/**
 * Sleek icon-only Floating "Liquid Glass" navigation bar (phone only) engineered for 160Hz:
 *
 * - Compact non-full-width glass capsule ([LiquidDockMaxWidth], icons only — zero cluttered text
 *   labels!) matching the iOS 26 Liquid Glass Mockup proportions.
 * - Glossy **Black Liquid Glass** capsule lens nested CLEANLY INSIDE the bar (never overflowing
 *   awkwardly outside the capsule rim), with top-left specular crescent, bottom caustic glow,
 *   and crisp silver-white liquid rim.
 * - Continuous sub-pixel finger sliding AND high-refresh-rate spring glide with velocity-driven
 *   liquid stretch, touch lift, haptic ticks, and live icon proximity magnification.
 * - Smoothly compacts (shorter, narrower, sitting lower) when scrolling down a catalog list,
 *   and smoothly expands back up when scrolling up.
 */
@Composable
fun LiquidGlassDock(
    items: List<GlassDockItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    shrunk: Boolean,
    backdrop: GlassBackdrop,
    config: LiquidGlassUiConfig,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val light = KestrelTheme.colors.isLightTheme
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val count = items.size
    val currentSelected by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)

    // 0f = expanded pill (scrolled up / top), 1f = sleek compact lower pill (scrolled down)
    val shrink by animateFloatAsState(
        targetValue = if (shrunk) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 540f),
        label = "liquidDockShrink"
    )
    val dockHeight = lerp(LiquidDockExpandedHeight, LiquidDockShrunkHeight, shrink)
    val widthFraction = 1f - 0.18f * shrink
    val bottomOffset = lerp(14.dp, 6.dp, shrink)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = bottomOffset),
        contentAlignment = Alignment.BottomCenter
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = LiquidDockMaxWidth)
                .fillMaxWidth(widthFraction)
                .height(dockHeight)
        ) {
            val padPx = with(density) { LiquidDockInnerPad.toPx() }
            val lensInsetPx = with(density) { 4.dp.toPx() }

            val lensStart = remember { Animatable(0f) }
            val lensEnd = remember { Animatable(1f) }
            var placed by remember { mutableStateOf(false) }
            var isDragging by remember { mutableStateOf(false) }
            var lastDragSlot by remember { mutableIntStateOf(-1) }
            var dragVelocityStretch by remember { mutableFloatStateOf(0f) }

            val pressLift by animateFloatAsState(
                targetValue = if (isDragging) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.70f, stiffness = 920f),
                label = "liquidDockPressLift"
            )
            val lensAlpha by animateFloatAsState(
                targetValue = if (isDragging || selectedIndex in items.indices) 1f else 0f,
                animationSpec = tween(durationMillis = 150),
                label = "liquidDockLensAlpha"
            )

            LaunchedEffect(selectedIndex, isDragging) {
                if (isDragging) return@LaunchedEffect
                if (selectedIndex !in items.indices) return@LaunchedEffect
                val ts = selectedIndex.toFloat()
                val te = ts + 1f
                if (!placed) {
                    lensStart.snapTo(ts)
                    lensEnd.snapTo(te)
                    placed = true
                    return@LaunchedEffect
                }
                val movingRight = ts > lensStart.value
                val leadSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 1550f)
                val trailSpring = spring<Float>(dampingRatio = 0.78f, stiffness = 560f)
                coroutineScope {
                    launch { lensStart.animateTo(ts, if (movingRight) trailSpring else leadSpring) }
                    launch { lensEnd.animateTo(te, if (movingRight) leadSpring else trailSpring) }
                }
            }

            val liveCenterSlot = ((lensStart.value + lensEnd.value) * 0.5f - 0.5f)
                .coerceIn(0f, (count - 1).toFloat())

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(count) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                val slotW = ((size.width - padPx * 2f) / count).coerceAtLeast(1f)
                                val rawSlot = ((offset.x - padPx) / slotW - 0.5f)
                                    .coerceIn(0f, (count - 1).toFloat())
                                isDragging = true
                                dragVelocityStretch = 0f
                                lastDragSlot = rawSlot.roundToInt().coerceIn(0, count - 1)
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch {
                                    lensStart.snapTo(rawSlot)
                                    lensEnd.snapTo(rawSlot + 1f)
                                    placed = true
                                }
                            },
                            onDragEnd = {
                                val target = (((lensStart.value + lensEnd.value) * 0.5f) - 0.5f)
                                    .roundToInt()
                                    .coerceIn(0, count - 1)
                                isDragging = false
                                dragVelocityStretch = 0f
                                lastDragSlot = -1
                                if (target != currentSelected) {
                                    currentOnSelect(target)
                                } else {
                                    val ts = target.toFloat()
                                    val te = ts + 1f
                                    scope.launch {
                                        val settle = spring<Float>(dampingRatio = 0.72f, stiffness = 820f)
                                        coroutineScope {
                                            launch { lensStart.animateTo(ts, settle) }
                                            launch { lensEnd.animateTo(te, settle) }
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                isDragging = false
                                dragVelocityStretch = 0f
                                lastDragSlot = -1
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                val slotW = ((size.width - padPx * 2f) / count).coerceAtLeast(1f)
                                val rawSlot = ((change.position.x - padPx) / slotW - 0.5f)
                                    .coerceIn(0f, (count - 1).toFloat())
                                val velocityStretch = (abs(dragAmount) / (slotW * 0.45f)).coerceIn(0f, 0.36f)
                                dragVelocityStretch = dragVelocityStretch * 0.65f + velocityStretch * 0.35f

                                val halfExtra = dragVelocityStretch * 0.40f
                                val stretchedStart = (rawSlot - halfExtra).coerceAtLeast(0f)
                                val stretchedEnd = (rawSlot + 1f + halfExtra).coerceAtMost(count.toFloat())

                                scope.launch {
                                    lensStart.snapTo(stretchedStart)
                                    lensEnd.snapTo(stretchedEnd)
                                }

                                val hoveredIdx = rawSlot.roundToInt().coerceIn(0, count - 1)
                                if (hoveredIdx != lastDragSlot) {
                                    lastDragSlot = hoveredIdx
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                change.consume()
                            }
                        )
                    }
            ) {
                // 1) Frosted Liquid Glass capsule body
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .liquidGlassSurface(
                            cornerRadius = 32.dp,
                            elevated = true,
                            backdrop = backdrop,
                            config = config,
                            bar = true
                        )
                )

                // 2) Glossy Black Liquid Glass lens cleanly NESTED INSIDE the bar capsule
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val a = lensAlpha
                            if (a <= 0.01f) return@drawBehind
                            val slot = ((size.width - padPx * 2f) / count).coerceAtLeast(1f)

                            // Stays strictly inside the bar with a clean 4dp inner margin
                            val maxInnerH = (size.height - lensInsetPx * 2f).coerceAtLeast(1f)
                            val span = (lensEnd.value - lensStart.value) * slot
                            val centre = padPx + (lensStart.value + lensEnd.value) * 0.5f * slot

                            val travelExtra = (span - slot).coerceAtLeast(0f)
                            val baseWidth = maxOf(maxInnerH * 1.12f, slot * 0.96f) * (1f + 0.04f * pressLift)
                            val width = (baseWidth + travelExtra * 0.85f)
                                .coerceAtMost(size.width - lensInsetPx * 2f)
                            val stretchRatio = (travelExtra / slot).coerceIn(0f, 1.2f)
                            val h = (maxInnerH * (1f - 0.05f * stretchRatio))
                                .coerceAtMost(maxInnerH)

                            val l = (centre - width / 2f).coerceIn(
                                lensInsetPx,
                                (size.width - width - lensInsetPx).coerceAtLeast(lensInsetPx)
                            )
                            val r = l + width
                            val top = (size.height - h) / 2f
                            val corner = CornerRadius(h / 2f, h / 2f)

                            // Soft inner depth shadow
                            drawRoundRect(
                                color = Color.Black.copy(alpha = (0.28f + 0.06f * pressLift) * a),
                                topLeft = Offset(l, top + 1.5.dp.toPx()),
                                size = Size(width, h),
                                cornerRadius = corner
                            )

                            // Deep Obsidian Black Smoked-Glass Body (translucent glossy pill)
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.00f to Color(0xFF313744).copy(alpha = (if (light) 0.74f else 0.82f) * a),
                                        0.30f to Color(0xFF10131A).copy(alpha = (if (light) 0.78f else 0.86f) * a),
                                        0.72f to Color(0xFF06080C).copy(alpha = (if (light) 0.76f else 0.84f) * a),
                                        1.00f to Color(0xFF1C212C).copy(alpha = (if (light) 0.74f else 0.82f) * a)
                                    ),
                                    startY = top,
                                    endY = top + h
                                ),
                                topLeft = Offset(l, top),
                                size = Size(width, h),
                                cornerRadius = corner
                            )

                            // Top-left glossy specular dome sheen
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = (0.32f + 0.08f * pressLift) * a),
                                        Color.White.copy(alpha = 0.06f * a),
                                        Color.Transparent
                                    ),
                                    startY = top + h * 0.04f,
                                    endY = top + h * 0.46f
                                ),
                                topLeft = Offset(l + width * 0.10f, top + h * 0.05f),
                                size = Size(width * 0.80f, h * 0.36f),
                                cornerRadius = CornerRadius(h * 0.18f, h * 0.18f)
                            )

                            // Bottom inner caustic reflection
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.00f to Color.Transparent,
                                        0.64f to Color.Transparent,
                                        1.00f to Color.White.copy(alpha = 0.20f * a)
                                    ),
                                    startY = top,
                                    endY = top + h
                                ),
                                topLeft = Offset(l, top),
                                size = Size(width, h),
                                cornerRadius = corner
                            )

                            // Crisp silver-white liquid rim
                            val rimPx = 1.25.dp.toPx()
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.88f * a),
                                        Color.White.copy(alpha = 0.14f * a),
                                        Color.White.copy(alpha = 0.09f * a),
                                        Color.White.copy(alpha = 0.62f * a)
                                    ),
                                    start = Offset(l, top),
                                    end = Offset(r, top + h)
                                ),
                                topLeft = Offset(l + rimPx / 2f, top + rimPx / 2f),
                                size = Size((width - rimPx).coerceAtLeast(0f), (h - rimPx).coerceAtLeast(0f)),
                                cornerRadius = CornerRadius(((h - rimPx) / 2f).coerceAtLeast(0f)),
                                style = Stroke(width = rimPx)
                            )
                        }
                )

                // 3) Clean icon-only interactive tab buttons (no text names!)
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = LiquidDockInnerPad),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items.forEachIndexed { index, item ->
                        val focusWeight = if (lensAlpha > 0.05f) {
                            (1f - abs(liveCenterSlot - index)).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val isActive = if (isDragging) {
                            index == liveCenterSlot.roundToInt()
                        } else {
                            index == selectedIndex
                        }
                        LiquidDockIconButton(
                            item = item,
                            selected = isActive,
                            focusWeight = focusWeight,
                            light = light,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            onClick = {
                                if (index != selectedIndex) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onSelect(index)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidDockIconButton(
    item: GlassDockItem,
    selected: Boolean,
    focusWeight: Float,
    light: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val idleColor = if (light) Color(0xFF2E3340) else Color(0xCCFFFFFF)
    val tint = lerpColor(idleColor, Color.White, focusWeight)
    val iconScale = 1f + 0.14f * focusWeight
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .semantics(mergeDescendants = true) {
                this.selected = selected
                contentDescription = item.label
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (!item.profileAvatarUrl.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
                    .clip(CircleShape)
                    .border(
                        width = if (focusWeight > 0.5f) 1.8.dp else 1.1.dp,
                        color = lerpColor(Color.White.copy(alpha = 0.52f), Color.White, focusWeight),
                        shape = CircleShape
                    )
            ) {
                AsyncImage(
                    model = rememberKestrelImageRequest(item.profileAvatarUrl, emptyMap(), 72, 72),
                    contentDescription = item.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            }
        } else {
            Icon(
                imageVector = if (focusWeight > 0.45f) item.selectedIcon else item.icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .size(23.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
            )
        }
    }
}
