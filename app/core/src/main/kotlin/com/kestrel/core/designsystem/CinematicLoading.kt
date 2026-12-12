// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val CinematicEmerald = Color(0xFF10B981)
private val CinematicMint = Color(0xFF34D399)
private val CinematicBlue = Color(0xFF38BDF8)
private val CinematicDeepBlue = Color(0xFF2563EB)
private val CinematicObsidian = Color(0xFF06070B)
private val CinematicCardSurface = Color(0xFF111520)
private val CinematicSlotFill = Color(0xFF1A2030)

/**
 * Full-screen dark cinematic loading overlay inspired by futuristic 3D glass card choreography:
 * - Deep obsidian radial canvas with subtle dot-matrix texture & glowing green/blue ambient blooms
 * - Top frosted status capsule with smooth animated indicator and truthful stage message
 * - 3D perspective-tilted glass card with smooth floating depth, wireframe slot outlines, and
 *   left-to-right emerald/cyan light-sweep shimmer
 * - Hardware-accelerated via graphicsLayer & drawWithCache so UI thread stays completely unblocked
 */
@Composable
fun KestrelCinematicLoadingOverlay(
    visible: Boolean,
    title: String,
    subtitle: String? = null,
    statusText: String? = null,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(260, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(320, easing = FastOutSlowInEasing)),
        modifier = modifier.fillMaxSize()
    ) {
        val transition = rememberInfiniteTransition(label = "kestrelCinematicLoading")
        val tiltProgress by transition.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "tilt3D"
        )
        val floatY by transition.animateFloat(
            initialValue = -5f,
            targetValue = 5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "floatY"
        )
        val shimmerPhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1550, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ltrShimmer"
        )
        val glowPulse by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "glowPulse"
        )

        val density = LocalDensity.current.density

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(CinematicObsidian)
                .drawWithCache {
                    val emeraldBloom = Brush.radialGradient(
                        colors = listOf(
                            CinematicEmerald.copy(alpha = 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.36f, size.height * 0.42f),
                        radius = size.maxDimension * 0.52f
                    )
                    val blueBloom = Brush.radialGradient(
                        colors = listOf(
                            CinematicBlue.copy(alpha = 0.15f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.66f, size.height * 0.54f),
                        radius = size.maxDimension * 0.50f
                    )
                    val dotSpacing = 26.dp.toPx()
                    val dotRadius = 1.1.dp.toPx()
                    val dotColor = Color.White.copy(alpha = 0.045f)
                    onDrawBehind {
                        drawRect(emeraldBloom)
                        drawRect(blueBloom)
                        // Subtle radial dot grid matching the 3D stage depth
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        val maxR = size.minDimension * 0.48f
                        var y = dotSpacing * 0.5f
                        while (y < size.height) {
                            var x = dotSpacing * 0.5f
                            while (x < size.width) {
                                val dx = x - cx
                                val dy = y - cy
                                val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                                if (dist < maxR) {
                                    val fade = (1f - dist / maxR).coerceIn(0f, 1f)
                                    drawCircle(
                                        color = dotColor.copy(alpha = 0.075f * fade),
                                        radius = dotRadius,
                                        center = Offset(x, y)
                                    )
                                }
                                x += dotSpacing
                            }
                            y += dotSpacing
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val isCompactScreen = maxWidth < 520.dp
            val cardWidth = if (isCompactScreen) {
                (maxWidth * 0.78f).coerceIn(220.dp, 310.dp)
            } else {
                (maxWidth * 0.36f).coerceIn(280.dp, 380.dp)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isCompactScreen) 20.dp else 24.dp)
            ) {
                // Top Animated Status Pill (only displayed when a real status message is provided)
                val resolvedStatus = statusText?.trim()?.takeIf { it.isNotEmpty() }
                if (resolvedStatus != null) {
                    CinematicStatusPill(
                        statusText = resolvedStatus,
                        shimmerPhase = shimmerPhase,
                        glowPulse = glowPulse
                    )
                }

                // Futuristic 3D Perspective Glass Card
                Box(
                    modifier = Modifier.width(cardWidth),
                    contentAlignment = Alignment.Center
                ) {
                    // Ambient layered green & blue under-glow behind the 3D card
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer {
                                scaleX = 1.24f
                                scaleY = 1.24f
                                alpha = glowPulse * 0.72f
                            }
                            .drawWithCache {
                                val glowBrush = Brush.linearGradient(
                                    colors = listOf(
                                        CinematicEmerald.copy(alpha = 0.24f),
                                        CinematicBlue.copy(alpha = 0.22f),
                                        CinematicDeepBlue.copy(alpha = 0.16f)
                                    ),
                                    start = Offset.Zero,
                                    end = Offset(size.width, size.height)
                                )
                                onDrawBehind {
                                    drawRoundRect(
                                        brush = glowBrush,
                                        cornerRadius = CornerRadius(28.dp.toPx(), 28.dp.toPx())
                                    )
                                }
                            }
                    )

                    // Tilted 3D Card Container
                    Cinematic3DGlassCard(
                        tiltProgress = tiltProgress,
                        floatY = floatY,
                        shimmerPhase = shimmerPhase,
                        glowPulse = glowPulse,
                        density = density,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Clean Typography Block: Title + Episode/Provider Subtitle
                Column(
                    modifier = Modifier.widthIn(max = 560.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (title.isNotBlank()) {
                        Text(
                            text = title,
                            fontSize = if (isCompactScreen) 20.sp else 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!subtitle.isNullOrBlank()) {
                        AnimatedContent(
                            targetState = subtitle,
                            transitionSpec = {
                                fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                            },
                            label = "cinematicLoadingSubtitle"
                        ) { currentSubtitle ->
                            Text(
                                text = currentSubtitle,
                                fontSize = if (isCompactScreen) 13.sp else 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.72f),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact 3D cinematic loader card for inline/dialog/sheet loading states (Details screen,
 * Server Selection resolving state, TV Home catalog loading), replacing basic spinners.
 */
@Composable
fun KestrelCinematicLoader(
    statusText: String? = null,
    subtitle: String? = null,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "kestrelInlineCinematicLoader")
    val tiltProgress by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "inlineTilt"
    )
    val floatY by transition.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "inlineFloat"
    )
    val shimmerPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1450, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "inlineShimmer"
    )
    val glowPulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.90f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "inlineGlow"
    )
    val density = LocalDensity.current.density

    if (compact) {
        Row(
            modifier = modifier
                .clip(RoundedCornerShape(16.dp))
                .background(CinematicCardSurface.copy(alpha = 0.92f))
                .border(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        listOf(
                            CinematicEmerald.copy(alpha = 0.42f * glowPulse),
                            CinematicBlue.copy(alpha = 0.42f * glowPulse)
                        )
                    ),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MiniCinematicCardBadge(
                shimmerPhase = shimmerPhase,
                glowPulse = glowPulse,
                size = 34.dp
            )
            Column(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (!statusText.isNullOrBlank()) {
                    AnimatedContent(
                        targetState = statusText,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "compactLoaderStatus"
                    ) { msg ->
                        Text(
                            text = msg,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 11.5.sp,
                        color = Color.White.copy(alpha = 0.64f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    } else {
        Column(
            modifier = modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!statusText.isNullOrBlank()) {
                CinematicStatusPill(
                    statusText = statusText,
                    shimmerPhase = shimmerPhase,
                    glowPulse = glowPulse
                )
            }
            Cinematic3DGlassCard(
                tiltProgress = tiltProgress,
                floatY = floatY,
                shimmerPhase = shimmerPhase,
                glowPulse = glowPulse,
                density = density,
                modifier = Modifier.width(240.dp)
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.68f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CinematicStatusPill(
    statusText: String,
    shimmerPhase: Float,
    glowPulse: Float
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(Color(0xFF0E131D))
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        CinematicEmerald.copy(alpha = 0.55f * glowPulse),
                        CinematicBlue.copy(alpha = 0.55f * glowPulse)
                    )
                ),
                shape = CircleShape
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        // Animated emerald/blue orbital ring badge (never a static circle)
        Box(
            modifier = Modifier
                .size(16.dp)
                .drawWithCache {
                    val strokeWidth = 2.dp.toPx()
                    val sweepBrush = Brush.sweepGradient(
                        colors = listOf(
                            CinematicEmerald,
                            CinematicBlue,
                            CinematicEmerald.copy(alpha = 0.15f),
                            CinematicEmerald
                        )
                    )
                    onDrawBehind {
                        drawCircle(
                            color = CinematicEmerald.copy(alpha = 0.22f),
                            style = Stroke(width = strokeWidth)
                        )
                        drawArc(
                            brush = sweepBrush,
                            startAngle = shimmerPhase * 360f,
                            sweepAngle = 220f,
                            useCenter = false,
                            style = Stroke(width = strokeWidth)
                        )
                    }
                }
        )
        AnimatedContent(
            targetState = statusText,
            transitionSpec = {
                fadeIn(tween(220)) togetherWith fadeOut(tween(180))
            },
            label = "cinematicPillText"
        ) { label ->
            Text(
                text = label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.94f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun Cinematic3DGlassCard(
    tiltProgress: Float,
    floatY: Float,
    shimmerPhase: Float,
    glowPulse: Float,
    density: Float,
    modifier: Modifier = Modifier
) {
    val cardShape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .graphicsLayer {
                cameraDistance = 16f * density
                rotationX = 10f + (tiltProgress * 3.5f)
                rotationY = tiltProgress * 8.5f
                translationY = floatY * density
            }
            .clip(cardShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF141926),
                        CinematicCardSurface,
                        Color(0xFF0C1018)
                    )
                )
            )
            .border(
                width = 1.1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        CinematicMint.copy(alpha = 0.42f * glowPulse),
                        CinematicBlue.copy(alpha = 0.36f * glowPulse),
                        Color.White.copy(alpha = 0.12f)
                    )
                ),
                shape = cardShape
            )
            .drawWithCache {
                val dashStroke = Stroke(
                    width = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), phase = shimmerPhase * 28f)
                )
                val rimColor = CinematicMint.copy(alpha = 0.14f * glowPulse)
                val insetPx = 6.dp.toPx()
                val cornerPx = 16.dp.toPx()
                onDrawWithContent {
                    drawContent()
                    drawRoundRect(
                        color = rimColor,
                        topLeft = Offset(insetPx, insetPx),
                        size = Size(size.width - insetPx * 2f, size.height - insetPx * 2f),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                        style = dashStroke
                    )
                }
            }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card header skeleton: Circular icon slot + name/title bars
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ShimmerSlot(
                phase = shimmerPhase,
                glowPulse = glowPulse,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ShimmerSlot(
                    phase = shimmerPhase,
                    glowPulse = glowPulse,
                    modifier = Modifier
                        .fillMaxWidth(0.42f)
                        .height(9.dp)
                        .clip(CircleShape)
                )
                ShimmerSlot(
                    phase = shimmerPhase,
                    glowPulse = glowPulse,
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .height(7.dp)
                        .clip(CircleShape)
                )
            }
        }

        // Main 16:9 cinema viewport slot with left-to-right green/blue light sweep
        ShimmerSlot(
            phase = shimmerPhase,
            glowPulse = glowPulse,
            isHeroViewport = true,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9.2f)
                .clip(RoundedCornerShape(13.dp))
        )

        // Bottom action/tag skeleton slots (exact slot geometry, zero layout shift)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShimmerSlot(
                    phase = shimmerPhase,
                    glowPulse = glowPulse,
                    modifier = Modifier
                        .width(42.dp)
                        .height(9.dp)
                        .clip(CircleShape)
                )
                ShimmerSlot(
                    phase = shimmerPhase,
                    glowPulse = glowPulse,
                    modifier = Modifier
                        .width(34.dp)
                        .height(9.dp)
                        .clip(CircleShape)
                )
            }
            ShimmerSlot(
                phase = shimmerPhase,
                glowPulse = glowPulse,
                modifier = Modifier
                    .width(22.dp)
                    .height(9.dp)
                    .clip(CircleShape)
            )
        }
    }
}

@Composable
private fun MiniCinematicCardBadge(
    shimmerPhase: Float,
    glowPulse: Float,
    size: Dp
) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                rotationX = 8f
                rotationY = -6f
            }
            .clip(shape)
            .background(CinematicSlotFill)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        CinematicEmerald.copy(alpha = 0.65f * glowPulse),
                        CinematicBlue.copy(alpha = 0.65f * glowPulse)
                    )
                ),
                shape = shape
            )
            .drawWithCache {
                val bandW = this.size.width * 0.9f
                val bandBrush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        CinematicMint.copy(alpha = 0.34f),
                        CinematicBlue.copy(alpha = 0.28f),
                        Color.Transparent
                    ),
                    start = Offset.Zero,
                    end = Offset(bandW, this.size.height)
                )
                val bandSize = Size(bandW, this.size.height)
                onDrawBehind {
                    val x = -bandW + (this.size.width + bandW) * shimmerPhase
                    translate(left = x) {
                        drawRect(brush = bandBrush, size = bandSize)
                    }
                }
            }
    )
}

@Composable
private fun ShimmerSlot(
    phase: Float,
    glowPulse: Float,
    isHeroViewport: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val bandW = w * 0.65f
            val baseColor = if (isHeroViewport) Color(0xFF171E2E) else CinematicSlotFill
            val highlightColor = if (isHeroViewport) {
                CinematicBlue.copy(alpha = 0.22f)
            } else {
                CinematicMint.copy(alpha = 0.18f)
            }
            val shimmerBrush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    CinematicEmerald.copy(alpha = 0.14f),
                    highlightColor,
                    Color.White.copy(alpha = if (isHeroViewport) 0.16f else 0.12f),
                    Color.Transparent
                ),
                start = Offset.Zero,
                end = Offset(bandW, h * 0.35f)
            )
            val outlineBrush = Brush.horizontalGradient(
                colors = listOf(
                    CinematicEmerald.copy(alpha = 0.28f * glowPulse),
                    CinematicBlue.copy(alpha = 0.28f * glowPulse)
                )
            )
            val bandSize = Size(bandW, h)
            val corner = CornerRadius(12.dp.toPx(), 12.dp.toPx())
            onDrawBehind {
                drawRect(baseColor)
                // Left-to-right shimmer sweep matching reading direction
                val x = -bandW + (w + bandW) * phase
                translate(left = x) {
                    drawRect(brush = shimmerBrush, size = bandSize)
                }
                if (isHeroViewport) {
                    drawRoundRect(
                        brush = outlineBrush,
                        cornerRadius = corner,
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
            }
        }
    )
}
