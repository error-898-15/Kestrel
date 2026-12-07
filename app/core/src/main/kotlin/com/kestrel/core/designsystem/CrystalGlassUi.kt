// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min

/**
 * Rich translucent Liquid Crystal Glass ambient backdrop matching the frosted glass UI.
 * Uses cached radial gradient orbs on Canvas (zero bitmap blur overhead, 120fps smooth).
 */
@Composable
fun CrystalGlassAmbientBackdrop(
    modifier: Modifier = Modifier,
    accentGlow: Color = KestrelTheme.colors.accent,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = KestrelTheme.colors
    val isLight = colors.isLightTheme
    val backdropColor = if (isLight) Color(0xFFF2F4F8) else colors.canvas

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backdropColor)
            .then(
                if (!isLight) {
                    Modifier.drawWithCache {
                        val w = size.width
                        val h = size.height
                        if (w <= 0f || h <= 0f) {
                            return@drawWithCache onDrawBehind {}
                        }
                        val c1 = Offset(w * 0.22f, h * 0.16f)
                        val r1 = (w * 0.72f).coerceAtLeast(1f)
                        val b1 = Brush.radialGradient(
                            colors = listOf(Color(0x42D98B2B), Color(0x16A66316), Color.Transparent),
                            center = c1,
                            radius = r1
                        )
                        val c2 = Offset(w * 0.85f, h * 0.28f)
                        val r2 = (w * 0.65f).coerceAtLeast(1f)
                        val b2 = Brush.radialGradient(
                            colors = listOf(Color(0x341D7A8A), Color(0x140F4452), Color.Transparent),
                            center = c2,
                            radius = r2
                        )
                        val c3 = Offset(w * 0.15f, h * 0.56f)
                        val r3 = (w * 0.68f).coerceAtLeast(1f)
                        val b3 = Brush.radialGradient(
                            colors = listOf(
                                accentGlow.copy(alpha = 0.20f),
                                accentGlow.copy(alpha = 0.05f),
                                Color.Transparent
                            ),
                            center = c3,
                            radius = r3
                        )
                        val c4 = Offset(w * 0.68f, h * 0.84f)
                        val r4 = (w * 0.78f).coerceAtLeast(1f)
                        val b4 = Brush.radialGradient(
                            colors = listOf(Color(0x321E5AA8), Color(0x1E1B7A4E), Color.Transparent),
                            center = c4,
                            radius = r4
                        )
                        onDrawBehind {
                            drawCircle(brush = b1, radius = r1, center = c1)
                            drawCircle(brush = b2, radius = r2, center = c2)
                            drawCircle(brush = b3, radius = r3, center = c3)
                            drawCircle(brush = b4, radius = r4, center = c4)
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        content()
    }
}

/**
 * 2-pass cached Liquid Crystal Glass surface modifier:
 * 1) Frosted translucent fill with soft top specular sheen
 * 2) Crisp 1dp luminous crystal hairline rim
 * Safe inside LazyColumn/LazyRow at 120fps with zero per-frame allocations.
 */
fun Modifier.kestrelCrystalGlass(
    cornerRadius: Dp = 22.dp,
    elevated: Boolean = false,
    tintOverride: Color? = null
): Modifier = this.drawWithCache {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) {
        return@drawWithCache onDrawBehind {}
    }
    val r = min(cornerRadius.toPx(), min(w, h) / 2f)
    val cr = CornerRadius(r, r)

    val topFill = tintOverride?.copy(alpha = if (elevated) 0.26f else 0.16f)
        ?: if (elevated) Color(0x52FFFFFF) else Color(0x30FFFFFF)
    val midFill = if (elevated) Color(0x7814171F) else Color(0x88101218)
    val botFill = if (elevated) Color(0x9A0D0F15) else Color(0xAA0A0C11)

    val fillBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to topFill.copy(alpha = if (tintOverride != null) 0.24f else 0.15f),
            0.22f to midFill,
            1.0f to botFill
        ),
        startY = 0f,
        endY = h
    )

    val topSheen = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (elevated) 0.18f else 0.11f),
            Color.Transparent
        ),
        startY = 0f,
        endY = h * 0.42f
    )

    val rimBrush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (elevated) 0.52f else 0.34f),
            Color.White.copy(alpha = 0.08f),
            Color.White.copy(alpha = if (elevated) 0.24f else 0.15f)
        ),
        startY = 0f,
        endY = h
    )
    val strokePx = 1.dp.toPx()

    onDrawBehind {
        drawRoundRect(brush = fillBrush, cornerRadius = cr)
        drawRoundRect(brush = topSheen, cornerRadius = cr)
        drawRoundRect(
            brush = rimBrush,
            topLeft = Offset(strokePx / 2f, strokePx / 2f),
            size = Size(w - strokePx, h - strokePx),
            cornerRadius = CornerRadius((r - strokePx / 2f).coerceAtLeast(0f)),
            style = Stroke(width = strokePx)
        )
    }
}

@Composable
fun CrystalGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    elevated: Boolean = false,
    tintOverride: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius))
            .kestrelCrystalGlass(
                cornerRadius = cornerRadius,
                elevated = elevated,
                tintOverride = tintOverride
            ),
        content = content
    )
}

@Composable
fun CrystalGlassCircleButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    size: Dp = 42.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .kestrelCrystalGlass(cornerRadius = size / 2, elevated = true)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun CrystalGlassTabRow(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .kestrelCrystalGlass(cornerRadius = 18.dp, elevated = false)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEachIndexed { index, title ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .then(
                        if (selected) {
                            Modifier.kestrelCrystalGlass(
                                cornerRadius = 14.dp,
                                elevated = true,
                                tintOverride = colors.accent
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelect(index) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = title,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) Color.White else colors.textSecondary,
                    maxLines = 1
                )
            }
        }
    }
}
