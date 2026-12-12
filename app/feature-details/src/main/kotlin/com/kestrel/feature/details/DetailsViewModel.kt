// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.details

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.core.download.HighSpeedDownloadManager
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.PlaybackStartMode
import com.kestrel.domain.model.ProviderServerProgress
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.ServerSearchSettings
import com.kestrel.domain.model.ServerSearchTarget
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.playback.PlaybackSession
import com.kestrel.domain.playback.PlaybackSessionManager
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.LibraryRepository
import com.kestrel.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URLDecoder
import javax.inject.Inject

data class DetailsUiState(
    val isLoading: Boolean = true,
    val details: MediaDetails? = null,
    val errorMessage: String? = null,
    val selectedSeason: Int? = null,
    val libraryEntry: LibraryEntry? = null,
    val appCustomize: AppCustomizeSettings = AppCustomizeSettings(),
    val isResolvingLinks: Boolean = false,
    val resolvingEpisode: Episode? = null,
    val resolvedLinks: ResolvedLinks? = null,
    val linkError: String? = null,
    val isSourceSheetOpen: Boolean = false,
    val isAskWhereToPlayOpen: Boolean = false,
    val pendingPlayEpisode: Episode? = null,
    val serverSearchProgress: List<ProviderServerProgress> = emptyList(),
    val selectedServerFilterProviderId: String? = null,
    val searchAcrossProviders: Boolean = true,
    val completedServerCount: Int = 0,
    val totalServerCount: Int = 0,
    val isWaitingForAutoPlay: Boolean = false,
    val autoPlayEvent: Int = 0,
    val isDownloadSheetOpen: Boolean = false,
    val downloadTargetEpisode: Episode? = null,
    val isResolvingDownloads: Boolean = false,
    val downloadStreams: List<StreamSource> = emptyList(),
    val downloadServerProgress: List<ProviderServerProgress> = emptyList(),
    val downloadCompletedCount: Int = 0,
    val downloadTotalCount: Int = 0,
    val downloadError: String? = null,
    val downloadNotice: String? = null
)

@HiltViewModel
class DetailsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val catalogRepository: CatalogRepository,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val playbackSessionManager: PlaybackSessionManager,
    private val highSpeedDownloadManager: HighSpeedDownloadManager
) : ViewModel() {

    private val providerId: String = decodeArg(savedStateHandle["providerId"])
    private val mediaUrl: String = decodeArg(savedStateHandle["url"])

    /** True when opened from Home "Continue watching": ask for the server right away and resume. */
    private val autoResume: Boolean = when (val raw = savedStateHandle.get<Any?>("resume")) {
        is Boolean -> raw
        is String -> raw.toBoolean()
        else -> false
    }
    private var autoResumeTriggered = false

    private val serverSettings: StateFlow<ServerSearchSettings> = settingsRepository.serverSearchSettings
        .stateIn(viewModelScope, SharingStarted.Eagerly, ServerSearchSettings())

    private val _uiState = MutableStateFlow(DetailsUiState())
    val uiState: StateFlow<DetailsUiState> = _uiState.asStateFlow()

    private var resolutionJob: Job? = null
    private var downloadResolutionJob: Job? = null
    private var enrichJob: Job? = null
    private var lastOnlyOriginProvider: Boolean = false
    private var autoPlayedInCurrentSearch: Boolean = false

    init {
        observeAppCustomize()
        load()
    }

    private fun observeAppCustomize() {
        viewModelScope.launch {
            settingsRepository.appCustomizeSettings.collectLatest { custom ->
                _uiState.update { it.copy(appCustomize = custom) }
            }
        }
    }

    fun load() {
        if (providerId.isBlank() || mediaUrl.isBlank()) {
            _uiState.update { it.copy(isLoading = false, errorMessage = "Missing media reference") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            catalogRepository.loadDetails(providerId, mediaUrl)
                .onSuccess { details ->
                    val firstSeason = details.episodes.mapNotNull { it.season }.minOrNull()
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            details = details,
                            selectedSeason = firstSeason
                        )
                    }
                    observeLibrary(details.id)
                    enrichInBackground(details)
                    if (autoResume && !autoResumeTriggered) {
                        autoResumeTriggered = true
                        viewModelScope.launch {
                            val entry = withTimeoutOrNull(2_500L) {
                                _uiState.first { it.libraryEntry != null }.libraryEntry
                            }
                            val resumeEpisode = details.episodes.firstOrNull { it.id == entry?.lastEpisodeId }
                                ?: details.episodes.firstOrNull()
                            resolveForPlay(resumeEpisode)
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Failed to load details"
                        )
                    }
                }
        }
    }

    /**
     * Page opens instantly with the provider's own data; plot, artwork, cast, trailers, ratings and
     * episode details from the Stremio metadata addons are merged in piece by piece, each one the
     * moment it arrives (no waiting for the slowest addon).
     */
    private fun enrichInBackground(base: MediaDetails) {
        enrichJob?.cancel()
        enrichJob = viewModelScope.launch {
            catalogRepository.enrichDetailsProgressive(base)
                .catch { }
                .collect { enriched ->
                    _uiState.update { state ->
                        if (state.details?.id == base.id) state.copy(details = enriched) else state
                    }
                }
        }
    }

    private fun observeLibrary(mediaId: String) {
        viewModelScope.launch {
            libraryRepository.observeEntry(mediaId).collectLatest { entry ->
                _uiState.update { it.copy(libraryEntry = entry) }
            }
        }
    }

    fun selectSeason(season: Int) {
        _uiState.update { it.copy(selectedSeason = season) }
    }

    fun toggleFavorite() {
        val details = _uiState.value.details ?: return
        viewModelScope.launch {
            libraryRepository.toggleFavorite(details)
        }
    }

    fun markWatched() {
        val details = _uiState.value.details ?: return
        val existing = _uiState.value.libraryEntry
        val firstEp = details.episodes.firstOrNull()
        viewModelScope.launch {
            if (existing != null && existing.lastPositionMs > 0L) {
                libraryRepository.removeFromHistory(details.id)
            } else {
                libraryRepository.saveProgress(
                    LibraryEntry(
                        mediaId = details.id,
                        providerId = details.providerId,
                        providerName = details.providerName,
                        title = details.title,
                        url = details.url,
                        type = details.type,
                        posterUrl = details.posterUrl,
                        isFavorite = existing?.isFavorite ?: false,
                        lastPositionMs = 60_000L,
                        durationMs = 60_000L,
                        lastEpisodeId = firstEp?.id,
                        lastEpisodeLabel = firstEp?.let {
                            if (it.season != null && it.episodeNumber != null) {
                                "S${it.season}E${it.episodeNumber} • ${it.name}"
                            } else it.name
                        }
                    )
                )
            }
        }
    }

    fun resolveForPlay(
        episode: Episode? = null,
        forceOriginOnly: Boolean? = null,
        forceShowSheet: Boolean = false
    ) {
        val details = _uiState.value.details ?: return
        val targetEpisode = episode ?: details.episodes.firstOrNull()
        val settings = serverSettings.value

        if (settings.askWhereToPlay && forceOriginOnly == null && !forceShowSheet) {
            _uiState.update {
                it.copy(
                    isAskWhereToPlayOpen = true,
                    pendingPlayEpisode = targetEpisode
                )
            }
            return
        }

        val onlyOrigin = forceOriginOnly ?: false
        lastOnlyOriginProvider = onlyOrigin
        autoPlayedInCurrentSearch = false

        val dataUrl = targetEpisode?.dataUrl
            ?: details.playDataUrl
            ?: details.url

        val searchTarget = ServerSearchTarget(
            originProviderId = details.providerId,
            originDataUrl = dataUrl,
            title = details.title,
            mediaType = details.type,
            year = details.year,
            season = targetEpisode?.season,
            episode = targetEpisode?.episodeNumber,
            rawMediaUrl = details.url
        )

        val openSheetImmediately = forceShowSheet ||
            settings.alwaysShowServerList ||
            settings.playbackStartMode == PlaybackStartMode.WAIT_FOR_MORE

        val waitForAutoPlay = !forceShowSheet &&
            !settings.alwaysShowServerList &&
            settings.playbackStartMode == PlaybackStartMode.FIRST_FOUND

        resolutionJob?.cancel()
        resolutionJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAskWhereToPlayOpen = false,
                    pendingPlayEpisode = null,
                    isResolvingLinks = true,
                    resolvingEpisode = targetEpisode,
                    resolvedLinks = null,
                    linkError = null,
                    isSourceSheetOpen = openSheetImmediately,
                    serverSearchProgress = emptyList(),
                    selectedServerFilterProviderId = null,
                    searchAcrossProviders = !onlyOrigin,
                    completedServerCount = 0,
                    totalServerCount = 0,
                    isWaitingForAutoPlay = waitForAutoPlay
                )
            }

            catalogRepository.resolveLinksMultiServer(
                target = searchTarget,
                settings = settings,
                onlyOriginProvider = onlyOrigin
            )
                .catch { err ->
                    _uiState.update {
                        it.copy(
                            isResolvingLinks = false,
                            isWaitingForAutoPlay = false,
                            linkError = err.message ?: "Failed to resolve streams"
                        )
                    }
                }
                .collect { update ->
                    val links = ResolvedLinks(
                        streams = update.allStreams,
                        subtitles = update.allSubtitles
                    )
                    val shouldAutoPlayNow = !autoPlayedInCurrentSearch &&
                        _uiState.value.isWaitingForAutoPlay &&
                        update.allStreams.isNotEmpty()

                    val noStreamsAtEnd = update.isComplete && update.allStreams.isEmpty()
                    val errorMsg = if (noStreamsAtEnd) {
                        buildNoStreamsErrorMessage(update.providers)
                    } else null

                    _uiState.update { state ->
                        val activeFilter = state.selectedServerFilterProviderId
                        val keepFilter = activeFilter != null && update.providers.any { it.providerId == activeFilter }
                        state.copy(
                            isResolvingLinks = !update.isComplete,
                            resolvedLinks = if (update.allStreams.isNotEmpty() || update.allSubtitles.isNotEmpty()) links else null,
                            serverSearchProgress = update.providers,
                            selectedServerFilterProviderId = if (keepFilter) activeFilter else null,
                            completedServerCount = update.completedCount,
                            totalServerCount = update.totalCount,
                            linkError = errorMsg,
                            isWaitingForAutoPlay = if (shouldAutoPlayNow || update.isComplete) false else state.isWaitingForAutoPlay,
                            isSourceSheetOpen = when {
                                shouldAutoPlayNow -> false
                                noStreamsAtEnd && state.isWaitingForAutoPlay -> true
                                else -> state.isSourceSheetOpen
                            }
                        )
                    }

                    if (shouldAutoPlayNow) {
                        autoPlayedInCurrentSearch = true
                        val firstSource = update.allStreams.first()
                        val stateNow = _uiState.value
                        val resumeMs = if (targetEpisode == null || targetEpisode.id == stateNow.libraryEntry?.lastEpisodeId) {
                            stateNow.libraryEntry?.lastPositionMs ?: 0L
                        } else 0L
                        playbackSessionManager.startSession(
                            PlaybackSession(
                                details = details,
                                selectedEpisode = targetEpisode,
                                selectedSource = firstSource,
                                links = links,
                                resumePositionMs = resumeMs
                            )
                        )
                        _uiState.update { it.copy(autoPlayEvent = it.autoPlayEvent + 1) }
                    } else if (autoPlayedInCurrentSearch && update.allStreams.isNotEmpty()) {
                        playbackSessionManager.updateSession { current ->
                            if (current.details.id == details.id && current.selectedEpisode?.id == targetEpisode?.id) {
                                current.copy(links = links)
                            } else {
                                current
                            }
                        }
                    }
                }
        }
    }

    fun confirmAskWhereToPlay(onlyOriginProvider: Boolean) {
        val ep = _uiState.value.pendingPlayEpisode
        _uiState.update { it.copy(isAskWhereToPlayOpen = false, pendingPlayEpisode = null) }
        resolveForPlay(episode = ep, forceOriginOnly = onlyOriginProvider, forceShowSheet = false)
    }

    fun dismissAskWhereToPlay() {
        _uiState.update { it.copy(isAskWhereToPlayOpen = false, pendingPlayEpisode = null) }
    }

    fun refreshStreams() {
        val currentEp = _uiState.value.resolvingEpisode
        resolveForPlay(
            episode = currentEp,
            forceOriginOnly = lastOnlyOriginProvider,
            forceShowSheet = true
        )
    }

    fun selectServerFilter(providerId: String?) {
        _uiState.update { it.copy(selectedServerFilterProviderId = providerId) }
    }

    fun setSearchAcrossProviders(enabled: Boolean) {
        val currentEp = _uiState.value.resolvingEpisode
        resolveForPlay(
            episode = currentEp,
            forceOriginOnly = !enabled,
            forceShowSheet = true
        )
    }

    fun dismissSourcePicker() {
        if (!autoPlayedInCurrentSearch) {
            resolutionJob?.cancel()
            resolutionJob = null
        }
        _uiState.update {
            it.copy(
                isSourceSheetOpen = false,
                isResolvingLinks = false,
                isWaitingForAutoPlay = false,
                resolvedLinks = null,
                linkError = null
            )
        }
    }

    fun startPlayback(source: StreamSource) {
        val state = _uiState.value
        val details = state.details ?: return
        val links = state.resolvedLinks ?: ResolvedLinks(streams = listOf(source))
        val episode = state.resolvingEpisode
        val resumeMs = if (episode == null || episode.id == state.libraryEntry?.lastEpisodeId) {
            state.libraryEntry?.lastPositionMs ?: 0L
        } else {
            0L
        }
        autoPlayedInCurrentSearch = true

        playbackSessionManager.startSession(
            PlaybackSession(
                details = details,
                selectedEpisode = episode,
                selectedSource = source,
                links = links,
                resumePositionMs = resumeMs
            )
        )
        _uiState.update { it.copy(isSourceSheetOpen = false) }
    }

    // ==================== HIGH-SPEED DOWNLOAD PICKER ====================

    fun openDownloadPicker(episode: Episode? = null) {
        val details = _uiState.value.details ?: return
        val targetEpisode = episode ?: details.episodes.firstOrNull()
        val settings = serverSettings.value
        val dataUrl = targetEpisode?.dataUrl
            ?: details.playDataUrl
            ?: details.url

        val searchTarget = ServerSearchTarget(
            originProviderId = details.providerId,
            originDataUrl = dataUrl,
            title = details.title,
            mediaType = details.type,
            year = details.year,
            season = targetEpisode?.season,
            episode = targetEpisode?.episodeNumber,
            rawMediaUrl = details.url
        )

        downloadResolutionJob?.cancel()
        downloadResolutionJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isDownloadSheetOpen = true,
                    downloadTargetEpisode = targetEpisode,
                    isResolvingDownloads = true,
                    downloadStreams = emptyList(),
                    downloadServerProgress = emptyList(),
                    downloadCompletedCount = 0,
                    downloadTotalCount = 0,
                    downloadError = null
                )
            }

            catalogRepository.resolveLinksMultiServer(
                target = searchTarget,
                settings = settings,
                onlyOriginProvider = false
            )
                .catch { err ->
                    _uiState.update {
                        it.copy(
                            isResolvingDownloads = false,
                            downloadError = err.message ?: "Failed to load download servers"
                        )
                    }
                }
                .collect { update ->
                    val noStreamsAtEnd = update.isComplete && update.allStreams.isEmpty()
                    _uiState.update { state ->
                        state.copy(
                            isResolvingDownloads = !update.isComplete,
                            downloadStreams = update.allStreams,
                            downloadServerProgress = update.providers,
                            downloadCompletedCount = update.completedCount,
                            downloadTotalCount = update.totalCount,
                            downloadError = if (noStreamsAtEnd) {
                                buildNoStreamsErrorMessage(update.providers)
                            } else null
                        )
                    }
                }
        }
    }

    fun refreshDownloadSources() {
        openDownloadPicker(_uiState.value.downloadTargetEpisode)
    }

    fun dismissDownloadPicker() {
        downloadResolutionJob?.cancel()
        downloadResolutionJob = null
        _uiState.update {
            it.copy(
                isDownloadSheetOpen = false,
                isResolvingDownloads = false
            )
        }
    }

    fun startHighSpeedDownload(
        source: StreamSource,
        qualityLabel: String? = null,
        languageLabel: String? = null,
        overrideEpisode: Episode? = null
    ) {
        val state = _uiState.value
        val details = state.details ?: return
        val ep = overrideEpisode ?: state.downloadTargetEpisode ?: state.resolvingEpisode
        val task = highSpeedDownloadManager.enqueueDownload(
            details = details,
            episode = ep,
            source = source,
            qualityLabel = qualityLabel,
            languageLabel = languageLabel
        )
        _uiState.update {
            it.copy(
                isDownloadSheetOpen = false,
                downloadNotice = "High-speed download started (${task.qualityLabel} • ${task.languageLabel}) — view in Library → Downloads"
            )
        }
    }

    fun clearDownloadNotice() {
        _uiState.update { it.copy(downloadNotice = null) }
    }

    override fun onCleared() {
        resolutionJob?.cancel()
        downloadResolutionJob?.cancel()
        enrichJob?.cancel()
        super.onCleared()
    }

    private fun buildNoStreamsErrorMessage(providers: List<ProviderServerProgress>): String {
        if (providers.isEmpty()) {
            return "No enabled stream providers matched your server search settings."
        }
        val errors = providers.mapNotNull { p ->
            p.errorMessage?.takeIf { it.isNotBlank() }?.let { "${p.providerName}: $it" }
        }
        return if (errors.isNotEmpty()) {
            "No playable streams found across ${providers.size} server(s). ${errors.take(2).joinToString(" • ")}"
        } else {
            "No playable streams found across ${providers.size} server(s)."
        }
    }

    private fun decodeArg(raw: String?): String =
        if (raw.isNullOrBlank()) "" else runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
}
