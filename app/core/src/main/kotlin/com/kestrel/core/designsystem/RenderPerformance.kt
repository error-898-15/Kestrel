// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Process-level session guards preventing redundant Room/disk seeding and provider syncing
 * every time top-level tabs or ViewModels are recreated.
 */
object KestrelPerfGuards {
    private val homeSynced = AtomicBoolean(false)
    private val settingsInitRan = AtomicBoolean(false)
    private val mangaSeeded = AtomicBoolean(false)

    fun shouldRunHomeInitialSync(): Boolean = homeSynced.compareAndSet(false, true)
    fun shouldRunSettingsInitialSync(): Boolean = settingsInitRan.compareAndSet(false, true)
    fun shouldRunMangaSeed(): Boolean = mangaSeeded.compareAndSet(false, true)
}

/**
 * Defers heavy subtree composition by 1 vsync frame so taps, ripples, and route transitions
 * settle immediately without blocking the UI thread for 1–2 seconds on page push.
 */
@Composable
fun NextFramePage(
    key: Any?,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    if (!enabled) {
        content()
        return
    }
    var readyKey by remember { mutableStateOf<Any?>(null) }
    LaunchedEffect(key) {
        if (readyKey != key) {
            withFrameNanos { }
            readyKey = key
        }
    }
    if (readyKey == key) {
        content()
    } else {
        Box(modifier = Modifier.fillMaxSize())
    }
}

/**
 * Progressively reveals heavy LazyColumn rows across consecutive frames so entering Home
 * or Ambient Cinema never compresses all off-screen row compositions into frame 1.
 */
@Composable
fun rememberStagedCount(
    total: Int,
    resetKey: Any?,
    initialCount: Int = 4,
    step: Int = 3,
    stepDelayMs: Long = 16L
): Int {
    if (total <= initialCount) return total
    var shown by remember(resetKey) { mutableIntStateOf(initialCount.coerceAtMost(total)) }
    LaunchedEffect(resetKey, total) {
        if (shown > total) {
            shown = total
        } else if (shown < initialCount && total >= initialCount) {
            shown = initialCount
        }
        while (shown < total) {
            withFrameNanos { }
            if (stepDelayMs > 0L) delay(stepDelayMs)
            shown = (shown + step).coerceAtMost(total)
        }
    }
    return shown.coerceAtMost(total)
}

/**
 * Quietly prewarms Skia/Impeller GPU shader pipelines once ~2.4s after launch on an 8dp hidden
 * canvas so the first scroll through Settings, Plugin Download, and Glass surfaces has zero
 * runtime shader-compilation jank.
 */
@Composable
fun ShaderPrewarmHost(
    delayMs: Long = 2_400L,
    modifier: Modifier = Modifier
) {
    var phase by remember { mutableIntStateOf(0) } // 0 = waiting, 1 = prewarming, 2 = done
    LaunchedEffect(Unit) {
        delay(delayMs)
        phase = 1
        withFrameNanos { }
        withFrameNanos { }
        phase = 2
    }
    if (phase != 1) return

    val tinyBitmap = remember { ImageBitmap(8, 8) }
    val clipTriangle = remember {
        Path().apply {
            moveTo(0f, 0f)
            lineTo(8f, 0f)
            lineTo(4f, 8f)
            close()
        }
    }
    val verticalGlassBrush = remember {
        Brush.verticalGradient(listOf(Color(0x44FFFFFF), Color(0x22141822), Color(0x55000000)))
    }
    val linearRimBrush = remember {
        Brush.linearGradient(
            listOf(Color(0x99FFFFFF), Color(0x22FFFFFF), Color(0x77FFFFFF)),
            start = Offset.Zero,
            end = Offset(24f, 24f)
        )
    }
    val radialGlowBrush = remember {
        Brush.radialGradient(
            listOf(Color(0x55FFFFFF), Color.Transparent),
            center = Offset(12f, 12f),
            radius = 12f
        )
    }

    Canvas(
        modifier = modifier
            .size(8.dp)
            .alpha(0.01f)
    ) {
        drawRect(color = Color(0xFF0A0C10), size = size)
        drawRoundRect(
            brush = verticalGlassBrush,
            cornerRadius = CornerRadius(4f, 4f),
            size = size
        )
        drawRoundRect(
            brush = linearRimBrush,
            cornerRadius = CornerRadius(4f, 4f),
            size = size,
            style = Stroke(width = 1.5f)
        )
        drawCircle(brush = radialGlowBrush, radius = size.minDimension * 0.45f)
        clipPath(clipTriangle) {
            drawRect(color = Color.White.copy(alpha = 0.2f), size = size)
        }
        drawImage(tinyBitmap, topLeft = Offset.Zero)
    }
}
