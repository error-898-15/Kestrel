// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Immutable
data class GlassDockItem(
    val id: String,
    /** Used for accessibility (TalkBack) */
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon,
    /**
     * When non-blank (user added a custom profile icon), renders the circular profile avatar
     * instead of [icon]. When null/blank, gracefully falls back to [icon] (Settings gear).
     */
    val profileAvatarUrl: String? = null
)

private val DockHeight = 64.dp
private val DockInnerPadding = 4.dp
private val LensVerticalInset = 3.dp
private val LensHorizontalInset = 2.dp

@Composable
fun KestrelGlassDock(
    items: List<GlassDockItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = KestrelTheme.colors.accent,
    dockHeightDp: Int = 64,
    dockCornerRadiusDp: Int = 32,
    dockCompactMode: Boolean = false
) {
    if (items.isEmpty()) return
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val light = colors.isLightTheme
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val count = items.size

    val lensAlpha by animateFloatAsState(
        targetValue = if (selectedIndex in items.indices) 1f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "dockLensAlpha"
    )
    val inactiveColor = if (light) Color(0xFF3E424F) else Color(0xD9FFFFFF)

    val resolvedDockHeight = dockHeightDp.coerceIn(52, 76).dp
    val resolvedCorner = dockCornerRadiusDp.coerceIn(12, 40).dp
    BoxWithConstraints(
        modifier = modifier
            .widthIn(max = if (dockCompactMode) 336.dp else 420.dp)
            .fillMaxWidth()
            .padding(horizontal = if (dockCompactMode) 28.dp else 16.dp)
            .height(resolvedDockHeight)
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx() }
        val innerPadPx = with(density) { DockInnerPadding.toPx() }
        val slotPx = ((totalWidthPx - innerPadPx * 2f) / count).coerceAtLeast(1f)
        val insetPx = with(density) { LensHorizontalInset.toPx() }

        val lensLeft = remember { Animatable(0f) }
        val lensRight = remember { Animatable(0f) }
        var placed by remember { mutableStateOf(false) }

        LaunchedEffect(selectedIndex, slotPx, count) {
            if (selectedIndex !in items.indices) return@LaunchedEffect
            val targetLeft = innerPadPx + selectedIndex * slotPx + insetPx
            val targetRight = innerPadPx + (selectedIndex + 1) * slotPx - insetPx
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
                cornerRadius = resolvedCorner,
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
                    val stretch = ((width - restWidth) / restWidth).coerceIn(0f, 1.2f)
                    val vInset = LensVerticalInset.toPx()
                    val h = (size.height - vInset * 2f) * (1f - 0.10f * stretch)
                    val top = (size.height - h) / 2f
                    val corner = CornerRadius(h / 2f, h / 2f)

                    val glowPad = 3.dp.toPx()
                    drawRoundRect(
                        color = activeColor.copy(alpha = 0.10f * a),
                        topLeft = Offset(l - glowPad, top - glowPad),
                        size = Size(width + glowPad * 2f, h + glowPad * 2f),
                        cornerRadius = CornerRadius(h / 2f + glowPad)
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = (if (light) 0.72f else 0.28f) * a),
                                Color.White.copy(alpha = (if (light) 0.34f else 0.11f) * a)
                            ),
                            startY = top,
                            endY = top + h
                        ),
                        topLeft = Offset(l, top),
                        size = Size(width, h),
                        cornerRadius = corner
                    )
                    val rimPx = 1.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.65f * a),
                                Color.White.copy(alpha = 0.12f * a)
                            ),
                            startY = top,
                            endY = top + h
                        ),
                        topLeft = Offset(l + rimPx / 2f, top + rimPx / 2f),
                        size = Size((width - rimPx).coerceAtLeast(0f), (h - rimPx).coerceAtLeast(0f)),
                        cornerRadius = corner,
                        style = Stroke(width = rimPx)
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
        if (!item.profileAvatarUrl.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
                    .clip(CircleShape)
                    .border(
                        width = if (selected) 2.dp else 1.2.dp,
                        color = if (selected) activeColor else Color.White.copy(alpha = 0.55f),
                        shape = CircleShape
                    )
            ) {
                AsyncImage(
                    model = rememberKestrelImageRequest(item.profileAvatarUrl, emptyMap(), 72, 72),
                    contentDescription = item.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                )
            }
        } else {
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
