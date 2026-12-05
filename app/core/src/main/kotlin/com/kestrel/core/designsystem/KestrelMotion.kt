// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.min

// ---------------------------------------------------------------------------------------------
// Smooth-motion helpers (poster reveal + high refresh-rate friendly fling)
//
//  * posterReveal()        : posters spring in (fade + scale + rise) the moment they scroll into
//                            view, and posters that are sliding out of a horizontal row at the
//                            left / right edge softly shrink and fade ("liquid" edge motion).
//  * rememberKestrelFling(): the stock Compose fling with a slightly longer glide, so a flick
//                            keeps coasting smoothly on 90 / 120 / 144 / 160 Hz displays instead
//                            of stopping short.
//
// Every animated value is read ONLY inside graphicsLayer {} (draw phase), so none of this causes
// recomposition while the list is moving.
// ---------------------------------------------------------------------------------------------

private const val REVEAL_STAGGER_SLOTS = 5
private const val REVEAL_STAGGER_MS = 28L

/**
 * Poster entrance animation.
 *
 * @param index     position of the card inside its row / grid, used for a tiny stagger so a whole
 *                  row ripples in instead of popping in at once.
 * @param listState pass the state of the horizontal LazyRow that holds this card to also get the
 *                  soft shrink + fade while the card slides under the left / right edge.
 */
@Composable
fun Modifier.posterReveal(
    index: Int = 0,
    listState: LazyListState? = null
): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        val stagger = (index.coerceAtLeast(0) % REVEAL_STAGGER_SLOTS) * REVEAL_STAGGER_MS
        if (stagger > 0L) delay(stagger)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 320f)
        )
    }
    return this.graphicsLayer {
        val p = progress.value
        var scale = 0.86f + 0.14f * p
        var fade = p.coerceIn(0f, 1f)

        if (listState != null) {
            val info = listState.layoutInfo
            val visible = info.visibleItemsInfo
            var item: LazyListItemInfo? = null
            for (i in visible.indices) {
                if (visible[i].index == index) {
                    item = visible[i]
                    break
                }
            }
            if (item != null && item.size > 0) {
                val center = item.offset + item.size * 0.5f
                val gap = min(
                    center - info.viewportStartOffset,
                    info.viewportEndOffset - center
                )
                val edge = (1f - gap / (item.size * 0.5f)).coerceIn(0f, 1f)
                scale *= 1f - 0.08f * edge
                fade *= 1f - 0.40f * edge
            }
        }

        scaleX = scale
        scaleY = scale
        alpha = fade
        translationY = (1f - p) * 26.dp.toPx()
    }
}

/**
 * Stock Compose fling with a slightly stronger launch velocity => a longer, silkier glide.
 * Tune [velocityBoost] (1.0 = Compose default).
 */
@Composable
fun rememberKestrelFling(velocityBoost: Float = 1.15f): FlingBehavior {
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
