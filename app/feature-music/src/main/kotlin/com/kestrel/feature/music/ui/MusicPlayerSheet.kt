// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VolumeDown
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.iosLiquidGlass
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.feature.music.model.EqPreset
import com.kestrel.feature.music.model.LyricsState
import com.kestrel.feature.music.model.MusicPlayerUiState
import com.kestrel.feature.music.model.MusicRepeatMode
import com.kestrel.feature.music.player.MusicPlaybackController
import java.util.Locale

private enum class PhonePlayerSubPanel {
    NONE,
    LYRICS,
    QUEUE,
    EQUALIZER
}

@Composable
fun MusicMiniPlayerBar(
    state: MusicPlayerUiState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = state.currentTrack ?: return
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .then(
                if (liquid.enabled) {
                    Modifier.iosLiquidGlass(tokens = liquid, cornerRadius = 18.dp, elevated = true)
                } else {
                    Modifier
                        .background(colors.surfaceLow.copy(alpha = 0.96f))
                        .border(1.dp, colors.borderStrong, RoundedCornerShape(18.dp))
                }
            )
            .clickable(onClick = onExpand)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AsyncImage(
                model = rememberKestrelImageRequest(track.thumbnailUrl),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = colors.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (track.isDownloaded) "${track.artist} • Offline" else track.artist,
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (state.isResolvingStream || state.isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = colors.accent
                )
            } else {
                IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        tint = colors.textPrimary
                    )
                }
            }
            IconButton(onClick = onSkipNext, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Outlined.SkipNext,
                    contentDescription = "Next",
                    tint = colors.textPrimary
                )
            }
        }
        LinearProgressIndicator(
            progress = { progress },
            color = colors.accent,
            trackColor = colors.surfaceHigh,
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
        )
    }
}

@Composable
fun MusicPlayerSheet(
    controller: MusicPlaybackController,
    playerState: MusicPlayerUiState,
    lyricsState: LyricsState,
    onDismiss: () -> Unit
) {
    val track = playerState.currentTrack ?: return
    val colors = KestrelTheme.colors
    var activeSubPanel by remember { mutableStateOf(PhonePlayerSubPanel.NONE) }
    var showMoreMenu by remember { mutableStateOf(false) }

    BackHandler {
        if (activeSubPanel != PhonePlayerSubPanel.NONE) {
            activeSubPanel = PhonePlayerSubPanel.NONE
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

    val sheetBrush = remember(colors.canvas, colors.accent, colors.surfaceLow) {
        Brush.verticalGradient(
            colors = listOf(
                colors.accent.copy(alpha = if (colors.isLightTheme) 0.10f else 0.16f),
                colors.surfaceLow,
                colors.canvas
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .background(sheetBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Drag Handle + Top Actions (Collapse, More Menu)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.textMuted.copy(alpha = 0.55f))
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceHigh.copy(alpha = 0.72f))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.KeyboardArrowDown,
                            contentDescription = "Minimize Player",
                            tint = colors.textPrimary
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (playerState.hasVideoStream || playerState.isVideoMode) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (playerState.isVideoMode) colors.accent else colors.surfaceHigh.copy(alpha = 0.72f))
                                    .clickable { controller.toggleVideoMode() }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = if (playerState.isVideoMode) Icons.Outlined.MusicNote else Icons.Outlined.OndemandVideo,
                                    contentDescription = null,
                                    tint = if (playerState.isVideoMode) colors.onAccent else colors.textPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (playerState.isVideoMode) "Audio" else "Video",
                                    color = if (playerState.isVideoMode) colors.onAccent else colors.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Box {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfaceHigh.copy(alpha = 0.72f))
                                    .clickable { showMoreMenu = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreHoriz,
                                    contentDescription = "More Options",
                                    tint = colors.textPrimary
                                )
                            }
                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(if (track.isDownloaded) "Downloaded Offline" else "Download Audio") },
                                    leadingIcon = { Icon(Icons.Outlined.Download, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        controller.downloadCurrentTrack()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Sleep Timer: 15 min") },
                                    leadingIcon = { Icon(Icons.Outlined.Timer, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        controller.setSleepTimerMinutes(15)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Sleep Timer: 30 min") },
                                    leadingIcon = { Icon(Icons.Outlined.Timer, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        controller.setSleepTimerMinutes(30)
                                    }
                                )
                                if (playerState.sleepTimerRemainingMs != null) {
                                    DropdownMenuItem(
                                        text = { Text("Cancel Sleep Timer") },
                                        leadingIcon = { Icon(Icons.Outlined.Close, contentDescription = null) },
                                        onClick = {
                                            showMoreMenu = false
                                            controller.setSleepTimerMinutes(0)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Center Stage: Album Artwork / Video OR Active Sub-Panel (Lyrics / Queue / Equalizer)
            if (activeSubPanel == PhonePlayerSubPanel.NONE) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(24.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(24.dp))
                    ) {
                        if (playerState.isVideoMode) {
                            AndroidView(
                                factory = { ctx ->
                                    PlayerView(ctx).apply {
                                        player = controller.exoPlayer
                                        useController = false
                                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    }
                                },
                                update = { pv ->
                                    if (pv.player !== controller.exoPlayer) {
                                        pv.player = controller.exoPlayer
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            AsyncImage(
                                model = rememberKestrelImageRequest(track.thumbnailUrl),
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        if (playerState.isResolvingStream || playerState.isBuffering) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.25f)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = colors.accent)
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(vertical = 10.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(colors.surface.copy(alpha = 0.88f))
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(22.dp))
                ) {
                    when (activeSubPanel) {
                        PhonePlayerSubPanel.LYRICS -> PhoneLyricsPanel(
                            lyricsState = lyricsState,
                            positionMs = playerState.positionMs,
                            onSeek = controller::seekTo
                        )
                        PhonePlayerSubPanel.QUEUE -> PhoneQueuePanel(
                            playerState = playerState,
                            onPlayIndex = controller::playFromQueueIndex,
                            onMoveItem = controller::moveQueueItem,
                            onRemove = controller::removeFromQueue
                        )
                        PhonePlayerSubPanel.EQUALIZER -> PhoneEqualizerPanel(
                            playerState = playerState,
                            onSelectPreset = controller::selectEqPreset,
                            onBandChange = controller::setEqBandLevel,
                            onBassChange = controller::setBassBoost,
                            onLoudnessChange = controller::setLoudnessGain
                        )
                        PhonePlayerSubPanel.NONE -> Unit
                    }
                }
            }

            // Track Info + Heart / Download
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = track.title,
                            color = colors.textPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (track.isDownloaded) "${track.artist} • Offline" else track.artist,
                            color = colors.textSecondary,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceHigh.copy(alpha = 0.8f))
                                .clickable { controller.downloadCurrentTrack() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (track.isDownloaded) Icons.Outlined.CheckCircle else Icons.Outlined.Download,
                                contentDescription = "Download Track",
                                tint = if (track.isDownloaded) colors.statusSuccess else colors.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (playerState.isCurrentLiked) colors.accentDim else colors.surfaceHigh.copy(alpha = 0.8f))
                                .clickable { controller.toggleCurrentTrackLike() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (playerState.isCurrentLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = "Like",
                                tint = if (playerState.isCurrentLiked) colors.accent else colors.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Seekbar + Elapsed / -Remaining
                val duration = playerState.durationMs.coerceAtLeast(1L)
                val fraction = (playerState.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Slider(
                        value = fraction,
                        onValueChange = { f -> controller.seekTo((f * duration).toLong()) },
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = colors.surfaceHigh
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatMusicTime(playerState.positionMs),
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                        val remaining = (duration - playerState.positionMs).coerceAtLeast(0L)
                        Text(
                            text = "-${formatMusicTime(remaining)}",
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                // Main Transport Row (Shuffle, Prev, Play/Pause Circle, Next, Repeat)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { controller.toggleShuffle() }) {
                        Icon(
                            imageVector = Icons.Outlined.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (playerState.shuffleEnabled) colors.accent else colors.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(onClick = { controller.skipPrevious() }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.SkipPrevious,
                            contentDescription = "Previous",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(colors.accent)
                            .clickable { controller.togglePlayPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                            tint = colors.onAccent,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    IconButton(onClick = { controller.skipNext() }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.SkipNext,
                            contentDescription = "Next",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    IconButton(onClick = { controller.cycleRepeatMode() }) {
                        val repeatIcon = if (playerState.repeatMode == MusicRepeatMode.ONE) {
                            Icons.Outlined.RepeatOne
                        } else {
                            Icons.Outlined.Repeat
                        }
                        Icon(
                            imageVector = repeatIcon,
                            contentDescription = "Repeat",
                            tint = if (playerState.repeatMode != MusicRepeatMode.OFF) colors.accent else colors.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Lyrics | Queue | Equalizer Pill Card (matching attached Phone Player screenshot)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surfaceHigh.copy(alpha = 0.72f))
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlayerSubTabChip(
                        icon = Icons.Outlined.Lyrics,
                        label = "Lyrics",
                        selected = activeSubPanel == PhonePlayerSubPanel.LYRICS,
                        onClick = {
                            activeSubPanel = if (activeSubPanel == PhonePlayerSubPanel.LYRICS) PhonePlayerSubPanel.NONE else PhonePlayerSubPanel.LYRICS
                        }
                    )
                    PlayerSubTabChip(
                        icon = Icons.AutoMirrored.Outlined.QueueMusic,
                        label = "Queue",
                        selected = activeSubPanel == PhonePlayerSubPanel.QUEUE,
                        onClick = {
                            activeSubPanel = if (activeSubPanel == PhonePlayerSubPanel.QUEUE) PhonePlayerSubPanel.NONE else PhonePlayerSubPanel.QUEUE
                        }
                    )
                    PlayerSubTabChip(
                        icon = Icons.Outlined.GraphicEq,
                        label = "Equalizer",
                        selected = activeSubPanel == PhonePlayerSubPanel.EQUALIZER,
                        onClick = {
                            activeSubPanel = if (activeSubPanel == PhonePlayerSubPanel.EQUALIZER) PhonePlayerSubPanel.NONE else PhonePlayerSubPanel.EQUALIZER
                        }
                    )
                }

                // Bottom Volume Slider Card (matching attached Phone Player screenshot)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.surfaceHigh.copy(alpha = 0.72f))
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VolumeDown,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Slider(
                        value = playerState.volumeLevel,
                        onValueChange = controller::setVolumeLevel,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = colors.surface
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Outlined.VolumeUp,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        val bannerText = playerState.errorMessage ?: playerState.statusNotice
        if (!bannerText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 60.dp)
                    .clip(CircleShape)
                    .background(if (playerState.errorMessage != null) colors.statusError else colors.surfaceHigh)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = bannerText,
                    color = if (playerState.errorMessage != null) Color.White else colors.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PlayerSubTabChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.accentDim else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) colors.accent else colors.textSecondary,
            modifier = Modifier.size(17.dp)
        )
        Text(
            text = label,
            color = if (selected) colors.accent else colors.textPrimary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun PhoneLyricsPanel(
    lyricsState: LyricsState,
    positionMs: Long,
    onSeek: (Long) -> Unit
) {
    val colors = KestrelTheme.colors
    val listState = rememberLazyListState()

    when {
        lyricsState.isLoading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent)
            }
        }
        lyricsState.syncedLines.isNotEmpty() -> {
            val activeIndex = remember(lyricsState.syncedLines, positionMs) {
                lyricsState.syncedLines.indexOfLast { it.timestampMs <= positionMs + 250L }.coerceAtLeast(0)
            }
            LaunchedEffect(activeIndex) {
                listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
            }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(lyricsState.syncedLines, key = { idx, line -> "lrc_${idx}_${line.timestampMs}" }) { idx, line ->
                    val active = idx == activeIndex
                    Text(
                        text = line.text,
                        color = if (active) colors.accent else colors.textSecondary.copy(alpha = 0.7f),
                        fontSize = if (active) 19.sp else 15.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Start,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSeek(line.timestampMs) }
                            .padding(vertical = 4.dp, horizontal = 4.dp)
                    )
                }
            }
        }
        !lyricsState.plainLyrics.isNullOrBlank() -> {
            LazyColumn(
                contentPadding = PaddingValues(18.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    Text(
                        text = lyricsState.plainLyrics,
                        color = colors.textPrimary,
                        fontSize = 15.sp,
                        lineHeight = 24.sp
                    )
                }
            }
        }
        else -> {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = lyricsState.error ?: "Lyrics unavailable for this song",
                    color = colors.textSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun PhoneQueuePanel(
    playerState: MusicPlayerUiState,
    onPlayIndex: (Int) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onRemove: (String) -> Unit
) {
    val colors = KestrelTheme.colors
    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text(
                text = "Up Next (${playerState.queue.size})",
                color = colors.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }
        itemsIndexed(playerState.queue, key = { idx, t -> "q_${idx}_${t.videoId}" }) { idx, track ->
            val current = idx == playerState.queueIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (current) colors.accentDim else Color.Transparent)
                    .clickable { onPlayIndex(idx) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AsyncImage(
                    model = rememberKestrelImageRequest(track.thumbnailUrl),
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceHigh)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        color = if (current) colors.accent else colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        color = colors.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (idx > 0) {
                    IconButton(onClick = { onMoveItem(idx, idx - 1) }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Move Up", tint = colors.textSecondary)
                    }
                }
                if (!current) {
                    IconButton(onClick = { onRemove(track.videoId) }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Remove", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneEqualizerPanel(
    playerState: MusicPlayerUiState,
    onSelectPreset: (EqPreset) -> Unit,
    onBandChange: (Int, Float) -> Unit,
    onBassChange: (Float) -> Unit,
    onLoudnessChange: (Float) -> Unit
) {
    val colors = KestrelTheme.colors
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EqPreset.entries, key = { it.name }) { preset ->
                    val selected = playerState.eqPreset == preset
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) colors.accent else colors.surfaceHigh)
                            .clickable { onSelectPreset(preset) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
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
        }

        items(playerState.eqBands, key = { "eq_band_${it.index}" }) { band ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = band.freqLabel,
                    color = colors.textSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.width(48.dp)
                )
                Slider(
                    value = band.levelDb,
                    valueRange = band.minDb..band.maxDb,
                    onValueChange = { onBandChange(band.index, it) },
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accent,
                        activeTrackColor = colors.accent,
                        inactiveTrackColor = colors.surfaceHigh
                    ),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${if (band.levelDb >= 0f) "+" else ""}${band.levelDb.toInt()} dB",
                    color = colors.textPrimary,
                    fontSize = 11.sp,
                    modifier = Modifier.width(44.dp)
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Bass Boost", color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("${(playerState.bassBoostStrength * 100).toInt()}%", color = colors.accent, fontSize = 12.sp)
                }
                Slider(
                    value = playerState.bassBoostStrength,
                    onValueChange = onBassChange,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accent,
                        activeTrackColor = colors.accent,
                        inactiveTrackColor = colors.surfaceHigh
                    )
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Loudness Enhancer", color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("+${playerState.loudnessGainDb.toInt()} dB", color = colors.accent, fontSize = 12.sp)
                }
                Slider(
                    value = playerState.loudnessGainDb,
                    valueRange = 0f..12f,
                    onValueChange = onLoudnessChange,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accent,
                        activeTrackColor = colors.accent,
                        inactiveTrackColor = colors.surfaceHigh
                    )
                )
            }
        }
    }
}

internal fun formatMusicTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
