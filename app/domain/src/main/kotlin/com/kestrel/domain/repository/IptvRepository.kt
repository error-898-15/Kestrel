// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.repository

import com.kestrel.domain.model.IptvChannel
import com.kestrel.domain.model.IptvUserPreferences
import kotlinx.coroutines.flow.StateFlow

interface IptvRepository {
    val channels: StateFlow<List<IptvChannel>>
    val preferences: StateFlow<IptvUserPreferences>
    val isLoading: StateFlow<Boolean>
    val errorMessage: StateFlow<String?>

    suspend fun ensureLoaded()
    suspend fun refreshAll(force: Boolean = true): Result<Int>
    suspend fun addPlaylist(name: String, url: String): Result<Unit>
    suspend fun removePlaylist(playlistId: String)
    suspend fun togglePlaylistEnabled(playlistId: String, enabled: Boolean)
    suspend fun recordRecentlyWatched(channelId: String)
    suspend fun toggleGroupFavorite(groupOriginalName: String)
    suspend fun toggleGroupHidden(groupOriginalName: String)
    suspend fun renameGroup(groupOriginalName: String, newName: String)
    suspend fun setGroupOrder(orderedOriginalNames: List<String>)
    suspend fun toggleChannelHidden(channelId: String)
    suspend fun toggleChannelFavorite(channelId: String)
}
