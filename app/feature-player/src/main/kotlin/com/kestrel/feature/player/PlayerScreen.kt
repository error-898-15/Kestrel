// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.util.Log
import android.util.Rational
import android.view.LayoutInflater
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.kestrel.pluginhost.scraper.DisguisedHlsMediaInterceptor
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.kestrel.core.designsystem.EmptyStateView
import com.kestrel.core.designsystem.KestrelOutlinedButton
import com.kestrel.core.designsystem.KestrelPrimaryButton
import com.kestrel.core.designsystem.KestrelImageLoading
import com.kestrel.core.designsystem.AuthenticServerMetadataParser
import com.kestrel.core.designsystem.KestrelCinematicLoader
import com.kestrel.core.designsystem.KestrelCinematicLoadingOverlay
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.TvDisplayPerformanceController
import com.kestrel.core.designsystem.glassPanel
import com.kestrel.core.designsystem.iosLiquidGlass
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.TvPlayerUiStyle
import androidx.compose.material.icons.outlined.Group
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.PlayerIconSlot
import com.kestrel.domain.model.DefaultPlaybackQuality
import com.kestrel.domain.model.PreferredAudioLanguage
import com.kestrel.domain.model.StreamAutoSelector
import com.kestrel.domain.model.PlayerOrientationMode
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.playback.PlaybackSession
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.TimeUnit

private enum class PlayerSheetMode(val tabTitle: String) {
    NONE(""),
    SOURCES("Sources"),
    QUALITY("Quality"),
    AUDIO("Audio"),
    SUBTITLES("Subtitles"),
    SPEED("Speed"),
    MORE("More")
}

private enum class EdgeDragHud {
    NONE,
    BRIGHTNESS,
    VOLUME
}

private val DrawerTabs = listOf(
    PlayerSheetMode.SOURCES,
    PlayerSheetMode.QUALITY,
    PlayerSheetMode.AUDIO,
    PlayerSheetMode.SUBTITLES,
    PlayerSheetMode.SPEED,
    PlayerSheetMode.MORE
)

private val DrawerPanelBg: Color @Composable get() = KestrelTheme.colors.surfaceLow.copy(alpha = 0.95f)
private val DrawerPillTrackBg: Color @Composable get() = KestrelTheme.colors.surface
private val DrawerPillSelectedBg: Color @Composable get() = KestrelTheme.colors.accentDim
private val DrawerCardIdleBg: Color @Composable get() = KestrelTheme.colors.surface
private val DrawerCardActiveBg: Color @Composable get() = KestrelTheme.colors.accent.copy(alpha = 0.22f)
private val DrawerAmber: Color @Composable get() = KestrelTheme.colors.accent
private val DrawerInkPrimary: Color @Composable get() = KestrelTheme.colors.textPrimary
private val DrawerInkSecondary: Color @Composable get() = KestrelTheme.colors.textSecondary

private const val DEFAULT_PLAYER_UA =
    "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val appCustomize by viewModel.appCustomize.collectAsStateWithLifecycle()
    val playerCust by viewModel.playerCustomization.collectAsStateWithLifecycle()
    val watchParty by viewModel.watchPartyState.collectAsStateWithLifecycle()
    var showWatchPartyDrawer by remember { mutableStateOf(false) }
    val isTvLayout = rememberIsTvLayout(appCustomize.appDeviceMode)
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val plugState = KestrelTheme.plugState
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val configuration = LocalConfiguration.current
    val session = state.session

    // Fullscreen immersive bars + orientation lock according to Player settings.
    DisposableEffect(activity, state.orientationMode) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())

        if (activity != null) {
            activity.requestedOrientation = when (state.orientationMode) {
                PlayerOrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                PlayerOrientationMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }

        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            if (activity != null) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                val lp = activity.window?.attributes
                if (lp != null && lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    activity.window.attributes = lp
                }
            }
        }
    }

    if (session == null) {
        EmptyStateView(
            icon = Icons.Outlined.PlayArrow,
            title = "No active playback session",
            description = "Pick a title and stream source from Details to start playback.",
            actionLabel = "Go Back",
            onAction = onBack,
            modifier = modifier
        )
        return
    }

    val isLandscapeLayout = state.orientationMode == PlayerOrientationMode.LANDSCAPE ||
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var sheetMode by remember { mutableStateOf(PlayerSheetMode.NONE) }
    var tvPopup by remember { mutableStateOf(TvPlayerPopup.NONE) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isControlsLocked by remember { mutableStateOf(false) }
    var plugRepeatEnabled by remember { mutableStateOf(false) }
    var plugAutoPlayEnabled by remember { mutableStateOf(true) }
    var plugInMyList by remember(session.details.id) { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var retryCounter by remember { mutableIntStateOf(0) }
    var disableExternalSubtitles by remember(session.selectedSource.id, session.selectedEpisode?.id) {
        mutableStateOf(false)
    }
    var hasReachedReadyForSource by remember(session.selectedSource.id, session.selectedEpisode?.id) {
        mutableStateOf(false)
    }
    var hasCustomAudioOverride by remember(session.selectedSource.id, session.selectedEpisode?.id) {
        mutableStateOf(false)
    }
    var hasCustomVideoOverride by remember(session.selectedSource.id, session.selectedEpisode?.id) {
        mutableStateOf(false)
    }
    var audioGainDb by remember { mutableIntStateOf(0) }

    var resizeModeIndex by remember { mutableIntStateOf(0) }
    val resizeModes = remember {
        listOf(
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_FILL,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        )
    }
    val resizeLabels = remember { listOf("Fit", "Fill", "Zoom") }

    var positionMs by remember { mutableLongStateOf(session.resumePositionMs) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }
    var tvStatsSnapshot by remember { mutableStateOf<TvPlaybackStatsSnapshot?>(null) }
    var tvDismissedSkipTypes by remember(session.selectedSource.id, session.selectedEpisode?.id) {
        mutableStateOf<Set<SkipSegmentType>>(emptySet())
    }
    var phoneDismissedSkipKeys by remember(session.selectedSource.id, session.selectedEpisode?.id) {
        mutableStateOf<Set<String>>(emptySet())
    }
    var tvAutoSkippedTypes by remember(session.selectedSource.id, session.selectedEpisode?.id) {
        mutableStateOf<Set<SkipSegmentType>>(emptySet())
    }
    var tvAutoSkipToastMessage by remember(session.selectedSource.id, session.selectedEpisode?.id) {
        mutableStateOf<String?>(null)
    }
    val tvCoroutineScope = rememberCoroutineScope()
    var tvSeekDebounceJob by remember { mutableStateOf<Job?>(null) }
    var tvPendingSeekTargetMs by remember(session.selectedSource.id, session.selectedEpisode?.id) {
        mutableStateOf<Long?>(null)
    }
    var tvUpNextVisible by remember(session.selectedSource.id, session.selectedEpisode?.id) {
        mutableStateOf(false)
    }
    var tvUpNextDismissed by remember(session.selectedSource.id, session.selectedEpisode?.id) {
        mutableStateOf(false)
    }
    var tvPlaybackEnded by remember(session.selectedSource.id, session.selectedEpisode?.id) {
        mutableStateOf(false)
    }
    var tvCurrentPosForOverlays by remember(session.selectedSource.id, session.selectedEpisode?.id) {
        mutableLongStateOf(session.resumePositionMs)
    }

    // Brightness & volume gesture state
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val maxVolume = remember(audioManager) {
        audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
    }
    var brightnessLevel by remember {
        val current = activity?.window?.attributes?.screenBrightness ?: -1f
        mutableFloatStateOf(if (current in 0.05f..1f) current else 0.55f)
    }
    val maxVolumeFraction = if (playerCust.volumeBoosterEnabled) 2.0f else 1.0f
    var volumeFraction by remember {
        val currentVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 8
        mutableFloatStateOf((currentVol.toFloat() / maxVolume.toFloat()).coerceIn(0f, 1f))
    }
    LaunchedEffect(playerCust.volumeBoosterEnabled) {
        if (!playerCust.volumeBoosterEnabled && volumeFraction > 1f) {
            volumeFraction = 1f
        }
    }
    val latestPlayerCust by rememberUpdatedState(playerCust)
    var appliedAutoTrackKey by remember { mutableStateOf<String?>(null) }
    var activeDragHud by remember { mutableStateOf(EdgeDragHud.NONE) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(activeDragHud, brightnessLevel, volumeFraction) {
        if (activeDragHud != EdgeDragHud.NONE) {
            delay(1_100L)
            activeDragHud = EdgeDragHud.NONE
        }
    }

    // Gentle auto-hide when playing and no drawer/popup is open.
    LaunchedEffect(controlsVisible, isPlaying, sheetMode, tvPopup, isControlsLocked, interactionNonce) {
        if (controlsVisible && isPlaying && sheetMode == PlayerSheetMode.NONE && tvPopup == TvPlayerPopup.NONE && !isControlsLocked) {
            delay(4_500L)
            controlsVisible = false
        }
    }

    // TV-only: free Home/catalog poster RAM and engage sustained high-refresh performance
    // mode for the duration of hardware video playback. Phone path is completely skipped.
    DisposableEffect(isTvLayout, activity) {
        if (isTvLayout) {
            KestrelImageLoading.trimMemoryForTvPlayback(context)
            TvDisplayPerformanceController.setTvPlaybackPerformanceMode(
                activity = activity,
                active = true,
                isTv = true
            )
        }
        onDispose {
            if (isTvLayout) {
                TvDisplayPerformanceController.setTvPlaybackPerformanceMode(
                    activity = activity,
                    active = false,
                    isTv = true
                )
            }
        }
    }

    // Keep live state references so the long-lived TV ExoPlayer listener never sees stale values
    // across server switches or episode transitions.
    val latestSession by rememberUpdatedState(session)
    val latestDisableExternalSubtitles by rememberUpdatedState(disableExternalSubtitles)
    val latestHasReachedReady by rememberUpdatedState(hasReachedReadyForSource)
    val latestControlsVisible by rememberUpdatedState(controlsVisible)
    val latestTvPopup by rememberUpdatedState(tvPopup)
    val latestSkipSegments by rememberUpdatedState(state.skipSegments)
    val latestAppCustomize by rememberUpdatedState(appCustomize)

    LaunchedEffect(tvAutoSkipToastMessage) {
        if (tvAutoSkipToastMessage != null) {
            delay(2_600L)
            tvAutoSkipToastMessage = null
        }
    }

    var decoderCompatMode by remember(session.selectedSource.id) { mutableStateOf(DecoderCompatMode.STANDARD) }
    var forceSurfaceView by remember(session.selectedSource.id) { mutableStateOf(false) }

    // TV-only: single reusable TvPlaybackManager (NEVER recreates ExoPlayer/MediaCodec on
    // server switch unless escalating HEVC/capability fallback for offline/single-source files).
    val tvPlaybackManager = remember(isTvLayout, decoderCompatMode) {
        if (isTvLayout) {
            TvPlaybackManager(
                context = context,
                serverManager = viewModel.tvServerManager,
                defaultUserAgent = DEFAULT_PLAYER_UA,
                onRequestAutoFailover = { resumePosMs ->
                    val switched = viewModel.tryNextHealthyStreamSourceForTv(resumePosMs)
                    if (switched != null) {
                        playerError = null
                        isBuffering = true
                    }
                },
                initialCustomize = appCustomize,
                compatMode = decoderCompatMode
            )
        } else {
            null
        }
    }

    LaunchedEffect(tvPlaybackManager, appCustomize) {
        tvPlaybackManager?.applyRuntimeTvSettings(appCustomize)
    }

    val phoneExoPlayer = remember(
        isTvLayout,
        if (isTvLayout) "tv_managed" else session.selectedSource.id,
        decoderCompatMode,
        forceSurfaceView,
        retryCounter
    ) {
        if (isTvLayout) {
            null
        } else {
            val rawHeaders = buildMap {
                putAll(session.selectedSource.headers)
                session.selectedSource.referer?.takeIf { it.isNotBlank() }?.let { ref ->
                    if (keys.none { it.equals("referer", ignoreCase = true) }) {
                        put("Referer", ref)
                    }
                }
            }
            val userAgent = rawHeaders.entries
                .firstOrNull { it.key.equals("user-agent", ignoreCase = true) }
                ?.value
                ?.takeIf { it.isNotBlank() }
                ?: DEFAULT_PLAYER_UA
            val streamAuthority = runCatching { java.net.URI(session.selectedSource.url).authority }.getOrNull()
            val requestHeaders = rawHeaders.filterKeys { k ->
                !k.equals("user-agent", ignoreCase = true) &&
                    !(k.equals("origin", ignoreCase = true) && streamAuthority != null &&
                        !(rawHeaders[k]?.contains(streamAuthority, ignoreCase = true) == true))
            }

            // Dedicated player OkHttpClient with DisguisedHlsMediaInterceptor:
            // strips fake PNG/GIF/JPEG preambles from TS segments, normalizes #EXTM3U MIME,
            // bridges WebView cookies, and self-heals 403/416 CDN rejections per host.
            val playerOkHttpClient = viewModel.okHttpClient.newBuilder()
                .retryOnConnectionFailure(true)
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .addInterceptor(DisguisedHlsMediaInterceptor())
                .build()

            val okHttpFactory = OkHttpDataSource.Factory(playerOkHttpClient)
                .setUserAgent(userAgent)
                .setDefaultRequestProperties(requestHeaders)

            val renderersFactory = KestrelDecoderCompat.buildRenderersFactory(
                context = context,
                mode = decoderCompatMode,
                forceAsyncQueueing = false
            )
            val phoneTrackSelector = DefaultTrackSelector(context).apply {
                parameters = buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .setExceedVideoConstraintsIfNecessary(true)
                    .setExceedAudioConstraintsIfNecessary(true)
                    .setExceedRendererCapabilitiesIfNecessary(true)
                    .setAllowVideoNonSeamlessAdaptiveness(true)
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoMixedDecoderSupportAdaptiveness(true)
                    .setAllowAudioMixedMimeTypeAdaptiveness(true)
                    .setAllowAudioMixedSampleRateAdaptiveness(true)
                    .setAllowAudioMixedChannelCountAdaptiveness(true)
                    .build()
            }
            // CloudStream/Hikari-grade buffer tuning: smooth ahead-of-time buffering + fast rebuffer recovery.
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 25_000,
                    /* maxBufferMs = */ 90_000,
                    /* bufferForPlaybackMs = */ 1_500,
                    /* bufferForPlaybackAfterRebufferMs = */ 2_500
                )
                .setBackBuffer(/* backBufferDurationMs = */ 15_000, /* retainBackBufferFromKeyframe = */ true)
                .setTargetBufferBytes(64 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
            val audioAttrs = AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .setUsage(C.USAGE_MEDIA)
                .build()

            val defaultDataSourceFactory = DefaultDataSource.Factory(context, okHttpFactory)
            val resilientMediaSourceFactory = DefaultMediaSourceFactory(defaultDataSourceFactory)
                .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(8))

            ExoPlayer.Builder(context, renderersFactory)
                .setTrackSelector(phoneTrackSelector)
                .setMediaSourceFactory(resilientMediaSourceFactory)
                .setLoadControl(loadControl)
                .setAudioAttributes(audioAttrs, true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build()
                .apply {
                    volume = 1f
                }
        }
    }

    val exoPlayer = tvPlaybackManager?.exoPlayer ?: phoneExoPlayer!!

    LaunchedEffect(
        session.selectedSource.id,
        session.selectedEpisode?.id,
        disableExternalSubtitles,
        decoderCompatMode,
        forceSurfaceView,
        retryCounter
    ) {
        val src = session.selectedSource
        playerError = null
        isBuffering = true
        val mimeType = inferStreamMime(src)
        val subtitleConfigs = if (disableExternalSubtitles) {
            emptyList()
        } else {
            (session.links.subtitles + src.subtitles)
                .distinctBy { it.url }
                .filter { it.url.startsWith("http", ignoreCase = true) }
                .map { sub ->
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                        .setMimeType(inferSubtitleMime(sub))
                        .setLanguage(sub.language)
                        .setLabel(sub.label ?: sub.language)
                        .build()
                }
        }

        if (tvPlaybackManager != null) {
            // TV-only: hot-swap source on the existing hardware ExoPlayer + prewarm backup DNS.
            tvPlaybackManager.loadSource(
                source = src,
                subtitleConfigs = subtitleConfigs,
                mimeType = mimeType,
                resumePositionMs = session.resumePositionMs
            )
            viewModel.prewarmTvBackupServers()
        } else {
            val mediaItemBuilder = MediaItem.Builder()
                .setUri(KestrelDecoderCompat.normalizePlaybackUri(src.url))
                .setSubtitleConfigurations(subtitleConfigs)
            if (mimeType != null) mediaItemBuilder.setMimeType(mimeType)
            val builtItem = mediaItemBuilder.build()

            exoPlayer.volume = 1f
            val isLocalFile = src.url.startsWith("file:", ignoreCase = true) || src.url.startsWith("/")
            if (mimeType == MimeTypes.APPLICATION_M3U8 && !isLocalFile) {
                val playerHttp = viewModel.okHttpClient.newBuilder()
                    .retryOnConnectionFailure(true)
                    .connectTimeout(20, TimeUnit.SECONDS)
                    .readTimeout(45, TimeUnit.SECONDS)
                    .writeTimeout(20, TimeUnit.SECONDS)
                    .addInterceptor(DisguisedHlsMediaInterceptor())
                    .build()
                val rawHeaders = buildMap {
                    putAll(src.headers)
                    src.referer?.takeIf { it.isNotBlank() }?.let { ref ->
                        if (keys.none { it.equals("referer", ignoreCase = true) }) put("Referer", ref)
                    }
                }
                val ua = rawHeaders.entries.firstOrNull { it.key.equals("user-agent", true) }?.value ?: DEFAULT_PLAYER_UA
                val dsFactory = OkHttpDataSource.Factory(playerHttp)
                    .setUserAgent(ua)
                    .setDefaultRequestProperties(rawHeaders.filterKeys { !it.equals("user-agent", true) })
                val hlsSource = HlsMediaSource.Factory(dsFactory)
                    .setAllowChunklessPreparation(true)
                    .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(8))
                    .createMediaSource(builtItem)
                exoPlayer.setMediaSource(hlsSource)
            } else if (mimeType == MimeTypes.APPLICATION_M3U8 && isLocalFile) {
                val localDsFactory = DefaultDataSource.Factory(context)
                val hlsSource = HlsMediaSource.Factory(localDsFactory)
                    .setAllowChunklessPreparation(true)
                    .createMediaSource(builtItem)
                exoPlayer.setMediaSource(hlsSource)
            } else {
                exoPlayer.setMediaItem(builtItem)
            }
            exoPlayer.prepare()
            if (session.resumePositionMs > 0L) {
                exoPlayer.seekTo(session.resumePositionMs)
            }
            exoPlayer.playWhenReady = true
        }
    }

    LaunchedEffect(state.playbackSpeed, exoPlayer) {
        exoPlayer.setPlaybackSpeed(state.playbackSpeed)
    }

    // Real 200% Volume Booster using Android LoudnessEnhancer (0%..100% system stream, 101%..200% +0..+15 dB gain)
    val effectiveBoostGainMb = remember(playerCust.volumeBoosterEnabled, volumeFraction, audioGainDb) {
        val swipeBoostMb = if (playerCust.volumeBoosterEnabled && volumeFraction > 1.0f) {
            ((volumeFraction - 1.0f).coerceIn(0f, 1f) * 1500f).roundToInt()
        } else if (playerCust.volumeBoosterEnabled && volumeFraction >= 0.96f) {
            // Subtle quiet-dialogue boost floor when booster is enabled at max system volume
            450
        } else {
            0
        }
        (audioGainDb * 100 + swipeBoostMb).coerceIn(0, 2000)
    }

    var activeLoudnessEnhancer by remember { mutableStateOf<LoudnessEnhancer?>(null) }
    DisposableEffect(exoPlayer, hasReachedReadyForSource) {
        val sessionId = exoPlayer.audioSessionId
        val enhancer = if (sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId != 0) {
            runCatching { LoudnessEnhancer(sessionId) }.getOrNull()
        } else {
            null
        }
        activeLoudnessEnhancer = enhancer
        onDispose {
            activeLoudnessEnhancer = null
            runCatching { enhancer?.release() }
        }
    }
    LaunchedEffect(activeLoudnessEnhancer, effectiveBoostGainMb) {
        val enhancer = activeLoudnessEnhancer ?: return@LaunchedEffect
        runCatching {
            if (effectiveBoostGainMb > 0) {
                enhancer.setTargetGain(effectiveBoostGainMb)
                enhancer.enabled = true
            } else {
                enhancer.setTargetGain(0)
                enhancer.enabled = false
            }
        }
    }

    // Apply Default Quality, Primary/Fallback Audio Languages & Default Subtitles to ExoPlayer TrackSelector
    LaunchedEffect(
        exoPlayer,
        playerCust.defaultPlaybackQuality,
        playerCust.defaultAudioLanguage,
        playerCust.fallbackAudioLanguage,
        playerCust.subtitlesOnByDefault
    ) {
        runCatching {
            val builder = exoPlayer.trackSelectionParameters.buildUpon()
            val targetH = playerCust.defaultPlaybackQuality.targetHeight
            if (targetH > 0) {
                builder.setMaxVideoSize(Int.MAX_VALUE, targetH)
            } else {
                builder.clearVideoSizeConstraints()
            }
            val prefLangs = buildList {
                if (playerCust.defaultAudioLanguage != PreferredAudioLanguage.STREAM_DEFAULT) {
                    addAll(playerCust.defaultAudioLanguage.isoCodes)
                }
                if (playerCust.fallbackAudioLanguage != PreferredAudioLanguage.STREAM_DEFAULT) {
                    addAll(playerCust.fallbackAudioLanguage.isoCodes)
                }
            }.distinct()
            if (prefLangs.isNotEmpty()) {
                builder.setPreferredAudioLanguages(*prefLangs.toTypedArray())
            }
            if (playerCust.subtitlesOnByDefault) {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            }
            exoPlayer.trackSelectionParameters = builder.build()
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (isTvLayout && !playing) {
                    viewModel.saveProgressThrottledForTv(
                        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                        durationMs = exoPlayer.duration.coerceAtLeast(0L),
                        force = true
                    )
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    hasReachedReadyForSource = true
                    tvPlaybackEnded = false
                    playerError = null
                    if (exoPlayer.volume < 0.01f) {
                        exoPlayer.volume = 1f
                    }
                    val readyDur = exoPlayer.duration.coerceAtLeast(0L)
                    if (readyDur > 0L) {
                        durationMs = readyDur
                    }
                } else if (playbackState == Player.STATE_ENDED && isTvLayout) {
                    tvPlaybackEnded = true
                }
                tvPlaybackManager?.onPlaybackStateChanged(playbackState)
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
                val cust = latestPlayerCust
                val sourceKey = "${latestSession.selectedSource.id}|${latestSession.selectedEpisode?.id.orEmpty()}"
                if (tvPlaybackManager != null) {
                    tvPlaybackManager.ensureAudioTrackSelected(tracks)
                } else {
                    val paramsBuilder = exoPlayer.trackSelectionParameters.buildUpon()
                    var paramsChanged = false

                    // 1. Auto-select Primary Audio -> Fallback Audio -> First supported audio track
                    val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                    if (audioGroups.isNotEmpty()) {
                        if (appliedAutoTrackKey != sourceKey &&
                            (cust.defaultAudioLanguage != PreferredAudioLanguage.STREAM_DEFAULT ||
                                cust.fallbackAudioLanguage != PreferredAudioLanguage.STREAM_DEFAULT)
                        ) {
                            fun findAudioMatch(lang: PreferredAudioLanguage): Pair<Tracks.Group, Int>? {
                                if (lang == PreferredAudioLanguage.STREAM_DEFAULT) return null
                                return audioGroups.firstNotNullOfOrNull { g ->
                                    (0 until g.length).firstOrNull { idx ->
                                        val fmt = g.getTrackFormat(idx)
                                        val desc = "${fmt.language.orEmpty()} ${fmt.label.orEmpty()}"
                                        g.isTrackSupported(idx, true) && StreamAutoSelector.matchesAudioLanguage(desc, lang)
                                    }?.let { idx -> g to idx }
                                }
                            }
                            val matchedAudio = findAudioMatch(cust.defaultAudioLanguage)
                                ?: findAudioMatch(cust.fallbackAudioLanguage)
                            if (matchedAudio != null) {
                                paramsBuilder
                                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                    .setOverrideForType(
                                        TrackSelectionOverride(matchedAudio.first.mediaTrackGroup, matchedAudio.second)
                                    )
                                paramsChanged = true
                            }
                        }
                        if (!paramsChanged && audioGroups.none { it.isSelected }) {
                            val fallback = audioGroups.firstNotNullOfOrNull { g ->
                                (0 until g.length).firstOrNull { idx ->
                                    g.isTrackSupported(idx, /* allowExceedsCapabilities= */ true)
                                }?.let { idx -> g to idx }
                            } ?: (audioGroups.first() to 0)
                            paramsBuilder
                                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                .setOverrideForType(
                                    TrackSelectionOverride(fallback.first.mediaTrackGroup, fallback.second)
                                )
                            paramsChanged = true
                        }
                    }

                    // 2. Auto-select exact or next-closest Video Quality on multi-variant HLS/DASH streams
                    if (appliedAutoTrackKey != sourceKey && cust.defaultPlaybackQuality != DefaultPlaybackQuality.AUTO) {
                        val targetH = cust.defaultPlaybackQuality.targetHeight
                        val videoCandidates = tracks.groups
                            .filter { it.type == C.TRACK_TYPE_VIDEO }
                            .flatMap { g ->
                                (0 until g.length).mapNotNull { idx ->
                                    val h = g.getTrackFormat(idx).height
                                    if (h > 0 && g.isTrackSupported(idx, true)) Triple(g, idx, h) else null
                                }
                            }
                        if (videoCandidates.size > 1) {
                            val bestVideo = videoCandidates.minByOrNull { (_, _, h) ->
                                val diff = kotlin.math.abs(h - targetH)
                                // Tie-break slightly in favor of <= targetH
                                diff * 10 + if (h > targetH) 3 else 0
                            }
                            if (bestVideo != null) {
                                paramsBuilder.setOverrideForType(
                                    TrackSelectionOverride(bestVideo.first.mediaTrackGroup, bestVideo.second)
                                )
                                paramsChanged = true
                            }
                        }
                    }

                    // 3. Auto-enable Subtitles when 'Subtitles on by default' is enabled
                    if (appliedAutoTrackKey != sourceKey && cust.subtitlesOnByDefault) {
                        val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
                        if (textGroups.isNotEmpty() && textGroups.none { it.isSelected }) {
                            val firstSub = textGroups.firstNotNullOfOrNull { g ->
                                (0 until g.length).firstOrNull { idx -> g.isTrackSupported(idx, true) }?.let { g to it }
                            }
                            if (firstSub != null) {
                                paramsBuilder
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(
                                        TrackSelectionOverride(firstSub.first.mediaTrackGroup, firstSub.second)
                                    )
                                paramsChanged = true
                            }
                        }
                    }

                    if (tracks.groups.isNotEmpty()) {
                        appliedAutoTrackKey = sourceKey
                    }
                    if (paramsChanged) {
                        runCatching {
                            exoPlayer.trackSelectionParameters = paramsBuilder.build()
                            exoPlayer.volume = 1f
                        }
                    }
                }
            }

            private var midStreamReconnects = 0

            override fun onPlayerError(error: PlaybackException) {
                Log.e("KestrelPlayer", "PlaybackException: ${error.errorCodeName}", error)
                val curSession = latestSession
                val isTransientNetworkDrop = error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ||
                    error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT
                if (latestHasReachedReady && isTransientNetworkDrop && midStreamReconnects < 2) {
                    midStreamReconnects++
                    val resumeAt = exoPlayer.currentPosition.coerceAtLeast(0L)
                    Log.w("KestrelPlayer", "Transient mid-stream drop (#$midStreamReconnects); reconnecting at ${resumeAt}ms")
                    playerError = null
                    isBuffering = true
                    exoPlayer.seekTo(resumeAt)
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                    return
                }
                midStreamReconnects = 0
                val hasExternalSubs = !latestDisableExternalSubtitles &&
                    (curSession.links.subtitles.isNotEmpty() || curSession.selectedSource.subtitles.isNotEmpty())
                val isCapsOrDecoder = KestrelDecoderCompat.isCapabilitiesOrDecoderError(error)
                val isLocalOrSingle = KestrelDecoderCompat.isLocalSource(curSession.selectedSource.url) ||
                    curSession.links.streams.size <= 1
                if (hasExternalSubs) {
                    disableExternalSubtitles = true
                } else if (isCapsOrDecoder && !isTvLayout && !forceSurfaceView) {
                    // SurfaceTexture (TextureView) rejects 10-bit HEVC Main10 on many SoCs;
                    // switch automatically to SurfaceView + software fallback before failing.
                    forceSurfaceView = true
                    decoderCompatMode = DecoderCompatMode.SOFTWARE_HEVC_FALLBACK
                    playerError = null
                    isBuffering = true
                } else if (isCapsOrDecoder && isLocalOrSingle && decoderCompatMode == DecoderCompatMode.STANDARD) {
                    decoderCompatMode = DecoderCompatMode.SOFTWARE_HEVC_FALLBACK
                    playerError = null
                    isBuffering = true
                } else if (isCapsOrDecoder && isLocalOrSingle && decoderCompatMode == DecoderCompatMode.SOFTWARE_HEVC_FALLBACK) {
                    decoderCompatMode = DecoderCompatMode.RELAXED_CAPABILITIES
                    playerError = null
                    isBuffering = true
                } else if (isTvLayout) {
                    viewModel.tvServerManager.recordFatalError(curSession.selectedSource)
                    val resumeAt = if (latestHasReachedReady) exoPlayer.currentPosition.coerceAtLeast(0L) else 0L
                    if (viewModel.tryNextHealthyStreamSourceForTv(resumeAt) != null) {
                        playerError = null
                        isBuffering = true
                    } else if (isCapsOrDecoder && decoderCompatMode != DecoderCompatMode.RELAXED_CAPABILITIES) {
                        decoderCompatMode = DecoderCompatMode.RELAXED_CAPABILITIES
                        playerError = null
                        isBuffering = true
                    } else {
                        isBuffering = false
                        playerError = error.localizedMessage ?: error.errorCodeName
                    }
                } else {
                    val resumeAt = if (latestHasReachedReady) exoPlayer.currentPosition.coerceAtLeast(0L) else 0L
                    if (viewModel.tryNextStreamSource(resumeAt) != null) {
                        playerError = null
                        isBuffering = true
                    } else if (isCapsOrDecoder && decoderCompatMode != DecoderCompatMode.RELAXED_CAPABILITIES) {
                        forceSurfaceView = true
                        decoderCompatMode = DecoderCompatMode.RELAXED_CAPABILITIES
                        playerError = null
                        isBuffering = true
                    } else {
                        isBuffering = false
                        playerError = error.localizedMessage ?: error.errorCodeName
                    }
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val finalPos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val finalDur = exoPlayer.duration.coerceAtLeast(0L)
            if (isTvLayout) {
                viewModel.saveProgressThrottledForTv(finalPos, finalDur, force = true)
            } else {
                viewModel.saveProgress(finalPos, finalDur)
            }
            exoPlayer.removeListener(listener)
            if (tvPlaybackManager != null) {
                tvPlaybackManager.release()
            } else {
                exoPlayer.release()
            }
        }
    }

    // TV-only: sync seekbar clock instantaneously whenever the TV HUD opens so controls are
    // immediately accurate even though background recompositions are suppressed while hidden.
    LaunchedEffect(isTvLayout, controlsVisible, tvPopup, exoPlayer) {
        if (isTvLayout && (controlsVisible || tvPopup != TvPlayerPopup.NONE)) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
        }
    }

    LaunchedEffect(exoPlayer, isTvLayout) {
        if (isTvLayout) {
            while (true) {
                val curPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val curDur = exoPlayer.duration.coerceAtLeast(0L)
                val cust = latestAppCustomize
                if (curDur > 0L && durationMs != curDur) {
                    durationMs = curDur
                }
                if ((latestControlsVisible || latestTvPopup != TvPlayerPopup.NONE) && tvPendingSeekTargetMs == null) {
                    positionMs = curPos
                }
                if (exoPlayer.isPlaying && curPos > 2_000L) {
                    viewModel.saveProgressThrottledForTv(curPos, curDur)
                }
                if (cust.tvPlaybackStatsOverlay) {
                    tvStatsSnapshot = tvPlaybackManager?.getPlaybackStatsSnapshot()
                } else if (tvStatsSnapshot != null) {
                    tvStatsSnapshot = null
                }
                val isEpisode = latestSession.selectedEpisode != null
                val anySkipEnabled = cust.tvSkipIntroButton ||
                    cust.tvAutoSkipIntro ||
                    cust.tvAutoSkipRecap ||
                    cust.tvAutoSkipOutro ||
                    cust.tvAutoSkipCredits
                if (isEpisode && (anySkipEnabled || cust.tvAutoPlayNextEpisode)) {
                    tvCurrentPosForOverlays = curPos
                    val effectiveDur = if (curDur > 0L) curDur else durationMs
                    if (effectiveDur > 60_000L) {
                        val allSegments = SkipSegmentsClient.mergeWithFallbacks(
                            apiSegments = latestSkipSegments,
                            durationMs = effectiveDur,
                            isEpisode = true
                        )
                        for (seg in allSegments) {
                            val shouldAutoSkip = when (seg.type) {
                                SkipSegmentType.RECAP -> cust.tvAutoSkipRecap
                                SkipSegmentType.INTRO -> cust.tvAutoSkipIntro
                                SkipSegmentType.OUTRO -> cust.tvAutoSkipOutro
                                SkipSegmentType.CREDITS -> cust.tvAutoSkipCredits
                            }
                            if (!shouldAutoSkip || seg.type in tvAutoSkippedTypes) continue
                            val inAutoWindow = if (seg.isHeuristic && seg.type == SkipSegmentType.INTRO) {
                                curPos in seg.startMs..(seg.startMs + 25_000L)
                            } else {
                                curPos in seg.startMs..(seg.endMs - 1_500L).coerceAtLeast(seg.startMs)
                            }
                            if (inAutoWindow) {
                                val skipTarget = if (seg.isHeuristic && seg.type == SkipSegmentType.INTRO) {
                                    (curPos + 85_000L).coerceAtMost((effectiveDur - 1_000L).coerceAtLeast(curPos))
                                } else {
                                    seg.endMs.coerceAtMost((effectiveDur - 1_000L).coerceAtLeast(curPos))
                                }
                                tvAutoSkippedTypes = tvAutoSkippedTypes + seg.type
                                tvDismissedSkipTypes = tvDismissedSkipTypes + seg.type
                                tvPlaybackManager?.notifyUserSeek(skipTarget) ?: exoPlayer.seekTo(skipTarget)
                                positionMs = skipTarget
                                tvCurrentPosForOverlays = skipTarget
                                val niceName = seg.type.name.lowercase(Locale.US).replaceFirstChar { it.uppercase(Locale.US) }
                                tvAutoSkipToastMessage = "Auto-skipped $niceName"
                                break
                            }
                        }
                        if (cust.tvAutoPlayNextEpisode && !tvUpNextDismissed) {
                            val pct = ((curPos * 100L) / effectiveDur).toInt()
                            if (pct >= cust.tvNextEpisodeThresholdPercent.coerceIn(80, 99)) {
                                tvUpNextVisible = true
                            }
                        }
                    }
                }
                tvPlaybackManager?.checkStallWatchdog()
                delay(if (latestControlsVisible || latestTvPopup != TvPlayerPopup.NONE || cust.tvPlaybackStatsOverlay) 1_000L else 1_200L)
            }
        } else {
            var phoneSaveTick = 0
            while (true) {
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
                phoneSaveTick++
                if (phoneSaveTick % 2 == 0 && exoPlayer.isPlaying && positionMs > 2_000L) {
                    viewModel.saveProgress(positionMs, durationMs)
                }
                delay(500L)
            }
        }
    }

    val prevEp = viewModel.previousEpisode()
    val nextEp = viewModel.nextEpisode()

    val effectiveSkipSegments = remember(state.skipSegments, durationMs, session.selectedEpisode?.id) {
        if (session.selectedEpisode == null) {
            emptyList()
        } else {
            SkipSegmentsClient.mergeWithFallbacks(
                apiSegments = state.skipSegments,
                durationMs = durationMs,
                isEpisode = true
            )
        }
    }
    val activeSkipSegment = remember(
        isTvLayout,
        hasReachedReadyForSource,
        positionMs,
        tvCurrentPosForOverlays,
        effectiveSkipSegments,
        tvDismissedSkipTypes,
        tvAutoSkippedTypes,
        phoneDismissedSkipKeys,
        appCustomize.tvSkipIntroButton,
        appCustomize.tvAutoSkipIntro,
        appCustomize.tvAutoSkipRecap,
        appCustomize.tvAutoSkipOutro,
        appCustomize.tvAutoSkipCredits,
        tvPopup,
        isControlsLocked,
        sheetMode,
        playerError
    ) {
        if (!hasReachedReadyForSource || playerError != null) {
            null
        } else if (isTvLayout) {
            if (!appCustomize.tvSkipIntroButton || tvPopup != TvPlayerPopup.NONE) {
                null
            } else {
                effectiveSkipSegments.firstOrNull { seg ->
                    val autoHandles = when (seg.type) {
                        SkipSegmentType.RECAP -> appCustomize.tvAutoSkipRecap
                        SkipSegmentType.INTRO -> appCustomize.tvAutoSkipIntro
                        SkipSegmentType.OUTRO -> appCustomize.tvAutoSkipOutro
                        SkipSegmentType.CREDITS -> appCustomize.tvAutoSkipCredits
                    }
                    !autoHandles &&
                        seg.type !in tvDismissedSkipTypes &&
                        seg.type !in tvAutoSkippedTypes &&
                        tvCurrentPosForOverlays in seg.startMs..(seg.endMs - 1_000L).coerceAtLeast(seg.startMs)
                }
            }
        } else {
            if (isControlsLocked || sheetMode != PlayerSheetMode.NONE) {
                null
            } else {
                effectiveSkipSegments.firstOrNull { seg ->
                    val key = "${seg.type.name}:${seg.startMs}"
                    key !in phoneDismissedSkipKeys &&
                        positionMs in seg.startMs..(seg.endMs - 1_000L).coerceAtLeast(seg.startMs)
                }
            }
        }
    }

    val performTvDebouncedSeek: (Long) -> Unit = { targetMs ->
        val maxDur = exoPlayer.duration.takeIf { it > 0L } ?: durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
        val clamped = targetMs.coerceIn(0L, maxDur)
        tvPendingSeekTargetMs = clamped
        positionMs = clamped
        tvSeekDebounceJob?.cancel()
        tvSeekDebounceJob = tvCoroutineScope.launch {
            delay(220L)
            tvPlaybackManager?.notifyUserSeek(clamped) ?: exoPlayer.seekTo(clamped)
            tvPendingSeekTargetMs = null
        }
    }
    val clickInteraction = remember { MutableInteractionSource() }
    val episodeSubtitle = session.selectedEpisode?.let { ep ->
        if (ep.season != null && ep.episodeNumber != null) {
            "S${ep.season} · E${ep.episodeNumber} ${ep.name}"
        } else {
            ep.name
        }
    } ?: session.selectedSource.extractorName

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { ev ->
                if (!isTvLayout) return@onPreviewKeyEvent false
                if (ev.type == KeyEventType.KeyUp && ev.key == Key.Back) {
                    when {
                        tvPopup != TvPlayerPopup.NONE -> {
                            tvPopup = TvPlayerPopup.NONE
                            interactionNonce++
                            true
                        }
                        sheetMode != PlayerSheetMode.NONE -> {
                            sheetMode = PlayerSheetMode.NONE
                            true
                        }
                        controlsVisible -> {
                            controlsVisible = false
                            true
                        }
                        activeSkipSegment != null -> {
                            tvDismissedSkipTypes = tvDismissedSkipTypes + activeSkipSegment.type
                            true
                        }
                        else -> {
                            onBack()
                            true
                        }
                    }
                } else if (ev.type == KeyEventType.KeyUp) {
                    when (ev.key) {
                        Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            controlsVisible = true
                            interactionNonce++
                            true
                        }
                        Key.DirectionUp -> {
                            if (!controlsVisible) {
                                controlsVisible = true
                                interactionNonce++
                                true
                            } else {
                                interactionNonce++
                                false
                            }
                        }
                        Key.DirectionDown -> {
                            if (!controlsVisible && tvPopup == TvPlayerPopup.NONE && sheetMode == PlayerSheetMode.NONE) {
                                controlsVisible = true
                                interactionNonce++
                                true
                            } else {
                                interactionNonce++
                                false
                            }
                        }
                        Key.DirectionLeft -> {
                            if (!controlsVisible && tvPopup == TvPlayerPopup.NONE && sheetMode == PlayerSheetMode.NONE) {
                                val basePos = tvPendingSeekTargetMs ?: exoPlayer.currentPosition.coerceAtLeast(0L)
                                performTvDebouncedSeek((basePos - 10_000L).coerceAtLeast(0L))
                                controlsVisible = true
                                interactionNonce++
                                true
                            } else {
                                interactionNonce++
                                false
                            }
                        }
                        Key.DirectionRight -> {
                            if (!controlsVisible && tvPopup == TvPlayerPopup.NONE && sheetMode == PlayerSheetMode.NONE) {
                                val basePos = tvPendingSeekTargetMs ?: exoPlayer.currentPosition.coerceAtLeast(0L)
                                performTvDebouncedSeek(basePos + 10_000L)
                                controlsVisible = true
                                interactionNonce++
                                true
                            } else {
                                interactionNonce++
                                false
                            }
                        }
                        Key.DirectionCenter, Key.Enter -> {
                            if (!controlsVisible && tvPopup == TvPlayerPopup.NONE && sheetMode == PlayerSheetMode.NONE) {
                                controlsVisible = true
                                interactionNonce++
                                true
                            } else {
                                interactionNonce++
                                false
                            }
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .onSizeChanged { containerSize = it }
            .pointerInput(isTvLayout, isControlsLocked, sheetMode) {
                if (isTvLayout || isControlsLocked || sheetMode != PlayerSheetMode.NONE) return@pointerInput
                var dragMode = EdgeDragHud.NONE
                detectVerticalDragGestures(
                    onDragStart = { startOffset ->
                        val widthPx = containerSize.width.toFloat().coerceAtLeast(1f)
                        dragMode = when {
                            startOffset.x < widthPx * 0.35f -> EdgeDragHud.BRIGHTNESS
                            startOffset.x > widthPx * 0.65f -> EdgeDragHud.VOLUME
                            else -> EdgeDragHud.NONE
                        }
                    },
                    onDragEnd = { dragMode = EdgeDragHud.NONE },
                    onDragCancel = { dragMode = EdgeDragHud.NONE },
                    onVerticalDrag = { change, dragAmount ->
                        if (dragMode == EdgeDragHud.NONE) return@detectVerticalDragGestures
                        change.consume()
                        val heightPx = containerSize.height.toFloat().coerceAtLeast(300f)
                        val delta = -dragAmount / (heightPx * 0.65f)
                        when (dragMode) {
                            EdgeDragHud.BRIGHTNESS -> {
                                brightnessLevel = (brightnessLevel + delta).coerceIn(0.05f, 1f)
                                val window = activity?.window
                                val lp = window?.attributes
                                if (lp != null) {
                                    lp.screenBrightness = brightnessLevel
                                    window.attributes = lp
                                }
                                activeDragHud = EdgeDragHud.BRIGHTNESS
                            }
                            EdgeDragHud.VOLUME -> {
                                val cap = if (latestPlayerCust.volumeBoosterEnabled) 2.0f else 1.0f
                                volumeFraction = (volumeFraction + delta * cap).coerceIn(0f, cap)
                                val sysFrac = volumeFraction.coerceIn(0f, 1f)
                                val targetVol = (sysFrac * maxVolume).roundToInt().coerceIn(0, maxVolume)
                                audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                activeDragHud = EdgeDragHud.VOLUME
                            }
                            EdgeDragHud.NONE -> Unit
                        }
                    }
                )
            }
            .clickable(interactionSource = clickInteraction, indication = null) {
                if (sheetMode != PlayerSheetMode.NONE) {
                    sheetMode = PlayerSheetMode.NONE
                } else {
                    controlsVisible = !controlsVisible
                    interactionNonce++
                }
            }
    ) {
        // Native ExoPlayer (SurfaceView on TV or HEVC fallback, TextureView on Phone).
        key(isTvLayout, forceSurfaceView) {
            AndroidView(
                factory = { ctx ->
                    val layoutRes = if (isTvLayout || forceSurfaceView) {
                        R.layout.kestrel_tv_player_view
                    } else {
                        R.layout.kestrel_player_view
                    }
                    (LayoutInflater.from(ctx).inflate(layoutRes, null, false) as PlayerView)
                    .apply {
                        player = exoPlayer
                        useController = false
                        keepScreenOn = true
                        resizeMode = resizeModes[resizeModeIndex]
                        if (isTvLayout) {
                            applyTvSubtitleStyle(this, appCustomize)
                        }
                    }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
                val targetResize = resizeModes[resizeModeIndex]
                if (view.resizeMode != targetResize) {
                    view.resizeMode = targetResize
                }
                if (isTvLayout) {
                    applyTvSubtitleStyle(view, appCustomize)
                }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Apply incoming Watch Party playback sync commands (drift-corrected, loop-safe)
        LaunchedEffect(watchParty.latestPlaybackCommand?.nonce) {
            val cmd = watchParty.latestPlaybackCommand ?: return@LaunchedEffect
            val drift = kotlin.math.abs(exoPlayer.currentPosition - cmd.positionMs)
            if (drift > 1_800L) {
                exoPlayer.seekTo(cmd.positionMs)
            }
            if (exoPlayer.playWhenReady != cmd.isPlaying) {
                exoPlayer.playWhenReady = cmd.isPlaying
            }
        }

        // Edge vertical brightness & volume HUD sliders (Tapered Cone / Pill / Classic)
        val leftIsVolume = playerCust.swapSideBars
        val showBrightnessBar = playerCust.showBrightnessControl &&
            (activeDragHud == EdgeDragHud.BRIGHTNESS || (!isTvLayout && controlsVisible && !isControlsLocked && sheetMode == PlayerSheetMode.NONE && !showWatchPartyDrawer && isLandscapeLayout))
        val showVolumeBar = playerCust.showVolumeControl &&
            (activeDragHud == EdgeDragHud.VOLUME || (!isTvLayout && controlsVisible && !isControlsLocked && sheetMode == PlayerSheetMode.NONE && !showWatchPartyDrawer && isLandscapeLayout))

        val customBrightnessPos = playerCust.customIconPositions[PlayerIconSlot.BRIGHTNESS]
        val customVolumePos = playerCust.customIconPositions[PlayerIconSlot.VOLUME]
        if (showBrightnessBar) {
            if (customBrightnessPos != null) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val sbDensity = LocalDensity.current
                    val sbX = (customBrightnessPos.x * with(sbDensity) { maxWidth.toPx() } - with(sbDensity) { 26.dp.toPx() }).roundToInt()
                    val sbY = (customBrightnessPos.y * with(sbDensity) { maxHeight.toPx() } - with(sbDensity) { 90.dp.toPx() }).roundToInt()
                    CustomSideBarMeter(
                        slot = PlayerIconSlot.BRIGHTNESS,
                        fallbackIcon = Icons.Outlined.WbSunny,
                        level = brightnessLevel,
                        customization = playerCust,
                        defaultAccent = colors.accent,
                        modifier = Modifier.offset { IntOffset(sbX, sbY) }
                    )
                }
            } else {
                CustomSideBarMeter(
                    slot = PlayerIconSlot.BRIGHTNESS,
                    fallbackIcon = Icons.Outlined.WbSunny,
                    level = brightnessLevel,
                    customization = playerCust,
                    defaultAccent = colors.accent,
                    modifier = Modifier
                        .align(if (leftIsVolume) Alignment.CenterEnd else Alignment.CenterStart)
                        .padding(horizontal = 24.dp)
                )
            }
        }
        if (showVolumeBar) {
            if (customVolumePos != null) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val sbDensity = LocalDensity.current
                    val sbX = (customVolumePos.x * with(sbDensity) { maxWidth.toPx() } - with(sbDensity) { 26.dp.toPx() }).roundToInt()
                    val sbY = (customVolumePos.y * with(sbDensity) { maxHeight.toPx() } - with(sbDensity) { 90.dp.toPx() }).roundToInt()
                    CustomSideBarMeter(
                        slot = PlayerIconSlot.VOLUME,
                        fallbackIcon = Icons.Outlined.VolumeUp,
                        level = volumeFraction,
                        customization = playerCust,
                        defaultAccent = colors.accent,
                        maxLevel = maxVolumeFraction,
                        modifier = Modifier.offset { IntOffset(sbX, sbY) }
                    )
                }
            } else {
                CustomSideBarMeter(
                    slot = PlayerIconSlot.VOLUME,
                    fallbackIcon = Icons.Outlined.VolumeUp,
                    level = volumeFraction,
                    customization = playerCust,
                    defaultAccent = colors.accent,
                    maxLevel = maxVolumeFraction,
                    modifier = Modifier
                        .align(if (leftIsVolume) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 24.dp)
                )
            }
        }

        val activeSourceMeta = remember(session.selectedSource, session.selectedEpisode) {
            AuthenticServerMetadataParser.parse(session.selectedSource, session.selectedEpisode)
        }
        val loadingStageStatus = remember(activeSourceMeta) {
            val resPart = activeSourceMeta.resolutionBadge?.let { " ($it)" }.orEmpty()
            val targetName = activeSourceMeta.releaseGroupOrServer
                ?: activeSourceMeta.providerName.ifBlank { session.selectedSource.extractorName }
            "Connecting to ${targetName.ifBlank { "video server" }}$resPart..."
        }

        // TV Cinematic Loading Overlay (before first frame renders)
        val showTvLoadingOverlay = isTvLayout && appCustomize.tvLoadingOverlay &&
            isBuffering && !hasReachedReadyForSource && playerError == null
        if (isTvLayout) {
            TvLoadingOverlay(
                visible = showTvLoadingOverlay,
                title = session.details.title,
                subtitle = episodeSubtitle,
                backdropUrl = session.details.backdropUrl ?: session.details.posterUrl,
                statusText = if (appCustomize.tvShowLoadingStatus) loadingStageStatus else null
            )
        }

        // Phone / Tablet Full-Screen Cinematic Loading Overlay before first frame renders
        val phoneBufferingPack = if (!isTvLayout) plugState.activeBufferingUiPack else null
        val showPhoneCinematicOverlay = !isTvLayout && phoneBufferingPack == null &&
            isBuffering && !hasReachedReadyForSource && playerError == null
        if (!isTvLayout) {
            KestrelCinematicLoadingOverlay(
                visible = showPhoneCinematicOverlay,
                title = session.details.title,
                subtitle = episodeSubtitle,
                statusText = loadingStageStatus
            )
        }

        // Center buffering indicator (when controls hidden or re-buffering mid-playback)
        if (isBuffering && playerError == null && !showTvLoadingOverlay && !showPhoneCinematicOverlay &&
            (!controlsVisible || isControlsLocked)
        ) {
            if (phoneBufferingPack != null) {
                PlugAnimatedBufferingOverlay(
                    pack = phoneBufferingPack,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                KestrelCinematicLoader(
                    statusText = "Buffering stream…",
                    compact = false,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        // TV Pause Details Overlay (when paused & HUD hidden)
        if (isTvLayout) {
            TvPauseDetailsOverlay(
                visible = appCustomize.tvPauseOverlay && !isPlaying && hasReachedReadyForSource &&
                    !controlsVisible && tvPopup == TvPlayerPopup.NONE && playerError == null && !tvUpNextVisible,
                title = session.details.title,
                subtitle = episodeSubtitle,
                synopsis = session.selectedEpisode?.description ?: session.details.plot,
                year = session.details.year,
                rating = session.details.rating,
                onResume = {
                    exoPlayer.play()
                    interactionNonce++
                }
            )
        }

        // TV Diagnostics Playback Stats Overlay
        if (isTvLayout && appCustomize.tvPlaybackStatsOverlay) {
            tvStatsSnapshot?.let { stats ->
                TvPlaybackStatsOverlay(
                    stats = stats,
                    sourceLabel = "${session.selectedSource.providerName} • ${session.selectedSource.extractorName}",
                    modifier = Modifier.align(Alignment.TopStart)
                )
            }
        }

        // TV Skip Intro / Recap / Outro / Credits Pill (AniSkip + IntroDB + smart fallback)
        if (isTvLayout && session.selectedEpisode != null) {
            val segToSkip = activeSkipSegment
            TvSkipIntroPill(
                visible = segToSkip != null,
                label = segToSkip?.label ?: "Skip Intro",
                autoFocus = segToSkip != null && !controlsVisible && tvPopup == TvPlayerPopup.NONE && !tvUpNextVisible,
                onSkip = {
                    val seg = segToSkip ?: return@TvSkipIntroPill
                    val curPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val curDur = exoPlayer.duration.takeIf { it > 0L } ?: durationMs.coerceAtLeast(curPos + 1_000L)
                    val targetMs = if (seg.isHeuristic && seg.type == SkipSegmentType.INTRO) {
                        (curPos + 85_000L).coerceAtMost((curDur - 1_000L).coerceAtLeast(curPos))
                    } else {
                        seg.endMs.coerceAtMost((curDur - 1_000L).coerceAtLeast(curPos))
                    }
                    tvPlaybackManager?.notifyUserSeek(targetMs) ?: exoPlayer.seekTo(targetMs)
                    positionMs = targetMs
                    tvCurrentPosForOverlays = targetMs
                    tvDismissedSkipTypes = tvDismissedSkipTypes + seg.type
                    interactionNonce++
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = if (controlsVisible) 142.dp else 44.dp)
            )
            TvAutoSkipToastPill(
                message = tvAutoSkipToastMessage,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 28.dp, end = 36.dp)
            )
        }

        // Phone Skip Opening / Recap / Ending / Intro Pill (Stremio Skip Addons + AniSkip + IntroDB)
        if (!isTvLayout && session.selectedEpisode != null) {
            val segToSkip = activeSkipSegment
            AnimatedVisibility(
                visible = segToSkip != null,
                enter = fadeIn() + slideInHorizontally { it / 2 },
                exit = fadeOut() + slideOutHorizontally { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 20.dp, bottom = if (controlsVisible) 118.dp else 28.dp)
            ) {
                val seg = segToSkip ?: return@AnimatedVisibility
                val dismissKey = "${seg.type.name}:${seg.startMs}"
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xE8121622))
                        .border(1.dp, Color.White.copy(alpha = 0.34f), RoundedCornerShape(14.dp))
                        .clickable {
                            val curPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                            val curDur = exoPlayer.duration.takeIf { it > 0L } ?: durationMs.coerceAtLeast(curPos + 1_000L)
                            val targetMs = if (seg.isHeuristic && seg.type == SkipSegmentType.INTRO) {
                                (curPos + 85_000L).coerceAtMost((curDur - 1_000L).coerceAtLeast(curPos))
                            } else {
                                seg.endMs.coerceAtMost((curDur - 1_000L).coerceAtLeast(curPos))
                            }
                            exoPlayer.seekTo(targetMs)
                            positionMs = targetMs
                            phoneDismissedSkipKeys = phoneDismissedSkipKeys + dismissKey
                            interactionNonce++
                        }
                        .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SkipNext,
                        contentDescription = seg.label,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = seg.label,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable {
                                phoneDismissedSkipKeys = phoneDismissedSkipKeys + dismissKey
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Dismiss skip",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        // TV Auto-Play Next Episode Countdown Overlay
        if (isTvLayout && appCustomize.tvAutoPlayNextEpisode && nextEp != null) {
            val showUpNext = (tvUpNextVisible || tvPlaybackEnded) && !tvUpNextDismissed && playerError == null
            TvUpNextCountdownOverlay(
                visible = showUpNext,
                nextEpisode = nextEp,
                onPlayNextNow = {
                    tvUpNextVisible = false
                    tvUpNextDismissed = true
                    viewModel.playEpisode(nextEp)
                },
                onDismiss = {
                    tvUpNextVisible = false
                    tvUpNextDismissed = true
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = 44.dp)
            )
        }

        // Error dialog overlay
        if (playerError != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .glassPanel(
                        cornerRadius = 22.dp,
                        tint = colors.surfaceLow.copy(alpha = 0.88f),
                        rimAlpha = 0.55f
                    )
                    .padding(20.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = colors.statusError,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "Stream Playback Error",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary
                    )
                    Text(
                        text = playerError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (session.links.streams.size > 1) {
                            KestrelPrimaryButton(
                                text = "Next Server",
                                onClick = {
                                    val switched = if (isTvLayout) {
                                        viewModel.tryNextHealthyStreamSourceForTv(exoPlayer.currentPosition)
                                    } else {
                                        viewModel.tryNextStreamSource(exoPlayer.currentPosition)
                                    }
                                    if (switched != null) {
                                        playerError = null
                                        isBuffering = true
                                    } else {
                                        sheetMode = PlayerSheetMode.SOURCES
                                    }
                                }
                            )
                            KestrelOutlinedButton(
                                text = "Sources",
                                onClick = { sheetMode = PlayerSheetMode.SOURCES }
                            )
                        } else {
                            KestrelPrimaryButton(
                                text = "Retry SW Decoder",
                                onClick = {
                                    forceSurfaceView = true
                                    decoderCompatMode = DecoderCompatMode.RELAXED_CAPABILITIES
                                    playerError = null
                                    retryCounter++
                                }
                            )
                        }
                        KestrelOutlinedButton(
                            text = "External Player",
                            onClick = {
                                KestrelDecoderCompat.openExternalPlayer(
                                    context = context,
                                    source = session.selectedSource,
                                    title = session.details.title
                                )
                            }
                        )
                    }
                }
            }
        }

        // Locked Controls Unlock Pill
        if (controlsVisible && isControlsLocked && sheetMode == PlayerSheetMode.NONE) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 28.dp)
                    .clip(RoundedCornerShape(50))
                    .background(colors.surfaceLow.copy(alpha = 0.82f))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
                    .clickable {
                        isControlsLocked = false
                        controlsVisible = true
                        interactionNonce++
                    }
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.LockOpen,
                    contentDescription = "Unlock",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Unlock Controls",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
            }
        }

        if (isTvLayout && !isControlsLocked && sheetMode == PlayerSheetMode.NONE) {
            val tvEpLabel = session.selectedEpisode?.let { ep ->
                if (ep.season != null && ep.episodeNumber != null) {
                    String.format(Locale.US, "S%02d E%02d", ep.season, ep.episodeNumber)
                } else {
                    ep.name
                }
            }
            val cinemaSubtitleLabel = remember(tvEpLabel, session.details.year, session.selectedEpisode) {
                when {
                    !tvEpLabel.isNullOrBlank() && session.selectedEpisode?.name?.isNotBlank() == true && tvEpLabel != session.selectedEpisode?.name ->
                        "$tvEpLabel • ${session.selectedEpisode?.name}"
                    !tvEpLabel.isNullOrBlank() -> tvEpLabel
                    else -> session.details.year?.toString()
                }
            }
            val audioOpts = remember(currentTracks) { extractTracks(currentTracks, C.TRACK_TYPE_AUDIO) }
            val subOpts = remember(currentTracks) { extractTracks(currentTracks, C.TRACK_TYPE_TEXT) }
            val videoQualityOpts = remember(currentTracks) { extractVideoQualityTracks(currentTracks) }
            val anySubSelected = subOpts.any { it.isSelected }

            val handleTvSeek: (Long) -> Unit = { targetMs ->
                tvPlaybackManager?.notifyUserSeek(targetMs) ?: exoPlayer.seekTo(targetMs)
                positionMs = targetMs
                interactionNonce++
            }
            val handleTvSelectSource: (StreamSource) -> Unit = { src ->
                val resumeAt = if (hasReachedReadyForSource) exoPlayer.currentPosition.coerceAtLeast(0L) else 0L
                viewModel.selectStreamSource(src, resumeAt)
                tvPopup = TvPlayerPopup.NONE
            }
            val handleTvSelectAudio: (TrackOption) -> Unit = { opt ->
                val group = currentTracks.groups.getOrNull(opt.groupIndex)
                if (group != null) {
                    hasCustomAudioOverride = true
                    tvPlaybackManager?.notifyTrackOrLanguageChange()
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, opt.trackIndex))
                        .build()
                    exoPlayer.volume = 1f
                }
            }
            val handleTvResetAudioDefault: () -> Unit = {
                hasCustomAudioOverride = false
                tvPlaybackManager?.notifyTrackOrLanguageChange()
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                    .build()
                exoPlayer.volume = 1f
            }
            val handleTvSelectVideoQuality: (TrackOption) -> Unit = { opt ->
                val group = currentTracks.groups.getOrNull(opt.groupIndex)
                if (group != null) {
                    hasCustomVideoOverride = true
                    tvPlaybackManager?.notifyTrackOrLanguageChange()
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                        .clearVideoSizeConstraints()
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, opt.trackIndex))
                        .build()
                }
            }
            val handleTvAutoVideoQuality: () -> Unit = {
                hasCustomVideoOverride = false
                tvPlaybackManager?.notifyTrackOrLanguageChange()
                val autoBuilder = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                val capHeight = playerCust.defaultPlaybackQuality.targetHeight
                if (capHeight > 0) {
                    autoBuilder.setMaxVideoSize(Int.MAX_VALUE, capHeight)
                } else {
                    autoBuilder.clearVideoSizeConstraints()
                }
                exoPlayer.trackSelectionParameters = autoBuilder.build()
            }
            val handleTvSelectSubtitle: (TrackOption) -> Unit = { opt ->
                val group = currentTracks.groups.getOrNull(opt.groupIndex)
                if (group != null) {
                    tvPlaybackManager?.notifyTrackOrLanguageChange()
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, opt.trackIndex))
                        .build()
                }
            }
            val handleTvDisableSubtitles: () -> Unit = {
                tvPlaybackManager?.notifyTrackOrLanguageChange()
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            }

            if (appCustomize.tvPlayerUiStyle == TvPlayerUiStyle.CINEMA_DOCK) {
                TvCinemaPlayerHudOverlay(
                    visible = controlsVisible,
                    title = session.details.title,
                    subtitleLabel = cinemaSubtitleLabel,
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    currentSource = session.selectedSource,
                    allSources = session.links.streams,
                    playbackSpeed = state.playbackSpeed,
                    resizeMode = resizeModes[resizeModeIndex],
                    audioGainDb = audioGainDb,
                    hasPrevEpisode = prevEp != null,
                    nextEpisode = nextEp,
                    episodes = session.details.episodes,
                    audioTracks = audioOpts,
                    subtitleTracks = subOpts,
                    disableSubtitles = !anySubSelected,
                    hasCustomAudioOverride = hasCustomAudioOverride,
                    videoQualityTracks = videoQualityOpts,
                    hasCustomVideoQuality = hasCustomVideoOverride,
                    activePopup = tvPopup,
                    onChangePopup = { popup ->
                        tvPopup = popup
                        interactionNonce++
                    },
                    onTogglePlayPause = {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        interactionNonce++
                    },
                    onSeekTo = handleTvSeek,
                    onPreviousEpisode = {
                        prevEp?.let { viewModel.playEpisode(it) }
                    },
                    onNextEpisode = {
                        nextEp?.let { viewModel.playEpisode(it) }
                    },
                    onSelectSource = handleTvSelectSource,
                    onSelectSpeed = { spd ->
                        viewModel.setPlaybackSpeed(spd)
                    },
                    onSelectResizeMode = { mode ->
                        val idx = resizeModes.indexOf(mode)
                        if (idx >= 0) resizeModeIndex = idx
                    },
                    onChangeAudioGainDb = { db ->
                        audioGainDb = db.coerceIn(0, 10)
                    },
                    onSelectAudio = handleTvSelectAudio,
                    onResetAudioDefault = handleTvResetAudioDefault,
                    onSelectVideoQuality = handleTvSelectVideoQuality,
                    onAutoVideoQuality = handleTvAutoVideoQuality,
                    onSelectSubtitle = handleTvSelectSubtitle,
                    onDisableSubtitles = handleTvDisableSubtitles,
                    formatTimeFn = ::formatTime,
                    uiScale = appCustomize.tvCinemaPlayerUiScale,
                    showOsdClock = appCustomize.tvOsdClock,
                    showSizeBadges = appCustomize.tvStreamSizeBadges,
                    showAddonLogos = appCustomize.tvShowAddonLogos,
                    onUserInteraction = { interactionNonce++ }
                )
            } else {
                TvPlayerHudOverlay(
                    visible = controlsVisible,
                    title = session.details.title,
                    episodeLabel = tvEpLabel,
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    currentSource = session.selectedSource,
                    allSources = session.links.streams,
                    playbackSpeed = state.playbackSpeed,
                    resizeMode = resizeModes[resizeModeIndex],
                    hasPrevEpisode = prevEp != null,
                    nextEpisode = nextEp,
                    episodes = session.details.episodes,
                    audioTracks = audioOpts,
                    subtitleTracks = subOpts,
                    disableSubtitles = !anySubSelected,
                    hasCustomAudioOverride = hasCustomAudioOverride,
                    activePopup = tvPopup,
                    onChangePopup = { popup ->
                        tvPopup = popup
                        interactionNonce++
                    },
                    onTogglePlayPause = {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        interactionNonce++
                    },
                    onSeekTo = handleTvSeek,
                    onPreviousEpisode = {
                        prevEp?.let { viewModel.playEpisode(it) }
                    },
                    onNextEpisode = {
                        nextEp?.let { viewModel.playEpisode(it) }
                    },
                    onSelectSource = handleTvSelectSource,
                    onSelectSpeed = { spd ->
                        viewModel.setPlaybackSpeed(spd)
                        tvPopup = TvPlayerPopup.NONE
                    },
                    onSelectResizeMode = { mode ->
                        val idx = resizeModes.indexOf(mode)
                        if (idx >= 0) resizeModeIndex = idx
                        tvPopup = TvPlayerPopup.NONE
                    },
                    onSelectAudio = handleTvSelectAudio,
                    onResetAudioDefault = handleTvResetAudioDefault,
                    onSelectSubtitle = handleTvSelectSubtitle,
                    onDisableSubtitles = handleTvDisableSubtitles,
                    formatTimeFn = ::formatTime,
                    buttonScale = appCustomize.tvClassicPlayerButtonScale,
                    showOsdClock = appCustomize.tvOsdClock,
                    showSizeBadges = appCustomize.tvStreamSizeBadges,
                    showAddonLogos = appCustomize.tvShowAddonLogos
                )
            }

            // TV Full-Width Scrollable Episodes Grid (opened strictly via the Episodes player control)
            val showTvEpisodesOverlay = tvPopup == TvPlayerPopup.EPISODES && session.details.episodes.isNotEmpty()
            TvPlayerEpisodesOverlay(
                visible = showTvEpisodesOverlay,
                showTitle = session.details.title,
                episodes = session.details.episodes,
                currentEpisodeId = session.selectedEpisode?.id,
                fallbackBackdropUrl = session.details.backdropUrl ?: session.details.posterUrl,
                posterHeaders = session.details.posterHeaders,
                positionMs = if (showTvEpisodesOverlay) positionMs else 0L,
                durationMs = if (showTvEpisodesOverlay) durationMs else 0L,
                formatTimeFn = ::formatTime,
                onSelectEpisode = { ep ->
                    tvPopup = TvPlayerPopup.NONE
                    controlsVisible = false
                    interactionNonce++
                    if (ep.id != session.selectedEpisode?.id) {
                        viewModel.playEpisode(ep)
                    }
                },
                onDismiss = {
                    tvPopup = TvPlayerPopup.NONE
                    controlsVisible = true
                    interactionNonce++
                }
            )
        }

        // Main Phone Player HUD (when unlocked, non-TV layout, and drawer closed)
        AnimatedVisibility(
            visible = !isTvLayout && controlsVisible && !isControlsLocked && sheetMode == PlayerSheetMode.NONE,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            if (plugState.isGlassTransparentPlayerActive || plugState.isAuraVioletControlsActive) {
                val plugAudioLabel = remember(currentTracks) {
                    extractTracks(currentTracks, C.TRACK_TYPE_AUDIO)
                        .firstOrNull { it.isSelected }?.label ?: "Original"
                }
                val plugSubLabel = remember(currentTracks) {
                    extractTracks(currentTracks, C.TRACK_TYPE_TEXT)
                        .firstOrNull { it.isSelected }?.label ?: "Off"
                }
                val plugAspectLabel = when (resizeModes.getOrElse(resizeModeIndex) { AspectRatioFrameLayout.RESIZE_MODE_FIT }) {
                    AspectRatioFrameLayout.RESIZE_MODE_FIT -> "Auto"
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
                    AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Fill"
                    else -> "Fit"
                }
                val plugSpeedLabel = if (state.playbackSpeed == 1.0f) "1.0x" else "${state.playbackSpeed}x"

                PlugPhonePlayerHud(
                    useGlassTransparentPlayer = plugState.isGlassTransparentPlayerActive,
                    useAuraVioletControls = plugState.isAuraVioletControlsActive,
                    activeBufferingPack = plugState.activeBufferingUiPack,
                    title = session.details.title,
                    qualityLabel = session.selectedSource.qualityLabel.ifBlank { "1080p" },
                    speedLabel = plugSpeedLabel,
                    subtitleLabel = plugSubLabel,
                    audioLabel = plugAudioLabel,
                    aspectRatioLabel = plugAspectLabel,
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    hasPreviousEpisode = prevEp != null,
                    hasNextEpisode = nextEp != null,
                    hasEpisodes = session.details.episodes.size > 1,
                    repeatEnabled = plugRepeatEnabled,
                    autoPlayEnabled = plugAutoPlayEnabled,
                    inMyList = plugInMyList,
                    isLandscapeLayout = isLandscapeLayout,
                    onBack = onBack,
                    onTogglePlayPause = {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                    },
                    onSeekBy = { deltaMs ->
                        val cur = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val maxPos = durationMs.takeIf { it > 0L } ?: (cur + 60_000L)
                        val target = (cur + deltaMs).coerceIn(0L, maxPos)
                        exoPlayer.seekTo(target)
                        positionMs = target
                    },
                    onSeekToFraction = { frac ->
                        if (durationMs > 0L) {
                            val target = (frac * durationMs).toLong().coerceIn(0L, durationMs)
                            exoPlayer.seekTo(target)
                            positionMs = target
                        }
                    },
                    onSkipIntro = {
                        val cur = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val maxPos = durationMs.takeIf { it > 0L } ?: (cur + 90_000L)
                        val seg = activeSkipSegment
                        val target = if (seg != null && !seg.isHeuristic) {
                            seg.endMs.coerceAtMost(maxPos)
                        } else {
                            (cur + 85_000L).coerceAtMost(maxPos)
                        }
                        exoPlayer.seekTo(target)
                        positionMs = target
                    },
                    onPreviousEpisode = { prevEp?.let { viewModel.playEpisode(it) } },
                    onNextEpisode = { nextEp?.let { viewModel.playEpisode(it) } },
                    onOpenQuality = { sheetMode = PlayerSheetMode.SOURCES },
                    onOpenSubtitles = { sheetMode = PlayerSheetMode.SUBTITLES },
                    onOpenAudio = { sheetMode = PlayerSheetMode.AUDIO },
                    onOpenSpeed = { sheetMode = PlayerSheetMode.SPEED },
                    onOpenEpisodes = { sheetMode = PlayerSheetMode.MORE },
                    onOpenMore = { sheetMode = PlayerSheetMode.MORE },
                    onCycleAspectRatio = {
                        resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size
                    },
                    onToggleRepeat = {
                        plugRepeatEnabled = !plugRepeatEnabled
                        exoPlayer.repeatMode = if (plugRepeatEnabled) {
                            Player.REPEAT_MODE_ONE
                        } else {
                            Player.REPEAT_MODE_OFF
                        }
                    },
                    onToggleAutoPlay = {
                        plugAutoPlayEnabled = !plugAutoPlayEnabled
                    },
                    onToggleMyList = {
                        plugInMyList = !plugInMyList
                    },
                    onLockScreen = { isControlsLocked = true },
                    onEnterPip = { enterPip(context) },
                    onInteract = { interactionNonce++ }
                )
            } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0xB8000000),
                            0.26f to Color(0x1F000000),
                            0.72f to Color(0x1F000000),
                            1f to Color(0xD0000000)
                        )
                    )
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = if (isLandscapeLayout) 22.dp else 14.dp, vertical = 12.dp)
            ) {
                val customPositions = playerCust.customIconPositions
                val playPauseCustomPos = customPositions[if (isPlaying) PlayerIconSlot.PAUSE else PlayerIconSlot.PLAY]
                    ?: customPositions[PlayerIconSlot.PLAY]
                    ?: customPositions[PlayerIconSlot.PAUSE]
                val hudDensity = LocalDensity.current
                val hudWidthPx = with(hudDensity) { maxWidth.toPx() }.coerceAtLeast(1f)
                val hudHeightPx = with(hudDensity) { maxHeight.toPx() }.coerceAtLeast(1f)
                // Top Bar
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .then(
                            if (liquid.enabled) {
                                Modifier
                                    .clip(CircleShape)
                                    .iosLiquidGlass(tokens = liquid, cornerRadius = 50.dp, elevated = true)
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            } else {
                                Modifier
                            }
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session.details.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = episodeSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Watch Party Button (with live participant / unread chat dot)
                        if (!customPositions.containsKey(PlayerIconSlot.WATCH_PARTY)) {
                            Box {
                                IconButton(onClick = {
                                    showWatchPartyDrawer = !showWatchPartyDrawer
                                    if (showWatchPartyDrawer) {
                                        sheetMode = PlayerSheetMode.NONE
                                    }
                                    interactionNonce++
                                }) {
                                    CustomPlayerSlotIcon(
                                        slot = PlayerIconSlot.WATCH_PARTY,
                                        fallbackIcon = Icons.Outlined.Group,
                                        contentDescription = "Watch Party",
                                        customization = playerCust,
                                        baseSize = 23.dp,
                                        defaultTint = if (watchParty.isInParty) colors.accent else Color.White
                                    )
                                }
                                if (watchParty.unreadChatCount > 0 || watchParty.isInParty) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = 8.dp, end = 8.dp)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (watchParty.unreadChatCount > 0) colors.accent else Color(0xFF34D399))
                                    )
                                }
                            }
                        }
                        if (!customPositions.containsKey(PlayerIconSlot.FULLSCREEN)) {
                            IconButton(onClick = {
                                resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size
                                interactionNonce++
                            }) {
                                CustomPlayerSlotIcon(
                                    slot = PlayerIconSlot.FULLSCREEN,
                                    fallbackIcon = Icons.Outlined.AspectRatio,
                                    contentDescription = "Resize Mode",
                                    customization = playerCust,
                                    baseSize = 22.dp
                                )
                            }
                        }
                        if (!customPositions.containsKey(PlayerIconSlot.PIP)) {
                            IconButton(onClick = { enterPip(context) }) {
                                CustomPlayerSlotIcon(
                                    slot = PlayerIconSlot.PIP,
                                    fallbackIcon = Icons.Outlined.PictureInPictureAlt,
                                    contentDescription = "Picture in Picture",
                                    customization = playerCust,
                                    baseSize = 22.dp
                                )
                            }
                        }
                        if (!customPositions.containsKey(PlayerIconSlot.SERVER)) {
                            IconButton(onClick = { sheetMode = PlayerSheetMode.SOURCES }) {
                                CustomPlayerSlotIcon(
                                    slot = PlayerIconSlot.SERVER,
                                    fallbackIcon = Icons.Outlined.Dns,
                                    contentDescription = "Sources",
                                    customization = playerCust,
                                    baseSize = 22.dp
                                )
                            }
                        }
                    }
                }

                // Center Transport Controls (-10s | Play/Pause or Buffering | +10s)
                if (playerError == null) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(if (isLandscapeLayout) 44.dp else 28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (playerCust.showSkipButtons && !customPositions.containsKey(PlayerIconSlot.REWIND_10)) {
                            IconButton(
                                onClick = {
                                    val targetMs = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                    exoPlayer.seekTo(targetMs)
                                    viewModel.broadcastWatchPartyPlayback(
                                        isPlaying = exoPlayer.playWhenReady,
                                        positionMs = targetMs,
                                        speed = state.playbackSpeed,
                                        force = true
                                    )
                                    interactionNonce++
                                },
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (liquid.enabled) {
                                            Modifier.iosLiquidGlass(tokens = liquid, cornerRadius = 36.dp, elevated = true)
                                        } else {
                                            Modifier
                                        }
                                    )
                            ) {
                                CustomPlayerSlotIcon(
                                    slot = PlayerIconSlot.REWIND_10,
                                    fallbackIcon = Icons.Outlined.Replay10,
                                    contentDescription = "Rewind 10s",
                                    customization = playerCust,
                                    baseSize = 34.dp
                                )
                            }
                        }

                        if (playPauseCustomPos == null) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (liquid.enabled) {
                                            Modifier.iosLiquidGlass(tokens = liquid, cornerRadius = 36.dp, elevated = true)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .clickable {
                                        val nextPlaying = !exoPlayer.isPlaying
                                        if (nextPlaying) exoPlayer.play() else exoPlayer.pause()
                                        viewModel.broadcastWatchPartyPlayback(
                                            isPlaying = nextPlaying,
                                            positionMs = exoPlayer.currentPosition,
                                            speed = state.playbackSpeed,
                                            force = true
                                        )
                                        interactionNonce++
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isBuffering) {
                                    val hudBufferingPack = plugState.activeBufferingUiPack
                                    if (hudBufferingPack != null) {
                                        PlugAnimatedBufferingOverlay(
                                            pack = hudBufferingPack,
                                            compact = true
                                        )
                                    } else {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 3.dp,
                                            modifier = Modifier.size(40.dp)
                                        )
                                    }
                                } else {
                                    CustomPlayerSlotIcon(
                                        slot = if (isPlaying) PlayerIconSlot.PAUSE else PlayerIconSlot.PLAY,
                                        fallbackIcon = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                        contentDescription = if (isPlaying) "Pause" else "Play",
                                        customization = playerCust,
                                        baseSize = 44.dp
                                    )
                                }
                            }
                        }

                        if (playerCust.showSkipButtons && !customPositions.containsKey(PlayerIconSlot.FORWARD_10)) {
                            IconButton(
                                onClick = {
                                    val targetMs = exoPlayer.currentPosition + 10_000L
                                    exoPlayer.seekTo(targetMs)
                                    viewModel.broadcastWatchPartyPlayback(
                                        isPlaying = exoPlayer.playWhenReady,
                                        positionMs = targetMs,
                                        speed = state.playbackSpeed,
                                        force = true
                                    )
                                    interactionNonce++
                                },
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (liquid.enabled) {
                                            Modifier.iosLiquidGlass(tokens = liquid, cornerRadius = 36.dp, elevated = true)
                                        } else {
                                            Modifier
                                        }
                                    )
                            ) {
                                CustomPlayerSlotIcon(
                                    slot = PlayerIconSlot.FORWARD_10,
                                    fallbackIcon = Icons.Outlined.Forward10,
                                    contentDescription = "Forward 10s",
                                    customization = playerCust,
                                    baseSize = 34.dp
                                )
                            }
                        }
                    }
                }

                // Bottom Timeline & Quick Action Row
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .then(
                            if (liquid.enabled) {
                                Modifier
                                    .clip(RoundedCornerShape(liquid.cardCornerDp))
                                    .iosLiquidGlass(tokens = liquid, cornerRadius = liquid.cardCornerDp, elevated = true)
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            } else {
                                Modifier.padding(horizontal = if (isLandscapeLayout) 8.dp else 2.dp)
                            }
                        ),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = formatTime(positionMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        CustomPlayerProgressBar(
                            progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                            customization = playerCust,
                            defaultAccent = colors.accent,
                            onSeekFraction = { frac ->
                                if (durationMs > 0L) {
                                    val targetMs = (frac * durationMs).toLong()
                                    exoPlayer.seekTo(targetMs)
                                    viewModel.broadcastWatchPartyPlayback(
                                        isPlaying = exoPlayer.playWhenReady,
                                        positionMs = targetMs,
                                        speed = state.playbackSpeed,
                                        force = true
                                    )
                                    interactionNonce++
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        val remainingLabel = if (durationMs > 0L) {
                            "-${formatTime((durationMs - positionMs).coerceAtLeast(0L))}"
                        } else {
                            "0:00"
                        }
                        Text(
                            text = remainingLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }

                    val speedLabel = if (state.playbackSpeed == 1.0f) "1×" else "${state.playbackSpeed}×"
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item(key = "act_speed") {
                            PlayerBottomAction(
                                icon = Icons.Outlined.Speed,
                                label = "Speed ($speedLabel)",
                                onClick = { sheetMode = PlayerSheetMode.SPEED }
                            )
                        }
                        item(key = "act_quality") {
                            PlayerBottomAction(
                                icon = Icons.Outlined.HighQuality,
                                label = "Quality (${session.selectedSource.extractorName} ${session.selectedSource.qualityLabel})",
                                accentSubstring = session.selectedSource.extractorName,
                                onClick = { sheetMode = PlayerSheetMode.SOURCES }
                            )
                        }
                        if (!customPositions.containsKey(PlayerIconSlot.SUBTITLES)) {
                            item(key = "act_audio_subs") {
                                PlayerBottomAction(
                                    icon = Icons.Outlined.Subtitles,
                                    label = "Audio & Subtitles",
                                    onClick = { sheetMode = PlayerSheetMode.AUDIO }
                                )
                            }
                        }
                        if (session.details.episodes.size > 1) {
                            item(key = "act_episodes") {
                                PlayerBottomAction(
                                    icon = Icons.AutoMirrored.Outlined.PlaylistPlay,
                                    label = "Episodes",
                                    onClick = { sheetMode = PlayerSheetMode.MORE }
                                )
                            }
                        }
                        if (!customPositions.containsKey(PlayerIconSlot.LOCK)) {
                            item(key = "act_lock") {
                                PlayerBottomAction(
                                    icon = Icons.Outlined.Lock,
                                    label = "Lock",
                                    onClick = { isControlsLocked = true }
                                )
                            }
                        }
                        if (nextEp != null && playerCust.showNextPrevious && !customPositions.containsKey(PlayerIconSlot.NEXT)) {
                            item(key = "act_next") {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(DrawerCardActiveBg)
                                        .border(1.dp, DrawerAmber.copy(alpha = 0.55f), RoundedCornerShape(50))
                                        .clickable { viewModel.playEpisode(nextEp) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Next Ep",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = DrawerAmber
                                    )
                                    Icon(
                                        imageVector = Icons.Outlined.SkipNext,
                                        contentDescription = "Next Episode",
                                        tint = DrawerAmber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Free-Positioned Custom Player Icons Layer (placed by dragging/tapping in Player UI Customization)
                if (customPositions.isNotEmpty() && playerError == null) {
                    @Composable
                    fun PlacedCustomControl(
                        pos: com.kestrel.domain.model.VectorPoint,
                        boxSizeDp: androidx.compose.ui.unit.Dp,
                        onClick: () -> Unit,
                        content: @Composable () -> Unit
                    ) {
                        val halfPx = with(hudDensity) { (boxSizeDp / 2f).toPx() }
                        val pxX = (pos.x * hudWidthPx - halfPx).roundToInt()
                        val pxY = (pos.y * hudHeightPx - halfPx).roundToInt()
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(pxX, pxY) }
                                .size(boxSizeDp)
                                .clip(CircleShape)
                                .then(
                                    if (liquid.enabled) {
                                        Modifier.iosLiquidGlass(tokens = liquid, cornerRadius = 36.dp, elevated = true)
                                    } else {
                                        Modifier.background(Color(0x55000000))
                                    }
                                )
                                .clickable {
                                    onClick()
                                    interactionNonce++
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            content()
                        }
                    }

                    // Play / Pause at custom coordinates
                    if (playPauseCustomPos != null) {
                        PlacedCustomControl(
                            pos = playPauseCustomPos,
                            boxSizeDp = 64.dp,
                            onClick = {
                                val nextPlaying = !exoPlayer.isPlaying
                                if (nextPlaying) exoPlayer.play() else exoPlayer.pause()
                                viewModel.broadcastWatchPartyPlayback(
                                    isPlaying = nextPlaying,
                                    positionMs = exoPlayer.currentPosition,
                                    speed = state.playbackSpeed,
                                    force = true
                                )
                            }
                        ) {
                            if (isBuffering) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(38.dp)
                                )
                            } else {
                                CustomPlayerSlotIcon(
                                    slot = if (isPlaying) PlayerIconSlot.PAUSE else PlayerIconSlot.PLAY,
                                    fallbackIcon = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    customization = playerCust,
                                    baseSize = 42.dp
                                )
                            }
                        }
                    }

                    // Rewind 10s at custom coordinates
                    customPositions[PlayerIconSlot.REWIND_10]?.takeIf { playerCust.showSkipButtons }?.let { pos ->
                        PlacedCustomControl(
                            pos = pos,
                            boxSizeDp = 52.dp,
                            onClick = {
                                val targetMs = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(targetMs)
                                viewModel.broadcastWatchPartyPlayback(
                                    isPlaying = exoPlayer.playWhenReady,
                                    positionMs = targetMs,
                                    speed = state.playbackSpeed,
                                    force = true
                                )
                            }
                        ) {
                            CustomPlayerSlotIcon(
                                slot = PlayerIconSlot.REWIND_10,
                                fallbackIcon = Icons.Outlined.Replay10,
                                contentDescription = "Rewind 10s",
                                customization = playerCust,
                                baseSize = 32.dp
                            )
                        }
                    }

                    // Forward 10s at custom coordinates
                    customPositions[PlayerIconSlot.FORWARD_10]?.takeIf { playerCust.showSkipButtons }?.let { pos ->
                        PlacedCustomControl(
                            pos = pos,
                            boxSizeDp = 52.dp,
                            onClick = {
                                val targetMs = exoPlayer.currentPosition + 10_000L
                                exoPlayer.seekTo(targetMs)
                                viewModel.broadcastWatchPartyPlayback(
                                    isPlaying = exoPlayer.playWhenReady,
                                    positionMs = targetMs,
                                    speed = state.playbackSpeed,
                                    force = true
                                )
                            }
                        ) {
                            CustomPlayerSlotIcon(
                                slot = PlayerIconSlot.FORWARD_10,
                                fallbackIcon = Icons.Outlined.Forward10,
                                contentDescription = "Forward 10s",
                                customization = playerCust,
                                baseSize = 32.dp
                            )
                        }
                    }

                    // Watch Party at custom coordinates
                    customPositions[PlayerIconSlot.WATCH_PARTY]?.let { pos ->
                        PlacedCustomControl(
                            pos = pos,
                            boxSizeDp = 46.dp,
                            onClick = {
                                showWatchPartyDrawer = !showWatchPartyDrawer
                                if (showWatchPartyDrawer) sheetMode = PlayerSheetMode.NONE
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                CustomPlayerSlotIcon(
                                    slot = PlayerIconSlot.WATCH_PARTY,
                                    fallbackIcon = Icons.Outlined.Group,
                                    contentDescription = "Watch Party",
                                    customization = playerCust,
                                    baseSize = 23.dp,
                                    defaultTint = if (watchParty.isInParty) colors.accent else Color.White
                                )
                                if (watchParty.unreadChatCount > 0 || watchParty.isInParty) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (watchParty.unreadChatCount > 0) colors.accent else Color(0xFF34D399))
                                    )
                                }
                            }
                        }
                    }

                    // Picture-in-Picture at custom coordinates
                    customPositions[PlayerIconSlot.PIP]?.let { pos ->
                        PlacedCustomControl(pos = pos, boxSizeDp = 44.dp, onClick = { enterPip(context) }) {
                            CustomPlayerSlotIcon(
                                slot = PlayerIconSlot.PIP,
                                fallbackIcon = Icons.Outlined.PictureInPictureAlt,
                                contentDescription = "Picture in Picture",
                                customization = playerCust,
                                baseSize = 22.dp
                            )
                        }
                    }

                    // Server / Sources at custom coordinates
                    customPositions[PlayerIconSlot.SERVER]?.let { pos ->
                        PlacedCustomControl(pos = pos, boxSizeDp = 44.dp, onClick = { sheetMode = PlayerSheetMode.SOURCES }) {
                            CustomPlayerSlotIcon(
                                slot = PlayerIconSlot.SERVER,
                                fallbackIcon = Icons.Outlined.Dns,
                                contentDescription = "Sources",
                                customization = playerCust,
                                baseSize = 22.dp
                            )
                        }
                    }

                    // Subtitles / Audio at custom coordinates
                    customPositions[PlayerIconSlot.SUBTITLES]?.let { pos ->
                        PlacedCustomControl(pos = pos, boxSizeDp = 44.dp, onClick = { sheetMode = PlayerSheetMode.AUDIO }) {
                            CustomPlayerSlotIcon(
                                slot = PlayerIconSlot.SUBTITLES,
                                fallbackIcon = Icons.Outlined.Subtitles,
                                contentDescription = "Audio & Subtitles",
                                customization = playerCust,
                                baseSize = 22.dp
                            )
                        }
                    }

                    // Lock Controls at custom coordinates
                    customPositions[PlayerIconSlot.LOCK]?.let { pos ->
                        PlacedCustomControl(pos = pos, boxSizeDp = 44.dp, onClick = { isControlsLocked = true }) {
                            CustomPlayerSlotIcon(
                                slot = PlayerIconSlot.LOCK,
                                fallbackIcon = Icons.Outlined.Lock,
                                contentDescription = "Lock",
                                customization = playerCust,
                                baseSize = 22.dp
                            )
                        }
                    }

                    // Fullscreen / Aspect Ratio at custom coordinates
                    customPositions[PlayerIconSlot.FULLSCREEN]?.let { pos ->
                        PlacedCustomControl(
                            pos = pos,
                            boxSizeDp = 44.dp,
                            onClick = { resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size }
                        ) {
                            CustomPlayerSlotIcon(
                                slot = PlayerIconSlot.FULLSCREEN,
                                fallbackIcon = Icons.Outlined.Fullscreen,
                                contentDescription = "Resize Mode",
                                customization = playerCust,
                                baseSize = 22.dp
                            )
                        }
                    }

                    // Next Episode at custom coordinates
                    customPositions[PlayerIconSlot.NEXT]?.takeIf { playerCust.showNextPrevious && nextEp != null }?.let { pos ->
                        PlacedCustomControl(pos = pos, boxSizeDp = 44.dp, onClick = { viewModel.playEpisode(nextEp!!) }) {
                            CustomPlayerSlotIcon(
                                slot = PlayerIconSlot.NEXT,
                                fallbackIcon = Icons.Outlined.SkipNext,
                                contentDescription = "Next Episode",
                                customization = playerCust,
                                baseSize = 22.dp
                            )
                        }
                    }

                    // Previous Episode at custom coordinates
                    customPositions[PlayerIconSlot.PREVIOUS]?.takeIf { playerCust.showNextPrevious && prevEp != null }?.let { pos ->
                        PlacedCustomControl(pos = pos, boxSizeDp = 44.dp, onClick = { viewModel.playEpisode(prevEp!!) }) {
                            CustomPlayerSlotIcon(
                                slot = PlayerIconSlot.PREVIOUS,
                                fallbackIcon = Icons.Outlined.SkipPrevious,
                                contentDescription = "Previous Episode",
                                customization = playerCust,
                                baseSize = 22.dp
                            )
                        }
                    }

                    // More Options at custom coordinates
                    customPositions[PlayerIconSlot.MORE]?.let { pos ->
                        PlacedCustomControl(pos = pos, boxSizeDp = 44.dp, onClick = { sheetMode = PlayerSheetMode.MORE }) {
                            CustomPlayerSlotIcon(
                                slot = PlayerIconSlot.MORE,
                                fallbackIcon = Icons.Outlined.MoreVert,
                                contentDescription = "More Options",
                                customization = playerCust,
                                baseSize = 22.dp
                            )
                        }
                    }

                    // Settings at custom coordinates
                    customPositions[PlayerIconSlot.SETTINGS]?.let { pos ->
                        PlacedCustomControl(pos = pos, boxSizeDp = 44.dp, onClick = { sheetMode = PlayerSheetMode.SPEED }) {
                            CustomPlayerSlotIcon(
                                slot = PlayerIconSlot.SETTINGS,
                                fallbackIcon = Icons.Outlined.Settings,
                                contentDescription = "Player Settings",
                                customization = playerCust,
                                baseSize = 22.dp
                            )
                        }
                    }

                    // Cast at custom coordinates
                    customPositions[PlayerIconSlot.CAST]?.let { pos ->
                        PlacedCustomControl(pos = pos, boxSizeDp = 44.dp, onClick = { sheetMode = PlayerSheetMode.SOURCES }) {
                            CustomPlayerSlotIcon(
                                slot = PlayerIconSlot.CAST,
                                fallbackIcon = Icons.Outlined.Cast,
                                contentDescription = "Cast / Sources",
                                customization = playerCust,
                                baseSize = 22.dp
                            )
                        }
                    }

                    // Mute toggle at custom coordinates
                    customPositions[PlayerIconSlot.MUTE]?.let { pos ->
                        PlacedCustomControl(
                            pos = pos,
                            boxSizeDp = 44.dp,
                            onClick = { exoPlayer.volume = if (exoPlayer.volume > 0f) 0f else 1f }
                        ) {
                            CustomPlayerSlotIcon(
                                slot = PlayerIconSlot.MUTE,
                                fallbackIcon = Icons.Outlined.VolumeOff,
                                contentDescription = "Mute Toggle",
                                customization = playerCust,
                                baseSize = 22.dp
                            )
                        }
                    }
                }
            }
            }
        }

        // Watch Party Right-Side Drawer (Party Code, 8 Seats, Host Controls & Real-Time Chat)
        AnimatedVisibility(
            visible = showWatchPartyDrawer && !isTvLayout,
            enter = fadeIn() + slideInHorizontally { it },
            exit = fadeOut() + slideOutHorizontally { it },
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x55000000))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { showWatchPartyDrawer = false }
                )
                WatchPartySidePanel(
                    state = watchParty,
                    onClose = { showWatchPartyDrawer = false },
                    onCreateParty = { roomName, isPublic ->
                        viewModel.startWatchParty(
                            currentPositionMs = exoPlayer.currentPosition,
                            isPlaying = exoPlayer.playWhenReady,
                            roomName = roomName,
                            isPublic = isPublic
                        )
                    },
                    onJoinParty = { code -> viewModel.joinWatchParty(code) },
                    onLeaveParty = { viewModel.leaveWatchParty() },
                    onToggleHostOnlyControl = viewModel::setWatchPartyHostOnlyControl,
                    onToggleShareMyStream = viewModel::setWatchPartyShareStream,
                    onApplySharedStream = { shared ->
                        viewModel.applyHostSharedStream(shared, exoPlayer.currentPosition)
                    },
                    onSendChat = viewModel::sendWatchPartyChat,
                    onOpenedChatTab = viewModel::clearWatchPartyUnreadChat,
                    onRefreshPublicRooms = viewModel::refreshPublicWatchParties,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxWidth(if (isLandscapeLayout) 0.48f else 0.88f)
                )
            }
        }

        // Landscape Right-Side Docked Panel Drawer (matches Nuvio/Cinema side drawer UI)
        AnimatedVisibility(
            visible = sheetMode != PlayerSheetMode.NONE && isLandscapeLayout,
            enter = fadeIn() + slideInHorizontally { it / 2 },
            exit = fadeOut() + slideOutHorizontally { it / 2 }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x55000000))
            ) {
                // Left ~42% video preview + title + mini progress bar
                Box(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { sheetMode = PlayerSheetMode.NONE }
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.align(Alignment.TopStart),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White
                            )
                        }
                        IconButton(onClick = { sheetMode = PlayerSheetMode.NONE }) {
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowDown,
                                contentDescription = "Hide Drawer",
                                tint = Color.White
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = session.details.title,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = DrawerInkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildAnnotatedString {
                                append(session.selectedSource.extractorName)
                                append("  ")
                                withStyle(SpanStyle(color = DrawerAmber, fontWeight = FontWeight.SemiBold)) {
                                    append(session.selectedSource.qualityLabel)
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = DrawerInkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val progress = if (durationMs > 0L) {
                            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.16f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress.coerceAtLeast(0.06f))
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.65f))
                            )
                        }
                    }
                }

                // Right ~58% Docked Drawer with pill tabs
                Column(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp))
                        .then(
                            if (liquid.enabled) {
                                Modifier
                                    .padding(10.dp)
                                    .clip(RoundedCornerShape(liquid.cardCornerDp))
                                    .iosLiquidGlass(tokens = liquid, cornerRadius = liquid.cardCornerDp, elevated = true)
                            } else {
                                Modifier
                                    .background(DrawerPanelBg)
                                    .border(
                                        width = 1.dp,
                                        color = Color.White.copy(alpha = 0.08f),
                                        shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
                                    )
                            }
                        )
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Top pill tabs: Sources | Quality | Audio | Subtitles | Speed | More
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(DrawerPillTrackBg)
                            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(18.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(DrawerTabs, key = { it.name }) { tab ->
                            val selected = sheetMode == tab
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) DrawerPillSelectedBg else Color.Transparent)
                                    .clickable { sheetMode = tab }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tab.tabTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) DrawerInkPrimary else DrawerInkSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        PlayerDrawerContent(
                            mode = sheetMode,
                            session = session,
                            currentTracks = currentTracks,
                            playbackSpeed = state.playbackSpeed,
                            hasCustomAudioOverride = hasCustomAudioOverride,
                            resizeLabel = resizeLabels[resizeModeIndex],
                            onSelectSource = { src ->
                                viewModel.selectStreamSource(src, exoPlayer.currentPosition)
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onResetAudioDefault = {
                                hasCustomAudioOverride = false
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                    .build()
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onSelectAudio = { opt ->
                                val group = currentTracks.groups.getOrNull(opt.groupIndex)
                                if (group != null) {
                                    hasCustomAudioOverride = true
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, opt.trackIndex))
                                        .build()
                                }
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onDisableSubtitles = {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                    .build()
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onSelectSubtitle = { opt ->
                                val group = currentTracks.groups.getOrNull(opt.groupIndex)
                                if (group != null) {
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, opt.trackIndex))
                                        .build()
                                }
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onSelectSpeed = { spd ->
                                viewModel.setPlaybackSpeed(spd)
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onSelectEpisode = { ep ->
                                viewModel.playEpisode(ep)
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onCycleResize = {
                                resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size
                            },
                            onReload = {
                                retryCounter++
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onEnterPip = {
                                sheetMode = PlayerSheetMode.NONE
                                enterPip(context)
                            }
                        )
                    }
                }
            }
        }

        // Portrait / Adaptive ModalBottomSheet fallback
        if (sheetMode != PlayerSheetMode.NONE && !isLandscapeLayout) {
            ModalBottomSheet(
                onDismissRequest = { sheetMode = PlayerSheetMode.NONE },
                containerColor = DrawerPanelBg
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(DrawerPillTrackBg)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(DrawerTabs, key = { "sheet_${it.name}" }) { tab ->
                            val selected = sheetMode == tab
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) DrawerPillSelectedBg else Color.Transparent)
                                    .clickable { sheetMode = tab }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = tab.tabTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) DrawerInkPrimary else DrawerInkSecondary
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        PlayerDrawerContent(
                            mode = sheetMode,
                            session = session,
                            currentTracks = currentTracks,
                            playbackSpeed = state.playbackSpeed,
                            hasCustomAudioOverride = hasCustomAudioOverride,
                            resizeLabel = resizeLabels[resizeModeIndex],
                            onSelectSource = { src ->
                                viewModel.selectStreamSource(src, exoPlayer.currentPosition)
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onResetAudioDefault = {
                                hasCustomAudioOverride = false
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                    .build()
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onSelectAudio = { opt ->
                                val group = currentTracks.groups.getOrNull(opt.groupIndex)
                                if (group != null) {
                                    hasCustomAudioOverride = true
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, opt.trackIndex))
                                        .build()
                                }
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onDisableSubtitles = {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                    .build()
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onSelectSubtitle = { opt ->
                                val group = currentTracks.groups.getOrNull(opt.groupIndex)
                                if (group != null) {
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, opt.trackIndex))
                                        .build()
                                }
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onSelectSpeed = { spd ->
                                viewModel.setPlaybackSpeed(spd)
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onSelectEpisode = { ep ->
                                viewModel.playEpisode(ep)
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onCycleResize = {
                                resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size
                            },
                            onReload = {
                                retryCounter++
                                sheetMode = PlayerSheetMode.NONE
                            },
                            onEnterPip = {
                                sheetMode = PlayerSheetMode.NONE
                                enterPip(context)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EdgeVerticalMeter(
    icon: ImageVector,
    level: Float,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
        Box(
            modifier = Modifier
                .width(5.dp)
                .height(110.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.24f)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(level.coerceIn(0.05f, 1f))
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
            )
        }
    }
}

@Composable
private fun PlayerBottomAction(
    icon: ImageVector,
    label: String,
    accentSubstring: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White.copy(alpha = 0.90f),
            modifier = Modifier.size(18.dp)
        )
        val text = if (!accentSubstring.isNullOrBlank() && label.contains(accentSubstring)) {
            val idx = label.indexOf(accentSubstring)
            buildAnnotatedString {
                append(label.substring(0, idx))
                withStyle(SpanStyle(color = DrawerAmber, fontWeight = FontWeight.SemiBold)) {
                    append(accentSubstring)
                }
                append(label.substring(idx + accentSubstring.length))
            }
        } else {
            buildAnnotatedString { append(label) }
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 1
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerDrawerContent(
    mode: PlayerSheetMode,
    session: PlaybackSession,
    currentTracks: Tracks,
    playbackSpeed: Float,
    hasCustomAudioOverride: Boolean,
    resizeLabel: String,
    onSelectSource: (StreamSource) -> Unit,
    onResetAudioDefault: () -> Unit,
    onSelectAudio: (TrackOption) -> Unit,
    onDisableSubtitles: () -> Unit,
    onSelectSubtitle: (TrackOption) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectEpisode: (com.kestrel.domain.model.Episode) -> Unit,
    onCycleResize: () -> Unit,
    onReload: () -> Unit,
    onEnterPip: () -> Unit
) {
    when (mode) {
        PlayerSheetMode.SOURCES -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                item(key = "hdr_sources") {
                    DrawerSectionLabel("IN YOUR ORDER (${session.links.streams.size})")
                }
                itemsIndexed(
                    items = session.links.streams,
                    key = { idx, src -> "${idx}_${src.id}" }
                ) { idx, src ->
                    val active = src.id == session.selectedSource.id
                    val meta = remember(src, session.selectedEpisode) {
                        AuthenticServerMetadataParser.parse(src, session.selectedEpisode)
                    }
                    val headline = buildList {
                        add(meta.releaseTitle)
                        if (!meta.resolutionBadge.isNullOrBlank()) add(meta.resolutionBadge!!)
                    }.joinToString(" • ")
                    val detailsLine = buildList {
                        if (meta.providerName.isNotBlank()) add(meta.providerName)
                        if (!meta.sizeLabel.isNullOrBlank()) add(meta.sizeLabel!!)
                        meta.codecAndContainerTags.forEach { add(it) }
                        if (!meta.languageOrAudioLabel.isNullOrBlank()) add(meta.languageOrAudioLabel!!)
                        if (!meta.subtitleLabel.isNullOrBlank()) add(meta.subtitleLabel!!)
                    }.joinToString(" • ")
                    DrawerSelectableCard(
                        selected = active,
                        onClick = { onSelectSource(src) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = DrawerAmber,
                                modifier = Modifier.width(24.dp)
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = headline,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DrawerInkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (detailsLine.isNotEmpty()) {
                                    Text(
                                        text = detailsLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DrawerInkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (active) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = "Selected",
                                    tint = DrawerAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        PlayerSheetMode.QUALITY -> {
            val rankedStreams = remember(session.links.streams) {
                session.links.streams.sortedByDescending { it.qualityScore }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                item(key = "hdr_quality") {
                    DrawerSectionLabel("AVAILABLE QUALITIES")
                }
                itemsIndexed(
                    items = rankedStreams,
                    key = { idx, src -> "q_${idx}_${src.id}" }
                ) { _, src ->
                    val active = src.id == session.selectedSource.id
                    val meta = remember(src, session.selectedEpisode) {
                        AuthenticServerMetadataParser.parse(src, session.selectedEpisode)
                    }
                    DrawerSelectableCard(
                        selected = active,
                        onClick = { onSelectSource(src) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = meta.resolutionBadge ?: meta.primaryLabel,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DrawerInkPrimary
                                )
                                Text(
                                    text = buildList {
                                        add(meta.releaseTitle)
                                        if (meta.providerName.isNotBlank()) add(meta.providerName)
                                    }.joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DrawerInkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (meta.codecAndContainerTags.isNotEmpty()) {
                                    Text(
                                        text = meta.codecAndContainerTags.first(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = DrawerAmber
                                    )
                                }
                                if (active) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = DrawerAmber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        PlayerSheetMode.AUDIO -> {
            val audioTracks = extractTracks(currentTracks, C.TRACK_TYPE_AUDIO)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                item(key = "hdr_audio") {
                    DrawerSectionLabel("THIS STREAM")
                }
                item(key = "audio_default") {
                    DrawerSelectableCard(
                        selected = !hasCustomAudioOverride,
                        onClick = onResetAudioDefault
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Default (adaptive)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = DrawerInkPrimary
                                )
                                Text(
                                    text = "Use the track this stream marks as default",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DrawerInkSecondary
                                )
                            }
                            if (!hasCustomAudioOverride) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = "Selected",
                                    tint = DrawerAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                if (audioTracks.isEmpty()) {
                    item(key = "audio_empty") {
                        Text(
                            text = "No alternate audio tracks reported for this stream.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = DrawerInkSecondary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                } else {
                    itemsIndexed(audioTracks, key = { idx, track -> "audio_${track.id}_$idx" }) { _, track ->
                        val active = hasCustomAudioOverride && track.isSelected
                        DrawerSelectableCard(
                            selected = active,
                            onClick = { onSelectAudio(track) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = track.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = DrawerInkPrimary
                                    )
                                    if (!track.subLabel.isNullOrBlank()) {
                                        Text(
                                            text = track.subLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DrawerInkSecondary
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (!track.channelTag.isNullOrBlank()) {
                                        Text(
                                            text = track.channelTag,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = DrawerAmber
                                        )
                                    }
                                    if (active) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = "Selected",
                                            tint = DrawerAmber,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        PlayerSheetMode.SUBTITLES -> {
            val textTracks = extractTracks(currentTracks, C.TRACK_TYPE_TEXT)
            val anySelected = textTracks.any { it.isSelected }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                item(key = "hdr_subs") {
                    DrawerSectionLabel("THIS STREAM")
                }
                item(key = "sub_off") {
                    DrawerSelectableCard(
                        selected = !anySelected,
                        onClick = onDisableSubtitles
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Off",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = DrawerInkPrimary
                            )
                            if (!anySelected) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = "Selected",
                                    tint = DrawerAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                if (textTracks.isEmpty()) {
                    item(key = "subs_empty") {
                        Text(
                            text = "No subtitle tracks reported for this stream.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = DrawerInkSecondary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                } else {
                    itemsIndexed(textTracks, key = { idx, track -> "text_${track.id}_$idx" }) { _, track ->
                        DrawerSelectableCard(
                            selected = track.isSelected,
                            onClick = { onSelectSubtitle(track) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = track.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = DrawerInkPrimary
                                    )
                                    if (!track.subLabel.isNullOrBlank()) {
                                        Text(
                                            text = track.subLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DrawerInkSecondary
                                        )
                                    }
                                }
                                if (track.isSelected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = DrawerAmber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        PlayerSheetMode.SPEED -> {
            val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                item(key = "hdr_speed") {
                    DrawerSectionLabel("PLAYBACK SPEED")
                }
                items(speeds, key = { it.toString() }) { spd ->
                    val active = spd == playbackSpeed
                    DrawerSelectableCard(
                        selected = active,
                        onClick = { onSelectSpeed(spd) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (spd == 1.0f) "1.0× (Normal)" else "${spd}×",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = DrawerInkPrimary
                            )
                            if (active) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = "Selected",
                                    tint = DrawerAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        PlayerSheetMode.MORE -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                item(key = "hdr_tools") {
                    DrawerSectionLabel("PLAYER TOOLS")
                }
                item(key = "tool_resize") {
                    DrawerSelectableCard(selected = false, onClick = onCycleResize) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AspectRatio,
                                    contentDescription = null,
                                    tint = DrawerInkPrimary
                                )
                                Text(
                                    text = "Aspect Ratio",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = DrawerInkPrimary
                                )
                            }
                            Text(
                                text = resizeLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = DrawerAmber
                            )
                        }
                    }
                }
                item(key = "tool_reload") {
                    DrawerSelectableCard(selected = false, onClick = onReload) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                tint = DrawerInkPrimary
                            )
                            Text(
                                text = "Reload Current Stream",
                                style = MaterialTheme.typography.titleMedium,
                                color = DrawerInkPrimary
                            )
                        }
                    }
                }
                item(key = "tool_pip") {
                    DrawerSelectableCard(selected = false, onClick = onEnterPip) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PictureInPictureAlt,
                                contentDescription = null,
                                tint = DrawerInkPrimary
                            )
                            Text(
                                text = "Picture-in-Picture",
                                style = MaterialTheme.typography.titleMedium,
                                color = DrawerInkPrimary
                            )
                        }
                    }
                }

                if (session.details.episodes.isNotEmpty()) {
                    item(key = "hdr_episodes") {
                        Spacer(modifier = Modifier.height(6.dp))
                        DrawerSectionLabel("EPISODES (${session.details.episodes.size})")
                    }
                    itemsIndexed(session.details.episodes, key = { idx, ep -> "player_ep_${ep.id}_$idx" }) { _, ep ->
                        val active = ep.id == session.selectedEpisode?.id
                        DrawerSelectableCard(
                            selected = active,
                            onClick = { onSelectEpisode(ep) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    val prefix = if (ep.season != null && ep.episodeNumber != null) {
                                        "S${ep.season} · E${ep.episodeNumber}"
                                    } else {
                                        "Episode"
                                    }
                                    Text(
                                        text = "$prefix — ${ep.name}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = DrawerInkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (active) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Playing",
                                        tint = DrawerAmber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        PlayerSheetMode.NONE -> Unit
    }
}

@Composable
private fun DrawerSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        color = DrawerInkSecondary,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
    )
}

@Composable
private fun DrawerSelectableCard(
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val bg = if (selected) DrawerCardActiveBg else DrawerCardIdleBg
    val stroke = if (selected) DrawerAmber.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.05f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, stroke, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        content()
    }
}

@OptIn(UnstableApi::class)
private fun extractTracks(tracks: Tracks, trackType: Int): List<TrackOption> {
    val out = mutableListOf<TrackOption>()
    tracks.groups.forEachIndexed { gIdx, group ->
        if (group.type == trackType) {
            for (tIdx in 0 until group.length) {
                val fmt = group.getTrackFormat(tIdx)
                val langName = fmt.language
                    ?.takeIf { it.isNotBlank() && it != "und" }
                    ?.let { code ->
                        Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)
                            .takeIf { it.isNotBlank() } ?: code.uppercase(Locale.US)
                    }
                val label = fmt.label?.takeIf { it.isNotBlank() }
                    ?: langName
                    ?: "Track ${out.size + 1}"
                val subLabel = when {
                    fmt.label != null && langName != null && !fmt.label.equals(langName, ignoreCase = true) ->
                        "${langName} (${fmt.language})"
                    fmt.language != null -> "track${tIdx}:${fmt.language}"
                    else -> null
                }
                val channelTag = if (trackType == C.TRACK_TYPE_AUDIO) {
                    when (fmt.channelCount) {
                        1 -> "Mono"
                        2 -> "Stereo"
                        6 -> "5.1"
                        8 -> "7.1"
                        else -> if (fmt.channelCount > 0) "${fmt.channelCount}ch" else null
                    }
                } else {
                    null
                }
                out.add(
                    TrackOption(
                        id = "$gIdx:$tIdx",
                        label = label,
                        groupIndex = gIdx,
                        trackIndex = tIdx,
                        isSelected = group.isTrackSelected(tIdx),
                        subLabel = subLabel,
                        channelTag = channelTag
                    )
                )
            }
        }
    }
    return out
}

private fun extractVideoQualityTracks(tracks: Tracks): List<TrackOption> {
    val ranked = mutableListOf<Pair<TrackOption, Long>>()
    tracks.groups.forEachIndexed { gIdx, group ->
        if (group.type != C.TRACK_TYPE_VIDEO) return@forEachIndexed
        for (tIdx in 0 until group.length) {
            if (!group.isTrackSupported(tIdx, true)) continue
            val fmt = group.getTrackFormat(tIdx)
            if (fmt.height <= 0) continue
            val fps = if (fmt.frameRate > 0f) fmt.frameRate.toInt() else 0
            val label = if (fps >= 50) "${fmt.height}p ${fps}fps" else "${fmt.height}p"
            val bitrate = fmt.bitrate.takeIf { it > 0 } ?: fmt.averageBitrate.takeIf { it > 0 } ?: 0
            val mbps = if (bitrate > 0) String.format(Locale.US, "%.1f Mbps", bitrate / 1_000_000f) else null
            val mime = fmt.sampleMimeType.orEmpty().lowercase(Locale.US)
            val codec = when {
                mime.contains("dolby-vision") -> "Dolby Vision"
                mime.contains("av01") || mime.contains("av1") -> "AV1"
                mime.contains("hevc") || mime.contains("h265") -> "HEVC"
                mime.contains("avc") || mime.contains("h264") -> "H.264"
                mime.contains("vp9") -> "VP9"
                mime.contains("vp8") -> "VP8"
                else -> null
            }
            val subLabel = listOfNotNull(mbps, codec).joinToString(" | ").ifBlank { null }
            val resolution = if (fmt.width > 0) "${fmt.width}x${fmt.height}" else null
            val option = TrackOption(
                id = "$gIdx:$tIdx",
                label = label,
                groupIndex = gIdx,
                trackIndex = tIdx,
                isSelected = group.isTrackSelected(tIdx),
                subLabel = subLabel,
                channelTag = resolution
            )
            ranked.add(option to (fmt.height.toLong() * 1_000_000_000L + bitrate.toLong()))
        }
    }
    return ranked.sortedByDescending { it.second }.map { it.first }
}

private fun inferStreamMime(src: StreamSource): String? {
    val lower = src.url.lowercase()
    return when {
        src.format == StreamFormat.HLS || ".m3u8" in lower || "/hls/" in lower || "m3u8" in lower ->
            MimeTypes.APPLICATION_M3U8
        src.format == StreamFormat.DASH || ".mpd" in lower ->
            MimeTypes.APPLICATION_MPD
        else -> null
    }
}

private fun inferSubtitleMime(sub: SubtitleTrack): String =
    sub.mimeType?.takeIf { it.isNotBlank() } ?: when {
        sub.url.contains(".srt", ignoreCase = true) -> MimeTypes.APPLICATION_SUBRIP
        sub.url.contains(".ass", ignoreCase = true) || sub.url.contains(".ssa", ignoreCase = true) -> MimeTypes.TEXT_SSA
        else -> MimeTypes.TEXT_VTT
    }

private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

private fun enterPip(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val activity = context.findActivity() ?: return
    val params = PictureInPictureParams.Builder()
        .setAspectRatio(Rational(16, 9))
        .build()
    runCatching { activity.enterPictureInPictureMode(params) }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
