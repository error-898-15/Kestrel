// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * Zero-overhead pass-through keeping caller compatibility while ensuring
 * zero per-card coroutine/Animatable/layoutInfo allocations during 120–160Hz scrolls.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun Modifier.posterReveal(
    index: Int = 0,
    listState: LazyListState? = null
): Modifier = this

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
