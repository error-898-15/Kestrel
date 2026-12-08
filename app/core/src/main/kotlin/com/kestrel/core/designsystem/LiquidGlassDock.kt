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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val LiquidDockInnerPad = 6.dp
private val LiquidDockExpandedHeight = 66.dp
private val LiquidDockShrunkHeight = 46.dp
private val LiquidDockMaxWidth = 352.dp

/**
 * Floating "Liquid Glass" navigation bar (phone only) engineered for 120Hz–160Hz fluidity:
 *
 * - Sleek non-full-width floating pill ([LiquidDockMaxWidth]) with real blurred glass body
 *   controlled by the App Customize Liquid Glass blur level.
 * - Large, prominent 3D glossy **Black Liquid Glass** lens orb (slightly taller than the bar at
 *   rest, just like iMessage / iOS 26 liquid glass) with curved top-left specular sheen, bottom
 *   caustic glow, and bright refractive rim.
 * - Continuous sub-pixel finger sliding AND high-refresh-rate spring gliding with velocity-driven
 *   liquid droplet stretch, touch lift, and live icon proximity magnification.
 * - Smoothly compacts (shorter, narrower, labelless, and lower) when scrolling down a catalog list,
 *   and expands smoothly back up when scrolling up.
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

    // 0f = fully expanded (scrolled up / top), 1f = compact lower pill (scrolled down)
    val shrink by animateFloatAsState(
        targetValue = if (shrunk) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 540f),
        label = "liquidDockShrink"
    )
    val dockHeight = lerp(LiquidDockExpandedHeight, LiquidDockShrunkHeight, shrink)
    val widthFraction = 1f - 0.24f * shrink
    val labelAlpha = (1f - shrink * 1.85f).coerceIn(0f, 1f)
    val bottomOffset = lerp(14.dp, 6.dp, shrink)

    // Extra vertical headroom around the bar so the big Black Glass lens orb can rise cleanly
    // above and below the bar without ever getting clipped.
    val orbOverflow = lerp(6.dp, 3.dp, shrink)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = 22.dp, bottom = bottomOffset),
        contentAlignment = Alignment.BottomCenter
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = LiquidDockMaxWidth)
                .fillMaxWidth(widthFraction)
                .height(dockHeight + orbOverflow * 2)
        ) {
            val padPx = with(density) { LiquidDockInnerPad.toPx() }
            val overflowPx = with(density) { orbOverflow.toPx() }

            // Lens leading & trailing edges in continuous slot units (0f..count.toFloat()).
            // Using dual Animatables gives authentic 160Hz asymmetric liquid-droplet stretch
            // when tapping tabs AND continuous pixel-locked finger tracking when scrubbing.
            val lensStart = remember { Animatable(0f) }
            val lensEnd = remember { Animatable(1f) }
            var placed by remember { mutableStateOf(false) }
            var isDragging by remember { mutableStateOf(false) }
            var lastDragSlot by remember { mutableIntStateOf(-1) }
            var dragVelocityStretch by remember { mutableFloatStateOf(0f) }

            val pressLift by animateFloatAsState(
                targetValue = if (isDragging) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 920f),
                label = "liquidDockPressLift"
            )
            val lensAlpha by animateFloatAsState(
                targetValue = if (isDragging || selectedIndex in items.indices) 1f else 0f,
                animationSpec = tween(durationMillis = 150),
                label = "liquidDockLensAlpha"
            )

            // Smooth 160Hz liquid spring glide when tapping tabs or returning from drag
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
                // Asymmetric high-stiffness leading edge + fluid trailing edge = 160Hz liquid glide
                val leadSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 1550f)
                val trailSpring = spring<Float>(dampingRatio = 0.78f, stiffness = 560f)
                coroutineScope {
                    launch { lensStart.animateTo(ts, if (movingRight) trailSpring else leadSpring) }
                    launch { lensEnd.animateTo(te, if (movingRight) leadSpring else trailSpring) }
                }
            }

            // Continuous center slot position (0f..count-1) for real-time icon proximity glow
            val liveCenterSlot = ((lensStart.value + lensEnd.value) * 0.5f - 0.5f)
                .coerceIn(0f, (count - 1).toFloat())

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { clip = false }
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
                                    // Snap cleanly back to the current tab center with liquid spring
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
                                val velocityStretch = (abs(dragAmount) / (slotW * 0.45f)).coerceIn(0f, 0.42f)
                                dragVelocityStretch = dragVelocityStretch * 0.65f + velocityStretch * 0.35f

                                // Elastic directional stretch while finger slides across the glass bar
                                val halfExtra = dragVelocityStretch * 0.45f
                                val stretchedStart = (rawSlot - halfExtra).coerceAtLeast(-0.14f)
                                val stretchedEnd = (rawSlot + 1f + halfExtra).coerceAtMost(count + 0.14f)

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
                // 1) Frosted Liquid Glass pill body (centered vertically inside overflow container)
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .height(dockHeight)
                        .liquidGlassSurface(
                            cornerRadius = 40.dp,
                            elevated = true,
                            backdrop = backdrop,
                            config = config,
                            bar = true
                        )
                )

                // 2) Large glossy 3D Black Liquid Glass Lens Orb (slides at 160Hz, stretches dynamically,
                //    and rises slightly taller than the glass bar at rest just like iOS / iMessage)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { clip = false }
                        .drawBehind {
                            val a = lensAlpha
                            if (a <= 0.01f) return@drawBehind
                            val barH = (size.height - overflowPx * 2f).coerceAtLeast(1f)
                            val slot = ((size.width - padPx * 2f) / count).coerceAtLeast(1f)

                            // Prominent big Black Glass orb: 1.15x bar height when expanded, 1.12x when compact
                            val baseOrbDiameter = barH * (1.15f - 0.03f * shrink) * (1f + 0.07f * pressLift)
                            val span = (lensEnd.value - lensStart.value) * slot
                            val centre = padPx + (lensStart.value + lensEnd.value) * 0.5f * slot

                            // Dynamic liquid stretch while travelling or finger-scrubbing
                            val travelExtra = (span - slot).coerceAtLeast(0f)
                            val minPillWidth = maxOf(baseOrbDiameter, slot * 0.96f)
                            val width = minPillWidth + travelExtra * 0.92f
                            val stretchRatio = (travelExtra / slot).coerceIn(0f, 1.25f)
                            val h = baseOrbDiameter * (1f - 0.075f * stretchRatio)

                            val l = (centre - width / 2f).coerceIn(
                                -overflowPx * 0.65f,
                                size.width - width + overflowPx * 0.65f
                            )
                            val r = l + width
                            val top = (size.height - h) / 2f
                            val corner = CornerRadius(h / 2f, h / 2f)

                            // 2a. Deep ambient shadow grounding the raised Black Glass lens
                            drawRoundRect(
                                color = Color.Black.copy(alpha = (0.34f + 0.08f * pressLift) * a),
                                topLeft = Offset(l - 1.dp.toPx(), top + 3.dp.toPx()),
                                size = Size(width + 2.dp.toPx(), h),
                                cornerRadius = corner
                            )

                            // 2b. Deep Obsidian Black Smoked-Glass Body (glossy, translucent depth)
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.00f to Color(0xFF343944).copy(alpha = (if (light) 0.78f else 0.84f) * a),
                                        0.28f to Color(0xFF101218).copy(alpha = (if (light) 0.84f else 0.88f) * a),
                                        0.72f to Color(0xFF06070A).copy(alpha = (if (light) 0.82f else 0.86f) * a),
                                        1.00f to Color(0xFF1D212B).copy(alpha = (if (light) 0.80f else 0.85f) * a)
                                    ),
                                    startY = top,
                                    endY = top + h
                                ),
                                topLeft = Offset(l, top),
                                size = Size(width, h),
                                cornerRadius = corner
                            )

                            // 2c. Radial optical dome depth (bright glass crown + luminous bottom refraction)
                            drawRoundRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = (0.24f + 0.08f * pressLift) * a),
                                        Color.Transparent
                                    ),
                                    center = Offset(l + width * 0.34f, top + h * 0.16f),
                                    radius = maxOf(width, h) * 0.68f
                                ),
                                topLeft = Offset(l, top),
                                size = Size(width, h),
                                cornerRadius = corner
                            )

                            // 2d. Glossy upper specular crescent highlight (classic liquid glass dome glint)
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = (0.38f + 0.10f * pressLift) * a),
                                        Color.White.copy(alpha = 0.08f * a),
                                        Color.Transparent
                                    ),
                                    startY = top + h * 0.03f,
                                    endY = top + h * 0.44f
                                ),
                                topLeft = Offset(l + width * 0.12f, top + h * 0.04f),
                                size = Size(width * 0.76f, h * 0.38f),
                                cornerRadius = CornerRadius(h * 0.19f, h * 0.19f)
                            )

                            // 2e. Soft bottom internal caustic glow (glass thickness)
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.00f to Color.Transparent,
                                        0.62f to Color.Transparent,
                                        1.00f to Color.White.copy(alpha = 0.22f * a)
                                    ),
                                    startY = top,
                                    endY = top + h
                                ),
                                topLeft = Offset(l, top),
                                size = Size(width, h),
                                cornerRadius = corner
                            )

                            // 2f. High-contrast refractive liquid rim (bright 10-o'clock & 4-o'clock speculars)
                            val rimPx = (1.45f + 0.25f * pressLift).dp.toPx()
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.94f * a),
                                        Color.White.copy(alpha = 0.16f * a),
                                        Color.White.copy(alpha = 0.10f * a),
                                        Color.White.copy(alpha = 0.70f * a)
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

                // 3) Interactive icons + labels with live continuous lens-proximity illumination
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .height(dockHeight)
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
                        LiquidDockItemButton(
                            item = item,
                            selected = isActive,
                            focusWeight = focusWeight,
                            labelAlpha = labelAlpha,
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
private fun LiquidDockItemButton(
    item: GlassDockItem,
    selected: Boolean,
    focusWeight: Float,
    labelAlpha: Float,
    light: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val idleColor = if (light) Color(0xFF2E3340) else Color(0xD9FFFFFF)
    val tint = lerpColor(idleColor, Color.White, focusWeight)
    val iconScale = 1f + 0.15f * focusWeight
    val interaction = remember { MutableInteractionSource() }

    Column(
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
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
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
                        width = if (focusWeight > 0.5f) 2.dp else 1.2.dp,
                        color = lerpColor(Color.White.copy(alpha = 0.55f), Color.White, focusWeight),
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
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
            )
        }
        if (labelAlpha > 0.02f) {
            Box(
                modifier = Modifier
                    .height(13.dp * labelAlpha)
                    .graphicsLayer { alpha = labelAlpha },
                contentAlignment = Alignment.TopCenter
            ) {
                Text(
                    text = item.label,
                    color = tint,
                    fontSize = 9.5.sp,
                    lineHeight = 11.sp,
                    fontWeight = if (focusWeight > 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.padding(top = 1.5.dp)
                )
            }
        }
    }
}
