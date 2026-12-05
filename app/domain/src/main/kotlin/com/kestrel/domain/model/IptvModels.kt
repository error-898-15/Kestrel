// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

const val DEFAULT_IPTV_PLAYLIST_ID = "iptv_org_global"
const val DEFAULT_IPTV_PLAYLIST_NAME = "IPTV-Org Global"
const val DEFAULT_IPTV_PLAYLIST_URL = "https://iptv-org.github.io/iptv/index.m3u"

@Serializable
data class IptvChannel(
    val id: String,
    val number: Int,
    val name: String,
    val streamUrl: String,
    val groupTitle: String = "General",
    val logoUrl: String? = null,
    val tvgId: String? = null,
    val country: String? = null,
    val language: String? = null,
    val userAgent: String? = null,
    val referrer: String? = null,
    val isSports: Boolean = false,
    val isVod: Boolean = false
)

@Serializable
data class IptvGroupMeta(
    val originalName: String,
    val displayName: String = originalName,
    val sortOrder: Int = 0,
    val isHidden: Boolean = false,
    val isFavorite: Boolean = false
)

@Serializable
data class IptvPlaylistSource(
    val id: String,
    val name: String,
    val url: String,
    val isDefault: Boolean = false,
    val enabled: Boolean = true,
    val lastUpdatedMs: Long = 0L,
    val channelCount: Int = 0
)

@Serializable
data class IptvUserPreferences(
    val playlists: List<IptvPlaylistSource> = listOf(
        IptvPlaylistSource(
            id = DEFAULT_IPTV_PLAYLIST_ID,
            name = DEFAULT_IPTV_PLAYLIST_NAME,
            url = DEFAULT_IPTV_PLAYLIST_URL,
            isDefault = true,
            enabled = true
        )
    ),
    val groupMetas: Map<String, IptvGroupMeta> = emptyMap(),
    val hiddenChannelIds: Set<String> = emptySet(),
    val favoriteChannelIds: Set<String> = emptySet(),
    val recentlyWatchedIds: List<String> = emptyList(),
    val channelOrderIds: List<String> = emptyList()
)

@Serializable
data class IptvProgramEntry(
    val channelId: String,
    val channelName: String,
    val title: String,
    val description: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val isLiveNow: Boolean = false
)
