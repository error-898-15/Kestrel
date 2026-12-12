// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class UiLayoutMode(
    val displayName: String = "",
    val subtitle: String = ""
) {
    MODERN_HUB("Modern Hub", "Default redesigned hub with tall backdrop & provider dock"),
    SPOTLIGHT_SIMPLE("Spotlight Simple", "Clean top bar, side-scrollable pills & 160Hz Spotlight carousel"),
    CLASSIC_KESTREL("Classic Kizaku", "Original Kizaku Home & Details layout")
}

@Serializable
enum class DetailPageStyle(
    val displayName: String,
    val subtitle: String
) {
    MODERN_HUB("Modern Detail (Default)", "Full-bleed dynamic backdrop, centered poster & floating action pills"),
    CLASSIC("Classic Detail", "Compact hero banner with traditional detail card layout")
}

@Serializable
enum class AppThemeMode(
    val displayName: String,
    val subtitle: String
) {
    SYSTEM("System Theme", "Automatically follow device light or dark mode"),
    BLACK("Black Theme", "Pure OLED black surfaces across the app"),
    WHITE("White Theme", "Crisp white light mode across the entire app"),
    PURPLE("Purple Theme", "Deep midnight purple with white-card repo & plugin download UI")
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
        "Keep the original Kizaku framed TV header design unchanged"
    ),
    CINEMATIC_HERO(
        "New Dynamic Header",
        "Full-bleed dynamic hero with D-pad sync, rich metadata & 7s auto-trailer"
    ),
    SPLIT_POSTER_CAROUSEL(
        "Split Poster Carousel",
        "Left editorial details & Watch Now CTA paired with a glowing vertical poster strip"
    ),
    CENTERED_CINEMA_FRAME(
        "Centered Cinema Frame",
        "Floating widescreen cinema artwork centered over an ambient blurred backdrop"
    ),
    GLASS_SPLIT_SHOWCASE(
        "Glass Split Showcase",
        "Wide frosted-glass info card with an overlapping luminous portrait poster"
    ),
    FIVE_CARD_SPOTLIGHT_DECK(
        "5-Card Spotlight Deck",
        "Compact frosted-glass info panel alongside a 5-poster center-focused spotlight deck"
    ),
    WIDE_PEEK_CAROUSEL(
        "Wide Peek Carousel",
        "3-panel widescreen center-stage showcase with glowing active frame & side peeks"
    ),
    AMBIENT_GLASS_STAGE(
        "Ambient Glass Stage",
        "Edge-to-edge cinema banner with a floating frosted-glass bottom action dock"
    );

    val isGalleryHeader: Boolean
        get() = this != CLASSIC && this != CINEMATIC_HERO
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
enum class TvStreamBadgePosition(val displayName: String) {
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
    val themeMode: AppThemeMode = AppThemeMode.BLACK,
    val themePreset: AppThemePreset = AppThemePreset.WHITE,
    val customAccentHex: String = "#EC2E47",
    val amoledBlack: Boolean = true,
    val tvAppFont: TvAppFont = TvAppFont.INTER,
    val tvAppLanguage: TvAppLanguage = TvAppLanguage.SYSTEM
)

@Serializable
data class AppCustomizeSettings(
    val uiLayoutMode: UiLayoutMode = UiLayoutMode.SPOTLIGHT_SIMPLE,
    val detailPageStyle: DetailPageStyle = DetailPageStyle.MODERN_HUB,
    val tallHeroHeader: Boolean = true,
    val heroHeightDp: Int = 580,
    val showStreamingServices: Boolean = true,
    val verticalEpisodeList: Boolean = false,
    val showProviderButton: Boolean = true,
    val dynamicBackground: Boolean = true,
    // App Layout & TV UI preferences
    val appDeviceMode: AppDeviceMode = AppDeviceMode.AUTO,
    val tvUiLayout: TvUiLayout = TvUiLayout.MODERN_SIDEBAR,
    val tvCardStyle: TvCardStyle = TvCardStyle.LANDSCAPE,
    val tvNetflixStyleHome: Boolean = true,
    val tvShowWatchlistOnHome: Boolean = true,
    val tvFullscreenHero: Boolean = true,
    val tvSettingsStyle: TvSettingsStyle = TvSettingsStyle.SIDEBAR,
    val tvProfilePickerOnLaunch: Boolean = false,
    val tvPureBlackSurfaces: Boolean = false,
    val tvPosterScale: Float = 1.2f,
    val tvEpisodeScale: Float = 1.5f,
    val tvEpisodeTextScale: Float = 1.3f,
    val tvPlayerUiStyle: TvPlayerUiStyle = TvPlayerUiStyle.CINEMA_DOCK,
    val tvHomeHeaderStyle: TvHomeHeaderStyle = TvHomeHeaderStyle.CINEMATIC_HERO,
    val tvHeaderScale: Float = 1.3f,
    val tvClassicPlayerButtonScale: Float = 1.4f,
    val tvCinemaPlayerUiScale: Float = 1.35f,
    val tvSearchStyle: TvSearchStyle = TvSearchStyle.MODERN,
    val tvExperienceMode: TvExperienceMode = TvExperienceMode.ADVANCED,
    val tvCollapseSidebar: Boolean = true,
    val tvModernSidebar: Boolean = true,
    val tvShowDiscoverSection: Boolean = true,
    val tvShowCatalogType: Boolean = true,
    val tvHideUnreleasedContent: Boolean = false,
    val tvShowOverallRatings: Boolean = true,
    val tvEpisodeClickAction: TvEpisodeClickAction = TvEpisodeClickAction.DIRECT_PLAY,
    val tvBlurUnwatchedEpisodes: Boolean = false,
    val tvShowEpisodeRatings: Boolean = true,
    val tvAutoPlayTrailers: Boolean = false,
    val tvTrailerDelaySec: Int = 7,
    val tvShowTrailerButton: Boolean = true,
    val tvShowFullReleaseDate: Boolean = false,
    val tvStreamSizeBadges: Boolean = true,
    val tvStreamBadgePosition: TvStreamBadgePosition = TvStreamBadgePosition.BOTTOM,
    val tvShowAddonLogos: Boolean = true,
    val tvContinueWatchingStyle: TvContinueWatchingStyle = TvContinueWatchingStyle.CARD,
    val tvUseEpisodeThumbnailsInCw: Boolean = true,
    val tvBlurUnwatchedInCw: Boolean = false,
    val tvContinueWatchingSort: TvContinueWatchingSort = TvContinueWatchingSort.DEFAULT,
    val tvExpandFocusedPosterToBackdrop: Boolean = false,
    val tvBackdropExpandDelaySec: Int = 3,
    val tvAutoplayTrailerOnFocus: Boolean = false,
    val tvPosterWidthPreset: TvPosterWidthPreset = TvPosterWidthPreset.BALANCED,
    val tvPosterCornerRadius: TvPosterCornerRadius = TvPosterCornerRadius.ROUNDED,
    val tvCardDepthEffect: Boolean = false,
    val tvLoadingOverlay: Boolean = true,
    val tvPauseOverlay: Boolean = true,
    val tvOsdClock: Boolean = true,
    val tvSkipIntroButton: Boolean = true,
    val tvAutoSkipIntro: Boolean = false,
    val tvAutoSkipRecap: Boolean = false,
    val tvAutoSkipOutro: Boolean = false,
    val tvAutoSkipCredits: Boolean = false,
    val tvReuseLastLink: Boolean = true,
    val tvAutoPlayNextEpisode: Boolean = true,
    val tvNextEpisodeThresholdPercent: Int = 95,
    val tvShowLoadingStatus: Boolean = true,
    val tvPreferredAudioLang: String = "system",
    val tvSecondaryAudioLang: String = "en",
    val tvSkipSilence: Boolean = false,
    val tvDecoderPriority: TvDecoderPriority = TvDecoderPriority.HARDWARE_FIRST,
    val tvTunnelledPlayback: Boolean = false,
    val tvAutoFrameRateMode: TvAutoFrameRateMode = TvAutoFrameRateMode.SEAMLESS_ONLY,
    val tvDolbyVisionMode: TvDolbyVisionMode = TvDolbyVisionMode.AUTO,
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
    val tvCustomPlaybackBuffers: Boolean = false,
    val tvMinBufferMs: Int = 15_000,
    val tvMaxBufferMs: Int = 36_000,
    val tvBufferForPlaybackMs: Int = 1_500,
    val tvLowMemoryBufferMode: Boolean = false,
    val tvFastHorizontalNav: Boolean = false,
    val tvSmoothFocusScrolling: Boolean = true,
    val tvRgb565ImageDecoding: Boolean = true,
    val tvRememberLastProfile: Boolean = true,
    val tvFullExitOnBack: Boolean = false,
    val tvPlaybackStatsOverlay: Boolean = false,
    val navBarStyle: NavBarStyleMode = NavBarStyleMode.ADAPTIVE,
    val navBarGlassGlow: Boolean = true,
    val liquidGlassUiEnabled: Boolean = false,
    val liquidGlassBlurPercent: Int = 55,
    val studio: AppUiStudioSettings = AppUiStudioSettings()
)

@Serializable
enum class NavBarStyleMode(
    val displayName: String,
    val subtitle: String
) {
    ADAPTIVE("Adaptive", "Scroll-aware responsive liquid glass bar"),
    ALWAYS_EXPANDED("Always Expanded", "Liquid glass dock always expanded"),
    ALWAYS_COMPACT("Always Compact", "Compact floating icon-only glass pill"),
    CLASSIC("Classic", "Full-width classic bottom navigation"),
    DARK_NEON_LENS("Dark Neon Lens", "Sliding translucent lens with glowing neon rim"),
    BOUNCE("Bounce", "Spring-elevated glowing active orb above dark pill"),
    NEON_WAVE("Neon Wave", "Animated glowing Bezier crest above active tab"),
    SPOTLIGHT("Spotlight", "Top emitter bar casting conical light onto active tab"),
    FLOATING_BUTTON("Floating Button", "Raised glowing circular button hovering over dock");

    val isLiquidGlassStyle: Boolean
        get() = this == ADAPTIVE || this == ALWAYS_EXPANDED || this == ALWAYS_COMPACT

    val isStyledDesign: Boolean
        get() = this == DARK_NEON_LENS ||
            this == BOUNCE ||
            this == NEON_WAVE ||
            this == SPOTLIGHT ||
            this == FLOATING_BUTTON
}

@Serializable
enum class SearchContentCategory(
    val displayName: String,
    val tmdbMediaKind: String
) {
    MOVIES("Movies", "movie"),
    SERIES("Series", "tv"),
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
    data class Downloading(
        val release: AppReleaseInfo,
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AppUpdateDownloadState
    data class ReadyToInstall(
        val release: AppReleaseInfo,
        val apkPath: String,
        val sha256: String
    ) : AppUpdateDownloadState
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

// ---------------------------------------------------------------------------------------------
// App UI Editor Studio ("Garage") Domain Models
// ---------------------------------------------------------------------------------------------

@Serializable
enum class StudioHeaderStyle(val displayName: String, val subtitle: String) {
    SPOTLIGHT_3D("3D Spotlight", "Centered elevated poster with peeking side neighbors"),
    TILTED_FAN("Angled Fan", "Dynamic angled fan of tilted posters with 3D depth"),
    CINEMATIC_BANNER("Cinematic Banner", "Full-bleed widescreen backdrop with soft fade"),
    STACKED_DECK("Stacked Deck", "Layered card deck stacked behind the hero poster"),
    SPLIT_SHOWCASE("Split Showcase", "Poster on one side with title & actions beside it"),
    MINIMAL_COMPACT("Minimal Compact", "Sleek compact header for instant rail browsing")
}

@Serializable
enum class StudioTopBarStyle(val displayName: String) {
    FLOATING_GLASS("Liquid Glass"),
    TRANSPARENT("Transparent"),
    COMPACT_PILL("Compact Pill"),
    HIDDEN("Hidden")
}

@Serializable
enum class StudioAlignment(val displayName: String) {
    START("Left"),
    CENTER("Center"),
    END("Right")
}

@Serializable
enum class StudioContentPlacement(val displayName: String) {
    BELOW_POSTER("Below Poster"),
    OVERLAY_BOTTOM("Bottom Overlay"),
    FLOATING_GLASS_CARD("Glass Card"),
    TOP_SPLIT("Top & Bottom")
}

@Serializable
enum class StudioCtaStyle(val displayName: String) {
    SOLID_PILL("Solid Pill"),
    CRYSTAL_GLASS("Crystal Glass"),
    OUTLINED_PILL("Outlined"),
    SHARP_CINEMA("Sharp Box")
}

@Serializable
enum class StudioPosterAspect(val displayName: String, val ratio: Float) {
    PORTRAIT_2_3("Portrait 2:3", 2f / 3f),
    TALL_9_16("Tall 9:16", 9f / 16f),
    SQUARE_1_1("Square 1:1", 1f),
    WIDE_16_9("Wide 16:9", 16f / 9f)
}

@Serializable
enum class StudioBadgePosition(val displayName: String) {
    TOP_LEFT("Top Left"),
    TOP_RIGHT("Top Right"),
    BOTTOM_LEFT("Bottom Left"),
    HIDDEN("Hidden")
}

@Serializable
enum class StudioGaragePreset(val displayName: String, val tagline: String) {
    CINEMA_SPOTLIGHT("Cinema Spotlight", "3D center poster, chips & pill CTA"),
    ANGLED_FAN("Angled Fan", "Angled tilted posters & playful cards"),
    CINEMATIC_IMAX("Cinematic IMAX", "Tall full-bleed banner & bold title"),
    CRYSTAL_MINIMAL("Crystal Minimal", "Liquid glass floating card & clean rows"),
    STACKED_DECK("Stacked Deck", "Layered 3D cards with neon border glow"),
    KESTREL_DEFAULT("Kizaku Default", "Reset to Kizaku standard layout")
}

/**
 * Full-app UI Studio settings allowing users to strip down and redesign Kizaku's
 * Home header, poster orientation/tilt, corners, spacing, badges,
 * top bar, typography, CTA buttons, and bottom navigation dock.
 */
@Serializable
data class AppUiStudioSettings(
    val enabled: Boolean = false,
    // 1. Live-Resizable Header Geometry
    val headerStyle: StudioHeaderStyle = StudioHeaderStyle.SPOTLIGHT_3D,
    val headerHeightDp: Int = 460,
    val headerCornerRadiusDp: Int = 24,
    val headerPosterWidthFraction: Float = 0.56f,
    val headerPosterTiltDeg: Float = 0f,
    val headerAlternatingTilt: Boolean = false,
    val headerSidePosterScale: Float = 0.82f,
    val headerBackdropDimAlpha: Float = 0.52f,
    val headerGradientStrength: Float = 0.85f,
    val headerGlowIntensity: Float = 0.40f,
    val headerParallaxDepth: Float = 0.55f,
    // 2. Header Content & Placement
    val headerContentAlignment: StudioAlignment = StudioAlignment.CENTER,
    val headerContentPlacement: StudioContentPlacement = StudioContentPlacement.BELOW_POSTER,
    val customBrandTitle: String = "Kizaku",
    val showTopBar: Boolean = true,
    val topBarStyle: StudioTopBarStyle = StudioTopBarStyle.FLOATING_GLASS,
    val showBrandTitle: Boolean = true,
    val showCategoryChips: Boolean = false,
    val showSearchButton: Boolean = true,
    val showNotificationButton: Boolean = false,
    val showProviderButton: Boolean = true,
    val showSpotlightBadge: Boolean = true,
    val spotlightBadgeLabel: String = "SPOTLIGHT",
    val showHeroTitle: Boolean = true,
    val showHeroMetadata: Boolean = true,
    val showHeroOverview: Boolean = true,
    val showPrimaryCtaButton: Boolean = true,
    val primaryCtaLabel: String = "View details",
    val ctaButtonStyle: StudioCtaStyle = StudioCtaStyle.SOLID_PILL,
    val showWatchlistButton: Boolean = true,
    val showPaginationDots: Boolean = true,
    val autoScrollHero: Boolean = true,
    // 3. Full-App Poster & Card Modding (Tilt & Visual Sculptor)
    val posterAspectMode: StudioPosterAspect = StudioPosterAspect.PORTRAIT_2_3,
    val cardCornerRadiusDp: Int = 16,
    val cardTiltDeg: Float = 0f,
    val cardAlternatingTilt: Boolean = false,
    val cardScaleFactor: Float = 1.0f,
    val cardGlowBorder: Boolean = false,
    val cardBorderWidthDp: Float = 1.0f,
    // 4. Badges, Spacing, Typography & Dock
    val badgePosition: StudioBadgePosition = StudioBadgePosition.TOP_LEFT,
    val showCardRatingBadge: Boolean = true,
    val showCardYearBadge: Boolean = true,
    val showCardTitleBelow: Boolean = true,
    val sectionSpacingDp: Int = 22,
    val rowItemSpacingDp: Int = 12,
    val heroTitleScale: Float = 1.0f,
    val heroTitleUppercase: Boolean = false,
    val dockCornerRadiusDp: Int = 32,
    val dockHeightDp: Int = 64,
    val dockCompactMode: Boolean = false,
    // 5. Direct-Manipulation Header Offsets, Side Crop & Freehand Sizing (dp / fraction)
    val brandOffsetX: Int = 0,
    val brandOffsetY: Int = 0,
    val titleBlockOffsetX: Int = 0,
    val titleBlockOffsetY: Int = 0,
    val ctaOffsetX: Int = 0,
    val ctaOffsetY: Int = 0,
    val headerCropLeftDp: Int = 0,
    val headerCropRightDp: Int = 0,
    val headerPosterHeightFraction: Float = 0.88f,
    val headerPosterOffsetX: Int = 0,
    val headerPosterOffsetY: Int = 0,
    val synopsisOffsetX: Int = 0,
    val synopsisOffsetY: Int = 0,
    val synopsisWidthFraction: Float = 0.90f,
    val ctaScale: Float = 1.0f
) {
    companion object {
        fun fromPreset(preset: StudioGaragePreset): AppUiStudioSettings = when (preset) {
            StudioGaragePreset.CINEMA_SPOTLIGHT -> AppUiStudioSettings(
                enabled = true,
                headerStyle = StudioHeaderStyle.SPOTLIGHT_3D,
                headerHeightDp = 470,
                headerCornerRadiusDp = 24,
                headerPosterWidthFraction = 0.56f,
                headerPosterTiltDeg = 0f,
                headerAlternatingTilt = false,
                headerSidePosterScale = 0.82f,
                headerContentAlignment = StudioAlignment.CENTER,
                headerContentPlacement = StudioContentPlacement.BELOW_POSTER,
                showCategoryChips = false,
                showSpotlightBadge = true,
                spotlightBadgeLabel = "SPOTLIGHT",
                primaryCtaLabel = "View details",
                ctaButtonStyle = StudioCtaStyle.SOLID_PILL,
                cardCornerRadiusDp = 18
            )
            StudioGaragePreset.ANGLED_FAN -> AppUiStudioSettings(
                enabled = true,
                headerStyle = StudioHeaderStyle.TILTED_FAN,
                headerHeightDp = 480,
                headerCornerRadiusDp = 26,
                headerPosterWidthFraction = 0.54f,
                headerPosterTiltDeg = 10f,
                headerAlternatingTilt = true,
                headerSidePosterScale = 0.80f,
                headerContentAlignment = StudioAlignment.CENTER,
                headerContentPlacement = StudioContentPlacement.BELOW_POSTER,
                cardCornerRadiusDp = 20,
                cardTiltDeg = 5.5f,
                cardAlternatingTilt = true,
                cardGlowBorder = true,
                cardBorderWidthDp = 1.5f,
                ctaButtonStyle = StudioCtaStyle.CRYSTAL_GLASS
            )
            StudioGaragePreset.CINEMATIC_IMAX -> AppUiStudioSettings(
                enabled = true,
                headerStyle = StudioHeaderStyle.CINEMATIC_BANNER,
                headerHeightDp = 540,
                headerCornerRadiusDp = 0,
                headerPosterWidthFraction = 0.88f,
                headerContentAlignment = StudioAlignment.START,
                headerContentPlacement = StudioContentPlacement.OVERLAY_BOTTOM,
                showHeroOverview = true,
                heroTitleScale = 1.22f,
                heroTitleUppercase = true,
                primaryCtaLabel = "Play Now",
                ctaButtonStyle = StudioCtaStyle.SHARP_CINEMA,
                cardCornerRadiusDp = 10,
                posterAspectMode = StudioPosterAspect.PORTRAIT_2_3
            )
            StudioGaragePreset.CRYSTAL_MINIMAL -> AppUiStudioSettings(
                enabled = true,
                headerStyle = StudioHeaderStyle.MINIMAL_COMPACT,
                headerHeightDp = 340,
                headerCornerRadiusDp = 28,
                headerContentPlacement = StudioContentPlacement.FLOATING_GLASS_CARD,
                topBarStyle = StudioTopBarStyle.COMPACT_PILL,
                ctaButtonStyle = StudioCtaStyle.CRYSTAL_GLASS,
                cardCornerRadiusDp = 22,
                dockCornerRadiusDp = 36,
                dockHeightDp = 58
            )
            StudioGaragePreset.STACKED_DECK -> AppUiStudioSettings(
                enabled = true,
                headerStyle = StudioHeaderStyle.STACKED_DECK,
                headerHeightDp = 465,
                headerCornerRadiusDp = 22,
                headerPosterWidthFraction = 0.58f,
                headerGlowIntensity = 0.75f,
                cardGlowBorder = true,
                cardBorderWidthDp = 1.6f,
                ctaButtonStyle = StudioCtaStyle.OUTLINED_PILL
            )
            StudioGaragePreset.KESTREL_DEFAULT -> AppUiStudioSettings(enabled = false)
        }
    }
}
