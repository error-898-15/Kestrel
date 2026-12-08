// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class HomeServerType(val displayName: String, val defaultPort: Int) {
    JELLYFIN("Jellyfin", 8096),
    EMBY("Emby", 8096),
    PLEX("Plex", 32400),
    KOMGA_KAVITA("Komga / Kavita", 25600),
    WEBDAV("WebDAV / NAS", 443)
}

@Serializable
data class HomeServerLibrary(
    val id: String,
    val name: String,
    val collectionType: String = "movies",
    val itemCount: Int = 0,
    val isEnabled: Boolean = true
)

@Serializable
data class HomeServerConfig(
    val id: String,
    val name: String,
    val type: HomeServerType,
    val baseUrl: String,
    val username: String = "",
    val accessToken: String = "",
    val userId: String = "",
    val serverId: String = "",
    val deviceId: String = "kestrel-android-client",
    val isEnabled: Boolean = true,
    val preferDirectPlay: Boolean = true,
    val maxBitrateMbps: Int = 40,
    val syncWatchProgress: Boolean = true,
    val libraries: List<HomeServerLibrary> = emptyList(),
    val lastLatencyMs: Long? = null,
    val serverVersion: String? = null,
    val isReachable: Boolean = false,
    val lastError: String? = null,
    val addedAtEpochMs: Long = 0L
)

@Serializable
data class DiscoveredLanServer(
    val name: String,
    val address: String,
    val serverId: String,
    val type: HomeServerType
)

@Serializable
data class QuickConnectChallenge(
    val secret: String,
    val code: String,
    val verificationUrl: String? = null
)
