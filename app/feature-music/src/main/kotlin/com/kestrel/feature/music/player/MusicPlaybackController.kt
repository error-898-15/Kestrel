// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.player

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.session.MediaSession
import com.kestrel.domain.model.DownloadTask
import com.kestrel.feature.music.data.MusicRepository
import com.kestrel.feature.music.model.AudioQualityOption
import com.kestrel.feature.music.model.EqBandState
import com.kestrel.feature.music.model.EqPreset
import com.kestrel.feature.music.model.LyricsState
import com.kestrel.feature.music.model.MusicPlayerUiState
import com.kestrel.feature.music.model.MusicRepeatMode
import com.kestrel.feature.music.model.MusicTrack
import com.kestrel.feature.music.model.ResolvedMusicStreams
import com.kestrel.feature.music.model.upgradeMusicArtworkUrl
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
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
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

    /**
     * Clean, cookie-free, system-DNS OkHttpClient for ExoPlayer media streaming.
     * Avoids KestrelCookieJar, KestrelDohDns, and DisguisedHlsMediaInterceptor which caused
     * YouTube `googlevideo.com` HTTP 403 ("Source error") on Phone and Android TV.
     */
    private val streamOkHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 3, TimeUnit.MINUTES))
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val defaultDataSourceFactory = DefaultDataSource.Factory(
        appContext,
        OkHttpDataSource.Factory(streamOkHttpClient)
            .setUserAgent(DEFAULT_STREAM_USER_AGENT)
            .setDefaultRequestProperties(mapOf("TE" to "trailers"))
    )
    private val defaultMediaSourceFactory = DefaultMediaSourceFactory(defaultDataSourceFactory)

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

    private val resolvedCache = HashMap<String, ResolvedMusicStreams>()
    private val resolvedVideoCache = HashMap<String, ResolvedMusicStreams>()
    private var loadJob: Job? = null
    private var currentTrackRecoveryAttempts: Int = 0
    private var triedAudioUrlsForCurrentTrack = mutableSetOf<String>()
    private var triedVideoUrlsForCurrentTrack = mutableSetOf<String>()
    private var failedClientsForCurrentTrack = mutableSetOf<String>()
    private var prefetchJob: Job? = null
    private var lyricsJob: Job? = null
    private var sleepTimerJob: Job? = null

    private fun getValidCached(
        cache: HashMap<String, ResolvedMusicStreams>,
        videoId: String
    ): ResolvedMusicStreams? {
        val entry = cache[videoId] ?: return null
        if (entry.expiresAtMs > 0L && System.currentTimeMillis() >= entry.expiresAtMs) {
            cache.remove(videoId)
            return null
        }
        return entry
    }

    private fun isHttpForbiddenOrExpired(error: PlaybackException): Boolean {
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                if (cause.responseCode == 403 || cause.responseCode == 410 || cause.responseCode == 401) {
                    return true
                }
            }
            cause = cause.cause
        }
        return error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
    }

    fun ensurePlayerInitialized(): ExoPlayer {
        _exoPlayer?.let { return it }

        // Enable Media3 FFmpeg/extension audio decoders + high-precision AudioTrack output for crisp Hi-Res audio
        val renderersFactory = DefaultRenderersFactory(appContext)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
            .setEnableAudioTrackPlaybackParams(true)

        val player = ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(defaultMediaSourceFactory)
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 15_000,
                        /* maxBufferMs = */ 60_000,
                        /* bufferForPlaybackMs = */ 500,
                        /* bufferForPlaybackAfterRebufferMs = */ 1_000
                    )
                    .setPrioritizeTimeOverSizeThresholds(true)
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
            .setWakeMode(C.WAKE_MODE_NETWORK)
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
                        currentTrackRecoveryAttempts = 0
                        attachAudioEffectsIfNeeded(player.audioSessionId)
                        _state.update {
                            it.copy(
                                isBuffering = false,
                                isResolvingStream = false,
                                isResolvingVideo = false,
                                durationMs = player.duration.coerceAtLeast(0L),
                                errorMessage = null
                            )
                        }
                        prefetchNextTrackInQueue()
                    }
                    Player.STATE_ENDED -> {
                        onTrackEnded()
                    }
                    Player.STATE_IDLE -> {
                        _state.update { it.copy(isBuffering = false) }
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                // Capture real decoded audio format details for Audio Details sheet
                for (group in tracks.groups) {
                    if (group.type == C.TRACK_TYPE_AUDIO && group.isSelected) {
                        val fmt = group.getTrackFormat(0)
                        val sampleRate = fmt.sampleRate.takeIf { it > 0 } ?: _state.value.audioSampleRateHz
                        val channels = fmt.channelCount.takeIf { it > 0 } ?: _state.value.audioChannels
                        val bitrateKbps = (fmt.bitrate / 1000).takeIf { it > 0 } ?: _state.value.audioBitrateKbps
                        val mime = fmt.sampleMimeType.orEmpty().lowercase()
                        val codec = when {
                            "opus" in mime -> "OPUS"
                            "flac" in mime -> "FLAC"
                            "mp4a" in mime || "aac" in mime -> "AAC"
                            "vorbis" in mime -> "VORBIS"
                            else -> _state.value.audioCodecLabel.substringAfterLast(" ").ifBlank { "OPUS" }
                        }
                        val label = if (bitrateKbps >= 145 || codec == "OPUS" || codec == "FLAC") {
                            "Hi-Res $codec"
                        } else {
                            codec
                        }
                        _state.update {
                            it.copy(
                                audioCodecLabel = label,
                                audioBitrateKbps = bitrateKbps,
                                audioSampleRateHz = sampleRate,
                                audioChannels = channels
                            )
                        }
                        break
                    }
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachAudioEffectsIfNeeded(audioSessionId)
            }

            override fun onPlayerError(error: PlaybackException) {
                val track = _state.value.currentTrack
                val resumePos = player.currentPosition.coerceAtLeast(0L)
                Log.w(TAG, "ExoPlayer error (${error.errorCodeName}) for ${track?.videoId}: ${error.message}")
                if (track == null) {
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isResolvingStream = false,
                            isResolvingVideo = false,
                            errorMessage = error.localizedMessage ?: "Playback failed"
                        )
                    }
                    return
                }

                val is403 = isHttpForbiddenOrExpired(error)

                // 1. Video mode automatic fallback ladder: HLS -> Merged Adaptive -> Progressive -> Next Client -> Hi-Res Audio
                if (_state.value.isVideoMode) {
                    val cachedVid = resolvedVideoCache[track.videoId]
                    if (cachedVid != null && !is403) {
                        val altHls = cachedVid.hlsVideoUrl?.takeIf {
                            it.isNotBlank() && it !in triedVideoUrlsForCurrentTrack
                        }
                        if (altHls != null) {
                            triedVideoUrlsForCurrentTrack.add(altHls)
                            prepareSingleMediaUri(Uri.parse(altHls), track, cachedVid.requestHeaders, resumePos)
                            return
                        }
                        val altAdaptive = cachedVid.videoAdaptiveUrl?.takeIf {
                            it.isNotBlank() && it !in triedVideoUrlsForCurrentTrack && !cachedVid.audioUrl.isNullOrBlank()
                        }
                        if (altAdaptive != null) {
                            triedVideoUrlsForCurrentTrack.add(altAdaptive)
                            prepareMergedVideoAndAudio(
                                videoUri = Uri.parse(altAdaptive),
                                audioUri = Uri.parse(cachedVid.audioUrl!!),
                                track = track,
                                headers = cachedVid.requestHeaders,
                                resumeMs = resumePos
                            )
                            return
                        }
                        val altProgressive = cachedVid.videoUrl?.takeIf {
                            it.isNotBlank() && it !in triedVideoUrlsForCurrentTrack
                        }
                        if (altProgressive != null) {
                            triedVideoUrlsForCurrentTrack.add(altProgressive)
                            prepareSingleMediaUri(Uri.parse(altProgressive), track, cachedVid.requestHeaders, resumePos)
                            return
                        }
                    }

                    // If 403 or all formats on this client failed, immediately switch to a fresh alternate client
                    if (currentTrackRecoveryAttempts < 2) {
                        currentTrackRecoveryAttempts++
                        cachedVid?.clientTag?.takeIf { it.isNotBlank() }?.let { failedClientsForCurrentTrack.add(it) }
                        resolvedVideoCache.remove(track.videoId)
                        _state.update { it.copy(isResolvingVideo = true, isBuffering = true, errorMessage = null) }
                        playResolvedTrack(track, preferVideo = true, resumeMs = resumePos, forceRefresh = true)
                        return
                    }

                    // Final video fallback: switch smoothly to verified Hi-Res Audio
                    currentTrackRecoveryAttempts = 0
                    failedClientsForCurrentTrack.clear()
                    resolvedVideoCache.remove(track.videoId)
                    _state.update {
                        it.copy(
                            isVideoMode = false,
                            isResolvingVideo = false,
                            statusNotice = "Video unavailable — switched to Hi-Res audio"
                        )
                    }
                    playResolvedTrack(track, preferVideo = false, resumeMs = resumePos, forceRefresh = false)
                    return
                }

                // 2. Audio mode smart fallback:
                //    - On HTTP 403/410: try 403-proof HLS audio first, then IMMEDIATELY switch InnerTube client
                //      (NEVER waste 15+ seconds looping through 5 dead adaptive URLs from the same blocked client!).
                //    - On codec/decoder error: try alternate codec (e.g. AAC if Opus unsupported on device).
                val cachedAudio = resolvedCache[track.videoId]
                val untriedHlsAudio = cachedAudio?.audioHlsUrl?.takeIf {
                    it.isNotBlank() && it !in triedAudioUrlsForCurrentTrack
                }
                if (untriedHlsAudio != null && cachedAudio != null) {
                    triedAudioUrlsForCurrentTrack.add(untriedHlsAudio)
                    _state.update {
                        it.copy(
                            audioCodecLabel = "Hi-Res AAC",
                            audioBitrateKbps = 160,
                            audioSampleRateHz = 48_000,
                            isBuffering = true,
                            errorMessage = null
                        )
                    }
                    prepareSingleMediaUri(
                        uri = Uri.parse(untriedHlsAudio),
                        track = track,
                        headers = cachedAudio.requestHeaders,
                        resumeMs = resumePos
                    )
                    return
                }

                if (!is403 && cachedAudio != null) {
                    // Try a different codec (e.g., AAC if OPUS hardware decoder failed on TV/phone)
                    val currentCodec = _state.value.audioCodecLabel.substringAfterLast(" ")
                    val altCodecOpt = cachedAudio.audioQualityOptions.firstOrNull { opt ->
                        opt.url.isNotBlank() &&
                            opt.url !in triedAudioUrlsForCurrentTrack &&
                            !opt.codec.equals(currentCodec, ignoreCase = true)
                    } ?: cachedAudio.audioQualityOptions.firstOrNull { opt ->
                        opt.url.isNotBlank() && opt.url !in triedAudioUrlsForCurrentTrack
                    }
                    if (altCodecOpt != null) {
                        triedAudioUrlsForCurrentTrack.add(altCodecOpt.url)
                        _state.update {
                            it.copy(
                                audioCodecLabel = if (altCodecOpt.isHiRes) "Hi-Res ${altCodecOpt.codec}" else altCodecOpt.codec,
                                audioBitrateKbps = altCodecOpt.bitrateKbps,
                                audioSampleRateHz = altCodecOpt.sampleRateHz,
                                audioChannels = altCodecOpt.channelCount,
                                isBuffering = true,
                                errorMessage = null
                            )
                        }
                        prepareSingleMediaUri(
                            uri = Uri.parse(altCodecOpt.url),
                            track = track,
                            headers = cachedAudio.requestHeaders,
                            resumeMs = resumePos
                        )
                        return
                    }
                }

                // Switch immediately to next working InnerTube client (e.g. VISIONOS -> IOS_PRODUCER -> fallback)
                if (currentTrackRecoveryAttempts < 2) {
                    currentTrackRecoveryAttempts++
                    cachedAudio?.clientTag?.takeIf { it.isNotBlank() }?.let { failedClientsForCurrentTrack.add(it) }
                    resolvedCache.remove(track.videoId)
                    _state.update { it.copy(isResolvingStream = true, isBuffering = true, errorMessage = null) }
                    playResolvedTrack(track, preferVideo = false, resumeMs = resumePos, forceRefresh = true)
                    return
                }

                resolvedCache.remove(track.videoId)
                _state.update {
                    it.copy(
                        isBuffering = false,
                        isResolvingStream = false,
                        isResolvingVideo = false,
                        errorMessage = "Unable to stream this track — tap Play to retry"
                    )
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
                delay(if (player.isPlaying) 300L else 900L)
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
            sourceLabel = "Playing from Downloads",
            playlistTitle = "Offline Library",
            openPlayer = true
        )
    }

    private fun stopCurrentPlayerSilently() {
        _exoPlayer?.let { p ->
            p.playWhenReady = false
            p.stop()
            p.clearMediaItems()
        }
    }

    fun playTrack(
        track: MusicTrack,
        queue: List<MusicTrack> = listOf(track),
        playlistId: String? = null,
        playlistTitle: String = "",
        sourceLabel: String = "",
        preferVideo: Boolean = false,
        openPlayer: Boolean = false
    ) {
        val normalizedQueue = (queue.ifEmpty { listOf(track) }).distinctBy { it.videoId }
        val index = normalizedQueue.indexOfFirst { it.videoId == track.videoId }.coerceAtLeast(0)
        if (openPlayer) {
            _isPlayerSheetExpanded.value = true
        }
        stopCurrentPlayerSilently()
        musicRepository.recordPlayed(track)

        val resolvedSourceLabel = sourceLabel.ifBlank {
            when {
                !track.albumTitle.isNullOrBlank() -> "Playing from Album"
                playlistTitle.isNotBlank() -> "Playing from Playlist"
                track.isDownloaded -> "Playing from Downloads"
                else -> "Playing from Music"
            }
        }
        val resolvedTitle = playlistTitle.ifBlank {
            track.albumTitle?.takeIf { it.isNotBlank() } ?: track.artist.ifBlank { "Now Playing" }
        }

        _state.update {
            it.copy(
                currentTrack = track,
                queue = normalizedQueue,
                queueIndex = index,
                isPlaying = false,
                isVideoMode = preferVideo,
                isResolvingStream = true,
                isResolvingVideo = preferVideo,
                isBuffering = true,
                positionMs = 0L,
                durationMs = (track.durationSeconds * 1000L).coerceAtLeast(0L),
                audioCodecLabel = "Hi-Res Audio",
                audioBitrateKbps = 0,
                audioQualityOptions = emptyList(),
                isCurrentLiked = musicRepository.isLiked(track.videoId),
                sourceLabel = resolvedSourceLabel,
                playlistTitle = resolvedTitle,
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
        stopCurrentPlayerSilently()
        _state.update {
            it.copy(
                currentTrack = target,
                queueIndex = index,
                isPlaying = false,
                isResolvingStream = true,
                isResolvingVideo = it.isVideoMode,
                isBuffering = true,
                positionMs = 0L,
                durationMs = (target.durationSeconds * 1000L).coerceAtLeast(0L),
                audioCodecLabel = "Hi-Res Audio",
                audioBitrateKbps = 0,
                audioQualityOptions = emptyList(),
                isCurrentLiked = musicRepository.isLiked(target.videoId),
                playlistTitle = target.albumTitle?.takeIf { a -> a.isNotBlank() } ?: it.playlistTitle,
                errorMessage = null
            )
        }
        musicRepository.recordPlayed(target)
        playResolvedTrack(target, preferVideo = _state.value.isVideoMode, resumeMs = 0L)
        loadLyricsForTrack(target)
    }

    fun playNextInQueue(track: MusicTrack) {
        _state.update { s ->
            if (s.currentTrack == null) {
                return@update s
            }
            val mutable = s.queue.filterNot { it.videoId == track.videoId && it.videoId != s.currentTrack.videoId }.toMutableList()
            val insertAt = (s.queueIndex + 1).coerceIn(0, mutable.size)
            mutable.add(insertAt, track)
            s.copy(
                queue = mutable,
                statusNotice = "\"${track.title}\" will play next"
            )
        }
        if (_state.value.currentTrack == null) {
            playTrack(track = track, queue = listOf(track), openPlayer = false)
        }
    }

    fun addToQueue(track: MusicTrack) {
        if (_state.value.currentTrack == null) {
            playTrack(track = track, queue = listOf(track), openPlayer = false)
            return
        }
        _state.update { s ->
            val updated = (s.queue + track).distinctBy { it.videoId }
            s.copy(
                queue = updated,
                statusNotice = "Added \"${track.title}\" to queue"
            )
        }
    }

    fun startMixForTrack(track: MusicTrack) {
        scope.launch {
            _state.update { it.copy(statusNotice = "Building Hi-Res Mix for ${track.title}…") }
            val mixRes = musicRepository.fetchMixForTrack(track.videoId).getOrNull()
            val mixTracks = (listOf(track) + (mixRes?.queue.orEmpty())).distinctBy { it.videoId }
            playTrack(
                track = track,
                queue = mixTracks,
                playlistId = "RDAMVM${track.videoId}",
                sourceLabel = "Playing from Mix",
                playlistTitle = "${track.title} Radio",
                preferVideo = false,
                openPlayer = true
            )
        }
    }

    private fun playResolvedTrack(
        track: MusicTrack,
        preferVideo: Boolean,
        resumeMs: Long,
        forceRefresh: Boolean = false
    ) {
        loadJob?.cancel()
        if (!forceRefresh) {
            currentTrackRecoveryAttempts = 0
            triedAudioUrlsForCurrentTrack.clear()
            triedVideoUrlsForCurrentTrack.clear()
            failedClientsForCurrentTrack.clear()
        }
        val excludedSnapshot = failedClientsForCurrentTrack.toSet()

        loadJob = scope.launch {
            val localDownload = musicRepository.findCompletedDownload(track.videoId)
            val localPath = track.localFilePath ?: localDownload?.localFilePath

            // 1. Offline Hi-Res audio mode
            if (!localPath.isNullOrBlank() && File(localPath).exists() && !preferVideo) {
                val file = File(localPath)
                val uri = Uri.fromFile(file)
                val updatedTrack = track.copy(
                    isDownloaded = true,
                    localFilePath = localPath,
                    localSizeBytes = file.length()
                )
                _state.update {
                    it.copy(
                        currentTrack = updatedTrack,
                        hasVideoStream = true,
                        audioContentLengthBytes = file.length(),
                        audioCodecLabel = localDownload?.qualityLabel?.ifBlank { "Offline Hi-Res" } ?: "Offline Hi-Res",
                        isResolvingStream = false,
                        isResolvingVideo = false
                    )
                }
                prepareSingleMediaUri(uri = uri, track = updatedTrack, headers = emptyMap(), resumeMs = resumeMs)
                // Background resolve stream options for Audio Details / Video switch
                launch {
                    val resolved = getValidCached(resolvedCache, track.videoId)
                        ?: musicRepository.resolveStreams(track.videoId).getOrNull()
                    if (resolved != null) {
                        resolvedCache[track.videoId] = resolved
                        _state.update { s ->
                            if (s.currentTrack?.videoId == track.videoId) {
                                s.copy(
                                    hasVideoStream = true,
                                    videoQualityLabel = resolved.videoQualityLabel ?: "HD",
                                    audioQualityOptions = resolved.audioQualityOptions
                                )
                            } else s
                        }
                    }
                }
                return@launch
            }

            // 2. YouTube Music Video mode: resolve official full-length YouTube music video in-app!
            if (preferVideo) {
                _state.update { it.copy(isResolvingVideo = true, isBuffering = true, errorMessage = null) }
                val cachedVid = if (forceRefresh) null else getValidCached(resolvedVideoCache, track.videoId)
                val vidResult = if (cachedVid != null) {
                    Result.success(cachedVid)
                } else {
                    musicRepository.resolveMusicVideoForTrack(track, excludeClients = excludedSnapshot)
                }
                vidResult.onSuccess { resolved ->
                    resolvedVideoCache[track.videoId] = resolved
                    val hlsVideo = resolved.hlsVideoUrl
                    val adaptiveVideo = resolved.videoAdaptiveUrl
                    val audioUrl = resolved.audioUrl
                    val muxedVideo = resolved.videoUrl
                    val safeResumeMs = if (resumeMs > 0L && (resolved.durationSeconds <= 0 || resumeMs < resolved.durationSeconds * 1000L - 5_000L)) {
                        resumeMs
                    } else {
                        0L
                    }
                    _state.update {
                        it.copy(
                            hasVideoStream = true,
                            isVideoMode = true,
                            videoQualityLabel = resolved.videoQualityLabel ?: "1080p",
                            audioCodecLabel = if (resolved.audioBitrateKbps >= 145 || resolved.audioCodec == "OPUS") {
                                "Hi-Res ${resolved.audioCodec}"
                            } else resolved.audioCodec,
                            audioBitrateKbps = resolved.audioBitrateKbps,
                            audioSampleRateHz = resolved.audioSampleRateHz,
                            audioChannels = resolved.audioChannels,
                            audioContentLengthBytes = resolved.audioContentLengthBytes,
                            audioQualityOptions = resolved.audioQualityOptions.ifEmpty { it.audioQualityOptions },
                            isResolvingStream = false,
                            isResolvingVideo = false,
                            errorMessage = null
                        )
                    }
                    // Priority: 1. Native HLS (.m3u8) -> 2. Merged H.264/VP9 Adaptive + Hi-Res Audio -> 3. Progressive MP4
                    if (!hlsVideo.isNullOrBlank()) {
                        triedVideoUrlsForCurrentTrack.add(hlsVideo)
                        prepareSingleMediaUri(
                            uri = Uri.parse(hlsVideo),
                            track = track,
                            headers = resolved.requestHeaders,
                            resumeMs = safeResumeMs
                        )
                    } else if (!adaptiveVideo.isNullOrBlank() && !audioUrl.isNullOrBlank()) {
                        triedVideoUrlsForCurrentTrack.add(adaptiveVideo)
                        prepareMergedVideoAndAudio(
                            videoUri = Uri.parse(adaptiveVideo),
                            audioUri = Uri.parse(audioUrl),
                            track = track,
                            headers = resolved.requestHeaders,
                            resumeMs = safeResumeMs
                        )
                    } else if (!muxedVideo.isNullOrBlank()) {
                        triedVideoUrlsForCurrentTrack.add(muxedVideo)
                        prepareSingleMediaUri(
                            uri = Uri.parse(muxedVideo),
                            track = track,
                            headers = resolved.requestHeaders,
                            resumeMs = safeResumeMs
                        )
                    } else {
                        _state.update {
                            it.copy(
                                isVideoMode = false,
                                isResolvingVideo = false,
                                statusNotice = "Video unavailable — playing Hi-Res audio"
                            )
                        }
                        playResolvedTrack(track, preferVideo = false, resumeMs = resumeMs)
                    }
                }.onFailure {
                    _state.update {
                        it.copy(
                            isVideoMode = false,
                            isResolvingVideo = false,
                            statusNotice = "YouTube video unavailable — switched to Hi-Res audio"
                        )
                    }
                    playResolvedTrack(track, preferVideo = false, resumeMs = resumeMs)
                }
                return@launch
            }

            // 3. Crisp Hi-Res Audio streaming mode
            val cached = if (forceRefresh) null else getValidCached(resolvedCache, track.videoId)
            val result = if (cached != null) {
                Result.success(cached)
            } else {
                musicRepository.resolveStreams(track.videoId, excludeClients = excludedSnapshot)
            }
            result.onSuccess { resolved ->
                resolvedCache[track.videoId] = resolved
                val targetUrl = resolved.audioUrl ?: resolved.audioHlsUrl ?: resolved.videoUrl ?: resolved.hlsVideoUrl
                if (targetUrl.isNullOrBlank()) {
                    _state.update {
                        it.copy(
                            isResolvingStream = false,
                            isBuffering = false,
                            errorMessage = "No playable Hi-Res stream found"
                        )
                    }
                    return@onSuccess
                }
                triedAudioUrlsForCurrentTrack.add(targetUrl)
                val upgradedThumb = upgradeMusicArtworkUrl(
                    track.thumbnailUrl.ifBlank { resolved.thumbnailUrl.orEmpty() },
                    1200
                )
                val enrichedTrack = track.copy(
                    title = track.title.ifBlank { resolved.title ?: "Unknown Track" },
                    artist = track.artist.ifBlank { resolved.author ?: "Unknown Artist" },
                    thumbnailUrl = upgradedThumb,
                    durationSeconds = if (track.durationSeconds > 0) track.durationSeconds else resolved.durationSeconds
                )
                val codecTag = if (resolved.audioBitrateKbps >= 145 || resolved.audioCodec == "OPUS") {
                    "Hi-Res ${resolved.audioCodec}"
                } else {
                    resolved.audioCodec
                }
                _state.update {
                    it.copy(
                        currentTrack = enrichedTrack,
                        hasVideoStream = true,
                        isVideoMode = false,
                        videoQualityLabel = resolved.videoQualityLabel ?: "HD",
                        audioCodecLabel = codecTag,
                        audioBitrateKbps = resolved.audioBitrateKbps,
                        audioSampleRateHz = resolved.audioSampleRateHz,
                        audioChannels = resolved.audioChannels,
                        audioContentLengthBytes = resolved.audioContentLengthBytes,
                        audioQualityOptions = resolved.audioQualityOptions,
                        isResolvingStream = false,
                        isResolvingVideo = false,
                        errorMessage = null
                    )
                }
                prepareSingleMediaUri(
                    uri = Uri.parse(targetUrl),
                    track = enrichedTrack,
                    headers = resolved.requestHeaders,
                    resumeMs = resumeMs
                )
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isResolvingStream = false,
                        isResolvingVideo = false,
                        isBuffering = false,
                        errorMessage = err.message ?: "Unable to resolve stream — tap Play to retry"
                    )
                }
            }
        }
    }

    private fun prefetchNextTrackInQueue() {
        val s = _state.value
        val nextIdx = s.queueIndex + 1
        val nextTrack = s.queue.getOrNull(nextIdx) ?: return
        if (getValidCached(resolvedCache, nextTrack.videoId) != null) return
        prefetchJob?.cancel()
        prefetchJob = scope.launch(Dispatchers.IO) {
            musicRepository.resolveStreams(nextTrack.videoId).onSuccess { resolved ->
                resolvedCache[nextTrack.videoId] = resolved
            }
        }
    }

    private fun isHlsUrl(uri: Uri): Boolean {
        val s = uri.toString().lowercase()
        return s.contains(".m3u8") ||
            s.contains("/hls_variant/") ||
            s.contains("/hls_playlist/") ||
            s.contains("manifest/hls")
    }

    private fun buildMediaItem(uri: Uri, track: MusicTrack): MediaItem {
        val builder = MediaItem.Builder()
            .setMediaId(track.videoId)
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.albumTitle)
                    .setArtworkUri(track.thumbnailUrl.takeIf { it.isNotBlank() }?.let(Uri::parse))
                    .build()
            )
        if (isHlsUrl(uri)) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        return builder.build()
    }

    private fun buildStreamMediaSourceFactory(
        uri: Uri,
        headers: Map<String, String>
    ): DefaultMediaSourceFactory {
        val ua = headers["User-Agent"] ?: DEFAULT_STREAM_USER_AGENT
        val isGoogleVideo = uri.host?.contains("googlevideo.com", ignoreCase = true) == true
        val cleanedHeaders = if (isGoogleVideo) {
            // Only forward clean native headers (TE: trailers), never browser Origin/Referer/Cookie
            buildMap {
                headers["TE"]?.let { put("TE", it) } ?: put("TE", "trailers")
            }
        } else {
            headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
        }
        val httpFactory = OkHttpDataSource.Factory(streamOkHttpClient)
            .setUserAgent(ua)
        if (cleanedHeaders.isNotEmpty()) {
            httpFactory.setDefaultRequestProperties(cleanedHeaders)
        }
        return DefaultMediaSourceFactory(DefaultDataSource.Factory(appContext, httpFactory))
    }

    private fun prepareSingleMediaUri(
        uri: Uri,
        track: MusicTrack,
        headers: Map<String, String>,
        resumeMs: Long
    ) {
        val player = exoPlayer
        val sourceFactory = buildStreamMediaSourceFactory(uri, headers)
        val mediaSource = sourceFactory.createMediaSource(buildMediaItem(uri, track))
        player.setMediaSource(mediaSource)
        player.prepare()
        if (resumeMs > 0L) {
            player.seekTo(resumeMs)
        }
        player.volume = _state.value.volumeLevel
        player.playWhenReady = true
    }

    private fun prepareMergedVideoAndAudio(
        videoUri: Uri,
        audioUri: Uri,
        track: MusicTrack,
        headers: Map<String, String>,
        resumeMs: Long
    ) {
        val player = exoPlayer
        val sourceFactory = buildStreamMediaSourceFactory(videoUri, headers)
        val videoSource = sourceFactory.createMediaSource(buildMediaItem(videoUri, track))
        val audioSource = sourceFactory.createMediaSource(buildMediaItem(audioUri, track))
        val merged = MergingMediaSource(true, videoSource, audioSource)
        player.setMediaSource(merged)
        player.prepare()
        if (resumeMs > 0L) {
            player.seekTo(resumeMs)
        }
        player.volume = _state.value.volumeLevel
        player.playWhenReady = true
    }

    private fun loadLyricsForTrack(track: MusicTrack) {
        lyricsJob?.cancel()
        _lyrics.value = LyricsState(videoId = track.videoId, isLoading = true)
        lyricsJob = scope.launch {
            val result = musicRepository.fetchLyrics(track)
            if (_state.value.currentTrack?.videoId == track.videoId) {
                _lyrics.value = result
            }
        }
    }

    private fun loadUpNextAndRelated(track: MusicTrack, playlistId: String?) {
        scope.launch {
            musicRepository.fetchUpNextAndRelated(track.videoId, playlistId)
                .onSuccess { res ->
                    _state.update { s ->
                        if (s.currentTrack?.videoId != track.videoId) return@update s
                        val mergedQueue = if (s.queue.size <= 1 && res.queue.isNotEmpty()) {
                            (listOf(track) + res.queue).distinctBy { it.videoId }
                        } else {
                            s.queue
                        }
                        val idx = mergedQueue.indexOfFirst { it.videoId == track.videoId }.coerceAtLeast(0)
                        s.copy(
                            queue = mergedQueue,
                            queueIndex = idx,
                            relatedVideos = res.relatedItems,
                            artistSummary = res.artistSummary,
                            playlistTitle = s.playlistTitle.ifBlank { res.playlistTitle }
                        )
                    }
                }
        }
    }

    fun togglePlayPause() {
        val player = exoPlayer
        if (player.isPlaying) {
            player.pause()
        } else {
            val track = _state.value.currentTrack
            if (track != null && (_state.value.errorMessage != null || player.playbackState == Player.STATE_IDLE)) {
                resolvedCache.remove(track.videoId)
                resolvedVideoCache.remove(track.videoId)
                currentTrackRecoveryAttempts = 0
                failedClientsForCurrentTrack.clear()
                triedAudioUrlsForCurrentTrack.clear()
                triedVideoUrlsForCurrentTrack.clear()
                _state.update { it.copy(errorMessage = null, isResolvingStream = true, isBuffering = true) }
                playResolvedTrack(track, preferVideo = _state.value.isVideoMode, resumeMs = _state.value.positionMs, forceRefresh = true)
                return
            }
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            player.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val dur = _state.value.durationMs.coerceAtLeast(1L)
        val clamped = positionMs.coerceIn(0L, dur)
        exoPlayer.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) {
        seekTo(_state.value.positionMs + deltaMs)
    }

    fun skipNext() {
        val s = _state.value
        val q = s.queue
        if (q.isEmpty()) return
        val nextIdx = if (s.shuffleEnabled && q.size > 1) {
            val candidates = q.indices.filter { it != s.queueIndex }
            candidates.random()
        } else if (s.queueIndex + 1 < q.size) {
            s.queueIndex + 1
        } else if (s.repeatMode == MusicRepeatMode.ALL) {
            0
        } else {
            return
        }
        playFromQueueIndex(nextIdx)
    }

    fun skipPrevious() {
        if (_state.value.positionMs > 3_500L) {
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

    fun setVideoMode(enableVideo: Boolean) {
        val s = _state.value
        val track = s.currentTrack ?: return
        if (s.isVideoMode == enableVideo) return
        val resume = exoPlayer.currentPosition.coerceAtLeast(0L)
        _state.update {
            it.copy(
                isVideoMode = enableVideo,
                isResolvingVideo = enableVideo,
                statusNotice = if (enableVideo) "Loading YouTube music video…" else "Switched to Hi-Res Audio"
            )
        }
        playResolvedTrack(track, preferVideo = enableVideo, resumeMs = resume)
    }

    fun toggleVideoMode() {
        setVideoMode(!_state.value.isVideoMode)
    }

    fun toggleDarkCinemaMode() {
        _state.update { it.copy(darkCinemaMode = !it.darkCinemaMode) }
    }

    fun toggleCurrentTrackLike() {
        val track = _state.value.currentTrack ?: return
        val liked = musicRepository.toggleLike(track)
        _state.update { it.copy(isCurrentLiked = liked) }
    }

    fun downloadCurrentTrack(preferredQuality: AudioQualityOption? = null) {
        val track = _state.value.currentTrack ?: return
        downloadTrack(track, preferredQuality)
    }

    fun downloadTrack(track: MusicTrack, preferredQuality: AudioQualityOption? = null) {
        scope.launch {
            val qualityDesc = preferredQuality?.label ?: "Hi-Res Audio"
            _state.update { it.copy(statusNotice = "Starting $qualityDesc download…") }
            musicRepository.downloadTrack(track, preferredQuality)
                .onSuccess { task ->
                    _state.update {
                        it.copy(statusNotice = "Downloading \"${track.title}\" (${task.qualityLabel})")
                    }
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
        applyEqualizerBands(updatedBands, preset)
    }

    fun setEqBandLevel(bandIndex: Int, levelDb: Float) {
        val updated = _state.value.eqBands.map { band ->
            if (band.index == bandIndex) {
                band.copy(levelDb = levelDb.coerceIn(band.minDb, band.maxDb))
            } else band
        }
        _state.update { it.copy(eqPreset = EqPreset.CUSTOM, eqBands = updated) }
        applyEqualizerBands(updated, EqPreset.CUSTOM)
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

        // IMPORTANT FOR AUDIO CLARITY: Keep Equalizer bypassed on FLAT preset so Android's
        // AudioEffect limiter does not compress dynamic range or degrade Hi-Res clarity.
        val isFlat = _state.value.eqPreset == EqPreset.FLAT && _state.value.eqBands.all { kotlin.math.abs(it.levelDb) < 0.1f }

        runCatching {
            val eq = Equalizer(0, sessionId).apply { enabled = !isFlat }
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
            applyEqualizerBands(realBands, _state.value.eqPreset)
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

    private fun applyEqualizerBands(bands: List<EqBandState>, preset: EqPreset) {
        val eq = equalizer ?: return
        runCatching {
            val active = preset != EqPreset.FLAT || bands.any { kotlin.math.abs(it.levelDb) >= 0.1f }
            eq.enabled = active
            if (active) {
                bands.forEach { b ->
                    val mb = (b.levelDb * 100f).roundToInt().toShort()
                    eq.setBandLevel(b.index.toShort(), mb)
                }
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
        prefetchJob?.cancel()
        lyricsJob?.cancel()
        sleepTimerJob?.cancel()
        tickerJob?.cancel()
        releaseAudioEffects()
        runCatching { _mediaSession?.release() }
        runCatching { _exoPlayer?.release() }
        _mediaSession = null
        _exoPlayer = null
    }

    companion object {
        private const val TAG = "MusicPlaybackController"
        private const val DEFAULT_STREAM_USER_AGENT =
            "com.google.visionos.youtube/1.04(RealityDevice17,1; U; CPU visionOS 26_6_0 like Mac OS X; US)"
    }
}
