// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import com.kestrel.core.designsystem.TvDisplayPerformanceController
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.TvAutoFrameRateMode
import com.kestrel.domain.model.TvDecoderPriority
import com.kestrel.domain.model.TvDolbyVisionMode
import okhttp3.OkHttpClient
import java.util.Locale

data class TvPlaybackStatsSnapshot(
    val resolution: String,
    val fps: Float,
    val videoCodec: String,
    val audioCodec: String,
    val bitrateKbps: Int,
    val bufferedSec: Float,
    val droppedFrames: Int,
    val usedRamMb: Int,
    val decoderMode: String
)

/**
 * Dedicated Android TV Hardware Video + FFmpeg Audio Playback Manager.
 *
 * - Uses EXTENSION_RENDERER_MODE_PREFER so Jellyfin's FFmpeg audio renderer decodes AC-3,
 *   E-AC-3, DTS, TrueHD, Opus, Vorbis, FLAC, MP2, AAC and multichannel tracks into clean PCM
 *   (fixing silent playback on Android TV devices), while video continues using 100% hardware
 *   MediaCodec decoders for smooth 45-60 FPS rendering.
 * - Never forces vendor OMX hardware codecs for audio tracks (only applies HARDWARE_FIRST to
 *   video MIME types).
 * - Protects user-initiated seeks (fast-forward/rewind) and audio/subtitle language switches
 *   with a transition grace window so seeking or changing language NEVER quarantines or drops
 *   the active server.
 * - Uses atomic setMediaItem(item, startPositionMs), SeekParameters.CLOSEST_SYNC, CBR seeking,
 *   automatic Origin header derivation, and resilient 4-retry segment loading.
 */
@UnstableApi
class TvPlaybackManager(
    context: Context,
    private val serverManager: TvServerManager,
    private val defaultUserAgent: String,
    private val onRequestAutoFailover: (resumePositionMs: Long) -> Unit,
    initialCustomize: AppCustomizeSettings = AppCustomizeSettings()
) {
    private val appContext = context.applicationContext
    private val displayResolution = TvDisplayPerformanceController.tvDisplayResolution(appContext)
    private val lowRamTv = TvDisplayPerformanceController.isLowRamTv(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var activeCustomize: AppCustomizeSettings = initialCustomize

    private val dataSourceFactory = DynamicHeadersDataSourceFactory(
        appContext = appContext,
        okHttpClient = serverManager.streamingOkHttpClient,
        defaultUserAgent = defaultUserAgent
    )

    private val trackSelector: DefaultTrackSelector = DefaultTrackSelector(appContext).apply {
        setParameters(buildDefaultTrackParams(this, initialCustomize))
    }

    val exoPlayer: ExoPlayer

    @Volatile
    private var activeSource: StreamSource? = null

    @Volatile
    private var hasReachedReady = false

    @Volatile
    private var bufferingStartedAtMs = 0L

    @Volatile
    private var userTransitionGraceUntilMs = 0L

    @Volatile
    private var targetVideoFps = 60f

    @Volatile
    private var smoothnessTier = 0

    @Volatile
    private var totalDroppedFrames = 0

    private var consecutiveLowFpsWindows = 0
    private var lastFailoverTriggerMs = 0L
    private var released = false

    private val analyticsListener = object : AnalyticsListener {
        override fun onVideoInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?
        ) {
            if (format.frameRate > 15f && format.frameRate <= 120f) {
                targetVideoFps = format.frameRate
            }
        }

        override fun onRenderedFirstFrame(
            eventTime: AnalyticsListener.EventTime,
            output: Any,
            renderTimeMs: Long
        ) {
            val src = activeSource ?: return
            hasReachedReady = true
            bufferingStartedAtMs = 0L
            consecutiveLowFpsWindows = 0
            serverManager.recordFirstFrameRendered(src)
        }

        override fun onDroppedVideoFrames(
            eventTime: AnalyticsListener.EventTime,
            droppedFrames: Int,
            elapsedMs: Long
        ) {
            totalDroppedFrames += droppedFrames.coerceAtLeast(0)
            val src = activeSource ?: return
            if (!hasReachedReady || elapsedMs < 400L || droppedFrames <= 0) return
            if (SystemClock.elapsedRealtime() < userTransitionGraceUntilMs) return

            val droppedPerSec = droppedFrames * 1_000f / elapsedMs.coerceAtLeast(1L)
            val effectiveRatio = ((targetVideoFps - droppedPerSec) / targetVideoFps.coerceAtLeast(24f))
                .coerceIn(0f, 1f)
            val normalizedFps = effectiveRatio * 60f

            if (normalizedFps < MIN_SMOOTH_FPS || droppedPerSec >= SEVERE_DROPPED_FPS) {
                consecutiveLowFpsWindows += 1
                if (consecutiveLowFpsWindows >= 3) {
                    consecutiveLowFpsWindows = 0
                    Log.w(
                        TAG,
                        "TV smoothness guard triggered: dropped=$droppedFrames/${elapsedMs}ms " +
                            "(normFps=${normalizedFps.toInt()}) on ${src.extractorName}"
                    )
                    handleServerAction(serverManager.recordLowFpsSustained(src, normalizedFps))
                }
            } else {
                consecutiveLowFpsWindows = 0
            }
        }
    }

    init {
        val codecSelector = buildCodecSelector(initialCustomize.tvDecoderPriority)

        val renderersFactory = DefaultRenderersFactory(appContext)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector(codecSelector)
            .setAllowedVideoJoiningTimeMs(5_000L)
            .apply {
                // Async MediaCodec queueing is only safe to force on Android 12+ (API 31+);
                // older Android TV firmware (Android 7-11) can crash natively when forced.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    forceEnableMediaCodecAsynchronousQueueing()
                }
            }

        val loadControl = buildLoadControl(initialCustomize)

        val audioAttrs = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build()

        val frameRateStrategy = when (initialCustomize.tvAutoFrameRateMode) {
            TvAutoFrameRateMode.OFF -> C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
            TvAutoFrameRateMode.SEAMLESS_ONLY,
            TvAutoFrameRateMode.ALWAYS -> C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
        }

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(4))

        exoPlayer = ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
            .setVideoChangeFrameRateStrategy(frameRateStrategy)
            .build()

        exoPlayer.volume = 1f
        exoPlayer.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        exoPlayer.skipSilenceEnabled = initialCustomize.tvSkipSilence
        exoPlayer.addAnalyticsListener(analyticsListener)
    }

    private fun buildCodecSelector(priority: TvDecoderPriority): MediaCodecSelector {
        return when (priority) {
            TvDecoderPriority.DEVICE_DEFAULT -> MediaCodecSelector.DEFAULT
            TvDecoderPriority.HARDWARE_FIRST -> MediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
                val codecs = MediaCodecSelector.DEFAULT.getDecoderInfos(
                    mimeType,
                    requiresSecure,
                    requiresTunneling
                )
                // Never prioritize buggy vendor hardware audio decoders over standard Android/FFmpeg audio.
                if (!MimeTypes.isVideo(mimeType)) {
                    return@MediaCodecSelector codecs
                }
                runCatching {
                    codecs.sortedWith(
                        compareBy<MediaCodecInfo>(
                            { it.softwareOnly },
                            { !it.hardwareAccelerated },
                            {
                                val lower = it.name.lowercase(Locale.US)
                                lower.startsWith("omx.google.") || lower.startsWith("c2.android.")
                            }
                        )
                    )
                }.getOrDefault(codecs)
            }
            TvDecoderPriority.SOFTWARE_FALLBACK -> MediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
                val codecs = MediaCodecSelector.DEFAULT.getDecoderInfos(
                    mimeType,
                    requiresSecure,
                    requiresTunneling
                )
                runCatching {
                    codecs.sortedWith(
                        compareBy<MediaCodecInfo>(
                            { !it.softwareOnly },
                            { it.hardwareAccelerated }
                        )
                    )
                }.getOrDefault(codecs)
            }
        }
    }

    private fun buildLoadControl(customize: AppCustomizeSettings): DefaultLoadControl {
        val useLowMem = lowRamTv || customize.tvLowMemoryBufferMode
        return when {
            customize.tvCustomPlaybackBuffers -> {
                val playMs = customize.tvBufferForPlaybackMs.coerceIn(500, 15_000)
                val rebufferMs = (playMs * 2).coerceIn(1_000, 20_000)
                val minMs = customize.tvMinBufferMs.coerceAtLeast(rebufferMs).coerceIn(2_000, 90_000)
                val maxMs = customize.tvMaxBufferMs.coerceAtLeast(minMs).coerceIn(minMs, 180_000)
                val targetBytes = if (useLowMem) 20 * 1024 * 1024 else 48 * 1024 * 1024
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(minMs, maxMs, playMs, rebufferMs)
                    .setBackBuffer(if (useLowMem) 5_000 else 10_000, true)
                    .setTargetBufferBytes(targetBytes)
                    .setPrioritizeTimeOverSizeThresholds(false)
                    .build()
            }
            useLowMem -> {
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 12_000,
                        /* maxBufferMs = */ 28_000,
                        /* bufferForPlaybackMs = */ 1_000,
                        /* bufferForPlaybackAfterRebufferMs = */ 2_000
                    )
                    .setBackBuffer(/* backBufferDurationMs = */ 6_000, /* retainBackBufferFromKeyframe = */ true)
                    .setTargetBufferBytes(22 * 1024 * 1024)
                    .setPrioritizeTimeOverSizeThresholds(false)
                    .build()
            }
            else -> {
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 15_000,
                        /* maxBufferMs = */ 45_000,
                        /* bufferForPlaybackMs = */ 1_000,
                        /* bufferForPlaybackAfterRebufferMs = */ 2_000
                    )
                    .setBackBuffer(/* backBufferDurationMs = */ 10_000, /* retainBackBufferFromKeyframe = */ true)
                    .setTargetBufferBytes(40 * 1024 * 1024)
                    .setPrioritizeTimeOverSizeThresholds(false)
                    .build()
            }
        }
    }

    /**
     * Dynamically applies live-updatable TV Playback settings without recreating ExoPlayer.
     */
    fun applyRuntimeTvSettings(customize: AppCustomizeSettings) {
        if (released) return
        activeCustomize = customize
        runCatching {
            exoPlayer.skipSilenceEnabled = customize.tvSkipSilence
            exoPlayer.volume = 1f
            exoPlayer.videoChangeFrameRateStrategy = when (customize.tvAutoFrameRateMode) {
                TvAutoFrameRateMode.OFF -> C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
                TvAutoFrameRateMode.SEAMLESS_ONLY,
                TvAutoFrameRateMode.ALWAYS -> C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
            }
            val builder = buildDefaultTrackParams(trackSelector, customize)
            if (smoothnessTier > 0) {
                val (maxW, maxH, maxBitrate) = when (smoothnessTier) {
                    1 -> Triple(1280, 720, 4_000_000)
                    else -> Triple(854, 480, 2_000_000)
                }
                builder.setMaxVideoSize(maxW, maxH).setMaxVideoBitrate(maxBitrate)
            }
            trackSelector.setParameters(builder)
        }
    }

    /**
     * Ensures at least one audio track is actively selected when the media has audio tracks.
     * Prevents silent video when a stream's default audio track is skipped due to language or
     * channel-count constraints.
     */
    fun ensureAudioTrackSelected(tracks: Tracks) {
        if (released) return
        val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (audioGroups.isEmpty()) return
        if (audioGroups.any { it.isSelected }) return

        val preferred = audioGroups.firstOrNull { g ->
            (0 until g.length).any { idx -> g.isTrackSupported(idx) }
        } ?: audioGroups.first()

        val trackIdx = (0 until preferred.length).firstOrNull { preferred.isTrackSupported(it) } ?: 0
        runCatching {
            exoPlayer.volume = 1f
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .setOverrideForType(TrackSelectionOverride(preferred.mediaTrackGroup, trackIdx))
                .build()
        }
    }

    /**
     * Called right before a user-initiated seek (fast-forward / rewind / seekbar scrub) so
     * normal seek buffering NEVER triggers server quarantine or auto-failover.
     */
    fun notifyUserSeek(targetPositionMs: Long) {
        if (released) return
        val clamped = targetPositionMs.coerceAtLeast(0L)
        userTransitionGraceUntilMs = SystemClock.elapsedRealtime() + USER_TRANSITION_GRACE_MS
        bufferingStartedAtMs = SystemClock.elapsedRealtime()
        exoPlayer.seekTo(clamped)
    }

    /**
     * Called right before an audio or subtitle language switch so track switching / re-buffering
     * NEVER triggers server quarantine or auto-failover.
     */
    fun notifyTrackOrLanguageChange() {
        if (released) return
        userTransitionGraceUntilMs = SystemClock.elapsedRealtime() + USER_TRANSITION_GRACE_MS
        bufferingStartedAtMs = SystemClock.elapsedRealtime()
        exoPlayer.volume = 1f
    }

    fun getPlaybackStatsSnapshot(): TvPlaybackStatsSnapshot {
        val vf = exoPlayer.videoFormat
        val af = exoPlayer.audioFormat
        val resolution = if (vf != null && vf.width > 0 && vf.height > 0) {
            "${vf.width}x${vf.height}"
        } else {
            "—"
        }
        val fps = vf?.frameRate?.takeIf { it > 0f } ?: targetVideoFps
        val videoCodec = vf?.sampleMimeType?.substringAfter("/")?.uppercase(Locale.US) ?: "—"
        val audioCodec = af?.sampleMimeType?.substringAfter("/")?.uppercase(Locale.US) ?: "—"
        val bitrateKbps = ((vf?.bitrate?.takeIf { it > 0 } ?: 0) + (af?.bitrate?.takeIf { it > 0 } ?: 0)) / 1000
        val bufferedSec = ((exoPlayer.bufferedPosition - exoPlayer.currentPosition).coerceAtLeast(0L)) / 1000f
        val rt = Runtime.getRuntime()
        val usedRamMb = ((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)).toInt()
        return TvPlaybackStatsSnapshot(
            resolution = resolution,
            fps = fps,
            videoCodec = videoCodec,
            audioCodec = audioCodec,
            bitrateKbps = bitrateKbps,
            bufferedSec = bufferedSec,
            droppedFrames = totalDroppedFrames,
            usedRamMb = usedRamMb,
            decoderMode = activeCustomize.tvDecoderPriority.displayName
        )
    }

    /**
     * Loads or switches to [source] on the SAME ExoPlayer instance without tearing down
     * MediaCodec video decoders, using atomic setMediaItem(item, startPositionMs) so resume
     * and server switches never double-buffer from 0ms.
     */
    fun loadSource(
        source: StreamSource,
        subtitleConfigs: List<MediaItem.SubtitleConfiguration>,
        mimeType: String?,
        resumePositionMs: Long
    ) {
        if (released) return
        activeSource = source
        hasReachedReady = false
        bufferingStartedAtMs = SystemClock.elapsedRealtime()
        userTransitionGraceUntilMs = SystemClock.elapsedRealtime() + 6_000L
        targetVideoFps = 60f
        totalDroppedFrames = 0
        consecutiveLowFpsWindows = 0
        resetSmoothnessGuard()

        val rawHeaders = buildMap {
            putAll(source.headers)
            source.referer?.takeIf { it.isNotBlank() }?.let { ref ->
                if (keys.none { it.equals("referer", ignoreCase = true) }) {
                    put("Referer", ref)
                }
            }
            // Many video CDNs (HydraX, SRuby, VidSrc, NeoCDN) validate Origin alongside Referer
            val effectiveReferer = entries.firstOrNull { it.key.equals("referer", ignoreCase = true) }?.value
            if (!effectiveReferer.isNullOrBlank() && keys.none { it.equals("origin", ignoreCase = true) }) {
                deriveOriginHeader(effectiveReferer)?.let { origin ->
                    put("Origin", origin)
                }
            }
            if (keys.none { it.equals("accept", ignoreCase = true) }) {
                put("Accept", "*/*")
            }
        }
        val userAgent = rawHeaders.entries
            .firstOrNull { it.key.equals("user-agent", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
            ?: defaultUserAgent
        val requestHeaders = rawHeaders.filterKeys { !it.equals("user-agent", ignoreCase = true) }

        dataSourceFactory.updateRequestConfig(userAgent, requestHeaders)
        serverManager.recordPlaybackStart(source)

        val mediaItemBuilder = MediaItem.Builder()
            .setUri(Uri.parse(source.url))
            .setSubtitleConfigurations(subtitleConfigs)
        if (mimeType != null) {
            mediaItemBuilder.setMimeType(mimeType)
        }

        val startPosition = resumePositionMs.coerceAtLeast(0L)
        exoPlayer.volume = 1f
        if (startPosition > 0L) {
            exoPlayer.setMediaItem(mediaItemBuilder.build(), startPosition)
        } else {
            exoPlayer.setMediaItem(mediaItemBuilder.build())
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    fun onPlaybackStateChanged(playbackState: Int) {
        if (released) return
        val src = activeSource ?: return
        val now = SystemClock.elapsedRealtime()
        when (playbackState) {
            Player.STATE_BUFFERING -> {
                if (bufferingStartedAtMs == 0L) {
                    bufferingStartedAtMs = now
                }
                // Only count as a server rebuffer stall if we were already playing smoothly AND
                // this buffering was NOT triggered by a user seek or audio/subtitle language switch.
                if (hasReachedReady && now >= userTransitionGraceUntilMs) {
                    handleServerAction(serverManager.recordMidPlaybackRebuffer(src))
                }
            }
            Player.STATE_READY -> {
                hasReachedReady = true
                bufferingStartedAtMs = 0L
                exoPlayer.volume = 1f
            }
            Player.STATE_IDLE, Player.STATE_ENDED -> {
                bufferingStartedAtMs = 0L
            }
        }
    }

    fun checkStallWatchdog() {
        if (released) return
        val src = activeSource ?: return
        val bufStart = bufferingStartedAtMs
        if (bufStart <= 0L) return
        if (!exoPlayer.playWhenReady) return

        val now = SystemClock.elapsedRealtime()
        val elapsed = now - bufStart
        val limitMs = when {
            now < userTransitionGraceUntilMs -> USER_TRANSITION_TIMEOUT_MS
            hasReachedReady -> MID_PLAY_STALL_TIMEOUT_MS
            else -> INITIAL_CONNECT_TIMEOUT_MS
        }
        if (elapsed >= limitMs) {
            bufferingStartedAtMs = now
            Log.w(TAG, "TV stall watchdog fired after ${elapsed}ms on ${src.extractorName}")
            handleServerAction(serverManager.recordStallTimeout(src, hasReachedReady))
        }
    }

    fun engageSmoothnessGuard() {
        if (released) return
        val nextTier = (smoothnessTier + 1).coerceAtMost(2)
        if (nextTier == smoothnessTier) return
        smoothnessTier = nextTier
        val (maxW, maxH, maxBitrate) = when (nextTier) {
            1 -> Triple(1280, 720, 4_000_000)
            else -> Triple(854, 480, 2_000_000)
        }
        trackSelector.setParameters(
            trackSelector.buildUponParameters()
                .setMaxVideoSize(maxW, maxH)
                .setMaxVideoBitrate(maxBitrate)
                .setExceedVideoConstraintsIfNecessary(true)
                .setExceedAudioConstraintsIfNecessary(true)
                .setExceedRendererCapabilitiesIfNecessary(true)
        )
    }

    fun resetSmoothnessGuard() {
        if (released) return
        smoothnessTier = 0
        trackSelector.setParameters(buildDefaultTrackParams(trackSelector, activeCustomize))
    }

    private fun handleServerAction(action: TvServerAction) {
        when (action) {
            TvServerAction.KEEP_PLAYING -> Unit
            TvServerAction.ENGAGE_SMOOTHNESS_GUARD -> engageSmoothnessGuard()
            TvServerAction.SWITCH_SERVER -> {
                val now = SystemClock.elapsedRealtime()
                if (now - lastFailoverTriggerMs < FAILOVER_COOLDOWN_MS) return
                lastFailoverTriggerMs = now
                val trigger = {
                    if (!released) {
                        val resumePos = if (hasReachedReady) {
                            exoPlayer.currentPosition.coerceAtLeast(0L)
                        } else {
                            0L
                        }
                        onRequestAutoFailover(resumePos)
                    }
                }
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    trigger()
                } else {
                    mainHandler.post(trigger)
                }
            }
        }
    }

    private fun buildDefaultTrackParams(
        selector: DefaultTrackSelector = trackSelector,
        customize: AppCustomizeSettings = activeCustomize
    ): DefaultTrackSelector.Parameters.Builder {
        val (maxW, maxH) = displayResolution
        val builder = selector.buildUponParameters()
            .clearVideoSizeConstraints()
            .setMaxVideoSize(maxW, maxH)
            .setMaxVideoBitrate(Int.MAX_VALUE)
            .setExceedVideoConstraintsIfNecessary(true)
            .setExceedAudioConstraintsIfNecessary(true)
            .setExceedRendererCapabilitiesIfNecessary(true)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setAllowVideoMixedMimeTypeAdaptiveness(true)
            .setAllowVideoNonSeamlessAdaptiveness(true)
            .setAllowAudioMixedMimeTypeAdaptiveness(true)
            .setAllowAudioMixedSampleRateAdaptiveness(true)
            .setAllowAudioMixedChannelCountAdaptiveness(true)
            .setTunnelingEnabled(customize.tvTunnelledPlayback)

        // Preferred audio languages
        val audioLangs = buildList {
            val primary = customize.tvPreferredAudioLang.trim().lowercase(Locale.US)
            val secondary = customize.tvSecondaryAudioLang.trim().lowercase(Locale.US)
            if (primary.isNotBlank() && primary != "system" && primary != "original" && primary != "off") {
                add(primary)
            }
            if (secondary.isNotBlank() && secondary != "system" && secondary != "original" && secondary != "off" && secondary != primary) {
                add(secondary)
            }
        }
        if (audioLangs.isNotEmpty()) {
            builder.setPreferredAudioLanguages(*audioLangs.toTypedArray())
        } else {
            builder.setPreferredAudioLanguages()
        }

        // Preferred subtitle languages & forced subtitle preference
        val subPrimary = customize.tvPreferredSubtitleLang.trim().lowercase(Locale.US)
        val subSecondary = customize.tvSecondarySubtitleLang.trim().lowercase(Locale.US)
        if (subPrimary == "off" || subPrimary.isBlank()) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !customize.tvUseForcedSubtitles)
            builder.setPreferredTextRoleFlags(0)
            builder.setIgnoredTextSelectionFlags(
                if (customize.tvUseForcedSubtitles) 0 else C.SELECTION_FLAG_FORCED
            )
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            val subLangs = buildList {
                if (subPrimary != "system") add(subPrimary)
                if (subSecondary.isNotBlank() && subSecondary != "off" && subSecondary != "system" && subSecondary != subPrimary) {
                    add(subSecondary)
                }
            }
            if (subLangs.isNotEmpty()) {
                builder.setPreferredTextLanguages(*subLangs.toTypedArray())
            }
            builder.setPreferredTextRoleFlags(0)
            builder.setIgnoredTextSelectionFlags(
                if (customize.tvUseForcedSubtitles) 0 else C.SELECTION_FLAG_FORCED
            )
        }

        // Dolby Vision / HDR preference
        when (customize.tvDolbyVisionMode) {
            TvDolbyVisionMode.AUTO -> builder.setPreferredVideoMimeTypes()
            TvDolbyVisionMode.SDR_FALLBACK -> builder.setPreferredVideoMimeTypes(
                MimeTypes.VIDEO_H264,
                MimeTypes.VIDEO_VP9,
                MimeTypes.VIDEO_H265
            )
            TvDolbyVisionMode.FORCE_HDR -> builder.setPreferredVideoMimeTypes(
                MimeTypes.VIDEO_DOLBY_VISION,
                MimeTypes.VIDEO_H265,
                MimeTypes.VIDEO_AV1
            )
        }

        return builder
    }

    private fun deriveOriginHeader(referer: String): String? = runCatching {
        val uri = Uri.parse(referer)
        val scheme = uri.scheme?.takeIf { it.isNotBlank() } ?: return@runCatching null
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return@runCatching null
        val port = uri.port
        if (port > 0 && port != 80 && port != 443) "$scheme://$host:$port" else "$scheme://$host"
    }.getOrNull()

    fun release() {
        if (released) return
        released = true
        runCatching { exoPlayer.removeAnalyticsListener(analyticsListener) }
        runCatching { exoPlayer.stop() }
        runCatching { exoPlayer.release() }
    }

    /**
     * Thread-safe DataSource.Factory that snapshots per-server User-Agent & HTTP headers into
     * an isolated [OkHttpDataSource.Factory] per data source creation so concurrent HLS/DASH
     * segment threads never race on mutable RequestProperties.
     */
    private class DynamicHeadersDataSourceFactory(
        private val appContext: Context,
        private val okHttpClient: OkHttpClient,
        defaultUserAgent: String
    ) : DataSource.Factory {
        private data class RequestConfig(
            val userAgent: String,
            val headers: Map<String, String>
        )

        @Volatile
        private var config: RequestConfig = RequestConfig(defaultUserAgent, emptyMap())

        fun updateRequestConfig(userAgent: String, headers: Map<String, String>) {
            config = RequestConfig(userAgent, headers.toMap())
        }

        override fun createDataSource(): DataSource {
            val snapshot = config
            val httpFactory = OkHttpDataSource.Factory(okHttpClient)
                .setUserAgent(snapshot.userAgent)
                .setDefaultRequestProperties(snapshot.headers)
            return DefaultDataSource.Factory(appContext, httpFactory).createDataSource()
        }
    }

    companion object {
        private const val TAG = "KestrelTvPlayback"
        private const val MIN_SMOOTH_FPS = 42f
        private const val SEVERE_DROPPED_FPS = 12f
        private const val INITIAL_CONNECT_TIMEOUT_MS = 18_000L
        private const val MID_PLAY_STALL_TIMEOUT_MS = 20_000L
        private const val USER_TRANSITION_GRACE_MS = 14_000L
        private const val USER_TRANSITION_TIMEOUT_MS = 24_000L
        private const val FAILOVER_COOLDOWN_MS = 6_000L
    }
}
