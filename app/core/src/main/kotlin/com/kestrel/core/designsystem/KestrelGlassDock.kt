// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------------------------
// Liquid-glass floating dock (icons only, no labels).
//
//  * Wide, translucent glass pill (a bit wider than the old bar, max 420dp).
//  * ONE glass "lens" slides between the icons. When it moves, its leading edge races ahead on a
//    stiff spring while the trailing edge lags on a softer spring, so the lens stretches and
//    squashes like a drop of liquid, then settles. Total travel time is ~0.2s, and because it is
//    a spring (not a fixed-duration tween) it always runs at the display's native refresh rate
//    (90 / 120 / 144 / 160 Hz).
//  * The lens position is read ONLY in the draw phase, so sliding never recomposes anything.
//  * Pass selectedIndex = -1 (e.g. on the Search screen) to hide the lens.
// ---------------------------------------------------------------------------------------------

@Immutable
data class GlassDockItem(
    val id: String,
    /** Used only for accessibility (TalkBack) - the dock itself never shows text. */
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon
)

private val DockHeight = 64.dp
private val DockInnerPadding = 6.dp
private val LensVerticalInset = 5.dp
private val LensHorizontalInset = 3.dp

@Composable
fun KestrelGlassDock(
    items: List<GlassDockItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = Color(0xFF2EE59D)
) {
    if (items.isEmpty()) return

    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val light = colors.isLightTheme
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val count = items.size

    val inactiveColor = if (light) Color(0xFF1B1B20).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.74f)
    val lensTop = if (light) Color.Black.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.26f)
    val lensBottom = if (light) Color.Black.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.11f)
    val lensRimTop = if (light) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.60f)
    val lensRimBottom = if (light) Color.Black.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.16f)

    BoxWithConstraints(
        modifier = modifier
            .padding(horizontal = 18.dp)
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .height(DockHeight)
    ) {
        val barWidthPx = with(density) { maxWidth.toPx() }
        val padPx = with(density) { DockInnerPadding.toPx() }
        val insetPx = with(density) { LensHorizontalInset.toPx() }
        val slotPx = ((barWidthPx - padPx * 2f) / count).coerceAtLeast(1f)

        // Left / right edge of the glass lens, animated separately => liquid stretch.
        val lensLeft = remember { Animatable(0f) }
        val lensRight = remember { Animatable(0f) }
        var placed by remember { mutableStateOf(false) }
        val lensAlpha by animateFloatAsState(
            targetValue = if (selectedIndex in 0 until count) 1f else 0f,
            animationSpec = tween(durationMillis = 160),
            label = "dockLensAlpha"
        )

        LaunchedEffect(selectedIndex, slotPx) {
            if (selectedIndex !in 0 until count) return@LaunchedEffect
            val targetLeft = padPx + selectedIndex * slotPx + insetPx
            val targetRight = padPx + (selectedIndex + 1) * slotPx - insetPx
            if (!placed) {
                lensLeft.snapTo(targetLeft)
                lensRight.snapTo(targetRight)
                placed = true
                return@LaunchedEffect
            }
            val movingRight = targetLeft > lensLeft.value
            val fast = spring<Float>(dampingRatio = 0.80f, stiffness = 1200f)
            val slow = spring<Float>(dampingRatio = 0.86f, stiffness = 460f)
            coroutineScope {
                launch { lensLeft.animateTo(targetLeft, if (movingRight) slow else fast) }
                launch { lensRight.animateTo(targetRight, if (movingRight) fast else slow) }
            }
        }

        val glassModifier = if (liquid.enabled) {
            Modifier.iosLiquidGlass(
                tokens = liquid,
                cornerRadius = DockHeight / 2,
                elevated = true
            )
        } else {
            Modifier.dockGlassFallback(light)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(glassModifier)
                .drawBehind {
                    val a = lensAlpha
                    if (a <= 0.01f) return@drawBehind
                    val l = lensLeft.value
                    val r = lensRight.value
                    val width = (r - l).coerceAtLeast(1f)
                    val restWidth = (slotPx - insetPx * 2f).coerceAtLeast(1f)
                    // 0 at rest, up to ~1 while the lens is stretched mid-slide.
                    val stretch = ((width - restWidth) / restWidth).coerceIn(0f, 1.2f)
                    val vInset = LensVerticalInset.toPx()
                    val h = (size.height - vInset * 2f) * (1f - 0.10f * stretch)
                    val top = (size.height - h) / 2f
                    val corner = CornerRadius(h / 2f, h / 2f)

                    // soft accent glow behind the lens
                    val glowPad = 3.dp.toPx()
                    drawRoundRect(
                        color = activeColor.copy(alpha = 0.10f * a),
                        topLeft = Offset(l - glowPad, top - glowPad),
                        size = Size(width + glowPad * 2f, h + glowPad * 2f),
                        cornerRadius = CornerRadius(h / 2f + glowPad)
                    )
                    // glass body
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                lensTop.copy(alpha = lensTop.alpha * a),
                                lensBottom.copy(alpha = lensBottom.alpha * a)
                            ),
                            startY = top,
                            endY = top + h
                        ),
                        topLeft = Offset(l, top),
                        size = Size(width, h),
                        cornerRadius = corner
                    )
                    // specular rim
                    val rim = 1.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                lensRimTop.copy(alpha = lensRimTop.alpha * a),
                                lensRimBottom.copy(alpha = lensRimBottom.alpha * a)
                            ),
                            startY = top,
                            endY = top + h
                        ),
                        topLeft = Offset(l + rim / 2f, top + rim / 2f),
                        size = Size(width - rim, h - rim),
                        cornerRadius = CornerRadius(h / 2f - rim / 2f),
                        style = Stroke(width = rim)
                    )
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = DockInnerPadding),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, item ->
                    DockItemButton(
                        item = item,
                        selected = index == selectedIndex,
                        activeColor = activeColor,
                        inactiveColor = inactiveColor,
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

@Composable
private fun DockItemButton(
    item: GlassDockItem,
    selected: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val tint by animateColorAsState(
        targetValue = if (selected) activeColor else inactiveColor,
        animationSpec = tween(durationMillis = 160),
        label = "dockIconTint"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.12f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
        label = "dockIconScale"
    )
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
        Icon(
            imageVector = if (selected) item.selectedIcon else item.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(25.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
        )
    }
}

/** Translucent glass pill used when no iOS Liquid Glass pack is active. Cached (no per-frame work). */
private fun Modifier.dockGlassFallback(light: Boolean): Modifier = this.drawWithCache {
    val w = size.width
    val h = size.height
    val r = h / 2f
    val base = if (light) Color(0xE8FFFFFF) else Color(0xC71A1B20)
    val sheen = Brush.verticalGradient(
        colors = listOf(
            if (light) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.16f),
            Color.Transparent
        ),
        startY = 0f,
        endY = h * 0.62f
    )
    val rim = Brush.verticalGradient(
        colors = if (light) {
            listOf(Color.White.copy(alpha = 0.95f), Color.Black.copy(alpha = 0.10f), Color.Black.copy(alpha = 0.16f))
        } else {
            listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.30f))
        },
        startY = 0f,
        endY = h
    )
    val strokePx = 1.1.dp.toPx()
    onDrawBehind {
        drawRoundRect(color = base, cornerRadius = CornerRadius(r, r))
        drawRoundRect(brush = sheen, cornerRadius = CornerRadius(r, r))
        drawRoundRect(
            brush = rim,
            topLeft = Offset(strokePx / 2f, strokePx / 2f),
            size = Size(w - strokePx, h - strokePx),
            cornerRadius = CornerRadius(r - strokePx / 2f),
            style = Stroke(width = strokePx)
        )
    }
}
