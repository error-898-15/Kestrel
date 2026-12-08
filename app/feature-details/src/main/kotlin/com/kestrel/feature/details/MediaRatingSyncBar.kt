// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.EnrichedMediaMetadata

/**
 * Drop-in Phone + Android TV Rating & Auto-Sync Bar for `DetailsScreen.kt` and `TvDetailsScreen.kt`.
 * Displays aggregated IMDb/TMDB/AniList/Rotten Tomatoes scores and lets users rate 1..10 stars
 * with instant automatic sync to all connected Kestrel Auth accounts.
 */
@Composable
fun MediaRatingSyncBar(
    enriched: EnrichedMediaMetadata,
    isSyncing: Boolean,
    syncStatusText: String?,
    isTv: Boolean = false,
    onSubmitRating: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    var selectedScore by remember(enriched.userRatingOutOf10) {
        mutableIntStateOf(enriched.userRatingOutOf10?.toInt()?.coerceIn(1, 10) ?: 0)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceLow)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (enriched.siteScores.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                enriched.siteScores.forEach { badge ->
                    Text(
                        text = "${badge.source}: ${badge.scoreText}",
                        color = colors.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Rate & Auto-Sync", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                val targets = if (enriched.syncedServices.isEmpty()) {
                    "Connect TMDB, AniList or Trakt in Settings -> Integrations"
                } else {
                    "Auto-syncs to: ${enriched.syncedServices.joinToString(", ") { it.displayName }}"
                }
                Text(targets, color = colors.textSecondary, fontSize = 11.sp)
            }
            if (selectedScore > 0) {
                Text("$selectedScore / 10", color = colors.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (star in 1..10) {
                Icon(
                    imageVector = if (star <= selectedScore) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = "Rate $star out of 10",
                    tint = if (star <= selectedScore) Color(0xFFFACC15) else colors.textSecondary,
                    modifier = Modifier
                        .size(if (isTv) 30.dp else 26.dp)
                        .then(
                            if (isTv) {
                                Modifier.tvFocusable(onClick = { selectedScore = star })
                            } else {
                                Modifier.clickable { selectedScore = star }
                            }
                        )
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = { if (selectedScore > 0) onSubmitRating(selectedScore.toFloat()) },
                enabled = selectedScore > 0 && !isSyncing,
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                modifier = if (isTv) {
                    Modifier.tvFocusable(
                        onClick = {
                            if (selectedScore > 0 && !isSyncing) onSubmitRating(selectedScore.toFloat())
                        }
                    )
                } else {
                    Modifier
                }
            ) {
                Text(if (isSyncing) "Syncing..." else "Save & Sync Rating")
            }
            syncStatusText?.let {
                Text(it, color = Color(0xFF4ADE80), fontSize = 12.sp)
            }
        }
    }
}
