package com.kestrel.feature.music.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.QueuePlayNext
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VolumeDown
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import com.kestrel.domain.model.StreamMetadataParser
import com.kestrel.feature.music.model.AudioQualityOption
import com.kestrel.feature.music.model.EqPreset
import com.kestrel.feature.music.model.LyricsState
import com.kestrel.feature.music.model.MusicPlayerUiState
import com.kestrel.feature.music.model.MusicRepeatMode
import com.kestrel.feature.music.model.MusicTrack
import com.kestrel.feature.music.model.upgradeMusicArtworkUrl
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
                model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 1200)),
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
                val subtitle = buildString {
                    append(track.artist)
                    if (track.isDownloaded) {
                        append(" • Offline")
                    } else if (state.isVideoMode) {
                        append(" • Video")
                    } else if (state.audioBitrateKbps > 0) {
                        append(" • ${state.audioBitrateKbps} kbps")
                    }
                }
                Text(
                    text = subtitle,
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (state.isResolvingStream || state.isBuffering || state.isResolvingVideo) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicPlayerSheet(
    controller: MusicPlaybackController,
    playerState: MusicPlayerUiState,
    lyricsState: LyricsState,
    onDismiss: () -> Unit
) {
    val track = playerState.currentTrack ?: return
    val colors = KestrelTheme.colors
    val context = LocalContext.current

    var activeSubPanel by remember { mutableStateOf(PhonePlayerSubPanel.NONE) }
    var showOptionsSheet by remember { mutableStateOf(false) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var showAudioDetailsSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var localToast by remember { mutableStateOf<String?>(null) }

    BackHandler {
        when {
            showQualitySheet -> showQualitySheet = false
            showAudioDetailsSheet -> showAudioDetailsSheet = false
            showSleepTimerSheet -> showSleepTimerSheet = false
            showOptionsSheet -> showOptionsSheet = false
            activeSubPanel != PhonePlayerSubPanel.NONE -> activeSubPanel = PhonePlayerSubPanel.NONE
            else -> onDismiss()
        }
    }

    LaunchedEffect(playerState.statusNotice) {
        if (playerState.statusNotice != null) {
            kotlinx.coroutines.delay(2_400L)
            controller.clearStatusNotice()
        }
    }

    LaunchedEffect(localToast) {
        if (localToast != null) {
            kotlinx.coroutines.delay(2_200L)
            localToast = null
        }
    }

    val sheetBrush = remember(colors.canvas, colors.accent, colors.surfaceLow) {
        Brush.verticalGradient(
            colors = listOf(
                colors.accent.copy(alpha = if (colors.isLightTheme) 0.14f else 0.22f),
                colors.surfaceLow,
                colors.canvas
            )
        )
    }

    val headerSubtitle = playerState.sourceLabel.ifBlank {
        when {
            !track.albumTitle.isNullOrBlank() -> "Playing from Album"
            track.isDownloaded -> "Playing from Downloads"
            else -> "Playing from Queue"
        }
    }
    val headerTitle = playerState.playlistTitle.ifBlank {
        track.albumTitle?.takeIf { it.isNotBlank() } ?: track.artist.ifBlank { "Kestrel Music" }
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
                .padding(horizontal = 22.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Header (Spotify-style centered "Playing from Album / Title" filling the top gap)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.textMuted.copy(alpha = 0.55f))
                )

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

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = headerSubtitle,
                            color = colors.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = headerTitle,
                            color = colors.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceHigh.copy(alpha = 0.72f))
                            .clickable { showOptionsSheet = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreHoriz,
                            contentDescription = "More Options",
                            tint = colors.textPrimary
                        )
                    }
                }

                // Segmented Audio | Video switcher (Audio -> crisp Hi-Res audio; Video -> YouTube Music Video)
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.surfaceHigh.copy(alpha = 0.72f))
                        .border(1.dp, colors.borderSubtle, CircleShape)
                        .padding(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    AudioVideoSegmentPill(
                        label = "Audio",
                        icon = Icons.Outlined.MusicNote,
                        selected = !playerState.isVideoMode,
                        isLoading = false,
                        onClick = { controller.setVideoMode(false) }
                    )
                    AudioVideoSegmentPill(
                        label = if (playerState.isVideoMode && !playerState.videoQualityLabel.isNullOrBlank()) {
                            "Video • ${playerState.videoQualityLabel}"
                        } else {
                            "Video"
                        },
                        icon = Icons.Outlined.OndemandVideo,
                        selected = playerState.isVideoMode,
                        isLoading = playerState.isResolvingVideo,
                        onClick = { controller.setVideoMode(true) }
                    )
                }
            }

            // Center Stage: Artwork / YouTube Video Player OR Lyrics / Queue / Equalizer Panel
            if (activeSubPanel == PhonePlayerSubPanel.NONE) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = playerState.isVideoMode,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "player_stage_mode"
                    ) { videoMode ->
                        if (videoMode) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(Color.Black)
                                    .border(1.dp, colors.borderStrong, RoundedCornerShape(22.dp))
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        PlayerView(ctx).apply {
                                            useController = false
                                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                            layoutParams = ViewGroup.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                            player = controller.ensurePlayerInitialized()
                                        }
                                    },
                                    update = { view ->
                                        val exo = controller.ensurePlayerInitialized()
                                        if (view.player !== exo) view.player = exo
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (playerState.isResolvingVideo || playerState.isResolvingStream || playerState.isBuffering) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.55f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            CircularProgressIndicator(color = colors.accent)
                                            if (playerState.isResolvingVideo) {
                                                Text(
                                                    text = "Finding YouTube Music Video…",
                                                    color = Color.White,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(24.dp))
                            ) {
                                AsyncImage(
                                    model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 1200)),
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )

                                // Crisp Hi-Res stream quality pill badge (tappable -> opens Audio Details)
                                val qualityChipText = remember(
                                    playerState.audioCodecLabel,
                                    playerState.audioBitrateKbps,
                                    playerState.audioSampleRateHz,
                                    track.isDownloaded
                                ) {
                                    buildString {
                                        append(playerState.audioCodecLabel.ifBlank { "Hi-Res Audio" })
                                        if (playerState.audioBitrateKbps > 0) {
                                            append(" • ${playerState.audioBitrateKbps} kbps")
                                        }
                                        if (playerState.audioSampleRateHz >= 44_100) {
                                            val khz = playerState.audioSampleRateHz / 1000.0
                                            append(String.format(Locale.US, " • %.1fkHz", khz).replace(".0kHz", "kHz"))
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(12.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.68f))
                                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                        .clickable { showAudioDetailsSheet = true }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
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
                                        text = qualityChipText,
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }

                                if (playerState.isResolvingStream || playerState.isBuffering) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = 0.35f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(color = colors.accent)
                                    }
                                }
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

            // Track Info + Hi-Res Download & Like + Seekbar + Transport + SubPanels + Volume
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
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (track.isDownloaded) "${track.artist} • Offline Hi-Res" else track.artist,
                            color = colors.textSecondary,
                            fontSize = 14.sp,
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
                                .background(colors.surfaceHigh.copy(alpha = 0.82f))
                                .clickable {
                                    if (track.isDownloaded) {
                                        localToast = "Already saved offline in Hi-Res"
                                    } else if (playerState.audioQualityOptions.size > 1) {
                                        showQualitySheet = true
                                    } else {
                                        controller.downloadCurrentTrack(playerState.audioQualityOptions.firstOrNull())
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (track.isDownloaded) Icons.Outlined.CheckCircle else Icons.Outlined.Download,
                                contentDescription = "Download Hi-Res",
                                tint = if (track.isDownloaded) colors.statusSuccess else colors.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (playerState.isCurrentLiked) colors.accentDim else colors.surfaceHigh.copy(alpha = 0.82f))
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

                // Main Transport Row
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

                // Lyrics | Queue | Equalizer Pill Bar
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

                // Bottom Volume Slider Card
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

        val bannerText = playerState.errorMessage ?: playerState.statusNotice ?: localToast
        if (!bannerText.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 148.dp, start = 20.dp, end = 20.dp)
                    .clip(CircleShape)
                    .background(if (playerState.errorMessage != null) colors.statusError else colors.surfaceHigh)
                    .border(1.dp, colors.borderStrong, CircleShape)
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

    // Rich Song Options Modal Bottom Sheet (Start a mix, Play/Next/Queue, Hi-Res Download, Watch Video, Audio details)
    if (showOptionsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showOptionsSheet = false },
            sheetState = sheetState,
            containerColor = colors.surfaceLow,
            contentColor = colors.textPrimary
        ) {
            MusicTrackOptionsSheetContent(
                track = track,
                audioQualityLabel = buildString {
                    append(playerState.audioCodecLabel.ifBlank { "Hi-Res" })
                    if (playerState.audioBitrateKbps > 0) append(" • ${playerState.audioBitrateKbps} kbps")
                },
                isVideoMode = playerState.isVideoMode,
                sleepTimerRemainingMs = playerState.sleepTimerRemainingMs,
                onStartMix = {
                    showOptionsSheet = false
                    controller.startMixForTrack(track)
                },
                onPlay = {
                    showOptionsSheet = false
                    if (!playerState.isPlaying) controller.togglePlayPause()
                },
                onPlayNext = {
                    showOptionsSheet = false
                    controller.playNextInQueue(track)
                },
                onAddToQueue = {
                    showOptionsSheet = false
                    controller.addToQueue(track)
                },
                onDownloadHiRes = {
                    showOptionsSheet = false
                    if (playerState.audioQualityOptions.size > 1) {
                        showQualitySheet = true
                    } else {
                        controller.downloadCurrentTrack(playerState.audioQualityOptions.firstOrNull())
                    }
                },
                onCopySong = {
                    showOptionsSheet = false
                    copyTrackToClipboard(context, track)
                    localToast = "Copied song link"
                },
                onWatchVideo = {
                    showOptionsSheet = false
                    controller.setVideoMode(!playerState.isVideoMode)
                },
                onSleepTimer = {
                    showOptionsSheet = false
                    showSleepTimerSheet = true
                },
                onAudioDetails = {
                    showOptionsSheet = false
                    showAudioDetailsSheet = true
                },
                onEqualizer = {
                    showOptionsSheet = false
                    activeSubPanel = PhonePlayerSubPanel.EQUALIZER
                }
            )
        }
    }

    // Real Hi-Res Download Quality Picker Sheet
    if (showQualitySheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showQualitySheet = false },
            sheetState = sheetState,
            containerColor = colors.surfaceLow,
            contentColor = colors.textPrimary
        ) {
            HiResDownloadQualitySheetContent(
                track = track,
                options = playerState.audioQualityOptions,
                onSelectOption = { opt ->
                    showQualitySheet = false
                    controller.downloadCurrentTrack(opt)
                }
            )
        }
    }

    // Audio Details Sheet (real codec, bitrate, sample rate, channels, estimated size)
    if (showAudioDetailsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAudioDetailsSheet = false },
            sheetState = sheetState,
            containerColor = colors.surfaceLow,
            contentColor = colors.textPrimary
        ) {
            AudioDetailsSheetContent(
                track = track,
                playerState = playerState
            )
        }
    }

    // Sleep Timer Picker Sheet
    if (showSleepTimerSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSleepTimerSheet = false },
            sheetState = sheetState,
            containerColor = colors.surfaceLow,
            contentColor = colors.textPrimary
        ) {
            SleepTimerSheetContent(
                remainingMs = playerState.sleepTimerRemainingMs,
                onSelectMinutes = { mins ->
                    showSleepTimerSheet = false
                    controller.setSleepTimerMinutes(mins)
                }
            )
        }
    }
}

@Composable
private fun AudioVideoSegmentPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) colors.accent else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = if (selected) colors.onAccent else colors.accent
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) colors.onAccent else colors.textSecondary,
                modifier = Modifier.size(15.dp)
            )
        }
        Text(
            text = label,
            color = if (selected) colors.onAccent else colors.textSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
internal fun MusicTrackOptionsSheetContent(
    track: MusicTrack,
    audioQualityLabel: String,
    isVideoMode: Boolean,
    sleepTimerRemainingMs: Long?,
    onStartMix: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onDownloadHiRes: () -> Unit,
    onCopySong: () -> Unit,
    onWatchVideo: () -> Unit,
    onSleepTimer: () -> Unit,
    onAudioDetails: () -> Unit,
    onEqualizer: () -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp)
            .padding(bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Track Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AsyncImage(
                model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 1200)),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceHigh)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = track.title,
                    color = colors.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    color = colors.textSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Metadata line (Album + Quality)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!track.albumTitle.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Album,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = track.albumTitle,
                        color = colors.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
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
                    text = audioQualityLabel,
                    color = colors.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1
                )
            }
        }

        // Accent Pill CTA: Start a mix
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(colors.accent.copy(alpha = 0.92f))
                .clickable(onClick = onStartMix)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shuffle,
                    contentDescription = null,
                    tint = colors.onAccent,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Start a mix",
                    color = colors.onAccent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = null,
                tint = colors.onAccent,
                modifier = Modifier.size(18.dp)
            )
        }

        // 3 Equal Quick Tiles: Play | Play next | Add to queue
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OptionsQuickTile(
                icon = Icons.Outlined.PlayArrow,
                label = "Play",
                onClick = onPlay,
                modifier = Modifier.weight(1f)
            )
            OptionsQuickTile(
                icon = Icons.Outlined.QueuePlayNext,
                label = "Play next",
                onClick = onPlayNext,
                modifier = Modifier.weight(1f)
            )
            OptionsQuickTile(
                icon = Icons.AutoMirrored.Outlined.PlaylistAdd,
                label = "Add to queue",
                onClick = onAddToQueue,
                modifier = Modifier.weight(1f)
            )
        }

        // 2x2 Action Grid: Download Hi-Res | Copy song / Watch Video | Sleep Timer
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OptionsGridCard(
                    icon = if (track.isDownloaded) Icons.Outlined.CheckCircle else Icons.Outlined.Download,
                    title = if (track.isDownloaded) "Downloaded" else "Download",
                    subtitle = if (track.isDownloaded) "Saved Offline" else "Hi-Res",
                    iconTint = if (track.isDownloaded) colors.statusSuccess else colors.accent,
                    onClick = onDownloadHiRes,
                    modifier = Modifier.weight(1f)
                )
                OptionsGridCard(
                    icon = Icons.Outlined.ContentCopy,
                    title = "Copy song",
                    subtitle = "Share link",
                    iconTint = colors.textPrimary,
                    onClick = onCopySong,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OptionsGridCard(
                    icon = if (isVideoMode) Icons.Outlined.MusicNote else Icons.Outlined.OndemandVideo,
                    title = if (isVideoMode) "Switch to Audio" else "Watch Video",
                    subtitle = if (isVideoMode) "Hi-Res Audio" else "YouTube HD",
                    iconTint = colors.accent,
                    onClick = onWatchVideo,
                    modifier = Modifier.weight(1f)
                )
                OptionsGridCard(
                    icon = Icons.Outlined.Timer,
                    title = "Sleep Timer",
                    subtitle = sleepTimerRemainingMs?.let { "${(it / 60_000L).coerceAtLeast(1L)} min left" } ?: "Off",
                    iconTint = if (sleepTimerRemainingMs != null) colors.accent else colors.textPrimary,
                    onClick = onSleepTimer,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Full-width bottom rows: Audio details & Equalizer
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
        ) {
            OptionsFullRow(
                icon = Icons.Outlined.Info,
                title = "Audio details",
                subtitle = audioQualityLabel,
                onClick = onAudioDetails
            )
            HorizontalDivider(color = colors.borderSubtle)
            OptionsFullRow(
                icon = Icons.Outlined.GraphicEq,
                title = "Equalizer & DSP",
                subtitle = "Fine-tune bands & clarity",
                onClick = onEqualizer
            )
        }
    }
}

@Composable
private fun OptionsQuickTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = colors.textPrimary,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            color = colors.textPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OptionsGridCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = colors.textSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OptionsFullRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = colors.textPrimary,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = colors.textSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HiResDownloadQualitySheetContent(
    track: MusicTrack,
    options: List<AudioQualityOption>,
    onSelectOption: (AudioQualityOption?) -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.HighQuality,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Download Hi-Res Audio",
                    color = colors.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${track.title} • ${track.artist}",
                    color = colors.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (options.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.accent, RoundedCornerShape(16.dp))
                    .clickable { onSelectOption(null) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Best Available Hi-Res",
                        color = colors.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Auto-selects highest Opus / AAC master stream",
                        color = colors.textSecondary,
                        fontSize = 12.sp
                    )
                }
                Icon(Icons.Outlined.Download, contentDescription = null, tint = colors.accent)
            }
        } else {
            options.forEachIndexed { idx, opt ->
                val isBest = idx == 0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isBest) colors.accentDim.copy(alpha = 0.55f) else colors.surface)
                        .border(
                            1.dp,
                            if (isBest) colors.accent else colors.borderSubtle,
                            RoundedCornerShape(16.dp)
                        )
                        .clickable { onSelectOption(opt) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = opt.label,
                                color = colors.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (isBest) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colors.accent)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "Best",
                                        color = colors.onAccent,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        val specLine = buildString {
                            append(opt.codecLabel)
                            if (opt.bitrateKbps > 0) append(" • ${opt.bitrateKbps} kbps")
                            if (opt.sampleRateHz > 0) {
                                val khz = opt.sampleRateHz / 1000.0
                                append(String.format(Locale.US, " • %.1f kHz", khz).replace(".0 kHz", " kHz"))
                            }
                            if (opt.contentLengthBytes > 0L) {
                                append(" • ${StreamMetadataParser.formatBytes(opt.contentLengthBytes)}")
                            }
                        }
                        Text(
                            text = specLine,
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = "Download ${opt.label}",
                        tint = if (isBest) colors.accent else colors.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioDetailsSheetContent(
    track: MusicTrack,
    playerState: MusicPlayerUiState
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Audio Details",
            color = colors.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AudioDetailRow("Track", track.title)
            AudioDetailRow("Artist", track.artist)
            if (!track.albumTitle.isNullOrBlank()) {
                AudioDetailRow("Album", track.albumTitle)
            }
            AudioDetailRow("Playback Mode", if (playerState.isVideoMode) "YouTube Music Video (${playerState.videoQualityLabel ?: "HD"})" else "Hi-Res Audio")
            AudioDetailRow("Audio Codec", playerState.audioCodecLabel.ifBlank { "OPUS / AAC" })
            AudioDetailRow(
                "Bitrate",
                if (playerState.audioBitrateKbps > 0) "${playerState.audioBitrateKbps} kbps (Optimized)" else "Adaptive High"
            )
            AudioDetailRow(
                "Sample Rate",
                String.format(Locale.US, "%.1f kHz", playerState.audioSampleRateHz / 1000.0).replace(".0 kHz", " kHz")
            )
            AudioDetailRow(
                "Channels",
                if (playerState.audioChannels == 1) "Mono (1.0)" else "Stereo (${playerState.audioChannels}.0)"
            )
            if (playerState.audioContentLengthBytes > 0L) {
                AudioDetailRow("Stream Size", StreamMetadataParser.formatBytes(playerState.audioContentLengthBytes))
            }
            AudioDetailRow("Offline Cache", if (track.isDownloaded) "Saved locally" else "Streaming")
        }
    }
}

@Composable
private fun AudioDetailRow(label: String, value: String) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = colors.textSecondary, fontSize = 13.sp)
        Text(
            text = value,
            color = colors.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp)
        )
    }
}

@Composable
private fun SleepTimerSheetContent(
    remainingMs: Long?,
    onSelectMinutes: (Int) -> Unit
) {
    val colors = KestrelTheme.colors
    val presets = listOf(0 to "Off", 15 to "15 minutes", 30 to "30 minutes", 45 to "45 minutes", 60 to "60 minutes")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Sleep Timer",
            color = colors.textPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        if (remainingMs != null) {
            Text(
                text = "Active: ${(remainingMs / 60_000L).coerceAtLeast(1L)} min remaining",
                color = colors.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        presets.forEach { (mins, label) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                    .clickable { onSelectMinutes(mins) }
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = label, color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Outlined.Timer, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

internal fun copyTrackToClipboard(context: Context, track: MusicTrack) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val text = "${track.title} - ${track.artist}\nhttps://music.youtube.com/watch?v=${track.videoId}"
    cm.setPrimaryClip(ClipData.newPlainText("Kestrel Music Track", text))
}

@Composable
private fun PlayerSubTabChip(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) colors.accentDim else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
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
            color = if (selected) colors.accent else colors.textSecondary,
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
    val activeIdx = remember(lyricsState.syncedLines, positionMs) {
        lyricsState.syncedLines.indexOfLast { it.timestampMs <= positionMs + 250L }
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
    }

    when {
        lyricsState.isLoading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent)
            }
        }
        lyricsState.syncedLines.isNotEmpty() -> {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(lyricsState.syncedLines, key = { idx, line -> "${idx}_${line.timestampMs}" }) { idx, line ->
                    val isActive = idx == activeIdx
                    Text(
                        text = line.text,
                        color = if (isActive) colors.accent else colors.textSecondary.copy(alpha = 0.72f),
                        fontSize = if (isActive) 19.sp else 15.sp,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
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
                    model = rememberKestrelImageRequest(upgradeMusicArtworkUrl(track.thumbnailUrl, 1200)),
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
