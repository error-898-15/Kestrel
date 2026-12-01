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
 * - Applies user-configured TV Playback settings (decoder priority, tunnelled playback,
 *   auto frame rate, Dolby Vision/HDR preference, audio/subtitle languages, skip silence,
 *   custom/low-memory buffers, and live diagnostics telemetry).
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
        val codecSelector = buildCodecSelector(initialCustomize.tvDecoderPriority)

        val renderersFactory = DefaultRenderersFactory(appContext)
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

        exoPlayer = ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
            .setVideoChangeFrameRateStrategy(frameRateStrategy)
            .build()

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
                val targetBytes = if (useLowMem) 16 * 1024 * 1024 else 40 * 1024 * 1024
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(minMs, maxMs, playMs, rebufferMs)
                    .setBackBuffer(if (useLowMem) 3_000 else 6_000, false)
                    .setTargetBufferBytes(targetBytes)
                    .setPrioritizeTimeOverSizeThresholds(false)
                    .build()
            }
            useLowMem -> {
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
            }
            else -> {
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
        selector: DefaultTrackSelector = trackSelector,
        customize: AppCustomizeSettings = activeCustomize
    ): DefaultTrackSelector.Parameters.Builder {
        val (maxW, maxH) = displayResolution
        val builder = selector.buildUponParameters()
            .clearVideoSizeConstraints()
            .setMaxVideoSize(maxW, maxH)
            .setMaxVideoBitrate(Int.MAX_VALUE)
            .setExceedVideoConstraintsIfNecessary(true)
            .setExceedRendererCapabilitiesIfNecessary(false)
            .setAllowVideoMixedMimeTypeAdaptiveness(true)
            .setAllowVideoNonSeamlessAdaptiveness(true)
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
            // Media3 has no "forced subtitle" ROLE flag; forced tracks are a SELECTION flag.
            // Allow forced tracks when enabled, otherwise ignore them.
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
