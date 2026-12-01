// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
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
 * Floating D-Pad focusable "Skip Intro" pill button shown during the opening window of TV episodes.
 */
@Composable
fun TvSkipIntroPill(
    visible: Boolean,
    label: String = "Skip Intro",
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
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
                    shape = RoundedCornerShape(12.dp),
                    focusedScale = 1.06f,
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
                    focusedBackground = Color.White,
                    unfocusedBackground = Color(0xD9121622),
                    onClick = onSkip
                )
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.FastForward,
                contentDescription = null,
                tint = if (skipFocused) Color.Black else KestrelTheme.colors.accent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = if (skipFocused) Color.Black else Color.White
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
