// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * Ultra-lightweight GPU-only entrance reveal for catalog posters & list cards as they enter
 * the viewport during horizontal or vertical scrolling (0 layout passes, 100% RenderNode).
 */
@Suppress("UNUSED_PARAMETER")
fun Modifier.posterReveal(
    index: Int = 0,
    listState: LazyListState? = null
): Modifier = composed {
    val progress = remember { Animatable(0f) }
    val slidePx = with(LocalDensity.current) { 18.dp.toPx() }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 230, easing = FastOutSlowInEasing)
        )
    }
    this.graphicsLayer {
        val p = progress.value
        alpha = 0.25f + 0.75f * p
        val s = 0.94f + 0.06f * p
        scaleX = s
        scaleY = s
        translationY = slidePx * (1f - p)
    }
}

/**
 * Smooth upward-rise + fade screen transition for tab switches (Home, Music, Manga, Novels,
 * Library, Settings) — GPU-only, zero frame drops on 120–160Hz displays.
 */
fun kestrelScreenEnterTransition(): EnterTransition =
    fadeIn(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)) +
        slideInVertically(
            animationSpec = tween(durationMillis = 230, easing = FastOutSlowInEasing),
            initialOffsetY = { fullHeight -> (fullHeight / 18).coerceIn(18, 72) }
        )

fun kestrelScreenExitTransition(): ExitTransition =
    fadeOut(animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing))

/**
 * Stock Compose fling with a stronger launch velocity => a longer, silkier glide
 * on 90 / 120 / 144 / 160 Hz displays without frame drops.
 */
@Composable
fun rememberKestrelFling(velocityBoost: Float = 1.24f): FlingBehavior {
    val base = ScrollableDefaults.flingBehavior()
    return remember(base, velocityBoost) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                val left = with(base) { performFling(initialVelocity * velocityBoost) }
                return left / velocityBoost
            }
        }
    }
}
