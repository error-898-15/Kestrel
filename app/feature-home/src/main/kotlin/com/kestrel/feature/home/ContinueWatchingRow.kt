// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.KestrelFadeImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.rememberKestrelFadeRequest
import com.kestrel.domain.model.LibraryEntry
import com.kestrel.domain.model.MediaSummary

private val ContinueCardShape = RoundedCornerShape(22.dp)

/**
 * Big "Continue watching" row (wide 16:9 cards with progress bar) for the phone Home screens.
 * Tapping a card calls [onResume] - the app then opens the title, asks for the server and
 * starts playing from where it was stopped.
 */
@Composable
internal fun HomeContinueWatchingRow(
    title: String,
    entries: List<LibraryEntry>,
    onResume: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 18.dp
) {
    val colors = KestrelTheme.colors
    val visible = remember(entries) { entries.take(12) }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            color = colors.textPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = horizontalPadding)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(
                items = visible,
                key = { "home_cw_${it.providerId}_${it.mediaId}" },
                contentType = { "home_cw_card" }
            ) { entry ->
                ContinueWatchingCard(
                    entry = entry,
                    onClick = {
                        onResume(
                            MediaSummary(
                                id = entry.mediaId,
                                providerId = entry.providerId,
                                providerName = entry.providerName,
                                title = entry.title,
                                url = entry.url,
                                type = entry.type,
                                posterUrl = entry.posterUrl
                            )
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingCard(
    entry: LibraryEntry,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val request = rememberKestrelFadeRequest(
        url = entry.posterUrl,
        headers = emptyMap(),
        width = 640,
        height = 360
    )
    val progress = if (entry.durationMs > 0L) {
        (entry.lastPositionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0.05f, 1f)
    } else {
        0.35f
    }
    Box(
        modifier = Modifier
            .width(256.dp)
            .height(146.dp)
            .clip(ContinueCardShape)
            .background(colors.surfaceLow)
            .clickable(onClick = onClick)
    ) {
        KestrelFadeImage(
            model = request,
            contentDescription = entry.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.40f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.78f)
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = entry.title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val label = entry.lastEpisodeLabel
            if (!label.isNullOrBlank()) {
                Text(
                    text = label,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                )
            }
        }
    }
}
