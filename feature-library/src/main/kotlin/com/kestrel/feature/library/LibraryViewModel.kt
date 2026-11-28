// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LibraryTab(val label: String) {
    CONTINUE_WATCHING("Continue"),
    FAVORITES("Favorites"),
    HISTORY("History")
}

data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.CONTINUE_WATCHING,
    val continueWatching: List<LibraryEntry> = emptyList(),
    val favorites: List<LibraryEntry> = emptyList(),
    val history: List<LibraryEntry> = emptyList()
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                libraryRepository.continueWatching,
                libraryRepository.favorites,
                libraryRepository.history
            ) { continueWatching, favorites, history ->
                LibraryUiState(
                    selectedTab = _uiState.value.selectedTab,
                    continueWatching = continueWatching,
                    favorites = favorites,
                    history = history
                )
            }.collect { state ->
                _uiState.value = state
            }
        }
    }

    fun selectTab(tab: LibraryTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun removeFromHistory(mediaId: String) {
        viewModelScope.launch {
            libraryRepository.removeFromHistory(mediaId)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            libraryRepository.clearHistory()
        }
    }
}
