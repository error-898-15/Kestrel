// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Close
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.TvModalFocusScope
import com.kestrel.core.designsystem.rememberKestrelTvImageRequest
import java.text.SimpleDateFormat
import java.util.Date
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.Episode
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Applies the user's TV Subtitle appearance settings (size, vertical offset, bold weight,
 * text color, background color, and outline/edge color) directly to ExoPlayer's [SubtitleView].
 */
@UnstableApi
fun applyTvSubtitleStyle(
    playerView: PlayerView,
    customize: AppCustomizeSettings
) {
    val sv = playerView.subtitleView ?: return
    runCatching {
        sv.setApplyEmbeddedStyles(false)
        sv.setApplyEmbeddedFontSizes(false)
        val fgColor = customize.tvSubtitleTextColorHex.toInt()
        val bgColor = customize.tvSubtitleBgColorHex.toInt()
        val edgeColor = customize.tvSubtitleOutlineColorHex.toInt()
        val edgeType = if (customize.tvSubtitleOutline) {
            CaptionStyleCompat.EDGE_TYPE_OUTLINE
        } else {
            CaptionStyleCompat.EDGE_TYPE_NONE
        }
        val typeface = if (customize.tvSubtitleBold) {
            Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        } else {
            Typeface.SANS_SERIF
        }
        sv.setStyle(
            CaptionStyleCompat(
                fgColor,
                bgColor,
                android.graphics.Color.TRANSPARENT,
                edgeType,
                edgeColor,
                typeface
            )
        )
        val sizeFactor = (customize.tvSubtitleSizePercent.coerceIn(60, 200)) / 100f
        sv.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * sizeFactor)
        val bottomFraction = (customize.tvSubtitleVerticalOffsetPercent.coerceIn(0, 35)) / 100f
        sv.setBottomPaddingFraction(bottomFraction)
    }
}

/**
 * TV Cinematic Loading Overlay shown before the first video frame is rendered.
 */
@Composable
fun TvLoadingOverlay(
    visible: Boolean,
    title: String,
    subtitle: String?,
    backdropUrl: String?,
    statusText: String?,
    modifier: Modifier = Modifier
) {
    val accent = KestrelTheme.colors.accent
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF07080C))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.20f),
                                Color(0xFF0A0C14),
                                Color(0xFF05060A)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CircularProgressIndicator(
                    color = accent,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = title,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!statusText.isNullOrBlank()) {
                    Text(
                        text = statusText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = accent.copy(alpha = 0.92f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

/**
 * TV Pause Details Overlay shown when playback is paused and the HUD is hidden.
 */
@Composable
fun TvPauseDetailsOverlay(
    visible: Boolean,
    title: String,
    subtitle: String?,
    synopsis: String?,
    year: Int?,
    rating: Double?,
    onResume: () -> Unit,
    modifier: Modifier = Modifier
) {
    val resumeFocus = remember { FocusRequester() }
    LaunchedEffect(visible) {
        if (visible) {
            delay(100)
            runCatching { resumeFocus.requestFocus() }
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.86f),
                            Color.Black.copy(alpha = 0.45f),
                            Color.Transparent
                        )
                    )
                )
                .padding(horizontal = 56.dp, vertical = 48.dp)
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(0.54f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "PAUSED",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp,
                    color = KestrelTheme.colors.accent
                )
                Text(
                    text = title,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    if (!subtitle.isNullOrBlank()) add(subtitle)
                    if (year != null && year > 0) add(year.toString())
                    if (rating != null && rating > 0.0) add("★ ${String.format(Locale.US, "%.1f", rating)}")
                }.joinToString("  •  ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                }
                if (!synopsis.isNullOrBlank()) {
                    Text(
                        text = synopsis,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(6.dp))
                var resumeFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .onFocusChanged { resumeFocused = it.isFocused }
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            focusedScale = 1.05f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.20f),
                            focusedBackground = Color.White,
                            unfocusedBackground = Color.White.copy(alpha = 0.14f),
                            focusRequester = resumeFocus,
                            onClick = onResume
                        )
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        tint = if (resumeFocused) Color.Black else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Resume Playback",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (resumeFocused) Color.Black else Color.White
                    )
                }
            }
        }
    }
}

/**
 * TV Diagnostics Overlay ("Playback Stats Overlay") displaying real-time codec, resolution,
 * frame rate, bitrate, buffer depth, dropped frames, and memory footprint.
 */
@Composable
fun TvPlaybackStatsOverlay(
    stats: TvPlaybackStatsSnapshot,
    sourceLabel: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(top = 20.dp, start = 24.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xCC0B0D14))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = "PLAYBACK DIAGNOSTICS",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp,
            color = KestrelTheme.colors.accent
        )
        StatLine("Video", "${stats.resolution} @ ${String.format(Locale.US, "%.1f", stats.fps)} fps (${stats.videoCodec})")
        StatLine("Audio", "${stats.audioCodec}  •  ${if (stats.bitrateKbps > 0) "${stats.bitrateKbps} kbps" else "Adaptive"}")
        StatLine("Buffer", "${String.format(Locale.US, "%.1f", stats.bufferedSec)}s ahead  •  Dropped: ${stats.droppedFrames}")
        StatLine("Engine", "${stats.decoderMode}  •  RAM ${stats.usedRamMb} MB")
        StatLine("Source", sourceLabel)
    }
}

@Composable
private fun StatLine(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "$label:",
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = Color.White.copy(alpha = 0.62f),
            modifier = Modifier.width(54.dp)
        )
        Text(
            text = value,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Floating D-Pad focusable "Skip Intro / Outro / Recap / Credits" pill button shown during
 * active intro, outro, recap, or credits segments on TV.
 */
@Composable
fun TvSkipIntroPill(
    visible: Boolean,
    label: String = "Skip Intro",
    autoFocus: Boolean = false,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val skipFocusRequester = remember { FocusRequester() }
    LaunchedEffect(visible, autoFocus, label) {
        if (visible && autoFocus) {
            delay(80L)
            runCatching { skipFocusRequester.requestFocus() }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        var skipFocused by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier
                .onFocusChanged { skipFocused = it.isFocused }
                .tvFocusable(
                    shape = RoundedCornerShape(14.dp),
                    focusedScale = 1.07f,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.36f),
                    focusedBackground = Color.White,
                    unfocusedBackground = Color(0xE6121622),
                    focusRequester = skipFocusRequester,
                    onClick = onSkip
                )
                .padding(horizontal = 20.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.FastForward,
                contentDescription = null,
                tint = if (skipFocused) Color.Black else KestrelTheme.colors.accent,
                modifier = Modifier.size(19.dp)
            )
            Text(
                text = label,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (skipFocused) Color.Black else Color.White
            )
        }
    }
}

/**
 * Brief feedback pill displayed when Automatic Skipping (Intro / Recap / Outro / Credits) triggers.
 */
@Composable
fun TvAutoSkipToastPill(
    message: String?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xE6121622))
                .border(1.dp, KestrelTheme.colors.accent.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.FastForward,
                contentDescription = null,
                tint = KestrelTheme.colors.accent,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = message.orEmpty(),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
        }
    }
}

/**
 * Floating "Up Next" countdown card when nearing the end of a TV episode.
 */
@Composable
fun TvUpNextCountdownOverlay(
    visible: Boolean,
    nextEpisode: Episode?,
    countdownSeconds: Int = 8,
    onPlayNextNow: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (nextEpisode == null) return
    var remaining by remember(visible, nextEpisode.id) { mutableIntStateOf(countdownSeconds) }
    val playNowFocus = remember { FocusRequester() }

    LaunchedEffect(visible, nextEpisode.id) {
        if (!visible) return@LaunchedEffect
        remaining = countdownSeconds
        delay(80)
        runCatching { playNowFocus.requestFocus() }
        while (remaining > 0) {
            delay(1000L)
            remaining -= 1
        }
        onPlayNextNow()
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .width(320.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xEB10131C))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(KestrelTheme.colors.accent.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SkipNext,
                        contentDescription = null,
                        tint = KestrelTheme.colors.accent,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Text(
                    text = "UP NEXT IN ${remaining}s",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    color = KestrelTheme.colors.accent
                )
            }
            val epLabel = if (nextEpisode.season != null && nextEpisode.episodeNumber != null) {
                "S${nextEpisode.season} E${nextEpisode.episodeNumber} • ${nextEpisode.name}"
            } else {
                nextEpisode.name
            }
            Text(
                text = epLabel,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                var playNowFocused by remember { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { playNowFocused = it.isFocused }
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            focusedScale = 1.04f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.Transparent,
                            focusedBackground = Color.White,
                            unfocusedBackground = KestrelTheme.colors.accent,
                            focusRequester = playNowFocus,
                            onClick = onPlayNextNow
                        )
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Play Now",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (playNowFocused) Color.Black else Color.White
                    )
                }
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = RoundedCornerShape(10.dp),
                            focusedScale = 1.04f,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                            focusedBackground = Color.White.copy(alpha = 0.22f),
                            unfocusedBackground = Color.White.copy(alpha = 0.08f),
                            onClick = onDismiss
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
        }
    }
}


/**
 * YouTube TV / SmartTube-inspired full-width scrollable Episode Grid drawer triggered by pressing
 * D-Pad Down inside the TV Player. Displays all episodes of the current show with season selector,
 * 16:9 landscape thumbnails, runtime, rating, air date, and episode synopsis metadata.
 */
@Composable
fun TvPlayerEpisodesOverlay(
    visible: Boolean,
    showTitle: String,
    episodes: List<Episode>,
    currentEpisodeId: String?,
    fallbackBackdropUrl: String?,
    posterHeaders: Map<String, String>,
    positionMs: Long,
    durationMs: Long,
    formatTimeFn: (Long) -> String,
    onSelectEpisode: (Episode) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible && episodes.isNotEmpty(),
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 5 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 5 }),
        modifier = modifier.fillMaxSize()
    ) {
        val colors = KestrelTheme.colors
        val seasons = remember(episodes) {
            episodes.mapNotNull { it.season }.distinct().sorted()
        }
        val currentEpSeason = remember(episodes, currentEpisodeId) {
            episodes.firstOrNull { it.id == currentEpisodeId }?.season
        }
        var selectedSeason by remember(seasons, currentEpSeason) {
            mutableStateOf(currentEpSeason ?: seasons.firstOrNull())
        }
        val displayedEpisodes = remember(episodes, selectedSeason) {
            if (selectedSeason != null && seasons.size > 1) {
                episodes.filter { it.season == selectedSeason }
            } else {
                episodes
            }
        }
        val initialFocusRequester = remember { FocusRequester() }
        val dateFmt = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }
        val clockFmt = remember { SimpleDateFormat("EEE MMM d  h:mm a", Locale.getDefault()) }
        val clockLabel = remember(visible) { clockFmt.format(Date()) }
        val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)

        TvModalFocusScope(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xCC090B10),
                        0.22f to Color(0xEC0A0D14),
                        1.0f to Color(0xF806080D)
                    )
                )
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyUp && ev.key == Key.Back) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
                .padding(horizontal = 36.dp, vertical = 22.dp),
            initialFocus = initialFocusRequester,
            useDialogWindow = false
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Top Bar: Show title + Episode count + Remaining time & Clock + Close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Episodes",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "${displayedEpisodes.size} Total",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White.copy(alpha = 0.90f)
                                )
                            }
                        }
                        Text(
                            text = showTitle,
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = clockLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                            if (durationMs > 0L) {
                                Text(
                                    text = "Remaining ${formatTimeFn(remainingMs)}  •  ${formatTimeFn(positionMs)} / ${formatTimeFn(durationMs)}",
                                    fontSize = 11.5.sp,
                                    color = Color.White.copy(alpha = 0.64f)
                                )
                            }
                        }

                        var closeFocused by remember { mutableStateOf(false) }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .onFocusChanged { closeFocused = it.isFocused }
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.08f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
                                    focusedBackground = Color.White,
                                    unfocusedBackground = Color.White.copy(alpha = 0.12f),
                                    onClick = onDismiss
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Close Episodes",
                                tint = if (closeFocused) Color.Black else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Optional Season Filter Row
                if (seasons.size > 1) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(seasons, key = { "season_$it" }) { seasonNum ->
                            val isSelected = selectedSeason == seasonNum
                            var tabFocused by remember { mutableStateOf(false) }
                            Box(
                                modifier = Modifier
                                    .onFocusChanged { tabFocused = it.isFocused }
                                    .tvFocusable(
                                        shape = RoundedCornerShape(10.dp),
                                        focusedScale = 1.04f,
                                        focusedBorderColor = Color.White,
                                        unfocusedBorderColor = if (isSelected) colors.accent else Color.White.copy(alpha = 0.16f),
                                        focusedBackground = Color.White,
                                        unfocusedBackground = if (isSelected) colors.accent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f),
                                        onClick = { selectedSeason = seasonNum }
                                    )
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "Season $seasonNum",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (tabFocused) Color.Black else Color.White
                                )
                            }
                        }
                    }
                }

                // 3-Column Scrollable Episode Grid with 16:9 Thumbnails & Full Metadata
                val activeIdx = remember(displayedEpisodes, currentEpisodeId) {
                    displayedEpisodes.indexOfFirst { it.id == currentEpisodeId }.coerceAtLeast(0)
                }
                val gridState = rememberLazyGridState()
                LaunchedEffect(visible, selectedSeason, activeIdx) {
                    if (visible && displayedEpisodes.isNotEmpty()) {
                        runCatching { gridState.scrollToItem(activeIdx) }
                    }
                }
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    itemsIndexed(
                        items = displayedEpisodes,
                        key = { idx, ep -> "${ep.id}_$idx" },
                        contentType = { _, _ -> "tv_episode_card" }
                    ) { idx, ep ->
                        val isCurrent = ep.id == currentEpisodeId
                        var cardFocused by remember { mutableStateOf(false) }
                        val thumbUrl = ep.posterUrl?.takeIf { it.isNotBlank() } ?: fallbackBackdropUrl
                        val thumbReq = rememberKestrelTvImageRequest(
                            url = thumbUrl,
                            headers = posterHeaders,
                            width = 480,
                            height = 270
                        )
                        val epCode = remember(ep.season, ep.episodeNumber, idx) {
                            when {
                                ep.season != null && ep.episodeNumber != null ->
                                    String.format(Locale.US, "S%02d E%02d", ep.season, ep.episodeNumber)
                                ep.episodeNumber != null ->
                                    "EP ${ep.episodeNumber}"
                                else -> "EP ${idx + 1}"
                            }
                        }
                        val metaLine = remember(epCode, ep.runtimeMinutes, ep.airDateEpochMs) {
                            buildList {
                                add(epCode)
                                ep.runtimeMinutes?.takeIf { it > 0 }?.let { add("${it}m") }
                                ep.airDateEpochMs?.takeIf { it > 0L }?.let {
                                    runCatching { dateFmt.format(Date(it)) }.getOrNull()?.let(::add)
                                }
                            }.joinToString(" • ")
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { cardFocused = it.isFocused }
                                .tvFocusable(
                                    shape = RoundedCornerShape(14.dp),
                                    focusedScale = 1.04f,
                                    focusedBorderColor = Color.White,
                                    unfocusedBorderColor = if (isCurrent) colors.accent else Color.White.copy(alpha = 0.12f),
                                    focusedBorderWidth = 2.5.dp,
                                    unfocusedBorderWidth = if (isCurrent) 1.5.dp else 1.dp,
                                    focusedBackground = Color(0xFF1A1F2B),
                                    unfocusedBackground = Color(0xCC11151E),
                                    focusRequester = if (idx == activeIdx) initialFocusRequester else null,
                                    onClick = { onSelectEpisode(ep) }
                                )
                                .padding(bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(topStart = 13.dp, topEnd = 13.dp))
                                    .background(Color(0xFF161A24))
                            ) {
                                if (thumbReq != null) {
                                    AsyncImage(
                                        model = thumbReq,
                                        contentDescription = ep.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to Color.Transparent,
                                                0.62f to Color.Transparent,
                                                1.0f to Color(0xB8000000)
                                            )
                                        )
                                )
                                // Top-Left Badge: NOW PLAYING or EP Code
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(8.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isCurrent) colors.accent else Color(0xC00B0E14))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = if (isCurrent) "PLAYING • $epCode" else epCode,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                }
                                // Bottom-Right Runtime & Rating Pills
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ep.rating?.takeIf { it > 0.0 }?.let { rating ->
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(Color(0xCC0B0E14))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Star,
                                                contentDescription = null,
                                                tint = Color(0xFFF5C518),
                                                modifier = Modifier.size(11.dp)
                                            )
                                            Text(
                                                text = String.format(Locale.US, "%.1f", rating),
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                    ep.runtimeMinutes?.takeIf { it > 0 }?.let { mins ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(Color(0xCC0B0E14))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "${mins}m",
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = ep.name.ifBlank { epCode },
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (cardFocused || isCurrent) Color.White else Color.White.copy(alpha = 0.92f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = metaLine,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isCurrent) colors.accent else Color.White.copy(alpha = 0.62f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                ep.description?.trim()?.takeIf { it.isNotEmpty() }?.let { desc ->
                                    Text(
                                        text = desc,
                                        fontSize = 11.5.sp,
                                        lineHeight = 15.5.sp,
                                        color = Color.White.copy(alpha = 0.74f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
