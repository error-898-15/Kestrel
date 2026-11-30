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
        "Modern Sidebar",
        "Collapsible left sidebar rail, ambient hero & streaming hubs"
    ),
    CLASSIC_TOP_BAR(
        "Classic Top Bar",
        "Floating top navigation bar, featured billboard & expand-on-focus cards"
    ),
    GRID_DISCOVERY(
        "Grid Discovery",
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
        "Nuvio-inspired minimal HUD with ends-at clock, circular icons & frosted audio dock"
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
    SIDEBAR("Default", "Left category rail with grouped cards"),
    MINIMAL("Minimal", "Simple, flat high-contrast list"),
    TOP_BAR("Top Bar", "Navigation tabs at the top")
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
    val amoledBlack: Boolean = true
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
    val tvPosterScale: Float = 1.0f,
    // TV Details: size of episode thumbnails / episode text (1.0 = old size, default 130%, max 200%)
    val tvEpisodeScale: Float = 1.3f,
    val tvEpisodeTextScale: Float = 1.3f,
    val tvPlayerUiStyle: TvPlayerUiStyle = TvPlayerUiStyle.CLASSIC_HUD,
    // TV Home & Streaming Service header size (1.0 = default aesthetic header size)
    val tvHeaderScale: Float = 1.0f,
    // TV Classic Pill Bar player: initial HUD buttons scale only (popups stay default size)
    val tvClassicPlayerButtonScale: Float = 1.0f,
    // TV Cinema Minimal Dock player: dock buttons + inner overlay UI scale
    val tvCinemaPlayerUiScale: Float = 1.0f,
    // TV Search screen style: Modern (default) or Classic
    val tvSearchStyle: TvSearchStyle = TvSearchStyle.MODERN
)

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
