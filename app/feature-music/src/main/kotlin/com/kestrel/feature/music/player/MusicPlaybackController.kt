// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.player

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import com.kestrel.domain.model.DownloadTask
import com.kestrel.feature.music.data.MusicRepository
import com.kestrel.feature.music.model.EqBandState
import com.kestrel.feature.music.model.EqPreset
import com.kestrel.feature.music.model.LyricsState
import com.kestrel.feature.music.model.MusicPlayerUiState
import com.kestrel.feature.music.model.MusicRepeatMode
import com.kestrel.feature.music.model.MusicTrack
import com.kestrel.feature.music.model.ResolvedMusicStreams
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
@Singleton
class MusicPlaybackController @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val musicRepository: MusicRepository,
    okHttpClient: OkHttpClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val requestHeadersHolder = HashMap<String, String>()
    private val okHttpDataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
        .setUserAgent("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15")
    private val dataSourceFactory = DefaultDataSource.Factory(appContext, okHttpDataSourceFactory)

    private var _exoPlayer: ExoPlayer? = null
    private var _mediaSession: MediaSession? = null
    private var tickerJob: Job? = null

    val exoPlayer: ExoPlayer
        get() = ensurePlayerInitialized()

    private val _state = MutableStateFlow(MusicPlayerUiState())
    val state: StateFlow<MusicPlayerUiState> = _state.asStateFlow()

    private val _lyrics = MutableStateFlow(LyricsState())
    val lyrics: StateFlow<LyricsState> = _lyrics.asStateFlow()

    private val _isPlayerSheetExpanded = MutableStateFlow(false)
    val isPlayerSheetExpanded: StateFlow<Boolean> = _isPlayerSheetExpanded.asStateFlow()

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var attachedAudioSessionId: Int = C.AUDIO_SESSION_ID_UNSET

    private var resolvedCache = HashMap<String, ResolvedMusicStreams>()
    private var loadJob: Job? = null
    private var lyricsJob: Job? = null
    private var sleepTimerJob: Job? = null

    private fun ensurePlayerInitialized(): ExoPlayer {
        _exoPlayer?.let { return it }
        val renderersFactory = DefaultRenderersFactory(appContext)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        val trackSelector = DefaultTrackSelector(appContext).apply {
            setParameters(
                buildUponParameters()
                    .setForceHighestSupportedBitrate(true)
                    .setMaxAudioBitrate(Int.MAX_VALUE)
                    .setAllowAudioMixedMimeTypeAdaptiveness(true)
                    .setAllowAudioMixedChannelCountAdaptiveness(true)
            )
        }
        val player = ExoPlayer.Builder(appContext, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(10_000, 60_000, 750, 1_500)
                    .build()
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        _state.update { it.copy(isBuffering = true) }
                    }
                    Player.STATE_READY -> {
                        attachAudioEffectsIfNeeded(player.audioSessionId)
                        _state.update {
                            it.copy(
                                isBuffering = false,
                                isResolvingStream = false,
                                durationMs = player.duration.coerceAtLeast(0L),
                                errorMessage = null
                            )
                        }
                    }
                    Player.STATE_ENDED -> {
                        onTrackEnded()
                    }
                    Player.STATE_IDLE -> {
                        _state.update { it.copy(isBuffering = false) }
                    }
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachAudioEffectsIfNeeded(audioSessionId)
            }

            override fun onPlayerError(error: PlaybackException) {
                val track = _state.value.currentTrack
                if (track != null && _state.value.isVideoMode) {
                    _state.update {
                        it.copy(
                            isVideoMode = false,
                            statusNotice = "Video unavailable — switched to audio"
                        )
                    }
                    playResolvedTrack(track, preferVideo = false, resumeMs = player.currentPosition.coerceAtLeast(0L))
                } else {
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isResolvingStream = false,
                            errorMessage = error.localizedMessage ?: "Audio playback failed"
                        )
                    }
                }
            }
        })

        _exoPlayer = player
        _mediaSession = runCatching {
            MediaSession.Builder(appContext, player)
                .setId("kestrel_music_session")
                .build()
        }.getOrNull()

        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                if (player.isPlaying || player.playbackState == Player.STATE_READY) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration.coerceAtLeast(0L)
                    if (_state.value.positionMs != pos || (dur > 0L && _state.value.durationMs != dur)) {
                        _state.update {
                            it.copy(
                                positionMs = pos,
                                durationMs = if (dur > 0L) dur else it.durationMs
                            )
                        }
                    }
                }
                delay(if (player.isPlaying) 350L else 1_000L)
            }
        }
        return player
    }

    fun openPlayerOverlay() {
        _isPlayerSheetExpanded.value = true
    }

    fun closePlayerOverlay() {
        _isPlayerSheetExpanded.value = false
    }

    fun playOfflineDownload(task: DownloadTask) {
        val offlineTrack = musicRepository.toOfflineTrack(task)
        val allOffline = _state.value.queue
            .takeIf { it.any { q -> q.videoId == offlineTrack.videoId } }
            ?: listOf(offlineTrack)
        playTrack(
            track = offlineTrack,
            queue = allOffline,
            openPlayer = true
        )
    }

    fun playTrack(
        track: MusicTrack,
        queue: List<MusicTrack> = listOf(track),
        playlistId: String? = null,
        playlistTitle: String = "",
        preferVideo: Boolean = false,
        openPlayer: Boolean = false
    ) {
        val normalizedQueue = (queue.ifEmpty { listOf(track) }).distinctBy { it.videoId }
        val index = normalizedQueue.indexOfFirst { it.videoId == track.videoId }.coerceAtLeast(0)

        if (openPlayer) {
            _isPlayerSheetExpanded.value = true
        }
        musicRepository.recordPlayed(track)

        _state.update {
            it.copy(
                currentTrack = track,
                queue = normalizedQueue,
                queueIndex = index,
                isVideoMode = preferVideo,
                isResolvingStream = true,
                isBuffering = true,
                positionMs = 0L,
                durationMs = (track.durationSeconds * 1000L).coerceAtLeast(0L),
                isCurrentLiked = musicRepository.isLiked(track.videoId),
                playlistTitle = playlistTitle,
                errorMessage = null,
                statusNotice = null
            )
        }

        playResolvedTrack(track, preferVideo = preferVideo, resumeMs = 0L)
        loadLyricsForTrack(track)
        loadUpNextAndRelated(track, playlistId)
    }

    fun playFromQueueIndex(index: Int) {
        val q = _state.value.queue
        if (index !in q.indices) return
        val target = q[index]
        _state.update {
            it.copy(
                currentTrack = target,
                queueIndex = index,
                isResolvingStream = true,
                isBuffering = true,
                positionMs = 0L,
                isCurrentLiked = musicRepository.isLiked(target.videoId),
                errorMessage = null
            )
        }
        musicRepository.recordPlayed(target)
        playResolvedTrack(target, preferVideo = _state.value.isVideoMode, resumeMs = 0L)
        loadLyricsForTrack(target)
    }

    private fun playResolvedTrack(track: MusicTrack, preferVideo: Boolean, resumeMs: Long) {
        loadJob?.cancel()
        loadJob = scope.launch {
            val localDownload = musicRepository.findCompletedDownload(track.videoId)
            val localPath = track.localFilePath ?: localDownload?.localFilePath
            if (!localPath.isNullOrBlank() && File(localPath).exists() && !preferVideo) {
                val uri = Uri.fromFile(File(localPath))
                val updatedTrack = track.copy(isDownloaded = true, localFilePath = localPath)
                _state.update {
                    it.copy(
                        currentTrack = updatedTrack,
                        hasVideoStream = resolvedCache[track.videoId]?.videoUrl != null,
                        isResolvingStream = false
                    )
                }
                prepareMediaUri(uri = uri, track = updatedTrack, headers = emptyMap(), resumeMs = resumeMs)
                // Background resolve only if user switches to video later
                launch {
                    val resolved = resolvedCache[track.videoId] ?: musicRepository.resolveStreams(track.videoId).getOrNull()
                    if (resolved != null) {
                        resolvedCache[track.videoId] = resolved
                        _state.update { s ->
                            if (s.currentTrack?.videoId == track.videoId) {
                                s.copy(
                                    hasVideoStream = !resolved.videoUrl.isNullOrBlank(),
                                    videoQualityLabel = resolved.videoQualityLabel
                                )
                            } else s
                        }
                    }
                }
                return@launch
            }

            val cached = resolvedCache[track.videoId]
            val resolved = cached ?: musicRepository.resolveStreams(track.videoId).getOrElse { err ->
                if (!localPath.isNullOrBlank() && File(localPath).exists()) {
                    prepareMediaUri(Uri.fromFile(File(localPath)), track, emptyMap(), resumeMs)
                    return@launch
                }
                _state.update {
                    it.copy(
                        isResolvingStream = false,
                        isBuffering = false,
                        errorMessage = err.message ?: "Failed to load track stream"
                    )
                }
                return@launch
            }
            resolvedCache[track.videoId] = resolved

            val hasAnyVideo = !resolved.videoUrl.isNullOrBlank() || !resolved.adaptiveVideoUrl.isNullOrBlank()
            val videoSelected = preferVideo && hasAnyVideo
            val chosenUrl = if (videoSelected) {
                resolved.videoUrl ?: resolved.adaptiveVideoUrl
            } else {
                resolved.audioUrl ?: resolved.videoUrl
            }

            if (chosenUrl.isNullOrBlank()) {
                _state.update {
                    it.copy(
                        isResolvingStream = false,
                        isBuffering = false,
                        errorMessage = "No playable audio URL returned"
                    )
                }
                return@launch
            }

            val enrichedTrack = track.copy(
                title = track.title.ifBlank { resolved.title ?: "Unknown Track" },
                artist = track.artist.ifBlank { resolved.author ?: "Unknown Artist" },
                thumbnailUrl = track.thumbnailUrl.ifBlank { resolved.thumbnailUrl.orEmpty() },
                durationSeconds = if (track.durationSeconds > 0) track.durationSeconds else resolved.durationSeconds,
                isDownloaded = !localPath.isNullOrBlank() && File(localPath).exists()
            )
            _state.update {
                it.copy(
                    currentTrack = enrichedTrack,
                    hasVideoStream = hasAnyVideo,
                    videoQualityLabel = resolved.videoQualityLabel,
                    audioCodec = resolved.audioCodec,
                    audioBitrateKbps = resolved.audioBitrateKbps,
                    audioSampleRateHz = resolved.audioSampleRateHz,
                    audioChannels = resolved.audioChannels,
                    isVideoMode = videoSelected,
                    isResolvingStream = false
                )
            }

            val adaptiveVideo = resolved.adaptiveVideoUrl
            val hiResAudio = resolved.audioUrl
            if (videoSelected && !adaptiveVideo.isNullOrBlank() && !hiResAudio.isNullOrBlank() && adaptiveVideo != hiResAudio) {
                prepareMergedVideoAndAudio(
                    videoUri = Uri.parse(adaptiveVideo),
                    audioUri = Uri.parse(hiResAudio),
                    track = enrichedTrack,
                    headers = resolved.requestHeaders,
                    resumeMs = resumeMs
                )
            } else {
                prepareMediaUri(
                    uri = Uri.parse(chosenUrl),
                    track = enrichedTrack,
                    headers = resolved.requestHeaders,
                    resumeMs = resumeMs
                )
            }
        }
    }

    private fun prepareMediaUri(
        uri: Uri,
        track: MusicTrack,
        headers: Map<String, String>,
        resumeMs: Long
    ) {
        requestHeadersHolder.clear()
        requestHeadersHolder.putAll(headers)
        okHttpDataSourceFactory.setDefaultRequestProperties(headers)
        val ua = headers.entries.firstOrNull { it.key.equals("user-agent", true) }?.value
            ?: "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15"
        okHttpDataSourceFactory.setUserAgent(ua)

        val item = MediaItem.Builder()
            .setUri(uri)
            .setMediaId(track.videoId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .build()
            )
            .build()

        exoPlayer.volume = _state.value.volumeLevel.coerceIn(0f, 1f)
        if (resumeMs > 0L) {
            exoPlayer.setMediaItem(item, resumeMs)
        } else {
            exoPlayer.setMediaItem(item)
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    private fun prepareMergedVideoAndAudio(
        videoUri: Uri,
        audioUri: Uri,
        track: MusicTrack,
        headers: Map<String, String>,
        resumeMs: Long
    ) {
        requestHeadersHolder.clear()
        requestHeadersHolder.putAll(headers)
        okHttpDataSourceFactory.setDefaultRequestProperties(headers)
        val ua = headers.entries.firstOrNull { it.key.equals("user-agent", true) }?.value
            ?: "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15"
        okHttpDataSourceFactory.setUserAgent(ua)

        val msFactory = DefaultMediaSourceFactory(dataSourceFactory)
        val videoSource = msFactory.createMediaSource(
            MediaItem.Builder().setUri(videoUri).setMediaId("${track.videoId}_vid").build()
        )
        val audioSource = msFactory.createMediaSource(
            MediaItem.Builder().setUri(audioUri).setMediaId("${track.videoId}_aud").build()
        )
        val merged = MergingMediaSource(true, videoSource, audioSource)

        exoPlayer.volume = _state.value.volumeLevel.coerceIn(0f, 1f)
        exoPlayer.setMediaSource(merged)
        if (resumeMs > 0L) {
            exoPlayer.seekTo(resumeMs)
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    private fun loadLyricsForTrack(track: MusicTrack) {
        lyricsJob?.cancel()
        lyricsJob = scope.launch {
            _lyrics.value = LyricsState(videoId = track.videoId, isLoading = true)
            val result = musicRepository.fetchLyrics(track)
            if (_state.value.currentTrack?.videoId == track.videoId) {
                _lyrics.value = result
            }
        }
    }

    private fun loadUpNextAndRelated(track: MusicTrack, playlistId: String?) {
        scope.launch {
            val res = musicRepository.fetchUpNextAndRelated(track.videoId, playlistId).getOrNull()
                ?: return@launch
            _state.update { s ->
                if (s.currentTrack?.videoId != track.videoId) return@update s
                val mergedQueue = if (s.queue.size <= 1 && res.queue.isNotEmpty()) {
                    (listOf(track) + res.queue.filterNot { it.videoId == track.videoId }).distinctBy { it.videoId }
                } else {
                    s.queue
                }
                val newIdx = mergedQueue.indexOfFirst { it.videoId == track.videoId }.coerceAtLeast(0)
                s.copy(
                    queue = mergedQueue,
                    queueIndex = newIdx,
                    relatedVideos = res.relatedItems,
                    playlistTitle = s.playlistTitle.ifBlank { res.playlistTitle },
                    artistSummary = res.artistSummary
                )
            }
        }
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
            }
            exoPlayer.playWhenReady = true
            exoPlayer.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceIn(0L, _state.value.durationMs.coerceAtLeast(1L))
        exoPlayer.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun skipNext() {
        val s = _state.value
        val q = s.queue
        if (q.isEmpty()) return
        val nextIdx = if (s.shuffleEnabled && q.size > 1) {
            val candidates = q.indices.filter { it != s.queueIndex }
            candidates.random()
        } else {
            val next = s.queueIndex + 1
            if (next < q.size) next else if (s.repeatMode == MusicRepeatMode.ALL) 0 else -1
        }
        if (nextIdx in q.indices) {
            playFromQueueIndex(nextIdx)
        }
    }

    fun skipPrevious() {
        if (exoPlayer.currentPosition > 3_500L) {
            seekTo(0L)
            return
        }
        val s = _state.value
        val q = s.queue
        if (q.isEmpty()) return
        val prevIdx = if (s.queueIndex - 1 >= 0) {
            s.queueIndex - 1
        } else if (s.repeatMode == MusicRepeatMode.ALL) {
            q.lastIndex
        } else {
            0
        }
        playFromQueueIndex(prevIdx)
    }

    private fun onTrackEnded() {
        val s = _state.value
        when (s.repeatMode) {
            MusicRepeatMode.ONE -> {
                exoPlayer.seekTo(0L)
                exoPlayer.playWhenReady = true
            }
            else -> {
                val hasNext = s.queueIndex + 1 < s.queue.size || s.repeatMode == MusicRepeatMode.ALL || s.shuffleEnabled
                if (hasNext && s.queue.size > 1) {
                    skipNext()
                } else {
                    _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                }
            }
        }
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeatMode() {
        _state.update {
            val next = when (it.repeatMode) {
                MusicRepeatMode.OFF -> MusicRepeatMode.ALL
                MusicRepeatMode.ALL -> MusicRepeatMode.ONE
                MusicRepeatMode.ONE -> MusicRepeatMode.OFF
            }
            it.copy(repeatMode = next)
        }
    }

    fun toggleVideoMode() {
        setVideoMode(!_state.value.isVideoMode)
    }

    fun setVideoMode(enableVideo: Boolean) {
        val s = _state.value
        val track = s.currentTrack ?: return
        if (s.isVideoMode == enableVideo && !s.isResolvingStream) return
        val resume = exoPlayer.currentPosition.coerceAtLeast(0L)
        _state.update {
            it.copy(
                isVideoMode = enableVideo,
                isResolvingStream = true,
                statusNotice = if (enableVideo) "Loading YouTube video…" else "Switched to Hi-Res audio"
            )
        }
        playResolvedTrack(track, preferVideo = enableVideo, resumeMs = resume)
    }

    fun playNext(track: MusicTrack) {
        _state.update { s ->
            val current = s.queue.filterNot { it.videoId == track.videoId }.toMutableList()
            val insertAt = (s.queueIndex + 1).coerceIn(0, current.size)
            current.add(insertAt, track)
            s.copy(
                queue = current,
                statusNotice = "Playing \"${track.title}\" next"
            )
        }
    }

    fun addToQueue(track: MusicTrack) {
        _state.update { s ->
            val updated = (s.queue.filterNot { it.videoId == track.videoId } + track)
            s.copy(
                queue = updated,
                statusNotice = "Added \"${track.title}\" to queue"
            )
        }
    }

    fun startMixFromCurrent() {
        val track = _state.value.currentTrack ?: return
        _state.update { it.copy(statusNotice = "Starting mix from ${track.title}…") }
        scope.launch {
            val res = musicRepository.fetchUpNextAndRelated(track.videoId, null).getOrNull()
            val relatedTracks = res?.relatedItems.orEmpty().mapNotNull { it.toTrackOrNull() }
            val mixQueue = (listOf(track) + res?.queue.orEmpty() + relatedTracks).distinctBy { it.videoId }
            if (mixQueue.size > 1) {
                _state.update {
                    it.copy(
                        queue = mixQueue,
                        queueIndex = 0,
                        playlistTitle = "${track.title} Mix",
                        statusNotice = "Mix started (${mixQueue.size} tracks)"
                    )
                }
            }
        }
    }

    fun toggleDarkCinemaMode() {
        _state.update { it.copy(darkCinemaMode = !it.darkCinemaMode) }
    }

    fun toggleCurrentTrackLike() {
        val track = _state.value.currentTrack ?: return
        val liked = musicRepository.toggleLike(track)
        _state.update { it.copy(isCurrentLiked = liked) }
    }

    fun downloadCurrentTrack() {
        val track = _state.value.currentTrack ?: return
        scope.launch {
            _state.update { it.copy(statusNotice = "Starting download…") }
            musicRepository.downloadTrack(track)
                .onSuccess {
                    _state.update { it.copy(statusNotice = "Downloading \"${track.title}\" for offline playback") }
                }
                .onFailure { err ->
                    _state.update { it.copy(statusNotice = err.message ?: "Download failed") }
                }
        }
    }

    fun setVolumeLevel(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        exoPlayer.volume = clamped
        _state.update { it.copy(volumeLevel = clamped) }
    }

    fun selectEqPreset(preset: EqPreset) {
        val currentBands = _state.value.eqBands
        val updatedBands = currentBands.mapIndexed { idx, band ->
            val offset = preset.bandOffsetsDb.getOrElse(idx) { 0f }
            band.copy(levelDb = offset.coerceIn(band.minDb, band.maxDb))
        }
        _state.update { it.copy(eqPreset = preset, eqBands = updatedBands) }
        applyEqualizerBands(updatedBands)
    }

    fun setEqBandLevel(bandIndex: Int, levelDb: Float) {
        val updated = _state.value.eqBands.map { band ->
            if (band.index == bandIndex) {
                band.copy(levelDb = levelDb.coerceIn(band.minDb, band.maxDb))
            } else band
        }
        _state.update { it.copy(eqPreset = EqPreset.CUSTOM, eqBands = updated) }
        applyEqualizerBands(updated)
    }

    fun setBassBoost(strengthFraction: Float) {
        val clamped = strengthFraction.coerceIn(0f, 1f)
        _state.update { it.copy(bassBoostStrength = clamped) }
        runCatching {
            bassBoost?.enabled = clamped > 0.02f
            bassBoost?.setStrength((clamped * 1000f).roundToInt().toShort())
        }
    }

    fun setLoudnessGain(gainDb: Float) {
        val clamped = gainDb.coerceIn(0f, 12f)
        _state.update { it.copy(loudnessGainDb = clamped) }
        runCatching {
            loudnessEnhancer?.enabled = clamped > 0.2f
            loudnessEnhancer?.setTargetGain((clamped * 100f).roundToInt())
        }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _state.update { it.copy(sleepTimerRemainingMs = null, statusNotice = "Sleep timer cancelled") }
            return
        }
        val totalMs = minutes * 60_000L
        _state.update { it.copy(sleepTimerRemainingMs = totalMs, statusNotice = "Sleep timer set for ${minutes}m") }
        sleepTimerJob = scope.launch {
            var remaining = totalMs
            while (remaining > 0L && isActive) {
                delay(1_000L)
                remaining -= 1_000L
                _state.update { it.copy(sleepTimerRemainingMs = remaining.coerceAtLeast(0L)) }
            }
            if (isActive) {
                exoPlayer.pause()
                _state.update { it.copy(sleepTimerRemainingMs = null, statusNotice = "Playback paused by sleep timer") }
            }
        }
    }

    fun clearStatusNotice() {
        _state.update { it.copy(statusNotice = null) }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        _state.update { s ->
            if (fromIndex !in s.queue.indices || toIndex !in s.queue.indices) return@update s
            val mutable = s.queue.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            val currentId = s.currentTrack?.videoId
            val newIdx = mutable.indexOfFirst { it.videoId == currentId }.coerceAtLeast(0)
            s.copy(queue = mutable, queueIndex = newIdx)
        }
    }

    fun removeFromQueue(videoId: String) {
        _state.update { s ->
            if (s.currentTrack?.videoId == videoId) return@update s
            val updated = s.queue.filterNot { it.videoId == videoId }
            val newIdx = updated.indexOfFirst { it.videoId == s.currentTrack?.videoId }.coerceAtLeast(0)
            s.copy(queue = updated, queueIndex = newIdx)
        }
    }

    private fun attachAudioEffectsIfNeeded(sessionId: Int) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == 0 || sessionId == attachedAudioSessionId) return
        attachedAudioSessionId = sessionId
        releaseAudioEffects()

        runCatching {
            val eq = Equalizer(0, sessionId).apply { enabled = true }
            equalizer = eq
            val numBands = eq.numberOfBands.toInt().coerceAtLeast(1)
            val range = eq.bandLevelRange
            val minDb = (range[0] / 100f)
            val maxDb = (range[1] / 100f)
            val savedBands = _state.value.eqBands
            val realBands = (0 until numBands).map { idx ->
                val centerHz = eq.getCenterFreq(idx.toShort()) / 1000
                val savedDb = savedBands.getOrNull(idx)?.levelDb ?: 0f
                EqBandState(
                    index = idx,
                    centerFreqHz = centerHz,
                    levelDb = savedDb.coerceIn(minDb, maxDb),
                    minDb = minDb,
                    maxDb = maxDb
                )
            }
            _state.update { it.copy(eqBands = realBands) }
            applyEqualizerBands(realBands)
        }

        runCatching {
            val bb = BassBoost(0, sessionId)
            val strength = _state.value.bassBoostStrength
            bb.enabled = strength > 0.02f
            if (bb.strengthSupported) {
                bb.setStrength((strength * 1000f).roundToInt().toShort())
            }
            bassBoost = bb
        }

        runCatching {
            val le = LoudnessEnhancer(sessionId)
            val gain = _state.value.loudnessGainDb
            le.enabled = gain > 0.2f
            le.setTargetGain((gain * 100f).roundToInt())
            loudnessEnhancer = le
        }
    }

    private fun applyEqualizerBands(bands: List<EqBandState>) {
        val eq = equalizer ?: return
        runCatching {
            bands.forEach { b ->
                val mb = (b.levelDb * 100f).roundToInt().toShort()
                eq.setBandLevel(b.index.toShort(), mb)
            }
        }
    }

    private fun releaseAudioEffects() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { loudnessEnhancer?.release() }
        equalizer = null
        bassBoost = null
        loudnessEnhancer = null
    }

    fun release() {
        loadJob?.cancel()
        lyricsJob?.cancel()
        sleepTimerJob?.cancel()
        tickerJob?.cancel()
        releaseAudioEffects()
        runCatching { _mediaSession?.release() }
        runCatching { _exoPlayer?.release() }
        _mediaSession = null
        _exoPlayer = null
    }
}
