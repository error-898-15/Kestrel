// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.repository

import kotlinx.coroutines.flow.StateFlow

/**
 * Metadata for an installed Echo Music / Radio / Lyrics extension surfaced inside the Music tab.
 */
data class EchoMusicProviderInfo(
    val id: String,
    val pluginId: String,
    val name: String,
    val subtitle: String = "",
    val iconUrl: String? = null,
    val supportsHome: Boolean = true,
    val supportsSearch: Boolean = true,
    val supportsLyrics: Boolean = false
)

enum class EchoMusicItemKind {
    TRACK,
    ALBUM,
    PLAYLIST,
    ARTIST,
    RADIO
}

data class EchoMusicItem(
    val id: String,
    val providerId: String,
    val title: String,
    val subtitle: String = "",
    val artist: String = "",
    val albumTitle: String? = null,
    val artworkUrl: String = "",
    val durationSeconds: Int = 0,
    val kind: EchoMusicItemKind = EchoMusicItemKind.TRACK
)

data class EchoMusicShelf(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val items: List<EchoMusicItem> = emptyList()
)

data class EchoMusicCollection(
    val id: String,
    val providerId: String,
    val title: String,
    val subtitle: String = "",
    val description: String = "",
    val artworkUrl: String = "",
    val kind: EchoMusicItemKind = EchoMusicItemKind.PLAYLIST,
    val tracks: List<EchoMusicItem> = emptyList(),
    val shelves: List<EchoMusicShelf> = emptyList()
)

data class EchoResolvedAudioStream(
    val url: String,
    val mimeType: String? = null,
    val bitrateKbps: Int = 0,
    val codec: String = "AAC",
    val isHls: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
    val durationSeconds: Int = 0,
    val title: String? = null,
    val artist: String? = null,
    val artworkUrl: String? = null
)

data class EchoResolvedLyrics(
    val syncedLines: List<Pair<Long, String>> = emptyList(),
    val plainLyrics: String? = null
)

/**
 * Domain-layer bridge connecting `:plugin-host` Echo Music extensions to `:feature-music`.
 * Prevents circular Gradle dependencies while letting users browse, search, play, and fetch lyrics
 * from any installed Echo Music provider right inside Kestrel's Music tab.
 */
interface EchoMusicRuntimeBridge {
    val installedMusicProviders: StateFlow<List<EchoMusicProviderInfo>>

    suspend fun fetchHome(providerId: String): Result<List<EchoMusicShelf>>
    suspend fun search(providerId: String, query: String): Result<List<EchoMusicShelf>>
    suspend fun loadCollection(
        providerId: String,
        itemId: String,
        kind: EchoMusicItemKind
    ): Result<EchoMusicCollection>
    suspend fun resolveStream(
        providerId: String,
        trackId: String
    ): Result<EchoResolvedAudioStream>
    suspend fun resolveTrackMetadata(
        providerId: String,
        trackId: String
    ): EchoMusicItem? = null
    suspend fun fetchLyrics(
        providerId: String?,
        trackId: String?,
        title: String,
        artist: String
    ): Result<EchoResolvedLyrics?>
}

/**
 * Describes a built-in runtime engine compiled into Kestrel's unified main-app architecture.
 */
data class BuiltInRuntimeEngineInfo(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val category: String
)
