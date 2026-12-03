// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Ported from Yumeiro's ShaderPrewarm: compiles common Skia GPU shaders (circles, arcs,
 * gradients, rounded rects, clips, bitmap upload) in an 8dp off-focus canvas during startup
 * idle time so opening Settings / Plugin Download never hits first-draw shader compile jank.
 */
object KestrelShaderPrewarm {
    private const val STEPS = 7
    private const val START_DELAY_MS = 1_600L
    private const val GAP_MS = 90L

    internal fun DrawScope.drawStep(step: Int, image: ImageBitmap?) {
        val c = Color(0x06FFFFFF)
        val w = size.width
        val h = size.height
        when (step) {
            0 -> {
                drawCircle(c, w / 2f)
                drawCircle(c, w / 3f, style = Stroke(w / 10f))
            }
            1 -> drawArc(c, -90f, 270f, useCenter = false, style = Stroke(w / 8f, cap = StrokeCap.Round))
            2 -> {
                drawRect(c)
                drawRect(c, Offset(w / 4f, h / 4f), Size(w / 3f, h / 3f))
            }
            3 -> {
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, c)))
                drawRect(Brush.horizontalGradient(listOf(c, Color.Transparent)))
                drawCircle(Brush.radialGradient(listOf(c, Color.Transparent)))
            }
            4 -> {
                drawRoundRect(c, cornerRadius = CornerRadius(w / 4f))
                drawRoundRect(c, cornerRadius = CornerRadius(w / 6f), style = Stroke(w / 12f))
                drawRoundRect(Brush.verticalGradient(listOf(Color.Transparent, c)), cornerRadius = CornerRadius(w / 4f))
            }
            5 -> clipPath(Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(w / 4f))) }) {
                drawRect(c)
            }
            6 -> image?.let { drawImage(it, alpha = 0.03f) }
        }
    }

    internal const val TOTAL_STEPS = STEPS
    internal const val INITIAL_DELAY_MS = START_DELAY_MS
    internal const val STEP_GAP_MS = GAP_MS
}

@Composable
fun KestrelShaderPrewarmHost(
    enabled: Boolean = true,
    startDelayMs: Long = KestrelShaderPrewarm.INITIAL_DELAY_MS
) {
    if (!enabled) return
    var step by remember { mutableIntStateOf(-1) }
    val image = remember {
        runCatching { Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImageBitmap() }.getOrNull()
    }
    LaunchedEffect(Unit) {
        delay(startDelayMs)
        for (i in 0 until KestrelShaderPrewarm.TOTAL_STEPS) {
            step = i
            withFrameNanos { }
            delay(KestrelShaderPrewarm.STEP_GAP_MS)
        }
        step = KestrelShaderPrewarm.TOTAL_STEPS
    }
    if (step in 0 until KestrelShaderPrewarm.TOTAL_STEPS) {
        val currentStep = step
        Canvas(Modifier.size(8.dp)) {
            with(KestrelShaderPrewarm) { drawStep(currentStep, image) }
        }
    }
}

/**
 * Ported from Yumeiro's NextFrame / StagedList pattern: draws a lightweight shell on frame 0
 * of a navigation transition and mounts heavy LazyColumns one frame later so slide/fade page
 * transitions stay locked at display refresh rate instead of stuttering on route entry.
 */
@Composable
fun NextFramePage(
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    if (!enabled) {
        content()
        return
    }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        ready = true
    }
    if (ready) {
        content()
    } else {
        Box(modifier = Modifier.fillMaxSize())
    }
}

/**
 * Ported from Hikari's ScrollAnim.kt: removes Android's platform stretch overscroll effect
 * across LazyColumn / LazyRow containers so high-FPS list flings don't incur extra edge passes.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WithoutPlatformOverscroll(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalOverscrollConfiguration provides null, content = content)
}
