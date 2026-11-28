// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.repository

import com.kestrel.domain.model.PlayerOrientationMode
import com.kestrel.domain.model.ServerSearchSettings
import com.kestrel.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val serverSearchSettings: Flow<ServerSearchSettings>
    val defaultPlaybackSpeed: Flow<Float>
    val playerOrientationMode: Flow<PlayerOrientationMode>
    val profiles: Flow<List<UserProfile>>
    val activeProfile: Flow<UserProfile>
    val autoPlayNextEpisode: Flow<Boolean>
    val autoSkipIntros: Flow<Boolean>

    suspend fun updateServerSearchSettings(transform: (ServerSearchSettings) -> ServerSearchSettings)
    suspend fun setDefaultPlaybackSpeed(speed: Float)
    suspend fun setPlayerOrientationMode(mode: PlayerOrientationMode)
    suspend fun resetDisclaimer()
    suspend fun switchProfile(profileId: String)
    suspend fun addProfile(name: String, subtitle: String, colorHex: Long): UserProfile
    suspend fun updateProfile(profile: UserProfile)
    suspend fun deleteProfile(profileId: String)
    suspend fun setAutoPlayNextEpisode(enabled: Boolean)
    suspend fun setAutoSkipIntros(enabled: Boolean)
}
