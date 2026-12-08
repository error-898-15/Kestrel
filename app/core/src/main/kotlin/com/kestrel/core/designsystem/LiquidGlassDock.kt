// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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

private val LiquidDockInnerPad = 6.dp
private val LiquidDockExpandedHeight = 70.dp
private val LiquidDockShrunkHeight = 46.dp

/**
 * Floating "Liquid Glass" navigation bar (phone only).
 *
 * - real blurred glass body ([liquidGlassSurface], blur strength = Liquid Glass slider),
 * - a big black glass lens that is taller than the bar and slides (elastic, spring driven) to the
 *   selected tab; the lens can also be dragged with a finger,
 * - not full width; when [shrunk] is true (list scrolled down) the bar becomes a smaller, labelless
 *   pill that sits lower, and grows back when [shrunk] is false (scrolled up).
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
    val count = items.size
    val currentSelected by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)

    // 0f = fully grown, 1f = shrunk
    val shrink by animateFloatAsState(
        targetValue = if (shrunk) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
        label = "liquidDockShrink"
    )
    val dockHeight = lerp(LiquidDockExpandedHeight, LiquidDockShrunkHeight, shrink)
    val widthFraction = 1f - 0.22f * shrink
    val labelAlpha = (1f - shrink * 1.7f).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth(widthFraction)
                .height(dockHeight)
        ) {
            val totalPx = with(density) { maxWidth.toPx() }
            val padPx = with(density) { LiquidDockInnerPad.toPx() }
            val slotPx = ((totalPx - padPx * 2f) / count).coerceAtLeast(1f)

            // Lens position is stored in "slot units" so it stays correct while the bar resizes.
            val lensStart = remember { Animatable(0f) }
            val lensEnd = remember { Animatable(1f) }
            var placed by remember { mutableStateOf(false) }
            var dragIndex by remember { mutableIntStateOf(-1) }
            val targetIndex = if (dragIndex in items.indices) dragIndex else selectedIndex
            val lensAlpha by animateFloatAsState(
                targetValue = if (targetIndex in items.indices) 1f else 0f,
                animationSpec = tween(durationMillis = 160),
                label = "liquidDockLensAlpha"
            )

            LaunchedEffect(targetIndex) {
                if (targetIndex !in items.indices) return@LaunchedEffect
                val ts = targetIndex.toFloat()
                val te = ts + 1f
                if (!placed) {
                    lensStart.snapTo(ts)
                    lensEnd.snapTo(te)
                    placed = true
                    return@LaunchedEffect
                }
                val movingRight = ts > lensStart.value
                val fast = spring<Float>(dampingRatio = 0.78f, stiffness = 1400f)
                val slow = spring<Float>(dampingRatio = 0.86f, stiffness = 520f)
                coroutineScope {
                    launch { lensStart.animateTo(ts, if (movingRight) slow else fast) }
                    launch { lensEnd.animateTo(te, if (movingRight) fast else slow) }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(count) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                val slot = ((size.width - padPx * 2f) / count).coerceAtLeast(1f)
                                dragIndex = ((offset.x - padPx) / slot).toInt().coerceIn(0, count - 1)
                            },
                            onDragEnd = {
                                val picked = dragIndex
                                dragIndex = -1
                                if (picked in 0 until count && picked != currentSelected) {
                                    currentOnSelect(picked)
                                }
                            },
                            onDragCancel = { dragIndex = -1 },
                            onHorizontalDrag = { change, _ ->
                                val slot = ((size.width - padPx * 2f) / count).coerceAtLeast(1f)
                                val idx = ((change.position.x - padPx) / slot).toInt().coerceIn(0, count - 1)
                                if (idx != dragIndex) {
                                    dragIndex = idx
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                change.consume()
                            }
                        )
                    }
            ) {
                // 1) Glass body (blurred backdrop + tint + rim)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .liquidGlassSurface(
                            cornerRadius = 40.dp,
                            elevated = true,
                            backdrop = backdrop,
                            config = config,
                            bar = true
                        )
                )

                // 2) Big black glass lens (taller than the bar, slides to the selected tab)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val a = lensAlpha
                            if (a <= 0.01f) return@drawBehind
                            val slot = ((size.width - padPx * 2f) / count).coerceAtLeast(1f)
                            val inset = 3.dp.toPx()
                            val grow = 4.dp.toPx()
                            val l = padPx + lensStart.value * slot + inset - grow
                            val r = padPx + lensEnd.value * slot - inset + grow
                            val width = (r - l).coerceAtLeast(1f)
                            val overflow = lerp(7.dp, 2.dp, shrink).toPx()
                            val baseH = size.height + overflow * 2f
                            val rest = (slot - inset * 2f + grow * 2f).coerceAtLeast(1f)
                            val stretch = ((width - rest) / rest).coerceIn(0f, 1.2f)
                            val h = baseH * (1f - 0.08f * stretch)
                            val top = (size.height - h) / 2f
                            val corner = CornerRadius(h / 2f, h / 2f)
                            val fillAlpha = if (light) 0.80f else 0.90f

                            // soft ground shadow
                            drawRoundRect(
                                color = Color.Black.copy(alpha = 0.22f * a),
                                topLeft = Offset(l - 1.dp.toPx(), top + 3.dp.toPx()),
                                size = Size(width + 2.dp.toPx(), h),
                                cornerRadius = corner
                            )
                            // black smoked glass body
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFF2B2E37).copy(alpha = fillAlpha * a),
                                        Color(0xFF0B0C10).copy(alpha = fillAlpha * a),
                                        Color(0xFF14161C).copy(alpha = fillAlpha * a)
                                    ),
                                    startY = top,
                                    endY = top + h
                                ),
                                topLeft = Offset(l, top),
                                size = Size(width, h),
                                cornerRadius = corner
                            )
                            // top sheen
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.26f * a),
                                        Color.Transparent
                                    ),
                                    startY = top,
                                    endY = top + h * 0.55f
                                ),
                                topLeft = Offset(l, top),
                                size = Size(width, h),
                                cornerRadius = corner
                            )
                            // bright refractive rim
                            val rimPx = 1.4.dp.toPx()
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.90f * a),
                                        Color.White.copy(alpha = 0.10f * a),
                                        Color.White.copy(alpha = 0.08f * a),
                                        Color.White.copy(alpha = 0.60f * a)
                                    ),
                                    start = Offset(l, top),
                                    end = Offset(r, top + h)
                                ),
                                topLeft = Offset(l + rimPx / 2f, top + rimPx / 2f),
                                size = Size((width - rimPx).coerceAtLeast(0f), (h - rimPx).coerceAtLeast(0f)),
                                cornerRadius = CornerRadius((h - rimPx) / 2f),
                                style = Stroke(width = rimPx)
                            )
                        }
                )

                // 3) Icons + labels
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = LiquidDockInnerPad),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items.forEachIndexed { index, item ->
                        LiquidDockItemButton(
                            item = item,
                            selected = index == targetIndex,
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
    labelAlpha: Float,
    light: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val idleColor = if (light) Color(0xFF3E424F) else Color(0xE6FFFFFF)
    val tint by animateColorAsState(
        targetValue = if (selected) Color.White else idleColor,
        animationSpec = tween(durationMillis = 160),
        label = "liquidDockIconTint"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.10f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
        label = "liquidDockIconScale"
    )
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
                    .size(25.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
                    .clip(CircleShape)
                    .border(
                        width = if (selected) 2.dp else 1.2.dp,
                        color = if (selected) Color.White else Color.White.copy(alpha = 0.55f),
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
                imageVector = if (selected) item.selectedIcon else item.icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
            )
        }
        if (labelAlpha > 0.02f) {
            Box(
                modifier = Modifier
                    .height(14.dp * labelAlpha)
                    .graphicsLayer { alpha = labelAlpha },
                contentAlignment = Alignment.TopCenter
            ) {
                Text(
                    text = item.label,
                    color = tint,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}
