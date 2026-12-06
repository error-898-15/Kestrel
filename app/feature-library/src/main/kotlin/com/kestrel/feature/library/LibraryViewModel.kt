// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.core.download.HighSpeedDownloadManager
import com.kestrel.domain.model.DownloadTask
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.playback.PlaybackSessionManager
import com.kestrel.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Library tabs: "Continue Watching" was removed from Library because it is already prominently
 * displayed on the Home screen, and replaced with the High-Speed Downloads manager tab.
 */
enum class LibraryTab(val label: String) {
    DOWNLOADS("Downloads"),
    FAVORITES("Favorites"),
    HISTORY("History")
}

data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.DOWNLOADS,
    val downloads: List<DownloadTask> = emptyList(),
    // Retained in state for HomeScreen's Continue Watching rail (consumed by KestrelAppShell)
    val continueWatching: List<LibraryEntry> = emptyList(),
    val favorites: List<LibraryEntry> = emptyList(),
    val history: List<LibraryEntry> = emptyList()
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val highSpeedDownloadManager: HighSpeedDownloadManager,
    private val playbackSessionManager: PlaybackSessionManager
) : ViewModel() {

    private val selectedTab = MutableStateFlow(LibraryTab.DOWNLOADS)

    val uiState: StateFlow<LibraryUiState> = combine(
        selectedTab,
        highSpeedDownloadManager.downloads,
        libraryRepository.continueWatching,
        libraryRepository.favorites,
        libraryRepository.history
    ) { tab, downloads, cw, favs, hist ->
        LibraryUiState(
            selectedTab = tab,
            downloads = downloads,
            continueWatching = cw,
            favorites = favs,
            history = hist
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState()
    )

    fun selectTab(tab: LibraryTab) {
        selectedTab.value = tab
    }

    fun pauseDownload(taskId: String) {
        highSpeedDownloadManager.pauseDownload(taskId)
    }

    fun resumeDownload(taskId: String) {
        highSpeedDownloadManager.resumeDownload(taskId)
    }

    fun retryDownload(taskId: String) {
        highSpeedDownloadManager.retryDownload(taskId)
    }

    fun deleteDownload(taskId: String) {
        highSpeedDownloadManager.deleteDownload(taskId)
    }

    fun playOfflineDownload(task: DownloadTask): Boolean {
        val session = highSpeedDownloadManager.buildOfflinePlaybackSession(task) ?: return false
        playbackSessionManager.startSession(session)
        return true
    }

    fun removeFromHistory(mediaId: String) {
        viewModelScope.launch {
            libraryRepository.removeFromHistory(mediaId)
        }
    }

    fun removeFavorite(mediaId: String) {
        viewModelScope.launch {
            libraryRepository.removeFavorite(mediaId)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            libraryRepository.clearHistory()
        }
    }
}
