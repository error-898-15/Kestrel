// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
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
 * Resolved iOS-style Liquid Glass tokens provided app-wide via [KestrelTheme.liquidGlass].
 * Always disabled on Android TV so existing TV UI remains 100% unchanged.
 */
@Immutable
data class KestrelLiquidGlassTokens(
    val enabled: Boolean = false,
    val colorPack: LiquidGlassColorPack = LiquidGlassColorPack.WHITE,
    val frostBaseColor: Color = Color(0x2EFFFFFF),
    val tintColor: Color = Color(0x26FFFFFF),
    val strongTintColor: Color = Color(0x3DFFFFFF),
    val rimBrightColor: Color = Color(0xCCFFFFFF),
    val rimSoftColor: Color = Color(0x33FFFFFF),
    val sheenTopColor: Color = Color(0x40FFFFFF),
    val ambientGlowColor: Color = Color(0x40DCE6F7),
    val contentOnGlass: Color = Color.White,
    val secondaryOnGlass: Color = Color(0xD9F1F5F9),
    val frostIntensity: Float = 0.85f,
    val cardCornerDp: Dp = 22.dp,
    val buttonCornerDp: Dp = 18.dp,
    val dockHeightDp: Dp = 62.dp,
    val dockHorizontalInsetDp: Dp = 16.dp
) {
    companion object {
        val Disabled = KestrelLiquidGlassTokens(enabled = false)
    }
}

val LocalKestrelLiquidGlass = staticCompositionLocalOf { KestrelLiquidGlassTokens.Disabled }

/**
 * Computes active [KestrelLiquidGlassTokens] for Phone.
 * Forces [KestrelLiquidGlassTokens.Disabled] when [isTv] is true.
 */
fun liquidGlassTokensFor(
    plugState: KestrelPlugState,
    isTv: Boolean
): KestrelLiquidGlassTokens {
    if (isTv) return KestrelLiquidGlassTokens.Disabled
    val pack = plugState.activeColorPack ?: return KestrelLiquidGlassTokens.Disabled
    val intensity = plugState.frostIntensity.coerceIn(0.40f, 1.15f)
    val fillBase = Color(pack.glassFillHex)
    val rimBase = Color(pack.rimHighlightHex)
    val glowBase = Color(pack.ambientGlowHex)
    val rounding = plugState.activeRoundingPack
    val dock = plugState.activeDockPreset

    val isPureWhite = pack == LiquidGlassColorPack.WHITE
    val isObsidian = pack == LiquidGlassColorPack.BLACK

    // Frosted glass body tuned per color so white glass has signature translucent milky iOS gloss
    // while red/orange/yellow/green/blue/brown/black/lilac show rich tinted liquid glass with legible white text.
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

/**
 * Multi-layer iOS Liquid Glass draw modifier (GPU-light, zero offscreen RenderEffect scroll lag):
 * 1) Translucent frosted base layer
 * 2) Active glass color tint (White frosted clear or Red/Orange/Yellow/Green/Blue/Brown/Black/Lilac)
 * 3) Top convex specular crest + diagonal liquid light refraction
 * 4) Soft lower edge thickness shadow
 * 5) Crisp dual-stop luminous specular hairline rim
 */
fun Modifier.iosLiquidGlass(
    tokens: KestrelLiquidGlassTokens,
    cornerRadius: Dp = tokens.cardCornerDp,
    elevated: Boolean = false,
    accentOverride: Color? = null
): Modifier = this.drawBehind {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return@drawBehind
    val r = min(cornerRadius.toPx(), min(w, h) / 2f)
    val radius = CornerRadius(r, r)

    // 1. Frosted milk/smoked backdrop base
    drawRoundRect(
        color = tokens.frostBaseColor,
        cornerRadius = radius
    )

    // 2. Active liquid glass tint wash
    val activeTint = accentOverride?.copy(alpha = if (elevated) 0.34f else 0.22f)
        ?: if (elevated) tokens.strongTintColor else tokens.tintColor
    drawRoundRect(
        color = activeTint,
        cornerRadius = radius
    )

    // 3. Convex iOS top specular crest
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                tokens.sheenTopColor,
                tokens.sheenTopColor.copy(alpha = tokens.sheenTopColor.alpha * 0.28f),
                Color.Transparent
            ),
            startY = 0f,
            endY = h * 0.52f
        ),
        cornerRadius = radius
    )

    // 4. Diagonal inner refraction shimmer
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.12f),
                Color.Transparent,
                Color.White.copy(alpha = 0.08f)
            ),
            start = Offset(0f, 0f),
            end = Offset(w, h)
        ),
        cornerRadius = radius
    )

    // 5. Lower glass thickness shadow
    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                Color.Black.copy(alpha = 0.20f)
            ),
            startY = h * 0.62f,
            endY = h
        ),
        cornerRadius = radius
    )

    // 6. Luminous dual-stop specular hairline rim
    val stroke = 1.15.dp.toPx()
    val rimBright = accentOverride?.copy(alpha = 0.80f) ?: tokens.rimBrightColor
    val rimSoft = accentOverride?.copy(alpha = 0.16f) ?: tokens.rimSoftColor
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(
                rimBright,
                rimSoft,
                rimSoft,
                rimBright.copy(alpha = rimBright.alpha * 0.72f)
            ),
            start = Offset.Zero,
            end = Offset(w, h)
        ),
        topLeft = Offset(stroke / 2f, stroke / 2f),
        size = Size(w - stroke, h - stroke),
        cornerRadius = CornerRadius(max(r - stroke / 2f, 0f)),
        style = Stroke(width = stroke)
    )
}

/**
 * Ambient deep obsidian backdrop with soft liquid light ribbons matching the active glass pack.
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
            .drawBehind {
                val w = size.width
                val h = size.height
                drawRect(color = canvas)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = 0.34f), Color.Transparent),
                        center = Offset(w * 0.85f, h * 0.12f),
                        radius = w * 0.95f
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = 0.26f), Color.Transparent),
                        center = Offset(w * 0.15f, h * 0.62f),
                        radius = w * 0.90f
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.08f), Color.Transparent),
                        center = Offset(w * 0.50f, h * 0.95f),
                        radius = w * 0.85f
                    )
                )
            },
        content = content
    )
}
