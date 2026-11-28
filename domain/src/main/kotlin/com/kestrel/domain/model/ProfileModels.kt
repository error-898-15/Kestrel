// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class UserProfile(
    val id: String,
    val name: String,
    val subtitle: String = "Standard Profile",
    val avatarColorHex: Long = 0xFF1A73E8L
) {
    val initial: String
        get() = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "K"
}

object StreamingServiceKeys {
    const val ALL = "all"
    const val APPLE_TV = "apple_tv"
    const val NETFLIX = "netflix"
    const val PRIME_VIDEO = "prime_video"
    const val DISNEY_PLUS = "disney_plus"
    const val MAX = "max"
    const val ANIME = "anime"
}
