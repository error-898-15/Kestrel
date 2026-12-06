// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.repository

import com.kestrel.domain.model.AppAppearanceSettings
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.KestrelPlugState
import com.kestrel.domain.model.NotificationHistoryItem
import com.kestrel.domain.model.NotificationPreferences
import com.kestrel.domain.model.PlayerCustomizationSettings
import com.kestrel.domain.model.PlayerOrientationMode
import com.kestrel.domain.model.ProfilesState
import com.kestrel.domain.model.ServerSearchSettings
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val serverSearchSettings: Flow<ServerSearchSettings>
    val defaultPlaybackSpeed: Flow<Float>
    val playerOrientationMode: Flow<PlayerOrientationMode>
    val appCustomizeSettings: Flow<AppCustomizeSettings>
    val appAppearanceSettings: Flow<AppAppearanceSettings>
    val playerCustomizationSettings: Flow<PlayerCustomizationSettings>
    val watchPartyRelayUrl: Flow<String>
    val profilesState: Flow<ProfilesState>
    val kestrelPlugState: Flow<KestrelPlugState>
    val recentSearches: Flow<List<String>>
    val notificationPreferences: Flow<NotificationPreferences>
    val notificationHistory: Flow<List<NotificationHistoryItem>>

    suspend fun updateServerSearchSettings(transform: (ServerSearchSettings) -> ServerSearchSettings)
    suspend fun setDefaultPlaybackSpeed(speed: Float)
    suspend fun setPlayerOrientationMode(mode: PlayerOrientationMode)
    suspend fun updateAppCustomizeSettings(transform: (AppCustomizeSettings) -> AppCustomizeSettings)
    suspend fun updateAppAppearanceSettings(transform: (AppAppearanceSettings) -> AppAppearanceSettings)
    suspend fun updatePlayerCustomizationSettings(
        transform: (PlayerCustomizationSettings) -> PlayerCustomizationSettings
    )
    suspend fun setWatchPartyRelayUrl(url: String)
    suspend fun updateProfilesState(transform: (ProfilesState) -> ProfilesState)
    suspend fun updateKestrelPlugState(transform: (KestrelPlugState) -> KestrelPlugState)
    suspend fun addRecentSearch(query: String)
    suspend fun removeRecentSearch(query: String)
    suspend fun clearRecentSearches()
    suspend fun updateNotificationPreferences(transform: (NotificationPreferences) -> NotificationPreferences)
    suspend fun appendNotificationHistory(items: List<NotificationHistoryItem>)
    suspend fun clearNotificationHistory()
    suspend fun resetDisclaimer()
}
