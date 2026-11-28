// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kestrel.core.designsystem.GlassNavBar
import com.kestrel.core.designsystem.GlassNavItem
import com.kestrel.core.designsystem.HubBottomDock
import com.kestrel.core.designsystem.HubNavTab
import com.kestrel.core.designsystem.HubTopBar
import com.kestrel.core.designsystem.ProviderLogoBadge
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.ProfilesState
import com.kestrel.domain.model.UiLayoutMode
import com.kestrel.domain.model.UserProfile
import com.kestrel.domain.repository.SettingsRepository
import com.kestrel.feature.details.DetailsScreen
import com.kestrel.feature.home.HomeFeedFilter
import com.kestrel.feature.home.HomeScreen
import com.kestrel.feature.home.HomeViewModel
import com.kestrel.feature.home.ProviderSelectorSheet
import com.kestrel.feature.library.LibraryScreen
import com.kestrel.feature.manga.MangaDetailsScreen
import com.kestrel.feature.manga.MangaReaderScreen
import com.kestrel.feature.manga.MangaScreen
import com.kestrel.feature.player.PlayerScreen
import com.kestrel.feature.search.SearchScreen
import com.kestrel.feature.settings.SettingsDestination
import com.kestrel.feature.settings.SettingsScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.net.URLEncoder
import javax.inject.Inject

@HiltViewModel
class AppShellPreferencesViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository
) : ViewModel() {
    val customize = settingsRepository.appCustomizeSettings
    val profiles = settingsRepository.profilesState

    suspend fun selectProfile(id: String) {
        settingsRepository.updateProfilesState { it.copy(activeProfileId = id) }
    }

    suspend fun addProfile(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val newId = "profile_${System.currentTimeMillis()}"
        settingsRepository.updateProfilesState { state ->
            state.copy(
                activeProfileId = newId,
                profiles = state.profiles + UserProfile(id = newId, name = clean)
            )
        }
    }
}

sealed class KestrelRoute(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
) {
    data object Home : KestrelRoute("home", "Discover", Icons.Outlined.Explore, Icons.Filled.Explore)
    data object Search : KestrelRoute("search", "Search", Icons.Outlined.Search, Icons.Filled.Search)
    data object Manga : KestrelRoute("manga", "Manga", Icons.Outlined.AutoStories, Icons.Filled.AutoStories)
    data object Library : KestrelRoute("library", "Library", Icons.Outlined.Bookmarks, Icons.Filled.Bookmarks)
    data object Settings : KestrelRoute("settings", "Settings", Icons.Outlined.Settings, Icons.Filled.Settings)
}

private val ClassicTopLevelRoutes = listOf(
    KestrelRoute.Home,
    KestrelRoute.Search,
    KestrelRoute.Manga,
    KestrelRoute.Library,
    KestrelRoute.Settings
)

private fun detailsRoute(providerId: String, url: String): String =
    "details?providerId=${URLEncoder.encode(providerId, "UTF-8")}&url=${URLEncoder.encode(url, "UTF-8")}"

private fun mangaDetailsRoute(extensionId: String, sourceId: String, mangaUrl: String): String =
    "manga_details?extensionId=${URLEncoder.encode(extensionId, "UTF-8")}&sourceId=${URLEncoder.encode(sourceId, "UTF-8")}&mangaUrl=${URLEncoder.encode(mangaUrl, "UTF-8")}"

private fun mangaReaderRoute(extensionId: String, sourceId: String, mangaUrl: String, chapterUrl: String): String =
    "manga_reader?extensionId=${URLEncoder.encode(extensionId, "UTF-8")}&sourceId=${URLEncoder.encode(sourceId, "UTF-8")}&mangaUrl=${URLEncoder.encode(mangaUrl, "UTF-8")}&chapterUrl=${URLEncoder.encode(chapterUrl, "UTF-8")}"

@Composable
fun KestrelAppShell(
    shellViewModel: AppShellPreferencesViewModel = hiltViewModel(),
    homeViewModel: HomeViewModel = hiltViewModel()
) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentRoute = currentDestination?.route

    val customize by shellViewModel.customize.collectAsStateWithLifecycle(initialValue = AppCustomizeSettings())
    val profilesState by shellViewModel.profiles.collectAsStateWithLifecycle(initialValue = ProfilesState())
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()

    val activeProfile = profilesState.profiles.firstOrNull { it.id == profilesState.activeProfileId }
        ?: profilesState.profiles.first()

    var modernFeedTab by remember { mutableStateOf(HomeFeedFilter.ALL) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showProviderSheet by remember { mutableStateOf(false) }
    var pendingSettingsDestination by remember { mutableStateOf<SettingsDestination?>(null) }
    var settingsNavNonce by remember { mutableIntStateOf(0) }

    val showModernBottomDock = currentRoute in setOf(
        KestrelRoute.Home.route,
        KestrelRoute.Library.route,
        KestrelRoute.Search.route,
        KestrelRoute.Manga.route
    )

    // Hide the floating profile icon on Manga/Library so it never collides with their headers
    val showTopProfileButton = currentRoute in setOf(
        KestrelRoute.Home.route,
        KestrelRoute.Search.route
    )

    val classicSelectedIndex = ClassicTopLevelRoutes.indexOfFirst { route ->
        currentDestination?.hierarchy?.any { it.route == route.route } == true
    }

    val navigateToTopTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val openSettingsAt: (SettingsDestination?) -> Unit = { dest ->
        pendingSettingsDestination = dest
        settingsNavNonce++
        navigateToTopTab(KestrelRoute.Settings.route)
    }

    val hubTabs = remember {
        listOf(
            HubNavTab("all", "Home", Icons.Outlined.Home),
            HubNavTab("movies", "Movies", Icons.Outlined.Movie),
            HubNavTab("series", "Series", Icons.Outlined.Tv),
            HubNavTab("anime", "Anime", Icons.Outlined.AutoAwesome),
            HubNavTab("library", "Library", Icons.Outlined.VideoLibrary)
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = KestrelRoute.Home.route,
            modifier = Modifier.fillMaxSize()
        ) {
            composable(KestrelRoute.Home.route) {
                HomeScreen(
                    feedFilter = if (customize.uiLayoutMode == UiLayoutMode.MODERN_HUB) modernFeedTab else HomeFeedFilter.ALL,
                    customizeSettings = customize,
                    onOpenExtensions = { openSettingsAt(SettingsDestination.PLUGINS) },
                    onOpenMedia = { media -> navController.navigate(detailsRoute(media.providerId, media.url)) },
                    viewModel = homeViewModel
                )
            }
            composable(KestrelRoute.Search.route) {
                SearchScreen(
                    onOpenExtensions = { openSettingsAt(SettingsDestination.PLUGINS) },
                    onOpenMedia = { media -> navController.navigate(detailsRoute(media.providerId, media.url)) }
                )
            }
            composable(KestrelRoute.Manga.route) {
                MangaScreen(
                    onOpenMangaSourceSettings = { openSettingsAt(SettingsDestination.MANGA_SOURCE) },
                    onOpenManga = { manga ->
                        navController.navigate(mangaDetailsRoute(manga.extensionId, manga.sourceId, manga.url))
                    }
                )
            }
            composable(KestrelRoute.Library.route) {
                LibraryScreen(
                    onOpenEntry = { entry -> navController.navigate(detailsRoute(entry.providerId, entry.url)) },
                    onOpenExtensions = { openSettingsAt(SettingsDestination.HUB) }
                )
            }
            composable(KestrelRoute.Settings.route) {
                SettingsScreen(
                    initialDestination = pendingSettingsDestination,
                    navigationNonce = settingsNavNonce,
                    onExitSettings = { navController.popBackStack() }
                )
            }
            composable(
                route = "details?providerId={providerId}&url={url}",
                arguments = listOf(
                    navArgument("providerId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("url") { type = NavType.StringType; defaultValue = "" }
                )
            ) {
                DetailsScreen(
                    onBack = { navController.popBackStack() },
                    onPlayStarted = { navController.navigate("player") },
                    onOpenMedia = { media -> navController.navigate(detailsRoute(media.providerId, media.url)) }
                )
            }
            composable("player") {
                PlayerScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = "manga_details?extensionId={extensionId}&sourceId={sourceId}&mangaUrl={mangaUrl}",
                arguments = listOf(
                    navArgument("extensionId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("sourceId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("mangaUrl") { type = NavType.StringType; defaultValue = "" }
                )
            ) {
                MangaDetailsScreen(
                    onBack = { navController.popBackStack() },
                    onReadChapter = { extId, srcId, mangaUrl, chapterUrl ->
                        navController.navigate(mangaReaderRoute(extId, srcId, mangaUrl, chapterUrl))
                    },
                    onOpenManga = { manga ->
                        navController.navigate(mangaDetailsRoute(manga.extensionId, manga.sourceId, manga.url))
                    }
                )
            }
            composable(
                route = "manga_reader?extensionId={extensionId}&sourceId={sourceId}&mangaUrl={mangaUrl}&chapterUrl={chapterUrl}",
                arguments = listOf(
                    navArgument("extensionId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("sourceId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("mangaUrl") { type = NavType.StringType; defaultValue = "" },
                    navArgument("chapterUrl") { type = NavType.StringType; defaultValue = "" }
                )
            ) {
                MangaReaderScreen(onBack = { navController.popBackStack() })
            }
        }

        // Top-Right Profile Avatar Only (no KESTREL HUB text on the left)
        if (customize.uiLayoutMode == UiLayoutMode.MODERN_HUB && showTopProfileButton) {
            HubTopBar(
                activeProfile = activeProfile,
                onSwitchProfile = { showProfileDialog = true },
                onOpenSettings = { openSettingsAt(SettingsDestination.HUB) },
                onOpenManga = { navigateToTopTab(KestrelRoute.Manga.route) },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        // Bottom Navigation (Modern Hub vs Classic Kestrel)
        if (customize.uiLayoutMode == UiLayoutMode.MODERN_HUB && showModernBottomDock) {
            val activeProvider = homeState.providers
                .firstOrNull { it.providerId == homeState.selectedProviderId }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (customize.showProviderButton && currentRoute != KestrelRoute.Manga.route) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF1C2032).copy(alpha = 0.90f))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                            .clickable { showProviderSheet = true }
                            .padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (activeProvider != null) {
                            ProviderLogoBadge(
                                name = activeProvider.name,
                                iconUrl = activeProvider.iconUrl,
                                size = 22.dp,
                                cornerRadius = 11.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.List,
                                contentDescription = "Select Provider",
                                tint = Color(0xFFA78BFA),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = activeProvider?.name ?: "All Providers",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val selectedDockId = when (currentRoute) {
                    KestrelRoute.Library.route -> "library"
                    else -> when (modernFeedTab) {
                        HomeFeedFilter.ALL -> "all"
                        HomeFeedFilter.MOVIES -> "movies"
                        HomeFeedFilter.SERIES -> "series"
                        HomeFeedFilter.ANIME -> "anime"
                    }
                }

                HubBottomDock(
                    tabs = hubTabs,
                    selectedTabId = selectedDockId,
                    isSearchSelected = currentRoute == KestrelRoute.Search.route,
                    onSelectTab = { id ->
                        when (id) {
                            "library" -> navigateToTopTab(KestrelRoute.Library.route)
                            "movies" -> {
                                modernFeedTab = HomeFeedFilter.MOVIES
                                navigateToTopTab(KestrelRoute.Home.route)
                            }
                            "series" -> {
                                modernFeedTab = HomeFeedFilter.SERIES
                                navigateToTopTab(KestrelRoute.Home.route)
                            }
                            "anime" -> {
                                modernFeedTab = HomeFeedFilter.ANIME
                                navigateToTopTab(KestrelRoute.Home.route)
                            }
                            else -> {
                                modernFeedTab = HomeFeedFilter.ALL
                                navigateToTopTab(KestrelRoute.Home.route)
                            }
                        }
                    },
                    onOpenSearch = { navigateToTopTab(KestrelRoute.Search.route) }
                )
            }
        } else if (customize.uiLayoutMode == UiLayoutMode.CLASSIC_KESTREL && classicSelectedIndex >= 0) {
            val navItems = remember {
                ClassicTopLevelRoutes.map { GlassNavItem(it.label, it.icon, it.selectedIcon) }
            }
            GlassNavBar(
                items = navItems,
                selectedIndex = classicSelectedIndex,
                onSelect = { index ->
                    val dest = ClassicTopLevelRoutes[index]
                    if (dest == KestrelRoute.Settings) pendingSettingsDestination = null
                    navigateToTopTab(dest.route)
                },
                collapsed = false,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp)
            )
        }
    }

    if (showProviderSheet) {
        ProviderSelectorSheet(
            providers = homeState.providers,
            selectedProviderId = homeState.selectedProviderId,
            onSelectProvider = { providerId ->
                homeViewModel.chooseProvider(providerId)
                showProviderSheet = false
            },
            onDismiss = { showProviderSheet = false }
        )
    }

    if (showProfileDialog) {
        var newProfileName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showProfileDialog = false },
            containerColor = Color(0xFF16171C),
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = { Text("Switch Profile", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    profilesState.profiles.forEach { p ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .background(
                                    if (p.id == activeProfile.id) Color.White.copy(alpha = 0.14f)
                                    else Color.White.copy(alpha = 0.05f)
                                )
                                .clickable {
                                    scope.launch { shellViewModel.selectProfile(p.id) }
                                    showProfileDialog = false
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(p.avatarColorHex)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(p.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            Text(p.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    OutlinedTextField(
                        value = newProfileName,
                        onValueChange = { newProfileName = it },
                        label = { Text("New profile name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newProfileName.isNotBlank()) {
                            scope.launch { shellViewModel.addProfile(newProfileName) }
                            showProfileDialog = false
                        }
                    }
                ) { Text("Add & Switch") }
            },
            dismissButton = {
                TextButton(onClick = { showProfileDialog = false }) { Text("Close") }
            }
        )
    }
}
