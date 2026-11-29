// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class UiLayoutMode {
    MODERN_HUB,
    CLASSIC_KESTREL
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
    val dynamicBackground: Boolean = true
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
