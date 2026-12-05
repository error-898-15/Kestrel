// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kestrel.domain.model.GlassDockPreset
import com.kestrel.domain.model.GlassRoundingPack
import com.kestrel.domain.model.KestrelPlugState
import com.kestrel.domain.model.LiquidGlassColorPack
import kotlin.math.max
import kotlin.math.min

/**
 * Runtime iOS Liquid Glass design tokens provided across Phone screens (Home, Details,
 * Player, Settings, Top Bars & Bottom Dock). Always [Disabled] on Android TV.
 */
@Immutable
data class KestrelLiquidGlassTokens(
    val enabled: Boolean = false,
    val colorPack: LiquidGlassColorPack? = null,
    val frostBaseColor: Color = Color.Transparent,
    val tintColor: Color = Color.Transparent,
    val strongTintColor: Color = Color.Transparent,
    val rimBrightColor: Color = Color.Transparent,
    val rimSoftColor: Color = Color.Transparent,
    val sheenTopColor: Color = Color.Transparent,
    val ambientGlowColor: Color = Color.Transparent,
    val contentOnGlass: Color = Color.White,
    val secondaryOnGlass: Color = Color(0xCCFFFFFF),
    val frostIntensity: Float = 0.85f,
    val cardCornerDp: Dp = 22.dp,
    val buttonCornerDp: Dp = 18.dp,
    val dockHeightDp: Dp = 64.dp,
    val dockHorizontalInsetDp: Dp = 16.dp
) {
    companion object {
        val Disabled = KestrelLiquidGlassTokens(enabled = false)
    }
}

val LocalKestrelLiquidGlass = staticCompositionLocalOf { KestrelLiquidGlassTokens.Disabled }

fun liquidGlassTokensFor(
    plugState: KestrelPlugState,
    isTv: Boolean
): KestrelLiquidGlassTokens {
    // Strictly Phone-only: TV keeps all existing UI & styling completely untouched.
    if (isTv) return KestrelLiquidGlassTokens.Disabled
    val pack = plugState.activeColorPack ?: return KestrelLiquidGlassTokens.Disabled
    val intensity = plugState.frostIntensity.coerceIn(0.45f, 1.10f)
    val rounding = plugState.activeRoundingPack
    val dock = plugState.activeDockPreset

    val isPureWhite = pack == LiquidGlassColorPack.WHITE
    val isObsidian = pack == LiquidGlassColorPack.BLACK

    val fillBase = Color(pack.glassFillHex)
    val rimBase = Color(pack.rimHighlightHex)
    val glowBase = Color(pack.ambientGlowHex)

    val frostBase = when {
        isPureWhite -> Color(0xFF141822).copy(alpha = (0.46f * intensity).coerceIn(0.28f, 0.58f))
        isObsidian -> Color(0xFF06070A).copy(alpha = (0.72f * intensity).coerceIn(0.55f, 0.84f))
        else -> Color(0xFF0C0E14).copy(alpha = (0.52f * intensity).coerceIn(0.35f, 0.66f))
    }

    val tint = when {
        isPureWhite -> Color.White.copy(alpha = (0.20f * intensity).coerceIn(0.11f, 0.28f))
        isObsidian -> Color(0xFF1F222C).copy(alpha = (0.34f * intensity).coerceIn(0.22f, 0.44f))
        else -> fillBase.copy(alpha = (0.22f * intensity).coerceIn(0.12f, 0.34f))
    }

    val strongTint = when {
        isPureWhite -> Color.White.copy(alpha = (0.32f * intensity).coerceIn(0.20f, 0.42f))
        isObsidian -> Color(0xFF2B2F3C).copy(alpha = (0.48f * intensity).coerceIn(0.34f, 0.58f))
        else -> fillBase.copy(alpha = (0.36f * intensity).coerceIn(0.22f, 0.48f))
    }

    val rimBright = when {
        isPureWhite -> Color.White.copy(alpha = (0.76f * intensity).coerceIn(0.52f, 0.88f))
        isObsidian -> Color.White.copy(alpha = (0.56f * intensity).coerceIn(0.36f, 0.68f))
        else -> rimBase.copy(alpha = (0.74f * intensity).coerceIn(0.48f, 0.86f))
    }

    val sheenTop = when {
        isPureWhite -> Color.White.copy(alpha = (0.34f * intensity).coerceIn(0.20f, 0.44f))
        isObsidian -> Color.White.copy(alpha = (0.20f * intensity).coerceIn(0.12f, 0.28f))
        else -> Color.White.copy(alpha = (0.26f * intensity).coerceIn(0.16f, 0.36f))
    }

    return KestrelLiquidGlassTokens(
        enabled = true,
        colorPack = pack,
        frostBaseColor = frostBase,
        tintColor = tint,
        strongTintColor = strongTint,
        rimBrightColor = rimBright,
        rimSoftColor = rimBase.copy(alpha = 0.14f),
        sheenTopColor = sheenTop,
        ambientGlowColor = glowBase.copy(alpha = 0.28f),
        contentOnGlass = Color.White,
        secondaryOnGlass = Color.White.copy(alpha = 0.78f),
        frostIntensity = intensity,
        cardCornerDp = (rounding?.cardCornerDp ?: GlassRoundingPack.IOS_SOFT.cardCornerDp).dp,
        buttonCornerDp = (rounding?.buttonCornerDp ?: GlassRoundingPack.IOS_SOFT.buttonCornerDp).dp,
        dockHeightDp = (dock?.dockHeightDp ?: GlassDockPreset.IOS_FLOATING_CAPSULE.dockHeightDp).dp,
        dockHorizontalInsetDp = (dock?.horizontalInsetDp ?: GlassDockPreset.IOS_FLOATING_CAPSULE.horizontalInsetDp).dp
    )
}

/** Alpha-composites [fg] over [bg] once at cache build time to collapse stacked glass passes. */
private fun blendOver(bg: Color, fg: Color): Color {
    val aFg = fg.alpha
    if (aFg <= 0f) return bg
    val aBg = bg.alpha
    val outA = aFg + aBg * (1f - aFg)
    if (outA <= 0f) return Color.Transparent
    val inv = 1f - aFg
    return Color(
        red = (fg.red * aFg + bg.red * aBg * inv) / outA,
        green = (fg.green * aFg + bg.green * aBg * inv) / outA,
        blue = (fg.blue * aFg + bg.blue * aBg * inv) / outA,
        alpha = outA
    )
}

/**
 * Multi-layer iOS Liquid Glass draw modifier collapsed to 2 cached GPU passes (1 composite
 * vertical fill gradient + 1 specular hairline rim) for zero-lag LazyColumn/LazyRow scrolling.
 */
fun Modifier.iosLiquidGlass(
    tokens: KestrelLiquidGlassTokens,
    cornerRadius: Dp = tokens.cardCornerDp,
    elevated: Boolean = false,
    accentOverride: Color? = null,
    fast: Boolean = false
): Modifier = this.drawWithCache {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) {
        return@drawWithCache onDrawBehind {}
    }
    val r = min(cornerRadius.toPx(), min(w, h) / 2f)
    val radius = CornerRadius(r, r)
    val activeTint = accentOverride?.copy(alpha = if (elevated) 0.34f else 0.22f)
        ?: if (elevated) tokens.strongTintColor else tokens.tintColor
    val bodyBase = blendOver(tokens.frostBaseColor, activeTint)
    val topColor = blendOver(bodyBase, tokens.sheenTopColor)
    val midColor = blendOver(
        bodyBase,
        tokens.sheenTopColor.copy(alpha = tokens.sheenTopColor.alpha * 0.22f)
    )
    val bottomColor = blendOver(bodyBase, Color.Black.copy(alpha = 0.20f))
    val fillBrush = Brush.verticalGradient(
        0.0f to topColor,
        0.34f to midColor,
        0.65f to bodyBase,
        1.0f to bottomColor
    )
    val strokePx = 1.1.dp.toPx()
    val strokeStyle = Stroke(width = strokePx)
    val rimBright = accentOverride?.copy(alpha = 0.80f) ?: tokens.rimBrightColor
    val rimSoft = accentOverride?.copy(alpha = 0.16f) ?: tokens.rimSoftColor
    val rimBrush = if (fast) {
        null
    } else {
        Brush.linearGradient(
            colors = listOf(
                rimBright,
                rimSoft,
                rimSoft,
                rimBright.copy(alpha = rimBright.alpha * 0.72f)
            ),
            start = Offset.Zero,
            end = Offset(w, h)
        )
    }
    val fastRimColor = rimBright.copy(alpha = rimBright.alpha * 0.48f)
    val strokeTopLeft = Offset(strokePx / 2f, strokePx / 2f)
    val strokeSize = Size(w - strokePx, h - strokePx)
    val strokeRadius = CornerRadius(max(r - strokePx / 2f, 0f))

    onDrawBehind {
        drawRoundRect(brush = fillBrush, cornerRadius = radius)
        if (rimBrush != null) {
            drawRoundRect(
                brush = rimBrush,
                topLeft = strokeTopLeft,
                size = strokeSize,
                cornerRadius = strokeRadius,
                style = strokeStyle
            )
        } else {
            drawRoundRect(
                color = fastRimColor,
                topLeft = strokeTopLeft,
                size = strokeSize,
                cornerRadius = strokeRadius,
                style = strokeStyle
            )
        }
    }
}

/**
 * Crystal-clear ultra-transparent glass modifier for the "Glass Transparent Player" pack.
 */
fun Modifier.transparentPlayerGlass(
    cornerRadius: Dp = 50.dp,
    elevated: Boolean = false,
    tintOverride: Color? = null
): Modifier = this.drawWithCache {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) {
        return@drawWithCache onDrawBehind {}
    }
    val r = min(cornerRadius.toPx(), min(w, h) / 2f)
    val radius = CornerRadius(r, r)
    val baseColor = blendOver(
        Color(0xFF0A0C12).copy(alpha = if (elevated) 0.34f else 0.24f),
        (tintOverride ?: Color.White).copy(alpha = if (elevated) 0.12f else 0.08f)
    )
    val topColor = blendOver(baseColor, Color.White.copy(alpha = if (elevated) 0.30f else 0.22f))
    val midColor = blendOver(baseColor, Color.White.copy(alpha = 0.05f))
    val bottomColor = blendOver(baseColor, Color.White.copy(alpha = if (elevated) 0.16f else 0.11f))
    val fillBrush = Brush.verticalGradient(
        0.0f to topColor,
        0.35f to midColor,
        0.72f to baseColor,
        1.0f to bottomColor
    )
    val strokePx = 1.15.dp.toPx()
    val strokeStyle = Stroke(width = strokePx)
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (elevated) 0.72f else 0.56f),
            Color.White.copy(alpha = 0.18f),
            Color.White.copy(alpha = 0.14f),
            Color.White.copy(alpha = if (elevated) 0.62f else 0.46f)
        ),
        start = Offset(w * 0.15f, 0f),
        end = Offset(w * 0.85f, h)
    )
    val strokeTopLeft = Offset(strokePx / 2f, strokePx / 2f)
    val strokeSize = Size(w - strokePx, h - strokePx)
    val strokeRadius = CornerRadius(max(r - strokePx / 2f, 0f))

    onDrawBehind {
        drawRoundRect(brush = fillBrush, cornerRadius = radius)
        drawRoundRect(
            brush = rimBrush,
            topLeft = strokeTopLeft,
            size = strokeSize,
            cornerRadius = strokeRadius,
            style = strokeStyle
        )
    }
}

/**
 * Smoked dark-violet translucent glass modifier for the "Aura Violet Controls" pack.
 */
fun Modifier.auraVioletGlass(
    cornerRadius: Dp = 50.dp,
    elevated: Boolean = false
): Modifier = this.drawWithCache {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) {
        return@drawWithCache onDrawBehind {}
    }
    val r = min(cornerRadius.toPx(), min(w, h) / 2f)
    val radius = CornerRadius(r, r)
    val baseColor = Color(0xFF0E0B1F).copy(alpha = if (elevated) 0.56f else 0.46f)
    val fillBrush = Brush.verticalGradient(
        colors = listOf(
            blendOver(baseColor, Color(0xFFC4B5FD).copy(alpha = if (elevated) 0.28f else 0.18f)),
            blendOver(baseColor, Color(0xFF6D28D9).copy(alpha = 0.08f)),
            blendOver(baseColor, Color(0xFF312E81).copy(alpha = 0.18f))
        )
    )
    val strokePx = 1.2.dp.toPx()
    val strokeStyle = Stroke(width = strokePx)
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFFE9D5FF).copy(alpha = if (elevated) 0.78f else 0.52f),
            Color(0xFF8B5CF6).copy(alpha = 0.24f),
            Color(0xFF6366F1).copy(alpha = 0.20f),
            Color(0xFFD8B4FE).copy(alpha = if (elevated) 0.68f else 0.45f)
        ),
        start = Offset(0f, 0f),
        end = Offset(w, h)
    )
    val strokeTopLeft = Offset(strokePx / 2f, strokePx / 2f)
    val strokeSize = Size(w - strokePx, h - strokePx)
    val strokeRadius = CornerRadius(max(r - strokePx / 2f, 0f))

    onDrawBehind {
        drawRoundRect(brush = fillBrush, cornerRadius = radius)
        drawRoundRect(
            brush = rimBrush,
            topLeft = strokeTopLeft,
            size = strokeSize,
            cornerRadius = strokeRadius,
            style = strokeStyle
        )
    }
}

/**
 * Smoked dark glass card modifier modeled after OLED / FlixHUB Account & Settings UI:
 * deep translucent charcoal surface, soft upper glass sheen, and 1px specular border rim
 * collapsed to 2 cached GPU draw calls.
 */
@Composable
fun Modifier.kestrelSettingsGlass(
    tokens: KestrelLiquidGlassTokens,
    cornerRadius: Dp = 20.dp,
    elevated: Boolean = false,
    accentTint: Color? = null,
    fast: Boolean = false
): Modifier {
    val colors = KestrelTheme.colors
    if (tokens.enabled && !colors.isLightTheme) {
        return this.iosLiquidGlass(
            tokens = tokens,
            cornerRadius = cornerRadius,
            elevated = elevated,
            accentOverride = accentTint,
            fast = fast
        )
    }
    return this.drawWithCache {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) {
            return@drawWithCache onDrawBehind {}
        }
        val r = min(cornerRadius.toPx(), min(w, h) / 2f)
        val radius = CornerRadius(r, r)
        val strokePx = 1.dp.toPx()
        val strokeStyle = Stroke(width = strokePx)
        val strokeTopLeft = Offset(strokePx / 2f, strokePx / 2f)
        val strokeSize = Size(w - strokePx, h - strokePx)
        val strokeRadius = CornerRadius(max(r - strokePx / 2f, 0f))

        if (colors.isLightTheme) {
            val baseSurface = if (elevated) colors.surfaceLow else colors.surfaceLow
            val fillColor = if (accentTint != null) {
                blendOver(baseSurface, accentTint.copy(alpha = 0.08f))
            } else {
                baseSurface
            }
            val borderColor = accentTint?.copy(alpha = 0.42f) ?: colors.borderSubtle
            onDrawBehind {
                drawRoundRect(color = fillColor, cornerRadius = radius)
                drawRoundRect(
                    color = borderColor,
                    topLeft = strokeTopLeft,
                    size = strokeSize,
                    cornerRadius = strokeRadius,
                    style = strokeStyle
                )
            }
        } else {
            val rawSurface = if (colors.surfaceLow.red > 0.07f || colors.surfaceLow.blue > 0.11f) {
                // Midnight Purple or tinted dark surfaces
                if (elevated) colors.surface else colors.surfaceLow
            } else {
                if (elevated) Color(0xCC19191E) else Color(0xB8141418)
            }
            val bodyBase = if (accentTint != null) {
                blendOver(rawSurface, accentTint.copy(alpha = 0.14f))
            } else {
                rawSurface
            }
            val topColor = blendOver(
                bodyBase,
                Color.White.copy(alpha = if (elevated) 0.10f else 0.065f)
            )
            val bottomColor = blendOver(bodyBase, Color.Black.copy(alpha = 0.22f))
            val fillBrush = Brush.verticalGradient(
                0.0f to topColor,
                0.50f to bodyBase,
                1.0f to bottomColor
            )
            val rimHighlight = accentTint?.copy(alpha = 0.45f)
                ?: colors.borderSubtle.copy(alpha = 0.85f)
            val rimBrush = if (fast) {
                null
            } else {
                Brush.linearGradient(
                    colors = listOf(
                        rimHighlight,
                        Color.White.copy(alpha = 0.05f),
                        Color.White.copy(alpha = 0.04f),
                        rimHighlight.copy(alpha = rimHighlight.alpha * 0.65f)
                    ),
                    start = Offset.Zero,
                    end = Offset(w, h)
                )
            }
            val fastRimColor = rimHighlight.copy(alpha = rimHighlight.alpha * 0.68f)

            onDrawBehind {
                drawRoundRect(brush = fillBrush, cornerRadius = radius)
                if (rimBrush != null) {
                    drawRoundRect(
                        brush = rimBrush,
                        topLeft = strokeTopLeft,
                        size = strokeSize,
                        cornerRadius = strokeRadius,
                        style = strokeStyle
                    )
                } else {
                    drawRoundRect(
                        color = fastRimColor,
                        topLeft = strokeTopLeft,
                        size = strokeSize,
                        cornerRadius = strokeRadius,
                        style = strokeStyle
                    )
                }
            }
        }
    }
}

/**
 * Soft radial accent glow behind floating docks and dialogs.
 */
fun Modifier.kestrelRadialGlow(
    glowColor: Color,
    alpha: Float = 0.34f
): Modifier = this.drawWithCache {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) {
        return@drawWithCache onDrawBehind {}
    }
    val brush = Brush.radialGradient(
        colors = listOf(
            glowColor.copy(alpha = alpha),
            glowColor.copy(alpha = alpha * 0.35f),
            Color.Transparent
        ),
        center = Offset(w / 2f, h * 0.55f),
        radius = max(w, h) * 0.65f
    )
    onDrawBehind {
        drawRect(brush = brush)
    }
}

/**
 * Ambient deep obsidian backdrop with a single subtle corner glow matching the active glass pack
 * (kept single-pass over canvas to eliminate multi-layer full-screen alpha overdraw on scroll).
 */
@Composable
fun KestrelPlugAmbientBackground(
    modifier: Modifier = Modifier,
    glowColor: Color = KestrelTheme.liquidGlass.ambientGlowColor,
    content: @Composable BoxScope.() -> Unit
) {
    val canvas = KestrelTheme.colors.canvas
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val topGlow = if (w > 0f && h > 0f && glowColor.alpha > 0.01f) {
                    Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = 0.24f), Color.Transparent),
                        center = Offset(w * 0.82f, h * 0.14f),
                        radius = max(w * 0.90f, 1f)
                    )
                } else null
                onDrawBehind {
                    drawRect(color = canvas)
                    if (topGlow != null) {
                        drawRect(brush = topGlow)
                    }
                }
            },
        content = content
    )
}
