// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.domain.model.NavBarStyleMode
import kotlin.math.abs
import kotlin.math.roundToInt

private val StyledBarDarkBg = Color(0xF20B1116)
private val StyledBarDarkSurface = Color(0xFF101920)
private val StyledInactiveTint = Color(0xFFA7B7C2)

/**
 * Resolves the neon highlight color for the 5 custom stylized navigation bars.
 * Honors vibrant user theme accents and defaults to signature cyan-teal when monochrome.
 */
@Composable
private fun rememberNeonNavAccent(): Color {
    val accent = KestrelTheme.colors.accent
    return remember(accent) {
        val maxC = maxOf(accent.red, accent.green, accent.blue)
        val minC = minOf(accent.red, accent.green, accent.blue)
        val sat = if (maxC > 0f) (maxC - minC) / maxC else 0f
        if (sat < 0.14f) Color(0xFF39E6E2) else accent
    }
}

/**
 * Renders the user-selected custom navigation bar across the app (or inside interactive previews):
 * - [NavBarStyleMode.DARK_NEON_LENS]
 * - [NavBarStyleMode.BOUNCE]
 * - [NavBarStyleMode.NEON_WAVE]
 * - [NavBarStyleMode.SPOTLIGHT]
 * - [NavBarStyleMode.FLOATING_BUTTON]
 * - [NavBarStyleMode.CLASSIC]
 */
@Composable
fun StyledBottomNavBar(
    items: List<GlassDockItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    style: NavBarStyleMode,
    glassGlow: Boolean = true,
    modifier: Modifier = Modifier,
    horizontalMargin: Dp = 14.dp,
    bottomPadding: Dp = 12.dp,
    maxBarWidth: Dp = 420.dp
) {
    if (items.isEmpty()) return

    if (style == NavBarStyleMode.CLASSIC) {
        ClassicBottomNavBar(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier
        )
        return
    }

    val neon = rememberNeonNavAccent()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val count = items.size
    val hasValidSelection = selectedIndex in items.indices
    val clampedIndex = selectedIndex.coerceIn(0, count - 1)
    val currentOnSelect by rememberUpdatedState(onSelect)

    var dragSlot by remember { mutableStateOf<Float?>(null) }
    var lastHapticSlot by remember { mutableIntStateOf(-1) }
    val targetSlot = dragSlot ?: clampedIndex.toFloat()

    val animatedSlot by animateFloatAsState(
        targetValue = targetSlot,
        animationSpec = spring(
            dampingRatio = if (style == NavBarStyleMode.BOUNCE) 0.62f else 0.76f,
            stiffness = if (style == NavBarStyleMode.BOUNCE) 380f else 440f
        ),
        label = "styledNavSlide"
    )
    val activeAlpha by animateFloatAsState(
        targetValue = if (hasValidSelection || dragSlot != null) 1f else 0f,
        animationSpec = tween(160),
        label = "styledNavActiveAlpha"
    )

    // Extra vertical bounce kick when switching tabs in BOUNCE / FLOATING_BUTTON
    val bounceKick = remember { Animatable(1f) }
    LaunchedEffect(selectedIndex, style) {
        if (hasValidSelection && (style == NavBarStyleMode.BOUNCE || style == NavBarStyleMode.FLOATING_BUTTON)) {
            bounceKick.snapTo(0.86f)
            bounceKick.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.48f, stiffness = 460f)
            )
        }
    }

    val hasProtrudingTop = style == NavBarStyleMode.BOUNCE ||
        style == NavBarStyleMode.FLOATING_BUTTON ||
        style == NavBarStyleMode.NEON_WAVE
    val barHeight = when (style) {
        NavBarStyleMode.BOUNCE,
        NavBarStyleMode.FLOATING_BUTTON -> 56.dp
        else -> 60.dp
    }
    val topHeadroom = when (style) {
        NavBarStyleMode.BOUNCE -> 24.dp
        NavBarStyleMode.FLOATING_BUTTON -> 20.dp
        NavBarStyleMode.NEON_WAVE -> 12.dp
        else -> 0.dp
    }
    val totalHeight = barHeight + topHeadroom
    val labelSize = if (count >= 6) 9.5.sp else 10.5.sp
    val sideInset = if (count >= 6) 6.dp else 10.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalMargin)
            .padding(bottom = bottomPadding),
        contentAlignment = Alignment.BottomCenter
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = maxBarWidth)
                .fillMaxWidth()
                .height(totalHeight)
        ) {
            val totalWidthPx = with(density) { maxWidth.toPx() }
            val barHeightPx = with(density) { barHeight.toPx() }
            val topHeadroomPx = with(density) { topHeadroom.toPx() }
            val sideInsetPx = with(density) { sideInset.toPx() }
            val contentWidthPx = (totalWidthPx - sideInsetPx * 2f).coerceAtLeast(1f)
            val slotWidthPx = contentWidthPx / count.toFloat()
            val activeCenterX = sideInsetPx + (animatedSlot + 0.5f) * slotWidthPx

            // Outer ambient glow beneath bar when enabled
            val ambientGlowMod = if (glassGlow) {
                Modifier.drawBehind {
                    if (activeAlpha <= 0.01f) return@drawBehind
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                neon.copy(alpha = 0.24f * activeAlpha),
                                neon.copy(alpha = 0.08f * activeAlpha),
                                Color.Transparent
                            ),
                            center = Offset(activeCenterX, topHeadroomPx + barHeightPx * 0.55f),
                            radius = (slotWidthPx * 1.45f).coerceAtLeast(1f)
                        ),
                        radius = (slotWidthPx * 1.45f).coerceAtLeast(1f),
                        center = Offset(activeCenterX, topHeadroomPx + barHeightPx * 0.55f)
                    )
                }
            } else {
                Modifier
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(ambientGlowMod)
                    .pointerInput(count, sideInsetPx, slotWidthPx) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                val raw = ((offset.x - sideInsetPx) / slotWidthPx - 0.5f)
                                    .coerceIn(0f, (count - 1).toFloat())
                                dragSlot = raw
                                val idx = raw.roundToInt().coerceIn(0, count - 1)
                                lastHapticSlot = idx
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val raw = ((change.position.x - sideInsetPx) / slotWidthPx - 0.5f)
                                    .coerceIn(0f, (count - 1).toFloat())
                                dragSlot = raw
                                val idx = raw.roundToInt().coerceIn(0, count - 1)
                                if (idx != lastHapticSlot) {
                                    lastHapticSlot = idx
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            },
                            onDragEnd = {
                                val chosen = (dragSlot ?: clampedIndex.toFloat())
                                    .roundToInt()
                                    .coerceIn(0, count - 1)
                                dragSlot = null
                                lastHapticSlot = -1
                                currentOnSelect(chosen)
                            },
                            onDragCancel = {
                                dragSlot = null
                                lastHapticSlot = -1
                            }
                        )
                    }
            ) {
                // ---- Background Layer per Design ----
                when (style) {
                    NavBarStyleMode.DARK_NEON_LENS -> {
                        DarkNeonLensBackground(
                            activeCenterX = activeCenterX,
                            slotWidthPx = slotWidthPx,
                            activeAlpha = activeAlpha,
                            neon = neon,
                            glassGlow = glassGlow,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(barHeight)
                        )
                    }

                    NavBarStyleMode.SPOTLIGHT -> {
                        SpotlightBackground(
                            activeCenterX = activeCenterX,
                            slotWidthPx = slotWidthPx,
                            activeAlpha = activeAlpha,
                            neon = neon,
                            glassGlow = glassGlow,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(barHeight)
                        )
                    }

                    NavBarStyleMode.NEON_WAVE -> {
                        NeonWaveBackground(
                            activeCenterX = activeCenterX,
                            slotWidthPx = slotWidthPx,
                            topHeadroomPx = topHeadroomPx,
                            activeAlpha = activeAlpha,
                            neon = neon,
                            glassGlow = glassGlow,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    NavBarStyleMode.BOUNCE,
                    NavBarStyleMode.FLOATING_BUTTON -> {
                        PillBarShell(
                            neon = neon,
                            activeCenterX = activeCenterX,
                            activeAlpha = activeAlpha,
                            showCenterHalo = style == NavBarStyleMode.FLOATING_BUTTON,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(barHeight)
                        )
                    }

                    else -> Unit
                }

                // ---- Foreground Tab Slots ----
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(barHeight)
                        .padding(horizontal = sideInset),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items.forEachIndexed { index, item ->
                        val isActive = if (dragSlot != null) {
                            index == animatedSlot.roundToInt().coerceIn(0, count - 1)
                        } else {
                            index == selectedIndex
                        }
                        val proximity = if (activeAlpha > 0.05f) {
                            (1f - abs(animatedSlot - index)).coerceIn(0f, 1f) * activeAlpha
                        } else {
                            0f
                        }

                        val tintColor by animateColorAsState(
                            targetValue = when {
                                isActive -> Color.White
                                proximity > 0.3f -> lerp(StyledInactiveTint, Color.White, proximity)
                                else -> StyledInactiveTint
                            },
                            animationSpec = tween(150),
                            label = "styledNavTint"
                        )
                        val labelColor by animateColorAsState(
                            targetValue = if (isActive) {
                                when (style) {
                                    NavBarStyleMode.DARK_NEON_LENS,
                                    NavBarStyleMode.SPOTLIGHT,
                                    NavBarStyleMode.NEON_WAVE -> neon.copy(alpha = 0.96f)
                                    NavBarStyleMode.FLOATING_BUTTON -> Color.White
                                    NavBarStyleMode.BOUNCE -> Color.White
                                    else -> Color.White
                                }
                            } else {
                                StyledInactiveTint
                            },
                            animationSpec = tween(150),
                            label = "styledNavLabelTint"
                        )

                        val interactionSource = remember { MutableInteractionSource() }
                        val iconLiftY by animateDpAsState(
                            targetValue = if (style == NavBarStyleMode.NEON_WAVE && isActive) (-2).dp else 0.dp,
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                            label = "waveIconLift"
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .semantics {
                                    selected = isActive
                                    contentDescription = item.label
                                }
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    role = Role.Tab
                                ) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnSelect(index)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            when (style) {
                                NavBarStyleMode.BOUNCE -> {
                                    if (isActive && hasValidSelection) {
                                        // Icon popped up into the floating Bounce orb above; keep label + dot inside slot
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(bottom = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Bottom
                                        ) {
                                            Text(
                                                text = item.label,
                                                color = Color.White,
                                                fontSize = labelSize,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Clip,
                                                textAlign = TextAlign.Center
                                            )
                                            Spacer(modifier = Modifier.height(3.dp))
                                            Box(
                                                modifier = Modifier
                                                    .size(4.dp)
                                                    .clip(CircleShape)
                                                    .background(neon)
                                            )
                                        }
                                    } else {
                                        StandardSlotContent(
                                            item = item,
                                            isActive = false,
                                            iconColor = tintColor,
                                            labelColor = labelColor,
                                            labelSize = labelSize.value
                                        )
                                    }
                                }

                                NavBarStyleMode.FLOATING_BUTTON -> {
                                    if (isActive && hasValidSelection) {
                                        // Active icon sits in the hovering Floating Button above; label anchors at bottom
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(bottom = 8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Bottom
                                        ) {
                                            Text(
                                                text = item.label,
                                                color = neon,
                                                fontSize = labelSize,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Clip,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    } else {
                                        StandardSlotContent(
                                            item = item,
                                            isActive = false,
                                            iconColor = tintColor,
                                            labelColor = labelColor,
                                            labelSize = labelSize.value
                                        )
                                    }
                                }

                                else -> {
                                    StandardSlotContent(
                                        item = item,
                                        isActive = isActive,
                                        iconColor = if (isActive && style == NavBarStyleMode.DARK_NEON_LENS) neon else tintColor,
                                        labelColor = labelColor,
                                        labelSize = labelSize.value,
                                        iconOffsetY = iconLiftY
                                    )
                                }
                            }
                        }
                    }
                }

                // ---- Protruding Floating Orbs for BOUNCE and FLOATING_BUTTON ----
                if (hasProtrudingTop && activeAlpha > 0.05f &&
                    (style == NavBarStyleMode.BOUNCE || style == NavBarStyleMode.FLOATING_BUTTON)
                ) {
                    val activeSlotIdx = animatedSlot.roundToInt().coerceIn(0, count - 1)
                    val activeItem = items[activeSlotIdx]
                    val orbSize = if (style == NavBarStyleMode.BOUNCE) 46.dp else 42.dp
                    val orbSizePx = with(density) { orbSize.toPx() }
                    val orbCenterY = if (style == NavBarStyleMode.BOUNCE) {
                        topHeadroomPx * 0.94f
                    } else {
                        topHeadroomPx * 0.92f
                    }
                    val orbX = (activeCenterX - orbSizePx / 2f).roundToInt()
                    val orbY = (orbCenterY - orbSizePx / 2f).roundToInt()

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(orbX, orbY) }
                            .size(orbSize)
                            .graphicsLayer {
                                scaleX = bounceKick.value
                                scaleY = bounceKick.value
                                alpha = activeAlpha
                            }
                            .drawBehind {
                                if (style == NavBarStyleMode.BOUNCE) {
                                    if (glassGlow) {
                                        drawCircle(
                                            brush = Brush.radialGradient(
                                                colors = listOf(
                                                    neon.copy(alpha = 0.42f),
                                                    neon.copy(alpha = 0.12f),
                                                    Color.Transparent
                                                )
                                            ),
                                            radius = size.minDimension * 0.85f
                                        )
                                    }
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                lerp(StyledBarDarkSurface, neon, 0.24f),
                                                StyledBarDarkBg
                                            )
                                        )
                                    )
                                    drawCircle(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                neon,
                                                neon.copy(alpha = 0.45f)
                                            )
                                        ),
                                        style = Stroke(width = 1.8.dp.toPx())
                                    )
                                } else {
                                    // FLOATING_BUTTON radiant hub orb
                                    if (glassGlow) {
                                        drawCircle(
                                            brush = Brush.radialGradient(
                                                colors = listOf(
                                                    neon.copy(alpha = 0.56f),
                                                    neon.copy(alpha = 0.18f),
                                                    Color.Transparent
                                                )
                                            ),
                                            radius = size.minDimension * 0.92f
                                        )
                                    }
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                lerp(StyledBarDarkSurface, neon, 0.52f),
                                                lerp(Color(0xFF0A1418), neon, 0.30f)
                                            )
                                        )
                                    )
                                    drawCircle(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                Color.White.copy(alpha = 0.72f),
                                                neon.copy(alpha = 0.85f),
                                                neon.copy(alpha = 0.30f)
                                            )
                                        ),
                                        style = Stroke(width = 1.6.dp.toPx())
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        DockItemGraphic(
                            item = activeItem,
                            selected = true,
                            tint = Color.White,
                            size = 20.dp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StandardSlotContent(
    item: GlassDockItem,
    isActive: Boolean,
    iconColor: Color,
    labelColor: Color,
    labelSize: Float,
    iconOffsetY: Dp = 0.dp
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(modifier = Modifier.offset(y = iconOffsetY)) {
            DockItemGraphic(
                item = item,
                selected = isActive,
                tint = iconColor,
                size = 20.dp
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = item.label,
            color = labelColor,
            fontSize = labelSize.sp,
            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun DockItemGraphic(
    item: GlassDockItem,
    selected: Boolean,
    tint: Color,
    size: Dp
) {
    if (!item.profileAvatarUrl.isNullOrBlank()) {
        AsyncImage(
            model = rememberKestrelImageRequest(item.profileAvatarUrl, emptyMap(), 80, 80),
            contentDescription = item.label,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .border(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = tint.copy(alpha = if (selected) 0.95f else 0.6f),
                    shape = CircleShape
                )
        )
    } else {
        Icon(
            imageVector = if (selected) item.selectedIcon else item.icon,
            contentDescription = item.label,
            tint = tint,
            modifier = Modifier.size(size)
        )
    }
}

@Composable
private fun DarkNeonLensBackground(
    activeCenterX: Float,
    slotWidthPx: Float,
    activeAlpha: Float,
    neon: Color,
    glassGlow: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val pillCorner = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = StyledBarDarkBg,
            cornerRadius = pillCorner
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.11f),
            cornerRadius = pillCorner,
            style = Stroke(width = 1.dp.toPx())
        )

        if (activeAlpha > 0.01f) {
            val lensW = (slotWidthPx * 0.92f).coerceIn(48.dp.toPx(), 68.dp.toPx())
            val lensH = size.height - 6.dp.toPx()
            val lensL = (activeCenterX - lensW / 2f).coerceIn(3.dp.toPx(), (size.width - lensW - 3.dp.toPx()).coerceAtLeast(3.dp.toPx()))
            val lensTop = (size.height - lensH) / 2f
            val lensCorner = CornerRadius(lensH / 2f, lensH / 2f)

            if (glassGlow) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            neon.copy(alpha = 0.34f * activeAlpha),
                            neon.copy(alpha = 0.10f * activeAlpha),
                            Color.Transparent
                        ),
                        center = Offset(activeCenterX, size.height * 0.45f),
                        radius = lensW * 0.85f
                    ),
                    radius = lensW * 0.85f,
                    center = Offset(activeCenterX, size.height * 0.45f)
                )
            }

            // Inner frosted dark lens body
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        lerp(Color(0xFF1A2A32), neon, 0.25f).copy(alpha = 0.72f * activeAlpha),
                        Color(0xFF0A1116).copy(alpha = 0.78f * activeAlpha)
                    ),
                    startY = lensTop,
                    endY = lensTop + lensH
                ),
                topLeft = Offset(lensL, lensTop),
                size = Size(lensW, lensH),
                cornerRadius = lensCorner
            )

            // Glowing top crescent rim
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        neon.copy(alpha = 0.95f * activeAlpha),
                        neon.copy(alpha = 0.30f * activeAlpha),
                        Color.White.copy(alpha = 0.06f * activeAlpha)
                    ),
                    startY = lensTop,
                    endY = lensTop + lensH
                ),
                topLeft = Offset(lensL, lensTop),
                size = Size(lensW, lensH),
                cornerRadius = lensCorner,
                style = Stroke(width = 1.5.dp.toPx())
            )
        }
    }
}

@Composable
private fun SpotlightBackground(
    activeCenterX: Float,
    slotWidthPx: Float,
    activeAlpha: Float,
    neon: Color,
    glassGlow: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val pillCorner = CornerRadius(size.height / 2f, size.height / 2f)
        val pillPath = Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = size.height,
                    cornerRadius = pillCorner
                )
            )
        }

        drawPath(path = pillPath, color = StyledBarDarkBg)

        if (activeAlpha > 0.01f) {
            val emitterHalfW = 12.dp.toPx()
            val beamBottomHalfW = (slotWidthPx * 0.46f).coerceIn(24.dp.toPx(), 42.dp.toPx())
            val conePath = Path().apply {
                moveTo(activeCenterX - emitterHalfW, 2.dp.toPx())
                lineTo(activeCenterX + emitterHalfW, 2.dp.toPx())
                lineTo(activeCenterX + beamBottomHalfW, size.height)
                lineTo(activeCenterX - beamBottomHalfW, size.height)
                close()
            }

            clipPath(pillPath) {
                drawPath(
                    path = conePath,
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to neon.copy(alpha = (if (glassGlow) 0.48f else 0.34f) * activeAlpha),
                            0.55f to neon.copy(alpha = 0.18f * activeAlpha),
                            1.0f to neon.copy(alpha = 0.02f * activeAlpha)
                        ),
                        startY = 0f,
                        endY = size.height
                    )
                )
            }

            // Bright top emitter bar
            val emitterH = 3.dp.toPx()
            drawRoundRect(
                color = neon.copy(alpha = activeAlpha),
                topLeft = Offset(activeCenterX - emitterHalfW, 0.5.dp.toPx()),
                size = Size(emitterHalfW * 2f, emitterH),
                cornerRadius = CornerRadius(emitterH / 2f, emitterH / 2f)
            )
            if (glassGlow) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            neon.copy(alpha = 0.55f * activeAlpha),
                            Color.Transparent
                        ),
                        center = Offset(activeCenterX, 2.dp.toPx()),
                        radius = 22.dp.toPx()
                    ),
                    radius = 22.dp.toPx(),
                    center = Offset(activeCenterX, 2.dp.toPx())
                )
            }
        }

        drawRoundRect(
            color = Color.White.copy(alpha = 0.11f),
            cornerRadius = pillCorner,
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

@Composable
private fun NeonWaveBackground(
    activeCenterX: Float,
    slotWidthPx: Float,
    topHeadroomPx: Float,
    activeAlpha: Float,
    neon: Color,
    glassGlow: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val topY = topHeadroomPx
        val bottomY = size.height
        val barH = (bottomY - topY).coerceAtLeast(1f)
        val radius = barH / 2f
        val crestH = (topHeadroomPx * 0.86f * activeAlpha).coerceAtLeast(0f)
        val halfWaveW = (slotWidthPx * 0.60f).coerceIn(26.dp.toPx(), 44.dp.toPx())
        val waveCx = activeCenterX.coerceIn(radius + halfWaveW, (size.width - radius - halfWaveW).coerceAtLeast(radius + halfWaveW))

        val wavePath = Path().apply {
            moveTo(radius, topY)
            if (crestH > 0.5f && waveCx - halfWaveW > radius) {
                lineTo(waveCx - halfWaveW, topY)
                cubicTo(
                    waveCx - halfWaveW * 0.45f, topY,
                    waveCx - halfWaveW * 0.36f, topY - crestH,
                    waveCx, topY - crestH
                )
                cubicTo(
                    waveCx + halfWaveW * 0.36f, topY - crestH,
                    waveCx + halfWaveW * 0.45f, topY,
                    waveCx + halfWaveW, topY
                )
            }
            lineTo(size.width - radius, topY)
            arcTo(
                rect = Rect(size.width - barH, topY, size.width, bottomY),
                startAngleDegrees = -90f,
                sweepAngleDegrees = 180f,
                forceMoveTo = false
            )
            lineTo(radius, bottomY)
            arcTo(
                rect = Rect(0f, topY, barH, bottomY),
                startAngleDegrees = 90f,
                sweepAngleDegrees = 180f,
                forceMoveTo = false
            )
            close()
        }

        drawPath(path = wavePath, color = StyledBarDarkBg)

        if (activeAlpha > 0.01f) {
            clipPath(wavePath) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            neon.copy(alpha = (if (glassGlow) 0.40f else 0.24f) * activeAlpha),
                            neon.copy(alpha = 0.08f * activeAlpha),
                            Color.Transparent
                        ),
                        center = Offset(activeCenterX, topY + barH * 0.25f),
                        radius = halfWaveW * 1.4f
                    ),
                    radius = halfWaveW * 1.4f,
                    center = Offset(activeCenterX, topY + barH * 0.25f)
                )
            }
        }

        // Base subtle rim
        drawPath(
            path = wavePath,
            color = Color.White.copy(alpha = 0.14f),
            style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Glowing neon wave outline localized smoothly around the active crest
        if (activeAlpha > 0.01f) {
            val glowSpan = halfWaveW * 1.9f
            val gStart = (activeCenterX - glowSpan).coerceAtLeast(0f)
            val gEnd = (activeCenterX + glowSpan).coerceAtMost(size.width)
            val neonBrush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    neon.copy(alpha = 0.92f * activeAlpha),
                    Color.White.copy(alpha = 0.95f * activeAlpha),
                    neon.copy(alpha = 0.92f * activeAlpha),
                    Color.Transparent
                ),
                startX = gStart,
                endX = gEnd.coerceAtLeast(gStart + 1f)
            )
            if (glassGlow) {
                drawPath(
                    path = wavePath,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            neon.copy(alpha = 0.34f * activeAlpha),
                            Color.Transparent
                        ),
                        startX = gStart,
                        endX = gEnd.coerceAtLeast(gStart + 1f)
                    ),
                    style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            drawPath(
                path = wavePath,
                brush = neonBrush,
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

@Composable
private fun PillBarShell(
    neon: Color,
    activeCenterX: Float,
    activeAlpha: Float,
    showCenterHalo: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val corner = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = StyledBarDarkBg, cornerRadius = corner)

        if (showCenterHalo && activeAlpha > 0.01f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        neon.copy(alpha = 0.28f * activeAlpha),
                        Color.Transparent
                    ),
                    center = Offset(activeCenterX, 0f),
                    radius = 36.dp.toPx()
                ),
                radius = 36.dp.toPx(),
                center = Offset(activeCenterX, 0f)
            )
        }

        drawRoundRect(
            color = Color.White.copy(alpha = 0.12f),
            cornerRadius = corner,
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

@Composable
fun ClassicBottomNavBar(
    items: List<GlassDockItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return
    val colors = KestrelTheme.colors
    val neon = colors.accent
    val bg = if (colors.amoledBlack) Color(0xF50B0B0E) else colors.surfaceLow.copy(alpha = 0.96f)
    val labelSize = if (items.size >= 6) 9.5.sp else 10.5.sp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(bg)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(color = colors.borderSubtle, thickness = 0.8.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { index, item ->
                val isSelected = index == selectedIndex
                val tint = if (isSelected) neon else colors.textSecondary
                val interactionSource = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab
                        ) { onSelect(index) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    DockItemGraphic(
                        item = item,
                        selected = isSelected,
                        tint = tint,
                        size = 20.dp
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = item.label,
                        color = tint,
                        fontSize = labelSize,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip
                    )
                }
            }
        }
    }
}
