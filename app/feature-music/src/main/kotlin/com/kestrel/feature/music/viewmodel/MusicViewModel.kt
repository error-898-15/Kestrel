// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.domain.model.DownloadStatus
import com.kestrel.domain.model.DownloadTask
import com.kestrel.feature.music.data.MusicRepository
import com.kestrel.feature.music.model.EqPreset
import com.kestrel.feature.music.model.LyricsState
import com.kestrel.feature.music.model.MusicCardItem
import com.kestrel.feature.music.model.MusicCollectionDetail
import com.kestrel.feature.music.model.MusicItemType
import com.kestrel.feature.music.model.MusicMoodChip
import com.kestrel.feature.music.model.MusicPlayerUiState
import com.kestrel.feature.music.model.MusicSearchFilter
import com.kestrel.feature.music.model.MusicShelf
import com.kestrel.feature.music.model.MusicTrack
import com.kestrel.feature.music.player.MusicPlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class MusicBrowseUiState(
    val isLoading: Boolean = true,
    val selectedChipId: String = "home",
    val chips: List<MusicMoodChip> = defaultChips(),
    val shelves: List<MusicShelf> = emptyList(),
    val downloads: List<DownloadTask> = emptyList(),
    val likedTracks: List<MusicTrack> = emptyList(),
    val recentTracks: List<MusicTrack> = emptyList(),
    val downloadedTracks: List<MusicTrack> = emptyList(),
    val searchActive: Boolean = false,
    val searchQuery: String = "",
    val searchFilter: MusicSearchFilter = MusicSearchFilter.ALL,
    val isSearching: Boolean = false,
    val searchResults: List<MusicShelf> = emptyList(),
    val activeDetail: MusicCollectionDetail? = null,
    val isLoadingDetail: Boolean = false,
    val offlineOnlyMode: Boolean = false,
    val isLoadingMoreHome: Boolean = false,
    val homeContinuationToken: String? = null,
    val hasMoreHome: Boolean = true,
    val errorMessage: String? = null,
    val toastMessage: String? = null
) {
    val activeDownloadCount: Int
        get() = downloads.count {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
        }

    companion object {
        fun defaultChips(): List<MusicMoodChip> = listOf(
            MusicMoodChip(id = "home", title = "Home", browseId = "FEmusic_home"),
            MusicMoodChip(id = "explore", title = "Explore", browseId = "FEmusic_explore"),
            MusicMoodChip(id = "energize", title = "Energize", browseId = "FEmusic_home"),
            MusicMoodChip(id = "relax", title = "Relax", browseId = "FEmusic_home"),
            MusicMoodChip(id = "feel_good", title = "Feel good", browseId = "FEmusic_home"),
            MusicMoodChip(id = "downloaded", title = "Downloaded", isLocalFilter = true)
        )
    }
}

@HiltViewModel
class MusicViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    val playbackController: MusicPlaybackController
) : ViewModel() {

    private val _browseState = MutableStateFlow(MusicBrowseUiState())
    val browseState: StateFlow<MusicBrowseUiState> = _browseState.asStateFlow()

    val playerState: StateFlow<MusicPlayerUiState> = playbackController.state
    val lyricsState: StateFlow<LyricsState> = playbackController.lyrics
    val isPlayerExpanded: StateFlow<Boolean> = playbackController.isPlayerSheetExpanded

    val musicDownloads: StateFlow<List<DownloadTask>> = musicRepository.musicDownloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private var searchJob: Job? = null
    private var hasLoadedInitial = false

    init {
        viewModelScope.launch {
            musicDownloads.collect { list ->
                val completedTracks = list
                    .filter { it.status == DownloadStatus.COMPLETED }
                    .map { musicRepository.toOfflineTrack(it) }
                _browseState.update {
                    it.copy(
                        downloads = list,
                        downloadedTracks = completedTracks
                    )
                }
            }
        }
        viewModelScope.launch {
            musicRepository.likedTracks.collect { liked ->
                _browseState.update { it.copy(likedTracks = liked) }
            }
        }
        viewModelScope.launch {
            musicRepository.recentTracks.collect { recent ->
                _browseState.update { it.copy(recentTracks = recent) }
            }
        }
        ensureHomeLoaded()
    }

    fun ensureHomeLoaded(force: Boolean = false) {
        if (hasLoadedInitial && !force && _browseState.value.shelves.isNotEmpty()) return
        hasLoadedInitial = true
        loadHomeForChip(MusicMoodChip(id = "home", title = "Home", browseId = "FEmusic_home"))
    }

    fun selectChip(chip: MusicMoodChip) {
        if (chip.isLocalFilter) {
            _browseState.update {
                it.copy(
                    selectedChipId = chip.id,
                    offlineOnlyMode = true,
                    isLoading = false,
                    errorMessage = null
                )
            }
            return
        }
        _browseState.update { it.copy(selectedChipId = chip.id, offlineOnlyMode = false) }
        loadHomeForChip(chip)
    }

    fun toggleOfflineMode() {
        val next = !_browseState.value.offlineOnlyMode
        _browseState.update {
            it.copy(
                offlineOnlyMode = next,
                selectedChipId = if (next) "downloaded" else "home"
            )
        }
        if (!next && _browseState.value.shelves.isEmpty()) {
            loadHomeForChip(MusicMoodChip(id = "home", title = "Home", browseId = "FEmusic_home"))
        }
    }

    private fun loadHomeForChip(chip: MusicMoodChip) {
        viewModelScope.launch {
            _browseState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = musicRepository.fetchHome(
                browseId = chip.browseId ?: "FEmusic_home",
                params = chip.params
            )
            result.onSuccess { home ->
                val mergedChips = buildList {
                    add(MusicMoodChip(id = "home", title = "Home", browseId = "FEmusic_home"))
                    add(MusicMoodChip(id = "explore", title = "Explore", browseId = "FEmusic_explore"))
                    home.chips.forEach { remoteChip ->
                        if (none { it.title.equals(remoteChip.title, ignoreCase = true) }) {
                            add(remoteChip)
                        }
                    }
                    if (none { it.title.equals("Energize", true) }) {
                        add(MusicMoodChip(id = "energize", title = "Energize", browseId = "FEmusic_explore"))
                    }
                    if (none { it.title.equals("Relax", true) }) {
                        add(MusicMoodChip(id = "relax", title = "Relax", browseId = "FEmusic_explore"))
                    }
                    add(MusicMoodChip(id = "downloaded", title = "Downloaded", isLocalFilter = true))
                }
                _browseState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMoreHome = false,
                        homeContinuationToken = home.continuationToken,
                        hasMoreHome = !home.continuationToken.isNullOrBlank() || chip.id == "home",
                        chips = if (chip.id == "home" && home.chips.isNotEmpty()) mergedChips else it.chips,
                        shelves = home.shelves,
                        errorMessage = null
                    )
                }
            }.onFailure { err ->
                // If user is offline and has downloaded music, keep offline experience usable
                _browseState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = if (it.downloadedTracks.isNotEmpty()) null else (err.message ?: "Unable to connect to music catalog")
                    )
                }
            }
        }
    }

    private val infiniteExploreBatches = listOf(
        "FEmusic_explore" to null,
        "FEmusic_charts" to null,
        "FEmusic_new_releases" to null,
        "FEmusic_moods_and_genres" to null
    )
    private var exploreBatchCursor = 0

    fun loadMoreHomeShelves() {
        val current = _browseState.value
        if (current.isLoading || current.isLoadingMoreHome || current.offlineOnlyMode || current.searchActive) return
        if (!current.hasMoreHome) return

        val token = current.homeContinuationToken
        viewModelScope.launch {
            _browseState.update { it.copy(isLoadingMoreHome = true) }
            val result = if (!token.isNullOrBlank()) {
                musicRepository.fetchHomeContinuation(token)
            } else if (exploreBatchCursor < infiniteExploreBatches.size) {
                val (browseId, params) = infiniteExploreBatches[exploreBatchCursor++]
                musicRepository.fetchHome(browseId = browseId, params = params)
            } else {
                _browseState.update { it.copy(isLoadingMoreHome = false, hasMoreHome = false) }
                return@launch
            }

            result.onSuccess { page ->
                _browseState.update { state ->
                    val existingTitles = state.shelves.map { it.title.lowercase() }.toSet()
                    val freshShelves = page.shelves.filter { shelf ->
                        shelf.items.isNotEmpty() && shelf.title.lowercase() !in existingTitles
                    }
                    val hasNext = !page.continuationToken.isNullOrBlank() || exploreBatchCursor < infiniteExploreBatches.size
                    state.copy(
                        isLoadingMoreHome = false,
                        homeContinuationToken = page.continuationToken,
                        hasMoreHome = hasNext,
                        shelves = state.shelves + freshShelves
                    )
                }
            }.onFailure {
                _browseState.update { it.copy(isLoadingMoreHome = false) }
            }
        }
    }

    fun setSearchActive(active: Boolean) {
        _browseState.update {
            it.copy(
                searchActive = active,
                searchResults = if (!active) emptyList() else it.searchResults
            )
        }
    }

    fun onSearchQueryChanged(query: String) {
        _browseState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        if (query.trim().length < 2) {
            _browseState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(320L)
            executeSearch(query, _browseState.value.searchFilter)
        }
    }

    fun selectSearchFilter(filter: MusicSearchFilter) {
        _browseState.update { it.copy(searchFilter = filter) }
        val q = _browseState.value.searchQuery
        if (q.trim().length >= 2) {
            searchJob?.cancel()
            searchJob = viewModelScope.launch { executeSearch(q, filter) }
        }
    }

    fun submitSearch() {
        val q = _browseState.value.searchQuery
        if (q.trim().isBlank()) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch { executeSearch(q, _browseState.value.searchFilter) }
    }

    private suspend fun executeSearch(query: String, filter: MusicSearchFilter) {
        _browseState.update { it.copy(isSearching = true) }
        musicRepository.search(query, filter)
            .onSuccess { shelves ->
                _browseState.update { it.copy(isSearching = false, searchResults = shelves) }
            }
            .onFailure { err ->
                _browseState.update {
                    it.copy(
                        isSearching = false,
                        toastMessage = err.message ?: "Search failed"
                    )
                }
            }
    }

    fun onCardClick(card: MusicCardItem, shelfItems: List<MusicCardItem> = emptyList()) {
        val playable = card.toTrackOrNull()
        if (playable != null && (card.type == MusicItemType.SONG || card.type == MusicItemType.VIDEO || card.browseId == null)) {
            val siblingTracks = shelfItems.mapNotNull { it.toTrackOrNull() }.ifEmpty { listOf(playable) }
            playbackController.playTrack(
                track = playable,
                queue = siblingTracks,
                playlistId = card.playlistId,
                preferVideo = card.type == MusicItemType.VIDEO,
                openPlayer = true
            )
            return
        }

        val browseId = card.browseId ?: return
        openCollection(browseId = browseId, params = card.params, fallbackTitle = card.title, fallbackThumb = card.thumbnailUrl)
    }

    fun openCollection(
        browseId: String,
        params: String? = null,
        fallbackTitle: String = "Playlist",
        fallbackThumb: String = ""
    ) {
        viewModelScope.launch {
            _browseState.update {
                it.copy(
                    isLoadingDetail = true,
                    activeDetail = MusicCollectionDetail(
                        browseId = browseId,
                        title = fallbackTitle,
                        subtitle = "Loading tracks…",
                        thumbnailUrl = fallbackThumb
                    )
                )
            }
            musicRepository.fetchCollection(browseId, params)
                .onSuccess { detail ->
                    _browseState.update {
                        it.copy(
                            isLoadingDetail = false,
                            activeDetail = detail.copy(
                                title = detail.title.ifBlank { fallbackTitle },
                                thumbnailUrl = detail.thumbnailUrl.ifBlank { fallbackThumb }
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _browseState.update {
                        it.copy(
                            isLoadingDetail = false,
                            activeDetail = null,
                            toastMessage = err.message ?: "Unable to open collection"
                        )
                    }
                }
        }
    }

    fun closeCollection() {
        _browseState.update { it.copy(activeDetail = null, isLoadingDetail = false) }
    }

    fun playTrack(
        track: MusicTrack,
        queue: List<MusicTrack> = listOf(track),
        playlistTitle: String = "",
        openPlayer: Boolean = true
    ) {
        playbackController.playTrack(
            track = track,
            queue = queue,
            playlistTitle = playlistTitle,
            preferVideo = track.isVideoSong && _browseState.value.downloads.none {
                it.mediaId == track.videoId && it.status == DownloadStatus.COMPLETED
            },
            openPlayer = openPlayer
        )
    }

    fun playOfflineDownload(task: DownloadTask) {
        playbackController.playOfflineDownload(task)
    }

    fun downloadTrack(track: MusicTrack) {
        viewModelScope.launch {
            _browseState.update { it.copy(toastMessage = "Preparing download: ${track.title}") }
            musicRepository.downloadTrack(track)
                .onSuccess {
                    _browseState.update { it.copy(toastMessage = "Downloading \"${track.title}\"") }
                }
                .onFailure { err ->
                    _browseState.update { it.copy(toastMessage = err.message ?: "Download failed") }
                }
        }
    }

    fun downloadAllInCollection(detail: MusicCollectionDetail) {
        viewModelScope.launch {
            val tracks = detail.tracks.take(30)
            if (tracks.isEmpty()) return@launch
            _browseState.update { it.copy(toastMessage = "Queuing ${tracks.size} tracks for offline download…") }
            tracks.forEach { t ->
                musicRepository.downloadTrack(t)
            }
        }
    }

    fun pauseDownload(taskId: String) = musicRepository.pauseDownload(taskId)
    fun resumeDownload(taskId: String) = musicRepository.resumeDownload(taskId)
    fun retryDownload(taskId: String) = musicRepository.retryDownload(taskId)
    fun deleteDownload(taskId: String) = musicRepository.deleteDownload(taskId)
    fun deleteDownloadByVideoId(videoId: String) = musicRepository.deleteDownloadByVideoId(videoId)

    fun dismissToast() {
        _browseState.update { it.copy(toastMessage = null) }
    }
}
