// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import com.kestrel.core.designsystem.KestrelPlugAmbientBackground
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.LiquidGlassUiConfig
import com.kestrel.core.designsystem.LocalGlassBackdrop
import com.kestrel.core.designsystem.LocalLiquidGlassUi
import com.kestrel.core.designsystem.glassBackdropSource
import com.kestrel.core.designsystem.liquidGlassSurface
import com.kestrel.core.designsystem.posterReveal
import com.kestrel.core.designsystem.rememberGlassBackdrop
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.material.icons.outlined.Palette
import android.annotation.SuppressLint
import android.os.Message
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.SwipeVertical
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import com.kestrel.core.designsystem.WithoutPlatformOverscroll
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.DesignServices
import androidx.compose.material.icons.outlined.DisplaySettings
import androidx.compose.material.icons.outlined.Group
import com.kestrel.core.designsystem.CrystalGlassAmbientBackdrop
import com.kestrel.core.designsystem.kestrelCrystalGlass
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.VolumeUp
import com.kestrel.domain.model.DefaultPlaybackQuality
import com.kestrel.domain.model.PlayerCustomizationSettings
import com.kestrel.domain.model.PlayerIconSlot
import com.kestrel.domain.model.PreferredAudioLanguage
import com.kestrel.core.designsystem.kestrelSettingsGlass
import com.kestrel.core.designsystem.rememberKestrelFling
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.iosLiquidGlass
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import androidx.compose.material.icons.outlined.DashboardCustomize
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.domain.model.MangaExtensionInstallState
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaRepoConfig
import com.kestrel.domain.model.PlaybackStartMode
import com.kestrel.domain.model.PlayerOrientationMode
import com.kestrel.domain.model.PluginInstallState
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.ProviderSettingField
import com.kestrel.domain.model.ProviderSettingType
import com.kestrel.domain.model.ProviderSettingsUiTarget
import com.kestrel.domain.model.RepoConfig
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ServerSearchSettings
import com.kestrel.domain.model.UiLayoutMode
import com.kestrel.domain.model.UserProfile
import java.net.URLDecoder
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class SettingsDestination {
    HUB,
    APP_LAYOUT,
    APP_CUSTOMIZE,
    APP_UI_EDITOR_STUDIO,
    APP_APPEARANCE,
    KESTREL_PLUG,
    ADDONS,
    PLUGINS,
    REPO_INSTALLS,
    REPO_DETAIL,
    PLUGIN_DOWNLOAD,
    MANGA_NOVEL_HUB,
    MANGA_NOVEL_REPO_DETAIL,
    MANGA_SOURCE,
    MANGA_REPO_DETAIL,
    NOVEL_SOURCE,
    NOVEL_REPO_DETAIL,
    SERVERS,
    UNIVERSAL_SCRAPER,
    PLAYER,
    PLAYER_CUSTOMIZATION,
    ICON_CREATOR_STUDIO,
    WATCH_PARTY,
    NOTIFICATIONS,
    BROWSE_REPOSITORY,
    HOME_SERVERS,
    INTEGRATIONS_AUTH,
    AI_CURATOR
}

private data class SettingsSearchEntry(
    val title: String,
    val breadcrumb: String,
    val keywords: String,
    val icon: ImageVector,
    val destination: SettingsDestination
)

private val OledBlack: Color @Composable get() = KestrelTheme.colors.canvas
private val CardSurface: Color @Composable get() = KestrelTheme.colors.surfaceLow
private val InputSurface: Color @Composable get() = KestrelTheme.colors.surface
private val DividerLine: Color @Composable get() = KestrelTheme.colors.borderSubtle
private val CrimsonAccent: Color @Composable get() = KestrelTheme.colors.accent
private val OnCrimson: Color @Composable get() = KestrelTheme.colors.onAccent
private val CrimsonIconBg: Color @Composable get() = KestrelTheme.colors.accentDim
private val CrimsonMutedButton: Color @Composable get() = KestrelTheme.colors.accent.copy(alpha = 0.28f)
private val PillSurface: Color @Composable get() = KestrelTheme.colors.surfaceHigh
private val AddonBlue = Color(0xFF60A5FA)
private val PluginGreen = Color(0xFF4ADE80)
private val InkPrimary: Color @Composable get() = KestrelTheme.colors.textPrimary
private val InkSecondary: Color @Composable get() = KestrelTheme.colors.textSecondary
private val InkMuted: Color @Composable get() = KestrelTheme.colors.textMuted

@Composable
fun SettingsScreen(
    initialDestination: SettingsDestination? = null,
    navigationNonce: Int = 0,
    onExitSettings: () -> Unit = {},
    activeProfile: UserProfile? = null,
    onSwitchProfile: () -> Unit = {},
    initialRepoDetailId: String? = null,
    onOpenAppUpdateDialog: () -> Unit = {},
    onOpenMediaDetails: (String, String) -> Unit = { _, _ -> },
    onOpenSearchForPick: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isTvLayout = rememberIsTvLayout(state.appCustomize.appDeviceMode)
    val mangaSummaryCounts by viewModel.mangaSummaryCounts.collectAsStateWithLifecycle()
    val mangaRepoCount = mangaSummaryCounts.first
    val mangaInstalledCount = mangaSummaryCounts.second
    val backStack = remember { mutableStateListOf(SettingsDestination.HUB) }
    var activePickerFamily by remember { mutableStateOf<RepoType?>(null) }
    var studioTargetSlot by remember { mutableStateOf(PlayerIconSlot.PLAY) }
    val playerCustomization by viewModel.playerCustomization.collectAsStateWithLifecycle()
    val watchPartyState by viewModel.watchPartyState.collectAsStateWithLifecycle()
    val watchPartyRelayUrl by viewModel.watchPartyRelayUrl.collectAsStateWithLifecycle()

    LaunchedEffect(navigationNonce, initialDestination, initialRepoDetailId) {
        if (initialRepoDetailId != null) {
            viewModel.selectRepoDetail(initialRepoDetailId)
        }
        if (navigationNonce > 0 && initialDestination != null) {
            backStack.clear()
            backStack.add(SettingsDestination.HUB)
            if (initialDestination != SettingsDestination.HUB) {
                backStack.add(initialDestination)
            }
        }
    }

    val currentPage = backStack.lastOrNull() ?: SettingsDestination.HUB
    val navigateTo: (SettingsDestination) -> Unit = { dest ->
        if (backStack.lastOrNull() != dest) {
            backStack.add(dest)
        }
    }
    val navigateBack: () -> Unit = {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    BackHandler {
        if (backStack.size > 1) {
            navigateBack()
        } else {
            onExitSettings()
        }
    }

    val liquid = KestrelTheme.liquidGlass
    val settingsRootContent: @Composable () -> Unit = {
        WithoutPlatformOverscroll {
            when (val page = currentPage) {
                SettingsDestination.HUB -> {
                    if (isTvLayout) {
                        TvSettingsScreen(
                            state = state,
                            mangaRepoCount = mangaRepoCount,
                            mangaInstalledCount = mangaInstalledCount,
                            activeProfile = activeProfile,
                            onSwitchProfile = onSwitchProfile,
                            onOpenPhoneSubPage = navigateTo,
                            onResetDisclaimer = viewModel::resetDisclaimer,
                            viewModel = viewModel
                        )
                    } else {
                        SettingsHubPage(
                            state = state,
                            playerCustomization = playerCustomization,
                            activeProfile = activeProfile,
                            mangaRepoCount = mangaRepoCount,
                            mangaInstalledCount = mangaInstalledCount,
                            onSearchChanged = viewModel::onSettingsSearchChanged,
                            onNavigate = navigateTo,
                            onExitSettings = onExitSettings,
                            onSwitchProfile = onSwitchProfile,
                            onCheckForUpdates = {
                                viewModel.checkForAppUpdate(manual = true)
                                onOpenAppUpdateDialog()
                            },
                            onResetDisclaimer = viewModel::resetDisclaimer,
                            onDismissBanner = viewModel::dismissBanner
                        )
                    }
                }

                SettingsDestination.APP_LAYOUT -> {
                    AppLayoutSettingsPage(
                        customize = state.appCustomize,
                        appearance = state.appAppearance,
                        isTvCurrentlyActive = isTvLayout,
                        onBack = navigateBack,
                        onSelectDeviceMode = viewModel::setAppDeviceMode,
                        onSelectTvUiLayout = viewModel::setTvUiLayout,
                        onSelectTvCardStyle = viewModel::setTvCardStyle,
                        onSelectTvSettingsStyle = viewModel::setTvSettingsStyle,
                        onToggleNetflixStyleHome = viewModel::setTvNetflixStyleHome,
                        onToggleShowWatchlistOnHome = viewModel::setTvShowWatchlistOnHome,
                        onToggleFullscreenHero = viewModel::setTvFullscreenHero,
                        onToggleProfilePickerOnLaunch = viewModel::setTvProfilePickerOnLaunch,
                        onToggleAmoledBlack = viewModel::setAmoledBlack,
                        onTogglePureBlackSurfaces = viewModel::setTvPureBlackSurfaces,
                        onSelectNavBarStyle = viewModel::setNavBarStyle,
                        onToggleNavBarGlassGlow = viewModel::setNavBarGlassGlow,
                        onSelectAppThemeMode = viewModel::setAppThemeMode,
                        onSelectDetailPageStyle = viewModel::setDetailPageStyle
                    )
                }

                SettingsDestination.APP_CUSTOMIZE -> {
                    AppCustomizePage(
                        settings = state.appCustomize,
                        onBack = navigateBack,
                        onSelectLayoutMode = viewModel::setUiLayoutMode,
                        onToggleTallHero = viewModel::setTallHeroHeader,
                        onToggleStreamingServices = viewModel::setShowStreamingServices,
                        onToggleVerticalEpisodes = viewModel::setVerticalEpisodeList,
                        onToggleProviderButton = viewModel::setShowProviderButton,
                        onToggleDynamicBackground = viewModel::setDynamicBackground
                    )
                }

                SettingsDestination.KESTREL_PLUG -> {
                    KestrelPlugPage(
                        plugState = state.kestrelPlug,
                        downloadingPackIds = state.actions.downloadingPlugIds,
                        onBack = navigateBack,
                        onOpenStreamSources = { navigateTo(SettingsDestination.REPO_INSTALLS) },
                        onRefreshCatalog = viewModel::refreshPlugCatalog,
                        onDownloadPack = viewModel::downloadPlugPack,
                        onApplyPack = viewModel::applyPlugPack,
                        onDisableGlass = viewModel::disableLiquidGlass,
                        onUninstallPack = viewModel::uninstallPlugPack,
                        onFrostIntensityChange = viewModel::setLiquidGlassFrostIntensity,
                        onResetAllPacks = viewModel::resetAllPlugPacks
                    )
                }

                SettingsDestination.APP_APPEARANCE -> {
                    AppAppearancePage(
                        settings = state.appAppearance,
                        onBack = navigateBack,
                        onSelectPreset = viewModel::setThemePreset,
                        onSaveCustomHex = viewModel::setCustomAccentColor,
                        onToggleAmoledBlack = viewModel::setAmoledBlack
                    )
                }

                SettingsDestination.MANGA_NOVEL_HUB,
                SettingsDestination.MANGA_SOURCE,
                SettingsDestination.NOVEL_SOURCE -> {
                    val scope = when (page) {
                        SettingsDestination.MANGA_SOURCE -> SourceCatalogScope.MANGA_ONLY
                        SettingsDestination.NOVEL_SOURCE -> SourceCatalogScope.NOVELS_ONLY
                        else -> SourceCatalogScope.ALL
                    }
                    val detailDest = when (page) {
                        SettingsDestination.MANGA_SOURCE -> SettingsDestination.MANGA_REPO_DETAIL
                        SettingsDestination.NOVEL_SOURCE -> SettingsDestination.NOVEL_REPO_DETAIL
                        else -> SettingsDestination.MANGA_NOVEL_REPO_DETAIL
                    }
                    val mangaViewModel: MangaSourceViewModel = hiltViewModel()
                    val mangaState by mangaViewModel.uiState.collectAsStateWithLifecycle()
                    if (isTvLayout) {
                        TvMangaSourcesScreen(
                            state = mangaState,
                            scope = scope,
                            onBack = navigateBack,
                            onRepoInputChanged = mangaViewModel::onMangaRepoInputChanged,
                            onAddRepo = mangaViewModel::addMangaRepository,
                            onRefreshRepo = mangaViewModel::refreshMangaRepository,
                            onDeleteRepo = mangaViewModel::removeMangaRepository,
                            onRestoreDefaults = mangaViewModel::restoreDefaultMangaRepositories,
                            onSearchChanged = mangaViewModel::onMangaExtensionSearchChanged,
                            onTestAll = mangaViewModel::testAllMangaExtensions,
                            onInstallAll = mangaViewModel::installAllMangaExtensions,
                            onTest = mangaViewModel::testMangaExtension,
                            onInstall = mangaViewModel::installMangaExtension,
                            onUninstall = mangaViewModel::uninstallMangaExtension,
                            onDismissBanner = mangaViewModel::dismissBanner
                        )
                    } else {
                        NovelsAndMangaInstallsPage(
                            state = mangaState,
                            scope = scope,
                            onBack = navigateBack,
                            onOpenPluginDownload = { repoId ->
                                mangaViewModel.selectMangaRepo(repoId.orEmpty())
                                navigateTo(detailDest)
                            },
                            onRepoInputChanged = mangaViewModel::onMangaRepoInputChanged,
                            onAddRepo = mangaViewModel::addMangaRepository,
                            onRefreshAll = mangaViewModel::refreshAllMangaRepositories,
                            onUpdateAll = mangaViewModel::updateAllMangaExtensions,
                            onUninstallAll = mangaViewModel::uninstallAllMangaExtensions,
                            onRefreshRepo = mangaViewModel::refreshMangaRepository,
                            onInstallAllInRepo = mangaViewModel::installAllMangaExtensions,
                            onDeleteRepo = mangaViewModel::removeMangaRepository,
                            onRestoreDefaults = mangaViewModel::restoreDefaultMangaRepositories,
                            onInstallExtension = mangaViewModel::installMangaExtension,
                            onUninstallExtension = mangaViewModel::uninstallMangaExtension,
                            onDismissBanner = mangaViewModel::dismissBanner
                        )
                    }
                }

                SettingsDestination.MANGA_NOVEL_REPO_DETAIL,
                SettingsDestination.MANGA_REPO_DETAIL,
                SettingsDestination.NOVEL_REPO_DETAIL -> {
                    val scope = when (page) {
                        SettingsDestination.MANGA_REPO_DETAIL -> SourceCatalogScope.MANGA_ONLY
                        SettingsDestination.NOVEL_REPO_DETAIL -> SourceCatalogScope.NOVELS_ONLY
                        else -> SourceCatalogScope.ALL
                    }
                    val mangaViewModel: MangaSourceViewModel = hiltViewModel()
                    val mangaState by mangaViewModel.uiState.collectAsStateWithLifecycle()
                    if (isTvLayout) {
                        TvMangaSourcesScreen(
                            state = mangaState,
                            scope = scope,
                            onBack = navigateBack,
                            onRepoInputChanged = mangaViewModel::onMangaRepoInputChanged,
                            onAddRepo = mangaViewModel::addMangaRepository,
                            onRefreshRepo = mangaViewModel::refreshMangaRepository,
                            onDeleteRepo = mangaViewModel::removeMangaRepository,
                            onRestoreDefaults = mangaViewModel::restoreDefaultMangaRepositories,
                            onSearchChanged = mangaViewModel::onMangaExtensionSearchChanged,
                            onTestAll = mangaViewModel::testAllMangaExtensions,
                            onInstallAll = mangaViewModel::installAllMangaExtensions,
                            onTest = mangaViewModel::testMangaExtension,
                            onInstall = mangaViewModel::installMangaExtension,
                            onUninstall = mangaViewModel::uninstallMangaExtension,
                            onDismissBanner = mangaViewModel::dismissBanner
                        )
                    } else {
                        NovelsAndMangaDownloadPage(
                            state = mangaState,
                            initialRepoId = mangaState.selectedRepoId,
                            scope = scope,
                            onBack = navigateBack,
                            onSearchChanged = mangaViewModel::onMangaExtensionSearchChanged,
                            onInstall = mangaViewModel::installMangaExtension,
                            onUninstall = mangaViewModel::uninstallMangaExtension,
                            onTest = mangaViewModel::testMangaExtension,
                            onInstallAll = mangaViewModel::installAllMangaExtensions,
                            onDismissBanner = mangaViewModel::dismissBanner
                        )
                    }
                }

                SettingsDestination.APP_UI_EDITOR_STUDIO -> {
                    AppUiEditorStudioPage(
                        initialStudio = state.appCustomize.studio,
                        onBack = navigateBack,
                        onApplyStudio = { studio ->
                            viewModel.saveAppUiStudioSettings(studio)
                            navigateBack()
                        },
                        onResetStudio = {
                            viewModel.resetAppUiStudioSettings()
                        }
                    )
                }

                SettingsDestination.PLAYER -> {
                    PlayerSettingsPage(
                        state = state,
                        playerCustomization = playerCustomization,
                        onBack = navigateBack,
                        onSelectOrientationMode = viewModel::setPlayerOrientationMode,
                        onSelectPlaybackSpeed = viewModel::setDefaultPlaybackSpeed,
                        onSetVolumeBooster = viewModel::setVolumeBoosterEnabled,
                        onSetSubtitlesOnByDefault = viewModel::setSubtitlesOnByDefault,
                        onSelectDefaultQuality = viewModel::setDefaultPlaybackQuality,
                        onSelectDefaultAudio = viewModel::setDefaultAudioLanguage,
                        onSelectFallbackAudio = viewModel::setFallbackAudioLanguage
                    )
                }
                SettingsDestination.PLAYER_CUSTOMIZATION -> {
                    PlayerCustomizationPage(
                        initialSettings = playerCustomization,
                        onBack = navigateBack,
                        onApplyChanges = { updated ->
                            viewModel.savePlayerCustomization(updated)
                            navigateBack()
                        },
                        onResetToDefault = viewModel::resetPlayerCustomizationToDefault,
                        onOpenIconCreator = { slot, draft ->
                            viewModel.savePlayerCustomization(draft)
                            studioTargetSlot = slot
                            navigateTo(SettingsDestination.ICON_CREATOR_STUDIO)
                        }
                    )
                }
                SettingsDestination.ICON_CREATOR_STUDIO -> {
                    IconCreatorStudioPage(
                        initialSlot = studioTargetSlot,
                        currentCustomization = playerCustomization,
                        onBack = navigateBack,
                        onSaveIconToSlot = { slot, icon ->
                            viewModel.saveCustomIconToSlot(slot, icon)
                            navigateBack()
                        },
                        onResetSlotIcon = viewModel::resetCustomIconSlot,
                        onResetAllIcons = viewModel::resetAllCustomIcons
                    )
                }
                SettingsDestination.WATCH_PARTY -> {
                    WatchPartySettingsPage(
                        partyState = watchPartyState,
                        savedRelayUrl = watchPartyRelayUrl,
                        onBack = navigateBack,
                        onJoinParty = { code -> viewModel.joinWatchPartyFromSettings(code, activeProfile) },
                        onCreateParty = { roomName, isPublic ->
                            viewModel.createWatchPartyFromSettings(
                                profile = activeProfile,
                                roomName = roomName,
                                isPublic = isPublic
                            )
                        },
                        onLeaveParty = viewModel::leaveWatchPartyFromSettings,
                        onRefreshPublicRooms = viewModel::refreshPublicWatchParties,
                        onSendChat = viewModel::sendWatchPartyChatFromSettings,
                        onSaveRelayUrl = viewModel::saveWatchPartyRelayUrl
                    )
                }

                SettingsDestination.BROWSE_REPOSITORY,
                SettingsDestination.HOME_SERVERS,
                SettingsDestination.INTEGRATIONS_AUTH,
                SettingsDestination.AI_CURATOR -> {
                    val folder = page.toKestrelNextFolder()
                    if (folder != null) {
                        KestrelNextSettingsHost(
                            folder = folder,
                            isTv = isTvLayout,
                            onBack = navigateBack,
                            onOpenSearchForPick = onOpenSearchForPick
                        )
                    }
                }

                SettingsDestination.ADDONS -> {
                    if (isTvLayout) {
                        TvAddonsScreen(
                            state = state,
                            onBack = navigateBack,
                            onInputChanged = viewModel::onAddonInputChanged,
                            onInstallAddon = viewModel::installAddonUrl,
                            onRefreshAddon = { repoId -> viewModel.refreshRepository(repoId) },
                            onOpenSettings = viewModel::openPluginSettings,
                            onToggleEnabled = viewModel::togglePluginEnabled,
                            onDeleteAddon = { repoId -> viewModel.removeRepository(repoId) },
                            onDismissBanner = viewModel::dismissBanner
                        )
                    } else {
                        AddonsPage(
                            state = state,
                            onBack = navigateBack,
                            onInputChanged = viewModel::onAddonInputChanged,
                            onInstallAddon = viewModel::installAddonUrl,
                            onRefreshAddon = { repoId -> viewModel.refreshRepository(repoId) },
                            onOpenSettings = viewModel::openPluginSettings,
                            onToggleEnabled = viewModel::togglePluginEnabled,
                            onDeleteAddon = { repoId -> viewModel.removeRepository(repoId) },
                            onDismissBanner = viewModel::dismissBanner
                        )
                    }
                }

                SettingsDestination.PLUGINS -> {
                    if (isTvLayout) {
                        TvPluginsScreen(
                            state = state,
                            onBack = navigateBack,
                            onRepoInputChanged = viewModel::onPluginRepoInputChanged,
                            onAddRepo = viewModel::addPluginRepository,
                            onRefreshRepo = viewModel::refreshRepository,
                            onInstallAllRepo = viewModel::installAllInRepo,
                            onDeleteRepo = viewModel::removeRepository,
                            onSearchChanged = viewModel::onPluginSearchChanged,
                            onSelectRepoFilter = viewModel::selectPluginRepoFilter,
                            onSelectFilterMode = viewModel::setPluginFilterMode,
                            onInstallOrUpdatePlugin = viewModel::installOrUpdatePlugin,
                            onUninstallPlugin = viewModel::uninstallPlugin,
                            onToggleEnabled = viewModel::togglePluginEnabled,
                            onOpenSettings = viewModel::openPluginSettings,
                            onDismissBanner = viewModel::dismissBanner,
                            onRefreshAll = viewModel::refreshAllPluginRepositories,
                            onUpdateAll = viewModel::updateAllInstalledPlugins,
                            onUninstallAll = viewModel::uninstallAllInstalledPlugins
                        )
                    } else {
                        PluginsPage(
                            state = state,
                            onBack = navigateBack,
                            onRepoInputChanged = viewModel::onPluginRepoInputChanged,
                            onAddRepo = viewModel::addPluginRepository,
                            onRefreshRepo = viewModel::refreshRepository,
                            onInstallAllRepo = viewModel::installAllInRepo,
                            onDeleteRepo = viewModel::removeRepository,
                            onSearchChanged = viewModel::onPluginSearchChanged,
                            onSelectRepoFilter = viewModel::selectPluginRepoFilter,
                            onSelectFilterMode = viewModel::setPluginFilterMode,
                            onInstallOrUpdatePlugin = viewModel::installOrUpdatePlugin,
                            onUninstallPlugin = viewModel::uninstallPlugin,
                            onToggleEnabled = viewModel::togglePluginEnabled,
                            onOpenSettings = viewModel::openPluginSettings,
                            onDismissBanner = viewModel::dismissBanner
                        )
                    }
                }

                SettingsDestination.REPO_INSTALLS -> {
                    if (isTvLayout) {
                        TvPluginsScreen(
                            state = state,
                            onBack = navigateBack,
                            onRepoInputChanged = viewModel::onPluginRepoInputChanged,
                            onAddRepo = viewModel::addPluginRepository,
                            onRefreshRepo = viewModel::refreshRepository,
                            onInstallAllRepo = viewModel::installAllInRepo,
                            onDeleteRepo = viewModel::removeRepository,
                            onSearchChanged = viewModel::onPluginSearchChanged,
                            onSelectRepoFilter = viewModel::selectPluginRepoFilter,
                            onSelectFilterMode = viewModel::setPluginFilterMode,
                            onInstallOrUpdatePlugin = viewModel::installOrUpdatePlugin,
                            onUninstallPlugin = viewModel::uninstallPlugin,
                            onToggleEnabled = viewModel::togglePluginEnabled,
                            onOpenSettings = viewModel::openPluginSettings,
                            onDismissBanner = viewModel::dismissBanner,
                            onRefreshAll = viewModel::refreshAllPluginRepositories,
                            onUpdateAll = viewModel::updateAllInstalledPlugins,
                            onUninstallAll = viewModel::uninstallAllInstalledPlugins
                        )
                    } else {
                        RepoInstallsPage(
                            state = state,
                            onBack = navigateBack,
                            onOpenPluginDownload = { navigateTo(SettingsDestination.PLUGIN_DOWNLOAD) },
                            onOpenRepoDetail = { repoId ->
                                viewModel.selectRepoDetail(repoId)
                                navigateTo(SettingsDestination.REPO_DETAIL)
                            },
                            onRepoInputChanged = viewModel::onPluginRepoInputChanged,
                            onAddRepo = viewModel::addPluginRepository,
                            onRefreshAll = viewModel::refreshAllPluginRepositories,
                            onUpdateAll = viewModel::updateAllInstalledPlugins,
                            onUninstallAll = viewModel::uninstallAllInstalledPlugins,
                            onRefreshRepo = viewModel::refreshRepository,
                            onInstallAllInRepo = viewModel::installAllInRepo,
                            onDeleteRepo = viewModel::removeRepository,
                            onInstallOrUpdatePlugin = viewModel::installOrUpdatePlugin,
                            onUninstallPlugin = viewModel::uninstallPlugin,
                            onTogglePluginEnabled = viewModel::togglePluginEnabled,
                            onOpenPluginSettings = viewModel::openPluginSettings,
                            onDismissBanner = viewModel::dismissBanner
                        )
                    }
                }

                SettingsDestination.REPO_DETAIL -> {
                    val selectedRepo = state.pluginRepos.firstOrNull {
                        it.id == state.actions.selectedRepoDetailId
                    }
                    if (selectedRepo == null) {
                        LaunchedEffect(Unit) { navigateBack() }
                        Box(modifier = Modifier.fillMaxSize())
                    } else {
                        RepoDetailPage(
                            state = state,
                            repo = selectedRepo,
                            onBack = navigateBack,
                            onRefreshRepo = { viewModel.refreshRepository(selectedRepo.id) },
                            onInstallAll = { viewModel.installAllInRepo(selectedRepo.id) },
                            onInstallOrUpdatePlugin = viewModel::installOrUpdatePlugin,
                            onUninstallPlugin = viewModel::uninstallPlugin,
                            onOpenPluginSettings = viewModel::openPluginSettings,
                            onDismissBanner = viewModel::dismissBanner
                        )
                    }
                }

                SettingsDestination.PLUGIN_DOWNLOAD -> {
                    if (isTvLayout) {
                        TvPluginsScreen(
                            state = state,
                            onBack = navigateBack,
                            onRepoInputChanged = viewModel::onPluginRepoInputChanged,
                            onAddRepo = viewModel::addPluginRepository,
                            onRefreshRepo = viewModel::refreshRepository,
                            onInstallAllRepo = viewModel::installAllInRepo,
                            onDeleteRepo = viewModel::removeRepository,
                            onSearchChanged = viewModel::onPluginSearchChanged,
                            onSelectRepoFilter = viewModel::selectPluginRepoFilter,
                            onSelectFilterMode = viewModel::setPluginFilterMode,
                            onInstallOrUpdatePlugin = viewModel::installOrUpdatePlugin,
                            onUninstallPlugin = viewModel::uninstallPlugin,
                            onToggleEnabled = viewModel::togglePluginEnabled,
                            onOpenSettings = viewModel::openPluginSettings,
                            onDismissBanner = viewModel::dismissBanner,
                            onRefreshAll = viewModel::refreshAllPluginRepositories,
                            onUpdateAll = viewModel::updateAllInstalledPlugins,
                            onUninstallAll = viewModel::uninstallAllInstalledPlugins
                        )
                    } else {
                        PluginDownloadPage(
                            state = state,
                            onBack = navigateBack,
                            onSearchChanged = viewModel::onPluginSearchChanged,
                            onSelectCategory = viewModel::setPluginDownloadCategory,
                            onSelectLanguage = viewModel::setPluginDownloadLanguage,
                            onSelectRepoFilter = viewModel::selectPluginRepoFilter,
                            onInstallOrUpdatePlugin = viewModel::installOrUpdatePlugin,
                            onUninstallPlugin = viewModel::uninstallPlugin,
                            onOpenPluginSettings = viewModel::openPluginSettings,
                            onDismissBanner = viewModel::dismissBanner
                        )
                    }
                }

                SettingsDestination.NOTIFICATIONS -> {
                    NotificationsSettingsPage(
                        state = state,
                        onBack = navigateBack,
                        onUpdatePrefs = viewModel::updateNotificationPreferences,
                        onRunSmartSyncNow = viewModel::runSmartSyncNow,
                        onClearHistory = viewModel::clearNotificationHistory,
                        onOpenNotificationTarget = { targetRoute ->
                            when {
                                targetRoute.startsWith("repo_detail:") -> {
                                    val repoId = targetRoute.removePrefix("repo_detail:")
                                    viewModel.selectRepoDetail(repoId)
                                    navigateTo(SettingsDestination.REPO_DETAIL)
                                }
                                targetRoute == "plugins" -> navigateTo(SettingsDestination.REPO_INSTALLS)
                                targetRoute == "app_update" -> {
                                    viewModel.checkForAppUpdate(manual = true)
                                    onOpenAppUpdateDialog()
                                }
                                targetRoute.startsWith("media_details:") -> {
                                    val rest = targetRoute.removePrefix("media_details:")
                                    val parts = rest.split(":", limit = 2)
                                    if (parts.size == 2) {
                                        onOpenMediaDetails(parts[0], parts[1])
                                    }
                                }
                            }
                        },
                        onDismissBanner = viewModel::dismissBanner
                    )
                }

                SettingsDestination.UNIVERSAL_SCRAPER -> {
                    if (isTvLayout) {
                        TvUniversalScraperScreen(
                            onBack = navigateBack
                        )
                    } else {
                        UniversalScraperPage(
                            onBack = navigateBack
                        )
                    }
                }
                SettingsDestination.SERVERS -> {
                    if (isTvLayout) {
                        TvPlaybackAndServersPage(
                            state = state,
                            onBack = navigateBack,
                            onToggleSearchAll = viewModel::setSearchAllInstalled,
                            onToggleSearchEvery = viewModel::setSearchEvery,
                            onOpenFamilyPicker = { family -> activePickerFamily = family },
                            onToggleSameTime = viewModel::setSameSearchTimeForAll,
                            onChangeGlobalTime = viewModel::setGlobalSearchTimeoutSec,
                            onChangeExtensionTime = viewModel::setExtensionTimeoutSec,
                            onSelectStartMode = viewModel::setPlaybackStartMode,
                            onToggleAlwaysShowList = viewModel::setAlwaysShowServerList,
                            onToggleAskWhereToPlay = viewModel::setAskWhereToPlay,
                            onSelectPlaybackSpeed = viewModel::setDefaultPlaybackSpeed
                        )
                    } else {
                        PlaybackAndServersPage(
                            state = state,
                            onBack = navigateBack,
                            onToggleSearchAll = viewModel::setSearchAllInstalled,
                            onToggleSearchEvery = viewModel::setSearchEvery,
                            onOpenFamilyPicker = { family -> activePickerFamily = family },
                            onToggleSameTime = viewModel::setSameSearchTimeForAll,
                            onChangeGlobalTime = viewModel::setGlobalSearchTimeoutSec,
                            onChangeExtensionTime = viewModel::setExtensionTimeoutSec,
                            onSelectStartMode = viewModel::setPlaybackStartMode,
                            onToggleAlwaysShowList = viewModel::setAlwaysShowServerList,
                            onToggleAskWhereToPlay = viewModel::setAskWhereToPlay,
                            onSelectPlaybackSpeed = viewModel::setDefaultPlaybackSpeed
                        )
                    }
                }
            }
        }
    }

    if (!isTvLayout) {
        val glassUiEnabled = state.appCustomize.liquidGlassUiEnabled
        val glassUiBlur = state.appCustomize.liquidGlassBlurPercent
        val glassConfig = remember(glassUiEnabled, glassUiBlur) {
            LiquidGlassUiConfig(enabled = glassUiEnabled, blurPercent = glassUiBlur)
        }
        val glassBackdrop = rememberGlassBackdrop(preBlurred = true)
        val glassDensity = LocalDensity.current
        if (glassConfig.enabled) {
            CompositionLocalProvider(
                LocalLiquidGlassUi provides glassConfig,
                LocalGlassBackdrop provides glassBackdrop
            ) {
                Box(modifier = modifier.fillMaxSize()) {
                    // The wallpaper is a SIBLING of the content (never its parent) so the glass
                    // cards can safely sample and blur it.
                    LiquidGlassWallpaper(
                        blurPercent = glassUiBlur,
                        modifier = Modifier
                            .fillMaxSize()
                            .glassBackdropSource(
                                backdrop = glassBackdrop,
                                blurRadiusPx = with(glassDensity) { glassConfig.blurRadiusDp.dp.toPx() }
                            )
                    )
                    settingsRootContent()
                }
            }
        } else {
            CrystalGlassAmbientBackdrop(modifier = modifier) {
                settingsRootContent()
            }
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(OledBlack)
        ) {
            settingsRootContent()
        }
    }

    val pickerFamily = activePickerFamily
    if (pickerFamily != null) {
        val (extensions, selectedIds) = when (pickerFamily) {
            RepoType.NUVIO -> state.nuvioExtensions to state.settings.selectedNuvioIds
            RepoType.STREMIO -> state.stremioExtensions to state.settings.selectedStremioIds
            RepoType.CLOUDSTREAM -> state.cloudStreamExtensions to state.settings.selectedCloudStreamIds
            RepoType.VEGA -> state.vegaExtensions to state.settings.selectedVegaIds
            RepoType.ZANGETSU -> state.zangetsuExtensions to state.settings.selectedZangetsuIds
            RepoType.SKYSTREAM -> state.skyStreamExtensions to state.settings.selectedSkyStreamIds
            RepoType.HIKARI -> state.hikariExtensions to state.settings.selectedHikariIds
            RepoType.ANYMEX,
            RepoType.LEGADO,
            RepoType.HOME_SERVER -> emptyList<InstalledServerExtension>() to emptySet<String>()
        }
        if (isTvLayout) {
            TvServerExtensionPickerDialog(
                family = pickerFamily,
                extensions = extensions,
                selectedIds = selectedIds,
                onToggle = { id -> viewModel.toggleExtensionSelected(pickerFamily, id) },
                onSelectAll = { viewModel.selectAllForFamily(pickerFamily) },
                onClearAll = { viewModel.clearAllForFamily(pickerFamily) },
                onDismiss = { activePickerFamily = null }
            )
        } else {
            ServerExtensionPickerDialog(
                family = pickerFamily,
                extensions = extensions,
                selectedIds = selectedIds,
                onToggle = { id -> viewModel.toggleExtensionSelected(pickerFamily, id) },
                onSelectAll = { viewModel.selectAllForFamily(pickerFamily) },
                onClearAll = { viewModel.clearAllForFamily(pickerFamily) },
                onDismiss = { activePickerFamily = null }
            )
        }
    }

    when (val target = state.actions.activeSettingsTarget) {
        is ProviderSettingsUiTarget.NuvioConfig -> {
            NuvioSettingsDialog(
                target = target,
                isSaving = state.actions.isSavingSettings,
                errorMessage = state.actions.settingsError,
                onDismiss = viewModel::dismissSettingsDialog,
                onSave = { values, headers ->
                    viewModel.saveNuvioSettings(target.pluginId, values, headers)
                }
            )
        }

        is ProviderSettingsUiTarget.StremioConfig -> {
            StremioSettingsDialog(
                target = target,
                isSaving = state.actions.isSavingSettings,
                errorMessage = state.actions.settingsError,
                onDismiss = viewModel::dismissSettingsDialog,
                onSave = { manifestUrl, configValues, headers ->
                    viewModel.saveStremioSettings(target.pluginId, manifestUrl, configValues, headers)
                }
            )
        }

        else -> Unit
    }
}

@Composable
private fun SettingsHubPage(
    state: SettingsUiState,
    playerCustomization: PlayerCustomizationSettings = PlayerCustomizationSettings(),
    onSearchChanged: (String) -> Unit,
    onNavigate: (SettingsDestination) -> Unit,
    onResetDisclaimer: () -> Unit,
    onDismissBanner: () -> Unit,
    activeProfile: UserProfile? = null,
    onExitSettings: () -> Unit = {},
    onSwitchProfile: () -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    mangaRepoCount: Int = 0,
    mangaInstalledCount: Int = 0
) {
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()
    val query = state.actions.settingsSearchQuery
    val installedPluginsCount = state.installedPluginsCount
    val searchableItems = remember {
        listOf(
            SettingsSearchEntry(
                title = "Player UI Customization",
                breadcrumb = "Player • Custom Icons, Colors, Sizes, Progress Bar & Side Sliders",
                keywords = "player customize icon draw studio color size slider teardrop progress bar",
                icon = Icons.Outlined.DisplaySettings,
                destination = SettingsDestination.PLAYER_CUSTOMIZATION
            ),
            SettingsSearchEntry(
                title = "Icon Creator Studio",
                breadcrumb = "Player • Draw Your Icon with Finger & Offline Auto Fix",
                keywords = "draw icon creator studio auto fix server volume play pause sketch vector",
                icon = Icons.Outlined.Brush,
                destination = SettingsDestination.ICON_CREATOR_STUDIO
            ),
            SettingsSearchEntry(
                title = "Watch Party",
                breadcrumb = "Social • Join Friends with a 6-Character Party Code & Live Chat",
                keywords = "watch party room code friends chat sync stream relay",
                icon = Icons.Outlined.Group,
                destination = SettingsDestination.WATCH_PARTY
            ),
            SettingsSearchEntry(
                title = KestrelNextSettingsFolder.BROWSE_REPOSITORY.title,
                breadcrumb = "Discover • ${KestrelNextSettingsFolder.BROWSE_REPOSITORY.subtitle}",
                keywords = "browse repository github discover find repo cloudstream cs3 nuvio stremio anymex legado vega zangetsu skystream hikari aniyomi",
                icon = KestrelNextSettingsFolder.BROWSE_REPOSITORY.icon,
                destination = SettingsDestination.BROWSE_REPOSITORY
            ),
            SettingsSearchEntry(
                title = KestrelNextSettingsFolder.HOME_SERVERS.title,
                breadcrumb = "Discover • ${KestrelNextSettingsFolder.HOME_SERVERS.subtitle}",
                keywords = "home servers jellyfin emby plex komga kavita webdav lan scan quick connect media server",
                icon = KestrelNextSettingsFolder.HOME_SERVERS.icon,
                destination = SettingsDestination.HOME_SERVERS
            ),
            SettingsSearchEntry(
                title = KestrelNextSettingsFolder.INTEGRATIONS_AUTH.title,
                breadcrumb = "Discover • ${KestrelNextSettingsFolder.INTEGRATIONS_AUTH.subtitle}",
                keywords = "integrations auth tmdb anilist trakt mal myanimelist simkl omdb tvdb fanart rating sync login account",
                icon = KestrelNextSettingsFolder.INTEGRATIONS_AUTH.icon,
                destination = SettingsDestination.INTEGRATIONS_AUTH
            ),
            SettingsSearchEntry(
                title = KestrelNextSettingsFolder.AI_CURATOR.title,
                breadcrumb = "Discover • ${KestrelNextSettingsFolder.AI_CURATOR.subtitle}",
                keywords = "ai curator chat gemini openai chatgpt claude anthropic groq openrouter ollama recommendations picks",
                icon = KestrelNextSettingsFolder.AI_CURATOR.icon,
                destination = SettingsDestination.AI_CURATOR
            ),
            SettingsSearchEntry(
                title = "App Mode",
                breadcrumb = "Interface & Visuals • Liquid Glass, Layout Packs & Display Mode",
                keywords = "app mode liquid glass ios white red orange yellow green blue brown black lilac theme pack dock rounding",
                icon = Icons.Outlined.Tune,
                destination = SettingsDestination.KESTREL_PLUG
            ),
            SettingsSearchEntry(
                title = "App Layout & Navigation Bar",
                breadcrumb = "Display • App Theme (System, Black, White, Purple), Nav Bar & TV Layouts",
                keywords = "app layout app theme system black white purple navigation bar adaptive compact expanded classic glow phone tv auto android tv",
                icon = Icons.Outlined.DashboardCustomize,
                destination = SettingsDestination.APP_LAYOUT
            ),
            SettingsSearchEntry(
                title = "App UI Editor Studio",
                breadcrumb = "Studio • Live Resizable Header, Editable Text, Angled Posters & Dock",
                keywords = "app ui editor studio garage modify redesign header resize corner roundness angled poster tilt text position dock home layout",
                icon = Icons.Outlined.DesignServices,
                destination = SettingsDestination.APP_UI_EDITOR_STUDIO
            ),
            SettingsSearchEntry(
                title = "App Customize",
                breadcrumb = "Layout • Spotlight Simple, Modern Hub, Classic Kizaku & Hero Size",
                keywords = "app customize ui layout modern hub classic kestrel hero header streaming icons liquid glass blur frosted nav bar",
                icon = Icons.Outlined.Tune,
                destination = SettingsDestination.APP_CUSTOMIZE
            ),
            SettingsSearchEntry(
                title = "App Appearance",
                breadcrumb = "Theme & Display • Accent Color, Custom Picker & AMOLED Black",
                keywords = "app appearance theme color accent custom amoled black oled",
                icon = Icons.Outlined.Palette,
                destination = SettingsDestination.APP_APPEARANCE
            ),
            SettingsSearchEntry(
                title = "Repository & Provider Manager",
                breadcrumb = "Sources • Installs, Repositories & Plugin Downloads",
                keywords = "installs repositories plugins nuvio cloudstream cs3 vega zangetsu skystream hikari providers download",
                icon = Icons.Outlined.FolderOpen,
                destination = SettingsDestination.REPO_INSTALLS
            ),
            SettingsSearchEntry(
                title = "Plugin Download",
                breadcrumb = "Sources • Explore & install plugins by category or language",
                keywords = "plugin download explore install anime movie series repository filter",
                icon = Icons.Outlined.Download,
                destination = SettingsDestination.PLUGIN_DOWNLOAD
            ),
            SettingsSearchEntry(
                title = "Addons",
                breadcrumb = "Sources • Stremio addons",
                keywords = "stremio addons manifest install catalog",
                icon = Icons.Outlined.Extension,
                destination = SettingsDestination.ADDONS
            ),
            SettingsSearchEntry(
                title = "Novels & Manga",
                breadcrumb = "Sources • LNReader, Kotatsu & Aniyomi repositories",
                keywords = "novels manga source lnreader kotatsu aniyomi tachiyomi keiyoushi extensions repositories",
                icon = Icons.Outlined.AutoStories,
                destination = SettingsDestination.MANGA_NOVEL_HUB
            ),
            SettingsSearchEntry(
                title = "Universal Scraper",
                breadcrumb = "Sources • Scrape any website link inside Kizaku without ads",
                keywords = "universal scraper website link scrape html animesalt bollyflix animedekho 4khdhub adblock",
                icon = Icons.Outlined.Language,
                destination = SettingsDestination.UNIVERSAL_SCRAPER
            ),
            SettingsSearchEntry(
                title = "Servers",
                breadcrumb = "Sources • Multi-server search, timeouts, stream start",
                keywords = "servers stream selection multi server search auto play timeout",
                icon = Icons.Outlined.Dns,
                destination = SettingsDestination.SERVERS
            ),
            SettingsSearchEntry(
                title = "Player",
                breadcrumb = "Player • 200% Volume Booster, Auto Quality & Audio, Subtitles, Speed",
                keywords = "player volume booster 200 quiet audio subtitles default quality 1080p 4k 720p audio language fallback landscape orientation speed gestures",
                icon = Icons.Outlined.PlayCircle,
                destination = SettingsDestination.PLAYER
            ),
            SettingsSearchEntry(
                title = "Notifications & Smart Sync",
                breadcrumb = "System • 24h checks for repos, plugins, app updates & releases",
                keywords = "notifications smart sync 24h alerts updates releases history",
                icon = Icons.Outlined.NotificationsActive,
                destination = SettingsDestination.NOTIFICATIONS
            )
        )
    }

    val filteredResults = remember(query, searchableItems) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) emptyList()
        else searchableItems.filter {
            it.title.lowercase(Locale.US).contains(q) ||
                it.breadcrumb.lowercase(Locale.US).contains(q) ||
                it.keywords.contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = navClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        flingBehavior = rememberKestrelFling()
    ) {
        // FlixHUB-inspired Settings Header
        item(key = "hub_title") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .settingsGlass(cornerRadius = 21.dp, elevated = true)
                        .clickable(onClick = onExitSettings),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = InkPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Settings",
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        color = InkPrimary
                    )
                    Text(
                        text = "Customize your Kizaku experience",
                        fontSize = 13.sp,
                        color = InkSecondary
                    )
                }
            }
        }

        // FlixHUB Account / Profile Switcher Card
        item(key = "hub_profile_card") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .settingsGlass(cornerRadius = 22.dp, elevated = true)
                    .clickable(onClick = onSwitchProfile)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val isGlassUi = LocalLiquidGlassUi.current.enabled
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (isGlassUi) Color.White.copy(alpha = 0.14f) else CrimsonIconBg)
                        .border(
                            width = if (isGlassUi) 1.2.dp else 1.5.dp,
                            color = if (isGlassUi) Color.White.copy(alpha = 0.58f) else CrimsonAccent.copy(alpha = 0.6f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (activeProfile != null && !activeProfile.avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = rememberKestrelImageRequest(activeProfile.avatarUrl, emptyMap(), 92, 92),
                            contentDescription = activeProfile.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = null,
                            tint = if (isGlassUi) Color.White else CrimsonAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = activeProfile?.name ?: "Guest Profile",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary
                    )
                    Text(
                        text = "${activeProfile?.subtitle ?: "Local account"} • Tap to switch profile",
                        fontSize = 12.5.sp,
                        color = InkSecondary
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = InkMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        item(key = "hub_search") {
            OledSearchField(
                value = query,
                onValueChange = onSearchChanged,
                placeholder = "Search settings...",
                onClear = { onSearchChanged("") }
            )
        }

        if (!state.actions.bannerMessage.isNullOrBlank()) {
            item(key = "hub_banner") {
                OledBanner(
                    message = state.actions.bannerMessage,
                    isError = state.actions.bannerIsError,
                    onDismiss = onDismissBanner
                )
            }
        }

        if (query.isNotBlank()) {
            item(key = "results_label") {
                SectionEyebrow("RESULTS")
            }
            item(key = "results_card") {
                if (filteredResults.isEmpty()) {
                    OledGroupCard {
                        Text(
                            text = "No matching settings for \"$query\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    OledGroupCard {
                        filteredResults.forEachIndexed { idx, entry ->
                            SettingsMenuRow(
                                icon = entry.icon,
                                title = entry.title,
                                subtitle = entry.breadcrumb,
                                onClick = { onNavigate(entry.destination) }
                            )
                            if (idx < filteredResults.lastIndex) {
                                HorizontalDivider(
                                    color = DividerLine,
                                    modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // App Mode Featured Folder Card
            item(key = "group_app_mode_folder") {
                val plugSummary = if (state.kestrelPlug.enabled && state.kestrelPlug.activeColorPack != null) {
                    "${state.kestrelPlug.activeColorPack!!.displayName} • ${state.kestrelPlug.downloadedPackIds.size} packs active"
                } else if (state.kestrelPlug.downloadedPackIds.isNotEmpty()) {
                    "${state.kestrelPlug.downloadedPackIds.size} glass packs installed • Tap to configure"
                } else {
                    "Interface modes, iOS Liquid Glass & visual packs"
                }
                OledGroupCard {
                    TextOnlyMenuRow(
                        title = "App Mode",
                        subtitle = plugSummary,
                        onClick = { onNavigate(SettingsDestination.KESTREL_PLUG) }
                    )
                }
            }

            // Section 1: Appearance & Layout
            item(key = "label_appearance_layout") {
                SectionEyebrow("APPEARANCE & LAYOUT")
            }
            item(key = "group_app_customize") {
                OledGroupCard {
                    val studioState = state.appCustomize.studio
                    val studioSummary = if (studioState.enabled) {
                        "Active • ${studioState.headerStyle.displayName} • ${studioState.headerHeightDp}dp header"
                    } else {
                        "Live resizable header, editable text, angled posters & dock"
                    }
                    SettingsMenuRow(
                        icon = Icons.Outlined.DesignServices,
                        title = "App UI Editor Studio",
                        subtitle = studioSummary,
                        onClick = { onNavigate(SettingsDestination.APP_UI_EDITOR_STUDIO) }
                    )
                    HorizontalDivider(
                        color = DividerLine,
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                    )
                    val appearanceSummary = "${state.appAppearance.themePreset.displayName} • ${if (state.appAppearance.amoledBlack) "AMOLED Black" else "Dark Slate"}"
                    SettingsMenuRow(
                        icon = Icons.Outlined.Palette,
                        title = "App Appearance",
                        subtitle = appearanceSummary,
                        onClick = { onNavigate(SettingsDestination.APP_APPEARANCE) }
                    )
                    HorizontalDivider(
                        color = DividerLine,
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                    )
                    val navGlowLabel = if (state.appCustomize.navBarGlassGlow) "Glow on" else "Glow off"
                    val layoutSummary = "${state.appAppearance.themeMode.displayName} • Nav: ${state.appCustomize.navBarStyle.displayName} ($navGlowLabel)"
                    SettingsMenuRow(
                        icon = Icons.Outlined.DashboardCustomize,
                        title = "App Layout & Navigation Bar",
                        subtitle = layoutSummary,
                        onClick = { onNavigate(SettingsDestination.APP_LAYOUT) }
                    )
                    HorizontalDivider(
                        color = DividerLine,
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                    )
                    val modeLabel = when (state.appCustomize.uiLayoutMode) {
                        UiLayoutMode.SPOTLIGHT_SIMPLE -> "Spotlight Simple"
                        UiLayoutMode.MODERN_HUB -> "Modern Hub"
                        UiLayoutMode.CLASSIC_KESTREL -> "Classic Kizaku"
                    }
                    SettingsMenuRow(
                        icon = Icons.Outlined.Tune,
                        title = "App Customize",
                        subtitle = "$modeLabel • Header ${state.appCustomize.heroHeightDp}dp",
                        onClick = { onNavigate(SettingsDestination.APP_CUSTOMIZE) }
                    )
                }
            }

            // Section 2: Sources & Plugins
            item(key = "label_sources") {
                SectionEyebrow("SOURCES & REPOSITORIES")
            }
            item(key = "group_sources_shortcuts") {
                OledGroupCard {
                    SettingsMenuRow(
                        icon = Icons.Outlined.FolderOpen,
                        title = "Repository & Provider Manager",
                        subtitle = "${state.pluginRepos.size} repositories • $installedPluginsCount installed plugins",
                        onClick = { onNavigate(SettingsDestination.REPO_INSTALLS) }
                    )
                    HorizontalDivider(
                        color = DividerLine,
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                    )
                    SettingsMenuRow(
                        icon = Icons.Outlined.Download,
                        title = "Plugin Download",
                        subtitle = "Explore & install from ${state.allNonStremioPlugins.size} repository providers",
                        onClick = { onNavigate(SettingsDestination.PLUGIN_DOWNLOAD) }
                    )
                    HorizontalDivider(
                        color = DividerLine,
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                    )
                    val addonCount = state.stremioAddons.size
                    val addonActive = state.stremioAddons.count { it.isEnabled }
                    SettingsMenuRow(
                        icon = Icons.Outlined.Extension,
                        title = "Addons",
                        subtitle = if (addonCount == 0) {
                            "Install and manage Stremio addons"
                        } else {
                            "$addonCount installed • $addonActive active"
                        },
                        onClick = { onNavigate(SettingsDestination.ADDONS) }
                    )
                    HorizontalDivider(
                        color = DividerLine,
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                    )
                    SettingsMenuRow(
                        icon = Icons.Outlined.AutoStories,
                        title = "Novels & Manga",
                        subtitle = "$mangaRepoCount repositories (LNReader, Kotatsu, Aniyomi) • $mangaInstalledCount installed",
                        onClick = { onNavigate(SettingsDestination.MANGA_NOVEL_HUB) }
                    )
                    HorizontalDivider(
                        color = DividerLine,
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                    )
                    val s = state.settings
                    val modeSummary = if (s.searchAllInstalled) {
                        "Searching all ${state.totalActiveExtensions} active extensions"
                    } else {
                        val fams = buildList {
                            if (s.searchEveryNuvio || s.selectedNuvioIds.isNotEmpty()) add("Nuvio")
                            if (s.searchEveryStremio || s.selectedStremioIds.isNotEmpty()) add("Stremio")
                            if (s.searchEveryCloudStream || s.selectedCloudStreamIds.isNotEmpty()) add("CloudStream")
                        }.ifEmpty { listOf("Origin only") }
                        "Multi-server search: ${fams.joinToString(", ")}"
                    }
                    SettingsMenuRow(
                        icon = Icons.Outlined.Language,
                        title = "Universal Scraper",
                        subtitle = "Scrape any website via link inside Kizaku without ads or redirects",
                        onClick = { onNavigate(SettingsDestination.UNIVERSAL_SCRAPER) }
                    )
                    HorizontalDivider(
                        color = DividerLine,
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                    )
                    SettingsMenuRow(
                        icon = Icons.Outlined.Dns,
                        title = "Servers",
                        subtitle = modeSummary,
                        onClick = { onNavigate(SettingsDestination.SERVERS) }
                    )
                }
            }

            // Section 2b: Discover, Home Servers, Integrations & AI Curator
            item(key = "label_kestrel_next") {
                SectionEyebrow("DISCOVER & INTEGRATIONS")
            }
            item(key = "group_kestrel_next") {
                OledGroupCard {
                    val folders = KestrelNextSettingsFolder.entries
                    folders.forEachIndexed { index, folder ->
                        SettingsMenuRow(
                            icon = folder.icon,
                            title = folder.title,
                            subtitle = folder.subtitle,
                            onClick = { onNavigate(folder.destination) }
                        )
                        if (index < folders.lastIndex) {
                            HorizontalDivider(
                                color = DividerLine,
                                modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                            )
                        }
                    }
                }
            }

            // Section 3: Player, Notifications & Updates
            item(key = "label_system") {
                SectionEyebrow("PLAYER & SYSTEM")
            }
            item(key = "group_player_and_system") {
                OledGroupCard {
                    val orientLabel = if (state.playerOrientationMode == PlayerOrientationMode.LANDSCAPE) {
                        "Landscape"
                    } else {
                        "Adaptive (Auto)"
                    }
                    val speedLabel = if (state.defaultPlaybackSpeed == 1.0f) {
                        "1x"
                    } else {
                        "${state.defaultPlaybackSpeed}x"
                    }
                    SettingsMenuRow(
                        icon = Icons.Outlined.Group,
                        title = "Watch Party",
                        subtitle = "Join friends with a party code • Sync playback & live chat",
                        onClick = { onNavigate(SettingsDestination.WATCH_PARTY) }
                    )
                    HorizontalDivider(
                        color = DividerLine,
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                    )
                    SettingsMenuRow(
                        icon = Icons.Outlined.DisplaySettings,
                        title = "Player UI Customization & Icon Studio",
                        subtitle = "Draw icons, AI Auto Fix, sizes, colors, sliders & progress bar",
                        onClick = { onNavigate(SettingsDestination.PLAYER_CUSTOMIZATION) }
                    )
                    HorizontalDivider(
                        color = DividerLine,
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                    )
                    val boostBadge = if (playerCustomization.volumeBoosterEnabled) "200% Boost" else "100% Vol"
                    val qualityBadge = playerCustomization.defaultPlaybackQuality.displayName
                    SettingsMenuRow(
                        icon = Icons.Outlined.PlayCircle,
                        title = "Player",
                        subtitle = "$orientLabel • $qualityBadge • $boostBadge • $speedLabel",
                        onClick = { onNavigate(SettingsDestination.PLAYER) }
                    )
                    HorizontalDivider(
                        color = DividerLine,
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                    )
                    SettingsMenuRow(
                        icon = Icons.Outlined.NotificationsActive,
                        title = "Notifications & Smart Sync",
                        subtitle = if (state.notificationPrefs.enabled) {
                            "Daily checks enabled • ${state.notificationHistory.size} alert(s)"
                        } else {
                            "Smart background checks paused"
                        },
                        onClick = { onNavigate(SettingsDestination.NOTIFICATIONS) }
                    )
                    HorizontalDivider(
                        color = DividerLine,
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                    )
                    SettingsMenuRow(
                        icon = Icons.Outlined.SystemUpdate,
                        title = "Check for Updates",
                        subtitle = "Installed version v${state.currentVersionName} • GitHub Releases",
                        onClick = onCheckForUpdates
                    )
                    HorizontalDivider(
                        color = DividerLine,
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                    )
                    SettingsMenuRow(
                        icon = Icons.Outlined.Refresh,
                        title = "Startup Disclaimer",
                        subtitle = "Show the extension & source notice again on next launch.",
                        onClick = onResetDisclaimer
                    )
                }
            }

            // FlixHUB-style Tinted Action Pills
            item(key = "hub_quick_pills") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(CircleShape)
                            .background(CrimsonAccent.copy(alpha = 0.22f))
                            .border(1.dp, CrimsonAccent.copy(alpha = 0.45f), CircleShape)
                            .clickable { onNavigate(SettingsDestination.REPO_INSTALLS) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Manage Installs",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = InkPrimary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(CircleShape)
                            .background(Color(0x22FFFFFF))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                            .clickable(onClick = onCheckForUpdates),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Check Updates",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = InkPrimary
                        )
                    }
                }
            }

            item(key = "hub_version_footer") {
                Text(
                    text = "Kizaku v${state.currentVersionName} • ${state.totalActiveExtensions} active extensions",
                    fontSize = 12.sp,
                    color = InkMuted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                        .padding(horizontal = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun PlayerSettingsPage(
    state: SettingsUiState,
    playerCustomization: PlayerCustomizationSettings,
    onBack: () -> Unit,
    onSelectOrientationMode: (PlayerOrientationMode) -> Unit,
    onSelectPlaybackSpeed: (Float) -> Unit,
    onSetVolumeBooster: (Boolean) -> Unit,
    onSetSubtitlesOnByDefault: (Boolean) -> Unit,
    onSelectDefaultQuality: (DefaultPlaybackQuality) -> Unit,
    onSelectDefaultAudio: (PreferredAudioLanguage) -> Unit,
    onSelectFallbackAudio: (PreferredAudioLanguage) -> Unit
) {
    val navClearance = kestrelNavClearance()
    val speedOptions = remember { listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f) }

    var showQualityPicker by remember { mutableStateOf(false) }
    var showPrimaryAudioPicker by remember { mutableStateOf(false) }
    var showFallbackAudioPicker by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        flingBehavior = rememberKestrelFling()
    ) {
        item(key = "player_header") {
            OledSubPageHeader(
                title = "Player",
                onBack = onBack
            )
        }

        // 1. Volume Booster (up to 200%)
        item(key = "player_volume_booster_card") {
            PlayerGlassToggleFeatureCard(
                headerIcon = Icons.Outlined.VolumeUp,
                headerLabel = "Volume booster",
                title = "Boost quiet audio",
                subtitle = "Turns the volume up to 200% for films with quiet dialogue",
                checked = playerCustomization.volumeBoosterEnabled,
                onCheckedChange = onSetVolumeBooster
            )
        }

        // 2. Subtitles on by default
        item(key = "player_subtitles_default_card") {
            PlayerGlassToggleFeatureCard(
                headerIcon = Icons.Outlined.Subtitles,
                headerLabel = "Subtitles",
                title = "Subtitles on by default",
                subtitle = "Automatically show subtitles when a video opens.",
                checked = playerCustomization.subtitlesOnByDefault,
                onCheckedChange = onSetSubtitlesOnByDefault
            )
        }

        // 3. Default Quality & Audio
        item(key = "player_default_quality_audio_card") {
            OledGroupCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(CrimsonIconBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = null,
                                tint = CrimsonAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = "Default quality & audio",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = CrimsonAccent
                        )
                    }

                    PlayerGlassPickerTile(
                        icon = Icons.Outlined.Tune,
                        title = "Quality: ${playerCustomization.defaultPlaybackQuality.displayName}",
                        subtitle = "Every video starts on this quality. If it is not offered, the next closest one is used.",
                        onClick = { showQualityPicker = true }
                    )

                    PlayerGlassPickerTile(
                        icon = Icons.Outlined.Language,
                        title = "Audio: ${playerCustomization.defaultAudioLanguage.displayName}",
                        subtitle = "Every video starts with this voice. If the stream does not have it, a server that carries it is used.",
                        onClick = { showPrimaryAudioPicker = true }
                    )

                    PlayerGlassPickerTile(
                        icon = Icons.Outlined.Translate,
                        title = "If not found: ${playerCustomization.fallbackAudioLanguage.displayName}",
                        subtitle = "The voice to try next when the audio above is not available anywhere.",
                        onClick = { showFallbackAudioPicker = true }
                    )
                }
            }
        }

        item(key = "player_orientation_label") {
            SectionEyebrow("ORIENTATION & LAYOUT")
        }

        item(key = "player_orientation_card") {
            OledGroupCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OledRadioRow(
                        title = "Landscape (Cinema)",
                        subtitle = "Locks the player in landscape with a side-panel drawer for Sources, Quality, Audio, Subtitles & Speed",
                        selected = state.playerOrientationMode == PlayerOrientationMode.LANDSCAPE,
                        onClick = { onSelectOrientationMode(PlayerOrientationMode.LANDSCAPE) }
                    )
                    HorizontalDivider(color = DividerLine)
                    OledRadioRow(
                        title = "Current / Adaptive (Auto)",
                        subtitle = "Follows device rotation with portrait layout and bottom sheets",
                        selected = state.playerOrientationMode == PlayerOrientationMode.AUTO,
                        onClick = { onSelectOrientationMode(PlayerOrientationMode.AUTO) }
                    )
                }
            }
        }

        item(key = "player_speed_label") {
            SectionEyebrow("DEFAULT PLAYBACK SPEED")
        }

        item(key = "player_speed_card") {
            OledGroupCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Starting speed for new streams",
                        style = MaterialTheme.typography.titleMedium,
                        color = InkPrimary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(speedOptions, key = { "player_spd_$it" }) { spd ->
                            val label = if (spd == 1.0f) "1x" else "${spd}x"
                            OledFilterChip(
                                text = label,
                                selected = state.defaultPlaybackSpeed == spd,
                                onClick = { onSelectPlaybackSpeed(spd) }
                            )
                        }
                    }
                }
            }
        }

        item(key = "player_gestures_label") {
            SectionEyebrow("CONTROLS & GESTURES")
        }

        item(key = "player_gestures_card") {
            OledGroupCard {
                SettingsMenuRow(
                    icon = Icons.Outlined.SwipeVertical,
                    title = "Edge Brightness & Volume",
                    subtitle = if (playerCustomization.volumeBoosterEnabled) {
                        "Swipe left for brightness or right for 0%–200% boosted volume."
                    } else {
                        "Swipe vertically on the left side for brightness or right side for volume."
                    },
                    showChevron = false,
                    onClick = {}
                )
                HorizontalDivider(
                    color = DividerLine,
                    modifier = Modifier.padding(start = 68.dp, end = 16.dp)
                )
                SettingsMenuRow(
                    icon = Icons.Outlined.Lock,
                    title = "Lock, Aspect Ratio & PiP",
                    subtitle = "Lock on-screen controls, switch Fit / Fill / Zoom, or enter Picture-in-Picture.",
                    showChevron = false,
                    onClick = {}
                )
            }
        }
    }

    if (showQualityPicker) {
        PlayerOptionPickerDialog(
            title = "Default Video Quality",
            subtitle = "Automatically picks your chosen resolution, or the next closest available stream.",
            options = DefaultPlaybackQuality.entries,
            selected = playerCustomization.defaultPlaybackQuality,
            labelOf = { it.displayName },
            detailOf = { q ->
                when (q) {
                    DefaultPlaybackQuality.AUTO -> "Adapts smoothly to network speed"
                    DefaultPlaybackQuality.UHD_4K -> "Ultra HD 2160p (best sharpness)"
                    DefaultPlaybackQuality.QHD_1440 -> "Quad HD 1440p"
                    DefaultPlaybackQuality.FHD_1080 -> "Full HD 1080p (recommended balance)"
                    DefaultPlaybackQuality.HD_720 -> "HD 720p (fast loading)"
                    DefaultPlaybackQuality.SD_480 -> "SD 480p (data saver)"
                    DefaultPlaybackQuality.LOW_360 -> "360p (slow connections)"
                }
            },
            onSelect = {
                onSelectDefaultQuality(it)
                showQualityPicker = false
            },
            onDismiss = { showQualityPicker = false }
        )
    }

    if (showPrimaryAudioPicker) {
        PlayerOptionPickerDialog(
            title = "Default Audio Language",
            subtitle = "Every video starts with this voice and prefers servers that carry it.",
            options = PreferredAudioLanguage.entries,
            selected = playerCustomization.defaultAudioLanguage,
            labelOf = { it.displayName },
            detailOf = { lang ->
                if (lang == PreferredAudioLanguage.STREAM_DEFAULT) {
                    "Use the stream's original audio track"
                } else {
                    "Auto-select ${lang.displayName} track or matching server"
                }
            },
            onSelect = {
                onSelectDefaultAudio(it)
                showPrimaryAudioPicker = false
            },
            onDismiss = { showPrimaryAudioPicker = false }
        )
    }

    if (showFallbackAudioPicker) {
        PlayerOptionPickerDialog(
            title = "Fallback Audio Language",
            subtitle = "Tried automatically when your primary audio language isn't available.",
            options = PreferredAudioLanguage.entries,
            selected = playerCustomization.fallbackAudioLanguage,
            labelOf = { it.displayName },
            detailOf = { lang ->
                if (lang == PreferredAudioLanguage.STREAM_DEFAULT) {
                    "Fall back to whatever default track the stream provides"
                } else {
                    "Use ${lang.displayName} when primary audio is missing"
                }
            },
            onSelect = {
                onSelectFallbackAudio(it)
                showFallbackAudioPicker = false
            },
            onDismiss = { showFallbackAudioPicker = false }
        )
    }
}

@Composable
private fun PlayerGlassToggleFeatureCard(
    headerIcon: ImageVector,
    headerLabel: String,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    OledGroupCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onCheckedChange(!checked) }
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CrimsonIconBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = headerIcon,
                        contentDescription = null,
                        tint = CrimsonAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = headerLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = CrimsonAccent
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = InkPrimary
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary
                    )
                }
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = OnCrimson,
                        checkedTrackColor = CrimsonAccent,
                        uncheckedThumbColor = InkSecondary,
                        uncheckedTrackColor = PillSurface
                    )
                )
            }
        }
    }
}

@Composable
private fun PlayerGlassPickerTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .kestrelCrystalGlass(cornerRadius = 18.dp, elevated = false)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(CrimsonIconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = CrimsonAccent,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = InkPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = InkSecondary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun <T> PlayerOptionPickerDialog(
    title: String,
    subtitle: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    detailOf: (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        titleContentColor = InkPrimary,
        textContentColor = InkSecondary,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = InkPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                options.forEach { option ->
                    val isSelected = option == selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) CrimsonIconBg else Color.Transparent)
                            .clickable { onSelect(option) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { onSelect(option) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = CrimsonAccent,
                                unselectedColor = InkSecondary
                            )
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = labelOf(option),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) CrimsonAccent else InkPrimary
                            )
                            Text(
                                text = detailOf(option),
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSecondary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = CrimsonAccent)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddonsPage(
    state: SettingsUiState,
    onBack: () -> Unit,
    onInputChanged: (String) -> Unit,
    onInstallAddon: () -> Unit,
    onRefreshAddon: (String) -> Unit,
    onOpenSettings: (PluginMetadata) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onDeleteAddon: (String) -> Unit,
    onDismissBanner: () -> Unit
) {
    val navClearance = kestrelNavClearance()
    val addons = state.stremioAddons
    val activeCount = addons.count { it.isEnabled }
    val typeCount = addons.flatMap { it.tvTypes }.distinct().size
    val addonInput = state.actions.addonInput

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        flingBehavior = rememberKestrelFling()
    ) {
        item(key = "addons_header") {
            OledSubPageHeader(title = "Addons", onBack = onBack)
        }

        if (!state.actions.bannerMessage.isNullOrBlank()) {
            item(key = "addons_banner") {
                OledBanner(
                    message = state.actions.bannerMessage,
                    isError = state.actions.bannerIsError,
                    onDismiss = onDismissBanner
                )
            }
        }

        item(key = "addons_overview_label") {
            SectionEyebrow("Overview")
        }

        item(key = "addons_overview_card") {
            OledGroupCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OverviewStatColumn(
                        value = addons.size.toString(),
                        label = "Addons",
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(34.dp)
                            .background(DividerLine)
                    )
                    OverviewStatColumn(
                        value = activeCount.toString(),
                        label = "Active",
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(34.dp)
                            .background(DividerLine)
                    )
                    OverviewStatColumn(
                        value = typeCount.toString(),
                        label = "Types",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item(key = "add_addon_label") {
            SectionEyebrow("Add Addon")
        }

        item(key = "add_addon_card") {
            OledGroupCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OledUrlTextField(
                        value = addonInput,
                        onValueChange = onInputChanged,
                        placeholder = "Addon URL (https://.../manifest.json or stremio://)",
                        onSubmit = onInstallAddon
                    )
                    OledCrimsonButton(
                        text = "Install Addon",
                        enabled = addonInput.isNotBlank() && !state.actions.isAddingAddon,
                        busy = state.actions.isAddingAddon,
                        onClick = onInstallAddon
                    )
                }
            }
        }

        item(key = "installed_addons_label") {
            SectionEyebrow("Installed Addons")
        }

        if (addons.isEmpty()) {
            item(key = "addons_empty") {
                OledGroupCard {
                    Text(
                        text = "No Stremio addons installed yet. Paste an addon manifest URL above to add one.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            items(addons, key = { it.id }, contentType = { "addon_card" }) { addon ->
                val isRefreshing = addon.repoId in state.actions.refreshingRepoIds
                val isSettingsLoading = addon.id in state.actions.loadingSettingsPluginIds
                OledGroupCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ExtensionPuzzleIcon(
                                iconUrl = addon.iconUrl,
                                fallbackTint = AddonBlue
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = addon.displayName,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = InkPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Version ${addon.version}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = InkSecondary
                                )
                            }
                            OledSwitch(
                                checked = addon.isEnabled,
                                onCheckedChange = { enabled -> onToggleEnabled(addon.id, enabled) }
                            )
                        }

                        // Action icons row matching screenshot
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onRefreshAddon(addon.repoId) },
                                enabled = !isRefreshing
                            ) {
                                if (isRefreshing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = CrimsonAccent
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = "Refresh addon",
                                        tint = CrimsonAccent
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onOpenSettings(addon) },
                                enabled = !isSettingsLoading
                            ) {
                                if (isSettingsLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = Color(0xFFFFB4B4)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.Settings,
                                        contentDescription = "Addon settings",
                                        tint = Color(0xFFFFB4B4)
                                    )
                                }
                            }
                            IconButton(onClick = { onDeleteAddon(addon.repoId) }) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Remove addon",
                                    tint = Color(0xFFFB7185)
                                )
                            }
                        }

                        HorizontalDivider(color = DividerLine)

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetadataPill(if (addon.isEnabled) "Active" else "Disabled")
                            MetadataPill("v${addon.version}")
                            if (addon.id in state.configurablePluginIds || addon.repoType == RepoType.STREMIO) {
                                MetadataPill("Configurable")
                            }
                            addon.tvTypes.take(3).forEach { typeTag ->
                                MetadataPill(typeTag)
                            }
                        }

                        if (addon.description.isNotBlank()) {
                            Text(
                                text = addon.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (addon.tvTypes.isNotEmpty()) {
                            Text(
                                text = addon.tvTypes.joinToString(" / "),
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PluginsPage(
    state: SettingsUiState,
    onBack: () -> Unit,
    onRepoInputChanged: (String) -> Unit,
    onAddRepo: () -> Unit,
    onRefreshRepo: (String) -> Unit,
    onInstallAllRepo: (String) -> Unit,
    onDeleteRepo: (String) -> Unit,
    onSearchChanged: (String) -> Unit,
    onSelectRepoFilter: (String?) -> Unit,
    onSelectFilterMode: (PluginFilterMode) -> Unit,
    onInstallOrUpdatePlugin: (PluginMetadata) -> Unit,
    onUninstallPlugin: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onOpenSettings: (PluginMetadata) -> Unit,
    onDismissBanner: () -> Unit
) {
    val navClearance = kestrelNavClearance()
    val repos = state.pluginRepos
    val allPlugins = state.allNonStremioPlugins
    val visiblePlugins = state.filteredNonStremioPlugins
    val enabledCount = state.enabledNonStremioCount
    val repoInput = state.actions.pluginRepoInput

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        flingBehavior = rememberKestrelFling()
    ) {
        item(key = "plugins_header") {
            OledSubPageHeader(title = "Plugins", onBack = onBack)
        }

        if (!state.actions.bannerMessage.isNullOrBlank()) {
            item(key = "plugins_banner") {
                OledBanner(
                    message = state.actions.bannerMessage,
                    isError = state.actions.bannerIsError,
                    onDismiss = onDismissBanner
                )
            }
        }

        item(key = "plugins_overview_label") {
            SectionEyebrow("OVERVIEW")
        }

        item(key = "plugins_overview_card") {
            OledGroupCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetadataPill("${repos.size} repos")
                        MetadataPill("${allPlugins.size} providers")
                        MetadataPill("$enabledCount enabled")
                    }
                    Text(
                        text = "Add CloudStream, Vega, Zangetsu, SkyStream, Hikari, or Nuvio repositories below, then install and enable individual providers for multi-server streaming.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary
                    )
                }
            }
        }

        item(key = "add_repo_label") {
            SectionEyebrow("ADD REPOSITORY")
        }

        item(key = "add_repo_card") {
            OledGroupCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OledUrlTextField(
                        value = repoInput,
                        onValueChange = onRepoInputChanged,
                        placeholder = "Repository URL (CloudStream / Vega / Zangetsu / SkyStream / Hikari / Nuvio)",
                        onSubmit = onAddRepo
                    )
                    OledCrimsonButton(
                        text = "Install Plugin Repository",
                        enabled = repoInput.isNotBlank() && !state.actions.isAddingPluginRepo,
                        busy = state.actions.isAddingPluginRepo,
                        onClick = onAddRepo
                    )
                }
            }
        }

        if (repos.isNotEmpty()) {
            item(key = "installed_repos_label") {
                SectionEyebrow("INSTALLED REPOSITORIES")
            }

            items(repos, key = { "repo_${it.id}" }, contentType = { "repo_card" }) { repo ->
                val count = state.pluginCountByRepo[repo.id] ?: 0
                val isRefreshing = repo.id in state.actions.refreshingRepoIds
                val isInstallingAll = repo.id in state.actions.installingRepoIds

                PluginRepoCard(
                    repo = repo,
                    pluginCount = count,
                    isRefreshing = isRefreshing,
                    isInstallingAll = isInstallingAll,
                    onInstallAllRepo = onInstallAllRepo,
                    onRefreshRepo = onRefreshRepo,
                    onDeleteRepo = onDeleteRepo
                )
            }
        }

        item(key = "providers_label") {
            SectionEyebrow("PROVIDERS (${visiblePlugins.size})")
        }

        item(key = "providers_search_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OledSearchField(
                    value = state.actions.pluginSearchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = "Search plugins...",
                    onClear = { onSearchChanged("") }
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "mode_all") {
                        OledFilterChip(
                            text = "All",
                            selected = state.actions.pluginFilterMode == PluginFilterMode.ALL,
                            onClick = { onSelectFilterMode(PluginFilterMode.ALL) }
                        )
                    }
                    item(key = "mode_installed") {
                        OledFilterChip(
                            text = "Installed",
                            selected = state.actions.pluginFilterMode == PluginFilterMode.INSTALLED,
                            onClick = { onSelectFilterMode(PluginFilterMode.INSTALLED) }
                        )
                    }
                    item(key = "mode_updates") {
                        OledFilterChip(
                            text = "Updates",
                            selected = state.actions.pluginFilterMode == PluginFilterMode.UPDATES,
                            onClick = { onSelectFilterMode(PluginFilterMode.UPDATES) }
                        )
                    }
                    items(repos, key = { "filter_repo_${it.id}" }) { repo ->
                        OledFilterChip(
                            text = repo.name,
                            selected = state.actions.selectedPluginRepoId == repo.id,
                            onClick = { onSelectRepoFilter(repo.id) }
                        )
                    }
                }
            }
        }

        if (visiblePlugins.isEmpty()) {
            item(key = "plugins_empty") {
                OledGroupCard {
                    Text(
                        text = if (allPlugins.isEmpty()) {
                            "No plugins yet. Add a repository URL above to load plugins."
                        } else {
                            "No plugins match your current search or filter."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            // PERF: key by plugin id only and delegate each row to a skippable PluginItemCard
            // with primitive flags so downloading/installing 1 provider only recomposes that 1 card.
            items(visiblePlugins, key = { "plugin_${it.id}" }, contentType = { "plugin_card" }) { plugin ->
                val repoName = state.repoNameById[plugin.repoId] ?: plugin.repoType.name
                val isBusy = plugin.id in state.actions.busyPluginIds || plugin.installState == PluginInstallState.INSTALLING
                val isConfigurable = plugin.id in state.configurablePluginIds
                val isSettingsLoading = plugin.id in state.actions.loadingSettingsPluginIds

                PluginItemCard(
                    plugin = plugin,
                    repoName = repoName,
                    isBusy = isBusy,
                    isConfigurable = isConfigurable,
                    isSettingsLoading = isSettingsLoading,
                    onToggleEnabled = onToggleEnabled,
                    onInstallOrUpdatePlugin = onInstallOrUpdatePlugin,
                    onUninstallPlugin = onUninstallPlugin,
                    onOpenSettings = onOpenSettings
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PluginRepoCard(
    repo: RepoConfig,
    pluginCount: Int,
    isRefreshing: Boolean,
    isInstallingAll: Boolean,
    onInstallAllRepo: (String) -> Unit,
    onRefreshRepo: (String) -> Unit,
    onDeleteRepo: (String) -> Unit
) {
    val installAllClick = remember(repo.id, onInstallAllRepo) { { onInstallAllRepo(repo.id) } }
    val refreshClick = remember(repo.id, onRefreshRepo) { { onRefreshRepo(repo.id) } }
    val deleteClick = remember(repo.id, onDeleteRepo) { { onDeleteRepo(repo.id) } }

    OledGroupCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = repo.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = installAllClick,
                        enabled = !isInstallingAll
                    ) {
                        if (isInstallingAll) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = CrimsonAccent
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = "Install all plugins in repo",
                                tint = InkSecondary
                            )
                        }
                    }
                    IconButton(
                        onClick = refreshClick,
                        enabled = !isRefreshing
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = CrimsonAccent
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Refresh repository",
                                tint = CrimsonAccent
                            )
                        }
                    }
                    IconButton(onClick = deleteClick) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Remove repository",
                            tint = Color(0xFFFB7185)
                        )
                    }
                }
            }

            Text(
                text = "Version ${repo.manifestVersion}",
                style = MaterialTheme.typography.bodyMedium,
                color = InkSecondary
            )
            Text(
                text = repo.url,
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!repo.lastError.isNullOrBlank()) {
                Text(
                    text = repo.lastError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = CrimsonAccent
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetadataPill("$pluginCount providers")
                MetadataPill(repoTypeLabel(repo.type))
            }
        }
    }
}

@Composable
private fun PluginItemCard(
    plugin: PluginMetadata,
    repoName: String,
    isBusy: Boolean,
    isConfigurable: Boolean,
    isSettingsLoading: Boolean,
    onToggleEnabled: (String, Boolean) -> Unit,
    onInstallOrUpdatePlugin: (PluginMetadata) -> Unit,
    onUninstallPlugin: (String) -> Unit,
    onOpenSettings: (PluginMetadata) -> Unit
) {
    val isInstalled = plugin.installState == PluginInstallState.INSTALLED ||
        plugin.installState == PluginInstallState.UPDATE_AVAILABLE
    val toggleChecked = remember(plugin.id, onToggleEnabled) {
        { enabled: Boolean -> onToggleEnabled(plugin.id, enabled) }
    }
    val installClick = remember(plugin, onInstallOrUpdatePlugin) {
        { onInstallOrUpdatePlugin(plugin) }
    }
    val uninstallClick = remember(plugin.id, onUninstallPlugin) {
        { onUninstallPlugin(plugin.id) }
    }
    val openSettingsClick = remember(plugin, onOpenSettings) {
        { onOpenSettings(plugin) }
    }

    OledGroupCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ExtensionPuzzleIcon(
                    iconUrl = plugin.iconUrl,
                    fallbackTint = PluginGreen,
                    modifier = Modifier.padding(top = 4.dp)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = repoName,
                        style = MaterialTheme.typography.labelLarge,
                        color = CrimsonAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = plugin.displayName.ifBlank { plugin.internalName },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (plugin.description.isNotBlank()) {
                        Text(
                            text = plugin.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OledSwitch(
                    checked = plugin.isEnabled,
                    enabled = isInstalled && !isBusy,
                    onCheckedChange = toggleChecked
                )
            }

            // Single lightweight metadata pill (avoids per-card FlowRow intrinsic passes across 300+ plugins)
            val repoTypeBadge = repoTypeLabel(plugin.repoType)
            val metaSummary = remember(plugin.id, plugin.version, plugin.fileSizeBytes, repoTypeBadge) {
                buildList {
                    if (plugin.tvTypes.isNotEmpty()) add(plugin.tvTypes.joinToString(" | "))
                    add("v${plugin.version}")
                    if (plugin.language.isNotBlank()) add(plugin.language.uppercase(Locale.US))
                    add(repoTypeBadge)
                    plugin.fileSizeBytes?.takeIf { it > 0L }?.let { add(formatFileSize(it)) }
                }.joinToString(" · ")
            }
            if (metaSummary.isNotBlank()) {
                MetadataPill(metaSummary)
            }

            if (plugin.authors.isNotEmpty()) {
                Text(
                    text = "By ${plugin.authors.joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!plugin.lastError.isNullOrBlank()) {
                Text(
                    text = plugin.lastError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = CrimsonAccent
                )
            }

            when (plugin.installState) {
                PluginInstallState.NOT_INSTALLED,
                PluginInstallState.ERROR -> {
                    OledCrimsonButton(
                        text = if (plugin.installState == PluginInstallState.ERROR) "Retry Install" else "Install",
                        enabled = !isBusy,
                        busy = isBusy,
                        onClick = installClick
                    )
                }

                PluginInstallState.INSTALLING -> {
                    OledCrimsonButton(
                        text = "Installing...",
                        enabled = false,
                        busy = true,
                        onClick = {}
                    )
                }

                PluginInstallState.UPDATE_AVAILABLE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OledCrimsonButton(
                            text = "Update",
                            enabled = !isBusy,
                            busy = isBusy,
                            onClick = installClick,
                            modifier = Modifier.weight(1f)
                        )
                        if (isConfigurable) {
                            OledSquareIconAction(
                                icon = Icons.Outlined.Settings,
                                contentDescription = "Plugin settings",
                                busy = isSettingsLoading,
                                onClick = openSettingsClick
                            )
                        }
                        OledSquareIconAction(
                            icon = Icons.Outlined.DeleteOutline,
                            contentDescription = "Uninstall",
                            tint = Color(0xFFFB7185),
                            onClick = uninstallClick
                        )
                    }
                }

                PluginInstallState.INSTALLED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = uninstallClick,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CrimsonIconBg,
                                contentColor = CrimsonAccent
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Uninstall",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (isConfigurable) {
                            OledSquareIconAction(
                                icon = Icons.Outlined.Settings,
                                contentDescription = "Plugin settings",
                                busy = isSettingsLoading,
                                onClick = openSettingsClick
                            )
                        }
                    }
                }

                PluginInstallState.UNSUPPORTED_API -> {
                    Button(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            disabledContainerColor = PillSurface,
                            disabledContentColor = InkMuted
                        )
                    ) {
                        Text("Unsupported API v${plugin.apiVersion}")
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaybackAndServersPage(
    state: SettingsUiState,
    onBack: () -> Unit,
    onToggleSearchAll: (Boolean) -> Unit,
    onToggleSearchEvery: (RepoType, Boolean) -> Unit,
    onOpenFamilyPicker: (RepoType) -> Unit,
    onToggleSameTime: (Boolean) -> Unit,
    onChangeGlobalTime: (Int) -> Unit,
    onChangeExtensionTime: (String, Int) -> Unit,
    onSelectStartMode: (PlaybackStartMode) -> Unit,
    onToggleAlwaysShowList: (Boolean) -> Unit,
    onToggleAskWhereToPlay: (Boolean) -> Unit,
    onSelectPlaybackSpeed: (Float) -> Unit
) {
    val navClearance = kestrelNavClearance()
    val s = state.settings
    val speedOptions = remember { listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f) }
    var showCloudStreamTimers by remember { mutableStateOf(false) }
    var showNuvioTimers by remember { mutableStateOf(false) }
    var showStremioTimers by remember { mutableStateOf(false) }
    var showVegaTimers by remember { mutableStateOf(false) }
    var showZangetsuTimers by remember { mutableStateOf(false) }
    var showSkyStreamTimers by remember { mutableStateOf(false) }
    var showHikariTimers by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        flingBehavior = rememberKestrelFling()
    ) {
        item(key = "servers_header") {
            OledSubPageHeader(
                title = "Stream selection",
                onBack = onBack
            )
        }

        item(key = "server_search_label") {
            SectionEyebrow("STREAM AUTO-PLAY & SERVER SEARCH")
        }

        item(key = "server_search_card") {
            OledGroupCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    OledSwitchRow(
                        title = "Search all installed extensions",
                        subtitle = if (s.searchAllInstalled) {
                            "Every enabled source across all installed ecosystems is queried"
                        } else {
                            "Search origin extension plus enabled families below"
                        },
                        checked = s.searchAllInstalled,
                        onCheckedChange = onToggleSearchAll
                    )

                    HorizontalDivider(color = DividerLine)

                    OledFamilyBlock(
                        toggleTitle = "Search every Nuvio provider",
                        toggleSubtitle = if (s.searchEveryNuvio) {
                            "All enabled Nuvio providers are searched"
                        } else {
                            "Only selected Nuvio plugins below"
                        },
                        pickerTitle = "Allowed Nuvio Plugins",
                        pickerSubtitle = if (s.searchEveryNuvio) {
                            "All enabled Nuvio providers (${state.nuvioExtensions.size})"
                        } else {
                            "${s.selectedNuvioIds.size} of ${state.nuvioExtensions.size} selected"
                        },
                        checked = s.searchEveryNuvio || s.searchAllInstalled,
                        switchEnabled = !s.searchAllInstalled,
                        onCheckedChange = { onToggleSearchEvery(RepoType.NUVIO, it) },
                        onOpenPicker = { onOpenFamilyPicker(RepoType.NUVIO) }
                    )

                    OledFamilyBlock(
                        toggleTitle = "Search every Stremio addon",
                        toggleSubtitle = if (s.searchEveryStremio) {
                            "All enabled Stremio addons are searched"
                        } else {
                            "Only selected Stremio addons below"
                        },
                        pickerTitle = "Allowed Addons",
                        pickerSubtitle = if (s.searchEveryStremio) {
                            "All installed addons (${state.stremioExtensions.size})"
                        } else {
                            "${s.selectedStremioIds.size} of ${state.stremioExtensions.size} selected"
                        },
                        checked = s.searchEveryStremio || s.searchAllInstalled,
                        switchEnabled = !s.searchAllInstalled,
                        onCheckedChange = { onToggleSearchEvery(RepoType.STREMIO, it) },
                        onOpenPicker = { onOpenFamilyPicker(RepoType.STREMIO) }
                    )

                    OledFamilyBlock(
                        toggleTitle = "Search every CloudStream",
                        toggleSubtitle = if (s.searchEveryCloudStream) {
                            "All enabled CloudStream plugins are searched"
                        } else {
                            "Plays from the CloudStream repo you opened it from"
                        },
                        pickerTitle = "Allowed CloudStream Plugins",
                        pickerSubtitle = if (s.searchEveryCloudStream) {
                            "All enabled CloudStream plugins (${state.cloudStreamExtensions.size})"
                        } else {
                            "${s.selectedCloudStreamIds.size} of ${state.cloudStreamExtensions.size} selected"
                        },
                        checked = s.searchEveryCloudStream || s.searchAllInstalled,
                        switchEnabled = !s.searchAllInstalled,
                        onCheckedChange = { onToggleSearchEvery(RepoType.CLOUDSTREAM, it) },
                        onOpenPicker = { onOpenFamilyPicker(RepoType.CLOUDSTREAM) }
                    )

                    OledFamilyBlock(
                        toggleTitle = "Search every Vega provider",
                        toggleSubtitle = if (s.searchEveryVega) {
                            "All enabled Vega providers are searched"
                        } else {
                            "Only selected Vega providers below"
                        },
                        pickerTitle = "Allowed Vega Providers",
                        pickerSubtitle = if (s.searchEveryVega) {
                            "All enabled Vega providers (${state.vegaExtensions.size})"
                        } else {
                            "${s.selectedVegaIds.size} of ${state.vegaExtensions.size} selected"
                        },
                        checked = s.searchEveryVega || s.searchAllInstalled,
                        switchEnabled = !s.searchAllInstalled,
                        onCheckedChange = { onToggleSearchEvery(RepoType.VEGA, it) },
                        onOpenPicker = { onOpenFamilyPicker(RepoType.VEGA) }
                    )

                    OledFamilyBlock(
                        toggleTitle = "Search every Zangetsu source",
                        toggleSubtitle = if (s.searchEveryZangetsu) {
                            "All enabled Zangetsu sources are searched"
                        } else {
                            "Only selected Zangetsu sources below"
                        },
                        pickerTitle = "Allowed Zangetsu Sources",
                        pickerSubtitle = if (s.searchEveryZangetsu) {
                            "All enabled Zangetsu sources (${state.zangetsuExtensions.size})"
                        } else {
                            "${s.selectedZangetsuIds.size} of ${state.zangetsuExtensions.size} selected"
                        },
                        checked = s.searchEveryZangetsu || s.searchAllInstalled,
                        switchEnabled = !s.searchAllInstalled,
                        onCheckedChange = { onToggleSearchEvery(RepoType.ZANGETSU, it) },
                        onOpenPicker = { onOpenFamilyPicker(RepoType.ZANGETSU) }
                    )

                    OledFamilyBlock(
                        toggleTitle = "Search every SkyStream plugin",
                        toggleSubtitle = if (s.searchEverySkyStream) {
                            "All enabled SkyStream plugins are searched"
                        } else {
                            "Only selected SkyStream plugins below"
                        },
                        pickerTitle = "Allowed SkyStream Plugins",
                        pickerSubtitle = if (s.searchEverySkyStream) {
                            "All enabled SkyStream plugins (${state.skyStreamExtensions.size})"
                        } else {
                            "${s.selectedSkyStreamIds.size} of ${state.skyStreamExtensions.size} selected"
                        },
                        checked = s.searchEverySkyStream || s.searchAllInstalled,
                        switchEnabled = !s.searchAllInstalled,
                        onCheckedChange = { onToggleSearchEvery(RepoType.SKYSTREAM, it) },
                        onOpenPicker = { onOpenFamilyPicker(RepoType.SKYSTREAM) }
                    )

                    OledFamilyBlock(
                        toggleTitle = "Search every Hikari extension",
                        toggleSubtitle = if (s.searchEveryHikari) {
                            "All enabled Hikari extensions are searched"
                        } else {
                            "Only selected Hikari extensions below"
                        },
                        pickerTitle = "Allowed Hikari Extensions",
                        pickerSubtitle = if (s.searchEveryHikari) {
                            "All enabled Hikari extensions (${state.hikariExtensions.size})"
                        } else {
                            "${s.selectedHikariIds.size} of ${state.hikariExtensions.size} selected"
                        },
                        checked = s.searchEveryHikari || s.searchAllInstalled,
                        switchEnabled = !s.searchAllInstalled,
                        onCheckedChange = { onToggleSearchEvery(RepoType.HIKARI, it) },
                        onOpenPicker = { onOpenFamilyPicker(RepoType.HIKARI) }
                    )
                }
            }
        }

        item(key = "timeout_label") {
            SectionEyebrow("STREAM SELECTION TIMEOUT")
        }

        item(key = "timeout_card") {
            OledGroupCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OledSwitchRow(
                        title = "Same search time for every extension",
                        subtitle = if (s.sameSearchTimeForAll) {
                            "Wait up to ${s.globalSearchTimeoutSec}s across extensions"
                        } else {
                            "Customize timeout per extension below"
                        },
                        checked = s.sameSearchTimeForAll,
                        onCheckedChange = onToggleSameTime
                    )

                    AnimatedVisibility(visible = s.sameSearchTimeForAll) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Stream Selection Timeout",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = InkPrimary
                                )
                                Text(
                                    text = "${s.globalSearchTimeoutSec}s",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = CrimsonAccent
                                )
                            }
                            Slider(
                                value = s.globalSearchTimeoutSec.toFloat(),
                                onValueChange = { onChangeGlobalTime(it.roundToInt()) },
                                valueRange = 5f..60f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = CrimsonAccent,
                                    inactiveTrackColor = KestrelTheme.colors.surfaceHigh
                                )
                            )
                        }
                    }

                    OledFamilyTimerExpandable(
                        familyTitle = "Nuvio",
                        extensions = state.nuvioExtensions,
                        settings = s,
                        expanded = showNuvioTimers,
                        onToggleExpand = { showNuvioTimers = !showNuvioTimers },
                        onChangeExtensionTime = onChangeExtensionTime
                    )

                    OledFamilyTimerExpandable(
                        familyTitle = "Stremio",
                        extensions = state.stremioExtensions,
                        settings = s,
                        expanded = showStremioTimers,
                        onToggleExpand = { showStremioTimers = !showStremioTimers },
                        onChangeExtensionTime = onChangeExtensionTime
                    )

                    OledFamilyTimerExpandable(
                        familyTitle = "CloudStream",
                        extensions = state.cloudStreamExtensions,
                        settings = s,
                        expanded = showCloudStreamTimers,
                        onToggleExpand = { showCloudStreamTimers = !showCloudStreamTimers },
                        onChangeExtensionTime = onChangeExtensionTime
                    )

                    OledFamilyTimerExpandable(
                        familyTitle = "Vega",
                        extensions = state.vegaExtensions,
                        settings = s,
                        expanded = showVegaTimers,
                        onToggleExpand = { showVegaTimers = !showVegaTimers },
                        onChangeExtensionTime = onChangeExtensionTime
                    )

                    OledFamilyTimerExpandable(
                        familyTitle = "Zangetsu",
                        extensions = state.zangetsuExtensions,
                        settings = s,
                        expanded = showZangetsuTimers,
                        onToggleExpand = { showZangetsuTimers = !showZangetsuTimers },
                        onChangeExtensionTime = onChangeExtensionTime
                    )

                    OledFamilyTimerExpandable(
                        familyTitle = "SkyStream",
                        extensions = state.skyStreamExtensions,
                        settings = s,
                        expanded = showSkyStreamTimers,
                        onToggleExpand = { showSkyStreamTimers = !showSkyStreamTimers },
                        onChangeExtensionTime = onChangeExtensionTime
                    )

                    OledFamilyTimerExpandable(
                        familyTitle = "Hikari",
                        extensions = state.hikariExtensions,
                        settings = s,
                        expanded = showHikariTimers,
                        onToggleExpand = { showHikariTimers = !showHikariTimers },
                        onChangeExtensionTime = onChangeExtensionTime
                    )
                }
            }
        }

        item(key = "playback_start_label") {
            SectionEyebrow("PLAYBACK START & SPEED")
        }

        item(key = "playback_start_card") {
            OledGroupCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OledRadioRow(
                        title = "Play as soon as the first server is found",
                        subtitle = "Instant — falls back if a stream fails",
                        selected = s.playbackStartMode == PlaybackStartMode.FIRST_FOUND,
                        onClick = { onSelectStartMode(PlaybackStartMode.FIRST_FOUND) }
                    )

                    OledRadioRow(
                        title = "Wait for more servers first",
                        subtitle = "Or when every extension has finished",
                        selected = s.playbackStartMode == PlaybackStartMode.WAIT_FOR_MORE,
                        onClick = { onSelectStartMode(PlaybackStartMode.WAIT_FOR_MORE) }
                    )

                    HorizontalDivider(color = DividerLine)

                    OledSwitchRow(
                        title = "Always show the server list",
                        subtitle = if (s.alwaysShowServerList) {
                            "On — Play opens the server list"
                        } else {
                            "Off — Auto-plays straight away on first match"
                        },
                        checked = s.alwaysShowServerList,
                        onCheckedChange = onToggleAlwaysShowList
                    )

                    OledSwitchRow(
                        title = "Ask where to play",
                        subtitle = if (s.askWhereToPlay) {
                            "On — Ask before searching all servers vs origin only"
                        } else {
                            "Off — Play uses your server-search choices directly"
                        },
                        checked = s.askWhereToPlay,
                        onCheckedChange = onToggleAskWhereToPlay
                    )

                    HorizontalDivider(color = DividerLine)

                    Text(
                        text = "Default playback speed",
                        style = MaterialTheme.typography.titleMedium,
                        color = InkPrimary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(speedOptions, key = { "servers_spd_$it" }) { spd ->
                            val label = if (spd == 1.0f) "1x" else "${spd}x"
                            OledFilterChip(
                                text = label,
                                selected = state.defaultPlaybackSpeed == spd,
                                onClick = { onSelectPlaybackSpeed(spd) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OledSubPageHeader(
    title: String,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Back",
                tint = InkPrimary
            )
        }
        Text(
            text = title,
            fontSize = 28.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            color = InkPrimary
        )
    }
}

@Composable
private fun SectionEyebrow(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        color = InkSecondary,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

/**
 * Settings card surface: real blurred Liquid Glass when "Liquid Glass UI" is on
 * (App Customize), otherwise the regular crystal glass.
 */
@Composable
private fun Modifier.settingsGlass(cornerRadius: Dp, elevated: Boolean): Modifier {
    val glassConfig = LocalLiquidGlassUi.current
    val glassBackdrop = LocalGlassBackdrop.current
    return if (glassConfig.enabled && glassBackdrop != null) {
        this.liquidGlassSurface(
            cornerRadius = cornerRadius,
            elevated = elevated,
            backdrop = glassBackdrop,
            config = glassConfig
        )
    } else {
        this.kestrelCrystalGlass(cornerRadius = cornerRadius, elevated = elevated)
    }
}

/**
 * Dark, soft, fully blurred colour backdrop behind the Liquid Glass settings cards. No picture and
 * no hard shape edges: every colour is a wide radial gradient that melts into the next one, so it
 * looks like a heavily blurred photo on every Android version. The frosted glass cards then blur
 * it once more (blur slider) and add their milky veil on top.
 */
@Composable
private fun LiquidGlassWallpaper(
    blurPercent: Int,
    modifier: Modifier = Modifier
) {
    val light = KestrelTheme.colors.isLightTheme
    val blurFrac = blurPercent.coerceIn(0, 100) / 100f
    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            // As blur increases, bokeh orbs expand and soften; as blur decreases, they sharpen
            // so Increase/Decrease Blur is unmistakably visible behind every glass card.
            val softness = 0.42f + 0.58f * blurFrac

            fun blob(color: Color, cx: Float, cy: Float, radius: Float, a: Float): Brush =
                Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to color.copy(alpha = a),
                        (0.26f + 0.14f * softness) to color.copy(alpha = a * 0.82f),
                        (0.56f + 0.16f * softness) to color.copy(alpha = a * 0.34f),
                        0.88f to color.copy(alpha = a * 0.08f),
                        1.00f to Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = radius * (0.78f + 0.38f * blurFrac)
                )

            fun bokehOrb(color: Color, cx: Float, cy: Float, baseRadius: Float, a: Float): Brush =
                Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to color.copy(alpha = a),
                        (0.62f - 0.36f * blurFrac) to color.copy(alpha = a * 0.75f),
                        (0.84f - 0.18f * blurFrac) to color.copy(alpha = a * 0.22f),
                        1.00f to Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = baseRadius * (0.85f + 0.75f * blurFrac)
                )

            val base: Color
            val blobs: List<Brush>
            if (light) {
                base = Color(0xFFEAEDF5)
                blobs = listOf(
                    blob(Color(0xFFE8A24A), w * 0.04f, h * 0.18f, w * 0.90f, 0.54f),
                    blob(Color(0xFF4DB59A), w * 0.68f, h * 0.32f, w * 0.78f, 0.44f),
                    blob(Color(0xFF9B7CF0), w * 0.96f, h * 0.62f, w * 0.85f, 0.45f),
                    blob(Color(0xFF5C8EE6), w * 0.08f, h * 0.82f, w * 0.80f, 0.42f),
                    bokehOrb(Color(0xFFFFCF86), w * 0.24f, h * 0.24f, w * 0.20f, 0.42f),
                    bokehOrb(Color(0xFF8EF0D6), w * 0.74f, h * 0.52f, w * 0.22f, 0.38f)
                )
            } else {
                // Cool obsidian-sapphire & twilight-indigo smoked glass palette (zero muddy olive/brown)
                base = Color(0xFF05070E)
                blobs = listOf(
                    // deep midnight sapphire glow, top-right
                    blob(Color(0xFF1A2F63), w * 0.76f, h * 0.12f, w * 0.92f, 0.58f),
                    // soft twilight indigo veil, upper-left
                    blob(Color(0xFF1B2344), w * 0.08f, h * 0.18f, w * 0.86f, 0.54f),
                    // royal amethyst-violet depth, right-middle
                    blob(Color(0xFF3C255E), w * 0.82f, h * 0.42f, w * 0.82f, 0.50f),
                    // cool steel-cobalt atmospheric haze, left-middle
                    blob(Color(0xFF1D3558), w * 0.12f, h * 0.52f, w * 0.78f, 0.46f),
                    // subtle deep teal-slate refraction, lower-right
                    blob(Color(0xFF163D52), w * 0.78f, h * 0.76f, w * 0.76f, 0.44f),
                    // midnight indigo anchor, bottom-left
                    blob(Color(0xFF1F2248), w * 0.14f, h * 0.88f, w * 0.76f, 0.48f),
                    // crisp cool bokeh accents that visibly soften/blur as blurPercent increases
                    bokehOrb(Color(0xFF5678C8), w * 0.22f, h * 0.20f, w * 0.18f, 0.30f),
                    bokehOrb(Color(0xFF7D5CC8), w * 0.78f, h * 0.36f, w * 0.20f, 0.30f),
                    bokehOrb(Color(0xFF4C8BB8), w * 0.28f, h * 0.62f, w * 0.17f, 0.26f),
                    bokehOrb(Color(0xFF6A84B8), w * 0.74f, h * 0.80f, w * 0.19f, 0.24f)
                )
            }
            onDrawBehind {
                drawRect(color = base)
                blobs.forEach { drawRect(brush = it) }
            }
        }
    )
}

@Composable
private fun OledGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val liquid = KestrelTheme.liquidGlass
    val corner = if (liquid.enabled) liquid.cardCornerDp else 22.dp
    Column(
        modifier = modifier
            .fillMaxWidth()
            .posterReveal()
            .clip(RoundedCornerShape(corner))
            .settingsGlass(cornerRadius = corner, elevated = true),
        content = content
    )
}

@Composable
private fun SettingsMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    showChevron: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        val isLiquidGlass = LocalLiquidGlassUi.current.enabled
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(if (isLiquidGlass) Color.White.copy(alpha = 0.15f) else CrimsonIconBg)
                .then(
                    if (isLiquidGlass) {
                        Modifier.border(
                            width = 0.85.dp,
                            color = Color.White.copy(alpha = 0.42f),
                            shape = RoundedCornerShape(11.dp)
                        )
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isLiquidGlass) Color.White else CrimsonAccent,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = InkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showChevron) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = InkMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun TextOnlyMenuRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = InkPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = InkSecondary
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = InkMuted
        )
    }
}

@Composable
private fun OledSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onClear: () -> Unit
) {
    val liquid = KestrelTheme.liquidGlass
    val shape = CircleShape
    val liquidGlassConfig = LocalLiquidGlassUi.current
    val liquidGlassBackdrop = LocalGlassBackdrop.current
    val liquidGlassActive = liquidGlassConfig.enabled
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(
                if (liquidGlassActive && liquidGlassBackdrop != null) {
                    Modifier.liquidGlassSurface(
                        cornerRadius = 26.dp,
                        elevated = false,
                        backdrop = liquidGlassBackdrop,
                        config = liquidGlassConfig
                    )
                } else {
                    Modifier.kestrelSettingsGlass(
                        tokens = liquid,
                        cornerRadius = 26.dp,
                        elevated = value.isNotEmpty(),
                        accentTint = if (value.isNotEmpty()) CrimsonAccent else null,
                        fast = true
                    )
                }
            )
    ) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            textStyle = TextStyle(fontSize = 15.sp, color = InkPrimary),
            placeholder = {
                Text(
                    text = placeholder,
                    color = InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = InkSecondary
                )
            },
            trailingIcon = {
                if (value.isNotEmpty()) {
                    IconButton(onClick = onClear) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear",
                            tint = InkSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedTextColor = InkPrimary,
                unfocusedTextColor = InkPrimary,
                cursorColor = CrimsonAccent
            )
        )
    }
}

@Composable
private fun OledUrlTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSubmit: () -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = TextStyle(fontSize = 15.sp, color = InkPrimary),
        placeholder = {
            Text(
                text = placeholder,
                color = InkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Clear URL",
                        tint = InkSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = CrimsonAccent.copy(alpha = 0.7f),
            unfocusedBorderColor = Color.White.copy(alpha = 0.12f),
            focusedContainerColor = InputSurface,
            unfocusedContainerColor = InputSurface,
            focusedTextColor = InkPrimary,
            unfocusedTextColor = InkPrimary,
            cursorColor = CrimsonAccent
        )
    )
}

@Composable
private fun OledCrimsonButton(
    text: String,
    enabled: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = CrimsonAccent,
            contentColor = OnCrimson,
            disabledContainerColor = CrimsonMutedButton,
            disabledContentColor = Color.White.copy(alpha = 0.55f)
        )
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = Color.White
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun OledSquareIconAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color = InkPrimary,
    busy: Boolean = false
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(PillSurface)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .clickable(enabled = !busy, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = CrimsonAccent
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ExtensionPuzzleIcon(
    iconUrl: String?,
    fallbackTint: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(KestrelTheme.colors.surface),
        contentAlignment = Alignment.Center
    ) {
        val iconRequest = rememberKestrelImageRequest(
            url = iconUrl,
            headers = emptyMap(),
            width = 96,
            height = 96
        )
        if (iconRequest != null) {
            AsyncImage(
                model = iconRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Extension,
                contentDescription = null,
                tint = fallbackTint,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun OverviewStatColumn(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = InkPrimary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = InkSecondary
        )
    }
}

@Composable
private fun repoTypeLabel(type: RepoType): String = when (type) {
    RepoType.CLOUDSTREAM -> "CloudStream"
    RepoType.NUVIO -> "Nuvio"
    RepoType.STREMIO -> "Stremio"
    RepoType.VEGA -> "Vega"
    RepoType.ZANGETSU -> "Zangetsu"
    RepoType.SKYSTREAM -> "SkyStream"
    RepoType.HIKARI -> "Hikari"
    RepoType.ANYMEX -> "AnymeX"
    RepoType.LEGADO -> "Legado"
    RepoType.HOME_SERVER -> "Home Server"
}

@Composable
private fun MetadataPill(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(PillSurface)
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = InkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OledFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) CrimsonIconBg else PillSurface)
            .border(
                width = 1.dp,
                color = if (selected) CrimsonAccent.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(50)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) CrimsonAccent else InkSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun OledBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val accent = if (isError) CrimsonAccent else PluginGreen
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isError) CrimsonIconBg else Color(0xFF132219))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = InkPrimary,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = "Dismiss",
            tint = InkSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun OledSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedTrackColor = CrimsonAccent,
            checkedThumbColor = OnCrimson,
            uncheckedTrackColor = KestrelTheme.colors.surfaceHigh,
            uncheckedThumbColor = Color(0xFF9C9CA4),
            uncheckedBorderColor = Color.White.copy(alpha = 0.14f),
            disabledCheckedTrackColor = CrimsonMutedButton,
            disabledUncheckedTrackColor = KestrelTheme.colors.surface
        )
    )
}

@Composable
private fun OledSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) InkPrimary else InkMuted
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) InkSecondary else InkMuted
            )
        }
        OledSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

@Composable
private fun OledFamilyBlock(
    toggleTitle: String,
    toggleSubtitle: String,
    pickerTitle: String,
    pickerSubtitle: String,
    checked: Boolean,
    switchEnabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onOpenPicker: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OledSwitchRow(
            title = toggleTitle,
            subtitle = toggleSubtitle,
            checked = checked,
            enabled = switchEnabled,
            onCheckedChange = onCheckedChange
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(InputSurface)
                .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenPicker)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = pickerTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = InkPrimary
                )
                Text(
                    text = pickerSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = InkMuted
            )
        }
    }
}

@Composable
private fun OledFamilyTimerExpandable(
    familyTitle: String,
    extensions: List<InstalledServerExtension>,
    settings: ServerSearchSettings,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onChangeExtensionTime: (String, Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggleExpand)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = familyTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = InkPrimary
                )
                Text(
                    text = "${extensions.size} active extensions",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (expanded) "Hide" else "Show",
                    style = MaterialTheme.typography.labelLarge,
                    color = CrimsonAccent
                )
                Icon(
                    imageVector = if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = CrimsonAccent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            if (extensions.isEmpty()) {
                Text(
                    text = "No active $familyTitle extensions installed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    extensions.forEach { ext ->
                        val extSec = if (settings.sameSearchTimeForAll) {
                            settings.globalSearchTimeoutSec
                        } else {
                            settings.perExtensionTimeoutsSec[ext.id] ?: settings.globalSearchTimeoutSec
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(InputSurface)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = ext.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${extSec}s",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CrimsonAccent
                                )
                            }
                            Slider(
                                value = extSec.toFloat(),
                                enabled = !settings.sameSearchTimeForAll,
                                onValueChange = { onChangeExtensionTime(ext.id, it.roundToInt()) },
                                valueRange = 5f..60f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = CrimsonAccent,
                                    inactiveTrackColor = KestrelTheme.colors.surfaceHigh
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OledRadioRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(
                selectedColor = CrimsonAccent,
                unselectedColor = InkSecondary
            )
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = InkPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = InkSecondary
            )
        }
    }
}

@Composable
private fun ServerExtensionPickerDialog(
    family: RepoType,
    extensions: List<InstalledServerExtension>,
    selectedIds: Set<String>,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val familyLabel = repoTypeLabel(family)
    val filtered = remember(extensions, query) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) extensions
        else extensions.filter { it.name.lowercase(Locale.US).contains(q) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(CardSurface)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(24.dp))
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$familyLabel servers",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = InkPrimary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close",
                            tint = InkPrimary
                        )
                    }
                }

                Text(
                    text = "Only selected extensions are queried when the family toggle is off.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSecondary
                )

                OledSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search $familyLabel extensions",
                    onClear = { query = "" }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OledFilterChip(
                        text = "Select all",
                        selected = extensions.isNotEmpty() && selectedIds.size == extensions.size,
                        onClick = onSelectAll
                    )
                    OledFilterChip(
                        text = "Clear",
                        selected = selectedIds.isEmpty(),
                        onClick = onClearAll
                    )
                }

                if (filtered.isEmpty()) {
                    Text(
                        text = if (extensions.isEmpty()) {
                            "No enabled $familyLabel extensions installed yet."
                        } else {
                            "No $familyLabel extensions match \"$query\"."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        flingBehavior = rememberKestrelFling()
                    ) {
                        itemsIndexed(filtered, key = { idx, ext -> "${ext.id}_$idx" }) { _, ext ->
                            val isSelected = ext.id in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (isSelected) CrimsonIconBg else InputSurface)
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) CrimsonAccent.copy(alpha = 0.6f)
                                        else Color.White.copy(alpha = 0.08f),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .clickable { onToggle(ext.id) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { onToggle(ext.id) },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = CrimsonAccent,
                                        uncheckedColor = InkSecondary,
                                        checkmarkColor = OnCrimson
                                    )
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ext.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (isSelected) Color.White else InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = familyLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkSecondary
                                    )
                                }
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(CrimsonAccent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = "Selected",
                                            tint = OnCrimson,
                                            modifier = Modifier.size(15.dp)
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

@Composable
private fun NuvioSettingsDialog(
    target: ProviderSettingsUiTarget.NuvioConfig,
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (values: Map<String, String>, customHeaders: Map<String, String>) -> Unit
) {
    val fieldValues = remember(target) {
        mutableStateMapOf<String, String>().apply {
            target.fields.forEach { field ->
                if (field.type != ProviderSettingType.HEADER) {
                    put(field.key, field.currentValue)
                }
            }
        }
    }
    val headerRows = remember(target) {
        mutableStateListOf<Pair<String, String>>().apply {
            target.customHeaders.forEach { (k, v) -> add(k to v) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        titleContentColor = InkPrimary,
        textContentColor = InkSecondary,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "${target.displayName} settings",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (target.fields.isEmpty()) {
                    Text(
                        text = "This Nuvio provider does not define custom fields. You can configure HTTP headers (Cookie, User-Agent, Authorization) below.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary
                    )
                } else {
                    SettingsFieldsSection(fields = target.fields, values = fieldValues)
                }

                CustomHeadersSection(headers = headerRows)

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CrimsonAccent
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonAccent, contentColor = OnCrimson),
                onClick = {
                    val headerMap = headerRows
                        .mapNotNull { (k, v) ->
                            val key = k.trim()
                            val value = v.trim()
                            if (key.isNotEmpty() && value.isNotEmpty()) key to value else null
                        }
                        .toMap()
                    onSave(fieldValues.toMap(), headerMap)
                }
            ) {
                Text(if (isSaving) "Saving…" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel", color = InkSecondary)
            }
        }
    )
}

@Composable
private fun StremioSettingsDialog(
    target: ProviderSettingsUiTarget.StremioConfig,
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (manifestUrl: String, configValues: Map<String, String>, customHeaders: Map<String, String>) -> Unit
) {
    var manifestUrl by remember(target) { mutableStateOf(target.manifestUrl) }
    var showWebConfigure by remember(target) { mutableStateOf(false) }
    var capturedFromWeb by remember(target) { mutableStateOf(false) }
    val fieldValues = remember(target) {
        mutableStateMapOf<String, String>().apply {
            target.fields.forEach { field ->
                if (field.type != ProviderSettingType.HEADER) {
                    put(field.key, field.currentValue)
                }
            }
        }
    }
    val headerRows = remember(target) {
        mutableStateListOf<Pair<String, String>>().apply {
            target.customHeaders.forEach { (k, v) -> add(k to v) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurface,
        titleContentColor = InkPrimary,
        textContentColor = InkSecondary,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "${target.displayName} settings",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!target.configureWebUrl.isNullOrBlank()) {
                    Button(
                        onClick = { showWebConfigure = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonIconBg, contentColor = CrimsonAccent)
                    ) {
                        Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open Web Configurator")
                    }
                }

                Text(
                    text = "Manifest URL",
                    style = MaterialTheme.typography.labelLarge,
                    color = InkPrimary
                )
                OutlinedTextField(
                    value = manifestUrl,
                    onValueChange = {
                        manifestUrl = it
                        capturedFromWeb = false
                    },
                    singleLine = true,
                    placeholder = { Text("https://.../manifest.json") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = oledDialogFieldColors()
                )

                if (capturedFromWeb) {
                    Text(
                        text = "Configured manifest URL captured from web configurator. Tap Save to apply.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PluginGreen
                    )
                }

                if (target.fields.isNotEmpty()) {
                    SettingsFieldsSection(fields = target.fields, values = fieldValues)
                }

                CustomHeadersSection(headers = headerRows)

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CrimsonAccent
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSaving && manifestUrl.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonAccent, contentColor = OnCrimson),
                onClick = {
                    val headerMap = headerRows
                        .mapNotNull { (k, v) ->
                            val key = k.trim()
                            val value = v.trim()
                            if (key.isNotEmpty() && value.isNotEmpty()) key to value else null
                        }
                        .toMap()
                    onSave(manifestUrl.trim(), fieldValues.toMap(), headerMap)
                }
            ) {
                Text(if (isSaving) "Saving…" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel", color = InkSecondary)
            }
        }
    )

    val webUrl = target.configureWebUrl
    if (showWebConfigure && !webUrl.isNullOrBlank()) {
        StremioWebConfigureDialog(
            title = "${target.displayName} Configure",
            configureUrl = webUrl,
            onManifestCaptured = { capturedUrl ->
                manifestUrl = capturedUrl
                capturedFromWeb = true
                showWebConfigure = false
            },
            onDismiss = { showWebConfigure = false }
        )
    }
}

@Composable
private fun SettingsFieldsSection(
    fields: List<ProviderSettingField>,
    values: MutableMap<String, String>
) {
    fields.forEach { field ->
        when (field.type) {
            ProviderSettingType.HEADER -> {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = field.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = CrimsonAccent
                    )
                    if (field.description.isNotBlank()) {
                        Text(
                            text = field.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = InkMuted
                        )
                    }
                }
            }

            ProviderSettingType.TOGGLE -> {
                val checked = (values[field.key] ?: field.defaultValue).equals("true", ignoreCase = true)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = field.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkPrimary
                        )
                        if (field.description.isNotBlank()) {
                            Text(
                                text = field.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = InkMuted
                            )
                        }
                    }
                    OledSwitch(
                        checked = checked,
                        onCheckedChange = { values[field.key] = if (it) "true" else "false" }
                    )
                }
            }

            ProviderSettingType.SELECT -> {
                var expanded by remember(field.key) { mutableStateOf(false) }
                val currentVal = values[field.key] ?: field.defaultValue
                val currentLabel = field.options.firstOrNull { it.value == currentVal }?.label
                    ?: currentVal.ifBlank { "Select…" }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = field.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = InkPrimary
                    )
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = currentLabel,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.ArrowDropDown,
                                    contentDescription = null,
                                    tint = InkSecondary
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = false,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                disabledTextColor = InkPrimary,
                                disabledBorderColor = Color.White.copy(alpha = 0.14f),
                                disabledContainerColor = InputSurface
                            )
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { expanded = true }
                        )
                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false }
                        ) {
                            field.options.forEach { opt ->
                                DropdownMenuItem(
                                    text = { Text(opt.label) },
                                    onClick = {
                                        values[field.key] = opt.value
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            ProviderSettingType.PASSWORD -> {
                var reveal by remember(field.key) { mutableStateOf(false) }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = field.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = InkPrimary
                    )
                    OutlinedTextField(
                        value = values[field.key].orEmpty(),
                        onValueChange = { values[field.key] = it },
                        singleLine = true,
                        visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { reveal = !reveal }) {
                                Icon(
                                    imageVector = if (reveal) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = null,
                                    tint = InkSecondary
                                )
                            }
                        },
                        placeholder = if (field.description.isNotBlank()) {
                            { Text(field.description, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        } else null,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = oledDialogFieldColors()
                    )
                }
            }

            ProviderSettingType.NUMBER,
            ProviderSettingType.TEXT -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = field.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = InkPrimary
                    )
                    OutlinedTextField(
                        value = values[field.key].orEmpty(),
                        onValueChange = { values[field.key] = it },
                        singleLine = true,
                        keyboardOptions = if (field.type == ProviderSettingType.NUMBER) {
                            KeyboardOptions(keyboardType = KeyboardType.Number)
                        } else {
                            KeyboardOptions.Default
                        },
                        placeholder = if (field.description.isNotBlank()) {
                            { Text(field.description, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        } else null,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = oledDialogFieldColors()
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomHeadersSection(
    headers: MutableList<Pair<String, String>>
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Custom HTTP Headers",
                style = MaterialTheme.typography.labelLarge,
                color = CrimsonAccent
            )
            TextButton(onClick = { headers.add("" to "") }) {
                Text(text = "+ Add header", color = InkPrimary)
            }
        }

        headers.forEachIndexed { index, pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = pair.first,
                    onValueChange = { headers[index] = it to pair.second },
                    singleLine = true,
                    placeholder = { Text("Header") },
                    modifier = Modifier.weight(0.42f),
                    shape = RoundedCornerShape(12.dp),
                    colors = oledDialogFieldColors()
                )
                OutlinedTextField(
                    value = pair.second,
                    onValueChange = { headers[index] = pair.first to it },
                    singleLine = true,
                    placeholder = { Text("Value") },
                    modifier = Modifier.weight(0.58f),
                    shape = RoundedCornerShape(12.dp),
                    colors = oledDialogFieldColors()
                )
                IconButton(onClick = { headers.removeAt(index) }) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Remove header",
                        tint = Color(0xFFFB7185)
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
private fun StremioWebConfigureDialog(
    title: String,
    configureUrl: String,
    onManifestCaptured: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            shape = RoundedCornerShape(24.dp),
            color = CardSurface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close configurator",
                            tint = InkSecondary
                        )
                    }
                }

                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    factory = { ctx ->
                        runCatching {
                            WebView(ctx).apply {
                            fun tryCaptureManifestUrl(rawUrl: String): Boolean {
                                val normalized = extractConfiguredStremioManifestUrl(rawUrl) ?: return false
                                post { onManifestCaptured(normalized) }
                                return true
                            }

                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.setSupportMultipleWindows(true)
                            settings.javaScriptCanOpenWindowsAutomatically = true
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                            addJavascriptInterface(
                                object {
                                    @JavascriptInterface
                                    fun onUrlCaptured(raw: String?) {
                                        if (!raw.isNullOrBlank()) {
                                            tryCaptureManifestUrl(raw)
                                        }
                                    }
                                },
                                "__kestrelStremio"
                            )

                            webChromeClient = object : WebChromeClient() {
                                override fun onCreateWindow(
                                    view: WebView?,
                                    isDialog: Boolean,
                                    isUserGesture: Boolean,
                                    resultMsg: Message?
                                ): Boolean {
                                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                    val popup = WebView(ctx).apply {
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                v: WebView?,
                                                req: WebResourceRequest?
                                            ): Boolean {
                                                val target = req?.url?.toString().orEmpty()
                                                if (tryCaptureManifestUrl(target)) {
                                                    return true
                                                }
                                                view?.loadUrl(target)
                                                return true
                                            }
                                        }
                                    }
                                    transport.webView = popup
                                    resultMsg.sendToTarget()
                                    return true
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val url = request?.url?.toString().orEmpty()
                                    return tryCaptureManifestUrl(url)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    val hookJs = """
                                        (function() {
                                          if (window.__kestrelHooked) return;
                                          window.__kestrelHooked = true;
                                          var origOpen = window.open;
                                          window.open = function(u) {
                                            try {
                                              if (u && window.__kestrelStremio) window.__kestrelStremio.onUrlCaptured(String(u));
                                            } catch (e) {}
                                            return origOpen ? origOpen.apply(window, arguments) : null;
                                          };
                                          if (navigator.clipboard && navigator.clipboard.writeText) {
                                            var origCopy = navigator.clipboard.writeText.bind(navigator.clipboard);
                                            navigator.clipboard.writeText = function(text) {
                                              try {
                                                if (text && window.__kestrelStremio) window.__kestrelStremio.onUrlCaptured(String(text));
                                              } catch (e) {}
                                              return origCopy(text);
                                            };
                                          }
                                        })();
                                    """.trimIndent()
                                    view?.evaluateJavascript(hookJs, null)
                                }
                            }
                            loadUrl(configureUrl)
                            }
                        }.getOrElse {
                            android.widget.TextView(ctx).apply {
                                text = "Web configurator is unavailable on this device. Paste the configured manifest URL in the field above."
                                setTextColor(android.graphics.Color.WHITE)
                                val pad = (24 * ctx.resources.displayMetrics.density).toInt()
                                setPadding(pad, pad, pad, pad)
                            }
                        }
                    }
                )
            }
        }
    }
}

private fun extractConfiguredStremioManifestUrl(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return null
    val lower = trimmed.lowercase(Locale.US)

    if (lower.startsWith("stremio://")) {
        val rest = trimmed.substring("stremio://".length).trimStart('/')
        return if (rest.startsWith("http://", ignoreCase = true) ||
            rest.startsWith("https://", ignoreCase = true)
        ) {
            rest
        } else {
            "https://$rest"
        }
    }

    if ("web.stremio.com" in lower && "addon=" in lower) {
        val encodedAddon = trimmed.substringAfter("addon=").substringBefore('&')
        val decoded = runCatching { URLDecoder.decode(encodedAddon, "UTF-8") }.getOrNull()?.trim()
        if (!decoded.isNullOrBlank()) {
            return extractConfiguredStremioManifestUrl(decoded) ?: decoded
        }
    }

    val pathPart = lower.substringBefore('?').substringBefore('#')
    if (pathPart.endsWith("/manifest.json")) {
        return trimmed
    }

    return null
}

@Composable
private fun oledDialogFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = CrimsonAccent.copy(alpha = 0.7f),
    unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
    focusedContainerColor = InputSurface,
    unfocusedContainerColor = InputSurface,
    focusedTextColor = InkPrimary,
    unfocusedTextColor = InkPrimary,
    cursorColor = CrimsonAccent
)

private fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "${bytes} B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MangaSourcePage(
    state: MangaSourceUiState,
    onBack: () -> Unit,
    onRepoInputChanged: (String) -> Unit,
    onAddRepo: () -> Unit,
    onOpenRepo: (String) -> Unit,
    onRefreshRepo: (String) -> Unit,
    onDeleteRepo: (String) -> Unit,
    onRestoreDefaults: () -> Unit,
    onDismissBanner: () -> Unit
) {
    val navClearance = kestrelNavClearance()
    val banner = state.bannerMessage
    val mangaCounts by produceState(
        initialValue = 0 to emptyMap<String, Pair<Int, Int>>(),
        state.extensions
    ) {
        value = withContext(Dispatchers.Default) {
            var installedAll = 0
            val perRepo = HashMap<String, IntArray>()
            state.extensions.forEach { ext ->
                val arr = perRepo.getOrPut(ext.repoId) { IntArray(2) }
                arr[0] = arr[0] + 1
                if (ext.installState == MangaExtensionInstallState.INSTALLED) {
                    arr[1] = arr[1] + 1
                    installedAll++
                }
            }
            installedAll to perRepo.mapValues { (_, counts) -> counts[0] to counts[1] }
        }
    }
    val installedTotal = mangaCounts.first
    val mangaCountsByRepo = mangaCounts.second

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        flingBehavior = rememberKestrelFling()
    ) {
        item(key = "manga_header") {
            OledSubPageHeader(title = "Manga Source", onBack = onBack)
        }

        if (!banner.isNullOrBlank()) {
            item(key = "manga_banner") {
                OledBanner(
                    message = banner,
                    isError = state.bannerIsError,
                    onDismiss = onDismissBanner
                )
            }
        }

        item(key = "manga_overview") {
            OledGroupCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetadataPill("${state.repos.size} repos")
                        MetadataPill("${state.extensions.size} extensions")
                        MetadataPill("$installedTotal installed")
                    }
                    Text(
                        text = "Aniyomi / Keiyoushi manga extension repositories. Install a source, then read manga from the Manga tab.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary
                    )
                }
            }
        }

        item(key = "manga_add_label") {
            SectionEyebrow("ADD REPOSITORY")
        }

        item(key = "manga_add_card") {
            OledGroupCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OledUrlTextField(
                        value = state.repoInput,
                        onValueChange = onRepoInputChanged,
                        placeholder = "Aniyomi repository URL (index.min.json / index.json)",
                        onSubmit = onAddRepo
                    )
                    OledCrimsonButton(
                        text = "Add repository",
                        enabled = state.repoInput.isNotBlank() && !state.isAddingRepo,
                        busy = state.isAddingRepo,
                        onClick = onAddRepo
                    )
                }
            }
        }

        item(key = "manga_repos_label") {
            SectionEyebrow("REPOSITORIES (${state.repos.size})")
        }

        if (state.repos.isEmpty()) {
            item(key = "manga_repos_empty") {
                OledGroupCard {
                    Text(
                        text = "No repositories yet. Default Aniyomi repositories are being added...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(state.repos, key = { it.id }, contentType = { "manga_repo_card" }) { repo ->
                val counts = mangaCountsByRepo[repo.id]
                val extCount = counts?.first ?: 0
                val installedCount = counts?.second ?: 0
                OledGroupCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenRepo(repo.id) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(CrimsonIconBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = repo.badgeLabel.ifBlank { repo.name.take(3).uppercase(Locale.US) },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = CrimsonAccent,
                                maxLines = 1
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = repo.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                color = InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$extCount extensions • $installedCount installed",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSecondary
                            )
                            if (!repo.isHealthy && !repo.lastError.isNullOrBlank()) {
                                Text(
                                    text = repo.lastError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CrimsonAccent,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(onClick = { onRefreshRepo(repo.id) }) {
                            if (repo.id in state.refreshingRepoIds) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = CrimsonAccent
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Refresh",
                                    tint = InkSecondary
                                )
                            }
                        }
                        IconButton(onClick = { onDeleteRepo(repo.id) }) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Remove",
                                tint = InkSecondary
                            )
                        }
                    }
                }
            }
        }

        item(key = "manga_restore") {
            OledGroupCard {
                TextOnlyMenuRow(
                    title = "Restore default repositories",
                    subtitle = "Re-add the Aniyomi, Keiyoushi and other built-in manga repositories.",
                    onClick = onRestoreDefaults
                )
            }
        }
    }
}

@Composable
private fun MangaRepoDetailPage(
    state: MangaSourceUiState,
    repo: MangaRepoConfig,
    onBack: () -> Unit,
    onSearchChanged: (String) -> Unit,
    onTestAll: (String) -> Unit,
    onInstallAll: (String) -> Unit,
    onTest: (String) -> Unit,
    onInstall: (MangaExtensionMetadata) -> Unit,
    onUninstall: (String) -> Unit,
    onDismissBanner: () -> Unit
) {
    val navClearance = kestrelNavClearance()
    val banner = state.bannerMessage
    val query = state.searchQuery.trim().lowercase(Locale.US)
    val listState = rememberLazyListState()
    var visibleLimit by remember(repo.id, query) { mutableIntStateOf(36) }
    val derivedManga by produceState(
        initialValue = Triple(emptyList<MangaExtensionMetadata>(), false, 0),
        state.extensions,
        repo.id,
        query
    ) {
        value = withContext(Dispatchers.Default) {
            val repoExts = state.extensions.filter { it.repoId == repo.id }
            val filtered = if (query.isEmpty()) {
                repoExts
            } else {
                repoExts.filter {
                    it.name.lowercase(Locale.US).contains(query) ||
                        it.packageName.lowercase(Locale.US).contains(query) ||
                        it.lang.lowercase(Locale.US).contains(query)
                }
            }
            val notInst = filtered.count { it.installState != MangaExtensionInstallState.INSTALLED }
            Triple(filtered, repoExts.isEmpty(), notInst)
        }
    }
    val visible = derivedManga.first
    val repoExtensionsEmpty = derivedManga.second
    val notInstalledCount = derivedManga.third
    val pagedVisible = remember(visible, visibleLimit) {
        if (visible.size <= visibleLimit) visible else visible.take(visibleLimit)
    }
    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= (visibleLimit - 10)
        }
    }
    LaunchedEffect(shouldLoadMore, visible.size) {
        if (shouldLoadMore && visibleLimit < visible.size) {
            visibleLimit += 40
        }
    }
    val testingAll = repo.id in state.testingAllRepoIds
    val installingAll = repo.id in state.installingAllRepoIds

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        flingBehavior = rememberKestrelFling()
    ) {
        item(key = "repo_header") {
            OledSubPageHeader(title = repo.name, onBack = onBack)
        }

        if (!banner.isNullOrBlank()) {
            item(key = "repo_banner") {
                OledBanner(
                    message = banner,
                    isError = state.bannerIsError,
                    onDismiss = onDismissBanner
                )
            }
        }

        item(key = "repo_search") {
            OledSearchField(
                value = state.searchQuery,
                onValueChange = onSearchChanged,
                placeholder = "Search this repo...",
                onClear = { onSearchChanged("") }
            )
        }

        item(key = "repo_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OledCrimsonButton(
                    text = if (testingAll) "Testing..." else "Test all (${visible.size})",
                    enabled = visible.isNotEmpty() && !testingAll,
                    busy = testingAll,
                    onClick = { onTestAll(repo.id) },
                    modifier = Modifier.weight(1f)
                )
                OledCrimsonButton(
                    text = if (installingAll) "Installing..." else "Install all ($notInstalledCount)",
                    enabled = notInstalledCount > 0 && !installingAll,
                    busy = installingAll,
                    onClick = { onInstallAll(repo.id) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (visible.isEmpty()) {
            item(key = "repo_empty") {
                OledGroupCard {
                    Text(
                        text = if (repoExtensionsEmpty) "This repository has no extensions." else "No extensions match your search.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(pagedVisible, key = { it.id }, contentType = { "manga_ext_card" }) { ext ->
                MangaExtensionCard(
                    extension = ext,
                    testResult = state.testResults[ext.id],
                    isTesting = ext.id in state.testingIds,
                    isBusy = ext.id in state.busyIds,
                    onTest = { onTest(ext.id) },
                    onInstall = { onInstall(ext) },
                    onUninstall = { onUninstall(ext.id) }
                )
            }
        }
    }
}

@Composable
private fun MangaExtensionCard(
    extension: MangaExtensionMetadata,
    testResult: com.kestrel.domain.model.MangaExtensionTestResult?,
    isTesting: Boolean,
    isBusy: Boolean,
    onTest: () -> Unit,
    onInstall: () -> Unit,
    onUninstall: () -> Unit
) {
    val installed = extension.installState == MangaExtensionInstallState.INSTALLED
    val installing = isBusy || extension.installState == MangaExtensionInstallState.INSTALLING

    OledGroupCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ExtensionPuzzleIcon(
                    iconUrl = extension.iconUrl,
                    fallbackTint = CrimsonAccent
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = extension.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${extension.lang.uppercase(Locale.US)} · v${extension.versionName} · ${extension.packageName} · v${extension.versionCode}",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (extension.isNsfw) {
                        Text(
                            text = "NSFW",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = CrimsonAccent
                        )
                    }
                }
            }

            if (testResult != null) {
                val ok = testResult.isReachable
                Text(
                    text = if (ok) {
                        "Reachable • HTTP ${testResult.statusCode} • ${testResult.latencyMs} ms"
                    } else {
                        "Unreachable • ${testResult.error ?: "HTTP ${testResult.statusCode}"}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ok) PluginGreen else CrimsonAccent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (extension.installState == MangaExtensionInstallState.ERROR && !extension.lastError.isNullOrBlank()) {
                Text(
                    text = extension.lastError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = CrimsonAccent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MangaActionButton(
                    text = if (isTesting) "Testing..." else "Test",
                    filled = false,
                    enabled = !isTesting,
                    busy = isTesting,
                    onClick = onTest,
                    modifier = Modifier.weight(1f)
                )
                MangaActionButton(
                    text = when {
                        installing -> "Installing..."
                        installed -> "Uninstall"
                        extension.installState == MangaExtensionInstallState.ERROR -> "Retry"
                        else -> "Install"
                    },
                    filled = !installed,
                    enabled = !installing,
                    busy = installing,
                    onClick = if (installed) onUninstall else onInstall,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun MangaActionButton(
    text: String,
    filled: Boolean,
    enabled: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(42.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (filled) CrimsonAccent else PillSurface,
            contentColor = if (filled) OnCrimson else InkPrimary,
            disabledContainerColor = if (filled) CrimsonMutedButton else PillSurface,
            disabledContentColor = Color.White.copy(alpha = 0.55f)
        )
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = Color.White
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
