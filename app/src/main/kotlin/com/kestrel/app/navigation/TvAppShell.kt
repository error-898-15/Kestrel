// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app.navigation

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.LocalTvFastNavigation
import com.kestrel.core.designsystem.LocalTvOpenSidebar
import com.kestrel.core.designsystem.ProfileAvatarBadge
import com.kestrel.core.designsystem.TvModalFocusScope
import com.kestrel.core.designsystem.iosLiquidGlass
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvBlockFocus
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.TvUiLayout
import com.kestrel.domain.model.UserProfile
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TvSidebarRoutes = listOf(
    KestrelRoute.Home,
    KestrelRoute.LiveTv,
    KestrelRoute.Music,
    KestrelRoute.Search,
    KestrelRoute.Manga,
    KestrelRoute.Library,
    KestrelRoute.Settings
)

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}

/**
 * TV Navigation Chrome hosting ALL Kestrel tabs (Discover, Search, Manga, Library, Settings),
 * Profile Avatar ("Who's watching?"), and switching between:
 * - Left Collapsible / Persistent Modern or Classic Sidebar Rail (for MODERN_SIDEBAR and GRID_DISCOVERY)
 * - Floating Top Navigation Bar (for CLASSIC_TOP_BAR)
 * Also wires Fast Horizontal Navigation and Full Exit on Back.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvNavigationChrome(
    customize: AppCustomizeSettings,
    currentRoute: String?,
    activeProfile: UserProfile,
    onNavigateRoute: (KestrelRoute) -> Unit,
    onOpenProfilePicker: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val colors = KestrelTheme.colors
    val context = LocalContext.current
    val activity = remember(context) { context.findActivityOrNull() }

    val isTopLevel = currentRoute == KestrelRoute.Home.route ||
        currentRoute == KestrelRoute.LiveTv.route ||
        currentRoute == KestrelRoute.Music.route ||
        currentRoute?.startsWith("search") == true ||
        currentRoute == KestrelRoute.Manga.route ||
        currentRoute == KestrelRoute.Library.route ||
        currentRoute == KestrelRoute.Settings.route

    // Double-click Back on Home opens the "Exit Kestrel TV?" confirmation dialog with Cancel / Exit App
    var lastBackPressMs by remember { mutableLongStateOf(0L) }
    var showExitHint by remember { mutableStateOf(false) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(showExitHint) {
        if (showExitHint) {
            delay(2_500L)
            showExitHint = false
        }
    }

    val handleDoubleBackExit = currentRoute == KestrelRoute.Home.route && !showExitConfirmDialog
    BackHandler(enabled = handleDoubleBackExit) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBackPressMs <= 2_500L) {
            showExitHint = false
            showExitConfirmDialog = true
        } else {
            lastBackPressMs = now
            showExitHint = true
        }
    }

    BackHandler(enabled = showExitConfirmDialog) {
        showExitConfirmDialog = false
    }

    CompositionLocalProvider(LocalTvFastNavigation provides customize.tvFastHorizontalNav) {
        if (!isTopLevel) {
            Box(modifier = modifier.fillMaxSize()) {
                content()
            }
            return@CompositionLocalProvider
        }

        val exitHintOverlay: @Composable () -> Unit = {
            AnimatedVisibility(
                visible = showExitHint,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(180))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 36.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.88f))
                            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                            .padding(horizontal = 22.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "Press Back again to exit Kestrel",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }
        }

        if (customize.tvUiLayout == TvUiLayout.CLASSIC_TOP_BAR) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(colors.canvas)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    TvClassicTopNavBar(
                        currentRoute = currentRoute,
                        activeProfile = activeProfile,
                        onNavigateRoute = onNavigateRoute,
                        onOpenProfilePicker = onOpenProfilePicker
                    )
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        content()
                    }
                }
                exitHintOverlay()
                TvExitConfirmDialog(
                    visible = showExitConfirmDialog,
                    onCancel = { showExitConfirmDialog = false },
                    onConfirmExit = {
                        showExitConfirmDialog = false
                        activity?.finishAffinity()
                    }
                )
            }
        } else {
            var sidebarVisible by remember { mutableStateOf(false) }
            var edgeArmed by remember { mutableStateOf(false) }
            val contentFocusGroup = remember { FocusRequester() }
            val routeFocusRequesters = remember {
                TvSidebarRoutes.associateWith { FocusRequester() }
            }

            // Arm the left-edge D-Pad trigger slightly after hiding the sidebar so initial screen
            // focus or Right-key dismissal never accidentally re-triggers the sidebar.
            LaunchedEffect(sidebarVisible) {
                if (!sidebarVisible) {
                    edgeArmed = false
                    delay(60L)
                    runCatching { contentFocusGroup.requestFocus() }
                    delay(260L)
                    edgeArmed = true
                } else {
                    edgeArmed = false
                    delay(40L)
                    val activeRoute = TvSidebarRoutes.firstOrNull { isRouteActive(currentRoute, it) }
                        ?: KestrelRoute.Home
                    runCatching { routeFocusRequesters[activeRoute]?.requestFocus() }
                }
            }

            val closeSidebarToContent: () -> Unit = {
                sidebarVisible = false
            }

            BackHandler(enabled = sidebarVisible) {
                closeSidebarToContent()
            }

            val showPinnedRail = !customize.tvCollapseSidebar
            val useModernFloating = customize.tvModernSidebar
            val sidebarBg = if (customize.tvPureBlackSurfaces) {
                Color.Black.copy(alpha = 0.96f)
            } else {
                Color(0xFF101216).copy(alpha = 0.96f)
            }

            CompositionLocalProvider(LocalTvOpenSidebar provides { sidebarVisible = true }) {
                Box(
                    modifier = modifier
                        .fillMaxSize()
                        .background(colors.canvas)
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        // Optional persistent compact icon rail when "Collapse Sidebar" is OFF
                        if (showPinnedRail) {
                            Column(
                                modifier = Modifier
                                    .then(
                                        if (useModernFloating) {
                                            Modifier
                                                .padding(start = 12.dp, top = 16.dp, bottom = 16.dp)
                                                .width(64.dp)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(20.dp))
                                                .background(sidebarBg)
                                                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                                        } else {
                                            Modifier
                                                .width(66.dp)
                                                .fillMaxHeight()
                                                .background(sidebarBg)
                                                .border(1.dp, Color.White.copy(alpha = 0.08f))
                                        }
                                    )
                                    .padding(vertical = 18.dp, horizontal = 8.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(colors.accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "K",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp,
                                        color = colors.onAccent
                                    )
                                }

                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    TvSidebarRoutes.forEach { route ->
                                        val selected = isRouteActive(currentRoute, route)
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .tvFocusable(
                                                    shape = CircleShape,
                                                    focusedScale = 1.08f,
                                                    focusedBorderColor = Color.White,
                                                    unfocusedBorderColor = if (selected) colors.accent.copy(alpha = 0.7f) else Color.Transparent,
                                                    focusedBackground = Color.White,
                                                    unfocusedBackground = if (selected) colors.accentDim else Color.Transparent,
                                                    onFocused = {
                                                        if (useModernFloating && !sidebarVisible) {
                                                            sidebarVisible = true
                                                        }
                                                    },
                                                    onClick = { onNavigateRoute(route) }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (selected) route.selectedIcon else route.icon,
                                                contentDescription = route.label,
                                                tint = if (selected) colors.accent else Color.White.copy(alpha = 0.76f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .tvFocusable(
                                            shape = CircleShape,
                                            focusedScale = 1.08f,
                                            focusedBorderColor = Color.White,
                                            onClick = onOpenProfilePicker
                                        )
                                ) {
                                    ProfileAvatarBadge(
                                        name = activeProfile.name,
                                        avatarUrl = activeProfile.avatarUrl,
                                        avatarColorHex = activeProfile.avatarColorHex,
                                        size = 32.dp
                                    )
                                }
                            }
                        }

                        // Full-screen app content
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .focusRequester(contentFocusGroup)
                                .focusGroup()
                                .tvBlockFocus(sidebarVisible)
                        ) {
                            content()
                        }
                    }

                    // Invisible left-edge focus rail when collapsed
                    if (!sidebarVisible && !showPinnedRail) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(3.dp)
                                .fillMaxHeight()
                                .zIndex(2f)
                                .focusProperties { canFocus = edgeArmed }
                                .onFocusChanged { focusState ->
                                    if (edgeArmed && (focusState.isFocused || focusState.hasFocus)) {
                                        sidebarVisible = true
                                    }
                                }
                                .focusable(enabled = edgeArmed)
                        )
                    }

                    // Scrim behind overlay sidebar
                    AnimatedVisibility(
                        visible = sidebarVisible,
                        enter = fadeIn(animationSpec = tween(180)),
                        exit = fadeOut(animationSpec = tween(180)),
                        modifier = Modifier.zIndex(9f)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.62f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = closeSidebarToContent
                                )
                        )
                    }

                    // Slide-out Full-Height or Floating Modern Overlay Sidebar
                    AnimatedVisibility(
                        visible = sidebarVisible,
                        enter = slideInHorizontally(
                            initialOffsetX = { -it },
                            animationSpec = tween(if (customize.tvFastHorizontalNav) 120 else 220)
                        ) + fadeIn(animationSpec = tween(160)),
                        exit = slideOutHorizontally(
                            targetOffsetX = { -it },
                            animationSpec = tween(if (customize.tvFastHorizontalNav) 100 else 200)
                        ) + fadeOut(animationSpec = tween(140)),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .zIndex(10f)
                    ) {
                        Column(
                            modifier = Modifier
                                .then(
                                    if (useModernFloating) {
                                        Modifier
                                            .padding(start = 14.dp, top = 16.dp, bottom = 16.dp)
                                            .width(236.dp)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(22.dp))
                                            .background(sidebarBg)
                                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                                    } else {
                                        Modifier
                                            .width(236.dp)
                                            .fillMaxHeight()
                                            .background(sidebarBg)
                                            .border(1.dp, Color.White.copy(alpha = 0.10f))
                                    }
                                )
                                .focusProperties { exit = { FocusRequester.Cancel } }
                                .focusGroup()
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyUp && ev.key == Key.DirectionRight) {
                                        closeSidebarToContent()
                                        true
                                    } else {
                                        false
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 24.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.Start
                        ) {
                            // Brand Header ("KESTREL")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "K",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp,
                                        color = colors.onAccent
                                    )
                                }
                                Text(
                                    text = "KESTREL",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.6.sp,
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }

                            // All 5 Kestrel Tabs in Overlay Sidebar — clicking any tab navigates & hides sidebar
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalAlignment = Alignment.Start,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                TvSidebarRoutes.forEach { route ->
                                    val selected = isRouteActive(currentRoute, route)
                                    var itemFocused by remember { mutableStateOf(false) }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .onFocusChanged { itemFocused = it.isFocused || it.hasFocus }
                                            .tvFocusable(
                                                shape = RoundedCornerShape(14.dp),
                                                focusedScale = 1.03f,
                                                focusedBorderColor = Color.White,
                                                unfocusedBorderColor = if (selected) {
                                                    Color.White.copy(alpha = 0.20f)
                                                } else {
                                                    Color.Transparent
                                                },
                                                focusedBackground = Color.White,
                                                unfocusedBackground = if (selected) {
                                                    Color.White.copy(alpha = 0.14f)
                                                } else {
                                                    Color.Transparent
                                                },
                                                focusRequester = routeFocusRequesters[route],
                                                onClick = {
                                                    sidebarVisible = false
                                                    onNavigateRoute(route)
                                                }
                                            )
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        val contentTint = when {
                                            itemFocused -> Color.Black
                                            selected -> Color.White
                                            else -> Color.White.copy(alpha = 0.72f)
                                        }
                                        Icon(
                                            imageVector = if (selected) route.selectedIcon else route.icon,
                                            contentDescription = route.label,
                                            tint = contentTint,
                                            modifier = Modifier.size(21.dp)
                                        )
                                        Text(
                                            text = if (route == KestrelRoute.Home) "Home" else route.label,
                                            fontSize = 15.sp,
                                            fontWeight = if (selected || itemFocused) FontWeight.Bold else FontWeight.Medium,
                                            color = contentTint,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            // Profile Avatar at bottom of sidebar
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusable(
                                        shape = CircleShape,
                                        focusedScale = 1.03f,
                                        focusedBorderColor = Color.White,
                                        unfocusedBorderColor = Color.Transparent,
                                        focusedBackground = colors.surfaceHigh,
                                        unfocusedBackground = Color.White.copy(alpha = 0.06f),
                                        onClick = {
                                            sidebarVisible = false
                                            onOpenProfilePicker()
                                        }
                                    )
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                ProfileAvatarBadge(
                                    name = activeProfile.name,
                                    avatarUrl = activeProfile.avatarUrl,
                                    avatarColorHex = activeProfile.avatarColorHex,
                                    size = 30.dp
                                )
                                Text(
                                    text = activeProfile.name,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    exitHintOverlay()
                    TvExitConfirmDialog(
                        visible = showExitConfirmDialog,
                        onCancel = { showExitConfirmDialog = false },
                        onConfirmExit = {
                            showExitConfirmDialog = false
                            activity?.finishAffinity()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TvExitConfirmDialog(
    visible: Boolean,
    onCancel: () -> Unit,
    onConfirmExit: () -> Unit
) {
    if (!visible) return
    val colors = KestrelTheme.colors
    val cancelFocusRequester = remember { FocusRequester() }

    TvModalFocusScope(
        initialFocus = cancelFocusRequester,
        contentAlignment = Alignment.Center,
        onDismissRequest = onCancel,
        useDialogWindow = false
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.76f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onCancel
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .width(460.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xF0181B22))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(horizontal = 32.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(colors.accent.copy(alpha = 0.18f))
                        .border(1.dp, colors.accent.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ExitToApp,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Text(
                    text = "Exit Kestrel TV?",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "Do you want to exit the application or stay and continue watching?",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = Color.White.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    var cancelFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { cancelFocused = it.isFocused || it.hasFocus }
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.05f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                                focusedBackground = Color.White,
                                unfocusedBackground = Color.White.copy(alpha = 0.10f),
                                focusRequester = cancelFocusRequester,
                                onClick = onCancel
                            )
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Cancel",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (cancelFocused) Color.Black else Color.White
                        )
                    }

                    var exitFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .onFocusChanged { exitFocused = it.isFocused || it.hasFocus }
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.05f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = colors.accent.copy(alpha = 0.72f),
                                focusedBackground = colors.accent,
                                unfocusedBackground = colors.accent.copy(alpha = 0.85f),
                                onClick = onConfirmExit
                            )
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Exit App",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvClassicTopNavBar(
    currentRoute: String?,
    activeProfile: UserProfile,
    onNavigateRoute: (KestrelRoute) -> Unit,
    onOpenProfilePicker: () -> Unit
) {
    val colors = KestrelTheme.colors
    var clockText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) {
            clockText = fmt.format(Date())
            delay(15_000L)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Profile Avatar + Kestrel Brand
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .tvFocusable(
                        shape = CircleShape,
                        focusedScale = 1.08f,
                        focusedBorderColor = Color.White,
                        onClick = onOpenProfilePicker
                    )
            ) {
                ProfileAvatarBadge(
                    name = activeProfile.name,
                    avatarUrl = activeProfile.avatarUrl,
                    avatarColorHex = activeProfile.avatarColorHex,
                    size = 36.dp
                )
            }
            Text(
                text = "KESTREL",
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.6.sp,
                color = colors.textPrimary
            )
        }

        // Center: Large Frosted Sliding Glass Top Nav (Search, Home, Live TV, Manga, Library)
        val topTabs = remember {
            listOf(
                KestrelRoute.Search,
                KestrelRoute.Home,
                KestrelRoute.LiveTv,
                KestrelRoute.Music,
                KestrelRoute.Manga,
                KestrelRoute.Library
            )
        }
        val selectedTopIndex = remember(currentRoute) {
            topTabs.indexOfFirst { isRouteActive(currentRoute, it) }
        }
        val liquid = KestrelTheme.liquidGlass
        val density = LocalDensity.current
        BoxWithConstraints(
            modifier = Modifier
                .width(648.dp)
                .height(48.dp)
                .clip(CircleShape)
                .then(
                    if (liquid.enabled) {
                        Modifier.iosLiquidGlass(tokens = liquid, cornerRadius = 24.dp, elevated = true)
                    } else {
                        Modifier
                            .background(Color(0xD8121318))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    }
                )
        ) {
            val dockPadPx = with(density) { 4.dp.toPx() }
            val hInsetPx = with(density) { 2.dp.toPx() }
            val barWidthPx = with(density) { maxWidth.toPx() }
            val slotPx = ((barWidthPx - dockPadPx * 2f) / topTabs.size).coerceAtLeast(1f)
            val lensLeft = remember { Animatable(0f) }
            val lensRight = remember { Animatable(0f) }
            var placed by remember { mutableStateOf(false) }
            val lensAlpha by animateFloatAsState(
                targetValue = if (selectedTopIndex in topTabs.indices) 1f else 0f,
                animationSpec = tween(durationMillis = 150),
                label = "tvTopLensAlpha"
            )

            LaunchedEffect(selectedTopIndex, slotPx) {
                if (selectedTopIndex !in topTabs.indices) return@LaunchedEffect
                val targetLeft = dockPadPx + selectedTopIndex * slotPx + hInsetPx
                val targetRight = dockPadPx + (selectedTopIndex + 1) * slotPx - hInsetPx
                if (!placed) {
                    lensLeft.snapTo(targetLeft)
                    lensRight.snapTo(targetRight)
                    placed = true
                    return@LaunchedEffect
                }
                val movingRight = targetLeft > lensLeft.value
                val fast = spring<Float>(dampingRatio = 0.80f, stiffness = 1100f)
                val slow = spring<Float>(dampingRatio = 0.85f, stiffness = 460f)
                coroutineScope {
                    launch { lensLeft.animateTo(targetLeft, if (movingRight) slow else fast) }
                    launch { lensRight.animateTo(targetRight, if (movingRight) fast else slow) }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val a = lensAlpha
                        if (a <= 0.01f) return@drawBehind
                        val l = lensLeft.value
                        val r = lensRight.value
                        val w = (r - l).coerceAtLeast(1f)
                        val restW = (slotPx - hInsetPx * 2f).coerceAtLeast(1f)
                        val stretch = ((w - restW) / restW).coerceIn(0f, 1.2f)
                        val vInset = 3.dp.toPx()
                        val h = (size.height - vInset * 2f) * (1f - 0.08f * stretch)
                        val top = (size.height - h) / 2f
                        val corner = CornerRadius(h / 2f, h / 2f)

                        val glowPad = 3.dp.toPx()
                        drawRoundRect(
                            color = colors.accent.copy(alpha = 0.14f * a),
                            topLeft = Offset(l - glowPad, top - glowPad),
                            size = Size(w + glowPad * 2f, h + glowPad * 2f),
                            cornerRadius = CornerRadius(h / 2f + glowPad)
                        )
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.30f * a),
                                    colors.accent.copy(alpha = 0.18f * a),
                                    Color.White.copy(alpha = 0.12f * a)
                                ),
                                startY = top,
                                endY = top + h
                            ),
                            topLeft = Offset(l, top),
                            size = Size(w, h),
                            cornerRadius = corner
                        )
                        val rim = 1.15.dp.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.72f * a),
                                    colors.accent.copy(alpha = 0.36f * a),
                                    Color.White.copy(alpha = 0.20f * a)
                                ),
                                startY = top,
                                endY = top + h
                            ),
                            topLeft = Offset(l + rim / 2f, top + rim / 2f),
                            size = Size(w - rim, h - rim),
                            cornerRadius = CornerRadius(h / 2f - rim / 2f),
                            style = Stroke(width = rim)
                        )
                    }
                    .padding(horizontal = 4.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                topTabs.forEach { route ->
                    val selected = isRouteActive(currentRoute, route)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.04f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = Color.Transparent,
                                focusedBackground = Color.White.copy(alpha = 0.16f),
                                unfocusedBackground = Color.Transparent,
                                onClick = { onNavigateRoute(route) }
                            )
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                    ) {
                        Icon(
                            imageVector = if (selected) route.selectedIcon else route.icon,
                            contentDescription = route.label,
                            tint = if (selected) Color.White else colors.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (route == KestrelRoute.Home) "Home" else route.label,
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) Color.White else colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Right: Settings Gear + Clock
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val settingsSelected = isRouteActive(currentRoute, KestrelRoute.Settings)
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .tvFocusable(
                        shape = CircleShape,
                        focusedScale = 1.08f,
                        focusedBorderColor = Color.White,
                        focusedBackground = colors.surfaceHigh,
                        unfocusedBackground = if (settingsSelected) colors.surfaceHigh else colors.surfaceLow,
                        onClick = { onNavigateRoute(KestrelRoute.Settings) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "Settings",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = clockText,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textSecondary
            )
        }
    }
}

/**
 * Full-Screen Kestrel TV Profile Switcher ("KESTREL — Who's watching?")
 */
@Composable
fun TvProfileSelectorScreen(
    profiles: List<UserProfile>,
    activeProfileId: String,
    onSelectProfile: (String) -> Unit,
    onManageProfiles: () -> Unit,
    onDismiss: () -> Unit,
    onAddProfile: (() -> Unit)? = null
) {
    val colors = KestrelTheme.colors
    BackHandler(onBack = onDismiss)
    val activeProfileFocus = remember { FocusRequester() }
    val focusTargetProfileId = remember(profiles, activeProfileId) {
        profiles.firstOrNull { it.id == activeProfileId }?.id ?: profiles.firstOrNull()?.id
    }
    TvModalFocusScope(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        initialFocus = if (focusTargetProfileId != null) activeProfileFocus else null,
        contentAlignment = Alignment.Center,
        onDismissRequest = onDismiss
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(28.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "KESTREL",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 4.sp,
                    color = Color.White
                )
                Text(
                    text = "Who's watching?",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.textSecondary
                )
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                contentPadding = PaddingValues(horizontal = 32.dp)
            ) {
                items(profiles, key = { it.id }) { profile ->
                    val selected = profile.id == activeProfileId
                    val avatarReq = rememberKestrelImageRequest(profile.avatarUrl, emptyMap(), 260, 260)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(124.dp)
                                .tvFocusable(
                                    shape = RoundedCornerShape(14.dp),
                                    focusedScale = 1.08f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = if (selected) colors.accent else Color.White.copy(alpha = 0.14f),
                                    focusedBackground = Color(profile.avatarColorHex),
                                    unfocusedBackground = Color(profile.avatarColorHex),
                                    focusRequester = if (profile.id == focusTargetProfileId) activeProfileFocus else null,
                                    onClick = {
                                        onSelectProfile(profile.id)
                                        onDismiss()
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (avatarReq != null) {
                                AsyncImage(
                                    model = avatarReq,
                                    contentDescription = profile.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = profile.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "K",
                                    fontSize = 46.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                        }
                        Text(
                            text = profile.name,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = Color.White
                        )
                    }
                }

                item(key = "tv_add_profile") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(124.dp)
                                .tvFocusable(
                                    shape = RoundedCornerShape(14.dp),
                                    focusedScale = 1.08f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                                    focusedBackground = colors.surfaceHigh,
                                    unfocusedBackground = colors.surfaceLow,
                                    onClick = { onAddProfile?.invoke() ?: onManageProfiles() }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "Add Profile",
                                tint = Color.White,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                        Text(
                            text = "Add Profile",
                            fontSize = 14.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .tvFocusable(
                        shape = RoundedCornerShape(10.dp),
                        focusedScale = 1.05f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
                        focusedBackground = Color.White.copy(alpha = 0.18f),
                        unfocusedBackground = Color.Transparent,
                        onClick = onManageProfiles
                    )
                    .padding(horizontal = 24.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "Manage Profiles",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }
    }
}

private fun isRouteActive(currentRoute: String?, route: KestrelRoute): Boolean =
    currentRoute == route.route || (route == KestrelRoute.Search && currentRoute?.startsWith("search") == true)
