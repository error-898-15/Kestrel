// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.core.watchparty.WatchPartySyncManager
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.model.PlayerCustomizationSettings
import com.kestrel.domain.model.PlayerOrientationMode
import com.kestrel.domain.model.ProfilesState
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.ServerSearchTarget
import com.kestrel.domain.model.StreamAutoSelector
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.UserProfile
import com.kestrel.domain.model.WatchPartySharedStream
import com.kestrel.domain.model.WatchPartyUiState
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject

data class TrackOption(
    val id: String,
    val label: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val isSelected: Boolean,
    val subLabel: String? = null,
    val channelTag: String? = null
)

data class PlayerUiState(
    val session: PlaybackSession? = null,
    val playbackSpeed: Float = 1.0f,
    val orientationMode: PlayerOrientationMode = PlayerOrientationMode.LANDSCAPE,
    val isResolvingNextEpisode: Boolean = false,
    val errorMessage: String? = null,
    val skipSegments: List<SkipSegment> = emptyList()
)

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playbackSessionManager: PlaybackSessionManager,
    private val catalogRepository: CatalogRepository,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    val okHttpClient: OkHttpClient,
    val tvServerManager: TvServerManager,
    private val watchPartySyncManager: WatchPartySyncManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlayerUiState(session = playbackSessionManager.session.value))
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    val appCustomize: StateFlow<AppCustomizeSettings> = settingsRepository.appCustomizeSettings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppCustomizeSettings())

    val playerCustomization: StateFlow<PlayerCustomizationSettings> =
        settingsRepository.playerCustomizationSettings
            .stateIn(viewModelScope, SharingStarted.Eagerly, PlayerCustomizationSettings())

    val activeProfile: StateFlow<UserProfile> = settingsRepository.profilesState
        .map { state: ProfilesState ->
            state.profiles.firstOrNull { it.id == state.activeProfileId }
                ?: state.profiles.firstOrNull()
                ?: UserProfile(id = "guest", name = "Guest")
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserProfile(id = "guest", name = "Guest"))

    val watchPartyState: StateFlow<WatchPartyUiState> = watchPartySyncManager.state

    private val failedSourceIds = mutableSetOf<String>()
    private var lastEpisodeKey: String? = null
    private var nextEpisodeJob: Job? = null
    private var skipSegmentsJob: Job? = null
    private var userOverrodeSpeed = false
    private var userManuallySelectedSource = false
    private var lastAutoSelectedEpisodeKey: String? = null
    private var lastTvProgressSaveElapsedMs = 0L

    init {
        viewModelScope.launch {
            settingsRepository.watchPartyRelayUrl.collect { relayUrl ->
                watchPartySyncManager.configureRelayUrl(relayUrl)
            }
        }
        viewModelScope.launch {
            playbackSessionManager.session.collect { s ->
                val epKey = "${s?.details?.id.orEmpty()}|${s?.selectedEpisode?.id.orEmpty()}"
                if (epKey != lastEpisodeKey) {
                    lastEpisodeKey = epKey
                    failedSourceIds.clear()
                    userManuallySelectedSource = false
                    lastAutoSelectedEpisodeKey = null
                    _uiState.update { it.copy(session = s, skipSegments = emptyList()) }
                    if (s != null) {
                        loadSkipSegments(s)
                        maybeAutoSelectPreferredSource(s, epKey)
                    }
                } else {
                    _uiState.update { it.copy(session = s) }
                    if (s != null && !userManuallySelectedSource && lastAutoSelectedEpisodeKey != epKey && s.links.streams.size > 1) {
                        maybeAutoSelectPreferredSource(s, epKey)
                    }
                }
            }
        }
        viewModelScope.launch {
            settingsRepository.defaultPlaybackSpeed.collect { speed ->
                if (!userOverrodeSpeed) {
                    _uiState.update { it.copy(playbackSpeed = speed.coerceIn(0.5f, 2.5f)) }
                }
            }
        }
        viewModelScope.launch {
            settingsRepository.playerOrientationMode.collect { mode ->
                _uiState.update { it.copy(orientationMode = mode) }
            }
        }
    }

    // --- Watch Party Actions ---

    fun startWatchParty(
        currentPositionMs: Long,
        isPlaying: Boolean,
        roomName: String = "",
        isPublic: Boolean = false
    ) {
        val session = _uiState.value.session
        val stream = session?.let {
            WatchPartySharedStream(
                title = it.details.title,
                streamUrl = it.selectedSource.url,
                qualityLabel = it.selectedSource.qualityLabel,
                extractorName = it.selectedSource.extractorName,
                posterUrl = it.details.posterUrl
            )
        }
        watchPartySyncManager.createParty(
            profile = activeProfile.value,
            currentStream = stream,
            initialPositionMs = currentPositionMs,
            initialPlaying = isPlaying,
            roomName = roomName.ifBlank { session?.details?.title.orEmpty() },
            isPublic = isPublic
        )
    }

    fun joinWatchParty(code: String) {
        val normalized = code.trim().uppercase()
        val matchedPublic = watchPartySyncManager.state.value.publicRooms.firstOrNull {
            it.roomCode.equals(normalized, ignoreCase = true)
        }
        watchPartySyncManager.joinParty(
            rawCode = normalized,
            profile = activeProfile.value,
            knownRoomName = matchedPublic?.roomName.orEmpty(),
            knownIsPublic = matchedPublic != null
        )
    }

    fun refreshPublicWatchParties() {
        watchPartySyncManager.refreshPublicRooms()
    }

    fun leaveWatchParty() {
        watchPartySyncManager.leaveParty()
    }

    fun setWatchPartyHostOnlyControl(enabled: Boolean) {
        watchPartySyncManager.setOnlyHostCanControl(enabled)
    }

    fun setWatchPartyShareStream(enabled: Boolean) {
        val session = _uiState.value.session
        val stream = session?.let {
            WatchPartySharedStream(
                title = it.details.title,
                streamUrl = it.selectedSource.url,
                qualityLabel = it.selectedSource.qualityLabel,
                extractorName = it.selectedSource.extractorName,
                posterUrl = it.details.posterUrl
            )
        }
        watchPartySyncManager.setShareMyStream(enabled, stream)
    }

    fun applyHostSharedStream(shared: WatchPartySharedStream, currentPositionMs: Long) {
        playbackSessionManager.updateSession { current ->
            val sharedSource = current.selectedSource.copy(
                id = "wp_shared_${shared.streamUrl.hashCode()}",
                url = shared.streamUrl,
                qualityLabel = shared.qualityLabel.ifBlank { "Shared" },
                extractorName = shared.extractorName.ifBlank { "Watch Party" }
            )
            current.copy(
                selectedSource = sharedSource,
                resumePositionMs = currentPositionMs.coerceAtLeast(0L)
            )
        }
    }

    fun broadcastWatchPartyPlayback(isPlaying: Boolean, positionMs: Long, speed: Float, force: Boolean = false) {
        watchPartySyncManager.broadcastPlaybackState(isPlaying, positionMs, speed, force)
    }

    fun sendWatchPartyChat(text: String) {
        watchPartySyncManager.sendChatMessage(text)
    }

    fun clearWatchPartyUnreadChat() {
        watchPartySyncManager.clearUnreadChat()
    }

    // --- Existing Playback Logic ---

    private fun maybeAutoSelectPreferredSource(session: PlaybackSession, epKey: String) {
        if (userManuallySelectedSource || session.links.streams.size <= 1) return
        val cust = playerCustomization.value
        val best = StreamAutoSelector.pickBestSource(
            sources = session.links.streams.filter { it.id !in failedSourceIds },
            quality = cust.defaultPlaybackQuality,
            primaryAudio = cust.defaultAudioLanguage,
            fallbackAudio = cust.fallbackAudioLanguage
        ) ?: return
        lastAutoSelectedEpisodeKey = epKey
        if (best.id != session.selectedSource.id) {
            playbackSessionManager.updateSession { current ->
                current.copy(selectedSource = best)
            }
        }
    }

    fun selectStreamSource(source: StreamSource, currentPositionMs: Long) {
        userManuallySelectedSource = true
        failedSourceIds.clear()
        tvServerManager.clearSourceQuarantine(source)
        playbackSessionManager.updateSession { current ->
            current.copy(
                selectedSource = source,
                resumePositionMs = currentPositionMs.coerceAtLeast(0L)
            )
        }
    }

    /**
     * Live-upgrades an active [StreamFormat.WEB_EMBED] source into a native Hardware ExoPlayer
     * [StreamSource] the instant [HybridBrowserPlayerView]'s all-frame Chromium network sniffer
     * captures the authenticated `.m3u8` / `.mpd` / `.mp4` stream (with cookies + Referer + UA).
     * Keeps the original WEB_EMBED in `links.streams` as a fallback if ExoPlayer ever errors.
     */
    fun upgradeWebEmbedToNativeStream(
        originWebEmbedId: String,
        capturedUrl: String,
        format: StreamFormat,
        headers: Map<String, String>,
        referer: String?,
        currentPositionMs: Long
    ) {
        if (capturedUrl.isBlank()) return
        val session = _uiState.value.session ?: return
        if (session.selectedSource.id != originWebEmbedId) return
        val upgradedId = "native_sniff_${capturedUrl.hashCode()}"
        if (upgradedId in failedSourceIds) return

        val base = session.selectedSource
        val cleanName = base.extractorName
            .replace("· Browser Engine", "", ignoreCase = true)
            .replace("(Browser Engine)", "", ignoreCase = true)
            .trim()
            .ifBlank { base.providerName }
        val nativeSource = base.copy(
            id = upgradedId,
            extractorName = "$cleanName · Native HD",
            url = capturedUrl,
            qualityLabel = when (format) {
                StreamFormat.HLS -> "HLS Auto"
                StreamFormat.DASH -> "DASH Auto"
                StreamFormat.MP4 -> "Direct HD"
                else -> "HD"
            },
            qualityScore = 340,
            format = format,
            headers = headers,
            referer = referer ?: base.referer
        )
        tvServerManager.clearSourceQuarantine(nativeSource)
        playbackSessionManager.updateSession { current ->
            if (current.selectedSource.id != originWebEmbedId) return@updateSession current
            val updatedStreams = buildList {
                add(nativeSource)
                current.links.streams.forEach { existing ->
                    if (existing.id != nativeSource.id && existing.url != nativeSource.url) {
                        add(existing)
                    }
                }
            }
            current.copy(
                selectedSource = nativeSource,
                links = current.links.copy(streams = updatedStreams),
                resumePositionMs = currentPositionMs.coerceAtLeast(0L)
            )
        }
    }

    private fun loadSkipSegments(session: PlaybackSession) {
        skipSegmentsJob?.cancel()
        val ep = session.selectedEpisode ?: return
        val epId = ep.id
        val details = session.details
        skipSegmentsJob = viewModelScope.launch {
            val segments = runCatching {
                SkipSegmentsClient.fetchSegments(
                    okHttpClient = okHttpClient,
                    details = details,
                    episode = ep,
                    durationHintMs = (ep.runtimeMinutes?.toLong() ?: 0L) * 60_000L
                )
            }.getOrDefault(emptyList())
            _uiState.update { cur ->
                if (cur.session?.selectedEpisode?.id == epId) {
                    cur.copy(skipSegments = segments)
                } else {
                    cur
                }
            }
        }
    }

    fun tryNextStreamSource(currentPositionMs: Long): StreamSource? {
        val session = _uiState.value.session ?: return null
        failedSourceIds.add(session.selectedSource.id)
        val next = session.links.streams.firstOrNull { it.id !in failedSourceIds } ?: return null
        playbackSessionManager.updateSession { current ->
            current.copy(
                selectedSource = next,
                resumePositionMs = currentPositionMs
            )
        }
        return next
    }

    fun tryNextHealthyStreamSourceForTv(
        currentPositionMs: Long,
        markCurrentFailed: Boolean = true
    ): StreamSource? {
        val session = _uiState.value.session ?: return null
        if (markCurrentFailed) {
            failedSourceIds.add(session.selectedSource.id)
        }
        val next = tvServerManager.pickBestBackupSource(
            currentSource = session.selectedSource,
            allSources = session.links.streams,
            excludedIds = failedSourceIds
        ) ?: return null
        playbackSessionManager.updateSession { current ->
            current.copy(
                selectedSource = next,
                resumePositionMs = currentPositionMs.coerceAtLeast(0L)
            )
        }
        return next
    }

    fun prewarmTvBackupServers() {
        val session = _uiState.value.session ?: return
        tvServerManager.prewarmBackupServers(
            sources = session.links.streams,
            currentSourceId = session.selectedSource.id,
            scope = viewModelScope
        )
    }

    fun saveProgressThrottledForTv(positionMs: Long, durationMs: Long, force: Boolean = false) {
        if (positionMs <= 2_000L && !force) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastTvProgressSaveElapsedMs < 15_000L) return
        lastTvProgressSaveElapsedMs = now
        saveProgress(positionMs, durationMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        userOverrodeSpeed = true
        _uiState.update { it.copy(playbackSpeed = speed) }
    }

    fun saveProgress(positionMs: Long, durationMs: Long) {
        val session = _uiState.value.session ?: return
        if (positionMs <= 0L) return
        val details = session.details
        val ep = session.selectedEpisode
        val epLabel = ep?.let {
            if (it.season != null && it.episodeNumber != null) {
                "S${it.season}E${it.episodeNumber} • ${it.name}"
            } else {
                it.name
            }
        }
        viewModelScope.launch {
            libraryRepository.saveProgress(
                LibraryEntry(
                    mediaId = details.id,
                    providerId = details.providerId,
                    providerName = details.providerName,
                    title = details.title,
                    url = details.url,
                    type = details.type,
                    posterUrl = details.posterUrl,
                    lastPositionMs = positionMs,
                    durationMs = durationMs,
                    lastEpisodeId = ep?.id,
                    lastEpisodeLabel = epLabel
                )
            )
        }
    }

    fun playEpisode(episode: Episode) {
        val session = _uiState.value.session ?: return
        val details = session.details
        nextEpisodeJob?.cancel()
        nextEpisodeJob = viewModelScope.launch {
            _uiState.update { it.copy(isResolvingNextEpisode = true, errorMessage = null) }
            val settings = settingsRepository.serverSearchSettings.first()
            val target = ServerSearchTarget(
                originProviderId = details.providerId,
                originDataUrl = episode.dataUrl,
                title = details.title,
                mediaType = details.type,
                year = details.year,
                season = episode.season,
                episode = episode.episodeNumber,
                rawMediaUrl = details.url
            )
            var startedEpisodeSession = false
            catalogRepository.resolveLinksMultiServer(target = target, settings = settings)
                .catch { err ->
                    _uiState.update {
                        it.copy(
                            isResolvingNextEpisode = false,
                            errorMessage = err.message ?: "Failed to load episode"
                        )
                    }
                }
                .collect { update ->
                    val links = ResolvedLinks(
                        streams = update.allStreams,
                        subtitles = update.allSubtitles
                    )
                    if (!startedEpisodeSession && update.allStreams.isNotEmpty()) {
                        startedEpisodeSession = true
                        failedSourceIds.clear()
                        playbackSessionManager.startSession(
                            session.copy(
                                selectedEpisode = episode,
                                selectedSource = StreamAutoSelector.pickBestSource(
                                    sources = update.allStreams,
                                    quality = playerCustomization.value.defaultPlaybackQuality,
                                    primaryAudio = playerCustomization.value.defaultAudioLanguage,
                                    fallbackAudio = playerCustomization.value.fallbackAudioLanguage
                                ) ?: update.allStreams.first(),
                                links = links,
                                resumePositionMs = 0L
                            )
                        )
                        _uiState.update { it.copy(isResolvingNextEpisode = false) }
                    } else if (startedEpisodeSession && update.allStreams.isNotEmpty()) {
                        playbackSessionManager.updateSession { current ->
                            if (current.selectedEpisode?.id == episode.id) {
                                current.copy(links = links)
                            } else {
                                current
                            }
                        }
                    } else if (update.isComplete && !startedEpisodeSession) {
                        _uiState.update {
                            it.copy(
                                isResolvingNextEpisode = false,
                                errorMessage = "No streams found for ${episode.name}"
                            )
                        }
                    }
                }
        }
    }

    fun previousEpisode(): Episode? {
        val session = _uiState.value.session ?: return null
        val episodes = session.details.episodes
        val currentId = session.selectedEpisode?.id ?: return null
        val idx = episodes.indexOfFirst { it.id == currentId }
        return if (idx > 0) episodes[idx - 1] else null
    }

    fun nextEpisode(): Episode? {
        val session = _uiState.value.session ?: return null
        val episodes = session.details.episodes
        val currentId = session.selectedEpisode?.id ?: return null
        val idx = episodes.indexOfFirst { it.id == currentId }
        return if (idx >= 0 && idx + 1 < episodes.size) episodes[idx + 1] else null
    }

    override fun onCleared() {
        nextEpisodeJob?.cancel()
        skipSegmentsJob?.cancel()
        super.onCleared()
    }
}

