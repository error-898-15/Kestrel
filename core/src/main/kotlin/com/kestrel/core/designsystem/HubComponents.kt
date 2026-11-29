// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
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
import com.kestrel.domain.model.StreamingServiceFilter
import com.kestrel.domain.model.UserProfile
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Reusable circular user profile avatar badge displaying either avatarUrl image or colored initial.
 * Placed in :core so both :app and feature modules can render custom uploaded / online avatars.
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
 * Top bar for Modern Hub: leaves the left side completely empty (no "KESTREL HUB" text)
 * and renders only the Profile Avatar icon on the top-right with its dropdown menu.
 */
@Composable
fun HubTopBar(
    activeProfile: UserProfile,
    onSwitchProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenManga: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.42f))
                        .border(1.5.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                        .clickable { menuExpanded = !menuExpanded }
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
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0xFF1A1B20).copy(alpha = 0.96f),
                            shadowElevation = 16.dp,
                            modifier = Modifier
                                .width(268.dp)
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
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
                                        size = 42.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = activeProfile.name,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = activeProfile.subtitle,
                                            color = Color.White.copy(alpha = 0.58f),
                                            fontSize = 12.sp,
                                            maxLines = 1
                                        )
                                    }
                                }

                                HorizontalDivider(
                                    color = Color.White.copy(alpha = 0.10f),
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
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Switch Profile",
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White.copy(alpha = 0.10f))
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
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Settings",
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            menuExpanded = false
                                            onOpenManga()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Book,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Manga Reader",
                                        color = Color.White.copy(alpha = 0.9f),
                                        fontWeight = FontWeight.Medium,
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

/**
 * Reusable provider logo icon badge with AsyncImage + branded gradient fallback.
 * Placed in :core so both :app (KestrelAppShell) and :feature-home can render real provider icons.
 */
@Composable
fun ProviderLogoBadge(
    name: String,
    iconUrl: String?,
    accentColor: Color = Color(0xFF4F46E5),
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
 * Measures each chip and slides a frosted glass pill smoothly with spring physics.
 */
@Composable
fun StreamingServicesGlassBar(
    services: List<StreamingServiceFilter>,
    selectedService: StreamingServiceFilter,
    onSelectService: (StreamingServiceFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val boundsMap = remember { mutableStateMapOf<StreamingServiceFilter, Pair<Float, Float>>() }

    val selectedBounds = boundsMap[selectedService]
    val animLeftPx by animateFloatAsState(
        targetValue = selectedBounds?.first ?: 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "servicePillLeft"
    )
    val animWidthPx by animateFloatAsState(
        targetValue = selectedBounds?.second ?: 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "servicePillWidth"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 16.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@drawBehind
                    val r = h / 2f
                    val radius = CornerRadius(r, r)

                    drawRoundRect(color = Color(0xFF13151D).copy(alpha = 0.84f), cornerRadius = radius)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.08f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.18f)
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
                                Color.White.copy(alpha = 0.22f),
                                Color.White.copy(alpha = 0.06f),
                                Color.White.copy(alpha = 0.16f)
                            )
                        ),
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = Size(w - stroke, h - stroke),
                        cornerRadius = CornerRadius(max(r - stroke / 2f, 0f)),
                        style = Stroke(width = stroke)
                    )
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
                        .drawBehind {
                            val w = size.width
                            val h = size.height
                            if (w <= 0f || h <= 0f) return@drawBehind
                            val r = h / 2f
                            val radius = CornerRadius(r, r)
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.22f),
                                        Color.White.copy(alpha = 0.11f),
                                        Color.White.copy(alpha = 0.07f)
                                    )
                                ),
                                cornerRadius = radius
                            )
                            val stroke = 1.dp.toPx()
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.42f),
                                        Color.White.copy(alpha = 0.12f),
                                        Color.White.copy(alpha = 0.26f)
                                    )
                                ),
                                topLeft = Offset(stroke / 2f, stroke / 2f),
                                size = Size(w - stroke, h - stroke),
                                cornerRadius = CornerRadius(max(r - stroke / 2f, 0f)),
                                style = Stroke(width = stroke)
                            )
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
 * Liquid-Glass Bottom Navigation Dock with spring-sliding glass capsule & horizontal drag gesture
 * paired with the detached circular Search orb.
 */
@Composable
fun HubBottomDock(
    tabs: List<HubNavTab>,
    selectedTabId: String,
    isSearchSelected: Boolean,
    onSelectTab: (String) -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val count = tabs.size.coerceAtLeast(1)
    val selectedIndex = tabs.indexOfFirst { it.id == selectedTabId }.coerceAtLeast(0)
    val density = LocalDensity.current

    var dragPos by remember { mutableStateOf<Float?>(null) }
    val targetPos = dragPos ?: selectedIndex.toFloat()
    val slidePosition by animateFloatAsState(
        targetValue = targetPos,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 420f),
        label = "hubDockGlassSlide"
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .height(62.dp)
                .clip(CircleShape)
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@drawBehind
                    val r = h / 2f
                    val radius = CornerRadius(r, r)

                    drawRoundRect(
                        color = Color(0xFF15161D).copy(alpha = 0.88f),
                        cornerRadius = radius
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.09f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.22f)
                            )
                        ),
                        cornerRadius = radius
                    )
                    val stroke = 1.dp.toPx()
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.24f),
                                Color.White.copy(alpha = 0.06f),
                                Color.White.copy(alpha = 0.18f)
                            )
                        ),
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = Size(w - stroke, h - stroke),
                        cornerRadius = CornerRadius(max(r - stroke / 2f, 0f)),
                        style = Stroke(width = stroke)
                    )
                }
                .padding(5.dp)
        ) {
            val innerWidthPx = with(density) { maxWidth.toPx() }
            val itemWidth = maxWidth / count
            val itemWidthPx = innerWidthPx / count
            val clampedSlide = slidePosition.coerceIn(0f, (count - 1).toFloat())

            // Sliding liquid-glass pill indicator
            if (!isSearchSelected) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset((clampedSlide * itemWidthPx).roundToInt(), 0) }
                        .width(itemWidth)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .drawBehind {
                            val w = size.width
                            val h = size.height
                            if (w <= 0f || h <= 0f) return@drawBehind
                            val r = h / 2f
                            val radius = CornerRadius(r, r)
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.22f),
                                        Color.White.copy(alpha = 0.13f),
                                        Color.White.copy(alpha = 0.07f)
                                    )
                                ),
                                cornerRadius = radius
                            )
                            val stroke = 1.dp.toPx()
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.42f),
                                        Color.White.copy(alpha = 0.10f),
                                        Color.White.copy(alpha = 0.24f)
                                    )
                                ),
                                topLeft = Offset(stroke / 2f, stroke / 2f),
                                size = Size(w - stroke, h - stroke),
                                cornerRadius = CornerRadius(max(r - stroke / 2f, 0f)),
                                style = Stroke(width = stroke)
                            )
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
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            fontSize = 10.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) Color.White else Color.White.copy(alpha = 0.62f),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(if (isSearchSelected) Color.White else Color(0xFF15161D).copy(alpha = 0.88f))
                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                .clickable(onClick = onOpenSearch),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = "Search",
                tint = if (isSearchSelected) Color.Black else Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}
