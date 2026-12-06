// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.foundation.border
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.domain.model.NavBarStyleMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// Lightweight GPU-only liquid-glass surfaces (no per-frame offscreen layer recording or BlurEffect
// re-rasterization during LazyColumn/LazyRow scrolling).
// ---------------------------------------------------------------------------------------------

@Stable
class GlassState internal constructor()

val LocalGlassState = compositionLocalOf<GlassState?> { null }

@Composable
fun rememberGlassState(): GlassState = remember { GlassState() }

/** Preserved for call-site compatibility; avoids offscreen full-screen re-recording on scroll. */
fun Modifier.glassSource(@Suppress("UNUSED_PARAMETER") state: GlassState): Modifier = this

/**
 * GPU-friendly frosted liquid-glass surface: translucent frosted base, tint, top sheen, and
 * light-catching gradient rim. Draw-only, never allocates GraphicsLayers or invalidates layout.
 */
private fun blendGlassPanelOver(bg: Color, fg: Color): Color {
    val aFg = fg.alpha
    if (aFg <= 0f) return bg
    val aBg = bg.alpha
    val outA = aFg + aBg * (1f - aFg)
    if (outA <= 0f) return Color.Transparent
    val inv = 1f - aFg
    return Color(
        red = (fg.red * aFg + bg.red * aBg * inv) / outA,
        green = (fg.green * aFg + bg.green * aBg * inv) / outA,
        blue = (fg.blue * aFg + bg.blue * aBg * inv) / outA,
        alpha = outA
    )
}

@Composable
fun Modifier.glassPanel(
    cornerRadius: Dp,
    @Suppress("UNUSED_PARAMETER") state: GlassState? = LocalGlassState.current,
    @Suppress("UNUSED_PARAMETER") blurRadius: Dp = 22.dp,
    tint: Color = Color.White.copy(alpha = 0.08f),
    rimColor: Color = Color.White,
    rimAlpha: Float = 0.5f,
    sheen: Boolean = true,
    depth: Boolean = true
): Modifier {
    val liquid = LocalKestrelLiquidGlass.current
    if (liquid.enabled) {
        return this.iosLiquidGlass(
            tokens = liquid,
            cornerRadius = cornerRadius,
            elevated = rimAlpha >= 0.7f
        )
    }
    val frostedBase = remember(tint) {
        if (tint.alpha < 0.28f) Color(0xA610131A) else Color.Transparent
    }
    return this.drawWithCache {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@drawWithCache onDrawBehind {}
        val r = min(cornerRadius.toPx(), min(w, h) / 2f)
        val radius = CornerRadius(r, r)
        val baseColor = blendGlassPanelOver(frostedBase, tint)
        val topColor = if (sheen) blendGlassPanelOver(baseColor, Color.White.copy(alpha = 0.13f)) else baseColor
        val bottomColor = if (depth) blendGlassPanelOver(baseColor, Color.Black.copy(alpha = 0.16f)) else baseColor
        val fillBrush = Brush.verticalGradient(
            0.0f to topColor,
            0.48f to baseColor,
            1.0f to bottomColor
        )
        val stroke = 1.dp.toPx()
        val rimBrush = Brush.linearGradient(
            colors = listOf(
                rimColor.copy(alpha = rimAlpha),
                rimColor.copy(alpha = 0.07f),
                rimColor.copy(alpha = 0.07f),
                rimColor.copy(alpha = rimAlpha * 0.65f)
            ),
            start = Offset.Zero,
            end = Offset(w, h)
        )
        val rimTopLeft = Offset(stroke / 2f, stroke / 2f)
        val rimSize = Size(w - stroke, h - stroke)
        val rimCorner = CornerRadius(max(r - stroke / 2f, 0f))
        val rimStyle = Stroke(width = stroke)

        onDrawBehind {
            drawRoundRect(brush = fillBrush, cornerRadius = radius)
            drawRoundRect(
                brush = rimBrush,
                topLeft = rimTopLeft,
                size = rimSize,
                cornerRadius = rimCorner,
                style = rimStyle
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Backgrounds
// ---------------------------------------------------------------------------------------------

enum class KestrelBackdrop { Dark, Purple }

@Composable
fun KestrelBackground(
    modifier: Modifier = Modifier,
    style: KestrelBackdrop = KestrelBackdrop.Dark,
    baseColorProvider: (() -> Color)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = KestrelTheme.colors
    val shimmerClock = rememberShimmerClock()
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val overlayBrush = when (style) {
                    KestrelBackdrop.Dark -> if (!colors.amoledBlack && w > 0f) {
                        Brush.radialGradient(
                            colors = listOf(colors.accent.copy(alpha = 0.12f), Color.Transparent),
                            center = Offset(w * 0.15f, 0f),
                            radius = w * 1.1f
                        )
                    } else null

                    KestrelBackdrop.Purple -> if (w > 0f) {
                        Brush.radialGradient(
                            colors = listOf(
                                colors.accent.copy(alpha = if (colors.amoledBlack) 0.14f else 0.24f),
                                Color.Transparent
                            ),
                            center = Offset(w * 0.1f, h * 0.05f),
                            radius = w * 1.0f
                        )
                    } else null
                }
                onDrawBehind {
                    drawRect(
                        color = if (style == KestrelBackdrop.Dark) {
                            baseColorProvider?.invoke() ?: colors.canvas
                        } else {
                            colors.canvas
                        }
                    )
                    if (overlayBrush != null) {
                        drawRect(brush = overlayBrush)
                    }
                }
            }
    ) {
        // PERF: every screen built on KestrelBackground shares ONE shimmer clock (see PosterLoading).
        CompositionLocalProvider(LocalShimmerClock provides shimmerClock) {
            content()
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Layout helpers
// ---------------------------------------------------------------------------------------------

private val NavBarHeight = 68.dp
private val NavBarOuterBottom = 12.dp

/** Space a scrolling screen must leave at the bottom so content clears the floating nav bar. */
@Composable
fun kestrelNavClearance(): Dp =
    NavBarHeight + NavBarOuterBottom + 20.dp +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

// ---------------------------------------------------------------------------------------------
// Controls
// ---------------------------------------------------------------------------------------------

@Composable
fun GlassCircleButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 44.dp,
    tint: Color = KestrelTheme.colors.textPrimary,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .size(diameter)
            .clip(CircleShape)
            .glassPanel(cornerRadius = diameter / 2)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(diameter * 0.5f)
        )
    }
}

@Composable
fun GlassChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
            .glassPanel(
                cornerRadius = 40.dp,
                tint = if (selected) colors.accentAmber.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.07f),
                rimColor = if (selected) colors.accentAmber else Color.White,
                rimAlpha = if (selected) 0.8f else 0.4f
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = if (selected) colors.accentAmber else colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun GlassSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
    onClear: (() -> Unit)? = null
) {
    val colors = KestrelTheme.colors
    val shape = RoundedCornerShape(32.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .glassPanel(cornerRadius = 32.dp, tint = Color.White.copy(alpha = 0.08f), rimAlpha = 0.5f)
    ) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = TextStyle(fontSize = 17.sp, color = colors.textPrimary),
            placeholder = {
                Text(
                    text = placeholder,
                    color = colors.textMuted,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = colors.textSecondary
                )
            },
            trailingIcon = {
                if (value.isNotEmpty() && onClear != null) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onClear),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = if (onSearch != null) ImeAction.Search else ImeAction.Done),
            keyboardActions = KeyboardActions(
                onSearch = { onSearch?.invoke() },
                onDone = { onSearch?.invoke() }
            ),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                errorContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                errorIndicatorColor = Color.Transparent,
                focusedTextColor = colors.textPrimary,
                unfocusedTextColor = colors.textPrimary,
                cursorColor = colors.accentAmber
            )
        )
    }
}

@Composable
fun GlassScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (onBack != null) {
            GlassCircleButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                onClick = onBack
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = TextStyle(
                    fontSize = if (onBack == null) 32.sp else 22.sp,
                    lineHeight = if (onBack == null) 38.sp else 28.sp,
                    fontWeight = if (onBack == null) FontWeight.Medium else FontWeight.SemiBold,
                    letterSpacing = (-0.4).sp
                ),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Sliding glass tab selector (used by Library)
// ---------------------------------------------------------------------------------------------

@Composable
fun GlassTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (labels.isEmpty()) return
    val colors = KestrelTheme.colors
    val density = LocalDensity.current
    val tabsHeight = 46.dp
    val inset = 4.dp
    val position by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "glassTabsPosition"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(tabsHeight)
            .glassPanel(cornerRadius = tabsHeight / 2, tint = Color.White.copy(alpha = 0.05f), rimAlpha = 0.4f)
    ) {
        val tabWidth = (maxWidth - inset * 2) / labels.size
        val tabWidthPx = with(density) { tabWidth.toPx() }
        val insetPx = with(density) { inset.toPx() }

        Box(
            modifier = Modifier
                .size(width = tabWidth, height = tabsHeight - inset * 2)
                .graphicsLayer {
                    translationX = insetPx + position * tabWidthPx
                    translationY = insetPx
                }
                .glassPanel(
                    cornerRadius = (tabsHeight - inset * 2) / 2,
                    tint = colors.accentAmber.copy(alpha = 0.2f),
                    rimColor = colors.accentAmber,
                    rimAlpha = 0.7f
                )
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = inset)
        ) {
            labels.forEachIndexed { index, label ->
                val interaction = remember { MutableInteractionSource() }
                val closeness = 1f - min(abs(position - index), 1f)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(interactionSource = interaction, indication = null) { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = lerp(colors.textSecondary, colors.accentAmber, closeness),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Floating liquid-glass bottom navigation with GPU-only scroll-collapse & smooth crimson capsule
// ---------------------------------------------------------------------------------------------

@Immutable
data class GlassNavItem(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
    val profileAvatarUrl: String? = null
)

@Composable
fun GlassNavBar(
    items: List<GlassNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    collapsed: Boolean = false,
    navBarStyle: NavBarStyleMode = NavBarStyleMode.ADAPTIVE,
    glassGlow: Boolean = true,
    @Suppress("UNUSED_PARAMETER") state: GlassState? = null
) {
    val count = items.size
    if (count == 0) return
    val density = LocalDensity.current
    val inset = 3.5.dp
    val maxIndex = (count - 1).toFloat()

    val colors = KestrelTheme.colors
    val crimsonAccent = colors.accent
    val inactiveTint = colors.textSecondary
    val barTint = if (colors.amoledBlack) Color(0xF20D0D10) else colors.surfaceLow.copy(alpha = 0.94f)
    val indicatorFill = colors.accent.copy(alpha = 0.22f)

    val effectiveCollapsed = when (navBarStyle) {
        NavBarStyleMode.ADAPTIVE -> collapsed
        NavBarStyleMode.ALWAYS_EXPANDED -> false
        NavBarStyleMode.ALWAYS_COMPACT -> true
        NavBarStyleMode.CLASSIC -> false
    }
    val isClassic = navBarStyle == NavBarStyleMode.CLASSIC

    val collapseFraction by animateFloatAsState(
        targetValue = if (effectiveCollapsed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f),
        label = "glassNavCollapse"
    )

    var dragPos by remember { mutableStateOf<Float?>(null) }
    val target = dragPos ?: selectedIndex.toFloat()
    val position by animateFloatAsState(
        targetValue = target,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "glassNavPosition"
    )

    val liquid = LocalKestrelLiquidGlass.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (glassGlow && !isClassic) {
                    Modifier.kestrelRadialGlow(glowColor = crimsonAccent, alpha = 0.26f)
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        val barWidth = maxWidth
        val barHeight = if (isClassic) 62.dp else NavBarHeight
        val labelAlpha = (1f - collapseFraction * 2.1f).coerceIn(0f, 1f)
        val iconShiftPx = with(density) { (-7.5f * (1f - collapseFraction)).dp.toPx() }
        val labelShiftPx = with(density) { 12.dp.toPx() }
        val collapseDropPx = with(density) { (6.dp * collapseFraction).toPx() }
        val cornerShape = if (isClassic) RoundedCornerShape(18.dp) else RoundedCornerShape(50)

        Box(
            modifier = Modifier
                .size(width = barWidth, height = barHeight)
                .graphicsLayer {
                    val sx = if (isClassic) 1f else (1f - 0.14f * collapseFraction)
                    val sy = if (isClassic) 1f else (1f - 0.16f * collapseFraction)
                    scaleX = sx
                    scaleY = sy
                    translationY = if (isClassic) 0f else collapseDropPx
                    transformOrigin = TransformOrigin(0.5f, 1f)
                }
                .clip(cornerShape)
                .then(
                    if (isClassic) {
                        Modifier.drawBehind {
                            drawRect(color = Color(0xF50B0B0E))
                            drawLine(
                                color = Color.White.copy(alpha = 0.10f),
                                start = Offset.Zero,
                                end = Offset(size.width, 0f),
                                strokeWidth = 1.dp.toPx()
                            )
                        }
                    } else if (liquid.enabled) {
                        Modifier.iosLiquidGlass(
                            tokens = liquid,
                            cornerRadius = 50.dp,
                            elevated = true
                        )
                    } else {
                        Modifier.drawBehind {
                            val w = size.width
                            val h = size.height
                            if (w <= 0f || h <= 0f) return@drawBehind
                            val r = h / 2f
                            val radius = CornerRadius(r, r)
                            drawRoundRect(color = barTint, cornerRadius = radius)
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.11f),
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.20f)
                                    ),
                                    startY = 0f,
                                    endY = h
                                ),
                                cornerRadius = radius
                            )
                            val stroke = 1.dp.toPx()
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.28f),
                                        Color.White.copy(alpha = 0.08f),
                                        Color.White.copy(alpha = 0.08f),
                                        Color.White.copy(alpha = 0.18f)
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
                    }
                )
        ) {
            val itemWidth = (barWidth - inset * 2) / count
            val itemWidthPx = with(density) { itemWidth.toPx() }
            val insetPx = with(density) { inset.toPx() }
            val indicatorHeight = barHeight - inset * 2

            Box(
                modifier = Modifier
                    .size(width = itemWidth, height = indicatorHeight)
                    .graphicsLayer {
                        val stretch = min(abs(position - target), 1f)
                        val lens = if (dragPos != null) 1.07f else 1f
                        translationX = insetPx + position * itemWidthPx
                        translationY = insetPx
                        scaleX = (1f + 0.20f * stretch) * lens
                        scaleY = (1f - 0.05f * stretch) * lens
                    }
                    .drawBehind {
                        val w = size.width
                        val h = size.height
                        if (w <= 0f || h <= 0f) return@drawBehind
                        val r = h / 2f
                        val radius = CornerRadius(r, r)
                        val fillAlpha = if (dragPos != null) 0.96f else 0.92f
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.28f * fillAlpha),
                                    indicatorFill.copy(alpha = 0.24f * fillAlpha),
                                    Color.White.copy(alpha = 0.12f * fillAlpha)
                                )
                            ),
                            cornerRadius = radius
                        )
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.26f),
                                    Color.Transparent
                                ),
                                startY = 0f,
                                endY = h * 0.58f
                            ),
                            cornerRadius = radius
                        )
                        val stroke = 1.15.dp.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.70f),
                                    crimsonAccent.copy(alpha = 0.42f),
                                    Color.White.copy(alpha = 0.20f)
                                ),
                                startY = 0f,
                                endY = h
                            ),
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = Size(w - stroke, h - stroke),
                            cornerRadius = CornerRadius(max(r - stroke / 2f, 0f)),
                            style = Stroke(width = stroke)
                        )
                    }
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = inset)
                    .pointerInput(count, itemWidthPx) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                dragPos = (offset.x / itemWidthPx - 0.5f).coerceIn(0f, maxIndex)
                            },
                            onDragEnd = {
                                val finalPos = dragPos
                                dragPos = null
                                if (finalPos != null) {
                                    onSelect(finalPos.roundToInt().coerceIn(0, count - 1))
                                }
                            },
                            onDragCancel = { dragPos = null },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                val current = dragPos ?: selectedIndex.toFloat()
                                dragPos = (current + dragAmount / itemWidthPx).coerceIn(0f, maxIndex)
                            }
                        )
                    }
            ) {
                items.forEachIndexed { index, item ->
                    val interaction = remember { MutableInteractionSource() }
                    val closeness = (1f - min(abs(position - index), 1f)).coerceIn(0f, 1f)
                    val tintColor = lerp(inactiveTint, crimsonAccent, closeness)
                    val iconScale by animateFloatAsState(
                        targetValue = if (index == selectedIndex && dragPos == null) 1.08f else 1.0f,
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
                        label = "tabIconScale"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(interactionSource = interaction, indication = null) {
                                onSelect(index)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (!item.profileAvatarUrl.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .graphicsLayer {
                                        translationY = iconShiftPx
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                                    .clip(CircleShape)
                                    .border(
                                        width = if (closeness > 0.5f) 1.8.dp else 1.dp,
                                        color = if (closeness > 0.5f) crimsonAccent else Color.White.copy(alpha = 0.5f),
                                        shape = CircleShape
                                    )
                            ) {
                                AsyncImage(
                                    model = rememberKestrelImageRequest(item.profileAvatarUrl, emptyMap(), 64, 64),
                                    contentDescription = item.label,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().clip(CircleShape)
                                )
                            }
                        } else {
                            Icon(
                                imageVector = if (closeness > 0.5f) item.selectedIcon else item.icon,
                                contentDescription = item.label,
                                tint = tintColor,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer {
                                        translationY = iconShiftPx
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                            )
                        }
                        Text(
                            text = item.label,
                            fontSize = 11.sp,
                            fontWeight = if (closeness > 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                            color = tintColor,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.graphicsLayer {
                                alpha = labelAlpha
                                translationY = labelShiftPx
                                val s = 0.85f + 0.15f * labelAlpha
                                scaleX = s
                                scaleY = s
                            }
                        )
                    }
                }
            }
        }
    }
}

