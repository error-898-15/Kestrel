// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Runtime switch for the phone-only "Liquid Glass UI" (App Customize -> Liquid Glass UI).
 *
 * [blurPercent] 0..100:
 * - Decreasing (towards 0%) reduces background blur for clearer transparent glass.
 * - Increasing (towards 100%) intensifies background blur & creamy frosted glass depth.
 */
@Immutable
data class LiquidGlassUiConfig(
    val enabled: Boolean = false,
    val blurPercent: Int = 55
) {
    /** Perceptually smooth blur radius in dp applied to content behind glass (0dp..60dp). */
    val blurRadiusDp: Float
        get() {
            val t = blurPercent.coerceIn(0, 100) / 100f
            return if (t <= 0.005f) 0f else t.pow(1.12f) * 60f
        }

    /** 0f..1f frost amount controlling optical frost veil & specular softness. */
    val frost: Float get() = blurPercent.coerceIn(0, 100) / 100f

    companion object {
        val Disabled = LiquidGlassUiConfig(enabled = false)
    }
}

val LocalLiquidGlassUi = staticCompositionLocalOf { LiquidGlassUiConfig.Disabled }

/**
 * A captured copy of "what is behind the glass".
 *
 * - [layer]: raw capture of the content (recorded by [glassBackdropSource]).
 * - [blurred]: optional pre-blurred copy (used by static backgrounds so many cards share ONE blur).
 * - [origin]: position of the source in the root, used to align the sampled region.
 * - [appliedBlurPx]: reactive state so changing blur immediately redraws all glass surfaces.
 */
@Stable
class GlassBackdrop internal constructor(
    val layer: GraphicsLayer,
    val blurred: GraphicsLayer?
) {
    var origin by mutableStateOf(Offset.Zero)
    var appliedBlurPx by mutableFloatStateOf(-1f)
}

val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

@Composable
fun rememberGlassBackdrop(preBlurred: Boolean = false): GlassBackdrop {
    val raw = rememberGraphicsLayer()
    val blurred = if (preBlurred) rememberGraphicsLayer() else null
    return remember(raw, blurred) { GlassBackdrop(raw, blurred) }
}

private val GlassSaturationFilter: ColorFilter =
    ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.18f) })

private fun GraphicsLayer.applyBlur(radiusPx: Float, saturation: ColorFilter?) {
    renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && radiusPx > 0.5f) {
        BlurEffect(radiusPx, radiusPx, TileMode.Clamp)
    } else {
        null
    }
    colorFilter = saturation
}

/**
 * Marks a composable as the content that glass surfaces blur. Glass surfaces must be drawn
 * AFTER (above) this node and must not be children of it (e.g. the floating nav bar is a sibling
 * of the NavHost, and the Settings wallpaper is a sibling of the Settings list).
 *
 * [blurRadiusPx] is tracked reactively so increasing or decreasing the blur slider/buttons
 * immediately updates the recorded blur pass for every listening glass card.
 */
fun Modifier.glassBackdropSource(
    backdrop: GlassBackdrop,
    blurRadiusPx: Float = 0f,
    enabled: Boolean = true
): Modifier {
    if (!enabled) return this
    return this
        .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
        .drawWithContent {
            val w = size.width.roundToInt().coerceAtLeast(1)
            val h = size.height.roundToInt().coerceAtLeast(1)
            backdrop.layer.record(this, layoutDirection, IntSize(w, h)) {
                this@drawWithContent.drawContent()
            }
            val pre = backdrop.blurred
            if (pre != null) {
                pre.applyBlur(blurRadiusPx, GlassSaturationFilter)
                pre.record(this, layoutDirection, IntSize(w, h)) {
                    drawLayer(backdrop.layer)
                }
                if (backdrop.appliedBlurPx != blurRadiusPx) {
                    backdrop.appliedBlurPx = blurRadiusPx
                }
            }
            drawLayer(backdrop.layer)
        }
}

private class GlassOriginHolder {
    var value by mutableStateOf(Offset.Zero)
}

/**
 * Real iOS 26-style Liquid Glass surface:
 * 1. Real blurred + vibrancy-boosted copy of the backdrop behind it (controlled by Increase/Decrease blur),
 * 2. Luminous smoked/frosted glass veil with depth shading,
 * 3. Specular top-left & bottom-right corner flares + dual refractive silver-white liquid rim.
 *
 * Works smoothly inside LazyColumn items and at 120Hz–160Hz on floating navigation bars.
 * On Android < 12 (no hardware RenderEffect) it smoothly scales frosted veil opacity so
 * Increase / Decrease blur remains visibly responsive.
 */
fun Modifier.liquidGlassSurface(
    cornerRadius: Dp,
    elevated: Boolean = true,
    tint: Color? = null,
    backdrop: GlassBackdrop? = null,
    config: LiquidGlassUiConfig? = null,
    bar: Boolean = false
): Modifier = composed {
    val cfg = config ?: LocalLiquidGlassUi.current
    val bd = backdrop ?: LocalGlassBackdrop.current
    val light = KestrelTheme.colors.isLightTheme
    val blurLayer = rememberGraphicsLayer()
    val origin = remember { GlassOriginHolder() }
    val blurPercentKey = cfg.blurPercent
    val appliedBlurKey = bd?.appliedBlurPx ?: 0f

    Modifier
        .onGloballyPositioned { origin.value = it.positionInRoot() }
        .drawWithCache {
            // Read reactive keys so Compose invalidates draw cache immediately on blur adjustments.
            val currentBlurPct = blurPercentKey
            @Suppress("UNUSED_VARIABLE")
            val observedBackdropBlur = appliedBlurKey

            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) {
                return@drawWithCache onDrawBehind {}
            }
            val r = min(cornerRadius.toPx(), min(w, h) / 2f)
            val cr = CornerRadius(r, r)
            val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, cr)) }

            val blurPx = cfg.blurRadiusDp * density
            val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val frost = (currentBlurPct.coerceIn(0, 100) / 100f)
            val hasRealBackdrop = bd != null && (bd.blurred != null || canBlur)
            val extraFrost = if (hasRealBackdrop) 0f else (0.14f + 0.24f * frost)

            // Frosted smoked-glass veil: clearer at low blur, creamier/frostier at high blur.
            val baseTint = if (light) {
                Color.White.copy(
                    alpha = ((if (bar) 0.34f else 0.24f) + 0.36f * frost + extraFrost).coerceAtMost(0.90f)
                )
            } else {
                Color(0xFF9AA5B2).copy(
                    alpha = (
                        (if (bar) 0.16f else 0.12f) +
                            0.24f * frost +
                            (if (elevated) 0.03f else 0f) +
                            extraFrost
                        ).coerceAtMost(0.76f)
                )
            }
            val tintOverlay = tint?.copy(alpha = 0.16f)

            val sheenTop = if (light) 0.38f else (0.16f + 0.08f * frost)
            val sheen = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = sheenTop), Color.Transparent),
                startY = 0f,
                endY = h * 0.56f
            )
            val groundShade = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.58f to Color.Transparent,
                    1.0f to Color.Black.copy(alpha = if (light) 0.07f else 0.26f)
                ),
                startY = 0f,
                endY = h
            )
            val specCenter = Offset(r * 1.15f, r * 0.45f)
            val specRadius = max(r * 2.6f, min(w, h) * 0.68f)
            val specular = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (light) 0.48f else (0.20f + 0.10f * frost)),
                    Color.Transparent
                ),
                center = specCenter,
                radius = specRadius
            )
            val glowCenter = Offset(w - r * 1.1f, h - r * 0.55f)
            val glow = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (light) 0.28f else (0.12f + 0.08f * frost)),
                    Color.Transparent
                ),
                center = glowCenter,
                radius = specRadius * 0.92f
            )

            // Crisp iOS 26 diagonal luminous glass rim (strong top-left & bottom-right highlights)
            val rimW = (if (bar) 1.15f else 1.0f).dp.toPx()
            val rimBrush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (elevated) 0.78f else 0.62f),
                    Color.White.copy(alpha = 0.16f),
                    Color.White.copy(alpha = 0.10f),
                    Color.White.copy(alpha = if (elevated) 0.60f else 0.46f)
                ),
                start = Offset.Zero,
                end = Offset(w, h)
            )
            val crossRim = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = 0.16f),
                    Color.Transparent
                ),
                start = Offset(0f, h),
                end = Offset(w, 0f)
            )
            val edgeW = 1.6.dp.toPx()
            val edgeReflect = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.00f to Color.White.copy(alpha = 0.16f),
                    0.22f to Color.Transparent,
                    0.78f to Color.Transparent,
                    1.00f to Color.White.copy(alpha = 0.16f)
                ),
                startX = 0f,
                endX = w
            )
            val rimTopLeft = Offset(rimW / 2f, rimW / 2f)
            val rimSize = Size(w - rimW, h - rimW)
            val rimCorner = CornerRadius(max(r - rimW / 2f, 0f))
            val innerInset = rimW + 0.6f
            val innerTopLeft = Offset(innerInset, innerInset)
            val innerSize = Size(max(w - innerInset * 2f, 1f), max(h - innerInset * 2f, 1f))
            val innerCorner = CornerRadius(max(r - innerInset, 0f))
            val edgeTopLeft = Offset(edgeW / 2f + rimW, edgeW / 2f + rimW)
            val edgeSize = Size(max(w - edgeW - rimW * 2f, 1f), max(h - edgeW - rimW * 2f, 1f))
            val edgeCorner = CornerRadius(max(r - edgeW / 2f - rimW, 0f))

            onDrawBehind {
                // 1) Blurred backdrop ------------------------------------------------------
                if (bd != null) {
                    val ox = origin.value.x - bd.origin.x
                    val oy = origin.value.y - bd.origin.y
                    val pre = bd.blurred
                    if (pre != null) {
                        clipPath(shape) {
                            translate(-ox, -oy) { drawLayer(pre) }
                        }
                    } else if (canBlur && blurPx > 0.5f) {
                        val pad = min(blurPx * 2f, 320f)
                        val lw = (w + pad * 2f).roundToInt().coerceAtLeast(1)
                        val lh = (h + pad * 2f).roundToInt().coerceAtLeast(1)
                        blurLayer.applyBlur(blurPx, GlassSaturationFilter)
                        blurLayer.record(this, layoutDirection, IntSize(lw, lh)) {
                            translate(pad - ox, pad - oy) { drawLayer(bd.layer) }
                        }
                        clipPath(shape) {
                            translate(-pad, -pad) { drawLayer(blurLayer) }
                        }
                    } else {
                        clipPath(shape) {
                            translate(-ox, -oy) { drawLayer(bd.layer) }
                        }
                    }
                }

                // 2) Frosted tint + specular glass depth -----------------------------------
                clipPath(shape) {
                    drawRect(color = baseTint)
                    if (tintOverlay != null) drawRect(color = tintOverlay)
                    drawRect(brush = groundShade)
                    drawRect(brush = sheen)
                    drawRect(brush = specular)
                    drawRect(brush = glow)
                    drawRoundRect(
                        brush = edgeReflect,
                        topLeft = edgeTopLeft,
                        size = edgeSize,
                        cornerRadius = edgeCorner,
                        style = Stroke(width = edgeW)
                    )
                }

                // 3) Refractive liquid rim -------------------------------------------------
                drawRoundRect(
                    brush = rimBrush,
                    topLeft = rimTopLeft,
                    size = rimSize,
                    cornerRadius = rimCorner,
                    style = Stroke(width = rimW)
                )
                drawRoundRect(
                    brush = crossRim,
                    topLeft = innerTopLeft,
                    size = innerSize,
                    cornerRadius = innerCorner,
                    style = Stroke(width = 0.85.dp.toPx())
                )
            }
        }
}
