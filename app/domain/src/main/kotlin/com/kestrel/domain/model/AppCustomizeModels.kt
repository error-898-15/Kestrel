// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class UiLayoutMode {
    MODERN_HUB,
    CLASSIC_KESTREL
}

@Serializable
enum class AppDeviceMode(
    val displayName: String,
    val subtitle: String
) {
    AUTO("Auto", "Phone layout on phones, TV layout on Android TV"),
    PHONE("Phone", "Force touch-first Phone UI on all screens"),
    TV("TV", "Force D-Pad remote TV UI on all screens")
}

@Serializable
enum class TvUiLayout(
    val displayName: String,
    val subtitle: String
) {
    MODERN_SIDEBAR(
        "Modern View",
        "Collapsible left sidebar rail, ambient hero & streaming hubs"
    ),
    CLASSIC_TOP_BAR(
        "Classic View",
        "Floating top navigation bar, featured billboard & expand-on-focus cards"
    ),
    GRID_DISCOVERY(
        "Grid View",
        "High-density multi-column catalog grid with left sidebar & quick filters"
    )
}

@Serializable
enum class TvCardStyle(val displayName: String) {
    LANDSCAPE("Landscape (16:9)"),
    POSTER("Poster (2:3)")
}

@Serializable
enum class TvPlayerUiStyle(
    val displayName: String,
    val subtitle: String
) {
    CLASSIC_HUD(
        "Classic Pill Bar",
        "Bottom quality/speed/resize/language pills with center play button"
    ),
    CINEMA_DOCK(
        "Cinema Minimal Dock",
        "Minimal HUD with ends-at clock, circular icons & frosted audio dock"
    )
}

@Serializable
enum class TvHomeHeaderStyle(
    val displayName: String,
    val subtitle: String
) {
    CLASSIC(
        "Existing Header",
        "Keep the original Kestrel framed TV header design unchanged"
    ),
    CINEMATIC_HERO(
        "New Dynamic Header",
        "Full-bleed dynamic hero with D-pad sync, rich metadata & 7s auto-trailer"
    )
}

@Serializable
enum class TvSearchStyle(
    val displayName: String,
    val subtitle: String
) {
    MODERN(
        "Modern",
        "On-screen D-Pad keyboard, live suggestions & streaming network filters"
    ),
    CLASSIC(
        "Classic",
        "Traditional search bar with recent searches & provider rows"
    )
}

@Serializable
enum class TvSettingsStyle(
    val displayName: String,
    val subtitle: String
) {
    SIDEBAR("Default", "Standard layout with cards"),
    MINIMAL("Minimal", "Simple, flat layout"),
    TOP_BAR("Top Bar", "Navigation tabs at the top")
}

@Serializable
enum class TvAppFont(
    val displayName: String,
    val subtitle: String
) {
    INTER("Inter", "Clean geometric sans-serif (Default)"),
    SYSTEM("System Default", "Device system typeface"),
    SERIF("Editorial Serif", "Classic serif headings & titles"),
    MONOSPACE("Mono Tech", "Crisp monospaced technical styling"),
    CURSIVE("Expressive", "Soft stylized display typeface")
}

@Serializable
enum class TvAppLanguage(
    val displayName: String,
    val languageTag: String
) {
    SYSTEM("System default", ""),
    ENGLISH("English", "en"),
    BENGALI("বাংলা (Bengali)", "bn"),
    HINDI("हिन्दी (Hindi)", "hi"),
    SPANISH("Español", "es"),
    FRENCH("Français", "fr"),
    GERMAN("Deutsch", "de"),
    JAPANESE("日本語 (Japanese)", "ja"),
    KOREAN("한국어 (Korean)", "ko"),
    ARABIC("العربية (Arabic)", "ar")
}

@Serializable
enum class TvExperienceMode(
    val displayName: String,
    val subtitle: String
) {
    ESSENTIAL("Essential", "Streamlined everyday TV settings"),
    ADVANCED("Advanced", "Full controls for layout, audio/video, buffers & diagnostics")
}

@Serializable
enum class TvEpisodeClickAction(
    val displayName: String,
    val subtitle: String
) {
    DIRECT_PLAY("Direct Play", "Resolve and play immediately using server rules"),
    SERVER_LIST("Server List", "Always open the stream source drawer for the episode"),
    MENU("Options Overlay", "Show quick episode action menu before playing")
}

@Serializable
enum class TvStreamBadgePosition(
    val displayName: String
) {
    BOTTOM("Bottom"),
    TOP("Top"),
    INLINE("Inline")
}

@Serializable
enum class TvContinueWatchingStyle(
    val displayName: String,
    val subtitle: String
) {
    CARD("Card", "Standard 16:9 artwork card"),
    WIDE("Wide", "Extra-wide cinema banner card"),
    POSTER("Poster", "Compact 2:3 vertical poster")
}

@Serializable
enum class TvContinueWatchingSort(
    val displayName: String,
    val subtitle: String
) {
    DEFAULT("Default", "Sort all items by recency"),
    STREAMING_STYLE("Streaming Style", "Active series first, movies & others after"),
    SEPARATE_UPCOMING("Separate Movies / Series", "Group ongoing series first before finished/movies")
}

@Serializable
enum class TvPosterWidthPreset(
    val displayName: String,
    val scaleFactor: Float
) {
    COMPACT("Compact", 0.82f),
    DENSE("Dense", 0.90f),
    STANDARD("Standard", 0.96f),
    BALANCED("Balanced", 1.00f),
    COMFORT("Comfort", 1.12f),
    LARGE("Large", 1.24f)
}

@Serializable
enum class TvPosterCornerRadius(
    val displayName: String,
    val radiusDp: Int
) {
    SHARP("Sharp", 0),
    SUBTLE("Subtle", 6),
    CLASSIC("Classic", 10),
    ROUNDED("Rounded", 14),
    PILL("Pill", 22)
}

@Serializable
enum class TvDecoderPriority(
    val displayName: String,
    val subtitle: String
) {
    HARDWARE_FIRST("Hardware First", "Prefer hardware MediaCodec decoders (Recommended)"),
    DEVICE_DEFAULT("Device Default", "Follow Android TV system codec order"),
    SOFTWARE_FALLBACK("Software Priority", "Prefer software decoders for problematic streams")
}

@Serializable
enum class TvAutoFrameRateMode(
    val displayName: String,
    val subtitle: String
) {
    OFF("Off", "Keep TV display refresh rate unchanged"),
    SEAMLESS_ONLY("Seamless Only", "Switch refresh rate only without black screen flicker"),
    ALWAYS("Always", "Match display refresh rate to video frame rate")
}

@Serializable
enum class TvDolbyVisionMode(
    val displayName: String,
    val subtitle: String
) {
    AUTO("Auto (Recommended)", "Use native hardware Dolby Vision / HDR decoding"),
    SDR_FALLBACK("Prefer SDR Fallback", "Prefer standard dynamic range streams when available"),
    FORCE_HDR("Prefer HDR / DV", "Prioritize high dynamic range video tracks")
}

@Serializable
enum class StreamingServiceFilter(val label: String) {
    ALL("All"),
    APPLE_TV("Apple TV+"),
    NETFLIX("Netflix"),
    PRIME_VIDEO("Prime Video"),
    DISNEY_PLUS("Disney+"),
    MAX("Max"),
    ANIME("Anime")
}

@Serializable
enum class AppThemePreset(
    val displayName: String,
    val swatchHex: Long
) {
    CUSTOM("Custom", 0xFFEC2E47),
    WHITE("White", 0xFFFFFFFF),
    CRIMSON("Crimson", 0xFFE53935),
    OCEAN("Ocean", 0xFF2563EB),
    VIOLET("Violet", 0xFFA855F7),
    EMERALD("Emerald", 0xFF10B981),
    AMBER("Amber", 0xFFF59E0B),
    ROSE("Rose", 0xFFF43F5E)
}

@Serializable
data class AppAppearanceSettings(
    val themePreset: AppThemePreset = AppThemePreset.CRIMSON,
    val customAccentHex: String = "#EC2E47",
    val amoledBlack: Boolean = true,
    // TV Font & Language preferences (defaulted for full Phone compatibility)
    val tvAppFont: TvAppFont = TvAppFont.INTER,
    val tvAppLanguage: TvAppLanguage = TvAppLanguage.SYSTEM
)

@Serializable
data class AppCustomizeSettings(
    val uiLayoutMode: UiLayoutMode = UiLayoutMode.MODERN_HUB,
    val tallHeroHeader: Boolean = true,
    val heroHeightDp: Int = 580,
    val showStreamingServices: Boolean = true,
    val verticalEpisodeList: Boolean = true,
    val showProviderButton: Boolean = true,
    val dynamicBackground: Boolean = true,
    // App Layout & TV UI preferences (existing — untouched defaults)
    val appDeviceMode: AppDeviceMode = AppDeviceMode.AUTO,
    val tvUiLayout: TvUiLayout = TvUiLayout.MODERN_SIDEBAR,
    val tvCardStyle: TvCardStyle = TvCardStyle.LANDSCAPE,
    val tvNetflixStyleHome: Boolean = true,
    val tvShowWatchlistOnHome: Boolean = true,
    val tvFullscreenHero: Boolean = true,
    val tvSettingsStyle: TvSettingsStyle = TvSettingsStyle.SIDEBAR,
    val tvProfilePickerOnLaunch: Boolean = false,
    val tvPureBlackSurfaces: Boolean = false,
    val tvPosterScale: Float = 1.0f,
    // TV Details: size of episode thumbnails / episode text (1.0 = old size, default 130%, max 200%)
    val tvEpisodeScale: Float = 1.3f,
    val tvEpisodeTextScale: Float = 1.3f,
    val tvPlayerUiStyle: TvPlayerUiStyle = TvPlayerUiStyle.CLASSIC_HUD,
    // TV Home Header Style: Classic (existing) or Cinematic Hero (full-bleed + 7s auto-trailer)
    val tvHomeHeaderStyle: TvHomeHeaderStyle = TvHomeHeaderStyle.CINEMATIC_HERO,
    // TV Home & Streaming Service header size (1.0 = default aesthetic header size)
    val tvHeaderScale: Float = 1.0f,
    // TV Classic Pill Bar player: initial HUD buttons scale only (popups stay default size)
    val tvClassicPlayerButtonScale: Float = 1.0f,
    // TV Cinema Minimal Dock player: dock buttons + inner overlay UI scale
    val tvCinemaPlayerUiScale: Float = 1.0f,
    // TV Search screen style: Modern (default) or Classic
    val tvSearchStyle: TvSearchStyle = TvSearchStyle.MODERN,

    // ==================== NEW TV LAYOUT & EXPERIENCE SETTINGS ====================
    val tvExperienceMode: TvExperienceMode = TvExperienceMode.ADVANCED,

    // Layout -> Home Content
    val tvCollapseSidebar: Boolean = true,
    val tvModernSidebar: Boolean = true,
    val tvShowDiscoverSection: Boolean = true,
    val tvShowCatalogType: Boolean = true,
    val tvHideUnreleasedContent: Boolean = false,
    val tvShowOverallRatings: Boolean = true,

    // Layout -> Detail Page
    val tvEpisodeClickAction: TvEpisodeClickAction = TvEpisodeClickAction.DIRECT_PLAY,
    val tvBlurUnwatchedEpisodes: Boolean = false,
    val tvShowEpisodeRatings: Boolean = true,
    val tvAutoPlayTrailers: Boolean = false,
    val tvTrailerDelaySec: Int = 7,
    val tvShowTrailerButton: Boolean = true,
    val tvShowFullReleaseDate: Boolean = false,

    // Layout -> Streams
    val tvStreamSizeBadges: Boolean = true,
    val tvStreamBadgePosition: TvStreamBadgePosition = TvStreamBadgePosition.BOTTOM,
    val tvShowAddonLogos: Boolean = true,

    // Layout -> Continue Watching
    val tvContinueWatchingStyle: TvContinueWatchingStyle = TvContinueWatchingStyle.CARD,
    val tvUseEpisodeThumbnailsInCw: Boolean = true,
    val tvBlurUnwatchedInCw: Boolean = false,
    val tvContinueWatchingSort: TvContinueWatchingSort = TvContinueWatchingSort.DEFAULT,

    // Layout -> Focused Poster
    val tvExpandFocusedPosterToBackdrop: Boolean = false,
    val tvBackdropExpandDelaySec: Int = 3,
    val tvAutoplayTrailerOnFocus: Boolean = false,

    // Layout -> Poster Card Style
    val tvPosterWidthPreset: TvPosterWidthPreset = TvPosterWidthPreset.BALANCED,
    val tvPosterCornerRadius: TvPosterCornerRadius = TvPosterCornerRadius.ROUNDED,
    val tvCardDepthEffect: Boolean = false,

    // ==================== NEW TV PLAYBACK SETTINGS ====================
    // Playback -> General
    val tvLoadingOverlay: Boolean = true,
    val tvPauseOverlay: Boolean = true,
    val tvOsdClock: Boolean = true,
    val tvSkipIntroButton: Boolean = true,
    val tvAutoSkipIntro: Boolean = false,
    val tvAutoSkipRecap: Boolean = false,
    val tvAutoSkipOutro: Boolean = false,
    val tvAutoSkipCredits: Boolean = false,

    // Playback -> Player & Stream Selection
    val tvReuseLastLink: Boolean = true,
    val tvAutoPlayNextEpisode: Boolean = true,
    val tvNextEpisodeThresholdPercent: Int = 95,
    val tvShowLoadingStatus: Boolean = true,

    // Playback -> Audio & Video
    val tvPreferredAudioLang: String = "system",
    val tvSecondaryAudioLang: String = "en",
    val tvSkipSilence: Boolean = false,
    val tvDecoderPriority: TvDecoderPriority = TvDecoderPriority.HARDWARE_FIRST,
    val tvTunnelledPlayback: Boolean = false,
    val tvAutoFrameRateMode: TvAutoFrameRateMode = TvAutoFrameRateMode.SEAMLESS_ONLY,
    val tvDolbyVisionMode: TvDolbyVisionMode = TvDolbyVisionMode.AUTO,

    // Playback -> Subtitles
    val tvPreferredSubtitleLang: String = "off",
    val tvSecondarySubtitleLang: String = "en",
    val tvUseForcedSubtitles: Boolean = true,
    val tvSubtitleSizePercent: Int = 100,
    val tvSubtitleVerticalOffsetPercent: Int = 5,
    val tvSubtitleBold: Boolean = false,
    val tvSubtitleTextColorHex: Long = 0xFFFFFFFF,
    val tvSubtitleBgColorHex: Long = 0x00000000,
    val tvSubtitleOutline: Boolean = true,
    val tvSubtitleOutlineColorHex: Long = 0xFF000000,

    // Playback -> Buffer & Network
    val tvCustomPlaybackBuffers: Boolean = false,
    val tvMinBufferMs: Int = 15_000,
    val tvMaxBufferMs: Int = 36_000,
    val tvBufferForPlaybackMs: Int = 1_500,
    val tvLowMemoryBufferMode: Boolean = false,

    // ==================== NEW TV ADVANCED SETTINGS ====================
    val tvFastHorizontalNav: Boolean = false,
    val tvSmoothFocusScrolling: Boolean = true,
    val tvRgb565ImageDecoding: Boolean = true,
    val tvRememberLastProfile: Boolean = true,
    val tvFullExitOnBack: Boolean = false,
    val tvPlaybackStatsOverlay: Boolean = false,

    // ==================== PHONE NAVIGATION BAR CUSTOMIZATION ====================
    val navBarStyle: NavBarStyleMode = NavBarStyleMode.ADAPTIVE,
    val navBarGlassGlow: Boolean = true
)

@Serializable
enum class NavBarStyleMode(
    val displayName: String,
    val subtitle: String
) {
    ADAPTIVE("Adaptive", "Scroll-aware responsive glass bar"),
    ALWAYS_EXPANDED("Always Expanded", "Show icons and labels at all times"),
    ALWAYS_COMPACT("Always Compact", "Compact floating icon-only pill"),
    CLASSIC("Classic", "Full-width classic bottom navigation")
}

@Serializable
enum class SearchContentCategory(
    val displayName: String,
    val tmdbMediaKind: String
) {
    MOVIES("Movies", "movie"),
    TV_SERIES("TV Series", "tv"),
    ANIME("Anime", "tv"),
    ASIAN_DRAMA("Asian Dramas", "tv")
}

@Serializable
data class GenreCategory(
    val id: String,
    val name: String,
    val tmdbMovieGenreId: Int,
    val tmdbTvGenreId: Int,
    val tintHex: Long,
    val artworkUrl: String? = null
)

@Serializable
enum class NotificationCategory(val displayName: String) {
    REPO_EXTENSIONS("Repository Extensions"),
    PLUGIN_UPDATES("Plugin Updates"),
    APP_UPDATES("Application Updates"),
    NEW_CONTENT("Movies & TV Releases")
}

@Serializable
data class NotificationPreferences(
    val enabled: Boolean = true,
    val notifyRepoExtensions: Boolean = true,
    val notifyPluginUpdates: Boolean = true,
    val notifyAppUpdates: Boolean = true,
    val notifyNewContent: Boolean = true,
    val dailyCheckHour: Int = 9,
    val lastSyncEpochMs: Long = 0L
)

@Serializable
data class NotificationHistoryItem(
    val id: String,
    val category: NotificationCategory,
    val title: String,
    val message: String,
    val timestampEpochMs: Long,
    val targetRoute: String = "",
    val imageUrl: String? = null,
    val count: Int = 1,
    val isRead: Boolean = false
)

@Serializable
data class AppReleaseInfo(
    val versionName: String,
    val tagName: String,
    val releaseDate: String = "",
    val changelog: String = "",
    val downloadUrl: String = "",
    val assetName: String = "",
    val assetSizeBytes: Long = 0L,
    val expectedSha256: String? = null,
    val htmlUrl: String = ""
)

sealed interface AppUpdateDownloadState {
    data object Idle : AppUpdateDownloadState
    data object Checking : AppUpdateDownloadState
    data object UpToDate : AppUpdateDownloadState
    data class Available(val release: AppReleaseInfo) : AppUpdateDownloadState
    data class Downloading(val release: AppReleaseInfo, val progressPercent: Int, val downloadedBytes: Long, val totalBytes: Long) : AppUpdateDownloadState
    data class ReadyToInstall(val release: AppReleaseInfo, val apkPath: String, val sha256: String) : AppUpdateDownloadState
    data class Error(val message: String) : AppUpdateDownloadState
}

@Serializable
data class UserProfile(
    val id: String,
    val name: String,
    val subtitle: String = "Local account",
    val avatarColorHex: Long = 0xFF1976D2,
    val avatarUrl: String? = null
)

@Serializable
data class ProfilesState(
    val activeProfileId: String = "profile_default",
    val profiles: List<UserProfile> = listOf(
        UserProfile(
            id = "profile_default",
            name = "Guest",
            subtitle = "Local account",
            avatarColorHex = 0xFF1976D2,
            avatarUrl = null
        )
    )
)
