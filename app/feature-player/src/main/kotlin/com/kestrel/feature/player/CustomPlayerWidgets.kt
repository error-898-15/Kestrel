// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.parseAccentHex
import com.kestrel.core.icons.CustomVectorIconCanvas
import com.kestrel.domain.model.ContentAdvisoryItem
import com.kestrel.domain.model.PlayerCustomizationSettings
import com.kestrel.domain.model.PlayerIconSlot
import com.kestrel.domain.model.ProgressBarStyle
import com.kestrel.domain.model.SideBarSliderStyle
import kotlin.math.roundToInt

/**
 * Renders either the user's custom drawn/library vector icon for [slot] or [fallbackIcon],
 * automatically applying [customization.iconScale] and [customization.iconColorHex].
 */
@Composable
fun CustomPlayerSlotIcon(
    slot: PlayerIconSlot,
    fallbackIcon: ImageVector,
    contentDescription: String?,
    customization: PlayerCustomizationSettings,
    baseSize: Dp,
    defaultTint: Color = Color.White,
    modifier: Modifier = Modifier
) {
    val scaledSize = (baseSize.value * customization.iconScale).coerceIn(14f, 64f).dp
    val tint = if (customization.iconColorHex.isNotBlank()) {
        parseAccentHex(customization.iconColorHex, defaultTint)
    } else {
        defaultTint
    }
    val customIcon = customization.customIcons[slot]
    if (customIcon != null) {
        CustomVectorIconCanvas(
            icon = customIcon,
            tint = tint,
            modifier = modifier.size(scaledSize)
        )
    } else {
        Icon(
            imageVector = fallbackIcon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = modifier.size(scaledSize)
        )
    }
}

/**
 * Vertical Brightness / Volume slider supporting Tapered Cone (teardrop), Slim Pill,
 * and Classic Track styles.
 */
@Composable
fun CustomSideBarMeter(
    slot: PlayerIconSlot,
    fallbackIcon: ImageVector,
    level: Float,
    customization: PlayerCustomizationSettings,
    defaultAccent: Color,
    modifier: Modifier = Modifier,
    maxLevel: Float = 1f
) {
    val safeMax = maxLevel.coerceAtLeast(1f)
    val clampedLevel = level.coerceIn(0f, safeMax)
    val clamped = (clampedLevel / safeMax).coerceIn(0f, 1f)
    val isBoosted = clampedLevel > 1.005f
    val baseBarColor = if (customization.sideBarColorHex.isNotBlank()) {
        parseAccentHex(customization.sideBarColorHex, defaultAccent)
    } else if (customization.accentColorHex.isNotBlank()) {
        parseAccentHex(customization.accentColorHex, defaultAccent)
    } else {
        defaultAccent
    }
    val barColor = if (isBoosted) Color(0xFFF59E0B) else baseBarColor

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CustomPlayerSlotIcon(
            slot = slot,
            fallbackIcon = fallbackIcon,
            contentDescription = slot.displayName,
            customization = customization,
            baseSize = 20.dp
        )

        Canvas(modifier = Modifier.size(width = 28.dp, height = 160.dp)) {
            val cx = size.width / 2f
            val topY = 8.dp.toPx()
            val botY = size.height - 8.dp.toPx()
            val span = (botY - topY).coerceAtLeast(1f)
            val thumbY = botY - clamped * span

            when (customization.sideBarSliderStyle) {
                SideBarSliderStyle.TEARDROP -> {
                    val topHalfW = 11.dp.toPx()
                    val botHalfW = 2.6.dp.toPx()
                    val conePath = Path().apply {
                        moveTo(cx - topHalfW, topY)
                        quadraticTo(cx, topY - 10.dp.toPx(), cx + topHalfW, topY)
                        lineTo(cx + botHalfW, botY)
                        quadraticTo(cx, botY + 5.dp.toPx(), cx - botHalfW, botY)
                        close()
                    }
                    drawPath(conePath, color = Color.White.copy(alpha = 0.28f))

                    // Active tapered fill from bottom to thumbY
                    val ratio = ((thumbY - topY) / span).coerceIn(0f, 1f)
                    val curHalfW = topHalfW + (botHalfW - topHalfW) * ratio
                    val activePath = Path().apply {
                        moveTo(cx - curHalfW, thumbY)
                        lineTo(cx + curHalfW, thumbY)
                        lineTo(cx + botHalfW, botY)
                        quadraticTo(cx, botY + 5.dp.toPx(), cx - botHalfW, botY)
                        close()
                    }
                    drawPath(
                        activePath,
                        color = if (isBoosted) barColor.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.42f)
                    )
                    if (safeMax > 1.05f) {
                        val midY = botY - (1f / safeMax) * span
                        drawLine(
                            color = Color.White.copy(alpha = 0.55f),
                            start = Offset(cx - 8.dp.toPx(), midY),
                            end = Offset(cx + 8.dp.toPx(), midY),
                            strokeWidth = 1.2.dp.toPx()
                        )
                    }
                    drawCircle(
                        color = if (isBoosted) barColor else Color.White,
                        radius = 6.5.dp.toPx(),
                        center = Offset(cx, thumbY)
                    )
                }

                SideBarSliderStyle.PILL -> {
                    val pillW = 6.dp.toPx()
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.24f),
                        topLeft = Offset(cx - pillW / 2f, topY),
                        size = Size(pillW, span),
                        cornerRadius = CornerRadius(pillW / 2f)
                    )
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(cx - pillW / 2f, thumbY),
                        size = Size(pillW, botY - thumbY),
                        cornerRadius = CornerRadius(pillW / 2f)
                    )
                    drawCircle(color = Color.White, radius = 6.dp.toPx(), center = Offset(cx, thumbY))
                }

                SideBarSliderStyle.CLASSIC -> {
                    drawLine(
                        color = Color.White.copy(alpha = 0.28f),
                        start = Offset(cx, topY),
                        end = Offset(cx, botY),
                        strokeWidth = 3.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = barColor,
                        start = Offset(cx, thumbY),
                        end = Offset(cx, botY),
                        strokeWidth = 3.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = barColor, radius = 6.dp.toPx(), center = Offset(cx, thumbY))
                }
            }
        }

        Text(
            text = "${(clampedLevel * 100f).roundToInt()}%",
            fontSize = 11.sp,
            fontWeight = if (isBoosted) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (isBoosted) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.85f)
        )
        if (isBoosted) {
            Text(
                text = "BOOST",
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp,
                color = Color(0xFFFBBF24)
            )
        }
    }
}

/**
 * Interactive seekbar supporting Solid, Dashed, and Gradient tracks + custom thickness.
 */
@Composable
fun CustomPlayerProgressBar(
    progress: Float,
    customization: PlayerCustomizationSettings,
    defaultAccent: Color,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    val activeColor = if (customization.accentColorHex.isNotBlank()) {
        parseAccentHex(customization.accentColorHex, defaultAccent)
    } else {
        defaultAccent
    }
    val thicknessDp = customization.progressBarThicknessDp.coerceIn(2f, 12f).dp

    Box(
        modifier = modifier
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    if (size.width > 0) onSeekFraction((pos.x / size.width).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    if (size.width > 0) onSeekFraction((change.position.x / size.width).coerceIn(0f, 1f))
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(20.dp)) {
            val y = size.height / 2f
            val strokePx = thicknessDp.toPx()
            val activeX = size.width * clamped

            drawLine(
                color = Color.White.copy(alpha = 0.26f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )

            when (customization.progressBarStyle) {
                ProgressBarStyle.SOLID -> drawLine(
                    color = activeColor,
                    start = Offset(0f, y),
                    end = Offset(activeX, y),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
                ProgressBarStyle.DASHED -> drawLine(
                    color = activeColor,
                    start = Offset(0f, y),
                    end = Offset(activeX, y),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(strokePx * 3f, strokePx * 2f), 0f)
                )
                ProgressBarStyle.GRADIENT -> drawLine(
                    brush = Brush.horizontalGradient(listOf(activeColor, Color.White)),
                    start = Offset(0f, y),
                    end = Offset(activeX, y),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }

            drawCircle(
                color = Color.White,
                radius = (strokePx * 0.95f).coerceIn(5.5.dp.toPx(), 10.dp.toPx()),
                center = Offset(activeX, y)
            )
        }
    }
}

/**
 * Top-left Content Advisory rating overlay (vertical white accent line + bold category · muted severity).
 */
@Composable
fun ContentAdvisoryOverlay(
    items: List<ContentAdvisoryItem>,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    Row(
        modifier = modifier.padding(horizontal = 24.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height((items.size * 24).dp)
                .background(Color.White)
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items.forEach { advisory ->
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) {
                            append(advisory.category)
                        }
                        withStyle(SpanStyle(color = Color.White.copy(alpha = 0.70f), fontWeight = FontWeight.Normal)) {
                            append(" · ${advisory.severity}")
                        }
                    },
                    fontSize = 14.sp
                )
            }
        }
    }
}
