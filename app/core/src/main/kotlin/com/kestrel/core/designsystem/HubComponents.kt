// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil3.compose.AsyncImage
import com.kestrel.domain.model.NavBarStyleMode
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.model.UserProfile
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Reusable circular user profile avatar badge displaying either avatarUrl image or colored initial.
 */
@Composable
fun ProfileAvatarBadge(
    name: String,
    avatarUrl: String?,
    avatarColorHex: Long,
    size: Dp = 36.dp,
    borderColor: Color = Color.White.copy(alpha = 0.22f),
    modifier: Modifier = Modifier
) {
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "G"
    val req = rememberKestrelImageRequest(
        url = avatarUrl,
        headers = emptyMap(),
        width = 192,
        height = 192
    )
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(avatarColorHex))
            .border(1.dp, borderColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (req != null) {
            AsyncImage(
                model = req,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        } else {
            Text(
                text = initial,
                color = Color.White,
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Modern Hub top bar:
 * - Top-left: Single-Provider Search button (searches ONLY the selected provider).
 * - Top-right: Profile Avatar dropdown containing Switch Profile & Settings only.
 */
@Composable
fun HubTopBar(
    activeProfile: UserProfile,
    onOpenSingleProviderSearch: () -> Unit,
    onSwitchProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    activeProviderName: String? = null
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    var menuExpanded by remember { mutableStateOf(false) }

    val searchInteraction = remember { MutableInteractionSource() }
    val searchPressed by searchInteraction.collectIsPressedAsState()
    val searchScale by animateFloatAsState(
        targetValue = if (searchPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 460f),
        label = "topSearchScale"
    )

    val avatarInteraction = remember { MutableInteractionSource() }
    val avatarPressed by avatarInteraction.collectIsPressedAsState()
    val avatarScale by animateFloatAsState(
        targetValue = if (avatarPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 460f),
        label = "topAvatarScale"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Top-Left Single-Provider Search icon button
            Row(
                modifier = Modifier
                    .height(40.dp)
                    .graphicsLayer {
                        scaleX = searchScale
                        scaleY = searchScale
                    }
                    .clip(CircleShape)
                    .then(
                        if (liquid.enabled) {
                            Modifier.iosLiquidGlass(
                                tokens = liquid,
                                cornerRadius = 50.dp,
                                elevated = true
                            )
                        } else {
                            Modifier
                                .background(Color.Black.copy(alpha = 0.46f))
                                .border(
                                    1.2.dp,
                                    if (!activeProviderName.isNullOrBlank()) colors.accent.copy(alpha = 0.55f)
                                    else Color.White.copy(alpha = 0.22f),
                                    CircleShape
                                )
                        }
                    )
                    .clickable(
                        interactionSource = searchInteraction,
                        indication = null,
                        onClick = onOpenSingleProviderSearch
                    )
                    .padding(horizontal = if (!activeProviderName.isNullOrBlank()) 12.dp else 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = "Search selected provider",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                if (!activeProviderName.isNullOrBlank()) {
                    Text(
                        text = activeProviderName,
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(78.dp)
                    )
                }
            }

            // Top-Right Profile Avatar & Menu (Switch Profile + Settings only)
            Box {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .graphicsLayer {
                            scaleX = avatarScale
                            scaleY = avatarScale
                        }
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.44f))
                        .border(1.5.dp, colors.accent.copy(alpha = 0.65f), CircleShape)
                        .clickable(
                            interactionSource = avatarInteraction,
                            indication = null
                        ) { menuExpanded = !menuExpanded }
                        .padding(3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ProfileAvatarBadge(
                        name = activeProfile.name,
                        avatarUrl = activeProfile.avatarUrl,
                        avatarColorHex = activeProfile.avatarColorHex,
                        size = 32.dp,
                        borderColor = Color.Transparent
                    )
                }

                if (menuExpanded) {
                    Popup(
                        alignment = Alignment.TopEnd,
                        offset = IntOffset(0, 128),
                        onDismissRequest = { menuExpanded = false },
                        properties = PopupProperties(focusable = true)
                    ) {
                        val popupProgress = remember { Animatable(0f) }
                        LaunchedEffect(Unit) {
                            popupProgress.animateTo(
                                targetValue = 1f,
                                animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f)
                            )
                        }
                        Box {
                            Surface(
                                shape = RoundedCornerShape(if (liquid.enabled) liquid.cardCornerDp else 20.dp),
                                color = if (liquid.enabled) Color.Transparent else colors.surfaceLow.copy(alpha = 0.97f),
                                shadowElevation = if (liquid.enabled) 0.dp else 18.dp,
                                modifier = Modifier
                                    .graphicsLayer {
                                        val p = popupProgress.value
                                        alpha = p.coerceIn(0f, 1f)
                                        scaleX = 0.92f + 0.08f * p
                                        scaleY = 0.92f + 0.08f * p
                                        translationY = -12f * (1f - p)
                                        transformOrigin = TransformOrigin(1f, 0f)
                                    }
                                    .width(268.dp)
                                    .then(
                                        if (liquid.enabled) {
                                            Modifier
                                                .clip(RoundedCornerShape(liquid.cardCornerDp))
                                                .iosLiquidGlass(
                                                    tokens = liquid,
                                                    cornerRadius = liquid.cardCornerDp,
                                                    elevated = true
                                                )
                                        } else {
                                            Modifier.border(1.dp, colors.borderSubtle, RoundedCornerShape(20.dp))
                                        }
                                    )
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                    ) {
                                        ProfileAvatarBadge(
                                            name = activeProfile.name,
                                            avatarUrl = activeProfile.avatarUrl,
                                            avatarColorHex = activeProfile.avatarColorHex,
                                            size = 42.dp,
                                            borderColor = colors.accent.copy(alpha = 0.55f)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = activeProfile.name,
                                                color = colors.textPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = activeProfile.subtitle,
                                                color = colors.textSecondary,
                                                fontSize = 12.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }

                                    HorizontalDivider(
                                        color = colors.borderSubtle,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                menuExpanded = false
                                                onSwitchProfile()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.PersonOutline,
                                            contentDescription = null,
                                            tint = colors.textPrimary.copy(alpha = 0.88f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Switch Profile",
                                            color = colors.textPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(colors.accentDim)
                                            .border(1.dp, colors.accentBorder, RoundedCornerShape(12.dp))
                                            .clickable {
                                                menuExpanded = false
                                                onOpenSettings()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Settings,
                                            contentDescription = null,
                                            tint = colors.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Settings",
                                            color = colors.textPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Reusable provider logo icon badge with AsyncImage + branded gradient fallback.
 */
@Composable
fun ProviderLogoBadge(
    name: String,
    iconUrl: String?,
    accentColor: Color = KestrelTheme.colors.accent,
    size: Dp = 36.dp,
    cornerRadius: Dp = 10.dp,
    modifier: Modifier = Modifier
) {
    val req = rememberKestrelImageRequest(
        url = iconUrl,
        headers = emptyMap(),
        width = 96,
        height = 96
    )
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    colors = listOf(accentColor, accentColor.copy(alpha = 0.65f))
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center
    ) {
        if (req != null) {
            AsyncImage(
                model = req,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(cornerRadius))
            )
        } else {
            Text(
                text = name.trim().take(1).uppercase().ifEmpty { "P" },
                color = Color.White,
                fontWeight = FontWeight.Black,
                fontSize = (size.value * 0.42f).sp
            )
        }
    }
}

/**
 * Smooth Liquid-Glass Sliding Streaming Service Bar (All, Apple TV+, Netflix, Prime Video, Disney+, Max, Anime).
 */
@Composable
fun StreamingServicesGlassBar(
    services: List<StreamingServiceFilter>,
    selectedService: StreamingServiceFilter,
    onSelectService: (StreamingServiceFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val boundsMap = remember { mutableStateMapOf<StreamingServiceFilter, Pair<Float, Float>>() }

    val selectedBounds = boundsMap[selectedService]
    val animLeftPx by animateFloatAsState(
        targetValue = selectedBounds?.first ?: 0f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 420f),
        label = "servicePillLeft"
    )
    val animWidthPx by animateFloatAsState(
        targetValue = selectedBounds?.second ?: 0f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 420f),
        label = "servicePillWidth"
    )

    val containerBg = if (colors.amoledBlack) Color(0xFF101116).copy(alpha = 0.90f)
    else colors.surfaceLow.copy(alpha = 0.88f)
    val accentGlow = colors.accent

    Box(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 16.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) {
                        return@drawWithCache onDrawBehind {}
                    }
                    val r = h / 2f
                    val radius = CornerRadius(r, r)
                    val sheenBrush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.08f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.22f)
                        ),
                        startY = 0f,
                        endY = h
                    )
                    val strokePx = 1.dp.toPx()
                    val strokeStyle = Stroke(width = strokePx)
                    val rimBrush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.22f),
                            Color.White.copy(alpha = 0.06f),
                            Color.White.copy(alpha = 0.16f)
                        )
                    )
                    val strokeTopLeft = Offset(strokePx / 2f, strokePx / 2f)
                    val strokeSize = Size(w - strokePx, h - strokePx)
                    val strokeRadius = CornerRadius(max(r - strokePx / 2f, 0f))

                    onDrawBehind {
                        drawRoundRect(color = containerBg, cornerRadius = radius)
                        drawRoundRect(brush = sheenBrush, cornerRadius = radius)
                        drawRoundRect(
                            brush = rimBrush,
                            topLeft = strokeTopLeft,
                            size = strokeSize,
                            cornerRadius = strokeRadius,
                            style = strokeStyle
                        )
                    }
                }
                .padding(4.dp)
        ) {
            if (animWidthPx > 0f) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset(animLeftPx.roundToInt(), 0) }
                        .width(with(density) { animWidthPx.toDp() })
                        .height(36.dp)
                        .clip(CircleShape)
                        .drawWithCache {
                            val w = size.width
                            val h = size.height
                            if (w <= 0f || h <= 0f) {
                                return@drawWithCache onDrawBehind {}
                            }
                            val r = h / 2f
                            val radius = CornerRadius(r, r)
                            val fillBrush = Brush.verticalGradient(
                                colors = listOf(
                                    accentGlow.copy(alpha = 0.28f),
                                    accentGlow.copy(alpha = 0.14f),
                                    Color.White.copy(alpha = 0.08f)
                                )
                            )
                            val strokePx = 1.dp.toPx()
                            val strokeStyle = Stroke(width = strokePx)
                            val rimBrush = Brush.linearGradient(
                                colors = listOf(
                                    accentGlow.copy(alpha = 0.60f),
                                    Color.White.copy(alpha = 0.16f),
                                    accentGlow.copy(alpha = 0.35f)
                                )
                            )
                            val strokeTopLeft = Offset(strokePx / 2f, strokePx / 2f)
                            val strokeSize = Size(w - strokePx, h - strokePx)
                            val strokeRadius = CornerRadius(max(r - strokePx / 2f, 0f))

                            onDrawBehind {
                                drawRoundRect(brush = fillBrush, cornerRadius = radius)
                                drawRoundRect(
                                    brush = rimBrush,
                                    topLeft = strokeTopLeft,
                                    size = strokeSize,
                                    cornerRadius = strokeRadius,
                                    style = strokeStyle
                                )
                            }
                        }
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                services.forEach { svc ->
                    val active = svc == selectedService
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(CircleShape)
                            .onGloballyPositioned { coords ->
                                boundsMap[svc] = coords.positionInParent().x to coords.size.width.toFloat()
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelectService(svc) }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        StreamingServiceGlyph(
                            service = svc,
                            tint = if (active) Color.White else Color.White.copy(alpha = 0.72f)
                        )
                        Text(
                            text = svc.label,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) Color.White else Color.White.copy(alpha = 0.76f),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StreamingServiceGlyph(
    service: StreamingServiceFilter,
    tint: Color = Color.White,
    modifier: Modifier = Modifier
) {
    when (service) {
        StreamingServiceFilter.ANIME -> {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = tint,
                modifier = modifier.size(16.dp)
            )
        }
        StreamingServiceFilter.NETFLIX -> {
            Text(
                text = "N",
                color = tint,
                fontWeight = FontWeight.Black,
                fontSize = 14.sp,
                modifier = modifier
            )
        }
        StreamingServiceFilter.PRIME_VIDEO -> {
            Canvas(modifier = modifier.size(18.dp, 14.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.1f, size.height * 0.45f)
                    quadraticTo(size.width * 0.5f, size.height * 0.95f, size.width * 0.88f, size.height * 0.42f)
                }
                drawPath(path, color = tint, style = Stroke(width = 3.2f, cap = StrokeCap.Round))
            }
        }
        StreamingServiceFilter.DISNEY_PLUS -> {
            Text(
                text = "D+",
                color = tint,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp,
                modifier = modifier
            )
        }
        StreamingServiceFilter.MAX -> {
            Text(
                text = "max",
                color = tint,
                fontWeight = FontWeight.Black,
                fontSize = 11.sp,
                modifier = modifier
            )
        }
        StreamingServiceFilter.APPLE_TV -> {
            Text(
                text = "tv+",
                color = tint,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                modifier = modifier
            )
        }
        StreamingServiceFilter.ALL -> {
            Canvas(modifier = modifier.size(15.dp)) {
                drawCircle(
                    color = tint,
                    style = Stroke(width = 2.6f),
                    radius = size.minDimension * 0.38f
                )
            }
        }
    }
}

data class HubNavTab(
    val id: String,
    val label: String,
    val icon: ImageVector
)

/**
 * Liquid-Glass Bottom Navigation Dock with spring-sliding glass capsule, stretch lens physics,
 * and horizontal drag gesture paired with the detached circular Search orb.
 */
@Composable
fun HubBottomDock(
    tabs: List<HubNavTab>,
    selectedTabId: String,
    isSearchSelected: Boolean,
    onSelectTab: (String) -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
    navBarStyle: NavBarStyleMode = NavBarStyleMode.ADAPTIVE,
    glassGlow: Boolean = true,
    collapsed: Boolean = false
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val isCompact = navBarStyle == NavBarStyleMode.ALWAYS_COMPACT ||
        (navBarStyle == NavBarStyleMode.ADAPTIVE && collapsed)
    val isClassic = navBarStyle == NavBarStyleMode.CLASSIC
    val resolvedDockHeight = when {
        isClassic -> 58.dp
        isCompact -> 52.dp
        liquid.enabled -> liquid.dockHeightDp
        else -> 62.dp
    }
    val showLabels = !isCompact
    val count = tabs.size.coerceAtLeast(1)
    val selectedIndex = tabs.indexOfFirst { it.id == selectedTabId }.coerceAtLeast(0)
    val density = LocalDensity.current

    var dragPos by remember { mutableStateOf<Float?>(null) }
    val targetPos = dragPos ?: selectedIndex.toFloat()
    val slidePosition by animateFloatAsState(
        targetValue = targetPos,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = 400f),
        label = "hubDockGlassSlide"
    )

    val dockBg = if (colors.amoledBlack) Color(0xFF101116).copy(alpha = 0.90f)
    else colors.surfaceLow.copy(alpha = 0.90f)
    val accent = colors.accent

    val orbInteraction = remember { MutableInteractionSource() }
    val orbPressed by orbInteraction.collectIsPressedAsState()
    val orbScale by animateFloatAsState(
        targetValue = if (orbPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 450f),
        label = "searchOrbScale"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (glassGlow && !isClassic) {
                    Modifier.kestrelRadialGlow(glowColor = accent, alpha = 0.24f)
                } else {
                    Modifier
                }
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (isClassic) 8.dp else 10.dp)
    ) {
        val dockShape = if (isClassic) RoundedCornerShape(18.dp) else CircleShape
        val dockCorner = if (isClassic) 18.dp else 50.dp
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .height(resolvedDockHeight)
                .clip(dockShape)
                .then(
                    if (isClassic) {
                        Modifier
                            .background(Color(0xF50B0B0E))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), dockShape)
                    } else if (liquid.enabled) {
                        Modifier.iosLiquidGlass(
                            tokens = liquid,
                            cornerRadius = dockCorner,
                            elevated = true
                        )
                    } else {
                        Modifier.drawWithCache {
                            val w = size.width
                            val h = size.height
                            if (w <= 0f || h <= 0f) {
                                return@drawWithCache onDrawBehind {}
                            }
                            val r = h / 2f
                            val radius = CornerRadius(r, r)
                            val sheenBrush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.09f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.24f)
                                )
                            )
                            val strokePx = 1.dp.toPx()
                            val strokeStyle = Stroke(width = strokePx)
                            val rimBrush = Brush.linearGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.24f),
                                    Color.White.copy(alpha = 0.06f),
                                    Color.White.copy(alpha = 0.18f)
                                )
                            )
                            val strokeTopLeft = Offset(strokePx / 2f, strokePx / 2f)
                            val strokeSize = Size(w - strokePx, h - strokePx)
                            val strokeRadius = CornerRadius(max(r - strokePx / 2f, 0f))

                            onDrawBehind {
                                drawRoundRect(color = dockBg, cornerRadius = radius)
                                drawRoundRect(brush = sheenBrush, cornerRadius = radius)
                                drawRoundRect(
                                    brush = rimBrush,
                                    topLeft = strokeTopLeft,
                                    size = strokeSize,
                                    cornerRadius = strokeRadius,
                                    style = strokeStyle
                                )
                            }
                        }
                    }
                )
                .padding(3.dp)
        ) {
            val innerWidthPx = with(density) { maxWidth.toPx() }
            val itemWidth = maxWidth / count
            val itemWidthPx = innerWidthPx / count
            val clampedSlide = slidePosition.coerceIn(0f, (count - 1).toFloat())

            // Large frosted sliding liquid-glass lens with bright specular rim and liquid stretch
            if (!isSearchSelected) {
                Box(
                    modifier = Modifier
                        .width(itemWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val travel = kotlin.math.min(kotlin.math.abs(clampedSlide - targetPos), 1f)
                            translationX = clampedSlide * itemWidthPx
                            scaleX = 1f + 0.16f * travel
                            scaleY = 1f - 0.04f * travel
                        }
                        .clip(CircleShape)
                        .drawWithCache {
                            val w = size.width
                            val h = size.height
                            if (w <= 0f || h <= 0f) {
                                return@drawWithCache onDrawBehind {}
                            }
                            val r = h / 2f
                            val radius = CornerRadius(r, r)
                            val fillBrush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.28f),
                                    accent.copy(alpha = 0.22f),
                                    Color.White.copy(alpha = 0.12f)
                                )
                            )
                            val sheenBrush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.24f),
                                    Color.Transparent
                                ),
                                startY = 0f,
                                endY = h * 0.55f
                            )
                            val strokePx = 1.15.dp.toPx()
                            val strokeStyle = Stroke(width = strokePx)
                            val rimBrush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.72f),
                                    accent.copy(alpha = 0.42f),
                                    Color.White.copy(alpha = 0.22f)
                                )
                            )
                            val strokeTopLeft = Offset(strokePx / 2f, strokePx / 2f)
                            val strokeSize = Size(w - strokePx, h - strokePx)
                            val strokeRadius = CornerRadius(max(r - strokePx / 2f, 0f))

                            onDrawBehind {
                                drawRoundRect(brush = fillBrush, cornerRadius = radius)
                                drawRoundRect(brush = sheenBrush, cornerRadius = radius)
                                drawRoundRect(
                                    brush = rimBrush,
                                    topLeft = strokeTopLeft,
                                    size = strokeSize,
                                    cornerRadius = strokeRadius,
                                    style = strokeStyle
                                )
                            }
                        }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(count, innerWidthPx) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                if (itemWidthPx > 0f) {
                                    dragPos = ((offset.x - itemWidthPx / 2f) / itemWidthPx)
                                        .coerceIn(0f, (count - 1).toFloat())
                                }
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                if (itemWidthPx > 0f) {
                                    dragPos = ((change.position.x - itemWidthPx / 2f) / itemWidthPx)
                                        .coerceIn(0f, (count - 1).toFloat())
                                }
                            },
                            onDragEnd = {
                                val snapped = (dragPos ?: selectedIndex.toFloat())
                                    .roundToInt()
                                    .coerceIn(0, count - 1)
                                dragPos = null
                                onSelectTab(tabs[snapped].id)
                            },
                            onDragCancel = { dragPos = null }
                        )
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { tab ->
                    val active = tab.id == selectedTabId && !isSearchSelected
                    val iconScale by animateFloatAsState(
                        targetValue = if (active) 1.08f else 1f,
                        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
                        label = "dockTabScale"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelectTab(tab.id) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = if (active) Color.White else Color.White.copy(alpha = 0.62f),
                            modifier = Modifier
                                .size(if (showLabels) 20.dp else 22.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                }
                        )
                        if (showLabels) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                fontSize = 9.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (active) Color.White else Color.White.copy(alpha = 0.62f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .size(resolvedDockHeight)
                .graphicsLayer {
                    scaleX = orbScale
                    scaleY = orbScale
                }
                .clip(CircleShape)
                .then(
                    if (liquid.enabled) {
                        Modifier.iosLiquidGlass(
                            tokens = liquid,
                            cornerRadius = 50.dp,
                            elevated = true,
                            accentOverride = if (isSearchSelected) accent else null
                        )
                    } else {
                        Modifier
                            .background(if (isSearchSelected) accent else dockBg)
                            .border(
                                1.dp,
                                if (isSearchSelected) accent.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.18f),
                                CircleShape
                            )
                    }
                )
                .clickable(
                    interactionSource = orbInteraction,
                    indication = null,
                    onClick = onOpenSearch
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = "Search",
                tint = if (isSearchSelected) colors.onAccent else Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}
