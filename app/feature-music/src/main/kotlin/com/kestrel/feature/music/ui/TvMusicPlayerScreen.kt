// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.ui

import android.view.SurfaceView
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.TvModalFocusScope
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.feature.music.model.EqPreset
import com.kestrel.feature.music.model.LyricsState
import com.kestrel.feature.music.model.MusicPlayerUiState
import com.kestrel.feature.music.model.MusicRepeatMode
import com.kestrel.feature.music.model.upgradeMusicArtworkUrl
import com.kestrel.feature.music.player.MusicPlaybackController
import java.util.Locale

private enum class TvPlayerModal {
    NONE,
    LYRICS,
    QUEUE,
    EQUALIZER
}

@OptIn(UnstableApi::class)
@Composable
fun TvMusicPlayerScreen(
    controller: MusicPlaybackController,
    playerState: MusicPlayerUiState,
    lyricsState: LyricsState,
    onDismiss: () -> Unit
) {
    val track = playerState.currentTrack ?: return
    val colors = KestrelTheme.colors
    var activeModal by remember { mutableStateOf(TvPlayerModal.NONE) }

    val playPauseFocus = remember { FocusRequester() }
    val seekBarFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    val saveFocus = remember { FocusRequester() }
    val prevFocus = remember { FocusRequester() }
    val videoSwitchFocus = remember { FocusRequester() }

    val highResArtworkUrl = remember(track.thumbnailUrl) {
        upgradeMusicArtworkUrl(track.thumbnailUrl, 1200)
    }

    LaunchedEffect(playerState.statusNotice) {
        if (playerState.statusNotice != null) {
            kotlinx.coroutines.delay(2_600L)
            controller.clearStatusNotice()
        }
    }

    // Return D-pad focus straight to the main Play/Pause button when a sub-modal closes
    LaunchedEffect(activeModal) {
        if (activeModal == TvPlayerModal.NONE) {
            kotlinx.coroutines.delay(50L)
            runCatching { playPauseFocus.requestFocus() }
        }
    }

    // Wrap entire fullscreen TV player inside TvModalFocusScope so D-pad cursor is IMMEDIATELY
    // captured by the player (never trapped behind on TvMusicScreen!) and stays inside until Back.
    TvModalFocusScope(
        modifier = Modifier.fillMaxSize(),
        initialFocus = playPauseFocus,
        onDismissRequest = {
            if (activeModal != TvPlayerModal.NONE) {
                activeModal = TvPlayerModal.NONE
            } else {
                onDismiss()
            }
        },
        useDialogWindow = true
    ) {
        BackHandler {
            if (activeModal != TvPlayerModal.NONE) {
                activeModal = TvPlayerModal.NONE
            } else {
                onDismiss()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && activeModal == TvPlayerModal.NONE) {
                        when (ev.key) {
                            Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause, Key.Spacebar -> {
                                controller.togglePlayPause()
                                true
                            }
                            Key.MediaNext -> {
                                controller.skipNext()
                                true
                            }
                            Key.MediaPrevious -> {
                                controller.skipPrevious()
                                true
                            }
                            Key.MediaFastForward -> {
                                controller.seekBy(10_000L)
                                true
                            }
                            Key.MediaRewind -> {
                                controller.seekBy(-10_000L)
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                }
        ) {
            // 1. Full-screen High-Resolution Stage (Sharp 1200px Artwork, Full-bleed 16:9 YouTube Video, or AMOLED Dark Mode)
            if (!playerState.darkCinemaMode) {
                if (playerState.isVideoMode) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                isFocusable = false
                                isFocusableInTouchMode = false
                                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                (videoSurfaceView as? SurfaceView)?.setZOrderMediaOverlay(false)
                                player = controller.exoPlayer
                            }
                        },
                        update = { view ->
                            view.isFocusable = false
                            view.isFocusableInTouchMode = false
                            if (view.player !== controller.exoPlayer) {
                                view.player = controller.exoPlayer
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (highResArtworkUrl.isNotBlank()) {
                    AsyncImage(
                        model = rememberKestrelImageRequest(highResArtworkUrl),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = 0.92f,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Cinematic gradient scrim: keeps top 50% crystal sharp and vibrant, darkens lower HUD for crisp white controls
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.00f to Color.Black.copy(alpha = 0.42f),
                                0.22f to Color.Transparent,
                                0.52f to Color.Black.copy(alpha = 0.28f),
                                0.76f to Color.Black.copy(alpha = 0.78f),
                                1.00f to Color.Black.copy(alpha = 0.95f)
                            )
                        )
                )
            }

            // 2. Full-Screen Non-Scrolling Spotify-TV Layout (NO top nav bar, NO bottom synopsis / About Artist!)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 48.dp, vertical = 30.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Minimal Top Strip: Back + Context chip on left, transient Status/Error pill on right (NO navbar tabs!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusRequester = backFocus,
                                    focusedScale = 1.06f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                                    focusedBorderWidth = 2.5.dp,
                                    focusedBackground = Color.White.copy(alpha = 0.22f),
                                    unfocusedBackground = Color.Black.copy(alpha = 0.45f),
                                    onClick = onDismiss
                                )
                                .focusProperties { down = playPauseFocus }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = playerState.playlistTitle.ifBlank { "Back" },
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    val toastMsg = playerState.errorMessage ?: playerState.statusNotice
                    if (!toastMsg.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (playerState.errorMessage != null) {
                                        colors.statusError.copy(alpha = 0.92f)
                                    } else {
                                        Color(0xE6141418)
                                    }
                                )
                                .border(
                                    1.dp,
                                    if (playerState.errorMessage != null) Color.White.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.25f),
                                    RoundedCornerShape(14.dp)
                                )
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = toastMsg,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Bottom HUD (matches Spotify TV reference: Big Album Art + Large Title + Save | Large Play/Pause + Seekbar | Big Action Controls)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // Row 1: Crisp 112dp Album Art + Large Bold Title/Artist/Quality Badge + Save Pill on Right
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 24.dp),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(22.dp)
                        ) {
                            AsyncImage(
                                model = rememberKestrelImageRequest(highResArtworkUrl),
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(112.dp)
                                    .shadow(16.dp, RoundedCornerShape(12.dp))
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF181A20))
                                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                            )
                            Column(
                                modifier = Modifier.padding(bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = track.title,
                                    color = Color.White,
                                    fontSize = 36.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (playerState.isVideoMode) {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.White.copy(alpha = 0.16f))
                                                .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 9.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Text(
                                                text = "HD",
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            Text(
                                                text = playerState.videoQualityLabel ?: "1080p",
                                                color = Color.White.copy(alpha = 0.9f),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.White.copy(alpha = 0.14f))
                                                .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 9.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.HighQuality,
                                                contentDescription = null,
                                                tint = colors.accent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = buildString {
                                                    append(playerState.audioCodecLabel)
                                                    if (playerState.audioBitrateKbps > 0) {
                                                        append(" • ${playerState.audioBitrateKbps} kbps")
                                                    }
                                                },
                                                color = Color.White.copy(alpha = 0.92f),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                    if (track.isDownloaded) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(colors.statusSuccess.copy(alpha = 0.22f))
                                                .border(1.dp, colors.statusSuccess.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 9.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = "OFFLINE HI-RES",
                                                color = colors.statusSuccess,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Save / Saved button on right (matching Spotify OLED TV reference)
                        Row(
                            modifier = Modifier
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusRequester = saveFocus,
                                    focusedScale = 1.08f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
                                    focusedBorderWidth = 3.dp,
                                    focusedBackground = Color.White.copy(alpha = 0.24f),
                                    unfocusedBackground = Color.Black.copy(alpha = 0.45f),
                                    onClick = { controller.toggleCurrentTrackLike() }
                                )
                                .focusProperties {
                                    up = backFocus
                                    down = seekBarFocus
                                    left = playPauseFocus
                                }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Icon(
                                imageVector = if (playerState.isCurrentLiked) {
                                    Icons.Filled.CheckCircle
                                } else {
                                    Icons.Outlined.AddCircleOutline
                                },
                                contentDescription = "Save Track",
                                tint = if (playerState.isCurrentLiked) Color(0xFF1DB954) else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = if (playerState.isCurrentLiked) "Saved" else "Save",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Row 2: BIG White Circular Play/Pause Button + Thick D-Pad Seekable Progress Bar + Timestamps
                    val dur = playerState.durationMs.coerceAtLeast(1L)
                    val fraction = (playerState.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                    val remainingMs = (playerState.durationMs - playerState.positionMs).coerceAtLeast(0L)
                    var seekBarFocused by remember { mutableStateOf(false) }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(70.dp)
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusRequester = playPauseFocus,
                                    focusedScale = 1.10f,
                                    focusedBorderColor = colors.accent,
                                    unfocusedBorderColor = Color.White,
                                    focusedBorderWidth = 4.dp,
                                    focusedBackground = Color.White,
                                    unfocusedBackground = Color.White,
                                    onClick = { controller.togglePlayPause() }
                                )
                                .focusProperties {
                                    up = backFocus
                                    down = prevFocus
                                    right = seekBarFocus
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (playerState.isResolvingStream || playerState.isBuffering || playerState.isResolvingVideo) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 3.dp,
                                    color = Color.Black
                                )
                            } else {
                                Icon(
                                    imageVector = if (playerState.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                    contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                                    tint = Color.Black,
                                    modifier = Modifier.size(38.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(seekBarFocus)
                                .focusProperties {
                                    up = saveFocus
                                    down = videoSwitchFocus
                                    left = playPauseFocus
                                }
                                .onFocusChanged { seekBarFocused = it.isFocused || it.hasFocus }
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown) {
                                        when (ev.key) {
                                            Key.DirectionLeft -> {
                                                if (playerState.positionMs > 1_000L) {
                                                    controller.seekTo(playerState.positionMs - 10_000L)
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                            Key.DirectionRight -> {
                                                controller.seekTo(playerState.positionMs + 10_000L)
                                                true
                                            }
                                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                                controller.togglePlayPause()
                                                true
                                            }
                                            else -> false
                                        }
                                    } else {
                                        false
                                    }
                                }
                                .focusable()
                                .padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (seekBarFocused) 10.dp else 6.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.28f))
                                    .then(
                                        if (seekBarFocused) {
                                            Modifier.border(1.5.dp, Color.White, CircleShape)
                                        } else {
                                            Modifier
                                        }
                                    )
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction)
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .background(if (seekBarFocused) colors.accent else Color.White)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = formatTvPlayerTime(playerState.positionMs),
                                    color = if (seekBarFocused) Color.White else Color.White.copy(alpha = 0.82f),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (seekBarFocused) {
                                    Text(
                                        text = "◀ / ▶ Seek 10s • OK Play/Pause",
                                        color = Color.White.copy(alpha = 0.78f),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Text(
                                    text = "-${formatTvPlayerTime(remainingMs)}",
                                    color = if (seekBarFocused) Color.White else Color.White.copy(alpha = 0.82f),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    // Row 3: BIG Action Controls Row (Left: 52dp Circles | Right: Prominent Spotify-TV Pills)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TvCircleControl(
                                icon = Icons.Outlined.SkipPrevious,
                                contentDescription = "Previous",
                                focusRequester = prevFocus,
                                onClick = { controller.skipPrevious() }
                            )
                            TvCircleControl(
                                icon = Icons.Outlined.SkipNext,
                                contentDescription = "Next",
                                onClick = { controller.skipNext() }
                            )
                            TvCircleControl(
                                icon = Icons.Outlined.Shuffle,
                                contentDescription = "Shuffle",
                                active = playerState.shuffleEnabled,
                                onClick = { controller.toggleShuffle() }
                            )
                            TvCircleControl(
                                icon = if (playerState.repeatMode == MusicRepeatMode.ONE) {
                                    Icons.Outlined.RepeatOne
                                } else {
                                    Icons.Outlined.Repeat
                                },
                                contentDescription = "Repeat",
                                active = playerState.repeatMode != MusicRepeatMode.OFF,
                                onClick = { controller.cycleRepeatMode() }
                            )
                            TvCircleControl(
                                icon = if (track.isDownloaded) Icons.Outlined.CheckCircle else Icons.Outlined.Download,
                                contentDescription = "Download Hi-Res",
                                active = track.isDownloaded,
                                onClick = {
                                    controller.downloadCurrentTrack(playerState.audioQualityOptions.firstOrNull())
                                }
                            )
                            TvCircleControl(
                                icon = Icons.Outlined.GraphicEq,
                                contentDescription = "Equalizer",
                                active = playerState.eqPreset != EqPreset.FLAT || playerState.bassBoostStrength > 0.02f,
                                onClick = { activeModal = TvPlayerModal.EQUALIZER }
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TvPlayerActionPill(
                                icon = if (playerState.isVideoMode) Icons.Outlined.MusicNote else Icons.Outlined.OndemandVideo,
                                label = if (playerState.isVideoMode) "Switch to audio" else "Switch to video",
                                highlighted = playerState.isVideoMode,
                                focusRequester = videoSwitchFocus,
                                onClick = { controller.toggleVideoMode() }
                            )
                            TvPlayerActionPill(
                                icon = Icons.Outlined.Lyrics,
                                label = "Lyrics",
                                highlighted = activeModal == TvPlayerModal.LYRICS,
                                onClick = { activeModal = TvPlayerModal.LYRICS }
                            )
                            TvPlayerActionPill(
                                icon = Icons.AutoMirrored.Outlined.QueueMusic,
                                label = "Queue",
                                highlighted = activeModal == TvPlayerModal.QUEUE,
                                onClick = { activeModal = TvPlayerModal.QUEUE }
                            )
                            TvPlayerActionPill(
                                icon = Icons.Outlined.DarkMode,
                                label = "Dark Mode",
                                highlighted = playerState.darkCinemaMode,
                                onClick = { controller.toggleDarkCinemaMode() }
                            )
                        }
                    }
                }
            }

            // 3. Modals via TvModalFocusScope so D-Pad focus stays cleanly trapped inside active overlay
            when (activeModal) {
                TvPlayerModal.LYRICS -> TvLyricsModal(
                    trackTitle = track.title,
                    artist = track.artist,
                    lyricsState = lyricsState,
                    positionMs = playerState.positionMs,
                    onSeekTo = { controller.seekTo(it) },
                    onDismiss = { activeModal = TvPlayerModal.NONE }
                )
                TvPlayerModal.QUEUE -> TvQueueModal(
                    playerState = playerState,
                    onPlayIndex = { controller.playFromQueueIndex(it) },
                    onRemoveTrack = { controller.removeFromQueue(it) },
                    onDismiss = { activeModal = TvPlayerModal.NONE }
                )
                TvPlayerModal.EQUALIZER -> TvEqualizerModal(
                    playerState = playerState,
                    onSelectPreset = { controller.selectEqPreset(it) },
                    onAdjustBand = { idx, delta ->
                        val current = playerState.eqBands.getOrNull(idx)?.levelDb ?: 0f
                        controller.setEqBandLevel(idx, current + delta)
                    },
                    onAdjustBass = { delta -> controller.setBassBoost(playerState.bassBoostStrength + delta) },
                    onAdjustLoudness = { delta -> controller.setLoudnessGain(playerState.loudnessGainDb + delta) },
                    onAdjustVolume = { delta -> controller.setVolumeLevel(playerState.volumeLevel + delta) },
                    onSleepTimer = { mins -> controller.setSleepTimerMinutes(mins) },
                    onDismiss = { activeModal = TvPlayerModal.NONE }
                )
                TvPlayerModal.NONE -> Unit
            }
        }
    }
}

@Composable
private fun TvCircleControl(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean = false,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Box(
        modifier = Modifier
            .size(52.dp)
            .tvFocusable(
                shape = CircleShape,
                focusRequester = focusRequester,
                focusedScale = 1.12f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = if (active) colors.accent.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.16f),
                focusedBorderWidth = 3.dp,
                focusedBackground = Color.White.copy(alpha = 0.24f),
                unfocusedBackground = if (active) colors.accent.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.45f),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) colors.accent else Color.White,
            modifier = Modifier.size(26.dp)
        )
    }
}

@Composable
private fun TvPlayerActionPill(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .height(50.dp)
            .tvFocusable(
                shape = CircleShape,
                focusRequester = focusRequester,
                focusedScale = 1.07f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = if (highlighted) Color.White.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.20f),
                focusedBorderWidth = 3.dp,
                focusedBackground = if (highlighted) colors.accent else Color.White.copy(alpha = 0.24f),
                unfocusedBackground = if (highlighted) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.48f),
                onClick = onClick
            )
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun TvLyricsModal(
    trackTitle: String,
    artist: String,
    lyricsState: LyricsState,
    positionMs: Long,
    onSeekTo: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KestrelTheme.colors
    val closeFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val activeIdx = remember(lyricsState.syncedLines, positionMs) {
        lyricsState.syncedLines.indexOfLast { it.timestampMs <= positionMs + 300L }
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 2) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
    }

    TvModalFocusScope(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.scrim),
        initialFocus = closeFocus,
        contentAlignment = Alignment.Center,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .width(680.dp)
                .height(500.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(colors.surfaceLow)
                .border(1.dp, colors.borderStrong, RoundedCornerShape(22.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(trackTitle, color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(artist, color = colors.textSecondary, fontSize = 13.sp, maxLines = 1)
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .tvFocusable(
                            shape = CircleShape,
                            focusRequester = closeFocus,
                            focusedBorderColor = colors.accent,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = colors.surface,
                            onClick = onDismiss
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = colors.textPrimary)
                }
            }

            when {
                lyricsState.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent)
                }
                lyricsState.syncedLines.isNotEmpty() -> LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    itemsIndexed(lyricsState.syncedLines, key = { idx, line -> "tv_lrc_${idx}_${line.timestampMs}" }) { idx, line ->
                        val active = idx == activeIdx
                        Text(
                            text = line.text,
                            color = if (active) colors.accent else colors.textSecondary,
                            fontSize = if (active) 20.sp else 16.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusable(
                                    shape = RoundedCornerShape(10.dp),
                                    focusedScale = 1.02f,
                                    focusedBorderColor = colors.accent,
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedBackground = colors.surfaceHigh,
                                    unfocusedBackground = Color.Transparent,
                                    onClick = { onSeekTo(line.timestampMs) }
                                )
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                !lyricsState.plainLyrics.isNullOrBlank() -> Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = lyricsState.plainLyrics.orEmpty(),
                        color = colors.textPrimary,
                        fontSize = 16.sp,
                        lineHeight = 25.sp
                    )
                }
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No lyrics found for this track.", color = colors.textSecondary, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun TvQueueModal(
    playerState: MusicPlayerUiState,
    onPlayIndex: (Int) -> Unit,
    onRemoveTrack: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KestrelTheme.colors
    val closeFocus = remember { FocusRequester() }

    TvModalFocusScope(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.scrim),
        initialFocus = closeFocus,
        contentAlignment = Alignment.Center,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .width(680.dp)
                .height(500.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(colors.surfaceLow)
                .border(1.dp, colors.borderStrong, RoundedCornerShape(22.dp))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Up Next (${playerState.queue.size})", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .tvFocusable(
                            shape = CircleShape,
                            focusRequester = closeFocus,
                            focusedBorderColor = colors.accent,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = colors.surface,
                            onClick = onDismiss
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = colors.textPrimary)
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                itemsIndexed(playerState.queue, key = { idx, t -> "tv_q_${idx}_${t.videoId}" }) { idx, qTrack ->
                    val current = idx == playerState.queueIndex
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .tvFocusable(
                                    shape = RoundedCornerShape(12.dp),
                                    focusedScale = 1.02f,
                                    focusedBorderColor = colors.accent,
                                    unfocusedBorderColor = if (current) colors.accent.copy(alpha = 0.5f) else colors.borderSubtle,
                                    focusedBackground = colors.surfaceHigh,
                                    unfocusedBackground = if (current) colors.accentDim else colors.surface,
                                    onClick = { onPlayIndex(idx) }
                                )
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AsyncImage(
                                model = rememberKestrelImageRequest(qTrack.thumbnailUrl),
                                contentDescription = qTrack.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.surfaceLow)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = qTrack.title,
                                    color = if (current) colors.accent else colors.textPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = qTrack.artist,
                                    color = colors.textSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (!current) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .tvFocusable(
                                        shape = CircleShape,
                                        focusedBorderColor = colors.statusError,
                                        focusedBackground = colors.surfaceHigh,
                                        unfocusedBackground = colors.surface,
                                        onClick = { onRemoveTrack(qTrack.videoId) }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvEqualizerModal(
    playerState: MusicPlayerUiState,
    onSelectPreset: (EqPreset) -> Unit,
    onAdjustBand: (Int, Float) -> Unit,
    onAdjustBass: (Float) -> Unit,
    onAdjustLoudness: (Float) -> Unit,
    onAdjustVolume: (Float) -> Unit,
    onSleepTimer: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KestrelTheme.colors
    val closeFocus = remember { FocusRequester() }

    TvModalFocusScope(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.scrim),
        initialFocus = closeFocus,
        contentAlignment = Alignment.Center,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .width(740.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(colors.surfaceLow)
                .border(1.dp, colors.borderStrong, RoundedCornerShape(22.dp))
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Equalizer & Audio DSP", color = colors.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .tvFocusable(
                            shape = CircleShape,
                            focusRequester = closeFocus,
                            focusedBorderColor = colors.accent,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = colors.surface,
                            onClick = onDismiss
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = colors.textPrimary)
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EqPreset.entries.filter { it != EqPreset.CUSTOM }, key = { it.name }) { preset ->
                    val selected = playerState.eqPreset == preset
                    Box(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedBorderColor = colors.accent,
                                unfocusedBorderColor = if (selected) colors.accent else colors.borderSubtle,
                                focusedBackground = if (selected) colors.accent else colors.surfaceHigh,
                                unfocusedBackground = if (selected) colors.accent else colors.surface,
                                onClick = { onSelectPreset(preset) }
                            )
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = preset.label,
                            color = if (selected) colors.onAccent else colors.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            playerState.eqBands.forEach { band ->
                TvStepperRow(
                    label = band.freqLabel,
                    valueLabel = String.format(Locale.US, "%+.1f dB", band.levelDb),
                    onMinus = { onAdjustBand(band.index, -1.5f) },
                    onPlus = { onAdjustBand(band.index, +1.5f) }
                )
            }

            TvStepperRow(
                label = "Bass Boost",
                valueLabel = "${(playerState.bassBoostStrength * 100).toInt()}%",
                onMinus = { onAdjustBass(-0.15f) },
                onPlus = { onAdjustBass(+0.15f) }
            )

            TvStepperRow(
                label = "Loudness Enhancer",
                valueLabel = String.format(Locale.US, "+%.1f dB", playerState.loudnessGainDb),
                onMinus = { onAdjustLoudness(-1.5f) },
                onPlus = { onAdjustLoudness(+1.5f) }
            )

            TvStepperRow(
                label = "Player Volume",
                valueLabel = "${(playerState.volumeLevel * 100).toInt()}%",
                onMinus = { onAdjustVolume(-0.1f) },
                onPlus = { onAdjustVolume(+0.1f) }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Sleep Timer:", color = colors.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                listOf(0 to "Off", 15 to "15m", 30 to "30m", 60 to "60m").forEach { (mins, label) ->
                    Box(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedBorderColor = colors.accent,
                                unfocusedBorderColor = colors.borderSubtle,
                                focusedBackground = colors.surfaceHigh,
                                unfocusedBackground = colors.surface,
                                onClick = { onSleepTimer(mins) }
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(label, color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun TvStepperRow(
    label: String,
    valueLabel: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(150.dp))
        Text(valueLabel, color = colors.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .tvFocusable(
                        shape = CircleShape,
                        focusedBorderColor = colors.accent,
                        focusedBackground = colors.surfaceHigh,
                        unfocusedBackground = colors.surfaceLow,
                        onClick = onMinus
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text("-", color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .tvFocusable(
                        shape = CircleShape,
                        focusedBorderColor = colors.accent,
                        focusedBackground = colors.surfaceHigh,
                        unfocusedBackground = colors.surfaceLow,
                        onClick = onPlus
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text("+", color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun formatTvPlayerTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
