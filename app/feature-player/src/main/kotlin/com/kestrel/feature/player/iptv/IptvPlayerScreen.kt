// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player.iptv

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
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
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.WithoutPlatformOverscroll
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.AppDeviceMode
import com.kestrel.domain.model.IptvChannel
import kotlinx.coroutines.delay

private enum class DrawerTab {
    CHANNELS,
    GUIDE
}

private const val IPTV_DEFAULT_UA =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(UnstableApi::class)
@Composable
fun IptvPlayerScreen(
    initialChannelId: String,
    viewModel: IptvViewModel,
    appDeviceMode: AppDeviceMode = AppDeviceMode.AUTO,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val colors = KestrelTheme.colors
    val isTv = rememberIsTvLayout(appDeviceMode)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val config = LocalConfiguration.current
    val isLandscape = config.screenWidthDp >= config.screenHeightDp

    var activeChannelId by remember(initialChannelId) { mutableStateOf(initialChannelId) }
    val activeChannel = remember(activeChannelId, state.visibleChannels, state.allChannelsForManage) {
        viewModel.findChannelById(activeChannelId)
    }

    var drawerVisible by remember { mutableStateOf(false) }
    var drawerTab by remember { mutableStateOf(DrawerTab.CHANNELS) }
    var selectedDrawerGroup by remember(activeChannel?.groupTitle) {
        mutableStateOf(activeChannel?.groupTitle ?: RECENT_GROUP_KEY)
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedPosMs by remember { mutableLongStateOf(0L) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var playbackSpeed by remember { mutableFloatStateOf(1f) }
    var showTracksDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var retryCounter by remember { mutableIntStateOf(0) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }

    // Keep immersive landscape & screen awake during IPTV playback
    DisposableEffect(context, isTv) {
        val activity = context.findActivity()
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (activity != null) {
            if (!isTv) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        onDispose {
            if (activity != null) {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (!isTv) {
                    activity.requestedOrientation = prevOrientation
                }
                WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler(enabled = drawerVisible || isLocked) {
        when {
            isLocked -> controlsVisible = true
            drawerVisible -> drawerVisible = false
        }
    }

    val trackSelector = remember {
        DefaultTrackSelector(context).apply {
            parameters = buildUponParameters()
                .setExceedAudioConstraintsIfNecessary(true)
                .setExceedRendererCapabilitiesIfNecessary(true)
                .setAllowAudioMixedMimeTypeAdaptiveness(true)
                .setAllowAudioMixedSampleRateAdaptiveness(true)
                .build()
        }
    }

    val okHttpFactory = remember(viewModel.okHttpClient) {
        OkHttpDataSource.Factory(viewModel.okHttpClient)
            .setUserAgent(IPTV_DEFAULT_UA)
    }

    val exoPlayer = remember {
        val renderers = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
            .setEnableDecoderFallback(true)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(10_000, 35_000, 1_500, 3_000)
            .build()
        val audioAttrs = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build()

        ExoPlayer.Builder(context, renderers)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(okHttpFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, true)
            .build()
            .apply {
                volume = 1f
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    playerError = null
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playerError = error.localizedMessage ?: "Stream unavailable or offline"
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Load or zap channel cleanly on the single ExoPlayer instance
    LaunchedEffect(activeChannel?.id, retryCounter) {
        val channel = activeChannel ?: return@LaunchedEffect
        viewModel.recordRecentlyWatched(channel.id)
        playerError = null
        isBuffering = true

        val headers = buildMap {
            channel.referrer?.takeIf { it.isNotBlank() }?.let { put("Referer", it) }
        }
        okHttpFactory.setUserAgent(channel.userAgent?.takeIf { it.isNotBlank() } ?: IPTV_DEFAULT_UA)
        okHttpFactory.setDefaultRequestProperties(headers)

        val lowerUrl = channel.streamUrl.lowercase()
        val mime = when {
            ".m3u8" in lowerUrl -> MimeTypes.APPLICATION_M3U8
            ".mpd" in lowerUrl -> MimeTypes.APPLICATION_MPD
            else -> null
        }
        val itemBuilder = MediaItem.Builder().setUri(channel.streamUrl)
        if (mime != null) itemBuilder.setMimeType(mime)
        exoPlayer.setMediaItem(itemBuilder.build())
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(playbackSpeed) {
        exoPlayer.setPlaybackSpeed(playbackSpeed)
    }

    // Poll playback position cleanly
    LaunchedEffect(exoPlayer, activeChannel?.id) {
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            bufferedPosMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            delay(500L)
        }
    }

    // Auto-hide HUD after 4.5s unless drawer is open
    LaunchedEffect(controlsVisible, drawerVisible, isPlaying, isLocked) {
        if (controlsVisible && !drawerVisible && isPlaying && !isLocked) {
            delay(4_500L)
            controlsVisible = false
        }
    }

    val zapToChannel: (IptvChannel) -> Unit = { ch ->
        activeChannelId = ch.id
        controlsVisible = true
    }

    val zapNext: () -> Unit = {
        val current = activeChannel
        if (current != null) {
            viewModel.nextChannelAfter(current.id)?.let(zapToChannel)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) {
                    when (ev.key) {
                        Key.ChannelUp, Key.PageUp -> {
                            zapNext()
                            true
                        }
                        Key.DirectionRight -> {
                            if (!drawerVisible && !controlsVisible) {
                                drawerVisible = true
                                true
                            } else false
                        }
                        Key.Menu, Key.Info -> {
                            controlsVisible = true
                            drawerVisible = !drawerVisible
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (drawerVisible) {
                    drawerVisible = false
                } else {
                    controlsVisible = !controlsVisible
                }
            }
    ) {
        // Fullscreen ExoPlayer Video Surface
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = exoPlayer
                    this.resizeMode = resizeMode
                    setKeepContentOnPlayerReset(true)
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) view.player = exoPlayer
                if (view.resizeMode != resizeMode) view.resizeMode = resizeMode
            },
            modifier = Modifier.fillMaxSize()
        )

        // Buffering Spinner
        if (isBuffering && playerError == null) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 3.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(46.dp)
            )
        }

        // Error overlay with Retry
        if (playerError != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xD914161A))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = Color(0xFFFF6B6B),
                    modifier = Modifier.size(34.dp)
                )
                Text(
                    text = playerError ?: "Channel stream offline",
                    color = Color.White,
                    fontSize = 14.sp,
                    maxLines = 2
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = { retryCounter++ }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, tint = colors.accent)
                        Spacer(Modifier.width(6.dp))
                        Text("Retry", color = colors.accent, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { drawerVisible = true }) {
                        Text("Switch Channel", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Lock-only indicator when screen lock is enabled
        AnimatedVisibility(
            visible = isLocked && controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xB8101216))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                    .clickable { isLocked = false }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Outlined.LockOpen, contentDescription = "Unlock", tint = Color.White, modifier = Modifier.size(18.dp))
                Text("Unlock", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Main Player HUD (Screenshot 4)
        AnimatedVisibility(
            visible = controlsVisible && !isLocked && !drawerVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.45f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.65f)
                            )
                        )
                    )
            ) {
                // Top-Right Controls: Switch Channels | Group/Audio | Lock | Back <-
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { drawerVisible = true }) {
                        Icon(
                            imageVector = Icons.Outlined.SwapHoriz,
                            contentDescription = "Channels drawer",
                            tint = Color.White
                        )
                    }
                    IconButton(onClick = { showTracksDialog = true }) {
                        Icon(
                            imageVector = Icons.Outlined.PeopleOutline,
                            contentDescription = "Streams and tracks",
                            tint = Color.White
                        )
                    }
                    IconButton(onClick = { isLocked = true }) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = "Lock controls",
                            tint = Color.White
                        )
                    }
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                }

                // Center Controls: -10s | Play/Pause | +10s
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(42.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                        },
                        modifier = Modifier.size(54.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Replay10,
                            contentDescription = "Rewind 10s",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        },
                        modifier = Modifier.size(66.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(48.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            val target = exoPlayer.currentPosition + 10_000L
                            val clamped = if (durationMs > 0L) target.coerceAtMost(durationMs) else target
                            exoPlayer.seekTo(clamped)
                        },
                        modifier = Modifier.size(54.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Forward10,
                            contentDescription = "Forward 10s",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                // Right-Edge "Channels" pill (Screenshot 4)
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 18.dp)
                        .clip(CircleShape)
                        .background(Color(0x99121418))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                        .then(
                            if (isTv) {
                                Modifier.tvFocusable(
                                    shape = CircleShape,
                                    focusedBorderColor = Color.White,
                                    focusedBackground = Color.White.copy(alpha = 0.22f),
                                    unfocusedBackground = Color.Transparent,
                                    onClick = { drawerVisible = true }
                                )
                            } else {
                                Modifier.clickable { drawerVisible = true }
                            }
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LiveTv,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Channels",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Bottom Bar: Title, Progress/Live Slider, Bottom Utility Icons + Timestamp
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = activeChannel?.name ?: "Live Channel",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    val isLiveStream = durationMs <= 0L || exoPlayer.isCurrentMediaItemLive
                    val sliderValue = if (!isLiveStream && durationMs > 0L) {
                        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        1f
                    }
                    Slider(
                        value = sliderValue,
                        onValueChange = { fraction ->
                            if (!isLiveStream && durationMs > 0L) {
                                exoPlayer.seekTo((fraction * durationMs).toLong())
                            }
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(onClick = { showTracksDialog = true }) {
                                Icon(Icons.Outlined.ClosedCaption, contentDescription = "Subtitles", tint = Color.White)
                            }
                            IconButton(onClick = { showTracksDialog = true }) {
                                Icon(Icons.Outlined.Audiotrack, contentDescription = "Audio track", tint = Color.White)
                            }
                            IconButton(onClick = { retryCounter++ }) {
                                Icon(Icons.Outlined.Dns, contentDescription = "Reload stream", tint = Color.White)
                            }
                            IconButton(onClick = { showSpeedDialog = true }) {
                                Icon(Icons.Outlined.Speed, contentDescription = "Playback speed", tint = Color.White)
                            }
                            IconButton(
                                onClick = {
                                    resizeMode = when (resizeMode) {
                                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    }
                                }
                            ) {
                                Icon(Icons.Outlined.AspectRatio, contentDescription = "Resize video", tint = Color.White)
                            }
                            IconButton(onClick = zapNext) {
                                Icon(Icons.Outlined.ChevronRight, contentDescription = "Next channel", tint = Color.White)
                            }
                        }

                        val timeText = if (isLiveStream) {
                            "${formatDurationMs(positionMs)} / LIVE"
                        } else {
                            "${formatDurationMs(positionMs)} / ${formatDurationMs(durationMs)}"
                        }
                        Text(
                            text = timeText,
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Right-Side Translucent Overlay Drawer (Screenshots 5 & 6)
        AnimatedVisibility(
            visible = drawerVisible,
            enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            val drawerWidthModifier = if (isLandscape || isTv) {
                Modifier.fillMaxWidth(0.46f).widthIn(min = 320.dp, max = 470.dp)
            } else {
                Modifier.fillMaxWidth(0.86f)
            }

            Column(
                modifier = drawerWidthModifier
                    .fillMaxHeight()
                    .background(
                        Color(0xDD101115),
                        shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
                    )
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Top Group Filter Pills + Circular Close "X"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item(key = "pill_recent") {
                            DrawerGroupPill(
                                label = "Recently watched",
                                selected = selectedDrawerGroup == RECENT_GROUP_KEY,
                                onClick = { selectedDrawerGroup = RECENT_GROUP_KEY }
                            )
                        }
                        items(state.groups, key = { "pill_${it.originalName}" }) { grp ->
                            DrawerGroupPill(
                                label = grp.displayName,
                                selected = selectedDrawerGroup == grp.originalName,
                                onClick = { selectedDrawerGroup = grp.originalName }
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                            .clickable { drawerVisible = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close drawer",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Segmented "Channels" | "Guide" Tabs (Screenshot 5 & 6)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DrawerSegmentButton(
                        label = "Channels",
                        selected = drawerTab == DrawerTab.CHANNELS,
                        modifier = Modifier.weight(1f),
                        onClick = { drawerTab = DrawerTab.CHANNELS }
                    )
                    DrawerSegmentButton(
                        label = "Guide",
                        selected = drawerTab == DrawerTab.GUIDE,
                        modifier = Modifier.weight(1f),
                        onClick = { drawerTab = DrawerTab.GUIDE }
                    )
                }

                // Drawer Channel / Guide List
                val drawerChannels = remember(selectedDrawerGroup, state.recentlyWatched, state.channelsByGroup) {
                    if (selectedDrawerGroup == RECENT_GROUP_KEY) state.recentlyWatched
                    else state.channelsByGroup[selectedDrawerGroup].orEmpty()
                }

                WithoutPlatformOverscroll {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        flingBehavior = rememberKestrelFling(),
                        contentPadding = PaddingValues(bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (drawerTab == DrawerTab.CHANNELS) {
                            items(
                                items = drawerChannels,
                                key = { ch -> "drawer_ch_${selectedDrawerGroup}_${ch.id}" }
                            ) { ch ->
                                val isCurrent = ch.id == activeChannel?.id
                                DrawerChannelRow(
                                    channel = ch,
                                    isSelected = isCurrent,
                                    isTv = isTv,
                                    onClick = { zapToChannel(ch) }
                                )
                            }
                        } else {
                            items(
                                items = drawerChannels,
                                key = { ch -> "drawer_guide_${selectedDrawerGroup}_${ch.id}" }
                            ) { ch ->
                                val isCurrent = ch.id == activeChannel?.id
                                DrawerGuideRow(
                                    channel = ch,
                                    isSelected = isCurrent,
                                    isTv = isTv,
                                    onClick = { zapToChannel(ch) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTracksDialog) {
        IptvTracksDialog(
            tracks = currentTracks,
            trackSelector = trackSelector,
            onDismiss = { showTracksDialog = false }
        )
    }

    if (showSpeedDialog) {
        val speeds = remember { listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f) }
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            containerColor = Color(0xFF1A1C21),
            title = { Text("Playback Speed", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    speeds.forEach { spd ->
                        val active = spd == playbackSpeed
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) colors.accent.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable {
                                    playbackSpeed = spd
                                    showSpeedDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${spd}x", color = Color.White, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                            if (active) Text("Selected", color = colors.accent, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeedDialog = false }) {
                    Text("Close", color = Color.White)
                }
            }
        )
    }
}

@Composable
private fun DrawerGroupPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) Color.White else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) Color.White else Color.White.copy(alpha = 0.24f),
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.Black else Color.White,
            maxLines = 1
        )
    }
}

@Composable
private fun DrawerSegmentButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) Color(0xFF191B20) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.6f)
        )
    }
}

@Composable
private fun DrawerChannelRow(
    channel: IptvChannel,
    isSelected: Boolean,
    isTv: Boolean,
    onClick: () -> Unit
) {
    val logoReq = rememberKestrelImageRequest(url = channel.logoUrl, headers = emptyMap(), width = 120, height = 76)
    val rowShape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isTv) {
                    Modifier.tvFocusable(
                        shape = rowShape,
                        focusedScale = 1.02f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = if (isSelected) Color.White else Color.White.copy(alpha = 0.08f),
                        focusedBackground = Color.White.copy(alpha = 0.24f),
                        unfocusedBackground = if (isSelected) Color.White.copy(alpha = 0.22f) else Color(0xFF191B20),
                        onClick = onClick
                    )
                } else {
                    Modifier
                        .clip(rowShape)
                        .background(if (isSelected) Color.White.copy(alpha = 0.22f) else Color(0xFF191B20))
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.08f),
                            shape = rowShape
                        )
                        .clickable(onClick = onClick)
                }
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .width(58.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0A0B0E)),
            contentAlignment = Alignment.Center
        ) {
            if (logoReq != null) {
                AsyncImage(
                    model = logoReq,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(3.dp)
                )
            } else {
                Text(
                    text = channel.name.take(3).uppercase(),
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Text(
            text = "${channel.number}  ${channel.name}",
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DrawerGuideRow(
    channel: IptvChannel,
    isSelected: Boolean,
    isTv: Boolean,
    onClick: () -> Unit
) {
    val rowShape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isTv) {
                    Modifier.tvFocusable(
                        shape = rowShape,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = if (isSelected) Color.White else Color.White.copy(alpha = 0.08f),
                        focusedBackground = Color.White.copy(alpha = 0.24f),
                        unfocusedBackground = if (isSelected) Color.White.copy(alpha = 0.22f) else Color(0xFF191B20),
                        onClick = onClick
                    )
                } else {
                    Modifier
                        .clip(rowShape)
                        .background(if (isSelected) Color.White.copy(alpha = 0.22f) else Color(0xFF191B20))
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.08f),
                            shape = rowShape
                        )
                        .clickable(onClick = onClick)
                }
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = "${channel.number}  ${channel.name}",
            color = Color.White,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "LIVE NOW • ${channel.groupTitle} Broadcast",
            color = Color(0xFF2EE59D),
            fontSize = 12.sp,
            maxLines = 1
        )
        Text(
            text = "Next • ${channel.name} Showcase",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 11.5.sp,
            maxLines = 1
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun IptvTracksDialog(
    tracks: Tracks,
    trackSelector: DefaultTrackSelector,
    onDismiss: () -> Unit
) {
    val audioGroups = remember(tracks) {
        tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    }
    val textGroups = remember(tracks) {
        tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1A1C21),
        title = { Text("Audio & Subtitles", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Audio Tracks", color = Color.White.copy(alpha = 0.72f), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                if (audioGroups.isEmpty()) {
                    Text("Default Audio", color = Color.White, fontSize = 14.sp)
                } else {
                    audioGroups.forEachIndexed { gIdx, group ->
                        for (tIdx in 0 until group.length) {
                            val fmt = group.getTrackFormat(tIdx)
                            val label = fmt.label ?: fmt.language ?: "Audio ${gIdx + 1}"
                            val selected = group.isTrackSelected(tIdx)
                            Text(
                                text = if (selected) "✓ $label" else label,
                                color = if (selected) Color(0xFF2EE59D) else Color.White,
                                fontSize = 14.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        trackSelector.parameters = trackSelector.buildUponParameters()
                                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, tIdx))
                                            .build()
                                        onDismiss()
                                    }
                                    .padding(vertical = 8.dp, horizontal = 6.dp)
                            )
                        }
                    }
                }

                Text("Subtitles (CC)", color = Color.White.copy(alpha = 0.72f), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                if (textGroups.isEmpty()) {
                    Text("No closed captions available", color = Color.White.copy(alpha = 0.55f), fontSize = 13.5.sp)
                } else {
                    Text(
                        text = "Disable Subtitles",
                        color = Color.White,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                trackSelector.parameters = trackSelector.buildUponParameters()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                    .build()
                                onDismiss()
                            }
                            .padding(vertical = 6.dp, horizontal = 6.dp)
                    )
                    textGroups.forEachIndexed { gIdx, group ->
                        for (tIdx in 0 until group.length) {
                            val fmt = group.getTrackFormat(tIdx)
                            val label = fmt.label ?: fmt.language ?: "Subtitles ${gIdx + 1}"
                            val selected = group.isTrackSelected(tIdx)
                            Text(
                                text = if (selected) "✓ $label" else label,
                                color = if (selected) Color(0xFF2EE59D) else Color.White,
                                fontSize = 14.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        trackSelector.parameters = trackSelector.buildUponParameters()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, tIdx))
                                            .build()
                                        onDismiss()
                                    }
                                    .padding(vertical = 6.dp, horizontal = 6.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = Color.White)
            }
        }
    )
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) "%02d:%02d:%02d".format(hrs, mins, secs) else "%02d:%02d".format(mins, secs)
}
