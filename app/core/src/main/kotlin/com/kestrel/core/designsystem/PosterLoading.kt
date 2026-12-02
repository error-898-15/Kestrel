// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.decode.DataSource
import coil3.request.ImageRequest
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------------------------
// Poster loading animation
//
//  * While a poster downloads / decodes a soft shimmer sweeps over the card (it only appears if the
//    poster takes longer than ~140 ms, so fast loads never flash).
//  * When the poster arrives it fades in with a tiny "settle" zoom (1.05 -> 1.0).
//  * Posters that are already in the memory cache are shown instantly (no animation), so scrolling
//    back over rows never flickers.
//  * Every animated value is read inside draw / graphicsLayer lambdas only, so the animation never
//    triggers recomposition and stays smooth while scrolling.
// ---------------------------------------------------------------------------------------------

private const val SHIMMER_DELAY_MS = 140L
private const val SHIMMER_PERIOD_MS = 1250
private const val REVEAL_MS = 300

/** One looping 0..1 phase. Share one state between many placeholders so they sweep in sync. */
@Composable
fun rememberShimmerPhase(): State<Float> {
    val transition = rememberInfiniteTransition(label = "kestrelShimmer")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(SHIMMER_PERIOD_MS, easing = LinearEasing)),
        label = "kestrelShimmerPhase"
    )
}

/**
 * PERF: ONE shimmer clock shared by every poster placeholder on the screen.
 *
 * Before, every poster that was still loading started its own infinite animation. While a provider
 * is loading, dozens of cards wait for their artwork at the same time, which meant dozens of
 * animations (and dozens of gradient allocations per frame) competing with scrolling. Now there is
 * a single clock, and it only ticks while at least one placeholder is actually on screen (so an
 * idle screen costs nothing and the display can drop to a low refresh rate).
 */
@Stable
class ShimmerClock {
    internal val phaseState = mutableFloatStateOf(0f)
    internal val users = mutableIntStateOf(0)

    val phase: State<Float> get() = phaseState

    fun acquire() {
        users.intValue = users.intValue + 1
    }

    fun release() {
        users.intValue = (users.intValue - 1).coerceAtLeast(0)
    }
}

val LocalShimmerClock = staticCompositionLocalOf<ShimmerClock?> { null }

@Composable
fun rememberShimmerClock(): ShimmerClock {
    val clock = remember { ShimmerClock() }
    LaunchedEffect(clock) {
        snapshotFlow { clock.users.intValue > 0 }.collectLatest { active ->
            if (active) {
                val start = withFrameNanos { it }
                while (true) {
                    withFrameNanos { now ->
                        val elapsedMs = (now - start) / 1_000_000L
                        clock.phaseState.floatValue =
                            (elapsedMs % SHIMMER_PERIOD_MS).toFloat() / SHIMMER_PERIOD_MS.toFloat()
                    }
                }
            }
        }
    }
    return clock
}

/** Flat surface colour with a light band sweeping across it. */
@Composable
fun ShimmerSurface(
    phase: State<Float>,
    modifier: Modifier = Modifier
) {
    val base = KestrelTheme.colors.surface
    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val band = w * 0.85f
            // PERF: the gradient is built once per size and only translated every frame
            // (it used to allocate a new gradient shader on every single frame).
            val bandBrush = Brush.linearGradient(
                colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.10f), Color.Transparent),
                start = Offset.Zero,
                end = Offset(band, size.height * 0.4f)
            )
            val bandSize = Size(band, size.height)
            onDrawBehind {
                drawRect(base)
                // the band travels from fully left of the card to fully right of it
                val x = -band + (w + band) * phase.value
                translate(left = x) {
                    drawRect(brush = bandBrush, size = bandSize)
                }
            }
        }
    )
}

@Composable
private fun DelayedShimmer(modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SHIMMER_DELAY_MS)
        visible = true
    }
    if (visible) {
        val clock = LocalShimmerClock.current
        if (clock != null) {
            DisposableEffect(clock) {
                clock.acquire()
                onDispose { clock.release() }
            }
            ShimmerSurface(phase = clock.phase, modifier = modifier)
        } else {
            ShimmerSurface(phase = rememberShimmerPhase(), modifier = modifier)
        }
    }
}

/**
 * Drop-in replacement for AsyncImage that shows a shimmer while loading and fades the image in.
 * The caller decides the size / clipping / background through [modifier].
 *
 * Build [model] with [rememberKestrelFadeRequest] (Coil's own crossfade disabled).
 */
@Composable
fun KestrelFadeImage(
    model: ImageRequest?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    shimmer: Boolean = true
) {
    if (model == null) {
        // No artwork at all: keep the plain card surface (an endless shimmer would be misleading).
        Box(modifier)
        return
    }

    val scope = rememberCoroutineScope()
    // 1f by default: while nothing has been decoded yet nothing is drawn anyway, so the first
    // frame of a memory-cache hit is already fully visible (no flash).
    val reveal = remember(model) { Animatable(1f) }
    var loading by remember(model) { mutableStateOf(true) }

    Box(modifier) {
        if (shimmer && loading) {
            DelayedShimmer(Modifier.fillMaxSize())
        }
        AsyncImage(
            model = model,
            contentDescription = contentDescription,
            contentScale = contentScale,
            alignment = alignment,
            onSuccess = { success ->
                loading = false
                if (success.result.dataSource != DataSource.MEMORY_CACHE) {
                    // UNDISPATCHED: alpha is reset to 0 before the first frame that has the bitmap.
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        reveal.snapTo(0f)
                        reveal.animateTo(1f, tween(REVEAL_MS, easing = FastOutSlowInEasing))
                    }
                }
            },
            onError = { loading = false },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val r = reveal.value
                    alpha = r
                    val s = 1.05f - 0.05f * r
                    scaleX = s
                    scaleY = s
                }
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Skeleton rows (shown instead of a spinner while the first catalog rows are still loading)
// ---------------------------------------------------------------------------------------------

@Composable
fun PosterSkeletonCard(
    phase: State<Float>,
    modifier: Modifier = Modifier
) {
    val spacing = KestrelTheme.spacing
    Column(modifier = modifier.width(spacing.posterWidth)) {
        ShimmerSurface(
            phase = phase,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(spacing.posterCorner))
        )
        Spacer(modifier = Modifier.height(8.dp))
        ShimmerSurface(
            phase = phase,
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .height(11.dp)
                .clip(RoundedCornerShape(6.dp))
        )
        Spacer(modifier = Modifier.height(6.dp))
        ShimmerSurface(
            phase = phase,
            modifier = Modifier
                .fillMaxWidth(0.45f)
                .height(9.dp)
                .clip(RoundedCornerShape(5.dp))
        )
    }
}

@Composable
fun PosterSkeletonRow(
    phase: State<Float>,
    modifier: Modifier = Modifier,
    cardCount: Int = 6
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ShimmerSurface(
            phase = phase,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .width(140.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(6.dp))
        )
        LazyRow(
            userScrollEnabled = false,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(cardCount) {
                PosterSkeletonCard(phase = phase)
            }
        }
    }
}

/** A few shimmering poster rows, all driven by a single animation. */
@Composable
fun PosterSkeletonRows(
    modifier: Modifier = Modifier,
    rowCount: Int = 3
) {
    val phase = rememberShimmerPhase()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        repeat(rowCount) {
            PosterSkeletonRow(phase = phase)
        }
    }
}
