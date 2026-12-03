// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app.navigation

import android.net.Uri
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.viewModelScope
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
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.ProfileAvatarBadge
import com.kestrel.core.designsystem.ProviderLogoBadge
import com.kestrel.core.designsystem.iosLiquidGlass
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.core.designsystem.tvBlockFocus
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.AppReleaseInfo
import com.kestrel.domain.model.AppUpdateDownloadState
import com.kestrel.domain.model.KestrelPlugState
import com.kestrel.domain.model.ProfilesState
import com.kestrel.domain.model.UiLayoutMode
import com.kestrel.domain.model.UserProfile
import com.kestrel.domain.repository.AppUpdateRepository
import com.kestrel.domain.repository.SettingsRepository
import com.kestrel.feature.details.DetailsScreen
import com.kestrel.feature.home.HomeFeedFilter
import com.kestrel.feature.home.HomeScreen
import com.kestrel.feature.home.HomeViewModel
import com.kestrel.feature.home.ProviderSelectorSheet
import com.kestrel.feature.library.LibraryScreen
import com.kestrel.feature.library.LibraryViewModel
import com.kestrel.feature.manga.MangaDetailsScreen
import com.kestrel.feature.manga.MangaReaderScreen
import com.kestrel.feature.manga.MangaScreen
import com.kestrel.feature.player.PlayerScreen
import com.kestrel.feature.search.SearchScreen
import com.kestrel.feature.settings.InAppUpdateDialog
import com.kestrel.feature.settings.SettingsDestination
import com.kestrel.feature.settings.SettingsScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.net.URLEncoder
import javax.inject.Inject

@HiltViewModel
class AppShellPreferencesViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val appUpdateRepository: AppUpdateRepository,
    private val okHttpClientLazy: dagger.Lazy<OkHttpClient>
) : ViewModel() {
    val okHttpClient: OkHttpClient get() = okHttpClientLazy.get()
    val customize = settingsRepository.appCustomizeSettings
    val profiles = settingsRepository.profilesState
    val kestrelPlug = settingsRepository.kestrelPlugState
    val appUpdateState = appUpdateRepository.state
    val currentVersionName: String get() = appUpdateRepository.currentVersionName

    fun checkForUpdates(manual: Boolean = false) {
        viewModelScope.launch {
            appUpdateRepository.checkForUpdates(manual = manual)
        }
    }

    fun downloadUpdate(release: AppReleaseInfo) {
        viewModelScope.launch {
            appUpdateRepository.downloadAndVerifyUpdate(release)
        }
    }

    fun dismissUpdateForVersion(versionName: String) {
        viewModelScope.launch {
            appUpdateRepository.dismissUpdateForVersion(versionName)
        }
    }

    fun resetUpdateState() {
        appUpdateRepository.resetStatus()
    }

    fun canRequestPackageInstalls(): Boolean = appUpdateRepository.canRequestPackageInstalls()
    fun createInstallPermissionIntent() = appUpdateRepository.createInstallPermissionIntent()
    fun createApkInstallIntent(apkPath: String) = appUpdateRepository.createInstallIntent(apkPath)

    suspend fun selectProfile(id: String) {
        settingsRepository.updateProfilesState { it.copy(activeProfileId = id) }
    }

    suspend fun addProfile(name: String, avatarColorHex: Long, avatarUrl: String?) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val newId = "profile_${System.currentTimeMillis()}"
        settingsRepository.updateProfilesState { state ->
            state.copy(
                activeProfileId = newId,
                profiles = state.profiles + UserProfile(
                    id = newId,
                    name = clean,
                    subtitle = "Local account",
                    avatarColorHex = avatarColorHex,
                    avatarUrl = avatarUrl
                )
            )
        }
    }

    suspend fun updateProfile(
        id: String,
        name: String,
        avatarColorHex: Long,
        avatarUrl: String?
    ) {
        val clean = name.trim().ifEmpty { "Guest" }
        settingsRepository.updateProfilesState { state ->
            state.copy(
                profiles = state.profiles.map { profile ->
                    if (profile.id == id) {
                        profile.copy(
                            name = clean,
                            avatarColorHex = avatarColorHex,
                            avatarUrl = avatarUrl
                        )
                    } else {
                        profile
                    }
                }
            )
        }
    }

    suspend fun deleteProfile(id: String) {
        settingsRepository.updateProfilesState { state ->
            val remaining = state.profiles.filterNot { it.id == id }
            if (remaining.isEmpty()) {
                state
            } else {
                val nextActive = if (state.activeProfileId == id) remaining.first().id else state.activeProfileId
                state.copy(
                    activeProfileId = nextActive,
                    profiles = remaining
                )
            }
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
    data object Search : KestrelRoute(
        "search?providerId={providerId}&singleProvider={singleProvider}",
        "Search",
        Icons.Outlined.Search,
        Icons.Filled.Search
    )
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

private fun searchRoute(providerId: String? = null, singleProvider: Boolean = false): String {
    val encoded = URLEncoder.encode(providerId.orEmpty(), "UTF-8")
    return "search?providerId=$encoded&singleProvider=$singleProvider"
}

private fun detailsRoute(providerId: String, url: String): String =
    "details?providerId=${URLEncoder.encode(providerId, "UTF-8")}&url=${URLEncoder.encode(url, "UTF-8")}"

private fun mangaDetailsRoute(extensionId: String, sourceId: String, mangaUrl: String): String =
    "manga_details?extensionId=${URLEncoder.encode(extensionId, "UTF-8")}&sourceId=${URLEncoder.encode(sourceId, "UTF-8")}&mangaUrl=${URLEncoder.encode(mangaUrl, "UTF-8")}"

private fun mangaReaderRoute(extensionId: String, sourceId: String, mangaUrl: String, chapterUrl: String): String =
    "manga_reader?extensionId=${URLEncoder.encode(extensionId, "UTF-8")}&sourceId=${URLEncoder.encode(sourceId, "UTF-8")}&mangaUrl=${URLEncoder.encode(mangaUrl, "UTF-8")}&chapterUrl=${URLEncoder.encode(chapterUrl, "UTF-8")}"

@Composable
fun KestrelAppShell(
    pendingNavTarget: String? = null,
    onConsumeNavTarget: () -> Unit = {},
    shellViewModel: AppShellPreferencesViewModel = hiltViewModel(),
    homeViewModel: HomeViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel()
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentRoute = currentDestination?.route

    val customize by shellViewModel.customize.collectAsStateWithLifecycle(initialValue = AppCustomizeSettings())
    val profilesState by shellViewModel.profiles.collectAsStateWithLifecycle(initialValue = ProfilesState())
    val appUpdateState by shellViewModel.appUpdateState.collectAsStateWithLifecycle()

    val isTvLayout = rememberIsTvLayout(customize.appDeviceMode)
    val plugState by shellViewModel.kestrelPlug.collectAsStateWithLifecycle(initialValue = KestrelPlugState())
    val useAmbientCinemaUi = !isTvLayout && plugState.isAmbientCinemaUiActive
    var showAmbientProfileMenu by remember { mutableStateOf(false) }

    val activeProfile = profilesState.profiles.firstOrNull { it.id == profilesState.activeProfileId }
        ?: profilesState.profiles.first()

    var modernFeedTab by remember { mutableStateOf(HomeFeedFilter.ALL) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var tvProfileCreateMode by remember { mutableStateOf(false) }
    var showTvProfilePicker by remember(isTvLayout, customize.tvProfilePickerOnLaunch) {
        mutableStateOf(isTvLayout && customize.tvProfilePickerOnLaunch)
    }
    var showProviderSheet by remember { mutableStateOf(false) }
    var pendingSettingsDestination by remember { mutableStateOf<SettingsDestination?>(null) }
    var pendingRepoDetailId by remember { mutableStateOf<String?>(null) }
    var settingsNavNonce by remember { mutableIntStateOf(0) }
    var showUpdateDialogManually by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        shellViewModel.checkForUpdates(manual = false)
    }

    val isSearchRoute = currentRoute?.startsWith("search") == true
    val isTopLevelModern = isSearchRoute || currentRoute in setOf(
        KestrelRoute.Home.route,
        KestrelRoute.Library.route,
        KestrelRoute.Manga.route
    )

    // The floating hub top bar (provider search pill + profile avatar) belongs to Home only on Phone.
    val showModernTopBar = !isTvLayout && !useAmbientCinemaUi &&
        customize.uiLayoutMode == UiLayoutMode.MODERN_HUB &&
        currentRoute == KestrelRoute.Home.route

    val classicSelectedIndex = ClassicTopLevelRoutes.indexOfFirst { route ->
        currentDestination?.hierarchy?.any {
            it.route == route.route || (route == KestrelRoute.Search && it.route?.startsWith("search") == true)
        } == true
    }

    val navigateToTopTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = route != KestrelRoute.Search.route && !route.startsWith("search")
        }
    }

    val openSettingsAt: (SettingsDestination?) -> Unit = { dest ->
        pendingSettingsDestination = dest
        settingsNavNonce++
        navigateToTopTab(KestrelRoute.Settings.route)
    }

    LaunchedEffect(pendingNavTarget) {
        val target = pendingNavTarget ?: return@LaunchedEffect
        when {
            target.startsWith("repo_detail:") -> {
                pendingRepoDetailId = target.removePrefix("repo_detail:")
                openSettingsAt(SettingsDestination.REPO_DETAIL)
            }
            target == "plugins" -> openSettingsAt(SettingsDestination.REPO_INSTALLS)
            target == "app_update" -> {
                showUpdateDialogManually = true
                shellViewModel.checkForUpdates(manual = true)
            }
            target.startsWith("media_details|") -> {
                val parts = target.removePrefix("media_details|").split("|", limit = 2)
                if (parts.size == 2) {
                    navController.navigate(detailsRoute(Uri.decode(parts[0]), Uri.decode(parts[1])))
                }
            }
            target.startsWith("media_details:") -> {
                val rest = target.removePrefix("media_details:")
                val parts = rest.split(":", limit = 2)
                if (parts.size == 2) {
                    navController.navigate(detailsRoute(parts[0], parts[1]))
                }
            }
        }
        onConsumeNavTarget()
    }

    // Bottom dock tabs: Home | Movies | Series | Manga | Library (+ Search orb)
    val hubTabs = remember {
        listOf(
            HubNavTab("all", "Home", Icons.Outlined.Home),
            HubNavTab("movies", "Movies", Icons.Outlined.Movie),
            HubNavTab("series", "Series", Icons.Outlined.Tv),
            HubNavTab("manga", "Manga", Icons.Outlined.AutoStories),
            HubNavTab("library", "Library", Icons.Outlined.VideoLibrary)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
    val navHostContent: @Composable () -> Unit = {
        NavHost(
            navController = navController,
            startDestination = KestrelRoute.Home.route,
            enterTransition = {
                fadeIn(animationSpec = tween(220)) + slideIntoContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.Start,
                    animationSpec = tween(240),
                    initialOffset = { it / 16 }
                )
            },
            exitTransition = {
                fadeOut(animationSpec = tween(180)) + slideOutOfContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.Start,
                    animationSpec = tween(220),
                    targetOffset = { it / 24 }
                )
            },
            popEnterTransition = {
                fadeIn(animationSpec = tween(220)) + slideIntoContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.End,
                    animationSpec = tween(240),
                    initialOffset = { it / 16 }
                )
            },
            popExitTransition = {
                fadeOut(animationSpec = tween(180)) + slideOutOfContainer(
                    towards = AnimatedContentTransitionScope.SlideDirection.End,
                    animationSpec = tween(220),
                    targetOffset = { it / 24 }
                )
            },
            modifier = Modifier.fillMaxSize()
        ) {
            composable(KestrelRoute.Home.route) {
                val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()
                HomeScreen(
                    feedFilter = if (customize.uiLayoutMode == UiLayoutMode.MODERN_HUB) modernFeedTab else HomeFeedFilter.ALL,
                    customizeSettings = customize,
                    continueWatching = libraryState.continueWatching,
                    watchlist = libraryState.favorites,
                    activeProfileName = activeProfile.name,
                    useAmbientCinemaUi = useAmbientCinemaUi,
                    onOpenExtensions = { openSettingsAt(SettingsDestination.REPO_INSTALLS) },
                    onOpenMedia = { media -> navController.navigate(detailsRoute(media.providerId, media.url)) },
                    viewModel = homeViewModel
                )
            }
            composable(
                route = KestrelRoute.Search.route,
                arguments = listOf(
                    navArgument("providerId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("singleProvider") { type = NavType.BoolType; defaultValue = false }
                )
            ) { entry ->
                val argProviderId = entry.arguments?.getString("providerId").orEmpty().ifBlank { null }
                val argSingle = entry.arguments?.getBoolean("singleProvider") ?: false
                SearchScreen(
                    singleProviderMode = argSingle,
                    initialProviderId = argProviderId,
                    appDeviceMode = customize.appDeviceMode,
                    tvPosterScale = customize.tvPosterScale,
                    tvSearchStyle = customize.tvSearchStyle,
                    onOpenExtensions = { openSettingsAt(SettingsDestination.REPO_INSTALLS) },
                    onOpenMedia = { media -> navController.navigate(detailsRoute(media.providerId, media.url)) }
                )
            }
            composable(KestrelRoute.Manga.route) {
                MangaScreen(
                    onOpenMangaSourceSettings = { openSettingsAt(SettingsDestination.MANGA_SOURCE) },
                    onOpenManga = { manga ->
                        navController.navigate(mangaDetailsRoute(manga.extensionId, manga.sourceId, manga.url))
                    },
                    appDeviceMode = customize.appDeviceMode,
                    tvPosterScale = customize.tvPosterScale
                )
            }
            composable(KestrelRoute.Library.route) {
                LibraryScreen(
                    onOpenEntry = { entry -> navController.navigate(detailsRoute(entry.providerId, entry.url)) },
                    onOpenExtensions = { openSettingsAt(SettingsDestination.REPO_INSTALLS) },
                    appDeviceMode = customize.appDeviceMode,
                    tvPosterScale = customize.tvPosterScale
                )
            }
            composable(KestrelRoute.Settings.route) {
                SettingsScreen(
                    initialDestination = pendingSettingsDestination,
                    navigationNonce = settingsNavNonce,
                    initialRepoDetailId = pendingRepoDetailId,
                    onExitSettings = { navigateToTopTab(KestrelRoute.Home.route) },
                    activeProfile = activeProfile,
                    onSwitchProfile = {
                        if (isTvLayout) {
                            showTvProfilePicker = true
                        } else {
                            showProfileDialog = true
                        }
                    },
                    onOpenAppUpdateDialog = { showUpdateDialogManually = true },
                    onOpenMediaDetails = { pId, mUrl -> navController.navigate(detailsRoute(pId, mUrl)) }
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
                    onReadChapter = { extId, srcId, mUrl, chUrl ->
                        navController.navigate(mangaReaderRoute(extId, srcId, mUrl, chUrl))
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
            composable(
                route = "player",
                enterTransition = {
                    if (isTvLayout) EnterTransition.None else fadeIn(animationSpec = tween(220))
                },
                exitTransition = {
                    if (isTvLayout) ExitTransition.None else fadeOut(animationSpec = tween(180))
                },
                popEnterTransition = {
                    if (isTvLayout) EnterTransition.None else fadeIn(animationSpec = tween(220))
                },
                popExitTransition = {
                    if (isTvLayout) ExitTransition.None else fadeOut(animationSpec = tween(180))
                }
            ) {
                PlayerScreen(onBack = { navController.popBackStack() })
            }
        }
    }

        if (isTvLayout) {
            TvNavigationChrome(
                customize = customize,
                currentRoute = currentRoute,
                activeProfile = activeProfile,
                onNavigateRoute = { route ->
                    if (route == KestrelRoute.Settings) pendingSettingsDestination = null
                    val target = if (route == KestrelRoute.Search) searchRoute() else route.route
                    navigateToTopTab(target)
                },
                onOpenProfilePicker = { showTvProfilePicker = true },
                // While the profile picker / profile editor is open, the screen behind it must not
                // keep D-Pad focus (this was why Profiles / Edit Profile could not be selected).
                modifier = Modifier.tvBlockFocus(showTvProfilePicker || showProfileDialog),
                content = navHostContent
            )
        } else {
            navHostContent()
        }

        // PERF: the shell only needs the provider list + selection. Collecting the whole HomeUiState
        // here recomposed the NavHost, top bar and bottom dock on every catalog / trailer update.
        val providerSelection by remember(homeViewModel) {
            homeViewModel.uiState
                .map { it.providers to it.selectedProviderId }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(
            initialValue = homeViewModel.uiState.value.let { it.providers to it.selectedProviderId }
        )
        val shellProviders = providerSelection.first
        val shellSelectedProviderId = providerSelection.second
        val activeProvider = shellProviders.firstOrNull {
            it.providerId == shellSelectedProviderId
        }

        if (showModernTopBar) {
            val targetSingleProviderId = shellSelectedProviderId
                ?: shellProviders.firstOrNull()?.providerId
            HubTopBar(
                activeProfile = activeProfile,
                activeProviderName = activeProvider?.name,
                onOpenSingleProviderSearch = {
                    navigateToTopTab(searchRoute(providerId = targetSingleProviderId, singleProvider = true))
                },
                onSwitchProfile = { showProfileDialog = true },
                onOpenSettings = { openSettingsAt(SettingsDestination.HUB) },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        if (useAmbientCinemaUi && isTopLevelModern) {
            AmbientCinemaBottomCapsuleDock(
                currentRoute = currentRoute,
                isSearchRoute = isSearchRoute,
                activeProfile = activeProfile,
                onSelectHome = { navigateToTopTab(KestrelRoute.Home.route) },
                onSelectSearch = { navigateToTopTab(searchRoute(providerId = null, singleProvider = false)) },
                onSelectProfile = { showAmbientProfileMenu = true },
                onSelectLibrary = { navigateToTopTab(KestrelRoute.Library.route) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp)
            )
        } else if (!isTvLayout && customize.uiLayoutMode == UiLayoutMode.MODERN_HUB && isTopLevelModern) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (customize.showProviderButton &&
                    (currentRoute == KestrelRoute.Home.route || isSearchRoute)
                ) {
                    Row(
                        modifier = Modifier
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
                                        .background(colors.surfaceLow.copy(alpha = 0.90f))
                                        .border(1.dp, colors.accent.copy(alpha = 0.42f), CircleShape)
                                }
                            )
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
                                tint = colors.accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = activeProvider?.name ?: "All Providers",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val selectedDockId = when (currentRoute) {
                    KestrelRoute.Library.route -> "library"
                    KestrelRoute.Manga.route -> "manga"
                    else -> when (modernFeedTab) {
                        HomeFeedFilter.MOVIES -> "movies"
                        HomeFeedFilter.SERIES -> "series"
                        else -> "all"
                    }
                }

                HubBottomDock(
                    tabs = hubTabs,
                    selectedTabId = selectedDockId,
                    isSearchSelected = isSearchRoute,
                    navBarStyle = customize.navBarStyle,
                    glassGlow = customize.navBarGlassGlow,
                    onSelectTab = { id ->
                        when (id) {
                            "library" -> navigateToTopTab(KestrelRoute.Library.route)
                            "manga" -> navigateToTopTab(KestrelRoute.Manga.route)
                            "movies" -> {
                                modernFeedTab = HomeFeedFilter.MOVIES
                                navigateToTopTab(KestrelRoute.Home.route)
                            }
                            "series" -> {
                                modernFeedTab = HomeFeedFilter.SERIES
                                navigateToTopTab(KestrelRoute.Home.route)
                            }
                            else -> {
                                modernFeedTab = HomeFeedFilter.ALL
                                navigateToTopTab(KestrelRoute.Home.route)
                            }
                        }
                    },
                    onOpenSearch = {
                        navigateToTopTab(searchRoute(providerId = null, singleProvider = false))
                    }
                )
            }
        } else if (!isTvLayout && customize.uiLayoutMode == UiLayoutMode.CLASSIC_KESTREL && classicSelectedIndex >= 0) {
            val navItems = remember {
                ClassicTopLevelRoutes.map { GlassNavItem(it.label, it.icon, it.selectedIcon) }
            }
            GlassNavBar(
                items = navItems,
                selectedIndex = classicSelectedIndex,
                onSelect = { index ->
                    val dest = ClassicTopLevelRoutes[index]
                    if (dest == KestrelRoute.Settings) pendingSettingsDestination = null
                    val target = if (dest == KestrelRoute.Search) searchRoute() else dest.route
                    navigateToTopTab(target)
                },
                collapsed = false,
                navBarStyle = customize.navBarStyle,
                glassGlow = customize.navBarGlassGlow,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp)
            )
        }

        if (showAmbientProfileMenu) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showAmbientProfileMenu = false },
                containerColor = colors.surfaceLow,
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProfileAvatarBadge(
                            name = activeProfile.name,
                            avatarUrl = activeProfile.avatarUrl,
                            avatarColorHex = activeProfile.avatarColorHex,
                            size = 40.dp
                        )
                        Column {
                            Text(activeProfile.name, color = colors.textPrimary, fontWeight = FontWeight.Bold)
                            Text(activeProfile.subtitle, color = colors.textSecondary, fontSize = 12.sp)
                        }
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "App Mode (Manage UI & Glass Packs)",
                            color = Color(0xFF2EE59D),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                                .clickable {
                                    showAmbientProfileMenu = false
                                    openSettingsAt(SettingsDestination.KESTREL_PLUG)
                                }
                                .padding(vertical = 10.dp, horizontal = 8.dp)
                        )
                        Text(
                            text = "Settings",
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                                .clickable {
                                    showAmbientProfileMenu = false
                                    openSettingsAt(SettingsDestination.HUB)
                                }
                                .padding(vertical = 10.dp, horizontal = 8.dp)
                        )
                        Text(
                            text = "Switch Profile",
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                                .clickable {
                                    showAmbientProfileMenu = false
                                    showProfileDialog = true
                                }
                                .padding(vertical = 10.dp, horizontal = 8.dp)
                        )
                    }
                },
                confirmButton = {}
            )
        }

        if (isTvLayout && showTvProfilePicker && !showProfileDialog) {
            TvProfileSelectorScreen(
                profiles = profilesState.profiles,
                activeProfileId = activeProfile.id,
                onSelectProfile = { id ->
                    scope.launch { shellViewModel.selectProfile(id) }
                },
                onManageProfiles = {
                    tvProfileCreateMode = false
                    showProfileDialog = true
                },
                onAddProfile = {
                    tvProfileCreateMode = true
                    showProfileDialog = true
                },
                onDismiss = { showTvProfilePicker = false }
            )
        }
    }

    if (showProviderSheet) {
        // PERF: only the provider list + selection, not the whole HomeUiState. While the sheet was
        // open every catalog row / trailer / hero update recomposed the full provider grid.
        val sheetSelection by remember(homeViewModel) {
            homeViewModel.uiState
                .map { it.providers to it.selectedProviderId }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(
            initialValue = homeViewModel.uiState.value.let { it.providers to it.selectedProviderId }
        )
        ProviderSelectorSheet(
            providers = sheetSelection.first,
            selectedProviderId = sheetSelection.second,
            onSelectProvider = { providerId ->
                homeViewModel.chooseProvider(providerId)
                showProviderSheet = false
            },
            onDismiss = { showProviderSheet = false }
        )
    }

    if (showProfileDialog) {
        if (isTvLayout) {
            TvProfileManagementScreen(
                profiles = profilesState.profiles,
                activeProfileId = activeProfile.id,
                startInCreateMode = tvProfileCreateMode,
                okHttpClient = shellViewModel.okHttpClient,
                onSelectProfile = { id ->
                    scope.launch { shellViewModel.selectProfile(id) }
                },
                onAddProfile = { name, colorHex, avatarUrl ->
                    scope.launch { shellViewModel.addProfile(name, colorHex, avatarUrl) }
                },
                onUpdateProfile = { id, name, colorHex, avatarUrl ->
                    scope.launch { shellViewModel.updateProfile(id, name, colorHex, avatarUrl) }
                },
                onDeleteProfile = { id ->
                    scope.launch { shellViewModel.deleteProfile(id) }
                },
                onDismiss = { showProfileDialog = false }
            )
        } else {
            ProfileManagementDialog(
                profiles = profilesState.profiles,
                activeProfileId = activeProfile.id,
                okHttpClient = shellViewModel.okHttpClient,
                onSelectProfile = { id ->
                    scope.launch { shellViewModel.selectProfile(id) }
                },
                onAddProfile = { name, colorHex, avatarUrl ->
                    scope.launch { shellViewModel.addProfile(name, colorHex, avatarUrl) }
                },
                onUpdateProfile = { id, name, colorHex, avatarUrl ->
                    scope.launch { shellViewModel.updateProfile(id, name, colorHex, avatarUrl) }
                },
                onDeleteProfile = { id ->
                    scope.launch { shellViewModel.deleteProfile(id) }
                },
                onDismiss = { showProfileDialog = false }
            )
        }
    }

    val shouldShowUpdateModal = appUpdateState is AppUpdateDownloadState.Available ||
        appUpdateState is AppUpdateDownloadState.Downloading ||
        appUpdateState is AppUpdateDownloadState.ReadyToInstall ||
        (showUpdateDialogManually && appUpdateState is AppUpdateDownloadState.Error)
    if (shouldShowUpdateModal) {
        InAppUpdateDialog(
            currentVersionName = shellViewModel.currentVersionName,
            updateState = appUpdateState,
            canInstallPackages = shellViewModel::canRequestPackageInstalls,
            createInstallPermissionIntent = shellViewModel::createInstallPermissionIntent,
            createApkInstallIntent = shellViewModel::createApkInstallIntent,
            onStartDownload = { release -> shellViewModel.downloadUpdate(release) },
            onDismissForVersion = { version ->
                showUpdateDialogManually = false
                shellViewModel.dismissUpdateForVersion(version)
            },
            onCloseDialog = {
                showUpdateDialogManually = false
                shellViewModel.resetUpdateState()
            }
        )
    }
}

@Composable
private fun AmbientCinemaBottomCapsuleDock(
    currentRoute: String?,
    isSearchRoute: Boolean,
    activeProfile: UserProfile,
    onSelectHome: () -> Unit,
    onSelectSearch: () -> Unit,
    onSelectProfile: () -> Unit,
    onSelectLibrary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val liquid = KestrelTheme.liquidGlass
    val mintActive = Color(0xFF2EE59D)
    val isHome = currentRoute == KestrelRoute.Home.route && !isSearchRoute
    val isLibrary = currentRoute == KestrelRoute.Library.route

    Row(
        modifier = modifier
            .width(308.dp)
            .height(64.dp)
            .clip(CircleShape)
            .then(
                if (liquid.enabled) {
                    Modifier.iosLiquidGlass(tokens = liquid, cornerRadius = 32.dp, elevated = true)
                } else {
                    Modifier
                        .background(Color(0xB8212A30))
                        .border(1.1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                }
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. Home (mint green icon inside frosted circle pill when active)
        Box(
            modifier = Modifier
                .size(width = 68.dp, height = 52.dp)
                .clip(CircleShape)
                .background(if (isHome) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                .clickable(onClick = onSelectHome),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isHome) Icons.Filled.Home else Icons.Outlined.Home,
                contentDescription = "Home",
                tint = if (isHome) mintActive else Color.White.copy(alpha = 0.72f),
                modifier = Modifier.size(26.dp)
            )
        }

        // 2. Search
        Box(
            modifier = Modifier
                .size(width = 62.dp, height = 52.dp)
                .clip(CircleShape)
                .background(if (isSearchRoute) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                .clickable(onClick = onSelectSearch),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = "Search",
                tint = if (isSearchRoute) mintActive else Color.White.copy(alpha = 0.72f),
                modifier = Modifier.size(25.dp)
            )
        }

        // 3. Profile Avatar (opens Switch Profile / Settings / Kestrel Plug)
        Box(
            modifier = Modifier
                .size(width = 62.dp, height = 52.dp)
                .clip(CircleShape)
                .clickable(onClick = onSelectProfile),
            contentAlignment = Alignment.Center
        ) {
            ProfileAvatarBadge(
                name = activeProfile.name,
                avatarUrl = activeProfile.avatarUrl,
                avatarColorHex = activeProfile.avatarColorHex,
                size = 34.dp,
                borderColor = Color.White.copy(alpha = 0.45f)
            )
        }

        // 4. Library / Subscriptions
        Box(
            modifier = Modifier
                .size(width = 62.dp, height = 52.dp)
                .clip(CircleShape)
                .background(if (isLibrary) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                .clickable(onClick = onSelectLibrary),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Subscriptions,
                contentDescription = "Library",
                tint = if (isLibrary) mintActive else Color.White.copy(alpha = 0.72f),
                modifier = Modifier.size(24.dp)
            )
        }
    }
}
