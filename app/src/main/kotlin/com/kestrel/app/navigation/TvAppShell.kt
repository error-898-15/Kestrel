// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.ProfileAvatarBadge
import com.kestrel.core.designsystem.TvModalFocusScope
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.TvUiLayout
import com.kestrel.domain.model.UserProfile
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TvSidebarRoutes = listOf(
    KestrelRoute.Home,
    KestrelRoute.Search,
    KestrelRoute.Manga,
    KestrelRoute.Library,
    KestrelRoute.Settings
)

/**
 * TV Navigation Chrome hosting ALL Kestrel tabs (Discover, Search, Manga, Library, Settings),
 * Profile Avatar ("Who's watching?"), and switching between:
 * - Left Collapsible Sidebar Rail (for MODERN_SIDEBAR and GRID_DISCOVERY)
 * - Floating Top Navigation Bar (for CLASSIC_TOP_BAR)
 */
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
    val isTopLevel = currentRoute == KestrelRoute.Home.route ||
        currentRoute?.startsWith("search") == true ||
        currentRoute == KestrelRoute.Manga.route ||
        currentRoute == KestrelRoute.Library.route ||
        currentRoute == KestrelRoute.Settings.route

    if (!isTopLevel) {
        Box(modifier = modifier.fillMaxSize()) {
            content()
        }
        return
    }

    if (customize.tvUiLayout == TvUiLayout.CLASSIC_TOP_BAR) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(colors.canvas)
        ) {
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
    } else {
        var sidebarExpanded by remember { mutableStateOf(false) }
        val railWidth by animateDpAsState(
            targetValue = if (sidebarExpanded) 216.dp else 72.dp,
            animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f),
            label = "tvSidebarWidth"
        )

        Row(
            modifier = modifier
                .fillMaxSize()
                .background(colors.canvas)
        ) {
            Column(
                modifier = Modifier
                    .width(railWidth)
                    .fillMaxHeight()
                    .background(if (customize.tvPureBlackSurfaces) Color.Black else colors.surfaceLow)
                    .border(1.dp, colors.borderSubtle.copy(alpha = 0.45f))
                    .onFocusChanged { focusState ->
                        sidebarExpanded = focusState.hasFocus
                    }
                    .padding(horizontal = 12.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = if (sidebarExpanded) Alignment.Start else Alignment.CenterHorizontally
            ) {
                // Brand Header ("KESTREL")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (sidebarExpanded) Arrangement.spacedBy(10.dp) else Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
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
                    if (sidebarExpanded) {
                        Text(
                            text = "KESTREL",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.6.sp,
                            color = colors.textPrimary,
                            maxLines = 1
                        )
                    }
                }

                // All 5 Kestrel Tabs in Sidebar
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = if (sidebarExpanded) Alignment.Start else Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TvSidebarRoutes.forEach { route ->
                        val selected = isRouteActive(currentRoute, route)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.03f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedBackground = Color.White,
                                    unfocusedBackground = if (selected) colors.surfaceHigh else Color.Transparent,
                                    onClick = { onNavigateRoute(route) }
                                )
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = if (sidebarExpanded) Arrangement.spacedBy(14.dp) else Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (selected) route.selectedIcon else route.icon,
                                contentDescription = route.label,
                                tint = if (selected) colors.textPrimary else colors.textSecondary,
                                modifier = Modifier.size(21.dp)
                            )
                            if (sidebarExpanded) {
                                Text(
                                    text = route.label,
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) colors.textPrimary else colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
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
                            unfocusedBackground = Color.Transparent,
                            onClick = onOpenProfilePicker
                        )
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (sidebarExpanded) Arrangement.spacedBy(10.dp) else Arrangement.Center
                ) {
                    ProfileAvatarBadge(
                        name = activeProfile.name,
                        avatarUrl = activeProfile.avatarUrl,
                        avatarColorHex = activeProfile.avatarColorHex,
                        size = 30.dp
                    )
                    if (sidebarExpanded) {
                        Text(
                            text = activeProfile.name,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                content()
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

        // Center: All Tabs (Search, Discover, Manga, Library)
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                KestrelRoute.Search,
                KestrelRoute.Home,
                KestrelRoute.Manga,
                KestrelRoute.Library
            ).forEach { route ->
                val selected = isRouteActive(currentRoute, route)
                Row(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.05f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.Transparent,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = if (selected) colors.surface else Color.Transparent,
                            onClick = { onNavigateRoute(route) }
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        imageVector = if (selected) route.selectedIcon else route.icon,
                        contentDescription = route.label,
                        tint = if (selected) colors.textPrimary else colors.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (route == KestrelRoute.Home) "Home" else route.label,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) colors.textPrimary else colors.textSecondary
                    )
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
 * Full-Screen Kestrel TV Profile Switcher ("KESTREL — Who's watching?", Image 5 reference)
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
    // Remote Back closes the picker; focus starts on the currently active profile.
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
                                    unfocusedBorderColor = if (selected) Color.White.copy(alpha = 0.5f) else Color.Transparent,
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
