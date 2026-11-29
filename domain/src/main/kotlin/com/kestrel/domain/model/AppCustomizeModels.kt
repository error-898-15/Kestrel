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
data class AppCustomizeSettings(
    val uiLayoutMode: UiLayoutMode = UiLayoutMode.MODERN_HUB,
    val tallHeroHeader: Boolean = true,
    val showStreamingServices: Boolean = true,
    val verticalEpisodeList: Boolean = true,
    val showProviderButton: Boolean = true,
    val heroHeightDp: Int = 580
)

@Serializable
data class UserProfile(
    val id: String,
    val name: String,
    val subtitle: String = "Standard Profile",
    val avatarColorHex: Long = 0xFF1976D2,
    val avatarUrl: String? = null
)

@Serializable
data class ProfilesState(
    val activeProfileId: String = "profile_default",
    val profiles: List<UserProfile> = listOf(
        UserProfile(
            id = "profile_default",
            name = "Kestrel User",
            subtitle = "Standard Profile",
            avatarColorHex = 0xFF1976D2
        )
    )
)
