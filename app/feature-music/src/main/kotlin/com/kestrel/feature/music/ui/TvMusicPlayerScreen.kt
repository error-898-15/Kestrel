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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GraphicEq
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.kestrel.feature.music.model.MusicCardItem
import com.kestrel.feature.music.model.MusicPlayerUiState
import com.kestrel.feature.music.model.MusicRepeatMode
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
    val scrollState = rememberScrollState()

    BackHandler {
        if (activeModal != TvPlayerModal.NONE) {
            activeModal = TvPlayerModal.NONE
        } else {
            onDismiss()
        }
    }

    LaunchedEffect(playerState.statusNotice) {
        if (playerState.statusNotice != null) {
            kotlinx.coroutines.delay(2_400L)
            controller.clearStatusNotice()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (playerState.darkCinemaMode) Color.Black else colors.canvas)
    ) {
        // 1. Background Stage: Video SurfaceView, Artwork Backdrop, or Pure AMOLED Dark Cinema Mode
        if (!playerState.darkCinemaMode) {
            if (playerState.isVideoMode) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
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
                        if (view.player !== controller.exoPlayer) {
                            view.player = controller.exoPlayer
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else if (track.thumbnailUrl.isNotBlank()) {
                AsyncImage(
                    model = rememberKestrelImageRequest(track.thumbnailUrl),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.58f,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Theme-matched scrims ensuring legibility across any artwork and any Kestrel theme
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                colors.canvas.copy(alpha = 0.35f),
                                colors.canvas.copy(alpha = 0.48f),
                                colors.canvas.copy(alpha = 0.90f),
                                colors.canvas
                            )
                        )
                    )
            )
        }

        // 2. Scrollable TV Player Content (Main HUD + Related Videos + About Artist — NO Spotify top navbar)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 44.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // Spotify-style balanced top bar: Back button | Centered PLAYING FROM context | Audio / Video switcher + Notice
            val playingFromLabel = if (!track.albumTitle.isNullOrBlank()) "PLAYING FROM ALBUM" else "PLAYING FROM PLAYLIST"
            val playingSourceName = track.albumTitle.orEmpty().ifBlank { playerState.playlistTitle.ifBlank { "Kestrel Music" } }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.05f,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = colors.surface.copy(alpha = 0.72f),
                            onClick = onDismiss
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text("Back", color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = playingFromLabel,
                        color = colors.textSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.1.sp,
                        maxLines = 1
                    )
                    Text(
                        text = playingSourceName,
                        color = colors.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    playerState.statusNotice?.let { notice ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceHigh.copy(alpha = 0.94f))
                                .border(1.dp, colors.accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = notice,
                                color = colors.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.surface.copy(alpha = 0.85f))
                            .border(1.dp, colors.borderSubtle, CircleShape)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TvPlayerModePill(
                            icon = Icons.Outlined.MusicNote,
                            label = "Audio",
                            selected = !playerState.isVideoMode,
                            onClick = { controller.setVideoMode(false) }
                        )
                        TvPlayerModePill(
                            icon = Icons.Outlined.OndemandVideo,
                            label = "Video",
                            selected = playerState.isVideoMode,
                            onClick = { controller.setVideoMode(true) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (playerState.darkCinemaMode) 150.dp else 136.dp))

            // Track identity row (Square art + Big Title + Artist + Quality/Offline badge + Save/Like button)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    AsyncImage(
                        model = rememberKestrelImageRequest(track.thumbnailUrl),
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = track.title,
                            color = colors.textPrimary,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist,
                            color = colors.textSecondary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (track.isDownloaded) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colors.statusSuccess.copy(alpha = 0.18f))
                                        .border(1.dp, colors.statusSuccess.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "OFFLINE",
                                        color = colors.statusSuccess,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (playerState.isVideoMode) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colors.surfaceHigh)
                                        .border(1.dp, colors.borderStrong, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "HD ${playerState.videoQualityLabel ?: "Video"}",
                                        color = colors.textPrimary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            val hiresLabel = if (playerState.audioBitrateKbps > 0) {
                                "HI-RES • ${playerState.audioBitrateKbps} kbps"
                            } else {
                                "HI-RES AUDIO"
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.accent.copy(alpha = 0.16f))
                                    .border(1.dp, colors.accent.copy(alpha = 0.42f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = hiresLabel,
                                    color = colors.accent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.06f,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedBackground = colors.surfaceHigh,
                            unfocusedBackground = colors.surface.copy(alpha = 0.8f),
                            onClick = { controller.toggleCurrentTrackLike() }
                        )
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        imageVector = if (playerState.isCurrentLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Save Track",
                        tint = if (playerState.isCurrentLiked) colors.accent else colors.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (playerState.isCurrentLiked) "Saved" else "Save",
                        color = colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Progress Row: Circular Play/Pause + D-Pad Seekable Progress Bar + Elapsed/Remaining Times
            val dur = playerState.durationMs.coerceAtLeast(1L)
            val fraction = (playerState.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            val remainingMs = (playerState.durationMs - playerState.positionMs).coerceAtLeast(0L)
            var seekBarFocused by remember { mutableStateOf(false) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .tvFocusable(
                            shape = CircleShape,
                            focusedScale = 1.08f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = colors.accent,
                            focusedBackground = colors.accent,
                            unfocusedBackground = colors.accent,
                            onClick = { controller.togglePlayPause() }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (playerState.isResolvingStream || playerState.isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp,
                            color = colors.onAccent
                        )
                    } else {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                            tint = colors.onAccent,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { seekBarFocused = it.isFocused || it.hasFocus }
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown) {
                                when (ev.key) {
                                    Key.DirectionLeft -> {
                                        controller.seekTo(playerState.positionMs - 10_000L)
                                        true
                                    }
                                    Key.DirectionRight -> {
                                        controller.seekTo(playerState.positionMs + 10_000L)
                                        true
                                    }
                                    Key.DirectionCenter, Key.Enter -> {
                                        controller.togglePlayPause()
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        }
                        .focusable(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (seekBarFocused) 10.dp else 6.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceHigh.copy(alpha = 0.85f))
                            .then(
                                if (seekBarFocused) {
                                    Modifier.border(1.dp, colors.accent, CircleShape)
                                } else Modifier
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(colors.accent)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatTvPlayerTime(playerState.positionMs),
                            color = colors.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "-${formatTvPlayerTime(remainingMs)}",
                            color = colors.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // Bottom Control Strip: Left Transport Icons + Right Mode/Tool Pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvCircleControl(
                        icon = Icons.Outlined.SkipPrevious,
                        contentDescription = "Previous",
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
                        icon = if (playerState.repeatMode == MusicRepeatMode.ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat,
                        contentDescription = "Repeat",
                        active = playerState.repeatMode != MusicRepeatMode.OFF,
                        onClick = { controller.cycleRepeatMode() }
                    )
                    TvCircleControl(
                        icon = if (track.isDownloaded) Icons.Outlined.CheckCircle else Icons.Outlined.Download,
                        contentDescription = "Download Track",
                        active = track.isDownloaded,
                        onClick = { controller.downloadCurrentTrack() }
                    )
                    TvCircleControl(
                        icon = Icons.Outlined.GraphicEq,
                        contentDescription = "Equalizer",
                        active = playerState.eqPreset != EqPreset.FLAT || playerState.bassBoostStrength > 0.02f,
                        onClick = { activeModal = TvPlayerModal.EQUALIZER }
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvPlayerActionPill(
                        icon = if (playerState.isVideoMode) Icons.Outlined.MusicNote else Icons.Outlined.OndemandVideo,
                        label = if (playerState.isVideoMode) "Switch to audio" else "Switch to video",
                        highlighted = playerState.isVideoMode,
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

            playerState.errorMessage?.let { err ->
                Text(
                    text = err,
                    color = colors.statusError,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            // Below-the-fold Related Music Videos / Up Next row (matches TV reference screenshot)
            val relatedItems = playerState.relatedVideos
            if (relatedItems.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Related music videos",
                        color = colors.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(relatedItems, key = { "rel_${it.id}" }) { rel ->
                            TvRelatedVideoCard(
                                item = rel,
                                onClick = {
                                    rel.toTrackOrNull()?.let { relTrack ->
                                        controller.playTrack(
                                            track = relTrack,
                                            queue = relatedItems.mapNotNull { it.toTrackOrNull() },
                                            preferVideo = playerState.isVideoMode,
                                            openPlayer = true
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Below-the-fold About the Artist card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surface.copy(alpha = 0.88f))
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "About the artist",
                    color = colors.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = track.artist,
                    color = colors.accent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = playerState.artistSummary.ifBlank {
                        "Streaming live metadata and high-efficiency audio/video via Kestrel Music. Press Download to save this track offline."
                    },
                    color = colors.textSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            }
        }

        // 3. Modals via TvModalFocusScope so D-Pad focus stays trapped inside the active overlay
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

@Composable
private fun TvCircleControl(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Box(
        modifier = Modifier
            .size(42.dp)
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.08f,
                focusedBorderColor = colors.accent,
                unfocusedBorderColor = if (active) colors.accent.copy(alpha = 0.55f) else Color.Transparent,
                focusedBackground = colors.surfaceHigh,
                unfocusedBackground = if (active) colors.accentDim else colors.surface.copy(alpha = 0.72f),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) colors.accent else colors.textPrimary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun TvPlayerActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.05f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = if (highlighted) colors.accent else colors.borderSubtle,
                focusedBackground = if (highlighted) colors.accent else colors.surfaceHigh,
                unfocusedBackground = if (highlighted) colors.accentDim else colors.surface.copy(alpha = 0.78f),
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (highlighted) colors.accent else colors.textPrimary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            color = colors.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun TvRelatedVideoCard(
    item: MusicCardItem,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .width(210.dp)
            .tvFocusable(
                shape = RoundedCornerShape(14.dp),
                focusedScale = 1.04f,
                focusedBorderColor = colors.accent,
                unfocusedBorderColor = colors.borderSubtle,
                focusedBackground = colors.surfaceHigh,
                unfocusedBackground = colors.surface.copy(alpha = 0.76f),
                onClick = onClick
            )
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        AsyncImage(
            model = rememberKestrelImageRequest(item.thumbnailUrl),
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceLow)
        )
        Text(
            text = item.title,
            color = colors.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = item.subtitle,
            color = colors.textSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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


@Composable
private fun TvPlayerModePill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.05f,
                focusedBorderColor = colors.accent,
                unfocusedBorderColor = Color.Transparent,
                focusedBackground = if (selected) colors.accent else colors.surfaceHigh,
                unfocusedBackground = if (selected) colors.accent else Color.Transparent,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) colors.onAccent else colors.textPrimary,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            color = if (selected) colors.onAccent else colors.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
