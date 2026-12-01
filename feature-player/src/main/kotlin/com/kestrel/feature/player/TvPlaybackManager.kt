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
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.kestrel.core.designsystem.TvDisplayPerformanceController
import com.kestrel.domain.model.StreamSource
import okhttp3.OkHttpClient
import java.util.Locale

/**
 * Dedicated Android TV Hardware Playback & 45-60+ FPS Smoothness Manager.
 *
 * Crash-hardened for all Android TV OS versions (Android 7-15, including AIAOS / MediaTek /
 * Amlogic / Realtek 1.5-2 GB TV boxes):
 * - Does NOT call setWakeMode(WAKE_MODE_NETWORK) (avoids SecurityException when WAKE_LOCK
 *   permission is absent; screen stays awake via PlayerView keepScreenOn + FLAG_KEEP_SCREEN_ON).
 * - Only enables forceEnableMediaCodecAsynchronousQueueing() on Android 12+ (API 31+) so
 *   older Android 7-11 Smart TVs never hit vendor OMX MediaCodec crashes.
 * - Creates an immutable per-request OkHttpDataSource snapshot on every createDataSource()
 *   call so concurrent HLS/DASH chunk fetches never race on shared headers.
 */
@UnstableApi
class TvPlaybackManager(
    context: Context,
    private val serverManager: TvServerManager,
    private val defaultUserAgent: String,
    private val onRequestAutoFailover: (resumePositionMs: Long) -> Unit
) {
    private val appContext = context.applicationContext
    private val displayResolution = TvDisplayPerformanceController.tvDisplayResolution(appContext)
    private val lowRamTv = TvDisplayPerformanceController.isLowRamTv(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val dataSourceFactory = DynamicHeadersDataSourceFactory(
        okHttpClient = serverManager.streamingOkHttpClient,
        defaultUserAgent = defaultUserAgent
    )

    private val trackSelector: DefaultTrackSelector = DefaultTrackSelector(appContext).apply {
        setParameters(buildDefaultTrackParams(this))
    }

    val exoPlayer: ExoPlayer

    @Volatile
    private var activeSource: StreamSource? = null

    @Volatile
    private var hasReachedReady = false

    @Volatile
    private var bufferingStartedAtMs = 0L

    @Volatile
    private var targetVideoFps = 60f

    @Volatile
    private var smoothnessTier = 0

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
            val src = activeSource ?: return
            if (!hasReachedReady || elapsedMs < 400L || droppedFrames <= 0) return

            val droppedPerSec = droppedFrames * 1_000f / elapsedMs.coerceAtLeast(1L)
            val effectiveRatio = ((targetVideoFps - droppedPerSec) / targetVideoFps.coerceAtLeast(24f))
                .coerceIn(0f, 1f)
            val normalizedFps = effectiveRatio * 60f

            if (normalizedFps < MIN_SMOOTH_FPS || droppedPerSec >= SEVERE_DROPPED_FPS) {
                consecutiveLowFpsWindows += 1
                if (consecutiveLowFpsWindows >= 2) {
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
        val hardwareFirstSelector = MediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
            val codecs = MediaCodecSelector.DEFAULT.getDecoderInfos(
                mimeType,
                requiresSecure,
                requiresTunneling
            )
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

        val renderersFactory = DefaultRenderersFactory(appContext)
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector(hardwareFirstSelector)
            .setAllowedVideoJoiningTimeMs(5_000L)
            .apply {
                // Async MediaCodec queueing is only safe to force on Android 12+ (API 31+);
                // older Android TV firmware (Android 7-11) can crash natively when forced.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    forceEnableMediaCodecAsynchronousQueueing()
                }
            }

        val loadControl = if (lowRamTv) {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 10_000,
                    /* maxBufferMs = */ 24_000,
                    /* bufferForPlaybackMs = */ 1_500,
                    /* bufferForPlaybackAfterRebufferMs = */ 3_000
                )
                .setBackBuffer(/* backBufferDurationMs = */ 4_000, /* retainBackBufferFromKeyframe = */ false)
                .setTargetBufferBytes(18 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build()
        } else {
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 14_000,
                    /* maxBufferMs = */ 36_000,
                    /* bufferForPlaybackMs = */ 1_500,
                    /* bufferForPlaybackAfterRebufferMs = */ 3_500
                )
                .setBackBuffer(/* backBufferDurationMs = */ 6_000, /* retainBackBufferFromKeyframe = */ false)
                .setTargetBufferBytes(32 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build()
        }

        val audioAttrs = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build()

        exoPlayer = ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
            .setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS)
            .build()

        exoPlayer.addAnalyticsListener(analyticsListener)
    }

    /**
     * Loads or switches to [source] on the SAME hardware ExoPlayer instance without
     * tearing down MediaCodec decoders.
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
        targetVideoFps = 60f
        consecutiveLowFpsWindows = 0
        resetSmoothnessGuard()

        val rawHeaders = buildMap {
            putAll(source.headers)
            source.referer?.takeIf { it.isNotBlank() }?.let { ref ->
                if (keys.none { it.equals("referer", ignoreCase = true) }) {
                    put("Referer", ref)
                }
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

        if (exoPlayer.playbackState != Player.STATE_IDLE) {
            exoPlayer.stop()
        }
        exoPlayer.clearMediaItems()
        exoPlayer.setMediaItem(mediaItemBuilder.build())
        if (resumePositionMs > 0L) {
            exoPlayer.seekTo(resumePositionMs)
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    fun onPlaybackStateChanged(playbackState: Int) {
        if (released) return
        val src = activeSource ?: return
        when (playbackState) {
            Player.STATE_BUFFERING -> {
                if (bufferingStartedAtMs == 0L) {
                    bufferingStartedAtMs = SystemClock.elapsedRealtime()
                }
                if (hasReachedReady) {
                    handleServerAction(serverManager.recordMidPlaybackRebuffer(src))
                }
            }
            Player.STATE_READY -> {
                hasReachedReady = true
                bufferingStartedAtMs = 0L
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

        val elapsed = SystemClock.elapsedRealtime() - bufStart
        val limitMs = if (hasReachedReady) MID_PLAY_STALL_TIMEOUT_MS else INITIAL_CONNECT_TIMEOUT_MS
        if (elapsed >= limitMs) {
            bufferingStartedAtMs = SystemClock.elapsedRealtime()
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
                .setExceedRendererCapabilitiesIfNecessary(false)
        )
    }

    fun resetSmoothnessGuard() {
        if (released) return
        smoothnessTier = 0
        trackSelector.setParameters(buildDefaultTrackParams())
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
                        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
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
        selector: DefaultTrackSelector = trackSelector
    ): DefaultTrackSelector.Parameters.Builder {
        val (maxW, maxH) = displayResolution
        return selector.buildUponParameters()
            .clearVideoSizeConstraints()
            .setMaxVideoSize(maxW, maxH)
            .setMaxVideoBitrate(Int.MAX_VALUE)
            .setExceedVideoConstraintsIfNecessary(true)
            .setExceedRendererCapabilitiesIfNecessary(false)
            .setAllowVideoMixedMimeTypeAdaptiveness(true)
            .setAllowVideoNonSeamlessAdaptiveness(true)
            .setTunnelingEnabled(false)
    }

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
            return OkHttpDataSource.Factory(okHttpClient)
                .setUserAgent(snapshot.userAgent)
                .setDefaultRequestProperties(snapshot.headers)
                .createDataSource()
        }
    }

    companion object {
        private const val TAG = "KestrelTvPlayback"
        private const val MIN_SMOOTH_FPS = 45f
        private const val SEVERE_DROPPED_FPS = 10f
        private const val INITIAL_CONNECT_TIMEOUT_MS = 10_000L
        private const val MID_PLAY_STALL_TIMEOUT_MS = 9_000L
        private const val FAILOVER_COOLDOWN_MS = 4_000L
    }
}
