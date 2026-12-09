// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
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
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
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
import com.kestrel.core.designsystem.GlassDockItem
import com.kestrel.core.designsystem.GlassNavBar
import com.kestrel.core.designsystem.GlassNavItem
import com.kestrel.core.designsystem.HubBottomDock
import com.kestrel.core.designsystem.LiquidGlassDock
import com.kestrel.core.designsystem.kestrelScreenEnterTransition
import com.kestrel.core.designsystem.kestrelScreenExitTransition
import com.kestrel.core.designsystem.LiquidGlassUiConfig
import com.kestrel.core.designsystem.glassBackdropSource
import com.kestrel.core.designsystem.rememberGlassBackdrop
import com.kestrel.core.designsystem.HubNavTab
import com.kestrel.core.designsystem.HubTopBar
import com.kestrel.core.designsystem.KestrelGlassDock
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
import com.kestrel.feature.manga.NovelCatalogScreen
import com.kestrel.feature.manga.NovelDetailsScreen
import com.kestrel.feature.manga.NovelReaderScreen
import com.kestrel.feature.music.player.MusicPlaybackController
import com.kestrel.feature.music.ui.MusicMiniPlayerBar
import com.kestrel.feature.music.ui.MusicPlayerSheet
import com.kestrel.feature.music.ui.MusicScreen
import com.kestrel.feature.music.ui.TvMusicPlayerScreen
import com.kestrel.feature.player.PlayerScreen
import com.kestrel.feature.player.iptv.IptvManageScreen
import com.kestrel.feature.player.iptv.IptvPlayerScreen
import com.kestrel.feature.player.iptv.IptvScreen
import com.kestrel.feature.player.iptv.IptvViewModel
import com.kestrel.feature.player.iptv.TvIptvScreen
import com.kestrel.feature.search.SearchScreen
import com.kestrel.feature.settings.InAppUpdateDialog
import com.kestrel.feature.settings.SettingsDestination
import com.kestrel.feature.settings.SettingsScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.net.URLEncoder
import javax.inject.Inject

@HiltViewModel
class AppShellPreferencesViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val appUpdateRepository: AppUpdateRepository,
    private val okHttpClientLazy: dagger.Lazy<OkHttpClient>,
    val musicPlaybackController: MusicPlaybackController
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
    data object LiveTv : KestrelRoute("livetv", "Live TV", Icons.Outlined.LiveTv, Icons.Filled.LiveTv)
    data object Music : KestrelRoute("music", "Music", Icons.Outlined.MusicNote, Icons.Filled.MusicNote)
    data object Search : KestrelRoute(
        "search?providerId={providerId}&singleProvider={singleProvider}&query={query}",
        "Search",
        Icons.Outlined.Search,
        Icons.Filled.Search
    )
    data object Manga : KestrelRoute("manga", "Manga", Icons.Outlined.AutoStories, Icons.Filled.AutoStories)
    data object Novels : KestrelRoute("novels", "Novels", Icons.Outlined.MenuBook, Icons.Filled.MenuBook)
    data object Library : KestrelRoute("library", "Library", Icons.Outlined.Bookmarks, Icons.Filled.Bookmarks)
    data object Settings : KestrelRoute("settings", "Settings", Icons.Outlined.Settings, Icons.Filled.Settings)
}

private val ClassicTopLevelRoutes = listOf(
    KestrelRoute.Home,
    KestrelRoute.LiveTv,
    KestrelRoute.Music,
    KestrelRoute.Search,
    KestrelRoute.Manga,
    KestrelRoute.Novels,
    KestrelRoute.Library,
    KestrelRoute.Settings
)

private fun iptvPlayerRoute(channelId: String): String =
    "iptv_player?channelId=${URLEncoder.encode(channelId, "UTF-8")}"

private fun searchRoute(
    providerId: String? = null,
    singleProvider: Boolean = false,
    query: String? = null
): String {
    val encoded = URLEncoder.encode(providerId.orEmpty(), "UTF-8")
    val encodedQuery = URLEncoder.encode(query.orEmpty(), "UTF-8")
    return "search?providerId=$encoded&singleProvider=$singleProvider&query=$encodedQuery"
}

private fun detailsRoute(providerId: String, url: String, resume: Boolean = false): String =
    "details?providerId=${URLEncoder.encode(providerId, "UTF-8")}&url=${URLEncoder.encode(url, "UTF-8")}&resume=$resume"

private fun mangaDetailsRoute(extensionId: String, sourceId: String, mangaUrl: String): String =
    "manga_details?extensionId=${URLEncoder.encode(extensionId, "UTF-8")}&sourceId=${URLEncoder.encode(sourceId, "UTF-8")}&mangaUrl=${URLEncoder.encode(mangaUrl, "UTF-8")}"

private fun mangaReaderRoute(extensionId: String, sourceId: String, mangaUrl: String, chapterUrl: String): String =
    "manga_reader?extensionId=${URLEncoder.encode(extensionId, "UTF-8")}&sourceId=${URLEncoder.encode(sourceId, "UTF-8")}&mangaUrl=${URLEncoder.encode(mangaUrl, "UTF-8")}&chapterUrl=${URLEncoder.encode(chapterUrl, "UTF-8")}"

private fun novelDetailsRoute(extensionId: String, sourceId: String, novelUrl: String): String =
    "novel_details?extensionId=${URLEncoder.encode(extensionId, "UTF-8")}&sourceId=${URLEncoder.encode(sourceId, "UTF-8")}&novelUrl=${URLEncoder.encode(novelUrl, "UTF-8")}"

private fun novelReaderRoute(extensionId: String, sourceId: String, novelUrl: String, chapterUrl: String): String =
    "novel_reader?extensionId=${URLEncoder.encode(extensionId, "UTF-8")}&sourceId=${URLEncoder.encode(sourceId, "UTF-8")}&novelUrl=${URLEncoder.encode(novelUrl, "UTF-8")}&chapterUrl=${URLEncoder.encode(chapterUrl, "UTF-8")}"

@Composable
fun KestrelAppShell(
    pendingNavTarget: String? = null,
    onConsumeNavTarget: () -> Unit = {},
    shellViewModel: AppShellPreferencesViewModel = hiltViewModel(),
    homeViewModel: HomeViewModel = hiltViewModel(),
    libraryViewModel: LibraryViewModel = hiltViewModel()
) {
    val musicController = shellViewModel.musicPlaybackController
    val musicPlayerState by musicController.state.collectAsStateWithLifecycle()
    val musicLyricsState by musicController.lyrics.collectAsStateWithLifecycle()
    val isMusicExpanded by musicController.isPlayerSheetExpanded.collectAsStateWithLifecycle()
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
    val isSpotlightSimple = !isTvLayout && !useAmbientCinemaUi &&
        customize.uiLayoutMode == UiLayoutMode.SPOTLIGHT_SIMPLE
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
        // Defer update check so cold start stays zero-lag.
        kotlinx.coroutines.delay(2_500L)
        shellViewModel.checkForUpdates(manual = false)
    }

    val isSearchRoute = currentRoute?.startsWith("search") == true
    val isTopLevelModern = isSearchRoute || currentRoute in setOf(
        KestrelRoute.Home.route,
        KestrelRoute.LiveTv.route,
        KestrelRoute.Music.route,
        KestrelRoute.Library.route,
        KestrelRoute.Manga.route,
        KestrelRoute.Novels.route
    )

    // Floating hub top bar only on Modern Hub (Spotlight Simple & App UI Editor Studio render their own integrated top bar).
    val showModernTopBar = !isTvLayout && !useAmbientCinemaUi &&
        !customize.studio.enabled &&
        customize.uiLayoutMode == UiLayoutMode.MODERN_HUB &&
        currentRoute == KestrelRoute.Home.route

    // ---- Liquid Glass UI (App Customize -> Liquid Glass UI): glass nav bar, shrinks on scroll ----
    val liquidUiActive = !isTvLayout && customize.liquidGlassUiEnabled
    val liquidDockVisible = liquidUiActive &&
        (isTopLevelModern || currentRoute == KestrelRoute.Settings.route)
    val liquidGlassConfig = remember(customize.liquidGlassBlurPercent) {
        LiquidGlassUiConfig(enabled = true, blurPercent = customize.liquidGlassBlurPercent)
    }
    val liquidBackdrop = rememberGlassBackdrop(preBlurred = false)
    var liquidDockShrunk by remember { mutableStateOf(false) }
    val liquidScrollConnection = remember {
        object : NestedScrollConnection {
            private var travelled = 0f

            private fun handleVerticalDelta(dy: Float, dx: Float) {
                if (dy == 0f || abs(dy) < abs(dx)) return
                // Finger moving up (catalog list scrolls down) => dy < 0 => shrink & drop lower.
                // Finger moving down (catalog list scrolls up) => dy > 0 => expand back big.
                if ((dy < 0f) != (travelled < 0f)) travelled = 0f
                travelled += dy
                if (travelled < -28f && !liquidDockShrunk) {
                    liquidDockShrunk = true
                } else if (travelled > 14f && liquidDockShrunk) {
                    liquidDockShrunk = false
                }
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                handleVerticalDelta(available.y, available.x)
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (consumed.y != 0f) {
                    handleVerticalDelta(consumed.y, consumed.x)
                }
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(currentRoute, liquidDockVisible) { liquidDockShrunk = false }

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

    // Bottom dock tabs including dedicated Live TV and Novels tabs
    val hubTabs = remember {
        listOf(
            HubNavTab("all", "Home", Icons.Outlined.Home),
            HubNavTab("movies", "Movies", Icons.Outlined.Movie),
            HubNavTab("series", "Series", Icons.Outlined.Tv),
            HubNavTab("livetv", "Live TV", Icons.Outlined.LiveTv),
            HubNavTab("music", "Music", Icons.Outlined.MusicNote),
            HubNavTab("manga", "Manga", Icons.Outlined.AutoStories),
            HubNavTab("novels", "Novels", Icons.Outlined.MenuBook),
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
                    if (isTvLayout) fadeIn(animationSpec = tween(70))
                    else kestrelScreenEnterTransition()
                },
                exitTransition = {
                    if (isTvLayout) fadeOut(animationSpec = tween(55))
                    else kestrelScreenExitTransition()
                },
                popEnterTransition = {
                    if (isTvLayout) fadeIn(animationSpec = tween(70))
                    else kestrelScreenEnterTransition()
                },
                popExitTransition = {
                    if (isTvLayout) fadeOut(animationSpec = tween(55))
                    else kestrelScreenExitTransition()
                },
                modifier = Modifier.fillMaxSize()
            ) {
                composable(KestrelRoute.Home.route) {
                    val libraryState = libraryViewModel.uiState.collectAsStateWithLifecycle().value
                    HomeScreen(
                        feedFilter = if (customize.uiLayoutMode != UiLayoutMode.CLASSIC_KESTREL) modernFeedTab else HomeFeedFilter.ALL,
                        customizeSettings = customize,
                        continueWatching = libraryState?.continueWatching.orEmpty(),
                        watchlist = libraryState?.favorites.orEmpty(),
                        activeProfileName = activeProfile.name,
                        useAmbientCinemaUi = useAmbientCinemaUi,
                        onSelectFeedFilter = { filter -> modernFeedTab = filter },
                        onOpenSearch = { navigateToTopTab(searchRoute()) },
                        onOpenNotifications = { openSettingsAt(SettingsDestination.NOTIFICATIONS) },
                        onOpenSettings = { openSettingsAt(SettingsDestination.HUB) },
                        onOpenProviders = { showProviderSheet = true },
                        onOpenExtensions = { openSettingsAt(SettingsDestination.REPO_INSTALLS) },
                        onOpenMedia = { media -> navController.navigate(detailsRoute(media.providerId, media.url)) },
                        onResumeMedia = { media ->
                            navController.navigate(detailsRoute(media.providerId, media.url, resume = true))
                        },
                        viewModel = homeViewModel
                    )
                }

                composable(
                    route = KestrelRoute.Search.route,
                    arguments = listOf(
                        navArgument("providerId") { type = NavType.StringType; defaultValue = "" },
                        navArgument("singleProvider") { type = NavType.BoolType; defaultValue = false },
                        navArgument("query") { type = NavType.StringType; defaultValue = "" }
                    )
                ) { entry ->
                    val argProviderId = entry.arguments?.getString("providerId").orEmpty().ifBlank { null }
                    val argSingle = entry.arguments?.getBoolean("singleProvider") ?: false
                    val argQuery = entry.arguments?.getString("query").orEmpty().ifBlank { null }
                    SearchScreen(
                        singleProviderMode = argSingle,
                        initialProviderId = argProviderId,
                        initialQuery = argQuery,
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

                // Dedicated Novel Reader Catalog Tab
                composable(KestrelRoute.Novels.route) {
                    NovelCatalogScreen(
                        onOpenNovelSources = { openSettingsAt(SettingsDestination.MANGA_SOURCE) },
                        onOpenNovel = { novel ->
                            navController.navigate(novelDetailsRoute(novel.extensionId, novel.sourceId, novel.url))
                        },
                        onContinueChapter = { extId, srcId, nUrl, chUrl ->
                            navController.navigate(novelReaderRoute(extId, srcId, nUrl, chUrl))
                        }
                    )
                }

                composable(KestrelRoute.LiveTv.route) {
                    val iptvViewModel: IptvViewModel = hiltViewModel()
                    if (isTvLayout) {
                        TvIptvScreen(
                            viewModel = iptvViewModel,
                            onOpenChannel = { chId -> navController.navigate(iptvPlayerRoute(chId)) },
                            onOpenManage = { navController.navigate("iptv_manage") }
                        )
                    } else {
                        IptvScreen(
                            viewModel = iptvViewModel,
                            onOpenChannel = { chId -> navController.navigate(iptvPlayerRoute(chId)) },
                            onOpenManage = { navController.navigate("iptv_manage") }
                        )
                    }
                }

                composable(KestrelRoute.Music.route) {
                    MusicScreen(appDeviceMode = customize.appDeviceMode)
                }

                composable(KestrelRoute.Library.route) {
                    LibraryScreen(
                        onOpenEntry = { entry -> navController.navigate(detailsRoute(entry.providerId, entry.url)) },
                        onOpenExtensions = { openSettingsAt(SettingsDestination.REPO_INSTALLS) },
                        onPlayOffline = { navController.navigate("player") },
                        onPlayOfflineMusic = { task -> musicController.playOfflineDownload(task) },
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
                        onOpenMediaDetails = { pId, mUrl -> navController.navigate(detailsRoute(pId, mUrl)) },
                        onOpenSearchForPick = { query -> navigateToTopTab(searchRoute(query = query)) }
                    )
                }

                composable(
                    route = "details?providerId={providerId}&url={url}&resume={resume}",
                    arguments = listOf(
                        navArgument("providerId") { type = NavType.StringType; defaultValue = "" },
                        navArgument("url") { type = NavType.StringType; defaultValue = "" },
                        navArgument("resume") { type = NavType.BoolType; defaultValue = false }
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
                    route = "novel_details?extensionId={extensionId}&sourceId={sourceId}&novelUrl={novelUrl}",
                    arguments = listOf(
                        navArgument("extensionId") { type = NavType.StringType; defaultValue = "" },
                        navArgument("sourceId") { type = NavType.StringType; defaultValue = "" },
                        navArgument("novelUrl") { type = NavType.StringType; defaultValue = "" }
                    )
                ) {
                    NovelDetailsScreen(
                        onBack = { navController.popBackStack() },
                        onReadChapter = { extId, srcId, nUrl, chUrl ->
                            navController.navigate(novelReaderRoute(extId, srcId, nUrl, chUrl))
                        }
                    )
                }

                composable(
                    route = "novel_reader?extensionId={extensionId}&sourceId={sourceId}&novelUrl={novelUrl}&chapterUrl={chapterUrl}",
                    arguments = listOf(
                        navArgument("extensionId") { type = NavType.StringType; defaultValue = "" },
                        navArgument("sourceId") { type = NavType.StringType; defaultValue = "" },
                        navArgument("novelUrl") { type = NavType.StringType; defaultValue = "" },
                        navArgument("chapterUrl") { type = NavType.StringType; defaultValue = "" }
                    )
                ) {
                    NovelReaderScreen(
                        onBack = { navController.popBackStack() }
                    )
                }

                composable("iptv_manage") {
                    val iptvViewModel: IptvViewModel = hiltViewModel()
                    IptvManageScreen(
                        viewModel = iptvViewModel,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = "iptv_player?channelId={channelId}",
                    arguments = listOf(
                        navArgument("channelId") { type = NavType.StringType; defaultValue = "" }
                    ),
                    enterTransition = {
                        if (isTvLayout) EnterTransition.None else fadeIn(animationSpec = tween(180))
                    },
                    exitTransition = {
                        if (isTvLayout) ExitTransition.None else fadeOut(animationSpec = tween(150))
                    }
                ) { entry ->
                    val iptvViewModel: IptvViewModel = hiltViewModel()
                    val channelId = entry.arguments?.getString("channelId").orEmpty()
                    IptvPlayerScreen(
                        initialChannelId = channelId,
                        viewModel = iptvViewModel,
                        appDeviceMode = customize.appDeviceMode,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = "player",
                    enterTransition = {
                        if (isTvLayout) EnterTransition.None else fadeIn(animationSpec = tween(200))
                    },
                    exitTransition = {
                        if (isTvLayout) ExitTransition.None else fadeOut(animationSpec = tween(160))
                    },
                    popEnterTransition = {
                        if (isTvLayout) EnterTransition.None else fadeIn(animationSpec = tween(200))
                    },
                    popExitTransition = {
                        if (isTvLayout) ExitTransition.None else fadeOut(animationSpec = tween(160))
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
                modifier = Modifier.tvBlockFocus(showTvProfilePicker || showProfileDialog || isMusicExpanded),
                content = navHostContent
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (liquidUiActive) Modifier.nestedScroll(liquidScrollConnection) else Modifier
                    )
                    .glassBackdropSource(backdrop = liquidBackdrop, enabled = liquidDockVisible, bottomStripDp = 96.dp)
            ) {
                navHostContent()
            }
        }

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

        if (liquidDockVisible) {
            val liquidAvatarUrl = activeProfile.avatarUrl?.takeIf { it.isNotBlank() }
            val liquidItems = remember(liquidAvatarUrl) {
                listOf(
                    GlassDockItem("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
                    GlassDockItem("livetv", "Live TV", Icons.Outlined.LiveTv, Icons.Filled.LiveTv),
                    GlassDockItem("music", "Music", Icons.Outlined.MusicNote, Icons.Filled.MusicNote),
                    GlassDockItem("manga", "Manga", Icons.Outlined.AutoStories, Icons.Filled.AutoStories),
                    GlassDockItem("novels", "Novels", Icons.Outlined.MenuBook, Icons.Filled.MenuBook),
                    GlassDockItem("library", "Library", Icons.Outlined.Subscriptions, Icons.Filled.Subscriptions),
                    GlassDockItem(
                        id = "profile_settings",
                        label = if (liquidAvatarUrl != null) "Profile" else "Settings",
                        icon = Icons.Outlined.Settings,
                        selectedIcon = Icons.Filled.Settings,
                        profileAvatarUrl = liquidAvatarUrl
                    )
                )
            }
            val liquidSelectedIndex = when {
                isSearchRoute -> -1
                currentRoute == KestrelRoute.Home.route -> 0
                currentRoute == KestrelRoute.LiveTv.route -> 1
                currentRoute == KestrelRoute.Music.route -> 2
                currentRoute == KestrelRoute.Manga.route -> 3
                currentRoute == KestrelRoute.Novels.route -> 4
                currentRoute == KestrelRoute.Library.route -> 5
                currentRoute == KestrelRoute.Settings.route -> 6
                else -> -1
            }
            LiquidGlassDock(
                items = liquidItems,
                selectedIndex = liquidSelectedIndex,
                onSelect = { index ->
                    when (index) {
                        0 -> navigateToTopTab(KestrelRoute.Home.route)
                        1 -> navigateToTopTab(KestrelRoute.LiveTv.route)
                        2 -> navigateToTopTab(KestrelRoute.Music.route)
                        3 -> navigateToTopTab(KestrelRoute.Manga.route)
                        4 -> navigateToTopTab(KestrelRoute.Novels.route)
                        5 -> navigateToTopTab(KestrelRoute.Library.route)
                        6 -> openSettingsAt(SettingsDestination.HUB)
                    }
                },
                shrunk = liquidDockShrunk,
                backdrop = liquidBackdrop,
                config = liquidGlassConfig,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            )
        } else if (useAmbientCinemaUi && isTopLevelModern) {
            AmbientCinemaBottomCapsuleDock(
                currentRoute = currentRoute,
                isSearchRoute = isSearchRoute,
                activeProfile = activeProfile,
                onSelectHome = { navigateToTopTab(KestrelRoute.Home.route) },
                onSelectSearch = { navigateToTopTab(searchRoute(providerId = null, singleProvider = false)) },
                onSelectLibrary = { navigateToTopTab(KestrelRoute.Library.route) },
                onSelectMusic = { navigateToTopTab(KestrelRoute.Music.route) },
                onSelectLiveTv = { navigateToTopTab(KestrelRoute.LiveTv.route) },
                onSelectProfile = { showAmbientProfileMenu = true },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp)
            )
        } else if (isSpotlightSimple && isTopLevelModern) {
            // Liquid-glass floating dock with Live TV, Music, Manga, Novels, Settings, Library and sliding glass lens.
            val profileAvatarUrl = activeProfile.avatarUrl?.takeIf { it.isNotBlank() }
            val dockItems = remember(profileAvatarUrl, activeProfile.name) {
                listOf(
                    GlassDockItem("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
                    GlassDockItem("livetv", "Live TV", Icons.Outlined.LiveTv, Icons.Filled.LiveTv),
                    GlassDockItem("music", "Music", Icons.Outlined.MusicNote, Icons.Filled.MusicNote),
                    GlassDockItem("manga", "Manga", Icons.Outlined.AutoStories, Icons.Filled.AutoStories),
                    GlassDockItem("novels", "Novels", Icons.Outlined.MenuBook, Icons.Filled.MenuBook),
                    GlassDockItem("library", "Library", Icons.Outlined.Subscriptions, Icons.Filled.Subscriptions),
                    // Profile slot opens Settings: shows user's profile icon if set, else default Settings icon
                    GlassDockItem(
                        id = "profile_settings",
                        label = if (profileAvatarUrl != null) activeProfile.name else "Settings",
                        icon = Icons.Outlined.Settings,
                        selectedIcon = Icons.Filled.Settings,
                        profileAvatarUrl = profileAvatarUrl
                    )
                )
            }
            val dockSelectedIndex = when {
                isSearchRoute -> -1
                currentRoute == KestrelRoute.Home.route -> 0
                currentRoute == KestrelRoute.LiveTv.route -> 1
                currentRoute == KestrelRoute.Music.route -> 2
                currentRoute == KestrelRoute.Manga.route -> 3
                currentRoute == KestrelRoute.Novels.route -> 4
                currentRoute == KestrelRoute.Library.route -> 5
                currentRoute == KestrelRoute.Settings.route -> 6
                else -> -1
            }
            KestrelGlassDock(
                items = dockItems,
                selectedIndex = dockSelectedIndex,
                onSelect = { index ->
                    when (index) {
                        0 -> navigateToTopTab(KestrelRoute.Home.route)
                        1 -> navigateToTopTab(KestrelRoute.LiveTv.route)
                        2 -> navigateToTopTab(KestrelRoute.Music.route)
                        3 -> navigateToTopTab(KestrelRoute.Manga.route)
                        4 -> navigateToTopTab(KestrelRoute.Novels.route)
                        5 -> navigateToTopTab(KestrelRoute.Library.route)
                        6 -> openSettingsAt(SettingsDestination.HUB)
                    }
                },
                dockHeightDp = if (customize.studio.enabled) customize.studio.dockHeightDp else 64,
                dockCornerRadiusDp = if (customize.studio.enabled) customize.studio.dockCornerRadiusDp else 32,
                dockCompactMode = customize.studio.enabled && customize.studio.dockCompactMode,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp)
            )
        } else if (!isTvLayout && customize.uiLayoutMode == UiLayoutMode.MODERN_HUB && isTopLevelModern) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (customize.showProviderButton && currentRoute == KestrelRoute.Home.route && shellProviders.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .then(
                                if (liquid.enabled) {
                                    Modifier.iosLiquidGlass(tokens = liquid, cornerRadius = 50.dp, elevated = true)
                                } else {
                                    Modifier
                                        .background(colors.surfaceLow.copy(alpha = 0.94f))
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
                    KestrelRoute.LiveTv.route -> "livetv"
                    KestrelRoute.Music.route -> "music"
                    KestrelRoute.Library.route -> "library"
                    KestrelRoute.Manga.route -> "manga"
                    KestrelRoute.Novels.route -> "novels"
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
                            "livetv" -> navigateToTopTab(KestrelRoute.LiveTv.route)
                            "music" -> navigateToTopTab(KestrelRoute.Music.route)
                            "library" -> navigateToTopTab(KestrelRoute.Library.route)
                            "manga" -> navigateToTopTab(KestrelRoute.Manga.route)
                            "novels" -> navigateToTopTab(KestrelRoute.Novels.route)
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
            val profileAvatarUrl = activeProfile.avatarUrl?.takeIf { it.isNotBlank() }
            val navItems = remember(profileAvatarUrl, activeProfile.name) {
                ClassicTopLevelRoutes.map { route ->
                    if (route == KestrelRoute.Settings) {
                        GlassNavItem(
                            label = if (profileAvatarUrl != null) "Profile" else "Settings",
                            icon = Icons.Outlined.Settings,
                            selectedIcon = Icons.Filled.Settings,
                            profileAvatarUrl = profileAvatarUrl
                        )
                    } else {
                        GlassNavItem(route.label, route.icon, route.selectedIcon)
                    }
                }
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
                            color = colors.accent,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    showAmbientProfileMenu = false
                                    openSettingsAt(SettingsDestination.KESTREL_PLUG)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                        Text(
                            text = "Switch Profile",
                            color = colors.textPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    showAmbientProfileMenu = false
                                    showProfileDialog = true
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                        Text(
                            text = "Settings",
                            color = colors.textPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    showAmbientProfileMenu = false
                                    openSettingsAt(SettingsDestination.HUB)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { showAmbientProfileMenu = false }) {
                        Text("Close", color = colors.textSecondary)
                    }
                }
            )
        }

        if (showTvProfilePicker) {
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

        if (showProviderSheet) {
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
                    onSelectProfile = { id -> scope.launch { shellViewModel.selectProfile(id) } },
                    onAddProfile = { name, colorHex, avatarUrl ->
                        scope.launch { shellViewModel.addProfile(name, colorHex, avatarUrl) }
                    },
                    onUpdateProfile = { id, name, colorHex, avatarUrl ->
                        scope.launch { shellViewModel.updateProfile(id, name, colorHex, avatarUrl) }
                    },
                    onDeleteProfile = { id -> scope.launch { shellViewModel.deleteProfile(id) } },
                    onDismiss = { showProfileDialog = false }
                )
            } else {
                ProfileManagementDialog(
                    profiles = profilesState.profiles,
                    activeProfileId = activeProfile.id,
                    okHttpClient = shellViewModel.okHttpClient,
                    onSelectProfile = { id -> scope.launch { shellViewModel.selectProfile(id) } },
                    onAddProfile = { name, colorHex, avatarUrl ->
                        scope.launch { shellViewModel.addProfile(name, colorHex, avatarUrl) }
                    },
                    onUpdateProfile = { id, name, colorHex, avatarUrl ->
                        scope.launch { shellViewModel.updateProfile(id, name, colorHex, avatarUrl) }
                    },
                    onDeleteProfile = { id -> scope.launch { shellViewModel.deleteProfile(id) } },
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

        val inFullscreenVideoRoute = currentRoute == "player" || currentRoute?.startsWith("iptv_player") == true
        if (!isTvLayout && musicPlayerState.currentTrack != null && !isMusicExpanded && !inFullscreenVideoRoute) {
            val hasBottomDock = liquidDockVisible ||
                (useAmbientCinemaUi && isTopLevelModern) ||
                (isSpotlightSimple && isTopLevelModern) ||
                (customize.uiLayoutMode == UiLayoutMode.MODERN_HUB && isTopLevelModern) ||
                (customize.uiLayoutMode == UiLayoutMode.CLASSIC_KESTREL && classicSelectedIndex >= 0)
            val hasProviderChipAboveDock = !useAmbientCinemaUi && !isSpotlightSimple &&
                customize.uiLayoutMode == UiLayoutMode.MODERN_HUB &&
                customize.showProviderButton &&
                currentRoute == KestrelRoute.Home.route &&
                shellProviders.isNotEmpty()
            val miniPlayerBottomPad = when {
                hasProviderChipAboveDock -> 132.dp
                hasBottomDock -> 90.dp
                else -> 16.dp
            }
            MusicMiniPlayerBar(
                state = musicPlayerState,
                onExpand = { musicController.openPlayerOverlay() },
                onTogglePlayPause = { musicController.togglePlayPause() },
                onSkipNext = { musicController.skipNext() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = miniPlayerBottomPad)
            )
        }

        if (isMusicExpanded && musicPlayerState.currentTrack != null) {
            if (isTvLayout) {
                TvMusicPlayerScreen(
                    controller = musicController,
                    playerState = musicPlayerState,
                    lyricsState = musicLyricsState,
                    onDismiss = { musicController.closePlayerOverlay() }
                )
            } else {
                MusicPlayerSheet(
                    controller = musicController,
                    playerState = musicPlayerState,
                    lyricsState = musicLyricsState,
                    onDismiss = { musicController.closePlayerOverlay() }
                )
            }
        }
    }
}

@Composable
private fun AmbientCinemaBottomCapsuleDock(
    currentRoute: String?,
    isSearchRoute: Boolean,
    activeProfile: UserProfile,
    onSelectHome: () -> Unit,
    onSelectSearch: () -> Unit,
    onSelectLibrary: () -> Unit,
    onSelectMusic: () -> Unit,
    onSelectLiveTv: () -> Unit,
    onSelectProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val liquid = KestrelTheme.liquidGlass
    val colors = KestrelTheme.colors
    val density = LocalDensity.current

    val selectedIndex = when {
        isSearchRoute -> 1
        currentRoute == KestrelRoute.Library.route -> 2
        currentRoute == KestrelRoute.Music.route -> 3
        currentRoute == KestrelRoute.LiveTv.route -> 4
        currentRoute == KestrelRoute.Home.route -> 0
        else -> -1
    }

    BoxWithConstraints(
        modifier = modifier
            .padding(horizontal = 14.dp)
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .height(66.dp)
            .clip(CircleShape)
            .then(
                if (liquid.enabled) {
                    Modifier.iosLiquidGlass(tokens = liquid, cornerRadius = 33.dp, elevated = true)
                } else {
                    Modifier
                        .background(Color(0xCC181B20))
                        .border(1.1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                }
            )
    ) {
        val barWidthPx = with(density) { maxWidth.toPx() }
        val padPx = with(density) { 4.dp.toPx() }
        val insetPx = with(density) { 2.dp.toPx() }
        val slotCount = 6
        val slotPx = ((barWidthPx - padPx * 2f) / slotCount).coerceAtLeast(1f)

        val lensLeft = remember { Animatable(0f) }
        val lensRight = remember { Animatable(0f) }
        var placed by remember { mutableStateOf(false) }
        val lensAlpha by animateFloatAsState(
            targetValue = if (selectedIndex in 0 until slotCount) 1f else 0f,
            animationSpec = tween(durationMillis = 150),
            label = "ambientLensAlpha"
        )

        LaunchedEffect(selectedIndex, slotPx) {
            if (selectedIndex !in 0 until slotCount) return@LaunchedEffect
            val targetLeft = padPx + selectedIndex * slotPx + insetPx
            val targetRight = padPx + (selectedIndex + 1) * slotPx - insetPx
            if (!placed) {
                lensLeft.snapTo(targetLeft)
                lensRight.snapTo(targetRight)
                placed = true
                return@LaunchedEffect
            }
            val movingRight = targetLeft > lensLeft.value
            val fast = spring<Float>(dampingRatio = 0.80f, stiffness = 1150f)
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
                    val restW = (slotPx - insetPx * 2f).coerceAtLeast(1f)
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
                                colors.accent.copy(alpha = 0.16f * a),
                                Color.White.copy(alpha = 0.14f * a)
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
                                Color.White.copy(alpha = 0.28f * a),
                                Color.White.copy(alpha = 0.18f * a)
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
            AmbientDockSlot(
                label = "Home",
                icon = if (selectedIndex == 0) Icons.Filled.Home else Icons.Outlined.Home,
                selected = selectedIndex == 0,
                modifier = Modifier.weight(1f),
                onClick = onSelectHome
            )
            AmbientDockSlot(
                label = "Search",
                icon = if (selectedIndex == 1) Icons.Filled.Search else Icons.Outlined.Search,
                selected = selectedIndex == 1,
                modifier = Modifier.weight(1f),
                onClick = onSelectSearch
            )
            AmbientDockSlot(
                label = "Library",
                icon = if (selectedIndex == 2) Icons.Filled.Subscriptions else Icons.Outlined.Subscriptions,
                selected = selectedIndex == 2,
                modifier = Modifier.weight(1f),
                onClick = onSelectLibrary
            )
            AmbientDockSlot(
                label = "Music",
                icon = if (selectedIndex == 3) Icons.Filled.MusicNote else Icons.Outlined.MusicNote,
                selected = selectedIndex == 3,
                modifier = Modifier.weight(1f),
                onClick = onSelectMusic
            )
            AmbientDockSlot(
                label = "Live TV",
                icon = if (selectedIndex == 4) Icons.Filled.LiveTv else Icons.Outlined.LiveTv,
                selected = selectedIndex == 4,
                modifier = Modifier.weight(1f),
                onClick = onSelectLiveTv
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onSelectProfile
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                ProfileAvatarBadge(
                    name = activeProfile.name,
                    avatarUrl = activeProfile.avatarUrl,
                    avatarColorHex = activeProfile.avatarColorHex,
                    size = 24.dp,
                    borderColor = Color.White.copy(alpha = 0.55f)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Profile",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun AmbientDockSlot(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
