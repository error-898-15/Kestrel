// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.ui.AspectRatioFrameLayout
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.StreamSource
import java.util.Locale

enum class TvPlayerPopup {
    NONE,
    QUALITY,
    SPEED,
    RESIZE,
    LANGUAGE
}

private enum class TvLanguageTab { AUDIO, SUBTITLE }

/**
 * TV Remote-First Player HUD matching the reference Video 2 layout:
 * - Top-left: Title + Episode ("Assassination Classroom · S01 E01")
 * - Center: Translucent Play / Pause or Buffering circle
 * - Bottom bar: Thin sleek seekbar with timestamps, "Press v down button to change settings" hint,
 *   and right-aligned pills: |<, >|, Quality (1080P), Speed (1.0x), Resize (Fit), Language
 * - Floating popups above the pills for Quality, Speed, Fit/Fill/Stretch, and Audio/Subtitle tracks
 */
@Composable
fun TvPlayerHudOverlay(
    visible: Boolean,
    title: String,
    episodeLabel: String?,
    isPlaying: Boolean,
    isBuffering: Boolean,
    positionMs: Long,
    durationMs: Long,
    currentSource: StreamSource,
    allSources: List<StreamSource>,
    playbackSpeed: Float,
    resizeMode: Int,
    hasPrevEpisode: Boolean,
    nextEpisode: Episode?,
    audioTracks: List<TrackOption>,
    subtitleTracks: List<TrackOption>,
    disableSubtitles: Boolean,
    hasCustomAudioOverride: Boolean,
    activePopup: TvPlayerPopup,
    onChangePopup: (TvPlayerPopup) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onPreviousEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    onSelectSource: (StreamSource) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectResizeMode: (Int) -> Unit,
    onSelectAudio: (TrackOption) -> Unit,
    onResetAudioDefault: () -> Unit,
    onSelectSubtitle: (TrackOption) -> Unit,
    onDisableSubtitles: () -> Unit,
    formatTimeFn: (Long) -> String,
    modifier: Modifier = Modifier
) {
    val greenActive = Color(0xFF16A34A)
    var langTab by remember { mutableStateOf(TvLanguageTab.AUDIO) }
    val defaultPillFocus = remember { FocusRequester() }

    LaunchedEffect(visible, activePopup) {
        if (visible && activePopup == TvPlayerPopup.NONE) {
            runCatching { defaultPillFocus.requestFocus() }
        }
    }

    AnimatedVisibility(
        visible = visible || activePopup != TvPlayerPopup.NONE,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.fillMaxSize()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Top & Bottom Cinema Gradients
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(140.dp)
                    .background(
                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent))
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(210.dp)
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.90f)))
                    )
            )

            // Top-Left Title · S01 E01
            Text(
                text = if (!episodeLabel.isNullOrBlank()) "$title • $episodeLabel" else title,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(horizontal = 36.dp, vertical = 26.dp)
            )

            // Center Play/Pause Badge
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(72.dp)
                    .tvFocusable(
                        shape = CircleShape,
                        focusedScale = 1.08f,
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = Color.Transparent,
                        focusedBackground = Color.Black.copy(alpha = 0.56f),
                        unfocusedBackground = Color.Black.copy(alpha = 0.40f),
                        onClick = onTogglePlayPause
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isBuffering) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(36.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            // Floating Popup Menus above the Bottom Action Pills (Video 2 00:11 - 00:24)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 36.dp, bottom = 112.dp)
            ) {
                when (activePopup) {
                    TvPlayerPopup.QUALITY -> {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xE614161D))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                                .padding(8.dp)
                        ) {
                            items(allSources.ifEmpty { listOf(currentSource) }, key = { it.id }) { src ->
                                val selected = src.id == currentSource.id
                                Row(
                                    modifier = Modifier
                                        .tvFocusable(
                                            shape = RoundedCornerShape(10.dp),
                                            focusedScale = 1.05f,
                                            focusedBorderColor = Color.White,
                                            unfocusedBorderColor = Color.Transparent,
                                            focusedBackground = if (selected) greenActive else Color.White.copy(alpha = 0.20f),
                                            unfocusedBackground = if (selected) greenActive else Color.Transparent,
                                            onClick = {
                                                onSelectSource(src)
                                                onChangePopup(TvPlayerPopup.NONE)
                                            }
                                        )
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = src.qualityLabel,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    if (selected) {
                                        Icon(Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }

                    TvPlayerPopup.SPEED -> {
                        val speeds = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xE614161D))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                                .padding(8.dp)
                        ) {
                            speeds.forEach { spd ->
                                val selected = kotlin.math.abs(playbackSpeed - spd) < 0.05f
                                Row(
                                    modifier = Modifier
                                        .tvFocusable(
                                            shape = RoundedCornerShape(10.dp),
                                            focusedScale = 1.05f,
                                            focusedBorderColor = Color.White,
                                            unfocusedBorderColor = Color.Transparent,
                                            focusedBackground = if (selected) greenActive else Color.White.copy(alpha = 0.20f),
                                            unfocusedBackground = if (selected) greenActive else Color.Transparent,
                                            onClick = {
                                                onSelectSpeed(spd)
                                                onChangePopup(TvPlayerPopup.NONE)
                                            }
                                        )
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = "${spd}x",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    if (selected) {
                                        Icon(Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }

                    TvPlayerPopup.RESIZE -> {
                        val modes = listOf(
                            AspectRatioFrameLayout.RESIZE_MODE_FIT to "Fit",
                            AspectRatioFrameLayout.RESIZE_MODE_FILL to "Fill",
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Stretch"
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xE614161D))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                                .padding(8.dp)
                        ) {
                            modes.forEach { (mode, label) ->
                                val selected = resizeMode == mode
                                Row(
                                    modifier = Modifier
                                        .tvFocusable(
                                            shape = RoundedCornerShape(10.dp),
                                            focusedScale = 1.05f,
                                            focusedBorderColor = Color.White,
                                            unfocusedBorderColor = Color.Transparent,
                                            focusedBackground = if (selected) greenActive else Color.White.copy(alpha = 0.20f),
                                            unfocusedBackground = if (selected) greenActive else Color.Transparent,
                                            onClick = {
                                                onSelectResizeMode(mode)
                                                onChangePopup(TvPlayerPopup.NONE)
                                            }
                                        )
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(text = label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    if (selected) {
                                        Icon(Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }

                    TvPlayerPopup.LANGUAGE -> {
                        // Video 2 00:15-00:21 Floating Audio | Subtitle Drawer
                        Column(
                            modifier = Modifier
                                .width(290.dp)
                                .height(310.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xEB151821))
                                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (langTab == TvLanguageTab.AUDIO) "Audio" else "Subtitle",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                contentPadding = PaddingValues(bottom = 6.dp)
                            ) {
                                if (langTab == TvLanguageTab.AUDIO) {
                                    item(key = "lang_audio_default") {
                                        val selected = !hasCustomAudioOverride
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(10.dp),
                                                    focusedBorderColor = Color.White,
                                                    focusedBackground = if (selected) greenActive else Color.White.copy(alpha = 0.22f),
                                                    unfocusedBackground = if (selected) greenActive else Color.Transparent,
                                                    onClick = onResetAudioDefault
                                                )
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Original Audio", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                            if (selected) {
                                                Icon(Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                    itemsIndexed(audioTracks, key = { idx, t -> "${t.id}_$idx" }) { _, track ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(10.dp),
                                                    focusedBorderColor = Color.White,
                                                    focusedBackground = if (track.isSelected) greenActive else Color.White.copy(alpha = 0.22f),
                                                    unfocusedBackground = if (track.isSelected) greenActive else Color.Transparent,
                                                    onClick = { onSelectAudio(track) }
                                                )
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = track.label,
                                                color = Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (track.isSelected) {
                                                Icon(Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                } else {
                                    item(key = "lang_sub_off") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(10.dp),
                                                    focusedBorderColor = Color.White,
                                                    focusedBackground = if (disableSubtitles) greenActive else Color.White.copy(alpha = 0.22f),
                                                    unfocusedBackground = if (disableSubtitles) greenActive else Color.Transparent,
                                                    onClick = onDisableSubtitles
                                                )
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Off", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                            if (disableSubtitles) {
                                                Icon(Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                    itemsIndexed(subtitleTracks, key = { idx, t -> "sub_${t.id}_$idx" }) { _, track ->
                                        val selected = !disableSubtitles && track.isSelected
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .tvFocusable(
                                                    shape = RoundedCornerShape(10.dp),
                                                    focusedBorderColor = Color.White,
                                                    focusedBackground = if (selected) greenActive else Color.White.copy(alpha = 0.22f),
                                                    unfocusedBackground = if (selected) greenActive else Color.Transparent,
                                                    onClick = { onSelectSubtitle(track) }
                                                )
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = track.label,
                                                color = Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (selected) {
                                                Icon(Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }

                            // Audio | Subtitle switcher at bottom of popup (Video 2)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                listOf(TvLanguageTab.AUDIO to "Audio", TvLanguageTab.SUBTITLE to "Subtitle").forEach { (tab, label) ->
                                    val selected = langTab == tab
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .tvFocusable(
                                                shape = RoundedCornerShape(10.dp),
                                                focusedBorderColor = Color.White,
                                                focusedBackground = if (selected) greenActive else Color.White.copy(alpha = 0.20f),
                                                unfocusedBackground = if (selected) greenActive else Color.White.copy(alpha = 0.08f),
                                                onClick = { langTab = tab }
                                            )
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    TvPlayerPopup.NONE -> Unit
                }
            }

            // Bottom HUD: Hint + Right-Aligned Pill Controls + Seekbar
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 36.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (activePopup != TvPlayerPopup.NONE) "Press back button to close settings" else "Press",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                        if (activePopup == TvPlayerPopup.NONE) {
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowDown,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.20f))
                            )
                            Text(
                                text = "down button to change settings",
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                        }
                    }

                    // Right-aligned Video 2 Pill Controls: |<  >|  1080P  1.0x  Fit  Language
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasPrevEpisode) {
                            Box(
                                modifier = Modifier
                                    .tvFocusable(
                                        shape = RoundedCornerShape(10.dp),
                                        focusedScale = 1.05f,
                                        focusedBorderColor = Color.White,
                                        focusedBackground = Color.White,
                                        unfocusedBackground = Color.White.copy(alpha = 0.14f),
                                        onClick = onPreviousEpisode
                                    )
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Icon(Icons.Outlined.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }

                        if (nextEpisode != null) {
                            Box(
                                modifier = Modifier
                                    .tvFocusable(
                                        shape = RoundedCornerShape(10.dp),
                                        focusedScale = 1.05f,
                                        focusedBorderColor = Color.White,
                                        focusedBackground = Color.White.copy(alpha = 0.30f),
                                        unfocusedBackground = Color.White.copy(alpha = 0.14f),
                                        onClick = onNextEpisode
                                    )
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Icon(Icons.Outlined.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }

                        TvHudPill(
                            text = currentSource.qualityLabel,
                            active = activePopup == TvPlayerPopup.QUALITY,
                            focusRequester = defaultPillFocus,
                            onClick = {
                                onChangePopup(if (activePopup == TvPlayerPopup.QUALITY) TvPlayerPopup.NONE else TvPlayerPopup.QUALITY)
                            }
                        )

                        TvHudPill(
                            text = String.format(Locale.US, "%.1fx", playbackSpeed),
                            active = activePopup == TvPlayerPopup.SPEED,
                            onClick = {
                                onChangePopup(if (activePopup == TvPlayerPopup.SPEED) TvPlayerPopup.NONE else TvPlayerPopup.SPEED)
                            }
                        )

                        val resizeLabel = when (resizeMode) {
                            AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Fill"
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Stretch"
                            else -> "Fit"
                        }
                        TvHudPill(
                            text = resizeLabel,
                            active = activePopup == TvPlayerPopup.RESIZE,
                            onClick = {
                                onChangePopup(if (activePopup == TvPlayerPopup.RESIZE) TvPlayerPopup.NONE else TvPlayerPopup.RESIZE)
                            }
                        )

                        TvHudPill(
                            text = "Language",
                            active = activePopup == TvPlayerPopup.LANGUAGE,
                            onClick = {
                                onChangePopup(if (activePopup == TvPlayerPopup.LANGUAGE) TvPlayerPopup.NONE else TvPlayerPopup.LANGUAGE)
                            }
                        )
                    }
                }

                // Bottom Timeline Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = formatTimeFn(positionMs),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.90f)
                    )
                    Slider(
                        value = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                        onValueChange = { frac ->
                            if (durationMs > 0L) onSeekTo((frac * durationMs).toLong())
                        },
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        )
                    )
                    Text(
                        text = formatTimeFn(durationMs),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.90f)
                    )
                }
            }
        }
    }
}

@Composable
private fun TvHudPill(
    text: String,
    active: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .tvFocusable(
                shape = RoundedCornerShape(10.dp),
                focusedScale = 1.06f,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = Color.Transparent,
                focusedBackground = Color.White.copy(alpha = 0.30f),
                unfocusedBackground = if (active) Color.White else Color.White.copy(alpha = 0.14f),
                focusRequester = focusRequester,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) Color.Black else Color.White
        )
    }
}
