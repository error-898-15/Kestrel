package com.kestrel.feature.music.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.domain.model.DownloadStatus
import com.kestrel.domain.model.DownloadTask
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.EchoMusicProviderInfo
import com.kestrel.feature.music.data.MusicRepository
import com.kestrel.feature.music.model.AudioQualityOption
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
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

@Immutable
data class MusicBrowseUiState(
    val isLoading: Boolean = true,
    val isLoadingMoreHome: Boolean = false,
    val hasMoreHome: Boolean = true,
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
    val searchSuggestions: List<String> = emptyList(),
    val isShowingSuggestions: Boolean = false,
    val activeDetail: MusicCollectionDetail? = null,
    val isLoadingDetail: Boolean = false,
    val offlineOnlyMode: Boolean = false,
    val echoProviders: List<EchoMusicProviderInfo> = emptyList(),
    val selectedEchoProviderId: String? = null,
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
            MusicMoodChip(id = "charts", title = "Charts", browseId = "FEmusic_charts"),
            MusicMoodChip(id = "new_releases", title = "New releases", browseId = "FEmusic_new_releases"),
            MusicMoodChip(id = "downloaded", title = "Downloaded", isLocalFilter = true)
        )
    }
}

@HiltViewModel
class MusicViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val catalogRepository: CatalogRepository,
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
    private var suggestionJob: Job? = null
    private var homeLoadJob: Job? = null
    private var homeLoadMoreJob: Job? = null
    private val homeRequestSeq = AtomicLong(0L)
    private val searchRequestSeq = AtomicLong(0L)
    private var hasLoadedInitial = false
    private var homeContinuationToken: String? = null
    private var homePageIndex: Int = 1
    private var fallbackFeedIndex: Int = 0
    private val seenShelfSignatures = LinkedHashSet<String>()

    private val infiniteFallbackFeeds = listOf(
        "FEmusic_explore",
        "FEmusic_charts",
        "FEmusic_new_releases",
        "FEmusic_moods_and_genres"
    )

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
        viewModelScope.launch {
            musicRepository.echoMusicProviders.collect { providers ->
                _browseState.update { cur ->
                    val validSelection = cur.selectedEchoProviderId?.takeIf { sel ->
                        providers.any { it.id == sel }
                    }
                    cur.copy(
                        echoProviders = providers,
                        selectedEchoProviderId = validSelection
                    )
                }
            }
        }
        viewModelScope.launch {
            runCatching { catalogRepository.syncEnabledPlugins(force = false) }
        }
        ensureHomeLoaded()
    }

    fun refreshEchoProviders() {
        viewModelScope.launch {
            runCatching { catalogRepository.syncEnabledPlugins(force = true) }
        }
    }

    fun ensureHomeLoaded(force: Boolean = false) {
        if (hasLoadedInitial && !force && _browseState.value.shelves.isNotEmpty()) return
        hasLoadedInitial = true
        loadHomeForChip(
            chip = MusicMoodChip(id = "home", title = "Home", browseId = "FEmusic_home"),
            forceRefresh = force
        )
    }

    fun selectEchoProvider(providerId: String?) {
        if (_browseState.value.selectedEchoProviderId == providerId) return
        homeLoadJob?.cancel()
        homeLoadMoreJob?.cancel()
        searchJob?.cancel()
        homeRequestSeq.incrementAndGet()
        searchRequestSeq.incrementAndGet()
        _browseState.update {
            it.copy(
                selectedEchoProviderId = providerId,
                selectedChipId = "home",
                offlineOnlyMode = false,
                activeDetail = null,
                shelves = emptyList(),
                searchResults = emptyList(),
                errorMessage = null
            )
        }
        val activeQuery = _browseState.value.searchQuery.trim()
        if (_browseState.value.searchActive && activeQuery.length >= 2) {
            submitSearch()
        } else {
            loadHomeForChip(
                chip = MusicMoodChip(id = "home", title = "Home", browseId = "FEmusic_home"),
                forceRefresh = true
            )
        }
    }

    fun selectChip(chip: MusicMoodChip) {
        if (chip.isLocalFilter) {
            _browseState.update {
                it.copy(
                    selectedChipId = chip.id,
                    offlineOnlyMode = true,
                    isLoading = false,
                    isLoadingMoreHome = false,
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

    private fun loadHomeForChip(chip: MusicMoodChip, forceRefresh: Boolean = false) {
        homeLoadJob?.cancel()
        homeLoadMoreJob?.cancel()
        homeContinuationToken = null
        homePageIndex = 1
        fallbackFeedIndex = 0
        seenShelfSignatures.clear()
        val reqSeq = homeRequestSeq.incrementAndGet()
        val selectedEcho = _browseState.value.selectedEchoProviderId

        homeLoadJob = viewModelScope.launch {
            _browseState.update {
                it.copy(
                    isLoading = it.shelves.isEmpty() || forceRefresh,
                    isLoadingMoreHome = false,
                    hasMoreHome = true,
                    errorMessage = null
                )
            }
            val browseId = chip.browseId ?: "FEmusic_home"
            val result = musicRepository.fetchHome(
                browseId = browseId,
                params = chip.params,
                forceRefresh = forceRefresh,
                echoProviderId = selectedEcho
            )
            if (homeRequestSeq.get() != reqSeq || _browseState.value.selectedEchoProviderId != selectedEcho) {
                return@launch
            }
            result.onSuccess { home ->
                homeContinuationToken = home.continuationToken
                val uniqueShelves = filterUniqueShelves(home.shelves)
                val mergedChips = buildList {
                    add(MusicMoodChip(id = "home", title = "Home", browseId = "FEmusic_home"))
                    add(MusicMoodChip(id = "explore", title = "Explore", browseId = "FEmusic_explore"))
                    home.chips.forEach { remoteChip ->
                        if (none { it.title.equals(remoteChip.title, ignoreCase = true) }) {
                            add(remoteChip)
                        }
                    }
                    if (none { it.title.equals("Charts", true) }) {
                        add(MusicMoodChip(id = "charts", title = "Charts", browseId = "FEmusic_charts"))
                    }
                    if (none { it.title.equals("New releases", true) }) {
                        add(MusicMoodChip(id = "new_releases", title = "New releases", browseId = "FEmusic_new_releases"))
                    }
                    add(MusicMoodChip(id = "downloaded", title = "Downloaded", isLocalFilter = true))
                }
                val hasMore = !homeContinuationToken.isNullOrBlank() || fallbackFeedIndex < infiniteFallbackFeeds.size
                _browseState.update {
                    it.copy(
                        isLoading = false,
                        hasMoreHome = hasMore,
                        chips = if (chip.id == "home" && home.chips.isNotEmpty()) mergedChips else it.chips,
                        shelves = uniqueShelves,
                        errorMessage = null
                    )
                }
            }.onFailure { err ->
                _browseState.update {
                    it.copy(
                        isLoading = false,
                        hasMoreHome = false,
                        errorMessage = if (it.downloadedTracks.isNotEmpty()) null else (err.message ?: "Unable to connect to music catalog")
                    )
                }
            }
        }
    }

    /**
     * Infinite scroll loader for Music Home (used on both Phone and TV).
     * Consumes real YouTube Music continuation tokens first, and seamlessly transitions
     * into discovery feeds (Explore, Charts, New Releases, Moods) once the primary feed ends.
     */
    fun loadMoreHome() {
        val current = _browseState.value
        if (current.selectedEchoProviderId != null) return
        if (current.isLoading || current.isLoadingMoreHome || !current.hasMoreHome || current.offlineOnlyMode || current.searchActive) {
            return
        }
        if (homeLoadMoreJob?.isActive == true) return

        homeLoadMoreJob = viewModelScope.launch {
            _browseState.update { it.copy(isLoadingMoreHome = true) }

            val token = homeContinuationToken
            if (!token.isNullOrBlank()) {
                val page = homePageIndex++
                val contResult = musicRepository.fetchHomeContinuation(token, page)
                contResult.onSuccess { nextHome ->
                    homeContinuationToken = nextHome.continuationToken
                    val freshShelves = filterUniqueShelves(nextHome.shelves)
                    if (freshShelves.isNotEmpty()) {
                        _browseState.update {
                            it.copy(
                                isLoadingMoreHome = false,
                                shelves = it.shelves + freshShelves,
                                hasMoreHome = !homeContinuationToken.isNullOrBlank() || fallbackFeedIndex < infiniteFallbackFeeds.size
                            )
                        }
                        return@launch
                    }
                }.onFailure {
                    homeContinuationToken = null
                }
            }

            // Primary continuation exhausted or yielded duplicate shelves — load next discovery feed
            var loadedExtra: List<MusicShelf> = emptyList()
            while (fallbackFeedIndex < infiniteFallbackFeeds.size && loadedExtra.isEmpty()) {
                val nextBrowseId = infiniteFallbackFeeds[fallbackFeedIndex++]
                val extraResult = musicRepository.fetchHome(browseId = nextBrowseId, params = null)
                extraResult.onSuccess { extraHome ->
                    if (!extraHome.continuationToken.isNullOrBlank()) {
                        homeContinuationToken = extraHome.continuationToken
                    }
                    val pageTag = nextBrowseId.removePrefix("FEmusic_")
                    val normalized = extraHome.shelves.mapIndexed { idx, shelf ->
                        shelf.copy(id = "${pageTag}_${fallbackFeedIndex}_${idx}_${shelf.id}")
                    }
                    loadedExtra = filterUniqueShelves(normalized)
                }
            }

            _browseState.update {
                it.copy(
                    isLoadingMoreHome = false,
                    shelves = if (loadedExtra.isNotEmpty()) it.shelves + loadedExtra else it.shelves,
                    hasMoreHome = !homeContinuationToken.isNullOrBlank() || fallbackFeedIndex < infiniteFallbackFeeds.size
                )
            }
        }
    }

    private fun filterUniqueShelves(incoming: List<MusicShelf>): List<MusicShelf> {
        val result = ArrayList<MusicShelf>(incoming.size)
        for (shelf in incoming) {
            if (shelf.items.isEmpty()) continue
            val sig = "${shelf.title.lowercase()}|${shelf.items.take(3).joinToString(",") { it.videoId ?: it.browseId ?: it.title }}"
            if (seenShelfSignatures.add(sig)) {
                result.add(shelf)
            }
        }
        return result
    }

    fun setSearchActive(active: Boolean) {
        if (!active) {
            suggestionJob?.cancel()
            searchJob?.cancel()
        }
        _browseState.update {
            it.copy(
                searchActive = active,
                searchResults = if (!active) emptyList() else it.searchResults,
                searchSuggestions = if (!active) emptyList() else it.searchSuggestions,
                isShowingSuggestions = if (!active) false else it.isShowingSuggestions
            )
        }
    }

    fun onSearchQueryChanged(query: String) {
        _browseState.update { it.copy(searchQuery = query) }
        suggestionJob?.cancel()
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _browseState.update {
                it.copy(
                    searchResults = emptyList(),
                    searchSuggestions = emptyList(),
                    isShowingSuggestions = false,
                    isSearching = false
                )
            }
            return
        }
        _browseState.update { it.copy(isShowingSuggestions = true) }
        suggestionJob = viewModelScope.launch {
            delay(110L)
            val suggestions = musicRepository.getSearchSuggestions(trimmed)
            if (_browseState.value.searchQuery.trim() == trimmed && _browseState.value.isShowingSuggestions) {
                _browseState.update { it.copy(searchSuggestions = suggestions) }
            }
        }
    }

    fun onSelectSearchSuggestion(suggestion: String) {
        val clean = suggestion.trim()
        if (clean.isEmpty()) return
        suggestionJob?.cancel()
        searchJob?.cancel()
        _browseState.update {
            it.copy(
                searchQuery = clean,
                searchSuggestions = emptyList(),
                isShowingSuggestions = false
            )
        }
        searchJob = viewModelScope.launch {
            executeSearch(clean, _browseState.value.searchFilter)
        }
    }

    fun selectSearchFilter(filter: MusicSearchFilter) {
        _browseState.update { it.copy(searchFilter = filter) }
        val q = _browseState.value.searchQuery
        if (q.trim().length >= 2) {
            suggestionJob?.cancel()
            searchJob?.cancel()
            _browseState.update { it.copy(isShowingSuggestions = false) }
            searchJob = viewModelScope.launch { executeSearch(q, filter) }
        }
    }

    fun submitSearch() {
        val q = _browseState.value.searchQuery.trim()
        if (q.isBlank()) return
        suggestionJob?.cancel()
        searchJob?.cancel()
        _browseState.update {
            it.copy(
                isShowingSuggestions = false,
                searchSuggestions = emptyList()
            )
        }
        searchJob = viewModelScope.launch { executeSearch(q, _browseState.value.searchFilter) }
    }

    private suspend fun executeSearch(query: String, filter: MusicSearchFilter) {
        val reqSeq = searchRequestSeq.incrementAndGet()
        val selectedEcho = _browseState.value.selectedEchoProviderId
        _browseState.update { it.copy(isSearching = true) }
        musicRepository.search(query, filter, echoProviderId = selectedEcho)
            .onSuccess { shelves ->
                if (searchRequestSeq.get() != reqSeq || _browseState.value.selectedEchoProviderId != selectedEcho) {
                    return@onSuccess
                }
                _browseState.update { it.copy(isSearching = false, searchResults = shelves) }
            }
            .onFailure { err ->
                if (searchRequestSeq.get() != reqSeq || _browseState.value.selectedEchoProviderId != selectedEcho) {
                    return@onFailure
                }
                _browseState.update {
                    it.copy(
                        isSearching = false,
                        toastMessage = err.message ?: "Search failed"
                    )
                }
            }
    }

    fun onCardClick(
        card: MusicCardItem,
        shelfItems: List<MusicCardItem> = emptyList(),
        shelfTitle: String = ""
    ) {
        val playable = card.toTrackOrNull()
        if (playable != null && (card.type == MusicItemType.SONG || card.type == MusicItemType.VIDEO || card.browseId == null)) {
            val siblingTracks = shelfItems.mapNotNull { it.toTrackOrNull() }.ifEmpty { listOf(playable) }
            val sourceLabel = when {
                _browseState.value.searchActive -> "Playing from Search"
                !playable.albumTitle.isNullOrBlank() -> "Playing from Album"
                shelfTitle.isNotBlank() -> "Playing from Shelf"
                else -> "Playing from Music"
            }
            val contextTitle = playable.albumTitle?.takeIf { it.isNotBlank() }
                ?: shelfTitle.takeIf { it.isNotBlank() }
                ?: if (_browseState.value.searchActive) _browseState.value.searchQuery else "Kizaku Music"

            playbackController.playTrack(
                track = playable,
                queue = siblingTracks,
                playlistId = card.playlistId,
                playlistTitle = contextTitle,
                sourceLabel = sourceLabel,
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
        sourceLabel: String = "",
        preferVideo: Boolean? = null,
        openPlayer: Boolean = true
    ) {
        val shouldVideo = preferVideo ?: (
            track.isVideoSong && _browseState.value.downloads.none {
                it.mediaId == track.videoId && it.status == DownloadStatus.COMPLETED
            }
        )
        playbackController.playTrack(
            track = track,
            queue = queue,
            playlistTitle = playlistTitle,
            sourceLabel = sourceLabel,
            preferVideo = shouldVideo,
            openPlayer = openPlayer
        )
    }

    fun playNext(track: MusicTrack) {
        playbackController.playNextInQueue(track)
        _browseState.update { it.copy(toastMessage = "Playing next: ${track.title}") }
    }

    fun addToQueue(track: MusicTrack) {
        playbackController.addToQueue(track)
        _browseState.update { it.copy(toastMessage = "Added \"${track.title}\" to queue") }
    }

    fun startMix(track: MusicTrack) {
        playbackController.startMixForTrack(track)
        _browseState.update { it.copy(toastMessage = "Starting mix from ${track.title}") }
    }

    fun watchTrackVideo(track: MusicTrack) {
        playbackController.playTrack(
            track = track,
            queue = listOf(track),
            playlistTitle = track.title,
            sourceLabel = "Playing Music Video",
            preferVideo = true,
            openPlayer = true
        )
    }

    fun playOfflineDownload(task: DownloadTask) {
        playbackController.playOfflineDownload(task)
    }

    fun downloadTrack(track: MusicTrack, preferredQuality: AudioQualityOption? = null) {
        viewModelScope.launch {
            val tier = preferredQuality?.qualityBadge ?: "Hi-Res"
            _browseState.update { it.copy(toastMessage = "Preparing $tier download: ${track.title}") }
            musicRepository.downloadTrack(track, preferredQuality)
                .onSuccess {
                    _browseState.update { it.copy(toastMessage = "Downloading $tier: \"${track.title}\"") }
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
            _browseState.update { it.copy(toastMessage = "Queuing ${tracks.size} Hi-Res tracks for offline download…") }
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

    fun showToast(message: String) {
        _browseState.update { it.copy(toastMessage = message) }
    }

    fun dismissToast() {
        _browseState.update { it.copy(toastMessage = null) }
    }
}
