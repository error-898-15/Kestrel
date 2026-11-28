// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.domain.model.UserProfile
import com.kestrel.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Small ViewModel for the parts of Settings that are not covered by [SettingsViewModel]:
 * profiles and the two player toggles (auto-play next episode, auto-skip intros).
 */
@HiltViewModel
class AccountPrefsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val profiles: StateFlow<List<UserProfile>> = settingsRepository.profiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeProfile: StateFlow<UserProfile?> = settingsRepository.activeProfile
        .map<UserProfile, UserProfile?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val autoPlayNextEpisode: StateFlow<Boolean> = settingsRepository.autoPlayNextEpisode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val autoSkipIntros: StateFlow<Boolean> = settingsRepository.autoSkipIntros
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun switchProfile(profileId: String) {
        viewModelScope.launch { settingsRepository.switchProfile(profileId) }
    }

    fun addProfile(name: String, subtitle: String, colorHex: Long) {
        viewModelScope.launch { settingsRepository.addProfile(name, subtitle, colorHex) }
    }

    fun deleteProfile(profileId: String) {
        viewModelScope.launch { settingsRepository.deleteProfile(profileId) }
    }

    fun setAutoPlayNextEpisode(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoPlayNextEpisode(enabled) }
    }

    fun setAutoSkipIntros(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoSkipIntros(enabled) }
    }
}
